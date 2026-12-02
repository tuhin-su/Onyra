package io.github.tuhinsu.onyra.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF4FD8EB),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    secondary = Color(0xFFB1CBD0),
    tertiary = Color(0xFFBAC6EA),
    background = Color(0xFF0E1416),
    surface = Color(0xFF121A1C),
    error = Color(0xFFFFB4AB)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFF4A6267),
    tertiary = Color(0xFF525E7D),
    background = Color(0xFFF5FAFB),
    surface = Color(0xFFF5FAFB),
    error = Color(0xFFBA1A1A)
)

@Composable
fun QRMeshTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
