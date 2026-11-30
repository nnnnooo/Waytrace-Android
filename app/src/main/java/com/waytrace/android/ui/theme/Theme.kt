package com.waytrace.android.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val WayBlue = Color(0xFF1D6FE0)
val WayBlueDark = Color(0xFF6FA8FF)
val WayGreen = Color(0xFF34C759)
val WayOrange = Color(0xFFFF9500)
val WayPurple = Color(0xFFAF52DE)
val WayTeal = Color(0xFF30B0C7)
val WayRed = Color(0xFFFF3B30)

private val LightScheme = lightColorScheme(
    primary = WayBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF),
    onPrimaryContainer = Color(0xFF001B3D),
    secondary = WayTeal,
    onSecondary = Color.White,
    tertiary = WayPurple,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF1C1C1E),
    surface = Color.White,
    onSurface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFFE9EBF0),
    onSurfaceVariant = Color(0xFF6C6C70),
    outline = Color(0xFFD1D5DE)
)

private val DarkScheme = darkColorScheme(
    primary = WayBlueDark,
    onPrimary = Color(0xFF002A5E),
    primaryContainer = Color(0xFF1B3E70),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = WayTeal,
    onSecondary = Color(0xFF00363F),
    tertiary = WayPurple,
    background = Color(0xFF000000),
    onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFAEAEB2),
    outline = Color(0xFF3A3A3C)
)

@Composable
fun WaytraceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkScheme else LightScheme
    val view = LocalView.current
    val context = LocalContext.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
