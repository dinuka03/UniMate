package com.unimate.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val HeaderGreen = Color(0xFF084D34)
val HeaderGreenLight = Color(0xFF126442)

private val LightColors = lightColorScheme(
    primary = Color(0xFF087C45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCEF1DA),
    onPrimaryContainer = Color(0xFF092D1C),
    secondary = Color(0xFF496354),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8EDDF),
    onSecondaryContainer = Color(0xFF0D291C),
    tertiary = Color(0xFF346575),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFBBEBFC),
    onTertiaryContainer = Color(0xFF001F29),
    background = Color(0xFFF6F8F7),
    onBackground = Color(0xFF162019),
    surface = Color(0xFFF6F8F7),
    onSurface = Color(0xFF162019),
    onSurfaceVariant = Color(0xFF405047),
    surfaceContainer = Color(0xFFEBF3ED),
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFE3EDE5),
    surfaceTint = Color(0xFF087C45),
    outline = Color(0xFF6C7D71),
    outlineVariant = Color(0xFFBECFC2),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF93D7AB),
    onPrimary = Color(0xFF073820),
    primaryContainer = Color(0xFF175232),
    onPrimaryContainer = Color(0xFFC1F2D0),
    secondary = Color(0xFFB3CDBD),
    onSecondary = Color(0xFF1F3529),
    secondaryContainer = Color(0xFF344C3E),
    onSecondaryContainer = Color(0xFFCEE9D7),
    tertiary = Color(0xFF9BD0E1),
    onTertiary = Color(0xFF003542),
    tertiaryContainer = Color(0xFF174C5B),
    onTertiaryContainer = Color(0xFFBBEBFC),
    background = Color(0xFF101813),
    onBackground = Color(0xFFE1EAE2),
    surface = Color(0xFF101813),
    onSurface = Color(0xFFE1EAE2),
    onSurfaceVariant = Color(0xFFBACCC0),
    surfaceContainer = Color(0xFF1C2A21),
    surfaceContainerLow = Color(0xFF17211A),
    surfaceContainerHigh = Color(0xFF25342A),
    surfaceTint = Color(0xFF93D7AB),
    outline = Color(0xFF87988C),
    outlineVariant = Color(0xFF405047),
)

@Composable
fun UniMateTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
