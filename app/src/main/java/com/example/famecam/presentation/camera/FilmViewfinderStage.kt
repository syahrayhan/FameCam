package com.example.famecam.presentation.camera

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.famecam.data.imaging.FilmImageProcessor
import com.example.famecam.domain.model.AspectMaskOption
import com.example.famecam.domain.model.CompositionGuide
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FocusState
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.HistogramData
import com.example.famecam.domain.model.NormalizedPoint
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.presentation.CameraDrawer
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val SQRT2 = 1.4142135f
private const val LEVEL_TOLERANCE_DEG = 1.5f
private const val PHI_INV = 0.618034f

/**
 * Flagship Fame Cam viewfinder.
 *
 * Renders the live [FilmGlPreview] (GPU colour-graded with the exact capture ColorMatrix)
 * inside an animated aspect-ratio frame, then stacks — back to front:
 *
 *  1. live film-look preview (fade lift → bloom/halation → grain → vignette → optical glass → portrait bokeh)
 *  2. pro overlays (composition guide, aspect mask, zebra / shadow clipping, focus peaking, horizon,
 *     flat-lay crosshair, split-metering reticles, loupe badge)
 *  3. tap-to-focus reticle, shutter flash curtain and the self-timer countdown.
 *
 * @param topChromeInset / bottomChromeInset heights of the translucent chrome above / below the
 *   preview. The frame itself still bleeds under the chrome (cinema-first); these only keep
 *   floating badges and the countdown inside the clear window.
 */
@Composable
fun FilmViewfinderStage(
    uiState: FameCamUiState,
    shutterFlashTrigger: Int,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier,
    topChromeInset: Dp = 0.dp,
    bottomChromeInset: Dp = 0.dp
) {
    val glPreviewState = rememberFilmGlPreviewState()
    // Same 4×5 ColorMatrix FilmImageProcessor bakes into the JPEG → viewfinder == capture.
    val colorMatrix = remember(uiState.computedGrade) {
        FilmImageProcessor.buildColorMatrixValues(uiState.computedGrade)
    }
    val latestUi by rememberUpdatedState(uiState)
    val latestIntent by rememberUpdatedState(onIntent)

    // Aspect ratio mattes: the frame (width / height in portrait) animates smoothly between
    // 3:2, 4:3, 1:1 and the 65:24 XPan cinematic bars.
    val frameRatio by animateFloatAsState(
        targetValue = 1f / uiState.aspectRatio.ratio,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "filmFrameRatio"
    )
    val frameShape = RoundedCornerShape(20.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(FameColors.ViewfinderBg),
        contentAlignment = Alignment.Center
    ) {
        val stageW = maxWidth
        val stageH = maxHeight
        val frameW = minOf(stageW, stageH * frameRatio)
        val frameH = frameW / frameRatio

        // ── The frame ───────────────────────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .size(frameW, frameH)
                .clip(frameShape)
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) latestIntent(FameCamIntent.PinchZoom(zoom))
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val ui = latestUi
                        if (ui.activeDrawer != CameraDrawer.NONE) {
                            latestIntent(FameCamIntent.CloseDrawers)
                            return@detectTapGestures
                        }
                        val request = ui.surfaceRequest ?: return@detectTapGestures
                        val surfacePoint = glPreviewState.mapToSurface(offset, size, request)
                            ?: return@detectTapGestures
                        latestIntent(
                            FameCamIntent.TapToFocus(offset.x, offset.y, surfacePoint.x, surfacePoint.y)
                        )
                    }
                }
        ) {
            val surfaceRequest = uiState.surfaceRequest
            if (surfaceRequest != null) {
                FilmGlPreview(
                    surfaceRequest = surfaceRequest,
                    colorMatrix = colorMatrix,
                    state = glPreviewState,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(
                    color = FameColors.SunsetStart,
                    trackColor = Color.Transparent,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                )
            }

            // 1 ── Live film look ───────────────────────────────────────────────────────────
            FilmLookOverlay(
                grade = uiState.computedGrade,
                optics = uiState.activeOptics,
                isPortrait = uiState.captureMode == FilmCaptureMode.PORTRAIT,
                aperture = uiState.aperture,
                modifier = Modifier.fillMaxSize()
            )

            // 2 ── Pro overlays ─────────────────────────────────────────────────────────────
            val pro = uiState.proTools
            val showGuide = pro.guide != CompositionGuide.OFF &&
                (uiState.isProToolsOpen || uiState.settings.grid != GridMode.NONE)
            if (showGuide) {
                CompositionGuideLayer(
                    guide = pro.guide,
                    flipH = pro.guideFlipH,
                    flipV = pro.guideFlipV,
                    flipDiag = pro.guideFlipDiag,
                    colorHex = pro.guideColorHex,
                    opacity = pro.guideOpacity,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (pro.aspectMask != AspectMaskOption.OFF) {
                AspectMaskLayer(mask = pro.aspectMask, modifier = Modifier.fillMaxSize())
            }

            if (pro.zebra || pro.shadowClip) {
                ClippingIndicators(
                    zebra = pro.zebra,
                    shadow = pro.shadowClip,
                    histogram = uiState.histogram,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (pro.focusPeaking) {
                FocusPeakingBorder(
                    colorHex = pro.peakColorHex,
                    strength = pro.peakStrength,
                    shape = frameShape,
                    modifier = Modifier.fillMaxSize()
                )
            }

            val hasLevelData = uiState.hasOrientationSensor || pro.rollOffset != 0f || pro.pitchOffset != 0f
            val horizonOn = (pro.virtualHorizon || uiState.settings.horizon) && !pro.flatLevel && hasLevelData
            if (horizonOn) {
                HorizonLayer(
                    roll = uiState.orientation.rollDegrees + pro.rollOffset,
                    pitch = uiState.orientation.pitchDegrees + pro.pitchOffset,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (pro.flatLevel) {
                FlatLevelLayer(
                    roll = uiState.orientation.rollDegrees + pro.rollOffset,
                    pitch = uiState.orientation.pitchDegrees + pro.pitchOffset,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (pro.splitMetering) {
                SplitReticle(
                    label = "F",
                    accent = FameColors.SunsetStart,
                    point = pro.splitFocus,
                    frameW = frameW,
                    frameH = frameH,
                    onMove = { x, y -> latestIntent(FameCamIntent.UpdateSplitPoint(true, x, y)) }
                )
                SplitReticle(
                    label = "M",
                    accent = FameColors.UltraHdrInk,
                    point = pro.splitMeter,
                    frameW = frameW,
                    frameH = frameH,
                    onMove = { x, y -> latestIntent(FameCamIntent.UpdateSplitPoint(false, x, y)) }
                )
            }

            // 3 ── Tap-to-focus ─────────────────────────────────────────────────────────────
            FocusReticle(focusState = uiState.focusState, modifier = Modifier.fillMaxSize())

            ShutterFlashCurtain(trigger = shutterFlashTrigger, modifier = Modifier.fillMaxSize())
        }

        // The GL preview is a SurfaceView (composited behind the window), so the frame's rounded
        // clip can't cut it — paint the four corners in the stage colour on top instead.
        if (uiState.surfaceRequest != null) {
            FrameCornerMask(
                cornerRadius = 20.dp,
                color = FameColors.ViewfinderBg,
                modifier = Modifier.size(frameW, frameH)
            )
        }

        // ── Clear-window overlays (kept out from under the HUD and the dock) ───────────────────
        val frameTop = (stageH - frameH) / 2
        var clearTop = maxOf(frameTop, topChromeInset)
        var clearBottom = minOf(frameTop + frameH, stageH - bottomChromeInset)
        if (clearBottom - clearTop < 120.dp) {
            clearTop = frameTop
            clearBottom = frameTop + frameH
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = ((stageW - frameW) / 2).coerceAtLeast(0.dp),
                    end = ((stageW - frameW) / 2).coerceAtLeast(0.dp),
                    top = clearTop.coerceAtLeast(0.dp),
                    bottom = (stageH - clearBottom).coerceAtLeast(0.dp)
                )
        ) {
            val pro = uiState.proTools
            ProBadgeRow(
                peaking = pro.focusPeaking,
                peakStrength = pro.peakStrength,
                zebra = pro.zebra,
                shadowClip = pro.shadowClip,
                loupe = pro.focusLoupe,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = 8.dp)
            )

            val horizonOn = (pro.virtualHorizon || uiState.settings.horizon) && !pro.flatLevel
            AnimatedVisibility(
                visible = horizonOn || pro.flatLevel,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            ) {
                LevelReadout(
                    roll = uiState.orientation.rollDegrees + pro.rollOffset,
                    pitch = uiState.orientation.pitchDegrees + pro.pitchOffset,
                    flat = pro.flatLevel
                )
            }

            CountdownOverlay(
                seconds = uiState.countdownSeconds,
                onCancel = { latestIntent(FameCamIntent.CancelCountdown) },
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// 1. Live film look
// ─────────────────────────────────────────────────────────────────────────────────────────────

private fun Int.toColor(): Color = Color(this)

private fun Color.toGray(): Color {
    val l = 0.2126f * red + 0.7152f * green + 0.0722f * blue
    return Color(l, l, l, alpha)
}

private fun stopsOf(colors: IntArray, stops: FloatArray, mono: Boolean = false): Array<Pair<Float, Color>> =
    Array(colors.size) { i ->
        val c = colors[i].toColor()
        stops[i] to if (mono) c.toGray() else c
    }

@Composable
private fun rememberGrainBrush(): ShaderBrush = remember {
    val tile = 128
    val random = Random(0x5EED)
    val pixels = IntArray(tile * tile) {
        val n = (random.nextFloat() + random.nextFloat()) * 0.5f
        val v = (128f + (n - 0.5f) * 2f * 0.55f * 127f).roundToInt().coerceIn(0, 255)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val bitmap = Bitmap.createBitmap(pixels, tile, tile, Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/**
 * Draws a CSS-like radial gradient: a circle (farthest-corner) or an ellipse matching
 * `ellipse at center`, mirroring `FilmImageProcessor.drawRadialOverlay` so preview == output.
 */
private fun DrawScope.drawRadialLook(
    stops: Array<Pair<Float, Color>>,
    centerX: Float,
    centerY: Float,
    circle: Boolean,
    alpha: Float,
    blendMode: BlendMode
) {
    val cx = size.width * centerX
    val cy = size.height * centerY
    val farX = max(cx, size.width - cx)
    val farY = max(cy, size.height - cy)
    if (circle) {
        val radius = hypot(farX, farY).coerceAtLeast(1f)
        drawRect(
            brush = Brush.radialGradient(*stops, center = Offset(cx, cy), radius = radius),
            alpha = alpha,
            blendMode = blendMode
        )
    } else {
        val rx = (farX * SQRT2).coerceAtLeast(1f)
        val ry = (farY * SQRT2).coerceAtLeast(1f)
        withTransform({ scale(1f, ry / rx, Offset(cx, cy)) }) {
            drawRect(
                brush = Brush.radialGradient(*stops, center = Offset(cx, cy), radius = rx),
                topLeft = Offset(cx - rx, cy - rx),
                size = Size(rx * 2f, rx * 2f),
                alpha = alpha,
                blendMode = blendMode
            )
        }
    }
}

private val PortraitBokehStops: Array<Pair<Float, Color>> = arrayOf(
    0f to Color.Transparent,
    0.40f to Color.Transparent,
    1f to Color(0xB30A0A10)
)
private val PortraitRingStops: Array<Pair<Float, Color>> = arrayOf(
    0f to Color.Transparent,
    0.55f to Color.Transparent,
    0.86f to Color(0x2EFFE6D2),
    1f to Color.Transparent
)

/** Fixed bokeh orb layout: x, y (fractions of the frame) and radius (fraction of short edge). */
private val BokehOrbs: List<Triple<Offset, Float, Float>> = listOf(
    Triple(Offset(0.10f, 0.14f), 0.070f, 0.9f),
    Triple(Offset(0.86f, 0.10f), 0.050f, 0.7f),
    Triple(Offset(0.94f, 0.38f), 0.085f, 0.8f),
    Triple(Offset(0.05f, 0.46f), 0.055f, 0.6f),
    Triple(Offset(0.12f, 0.84f), 0.080f, 0.85f),
    Triple(Offset(0.82f, 0.90f), 0.065f, 0.75f),
    Triple(Offset(0.52f, 0.96f), 0.045f, 0.55f),
    Triple(Offset(0.60f, 0.05f), 0.040f, 0.5f)
)

@Composable
private fun FilmLookOverlay(
    grade: ComputedFilmGrade,
    optics: OpticalGlass,
    isPortrait: Boolean,
    aperture: Float,
    modifier: Modifier = Modifier
) {
    val bloomStops = remember(grade.isMono) {
        stopsOf(FilmImageProcessor.BLOOM_COLORS, FilmImageProcessor.BLOOM_STOPS, grade.isMono)
    }
    val fadeStops = remember { stopsOf(FilmImageProcessor.FADE_COLORS, FilmImageProcessor.FADE_STOPS) }
    val vignetteStops = remember { stopsOf(FilmImageProcessor.VIGNETTE_COLORS, FilmImageProcessor.VIGNETTE_STOPS) }
    val opticsSpec = remember(optics) { FilmImageProcessor.opticsSpec(optics) }
    val opticsStops = remember(opticsSpec, grade.isMono) {
        opticsSpec?.let { stopsOf(it.colors, it.stops, grade.isMono) }
    }
    val grainBrush = rememberGrainBrush()
    val grainOn = grade.grainAlpha > 0.001f

    // Slow grain "shimmer": the tile jumps ~9 times per second (only while grain is visible).
    var grainStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(grainOn) {
        if (!grainOn) return@LaunchedEffect
        while (true) {
            delay(110L)
            grainStep = (grainStep + 1) % 12
        }
    }

    // f/1.4 → strongest bokeh, f/8 → subtle.
    val bokehStrength = ((8.5f - aperture) / 7f).coerceIn(0.12f, 1f)

    Canvas(modifier = modifier) {
        // Shadow fade lift (bottom-up milky screen).
        if (grade.fadeAlpha > 0.001f) {
            drawRect(
                brush = Brush.linearGradient(
                    *fadeStops,
                    start = Offset(0f, size.height),
                    end = Offset(0f, 0f)
                ),
                alpha = grade.fadeAlpha.coerceIn(0f, 1f),
                blendMode = BlendMode.Screen
            )
        }
        // Warm bloom / halation.
        if (grade.bloomAlpha > 0.001f) {
            drawRadialLook(
                stops = bloomStops, centerX = 0.62f, centerY = 0.34f, circle = true,
                alpha = grade.bloomAlpha.coerceIn(0f, 1f), blendMode = BlendMode.Screen
            )
        }
        // Film grain.
        if (grainOn) {
            val dx = (grainStep * 37 % 128).toFloat()
            val dy = (grainStep * 53 % 128).toFloat()
            withTransform({
                translate(dx, dy)
                scale(2f, 2f, Offset.Zero)
            }) {
                drawRect(
                    brush = grainBrush,
                    topLeft = Offset(-128f, -128f),
                    size = Size(size.width / 2f + 256f, size.height / 2f + 256f),
                    alpha = grade.grainAlpha.coerceIn(0f, 1f),
                    blendMode = BlendMode.Overlay
                )
            }
        }
        // Radial vignette.
        if (grade.vignetteAlpha > 0.001f) {
            drawRadialLook(
                stops = vignetteStops, centerX = 0.5f, centerY = 0.5f, circle = false,
                alpha = grade.vignetteAlpha.coerceIn(0f, 1f), blendMode = BlendMode.SrcOver
            )
        }
        // Optical glass glow.
        if (grade.opticsFxAlpha > 0.001f && opticsSpec != null && opticsStops != null) {
            drawRadialLook(
                stops = opticsStops,
                centerX = opticsSpec.centerX, centerY = opticsSpec.centerY, circle = opticsSpec.circle,
                alpha = grade.opticsFxAlpha.coerceIn(0f, 1f), blendMode = BlendMode.Screen
            )
        }
        // Portrait: radial bokeh vignette + soft light orbs near the edges.
        if (isPortrait) {
            drawRadialLook(
                stops = PortraitBokehStops, centerX = 0.5f, centerY = 0.46f, circle = false,
                alpha = 0.45f + 0.55f * bokehStrength, blendMode = BlendMode.SrcOver
            )
            drawRadialLook(
                stops = PortraitRingStops, centerX = 0.5f, centerY = 0.5f, circle = false,
                alpha = 0.5f + 0.5f * bokehStrength, blendMode = BlendMode.Screen
            )
            val short = min(size.width, size.height)
            BokehOrbs.forEach { (pos, r, a) ->
                val c = Offset(size.width * pos.x, size.height * pos.y)
                val radius = short * r * (0.75f + 0.5f * bokehStrength)
                drawCircle(
                    color = Color(0xFFFFE2C8).copy(alpha = 0.16f * a * bokehStrength),
                    radius = radius, center = c, blendMode = BlendMode.Screen
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f * a * bokehStrength),
                    radius = radius, center = c, style = Stroke(width = 0.8.dp.toPx()),
                    blendMode = BlendMode.Screen
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// 2. Pro overlays
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun CompositionGuideLayer(
    guide: CompositionGuide,
    flipH: Boolean,
    flipV: Boolean,
    flipDiag: Boolean,
    colorHex: Long,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    val color = remember(colorHex) { Color(colorHex) }
    // "Diagonal flip" mirrors the direction of the main diagonal for diagonal-based guides and
    // rotates the spiral by 180°.
    val diagonalGuide = guide == CompositionGuide.TRIANGLES || guide == CompositionGuide.DIAGONAL
    val effH = flipH xor (flipDiag && (diagonalGuide || guide == CompositionGuide.SPIRAL))
    val effV = flipV xor (flipDiag && guide == CompositionGuide.SPIRAL)

    Canvas(modifier = modifier) {
        withTransform({
            scale(if (effH) -1f else 1f, if (effV) -1f else 1f, center)
        }) {
            drawGuide(guide, color, opacity.coerceIn(0.05f, 1f))
        }
    }
}

private fun DrawScope.drawGuide(guide: CompositionGuide, color: Color, opacity: Float) {
    val w = size.width
    val h = size.height
    val line = color.copy(alpha = opacity)
    val shade = Color.Black.copy(alpha = 0.34f * opacity)
    val thin = 1.dp.toPx()
    val thick = 2.2.dp.toPx()

    fun seg(a: Offset, b: Offset) {
        drawLine(shade, a, b, thick)
        drawLine(line, a, b, thin)
    }

    when (guide) {
        CompositionGuide.OFF -> Unit

        CompositionGuide.THIRDS -> {
            for (i in 1..2) {
                seg(Offset(w * i / 3f, 0f), Offset(w * i / 3f, h))
                seg(Offset(0f, h * i / 3f), Offset(w, h * i / 3f))
            }
        }

        CompositionGuide.PHI -> {
            val a = 1f - PHI_INV
            val b = PHI_INV
            seg(Offset(w * a, 0f), Offset(w * a, h))
            seg(Offset(w * b, 0f), Offset(w * b, h))
            seg(Offset(0f, h * a), Offset(w, h * a))
            seg(Offset(0f, h * b), Offset(w, h * b))
        }

        CompositionGuide.SPIRAL -> {
            // Golden spiral: successive golden-ratio cuts (left, top, right, bottom, …) with an
            // elliptical quarter arc inside each cut so the curve is continuous.
            var x = 0f
            var y = 0f
            var rw = w
            var rh = h
            for (i in 0 until 10) {
                val cx: Float
                val cy: Float
                val rx: Float
                val ry: Float
                when (i % 4) {
                    0 -> {
                        val sw = rw * PHI_INV
                        cx = x; cy = y; rx = sw; ry = rh
                        x += sw; rw -= sw
                    }
                    1 -> {
                        val sh = rh * PHI_INV
                        cx = x + rw; cy = y; rx = rw; ry = sh
                        y += sh; rh -= sh
                    }
                    2 -> {
                        val sw = rw * PHI_INV
                        cx = x + rw; cy = y + rh; rx = sw; ry = rh
                        rw -= sw
                    }
                    else -> {
                        val sh = rh * PHI_INV
                        cx = x; cy = y + rh; rx = rw; ry = sh
                        rh -= sh
                    }
                }
                val topLeft = Offset(cx - rx, cy - ry)
                val oval = Size(rx * 2f, ry * 2f)
                val start = 90f * (i % 4)
                drawArc(shade, start, 90f, false, topLeft, oval, style = Stroke(thick))
                drawArc(line, start, 90f, false, topLeft, oval, style = Stroke(thin))
            }
            // Faint golden-rectangle cut lines keep the spiral readable on bright scenes.
            val faint = line.copy(alpha = opacity * 0.35f)
            drawLine(faint, Offset(w * PHI_INV, 0f), Offset(w * PHI_INV, h), thin)
        }

        CompositionGuide.TRIANGLES -> {
            val a = Offset(0f, h)
            val b = Offset(w, 0f)
            seg(a, b)
            fun foot(p: Offset): Offset {
                val d = b - a
                val t = ((p.x - a.x) * d.x + (p.y - a.y) * d.y) / (d.x * d.x + d.y * d.y)
                return Offset(a.x + t * d.x, a.y + t * d.y)
            }
            val tl = Offset(0f, 0f)
            val br = Offset(w, h)
            seg(tl, foot(tl))
            seg(br, foot(br))
        }

        CompositionGuide.SYMMETRY -> {
            seg(Offset(w / 2f, 0f), Offset(w / 2f, h))
            seg(Offset(0f, h / 2f), Offset(w, h / 2f))
            val r = min(w, h) * 0.07f
            drawCircle(shade, r, center, style = Stroke(thick))
            drawCircle(line, r, center, style = Stroke(thin))
        }

        CompositionGuide.DIAGONAL -> {
            seg(Offset(0f, 0f), Offset(w, h))
            seg(Offset(w, 0f), Offset(0f, h))
        }

        CompositionGuide.SQUARE -> {
            val s = min(w, h)
            val left = (w - s) / 2f
            val top = (h - s) / 2f
            drawRect(shade, Offset(left, top), Size(s, s), style = Stroke(thick))
            drawRect(line, Offset(left, top), Size(s, s), style = Stroke(thin))
            seg(Offset(w / 2f - 8.dp.toPx(), h / 2f), Offset(w / 2f + 8.dp.toPx(), h / 2f))
            seg(Offset(w / 2f, h / 2f - 8.dp.toPx()), Offset(w / 2f, h / 2f + 8.dp.toPx()))
        }
    }
}

@Composable
private fun AspectMaskLayer(mask: AspectMaskOption, modifier: Modifier = Modifier) {
    val ratio = mask.ratio ?: return
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val windowW: Float
        val windowH: Float
        if (w / h > ratio) {
            windowH = h; windowW = h * ratio
        } else {
            windowW = w; windowH = w / ratio
        }
        val left = (w - windowW) / 2f
        val top = (h - windowH) / 2f
        val dim = Color(0x99000000)
        // Four mattes around the window.
        if (top > 0.5f) {
            drawRect(dim, Offset.Zero, Size(w, top))
            drawRect(dim, Offset(0f, top + windowH), Size(w, h - top - windowH))
        }
        if (left > 0.5f) {
            drawRect(dim, Offset(0f, top), Size(left, windowH))
            drawRect(dim, Offset(left + windowW, top), Size(w - left - windowW, windowH))
        }
        val line = Color(0xB3FFFFFF)
        drawRect(line, Offset(left, top), Size(windowW, windowH), style = Stroke(1.dp.toPx()))
        // Corner brackets.
        val len = 14.dp.toPx()
        val sw = 2.dp.toPx()
        val accent = FameColors.SunsetEnd
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(accent, Offset(x, y), Offset(x + dx * len, y), sw, StrokeCap.Round)
            drawLine(accent, Offset(x, y), Offset(x, y + dy * len), sw, StrokeCap.Round)
        }
        corner(left, top, 1f, 1f)
        corner(left + windowW, top, -1f, 1f)
        corner(left, top + windowH, 1f, -1f)
        corner(left + windowW, top + windowH, -1f, -1f)
    }
}

/**
 * Zebra and shadow-clipping indicators. Real per-pixel analysis is not exposed to the UI, so
 * these are histogram-driven: the stripes / tint intensity follows the mass of the histogram's
 * top (highlights) and bottom (shadows) bins.
 */
@Composable
private fun ClippingIndicators(
    zebra: Boolean,
    shadow: Boolean,
    histogram: HistogramData,
    modifier: Modifier = Modifier
) {
    val highlightMass = (histogram.luma.takeLast(2).sum()).coerceIn(0f, 1f)
    val shadowMass = (histogram.luma.take(2).sum()).coerceIn(0f, 1f)
    val phase = if (zebra) {
        val transition = rememberInfiniteTransition(label = "zebraMarch")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
            label = "zebraPhase"
        ).value
    } else 0f

    Canvas(modifier = modifier) {
        if (zebra && highlightMass > 0.12f) {
            val gap = 12.dp.toPx()
            val bandH = size.height * (0.16f + 0.42f * highlightMass).coerceAtMost(0.6f)
            val strength = (0.4f + highlightMass * 0.6f).coerceAtMost(1f)
            clipRect(0f, 0f, size.width, bandH) {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0x33FFFFFF), Color.Transparent), startY = 0f, endY = bandH
                    )
                )
                var x = -bandH + phase * gap
                while (x < size.width) {
                    drawLine(
                        Color.White.copy(alpha = 0.55f * strength),
                        Offset(x, bandH), Offset(x + bandH, 0f), 2.dp.toPx()
                    )
                    x += gap
                }
            }
        }
        if (shadow && shadowMass > 0.12f) {
            val bandH = size.height * (0.14f + 0.36f * shadowMass).coerceAtMost(0.5f)
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xFF3B82F6).copy(alpha = 0.34f * shadowMass.coerceAtLeast(0.4f))),
                    startY = size.height - bandH, endY = size.height
                ),
                topLeft = Offset(0f, size.height - bandH),
                size = Size(size.width, bandH)
            )
        }
    }
}

@Composable
private fun FocusPeakingBorder(
    colorHex: Long,
    strength: Int,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "peakPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "peakPulseValue"
    )
    val base = (0.25f + 0.55f * (strength / 100f)).coerceIn(0.2f, 0.8f)
    Box(
        modifier = modifier.border(
            width = 2.dp,
            color = Color(colorHex).copy(alpha = base * pulse),
            shape = shape
        )
    )
}

@Composable
private fun HorizonLayer(roll: Float, pitch: Float, modifier: Modifier = Modifier) {
    val rollLevel = abs(roll) <= LEVEL_TOLERANCE_DEG
    val pitchLevel = abs(pitch) <= LEVEL_TOLERANCE_DEG
    val target = when {
        rollLevel && pitchLevel -> FameColors.SuccessGreen
        rollLevel -> FameColors.SunsetEnd // gold: roll is good, pitch still off
        else -> Color.White.copy(alpha = 0.85f)
    }
    val color by animateColorAsState(target, tween(160), label = "horizonColor")
    val shift by animateFloatAsState(pitch.coerceIn(-25f, 25f), spring(stiffness = Spring.StiffnessMediumLow), label = "horizonPitch")
    val angle by animateFloatAsState(roll.coerceIn(-45f, 45f), spring(stiffness = Spring.StiffnessMedium), label = "horizonRoll")

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val half = size.width * 0.30f
        val gap = 20.dp.toPx()
        val sw = 2.dp.toPx()
        // Static reference ticks at the frame center.
        val refInset = size.width * 0.5f - half - 22.dp.toPx()
        val ref = Color.White.copy(alpha = 0.55f)
        drawLine(ref, Offset(refInset, cy), Offset(refInset + 12.dp.toPx(), cy), 1.5.dp.toPx(), StrokeCap.Round)
        drawLine(ref, Offset(size.width - refInset, cy), Offset(size.width - refInset - 12.dp.toPx(), cy), 1.5.dp.toPx(), StrokeCap.Round)

        val shiftStepPx = 3.dp.toPx()
        withTransform({
            translate(0f, shift * shiftStepPx)
            rotate(angle, Offset(cx, cy))
        }) {
            val shade = Color.Black.copy(alpha = 0.35f)
            drawLine(shade, Offset(cx - half, cy), Offset(cx - gap, cy), sw + 1.5.dp.toPx(), StrokeCap.Round)
            drawLine(shade, Offset(cx + gap, cy), Offset(cx + half, cy), sw + 1.5.dp.toPx(), StrokeCap.Round)
            drawLine(color, Offset(cx - half, cy), Offset(cx - gap, cy), sw, StrokeCap.Round)
            drawLine(color, Offset(cx + gap, cy), Offset(cx + half, cy), sw, StrokeCap.Round)
            drawCircle(color, 2.5.dp.toPx(), Offset(cx, cy))
        }
    }
}

@Composable
private fun FlatLevelLayer(roll: Float, pitch: Float, modifier: Modifier = Modifier) {
    // Flat-lay: 0° tilt means the phone is exactly horizontal (|pitch| = 90°). The bubble moves
    // toward the raised edge, in the direction given by the roll angle.
    val tilt = abs(90f - abs(pitch)).coerceAtMost(20f)
    val rad = Math.toRadians(roll.toDouble())
    val level = tilt <= LEVEL_TOLERANCE_DEG
    val target = if (level) FameColors.SuccessGreen else Color.White.copy(alpha = 0.85f)
    val color by animateColorAsState(target, tween(160), label = "flatColor")
    val bubbleX by animateFloatAsState((sin(rad) * tilt).toFloat(), spring(stiffness = Spring.StiffnessMedium), label = "flatX")
    val bubbleY by animateFloatAsState((-cos(rad) * tilt).toFloat(), spring(stiffness = Spring.StiffnessMedium), label = "flatY")

    Canvas(modifier = modifier) {
        val c = center
        val arm = 46.dp.toPx()
        val ring = 22.dp.toPx()
        val shade = Color.Black.copy(alpha = 0.35f)
        val sw = 1.5.dp.toPx()
        fun cross(col: Color, w: Float) {
            drawLine(col, Offset(c.x - arm, c.y), Offset(c.x - ring - 4.dp.toPx(), c.y), w, StrokeCap.Round)
            drawLine(col, Offset(c.x + ring + 4.dp.toPx(), c.y), Offset(c.x + arm, c.y), w, StrokeCap.Round)
            drawLine(col, Offset(c.x, c.y - arm), Offset(c.x, c.y - ring - 4.dp.toPx()), w, StrokeCap.Round)
            drawLine(col, Offset(c.x, c.y + ring + 4.dp.toPx()), Offset(c.x, c.y + arm), w, StrokeCap.Round)
        }
        cross(shade, sw + 1.5.dp.toPx())
        cross(color, sw)
        drawCircle(shade, ring, c, style = Stroke(sw + 1.5.dp.toPx()))
        drawCircle(color.copy(alpha = 0.7f), ring, c, style = Stroke(sw))
        val k = 3.dp.toPx()
        val bubble = Offset(c.x + bubbleX * k, c.y + bubbleY * k)
        drawCircle(color.copy(alpha = 0.22f), 11.dp.toPx(), bubble)
        drawCircle(color, 11.dp.toPx(), bubble, style = Stroke(sw))
        drawCircle(color, 2.dp.toPx(), bubble)
    }
}

@Composable
private fun SplitReticle(
    label: String,
    accent: Color,
    point: NormalizedPoint,
    frameW: Dp,
    frameH: Dp,
    onMove: (Float, Float) -> Unit
) {
    val density = LocalDensity.current
    val wPx = with(density) { frameW.toPx() }
    val hPx = with(density) { frameH.toPx() }
    val sizeDp = 56.dp
    val halfPx = with(density) { (sizeDp / 2).roundToPx() }
    val latestPoint by rememberUpdatedState(point)
    val latestMove by rememberUpdatedState(onMove)
    var dragging by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (dragging) 1.18f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "splitScale"
    )

    Box(
        modifier = Modifier
            .offset { IntOffset((point.x * wPx).roundToInt() - halfPx, (point.y * hPx).roundToInt() - halfPx) }
            .size(sizeDp)
            .pointerInput(wPx, hPx) {
                var acc = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        acc = Offset(latestPoint.x * wPx, latestPoint.y * hPx)
                        dragging = true
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                ) { change, drag ->
                    change.consume()
                    acc = Offset(
                        (acc.x + drag.x).coerceIn(0f, wPx),
                        (acc.y + drag.y).coerceIn(0f, hPx)
                    )
                    latestMove((acc.x / wPx).coerceIn(0f, 1f), (acc.y / hPx).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            val r = size.minDimension / 2f - 2.dp.toPx()
            drawCircle(Color.Black.copy(alpha = 0.30f), r + 1.5.dp.toPx(), style = Stroke(3.dp.toPx()))
            drawCircle(accent, r, style = Stroke(1.8.dp.toPx()))
            drawCircle(accent.copy(alpha = 0.14f), r)
            val t = 5.dp.toPx()
            drawLine(accent, Offset(center.x, center.y - r), Offset(center.x, center.y - r + t), 1.8.dp.toPx())
            drawLine(accent, Offset(center.x, center.y + r), Offset(center.x, center.y + r - t), 1.8.dp.toPx())
            drawLine(accent, Offset(center.x - r, center.y), Offset(center.x - r + t, center.y), 1.8.dp.toPx())
            drawLine(accent, Offset(center.x + r, center.y), Offset(center.x + r - t, center.y), 1.8.dp.toPx())
        }
        Text(
            text = label,
            style = FameMono.badge.copy(fontSize = 13.sp),
            color = accent,
            textAlign = TextAlign.Center
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Badges & readouts
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun StageBadge(
    text: String,
    dot: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .filmGlass(shape = RoundedCornerShape(11.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leading != null) leading() else Box(
            Modifier
                .size(6.dp)
                .background(dot, CircleShape)
        )
        Text(
            text = text,
            style = FameMono.badge,
            color = FameColors.InkInverse,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ProBadgeRow(
    peaking: Boolean,
    peakStrength: Int,
    zebra: Boolean,
    shadowClip: Boolean,
    loupe: Int,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AnimatedVisibility(visible = peaking, enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.9f), exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.9f)) {
            StageBadge(text = "PEAK $peakStrength", dot = FameColors.DangerRed)
        }
        AnimatedVisibility(visible = zebra, enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.9f), exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.9f)) {
            StageBadge(text = "ZEBRA", dot = Color.White)
        }
        AnimatedVisibility(visible = shadowClip, enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.9f), exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.9f)) {
            StageBadge(text = "SHADOW", dot = Color(0xFF3B82F6))
        }
        AnimatedVisibility(visible = loupe > 1, enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.9f), exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.9f)) {
            StageBadge(
                text = "LOUPE ${loupe}×",
                dot = FameColors.SunsetEnd,
                leading = {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = null,
                        tint = FameColors.SunsetEnd,
                        modifier = Modifier.size(13.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun LevelReadout(roll: Float, pitch: Float, flat: Boolean) {
    val rollText = String.format(Locale.US, "%+.1f°", roll)
    val tiltText = if (flat) {
        String.format(Locale.US, "%.1f°", abs(90f - abs(pitch)))
    } else {
        String.format(Locale.US, "%+.1f°", pitch)
    }
    val level = if (flat) abs(90f - abs(pitch)) <= LEVEL_TOLERANCE_DEG
    else abs(roll) <= LEVEL_TOLERANCE_DEG && abs(pitch) <= LEVEL_TOLERANCE_DEG
    StageBadge(
        text = if (flat) "FLAT $tiltText" else "R $rollText  P $tiltText",
        dot = if (level) FameColors.SuccessGreen else Color.White.copy(alpha = 0.7f)
    )
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// 3. Focus, flash, countdown
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun FocusReticle(focusState: FocusState, modifier: Modifier = Modifier) {
    val coords: Offset? = when (focusState) {
        FocusState.Idle -> null
        is FocusState.Focusing -> Offset(focusState.x, focusState.y)
        is FocusState.Focused -> Offset(focusState.x, focusState.y)
    }
    var lastCoords by remember { mutableStateOf(Offset.Zero) }
    SideEffect { if (coords != null) lastCoords = coords }
    val shown = coords ?: lastCoords

    val focusing = focusState is FocusState.Focusing
    val failed = focusState is FocusState.Focused && !focusState.succeeded
    val scale by animateFloatAsState(
        targetValue = if (focusing) 1.22f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "focusReticleScale"
    )
    val transition = rememberInfiniteTransition(label = "focusPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "focusPulseValue"
    )
    val reticleDp = 76.dp
    val halfPx = with(LocalDensity.current) { (reticleDp / 2).roundToPx() }

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = coords != null,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 1.5f, animationSpec = tween(220)),
            exit = fadeOut(tween(280))
        ) {
            Canvas(
                modifier = Modifier
                    .offset { IntOffset(shown.x.roundToInt() - halfPx, shown.y.roundToInt() - halfPx) }
                    .size(reticleDp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
            ) {
                val r = size.minDimension / 2f - 4.dp.toPx()
                val stroke = 2.dp.toPx()
                val ringAlpha = if (focusing) pulse else 1f
                val brush: Brush = if (failed) {
                    Brush.linearGradient(listOf(FameColors.DangerRed, FameColors.DangerRed))
                } else {
                    Brush.linearGradient(
                        listOf(FameColors.SunsetStart, FameColors.SunsetEnd),
                        start = Offset(0f, 0f), end = Offset(size.width, size.height)
                    )
                }
                drawCircle(Color.Black.copy(alpha = 0.25f), r + 1.dp.toPx(), style = Stroke(stroke + 2.dp.toPx()))
                drawCircle(brush = brush, radius = r, style = Stroke(stroke), alpha = ringAlpha)
                drawCircle(brush = brush, radius = r * 0.62f, style = Stroke(1.dp.toPx()), alpha = 0.45f * ringAlpha)
                val t = 7.dp.toPx()
                val c = center
                drawLine(brush, Offset(c.x, c.y - r), Offset(c.x, c.y - r + t), stroke, StrokeCap.Round, alpha = ringAlpha)
                drawLine(brush, Offset(c.x, c.y + r), Offset(c.x, c.y + r - t), stroke, StrokeCap.Round, alpha = ringAlpha)
                drawLine(brush, Offset(c.x - r, c.y), Offset(c.x - r + t, c.y), stroke, StrokeCap.Round, alpha = ringAlpha)
                drawLine(brush, Offset(c.x + r, c.y), Offset(c.x + r - t, c.y), stroke, StrokeCap.Round, alpha = ringAlpha)
                drawCircle(brush = brush, radius = 2.5.dp.toPx(), center = c)
            }
        }
    }
}

@Composable
private fun ShutterFlashCurtain(trigger: Int, modifier: Modifier = Modifier) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            alpha.snapTo(0.9f)
            alpha.animateTo(0f, animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing))
        }
    }
    if (alpha.value > 0.01f) {
        Box(
            modifier = modifier.background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = alpha.value),
                        Color(0xFFFFE9D6).copy(alpha = alpha.value * 0.8f)
                    )
                )
            )
        )
    }
}

@Composable
private fun CountdownOverlay(seconds: Int, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var lastSeconds by remember { mutableIntStateOf(0) }
    if (seconds > 0 && seconds != lastSeconds) lastSeconds = seconds

    AnimatedVisibility(
        visible = seconds > 0,
        enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.85f),
        exit = fadeOut(tween(160)) + scaleOut(targetScale = 1.1f),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AnimatedContent(
                targetState = lastSeconds,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 1.35f, animationSpec = tween(260))) togetherWith
                        (fadeOut(tween(140)) + scaleOut(targetScale = 0.8f))
                },
                label = "countdownDigit"
            ) { value ->
                Text(
                    text = value.toString(),
                    style = FameMono.readoutLarge.copy(fontSize = 96.sp, lineHeight = 100.sp, fontWeight = FontWeight.Light),
                    color = Color.White
                )
            }
            Row(
                modifier = Modifier
                    .filmGlass(shape = CircleShape, heavy = true)
                    .heightIn(min = FilmMinTouch)
                    .filmPressable(pressedScale = 0.95f, onClick = onCancel)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = FameColors.SunsetEnd,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "CANCEL TIMER",
                    style = FameMono.badge,
                    color = FameColors.InkInverse,
                    maxLines = 1
                )
            }
        }
    }
}


/** Covers the area between a rectangle and its rounded-rect inset with [color]. */
@Composable
private fun FrameCornerMask(cornerRadius: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val r = cornerRadius.toPx()
        val path = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            addRoundRect(
                RoundRect(
                    0f, 0f, size.width, size.height,
                    CornerRadius(r, r)
                )
            )
        }
        drawPath(path, color)
    }
}
