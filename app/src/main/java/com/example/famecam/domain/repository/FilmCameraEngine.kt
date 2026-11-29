package com.example.famecam.domain.repository

import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.LifecycleOwner
import com.example.famecam.domain.model.AfMode
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.FilmAspectRatio
import com.example.famecam.domain.model.FilmCaptureMetadata
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.HistogramData
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.domain.model.OpticalGlass
import kotlinx.coroutines.flow.StateFlow

/**
 * Still-photo film camera abstraction (CameraX underneath). Captures are graded with the film
 * engine and persisted into the Film Roll before [captureFilmPhoto] returns.
 */
interface FilmCameraEngine {

    val surfaceRequest: StateFlow<SurfaceRequest?>
    val capabilities: StateFlow<CameraCapabilities>
    val zoomRatio: StateFlow<Float>
    val exposureIndex: StateFlow<Int>
    val histogram: StateFlow<HistogramData>

    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        lensFacing: LensFacing,
        aspectRatio: FilmAspectRatio,
        flashMode: FlashMode,
        enableHistogramAnalysis: Boolean
    ): Result<Unit>

    suspend fun captureFilmPhoto(
        flashMode: FlashMode,
        recipe: FilmRecipe,
        grade: ComputedFilmGrade,
        optics: OpticalGlass,
        aspectRatio: FilmAspectRatio,
        mode: FilmCaptureMode,
        aperture: String,
        isFrontCamera: Boolean,
        captureMetadata: FilmCaptureMetadata
    ): Result<FilmPhoto>

    fun setZoomRatio(ratio: Float)

    fun setFlashMode(flashMode: FlashMode)

    fun setExposureCompensationIndex(index: Int)

    /**
     * Runs AF/AE at viewfinder surface coordinates. When [lockAeAf] is true the metering
     * result is held (no auto-cancel). Returns true when focus succeeded.
     */
    suspend fun focusAndMeter(surfaceX: Float, surfaceY: Float, lockAeAf: Boolean): Boolean

    /**
     * Best-effort Camera2 manual overrides (ISO, shutter, white balance, focus distance).
     * Silently ignored on devices without manual sensor support.
     *
     * @param shutterStep index into SHUTTER_STEPS
     * @param manualFocusFraction 0 = infinity, 1 = closest focus distance
     */
    fun applyCamera2Controls(
        isoAuto: Boolean,
        isoValue: Int,
        shutterAuto: Boolean,
        shutterStep: Int,
        wbKelvin: Int?,
        afMode: AfMode,
        manualFocusFraction: Float
    )

    fun release()
}
