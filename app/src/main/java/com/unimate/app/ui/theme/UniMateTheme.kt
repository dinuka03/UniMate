package com.unimate.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val HeaderGreen = Color(0xFF084D34)
val HeaderGreenLight = Color(0xFF126442)

private val LightColors = lightColorScheme(
    primary = Color(0xFF087C45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCEF1DA),
    onPrimaryContainer = Color(0xFF092D1C),
    secondary = Color(0xFF2563EB),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EFFF),
    onSecondaryContainer = Color(0xFF173A83),
    tertiary = Color(0xFF346575),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFBBEBFC),
    onTertiaryContainer = Color(0xFF001F29),
    background = Color.White,
    onBackground = Color(0xFF162019),
    surface = Color.White,
    onSurface = Color(0xFF162019),
    onSurfaceVariant = Color(0xFF405047),
    surfaceContainer = Color(0xFFF2F6F3),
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
    secondary = Color(0xFFAAC7FF),
    onSecondary = Color(0xFF102B61),
    secondaryContainer = Color(0xFF182B50),
    onSecondaryContainer = Color(0xFFDCE7FF),
    tertiary = Color(0xFF9BD0E1),
    onTertiary = Color(0xFF003542),
    tertiaryContainer = Color(0xFF174C5B),
    onTertiaryContainer = Color(0xFFBBEBFC),
    background = Color.Black,
    onBackground = Color(0xFFE1EAE2),
    surface = Color.Black,
    onSurface = Color(0xFFE1EAE2),
    onSurfaceVariant = Color(0xFFBACCC0),
    surfaceContainer = Color(0xFF1C2A21),
    surfaceContainerLow = Color(0xFF111513),
    surfaceContainerHigh = Color(0xFF25342A),
    surfaceTint = Color(0xFF93D7AB),
    outline = Color(0xFF87988C),
    outlineVariant = Color(0xFF405047),
)

private val UniMateShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun UniMateTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = UniMateShapes,
        content = content,
    )
}
