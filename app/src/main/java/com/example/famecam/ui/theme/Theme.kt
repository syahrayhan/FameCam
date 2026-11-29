package com.example.famecam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/** Dark Viewfinder Chrome — cinema-first obsidian with sunset amber accents. */
private val FameCamDarkColorScheme = darkColorScheme(
    primary = FameColors.SunsetStart,
    onPrimary = FameColors.PeachActiveInk,
    primaryContainer = FameColors.PeachActiveBg,
    onPrimaryContainer = FameColors.PeachActiveInk,
    secondary = FameColors.SunsetEnd,
    onSecondary = FameColors.PeachActiveInk,
    secondaryContainer = FameColors.AmberTint,
    onSecondaryContainer = FameColors.InkInverse,
    tertiary = FameColors.UltraHdrInk,
    onTertiary = FameColors.ViewfinderBg,
    tertiaryContainer = FameColors.UltraHdrBg,
    onTertiaryContainer = FameColors.UltraHdrInk,
    background = FameColors.ViewfinderBg,
    onBackground = FameColors.InkInverse,
    surface = FameColors.ViewfinderBg,
    onSurface = FameColors.InkInverse,
    surfaceVariant = FameColors.ObsidianGlass,
    onSurfaceVariant = FameColors.InkInverseMuted,
    surfaceTint = FameColors.SunsetStart,
    inverseSurface = FameColors.PaperCanvas,
    inverseOnSurface = FameColors.InkPrimary,
    outline = FameColors.GlassBorder,
    outlineVariant = FameColors.GlassBorderHighlight,
    error = FameColors.DangerRed,
    onError = FameColors.InkInverse,
    scrim = FameColors.ViewfinderBg
)

/** Warm Editorial Darkroom Workspace — paper canvas, ink type, coral accent. */
private val FameCamLightColorScheme = lightColorScheme(
    primary = FameColors.AccentCoral,
    onPrimary = FameColors.PaperSurface,
    primaryContainer = FameColors.AccentCoralSoft,
    onPrimaryContainer = FameColors.AccentCoralStrong,
    secondary = FameColors.InkPrimary,
    onSecondary = FameColors.PaperCanvas,
    secondaryContainer = FameColors.PaperTonal,
    onSecondaryContainer = FameColors.InkPrimary,
    tertiary = FameColors.AccentCoralStrong,
    onTertiary = FameColors.PaperSurface,
    tertiaryContainer = FameColors.PaperWarm,
    onTertiaryContainer = FameColors.InkPrimary,
    background = FameColors.PaperCanvas,
    onBackground = FameColors.InkPrimary,
    surface = FameColors.PaperSurface,
    onSurface = FameColors.InkPrimary,
    surfaceVariant = FameColors.PaperTonal,
    onSurfaceVariant = FameColors.InkSecondary,
    surfaceTint = FameColors.AccentCoral,
    inverseSurface = FameColors.InkPrimary,
    inverseOnSurface = FameColors.PaperCanvas,
    outline = FameColors.PaperOutline,
    outlineVariant = FameColors.PaperBorder,
    error = FameColors.DangerRed,
    onError = FameColors.PaperSurface,
    scrim = FameColors.InkPrimary
)

/**
 * Fame Cam theme.
 *
 * @param darkTheme `true` (default) → Dark Viewfinder Chrome used by the camera screen;
 *   `false` → Warm Editorial Darkroom workspace (Film Roll, Photo Detail, Recipe Book, Settings).
 */
@Composable
fun FameCamTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) FameCamDarkColorScheme else FameCamLightColorScheme,
        typography = Typography,
        content = content
    )
}
