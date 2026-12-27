package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorTokenLowDark = androidx.compose.ui.graphics.Color(0xFF101010)

private val WearWiseDarkColorScheme = darkColorScheme(
    primary = ChalkWhite,
    onPrimary = Obsidian,
    primaryContainer = Graphite,
    onPrimaryContainer = ChalkWhite,
    secondary = SoftAlabaster,
    onSecondary = Obsidian,
    secondaryContainer = Charcoal,
    onSecondaryContainer = SoftAlabaster,
    tertiary = SilverMuted,
    onTertiary = Obsidian,
    background = Obsidian,
    onBackground = ChalkWhite,
    surface = Obsidian,
    onSurface = ChalkWhite,
    surfaceVariant = Charcoal,
    onSurfaceVariant = SilverMuted,
    surfaceContainerLowest = Obsidian,
    surfaceContainerLow = ColorTokenLowDark,
    surfaceContainer = Charcoal,
    surfaceContainerHigh = Graphite,
    surfaceContainerHighest = SlateBorder,
    outline = SlateBorder,
    outlineVariant = Graphite,
    error = ErrorCrimson,
    onError = Obsidian
)

private val WearWiseLightColorScheme = lightColorScheme(
    primary = InkBlack,
    onPrimary = PaperWhite,
    primaryContainer = MistLight,
    onPrimaryContainer = InkBlack,
    secondary = CharcoalMuted,
    onSecondary = PaperWhite,
    secondaryContainer = LinenLight,
    onSecondaryContainer = InkBlack,
    tertiary = CharcoalMuted,
    onTertiary = PaperWhite,
    background = PaperWhite,
    onBackground = InkBlack,
    surface = PaperWhite,
    onSurface = InkBlack,
    surfaceVariant = LinenLight,
    onSurfaceVariant = CharcoalMuted,
    surfaceContainerLowest = PaperWhite,
    surfaceContainerLow = PaperWhite,
    surfaceContainer = LinenLight,
    surfaceContainerHigh = MistLight,
    surfaceContainerHighest = LightBorder,
    outline = LightBorder,
    outlineVariant = MistLight,
    error = ErrorCrimsonLight,
    onError = PaperWhite
)

private val WearWiseShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun WearWiseTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) WearWiseDarkColorScheme else WearWiseLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = WearWiseTypography,
        shapes = WearWiseShapes,
        content = content
    )
}
