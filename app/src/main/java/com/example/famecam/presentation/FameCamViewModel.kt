package com.example.famecam.presentation

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraError
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.DEFAULT_ISO_INDEX
import com.example.famecam.domain.model.DEFAULT_SHUTTER_INDEX
import com.example.famecam.domain.model.FilmAspectRatio
import com.example.famecam.domain.model.FilmCaptureMetadata
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.FocusState
import com.example.famecam.domain.model.ISO_STEPS
import com.example.famecam.domain.model.LENS_STOPS
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.domain.model.NormalizedPoint
import com.example.famecam.domain.model.ProSetup
import com.example.famecam.domain.model.ProToolsConfig
import com.example.famecam.domain.model.SHUTTER_STEPS
import com.example.famecam.domain.model.SWATCH_OPTIONS
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.model.VolumeKeyAction
import com.example.famecam.domain.model.WB_STEPS
import com.example.famecam.domain.model.WbPreset
import com.example.famecam.domain.model.ZOOM_MAX
import com.example.famecam.domain.model.ZOOM_MIN
import com.example.famecam.domain.repository.FilmCameraEngine
import com.example.famecam.domain.repository.FilmRollRepository
import com.example.famecam.domain.repository.RecipeRepository
import com.example.famecam.domain.repository.SensorLevelProvider
import com.example.famecam.domain.repository.SettingsRepository
import com.example.famecam.domain.usecase.ComputeFilmGradeUseCase
import com.example.famecam.domain.usecase.CycleFlashModeUseCase
import com.example.famecam.domain.usecase.FilmGradeOptions
import com.example.famecam.domain.usecase.ValidateProSetupUseCase
import com.example.famecam.domain.usecase.ValidateRecipeUseCase
import com.example.famecam.domain.usecase.message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single MVI ViewModel for Fame Cam: viewfinder, film/recipe engine, pro tools, Film Roll and the
 * non-destructive Photo Detail editor.
 */
class FameCamViewModel(
    private val cameraEngine: FilmCameraEngine,
    private val filmRollRepository: FilmRollRepository,
    private val recipeRepository: RecipeRepository,
    private val settingsRepository: SettingsRepository,
    private val sensorLevelProvider: SensorLevelProvider,
    private val computeFilmGrade: ComputeFilmGradeUseCase,
    private val validateRecipe: ValidateRecipeUseCase,
    private val validateProSetup: ValidateProSetupUseCase,
    private val cycleFlashMode: CycleFlashModeUseCase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        withGrade(FameCamUiState(hasOrientationSensor = sensorLevelProvider.isAvailable))
    )
    val uiState: StateFlow<FameCamUiState> = _uiState.asStateFlow()

    private val _effects = Channel<FameCamEffect>(capacity = Channel.BUFFERED)
    val effects: Flow<FameCamEffect> = _effects.receiveAsFlow()

    private var boundLifecycleOwner: LifecycleOwner? = null
    private var bindJob: Job? = null
    private var countdownJob: Job? = null
    private var intervalJob: Job? = null
    private var captureJob: Job? = null
    private var focusJob: Job? = null
    private var evBarHideJob: Job? = null

    private var isResumed = false
    private var isSensorRunning = false
    private var hasAppliedDefaultOptics = false

    init {
        observeEngine()
        observeRepositories()
        observeBindingRequirements()
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { filmRollRepository.loadPhotos() } }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Intent dispatch
    // -----------------------------------------------------------------------------------------

    fun onIntent(intent: FameCamIntent) {
        when (intent) {
            // Lifecycle
            is FameCamIntent.BindCamera -> {
                boundLifecycleOwner = intent.lifecycleOwner
                rebindCamera()
            }
            FameCamIntent.OnResume -> {
                isResumed = true
                updateSensorRegistration()
            }
            FameCamIntent.OnPause -> {
                isResumed = false
                cancelCaptureTimers()
                updateSensorRegistration()
            }
            is FameCamIntent.OnVolumeKey -> handleVolumeKey(intent.isUp)

            // Viewfinder & top bar
            FameCamIntent.CycleFlash -> {
                val s = _uiState.value
                val next = cycleFlashMode(s.flashMode, CaptureMode.PHOTO, s.capabilities.hasFlashUnit)
                hapticTick()
                setState { it.copy(flashMode = next) }
                cameraEngine.setFlashMode(next)
            }
            FameCamIntent.CycleTimer -> {
                hapticTick()
                setState { it.copy(timerDuration = it.timerDuration.next()) }
            }
            FameCamIntent.CycleAspectRatio -> {
                hapticTick()
                setState {
                    val entries = FilmAspectRatio.entries
                    it.copy(aspectRatio = entries[(it.aspectRatio.ordinal + 1) % entries.size])
                }
            }
            is FameCamIntent.ToggleDrawer -> setState {
                it.copy(
                    activeDrawer = if (it.activeDrawer == intent.drawer) CameraDrawer.NONE else intent.drawer,
                    isProToolsOpen = false
                )
            }
            FameCamIntent.CloseDrawers -> setState {
                it.copy(activeDrawer = CameraDrawer.NONE, isProToolsOpen = false)
            }
            FameCamIntent.ToggleProTools -> setState {
                it.copy(isProToolsOpen = !it.isProToolsOpen, activeDrawer = CameraDrawer.NONE)
            }
            is FameCamIntent.SelectProToolTab -> setState { it.copy(proToolTab = intent.tab) }
            FameCamIntent.FlipCamera -> {
                val s = _uiState.value
                if (!s.capabilities.canSwitchLens || s.isCapturing) return
                cancelCaptureTimers()
                hapticTick()
                setState {
                    it.copy(
                        lensFacing = it.lensFacing.toggled(),
                        focusState = FocusState.Idle,
                        isCameraReady = false
                    )
                }
            }
            FameCamIntent.ShutterPressed -> handleShutterPressed()
            FameCamIntent.CancelCountdown -> cancelCountdown()

            // Focus & zoom
            is FameCamIntent.TapToFocus -> handleTapToFocus(intent)
            is FameCamIntent.PinchZoom -> {
                val current = _uiState.value.zoomRatio
                applyZoom(current * intent.scaleFactor, lensMm = null, snapToLensStop = true)
            }
            is FameCamIntent.SetZoomRatio -> applyZoom(intent.ratio, intent.lensMm, snapToLensStop = false)
            is FameCamIntent.StepZoom -> {
                applyZoom(_uiState.value.zoomRatio + intent.delta, lensMm = null, snapToLensStop = true)
            }
            is FameCamIntent.SelectLensStop -> {
                hapticTick()
                applyZoom(intent.stop.zoom, intent.stop.mm, snapToLensStop = false)
            }
            is FameCamIntent.SetEv -> {
                applyEv(intent.ev)
                scheduleEvBarHide()
            }
            FameCamIntent.ResetEv -> {
                hapticTick()
                applyEv(0f)
            }
            is FameCamIntent.SetExposureIndex -> {
                val step = _uiState.value.capabilities.exposureStepEv
                applyEv(intent.index * step)
                scheduleEvBarHide()
            }

            // Modes & film / recipe
            is FameCamIntent.SelectCaptureMode -> {
                val targetDrawer = when (intent.mode) {
                    FilmCaptureMode.FILM -> CameraDrawer.NONE
                    FilmCaptureMode.DREAMY -> CameraDrawer.DREAMY
                    FilmCaptureMode.PORTRAIT -> CameraDrawer.PORTRAIT
                    FilmCaptureMode.MANUAL -> CameraDrawer.MANUAL
                }
                if (_uiState.value.captureMode == intent.mode) {
                    if (targetDrawer != CameraDrawer.NONE) {
                        hapticTick()
                        setState {
                            it.copy(
                                activeDrawer = if (it.activeDrawer == targetDrawer) CameraDrawer.NONE else targetDrawer,
                                isProToolsOpen = false
                            )
                        }
                    }
                    return
                }
                cancelCaptureTimers()
                hapticTick()
                setState {
                    it.copy(
                        captureMode = intent.mode,
                        activeDrawer = targetDrawer,
                        isProToolsOpen = false
                    )
                }
            }
            is FameCamIntent.SelectFilmSimulation -> {
                val sim = findSimulation(intent.id) ?: return
                hapticTick()
                applySimulationToCamera(sim)
            }
            is FameCamIntent.SelectOptics -> {
                hapticTick()
                setState { it.copy(activeOptics = intent.optics) }
            }
            is FameCamIntent.UpdateCameraRecipe -> setState {
                val current = it.activeRecipe
                it.copy(activeRecipe = intent.transform(current).copy(filmId = current.filmId, presetId = current.presetId))
            }
            FameCamIntent.ResetCameraRecipe -> {
                hapticTick()
                applySimulationToCamera(_uiState.value.activeSimulation)
            }
            FameCamIntent.SaveCameraRecipeQuick -> saveCameraRecipeQuick()
            is FameCamIntent.SetDreamyIntensity -> setState {
                it.copy(dreamyIntensity = intent.value.coerceIn(0, 100))
            }
            is FameCamIntent.SetAperture -> setState {
                it.copy(aperture = intent.fStop.coerceIn(APERTURE_MIN, APERTURE_MAX))
            }
            is FameCamIntent.SelectManualTab -> setState { it.copy(manualTab = intent.tab) }
            is FameCamIntent.UpdateManualParamValue -> updateManualParam(intent.stepValue)
            FameCamIntent.ResetManualParamAuto -> resetManualParamAuto()

            // Pro tools
            is FameCamIntent.UpdateProTools -> updateProTools(intent.transform)
            FameCamIntent.ToggleIntervalometer -> {
                hapticTick()
                updateProTools { it.copy(intervalOn = !it.intervalOn) }
            }
            is FameCamIntent.ApplyProSetup -> applyProSetup(intent.setupId)
            is FameCamIntent.RequestDeleteProSetup -> requestDeleteProSetup(intent.setupId)
            is FameCamIntent.SaveNewProSetup -> saveNewProSetup(intent.name)
            is FameCamIntent.UpdateSplitPoint -> {
                val point = NormalizedPoint(intent.x, intent.y).clamped()
                updateProTools {
                    if (intent.isFocus) it.copy(splitFocus = point) else it.copy(splitMeter = point)
                }
            }

            // Navigation & film roll
            FameCamIntent.OpenFilmRoll -> {
                cancelCaptureTimers()
                setState {
                    it.copy(
                        screen = FameCamScreen.FILM_ROLL,
                        activeDrawer = CameraDrawer.NONE,
                        isProToolsOpen = false,
                        isEvBarVisible = false,
                        activeDialog = ActiveDialog.NONE
                    )
                }
                updateSensorRegistration()
            }
            FameCamIntent.BackToCamera -> {
                setState { it.clearPhotoDetail().copy(screen = FameCamScreen.CAMERA, activeDialog = ActiveDialog.NONE) }
                updateSensorRegistration()
            }
            is FameCamIntent.SelectGalleryFilter -> setState { it.copy(galleryFilter = intent.filter) }
            is FameCamIntent.OpenPhotoDetail -> openPhotoDetail(intent.photoId)
            FameCamIntent.BackToFilmRoll -> {
                setState { it.clearPhotoDetail().copy(screen = FameCamScreen.FILM_ROLL, activeDialog = ActiveDialog.NONE) }
                updateSensorRegistration()
            }

            // Photo detail & editor
            is FameCamIntent.TogglePhotoFavorite -> {
                hapticTick()
                viewModelScope.launch {
                    filmRollIo { toggleFavorite(intent.photoId) }
                        .onFailure { toast("Couldn't update favorite") }
                }
            }
            FameCamIntent.ShareActivePhoto -> {
                val photo = _uiState.value.activePhoto ?: return
                emit(FameCamEffect.SharePhoto(photo.renderedUri, photo.title))
            }
            FameCamIntent.DuplicateActivePhoto -> {
                val id = _uiState.value.activePhotoId ?: return
                viewModelScope.launch {
                    filmRollIo { duplicatePhoto(id) }
                        .onSuccess { toast("Photo duplicated") }
                        .onFailure { toast("Couldn't duplicate photo") }
                }
            }
            FameCamIntent.RequestDeleteActivePhoto -> {
                if (_uiState.value.activePhotoId == null) return
                setState { it.copy(activeDialog = ActiveDialog.DELETE_PHOTO) }
            }
            FameCamIntent.ConfirmDeleteActivePhoto -> confirmDeleteActivePhoto()
            is FameCamIntent.SetCompareOriginal -> setState { it.copy(isComparingOriginal = intent.comparing) }
            is FameCamIntent.SelectDraftFilmSimulation -> {
                hapticTick()
                selectDraftSimulation(intent.id)
            }
            is FameCamIntent.UpdateDraftRecipe -> updateDraft { s ->
                val current = s.draftRecipe ?: return@updateDraft s
                s.copy(draftRecipe = intent.transform(current).copy(filmId = current.filmId, presetId = current.presetId))
            }
            FameCamIntent.ResetDraftRecipe -> {
                val photo = _uiState.value.activePhoto ?: return
                hapticTick()
                setState { it.withDraftFrom(photo) }
            }
            FameCamIntent.SaveDraftToPhoto -> saveDraftToPhoto()
            FameCamIntent.UpdateActiveCustomRecipeFromDraft -> updateCustomRecipeFromDraft()

            // Recipe book & dialogs
            is FameCamIntent.OpenDialog -> setState {
                it.copy(
                    activeDialog = intent.dialog,
                    saveRecipeFromViewfinder = if (intent.dialog == ActiveDialog.SAVE_RECIPE) {
                        intent.fromViewfinder || it.screen == FameCamScreen.CAMERA
                    } else {
                        it.saveRecipeFromViewfinder
                    }
                ).clearDialogValidation()
            }
            FameCamIntent.DismissDialog -> setState {
                it.copy(activeDialog = ActiveDialog.NONE).clearDialogValidation()
            }
            is FameCamIntent.ConfirmSaveNewRecipe -> confirmSaveNewRecipe(intent)
            is FameCamIntent.UseRecipeFromBook -> {
                if (_uiState.value.screen == FameCamScreen.PHOTO_DETAIL) {
                    selectDraftSimulation(intent.id)
                } else {
                    findSimulation(intent.id)?.let(::applySimulationToCamera)
                }
                hapticTick()
                setState { it.copy(activeDialog = ActiveDialog.NONE).clearDialogValidation() }
            }
            is FameCamIntent.DuplicateCustomRecipe -> {
                val copy = recipeRepository.duplicateCustomRecipe(intent.id)
                if (copy != null) toast("Duplicated as ${copy.label}")
            }
            is FameCamIntent.RequestDeleteCustomRecipe -> requestDeleteCustomRecipe(intent.id)

            // Settings & errors
            is FameCamIntent.UpdateSettings -> settingsRepository.updateSettings(intent.transform)
            FameCamIntent.DismissError -> setState { it.copy(error = null) }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Observation
    // -----------------------------------------------------------------------------------------

    private fun observeEngine() {
        viewModelScope.launch {
            cameraEngine.surfaceRequest.collect { request -> setState { it.copy(surfaceRequest = request) } }
        }
        viewModelScope.launch {
            cameraEngine.capabilities.collect { caps ->
                setState { s ->
                    val flash = if (caps.hasFlashUnit) s.flashMode else FlashMode.OFF
                    s.copy(capabilities = caps, flashMode = flash)
                }
            }
        }
        viewModelScope.launch {
            cameraEngine.exposureIndex.collect { index -> setState { it.copy(exposureIndex = index) } }
        }
        viewModelScope.launch {
            cameraEngine.histogram.collect { data ->
                if (_uiState.value.isHistogramVisible) setState { it.copy(histogram = data) }
            }
        }
        viewModelScope.launch {
            sensorLevelProvider.orientation.collect { o -> setState { it.copy(orientation = o) } }
        }
    }

    private fun observeRepositories() {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                setState { s ->
                    if (!hasAppliedDefaultOptics) {
                        hasAppliedDefaultOptics = true
                        s.copy(settings = settings, activeOptics = settings.defaultOptics)
                    } else {
                        s.copy(settings = settings)
                    }
                }
            }
        }
        viewModelScope.launch {
            recipeRepository.customRecipes.collect { list -> setState { it.copy(customRecipes = list) } }
        }
        viewModelScope.launch {
            recipeRepository.proSetups.collect { list -> setState { it.copy(proSetups = list) } }
        }
        viewModelScope.launch {
            filmRollRepository.photos.collect { photos ->
                setState { s ->
                    val updated = s.copy(photos = photos)
                    if (s.screen == FameCamScreen.PHOTO_DETAIL && updated.activePhoto == null) {
                        updated.clearPhotoDetail().copy(
                            screen = FameCamScreen.FILM_ROLL,
                            activeDialog = ActiveDialog.NONE
                        )
                    } else {
                        updated
                    }
                }
            }
        }
    }

    private data class BindKey(
        val lensFacing: LensFacing,
        val aspectRatio: FilmAspectRatio,
        val histogram: Boolean
    )

    /** Re-binds when lens, aspect ratio or histogram-analysis requirements change. */
    private fun observeBindingRequirements() {
        viewModelScope.launch {
            uiState
                .map { BindKey(it.lensFacing, it.aspectRatio, it.isHistogramVisible) }
                .distinctUntilChanged()
                .collect { if (boundLifecycleOwner != null) rebindCamera() }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Camera binding
    // -----------------------------------------------------------------------------------------

    private fun rebindCamera() {
        val owner = boundLifecycleOwner ?: return
        bindJob?.cancel()
        bindJob = viewModelScope.launch {
            val s = _uiState.value
            setState { it.copy(isCameraReady = false) }
            cameraEngine.bind(
                lifecycleOwner = owner,
                lensFacing = s.lensFacing,
                aspectRatio = s.aspectRatio,
                flashMode = s.flashMode,
                enableHistogramAnalysis = s.isHistogramVisible
            ).onSuccess {
                setState { it.copy(isCameraReady = true, error = null) }
                val current = _uiState.value
                cameraEngine.setZoomRatio(logicalToHardwareZoom(current.zoomRatio, current.capabilities))
                applyEv(current.ev)
                applyCamera2Controls(current)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                setState {
                    it.copy(
                        isCameraReady = false,
                        error = CameraError.InitializationFailed(throwable.message ?: "Unable to start camera")
                    )
                }
            }
        }
    }

    private fun applyCamera2Controls(s: FameCamUiState = _uiState.value) {
        val p = s.proTools
        cameraEngine.applyCamera2Controls(
            isoAuto = p.isoAuto,
            isoValue = ISO_STEPS[s.isoIdx.coerceIn(ISO_STEPS.indices)],
            shutterAuto = p.shutterAuto,
            shutterStep = s.shutterIdx.coerceIn(SHUTTER_STEPS.indices),
            wbKelvin = if (p.wbPreset.id == WbPreset.AUTO.id) null else p.wbKelvin,
            afMode = p.afMode,
            manualFocusFraction = (p.manualFocus / 100f).coerceIn(0f, 1f)
        )
    }

    // -----------------------------------------------------------------------------------------
    // Zoom / exposure / focus
    // -----------------------------------------------------------------------------------------

    private fun applyZoom(logical: Float, lensMm: Int?, snapToLensStop: Boolean) {
        val zoom = logical.coerceIn(ZOOM_MIN, ZOOM_MAX)
        val mm = lensMm ?: if (snapToLensStop) {
            LENS_STOPS.firstOrNull { abs(it.zoom - zoom) < LENS_SNAP_TOLERANCE }?.mm
        } else {
            null
        }
        setState { it.copy(zoomRatio = zoom, activeLensMm = mm) }
        cameraEngine.setZoomRatio(logicalToHardwareZoom(zoom, _uiState.value.capabilities))
    }

    /**
     * Piecewise-linear map from the logical lens range [ZOOM_MIN]..[ZOOM_MAX] to the hardware range.
     * Logical 1× maps to hardware 1× (when supported); the ends map to the hardware limits, capped at
     * [ZOOM_MAX] on the tele side so logical and optical zoom agree whenever the hardware allows.
     */
    private fun logicalToHardwareZoom(logical: Float, caps: CameraCapabilities): Float {
        val hwMin = caps.minZoomRatio
        val hwMax = caps.maxZoomRatio
        if (hwMax <= hwMin) return hwMin
        val l = logical.coerceIn(ZOOM_MIN, ZOOM_MAX)
        val pivot = 1f.coerceIn(hwMin, hwMax)
        val teleEnd = hwMax.coerceAtMost(ZOOM_MAX).coerceAtLeast(pivot)
        return if (l <= 1f) {
            lerp(hwMin, pivot, (l - ZOOM_MIN) / (1f - ZOOM_MIN))
        } else {
            lerp(pivot, teleEnd, (l - 1f) / (ZOOM_MAX - 1f))
        }.coerceIn(hwMin, hwMax)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    private fun evToIndex(ev: Float, caps: CameraCapabilities): Int {
        if (!caps.supportsExposureCompensation || caps.exposureStepEv <= 0f) return 0
        return (ev / caps.exposureStepEv).roundToInt().coerceIn(caps.exposureIndexMin, caps.exposureIndexMax)
    }

    /** Applies EV to state + hardware. Without hardware EV support the value still drives the grade. */
    private fun applyEv(requested: Float) {
        val caps = _uiState.value.capabilities
        if (caps.supportsExposureCompensation) {
            val index = evToIndex(requested, caps)
            setState { it.copy(ev = index * caps.exposureStepEv, exposureIndex = index) }
            cameraEngine.setExposureCompensationIndex(index)
        } else {
            setState { it.copy(ev = requested.coerceIn(EV_STEPS.first(), EV_STEPS.last())) }
        }
    }

    private fun scheduleEvBarHide() {
        setState { it.copy(isEvBarVisible = true) }
        evBarHideJob?.cancel()
        evBarHideJob = viewModelScope.launch {
            delay(EV_BAR_HIDE_MS)
            setState { it.copy(isEvBarVisible = false) }
        }
    }

    private fun handleTapToFocus(intent: FameCamIntent.TapToFocus) {
        if (_uiState.value.screen != FameCamScreen.CAMERA) return
        focusJob?.cancel()
        setState { it.copy(focusState = FocusState.Focusing(intent.uiX, intent.uiY)) }
        scheduleEvBarHide()
        focusJob = viewModelScope.launch {
            val lock = _uiState.value.proTools.aeAfLock
            val ok = cameraEngine.focusAndMeter(intent.surfaceX, intent.surfaceY, lock)
            setState { it.copy(focusState = FocusState.Focused(intent.uiX, intent.uiY, ok)) }
            if (ok) hapticTick()
            if (!lock) {
                delay(FOCUS_RESET_MS)
                setState { it.copy(focusState = FocusState.Idle) }
            }
        }
    }

    private fun handleVolumeKey(isUp: Boolean) {
        val s = _uiState.value
        if (s.screen != FameCamScreen.CAMERA || s.activeDialog != ActiveDialog.NONE) return
        when (s.settings.volumeKeyAction) {
            VolumeKeyAction.SHUTTER -> handleShutterPressed()
            VolumeKeyAction.ZOOM -> applyZoom(
                s.zoomRatio + if (isUp) VOLUME_ZOOM_STEP else -VOLUME_ZOOM_STEP,
                lensMm = null,
                snapToLensStop = true
            )
        }
    }

    // -----------------------------------------------------------------------------------------
    // Capture pipeline (countdown → intervalometer / single → AEB)
    // -----------------------------------------------------------------------------------------

    private fun handleShutterPressed() {
        val s = _uiState.value
        if (s.screen != FameCamScreen.CAMERA) return
        if (countdownJob?.isActive == true) {
            cancelCountdown()
            return
        }
        if (intervalJob?.isActive == true) {
            intervalJob?.cancel()
            toast("Intervalometer stopped")
            return
        }
        if (captureJob?.isActive == true || s.isCapturing || !s.isCameraReady) return

        val action: () -> Unit = if (s.proTools.intervalOn) ::startIntervalometer else ::startSingleCapture
        if (s.timerDuration != TimerDuration.OFF) {
            startCountdown(s.timerDuration.seconds, action)
        } else {
            action()
        }
    }

    private fun startCountdown(seconds: Int, then: () -> Unit) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            try {
                for (remaining in seconds downTo 1) {
                    setState { it.copy(countdownSeconds = remaining) }
                    hapticTick()
                    delay(1_000L)
                }
            } finally {
                setState { it.copy(countdownSeconds = 0) }
            }
            then()
        }
    }

    private fun cancelCountdown() {
        if (countdownJob?.isActive != true) return
        countdownJob?.cancel()
        countdownJob = null
        setState { it.copy(countdownSeconds = 0) }
    }

    /** Cancels countdown and intervalometer; an in-flight capture is allowed to finish saving. */
    private fun cancelCaptureTimers() {
        cancelCountdown()
        intervalJob?.cancel()
        intervalJob = null
    }

    private fun startSingleCapture() {
        if (captureJob?.isActive == true) return
        captureJob = viewModelScope.launch { runCaptureSequence() }
    }

    private fun startIntervalometer() {
        if (intervalJob?.isActive == true) return
        intervalJob = viewModelScope.launch {
            val target = INTERVAL_DEFAULT_FRAMES
            setState { it.copy(intervalCapturedCount = 0, intervalTargetCount = target) }
            try {
                for (frame in 1..target) {
                    runCaptureSequence()
                    setState { it.copy(intervalCapturedCount = frame) }
                    if (frame < target) delay(_uiState.value.proTools.intervalSec.coerceIn(1, 10) * 1_000L)
                }
                toast("Interval complete · $target frames")
            } finally {
                setState { it.copy(intervalTargetCount = 0) }
            }
        }
    }

    /** One shutter actuation: a single frame, or an AEB burst when `aebShots` is 3 or 5. */
    private suspend fun runCaptureSequence() {
        if (_uiState.value.isCapturing) return
        setState { it.copy(isCapturing = true) }
        val baseState = _uiState.value
        val baseEv = baseState.ev
        val offsets = when (baseState.proTools.aebShots) {
            3 -> listOf(-1f, 0f, 1f)
            5 -> listOf(-2f, -1f, 0f, 1f, 2f)
            else -> null
        }
        try {
            if (offsets == null) {
                captureFrame(aebOffset = null, baseEv = baseEv)
            } else {
                val caps = baseState.capabilities
                for (offset in offsets) {
                    if (caps.supportsExposureCompensation) {
                        cameraEngine.setExposureCompensationIndex(evToIndex(baseEv + offset, caps))
                        delay(AEB_SETTLE_MS)
                    }
                    if (!captureFrame(aebOffset = offset, baseEv = baseEv)) break
                }
            }
        } finally {
            if (offsets != null) {
                val caps = _uiState.value.capabilities
                if (caps.supportsExposureCompensation) {
                    cameraEngine.setExposureCompensationIndex(evToIndex(baseEv, caps))
                }
            }
            setState { it.copy(isCapturing = false) }
        }
    }

    private suspend fun captureFrame(aebOffset: Float?, baseEv: Float): Boolean {
        val s = _uiState.value
        emit(FameCamEffect.ShutterFlash)
        hapticHeavy()

        // Without hardware EV control the bracket offset is baked into the grade instead.
        val gradeEv = if (aebOffset != null && !s.capabilities.supportsExposureCompensation) {
            baseEv + aebOffset
        } else {
            baseEv
        }
        val grade = computeFilmGrade(s.activeRecipe, s.gradeOptions(ev = gradeEv))
        val p = s.proTools
        val metadata = FilmCaptureMetadata(
            filmId = s.activeFilmId,
            presetId = s.activePresetId,
            code = s.activeSimulation.code,
            lensLabel = s.focalLengthLabel,
            shutter = if (p.shutterAuto) "Auto" else SHUTTER_STEPS[s.shutterIdx.coerceIn(SHUTTER_STEPS.indices)],
            iso = if (p.isoAuto) "Auto" else ISO_STEPS[s.isoIdx.coerceIn(ISO_STEPS.indices)].toString(),
            wbKelvin = p.wbKelvin,
            ev = baseEv + (aebOffset ?: 0f),
            afMode = p.afMode,
            focusPeaking = if (p.focusPeaking) p.peakStrength else 0,
            metering = p.metering,
            guide = p.guide,
            format = s.settings.captureFormat,
            aebBracketEv = aebOffset
        )
        val result = cameraEngine.captureFilmPhoto(
            flashMode = s.flashMode,
            recipe = s.activeRecipe,
            grade = grade,
            optics = s.activeOptics,
            aspectRatio = s.aspectRatio,
            mode = s.captureMode,
            aperture = String.format(Locale.US, "f/%.1f", s.aperture),
            isFrontCamera = s.lensFacing == LensFacing.FRONT,
            captureMetadata = metadata
        )
        result.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
            setState {
                it.copy(error = CameraError.PhotoCaptureFailed(throwable.message ?: "Photo capture failed"))
            }
        }
        return result.isSuccess
    }

    // -----------------------------------------------------------------------------------------
    // Film / recipe
    // -----------------------------------------------------------------------------------------

    private fun findSimulation(id: String): FilmSimulation? =
        _uiState.value.allFilmSimulations.firstOrNull { it.id == id }

    private fun FilmSimulation.boundRecipe(): FilmRecipe {
        val presetId = id.takeIf { isCustom }
        return recipe.copy(filmId = baseFilmId, presetId = presetId)
    }

    private fun applySimulationToCamera(sim: FilmSimulation) = setState {
        it.copy(
            activeFilmId = sim.baseFilmId,
            activePresetId = sim.id.takeIf { sim.isCustom },
            activeRecipe = sim.boundRecipe()
        )
    }

    private fun buildCustomSimulation(
        name: String,
        code: String,
        swatchId: String?,
        baseFilmId: String,
        recipe: FilmRecipe,
        fallbackSwatch: FilmSimulation
    ): FilmSimulation {
        val id = "custom-${System.currentTimeMillis()}-${java.util.UUID.randomUUID().toString().take(8)}"
        val base = BuiltInFilmSimulations.byId(baseFilmId)
        val swatch = SWATCH_OPTIONS.firstOrNull { it.id == swatchId }
        return FilmSimulation(
            id = id,
            label = name,
            code = code,
            isCustom = true,
            isMono = base.isMono,
            swatchStartHex = swatch?.startColorHex ?: fallbackSwatch.swatchStartHex,
            swatchEndHex = swatch?.endColorHex ?: fallbackSwatch.swatchEndHex,
            baseFilmId = base.id,
            grade = base.grade,
            recipe = recipe.copy(filmId = base.id, presetId = id)
        )
    }

    private fun saveCameraRecipeQuick() {
        val s = _uiState.value
        val existing = s.allFilmSimulations.map { it.label.lowercase(Locale.ROOT) }.toSet()
        val name = generateSequence(1) { it + 1 }
            .map { "My Recipe $it" }
            .first { it.lowercase(Locale.ROOT) !in existing }
        val sim = buildCustomSimulation(
            name = name,
            code = QUICK_RECIPE_CODE,
            swatchId = null,
            baseFilmId = s.activeFilmId,
            recipe = s.activeRecipe,
            fallbackSwatch = s.activeSimulation
        )
        recipeRepository.saveCustomRecipe(sim)
        applySimulationToCamera(sim)
        hapticHeavy()
        toast("Saved \"$name\"")
    }

    private fun confirmSaveNewRecipe(intent: FameCamIntent.ConfirmSaveNewRecipe) {
        val s = _uiState.value
        val name = intent.name.trim()
        val code = intent.code.trim().uppercase(Locale.ROOT)
        val validation = validateRecipe(name, code, s.allFilmSimulations.map { it.label })
        if (!validation.isValid) {
            setState {
                it.copy(
                    saveRecipeErrorName = validation.nameError?.message("Recipe name"),
                    saveRecipeErrorCode = if (validation.codeError) "Film code must be 2 uppercase letters" else null
                )
            }
            return
        }

        val fromViewfinder = s.saveRecipeFromViewfinder
        val sourceRecipe: FilmRecipe
        val baseFilmId: String
        val fallbackSwatch: FilmSimulation
        if (fromViewfinder) {
            sourceRecipe = s.activeRecipe
            baseFilmId = s.activeFilmId
            fallbackSwatch = s.activeSimulation
        } else {
            sourceRecipe = s.draftRecipe ?: return
            baseFilmId = s.draftFilmId ?: sourceRecipe.filmId
            fallbackSwatch = s.draftSimulation ?: s.activeSimulation
        }

        val sim = buildCustomSimulation(name, code, intent.swatchId, baseFilmId, sourceRecipe, fallbackSwatch)
        recipeRepository.saveCustomRecipe(sim)

        if (fromViewfinder || intent.applyToViewfinder) applySimulationToCamera(sim)
        if (!fromViewfinder) {
            updateDraft {
                it.copy(draftFilmId = sim.baseFilmId, draftPresetId = sim.id, draftRecipe = sim.recipe)
            }
        }
        setState { it.copy(activeDialog = ActiveDialog.NONE).clearDialogValidation() }
        hapticHeavy()
        toast("Saved recipe \"$name\"")
    }

    private fun requestDeleteCustomRecipe(id: String) {
        val s = _uiState.value
        val sim = s.customRecipes.firstOrNull { it.id == id } ?: return
        if (s.pendingDeletePresetId != id) {
            hapticTick()
            setState { it.copy(pendingDeletePresetId = id) }
            return
        }
        recipeRepository.deleteCustomRecipe(id)
        setState { st ->
            var next = st.copy(pendingDeletePresetId = null)
            if (next.activePresetId == id) {
                next = next.copy(activePresetId = null, activeRecipe = next.activeRecipe.copy(presetId = null))
            }
            if (next.draftPresetId == id) {
                next = next.copy(draftPresetId = null, draftRecipe = next.draftRecipe?.copy(presetId = null))
            }
            next
        }
        hapticHeavy()
        toast("Deleted \"${sim.label}\"")
    }

    // -----------------------------------------------------------------------------------------
    // Manual & pro tools
    // -----------------------------------------------------------------------------------------

    private fun updateManualParam(stepValue: Int) {
        val s = _uiState.value
        when (s.manualTab) {
            ManualParamTab.ISO -> {
                val idx = stepValue.coerceIn(ISO_STEPS.indices)
                if (idx == s.isoIdx && !s.proTools.isoAuto) return
                setState { it.copy(isoIdx = idx, proTools = it.proTools.copy(isoAuto = false), activeProSetupId = null) }
            }
            ManualParamTab.SHUTTER -> {
                val idx = stepValue.coerceIn(SHUTTER_STEPS.indices)
                if (idx == s.shutterIdx && !s.proTools.shutterAuto) return
                setState {
                    it.copy(shutterIdx = idx, proTools = it.proTools.copy(shutterAuto = false), activeProSetupId = null)
                }
            }
            ManualParamTab.WB -> {
                val idx = stepValue.coerceIn(WB_STEPS.indices)
                if (idx == s.wbIdx && s.proTools.wbPreset.id == WbPreset.CUSTOM.id) return
                setState {
                    it.copy(
                        wbIdx = idx,
                        proTools = it.proTools.copy(wbKelvin = WB_STEPS[idx], wbPreset = WbPreset.CUSTOM),
                        activeProSetupId = null
                    )
                }
            }
            ManualParamTab.EV -> {
                applyEv(EV_STEPS[stepValue.coerceIn(EV_STEPS.indices)])
            }
        }
        hapticTick()
        applyCamera2Controls()
    }

    private fun resetManualParamAuto() {
        when (_uiState.value.manualTab) {
            ManualParamTab.ISO -> setState {
                it.copy(isoIdx = DEFAULT_ISO_INDEX, proTools = it.proTools.copy(isoAuto = true))
            }
            ManualParamTab.SHUTTER -> setState {
                it.copy(
                    shutterIdx = DEFAULT_SHUTTER_INDEX,
                    proTools = it.proTools.copy(shutterAuto = true)
                )
            }
            ManualParamTab.WB -> setState {
                it.copy(
                    wbIdx = DEFAULT_WB_INDEX,
                    proTools = it.proTools.copy(wbPreset = WbPreset.AUTO, wbKelvin = WbPreset.AUTO.kelvin, wbTint = 0)
                )
            }
            ManualParamTab.EV -> applyEv(0f)
        }
        hapticTick()
        applyCamera2Controls()
    }

    private fun updateProTools(transform: (ProToolsConfig) -> ProToolsConfig) {
        val old = _uiState.value.proTools
        val new = transform(old)
        if (new == old) return
        setState { s ->
            val activeSetup = s.proSetups.firstOrNull { it.id == s.activeProSetupId }
            val wbIdx = if (new.wbKelvin != old.wbKelvin) nearestWbIndex(new.wbKelvin) else s.wbIdx
            s.copy(
                proTools = new,
                wbIdx = wbIdx,
                activeProSetupId = activeSetup?.takeIf { it.config == new }?.id
            )
        }
        if (old.intervalOn && !new.intervalOn) intervalJob?.cancel()
        applyCamera2Controls()
    }

    private fun nearestWbIndex(kelvin: Int): Int =
        WB_STEPS.indices.minByOrNull { abs(WB_STEPS[it] - kelvin) } ?: DEFAULT_WB_INDEX

    private fun applyProSetup(setupId: String) {
        val setup = _uiState.value.proSetups.firstOrNull { it.id == setupId } ?: return
        setState {
            it.copy(
                proTools = setup.config,
                activeProSetupId = setup.id,
                wbIdx = nearestWbIndex(setup.config.wbKelvin),
                pendingDeleteProSetupId = null
            )
        }
        if (!setup.config.intervalOn) intervalJob?.cancel()
        applyCamera2Controls()
        hapticTick()
        toast("Applied \"${setup.label}\"")
    }

    private fun requestDeleteProSetup(setupId: String) {
        val s = _uiState.value
        val setup = s.proSetups.firstOrNull { it.id == setupId } ?: return
        if (setup.builtIn) {
            toast("Built-in setups can't be deleted")
            return
        }
        if (s.pendingDeleteProSetupId != setupId) {
            hapticTick()
            setState { it.copy(pendingDeleteProSetupId = setupId) }
            return
        }
        recipeRepository.deleteProSetup(setupId)
        setState {
            it.copy(
                pendingDeleteProSetupId = null,
                activeProSetupId = it.activeProSetupId.takeIf { id -> id != setupId }
            )
        }
        hapticHeavy()
        toast("Deleted \"${setup.label}\"")
    }

    private fun saveNewProSetup(name: String) {
        val s = _uiState.value
        val trimmed = name.trim()
        val error = validateProSetup(trimmed, s.proSetups.map { it.label })
        if (error != null) {
            setState { it.copy(saveProSetupError = error.message("Setup name")) }
            return
        }
        val config = s.proTools
        val setup = ProSetup(
            id = "setup-${System.currentTimeMillis()}-${java.util.UUID.randomUUID().toString().take(8)}",
            label = trimmed,
            builtIn = false,
            description = "${config.guide.label} guide · ${config.metering.label} metering",
            config = config
        )
        recipeRepository.saveProSetup(setup)
        setState {
            it.copy(activeProSetupId = setup.id, activeDialog = ActiveDialog.NONE).clearDialogValidation()
        }
        hapticHeavy()
        toast("Saved setup \"$trimmed\"")
    }

    // -----------------------------------------------------------------------------------------
    // Photo detail
    // -----------------------------------------------------------------------------------------

    private fun openPhotoDetail(photoId: String) {
        val photo = _uiState.value.photos.firstOrNull { it.id == photoId } ?: return
        cancelCaptureTimers()
        setState {
            it.withDraftFrom(photo).copy(
                screen = FameCamScreen.PHOTO_DETAIL,
                activePhotoId = photo.id,
                activeDialog = ActiveDialog.NONE,
                isComparingOriginal = false
            )
        }
        updateSensorRegistration()
    }

    private fun selectDraftSimulation(id: String) {
        val sim = findSimulation(id) ?: return
        updateDraft {
            it.copy(draftFilmId = sim.baseFilmId, draftPresetId = sim.id.takeIf { sim.isCustom }, draftRecipe = sim.boundRecipe())
        }
    }

    /** Applies [transform] to the draft and recomputes [FameCamUiState.isDraftDirty]. */
    private inline fun updateDraft(crossinline transform: (FameCamUiState) -> FameCamUiState) = setState { s ->
        val next = transform(s)
        val photo = next.activePhoto
        next.copy(
            isDraftDirty = photo != null && (
                next.draftRecipe != photo.recipe ||
                    next.draftFilmId != photo.filmId ||
                    next.draftPresetId != photo.presetId
                )
        )
    }

    private fun saveDraftToPhoto() {
        val s = _uiState.value
        val photo = s.activePhoto ?: return
        val recipe = s.draftRecipe ?: return
        val grade = s.draftGrade ?: return
        if (s.isSavingEdit) return
        val filmId = s.draftFilmId ?: recipe.filmId
        val presetId = s.draftPresetId
        val code = s.draftSimulation?.code ?: photo.code
        setState { it.copy(isSavingEdit = true) }
        viewModelScope.launch {
            try {
                filmRollIo { updatePhotoRecipe(photo.id, recipe, filmId, presetId, code, grade, photo.optics) }
                    .onSuccess { updated ->
                        setState {
                            if (it.activePhotoId == updated.id) it.withDraftFrom(updated) else it
                        }
                        hapticHeavy()
                        toast("Edit saved")
                    }
                    .onFailure { toast("Couldn't save edit") }
            } finally {
                setState { it.copy(isSavingEdit = false) }
            }
        }
    }

    private fun updateCustomRecipeFromDraft() {
        val s = _uiState.value
        val presetId = s.draftPresetId ?: return
        val recipe = s.draftRecipe ?: return
        val sim = s.customRecipes.firstOrNull { it.id == presetId } ?: return
        val updated = recipe.copy(filmId = sim.baseFilmId, presetId = presetId)
        recipeRepository.updateCustomRecipe(presetId, updated)
        if (s.activePresetId == presetId) setState { it.copy(activeRecipe = updated) }
        hapticHeavy()
        toast("Updated \"${sim.label}\"")
    }

    private fun confirmDeleteActivePhoto() {
        val id = _uiState.value.activePhotoId ?: return
        setState { it.copy(activeDialog = ActiveDialog.NONE) }
        viewModelScope.launch {
            filmRollIo { deletePhoto(id) }
                .onSuccess {
                    setState {
                        if (it.activePhotoId == id) {
                            it.clearPhotoDetail().copy(screen = FameCamScreen.FILM_ROLL)
                        } else {
                            it
                        }
                    }
                    hapticHeavy()
                    toast("Photo deleted")
                }
                .onFailure { toast("Couldn't delete photo") }
        }
    }

    private suspend fun <T> filmRollIo(block: suspend FilmRollRepository.() -> Result<T>): Result<T> =
        try {
            withContext(ioDispatcher) { filmRollRepository.block() }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(t)
        }

    // -----------------------------------------------------------------------------------------
    // Sensor
    // -----------------------------------------------------------------------------------------

    private fun updateSensorRegistration() {
        val shouldRun = isResumed && _uiState.value.screen == FameCamScreen.CAMERA
        if (shouldRun == isSensorRunning) return
        isSensorRunning = shouldRun
        if (shouldRun) sensorLevelProvider.start() else sensorLevelProvider.stop()
    }

    // -----------------------------------------------------------------------------------------
    // State helpers
    // -----------------------------------------------------------------------------------------

    private inline fun setState(crossinline transform: (FameCamUiState) -> FameCamUiState) {
        _uiState.update { withGrade(transform(it)) }
    }

    private fun FameCamUiState.gradeOptions(ev: Float = this.ev) = FilmGradeOptions(
        ev = ev,
        mode = captureMode,
        optics = activeOptics,
        isoIndex = isoIdx,
        shutterIndex = shutterIdx,
        dreamyAmount = dreamyIntensity
    )

    /** Keeps [FameCamUiState.computedGrade] in sync with every input that affects it. */
    private fun withGrade(s: FameCamUiState): FameCamUiState {
        val grade = computeFilmGrade(s.activeRecipe, s.gradeOptions())
        return if (grade == s.computedGrade) s else s.copy(computedGrade = grade)
    }

    private fun FameCamUiState.withDraftFrom(photo: FilmPhoto) = copy(
        draftRecipe = photo.recipe,
        draftFilmId = photo.filmId,
        draftPresetId = photo.presetId,
        isDraftDirty = false
    )

    private fun FameCamUiState.clearPhotoDetail() = copy(
        activePhotoId = null,
        draftRecipe = null,
        draftFilmId = null,
        draftPresetId = null,
        isDraftDirty = false,
        isComparingOriginal = false,
        isSavingEdit = false
    )

    private fun FameCamUiState.clearDialogValidation() = copy(
        pendingDeletePresetId = null,
        pendingDeleteProSetupId = null,
        saveRecipeErrorName = null,
        saveRecipeErrorCode = null,
        saveProSetupError = null
    )

    private fun emit(effect: FameCamEffect) {
        _effects.trySend(effect)
    }

    private fun hapticTick() {
        if (_uiState.value.settings.haptics) emit(FameCamEffect.HapticTick)
    }

    private fun hapticHeavy() {
        if (_uiState.value.settings.haptics) emit(FameCamEffect.HapticHeavyClick)
    }

    private fun toast(message: String) = emit(FameCamEffect.ShowToast(message))

    override fun onCleared() {
        cancelCaptureTimers()
        if (isSensorRunning) {
            isSensorRunning = false
            sensorLevelProvider.stop()
        }
        boundLifecycleOwner = null
        cameraEngine.release()
        super.onCleared()
    }

    private companion object {
        const val APERTURE_MIN = 1.0f
        const val APERTURE_MAX = 16f
        const val LENS_SNAP_TOLERANCE = 0.05f
        const val VOLUME_ZOOM_STEP = 0.2f
        const val FOCUS_RESET_MS = 2_500L
        const val EV_BAR_HIDE_MS = 3_000L
        const val AEB_SETTLE_MS = 250L
        const val QUICK_RECIPE_CODE = "MR"
    }
}
