package com.example.famecam.data.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.example.famecam.domain.model.AspectRatioOption
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraSessionConfig
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.CapturedMedia
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.domain.model.RecordingState
import com.example.famecam.domain.model.VideoQualityOption
import com.example.famecam.domain.repository.CameraEngine
import com.example.famecam.domain.repository.MediaGalleryRepository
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

/**
 * High-performance CameraX implementation of [CameraEngine].
 *
 * Key optimizations:
 * - Compose-native [SurfaceRequest] stream for `CameraXViewfinder` (zero `AndroidView` overhead).
 * - Zero Shutter Lag (`CAPTURE_MODE_ZERO_SHUTTER_LAG`) with automatic fallback to
 *   `CAPTURE_MODE_MINIMIZE_LATENCY` when hardware ZSL is unavailable.
 * - Modern [ResolutionSelector] + [AspectRatioStrategy] (no deprecated resolution APIs).
 * - Dedicated background [ExecutorService] for image capture encoding & disk callbacks so
 *   the UI thread and preview surface never drop frames.
 * - Resilient video recording with [FallbackStrategy] and immutable builder chaining.
 */
class CameraXEngine(
    private val context: Context,
    private val mediaRepository: MediaGalleryRepository,
    private val computeZoomPresets: ComputeZoomPresetsUseCase
) : CameraEngine {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FameCam-CaptureIO").apply { priority = Thread.NORM_PRIORITY }
    }

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    override val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val _capabilities = MutableStateFlow(CameraCapabilities())
    override val capabilities: StateFlow<CameraCapabilities> = _capabilities.asStateFlow()

    private val _zoomRatio = MutableStateFlow(1f)
    override val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _exposureIndex = MutableStateFlow(0)
    override val exposureIndex: StateFlow<Int> = _exposureIndex.asStateFlow()

    private val _recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    override val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var zoomObserver: Observer<ZoomState>? = null

    @OptIn(ExperimentalZeroShutterLag::class)
    override suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        config: CameraSessionConfig,
        flashMode: FlashMode
    ): Result<Unit> = withContext(Dispatchers.Main) {
        runCatching {
            stopActiveRecordingIfAny()
            detachZoomObserver()

            val provider = cameraProvider ?: ProcessCameraProvider.awaitInstance(context).also {
                cameraProvider = it
            }

            val hasBack = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)
            val hasFront = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false)

            val selector = when {
                config.lensFacing == LensFacing.FRONT && hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                else -> error("No camera hardware available on this device.")
            }

            val aspectRatioStrategy = when (config.aspectRatio) {
                AspectRatioOption.RATIO_4_3 -> AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                AspectRatioOption.RATIO_16_9 -> AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            }
            val resolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(aspectRatioStrategy)
                .build()

            val preview = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build()
                .apply {
                    setSurfaceProvider { request ->
                        _surfaceRequest.value = request
                    }
                }

            val cameraInfoPreview = runCatching { provider.getCameraInfo(selector) }.getOrNull()
            val zslSupported = cameraInfoPreview?.isZslSupported == true

            provider.unbindAll()

            val boundCamera = when (config.captureMode) {
                CaptureMode.PHOTO -> {
                    videoCapture = null
                    val captureMode = if (zslSupported) {
                        ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG
                    } else {
                        ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(captureMode)
                        .setResolutionSelector(resolutionSelector)
                        .setFlashMode(flashMode.toCameraXFlashMode())
                        .build()
                    imageCapture = capture
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                }

                CaptureMode.VIDEO -> {
                    imageCapture = null
                    val targetQuality = config.videoQuality.toCameraXQuality()
                    val qualitySelector = QualitySelector.from(
                        targetQuality,
                        FallbackStrategy.higherQualityOrLowerThan(Quality.FHD)
                    )
                    val recorder = Recorder.Builder()
                        .setExecutor(captureExecutor)
                        .setQualitySelector(qualitySelector)
                        .build()
                    val video = VideoCapture.withOutput(recorder)
                    videoCapture = video
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, video)
                }
            }

            activeCamera = boundCamera
            val info = boundCamera.cameraInfo

            val zoomStateValue = info.zoomState.value
            val minZoom = zoomStateValue?.minZoomRatio ?: 1f
            val maxZoom = zoomStateValue?.maxZoomRatio ?: 1f
            val exposureState = info.exposureState
            val exposureRange = exposureState.exposureCompensationRange

            _capabilities.value = CameraCapabilities(
                minZoomRatio = minZoom,
                maxZoomRatio = maxZoom,
                zoomPresets = computeZoomPresets(minZoom, maxZoom),
                hasFlashUnit = info.hasFlashUnit(),
                hasBackCamera = hasBack,
                hasFrontCamera = hasFront,
                exposureIndexMin = if (exposureState.isExposureCompensationSupported) exposureRange.lower else 0,
                exposureIndexMax = if (exposureState.isExposureCompensationSupported) exposureRange.upper else 0,
                exposureStepEv = if (exposureState.isExposureCompensationSupported) {
                    exposureState.exposureCompensationStep.toFloat()
                } else {
                    0.1f
                },
                isZeroShutterLagSupported = zslSupported
            )

            _zoomRatio.value = zoomStateValue?.zoomRatio ?: 1f
            _exposureIndex.value = exposureState.exposureCompensationIndex

            // Sync torch for VIDEO mode if flash was ON
            if (config.captureMode == CaptureMode.VIDEO && info.hasFlashUnit()) {
                boundCamera.cameraControl.enableTorch(flashMode == FlashMode.ON)
            }

            val observer = Observer<ZoomState> { state ->
                _zoomRatio.value = state.zoomRatio
            }
            zoomObserver = observer
            info.zoomState.observeForever(observer)
        }
    }

    override suspend fun capturePhoto(flashMode: FlashMode): Result<CapturedMedia> {
        val capture = imageCapture
            ?: return Result.failure(IllegalStateException("Camera is not ready for photo capture."))

        capture.flashMode = flashMode.toCameraXFlashMode()

        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            mediaRepository.createPhotoContentValues()
        ).build()

        return suspendCancellableCoroutine { continuation ->
            capture.takePicture(
                outputOptions,
                captureExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (!continuation.isActive) return
                        val uri = outputFileResults.savedUri?.toString()
                        if (uri != null) {
                            continuation.resume(
                                Result.success(
                                    CapturedMedia(
                                        uriString = uri,
                                        isVideo = false
                                    )
                                )
                            )
                        } else {
                            continuation.resume(
                                Result.failure(IllegalStateException("Saved photo URI was null."))
                            )
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (!continuation.isActive) return
                        continuation.resume(Result.failure(exception))
                    }
                }
            )
        }
    }

    @SuppressLint("MissingPermission")
    override fun startVideoRecording(
        withAudio: Boolean,
        onRecordingFinished: (Result<CapturedMedia>) -> Unit
    ) {
        val capture = videoCapture ?: run {
            onRecordingFinished(Result.failure(IllegalStateException("Video capture is not initialized.")))
            return
        }

        if (activeRecording != null) return

        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
            .setContentValues(mediaRepository.createVideoContentValues())
            .build()

        val hasAudioPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        // Proper immutable builder chaining for CameraX PendingRecording
        val pendingRecording = capture.output
            .prepareRecording(context, outputOptions)
            .let { pending ->
                if (withAudio && hasAudioPermission) pending.withAudioEnabled() else pending
            }

        activeRecording = pendingRecording.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    _recordingState.value = RecordingState.Recording(elapsedMs = 0L, isPaused = false)
                }

                is VideoRecordEvent.Status -> {
                    val current = _recordingState.value
                    val paused = (current as? RecordingState.Recording)?.isPaused == true
                    val elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                    _recordingState.value = RecordingState.Recording(elapsedMs = elapsedMs, isPaused = paused)
                }

                is VideoRecordEvent.Pause -> {
                    val elapsed = (_recordingState.value as? RecordingState.Recording)?.elapsedMs ?: 0L
                    _recordingState.value = RecordingState.Recording(elapsedMs = elapsed, isPaused = true)
                }

                is VideoRecordEvent.Resume -> {
                    val elapsed = (_recordingState.value as? RecordingState.Recording)?.elapsedMs ?: 0L
                    _recordingState.value = RecordingState.Recording(elapsedMs = elapsed, isPaused = false)
                }

                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    _recordingState.value = RecordingState.Idle
                    if (event.hasError()) {
                        onRecordingFinished(
                            Result.failure(
                                event.cause ?: IllegalStateException("Video recording failed (code ${event.error}).")
                            )
                        )
                    } else {
                        val uri = event.outputResults.outputUri.toString()
                        onRecordingFinished(
                            Result.success(
                                CapturedMedia(
                                    uriString = uri,
                                    isVideo = true
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    override fun pauseVideoRecording() {
        activeRecording?.pause()
    }

    override fun resumeVideoRecording() {
        activeRecording?.resume()
    }

    override fun stopVideoRecording() {
        activeRecording?.stop()
    }

    override fun setZoomRatio(ratio: Float) {
        val camera = activeCamera ?: return
        val zoomState = camera.cameraInfo.zoomState.value ?: return
        val clamped = ratio.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        camera.cameraControl.setZoomRatio(clamped)
    }

    override fun setFlashMode(flashMode: FlashMode) {
        imageCapture?.flashMode = flashMode.toCameraXFlashMode()
    }

    override fun setTorchEnabled(enabled: Boolean) {
        val camera = activeCamera ?: return
        if (camera.cameraInfo.hasFlashUnit()) {
            camera.cameraControl.enableTorch(enabled)
        }
    }

    override fun setExposureCompensationIndex(index: Int) {
        val camera = activeCamera ?: return
        val state = camera.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val clamped = index.coerceIn(
            state.exposureCompensationRange.lower,
            state.exposureCompensationRange.upper
        )
        _exposureIndex.value = clamped
        camera.cameraControl.setExposureCompensationIndex(clamped)
    }

    override suspend fun focusAndMeter(surfaceX: Float, surfaceY: Float): Boolean {
        val camera = activeCamera ?: return false
        val request = _surfaceRequest.value ?: return false
        val factory = SurfaceOrientedMeteringPointFactory(
            request.resolution.width.toFloat(),
            request.resolution.height.toFloat()
        )
        val point = factory.createPoint(surfaceX, surfaceY)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()

        val future = camera.cameraControl.startFocusAndMetering(action)
        return suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    if (!continuation.isActive) return@addListener
                    val success = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
                    continuation.resume(success)
                },
                mainExecutor
            )
            continuation.invokeOnCancellation {
                future.cancel(false)
            }
        }
    }

    override fun release() {
        stopActiveRecordingIfAny()
        detachZoomObserver()
        cameraProvider?.unbindAll()
        activeCamera = null
        imageCapture = null
        videoCapture = null
        _surfaceRequest.value = null
        captureExecutor.shutdown()
    }

    private fun stopActiveRecordingIfAny() {
        activeRecording?.stop()
        activeRecording = null
        _recordingState.value = RecordingState.Idle
    }

    private fun detachZoomObserver() {
        val observer = zoomObserver ?: return
        activeCamera?.cameraInfo?.zoomState?.removeObserver(observer)
        zoomObserver = null
    }

    private fun FlashMode.toCameraXFlashMode(): Int = when (this) {
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
    }

    private fun VideoQualityOption.toCameraXQuality(): Quality = when (this) {
        VideoQualityOption.HD -> Quality.HD
        VideoQualityOption.FHD -> Quality.FHD
        VideoQualityOption.UHD -> Quality.UHD
    }
}
