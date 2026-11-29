package com.example.famecam.presentation.camera.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.famecam.R
import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.CapturedMedia
import com.example.famecam.ui.theme.ChampagneGold
import com.example.famecam.ui.theme.CinemaCrimson
import com.example.famecam.ui.theme.GlassSurface
import com.example.famecam.ui.theme.HairlineBorder
import com.example.famecam.ui.theme.MutedSilver
import com.example.famecam.ui.theme.ObsidianBlack
import com.example.famecam.ui.theme.PureWhite
import kotlin.math.abs

@Composable
fun BottomControlDeck(
    captureMode: CaptureMode,
    zoomRatio: Float,
    zoomPresets: List<Float>,
    canSwitchLens: Boolean,
    isRecording: Boolean,
    isRecordingPaused: Boolean,
    isCountdownActive: Boolean,
    latestMedia: CapturedMedia?,
    onSelectZoomPreset: (Float) -> Unit,
    onSelectCaptureMode: (CaptureMode) -> Unit,
    onShutterPressed: () -> Unit,
    onTogglePauseRecording: () -> Unit,
    onFlipCamera: () -> Unit,
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        ObsidianBlack.copy(alpha = 0.72f),
                        ObsidianBlack.copy(alpha = 0.94f)
                    )
                )
            )
            .navigationBarsPadding()
            .padding(top = 12.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Zoom Preset Pills
        if (zoomPresets.size > 1) {
            ZoomPresetBar(
                currentZoom = zoomRatio,
                presets = zoomPresets,
                onSelectPreset = onSelectZoomPreset
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        // 2. Mode Switcher (Hidden during active recording for focus)
        AnimatedVisibility(
            visible = !isRecording,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            ModeSwitcherRow(
                selectedMode = captureMode,
                onSelectMode = onSelectCaptureMode
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 3. Primary Shutter Row: Gallery/Pause | Tactile Shutter | Flip Camera
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Slot: Pause/Resume during video recording, otherwise Gallery thumbnail
            if (isRecording) {
                CircularGlassButton(
                    onClick = onTogglePauseRecording
                ) {
                    Icon(
                        imageVector = if (isRecordingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = stringResource(
                            if (isRecordingPaused) R.string.cd_resume_recording else R.string.cd_pause_recording
                        ),
                        tint = if (isRecordingPaused) ChampagneGold else PureWhite,
                        modifier = Modifier.size(26.dp)
                    )
                }
            } else {
                GalleryThumbnailButton(
                    latestMedia = latestMedia,
                    onClick = onOpenGallery
                )
            }

            // Center Slot: Pro Shutter Button
            TactileShutterButton(
                captureMode = captureMode,
                isRecording = isRecording,
                isCountdownActive = isCountdownActive,
                onClick = onShutterPressed
            )

            // Right Slot: Flip Camera
            var flipRotationTarget by remember { mutableFloatStateOf(0f) }
            val flipRotation by animateFloatAsState(
                targetValue = flipRotationTarget,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "flipRotation"
            )
            CircularGlassButton(
                enabled = canSwitchLens && !isRecording,
                onClick = {
                    flipRotationTarget += 180f
                    onFlipCamera()
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cameraswitch,
                    contentDescription = stringResource(R.string.cd_switch_camera),
                    tint = if (canSwitchLens && !isRecording) PureWhite else MutedSilver.copy(alpha = 0.35f),
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = flipRotation }
                )
            }
        }
    }
}

@Composable
private fun ZoomPresetBar(
    currentZoom: Float,
    presets: List<Float>,
    onSelectPreset: (Float) -> Unit
) {
    val activePreset = presets.minByOrNull { abs(it - currentZoom) }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(GlassSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEach { preset ->
            val isSelected = activePreset != null && abs(preset - activePreset) < 0.01f
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) ChampagneGold else Color.Transparent,
                animationSpec = tween(180),
                label = "zoomPillBg"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) ObsidianBlack else PureWhite,
                animationSpec = tween(180),
                label = "zoomPillText"
            )
            val label = if (isSelected && abs(currentZoom - preset) >= 0.15f) {
                Formatters.formatZoomRatio(currentZoom)
            } else {
                Formatters.formatZoomRatio(preset)
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bgColor)
                    .clickable { onSelectPreset(preset) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor
                )
            }
        }
    }
}

@Composable
private fun ModeSwitcherRow(
    selectedMode: CaptureMode,
    onSelectMode: (CaptureMode) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaptureMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val color by animateColorAsState(
                targetValue = if (selected) ChampagneGold else MutedSilver,
                animationSpec = tween(180),
                label = "modeTextColor"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(
                        if (mode == CaptureMode.PHOTO) R.string.mode_photo else R.string.mode_video
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = color
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(width = if (selected) 18.dp else 0.dp, height = 2.dp)
                        .clip(CircleShape)
                        .background(ChampagneGold)
                )
            }
        }
    }
}

@Composable
private fun TactileShutterButton(
    captureMode: CaptureMode,
    isRecording: Boolean,
    isCountdownActive: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "shutterScale"
    )

    val innerSize by animateDpAsState(
        targetValue = when {
            isRecording -> 28.dp
            else -> 60.dp
        },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "shutterInnerSize"
    )

    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 8.dp else 30.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "shutterInnerCorner"
    )

    val innerColor by animateColorAsState(
        targetValue = when {
            isCountdownActive -> ChampagneGold
            captureMode == CaptureMode.VIDEO -> CinemaCrimson
            else -> PureWhite
        },
        animationSpec = tween(180),
        label = "shutterInnerColor"
    )

    val contentDesc = when {
        captureMode == CaptureMode.PHOTO -> stringResource(R.string.cd_shutter_photo)
        isRecording -> stringResource(R.string.cd_shutter_video_stop)
        else -> stringResource(R.string.cd_shutter_video_start)
    }

    Box(
        modifier = Modifier
            .size(78.dp)
            .scale(pressScale)
            .clip(CircleShape)
            .border(
                width = 3.5.dp,
                color = if (isRecording) CinemaCrimson.copy(alpha = 0.7f) else PureWhite,
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = contentDesc,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerCorner))
                .background(innerColor),
            contentAlignment = Alignment.Center
        ) {
            if (isCountdownActive) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = ObsidianBlack,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun GalleryThumbnailButton(
    latestMedia: CapturedMedia?,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassSurface)
            .border(1.5.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (latestMedia != null) {
            AsyncImage(
                model = latestMedia.uriString,
                contentDescription = stringResource(R.string.cd_open_gallery),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (latestMedia.isVideo) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(ObsidianBlack.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = PureWhite,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = stringResource(R.string.cd_open_gallery),
                tint = MutedSilver,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CircularGlassButton(
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(GlassSurface)
            .border(1.dp, HairlineBorder, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
