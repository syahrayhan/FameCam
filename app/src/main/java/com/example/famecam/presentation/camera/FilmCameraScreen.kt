package com.example.famecam.presentation.camera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.famecam.presentation.CameraDrawer
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.ui.theme.FameColors

/**
 * The Fame Cam flagship camera surface.
 *
 * Z-order (back → front):
 *  1. [FilmViewfinderStage] — full-bleed live preview, film look, pro overlays, focus / flash / countdown
 *  2. [FilmCameraDrawers]   — floating drawers, bottom-anchored just above the dock and clamped below the HUD
 *  3. [FilmTopBarAndHud]    — status-bar-safe control pill + telemetry HUD (top)
 *  4. [FilmBottomDock]      — mode rail, zoom dial and shutter row (bottom, nav-bar-safe)
 *
 * The HUD and dock heights are measured so the drawers can never overlap the top bar or the shutter row.
 *
 * @param shutterFlashTrigger increments on every [com.example.famecam.presentation.FameCamEffect.ShutterFlash]
 */
@Composable
fun FilmCameraScreen(
    uiState: FameCamUiState,
    shutterFlashTrigger: Int,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var topChromePx by remember { mutableIntStateOf(0) }
    var dockPx by remember { mutableIntStateOf(0) }
    val topChrome = with(density) { topChromePx.toDp() }
    val dock = with(density) { dockPx.toDp() }

    // Back dismisses an open drawer / pro panel before leaving the camera.
    BackHandler(enabled = uiState.activeDrawer != CameraDrawer.NONE || uiState.isProToolsOpen) {
        onIntent(FameCamIntent.CloseDrawers)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FameColors.ViewfinderBg)
    ) {
        FilmViewfinderStage(
            uiState = uiState,
            shutterFlashTrigger = shutterFlashTrigger,
            onIntent = onIntent,
            modifier = Modifier.fillMaxSize(),
            topChromeInset = topChrome,
            bottomChromeInset = dock
        )

        // Drawers float between the HUD and the dock.
        FilmCameraDrawers(
            uiState = uiState,
            onIntent = onIntent,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(top = topChrome + 8.dp, bottom = dock + 8.dp)
        )

        FilmTopBarAndHud(
            uiState = uiState,
            onIntent = onIntent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { topChromePx = it.height }
        )

        FilmBottomDock(
            uiState = uiState,
            onIntent = onIntent,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { dockPx = it.height }
        )
    }
}
