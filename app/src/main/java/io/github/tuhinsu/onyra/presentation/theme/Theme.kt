package io.github.tuhinsu.onyra.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

val OnyraPurple = Color(0xFF7C3AED)
val OnyraPurpleLight = Color(0xFF9D7BFF)
val OnyraTeal = Color(0xFF14B8A6)
val OnyraAmber = Color(0xFFF59E0B)
val OnyraRose = Color(0xFFF43F5E)
val OnyraOnlineGreen = Color(0xFF22C55E)
val OnyraGradientStart = Color(0xFF7C3AED)
val OnyraGradientEnd = Color(0xFF0D9488)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF9D7BFF),
    onPrimary = Color(0xFF1A083D),
    primaryContainer = Color(0xFF4C2889),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF115E59),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF090D12),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF121923),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1B2634),
    onSurfaceVariant = Color(0xFFA3B3C6),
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
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE8ECF4),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

@Composable
fun QRMeshTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
