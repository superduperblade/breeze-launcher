@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui.setup

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.breeze.launcher.LauncherUiState
import org.breeze.launcher.LauncherViewModel
import org.breeze.launcher.ui.theme.BreezePalette
import java.util.Locale

private enum class SetupStep(
    val title: String,
    val description: String,
    val optional: Boolean,
) {
    LANGUAGE(
        "Language, region and time zone",
        "Choose the language and region for Breeze OS, and confirm your time zone. Everything can be changed again later in Settings.",
        optional = true,
    ),
    WIFI(
        "Connect to Wi-Fi",
        "Pick your Wi-Fi network and enter the password with the on-screen keyboard. You can skip this and connect later in Settings.",
        optional = true,
    ),
    BLUETOOTH(
        "Bluetooth remote and accessories",
        "Breeze automatically searches for nearby remotes, keyboards, headphones and controllers. Pairing works even before any input device is connected.",
        optional = true,
    ),
    DISPLAY(
        "Display",
        "Choose your preferred resolution and refresh rate, and adjust scaling for your TV. Breeze defaults to 1080p output.",
        optional = true,
    ),
    AUDIO(
        "Audio output",
        "Choose where Breeze sends TV and movie sound. HDMI is the default when available.",
        optional = true,
    ),
    APPS(
        "Apps and sideloading",
        "Configure non-Play APK installs and automatic updates for Wholphin and the official Jellyfin TV app.",
        optional = true,
    ),
    JELLYFIN(
        "Jellyfin (optional)",
        "Connect your Jellyfin server to see Continue Watching and Latest Additions on the Breeze home screen. Wholphin and Jellyfin are already preinstalled.",
        optional = true,
    ),
    PROFILE(
        "Viewer profile",
        "Give this Breeze profile a name for the home screen. You can add more profiles later in Settings.",
        optional = true,
    ),
    CONFIRM(
        "Review and finish",
        "Check your choices below. Use Back to change any step, or finish to enter the Breeze home screen.",
        optional = false,
    ),
}

private data class LanguageOption(val tag: String, val label: String)

private val LANGUAGES = listOf(
    LanguageOption("en-US", "English (United States)"),
    LanguageOption("en-GB", "English (United Kingdom)"),
    LanguageOption("es-ES", "Espa\u00F1ol (Espa\u00F1a)"),
    LanguageOption("fr-FR", "Fran\u00E7ais (France)"),
    LanguageOption("de-DE", "Deutsch (Deutschland)"),
    LanguageOption("it-IT", "Italiano (Italia)"),
    LanguageOption("pt-BR", "Portugu\u00EAs (Brasil)"),
    LanguageOption("ja-JP", "\u65E5\u672C\u8A9E (\u65E5\u672C)"),
    LanguageOption("ko-KR", "\uD55C\uAD6D\uC5B4 (\uB300\uD55C\uBBFC\uAD6D)"),
    LanguageOption("zh-CN", "\u4E2D\u6587 (\u4E2D\u56FD)"),
)

private val TIME_ZONES = listOf(
    "UTC",
    "Europe/London",
    "Europe/Dublin",
    "Europe/Paris",
    "Europe/Berlin",
    "Europe/Madrid",
    "Europe/Rome",
    "Europe/Amsterdam",
    "Europe/Stockholm",
    "America/New_York",
    "America/Chicago",
    "America/Denver",
    "America/Los_Angeles",
    "America/Toronto",
    "America/Sao_Paulo",
    "Asia/Tokyo",
    "Asia/Seoul",
    "Asia/Shanghai",
    "Asia/Kolkata",
    "Australia/Sydney",
    "Pacific/Auckland",
)

private val DEFAULT_TIME_ZONE = java.util.TimeZone.getDefault().id

private fun languageLabel(tag: String): String =
    LANGUAGES.firstOrNull { it.tag == tag }?.label
        ?: runCatching { Locale.forLanguageTag(tag).getDisplayName(Locale.ENGLISH) }.getOrNull()
        ?: tag

private fun displayModeLabel(mode: String): String {
    if (mode == "auto") return "Auto (1080p default)"
    val parts = mode.split("@")
    val resolution = parts.getOrNull(0)?.replace("x", " \u00D7 ") ?: mode
    val hz = parts.getOrNull(1)?.let { "${it} Hz" } ?: ""
    return "$resolution \u00B7 $hz".trim()
}

private fun displayScaleLabel(scale: Float): String = when {
    scale >= 0.99f -> "100% (no overscan)"
    scale >= 0.94f -> "95% (small overscan margin)"
    else -> "90% (large overscan margin)"
}

private fun audioTypeLabel(type: Int): String = when (type) {
    AudioDeviceInfo.TYPE_HDMI -> "HDMI"
    AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
    AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "Built-in speaker (safe)"
    AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio"
    AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth audio"
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth headset"
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
    AudioDeviceInfo.TYPE_LINE_ANALOG -> "Line out"
    AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital line out"
    AudioDeviceInfo.TYPE_AUX_LINE -> "AUX"
    AudioDeviceInfo.TYPE_DOCK -> "Dock"
    AudioDeviceInfo.TYPE_IP -> "Network audio"
    else -> "Audio output (type $type)"
}

@Composable
fun SetupWizardScreen(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
) {
    var stepIndex by remember { mutableStateOf(0) }
    var keyboardRequest by remember { mutableStateOf<KeyboardRequest?>(null) }
    val steps = SetupStep.entries
    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]

    fun requestKeyboard(request: KeyboardRequest) {
        keyboardRequest = request
    }

    BackHandler(enabled = keyboardRequest != null) {
        val request = keyboardRequest
        keyboardRequest = null
        request?.onCancel?.invoke()
    }
    BackHandler(enabled = keyboardRequest == null) {
        when {
            stepIndex > 0 -> stepIndex--
            ui.setupCompleted -> viewModel.closeSetupWizard()
            else -> Unit
        }
    }

    val activeKeyboard = keyboardRequest
    if (activeKeyboard != null) {
        TvOnScreenKeyboard(
            request = activeKeyboard.copy(
                onSubmit = { value ->
                    keyboardRequest = null
                    activeKeyboard.onSubmit(value)
                },
                onCancel = {
                    keyboardRequest = null
                    activeKeyboard.onCancel()
                },
            ),
            palette = palette,
        )
        return
    }

    val firstFocus = remember(stepIndex) { FocusRequester() }
    LaunchedEffect(stepIndex) {
        if (step != SetupStep.WIFI && step != SetupStep.BLUETOOTH) {
            delay(140)
            runCatching { firstFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.backgroundTop, palette.backgroundBottom))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "BREEZE OS SETUP",
                    color = palette.accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Step ${stepIndex + 1} of ${steps.size}",
                    color = palette.textSecondary,
                    fontSize = 14.sp,
                )
                Spacer(modifier = Modifier.weight(1f))
                Button(onClick = { viewModel.skipSetup() }) {
                    Text("Skip setup")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                steps.forEachIndexed { index, _ ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .background(
                                if (index <= stepIndex) palette.accent else palette.surface,
                            ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = step.title,
                color = palette.textPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = step.description,
                color = palette.textSecondary,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
            ui.message?.let { message ->
                Text(
                    text = message,
                    color = if (message.contains("fail", ignoreCase = true) || message.contains("Could not", ignoreCase = true)) {
                        Color(0xFFFF9B9B)
                    } else {
                        palette.accent
                    },
                    fontSize = 14.sp,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 6.dp),
            ) {
                when (step) {
                    SetupStep.LANGUAGE -> LanguageStep(ui, palette, viewModel, firstFocus)
                    SetupStep.WIFI -> WifiSetupStep(ui, palette, viewModel, ::requestKeyboard)
                    SetupStep.BLUETOOTH -> BluetoothSetupStep(ui, palette, viewModel)
                    SetupStep.DISPLAY -> DisplayStep(ui, palette, viewModel, firstFocus)
                    SetupStep.AUDIO -> AudioStep(ui, palette, viewModel, firstFocus)
                    SetupStep.APPS -> AppsStep(ui, palette, viewModel, firstFocus)
                    SetupStep.JELLYFIN -> JellyfinStep(ui, palette, viewModel, firstFocus, ::requestKeyboard)
                    SetupStep.PROFILE -> ProfileStep(ui, palette, viewModel, firstFocus, ::requestKeyboard)
                    SetupStep.CONFIRM -> ConfirmStep(ui, palette)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (stepIndex > 0) {
                    Button(onClick = { stepIndex-- }) {
                        Text("Back")
                    }
                }
                if (step.optional) {
                    Button(onClick = { if (stepIndex < steps.lastIndex) stepIndex++ }) {
                        Text("Skip this step")
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (step == SetupStep.CONFIRM) {
                    Button(
                        onClick = { viewModel.completeSetup(skipped = false) },
                        modifier = Modifier.focusRequester(firstFocus),
                    ) {
                        Text("Finish setup")
                    }
                } else {
                    Button(onClick = { if (stepIndex < steps.lastIndex) stepIndex++ }) {
                        Text("Continue")
                    }
                }
            }
            Text(
                text = "D-pad: move focus \u00B7 OK/Enter: select \u00B7 Back: previous step",
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun LanguageStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    firstFocus: FocusRequester,
) {
    val currentTimezone = ui.setupTimezone.ifBlank { DEFAULT_TIME_ZONE }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Language and region: ${languageLabel(ui.setupLanguageTag)}",
            color = palette.accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        LANGUAGES.forEach { option ->
            val selected = option.tag == ui.setupLanguageTag
            Button(
                onClick = { viewModel.setSetupLanguageTag(option.tag) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (selected) Modifier.focusRequester(firstFocus) else Modifier),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = (if (selected) "\u2713 " else "") + option.label,
                        fontSize = 17.sp,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Time zone: $currentTimezone",
            color = palette.accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        TIME_ZONES.forEach { zone ->
            val selected = zone == currentTimezone
            Button(
                onClick = { viewModel.setSetupTimezone(zone) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = (if (selected) "\u2713 " else "") + zone,
                        fontSize = 17.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DisplayStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    firstFocus: FocusRequester,
) {
    val context = LocalContext.current
    val display = remember {
        runCatching {
            context.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
    }
    val currentMode = remember {
        runCatching { display?.mode }.getOrNull()
    }
    val modes = remember {
        val raw = runCatching { display?.supportedModes?.toList().orEmpty() }.getOrNull().orEmpty()
        raw.distinctBy { mode ->
            "${mode.physicalWidth}x${mode.physicalHeight}@${mode.refreshRate.toInt()}"
        }.sortedWith(
            compareByDescending<Display.Mode> { it.physicalWidth * it.physicalHeight }
                .thenByDescending { it.refreshRate },
        )
    }
    val modeKeys = buildList {
        add("auto")
        modes.forEach { mode ->
            add(
                "${mode.physicalWidth}x${mode.physicalHeight}@${mode.refreshRate.toInt()}",
            )
        }
    }
    val scaleOptions = listOf(1f to displayScaleLabel(1f), 0.95f to displayScaleLabel(0.95f), 0.9f to displayScaleLabel(0.9f))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val detected = currentMode?.let {
            "Detected current mode: ${it.physicalWidth} \u00D7 ${it.physicalHeight} at ${"%.2f".format(it.refreshRate)} Hz"
        } ?: "Could not read the current display mode from this device"
        Text(text = detected, color = palette.textSecondary, fontSize = 14.sp)
        Text(
            text = "Resolution and refresh rate: ${displayModeLabel(ui.setupDisplayMode)}",
            color = palette.accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        modeKeys.forEach { key ->
            val selected = key == ui.setupDisplayMode
            Button(
                onClick = { viewModel.setSetupDisplayMode(key) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (selected || (ui.setupDisplayMode == "auto" && key == "auto")) {
                            Modifier.focusRequester(firstFocus)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Text(
                    text = (if (selected) "\u2713 " else "") + displayModeLabel(key),
                    fontSize = 17.sp,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Scaling for TV overscan: ${displayScaleLabel(ui.setupDisplayScale)}",
            color = palette.accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        scaleOptions.forEach { pair ->
            val (scale, label) = pair
            val selected = kotlin.math.abs(scale - ui.setupDisplayScale) < 0.01f
            Button(
                onClick = { viewModel.setSetupDisplayScale(scale) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = (if (selected) "\u2713 " else "") + label, fontSize = 17.sp)
            }
        }
        Text(
            text = "Display preferences are stored in Breeze settings; the privileged display service applies them at boot. Default is 1080p.",
            color = palette.textSecondary,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun AudioStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    firstFocus: FocusRequester,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val outputs = remember {
        runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList().orEmpty()
        }.getOrNull().orEmpty()
    }
    val options = buildList {
        add("auto" to "Auto (system default, HDMI preferred)")
        outputs.forEach { device ->
            val product = runCatching { device.productName }.getOrNull()
            val label = audioTypeLabel(device.type) +
                if (!product.isNullOrBlank()) " \u00B7 $product" else ""
            add(device.id.toString() to "$label (id ${device.id})")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val selectedLabel = options.firstOrNull { it.first == ui.setupAudioOutput }?.second
            ?: "Auto (system default, HDMI preferred)"
        Text(
            text = "Selected output: $selectedLabel",
            color = palette.accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        options.forEach { (key, label) ->
            val selected = key == ui.setupAudioOutput
            Button(
                onClick = { viewModel.setSetupAudioOutput(key) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (selected || (ui.setupAudioOutput == "auto" && key == "auto")) {
                            Modifier.focusRequester(firstFocus)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Text(text = (if (selected) "\u2713 " else "") + label, fontSize = 17.sp)
            }
        }
        Text(
            text = "Detected ${outputs.size} audio output(s). Your preference is saved for Breeze's audio routing service (privileged apply is wired in a later phase).",
            color = palette.textSecondary,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun AppsStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    firstFocus: FocusRequester,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Non-Play APK installs (sideloading): ${if (ui.sideloadingEnabled) "On" else "Off"}",
            color = palette.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
        Button(
            onClick = { viewModel.setSideloadingEnabled(!ui.sideloadingEnabled) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocus),
        ) {
            Text(
                text = if (ui.sideloadingEnabled) {
                    "Turn sideloading OFF"
                } else {
                    "Turn sideloading ON"
                },
                fontSize = 17.sp,
            )
        }
        Text(
            text = "When enabled, APKs downloaded from a browser, USB drive or file manager can be installed outside Google Play. This can be changed any time in Settings > Sideloading.",
            color = palette.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Automatic app updates",
            color = palette.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
        Button(
            onClick = { viewModel.setAutoUpdateWholphin(!ui.autoUpdateWholphin) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Wholphin auto-update: ${if (ui.autoUpdateWholphin) "On" else "Off"}", fontSize = 17.sp)
        }
        Button(
            onClick = { viewModel.setAutoUpdateJellyfin(!ui.autoUpdateJellyfin) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Jellyfin auto-update: ${if (ui.autoUpdateJellyfin) "On" else "Off"}", fontSize = 17.sp)
        }
        Text(
            text = "Breeze checks the official GitHub Releases feeds and installs newer versions automatically when enabled.",
            color = palette.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun JellyfinStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    firstFocus: FocusRequester,
    requestKeyboard: (KeyboardRequest) -> Unit,
) {
    val profile = ui.activeProfile
    var serverUrl by remember { mutableStateOf(profile?.serverUrl.orEmpty()) }
    var username by remember { mutableStateOf(profile?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var localStatus by remember { mutableStateOf<String?>(null) }
    val connected = profile?.jellyfinUserId?.isNotBlank() == true

    LaunchedEffect(profile?.serverUrl, profile?.username, profile?.jellyfinUserId) {
        serverUrl = profile?.serverUrl.orEmpty()
        username = profile?.username.orEmpty()
        if (profile?.jellyfinUserId?.isNotBlank() == true) password = ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (connected) {
                "Connected as ${profile?.username} at ${profile?.serverUrl}"
            } else {
                "Not connected yet. Enter your Jellyfin server details below or skip this step."
            },
            color = if (connected) palette.accent else palette.textSecondary,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        )
        Button(
            onClick = {
                requestKeyboard(
                    KeyboardRequest(
                        title = "Jellyfin server URL",
                        hint = "For example http://192.168.1.50:8096",
                        initial = serverUrl,
                        onSubmit = { serverUrl = it.trim() },
                        onCancel = {},
                    ),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocus),
        ) {
            Text(
                text = "Server URL: ${if (serverUrl.isBlank()) "Not set" else serverUrl}",
                fontSize = 17.sp,
            )
        }
        Button(
            onClick = {
                requestKeyboard(
                    KeyboardRequest(
                        title = "Jellyfin username",
                        initial = username,
                        onSubmit = { username = it.trim() },
                        onCancel = {},
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Username: ${if (username.isBlank()) "Not set" else username}",
                fontSize = 17.sp,
            )
        }
        Button(
            onClick = {
                requestKeyboard(
                    KeyboardRequest(
                        title = "Jellyfin password",
                        hint = "Entered with the on-screen keyboard; not shown on screen.",
                        initial = password,
                        secret = true,
                        onSubmit = { password = it },
                        onCancel = {},
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Password: ${if (password.isBlank()) "Not set" else "Set"}",
                fontSize = 17.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                localStatus = when {
                    serverUrl.isBlank() -> "Enter the Jellyfin server URL first"
                    username.isBlank() -> "Enter your Jellyfin username first"
                    password.isBlank() -> "Enter your Jellyfin password first"
                    else -> null
                }
                if (localStatus == null) {
                    viewModel.saveJellyfin(serverUrl, username, password)
                }
            }) {
                Text(if (ui.busy) "Connecting..." else "Connect to Jellyfin")
            }
        }
        localStatus?.let {
            Text(text = it, color = Color(0xFFFF9B9B), fontSize = 15.sp)
        }
        if (ui.busy) {
            Text(text = "Talking to the Jellyfin server...", color = palette.textSecondary, fontSize = 14.sp)
        }
        Text(
            text = "Wholphin is the primary player and opens from home-screen cards; the official Jellyfin TV app is also preinstalled in the Apps row.",
            color = palette.textSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

@Composable
private fun ProfileStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    firstFocus: FocusRequester,
    requestKeyboard: (KeyboardRequest) -> Unit,
) {
    val active = ui.activeProfile
    var name by remember { mutableStateOf(active?.name ?: "Home") }
    var localStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(active?.name) {
        active?.name?.let { name = it }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Viewer profile name: $name",
            color = palette.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
        Button(
            onClick = {
                requestKeyboard(
                    KeyboardRequest(
                        title = "Viewer profile name",
                        hint = "This name appears on the Breeze top bar and can be changed later in Settings.",
                        initial = name,
                        onSubmit = { value ->
                            val clean = value.trim().ifBlank { "Home" }
                            name = clean
                            if (!viewModel.renameActiveProfile(clean)) {
                                localStatus = "Profile name could not be saved"
                            } else {
                                localStatus = null
                            }
                        },
                        onCancel = {},
                    ),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocus),
        ) {
            Text("Change profile name", fontSize = 17.sp)
        }
        localStatus?.let { Text(it, color = Color(0xFFFF9B9B), fontSize = 15.sp) }
        Text(
            text = "Breeze profile: ${active?.name ?: "Home"} \u00B7 " +
                if (active?.jellyfinUserId?.isNotBlank() == true) "Jellyfin connected" else "local profile",
            color = palette.textSecondary,
            fontSize = 15.sp,
        )
        Text(
            text = "You can add and switch viewer profiles in Settings > Profiles after setup.",
            color = palette.textSecondary,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun ConfirmStep(
    ui: LauncherUiState,
    palette: BreezePalette,
) {
    val display = displayModeLabel(ui.setupDisplayMode) + " \u00B7 " + displayScaleLabel(ui.setupDisplayScale)
    val audio = ui.setupAudioOutput.takeIf { it != "auto" }?.let { id ->
        "Output id $id (saved preference)"
    } ?: "Auto (HDMI default)"
    val jellyfin = ui.activeProfile?.takeIf { it.jellyfinUserId.isNotBlank() }?.let {
        "Connected as ${it.username} @ ${it.serverUrl}"
    } ?: "Not connected (optional)"
    val rows = listOf(
        "Language and region" to languageLabel(ui.setupLanguageTag),
        "Time zone" to ui.setupTimezone.ifBlank { DEFAULT_TIME_ZONE },
        "Wi-Fi" to ui.setupWifiSsid.ifBlank { "Not configured (can set later in Settings)" },
        "Bluetooth" to ui.setupBluetoothDevice.ifBlank { "Not paired (can pair later)" },
        "Display" to display,
        "Audio" to audio,
        "Sideloading" to if (ui.sideloadingEnabled) "On (non-Play APK installs allowed)" else "Off",
        "App auto-update" to "Wholphin ${if (ui.autoUpdateWholphin) "On" else "Off"} \u00B7 Jellyfin ${if (ui.autoUpdateJellyfin) "On" else "Off"}",
        "Jellyfin" to jellyfin,
        "Profile" to (ui.activeProfile?.name ?: "Home"),
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEach { (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        palette.surface,
                        androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    color = palette.textSecondary,
                    fontSize = 14.sp,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = value,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
