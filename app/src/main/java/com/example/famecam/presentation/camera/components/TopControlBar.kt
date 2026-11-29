package com.example.famecam.presentation.camera.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Timer10Select
import androidx.compose.material.icons.rounded.Timer3Select
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.famecam.R
import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.AspectRatioOption
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.model.VideoQualityOption
import com.example.famecam.ui.theme.ChampagneGold
import com.example.famecam.ui.theme.CinemaCrimson
import com.example.famecam.ui.theme.GlassSurface
import com.example.famecam.ui.theme.HairlineBorder
import com.example.famecam.ui.theme.MutedSilver
import com.example.famecam.ui.theme.PureWhite

@Composable
fun TopControlBar(
    captureMode: CaptureMode,
    flashMode: FlashMode,
    hasFlashUnit: Boolean,
    gridMode: GridMode,
    timerDuration: TimerDuration,
    aspectRatio: AspectRatioOption,
    videoQuality: VideoQualityOption,
    isRecording: Boolean,
    isRecordingPaused: Boolean,
    recordingElapsedMs: Long,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onCycleGrid: () -> Unit,
    onToggleAspectRatio: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isRecording,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(180)) },
            label = "topBarMode"
        ) { recording ->
            if (recording) {
                RecordingStatusPill(
                    elapsedMs = recordingElapsedMs,
                    isPaused = isRecordingPaused,
                    qualityBadge = videoQuality.badge
                )
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(GlassSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopIconAction(
                        icon = when (flashMode) {
                            FlashMode.OFF -> Icons.Rounded.FlashOff
                            FlashMode.AUTO -> Icons.Rounded.FlashAuto
                            FlashMode.ON -> Icons.Rounded.FlashOn
                        },
                        contentDescription = stringResource(R.string.cd_flash),
                        isHighlighted = flashMode != FlashMode.OFF,
                        enabled = hasFlashUnit,
                        onClick = onCycleFlash
                    )

                    if (captureMode == CaptureMode.PHOTO) {
                        TopIconAction(
                            icon = when (timerDuration) {
                                TimerDuration.OFF -> Icons.Rounded.Timer
                                TimerDuration.THREE_SEC -> Icons.Rounded.Timer3Select
                                TimerDuration.FIVE_SEC -> Icons.Rounded.Timer
                                TimerDuration.TEN_SEC -> Icons.Rounded.Timer10Select
                            },
                            contentDescription = stringResource(R.string.cd_timer),
                            isHighlighted = timerDuration != TimerDuration.OFF,
                            onClick = onCycleTimer
                        )
                    }

                    TopIconAction(
                        icon = if (gridMode == GridMode.NONE) Icons.Rounded.GridOff else Icons.Rounded.GridOn,
                        contentDescription = stringResource(R.string.cd_grid),
                        isHighlighted = gridMode != GridMode.NONE,
                        onClick = onCycleGrid
                    )

                    // Aspect Ratio / Quality quick pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = if (captureMode == CaptureMode.PHOTO) onToggleAspectRatio else onOpenSettings)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (captureMode == CaptureMode.PHOTO) aspectRatio.label else videoQuality.badge,
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite
                        )
                    }

                    TopIconAction(
                        icon = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.cd_settings),
                        isHighlighted = false,
                        onClick = onOpenSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun TopIconAction(
    icon: ImageVector,
    contentDescription: String,
    isHighlighted: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val tint = when {
        !enabled -> MutedSilver.copy(alpha = 0.35f)
        isHighlighted -> ChampagneGold
        else -> PureWhite
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun RecordingStatusPill(
    elapsedMs: Long,
    isPaused: Boolean,
    qualityBadge: String
) {
    val infiniteTransition = rememberInfiniteTransition(label = "recPulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recDotAlpha"
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(GlassSurface)
            .border(1.dp, CinemaCrimson.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .alpha(if (isPaused) 0.45f else dotAlpha)
                .clip(CircleShape)
                .background(if (isPaused) ChampagneGold else CinemaCrimson)
        )
        Text(
            text = Formatters.formatRecordingDuration(elapsedMs),
            style = MaterialTheme.typography.titleMedium,
            color = PureWhite
        )
        Text(
            text = if (isPaused) "PAUSED" else qualityBadge,
            style = MaterialTheme.typography.labelSmall,
            color = if (isPaused) ChampagneGold else MutedSilver
        )
    }
}
