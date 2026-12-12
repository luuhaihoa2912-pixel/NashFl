package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NashDarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = ObsidianVoid,
    primaryContainer = CarbonElevated,
    onPrimaryContainer = AlabasterWhite,
    secondary = PlatinumText,
    onSecondary = ObsidianVoid,
    secondaryContainer = HairlineBorder,
    onSecondaryContainer = PlatinumText,
    tertiary = AshMuted,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = AlabasterWhite,
    surface = CarbonSurface,
    onSurface = AlabasterWhite,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = AshMuted,
    outline = HairlineStrong,
    outlineVariant = HairlineBorder,
    error = AlabasterWhite,
    onError = ObsidianVoid
)

private val NashLightColorScheme = lightColorScheme(
    primary = InkBlack,
    onPrimary = PaperWhite,
    primaryContainer = MistElevated,
    onPrimaryContainer = InkBlack,
    secondary = GraphiteText,
    onSecondary = PaperWhite,
    secondaryContainer = LightHairline,
    onSecondaryContainer = InkBlack,
    tertiary = SlateSecondary,
    onTertiary = PaperWhite,
    background = PaperWhite,
    onBackground = InkBlack,
    surface = ChalkSurface,
    onSurface = InkBlack,
    surfaceVariant = MistElevated,
    onSurfaceVariant = SlateSecondary,
    outline = SlateSecondary,
    outlineVariant = LightHairline,
    error = InkBlack,
    onError = PaperWhite
)

val NashShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NashFlagTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NashDarkColorScheme else NashLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = NashTypography,
        shapes = NashShapes,
        content = content
    )
}
