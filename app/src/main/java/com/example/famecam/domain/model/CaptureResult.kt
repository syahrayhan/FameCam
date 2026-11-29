package com.example.famecam.domain.model

/**
 * Represents a saved photo or video in MediaStore.
 */
data class CapturedMedia(
    val uriString: String,
    val isVideo: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)

/**
 * Tracks focus & metering feedback for the viewfinder reticle.
 */
sealed interface FocusState {
    data object Idle : FocusState
    data class Focusing(val x: Float, val y: Float) : FocusState
    data class Focused(val x: Float, val y: Float, val succeeded: Boolean) : FocusState
}

/**
 * Tracks active video recording lifecycle.
 */
sealed interface RecordingState {
    data object Idle : RecordingState
    data class Recording(val elapsedMs: Long, val isPaused: Boolean = false) : RecordingState
}
