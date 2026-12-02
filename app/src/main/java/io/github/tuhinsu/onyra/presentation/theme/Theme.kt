package io.github.tuhinsu.onyra.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val OnyraPurple = Color(0xFF8B5CF6)
val OnyraPurpleDark = Color(0xFF5B21B6)
val OnyraTeal = Color(0xFF2DD4BF)
val OnyraOnlineGreen = Color(0xFF22C55E)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF9D7BFF),
    onPrimary = Color(0xFF1A083D),
    primaryContainer = Color(0xFF4C2889),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF003731),
    tertiary = Color(0xFF94A3B8),
    background = Color(0xFF0B1014),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF131B22),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1D2733),
    onSurfaceVariant = Color(0xFF9FB0C3),
    outline = Color(0xFF334155),
    error = Color(0xFFFF6B6B),
    errorContainer = Color(0xFF4C1D24),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF6D28D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF0D9488),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFDC2626)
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
