package com.spdev22.extracontacts.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.spdev22.extracontacts.data.ThemeMode

/** Extra accent colours the Material scheme does not carry. */
data class Palette(
    val bg: Color,
    val surface: Color,
    val surfaceHi: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val onSurface: Color,
    val textDim: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentDim: Color,
    val green: Color,
    val blue: Color,
    val purple: Color,
    val red: Color
)

/** Bright White — the "day" theme. */
val LightPalette = Palette(
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFF4F4F6),
    surfaceHi = Color(0xFFECECEF),
    surfaceVariant = Color(0xFFE6E6EA),
    outline = Color(0xFFD8D8DE),
    onSurface = Color(0xFF121216),
    textDim = Color(0xFF6C6C74),
    accent = Color(0xFFF2711C),
    accentSoft = Color(0xFFB4530F),
    accentDim = Color(0xFFFFE7D6),
    green = Color(0xFF128C4A),
    blue = Color(0xFF2563EB),
    purple = Color(0xFF7C3AED),
    red = Color(0xFFDC2626)
)

/** Dark Black — the "night" theme. */
val DarkPalette = Palette(
    bg = Color(0xFF000000),
    surface = Color(0xFF121212),
    surfaceHi = Color(0xFF1C1C1C),
    surfaceVariant = Color(0xFF242424),
    outline = Color(0xFF3A3A3A),
    onSurface = Color(0xFFEDEDED),
    textDim = Color(0xFF9E9E9E),
    accent = Color(0xFFF2711C),
    accentSoft = Color(0xFFF6B483),
    accentDim = Color(0xFF5A3216),
    green = Color(0xFF25D366),
    blue = Color(0xFF3B82F6),
    purple = Color(0xFF7C4DFF),
    red = Color(0xFFF87171)
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

private fun scheme(p: Palette, dark: Boolean) = if (dark) darkColorScheme(
    primary = p.accent, onPrimary = Color.White,
    primaryContainer = p.accentDim, onPrimaryContainer = p.accentSoft,
    secondary = p.blue, onSecondary = Color.White,
    background = p.bg, onBackground = p.onSurface,
    surface = p.surface, onSurface = p.onSurface,
    surfaceVariant = p.surfaceVariant, onSurfaceVariant = p.textDim,
    outline = p.outline, error = p.red
) else lightColorScheme(
    primary = p.accent, onPrimary = Color.White,
    primaryContainer = p.accentDim, onPrimaryContainer = p.accentSoft,
    secondary = p.blue, onSecondary = Color.White,
    background = p.bg, onBackground = p.onSurface,
    surface = p.surface, onSurface = p.onSurface,
    surfaceVariant = p.surfaceVariant, onSurfaceVariant = p.textDim,
    outline = p.outline, error = p.red
)

@Composable
fun ExtraContactsTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    ExtraContactsTheme(dark = dark, content = content)
}

@Composable
fun ExtraContactsTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme(palette, dark), content = content)
    }
}
