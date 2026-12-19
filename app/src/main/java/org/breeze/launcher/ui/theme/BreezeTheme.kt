package org.breeze.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

enum class BreezeThemeMode(val storageKey: String, val displayName: String) {
    GLASS_DARK("glass_dark", "Glass Dark"),
    AIRY_LIGHT("airy_light", "Airy Light"),
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun BreezeTheme(
    mode: BreezeThemeMode = BreezeThemeMode.GLASS_DARK,
    content: @Composable () -> Unit,
) {
    val scheme = if (mode == BreezeThemeMode.GLASS_DARK) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = scheme, content = content)
}
