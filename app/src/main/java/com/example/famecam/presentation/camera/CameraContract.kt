package com.example.famecam.presentation.camera

import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.LifecycleOwner
import com.example.famecam.domain.model.AspectRatioOption
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraError
import com.example.famecam.domain.model.CameraSessionConfig
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.CapturedMedia
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.FocusState
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.RecordingState
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.model.VideoQualityOption

/**
 * Immutable MVI UI state for the FameCam studio screen.
 */
data class CameraUiState(
    val sessionConfig: CameraSessionConfig = CameraSessionConfig(),
    val surfaceRequest: SurfaceRequest? = null,
    val capabilities: CameraCapabilities = CameraCapabilities(),
    val flashMode: FlashMode = FlashMode.OFF,
    val gridMode: GridMode = GridMode.RULE_OF_THIRDS,
    val timerDuration: TimerDuration = TimerDuration.OFF,
    val zoomRatio: Float = 1f,
    val exposureIndex: Int = 0,
    val isExposureSliderVisible: Boolean = false,
    val isSettingsSheetOpen: Boolean = false,
    val isHapticsEnabled: Boolean = true,
    val isCapturingPhoto: Boolean = false,
    val countdownRemainingSeconds: Int? = null,
    val focusState: FocusState = FocusState.Idle,
    val recordingState: RecordingState = RecordingState.Idle,
    val latestMedia: CapturedMedia? = null,
    val isCameraReady: Boolean = false,
    val error: CameraError? = null
) {
    val isRecording: Boolean
        get() = recordingState is RecordingState.Recording

    val isRecordingPaused: Boolean
        get() = (recordingState as? RecordingState.Recording)?.isPaused == true

    val recordingElapsedMs: Long
        get() = (recordingState as? RecordingState.Recording)?.elapsedMs ?: 0L
}

/**
 * Unidirectional user & lifecycle intents processed by [CameraViewModel].
 */
sealed interface CameraIntent {
    data class BindCamera(val lifecycleOwner: LifecycleOwner) : CameraIntent
    data object ShutterPressed : CameraIntent
    data object TogglePauseRecording : CameraIntent
    data class SelectCaptureMode(val mode: CaptureMode) : CameraIntent
    data object FlipCamera : CameraIntent
    data object CycleFlash : CameraIntent
    data object CycleGrid : CameraIntent
    data class SelectGrid(val gridMode: GridMode) : CameraIntent
    data object CycleTimer : CameraIntent
    data class SelectTimer(val timerDuration: TimerDuration) : CameraIntent
    data object ToggleAspectRatio : CameraIntent
    data class SelectAspectRatio(val aspectRatio: AspectRatioOption) : CameraIntent
    data class SelectVideoQuality(val quality: VideoQualityOption) : CameraIntent
    data class SetZoomRatio(val ratio: Float) : CameraIntent
    data class ScaleZoomBy(val factor: Float) : CameraIntent
    data class SetExposureIndex(val index: Int) : CameraIntent
    data class TapToFocus(
        val uiX: Float,
        val uiY: Float,
        val surfaceX: Float,
        val surfaceY: Float
    ) : CameraIntent
    data class SetSettingsOpen(val open: Boolean) : CameraIntent
    data class SetHapticsEnabled(val enabled: Boolean) : CameraIntent
    data object OpenGallery : CameraIntent
    data object DismissError : CameraIntent
    data object CancelCountdown : CameraIntent
    data class UpdateAudioPermission(val granted: Boolean) : CameraIntent
}

/**
 * One-shot side effects consumed by the UI layer (haptics, shutter flash, gallery launch).
 */
sealed interface CameraEffect {
    data object ShutterFlash : CameraEffect
    data object HapticTick : CameraEffect
    data object HapticHeavyClick : CameraEffect
    data class OpenMediaInGallery(val uriString: String, val isVideo: Boolean) : CameraEffect
    data class ShowMessage(val message: String) : CameraEffect
}
