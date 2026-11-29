package com.example.famecam.data.camera

import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCase
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.example.famecam.data.imaging.FilmImageProcessor
import com.example.famecam.data.media.FilmRollRepositoryImpl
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
import com.example.famecam.domain.model.SHUTTER_STEPS
import com.example.famecam.domain.repository.FilmCameraEngine
import com.example.famecam.domain.repository.FilmRollRepository
import com.example.famecam.domain.usecase.ComputeZoomPresetsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * CameraX implementation of [FilmCameraEngine].
 *
 * - Preview → Compose `CameraXViewfinder` via [surfaceRequest].
 * - ImageCapture with ZSL (fallback MINIMIZE_LATENCY) delivering an in-memory [ImageProxy]
 *   that is oriented, cropped, graded by [FilmImageProcessor] and saved via [FilmRollRepository].
 * - Optional low-res RGBA ImageAnalysis producing a 24-bin luma/RGB [HistogramData] at ~10 fps.
 * - Best-effort Camera2 interop for manual ISO / shutter / WB / focus.
 */
class FilmCameraXEngine(
    private val context: Context,
    private val imageProcessor: FilmImageProcessor,
    private val filmRollRepository: FilmRollRepository,
    private val computeZoomPresets: ComputeZoomPresetsUseCase
) : FilmCameraEngine {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FameCam-FilmCapture")
    }
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FameCam-Histogram").apply { priority = Thread.MIN_PRIORITY }
    }

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    override val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val _capabilities = MutableStateFlow(CameraCapabilities())
    override val capabilities: StateFlow<CameraCapabilities> = _capabilities.asStateFlow()

    private val _zoomRatio = MutableStateFlow(1f)
    override val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _exposureIndex = MutableStateFlow(0)
    override val exposureIndex: StateFlow<Int> = _exposureIndex.asStateFlow()

    private val _histogram = MutableStateFlow(HistogramData.EMPTY)
    override val histogram: StateFlow<HistogramData> = _histogram.asStateFlow()

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var zoomObserver: Observer<ZoomState>? = null
    private val histogramAnalyzer = HistogramAnalyzer { _histogram.value = it }

    @OptIn(ExperimentalZeroShutterLag::class)
    override suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        lensFacing: LensFacing,
        aspectRatio: FilmAspectRatio,
        flashMode: FlashMode,
        enableHistogramAnalysis: Boolean
    ): Result<Unit> = withContext(Dispatchers.Main) {
        runCatching {
            detachZoomObserver()
            val provider = cameraProvider ?: ProcessCameraProvider.awaitInstance(context).also { cameraProvider = it }

            val hasBack = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)
            val hasFront = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false)
            val selector = when {
                lensFacing == LensFacing.FRONT && hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                else -> error("No camera hardware available on this device.")
            }

            // Sensor stream ratio; the exact film frame is cropped in post.
            val strategy = if (aspectRatio == FilmAspectRatio.RATIO_65_24) {
                AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            } else {
                AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            }
            val resolutionSelector = ResolutionSelector.Builder().setAspectRatioStrategy(strategy).build()

            val preview = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build()
                .apply { setSurfaceProvider { request -> _surfaceRequest.value = request } }

            val zslSupported = runCatching { provider.getCameraInfo(selector).isZslSupported }.getOrDefault(false)
            val capture = ImageCapture.Builder()
                .setCaptureMode(
                    if (zslSupported) ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG
                    else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                )
                .setResolutionSelector(resolutionSelector)
                .setFlashMode(flashMode.toCameraX())
                .build()

            val analysis = if (enableHistogramAnalysis) {
                ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(strategy)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(320, 240),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                                )
                            )
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, histogramAnalyzer) }
            } else {
                null
            }

            provider.unbindAll()
            val camera = bindWithFallback(provider, lifecycleOwner, selector, preview, capture, analysis)
            imageCapture = capture
            imageAnalysis = if (camera.second) analysis else null
            if (!camera.second) {
                analysis?.clearAnalyzer()
                _histogram.value = HistogramData.EMPTY
            }
            activeCamera = camera.first
            val histogramSupported = !enableHistogramAnalysis || camera.second
            publishCapabilities(camera.first, hasBack, hasFront, zslSupported, histogramSupported)
        }
    }

    /** Tries Preview+Capture+Analysis; if the device cannot stream all three, drops analysis. */
    private fun bindWithFallback(
        provider: ProcessCameraProvider,
        owner: LifecycleOwner,
        selector: CameraSelector,
        preview: Preview,
        capture: ImageCapture,
        analysis: ImageAnalysis?
    ): Pair<Camera, Boolean> {
        if (analysis != null) {
            val withAnalysis = runCatching {
                provider.bindToLifecycle(owner, selector, *arrayOf<UseCase>(preview, capture, analysis))
            }
            withAnalysis.getOrNull()?.let { return it to true }
            provider.unbindAll()
        }
        return provider.bindToLifecycle(owner, selector, preview, capture) to false
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun publishCapabilities(
        camera: Camera,
        hasBack: Boolean,
        hasFront: Boolean,
        zsl: Boolean,
        histogramSupported: Boolean
    ) {
        val info = camera.cameraInfo
        val zoomState = info.zoomState.value
        val minZoom = zoomState?.minZoomRatio ?: 1f
        val maxZoom = zoomState?.maxZoomRatio ?: 1f
        val exposure = info.exposureState
        val supported = exposure.isExposureCompensationSupported
        val (manualSensor, manualFocus) = runCatching {
            val c2 = Camera2CameraInfo.from(info)
            val caps = c2.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?: IntArray(0)
            val hasManualSensor = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val minFocus = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            hasManualSensor to (minFocus > 0f)
        }.getOrDefault(false to false)
        val ultraHdrSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        _capabilities.value = CameraCapabilities(
            minZoomRatio = minZoom,
            maxZoomRatio = maxZoom,
            zoomPresets = computeZoomPresets(minZoom, maxZoom),
            hasFlashUnit = info.hasFlashUnit(),
            hasBackCamera = hasBack,
            hasFrontCamera = hasFront,
            exposureIndexMin = if (supported) exposure.exposureCompensationRange.lower else 0,
            exposureIndexMax = if (supported) exposure.exposureCompensationRange.upper else 0,
            exposureStepEv = if (supported) exposure.exposureCompensationStep.toFloat() else 0.1f,
            isZeroShutterLagSupported = zsl,
            supportsManualSensor = manualSensor,
            supportsManualFocus = manualFocus,
            supportsUltraHdr = ultraHdrSupported,
            isHistogramSupported = histogramSupported
        )
        _zoomRatio.value = zoomState?.zoomRatio ?: 1f
        _exposureIndex.value = exposure.exposureCompensationIndex

        val observer = Observer<ZoomState> { _zoomRatio.value = it.zoomRatio }
        zoomObserver = observer
        info.zoomState.observeForever(observer)
    }

    override suspend fun captureFilmPhoto(
        flashMode: FlashMode,
        recipe: FilmRecipe,
        grade: ComputedFilmGrade,
        optics: OpticalGlass,
        aspectRatio: FilmAspectRatio,
        mode: FilmCaptureMode,
        aperture: String,
        isFrontCamera: Boolean,
        captureMetadata: FilmCaptureMetadata
    ): Result<FilmPhoto> {
        val capture = imageCapture
            ?: return Result.failure(IllegalStateException("Camera is not ready for photo capture."))
        capture.flashMode = flashMode.toCameraX()

        val raw = takePictureBitmap(capture).getOrElse { return Result.failure(it) }
        val photoId = FilmRollRepositoryImpl.newPhotoId()

        return runCatching {
            val prepared = try {
                imageProcessor.prepare(
                    source = raw.bitmap,
                    rotationDegrees = raw.rotationDegrees,
                    mirror = isFrontCamera,
                    aspectRatio = aspectRatio
                )
            } finally {
                raw.bitmap.recycle()
            }
            try {
                val graded = imageProcessor.applyGrade(prepared, grade, optics, grainSeed = photoId.hashCode().toLong())
                try {
                    val draft = FilmPhoto(
                        id = photoId,
                        title = captureMetadata.title.orEmpty(),
                        renderedUri = "",
                        originalPath = null,
                        width = graded.width,
                        height = graded.height,
                        mode = mode,
                        filmId = captureMetadata.filmId,
                        presetId = captureMetadata.presetId,
                        code = captureMetadata.code,
                        recipe = recipe,
                        optics = optics,
                        lensLabel = captureMetadata.lensLabel,
                        aperture = aperture,
                        shutter = captureMetadata.shutter,
                        iso = captureMetadata.iso,
                        wbKelvin = captureMetadata.wbKelvin,
                        ev = captureMetadata.ev,
                        afMode = captureMetadata.afMode,
                        focusPeaking = captureMetadata.focusPeaking,
                        metering = captureMetadata.metering,
                        guide = captureMetadata.guide,
                        aspect = aspectRatio,
                        format = captureMetadata.format,
                        favorite = false,
                        timestampMillis = System.currentTimeMillis(),
                        aebBracketEv = captureMetadata.aebBracketEv
                    )
                    filmRollRepository.saveCapturedBitmap(prepared, graded, draft).getOrThrow()
                } finally {
                    graded.recycle()
                }
            } finally {
                prepared.recycle()
            }
        }
    }

    private class RawCapture(val bitmap: Bitmap, val rotationDegrees: Int)

    private suspend fun takePictureBitmap(capture: ImageCapture): Result<RawCapture> =
        suspendCancellableCoroutine { continuation ->
            capture.takePicture(captureExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val result = runCatching {
                        image.use { RawCapture(it.toBitmap(), it.imageInfo.rotationDegrees) }
                    }
                    if (continuation.isActive) {
                        continuation.resume(result)
                    } else {
                        result.getOrNull()?.bitmap?.recycle()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    if (continuation.isActive) continuation.resume(Result.failure(exception))
                }
            })
        }

    override fun setZoomRatio(ratio: Float) {
        val camera = activeCamera ?: return
        val state = camera.cameraInfo.zoomState.value ?: return
        camera.cameraControl.setZoomRatio(ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    override fun setFlashMode(flashMode: FlashMode) {
        imageCapture?.flashMode = flashMode.toCameraX()
    }

    override fun setExposureCompensationIndex(index: Int) {
        val camera = activeCamera ?: return
        val state = camera.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val clamped = index.coerceIn(state.exposureCompensationRange.lower, state.exposureCompensationRange.upper)
        _exposureIndex.value = clamped
        camera.cameraControl.setExposureCompensationIndex(clamped)
    }

    override suspend fun focusAndMeter(surfaceX: Float, surfaceY: Float, lockAeAf: Boolean): Boolean {
        val camera = activeCamera ?: return false
        val request = _surfaceRequest.value ?: return false
        val factory = SurfaceOrientedMeteringPointFactory(
            request.resolution.width.toFloat(),
            request.resolution.height.toFloat()
        )
        val point = factory.createPoint(surfaceX, surfaceY)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .apply { if (lockAeAf) disableAutoCancel() else setAutoCancelDuration(3, TimeUnit.SECONDS) }
            .build()
        val future = camera.cameraControl.startFocusAndMetering(action)
        return suspendCancellableCoroutine { continuation ->
            future.addListener({
                if (!continuation.isActive) return@addListener
                continuation.resume(runCatching { future.get().isFocusSuccessful }.getOrDefault(false))
            }, mainExecutor)
            continuation.invokeOnCancellation { future.cancel(false) }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    override fun applyCamera2Controls(
        isoAuto: Boolean,
        isoValue: Int,
        shutterAuto: Boolean,
        shutterStep: Int,
        wbKelvin: Int?,
        afMode: AfMode,
        manualFocusFraction: Float
    ) {
        val camera = activeCamera ?: return
        runCatching {
            val info = Camera2CameraInfo.from(camera.cameraInfo)
            val control = Camera2CameraControl.from(camera.cameraControl)
            val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val manualSensor = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val builder = CaptureRequestOptions.Builder()

            // Exposure: manual only if the sensor supports it and the user disabled an auto.
            if (manualSensor && (!isoAuto || !shutterAuto)) {
                val isoRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val expRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val iso = if (isoAuto) DEFAULT_MANUAL_ISO else isoValue
                val exposureNs = if (shutterAuto) DEFAULT_MANUAL_EXPOSURE_NS else shutterStepToNanos(shutterStep)
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                builder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_SENSITIVITY,
                    isoRange?.let { iso.coerceIn(it.lower, it.upper) } ?: iso
                )
                builder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_EXPOSURE_TIME,
                    expRange?.let { exposureNs.coerceIn(it.lower, it.upper) } ?: exposureNs
                )
            }

            // White balance: map Kelvin to the closest AWB preset (Camera2 has no Kelvin control).
            val awbModes = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: IntArray(0)
            val awb = wbKelvin?.let(::kelvinToAwbMode) ?: CameraMetadata.CONTROL_AWB_MODE_AUTO
            if (awb in awbModes) builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awb)

            // Focus.
            val afModes = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
            when (afMode) {
                AfMode.MF -> {
                    val minFocus = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                    if (minFocus > 0f && CameraMetadata.CONTROL_AF_MODE_OFF in afModes) {
                        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                        builder.setCaptureRequestOption(
                            CaptureRequest.LENS_FOCUS_DISTANCE,
                            manualFocusFraction.coerceIn(0f, 1f) * minFocus
                        )
                    }
                }
                AfMode.AF_C -> if (CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE in afModes) {
                    builder.setCaptureRequestOption(
                        CaptureRequest.CONTROL_AF_MODE,
                        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                    )
                }
                AfMode.AF_S -> Unit // CameraX default + tap-to-focus triggers.
            }

            // Replaces any previously set Camera2 options.
            control.setCaptureRequestOptions(builder.build())
        }
    }

    override fun release() {
        detachZoomObserver()
        imageAnalysis?.clearAnalyzer()
        runCatching { cameraProvider?.unbindAll() }
        activeCamera = null
        imageCapture = null
        imageAnalysis = null
        _surfaceRequest.value = null
        captureExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    private fun detachZoomObserver() {
        val observer = zoomObserver ?: return
        activeCamera?.cameraInfo?.zoomState?.removeObserver(observer)
        zoomObserver = null
    }

    private fun FlashMode.toCameraX(): Int = when (this) {
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
    }

    private fun shutterStepToNanos(step: Int): Long {
        val label = SHUTTER_STEPS.getOrNull(step) ?: return DEFAULT_MANUAL_EXPOSURE_NS
        val denominator = label.removePrefix("1/").removeSuffix("s").toLongOrNull() ?: return DEFAULT_MANUAL_EXPOSURE_NS
        return 1_000_000_000L / max(1L, denominator)
    }

    private fun kelvinToAwbMode(kelvin: Int): Int = when {
        kelvin <= 3600 -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
        kelvin <= 4400 -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
        kelvin <= 5000 -> CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT
        kelvin <= 5900 -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
        kelvin <= 7000 -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
        else -> CameraMetadata.CONTROL_AWB_MODE_SHADE
    }

    private companion object {
        const val DEFAULT_MANUAL_ISO = 100
        const val DEFAULT_MANUAL_EXPOSURE_NS = 1_000_000_000L / 125L
    }
}

/**
 * Computes 24-bin luma + RGB histograms from RGBA_8888 frames, sub-sampled and throttled.
 * Bins are normalized to 0..1 (luma by its own peak, RGB by the shared peak).
 */
private class HistogramAnalyzer(
    private val onHistogram: (HistogramData) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastEmitNanos = 0L
    private val luma = IntArray(HistogramData.BIN_COUNT)
    private val red = IntArray(HistogramData.BIN_COUNT)
    private val green = IntArray(HistogramData.BIN_COUNT)
    private val blue = IntArray(HistogramData.BIN_COUNT)
    private var rowBuffer = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use { frame ->
            val now = System.nanoTime()
            if (now - lastEmitNanos < MIN_INTERVAL_NANOS) return
            lastEmitNanos = now

            val plane = frame.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride.coerceAtLeast(4)
            val width = frame.width
            val height = frame.height
            if (rowBuffer.size < rowStride) rowBuffer = ByteArray(rowStride)

            luma.fill(0); red.fill(0); green.fill(0); blue.fill(0)
            val bins = HistogramData.BIN_COUNT
            var y = 0
            while (y < height) {
                val rowStart = y * rowStride
                val available = minOf(rowStride, buffer.limit() - rowStart)
                if (available <= 0) break
                buffer.position(rowStart)
                buffer.get(rowBuffer, 0, available)
                var x = 0
                while (x < width) {
                    val i = x * pixelStride
                    if (i + 2 >= available) break
                    val r = rowBuffer[i].toInt() and 0xFF
                    val g = rowBuffer[i + 1].toInt() and 0xFF
                    val b = rowBuffer[i + 2].toInt() and 0xFF
                    val l = (r * 54 + g * 183 + b * 19) shr 8 // Rec.709 luma
                    luma[l * bins shr 8]++
                    red[r * bins shr 8]++
                    green[g * bins shr 8]++
                    blue[b * bins shr 8]++
                    x += SAMPLE_STEP
                }
                y += SAMPLE_STEP
            }
            buffer.rewind()

            val lumaPeak = luma.max().coerceAtLeast(1).toFloat()
            val rgbPeak = maxOf(red.max(), green.max(), blue.max()).coerceAtLeast(1).toFloat()
            onHistogram(
                HistogramData(
                    luma = FloatArray(bins) { luma[it] / lumaPeak },
                    red = FloatArray(bins) { red[it] / rgbPeak },
                    green = FloatArray(bins) { green[it] / rgbPeak },
                    blue = FloatArray(bins) { blue[it] / rgbPeak }
                )
            )
        }
    }

    private companion object {
        const val SAMPLE_STEP = 4
        const val MIN_INTERVAL_NANOS = 100_000_000L // ~10 fps
    }
}
