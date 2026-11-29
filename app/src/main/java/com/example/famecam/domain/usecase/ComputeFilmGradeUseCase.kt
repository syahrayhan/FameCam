package com.example.famecam.domain.usecase

import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.DEFAULT_ISO_INDEX
import com.example.famecam.domain.model.DEFAULT_SHUTTER_INDEX
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.OpticalGlass
import kotlin.math.max

/**
 * Viewfinder/capture context that modulates the grade.
 *
 * @param ev exposure compensation in EV (prototype: `ev`).
 * @param dreamyAmount 0..100 Dreamy-mode dial; only used when [mode] is DREAMY.
 */
data class FilmGradeOptions(
    val ev: Float = 0f,
    val mode: FilmCaptureMode = FilmCaptureMode.FILM,
    val optics: OpticalGlass = OpticalGlass.CLEAN,
    val isoIndex: Int = DEFAULT_ISO_INDEX,
    val shutterIndex: Int = DEFAULT_SHUTTER_INDEX,
    val dreamyAmount: Int = 70
) {
    /** Prototype: `c.mode === 'dreamy' ? 0.7 + (c.dreamy / 100) * 0.9 : 1`. */
    val dreamyBoost: Float
        get() = if (mode == FilmCaptureMode.DREAMY) 0.7f + (dreamyAmount / 100f) * 0.9f else 1f
}

/**
 * Port of `computeGrade(recipe, opts)` from the Open Design prototype (luma-app.js).
 *
 * The base stock is always resolved from [FilmRecipe.filmId] (custom presets store their base
 * film there), falling back to Classic Chrome exactly like `getPresetById`.
 *
 * Note: the prototype uses `o.isoIdx || 1` which (JS falsy) maps ISO index 0 to 1; this port
 * honors index 0 so ISO 64 renders distinctly darker than ISO 100.
 */
class ComputeFilmGradeUseCase(
    private val resolveBaseFilm: (String) -> FilmSimulation = { BuiltInFilmSimulations.byId(it) }
) {

    operator fun invoke(recipe: FilmRecipe, options: FilmGradeOptions = FilmGradeOptions()): ComputedFilmGrade {
        val preset = resolveBaseFilm(recipe.filmId)
        val t = recipe.lut.coerceIn(0, 100) / 100f
        val g = preset.grade

        var brightness = 1f + (g.brightness - 1f) * t + (recipe.exposure / 100f) * 0.42f + options.ev * 0.05f
        val contrast = (1f + (g.contrast - 1f) * t + (recipe.contrast / 100f) * 0.38f).coerceIn(0.4f, 2.2f)
        val saturation = if (preset.isMono) {
            0f
        } else {
            (1f + (g.saturate - 1f) * t + (recipe.saturation / 100f) * 0.58f).coerceIn(0f, 2.4f)
        }
        val sepia = (g.sepia * t + max(0, recipe.warmth) / 100f * 0.12f).coerceIn(0f, 0.6f)
        val hue = g.hue * t - recipe.warmth * 0.08f

        if (options.mode == FilmCaptureMode.MANUAL) {
            brightness += (options.isoIndex - 1) * 0.012f - (options.shutterIndex - 5) * 0.008f
        }

        val boost = options.dreamyBoost
        val optics = options.optics
        return ComputedFilmGrade(
            brightness = brightness,
            contrast = contrast,
            saturation = saturation,
            sepia = sepia,
            hueDegrees = hue,
            bloomAlpha = ((recipe.bloom / 100f) * 0.92f * boost).coerceIn(0f, 1f),
            grainAlpha = ((recipe.grain / 100f) * 0.42f).coerceIn(0f, 0.5f),
            fadeAlpha = ((recipe.fade / 100f) * 0.20f * boost).coerceIn(0f, 0.28f),
            vignetteAlpha = ((recipe.vignette / 100f) * 0.72f).coerceIn(0f, 0.72f),
            opticsFxAlpha = optics.fx,
            opticsBlurDp = when (optics) {
                OpticalGlass.DREAMY_SOFT -> 0.4f
                OpticalGlass.QUARTER_MIST -> 0.15f
                else -> 0f
            },
            isMono = preset.isMono
        )
    }
}
