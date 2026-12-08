package dev.dvnvdx.androidiv.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.dvnvdx.androidiv.app.data.AppPreferences

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB74D),
    onPrimary = Color(0xFF2A1700),
    primaryContainer = Color(0xFF5B3A00),
    onPrimaryContainer = Color(0xFFFFDDB3),
    secondary = Color(0xFFA8C8FF),
    onSecondary = Color(0xFF002F65),
    tertiary = Color(0xFF93D5A8),
    background = Color(0xFF0B0E12),
    onBackground = Color(0xFFE4E8EE),
    surface = Color(0xFF121820),
    onSurface = Color(0xFFE4E8EE),
    surfaceVariant = Color(0xFF1D252E),
    onSurfaceVariant = Color(0xFFBAC4D0),
    outline = Color(0xFF44505D),
    error = Color(0xFFFFB4AB),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF9A4C00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDDB6),
    onPrimaryContainer = Color(0xFF301400),
    secondary = Color(0xFF2F5C94),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF2C6B45),
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF171C22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171C22),
    surfaceVariant = Color(0xFFE4E9F1),
    onSurfaceVariant = Color(0xFF424A55),
    outline = Color(0xFF737B87),
    error = Color(0xFFB3261E),
)

@Composable
fun AndroidIvTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) {
        AppPreferences.THEME_LIGHT -> false
        AppPreferences.THEME_DARK -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
