package com.example.famecam.presentation.camera.components

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.SurfaceRequest
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.AspectRatioOption
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.FocusState
import com.example.famecam.domain.model.GridMode
import com.example.famecam.ui.theme.ChampagneGold
import com.example.famecam.ui.theme.CinemaCrimson
import com.example.famecam.ui.theme.GlassSurface
import com.example.famecam.ui.theme.GridLineColor
import com.example.famecam.ui.theme.GridLineShadow
import com.example.famecam.ui.theme.HairlineBorder
import com.example.famecam.ui.theme.ObsidianBlack
import com.example.famecam.ui.theme.PureWhite
import com.example.famecam.ui.theme.SoftWhite
import kotlin.math.roundToInt

/**
 * Isolated Viewfinder Stage using Compose-native [CameraXViewfinder] in [ImplementationMode.EXTERNAL]
 * for minimum preview latency and lowest power consumption.
 *
 * Isolates all high-frequency overlays (grid, focus reticle, shutter flash, countdown)
 * in sibling composables so UI state updates never force unnecessary viewfinder re-allocation.
 */
@Composable
fun ViewfinderStage(
    surfaceRequest: SurfaceRequest?,
    aspectRatio: AspectRatioOption,
    gridMode: GridMode,
    focusState: FocusState,
    capabilities: CameraCapabilities,
    exposureIndex: Int,
    isExposureSliderVisible: Boolean,
    countdownSeconds: Int?,
    shutterFlashTrigger: Int,
    onTapToFocus: (uiX: Float, uiY: Float, surfaceX: Float, surfaceY: Float) -> Unit,
    onPinchZoom: (factor: Float) -> Unit,
    onExposureChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val coordinateTransformer = remember { MutableCoordinateTransformer() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentAlignment = Alignment.Center
    ) {
        val frameModifier = if (aspectRatio == AspectRatioOption.RATIO_4_3) {
            Modifier
                .fillMaxSize()
                .aspectRatio(AspectRatioOption.RATIO_4_3.ratioValue, matchHeightConstraintsFirst = false)
                .clip(RoundedCornerShape(24.dp))
        } else {
            Modifier.fillMaxSize()
        }

        Box(
            modifier = frameModifier
                .background(ObsidianBlack)
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            onPinchZoom(zoom)
                        }
                    }
                }
                .pointerInput(surfaceRequest) {
                    detectTapGestures { offset ->
                        if (surfaceRequest == null) return@detectTapGestures
                        val surfacePoint = with(coordinateTransformer) {
                            runCatching { offset.transform() }.getOrNull()
                        } ?: return@detectTapGestures
                        onTapToFocus(offset.x, offset.y, surfacePoint.x, surfacePoint.y)
                    }
                }
        ) {
            if (surfaceRequest != null) {
                CameraXViewfinder(
                    surfaceRequest = surfaceRequest,
                    coordinateTransformer = coordinateTransformer,
                    implementationMode = ImplementationMode.EXTERNAL,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (gridMode != GridMode.NONE) {
                CompositionGridOverlay(
                    gridMode = gridMode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            FocusReticleOverlay(
                focusState = focusState,
                modifier = Modifier.fillMaxSize()
            )

            ShutterFlashOverlay(
                trigger = shutterFlashTrigger,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Inline Exposure Slider along the right edge when tapping to focus
        AnimatedVisibility(
            visible = isExposureSliderVisible && capabilities.supportsExposureCompensation,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f),
            exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
        ) {
            InlineExposureControl(
                exposureIndex = exposureIndex,
                minIndex = capabilities.exposureIndexMin,
                maxIndex = capabilities.exposureIndexMax,
                stepEv = capabilities.exposureStepEv,
                onExposureChange = onExposureChange
            )
        }

        // Self-timer editorial countdown overlay
        AnimatedVisibility(
            visible = countdownSeconds != null,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 1.15f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            countdownSeconds?.let { seconds ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = seconds.toString(),
                        style = MaterialTheme.typography.displayLarge,
                        color = PureWhite
                    )
                    Text(
                        text = "TAP SHUTTER TO CANCEL",
                        style = MaterialTheme.typography.labelSmall,
                        color = SoftWhite,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(GlassSurface)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompositionGridOverlay(
    gridMode: GridMode,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.dp.toPx()
        val shadowPx = 2.dp.toPx()

        fun drawGuideLine(start: Offset, end: Offset) {
            drawLine(color = GridLineShadow, start = start, end = end, strokeWidth = shadowPx)
            drawLine(color = GridLineColor, start = start, end = end, strokeWidth = strokePx)
        }

        when (gridMode) {
            GridMode.NONE -> Unit
            GridMode.RULE_OF_THIRDS -> {
                val thirdW = size.width / 3f
                val thirdH = size.height / 3f
                drawGuideLine(Offset(thirdW, 0f), Offset(thirdW, size.height))
                drawGuideLine(Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height))
                drawGuideLine(Offset(0f, thirdH), Offset(size.width, thirdH))
                drawGuideLine(Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f))
            }

            GridMode.GOLDEN_RATIO -> {
                val phi1 = 0.382f
                val phi2 = 0.618f
                drawGuideLine(Offset(size.width * phi1, 0f), Offset(size.width * phi1, size.height))
                drawGuideLine(Offset(size.width * phi2, 0f), Offset(size.width * phi2, size.height))
                drawGuideLine(Offset(0f, size.height * phi1), Offset(size.width, size.height * phi1))
                drawGuideLine(Offset(0f, size.height * phi2), Offset(size.width, size.height * phi2))
            }

            GridMode.SQUARE -> {
                val squareSize = minOf(size.width, size.height)
                val top = (size.height - squareSize) / 2f
                val bottom = top + squareSize
                drawGuideLine(Offset(0f, top), Offset(size.width, top))
                drawGuideLine(Offset(0f, bottom), Offset(size.width, bottom))
            }
        }
    }
}

@Composable
private fun FocusReticleOverlay(
    focusState: FocusState,
    modifier: Modifier = Modifier
) {
    val coords = when (focusState) {
        FocusState.Idle -> null
        is FocusState.Focusing -> focusState.x to focusState.y
        is FocusState.Focused -> focusState.x to focusState.y
    }

    val isFocusing = focusState is FocusState.Focusing
    val reticleColor = when (focusState) {
        is FocusState.Focused -> if (focusState.succeeded) ChampagneGold else CinemaCrimson
        else -> PureWhite
    }

    val scale by animateFloatAsState(
        targetValue = if (isFocusing) 1.16f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "focusReticleScale"
    )

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = coords != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(260))
        ) {
            coords?.let { (x, y) ->
                val reticleSizeDp = 72.dp
                Box(
                    modifier = Modifier
                        .offset {
                            val halfPx = (reticleSizeDp.toPx() / 2f).roundToInt()
                            IntOffset(x.roundToInt() - halfPx, y.roundToInt() - halfPx)
                        }
                        .size(reticleSizeDp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 1.8.dp.toPx()
                        val corner = size.width * 0.22f
                        // Subtle outer circle
                        drawCircle(
                            color = reticleColor.copy(alpha = 0.25f),
                            radius = size.minDimension / 2f,
                            style = Stroke(width = 1.dp.toPx())
                        )
                        // Precision pro corner brackets
                        // Top-left
                        drawLine(reticleColor, Offset(0f, 0f), Offset(corner, 0f), stroke)
                        drawLine(reticleColor, Offset(0f, 0f), Offset(0f, corner), stroke)
                        // Top-right
                        drawLine(reticleColor, Offset(size.width, 0f), Offset(size.width - corner, 0f), stroke)
                        drawLine(reticleColor, Offset(size.width, 0f), Offset(size.width, corner), stroke)
                        // Bottom-left
                        drawLine(reticleColor, Offset(0f, size.height), Offset(corner, size.height), stroke)
                        drawLine(reticleColor, Offset(0f, size.height), Offset(0f, size.height - corner), stroke)
                        // Bottom-right
                        drawLine(reticleColor, Offset(size.width, size.height), Offset(size.width - corner, size.height), stroke)
                        drawLine(reticleColor, Offset(size.width, size.height), Offset(size.width, size.height - corner), stroke)
                        // Center pinpoint dot
                        drawCircle(
                            color = reticleColor,
                            radius = 2.5.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineExposureControl(
    exposureIndex: Int,
    minIndex: Int,
    maxIndex: Int,
    stepEv: Float,
    onExposureChange: (Int) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(GlassSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.WbSunny,
            contentDescription = null,
            tint = ChampagneGold,
            modifier = Modifier.size(16.dp)
        )
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(148.dp),
            contentAlignment = Alignment.Center
        ) {
            Slider(
                value = exposureIndex.toFloat(),
                onValueChange = { onExposureChange(it.roundToInt()) },
                valueRange = minIndex.toFloat()..maxIndex.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = ChampagneGold,
                    activeTrackColor = ChampagneGold,
                    inactiveTrackColor = HairlineBorder
                ),
                modifier = Modifier
                    .width(148.dp)
                    .graphicsLayer {
                        rotationZ = -90f
                        transformOrigin = TransformOrigin.Center
                    }
            )
        }
        Text(
            text = Formatters.formatExposureEv(exposureIndex, stepEv),
            style = MaterialTheme.typography.labelSmall,
            color = PureWhite
        )
    }
}

@Composable
private fun ShutterFlashOverlay(
    trigger: Int,
    modifier: Modifier = Modifier
) {
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(trigger) {
        if (trigger > 0) {
            alpha.snapTo(0.75f)
            alpha.animateTo(0f, animationSpec = tween(durationMillis = 160))
        }
    }

    if (alpha.value > 0.01f) {
        Box(
            modifier = modifier.background(Color.White.copy(alpha = alpha.value))
        )
    }
}
