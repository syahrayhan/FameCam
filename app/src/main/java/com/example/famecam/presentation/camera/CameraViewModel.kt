package com.example.famecam.presentation.camera

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.famecam.domain.model.CameraError
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.FocusState
import com.example.famecam.domain.model.RecordingState
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.repository.CameraEngine
import com.example.famecam.domain.repository.MediaGalleryRepository
import com.example.famecam.domain.usecase.CycleFlashModeUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * MVI ViewModel orchestrating camera state, hardware engine commands,
 * countdown timers, tap-to-focus animations, and MediaStore gallery sync.
 */
class CameraViewModel(
    private val cameraEngine: CameraEngine,
    private val mediaRepository: MediaGalleryRepository,
    private val cycleFlashMode: CycleFlashModeUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _effects = Channel<CameraEffect>(capacity = Channel.BUFFERED)
    val effects: Flow<CameraEffect> = _effects.receiveAsFlow()

    private var boundLifecycleOwner: LifecycleOwner? = null
    private var hasAudioPermission: Boolean = false
    private var countdownJob: Job? = null
    private var focusResetJob: Job? = null
    private var bindJob: Job? = null

    init {
        observeEngineStreams()
        refreshLatestMedia()
    }

    fun onIntent(intent: CameraIntent) {
        when (intent) {
            is CameraIntent.BindCamera -> {
                boundLifecycleOwner = intent.lifecycleOwner
                rebindCamera()
            }

            CameraIntent.ShutterPressed -> handleShutterPressed()

            CameraIntent.TogglePauseRecording -> handleTogglePauseRecording()

            is CameraIntent.SelectCaptureMode -> {
                if (_uiState.value.isRecording || _uiState.value.sessionConfig.captureMode == intent.mode) return
                cancelCountdownInternal()
                emitHapticTick()
                _uiState.update { state ->
                    val adjustedFlash = if (intent.mode == CaptureMode.VIDEO && state.flashMode == FlashMode.AUTO) {
                        FlashMode.OFF
                    } else {
                        state.flashMode
                    }
                    state.copy(
                        sessionConfig = state.sessionConfig.copy(captureMode = intent.mode),
                        flashMode = adjustedFlash,
                        isExposureSliderVisible = false
                    )
                }
                rebindCamera()
            }

            CameraIntent.FlipCamera -> {
                if (_uiState.value.isRecording || !_uiState.value.capabilities.canSwitchLens) return
                cancelCountdownInternal()
                emitHapticTick()
                _uiState.update { state ->
                    state.copy(
                        sessionConfig = state.sessionConfig.copy(
                            lensFacing = state.sessionConfig.lensFacing.toggled()
                        ),
                        focusState = FocusState.Idle,
                        isExposureSliderVisible = false
                    )
                }
                rebindCamera()
            }

            CameraIntent.CycleFlash -> {
                val state = _uiState.value
                val nextFlash = cycleFlashMode(
                    current = state.flashMode,
                    captureMode = state.sessionConfig.captureMode,
                    hasFlashUnit = state.capabilities.hasFlashUnit
                )
                emitHapticTick()
                _uiState.update { it.copy(flashMode = nextFlash) }
                if (state.sessionConfig.captureMode == CaptureMode.VIDEO) {
                    cameraEngine.setTorchEnabled(nextFlash == FlashMode.ON)
                } else {
                    cameraEngine.setFlashMode(nextFlash)
                }
            }

            CameraIntent.CycleGrid -> {
                emitHapticTick()
                _uiState.update { it.copy(gridMode = it.gridMode.next()) }
            }

            is CameraIntent.SelectGrid -> {
                emitHapticTick()
                _uiState.update { it.copy(gridMode = intent.gridMode) }
            }

            CameraIntent.CycleTimer -> {
                emitHapticTick()
                _uiState.update { it.copy(timerDuration = it.timerDuration.next()) }
            }

            is CameraIntent.SelectTimer -> {
                emitHapticTick()
                _uiState.update { it.copy(timerDuration = intent.timerDuration) }
            }

            CameraIntent.ToggleAspectRatio -> {
                if (_uiState.value.isRecording) return
                emitHapticTick()
                _uiState.update { state ->
                    state.copy(
                        sessionConfig = state.sessionConfig.copy(
                            aspectRatio = state.sessionConfig.aspectRatio.next()
                        )
                    )
                }
                rebindCamera()
            }

            is CameraIntent.SelectAspectRatio -> {
                if (_uiState.value.isRecording || _uiState.value.sessionConfig.aspectRatio == intent.aspectRatio) return
                emitHapticTick()
                _uiState.update { state ->
                    state.copy(
                        sessionConfig = state.sessionConfig.copy(aspectRatio = intent.aspectRatio)
                    )
                }
                rebindCamera()
            }

            is CameraIntent.SelectVideoQuality -> {
                if (_uiState.value.isRecording || _uiState.value.sessionConfig.videoQuality == intent.quality) return
                emitHapticTick()
                _uiState.update { state ->
                    state.copy(
                        sessionConfig = state.sessionConfig.copy(videoQuality = intent.quality)
                    )
                }
                if (_uiState.value.sessionConfig.captureMode == CaptureMode.VIDEO) {
                    rebindCamera()
                }
            }

            is CameraIntent.SetZoomRatio -> {
                emitHapticTick()
                cameraEngine.setZoomRatio(intent.ratio)
            }

            is CameraIntent.ScaleZoomBy -> {
                val caps = _uiState.value.capabilities
                val target = (_uiState.value.zoomRatio * intent.factor)
                    .coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
                cameraEngine.setZoomRatio(target)
            }

            is CameraIntent.SetExposureIndex -> {
                cameraEngine.setExposureCompensationIndex(intent.index)
                if (_uiState.value.isExposureSliderVisible) {
                    scheduleFocusHudAutoHide()
                }
            }

            is CameraIntent.TapToFocus -> handleTapToFocus(intent)

            is CameraIntent.SetSettingsOpen -> {
                _uiState.update { it.copy(isSettingsSheetOpen = intent.open) }
            }

            is CameraIntent.SetHapticsEnabled -> {
                _uiState.update { it.copy(isHapticsEnabled = intent.enabled) }
            }

            CameraIntent.OpenGallery -> {
                val media = _uiState.value.latestMedia
                if (media != null) {
                    emitEffect(CameraEffect.OpenMediaInGallery(media.uriString, media.isVideo))
                } else {
                    emitEffect(CameraEffect.ShowMessage("No photos or videos captured yet."))
                }
            }

            CameraIntent.DismissError -> {
                _uiState.update { it.copy(error = null) }
            }

            CameraIntent.CancelCountdown -> cancelCountdownInternal()

            is CameraIntent.UpdateAudioPermission -> {
                hasAudioPermission = intent.granted
            }
        }
    }

    private fun observeEngineStreams() {
        viewModelScope.launch {
            cameraEngine.surfaceRequest.collect { request ->
                _uiState.update { it.copy(surfaceRequest = request) }
            }
        }
        viewModelScope.launch {
            cameraEngine.capabilities.collect { caps ->
                _uiState.update { state ->
                    val sanitizedFlash = if (!caps.hasFlashUnit) FlashMode.OFF else state.flashMode
                    state.copy(capabilities = caps, flashMode = sanitizedFlash)
                }
            }
        }
        viewModelScope.launch {
            cameraEngine.zoomRatio.collect { ratio ->
                _uiState.update { it.copy(zoomRatio = ratio) }
            }
        }
        viewModelScope.launch {
            cameraEngine.exposureIndex.collect { index ->
                _uiState.update { it.copy(exposureIndex = index) }
            }
        }
        viewModelScope.launch {
            cameraEngine.recordingState.collect { recording ->
                _uiState.update { it.copy(recordingState = recording) }
            }
        }
    }

    private fun rebindCamera() {
        val owner = boundLifecycleOwner ?: return
        bindJob?.cancel()
        bindJob = viewModelScope.launch {
            val state = _uiState.value
            val result = cameraEngine.bind(
                lifecycleOwner = owner,
                config = state.sessionConfig,
                flashMode = state.flashMode
            )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isCameraReady = true, error = null) }
                },
                onFailure = { throwable ->
                    _uiState.update {
                        it.copy(
                            isCameraReady = false,
                            error = CameraError.InitializationFailed(
                                throwable.localizedMessage ?: "Failed to start camera."
                            )
                        )
                    }
                }
            )
        }
    }

    private fun handleShutterPressed() {
        val state = _uiState.value
        if (state.countdownRemainingSeconds != null) {
            cancelCountdownInternal()
            return
        }

        when (state.sessionConfig.captureMode) {
            CaptureMode.PHOTO -> {
                if (state.isCapturingPhoto) return
                if (state.timerDuration != TimerDuration.OFF) {
                    startPhotoCountdown(state.timerDuration.seconds)
                } else {
                    executePhotoCapture()
                }
            }

            CaptureMode.VIDEO -> {
                if (state.isRecording) {
                    emitHapticHeavy()
                    cameraEngine.stopVideoRecording()
                } else {
                    emitHapticHeavy()
                    cameraEngine.startVideoRecording(withAudio = hasAudioPermission) { result ->
                        result.fold(
                            onSuccess = { media ->
                                _uiState.update { it.copy(latestMedia = media) }
                                emitEffect(CameraEffect.ShowMessage("Video saved to Movies/FameCam"))
                            },
                            onFailure = { error ->
                                _uiState.update {
                                    it.copy(
                                        error = CameraError.VideoRecordingFailed(
                                            error.localizedMessage ?: "Video recording failed."
                                        )
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun handleTogglePauseRecording() {
        val state = _uiState.value.recordingState
        if (state !is RecordingState.Recording) return
        emitHapticTick()
        if (state.isPaused) {
            cameraEngine.resumeVideoRecording()
        } else {
            cameraEngine.pauseVideoRecording()
        }
    }

    private fun startPhotoCountdown(seconds: Int) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _uiState.update { it.copy(countdownRemainingSeconds = remaining) }
                emitHapticTick()
                delay(1_000L)
            }
            _uiState.update { it.copy(countdownRemainingSeconds = null) }
            executePhotoCapture()
        }
    }

    private fun cancelCountdownInternal() {
        countdownJob?.cancel()
        countdownJob = null
        _uiState.update { it.copy(countdownRemainingSeconds = null) }
    }

    private fun executePhotoCapture() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCapturingPhoto = true) }
            emitHapticHeavy()
            emitEffect(CameraEffect.ShutterFlash)

            val result = cameraEngine.capturePhoto(_uiState.value.flashMode)
            result.fold(
                onSuccess = { media ->
                    _uiState.update {
                        it.copy(
                            isCapturingPhoto = false,
                            latestMedia = media
                        )
                    }
                },
                onFailure = { throwable ->
                    _uiState.update {
                        it.copy(
                            isCapturingPhoto = false,
                            error = CameraError.PhotoCaptureFailed(
                                throwable.localizedMessage ?: "Could not capture photo."
                            )
                        )
                    }
                }
            )
        }
    }

    private fun handleTapToFocus(intent: CameraIntent.TapToFocus) {
        focusResetJob?.cancel()
        emitHapticTick()
        _uiState.update {
            it.copy(
                focusState = FocusState.Focusing(intent.uiX, intent.uiY),
                isExposureSliderVisible = it.capabilities.supportsExposureCompensation
            )
        }
        focusResetJob = viewModelScope.launch {
            val succeeded = cameraEngine.focusAndMeter(intent.surfaceX, intent.surfaceY)
            _uiState.update {
                it.copy(focusState = FocusState.Focused(intent.uiX, intent.uiY, succeeded))
            }
            scheduleFocusHudAutoHide()
        }
    }

    private fun scheduleFocusHudAutoHide() {
        focusResetJob?.cancel()
        focusResetJob = viewModelScope.launch {
            delay(2_600L)
            _uiState.update {
                it.copy(
                    focusState = FocusState.Idle,
                    isExposureSliderVisible = false
                )
            }
        }
    }

    private fun refreshLatestMedia() {
        viewModelScope.launch {
            val latest = mediaRepository.getLatestCapturedMedia()
            if (latest != null) {
                _uiState.update { it.copy(latestMedia = latest) }
            }
        }
    }

    private fun emitHapticTick() {
        if (_uiState.value.isHapticsEnabled) {
            emitEffect(CameraEffect.HapticTick)
        }
    }

    private fun emitHapticHeavy() {
        if (_uiState.value.isHapticsEnabled) {
            emitEffect(CameraEffect.HapticHeavyClick)
        }
    }

    private fun emitEffect(effect: CameraEffect) {
        _effects.trySend(effect)
    }

    override fun onCleared() {
        super.onCleared()
        cameraEngine.release()
    }
}
