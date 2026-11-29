package com.example.famecam.presentation.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography
import java.util.Locale

/**
 * Bottom dock: mode rail → collapsible zoom dial → shutter row (film roll · mechanical shutter ·
 * camera flip), laid over a dark scrim that melts into the viewfinder and respects the navigation bar.
 */
@Composable
fun FilmBottomDock(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    var dialExpanded by rememberSaveable { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(FameColors.BottomScrimBrush)
            .navigationBarsPadding()
            .pointerInput(Unit) { detectTapGestures { } } // swallow stray taps so they never trigger tap-to-focus
            .padding(top = 22.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ModeRail(
                selected = uiState.captureMode,
                onSelect = { onIntent(FameCamIntent.SelectCaptureMode(it)) }
            )
            FilmIconButton(
                icon = if (dialExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                contentDescription = if (dialExpanded) "Collapse zoom dial" else "Expand zoom dial",
                onClick = { dialExpanded = !dialExpanded },
                tint = FameColors.InkInverseMuted,
                modifier = Modifier.filmGlass(shape = CircleShape)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(tween(240)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = dialExpanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(240)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(200))
            ) {
                HalfCircleZoomDial(
                    zoomRatio = uiState.zoomRatio,
                    activeLensMm = uiState.activeLensMm,
                    focalLengthLabel = uiState.focalLengthLabel,
                    onSetZoom = { onIntent(FameCamIntent.SetZoomRatio(it)) },
                    onStepZoom = { onIntent(FameCamIntent.StepZoom(it)) },
                    onSelectLensStop = { onIntent(FameCamIntent.SelectLensStop(it)) }
                )
            }
            AnimatedVisibility(
                visible = !dialExpanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(240)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(200))
            ) {
                CompactZoomPill(
                    zoomRatio = uiState.zoomRatio,
                    focalLengthLabel = uiState.focalLengthLabel,
                    onExpand = { dialExpanded = true },
                    onStep = { onIntent(FameCamIntent.StepZoom(it)) }
                )
            }
        }

        ShutterRow(uiState = uiState, onIntent = onIntent)
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Mode rail
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ModeRail(selected: FilmCaptureMode, onSelect: (FilmCaptureMode) -> Unit) {
    Row(
        modifier = Modifier
            .filmGlass(shape = CircleShape)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilmCaptureMode.entries.forEach { mode ->
            val isSelected = mode == selected
            val bg by animateColorAsState(
                targetValue = if (isSelected) FameColors.PeachActiveBg else Color.Transparent,
                animationSpec = tween(200),
                label = "modeBg"
            )
            val ink by animateColorAsState(
                targetValue = if (isSelected) FameColors.PeachActiveInk else FameColors.InkInverseMuted,
                animationSpec = tween(200),
                label = "modeInk"
            )
            Box(
                modifier = Modifier
                    .heightIn(min = FilmMinTouch)
                    .widthIn(min = FilmMinTouch)
                    .filmPressable(pressedScale = 0.95f, onClick = { onSelect(mode) })
                    .semantics { contentDescription = "${mode.label} mode" },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = FameTypography.chip,
                        color = ink,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Compact zoom (collapsed dial)
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun CompactZoomPill(
    zoomRatio: Float,
    focalLengthLabel: String,
    onExpand: () -> Unit,
    onStep: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .filmGlass(shape = CircleShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilmIconButton(
            icon = Icons.Rounded.Remove,
            contentDescription = "Zoom out",
            onClick = { onStep(-0.1f) }
        )
        Box(
            modifier = Modifier
                .heightIn(min = FilmMinTouch)
                .filmPressable(pressedScale = 0.97f, onClick = onExpand)
                .semantics { contentDescription = "Expand zoom dial" },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$focalLengthLabel · ${String.format(Locale.US, "%.1f", zoomRatio)}×",
                style = FameMono.telemetry,
                color = FameColors.SunsetEnd,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        FilmIconButton(
            icon = Icons.Rounded.Add,
            contentDescription = "Zoom in",
            onClick = { onStep(0.1f) }
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Shutter row
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ShutterRow(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp)
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        FilmRollButton(
            latestUri = uiState.photos.firstOrNull()?.renderedUri,
            count = uiState.photos.size,
            onClick = { onIntent(FameCamIntent.OpenFilmRoll) }
        )
        MechanicalShutterButton(
            armed = uiState.isCountingDown || uiState.isIntervalRunning,
            capturing = uiState.isCapturing,
            onClick = { onIntent(FameCamIntent.ShutterPressed) }
        )
        CameraFlipButton(
            lensFacing = uiState.lensFacing,
            enabled = uiState.capabilities.canSwitchLens && !uiState.isCapturing,
            onClick = { onIntent(FameCamIntent.FlipCamera) }
        )
    }
}

/** Latest-frame thumbnail with a sunset count badge; opens the Film Roll. */
@Composable
private fun FilmRollButton(latestUri: String?, count: Int, onClick: () -> Unit) {
    val frame = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(58.dp)
            .filmPressable(pressedScale = 0.94f, onClick = onClick)
            .semantics { contentDescription = "Open film roll, $count photos" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(frame)
                .background(FameColors.ObsidianGlass)
                .border(1.5.dp, FameColors.GlassBorderHighlight, frame),
            contentAlignment = Alignment.Center
        ) {
            if (latestUri != null) {
                AsyncImage(
                    model = latestUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.FilterVintage,
                    contentDescription = null,
                    tint = FameColors.InkInverseSubtle,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (count > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                    .clip(CircleShape)
                    .background(FameColors.SunsetBrush)
                    .border(1.5.dp, Color(0xFF0B0B10), CircleShape)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (count > 99) "99+" else count.toString(),
                    style = FameMono.badge.copy(fontSize = 10.sp, letterSpacing = 0.sp),
                    color = FameColors.PeachActiveInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * 74dp tactile shutter: anodized metal outer ring, sunset-amber accent ring and a spring-pressed
 * inner disc. While the self-timer or intervalometer is armed it morphs into a crimson stop
 * square; while a frame is being processed it shows a thin progress ring.
 */
@Composable
private fun MechanicalShutterButton(armed: Boolean, capturing: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val ringScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutterRingScale"
    )
    val discScale by animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "shutterDiscScale"
    )
    val morph by animateFloatAsState(
        targetValue = if (armed) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutterMorph"
    )
    val pulse = if (armed) {
        rememberInfiniteTransition(label = "shutterPulse").animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "shutterPulseValue"
        ).value
    } else 1f

    Box(
        modifier = Modifier
            .size(84.dp)
            .graphicsLayer {
                scaleX = ringScale
                scaleY = ringScale
            }
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = when {
                    armed -> "Stop"
                    capturing -> "Capturing"
                    else -> "Shutter"
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(74.dp)) {
            val c = center
            val outerR = size.minDimension / 2f
            val metalW = 4.5.dp.toPx()

            // Soft contact shadow.
            drawCircle(Color(0x59000000), outerR + 1.dp.toPx(), c + Offset(0f, 2.dp.toPx()))

            // Anodized outer ring (brushed-metal sweep).
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(
                        Color(0xFFF6F6FA), Color(0xFF8E8F9B), Color(0xFFFFFFFF),
                        Color(0xFF6F707B), Color(0xFFF1F1F6), Color(0xFF9A9BA7), Color(0xFFF6F6FA)
                    ),
                    center = c
                ),
                radius = outerR - metalW / 2f,
                center = c,
                style = Stroke(width = metalW)
            )
            // Dark gasket between metal and accent.
            drawCircle(Color(0xFF0D0E13), outerR - metalW - 1.5.dp.toPx(), c, style = Stroke(width = 3.dp.toPx()))

            // Sunset-amber accent ring.
            val accentR = outerR - metalW - 5.dp.toPx()
            drawCircle(
                brush = Brush.linearGradient(
                    listOf(FameColors.SunsetStart, FameColors.SunsetEnd),
                    start = Offset(0f, 0f), end = Offset(size.width, size.height)
                ),
                radius = accentR,
                center = c,
                alpha = if (armed) pulse else 1f,
                style = Stroke(width = 2.dp.toPx())
            )

            // Inner disc → stop square morph.
            val discDiameter = 54.dp.toPx() * discScale
            val squareSide = 28.dp.toPx() * discScale
            val side = discDiameter + (squareSide - discDiameter) * morph
            val corner = (side / 2f) + (7.dp.toPx() - side / 2f) * morph
            val topLeft = Offset(c.x - side / 2f, c.y - side / 2f)
            if (morph < 0.5f) {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFFFFFFF), Color(0xFFE4E4EA)),
                        center = c - Offset(0f, side * 0.12f),
                        radius = side * 0.75f
                    ),
                    topLeft = topLeft,
                    size = Size(side, side),
                    cornerRadius = CornerRadius(corner),
                    alpha = 1f - morph * 0.4f
                )
            }
            if (morph > 0f) {
                drawRoundRect(
                    brush = FameColors.SunsetCtaBrush,
                    topLeft = topLeft,
                    size = Size(side, side),
                    cornerRadius = CornerRadius(corner),
                    alpha = (morph * 1.4f).coerceIn(0f, 1f)
                )
            }
        }

        if (capturing && !armed) {
            CircularProgressIndicator(
                color = FameColors.SunsetCtaStart,
                trackColor = Color(0x22000000),
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

/** 48dp frosted lens-flip button; the glyph rotates 180° when the lens flips. */
@Composable
private fun CameraFlipButton(lensFacing: LensFacing, enabled: Boolean, onClick: () -> Unit) {
    val rotation by animateFloatAsState(
        targetValue = if (lensFacing == LensFacing.FRONT) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "flipRotation"
    )
    Box(
        modifier = Modifier
            .size(58.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .filmPressable(enabled = enabled, pressedScale = 0.92f, onClick = onClick)
            .semantics { contentDescription = "Flip camera" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .filmGlass(shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Cameraswitch,
                contentDescription = null,
                tint = FameColors.InkInverse,
                modifier = Modifier
                    .size(24.dp)
                    .rotate(rotation)
            )
        }
    }
}
