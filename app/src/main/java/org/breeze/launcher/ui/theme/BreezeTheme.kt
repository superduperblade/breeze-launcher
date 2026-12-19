package org.breeze.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

enum class BreezeThemeMode(val storageKey: String, val displayName: String) {
    GLASS_DARK("glass_dark", "Glass Dark"),
    AIRY_LIGHT("airy_light", "Airy Light");

    companion object {
        fun fromKey(key: String?): BreezeThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: GLASS_DARK
    }
}

data class BreezePalette(
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val surface: Color,
    val cardPlaceholderStart: Color,
    val cardPlaceholderEnd: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val scrim: Color,
)

fun paletteFor(mode: BreezeThemeMode): BreezePalette = when (mode) {
    BreezeThemeMode.GLASS_DARK -> BreezePalette(
        backgroundTop = Color(0xFF111927),
        backgroundBottom = Color(0xFF05070C),
        surface = Color(0xCC162235),
        cardPlaceholderStart = Color(0xFF243B57),
        cardPlaceholderEnd = Color(0xFF111C2B),
        textPrimary = Color(0xFFF5F9FF),
        textSecondary = Color(0xFFB9C7DA),
        accent = Color(0xFF7FD7FF),
        scrim = Color(0xFF05070C),
    )
    BreezeThemeMode.AIRY_LIGHT -> BreezePalette(
        backgroundTop = Color(0xFFF4F7FC),
        backgroundBottom = Color(0xFFDCE5F2),
        surface = Color(0xE6FFFFFF),
        cardPlaceholderStart = Color(0xFFD5E2F2),
        cardPlaceholderEnd = Color(0xFFBFD0E6),
        textPrimary = Color(0xFF0D1A2B),
        textSecondary = Color(0xFF44556B),
        accent = Color(0xFF0B6E99),
        scrim = Color(0xFFE8EEF7),
    )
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
