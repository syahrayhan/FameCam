package com.example.famecam.presentation

import android.content.ContentValues
import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.LifecycleOwner
import com.example.famecam.domain.model.AspectRatioOption
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraSessionConfig
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.CapturedMedia
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.domain.model.RecordingState
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.repository.CameraEngine
import com.example.famecam.domain.repository.MediaGalleryRepository
import com.example.famecam.domain.usecase.CycleFlashModeUseCase
import com.example.famecam.presentation.camera.CameraIntent
import com.example.famecam.presentation.camera.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeEngine: FakeCameraEngine
    private lateinit var fakeMediaRepo: FakeMediaGalleryRepository
    private lateinit var viewModel: CameraViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeEngine = FakeCameraEngine()
        fakeMediaRepo = FakeMediaGalleryRepository()
        viewModel = CameraViewModel(
            cameraEngine = fakeEngine,
            mediaRepository = fakeMediaRepo,
            cycleFlashMode = CycleFlashModeUseCase()
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `photo shutter captures image and updates latestMedia`() = runTest {
        advanceUntilIdle()
        viewModel.onIntent(CameraIntent.ShutterPressed)
        advanceUntilIdle()

        assertEquals(1, fakeEngine.photoCaptureCount)
        assertNotNull(viewModel.uiState.value.latestMedia)
        assertFalse(viewModel.uiState.value.isCapturingPhoto)
    }

    @Test
    fun `self-timer counts down before capturing photo and can be cancelled`() = runTest {
        advanceUntilIdle()
        viewModel.onIntent(CameraIntent.SelectTimer(TimerDuration.THREE_SEC))
        viewModel.onIntent(CameraIntent.ShutterPressed)

        advanceTimeBy(1_500L)
        assertEquals(2, viewModel.uiState.value.countdownRemainingSeconds)
        assertEquals(0, fakeEngine.photoCaptureCount)

        // Cancel mid-countdown
        viewModel.onIntent(CameraIntent.ShutterPressed)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.countdownRemainingSeconds)
        assertEquals(0, fakeEngine.photoCaptureCount)
    }

    @Test
    fun `switching to video mode resets AUTO flash to OFF and records video`() = runTest {
        advanceUntilIdle()
        viewModel.onIntent(CameraIntent.CycleFlash) // OFF -> AUTO
        assertEquals(FlashMode.AUTO, viewModel.uiState.value.flashMode)

        viewModel.onIntent(CameraIntent.SelectCaptureMode(CaptureMode.VIDEO))
        advanceUntilIdle()
        assertEquals(CaptureMode.VIDEO, viewModel.uiState.value.sessionConfig.captureMode)
        assertEquals(FlashMode.OFF, viewModel.uiState.value.flashMode)

        // Start recording
        viewModel.onIntent(CameraIntent.ShutterPressed)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isRecording)

        // Pause & Resume
        viewModel.onIntent(CameraIntent.TogglePauseRecording)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isRecordingPaused)

        viewModel.onIntent(CameraIntent.TogglePauseRecording)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isRecordingPaused)

        // Stop recording
        viewModel.onIntent(CameraIntent.ShutterPressed)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isRecording)
        assertEquals(true, viewModel.uiState.value.latestMedia?.isVideo)
    }

    @Test
    fun `flip camera, grid cycle, and aspect ratio update state cleanly`() = runTest {
        advanceUntilIdle()
        viewModel.onIntent(CameraIntent.FlipCamera)
        assertEquals(LensFacing.FRONT, viewModel.uiState.value.sessionConfig.lensFacing)

        viewModel.onIntent(CameraIntent.SelectGrid(GridMode.GOLDEN_RATIO))
        assertEquals(GridMode.GOLDEN_RATIO, viewModel.uiState.value.gridMode)

        viewModel.onIntent(CameraIntent.ToggleAspectRatio)
        assertEquals(AspectRatioOption.RATIO_16_9, viewModel.uiState.value.sessionConfig.aspectRatio)
    }

    private class FakeCameraEngine : CameraEngine {
        override val surfaceRequest: StateFlow<SurfaceRequest?> = MutableStateFlow(null)
        override val capabilities = MutableStateFlow(
            CameraCapabilities(
                minZoomRatio = 0.5f,
                maxZoomRatio = 8f,
                zoomPresets = listOf(0.5f, 1f, 2f, 3f),
                hasFlashUnit = true,
                hasBackCamera = true,
                hasFrontCamera = true,
                exposureIndexMin = -6,
                exposureIndexMax = 6,
                exposureStepEv = 0.33f,
                isZeroShutterLagSupported = true
            )
        )
        override val zoomRatio = MutableStateFlow(1f)
        override val exposureIndex = MutableStateFlow(0)
        override val recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)

        var photoCaptureCount = 0
        private var finishCallback: ((Result<CapturedMedia>) -> Unit)? = null

        override suspend fun bind(
            lifecycleOwner: LifecycleOwner,
            config: CameraSessionConfig,
            flashMode: FlashMode
        ): Result<Unit> = Result.success(Unit)

        override suspend fun capturePhoto(flashMode: FlashMode): Result<CapturedMedia> {
            photoCaptureCount++
            return Result.success(CapturedMedia(uriString = "content://media/photo/$photoCaptureCount", isVideo = false))
        }

        override fun startVideoRecording(
            withAudio: Boolean,
            onRecordingFinished: (Result<CapturedMedia>) -> Unit
        ) {
            finishCallback = onRecordingFinished
            recordingState.value = RecordingState.Recording(elapsedMs = 1_000L, isPaused = false)
        }

        override fun pauseVideoRecording() {
            recordingState.value = RecordingState.Recording(elapsedMs = 1_000L, isPaused = true)
        }

        override fun resumeVideoRecording() {
            recordingState.value = RecordingState.Recording(elapsedMs = 2_000L, isPaused = false)
        }

        override fun stopVideoRecording() {
            recordingState.value = RecordingState.Idle
            finishCallback?.invoke(
                Result.success(CapturedMedia(uriString = "content://media/video/1", isVideo = true))
            )
            finishCallback = null
        }

        override fun setZoomRatio(ratio: Float) {
            zoomRatio.value = ratio
        }

        override fun setFlashMode(flashMode: FlashMode) = Unit
        override fun setTorchEnabled(enabled: Boolean) = Unit
        override fun setExposureCompensationIndex(index: Int) {
            exposureIndex.value = index
        }

        override suspend fun focusAndMeter(surfaceX: Float, surfaceY: Float): Boolean = true
        override fun release() = Unit
    }

    private class FakeMediaGalleryRepository : MediaGalleryRepository {
        override fun createPhotoContentValues(): ContentValues = ContentValues()
        override fun createVideoContentValues(): ContentValues = ContentValues()
        override suspend fun getLatestCapturedMedia(): CapturedMedia? = null
    }
}
