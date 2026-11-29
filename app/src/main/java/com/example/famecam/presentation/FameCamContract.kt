package com.example.famecam.presentation

import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.LifecycleOwner
import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraError
import com.example.famecam.domain.model.CameraSettings
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.DEFAULT_ISO_INDEX
import com.example.famecam.domain.model.DEFAULT_SHUTTER_INDEX
import com.example.famecam.domain.model.DeviceOrientation
import com.example.famecam.domain.model.FilmAspectRatio
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.FocusState
import com.example.famecam.domain.model.HistogramData
import com.example.famecam.domain.model.ISO_STEPS
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.domain.model.LensStop
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.model.ProSetup
import com.example.famecam.domain.model.ProToolTab
import com.example.famecam.domain.model.ProToolsConfig
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.usecase.ComputeFilmGradeUseCase
import com.example.famecam.domain.usecase.FilmGradeOptions

// ---------------------------------------------------------------------------------------------
// Navigation / UI enums
// ---------------------------------------------------------------------------------------------

enum class FameCamScreen { CAMERA, FILM_ROLL, PHOTO_DETAIL }

enum class CameraDrawer { NONE, FILMS, RECIPE, DREAMY, PORTRAIT, MANUAL }

enum class ManualParamTab(val label: String) {
    ISO("ISO"),
    SHUTTER("Shutter"),
    WB("WB"),
    EV("EV")
}

enum class GalleryFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    DREAMY("Dreamy"),
    PORTRAIT("Portrait"),
    MANUAL("Manual")
}

enum class ActiveDialog { NONE, SETTINGS, RECIPE_BOOK, SAVE_RECIPE, EXIF, SAVE_PRO_SETUP, DELETE_PHOTO }

/** EV dial stops (1/3 EV) used by the Manual "EV" tab; [ManualParamTab.EV] step values index this list. */
val EV_STEPS: List<Float> = (-6..6).map { it / 3f }

/** Index of 0 EV inside [EV_STEPS]. */
const val EV_ZERO_INDEX: Int = 6

/** White-balance dial default index (5400K). */
const val DEFAULT_WB_INDEX: Int = 3

/** Number of frames the intervalometer captures per run. */
const val INTERVAL_DEFAULT_FRAMES: Int = 10

/** Stateless grade calculator for [FameCamUiState.draftGrade]; resolves base stocks by film id. */
private val draftGradeCalculator = ComputeFilmGradeUseCase()

// ---------------------------------------------------------------------------------------------
// State
// ---------------------------------------------------------------------------------------------

/**
 * Single immutable MVI state for the whole Fame Cam app (camera, film roll, photo detail).
 */
data class FameCamUiState(
    // Navigation
    val screen: FameCamScreen = FameCamScreen.CAMERA,
    val activeDialog: ActiveDialog = ActiveDialog.NONE,

    // Camera hardware
    val isCameraReady: Boolean = false,
    val surfaceRequest: SurfaceRequest? = null,
    val capabilities: CameraCapabilities = CameraCapabilities(),
    val lensFacing: LensFacing = LensFacing.BACK,
    val flashMode: FlashMode = FlashMode.OFF,
    val timerDuration: TimerDuration = TimerDuration.OFF,
    val aspectRatio: FilmAspectRatio = FilmAspectRatio.RATIO_4_3,
    /** Logical zoom in [com.example.famecam.domain.model.ZOOM_MIN]..[com.example.famecam.domain.model.ZOOM_MAX]. */
    val zoomRatio: Float = 1.3f,
    /** Virtual prime focal length when zoom snapped to a [LensStop]; null for free zoom. */
    val activeLensMm: Int? = 35,
    val exposureIndex: Int = 0,
    val ev: Float = 0f,
    val isEvBarVisible: Boolean = false,
    val focusState: FocusState = FocusState.Idle,

    // Film & recipe
    val captureMode: FilmCaptureMode = FilmCaptureMode.FILM,
    val activeFilmId: String = BuiltInFilmSimulations.DEFAULT.id,
    val activePresetId: String? = null,
    val activeRecipe: FilmRecipe = BuiltInFilmSimulations.DEFAULT.recipe,
    val activeOptics: OpticalGlass = OpticalGlass.CLEAN,
    val dreamyIntensity: Int = 70,
    val aperture: Float = 2.0f,
    val computedGrade: ComputedFilmGrade = ComputedFilmGrade.NEUTRAL,

    // Manual & pro tools
    val manualTab: ManualParamTab = ManualParamTab.ISO,
    val isoIdx: Int = DEFAULT_ISO_INDEX,
    val shutterIdx: Int = DEFAULT_SHUTTER_INDEX,
    val wbIdx: Int = DEFAULT_WB_INDEX,
    val activeDrawer: CameraDrawer = CameraDrawer.NONE,
    val isProToolsOpen: Boolean = false,
    val proToolTab: ProToolTab = ProToolTab.COMPOSE,
    val proTools: ProToolsConfig = ProToolsConfig(),
    val activeProSetupId: String? = null,

    // Live telemetry
    val histogram: HistogramData = HistogramData.EMPTY,
    val orientation: DeviceOrientation = DeviceOrientation(),
    val hasOrientationSensor: Boolean = true,
    val isCapturing: Boolean = false,
    /** Remaining self-timer seconds; 0 when no countdown is running. */
    val countdownSeconds: Int = 0,
    val intervalCapturedCount: Int = 0,
    /** Frames requested for the running intervalometer; 0 when idle. */
    val intervalTargetCount: Int = 0,

    // Repository mirrors
    val settings: CameraSettings = CameraSettings(),
    val customRecipes: List<FilmSimulation> = emptyList(),
    val proSetups: List<ProSetup> = emptyList(),
    val photos: List<FilmPhoto> = emptyList(),

    // Film roll & photo detail
    val galleryFilter: GalleryFilter = GalleryFilter.ALL,
    val activePhotoId: String? = null,
    val draftRecipe: FilmRecipe? = null,
    val draftFilmId: String? = null,
    val draftPresetId: String? = null,
    val isDraftDirty: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val isSavingEdit: Boolean = false,

    // Dialog validation / confirmation
    val pendingDeletePresetId: String? = null,
    val pendingDeleteProSetupId: String? = null,
    val saveRecipeErrorName: String? = null,
    val saveRecipeErrorCode: String? = null,
    val saveProSetupError: String? = null,
    /** True when the Save Recipe dialog was opened from the viewfinder (vs. Photo Detail editor). */
    val saveRecipeFromViewfinder: Boolean = false,

    val error: CameraError? = null
) {
    val isDarkChrome: Boolean
        get() = screen == FameCamScreen.CAMERA

    val allFilmSimulations: List<FilmSimulation>
        get() = BuiltInFilmSimulations.ALL + customRecipes

    /** The film/preset currently loaded in the viewfinder. */
    val activeSimulation: FilmSimulation
        get() {
            val id = activePresetId ?: activeFilmId
            return allFilmSimulations.firstOrNull { it.id == id } ?: BuiltInFilmSimulations.byId(activeFilmId)
        }

    val filteredPhotos: List<FilmPhoto>
        get() = when (galleryFilter) {
            GalleryFilter.ALL -> photos
            GalleryFilter.FAVORITES -> photos.filter { it.favorite }
            GalleryFilter.DREAMY -> photos.filter { it.mode == FilmCaptureMode.DREAMY }
            GalleryFilter.PORTRAIT -> photos.filter { it.mode == FilmCaptureMode.PORTRAIT }
            GalleryFilter.MANUAL -> photos.filter { it.mode == FilmCaptureMode.MANUAL }
        }

    val activePhoto: FilmPhoto?
        get() = activePhotoId?.let { id -> photos.firstOrNull { it.id == id } }

    /** The film/preset selected in the Photo Detail editor draft. */
    val draftSimulation: FilmSimulation?
        get() {
            val id = draftPresetId ?: draftFilmId ?: return null
            return allFilmSimulations.firstOrNull { it.id == id } ?: BuiltInFilmSimulations.byId(draftFilmId)
        }

    /** Live preview grade for the Photo Detail editor draft. */
    val draftGrade: ComputedFilmGrade?
        get() {
            val photo = activePhoto ?: return null
            val recipe = draftRecipe ?: return null
            return draftGradeCalculator(
                recipe,
                FilmGradeOptions(ev = photo.ev, mode = photo.mode, optics = photo.optics)
            )
        }

    val focalLengthLabel: String
        get() = "${activeLensMm ?: (zoomRatio * 26f).toInt()}mm"

    val telemetrySummary: String
        get() {
            val iso = if (proTools.isoAuto) "ISO Auto" else "ISO ${ISO_STEPS[isoIdx.coerceIn(ISO_STEPS.indices)]}"
            return "${activeSimulation.code} · $focalLengthLabel · $iso · ${proTools.wbKelvin}K"
        }

    val isHistogramVisible: Boolean
        get() = capabilities.isHistogramSupported &&
            (captureMode == FilmCaptureMode.MANUAL || settings.histogram || isProToolsOpen)

    val isCountingDown: Boolean
        get() = countdownSeconds > 0

    val isIntervalRunning: Boolean
        get() = intervalTargetCount > 0
}

// ---------------------------------------------------------------------------------------------
// Intents
// ---------------------------------------------------------------------------------------------

sealed interface FameCamIntent {

    // Lifecycle
    data class BindCamera(val lifecycleOwner: LifecycleOwner) : FameCamIntent
    data object OnResume : FameCamIntent
    data object OnPause : FameCamIntent
    data class OnVolumeKey(val isUp: Boolean) : FameCamIntent

    // Viewfinder & top bar
    data object CycleFlash : FameCamIntent
    data object CycleTimer : FameCamIntent
    data object CycleAspectRatio : FameCamIntent
    data class ToggleDrawer(val drawer: CameraDrawer) : FameCamIntent
    data object CloseDrawers : FameCamIntent
    data object ToggleProTools : FameCamIntent
    data class SelectProToolTab(val tab: ProToolTab) : FameCamIntent
    data object FlipCamera : FameCamIntent
    data object ShutterPressed : FameCamIntent
    data object CancelCountdown : FameCamIntent

    // Focus & zoom
    data class TapToFocus(val uiX: Float, val uiY: Float, val surfaceX: Float, val surfaceY: Float) : FameCamIntent
    data class PinchZoom(val scaleFactor: Float) : FameCamIntent
    data class SetZoomRatio(val ratio: Float, val lensMm: Int? = null) : FameCamIntent
    data class StepZoom(val delta: Float) : FameCamIntent
    data class SelectLensStop(val stop: LensStop) : FameCamIntent
    data class SetEv(val ev: Float) : FameCamIntent
    data object ResetEv : FameCamIntent
    data class SetExposureIndex(val index: Int) : FameCamIntent

    // Modes & film / recipe
    data class SelectCaptureMode(val mode: FilmCaptureMode) : FameCamIntent
    data class SelectFilmSimulation(val id: String) : FameCamIntent
    data class SelectOptics(val optics: OpticalGlass) : FameCamIntent
    data class UpdateCameraRecipe(val transform: (FilmRecipe) -> FilmRecipe) : FameCamIntent
    data object ResetCameraRecipe : FameCamIntent
    data object SaveCameraRecipeQuick : FameCamIntent
    data class SetDreamyIntensity(val value: Int) : FameCamIntent
    data class SetAperture(val fStop: Float) : FameCamIntent
    data class SelectManualTab(val tab: ManualParamTab) : FameCamIntent
    /** [stepValue] is an index into ISO_STEPS / SHUTTER_STEPS / WB_STEPS / [EV_STEPS] for the active tab. */
    data class UpdateManualParamValue(val stepValue: Int) : FameCamIntent
    data object ResetManualParamAuto : FameCamIntent

    // Pro tools
    data class UpdateProTools(val transform: (ProToolsConfig) -> ProToolsConfig) : FameCamIntent
    data object ToggleIntervalometer : FameCamIntent
    data class ApplyProSetup(val setupId: String) : FameCamIntent
    data class RequestDeleteProSetup(val setupId: String) : FameCamIntent
    data class SaveNewProSetup(val name: String) : FameCamIntent
    data class UpdateSplitPoint(val isFocus: Boolean, val x: Float, val y: Float) : FameCamIntent

    // Navigation & film roll
    data object OpenFilmRoll : FameCamIntent
    data object BackToCamera : FameCamIntent
    data class SelectGalleryFilter(val filter: GalleryFilter) : FameCamIntent
    data class OpenPhotoDetail(val photoId: String) : FameCamIntent
    data object BackToFilmRoll : FameCamIntent

    // Photo detail & non-destructive editor
    data class TogglePhotoFavorite(val photoId: String) : FameCamIntent
    data object ShareActivePhoto : FameCamIntent
    data object DuplicateActivePhoto : FameCamIntent
    data object RequestDeleteActivePhoto : FameCamIntent
    data object ConfirmDeleteActivePhoto : FameCamIntent
    data class SetCompareOriginal(val comparing: Boolean) : FameCamIntent
    data class SelectDraftFilmSimulation(val id: String) : FameCamIntent
    data class UpdateDraftRecipe(val transform: (FilmRecipe) -> FilmRecipe) : FameCamIntent
    data object ResetDraftRecipe : FameCamIntent
    data object SaveDraftToPhoto : FameCamIntent
    data object UpdateActiveCustomRecipeFromDraft : FameCamIntent

    // Recipe book & save recipe dialog
    data class OpenDialog(val dialog: ActiveDialog, val fromViewfinder: Boolean = false) : FameCamIntent
    data object DismissDialog : FameCamIntent
    data class ConfirmSaveNewRecipe(
        val name: String,
        val code: String,
        val swatchId: String,
        val applyToViewfinder: Boolean
    ) : FameCamIntent
    data class UseRecipeFromBook(val id: String) : FameCamIntent
    data class DuplicateCustomRecipe(val id: String) : FameCamIntent
    data class RequestDeleteCustomRecipe(val id: String) : FameCamIntent

    // Settings & errors
    data class UpdateSettings(val transform: (CameraSettings) -> CameraSettings) : FameCamIntent
    data object DismissError : FameCamIntent
}

// ---------------------------------------------------------------------------------------------
// One-shot effects
// ---------------------------------------------------------------------------------------------

sealed interface FameCamEffect {
    data object ShutterFlash : FameCamEffect
    data object HapticTick : FameCamEffect
    data object HapticHeavyClick : FameCamEffect
    data class ShowToast(val message: String) : FameCamEffect
    data class SharePhoto(val uriString: String, val title: String) : FameCamEffect
}
