package gr.erevos.calendar.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Emerald = Color(0xFF3DDC97)
val Amber = Color(0xFFFFB300)
val Danger = Color(0xFFFF6B6B)

private val DarkColors = darkColorScheme(
    primary = Emerald,
    onPrimary = Color(0xFF00281A),
    primaryContainer = Color(0xFF0F3D2C),
    onPrimaryContainer = Color(0xFFB7F5D8),
    secondary = Color(0xFF7FD1FF),
    onSecondary = Color(0xFF00283A),
    secondaryContainer = Color(0xFF12313F),
    onSecondaryContainer = Color(0xFFCDEBFF),
    tertiary = Color(0xFFFFB74D),
    onTertiary = Color(0xFF3A2400),
    tertiaryContainer = Color(0xFF4A3412),
    onTertiaryContainer = Color(0xFFFFDDB0),
    background = Color(0xFF0A0F0D),
    onBackground = Color(0xFFE3EEE8),
    surface = Color(0xFF0F1513),
    onSurface = Color(0xFFE3EEE8),
    surfaceVariant = Color(0xFF1A2420),
    onSurfaceVariant = Color(0xFFA3B5AD),
    surfaceContainerLowest = Color(0xFF0B100E),
    surfaceContainerLow = Color(0xFF111816),
    surfaceContainer = Color(0xFF141C19),
    surfaceContainerHigh = Color(0xFF1A2320),
    surfaceContainerHighest = Color(0xFF202B27),
    outline = Color(0xFF3B4A44),
    outlineVariant = Color(0xFF243029),
    error = Danger,
    onError = Color(0xFF3A0000),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B7A50),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F5D8),
    onPrimaryContainer = Color(0xFF002114),
    secondary = Color(0xFF00658D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC6E7FF),
    onSecondaryContainer = Color(0xFF001E2D),
    tertiary = Color(0xFF8A5100),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB8),
    onTertiaryContainer = Color(0xFF2C1600),
    background = Color(0xFFF4F8F6),
    onBackground = Color(0xFF151D1A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF151D1A),
    surfaceVariant = Color(0xFFDCE5E0),
    onSurfaceVariant = Color(0xFF404944),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FBF9),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFF4F1),
    surfaceContainerHighest = Color(0xFFE6EEEA),
    outline = Color(0xFF8A9690),
    outlineVariant = Color(0xFFD5DED9),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

@Composable
fun ErevosTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
