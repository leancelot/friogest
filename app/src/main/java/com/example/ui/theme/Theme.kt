package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FrioGestLightColorScheme = lightColorScheme(
    primary = IceBluePrimary,
    onPrimary = Color.White,
    primaryContainer = IceBlueContainer,
    onPrimaryContainer = OnIceBlueContainer,
    secondary = ColdNavy,
    onSecondary = Color.White,
    secondaryContainer = FrostSurfaceVariant,
    onSecondaryContainer = ColdNavy,
    tertiary = ExpiryMonitor30dBg,
    onTertiary = Color.White,
    tertiaryContainer = ExpiryMonitor30dContainer,
    onTertiaryContainer = ExpiryMonitor30dOnContainer,
    error = ExpiryCritical3dBg,
    onError = Color.White,
    errorContainer = ExpiryCritical3dContainer,
    onErrorContainer = ExpiryCritical3dOnContainer,
    background = FrostBackground,
    onBackground = TextPrimary,
    surface = FrostSurface,
    onSurface = TextPrimary,
    surfaceVariant = FrostSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = FrostOutline
)

val FrioGestShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FrioGestTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FrioGestLightColorScheme,
        typography = FrioGestTypography,
        shapes = FrioGestShapes,
        content = content
    )
}
