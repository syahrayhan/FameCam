package com.example.famecam.presentation.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.HistogramData
import com.example.famecam.domain.model.HistogramMode
import com.example.famecam.presentation.ActiveDialog
import com.example.famecam.presentation.CameraDrawer
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono

/**
 * Viewfinder top chrome: a compact frosted-glass control pill (flash · timer · aspect · film ·
 * recipe · settings) followed by the live telemetry HUD (ULTRA HDR + `CC · 35mm · ISO Auto · 5400K`,
 * PRO toggle, histogram, intervalometer counter).
 *
 * The HUD is laid out on two lines so the telemetry string is never clipped on 360dp devices:
 * line one carries the telemetry pill (left) and the PRO toggle (right); line two, shown only when
 * relevant, right-aligns the intervalometer counter and the histogram.
 */
@Composable
fun FilmTopBarAndHud(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(FameColors.TopScrimBrush)
            .statusBarsPadding()
            .pointerInput(Unit) { detectTapGestures { } } // swallow stray taps so they never trigger tap-to-focus
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TopControlPill(uiState = uiState, onIntent = onIntent)
        TelemetryRow(uiState = uiState, onIntent = onIntent)
        AnimatedVisibility(
            visible = uiState.isIntervalRunning || uiState.isHistogramVisible,
            enter = fadeIn(tween(180)) + expandVertically(tween(200)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = uiState.isIntervalRunning,
                    enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.9f),
                    exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.9f)
                ) {
                    IntervalCounterPill(
                        captured = uiState.intervalCapturedCount,
                        target = uiState.intervalTargetCount,
                        onStop = { onIntent(FameCamIntent.ShutterPressed) }
                    )
                }
                AnimatedVisibility(
                    visible = uiState.isHistogramVisible,
                    enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.9f),
                    exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.9f)
                ) {
                    HistogramPill(
                        histogram = uiState.histogram,
                        mode = uiState.proTools.histogramMode
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Top control pill
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun TopControlPill(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val flashIcon = when (uiState.flashMode) {
        FlashMode.OFF -> Icons.Rounded.FlashOff
        FlashMode.AUTO -> Icons.Rounded.FlashAuto
        FlashMode.ON -> Icons.Rounded.FlashOn
    }
    val flashLabel = when (uiState.flashMode) {
        FlashMode.OFF -> "Off"
        FlashMode.AUTO -> "Auto"
        FlashMode.ON -> "On"
    }
    val timerOn = uiState.timerDuration != TimerDuration.OFF
    val filmActive = uiState.activeDrawer == CameraDrawer.FILMS
    val recipeActive = uiState.activeDrawer == CameraDrawer.RECIPE

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .filmGlass(shape = CircleShape)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        TopAction(
            icon = flashIcon,
            label = flashLabel,
            description = "Flash $flashLabel",
            tint = if (uiState.flashMode == FlashMode.OFF) FameColors.InkInverseMuted else FameColors.SunsetEnd,
            enabled = uiState.capabilities.hasFlashUnit || uiState.flashMode != FlashMode.OFF,
            onClick = { onIntent(FameCamIntent.CycleFlash) }
        )
        TopAction(
            icon = if (timerOn) Icons.Rounded.Timer else Icons.Rounded.TimerOff,
            label = uiState.timerDuration.label,
            description = "Timer ${uiState.timerDuration.label}",
            tint = if (timerOn) FameColors.SunsetEnd else FameColors.InkInverseMuted,
            onClick = { onIntent(FameCamIntent.CycleTimer) }
        )
        AspectPill(
            label = uiState.aspectRatio.label,
            onClick = { onIntent(FameCamIntent.CycleAspectRatio) }
        )
        TopAction(
            icon = Icons.Rounded.FilterVintage,
            label = uiState.activeSimulation.code,
            description = "Film stock ${uiState.activeSimulation.label}",
            active = filmActive,
            onClick = { onIntent(FameCamIntent.ToggleDrawer(CameraDrawer.FILMS)) }
        )
        TopAction(
            icon = Icons.Rounded.Tune,
            label = null,
            description = "Recipe sliders",
            active = recipeActive,
            onClick = { onIntent(FameCamIntent.ToggleDrawer(CameraDrawer.RECIPE)) }
        )
        TopAction(
            icon = Icons.Rounded.Settings,
            label = null,
            description = "Settings",
            onClick = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.SETTINGS)) }
        )
    }
}

/** Icon (+ optional mono label) action inside the top pill; 44dp minimum touch target. */
@Composable
private fun TopAction(
    icon: ImageVector,
    label: String?,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    tint: Color = FameColors.InkInverse
) {
    val bg by animateColorAsState(
        targetValue = if (active) FameColors.PeachActiveBg else Color.Transparent,
        animationSpec = tween(180),
        label = "topActionBg"
    )
    val ink by animateColorAsState(
        targetValue = if (active) FameColors.PeachActiveInk else tint,
        animationSpec = tween(180),
        label = "topActionInk"
    )
    Box(
        modifier = modifier
            .heightIn(min = FilmMinTouch)
            .widthIn(min = FilmMinTouch)
            .alpha(if (enabled) 1f else 0.4f)
            .filmPressable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(CircleShape)
                .background(bg)
                .padding(horizontal = if (label != null) 8.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            if (label != null) {
                Text(
                    text = label,
                    style = FameMono.telemetry,
                    color = ink,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun AspectPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = FilmMinTouch)
            .widthIn(min = FilmMinTouch)
            .filmPressable(onClick = onClick)
            .semantics { contentDescription = "Aspect ratio $label" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, FameColors.GlassBorderHighlight, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = FameMono.telemetry.copy(fontWeight = FontWeight.Bold),
                color = FameColors.InkInverse,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Telemetry HUD
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun TelemetryRow(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            TelemetryPill(
                showUltraHdr = uiState.settings.ultraHdr && uiState.capabilities.supportsUltraHdr,
                summary = uiState.telemetrySummary
            )
        }
        ProTogglePill(open = uiState.isProToolsOpen, onClick = { onIntent(FameCamIntent.ToggleProTools) })
    }
}

@Composable
private fun TelemetryPill(showUltraHdr: Boolean, summary: String) {
    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .filmGlass(shape = RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (showUltraHdr) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(FameColors.UltraHdrBg)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "ULTRA HDR",
                    style = FameMono.badge.copy(fontSize = 9.sp, letterSpacing = 0.6.sp),
                    color = FameColors.UltraHdrInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Text(
            text = summary,
            style = FameMono.telemetry.copy(fontSize = 10.5.sp, letterSpacing = 0.3.sp),
            color = FameColors.InkInverse,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false
        )
    }
}

@Composable
private fun ProTogglePill(open: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (open) FameColors.PeachActiveBg else FameColors.ObsidianGlass,
        animationSpec = tween(180),
        label = "proPillBg"
    )
    val ink by animateColorAsState(
        targetValue = if (open) FameColors.PeachActiveInk else FameColors.SunsetEnd,
        animationSpec = tween(180),
        label = "proPillInk"
    )
    Box(
        modifier = Modifier
            .heightIn(min = FilmMinTouch)
            .widthIn(min = 56.dp)
            .filmPressable(onClick = onClick)
            .semantics { contentDescription = if (open) "Close pro tools" else "Open pro tools" },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 32.dp)
                .clip(CircleShape)
                .background(bg)
                .border(1.dp, if (open) Color.Transparent else FameColors.GlassBorder, CircleShape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(ink, CircleShape)
            )
            Text(
                text = "PRO",
                style = FameMono.badge.copy(fontSize = 11.sp),
                color = ink,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun IntervalCounterPill(captured: Int, target: Int, onStop: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "intervalBlink")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "intervalDot"
    )
    Box(
        modifier = Modifier
            .heightIn(min = FilmMinTouch)
            .filmPressable(pressedScale = 0.96f, onClick = onStop)
            .semantics { contentDescription = "Intervalometer $captured of $target. Tap to stop" },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 32.dp)
                .filmGlass(shape = RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .alpha(dotAlpha)
                    .background(FameColors.DangerRed, CircleShape)
            )
            Text(
                text = "INT ${captured.toString().padStart(2, '0')}/${target.toString().padStart(2, '0')}",
                style = FameMono.telemetry,
                color = FameColors.InkInverse,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Histogram
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun HistogramPill(
    histogram: HistogramData,
    mode: HistogramMode
) {
    Box(
        modifier = Modifier
            .size(width = 96.dp, height = 38.dp)
            .filmGlass(shape = RoundedCornerShape(12.dp))
            .semantics { contentDescription = "${mode.label} histogram" }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 4.dp)
        ) {
            when (mode) {
                HistogramMode.LUMA -> {
                    drawHistogramLayer(
                        bins = histogram.luma,
                        fill = Brush.verticalGradient(
                            listOf(FameColors.SunsetEnd.copy(alpha = 0.60f), FameColors.SunsetStart.copy(alpha = 0.06f))
                        ),
                        stroke = FameColors.SunsetEnd,
                        blend = BlendMode.SrcOver
                    )
                }
                HistogramMode.RGB -> {
                    val red = Color(0xFFFF5F5F)
                    val green = Color(0xFF4ADE80)
                    val blue = Color(0xFF60A5FA)
                    drawHistogramLayer(histogram.red, solidFill(red.copy(alpha = 0.45f)), red, BlendMode.Plus)
                    drawHistogramLayer(histogram.green, solidFill(green.copy(alpha = 0.45f)), green, BlendMode.Plus)
                    drawHistogramLayer(histogram.blue, solidFill(blue.copy(alpha = 0.45f)), blue, BlendMode.Plus)
                }
            }
        }
        Text(
            text = mode.label,
            style = FameMono.caption.copy(fontSize = 7.sp, lineHeight = 8.sp, letterSpacing = 0.6.sp),
            color = FameColors.InkInverseSubtle,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 7.dp, top = 3.dp)
        )
    }
}

private fun solidFill(color: Color): Brush = Brush.verticalGradient(listOf(color, color))

/** Smooth 24-bin curve: cubic segments with horizontal tangents at each bin center. */
private fun DrawScope.drawHistogramLayer(
    bins: FloatArray,
    fill: Brush,
    stroke: Color,
    blend: BlendMode
) {
    val n = bins.size
    if (n < 2) return
    val stepX = size.width / (n - 1)
    fun yAt(i: Int): Float = size.height - bins[i].coerceIn(0f, 1f) * size.height * 0.94f

    val line = Path().apply {
        moveTo(0f, yAt(0))
        for (i in 1 until n) {
            val x0 = (i - 1) * stepX
            val x1 = i * stepX
            val mid = (x0 + x1) / 2f
            cubicTo(mid, yAt(i - 1), mid, yAt(i), x1, yAt(i))
        }
    }
    val area = Path().apply {
        addPath(line)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(area, brush = fill, blendMode = blend)
    drawPath(line, color = stroke.copy(alpha = 0.9f), style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round), blendMode = blend)
}
