package org.breeze.launcher

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.app.AppOpsManager
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import org.breeze.launcher.remote.BreezeWebRemoteServer
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.breeze.launcher.data.BreezeProfile
import org.breeze.launcher.data.JellyfinClient
import org.breeze.launcher.data.JellyfinSession
import org.breeze.launcher.data.MediaItem
import org.breeze.launcher.data.ProfileStore
import org.breeze.launcher.data.SecureTokenStore
import org.breeze.launcher.ui.theme.BreezeThemeMode
import org.breeze.launcher.update.AppUpdateManager
import java.util.UUID

data class AppEntry(
    val label: String,
    val packageName: String,
    val bitmap: Bitmap?,
    val intent: Intent,
)

data class HomeData(
    val loading: Boolean = true,
    val configured: Boolean = false,
    val resume: List<MediaItem> = emptyList(),
    val latest: List<MediaItem> = emptyList(),
    val error: String? = null,
)

data class LauncherUiState(
    val themeMode: BreezeThemeMode = BreezeThemeMode.GLASS_DARK,
    val profiles: List<BreezeProfile> = emptyList(),
    val activeProfile: BreezeProfile? = null,
    val imageToken: String? = null,
    val home: HomeData = HomeData(),
    val apps: List<AppEntry> = emptyList(),
    val settingsOpen: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val autoUpdateWholphin: Boolean = true,
    val autoUpdateJellyfin: Boolean = true,
    val sideloadingEnabled: Boolean = true,
    val setupCompleted: Boolean = false,
    val setupSkipped: Boolean = false,
    val wizardOpen: Boolean = false,
    val setupLanguageTag: String = "en-US",
    val setupTimezone: String = "",
    val setupDisplayMode: String = "auto",
    val setupDisplayScale: Float = 1f,
    val setupAudioOutput: String = "auto",
    val setupWifiSsid: String = "",
    val setupBluetoothDevice: String = "",
    val webRemoteUrl: String? = null,
    val webRemoteError: String? = null,
    val ambientIdleEnabled: Boolean = true,
)

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val profileStore = ProfileStore(application)
    private val tokenStore = SecureTokenStore(application)
    private val client = JellyfinClient(profileStore.deviceId())
    private val updateManager = AppUpdateManager(application)
    private var webRemoteServer: BreezeWebRemoteServer? = null

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    init {
        val profiles = profileStore.loadProfiles()
        val active = profiles.firstOrNull { it.id == profileStore.activeProfileId() } ?: profiles.first()
        profileStore.saveProfiles(profiles, active.id)
        _uiState.value = LauncherUiState(
            themeMode = BreezeThemeMode.fromKey(profileStore.themeModeKey()),
            profiles = profiles,
            activeProfile = active,
            autoUpdateWholphin = profileStore.autoUpdateEnabled(WHOLPHIN_PACKAGE),
            autoUpdateJellyfin = profileStore.autoUpdateEnabled(JELLYFIN_PACKAGE),
            sideloadingEnabled = profileStore.sideloadingEnabled(),
            setupCompleted = profileStore.setupCompleted(),
            setupSkipped = profileStore.setupSkipped(),
            wizardOpen = !profileStore.setupCompleted(),
            setupLanguageTag = profileStore.setupLanguageTag() ?: "en-US",
            setupTimezone = profileStore.setupTimezone() ?: java.util.TimeZone.getDefault().id,
            setupDisplayMode = profileStore.setupDisplayMode(),
            setupDisplayScale = profileStore.setupDisplayScale(),
            setupAudioOutput = profileStore.setupAudioOutput(),
            setupWifiSsid = profileStore.setupWifiSsid(),
            setupBluetoothDevice = profileStore.setupBluetoothDevice(),
            ambientIdleEnabled = profileStore.ambientIdleEnabled(),
            home = HomeData(loading = active.jellyfinUserId.isNotBlank()),
        )
        loadApps()
        refresh()
        checkAppUpdates(force = false, report = false)
        applySideloadingPolicy(_uiState.value.sideloadingEnabled)
        startWebRemote()
    }

    fun setThemeMode(mode: BreezeThemeMode) {
        profileStore.setThemeModeKey(mode.storageKey)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setAutoUpdateWholphin(enabled: Boolean) {
        profileStore.setAutoUpdateEnabled(WHOLPHIN_PACKAGE, enabled)
        _uiState.update { it.copy(autoUpdateWholphin = enabled) }
        if (enabled) checkAppUpdates(force = true, report = false)
    }

    fun setAutoUpdateJellyfin(enabled: Boolean) {
        profileStore.setAutoUpdateEnabled(JELLYFIN_PACKAGE, enabled)
        _uiState.update { it.copy(autoUpdateJellyfin = enabled) }
        if (enabled) checkAppUpdates(force = true, report = false)
    }

    fun checkAppUpdatesNow() {
        checkAppUpdates(force = true, report = true)
    }

    private fun checkAppUpdates(force: Boolean, report: Boolean) {
        val state = _uiState.value
        if (!state.autoUpdateWholphin && !state.autoUpdateJellyfin) {
            if (report) {
                _uiState.update { it.copy(message = "Enable auto-update for Wholphin or Jellyfin first") }
            }
            return
        }
        viewModelScope.launch {
            if (report) {
                _uiState.update { it.copy(message = "Checking GitHub Releases for app updates...") }
            }
            val results = updateManager.checkForUpdates(
                wholphin = state.autoUpdateWholphin,
                jellyfin = state.autoUpdateJellyfin,
                force = force,
            )
            if (report) {
                val summary = results.joinToString(" \u00B7 ") { result ->
                    val label = when (result.packageName) {
                        WHOLPHIN_PACKAGE -> "Wholphin"
                        JELLYFIN_PACKAGE -> "Jellyfin"
                        else -> result.packageName
                    }
                    "$label: ${result.message}"
                }
                _uiState.update { it.copy(message = summary) }
            }
        }
    }

    fun setSideloadingEnabled(enabled: Boolean) {
        profileStore.setSideloadingEnabled(enabled)
        _uiState.update {
            it.copy(
                sideloadingEnabled = enabled,
                message = if (enabled) {
                    "Non-Play APK installs enabled"
                } else {
                    "Non-Play APK installs disabled"
                },
            )
        }
        applySideloadingPolicy(enabled)
    }

    /**
     * Applies the persisted sideloading preference to every installed app that requests
     * REQUEST_INSTALL_PACKAGES via the AppOps "android:request_install_packages" op.
     * AppOpsManager.setMode is a hidden platform API; the launcher is a privileged,
     * platform-signed system app with MANAGE_APP_OPS_MODES in the final image. If the
     * call is not available (e.g. debug APK before Phase 6 install), failures are ignored
     * and Settings still exposes the system unknown-sources screen.
     */
    private fun applySideloadingPolicy(enabled: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val appOps = app.getSystemService(AppOpsManager::class.java) ?: return@launch
                val method = AppOpsManager::class.java.getMethod(
                    "setMode",
                    String::class.java,
                    Integer.TYPE,
                    String::class.java,
                    Integer.TYPE,
                )
                val mode = if (enabled) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED
                val packages = app.packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS)
                for (pkg in packages) {
                    val requested = pkg.requestedPermissions ?: continue
                    if (!requested.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES)) continue
                    val appInfo = pkg.applicationInfo ?: continue
                    runCatching {
                        method.invoke(
                            appOps,
                            "android:request_install_packages",
                            appInfo.uid,
                            pkg.packageName,
                            mode,
                        )
                    }
                }
            } catch (_: Exception) {
                // Restricted until installed as privileged system app in Phase 6.
            }
        }
    }

    fun restartWebRemote() {
        startWebRemote()
    }

    private fun startWebRemote(port: Int = BreezeWebRemoteServer.DEFAULT_PORT) {
        val app = getApplication<Application>()
        webRemoteServer?.stop()
        val ip = localIpv4Address() ?: "<TV-IP>"
        val server = BreezeWebRemoteServer(app) { name -> launchRemoteApp(name) }
        val error = server.start(port)
        webRemoteServer = server
        _uiState.update {
            it.copy(
                webRemoteUrl = if (error == null) "http://$ip:$port" else null,
                webRemoteError = error,
            )
        }
    }

    private fun localIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addresses = nif.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address is Inet4Address && !address.isLoopbackAddress) {
                        return address.hostAddress
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun launchRemoteApp(name: String): Boolean {
        val app = getApplication<Application>()
        val pkg = when (name.lowercase()) {
            "wholphin" -> WHOLPHIN_PACKAGE
            "jellyfin" -> JELLYFIN_PACKAGE
            else -> return false
        }
        val intent = app.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            app.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun onCleared() {
        webRemoteServer?.stop()
        webRemoteServer = null
        super.onCleared()
    }

    fun installUserApk(uri: Uri) {
        if (!_uiState.value.sideloadingEnabled) {
            _uiState.update { it.copy(message = "Enable Non-Play APK installs first") }
            return
        }
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, message = "Installing APK...") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { installUserApkBlocking(uri) }
            _uiState.update { it.copy(busy = false, message = result) }
        }
    }

    private fun installUserApkBlocking(uri: Uri): String {
        val app = getApplication<Application>()
        val temp = File(app.cacheDir, "manual_install.apk")
        temp.delete()
        return try {
            val input = app.contentResolver.openInputStream(uri)
                ?: return "Could not open the selected APK"
            input.use { source -> temp.outputStream().use { target -> source.copyTo(target) } }
            val archive = app.packageManager.getPackageArchiveInfo(
                temp.absolutePath,
                PackageManager.PackageInfoFlags.of(0),
            ) ?: return "Selected file is not a valid APK"
            if (archive.packageName == app.packageName) {
                return "Refusing to install over the Breeze launcher"
            }
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(archive.packageName)
                setSize(temp.length())
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                session.openWrite("base.apk", 0L, temp.length()).use { output ->
                    temp.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val action = "${app.packageName}.MANUAL_INSTALL_STATUS.$sessionId"
                val latch = CountDownLatch(1)
                var status = PackageInstaller.STATUS_FAILURE
                var detail: String? = null
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(receiverContext: Context?, intent: Intent?) {
                        status = intent?.getIntExtra(
                            PackageInstaller.EXTRA_STATUS,
                            PackageInstaller.STATUS_FAILURE,
                        ) ?: PackageInstaller.STATUS_FAILURE
                        detail = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        latch.countDown()
                    }
                }
                app.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
                try {
                    val pendingIntent = PendingIntent.getBroadcast(
                        app,
                        sessionId,
                        Intent(action).setPackage(app.packageName),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                    session.commit(pendingIntent.intentSender)
                    val finished = latch.await(60, TimeUnit.SECONDS)
                    if (finished && status == PackageInstaller.STATUS_SUCCESS) {
                        "Installed ${archive.packageName}"
                    } else {
                        "Install failed: ${detail ?: "status $status"}"
                    }
                } finally {
                    runCatching { app.unregisterReceiver(receiver) }
                }
            } finally {
                runCatching { session.close() }
            }
        } catch (error: Exception) {
            "Install failed: ${error.message ?: "error"}"
        } finally {
            temp.delete()
        }
    }

    fun setAmbientIdleEnabled(enabled: Boolean) {
        profileStore.setAmbientIdleEnabled(enabled)
        _uiState.update { it.copy(ambientIdleEnabled = enabled) }
    }

    fun openSetupWizard() {
        _uiState.update {
            it.copy(
                wizardOpen = true,
                settingsOpen = false,
                message = null,
            )
        }
    }

    fun closeSetupWizard() {
        if (_uiState.value.setupCompleted) {
            _uiState.update { it.copy(wizardOpen = false, message = null) }
        }
    }

    fun skipSetup() {
        completeSetup(skipped = true)
    }

    fun completeSetup(skipped: Boolean = false) {
        profileStore.setSetupCompleted(true, skipped)
        runCatching {
            val resolver = getApplication<Application>().contentResolver
            Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
            Settings.Secure.putInt(resolver, "user_setup_complete", 1)
            Settings.Secure.putInt(resolver, "tv_user_setup_complete", 1)
        }
        _uiState.update {
            it.copy(
                setupCompleted = true,
                setupSkipped = skipped,
                wizardOpen = false,
                message = if (skipped) "Setup skipped - you can change settings any time" else "Breeze OS setup complete",
            )
        }
    }

    fun setSetupLanguageTag(tag: String) {
        profileStore.setSetupLanguageTag(tag)
        runCatching {
            val localeManager = getApplication<Application>().getSystemService(LocaleManager::class.java)
            localeManager?.applicationLocales = LocaleList.forLanguageTags(tag)
        }
        _uiState.update { it.copy(setupLanguageTag = tag) }
    }

    fun setSetupTimezone(id: String) {
        profileStore.setSetupTimezone(id)
        val applied = runCatching {
            getApplication<Application>().getSystemService(AlarmManager::class.java)?.setTimeZone(id)
        }.isSuccess
        _uiState.update {
            it.copy(
                setupTimezone = id,
                message = if (applied) {
                    "Time zone set to $id"
                } else {
                    "Time zone saved as $id (will apply after privileged setup)"
                },
            )
        }
    }

    fun setSetupDisplayMode(mode: String) {
        profileStore.setSetupDisplayMode(mode)
        _uiState.update { it.copy(setupDisplayMode = mode) }
    }

    fun setSetupDisplayScale(scale: Float) {
        profileStore.setSetupDisplayScale(scale)
        _uiState.update { it.copy(setupDisplayScale = scale) }
    }

    fun setSetupAudioOutput(output: String) {
        profileStore.setSetupAudioOutput(output)
        _uiState.update { it.copy(setupAudioOutput = output) }
    }

    fun setSetupWifiSsid(ssid: String) {
        profileStore.setSetupWifiSsid(ssid)
        _uiState.update { it.copy(setupWifiSsid = ssid) }
    }

    fun setSetupBluetoothDevice(name: String) {
        profileStore.setSetupBluetoothDevice(name)
        _uiState.update { it.copy(setupBluetoothDevice = name) }
    }

    fun renameActiveProfile(name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        val profile = _uiState.value.activeProfile ?: return false
        val updated = profile.copy(name = clean)
        val profiles = _uiState.value.profiles.map { if (it.id == updated.id) updated else it }
        profileStore.saveProfiles(profiles, updated.id)
        _uiState.update { it.copy(profiles = profiles, activeProfile = updated) }
        return true
    }

    fun openSettings() {
        _uiState.update { it.copy(settingsOpen = true, message = null) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(settingsOpen = false, message = null) }
    }

    fun refresh() {
        val profile = _uiState.value.activeProfile ?: return
        if (profile.serverUrl.isBlank() || profile.jellyfinUserId.isBlank()) {
            _uiState.update {
                it.copy(imageToken = null, home = HomeData(loading = false, configured = false))
            }
            return
        }
        val token = tokenStore.load(profile.id)
        if (token.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    imageToken = null,
                    home = HomeData(
                        loading = false,
                        configured = true,
                        error = "Jellyfin session missing - reconnect in Settings",
                    ),
                )
            }
            return
        }
        _uiState.update { it.copy(imageToken = token, home = HomeData(loading = true, configured = true)) }
        viewModelScope.launch {
            val session = JellyfinSession(profile.serverUrl, profile.jellyfinUserId, token)
            val result = runCatching {
                coroutineScope {
                    val resume = async(Dispatchers.IO) { client.fetchResume(session) }
                    val latest = async(Dispatchers.IO) { client.fetchLatest(session) }
                    resume.await() to latest.await()
                }
            }
            result.onSuccess { pair ->
                _uiState.update { state ->
                    if (state.activeProfile?.id != profile.id) {
                        state
                    } else {
                        state.copy(
                            home = HomeData(
                                loading = false,
                                configured = true,
                                resume = pair.first,
                                latest = pair.second,
                            ),
                        )
                    }
                }
            }.onFailure { error ->
                _uiState.update { state ->
                    if (state.activeProfile?.id != profile.id) {
                        state
                    } else {
                        state.copy(
                            home = HomeData(
                                loading = false,
                                configured = true,
                                error = error.message ?: "Could not load Jellyfin library",
                            ),
                        )
                    }
                }
            }
        }
    }

    fun saveJellyfin(serverUrl: String, username: String, password: String) {
        val profile = _uiState.value.activeProfile ?: return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val session = client.authenticate(serverUrl, username, password).getOrElse { error ->
                _uiState.update {
                    it.copy(busy = false, message = "Login failed: ${error.message ?: "unknown error"}")
                }
                return@launch
            }
            if (!tokenStore.save(profile.id, session.accessToken)) {
                _uiState.update { it.copy(busy = false, message = "Could not store the Jellyfin token securely") }
                return@launch
            }
            val updated = profile.copy(
                serverUrl = session.serverUrl,
                username = username.trim(),
                jellyfinUserId = session.userId,
            )
            persistActiveProfile(updated)
            _uiState.update {
                it.copy(
                    busy = false,
                    message = "Connected to Jellyfin as ${username.trim()}",
                    imageToken = session.accessToken,
                )
            }
            refresh()
        }
    }

    fun createProfile(name: String, serverUrl: String, username: String, password: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            _uiState.update { it.copy(message = "Profile name is required") }
            return
        }
        if (_uiState.value.busy) return
        if (serverUrl.isBlank()) {
            val profile = BreezeProfile(id = UUID.randomUUID().toString(), name = cleanName)
            addAndActivateProfile(profile, "Created local profile '$cleanName'")
            return
        }
        if (username.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(message = "Enter server URL, username and password") }
            return
        }
        _uiState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val session = client.authenticate(serverUrl, username, password).getOrElse { error ->
                _uiState.update {
                    it.copy(busy = false, message = "Login failed: ${error.message ?: "unknown error"}")
                }
                return@launch
            }
            val id = UUID.randomUUID().toString()
            if (!tokenStore.save(id, session.accessToken)) {
                _uiState.update { it.copy(busy = false, message = "Could not store the Jellyfin token securely") }
                return@launch
            }
            val profile = BreezeProfile(
                id = id,
                name = cleanName,
                serverUrl = session.serverUrl,
                username = username.trim(),
                jellyfinUserId = session.userId,
            )
            _uiState.update { it.copy(busy = false) }
            addAndActivateProfile(profile, "Connected profile '$cleanName'")
        }
    }

    fun switchProfile(profileId: String) {
        val state = _uiState.value
        val profile = state.profiles.firstOrNull { it.id == profileId } ?: return
        profileStore.saveProfiles(state.profiles, profileId)
        _uiState.update {
            it.copy(activeProfile = profile, message = "Switched to ${profile.name}", home = HomeData())
        }
        refresh()
    }

    private fun persistActiveProfile(updated: BreezeProfile) {
        val state = _uiState.value
        val profiles = state.profiles.map { if (it.id == updated.id) updated else it }
        profileStore.saveProfiles(profiles, updated.id)
        _uiState.update { it.copy(profiles = profiles, activeProfile = updated) }
    }

    private fun addAndActivateProfile(profile: BreezeProfile, message: String) {
        val state = _uiState.value
        val profiles = state.profiles + profile
        profileStore.saveProfiles(profiles, profile.id)
        _uiState.update {
            it.copy(
                profiles = profiles,
                activeProfile = profile,
                message = message,
                imageToken = null,
                home = HomeData(),
            )
        }
        refresh()
    }

    fun launchApp(app: AppEntry): Boolean {
        val context = getApplication<Application>()
        return try {
            context.startActivity(app.intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchWholphin(item: MediaItem? = null): Boolean {
        val context = getApplication<Application>()
        if (item != null) {
            // Wholphin IntentService reads itemId/position from the intent data query and
            // handles its documented PLAYBACK action (manifest: scheme wholphin).
            val data = Uri.parse("wholphin://play").buildUpon()
                .appendQueryParameter("itemId", item.id)
                .apply { if (item.positionMs > 0L) appendQueryParameter("position", item.positionMs.toString()) }
                .build()
            val deepLink = Intent(WHOLPHIN_PLAYBACK_ACTION).apply {
                setPackage(WHOLPHIN_PACKAGE)
                this.data = data
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(deepLink)
                return true
            } catch (_: Exception) {
                // fall through to normal app launch
            }
        }
        val intent = context.packageManager.getLaunchIntentForPackage(WHOLPHIN_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun loadApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { queryApps() }
            _uiState.update { it.copy(apps = apps) }
        }
    }

    private fun queryApps(): List<AppEntry> {
        val context = getApplication<Application>()
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val seen = HashSet<String>()
        val out = ArrayList<AppEntry>()
        for (info in resolved) {
            val activity = info.activityInfo ?: continue
            val pkg = activity.packageName
            if (pkg == context.packageName) continue
            if (!seen.add(activity.name)) continue
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            val bitmap = try {
                info.loadIcon(pm).toBitmap(128, 128).copy(Bitmap.Config.ARGB_8888, false)
            } catch (_: Exception) {
                null
            }
            val launch = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                .setClassName(pkg, activity.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            out.add(AppEntry(label, pkg, bitmap, launch))
        }
        if (out.none { it.packageName == WHOLPHIN_PACKAGE }) {
            pm.getLaunchIntentForPackage(WHOLPHIN_PACKAGE)?.let { launchIntent ->
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val appInfo = pm.getApplicationInfo(WHOLPHIN_PACKAGE, 0)
                val label = appInfo.loadLabel(pm).toString()
                val bitmap = try {
                    appInfo.loadIcon(pm).toBitmap(128, 128).copy(Bitmap.Config.ARGB_8888, false)
                } catch (_: Exception) {
                    null
                }
                out.add(AppEntry(label, WHOLPHIN_PACKAGE, bitmap, launchIntent))
            }
        }
        return out.sortedWith(
            compareBy<AppEntry> {
                when (it.packageName) {
                    WHOLPHIN_PACKAGE -> 0
                    JELLYFIN_PACKAGE -> 1
                    else -> 2
                }
            }.thenBy { it.label.lowercase() },
        )
    }

    companion object {
        const val WHOLPHIN_PACKAGE = "com.github.damontecres.wholphin"
        const val WHOLPHIN_PLAYBACK_ACTION = "com.github.damontecres.wholphin.PLAYBACK"
        const val JELLYFIN_PACKAGE = "org.jellyfin.androidtv"
    }
}
