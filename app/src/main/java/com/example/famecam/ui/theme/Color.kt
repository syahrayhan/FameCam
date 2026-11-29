package com.example.famecam.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ─────────────────────────────────────────────────────────────────────────────
// Legacy Pro Camera Dark Studio Palette
// Kept so existing call sites compile until they migrate to FameColors.
// ─────────────────────────────────────────────────────────────────────────────
val ObsidianBlack = Color(0xFF060608)
val CarbonSurface = Color(0xFF121418)
val GlassSurface = Color(0xB814161B)
val GlassSurfaceElevated = Color(0xDB1C1F26)
val HairlineBorder = Color(0x2BFFFFFF)

val ChampagneGold = Color(0xFFF5C451)
val ChampagneGoldDim = Color(0x3DF5C451)
val CinemaCrimson = Color(0xFFFF3B30)
val CinemaCrimsonDim = Color(0x40FF3B30)

val PureWhite = Color(0xFFFFFFFF)
val SoftWhite = Color(0xCCFFFFFF)
val MutedSilver = Color(0x88FFFFFF)
val GridLineColor = Color(0x55FFFFFF)
val GridLineShadow = Color(0x33000000)

// ─────────────────────────────────────────────────────────────────────────────
// Fame Cam — Dual-Chrome Architecture
//
//  1. Dark Viewfinder Chrome   : cinema-first obsidian, anodized-metal glass, sunset amber.
//  2. Warm Editorial Darkroom  : paper canvas, ink type, coral accent
//                                (Film Roll, Photo Detail, Recipe Book, Settings).
// ─────────────────────────────────────────────────────────────────────────────
object FameColors {

    // ── 1. Dark Viewfinder Chrome ───────────────────────────────────────────
    val ViewfinderBg = Color(0xFF090A0E)
    val ObsidianGlass = Color(0xCC13141B)
    val ObsidianGlassHeavy = Color(0xE60E0F15)
    val GlassBorder = Color(0x28FFFFFF)
    val GlassBorderHighlight = Color(0x40FFFFFF)

    val SunsetStart = Color(0xFFFF7E5F)
    val SunsetEnd = Color(0xFFFEB47B)
    val SunsetCtaStart = Color(0xFFD63D2E)
    val SunsetCtaEnd = Color(0xFFE45C3E)

    val PeachActiveBg = Color(0xFFFFD9BE)
    val PeachActiveInk = Color(0xFF2B140D)
    val AmberTint = Color(0x3DFF7E5F)

    val UltraHdrBg = Color(0x3316F2B3)
    val UltraHdrInk = Color(0xFFB4FFE6)

    val InkInverse = Color(0xFFFAFAFA)
    val InkInverseMuted = Color(0xFFD0D0DA)
    val InkInverseSubtle = Color(0xFF8C8E99)

    val ShutterRingOuter = Color(0xFFFFFFFF)
    val ShutterRingInner = Color(0xFF1A1B22)

    val SuccessGreen = Color(0xFF4ADE80)
    val WarningAmber = Color(0xFFF59E0B)
    val DangerRed = Color(0xFFEF4444)

    // ── 2. Warm Editorial Darkroom Workspace ────────────────────────────────
    val PaperCanvas = Color(0xFFFAF3EC)
    val PaperSurface = Color(0xFFFFFFFF)
    val PaperWarm = Color(0xFFFFF5EC)
    val PaperTonal = Color(0xFFF4E6DA)
    val PaperBorder = Color(0xFFEAE0D6)
    val PaperOutline = Color(0xFFCBBDB1)

    val InkPrimary = Color(0xFF19191E)
    val InkSecondary = Color(0xFF4A4A52)
    val InkMuted = Color(0xFF6B6B74)

    val AccentCoral = Color(0xFFE04B3A)
    val AccentCoralStrong = Color(0xFFC43426)
    val AccentCoralSoft = Color(0x1FE04B3A)

    // ── Brushes ─────────────────────────────────────────────────────────────

    /** Sunset amber gradient for active dials, focus rings and highlights. */
    val SunsetBrush: Brush
        get() = Brush.linearGradient(
            colors = listOf(SunsetStart, SunsetEnd),
            start = Offset.Zero,
            end = Offset.Infinite
        )

    /** Deeper crimson-to-coral gradient for primary call-to-action buttons. */
    val SunsetCtaBrush: Brush
        get() = Brush.linearGradient(
            colors = listOf(SunsetCtaStart, SunsetCtaEnd),
            start = Offset.Zero,
            end = Offset.Infinite
        )

    /** Vertical scrim fading viewfinder chrome into the preview (top bar). */
    val TopScrimBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(Color(0xCC000000), Color.Transparent)
        )

    /** Vertical scrim fading viewfinder chrome into the preview (bottom controls). */
    val BottomScrimBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color(0xE6000000))
        )
}
