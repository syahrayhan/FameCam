package com.example.famecam.core.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.famecam.data.camera.CameraXEngine
import com.example.famecam.data.camera.FilmCameraXEngine
import com.example.famecam.data.imaging.FilmImageProcessor
import com.example.famecam.data.media.FilmRollRepositoryImpl
import com.example.famecam.data.media.MediaStoreRepositoryImpl
import com.example.famecam.data.sensor.OrientationSensorManager
import com.example.famecam.data.storage.JsonPreferencesStore
import com.example.famecam.domain.repository.CameraEngine
import com.example.famecam.domain.repository.FilmCameraEngine
import com.example.famecam.domain.repository.FilmRollRepository
import com.example.famecam.domain.repository.MediaGalleryRepository
import com.example.famecam.domain.repository.RecipeRepository
import com.example.famecam.domain.repository.SensorLevelProvider
import com.example.famecam.domain.repository.SettingsRepository
import com.example.famecam.domain.usecase.ComputeFilmGradeUseCase
import com.example.famecam.domain.usecase.ComputeZoomPresetsUseCase
import com.example.famecam.domain.usecase.CycleFlashModeUseCase
import com.example.famecam.domain.usecase.ValidateProSetupUseCase
import com.example.famecam.domain.usecase.ValidateRecipeUseCase
import com.example.famecam.presentation.FameCamViewModel
import com.example.famecam.presentation.camera.CameraViewModel

/**
 * Lightweight, zero-overhead dependency injection container for FameCam.
 * Keeps dependencies explicit, easily testable, and free of annotation-processor build overhead.
 */
class AppContainer(private val appContext: Context) {

    // Use cases

    val computeZoomPresetsUseCase: ComputeZoomPresetsUseCase by lazy {
        ComputeZoomPresetsUseCase()
    }

    val cycleFlashModeUseCase: CycleFlashModeUseCase by lazy {
        CycleFlashModeUseCase()
    }

    val computeFilmGradeUseCase: ComputeFilmGradeUseCase by lazy {
        ComputeFilmGradeUseCase()
    }

    val validateRecipeUseCase: ValidateRecipeUseCase by lazy {
        ValidateRecipeUseCase()
    }

    val validateProSetupUseCase: ValidateProSetupUseCase by lazy {
        ValidateProSetupUseCase()
    }

    // Data

    val filmImageProcessor: FilmImageProcessor by lazy {
        FilmImageProcessor()
    }

    /** Backs both [recipeRepository] and [settingsRepository]. */
    val jsonPreferencesStore: JsonPreferencesStore by lazy {
        JsonPreferencesStore(appContext)
    }

    val recipeRepository: RecipeRepository get() = jsonPreferencesStore

    val settingsRepository: SettingsRepository get() = jsonPreferencesStore

    val filmRollRepository: FilmRollRepository by lazy {
        FilmRollRepositoryImpl(appContext, filmImageProcessor)
    }

    val sensorLevelProvider: SensorLevelProvider by lazy {
        OrientationSensorManager(appContext)
    }

    val mediaGalleryRepository: MediaGalleryRepository by lazy {
        MediaStoreRepositoryImpl(appContext)
    }

    // Camera engines (one per ViewModel; released in onCleared)

    fun createFilmCameraEngine(): FilmCameraEngine = FilmCameraXEngine(
        context = appContext,
        imageProcessor = filmImageProcessor,
        filmRollRepository = filmRollRepository,
        computeZoomPresets = computeZoomPresetsUseCase
    )

    /** Legacy engine for [CameraViewModel]; removed once Wave 3 replaces the UI. */
    fun createCameraEngine(): CameraEngine = CameraXEngine(
        context = appContext,
        mediaRepository = mediaGalleryRepository,
        computeZoomPresets = computeZoomPresetsUseCase
    )

    // ViewModel factories

    fun fameCamViewModelFactory(): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(FameCamViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return FameCamViewModel(
                cameraEngine = createFilmCameraEngine(),
                filmRollRepository = filmRollRepository,
                recipeRepository = recipeRepository,
                settingsRepository = settingsRepository,
                sensorLevelProvider = sensorLevelProvider,
                computeFilmGrade = computeFilmGradeUseCase,
                validateRecipe = validateRecipeUseCase,
                validateProSetup = validateProSetupUseCase,
                cycleFlashMode = cycleFlashModeUseCase
            ) as T
        }
    }

    /** Legacy factory kept so the current camera UI compiles until Wave 3. */
    fun cameraViewModelFactory(): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(CameraViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return CameraViewModel(
                cameraEngine = createCameraEngine(),
                mediaRepository = mediaGalleryRepository,
                cycleFlashMode = cycleFlashModeUseCase
            ) as T
        }
    }
}
