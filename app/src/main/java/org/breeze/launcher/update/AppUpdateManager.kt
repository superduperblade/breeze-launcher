package org.breeze.launcher.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class UpdateCheckResult(
    val packageName: String,
    val message: String,
    val updated: Boolean = false,
)

/**
 * Checks official GitHub Releases for the preinstalled media apps and installs
 * newer builds. Silent installs require the launcher to be a privileged system
 * app holding android.permission.INSTALL_PACKAGES (configured in Phase 6);
 * without that permission the PackageInstaller session reports failure and the
 * check attempts again later.
 */
class AppUpdateManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("breeze_app_updates", Context.MODE_PRIVATE)
    private val pm = context.packageManager

    suspend fun checkForUpdates(
        wholphin: Boolean,
        jellyfin: Boolean,
        force: Boolean = false,
    ): List<UpdateCheckResult> = withContext(Dispatchers.IO) {
        val results = ArrayList<UpdateCheckResult>()
        if (wholphin) results.add(checkOne(WHOLPHIN_SPEC, force))
        if (jellyfin) results.add(checkOne(JELLYFIN_SPEC, force))
        results
    }

    private fun checkOne(spec: UpdateSpec, force: Boolean): UpdateCheckResult {
        return try {
            val now = System.currentTimeMillis()
            val lastCheck = prefs.getLong("last_check_${spec.packageName}", 0L)
            if (!force && now - lastCheck < CHECK_INTERVAL_MS) {
                return UpdateCheckResult(spec.packageName, "Checked recently")
            }
            val installed = installedPackageInfo(spec.packageName)
                ?: return UpdateCheckResult(spec.packageName, "App not installed")
            val release = fetchLatestRelease(spec.repo)
            prefs.edit().putLong("last_check_${spec.packageName}", now).apply()

            val asset = selectAsset(spec, release) ?: return UpdateCheckResult(
                spec.packageName,
                "No compatible APK asset in ${release.tagName}",
            )
            if (release.tagName == prefs.getString("last_tag_${spec.packageName}", null)) {
                return UpdateCheckResult(spec.packageName, "Up to date (${release.tagName})")
            }

            val apk = downloadAsset(spec.packageName, asset)
                ?: return UpdateCheckResult(spec.packageName, "Download failed for ${release.tagName}")
            val archive = archivePackageInfo(apk)
            if (archive == null) {
                apk.delete()
                return UpdateCheckResult(spec.packageName, "Downloaded APK could not be parsed")
            }
            if (archive.packageName != spec.packageName) {
                apk.delete()
                return UpdateCheckResult(spec.packageName, "Release APK package mismatch")
            }
            if (archive.longVersionCode <= installed.longVersionCode) {
                prefs.edit().putString("last_tag_${spec.packageName}", release.tagName).apply()
                apk.delete()
                return UpdateCheckResult(spec.packageName, "Up to date (${release.tagName})")
            }

            val installedOk = installApk(spec.packageName, apk)
            if (installedOk) {
                prefs.edit().putString("last_tag_${spec.packageName}", release.tagName).apply()
                UpdateCheckResult(spec.packageName, "Updated to ${release.tagName}", updated = true)
            } else {
                UpdateCheckResult(spec.packageName, "Install of ${release.tagName} was not permitted")
            }
        } catch (error: Exception) {
            UpdateCheckResult(spec.packageName, "Update check failed: ${error.message ?: "error"}")
        }
    }

    private fun fetchLatestRelease(repo: String): ReleaseInfo {
        val conn = (URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "BreezeOS-Launcher/0.1.0")
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("GitHub API HTTP ${conn.responseCode}")
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(text)
            val tag = json.optString("tag_name")
            if (tag.isBlank()) throw IllegalStateException("GitHub release has no tag")
            val assets = ArrayList<ReleaseAsset>()
            val array = json.optJSONArray("assets")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val name = obj.optString("name")
                    val url = obj.optString("browser_download_url")
                    if (name.isBlank() || url.isBlank()) continue
                    assets.add(
                        ReleaseAsset(
                            name = name,
                            url = url,
                            size = obj.optLong("size", 0L),
                            digest = obj.optString("digest").takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }
            return ReleaseInfo(tag, assets)
        } finally {
            conn.disconnect()
        }
    }

    private fun selectAsset(spec: UpdateSpec, release: ReleaseInfo): ReleaseAsset? {
        spec.preferredAssetName?.let { preferred ->
            release.assets.firstOrNull { it.name == preferred }?.let { return it }
        }
        return release.assets.firstOrNull { spec.fallbackMatches(it.name) }
    }

    private fun downloadAsset(packageName: String, asset: ReleaseAsset): File? {
        val dir = File(context.cacheDir, "app_updates").apply { mkdirs() }
        val out = File(dir, "$packageName.apk")
        val tmp = File(dir, "$packageName.apk.part")
        tmp.delete()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(asset.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "BreezeOS-Launcher/0.1.0")
            }
            if (conn.responseCode !in 200..299) return null
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                    }
                }
            }
            val expected = asset.digest
            if (expected != null) {
                val actual = "sha256:" + digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(expected, ignoreCase = true)) {
                    tmp.delete()
                    return null
                }
            }
            out.delete()
            if (!tmp.renameTo(out)) {
                tmp.delete()
                return null
            }
            out
        } catch (_: Exception) {
            tmp.delete()
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun installApk(packageName: String, apk: File): Boolean {
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apk.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = try {
            installer.createSession(params)
        } catch (_: Exception) {
            apk.delete()
            return false
        }
        var session: PackageInstaller.Session? = null
        return try {
            session = installer.openSession(sessionId)
            session.openWrite("base.apk", 0L, apk.length()).use { output ->
                apk.inputStream().use { input -> input.copyTo(output) }
                session.fsync(output)
            }
            val statusAction = "${context.packageName}.APP_UPDATE_STATUS.$sessionId"
            val latch = CountDownLatch(1)
            var success = false
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context?, intent: Intent?) {
                    val status = intent?.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    success = status == PackageInstaller.STATUS_SUCCESS
                    latch.countDown()
                }
            }
            context.registerReceiver(receiver, IntentFilter(statusAction), Context.RECEIVER_NOT_EXPORTED)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(statusAction).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pendingIntent.intentSender)
            val finished = latch.await(45, TimeUnit.SECONDS)
            runCatching { context.unregisterReceiver(receiver) }
            finished && success
        } catch (_: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            false
        } finally {
            runCatching { session?.close() }
            apk.delete()
        }
    }

    private fun installedPackageInfo(packageName: String): PackageInfo? =
        try {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    private fun archivePackageInfo(apk: File): PackageInfo? =
        try {
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } catch (_: Exception) {
            null
        }

    private data class ReleaseAsset(
        val name: String,
        val url: String,
        val size: Long,
        val digest: String?,
    )

    private data class ReleaseInfo(
        val tagName: String,
        val assets: List<ReleaseAsset>,
    )

    private class UpdateSpec(
        val packageName: String,
        val repo: String,
        val preferredAssetName: String?,
        val fallbackMatches: (String) -> Boolean,
    )

    companion object {
        private const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L

        private val WHOLPHIN_SPEC = UpdateSpec(
            packageName = "com.github.damontecres.wholphin",
            repo = "damontecres/Wholphin",
            preferredAssetName = "Wholphin-arm64-v8a.apk",
            fallbackMatches = { name ->
                name.startsWith("Wholphin-default-release-") && name.endsWith("-arm64-v8a.apk")
            },
        )

        private val JELLYFIN_SPEC = UpdateSpec(
            packageName = "org.jellyfin.androidtv",
            repo = "jellyfin/jellyfin-androidtv",
            preferredAssetName = null,
            fallbackMatches = { name ->
                name.startsWith("jellyfin-androidtv-v") &&
                    name.endsWith("-release.apk") &&
                    !name.endsWith("-debug.apk")
            },
        )
    }
}
