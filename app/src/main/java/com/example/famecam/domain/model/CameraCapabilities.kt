package com.example.famecam.domain.model

/**
 * Hardware capabilities reported by the active camera sensor.
 */
data class CameraCapabilities(
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val zoomPresets: List<Float> = listOf(1f),
    val hasFlashUnit: Boolean = false,
    val hasBackCamera: Boolean = true,
    val hasFrontCamera: Boolean = false,
    val exposureIndexMin: Int = 0,
    val exposureIndexMax: Int = 0,
    val exposureStepEv: Float = 0.1f,
    val isZeroShutterLagSupported: Boolean = false,
    val supportsManualSensor: Boolean = false,
    val supportsManualFocus: Boolean = false,
    val supportsUltraHdr: Boolean = false,
    val isHistogramSupported: Boolean = true
) {
    val canSwitchLens: Boolean
        get() = hasBackCamera && hasFrontCamera

    val supportsExposureCompensation: Boolean
        get() = exposureIndexMin < exposureIndexMax

    val supportsZoom: Boolean
        get() = maxZoomRatio > minZoomRatio + 0.05f
}
