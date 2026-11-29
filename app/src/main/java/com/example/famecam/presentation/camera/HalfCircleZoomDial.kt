package com.example.famecam.presentation.camera

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.famecam.domain.model.LENS_STOPS
import com.example.famecam.domain.model.LensStop
import com.example.famecam.domain.model.ZOOM_MAX
import com.example.famecam.domain.model.ZOOM_MIN
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

// Dial geometry. The arc is a shallow circular segment: 210dp wide, 64dp tall.
private val DialWidth = 210.dp
private val DialHeight = 64.dp
private val DialRadius = 112.dp
private val DialApexInset = 9.dp
private const val DIAL_HALF_ANGLE_DEG = 56f
private const val MICRO_STEP = 0.1f
private const val SNAP_LOG_TOLERANCE = 0.035f

private val ZOOM_LOG_SPAN: Float = ln(ZOOM_MAX / ZOOM_MIN)

private fun zoomToFraction(zoom: Float): Float =
    (ln(zoom.coerceIn(ZOOM_MIN, ZOOM_MAX) / ZOOM_MIN) / ZOOM_LOG_SPAN).coerceIn(0f, 1f)

private fun fractionToZoom(fraction: Float): Float =
    ZOOM_MIN * exp(fraction.coerceIn(0f, 1f) * ZOOM_LOG_SPAN)

/**
 * Precision tactile zoom dial: an engraved shallow arc with a sunset-amber progress sweep, six
 * prime-lens detents and a glowing thumb that can be dragged anywhere along the arc.
 *
 * Zoom is mapped logarithmically (so 0.5×→5× feels even) and the drag detents onto each prime
 * focal length like a real lens ring.
 *
 * @param zoomRatio current logical zoom in [ZOOM_MIN]..[ZOOM_MAX]
 * @param activeLensMm virtual prime currently snapped to, or null for free zoom
 * @param focalLengthLabel e.g. `35mm` — shown in the mono readout
 */
@Composable
fun HalfCircleZoomDial(
    zoomRatio: Float,
    activeLensMm: Int?,
    focalLengthLabel: String,
    onSetZoom: (Float) -> Unit,
    onStepZoom: (Float) -> Unit,
    onSelectLensStop: (LensStop) -> Unit,
    modifier: Modifier = Modifier
) {
    val rowWidth = DialWidth + 44.dp * 2
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // Header: caption + mono readout.
        Row(
            modifier = Modifier.width(rowWidth),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "FOCAL LENGTH",
                style = FameTypography.sectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.4.sp),
                color = FameColors.InkInverseSubtle,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$focalLengthLabel · ${String.format(Locale.US, "%.1f", zoomRatio)}×",
                style = FameMono.telemetry,
                color = FameColors.SunsetEnd,
                maxLines = 1,
                softWrap = false
            )
        }

        // [−]  arc  [+]
        Row(
            modifier = Modifier.width(rowWidth),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilmIconButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "Zoom out",
                onClick = { onStepZoom(-MICRO_STEP) },
                modifier = Modifier.filmGlass(CircleShape),
                enabled = zoomRatio > ZOOM_MIN + 0.001f
            )
            ZoomArc(
                zoomRatio = zoomRatio,
                activeLensMm = activeLensMm,
                onSetZoom = onSetZoom,
                onSelectLensStop = onSelectLensStop,
                modifier = Modifier.size(DialWidth, DialHeight)
            )
            FilmIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Zoom in",
                onClick = { onStepZoom(MICRO_STEP) },
                modifier = Modifier.filmGlass(CircleShape),
                enabled = zoomRatio < ZOOM_MAX - 0.001f
            )
        }

        // Prime lens stops.
        Row(
            modifier = Modifier.width(rowWidth),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LENS_STOPS.forEach { stop ->
                FilmChip(
                    label = stop.label,
                    selected = activeLensMm == stop.mm,
                    onClick = { onSelectLensStop(stop) },
                    mono = true,
                    horizontalPadding = 5.dp,
                    textStyle = FameMono.telemetry.copy(fontSize = 10.sp, letterSpacing = 0.sp)
                )
            }
        }
    }
}

@Composable
private fun ZoomArc(
    zoomRatio: Float,
    activeLensMm: Int?,
    onSetZoom: (Float) -> Unit,
    onSelectLensStop: (LensStop) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestSetZoom by rememberUpdatedState(onSetZoom)
    val latestSelectStop by rememberUpdatedState(onSelectLensStop)
    var dragging by remember { mutableStateOf(false) }
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.25f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "dialThumbScale"
    )
    val fraction = zoomToFraction(zoomRatio)

    Box(
        modifier = modifier
            .semantics {
                contentDescription = "Zoom dial, ${String.format(Locale.US, "%.1f", zoomRatio)} times"
            }
            .pointerInput(Unit) {
                val radius = DialRadius.toPx()
                val cx = size.width / 2f
                val cy = DialApexInset.toPx() + radius
                var snappedMm: Int? = null

                fun commit(pos: Offset) {
                    val phi = Math.toDegrees(atan2((pos.x - cx).toDouble(), (cy - pos.y).toDouble())).toFloat()
                        .coerceIn(-DIAL_HALF_ANGLE_DEG, DIAL_HALF_ANGLE_DEG)
                    val f = (phi + DIAL_HALF_ANGLE_DEG) / (2f * DIAL_HALF_ANGLE_DEG)
                    val zoom = fractionToZoom(f)
                    val near = LENS_STOPS.firstOrNull { abs(ln(zoom / it.zoom)) < SNAP_LOG_TOLERANCE }
                    if (near != null) {
                        // Detent: select once on entry, then hold until the finger leaves the notch.
                        if (snappedMm != near.mm) {
                            snappedMm = near.mm
                            latestSelectStop(near)
                        }
                    } else {
                        snappedMm = null
                        latestSetZoom(zoom)
                    }
                }

                detectDragGestures(
                    onDragStart = { pos ->
                        dragging = true
                        snappedMm = null
                        commit(pos)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                ) { change, _ ->
                    change.consume()
                    commit(change.position)
                }
            }
            .pointerInput(Unit) {
                val radius = DialRadius.toPx()
                val cx = size.width / 2f
                val cy = DialApexInset.toPx() + radius
                detectTapGestures { pos ->
                    val phi = Math.toDegrees(atan2((pos.x - cx).toDouble(), (cy - pos.y).toDouble())).toFloat()
                        .coerceIn(-DIAL_HALF_ANGLE_DEG, DIAL_HALF_ANGLE_DEG)
                    val f = (phi + DIAL_HALF_ANGLE_DEG) / (2f * DIAL_HALF_ANGLE_DEG)
                    val zoom = fractionToZoom(f)
                    val near = LENS_STOPS.firstOrNull { abs(ln(zoom / it.zoom)) < SNAP_LOG_TOLERANCE * 2f }
                    if (near != null) latestSelectStop(near) else latestSetZoom(zoom)
                }
            }
    ) {
        Canvas(modifier = Modifier.size(DialWidth, DialHeight)) {
            val radius = DialRadius.toPx()
            val cx = size.width / 2f
            val cy = DialApexInset.toPx() + radius
            val arcTopLeft = Offset(cx - radius, cy - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val startAngle = -90f - DIAL_HALF_ANGLE_DEG
            val sweepTotal = DIAL_HALF_ANGLE_DEG * 2f

            fun pointAt(f: Float, r: Float = radius): Offset {
                val phi = Math.toRadians((-DIAL_HALF_ANGLE_DEG + sweepTotal * f).toDouble())
                return Offset(cx + r * sin(phi).toFloat(), cy - r * cos(phi).toFloat())
            }

            // Engraved groove: dark channel + lower highlight lip.
            drawArc(
                color = Color(0x80000000), startAngle = startAngle, sweepAngle = sweepTotal, useCenter = false,
                topLeft = arcTopLeft, size = arcSize,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0x1FFFFFFF), startAngle = startAngle, sweepAngle = sweepTotal, useCenter = false,
                topLeft = arcTopLeft + Offset(0f, 1.2.dp.toPx()), size = arcSize,
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0x26FFFFFF), startAngle = startAngle, sweepAngle = sweepTotal, useCenter = false,
                topLeft = arcTopLeft, size = arcSize,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            // Fine graduation ticks just inside the groove.
            for (i in 0..20) {
                val f = i / 20f
                val major = i % 4 == 0
                drawLine(
                    color = Color.White.copy(alpha = if (major) 0.22f else 0.12f),
                    start = pointAt(f, radius - 8.dp.toPx()),
                    end = pointAt(f, radius - (if (major) 13.dp else 11.dp).toPx()),
                    strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round
                )
            }

            // Sunset progress sweep.
            if (fraction > 0.002f) {
                drawArc(
                    brush = Brush.horizontalGradient(
                        colors = listOf(FameColors.SunsetStart, FameColors.SunsetEnd),
                        startX = 0f, endX = size.width
                    ),
                    startAngle = startAngle, sweepAngle = sweepTotal * fraction, useCenter = false,
                    topLeft = arcTopLeft, size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Prime stop detent dots.
            LENS_STOPS.forEach { stop ->
                val f = zoomToFraction(stop.zoom)
                val p = pointAt(f)
                val isActive = activeLensMm == stop.mm
                val passed = f <= fraction + 0.001f
                when {
                    isActive -> {
                        drawCircle(FameColors.SunsetStart.copy(alpha = 0.35f), 7.dp.toPx(), p)
                        drawCircle(FameColors.PeachActiveBg, 3.6.dp.toPx(), p)
                    }
                    passed -> drawCircle(FameColors.SunsetEnd.copy(alpha = 0.85f), 2.6.dp.toPx(), p)
                    else -> drawCircle(Color.White.copy(alpha = 0.42f), 2.6.dp.toPx(), p)
                }
            }

            // Glowing thumb.
            val thumb = pointAt(fraction)
            val s = thumbScale
            drawCircle(FameColors.SunsetStart.copy(alpha = 0.22f), 15.dp.toPx() * s, thumb)
            drawCircle(FameColors.SunsetStart.copy(alpha = 0.30f), 10.5.dp.toPx() * s, thumb)
            drawCircle(Color(0x66000000), 8.dp.toPx() * s, thumb + Offset(0f, 1.dp.toPx()))
            drawCircle(Color.White, 7.dp.toPx() * s, thumb)
            drawCircle(brush = FameColors.SunsetBrush, radius = 3.dp.toPx() * s, center = thumb)
        }
    }
}
