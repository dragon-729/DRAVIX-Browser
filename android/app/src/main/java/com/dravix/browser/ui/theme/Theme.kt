package com.dravix.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Palette taken from the DRAVIX logo: near-black violet surfaces with a violet accent (dark),
// soft lavender-white surfaces with a deep violet accent (light).
private val DarkScheme = darkColorScheme(
    primary = Color(0xFFB267FF), onPrimary = Color(0xFF1B0A33),
    secondary = Color(0xFF7B6CFF), onSecondary = Color.White,
    background = Color(0xFF0B0A10), onBackground = Color(0xFFEFEAF7),
    surface = Color(0xFF14121C), onSurface = Color(0xFFEFEAF7),
    surfaceVariant = Color(0xFF1E1B2B), onSurfaceVariant = Color(0xFFB5AECB),
    outline = Color(0xFF4A4466),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF6D28D9), onPrimary = Color.White,
    secondary = Color(0xFF4F46E5), onSecondary = Color.White,
    background = Color(0xFFF6F4FB), onBackground = Color(0xFF17141F),
    surface = Color.White, onSurface = Color(0xFF17141F),
    surfaceVariant = Color(0xFFE9E4F5), onSurfaceVariant = Color(0xFF574F70),
    outline = Color(0xFFB8B0D0),
)

@Composable
fun DravixTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}
