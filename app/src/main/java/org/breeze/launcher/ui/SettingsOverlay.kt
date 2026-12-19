@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.breeze.launcher.LauncherUiState
import org.breeze.launcher.LauncherViewModel
import org.breeze.launcher.ui.theme.BreezePalette
import org.breeze.launcher.ui.theme.BreezeThemeMode

@Composable
fun SettingsOverlay(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
) {
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showAddProfile by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newServer by remember { mutableStateOf("") }
    var newUser by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    val initialProfileCount = remember { ui.profiles.size }
    val context = LocalContext.current
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.installUserApk(uri)
    }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { firstFocus.requestFocus() }
    }
    LaunchedEffect(ui.activeProfile?.id, ui.activeProfile?.serverUrl, ui.activeProfile?.username) {
        serverUrl = ui.activeProfile?.serverUrl.orEmpty()
        username = ui.activeProfile?.username.orEmpty()
        password = ""
    }
    LaunchedEffect(ui.profiles.size) {
        if (ui.profiles.size > initialProfileCount) {
            showAddProfile = false
            newName = ""
            newServer = ""
            newUser = ""
            newPass = ""
        }
    }

    val materialScheme = if (ui.themeMode == BreezeThemeMode.GLASS_DARK) {
        androidx.compose.material3.darkColorScheme()
    } else {
        androidx.compose.material3.lightColorScheme()
    }

    androidx.compose.material3.MaterialTheme(colorScheme = materialScheme) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.backgroundTop, palette.backgroundBottom)))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 56.dp, vertical = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    text = "Settings",
                    color = palette.textPrimary,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.weight(1f))
                Button(onClick = { viewModel.closeSettings() }) {
                    Text("Close")
                }
            }

            ui.message?.let { message ->
                val isError = message.startsWith("Login failed") ||
                    message.startsWith("Could not") ||
                    message.contains("required") ||
                    message.startsWith("Enter ")
                Text(
                    text = message,
                    color = if (isError) Color(0xFFFF9B9B) else palette.accent,
                    fontSize = 16.sp,
                )
            }

            SectionTitle("First-boot setup", palette)
            Text(
                text = if (ui.setupCompleted) {
                    "Setup is complete. You can revisit the Breeze setup wizard any time to change language, network, display, audio, Jellyfin or profile settings."
                } else {
                    "The Breeze setup wizard has not been completed yet."
                },
                color = palette.textSecondary,
                fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.openSetupWizard() }) {
                    Text(if (ui.setupCompleted) "Revisit setup wizard" else "Open setup wizard")
                }
            }

            SectionTitle("Appearance", palette)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BreezeThemeMode.entries.forEachIndexed { index, mode ->
                    Button(
                        onClick = { viewModel.setThemeMode(mode) },
                        modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    ) {
                        Text((if (ui.themeMode == mode) "\u2713 " else "") + mode.displayName)
                    }
                }
            }

            SectionTitle("App auto-update", palette)
            Text(
                text = "When enabled, Breeze OS checks the official GitHub Releases for these apps and installs newer versions automatically.",
                color = palette.textSecondary,
                fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.setAutoUpdateWholphin(!ui.autoUpdateWholphin) }) {
                    Text("Wholphin auto-update: ${if (ui.autoUpdateWholphin) "On" else "Off"}")
                }
                Button(onClick = { viewModel.setAutoUpdateJellyfin(!ui.autoUpdateJellyfin) }) {
                    Text("Jellyfin auto-update: ${if (ui.autoUpdateJellyfin) "On" else "Off"}")
                }
                Button(onClick = { viewModel.checkAppUpdatesNow() }) {
                    Text("Check now")
                }
            }

            SectionTitle("Ambient idle screen", palette)
            Text(
                text = "After 5 minutes without a button press on the home screen, Breeze shows a drifting clock and date display. Any remote or controller button wakes it.",
                color = palette.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.setAmbientIdleEnabled(!ui.ambientIdleEnabled) }) {
                    Text("Ambient idle screen: ${if (ui.ambientIdleEnabled) "On" else "Off"}")
                }
            }

            SectionTitle("Sideloading", palette)
            Text(
                text = "Allow installing APKs from outside Google Play. The first-boot setup wizard can set this too; changing it here keeps your preference for the built-in installer.",
                color = palette.textSecondary,
                fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.setSideloadingEnabled(!ui.sideloadingEnabled) }) {
                    Text("Non-Play APK installs: ${if (ui.sideloadingEnabled) "On" else "Off"}")
                }
                Button(onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (_: Exception) {
                        Toast.makeText(
                            context,
                            "Unknown-sources settings screen is not available",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }) {
                    Text("Open unknown-sources settings")
                }
                Button(onClick = {
                    if (!ui.sideloadingEnabled) {
                        Toast.makeText(context, "Turn sideloading on first", Toast.LENGTH_SHORT).show()
                    } else {
                        runCatching {
                            apkPicker.launch(arrayOf("application/vnd.android.package-archive"))
                        }.onFailure {
                            Toast.makeText(context, "APK file picker is not available", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Text(if (ui.busy) "Installing..." else "Install APK file")
                }
            }

            SectionTitle("Phone web remote", palette)
            Text(
                text = ui.webRemoteUrl?.let { url ->
                    "Open $url in a phone browser on the same Wi-Fi network to control Breeze (D-pad, OK, Back, Home, playback and volume)."
                } ?: "Phone web remote is not running.",
                color = palette.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            ui.webRemoteError?.let { error ->
                Text(text = error, color = Color(0xFFFF9B9B), fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.restartWebRemote() }) {
                    Text("Restart web remote")
                }
            }

            SectionTitle("Profiles", palette)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.profiles.forEach { profile ->
                    Button(onClick = { viewModel.switchProfile(profile.id) }) {
                        val active = ui.activeProfile?.id == profile.id
                        val account = if (profile.jellyfinUserId.isNotBlank()) profile.username else "local"
                        Text((if (active) "\u2713 " else "") + "${profile.name} \u00B7 $account")
                    }
                }
                Button(onClick = { showAddProfile = !showAddProfile }) {
                    Text(if (showAddProfile) "Cancel add profile" else "Add profile")
                }
            }

            if (showAddProfile) {
                SettingsField(newName, { newName = it }, "Profile name")
                SettingsField(newServer, { newServer = it }, "Jellyfin server URL (blank = local-only profile)")
                SettingsField(newUser, { newUser = it }, "Jellyfin username")
                SettingsField(newPass, { newPass = it }, "Jellyfin password", password = true)
                Button(onClick = { viewModel.createProfile(newName, newServer, newUser, newPass) }) {
                    Text(if (ui.busy) "Working..." else "Create profile")
                }
            }

            SectionTitle("Jellyfin \u2014 ${ui.activeProfile?.name ?: "profile"}", palette)
            val connected = ui.activeProfile?.jellyfinUserId?.isNotBlank() == true
            Text(
                text = if (connected) {
                    "Connected as ${ui.activeProfile?.username} @ ${ui.activeProfile?.serverUrl}"
                } else {
                    "Not connected. Enter your Jellyfin server details to load Continue Watching and Latest Additions."
                },
                color = palette.textSecondary,
                fontSize = 14.sp,
            )
            SettingsField(serverUrl, { serverUrl = it }, "Server URL (e.g. http://192.168.1.50:8096)")
            SettingsField(username, { username = it }, "Username")
            SettingsField(password, { password = it }, "Password", password = true)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.saveJellyfin(serverUrl, username, password) }) {
                    Text(if (ui.busy) "Connecting..." else "Connect / Save")
                }
                Button(onClick = { viewModel.refresh() }) {
                    Text("Refresh library")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Breeze OS launcher 0.1.0 \u2014 implemented, untested",
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, palette: BreezePalette) {
    Text(
        text = text,
        color = palette.textSecondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun SettingsField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { M3Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(0.78f),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (password) {
            KeyboardOptions(keyboardType = KeyboardType.Password)
        } else {
            KeyboardOptions.Default
        },
    )
}
