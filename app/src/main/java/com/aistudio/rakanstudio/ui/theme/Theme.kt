package com.aistudio.rakanstudio.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RakanDarkColorScheme = darkColorScheme(
    primary = AmberPrimary,
    onPrimary = AmberOnPrimary,
    primaryContainer = AmberDim,
    onPrimaryContainer = AmberPrimary,
    secondary = CyanBright,
    onSecondary = ObsidianNight,
    secondaryContainer = CyanSurface,
    onSecondaryContainer = CyanBright,
    tertiary = AccentEmerald,
    onTertiary = ObsidianNight,
    background = ObsidianBg,
    onBackground = PaperText,
    surface = SurfaceDark,
    onSurface = PaperText,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = PaperSoft,
    outline = BorderWarmStrong,
    outlineVariant = BorderWarm,
    error = AccentCoral,
    onError = PaperText,
    surfaceContainerLowest = ObsidianNight,
    surfaceContainerLow = ObsidianBg,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceNight3,
)

private val RakanShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun RakanStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RakanDarkColorScheme,
        typography = AppTypography,
        shapes = RakanShapes,
        content = content,
    )
}
