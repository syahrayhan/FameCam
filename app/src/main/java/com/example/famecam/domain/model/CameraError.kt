package com.example.famecam.domain.model

/**
 * Domain-level camera error taxonomy for user-friendly recovery messages.
 */
sealed interface CameraError {
    val message: String

    data class InitializationFailed(override val message: String) : CameraError
    data class PhotoCaptureFailed(override val message: String) : CameraError
    data class VideoRecordingFailed(override val message: String) : CameraError
    data class PermissionMissing(override val message: String) : CameraError
}
