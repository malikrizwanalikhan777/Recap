package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val WarmStudioColorScheme = lightColorScheme(
    primary = StudioCoral,
    onPrimary = Color.White,
    primaryContainer = StudioCoralContainer,
    onPrimaryContainer = StudioCoralDark,
    secondary = StudioTeal,
    onSecondary = Color.White,
    secondaryContainer = StudioTealContainer,
    onSecondaryContainer = Color(0xFF0A4A42),
    tertiary = StudioIndigo,
    onTertiary = Color.White,
    tertiaryContainer = StudioIndigoContainer,
    onTertiaryContainer = Color(0xFF211C7A),
    background = StudioAlabaster,
    onBackground = StudioInk,
    surface = StudioIvoryCard,
    onSurface = StudioInk,
    surfaceVariant = StudioSandContainer,
    onSurfaceVariant = StudioMutedInk,
    surfaceContainerLowest = StudioIvoryCard,
    surfaceContainerLow = StudioSubtleSurface,
    surfaceContainer = StudioSandContainer,
    surfaceContainerHigh = Color(0xFFE1D8C7),
    outline = StudioStoneBorder,
    outlineVariant = Color(0xFFE2DACB),
    error = StudioError,
    onError = Color.White,
    errorContainer = StudioErrorContainer,
    onErrorContainer = Color(0xFF690005)
)

val RecapCutShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

val StudioShapes = RecapCutShapes

@Composable
fun RecapCutTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WarmStudioColorScheme,
        typography = StudioTypography,
        shapes = RecapCutShapes,
        content = content
    )
}
