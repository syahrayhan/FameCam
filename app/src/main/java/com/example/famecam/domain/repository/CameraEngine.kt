package com.example.famecam.domain.repository

import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.LifecycleOwner
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraSessionConfig
import com.example.famecam.domain.model.CapturedMedia
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.RecordingState
import kotlinx.coroutines.flow.StateFlow

/**
 * Infrastructure abstraction over camera hardware (CameraX).
 * Exposes reactive state streams and suspend/control commands so the ViewModel
 * never touches ProcessCameraProvider, Preview, ImageCapture, or Recorder directly.
 */
interface CameraEngine {

    val surfaceRequest: StateFlow<SurfaceRequest?>
    val capabilities: StateFlow<CameraCapabilities>
    val zoomRatio: StateFlow<Float>
    val exposureIndex: StateFlow<Int>
    val recordingState: StateFlow<RecordingState>

    /**
     * Binds camera use cases to [lifecycleOwner] for the requested [config].
     * Reuses existing camera provider instance and gracefully handles hardware fallbacks.
     */
    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        config: CameraSessionConfig,
        flashMode: FlashMode
    ): Result<Unit>

    /**
     * Captures a still photo (with ZSL when supported) and persists it to MediaStore.
     */
    suspend fun capturePhoto(flashMode: FlashMode): Result<CapturedMedia>

    /**
     * Starts video recording into MediaStore.
     * [withAudio] is only enabled when RECORD_AUDIO permission is granted.
     */
    fun startVideoRecording(
        withAudio: Boolean,
        onRecordingFinished: (Result<CapturedMedia>) -> Unit
    )

    fun pauseVideoRecording()

    fun resumeVideoRecording()

    fun stopVideoRecording()

    fun setZoomRatio(ratio: Float)

    fun setFlashMode(flashMode: FlashMode)

    fun setTorchEnabled(enabled: Boolean)

    fun setExposureCompensationIndex(index: Int)

    /**
     * Triggers AF/AE metering at transformed surface coordinates ([surfaceX], [surfaceY]).
     * Returns true if focus locked successfully, false otherwise.
     */
    suspend fun focusAndMeter(surfaceX: Float, surfaceY: Float): Boolean

    fun release()
}
