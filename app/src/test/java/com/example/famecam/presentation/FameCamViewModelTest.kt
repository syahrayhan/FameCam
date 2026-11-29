package com.example.famecam.presentation

import android.graphics.Bitmap
import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.famecam.domain.model.AfMode
import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.BuiltInProSetups
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.CameraError
import com.example.famecam.domain.model.CameraSettings
import com.example.famecam.domain.model.CaptureFormat
import com.example.famecam.domain.model.CompositionGuide
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.DeviceOrientation
import com.example.famecam.domain.model.FilmAspectRatio
import com.example.famecam.domain.model.FilmCaptureMetadata
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.model.HistogramData
import com.example.famecam.domain.model.LENS_STOPS
import com.example.famecam.domain.model.LensFacing
import com.example.famecam.domain.model.MeteringMode
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.model.ProSetup
import com.example.famecam.domain.model.ProToolTab
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.model.VolumeKeyAction
import com.example.famecam.domain.model.WbPreset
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Behavioral tests for the single MVI [FameCamViewModel] using in-memory fakes for every port.
 *
 * Conventions follow `CameraViewModelTest`: `StandardTestDispatcher` installed as Main, the same
 * dispatcher injected as `ioDispatcher`, and `advanceUntilIdle()` / `advanceTimeBy()` to drive
 * coroutines deterministically.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FameCamViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val delta = 1e-4f

    private lateinit var engine: FakeFilmCameraEngine
    private lateinit var filmRoll: FakeFilmRollRepository
    private lateinit var recipes: FakeRecipeRepository
    private lateinit var settings: FakeSettingsRepository
    private lateinit var sensor: FakeSensorLevelProvider
    private lateinit var vm: FameCamViewModel

    private val state: FameCamUiState get() = vm.uiState.value
    private val gradeCalc = ComputeFilmGradeUseCase()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        engine = FakeFilmCameraEngine()
        filmRoll = FakeFilmRollRepository(
            listOf(
                photo("p4", FilmCaptureMode.MANUAL, ts = 4),
                photo("p3", FilmCaptureMode.PORTRAIT, favorite = true, ts = 3),
                photo("p2", FilmCaptureMode.DREAMY, ts = 2),
                photo("p1", FilmCaptureMode.FILM, favorite = true, ts = 1)
            )
        )
        recipes = FakeRecipeRepository(BuiltInFilmSimulations.INITIAL_CUSTOM_PRESETS, BuiltInProSetups.ALL)
        settings = FakeSettingsRepository(CameraSettings())
        sensor = FakeSensorLevelProvider()
        vm = newViewModel()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel() = FameCamViewModel(
        cameraEngine = engine,
        filmRollRepository = filmRoll,
        recipeRepository = recipes,
        settingsRepository = settings,
        sensorLevelProvider = sensor,
        computeFilmGrade = ComputeFilmGradeUseCase(),
        validateRecipe = ValidateRecipeUseCase(),
        validateProSetup = ValidateProSetupUseCase(),
        cycleFlashMode = CycleFlashModeUseCase(),
        ioDispatcher = testDispatcher
    )

    /** Lets init-time collectors / photo loading settle without binding a camera. */
    private fun TestScope.settle() = advanceUntilIdle()

    /** Settles init, binds the camera and clears the engine call log. */
    private fun TestScope.bindCamera() {
        advanceUntilIdle()
        vm.onIntent(FameCamIntent.BindCamera(FakeLifecycleOwner))
        advanceUntilIdle()
        engine.clearCalls()
    }

    private fun TestScope.collectEffects(): MutableList<FameCamEffect> {
        val collected = mutableListOf<FameCamEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effects.toList(collected) }
        return collected
    }

    private fun List<FameCamEffect>.toasts() = filterIsInstance<FameCamEffect.ShowToast>().map { it.message }

    private fun expectedGrade(
        recipe: FilmRecipe,
        mode: FilmCaptureMode = FilmCaptureMode.FILM,
        optics: OpticalGlass = OpticalGlass.CLEAN,
        ev: Float = 0f,
        isoIdx: Int = 1,
        shutterIdx: Int = 5,
        dreamy: Int = 70
    ): ComputedFilmGrade = gradeCalc(recipe, FilmGradeOptions(ev, mode, optics, isoIdx, shutterIdx, dreamy))

    // =========================================================================================
    // Initial state
    // =========================================================================================

    @Test
    fun `initial state loads photos from the film roll newest first`() = runTest {
        settle()
        assertEquals(listOf("p4", "p3", "p2", "p1"), state.photos.map { it.id })
        assertEquals(1, filmRoll.loadCount)
    }

    @Test
    fun `initial state defaults to Classic Chrome 35mm Film mode and dark chrome`() = runTest {
        settle()
        assertEquals("cc", state.activeFilmId)
        assertEquals("CC", state.activeSimulation.code)
        assertEquals("Classic Chrome", state.activeSimulation.label)
        assertNull(state.activePresetId)
        assertEquals(BuiltInFilmSimulations.CLASSIC_CHROME.recipe, state.activeRecipe)
        assertEquals(1.3f, state.zoomRatio, 0f)
        assertEquals(35, state.activeLensMm)
        assertEquals("35mm", state.focalLengthLabel)
        assertEquals(FilmCaptureMode.FILM, state.captureMode)
        assertEquals(FameCamScreen.CAMERA, state.screen)
        assertTrue(state.isDarkChrome)
        assertEquals(OpticalGlass.CLEAN, state.activeOptics)
        assertEquals(CameraDrawer.NONE, state.activeDrawer)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
        assertFalse(state.isCapturing)
        assertFalse(state.isCameraReady)
        assertNull(state.error)
    }

    @Test
    fun `initial computedGrade is computed from the default recipe not NEUTRAL`() = runTest {
        // Grade is available synchronously, before any coroutine has run.
        assertEquals(expectedGrade(BuiltInFilmSimulations.CLASSIC_CHROME.recipe), state.computedGrade)
        assertNotEquals(ComputedFilmGrade.NEUTRAL, state.computedGrade)
    }

    @Test
    fun `initial state mirrors repositories and engine capabilities`() = runTest {
        settle()
        assertEquals(1, state.customRecipes.size)
        assertEquals("Amber Film", state.customRecipes.single().label)
        assertEquals(BuiltInProSetups.ALL, state.proSetups)
        assertEquals(engine.capabilities.value, state.capabilities)
        assertEquals(settings.settings.value, state.settings)
        assertEquals(9, state.allFilmSimulations.size)
    }

    @Test
    fun `default optics from settings is applied once and not overridden by later settings changes`() = runTest {
        settings.settings.value = CameraSettings(defaultOptics = OpticalGlass.QUARTER_MIST)
        val second = newViewModel()
        settle()
        assertEquals(OpticalGlass.QUARTER_MIST, second.uiState.value.activeOptics)

        second.onIntent(FameCamIntent.SelectOptics(OpticalGlass.WARM_HALATION))
        settings.settings.value = settings.settings.value.copy(defaultOptics = OpticalGlass.DREAMY_SOFT)
        settle()
        assertEquals(OpticalGlass.WARM_HALATION, second.uiState.value.activeOptics)
        assertEquals(OpticalGlass.DREAMY_SOFT, second.uiState.value.settings.defaultOptics)
    }

    @Test
    fun `photo load failure does not crash the view model`() = runTest {
        filmRoll.failLoad = true
        val second = newViewModel()
        settle()
        assertTrue(second.uiState.value.photos.isEmpty())
    }

    // =========================================================================================
    // Camera binding
    // =========================================================================================

    @Test
    fun `BindCamera binds the engine and marks the camera ready`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.BindCamera(FakeLifecycleOwner))
        settle()
        assertEquals(1, engine.bindCalls.size)
        assertEquals(LensFacing.BACK, engine.bindCalls.single().lensFacing)
        assertEquals(FilmAspectRatio.RATIO_4_3, engine.bindCalls.single().aspectRatio)
        assertTrue(state.isCameraReady)
        assertNull(state.error)
    }

    @Test
    fun `bind failure surfaces InitializationFailed and DismissError clears it`() = runTest {
        settle()
        engine.bindResult = Result.failure(IllegalStateException("no camera"))
        vm.onIntent(FameCamIntent.BindCamera(FakeLifecycleOwner))
        settle()
        assertFalse(state.isCameraReady)
        assertEquals(CameraError.InitializationFailed("no camera"), state.error)

        vm.onIntent(FameCamIntent.DismissError)
        assertNull(state.error)
    }

    @Test
    fun `changing aspect ratio re-binds the camera`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleAspectRatio)
        settle()
        assertEquals(FilmAspectRatio.RATIO_1_1, state.aspectRatio)
        assertEquals(1, engine.bindCalls.size)
        assertEquals(FilmAspectRatio.RATIO_1_1, engine.bindCalls.single().aspectRatio)
    }

    @Test
    fun `flip camera toggles lens facing and re-binds with the front camera`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.FlipCamera)
        settle()
        assertEquals(LensFacing.FRONT, state.lensFacing)
        assertEquals(LensFacing.FRONT, engine.bindCalls.last().lensFacing)
        assertTrue(state.isCameraReady)
    }

    @Test
    fun `flip camera is ignored when only one lens exists`() = runTest {
        engine.capabilities.value = engine.capabilities.value.copy(hasFrontCamera = false)
        bindCamera()
        vm.onIntent(FameCamIntent.FlipCamera)
        settle()
        assertEquals(LensFacing.BACK, state.lensFacing)
        assertTrue(engine.bindCalls.isEmpty())
    }

    @Test
    fun `binding applies the zoom ev and camera2 controls to the engine`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.BindCamera(FakeLifecycleOwner))
        settle()
        assertEquals(1, engine.zoomCalls.size)
        assertEquals(1.3f, engine.zoomCalls.single(), delta)
        assertEquals(listOf(0), engine.exposureCalls)
        assertEquals(1, engine.camera2Calls.size)
        assertTrue(engine.camera2Calls.single().isoAuto)
        assertTrue(engine.camera2Calls.single().shutterAuto)
        assertNull(engine.camera2Calls.single().wbKelvin) // AUTO white balance → engine decides
    }

    @Test
    fun `flash cycles OFF AUTO ON OFF and forwards to the engine`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleFlash)
        assertEquals(FlashMode.AUTO, state.flashMode)
        vm.onIntent(FameCamIntent.CycleFlash)
        assertEquals(FlashMode.ON, state.flashMode)
        vm.onIntent(FameCamIntent.CycleFlash)
        assertEquals(FlashMode.OFF, state.flashMode)
        assertEquals(listOf(FlashMode.AUTO, FlashMode.ON, FlashMode.OFF), engine.flashCalls)
    }

    @Test
    fun `flash stays OFF when the hardware has no flash unit`() = runTest {
        engine.capabilities.value = engine.capabilities.value.copy(hasFlashUnit = false)
        bindCamera()
        vm.onIntent(FameCamIntent.CycleFlash)
        assertEquals(FlashMode.OFF, state.flashMode)
    }

    @Test
    fun `timer cycles through all durations and wraps back to off`() = runTest {
        settle()
        val seen = (1..4).map {
            vm.onIntent(FameCamIntent.CycleTimer)
            state.timerDuration
        }
        assertEquals(
            listOf(TimerDuration.THREE_SEC, TimerDuration.FIVE_SEC, TimerDuration.TEN_SEC, TimerDuration.OFF),
            seen
        )
    }

    // =========================================================================================
    // Film & optics selection
    // =========================================================================================

    @Test
    fun `selecting a film updates active simulation recipe and computed grade`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("kd"))
        assertEquals("kd", state.activeFilmId)
        assertNull(state.activePresetId)
        assertEquals(BuiltInFilmSimulations.KYOTO_DUSK, state.activeSimulation)
        assertEquals(BuiltInFilmSimulations.KYOTO_DUSK.recipe, state.activeRecipe)
        assertEquals("KD", state.activeSimulation.code)
        assertEquals(expectedGrade(BuiltInFilmSimulations.KYOTO_DUSK.recipe), state.computedGrade)
    }

    @Test
    fun `every built-in film can be selected and yields a matching grade`() = runTest {
        settle()
        BuiltInFilmSimulations.ALL.forEach { sim ->
            vm.onIntent(FameCamIntent.SelectFilmSimulation(sim.id))
            assertEquals(sim.id, state.activeFilmId)
            assertEquals(sim, state.activeSimulation)
            assertEquals(sim.recipe, state.activeRecipe)
            assertEquals(expectedGrade(sim.recipe), state.computedGrade)
            assertEquals(sim.isMono, state.computedGrade.isMono)
        }
    }

    @Test
    fun `selecting Velvet Acros produces a mono zero-saturation grade`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("va"))
        assertTrue(state.computedGrade.isMono)
        assertEquals(0f, state.computedGrade.saturation, 0f)
    }

    @Test
    fun `selecting an unknown film id is ignored`() = runTest {
        settle()
        val before = state
        vm.onIntent(FameCamIntent.SelectFilmSimulation("nope"))
        assertEquals(before.activeFilmId, state.activeFilmId)
        assertEquals(before.activeRecipe, state.activeRecipe)
    }

    @Test
    fun `selecting a custom preset binds its base film and preset id`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("custom-amber-film"))
        assertEquals("cn", state.activeFilmId)
        assertEquals("custom-amber-film", state.activePresetId)
        assertEquals("Amber Film", state.activeSimulation.label)
        assertEquals("AF", state.activeSimulation.code)
        assertEquals("cn", state.activeRecipe.filmId)
        assertEquals("custom-amber-film", state.activeRecipe.presetId)
    }

    @Test
    fun `selecting optical glass updates optics and computed grade`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectOptics(OpticalGlass.DREAMY_SOFT))
        assertEquals(OpticalGlass.DREAMY_SOFT, state.activeOptics)
        assertEquals(0.58f, state.computedGrade.opticsFxAlpha, delta)
        assertEquals(0.4f, state.computedGrade.opticsBlurDp, delta)

        vm.onIntent(FameCamIntent.SelectOptics(OpticalGlass.QUARTER_MIST))
        assertEquals(0.46f, state.computedGrade.opticsFxAlpha, delta)
        assertEquals(0.15f, state.computedGrade.opticsBlurDp, delta)

        vm.onIntent(FameCamIntent.SelectOptics(OpticalGlass.WARM_HALATION))
        assertEquals(0.52f, state.computedGrade.opticsFxAlpha, delta)

        vm.onIntent(FameCamIntent.SelectOptics(OpticalGlass.CLEAN))
        assertEquals(0f, state.computedGrade.opticsFxAlpha, 0f)
        assertEquals(expectedGrade(BuiltInFilmSimulations.CLASSIC_CHROME.recipe), state.computedGrade)
    }

    @Test
    fun `film and optics selections combine in the computed grade`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("gh"))
        vm.onIntent(FameCamIntent.SelectOptics(OpticalGlass.WARM_HALATION))
        assertEquals(
            expectedGrade(BuiltInFilmSimulations.GOLDEN_HALATION.recipe, optics = OpticalGlass.WARM_HALATION),
            state.computedGrade
        )
    }

    @Test
    fun `UpdateCameraRecipe applies the transform but preserves film and preset binding`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("custom-amber-film"))
        vm.onIntent(FameCamIntent.UpdateCameraRecipe { it.copy(grain = 77, filmId = "va", presetId = "hijack") })
        assertEquals(77, state.activeRecipe.grain)
        assertEquals("cn", state.activeRecipe.filmId)
        assertEquals("custom-amber-film", state.activeRecipe.presetId)
        assertEquals(expectedGrade(state.activeRecipe), state.computedGrade)
        assertEquals(0.77f * 0.42f, state.computedGrade.grainAlpha, delta)
    }

    @Test
    fun `ResetCameraRecipe restores the simulation default recipe`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("ng"))
        vm.onIntent(FameCamIntent.UpdateCameraRecipe { it.copy(bloom = 99, vignette = 1) })
        assertNotEquals(BuiltInFilmSimulations.NOSTALGIC_GLOW.recipe, state.activeRecipe)
        vm.onIntent(FameCamIntent.ResetCameraRecipe)
        assertEquals(BuiltInFilmSimulations.NOSTALGIC_GLOW.recipe, state.activeRecipe)
    }

    // =========================================================================================
    // Capture modes & contextual drawers
    // =========================================================================================

    @Test
    fun `selecting each capture mode opens its contextual drawer`() = runTest {
        settle()
        val expected = mapOf(
            FilmCaptureMode.DREAMY to CameraDrawer.DREAMY,
            FilmCaptureMode.PORTRAIT to CameraDrawer.PORTRAIT,
            FilmCaptureMode.MANUAL to CameraDrawer.MANUAL,
            FilmCaptureMode.FILM to CameraDrawer.NONE
        )
        expected.forEach { (mode, expectedDrawer) ->
            vm.onIntent(FameCamIntent.ToggleDrawer(CameraDrawer.FILMS))
            assertEquals(CameraDrawer.FILMS, state.activeDrawer)
            vm.onIntent(FameCamIntent.SelectCaptureMode(mode))
            assertEquals(mode, state.captureMode)
            assertEquals(expectedDrawer, state.activeDrawer)
        }
    }

    @Test
    fun `each mode's contextual drawer opens and toggles closed`() = runTest {
        settle()
        mapOf(
            FilmCaptureMode.DREAMY to CameraDrawer.DREAMY,
            FilmCaptureMode.PORTRAIT to CameraDrawer.PORTRAIT,
            FilmCaptureMode.MANUAL to CameraDrawer.MANUAL
        ).forEach { (mode, drawer) ->
            vm.onIntent(FameCamIntent.SelectCaptureMode(mode))
            assertEquals(drawer, state.activeDrawer)
            vm.onIntent(FameCamIntent.ToggleDrawer(drawer))
            assertEquals(CameraDrawer.NONE, state.activeDrawer)
            vm.onIntent(FameCamIntent.ToggleDrawer(drawer))
            assertEquals(drawer, state.activeDrawer)
        }
    }

    @Test
    fun `opening a drawer closes pro tools and vice versa`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.ToggleProTools)
        assertTrue(state.isProToolsOpen)
        vm.onIntent(FameCamIntent.ToggleDrawer(CameraDrawer.RECIPE))
        assertFalse(state.isProToolsOpen)
        assertEquals(CameraDrawer.RECIPE, state.activeDrawer)
        vm.onIntent(FameCamIntent.ToggleProTools)
        assertTrue(state.isProToolsOpen)
        assertEquals(CameraDrawer.NONE, state.activeDrawer)
        vm.onIntent(FameCamIntent.CloseDrawers)
        assertFalse(state.isProToolsOpen)
        assertEquals(CameraDrawer.NONE, state.activeDrawer)
    }

    @Test
    fun `Dreamy mode boosts bloom and fade and the dial rescales the boost`() = runTest {
        settle()
        val filmGrade = state.computedGrade

        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.DREAMY))
        assertEquals(FilmCaptureMode.DREAMY, state.captureMode)
        // default dreamy amount = 70 → boost 1.33
        assertEquals(filmGrade.bloomAlpha * 1.33f, state.computedGrade.bloomAlpha, delta)
        assertEquals(filmGrade.fadeAlpha * 1.33f, state.computedGrade.fadeAlpha, delta)

        vm.onIntent(FameCamIntent.SetDreamyIntensity(100))
        assertEquals(filmGrade.bloomAlpha * 1.6f, state.computedGrade.bloomAlpha, delta)

        vm.onIntent(FameCamIntent.SetDreamyIntensity(0))
        assertEquals(filmGrade.bloomAlpha * 0.7f, state.computedGrade.bloomAlpha, delta)

        vm.onIntent(FameCamIntent.SetDreamyIntensity(500))
        assertEquals(100, state.dreamyIntensity)
        vm.onIntent(FameCamIntent.SetDreamyIntensity(-5))
        assertEquals(0, state.dreamyIntensity)
    }

    @Test
    fun `leaving Dreamy mode restores the base bloom and fade`() = runTest {
        settle()
        val base = state.computedGrade
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.DREAMY))
        assertNotEquals(base, state.computedGrade)
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.FILM))
        assertEquals(base, state.computedGrade)
    }

    @Test
    fun `Portrait mode keeps the base grade and exposes the aperture control`() = runTest {
        settle()
        val base = state.computedGrade
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.PORTRAIT))
        assertEquals(FilmCaptureMode.PORTRAIT, state.captureMode)
        assertEquals(base, state.computedGrade)

        vm.onIntent(FameCamIntent.SetAperture(1.4f))
        assertEquals(1.4f, state.aperture, 0f)
        vm.onIntent(FameCamIntent.SetAperture(0.1f))
        assertEquals(1.0f, state.aperture, 0f)
        vm.onIntent(FameCamIntent.SetAperture(99f))
        assertEquals(16f, state.aperture, 0f)
    }

    @Test
    fun `Manual mode applies ISO and shutter brightness deltas including ISO 64 at index 0`() = runTest {
        settle()
        val base = state.computedGrade
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.MANUAL))
        // default ISO 100 / 1/125s → no delta
        assertEquals(base.brightness, state.computedGrade.brightness, delta)

        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.ISO))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(0)) // ISO 64
        assertEquals(0, state.isoIdx)
        assertFalse(state.proTools.isoAuto)
        assertEquals(base.brightness - 0.012f, state.computedGrade.brightness, delta)

        vm.onIntent(FameCamIntent.UpdateManualParamValue(6)) // ISO 3200
        assertEquals(base.brightness + 5 * 0.012f, state.computedGrade.brightness, delta)

        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.SHUTTER))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(0)) // 1/4000s
        assertEquals(0, state.shutterIdx)
        assertFalse(state.proTools.shutterAuto)
        assertEquals(base.brightness + 5 * 0.012f + 5 * 0.008f, state.computedGrade.brightness, delta)
    }

    @Test
    fun `ISO changes do not affect the grade outside Manual mode`() = runTest {
        settle()
        val base = state.computedGrade
        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.ISO))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(0))
        assertEquals(base, state.computedGrade)
    }

    @Test
    fun `manual params are clamped and forwarded to camera2 controls`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.ISO))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(99))
        assertEquals(6, state.isoIdx)
        assertEquals(3200, engine.camera2Calls.last().isoValue)
        assertFalse(engine.camera2Calls.last().isoAuto)

        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.WB))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(0))
        assertEquals(0, state.wbIdx)
        assertEquals(3200, state.proTools.wbKelvin)
        assertEquals(WbPreset.CUSTOM, state.proTools.wbPreset)
        assertEquals(3200, engine.camera2Calls.last().wbKelvin)
    }

    @Test
    fun `ResetManualParamAuto returns the active tab to auto`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.ISO))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(4))
        vm.onIntent(FameCamIntent.ResetManualParamAuto)
        assertTrue(state.proTools.isoAuto)
        assertEquals(1, state.isoIdx)

        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.SHUTTER))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(2))
        vm.onIntent(FameCamIntent.ResetManualParamAuto)
        assertTrue(state.proTools.shutterAuto)
        assertEquals(5, state.shutterIdx)

        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.WB))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(5))
        vm.onIntent(FameCamIntent.ResetManualParamAuto)
        assertEquals(WbPreset.AUTO, state.proTools.wbPreset)
        assertEquals(5400, state.proTools.wbKelvin)
        assertEquals(3, state.wbIdx)
    }

    @Test
    fun `selecting the already active capture mode is a no-op`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.ToggleDrawer(CameraDrawer.FILMS))
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.FILM))
        settle()
        assertEquals(CameraDrawer.FILMS, state.activeDrawer) // drawer not closed
        assertTrue(effects.isEmpty())
    }

    // =========================================================================================
    // Zoom
    // =========================================================================================

    @Test
    fun `SetZoomRatio maps logical zoom to hardware zoom inside the hardware range`() = runTest {
        bindCamera()
        // hardware 0.5×..8×: logical 0.5→0.5, 1→1, 3→3, 5→5 (capped at ZOOM_MAX on the tele side)
        listOf(0.5f to 0.5f, 1f to 1f, 3f to 3f, 5f to 5f).forEach { (logical, hw) ->
            vm.onIntent(FameCamIntent.SetZoomRatio(logical))
            assertEquals(logical, state.zoomRatio, delta)
            assertEquals("logical=$logical", hw, engine.zoomCalls.last(), delta)
        }
    }

    @Test
    fun `SetZoomRatio clamps logical zoom into the lens range`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SetZoomRatio(50f))
        assertEquals(5f, state.zoomRatio, 0f)
        vm.onIntent(FameCamIntent.SetZoomRatio(0.01f))
        assertEquals(0.5f, state.zoomRatio, 0f)
        vm.onIntent(FameCamIntent.SetZoomRatio(-3f))
        assertEquals(0.5f, state.zoomRatio, 0f)
    }

    @Test
    fun `SetZoomRatio records the supplied lens or none for free zoom`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SetZoomRatio(1.9f, lensMm = 50))
        assertEquals(50, state.activeLensMm)
        assertEquals("50mm", state.focalLengthLabel)
        // SetZoomRatio never snaps on its own — free zoom has no lens.
        vm.onIntent(FameCamIntent.SetZoomRatio(1.9f))
        assertNull(state.activeLensMm)
        assertEquals("${(1.9f * 26f).toInt()}mm", state.focalLengthLabel)
    }

    @Test
    fun `hardware range narrower than the logical range maps to its own limits`() = runTest {
        engine.capabilities.value = engine.capabilities.value.copy(minZoomRatio = 1f, maxZoomRatio = 4f)
        bindCamera()
        // logical ≤ 1 → hardware min (1×); logical 3 → midpoint of 1..4; logical 5 → hardware max (4×)
        vm.onIntent(FameCamIntent.SetZoomRatio(0.5f))
        assertEquals(1f, engine.zoomCalls.last(), delta)
        vm.onIntent(FameCamIntent.SetZoomRatio(3f))
        assertEquals(2.5f, engine.zoomCalls.last(), delta)
        vm.onIntent(FameCamIntent.SetZoomRatio(5f))
        assertEquals(4f, engine.zoomCalls.last(), delta)
    }

    @Test
    fun `hardware that cannot zoom always receives its fixed ratio`() = runTest {
        engine.capabilities.value = CameraCapabilities(minZoomRatio = 1f, maxZoomRatio = 1f)
        bindCamera()
        listOf(0.5f, 1.3f, 5f).forEach {
            vm.onIntent(FameCamIntent.SetZoomRatio(it))
            assertEquals(1f, engine.zoomCalls.last(), 0f)
        }
    }

    @Test
    fun `mapped hardware zoom never leaves the hardware bounds`() = runTest {
        engine.capabilities.value = engine.capabilities.value.copy(minZoomRatio = 0.6f, maxZoomRatio = 3.5f)
        bindCamera()
        var logical = 0.1f
        while (logical < 8f) {
            vm.onIntent(FameCamIntent.SetZoomRatio(logical))
            val hw = engine.zoomCalls.last()
            assertTrue("hw=$hw at logical=$logical", hw in 0.6f - delta..3.5f + delta)
            logical += 0.17f
        }
    }

    @Test
    fun `StepZoom moves logical zoom by delta`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.StepZoom(0.2f))
        assertEquals(1.5f, state.zoomRatio, delta)
        assertNull(state.activeLensMm)
        vm.onIntent(FameCamIntent.StepZoom(-0.2f))
        assertEquals(1.3f, state.zoomRatio, delta)
        // 1.3 is the 35mm stop, so stepping back lands on it again and snaps.
        assertEquals(35, state.activeLensMm)
    }

    @Test
    fun `StepZoom snaps to a lens stop within tolerance and clamps at the ends`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.StepZoom(0.6f)) // 1.3 + 0.6 = 1.9 → 50mm
        assertEquals(1.9f, state.zoomRatio, delta)
        assertEquals(50, state.activeLensMm)

        vm.onIntent(FameCamIntent.StepZoom(100f))
        assertEquals(5f, state.zoomRatio, 0f)
        assertEquals(135, state.activeLensMm)

        vm.onIntent(FameCamIntent.StepZoom(-100f))
        assertEquals(0.5f, state.zoomRatio, 0f)
        assertEquals(16, state.activeLensMm)
    }

    @Test
    fun `PinchZoom scales the current zoom and snaps to lens stops`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.PinchZoom(2f))
        assertEquals(2.6f, state.zoomRatio, delta)
        assertNull(state.activeLensMm)
        vm.onIntent(FameCamIntent.SetZoomRatio(1.9f))
        vm.onIntent(FameCamIntent.PinchZoom(1.0f))
        assertEquals(50, state.activeLensMm)
        vm.onIntent(FameCamIntent.PinchZoom(100f))
        assertEquals(5f, state.zoomRatio, 0f)
    }

    @Test
    fun `SelectLensStop sets the stop's zoom and lens for every stop`() = runTest {
        bindCamera()
        LENS_STOPS.forEach { stop ->
            vm.onIntent(FameCamIntent.SelectLensStop(stop))
            assertEquals(stop.zoom, state.zoomRatio, delta)
            assertEquals(stop.mm, state.activeLensMm)
            assertEquals("${stop.mm}mm", state.focalLengthLabel)
            assertTrue(engine.zoomCalls.last() in 0.5f..8f)
        }
    }

    @Test
    fun `SelectLensStop maps the 85mm stop to the right hardware zoom`() = runTest {
        bindCamera()
        val stop = LENS_STOPS.first { it.mm == 85 }
        vm.onIntent(FameCamIntent.SelectLensStop(stop))
        // logical 3.2 on hardware 0.5..8 → 1 + (3.2 − 1) / 4 × (5 − 1) = 3.2
        assertEquals(3.2f, engine.zoomCalls.last(), delta)
    }

    // =========================================================================================
    // Exposure compensation & focus
    // =========================================================================================

    @Test
    fun `SetEv quantizes to the hardware step and shows the EV bar temporarily`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SetEv(1f))
        assertEquals(3, state.exposureIndex)
        assertEquals(1f, state.ev, 0.01f)
        assertEquals(3, engine.exposureCalls.last())
        assertTrue(state.isEvBarVisible)

        advanceTimeBy(3_100L)
        assertFalse(state.isEvBarVisible)
    }

    @Test
    fun `SetEv is clamped to the hardware exposure index range`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SetEv(99f))
        assertEquals(6, state.exposureIndex)
        vm.onIntent(FameCamIntent.SetEv(-99f))
        assertEquals(-6, state.exposureIndex)
    }

    @Test
    fun `ResetEv returns EV to zero`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SetEv(1.3f))
        vm.onIntent(FameCamIntent.ResetEv)
        assertEquals(0f, state.ev, delta)
        assertEquals(0, state.exposureIndex)
    }

    @Test
    fun `EV without hardware support still drives the computed grade`() = runTest {
        engine.capabilities.value = engine.capabilities.value.copy(exposureIndexMin = 0, exposureIndexMax = 0)
        bindCamera()
        vm.onIntent(FameCamIntent.SetEv(1f))
        assertEquals(1f, state.ev, delta)
        assertTrue(engine.exposureCalls.isEmpty())
        assertEquals(expectedGrade(state.activeRecipe, ev = 1f), state.computedGrade)
    }

    @Test
    fun `tap to focus runs focus and metering then resets the reticle`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.TapToFocus(10f, 20f, 100f, 200f))
        assertEquals(com.example.famecam.domain.model.FocusState.Focusing(10f, 20f), state.focusState)
        advanceTimeBy(100L)
        assertEquals(com.example.famecam.domain.model.FocusState.Focused(10f, 20f, true), state.focusState)
        assertEquals(Triple(100f, 200f, false), engine.focusCalls.single())
        advanceTimeBy(3_000L)
        assertEquals(com.example.famecam.domain.model.FocusState.Idle, state.focusState)
    }

    // =========================================================================================
    // Shutter / capture
    // =========================================================================================

    @Test
    fun `shutter is ignored until the camera is ready`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `shutter captures a photo immediately with the active film state`() = runTest {
        bindCamera()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("cn"))
        vm.onIntent(FameCamIntent.SelectOptics(OpticalGlass.QUARTER_MIST))
        val gradeBefore = state.computedGrade

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        val call = engine.captureCalls.single()
        assertEquals(gradeBefore, call.grade)
        assertEquals(BuiltInFilmSimulations.CLASSIC_NEG.recipe, call.recipe)
        assertEquals(OpticalGlass.QUARTER_MIST, call.optics)
        assertEquals(FilmCaptureMode.FILM, call.mode)
        assertEquals(FilmAspectRatio.RATIO_4_3, call.aspectRatio)
        assertEquals("f/2.0", call.aperture)
        assertFalse(call.isFrontCamera)
        assertEquals("cn", call.metadata.filmId)
        assertEquals("CN", call.metadata.code)
        assertEquals("35mm", call.metadata.lensLabel)
        assertEquals("Auto", call.metadata.iso)
        assertEquals("Auto", call.metadata.shutter)
        assertEquals(CaptureFormat.JPEG_HEIF, call.metadata.format)
        assertNull(call.metadata.aebBracketEv)
        assertFalse(state.isCapturing)
        assertNull(state.error)
        assertTrue(effects.contains(FameCamEffect.ShutterFlash))
        assertTrue(effects.contains(FameCamEffect.HapticHeavyClick))
    }

    @Test
    fun `manual ISO and shutter are stamped into capture metadata`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.ISO))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(3)) // ISO 400
        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.SHUTTER))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(4)) // 1/250s
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.MANUAL))

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        val call = engine.captureCalls.single()
        assertEquals("400", call.metadata.iso)
        assertEquals("1/250s", call.metadata.shutter)
        assertEquals(FilmCaptureMode.MANUAL, call.mode)
    }

    @Test
    fun `front camera capture is flagged on the engine call`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.FlipCamera)
        settle()
        engine.clearCalls()
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertTrue(engine.captureCalls.single().isFrontCamera)
    }

    @Test
    fun `capture failure surfaces PhotoCaptureFailed and resets isCapturing`() = runTest {
        bindCamera()
        engine.captureResult = Result.failure(IllegalStateException("sensor busy"))
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(CameraError.PhotoCaptureFailed("sensor busy"), state.error)
        assertFalse(state.isCapturing)

        // Recoverable: next capture succeeds.
        engine.captureResult = null
        vm.onIntent(FameCamIntent.DismissError)
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(2, engine.captureCalls.size)
        assertNull(state.error)
    }

    @Test
    fun `self-timer counts down before capturing`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleTimer) // 3s
        vm.onIntent(FameCamIntent.ShutterPressed)

        advanceTimeBy(100L)
        assertEquals(3, state.countdownSeconds)
        assertTrue(state.isCountingDown)
        advanceTimeBy(1_000L)
        assertEquals(2, state.countdownSeconds)
        advanceTimeBy(1_000L)
        assertEquals(1, state.countdownSeconds)
        assertTrue(engine.captureCalls.isEmpty())

        settle()
        assertEquals(0, state.countdownSeconds)
        assertEquals(1, engine.captureCalls.size)
    }

    @Test
    fun `pressing the shutter during a countdown cancels it`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleTimer)
        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(1_500L)
        assertEquals(2, state.countdownSeconds)
        assertTrue(engine.captureCalls.isEmpty())

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(0, state.countdownSeconds)
        assertFalse(state.isCountingDown)
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `CancelCountdown aborts a running countdown without capturing`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleTimer)
        vm.onIntent(FameCamIntent.CycleTimer) // 5s
        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(2_100L)
        assertEquals(3, state.countdownSeconds)
        vm.onIntent(FameCamIntent.CancelCountdown)
        settle()
        assertEquals(0, state.countdownSeconds)
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `CancelCountdown without a running countdown is harmless`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CancelCountdown)
        settle()
        assertEquals(0, state.countdownSeconds)
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `switching mode during a countdown cancels it`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleTimer)
        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(500L)
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.PORTRAIT))
        settle()
        assertEquals(0, state.countdownSeconds)
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `concurrent shutter presses while capturing are guarded`() = runTest {
        bindCamera()
        engine.captureDelayMs = 1_000L

        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(100L)
        assertTrue(state.isCapturing)

        vm.onIntent(FameCamIntent.ShutterPressed)
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        assertEquals(1, engine.captureCalls.size)
        assertFalse(state.isCapturing)

        // Once finished, another capture is allowed.
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(2, engine.captureCalls.size)
    }

    @Test
    fun `flip camera is blocked while a capture is in flight`() = runTest {
        bindCamera()
        engine.captureDelayMs = 1_000L
        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(100L)
        vm.onIntent(FameCamIntent.FlipCamera)
        settle()
        assertEquals(LensFacing.BACK, state.lensFacing)
    }

    @Test
    fun `shutter on a non-camera screen is ignored`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `AEB 3-shot bracketing captures minus zero plus and restores EV afterwards`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(aebShots = 3) })
        engine.clearCalls()

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        assertEquals(3, engine.captureCalls.size)
        assertEquals(listOf(-1f, 0f, 1f), engine.captureCalls.map { it.metadata.aebBracketEv })
        assertEquals(listOf(-1f, 0f, 1f), engine.captureCalls.map { it.metadata.ev })
        // EV index sequence: -1 EV, 0, +1 EV, then restored to the original 0.
        assertEquals(listOf(-3, 0, 3, 0), engine.exposureCalls)
        assertEquals(0, engine.exposureCalls.last())
        assertEquals(0f, state.ev, delta)
        assertFalse(state.isCapturing)
    }

    @Test
    fun `AEB restores a non-zero base EV afterwards`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.SetEv(1f)) // index 3
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(aebShots = 3) })
        engine.clearCalls()

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        assertEquals(listOf(0, 3, 6, 3), engine.exposureCalls)
        assertEquals(3, engine.exposureCalls.last())
    }

    @Test
    fun `AEB 5-shot bracketing captures five frames`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(aebShots = 5) })
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(listOf(-2f, -1f, 0f, 1f, 2f), engine.captureCalls.map { it.metadata.aebBracketEv })
        assertEquals(0, engine.exposureCalls.last())
    }

    @Test
    fun `AEB without hardware EV support bakes the bracket offset into the grade`() = runTest {
        engine.capabilities.value = engine.capabilities.value.copy(exposureIndexMin = 0, exposureIndexMax = 0)
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(aebShots = 3) })
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        assertTrue(engine.exposureCalls.isEmpty())
        val brightness = engine.captureCalls.map { it.grade.brightness }
        assertEquals(0.05f, brightness[1] - brightness[0], delta)
        assertEquals(0.05f, brightness[2] - brightness[1], delta)
    }

    @Test
    fun `AEB stops bracketing after a failed frame and still restores EV`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(aebShots = 3) })
        engine.captureResult = Result.failure(IllegalStateException("fail"))
        engine.clearCalls()
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(1, engine.captureCalls.size)
        assertEquals(0, engine.exposureCalls.last())
        assertFalse(state.isCapturing)
        assertNotNull(state.error)
    }

    @Test
    fun `intervalometer captures ten frames then reports completion`() = runTest {
        bindCamera()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.ToggleIntervalometer)
        assertTrue(state.proTools.intervalOn)

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()

        assertEquals(INTERVAL_DEFAULT_FRAMES, engine.captureCalls.size)
        assertEquals(INTERVAL_DEFAULT_FRAMES, state.intervalCapturedCount)
        assertEquals(0, state.intervalTargetCount)
        assertFalse(state.isIntervalRunning)
        assertTrue(effects.toasts().contains("Interval complete · 10 frames"))
    }

    @Test
    fun `pressing the shutter during the intervalometer stops it`() = runTest {
        bindCamera()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.ToggleIntervalometer)
        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(2_500L)
        assertTrue(state.isIntervalRunning)

        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertFalse(state.isIntervalRunning)
        assertTrue(engine.captureCalls.size < INTERVAL_DEFAULT_FRAMES)
        assertTrue(effects.toasts().contains("Intervalometer stopped"))
    }

    @Test
    fun `captures honor the configured capture format`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateSettings { it.copy(captureFormat = CaptureFormat.RAW_PLUS_JPEG) })
        settle()
        vm.onIntent(FameCamIntent.ShutterPressed)
        settle()
        assertEquals(CaptureFormat.RAW_PLUS_JPEG, engine.captureCalls.single().metadata.format)
    }

    // =========================================================================================
    // Volume keys
    // =========================================================================================

    @Test
    fun `volume key with SHUTTER action triggers capture for both keys`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = true))
        settle()
        assertEquals(1, engine.captureCalls.size)
        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = false))
        settle()
        assertEquals(2, engine.captureCalls.size)
    }

    @Test
    fun `volume key with ZOOM action steps zoom up and down without capturing`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateSettings { it.copy(volumeKeyAction = VolumeKeyAction.ZOOM) })
        settle()

        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = true))
        assertEquals(1.5f, state.zoomRatio, delta)
        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = true))
        assertEquals(1.7f, state.zoomRatio, delta)
        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = false))
        assertEquals(1.5f, state.zoomRatio, delta)
        assertTrue(engine.captureCalls.isEmpty())
        assertEquals(engine.zoomCalls.last(), 1.5f, delta)
    }

    @Test
    fun `volume key zoom is clamped at the lens range ends`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateSettings { it.copy(volumeKeyAction = VolumeKeyAction.ZOOM) })
        settle()
        vm.onIntent(FameCamIntent.SetZoomRatio(5f))
        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = true))
        assertEquals(5f, state.zoomRatio, 0f)
        vm.onIntent(FameCamIntent.SetZoomRatio(0.5f))
        vm.onIntent(FameCamIntent.OnVolumeKey(isUp = false))
        assertEquals(0.5f, state.zoomRatio, 0f)
    }

    @Test
    fun `volume keys are ignored on other screens and while a dialog is open`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SETTINGS))
        vm.onIntent(FameCamIntent.OnVolumeKey(true))
        settle()
        assertTrue(engine.captureCalls.isEmpty())

        vm.onIntent(FameCamIntent.DismissDialog)
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        vm.onIntent(FameCamIntent.OnVolumeKey(true))
        settle()
        assertTrue(engine.captureCalls.isEmpty())
    }

    // =========================================================================================
    // Lifecycle / sensor
    // =========================================================================================

    @Test
    fun `OnResume starts the level sensor only on the camera screen`() = runTest {
        settle()
        assertEquals(0, sensor.startCount)
        vm.onIntent(FameCamIntent.OnResume)
        assertEquals(1, sensor.startCount)
        assertEquals(0, sensor.stopCount)
    }

    @Test
    fun `OnPause stops the sensor`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OnResume)
        vm.onIntent(FameCamIntent.OnPause)
        assertEquals(1, sensor.startCount)
        assertEquals(1, sensor.stopCount)
    }

    @Test
    fun `repeated resume and pause do not double register the sensor`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OnResume)
        vm.onIntent(FameCamIntent.OnResume)
        assertEquals(1, sensor.startCount)
        vm.onIntent(FameCamIntent.OnPause)
        vm.onIntent(FameCamIntent.OnPause)
        assertEquals(1, sensor.stopCount)
    }

    @Test
    fun `sensor stops when leaving the camera screen and restarts on return`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OnResume)
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        assertEquals(1, sensor.stopCount)

        vm.onIntent(FameCamIntent.BackToCamera)
        assertEquals(2, sensor.startCount)
    }

    @Test
    fun `resuming while on the film roll or photo detail does not start the sensor`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        vm.onIntent(FameCamIntent.OnResume)
        assertEquals(0, sensor.startCount)

        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        assertEquals(0, sensor.startCount)

        vm.onIntent(FameCamIntent.BackToCamera)
        assertEquals(1, sensor.startCount)
    }

    @Test
    fun `OnPause cancels countdown and intervalometer timers`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.CycleTimer)
        vm.onIntent(FameCamIntent.ShutterPressed)
        advanceTimeBy(500L)
        vm.onIntent(FameCamIntent.OnPause)
        settle()
        assertEquals(0, state.countdownSeconds)
        assertTrue(engine.captureCalls.isEmpty())
    }

    @Test
    fun `sensor orientation flows into state`() = runTest {
        settle()
        sensor.orientation.value = DeviceOrientation(rollDegrees = 4.5f, pitchDegrees = -2f, isFlat = false)
        settle()
        assertEquals(4.5f, state.orientation.rollDegrees, 0f)
    }

    // =========================================================================================
    // Film roll navigation & filters
    // =========================================================================================

    @Test
    fun `OpenFilmRoll switches to light chrome and closes camera overlays`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.ToggleDrawer(CameraDrawer.FILMS))
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        assertEquals(FameCamScreen.FILM_ROLL, state.screen)
        assertFalse(state.isDarkChrome)
        assertEquals(CameraDrawer.NONE, state.activeDrawer)
        assertFalse(state.isProToolsOpen)

        vm.onIntent(FameCamIntent.BackToCamera)
        assertEquals(FameCamScreen.CAMERA, state.screen)
        assertTrue(state.isDarkChrome)
    }

    @Test
    fun `gallery filters select the expected photos`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenFilmRoll)

        assertEquals(GalleryFilter.ALL, state.galleryFilter)
        assertEquals(listOf("p4", "p3", "p2", "p1"), state.filteredPhotos.map { it.id })

        vm.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.FAVORITES))
        assertEquals(listOf("p3", "p1"), state.filteredPhotos.map { it.id })

        vm.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.DREAMY))
        assertEquals(listOf("p2"), state.filteredPhotos.map { it.id })

        vm.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.PORTRAIT))
        assertEquals(listOf("p3"), state.filteredPhotos.map { it.id })

        vm.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.MANUAL))
        assertEquals(listOf("p4"), state.filteredPhotos.map { it.id })

        vm.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.ALL))
        assertEquals(4, state.filteredPhotos.size)
    }

    @Test
    fun `filters yield empty lists when nothing matches`() = runTest {
        filmRoll.seed = listOf(photo("only", FilmCaptureMode.FILM))
        val second = newViewModel()
        settle()
        second.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.FAVORITES))
        assertTrue(second.uiState.value.filteredPhotos.isEmpty())
        second.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.DREAMY))
        assertTrue(second.uiState.value.filteredPhotos.isEmpty())
    }

    @Test
    fun `OpenPhotoDetail opens the detail screen with a clean draft`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p2"))

        assertEquals(FameCamScreen.PHOTO_DETAIL, state.screen)
        assertEquals("p2", state.activePhotoId)
        assertEquals("p2", state.activePhoto?.id)
        val photo = state.activePhoto!!
        assertEquals(photo.recipe, state.draftRecipe)
        assertEquals(photo.filmId, state.draftFilmId)
        assertEquals(photo.presetId, state.draftPresetId)
        assertFalse(state.isDraftDirty)
        assertFalse(state.isComparingOriginal)
        assertNotNull(state.draftGrade)
        assertFalse(state.isDarkChrome)
    }

    @Test
    fun `OpenPhotoDetail with an unknown id does nothing`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenFilmRoll)
        vm.onIntent(FameCamIntent.OpenPhotoDetail("ghost"))
        assertEquals(FameCamScreen.FILM_ROLL, state.screen)
        assertNull(state.activePhotoId)
    }

    @Test
    fun `BackToFilmRoll clears the detail draft`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = 80) })
        assertTrue(state.isDraftDirty)

        vm.onIntent(FameCamIntent.BackToFilmRoll)
        assertEquals(FameCamScreen.FILM_ROLL, state.screen)
        assertNull(state.activePhotoId)
        assertNull(state.draftRecipe)
        assertNull(state.draftGrade)
        assertFalse(state.isDraftDirty)
    }

    // =========================================================================================
    // Photo detail editing (non-destructive)
    // =========================================================================================

    @Test
    fun `SelectDraftFilmSimulation swaps the draft film without touching the stored photo`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SelectDraftFilmSimulation("cn"))

        assertEquals("cn", state.draftFilmId)
        assertEquals(BuiltInFilmSimulations.CLASSIC_NEG.recipe, state.draftRecipe)
        assertEquals(BuiltInFilmSimulations.CLASSIC_NEG, state.draftSimulation)
        assertTrue(state.isDraftDirty)
        // The stored photo and its repository copy are untouched until saved.
        assertEquals("cc", state.activePhoto?.filmId)
        assertEquals("cc", filmRoll.current("p1").filmId)
        assertTrue(filmRoll.updateCalls.isEmpty())
        // Live camera is unaffected too.
        assertEquals("cc", state.activeFilmId)
    }

    @Test
    fun `draft grade follows the draft recipe using the photo's mode and optics`() = runTest {
        filmRoll.seed = listOf(photo("d", FilmCaptureMode.DREAMY, optics = OpticalGlass.DREAMY_SOFT, ev = 1f))
        val second = newViewModel()
        settle()
        second.onIntent(FameCamIntent.OpenPhotoDetail("d"))
        second.onIntent(FameCamIntent.SelectDraftFilmSimulation("gh"))
        val s = second.uiState.value
        assertEquals(
            gradeCalc(
                BuiltInFilmSimulations.GOLDEN_HALATION.recipe,
                FilmGradeOptions(ev = 1f, mode = FilmCaptureMode.DREAMY, optics = OpticalGlass.DREAMY_SOFT)
            ),
            s.draftGrade
        )
    }

    @Test
    fun `selecting a custom preset for the draft records its preset id`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SelectDraftFilmSimulation("custom-amber-film"))
        assertEquals("cn", state.draftFilmId)
        assertEquals("custom-amber-film", state.draftPresetId)
        assertEquals("AF", state.draftSimulation?.code)
        assertTrue(state.isDraftDirty)
    }

    @Test
    fun `UpdateDraftRecipe marks dirty and clears dirty again when reverted`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        val original = state.activePhoto!!.recipe
        assertFalse(state.isDraftDirty)

        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = 90, filmId = "hijack") })
        assertEquals(90, state.draftRecipe?.grain)
        assertEquals(original.filmId, state.draftRecipe?.filmId) // film binding preserved
        assertTrue(state.isDraftDirty)
        assertEquals(0.9f * 0.42f, state.draftGrade!!.grainAlpha, delta)

        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = original.grain) })
        assertFalse(state.isDraftDirty)
    }

    @Test
    fun `UpdateDraftRecipe without an open photo is ignored`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = 90) })
        assertNull(state.draftRecipe)
        assertFalse(state.isDraftDirty)
    }

    @Test
    fun `ResetDraftRecipe restores the photo's saved recipe`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SelectDraftFilmSimulation("va"))
        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(vignette = 3) })
        assertTrue(state.isDraftDirty)

        vm.onIntent(FameCamIntent.ResetDraftRecipe)
        val photo = state.activePhoto!!
        assertEquals(photo.recipe, state.draftRecipe)
        assertEquals(photo.filmId, state.draftFilmId)
        assertEquals(photo.presetId, state.draftPresetId)
        assertFalse(state.isDraftDirty)
    }

    @Test
    fun `SaveDraftToPhoto persists the draft re-renders and clears dirty`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SelectDraftFilmSimulation("kd"))
        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = 55) })
        val expectedDraftGrade = state.draftGrade
        val expectedRecipe = state.draftRecipe!!

        filmRoll.updateDelayMs = 500L
        vm.onIntent(FameCamIntent.SaveDraftToPhoto)
        advanceTimeBy(100L)
        assertTrue(state.isSavingEdit)

        // A second save while one is running is ignored.
        vm.onIntent(FameCamIntent.SaveDraftToPhoto)
        settle()

        val call = filmRoll.updateCalls.single()
        assertEquals("p1", call.photoId)
        assertEquals(expectedRecipe, call.recipe)
        assertEquals("kd", call.filmId)
        assertNull(call.presetId)
        assertEquals("KD", call.code)
        assertEquals(expectedDraftGrade, call.grade)

        assertFalse(state.isSavingEdit)
        assertFalse(state.isDraftDirty)
        assertEquals("kd", state.activePhoto?.filmId)
        assertEquals(expectedRecipe, state.activePhoto?.recipe)
        assertEquals(expectedRecipe, state.draftRecipe)
        assertTrue(effects.toasts().contains("Edit saved"))
    }

    @Test
    fun `SaveDraftToPhoto failure keeps the draft dirty and toasts`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = 55) })
        filmRoll.failUpdate = true

        vm.onIntent(FameCamIntent.SaveDraftToPhoto)
        settle()

        assertTrue(state.isDraftDirty)
        assertFalse(state.isSavingEdit)
        assertEquals(24, state.activePhoto?.recipe?.grain)
        assertTrue(effects.toasts().contains("Couldn't save edit"))
    }

    @Test
    fun `SaveDraftToPhoto without an open photo does nothing`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SaveDraftToPhoto)
        settle()
        assertTrue(filmRoll.updateCalls.isEmpty())
    }

    @Test
    fun `SetCompareOriginal toggles the compare flag`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SetCompareOriginal(true))
        assertTrue(state.isComparingOriginal)
        vm.onIntent(FameCamIntent.SetCompareOriginal(false))
        assertFalse(state.isComparingOriginal)
    }

    @Test
    fun `TogglePhotoFavorite flips the favorite flag through the repository`() = runTest {
        settle()
        assertFalse(state.photos.first { it.id == "p2" }.favorite)
        vm.onIntent(FameCamIntent.TogglePhotoFavorite("p2"))
        settle()
        assertTrue(state.photos.first { it.id == "p2" }.favorite)
        assertTrue(filmRoll.current("p2").favorite)

        vm.onIntent(FameCamIntent.TogglePhotoFavorite("p2"))
        settle()
        assertFalse(state.photos.first { it.id == "p2" }.favorite)
    }

    @Test
    fun `TogglePhotoFavorite failure shows a toast`() = runTest {
        settle()
        val effects = collectEffects()
        filmRoll.failToggle = true
        vm.onIntent(FameCamIntent.TogglePhotoFavorite("p2"))
        settle()
        assertTrue(effects.toasts().contains("Couldn't update favorite"))
        assertFalse(state.photos.first { it.id == "p2" }.favorite)
    }

    @Test
    fun `favorite toggles show up in the Favorites filter`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.FAVORITES))
        assertEquals(2, state.filteredPhotos.size)
        vm.onIntent(FameCamIntent.TogglePhotoFavorite("p1"))
        settle()
        assertEquals(listOf("p3"), state.filteredPhotos.map { it.id })
    }

    @Test
    fun `ConfirmDeleteActivePhoto deletes the photo and returns to the film roll`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p3"))
        vm.onIntent(FameCamIntent.RequestDeleteActivePhoto)
        assertEquals(ActiveDialog.DELETE_PHOTO, state.activeDialog)

        vm.onIntent(FameCamIntent.ConfirmDeleteActivePhoto)
        settle()

        assertEquals(listOf("p3"), filmRoll.deleted)
        assertEquals(FameCamScreen.FILM_ROLL, state.screen)
        assertNull(state.activePhotoId)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
        assertEquals(listOf("p4", "p2", "p1"), state.photos.map { it.id })
        assertTrue(effects.toasts().contains("Photo deleted"))
    }

    @Test
    fun `delete failure keeps the photo open and toasts`() = runTest {
        settle()
        val effects = collectEffects()
        filmRoll.failDelete = true
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p3"))
        vm.onIntent(FameCamIntent.RequestDeleteActivePhoto)
        vm.onIntent(FameCamIntent.ConfirmDeleteActivePhoto)
        settle()
        assertEquals(FameCamScreen.PHOTO_DETAIL, state.screen)
        assertEquals("p3", state.activePhotoId)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
        assertEquals(4, state.photos.size)
        assertTrue(effects.toasts().contains("Couldn't delete photo"))
    }

    @Test
    fun `RequestDeleteActivePhoto and ConfirmDelete are no-ops without an open photo`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.RequestDeleteActivePhoto)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
        vm.onIntent(FameCamIntent.ConfirmDeleteActivePhoto)
        settle()
        assertTrue(filmRoll.deleted.isEmpty())
    }

    @Test
    fun `photo removed externally while open returns to the film roll`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p2"))
        filmRoll.removeExternally("p2")
        settle()
        assertEquals(FameCamScreen.FILM_ROLL, state.screen)
        assertNull(state.activePhotoId)
    }

    @Test
    fun `ShareActivePhoto emits a share effect and DuplicateActivePhoto adds a copy`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.ShareActivePhoto) // nothing open → nothing emitted
        settle()
        assertTrue(effects.filterIsInstance<FameCamEffect.SharePhoto>().isEmpty())

        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.ShareActivePhoto)
        vm.onIntent(FameCamIntent.DuplicateActivePhoto)
        settle()

        val share = effects.filterIsInstance<FameCamEffect.SharePhoto>().single()
        assertEquals("content://media/p1", share.uriString)
        assertEquals("Photo p1", share.title)
        assertEquals(5, state.photos.size)
        assertTrue(effects.toasts().contains("Photo duplicated"))
    }

    @Test
    fun `UpdateActiveCustomRecipeFromDraft writes the draft back to its custom recipe`() = runTest {
        filmRoll.seed = listOf(
            photo(
                "c", FilmCaptureMode.FILM,
                filmId = "cn", presetId = "custom-amber-film",
                recipe = BuiltInFilmSimulations.INITIAL_CUSTOM_PRESETS.single().recipe
            )
        )
        val second = newViewModel()
        settle()
        val effects = mutableListOf<FameCamEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { second.effects.toList(effects) }

        second.onIntent(FameCamIntent.OpenPhotoDetail("c"))
        second.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(bloom = 91) })
        second.onIntent(FameCamIntent.UpdateActiveCustomRecipeFromDraft)
        settle()

        assertEquals("custom-amber-film", recipes.updatedRecipes.single().first)
        assertEquals(91, recipes.updatedRecipes.single().second.bloom)
        assertEquals(91, second.uiState.value.customRecipes.single().recipe.bloom)
        assertTrue(effects.toasts().contains("Updated \"Amber Film\""))
    }

    // =========================================================================================
    // Custom recipe CRUD
    // =========================================================================================

    @Test
    fun `OpenDialog SAVE_RECIPE from the camera marks it as from viewfinder`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        assertEquals(ActiveDialog.SAVE_RECIPE, state.activeDialog)
        assertTrue(state.saveRecipeFromViewfinder)
    }

    @Test
    fun `ConfirmSaveNewRecipe blank name shows a name error and saves nothing`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("   ", "AB", "coral", false))
        assertEquals("Recipe name can't be empty", state.saveRecipeErrorName)
        assertNull(state.saveRecipeErrorCode)
        assertEquals(ActiveDialog.SAVE_RECIPE, state.activeDialog)
        assertEquals(1, recipes.customRecipes.value.size)
    }

    @Test
    fun `ConfirmSaveNewRecipe too long name shows a length error`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("n".repeat(25), "AB", "coral", false))
        assertEquals("Recipe name must be 24 characters or fewer", state.saveRecipeErrorName)
        assertEquals(1, recipes.customRecipes.value.size)
    }

    @Test
    fun `ConfirmSaveNewRecipe rejects duplicates of built-in and custom names case-insensitively`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("classic CHROME", "AB", "coral", false))
        assertEquals("Recipe name is already in use", state.saveRecipeErrorName)
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("AMBER film", "AB", "coral", false))
        assertEquals("Recipe name is already in use", state.saveRecipeErrorName)
        assertEquals(1, recipes.customRecipes.value.size)
    }

    @Test
    fun `ConfirmSaveNewRecipe invalid code shows a code error`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        listOf("A", "ABC", "A1", "", "#!").forEach { code ->
            vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("Sunset", code, "coral", false))
            assertEquals("code='$code'", "Film code must be 2 uppercase letters", state.saveRecipeErrorCode)
            assertNull(state.saveRecipeErrorName)
        }
        assertEquals(1, recipes.customRecipes.value.size)
    }

    @Test
    fun `ConfirmSaveNewRecipe reports name and code errors together`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("", "1", "coral", false))
        assertNotNull(state.saveRecipeErrorName)
        assertNotNull(state.saveRecipeErrorCode)
    }

    @Test
    fun `lowercase film code is uppercased before validation`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("Lowercase Code", "lc", "coral", false))
        assertNull(state.saveRecipeErrorCode)
        assertEquals("LC", recipes.customRecipes.value.last().code)
    }

    @Test
    fun `ConfirmSaveNewRecipe from the viewfinder saves and applies the new recipe`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("gh"))
        vm.onIntent(FameCamIntent.UpdateCameraRecipe { it.copy(bloom = 70) })
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("  Sunset Fade ", "sf", "violet", false))
        settle()

        val saved = recipes.customRecipes.value.last()
        assertEquals(2, recipes.customRecipes.value.size)
        assertEquals("Sunset Fade", saved.label)
        assertEquals("SF", saved.code)
        assertTrue(saved.isCustom)
        assertEquals("gh", saved.baseFilmId)
        assertEquals(70, saved.recipe.bloom)
        assertEquals(0xFF7F5AF0, saved.swatchStartHex)
        assertEquals(0xFFE84393, saved.swatchEndHex)

        assertEquals(ActiveDialog.NONE, state.activeDialog)
        assertNull(state.saveRecipeErrorName)
        assertEquals(saved.id, state.activePresetId)
        assertEquals("gh", state.activeFilmId)
        assertEquals("Sunset Fade", state.activeSimulation.label)
        assertTrue(effects.toasts().contains("Saved recipe \"Sunset Fade\""))
    }

    @Test
    fun `validation errors clear when the dialog is reopened or dismissed`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("", "A", "coral", false))
        assertNotNull(state.saveRecipeErrorName)
        vm.onIntent(FameCamIntent.DismissDialog)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
        assertNull(state.saveRecipeErrorName)
        assertNull(state.saveRecipeErrorCode)
    }

    @Test
    fun `ConfirmSaveNewRecipe from photo detail saves the draft and optionally applies to viewfinder`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SelectDraftFilmSimulation("ng"))
        vm.onIntent(FameCamIntent.UpdateDraftRecipe { it.copy(grain = 61) })
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        assertFalse(state.saveRecipeFromViewfinder)

        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("From Photo", "FP", "mint", applyToViewfinder = false))
        settle()
        val saved = recipes.customRecipes.value.last()
        assertEquals("ng", saved.baseFilmId)
        assertEquals(61, saved.recipe.grain)
        assertEquals(saved.id, state.draftPresetId)
        assertEquals("cc", state.activeFilmId) // camera not touched
        assertNull(state.activePresetId)

        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE))
        vm.onIntent(FameCamIntent.ConfirmSaveNewRecipe("From Photo 2", "FX", "mint", applyToViewfinder = true))
        settle()
        val saved2 = recipes.customRecipes.value.last()
        assertEquals(saved2.id, state.activePresetId)
        assertEquals("ng", state.activeFilmId)
    }

    @Test
    fun `SaveCameraRecipeQuick generates a unique My Recipe name and applies it`() = runTest {
        settle()
        val effects = collectEffects()
        recipes.customRecipes.value = recipes.customRecipes.value + customSim("pre-existing", "my recipe 1", "XX")
        settle()

        vm.onIntent(FameCamIntent.SelectFilmSimulation("kd"))
        vm.onIntent(FameCamIntent.SaveCameraRecipeQuick)
        settle()

        val saved = recipes.customRecipes.value.last()
        assertEquals("My Recipe 2", saved.label)
        assertEquals("MR", saved.code)
        assertEquals("kd", saved.baseFilmId)
        assertEquals(saved.id, state.activePresetId)
        assertTrue(effects.toasts().contains("Saved \"My Recipe 2\""))
    }

    @Test
    fun `DuplicateCustomRecipe copies the recipe and toasts the new label`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.DuplicateCustomRecipe("custom-amber-film"))
        settle()
        assertEquals(2, state.customRecipes.size)
        assertEquals("Amber Film Copy", state.customRecipes.last().label)
        assertTrue(effects.toasts().contains("Duplicated as Amber Film Copy"))
    }

    @Test
    fun `DuplicateCustomRecipe with an unknown id does nothing`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.DuplicateCustomRecipe("ghost"))
        settle()
        assertEquals(1, state.customRecipes.size)
        assertTrue(effects.toasts().isEmpty())
    }

    @Test
    fun `deleting a custom recipe needs two taps and falls back to its base film`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.SelectFilmSimulation("custom-amber-film"))
        assertEquals("custom-amber-film", state.activePresetId)

        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("custom-amber-film"))
        assertEquals("custom-amber-film", state.pendingDeletePresetId)
        assertEquals(1, recipes.customRecipes.value.size) // armed, not yet deleted

        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("custom-amber-film"))
        settle()
        assertTrue(recipes.customRecipes.value.isEmpty())
        assertNull(state.pendingDeletePresetId)
        assertNull(state.activePresetId)
        assertNull(state.activeRecipe.presetId)
        assertEquals("cn", state.activeFilmId) // fell back to base film
        assertEquals("Classic Neg", state.activeSimulation.label)
        assertEquals(9 - 1, state.allFilmSimulations.size)
        assertTrue(effects.toasts().contains("Deleted \"Amber Film\""))
    }

    @Test
    fun `deleting the preset that the photo draft uses clears the draft preset id`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.SelectDraftFilmSimulation("custom-amber-film"))
        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("custom-amber-film"))
        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("custom-amber-film"))
        settle()
        assertNull(state.draftPresetId)
        assertNull(state.draftRecipe?.presetId)
        assertEquals("cn", state.draftFilmId)
    }

    @Test
    fun `delete request for an unknown recipe is ignored`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("ghost"))
        assertNull(state.pendingDeletePresetId)
    }

    @Test
    fun `dismissing the dialog disarms a pending recipe delete`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.RECIPE_BOOK))
        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("custom-amber-film"))
        assertNotNull(state.pendingDeletePresetId)
        vm.onIntent(FameCamIntent.DismissDialog)
        assertNull(state.pendingDeletePresetId)
        // Next tap re-arms instead of deleting.
        vm.onIntent(FameCamIntent.RequestDeleteCustomRecipe("custom-amber-film"))
        assertEquals(1, recipes.customRecipes.value.size)
    }

    @Test
    fun `UseRecipeFromBook applies a recipe to the camera and closes the dialog`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.RECIPE_BOOK))
        vm.onIntent(FameCamIntent.UseRecipeFromBook("custom-amber-film"))
        assertEquals("custom-amber-film", state.activePresetId)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
    }

    @Test
    fun `UseRecipeFromBook on photo detail applies to the draft instead of the camera`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenPhotoDetail("p1"))
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.RECIPE_BOOK))
        vm.onIntent(FameCamIntent.UseRecipeFromBook("em"))
        assertEquals("em", state.draftFilmId)
        assertEquals("cc", state.activeFilmId)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
    }

    // =========================================================================================
    // Pro tools & setups
    // =========================================================================================

    @Test
    fun `UpdateProTools applies the transform and forwards camera2 controls`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(guide = CompositionGuide.PHI, zebra = true, metering = MeteringMode.SPOT) })
        assertEquals(CompositionGuide.PHI, state.proTools.guide)
        assertTrue(state.proTools.zebra)
        assertEquals(MeteringMode.SPOT, state.proTools.metering)
        assertEquals(1, engine.camera2Calls.size)
    }

    @Test
    fun `UpdateProTools with an identity transform does not touch the engine`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it })
        assertTrue(engine.camera2Calls.isEmpty())
    }

    @Test
    fun `UpdateProTools syncs the WB dial index and camera2 values`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(wbKelvin = 7400, wbPreset = WbPreset.SHADE, afMode = AfMode.MF, manualFocus = 80) })
        assertEquals(6, state.wbIdx) // nearest to 7500K
        val call = engine.camera2Calls.last()
        assertEquals(7400, call.wbKelvin)
        assertEquals(AfMode.MF, call.afMode)
        assertEquals(0.8f, call.manualFocusFraction, delta)
    }

    @Test
    fun `histogram analysis is only enabled when something needs it and triggers a rebind`() = runTest {
        bindCamera()
        vm.onIntent(FameCamIntent.ToggleProTools)
        settle()
        assertTrue(state.isHistogramVisible)
        assertTrue(engine.bindCalls.last().enableHistogramAnalysis)
        vm.onIntent(FameCamIntent.CloseDrawers)
        settle()
        assertFalse(engine.bindCalls.last().enableHistogramAnalysis)
    }

    @Test
    fun `histogram updates are ignored while the histogram is hidden`() = runTest {
        settle()
        val data = HistogramData(FloatArray(24) { 1f }, FloatArray(24), FloatArray(24), FloatArray(24))
        engine.histogram.value = data
        settle()
        assertEquals(HistogramData.EMPTY, state.histogram)

        vm.onIntent(FameCamIntent.ToggleProTools)
        engine.histogram.value = HistogramData(FloatArray(24) { 0.5f }, FloatArray(24), FloatArray(24), FloatArray(24))
        settle()
        assertEquals(0.5f, state.histogram.luma[0], 0f)
    }

    @Test
    fun `ToggleIntervalometer flips intervalOn and SelectProToolTab changes the tab`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.ToggleIntervalometer)
        assertTrue(state.proTools.intervalOn)
        vm.onIntent(FameCamIntent.ToggleIntervalometer)
        assertFalse(state.proTools.intervalOn)
        vm.onIntent(FameCamIntent.SelectProToolTab(ProToolTab.SETUPS))
        assertEquals(ProToolTab.SETUPS, state.proToolTab)
    }

    @Test
    fun `UpdateSplitPoint clamps to the viewfinder`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.UpdateSplitPoint(isFocus = true, x = 2f, y = -1f))
        assertEquals(1f, state.proTools.splitFocus.x, 0f)
        assertEquals(0f, state.proTools.splitFocus.y, 0f)
        vm.onIntent(FameCamIntent.UpdateSplitPoint(isFocus = false, x = 0.25f, y = 0.75f))
        assertEquals(0.25f, state.proTools.splitMeter.x, 0f)
        assertEquals(0.75f, state.proTools.splitMeter.y, 0f)
    }

    @Test
    fun `ApplyProSetup loads the setup config and forwards it to the engine`() = runTest {
        bindCamera()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.ApplyProSetup("setup-studio"))
        settle()

        assertEquals(BuiltInProSetups.STUDIO_FLAT.config, state.proTools)
        assertEquals("setup-studio", state.activeProSetupId)
        assertEquals(0, state.wbIdx) // 3200K
        val call = engine.camera2Calls.last()
        assertFalse(call.isoAuto)
        assertFalse(call.shutterAuto)
        assertEquals(AfMode.MF, call.afMode)
        assertEquals(3200, call.wbKelvin)
        assertEquals(0.62f, call.manualFocusFraction, delta)
        assertTrue(effects.toasts().contains("Applied \"Studio Flat\""))
    }

    @Test
    fun `ApplyProSetup with an unknown id is ignored`() = runTest {
        settle()
        val before = state.proTools
        vm.onIntent(FameCamIntent.ApplyProSetup("ghost"))
        assertEquals(before, state.proTools)
        assertNull(state.activeProSetupId)
    }

    @Test
    fun `tweaking an applied setup clears the active setup id until it matches again`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.ApplyProSetup("setup-editorial"))
        assertEquals("setup-editorial", state.activeProSetupId)
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(zebra = true) })
        assertNull(state.activeProSetupId)
    }

    @Test
    fun `SaveNewProSetup rejects blank long and duplicate names`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_PRO_SETUP))

        vm.onIntent(FameCamIntent.SaveNewProSetup("  "))
        assertEquals("Setup name can't be empty", state.saveProSetupError)

        vm.onIntent(FameCamIntent.SaveNewProSetup("s".repeat(25)))
        assertEquals("Setup name must be 24 characters or fewer", state.saveProSetupError)

        vm.onIntent(FameCamIntent.SaveNewProSetup("editorial GRID"))
        assertEquals("Setup name is already in use", state.saveProSetupError)

        assertEquals(2, recipes.proSetups.value.size)
        assertEquals(ActiveDialog.SAVE_PRO_SETUP, state.activeDialog)
    }

    @Test
    fun `SaveNewProSetup stores the current pro tools and activates the setup`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.UpdateProTools { it.copy(guide = CompositionGuide.SPIRAL, metering = MeteringMode.CENTER, zebra = true) })
        vm.onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_PRO_SETUP))
        vm.onIntent(FameCamIntent.SaveNewProSetup("  Street Kit "))
        settle()

        val saved = recipes.proSetups.value.last()
        assertEquals(3, recipes.proSetups.value.size)
        assertEquals("Street Kit", saved.label)
        assertFalse(saved.builtIn)
        assertEquals(state.proTools, saved.config)
        assertEquals("Spiral guide · Center metering", saved.description)
        assertEquals(saved.id, state.activeProSetupId)
        assertEquals(ActiveDialog.NONE, state.activeDialog)
        assertNull(state.saveProSetupError)
        assertTrue(effects.toasts().contains("Saved setup \"Street Kit\""))
    }

    @Test
    fun `built-in setups cannot be deleted`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.RequestDeleteProSetup("setup-editorial"))
        vm.onIntent(FameCamIntent.RequestDeleteProSetup("setup-editorial"))
        settle()
        assertNull(state.pendingDeleteProSetupId)
        assertEquals(2, recipes.proSetups.value.size)
        assertEquals(
            listOf("Built-in setups can't be deleted", "Built-in setups can't be deleted"),
            effects.toasts()
        )
    }

    @Test
    fun `custom setups need two taps to delete and clear the active setup`() = runTest {
        settle()
        val effects = collectEffects()
        val custom = ProSetup("setup-custom", "Mine", false, "desc", BuiltInProSetups.EDITORIAL_GRID.config.copy(zebra = true))
        recipes.proSetups.value = recipes.proSetups.value + custom
        settle()
        vm.onIntent(FameCamIntent.ApplyProSetup("setup-custom"))
        assertEquals("setup-custom", state.activeProSetupId)

        vm.onIntent(FameCamIntent.RequestDeleteProSetup("setup-custom"))
        assertEquals("setup-custom", state.pendingDeleteProSetupId)
        assertEquals(3, recipes.proSetups.value.size)

        vm.onIntent(FameCamIntent.RequestDeleteProSetup("setup-custom"))
        settle()
        assertEquals(2, recipes.proSetups.value.size)
        assertNull(state.pendingDeleteProSetupId)
        assertNull(state.activeProSetupId)
        assertTrue(effects.toasts().contains("Deleted \"Mine\""))
    }

    @Test
    fun `deleting a different custom setup keeps the active setup`() = runTest {
        settle()
        val a = ProSetup("a", "A", false, "", BuiltInProSetups.EDITORIAL_GRID.config.copy(zebra = true))
        val b = ProSetup("b", "B", false, "", BuiltInProSetups.EDITORIAL_GRID.config.copy(shadowClip = true))
        recipes.proSetups.value = recipes.proSetups.value + a + b
        settle()
        vm.onIntent(FameCamIntent.ApplyProSetup("a"))
        vm.onIntent(FameCamIntent.RequestDeleteProSetup("b"))
        vm.onIntent(FameCamIntent.RequestDeleteProSetup("b"))
        settle()
        assertEquals("a", state.activeProSetupId)
    }

    @Test
    fun `applying a setup disarms a pending setup delete`() = runTest {
        settle()
        val custom = ProSetup("setup-custom", "Mine", false, "", BuiltInProSetups.EDITORIAL_GRID.config.copy(zebra = true))
        recipes.proSetups.value = recipes.proSetups.value + custom
        settle()
        vm.onIntent(FameCamIntent.RequestDeleteProSetup("setup-custom"))
        vm.onIntent(FameCamIntent.ApplyProSetup("setup-editorial"))
        assertNull(state.pendingDeleteProSetupId)
    }

    // =========================================================================================
    // Settings, haptics & misc
    // =========================================================================================

    @Test
    fun `UpdateSettings flows through the repository back into state`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.UpdateSettings { it.copy(histogram = true, haptics = false) })
        settle()
        assertTrue(state.settings.histogram)
        assertFalse(state.settings.haptics)
        assertTrue(state.isHistogramVisible)
    }

    @Test
    fun `haptic effects are suppressed when haptics are disabled`() = runTest {
        settle()
        val effects = collectEffects()
        vm.onIntent(FameCamIntent.UpdateSettings { it.copy(haptics = false) })
        settle()
        vm.onIntent(FameCamIntent.CycleTimer)
        vm.onIntent(FameCamIntent.SelectCaptureMode(FilmCaptureMode.DREAMY))
        vm.onIntent(FameCamIntent.SelectFilmSimulation("va"))
        settle()
        assertTrue(effects.filterIsInstance<FameCamEffect.HapticTick>().isEmpty())

        vm.onIntent(FameCamIntent.UpdateSettings { it.copy(haptics = true) })
        settle()
        vm.onIntent(FameCamIntent.CycleTimer)
        settle()
        assertEquals(1, effects.filterIsInstance<FameCamEffect.HapticTick>().size)
    }

    @Test
    fun `telemetry summary reflects film lens ISO and white balance`() = runTest {
        settle()
        assertEquals("CC · 35mm · ISO Auto · 5400K", state.telemetrySummary)
        vm.onIntent(FameCamIntent.SelectFilmSimulation("va"))
        vm.onIntent(FameCamIntent.SelectLensStop(LENS_STOPS.first { it.mm == 50 }))
        vm.onIntent(FameCamIntent.SelectManualTab(ManualParamTab.ISO))
        vm.onIntent(FameCamIntent.UpdateManualParamValue(3))
        assertEquals("VA · 50mm · ISO 400 · 5400K", state.telemetrySummary)
    }

    // =========================================================================================
    // ViewModel teardown
    // =========================================================================================

    @Test
    fun `clearing the view model stops the sensor and releases the engine`() = runTest {
        settle()
        vm.onIntent(FameCamIntent.OnResume)
        val onCleared = FameCamViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }
        onCleared.invoke(vm)
        assertEquals(1, sensor.stopCount)
        assertEquals(1, engine.releaseCount)
    }

    // =========================================================================================
    // Fakes & helpers
    // =========================================================================================

    private object FakeLifecycleOwner : LifecycleOwner {
        override val lifecycle: Lifecycle = object : Lifecycle() {
            override val currentState: State = State.RESUMED
            override fun addObserver(observer: LifecycleObserver) = Unit
            override fun removeObserver(observer: LifecycleObserver) = Unit
        }
    }

    private data class BindCall(
        val lensFacing: LensFacing,
        val aspectRatio: FilmAspectRatio,
        val flashMode: FlashMode,
        val enableHistogramAnalysis: Boolean
    )

    private data class CaptureCall(
        val flashMode: FlashMode,
        val recipe: FilmRecipe,
        val grade: ComputedFilmGrade,
        val optics: OpticalGlass,
        val aspectRatio: FilmAspectRatio,
        val mode: FilmCaptureMode,
        val aperture: String,
        val isFrontCamera: Boolean,
        val metadata: FilmCaptureMetadata
    )

    private data class Camera2Call(
        val isoAuto: Boolean,
        val isoValue: Int,
        val shutterAuto: Boolean,
        val shutterStep: Int,
        val wbKelvin: Int?,
        val afMode: AfMode,
        val manualFocusFraction: Float
    )

    private class FakeFilmCameraEngine : FilmCameraEngine {
        override val surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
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
                exposureStepEv = 1f / 3f,
                isZeroShutterLagSupported = true
            )
        )
        override val zoomRatio = MutableStateFlow(1f)
        override val exposureIndex = MutableStateFlow(0)
        override val histogram = MutableStateFlow(HistogramData.EMPTY)

        var bindResult: Result<Unit> = Result.success(Unit)

        /** When null a successful photo is synthesized from the capture metadata. */
        var captureResult: Result<FilmPhoto>? = null
        var captureDelayMs = 0L
        var releaseCount = 0

        val bindCalls = mutableListOf<BindCall>()
        val captureCalls = mutableListOf<CaptureCall>()
        val zoomCalls = mutableListOf<Float>()
        val exposureCalls = mutableListOf<Int>()
        val flashCalls = mutableListOf<FlashMode>()
        val camera2Calls = mutableListOf<Camera2Call>()
        val focusCalls = mutableListOf<Triple<Float, Float, Boolean>>()

        fun clearCalls() {
            bindCalls.clear()
            captureCalls.clear()
            zoomCalls.clear()
            exposureCalls.clear()
            flashCalls.clear()
            camera2Calls.clear()
            focusCalls.clear()
        }

        override suspend fun bind(
            lifecycleOwner: LifecycleOwner,
            lensFacing: LensFacing,
            aspectRatio: FilmAspectRatio,
            flashMode: FlashMode,
            enableHistogramAnalysis: Boolean
        ): Result<Unit> {
            bindCalls += BindCall(lensFacing, aspectRatio, flashMode, enableHistogramAnalysis)
            return bindResult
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
            captureCalls += CaptureCall(
                flashMode, recipe, grade, optics, aspectRatio, mode, aperture, isFrontCamera, captureMetadata
            )
            if (captureDelayMs > 0) delay(captureDelayMs)
            return captureResult ?: Result.success(
                photo("cap-${captureCalls.size}", mode, filmId = captureMetadata.filmId, recipe = recipe)
            )
        }

        override fun setZoomRatio(ratio: Float) {
            zoomCalls += ratio
            zoomRatio.value = ratio
        }

        override fun setFlashMode(flashMode: FlashMode) {
            flashCalls += flashMode
        }

        override fun setExposureCompensationIndex(index: Int) {
            exposureCalls += index
            exposureIndex.value = index
        }

        override suspend fun focusAndMeter(surfaceX: Float, surfaceY: Float, lockAeAf: Boolean): Boolean {
            focusCalls += Triple(surfaceX, surfaceY, lockAeAf)
            return true
        }

        override fun applyCamera2Controls(
            isoAuto: Boolean,
            isoValue: Int,
            shutterAuto: Boolean,
            shutterStep: Int,
            wbKelvin: Int?,
            afMode: AfMode,
            manualFocusFraction: Float
        ) {
            camera2Calls += Camera2Call(isoAuto, isoValue, shutterAuto, shutterStep, wbKelvin, afMode, manualFocusFraction)
        }

        override fun release() {
            releaseCount++
        }
    }

    private class FakeFilmRollRepository(var seed: List<FilmPhoto>) : FilmRollRepository {
        private val _photos = MutableStateFlow<List<FilmPhoto>>(emptyList())
        override val photos: StateFlow<List<FilmPhoto>> = _photos

        var loadCount = 0
        var failLoad = false
        var failUpdate = false
        var failToggle = false
        var failDelete = false
        var updateDelayMs = 0L

        data class UpdateCall(
            val photoId: String,
            val recipe: FilmRecipe,
            val filmId: String,
            val presetId: String?,
            val code: String,
            val grade: ComputedFilmGrade,
            val optics: OpticalGlass
        )

        val updateCalls = mutableListOf<UpdateCall>()
        val deleted = mutableListOf<String>()

        fun current(id: String): FilmPhoto = _photos.value.first { it.id == id }

        fun removeExternally(id: String) {
            _photos.value = _photos.value.filterNot { it.id == id }
        }

        override suspend fun loadPhotos() {
            loadCount++
            if (failLoad) throw IllegalStateException("load failed")
            _photos.value = seed
        }

        override suspend fun saveCapturedBitmap(
            originalBitmap: Bitmap,
            gradedBitmap: Bitmap,
            photoDraft: FilmPhoto
        ): Result<FilmPhoto> = Result.failure(UnsupportedOperationException("not used"))

        override suspend fun updatePhotoRecipe(
            photoId: String,
            newRecipe: FilmRecipe,
            newFilmId: String,
            newPresetId: String?,
            newCode: String,
            grade: ComputedFilmGrade,
            optics: OpticalGlass
        ): Result<FilmPhoto> {
            updateCalls += UpdateCall(photoId, newRecipe, newFilmId, newPresetId, newCode, grade, optics)
            if (updateDelayMs > 0) delay(updateDelayMs)
            if (failUpdate) return Result.failure(IllegalStateException("update failed"))
            val updated = current(photoId).copy(
                recipe = newRecipe, filmId = newFilmId, presetId = newPresetId, code = newCode, optics = optics
            )
            _photos.value = _photos.value.map { if (it.id == photoId) updated else it }
            return Result.success(updated)
        }

        override suspend fun toggleFavorite(photoId: String): Result<FilmPhoto> {
            if (failToggle) return Result.failure(IllegalStateException("toggle failed"))
            val updated = current(photoId).let { it.copy(favorite = !it.favorite) }
            _photos.value = _photos.value.map { if (it.id == photoId) updated else it }
            return Result.success(updated)
        }

        override suspend fun deletePhoto(photoId: String): Result<Unit> {
            if (failDelete) return Result.failure(IllegalStateException("delete failed"))
            deleted += photoId
            _photos.value = _photos.value.filterNot { it.id == photoId }
            return Result.success(Unit)
        }

        override suspend fun duplicatePhoto(photoId: String): Result<FilmPhoto> {
            val copy = current(photoId).let { it.copy(id = "${it.id}-copy") }
            _photos.value = listOf(copy) + _photos.value
            return Result.success(copy)
        }
    }

    private class FakeRecipeRepository(
        initialCustom: List<FilmSimulation>,
        initialSetups: List<ProSetup>
    ) : RecipeRepository {
        override val customRecipes = MutableStateFlow(initialCustom)
        override val proSetups = MutableStateFlow(initialSetups)
        val updatedRecipes = mutableListOf<Pair<String, FilmRecipe>>()
        private var duplicateSeq = 0

        override fun saveCustomRecipe(sim: FilmSimulation) {
            val list = customRecipes.value
            customRecipes.value = if (list.any { it.id == sim.id }) {
                list.map { if (it.id == sim.id) sim else it }
            } else {
                list + sim
            }
        }

        override fun updateCustomRecipe(id: String, recipe: FilmRecipe) {
            updatedRecipes += id to recipe
            customRecipes.value = customRecipes.value.map { if (it.id == id) it.copy(recipe = recipe) else it }
        }

        override fun duplicateCustomRecipe(id: String): FilmSimulation? {
            val source = customRecipes.value.firstOrNull { it.id == id } ?: return null
            val copy = source.copy(id = "${source.id}-dup${++duplicateSeq}", label = "${source.label} Copy")
            customRecipes.value = customRecipes.value + copy
            return copy
        }

        override fun deleteCustomRecipe(id: String) {
            customRecipes.value = customRecipes.value.filterNot { it.id == id }
        }

        override fun saveProSetup(setup: ProSetup) {
            val list = proSetups.value
            proSetups.value = if (list.any { it.id == setup.id }) {
                list.map { if (it.id == setup.id) setup else it }
            } else {
                list + setup
            }
        }

        override fun deleteProSetup(id: String) {
            proSetups.value = proSetups.value.filterNot { it.id == id && !it.builtIn }
        }
    }

    private class FakeSettingsRepository(initial: CameraSettings) : SettingsRepository {
        override val settings = MutableStateFlow(initial)
        override fun updateSettings(transform: (CameraSettings) -> CameraSettings) {
            settings.value = transform(settings.value)
        }
    }

    private class FakeSensorLevelProvider : SensorLevelProvider {
        override val orientation = MutableStateFlow(DeviceOrientation())
        var startCount = 0
        var stopCount = 0
        override fun start() {
            startCount++
        }

        override fun stop() {
            stopCount++
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Fixtures
// ---------------------------------------------------------------------------------------------

private fun photo(
    id: String,
    mode: FilmCaptureMode,
    favorite: Boolean = false,
    ts: Long = 0L,
    filmId: String = "cc",
    presetId: String? = null,
    recipe: FilmRecipe = BuiltInFilmSimulations.CLASSIC_CHROME.recipe,
    optics: OpticalGlass = OpticalGlass.CLEAN,
    ev: Float = 0f
) = FilmPhoto(
    id = id,
    title = "Photo $id",
    renderedUri = "content://media/$id",
    originalPath = "/data/originals/$id.jpg",
    width = 4000,
    height = 3000,
    mode = mode,
    filmId = filmId,
    presetId = presetId,
    code = BuiltInFilmSimulations.byId(filmId).code,
    recipe = recipe,
    optics = optics,
    lensLabel = "35mm",
    aperture = "f/2.0",
    shutter = "1/125s",
    iso = "100",
    wbKelvin = 5400,
    ev = ev,
    afMode = AfMode.AF_S,
    focusPeaking = 0,
    metering = MeteringMode.MATRIX,
    guide = CompositionGuide.THIRDS,
    aspect = FilmAspectRatio.RATIO_4_3,
    format = CaptureFormat.JPEG_HEIF,
    favorite = favorite,
    timestampMillis = ts
)

private fun customSim(id: String, label: String, code: String) = FilmSimulation(
    id = id, label = label, code = code, isCustom = true, isMono = false,
    swatchStartHex = 0xFF000000, swatchEndHex = 0xFFFFFFFF,
    baseFilmId = "cc",
    grade = BuiltInFilmSimulations.CLASSIC_CHROME.grade,
    recipe = BuiltInFilmSimulations.CLASSIC_CHROME.recipe.copy(presetId = id)
)
