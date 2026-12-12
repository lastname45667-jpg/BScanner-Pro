package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val BScannerColorScheme = lightColorScheme(
    primary = DeepEvergreen,
    onPrimary = Color.White,
    primaryContainer = GlassSurfaceLight,
    onPrimaryContainer = DeepEvergreen,
    secondary = AmberAccent,
    onSecondary = Color.White,
    secondaryContainer = GlassSurfaceSoft,
    onSecondaryContainer = DeepEvergreen,
    tertiary = EmeraldAccent,
    onTertiary = Color.White,
    background = SageBackdropMid,
    onBackground = TextOnGlassPrimary,
    surface = GlassSurfaceLight,
    onSurface = TextOnGlassPrimary,
    surfaceVariant = GlassSurfaceSoft,
    onSurfaceVariant = TextOnGlassSecondary,
    outline = GlassBorderLight,
    error = CoralDanger,
    onError = Color.White
)

val BScannerShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun BScannerTheme(
    content: @Composable () -> Unit
) {
    // Use our exact sage-teal glassmorphic color scheme across all devices to preserve screenshot parity
    MaterialTheme(
        colorScheme = BScannerColorScheme,
        typography = BScannerTypography,
        shapes = BScannerShapes,
        content = content
    )
}
