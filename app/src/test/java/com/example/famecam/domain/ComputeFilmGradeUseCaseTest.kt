package com.example.famecam.domain

import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmGradeBase
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.usecase.ComputeFilmGradeUseCase
import com.example.famecam.domain.usecase.FilmGradeOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputeFilmGradeUseCaseTest {

    private val compute = ComputeFilmGradeUseCase()
    private val delta = 1e-4f

    /** Recipe whose user adjustments are all zero so only the film stock + LUT strength drive the grade. */
    private fun neutralRecipe(filmId: String = "cc", lut: Int = 100) = FilmRecipe(
        filmId = filmId, presetId = null, lut = lut,
        bloom = 0, grain = 0, fade = 0, vignette = 0,
        exposure = 0, contrast = 0, warmth = 0, saturation = 0
    )

    private fun ComputedFilmGrade.assertBounded(label: String) {
        val values = listOf(
            brightness, contrast, saturation, sepia, hueDegrees,
            bloomAlpha, grainAlpha, fadeAlpha, vignetteAlpha, opticsFxAlpha, opticsBlurDp
        )
        values.forEach { assertTrue("$label: non-finite value in $this", it.isFinite()) }
        assertTrue("$label: brightness > 0 ($brightness)", brightness > 0f)
        assertTrue("$label: contrast in 0.4..2.2 ($contrast)", contrast in 0.4f..2.2f)
        assertTrue("$label: saturation in 0..2.4 ($saturation)", saturation in 0f..2.4f)
        assertTrue("$label: sepia in 0..0.6 ($sepia)", sepia in 0f..0.6f)
        assertTrue("$label: bloom in 0..1 ($bloomAlpha)", bloomAlpha in 0f..1f)
        assertTrue("$label: grain in 0..0.5 ($grainAlpha)", grainAlpha in 0f..0.5f)
        assertTrue("$label: fade in 0..0.28 ($fadeAlpha)", fadeAlpha in 0f..0.28f)
        assertTrue("$label: vignette in 0..0.72 ($vignetteAlpha)", vignetteAlpha in 0f..0.72f)
        assertTrue("$label: optics fx in 0..1 ($opticsFxAlpha)", opticsFxAlpha in 0f..1f)
        assertTrue("$label: optics blur >= 0 ($opticsBlurDp)", opticsBlurDp >= 0f)
    }

    // ---------------------------------------------------------------------------------------
    // Built-in film simulations
    // ---------------------------------------------------------------------------------------

    @Test
    fun `there are exactly eight built-in film simulations with unique ids and codes`() {
        assertEquals(8, BuiltInFilmSimulations.ALL.size)
        assertEquals(8, BuiltInFilmSimulations.ALL.map { it.id }.toSet().size)
        assertEquals(8, BuiltInFilmSimulations.ALL.map { it.code }.toSet().size)
    }

    @Test
    fun `all eight built-in simulations produce valid bounded grades with their own recipe`() {
        BuiltInFilmSimulations.ALL.forEach { sim ->
            val grade = compute(sim.recipe)
            grade.assertBounded(sim.label)
            assertEquals("${sim.label} mono flag", sim.isMono, grade.isMono)
        }
    }

    @Test
    fun `all eight built-in simulations stay bounded in every mode and optical glass`() {
        BuiltInFilmSimulations.ALL.forEach { sim ->
            FilmCaptureMode.entries.forEach { mode ->
                OpticalGlass.entries.forEach { optics ->
                    val grade = compute(
                        sim.recipe,
                        FilmGradeOptions(ev = 1f, mode = mode, optics = optics, isoIndex = 3, shutterIndex = 2, dreamyAmount = 100)
                    )
                    grade.assertBounded("${sim.label}/$mode/$optics")
                }
            }
        }
    }

    @Test
    fun `each built-in simulation resolves its own base grade at full LUT strength`() {
        BuiltInFilmSimulations.ALL.forEach { sim ->
            val grade = compute(neutralRecipe(filmId = sim.id, lut = 100))
            val g = sim.grade
            assertEquals("${sim.label} brightness", g.brightness, grade.brightness, delta)
            assertEquals("${sim.label} contrast", g.contrast, grade.contrast, delta)
            assertEquals("${sim.label} sepia", g.sepia, grade.sepia, delta)
            assertEquals("${sim.label} hue", g.hue, grade.hueDegrees, delta)
            if (!sim.isMono) assertEquals("${sim.label} saturation", g.saturate, grade.saturation, delta)
        }
    }

    @Test
    fun `unknown film id falls back to Classic Chrome`() {
        val unknown = compute(neutralRecipe(filmId = "does-not-exist"))
        val cc = compute(neutralRecipe(filmId = "cc"))
        assertEquals(cc, unknown)
    }

    @Test
    fun `custom base film resolver is honored`() {
        val custom = FilmSimulation(
            id = "x", label = "X", code = "XX", isCustom = false, isMono = false,
            swatchStartHex = 0, swatchEndHex = 0,
            grade = FilmGradeBase(brightness = 1.5f, contrast = 1.5f, saturate = 1.5f, sepia = 0.3f, hue = 10f),
            recipe = neutralRecipe("x")
        )
        val grade = ComputeFilmGradeUseCase { custom }(neutralRecipe("anything", lut = 100))
        assertEquals(1.5f, grade.brightness, delta)
        assertEquals(1.5f, grade.contrast, delta)
        assertEquals(1.5f, grade.saturation, delta)
        assertEquals(0.3f, grade.sepia, delta)
        assertEquals(10f, grade.hueDegrees, delta)
    }

    // ---------------------------------------------------------------------------------------
    // Velvet Acros (mono)
    // ---------------------------------------------------------------------------------------

    @Test
    fun `Velvet Acros forces zero saturation and mono even with positive recipe saturation`() {
        val va = BuiltInFilmSimulations.byId("va")
        assertEquals("va", va.id)
        assertTrue(va.isMono)

        listOf(1, 20, 50, 100).forEach { sat ->
            val grade = compute(neutralRecipe("va").copy(saturation = sat))
            assertEquals("saturation=$sat", 0f, grade.saturation, 0f)
            assertTrue(grade.isMono)
        }
    }

    @Test
    fun `Velvet Acros stays mono at any LUT strength and in every mode`() {
        FilmCaptureMode.entries.forEach { mode ->
            listOf(0, 50, 100).forEach { lut ->
                val grade = compute(
                    neutralRecipe("va", lut).copy(saturation = 50),
                    FilmGradeOptions(mode = mode)
                )
                assertEquals(0f, grade.saturation, 0f)
                assertTrue(grade.isMono)
            }
        }
    }

    @Test
    fun `non-mono stocks keep saturation responsive to recipe saturation`() {
        val low = compute(neutralRecipe("cc").copy(saturation = -50))
        val high = compute(neutralRecipe("cc").copy(saturation = 50))
        assertTrue(high.saturation > low.saturation)
        assertFalse(low.isMono)
        assertFalse(high.isMono)
    }

    // ---------------------------------------------------------------------------------------
    // LUT strength
    // ---------------------------------------------------------------------------------------

    @Test
    fun `LUT 0 percent yields an identity grade`() {
        val grade = compute(neutralRecipe("gh", lut = 0))
        assertEquals(1f, grade.brightness, delta)
        assertEquals(1f, grade.contrast, delta)
        assertEquals(1f, grade.saturation, delta)
        assertEquals(0f, grade.sepia, delta)
        assertEquals(0f, grade.hueDegrees, delta)
    }

    @Test
    fun `LUT 100 percent yields the full film base grade`() {
        val gh = BuiltInFilmSimulations.GOLDEN_HALATION.grade
        val grade = compute(neutralRecipe("gh", lut = 100))
        assertEquals(gh.brightness, grade.brightness, delta)
        assertEquals(gh.contrast, grade.contrast, delta)
        assertEquals(gh.saturate, grade.saturation, delta)
        assertEquals(gh.sepia, grade.sepia, delta)
        assertEquals(gh.hue, grade.hueDegrees, delta)
    }

    @Test
    fun `LUT 50 percent interpolates halfway between identity and the film grade`() {
        val gh = BuiltInFilmSimulations.GOLDEN_HALATION.grade
        val grade = compute(neutralRecipe("gh", lut = 50))
        assertEquals(1f + (gh.brightness - 1f) * 0.5f, grade.brightness, delta)
        assertEquals(1f + (gh.contrast - 1f) * 0.5f, grade.contrast, delta)
        assertEquals(1f + (gh.saturate - 1f) * 0.5f, grade.saturation, delta)
        assertEquals(gh.sepia * 0.5f, grade.sepia, delta)
        assertEquals(gh.hue * 0.5f, grade.hueDegrees, delta)
    }

    @Test
    fun `LUT strength interpolation is monotonic between 0 and 100`() {
        val zero = compute(neutralRecipe("gh", lut = 0))
        val half = compute(neutralRecipe("gh", lut = 50))
        val full = compute(neutralRecipe("gh", lut = 100))
        assertTrue(zero.saturation < half.saturation && half.saturation < full.saturation)
        assertTrue(zero.sepia < half.sepia && half.sepia < full.sepia)
        assertTrue(zero.contrast < half.contrast && half.contrast < full.contrast)
    }

    @Test
    fun `out of range LUT values are clamped to 0 and 100`() {
        assertEquals(compute(neutralRecipe("kd", lut = 100)), compute(neutralRecipe("kd", lut = 400)))
        assertEquals(compute(neutralRecipe("kd", lut = 0)), compute(neutralRecipe("kd", lut = -250)))
    }

    // ---------------------------------------------------------------------------------------
    // Dreamy boost
    // ---------------------------------------------------------------------------------------

    @Test
    fun `dreamyBoost is 1 outside Dreamy mode regardless of amount`() {
        listOf(FilmCaptureMode.FILM, FilmCaptureMode.PORTRAIT, FilmCaptureMode.MANUAL).forEach { mode ->
            assertEquals(1f, FilmGradeOptions(mode = mode, dreamyAmount = 100).dreamyBoost, 0f)
        }
    }

    @Test
    fun `dreamyBoost scales from 0_7 to 1_6 across the Dreamy dial`() {
        assertEquals(0.7f, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 0).dreamyBoost, delta)
        assertEquals(1.33f, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 70).dreamyBoost, delta)
        assertEquals(1.6f, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 100).dreamyBoost, delta)
    }

    @Test
    fun `Dreamy mode applies dreamyBoost to bloom and fade`() {
        val recipe = neutralRecipe("cc").copy(bloom = 40, fade = 20)

        val film = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.FILM))
        assertEquals(0.4f * 0.92f, film.bloomAlpha, delta)
        assertEquals(0.2f * 0.20f, film.fadeAlpha, delta)

        val dreamy = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 70))
        assertEquals(0.4f * 0.92f * 1.33f, dreamy.bloomAlpha, delta)
        assertEquals(0.2f * 0.20f * 1.33f, dreamy.fadeAlpha, delta)
        assertTrue(dreamy.bloomAlpha > film.bloomAlpha)
        assertTrue(dreamy.fadeAlpha > film.fadeAlpha)
    }

    @Test
    fun `Dreamy mode at low amount dampens bloom and fade`() {
        val recipe = neutralRecipe("cc").copy(bloom = 40, fade = 20)
        val film = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.FILM))
        val soft = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 0))
        assertEquals(film.bloomAlpha * 0.7f, soft.bloomAlpha, delta)
        assertEquals(film.fadeAlpha * 0.7f, soft.fadeAlpha, delta)
    }

    @Test
    fun `Dreamy amount does not leak into other modes`() {
        val recipe = neutralRecipe("cc").copy(bloom = 40, fade = 20)
        val a = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.PORTRAIT, dreamyAmount = 0))
        val b = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.PORTRAIT, dreamyAmount = 100))
        assertEquals(a, b)
    }

    @Test
    fun `Dreamy boost never pushes bloom and fade past their caps`() {
        val grade = compute(
            neutralRecipe("cc").copy(bloom = 100, fade = 100),
            FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 100)
        )
        assertEquals(1f, grade.bloomAlpha, 0f)
        assertEquals(0.28f, grade.fadeAlpha, 0f)
    }

    @Test
    fun `Dreamy boost does not affect contrast saturation or grain`() {
        val recipe = neutralRecipe("cc").copy(grain = 50, contrast = 10, saturation = 10)
        val film = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.FILM))
        val dreamy = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = 100))
        assertEquals(film.contrast, dreamy.contrast, 0f)
        assertEquals(film.saturation, dreamy.saturation, 0f)
        assertEquals(film.grainAlpha, dreamy.grainAlpha, 0f)
    }

    // ---------------------------------------------------------------------------------------
    // Manual mode: ISO / shutter brightness delta
    // ---------------------------------------------------------------------------------------

    @Test
    fun `Manual mode with default ISO 100 and 1_125s adds no brightness delta`() {
        val recipe = neutralRecipe("cc", lut = 0)
        val grade = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 1, shutterIndex = 5))
        assertEquals(1f, grade.brightness, delta)
    }

    @Test
    fun `Manual mode ISO index 0 (ISO 64) renders darker than ISO 100`() {
        val recipe = neutralRecipe("cc", lut = 0)
        val iso64 = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 0, shutterIndex = 5))
        val iso100 = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 1, shutterIndex = 5))
        assertEquals(1f - 0.012f, iso64.brightness, delta)
        assertTrue(iso64.brightness < iso100.brightness)
    }

    @Test
    fun `Manual mode brighter ISO steps increase brightness linearly`() {
        val recipe = neutralRecipe("cc", lut = 0)
        (0..6).forEach { iso ->
            val grade = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = iso, shutterIndex = 5))
            assertEquals("iso idx $iso", 1f + (iso - 1) * 0.012f, grade.brightness, delta)
        }
    }

    @Test
    fun `Manual mode slower shutter brightens and faster shutter darkens`() {
        val recipe = neutralRecipe("cc", lut = 0)
        val slow = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 1, shutterIndex = 8))
        val base = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 1, shutterIndex = 5))
        val fast = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 1, shutterIndex = 0))
        // Prototype formula: brightness += (isoIdx - 1) * 0.012 - (shutterIdx - 5) * 0.008
        assertEquals(1f - (8 - 5) * 0.008f, slow.brightness, delta)
        assertEquals(1f + 5 * 0.008f, fast.brightness, delta)
        assertEquals(1f, base.brightness, delta)
    }

    @Test
    fun `Manual mode combines ISO and shutter deltas`() {
        val recipe = neutralRecipe("cc", lut = 0)
        val grade = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.MANUAL, isoIndex = 0, shutterIndex = 0))
        assertEquals(1f + (0 - 1) * 0.012f - (0 - 5) * 0.008f, grade.brightness, delta)
    }

    @Test
    fun `ISO and shutter indexes are ignored outside Manual mode`() {
        val recipe = neutralRecipe("cc", lut = 0)
        listOf(FilmCaptureMode.FILM, FilmCaptureMode.DREAMY, FilmCaptureMode.PORTRAIT).forEach { mode ->
            val a = compute(recipe, FilmGradeOptions(mode = mode, isoIndex = 0, shutterIndex = 0))
            val b = compute(recipe, FilmGradeOptions(mode = mode, isoIndex = 6, shutterIndex = 8))
            assertEquals("mode=$mode", a, b)
        }
    }

    @Test
    fun `EV shifts brightness by 0_05 per stop in every mode`() {
        val recipe = neutralRecipe("cc", lut = 0)
        FilmCaptureMode.entries.forEach { mode ->
            val grade = compute(recipe, FilmGradeOptions(ev = 2f, mode = mode))
            val base = compute(recipe, FilmGradeOptions(ev = 0f, mode = mode))
            assertEquals(0.1f, grade.brightness - base.brightness, delta)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Optical glass
    // ---------------------------------------------------------------------------------------

    @Test
    fun `CLEAN glass has no optics effect or blur`() {
        val grade = compute(neutralRecipe(), FilmGradeOptions(optics = OpticalGlass.CLEAN))
        assertEquals(0f, grade.opticsFxAlpha, 0f)
        assertEquals(0f, grade.opticsBlurDp, 0f)
    }

    @Test
    fun `QUARTER_MIST glass applies 0_46 fx alpha and 0_15 blur`() {
        val grade = compute(neutralRecipe(), FilmGradeOptions(optics = OpticalGlass.QUARTER_MIST))
        assertEquals(0.46f, grade.opticsFxAlpha, delta)
        assertEquals(0.15f, grade.opticsBlurDp, delta)
    }

    @Test
    fun `DREAMY_SOFT glass applies 0_58 fx alpha and 0_4 blur`() {
        val grade = compute(neutralRecipe(), FilmGradeOptions(optics = OpticalGlass.DREAMY_SOFT))
        assertEquals(0.58f, grade.opticsFxAlpha, delta)
        assertEquals(0.4f, grade.opticsBlurDp, delta)
    }

    @Test
    fun `WARM_HALATION glass applies 0_52 fx alpha and no blur`() {
        val grade = compute(neutralRecipe(), FilmGradeOptions(optics = OpticalGlass.WARM_HALATION))
        assertEquals(0.52f, grade.opticsFxAlpha, delta)
        assertEquals(0f, grade.opticsBlurDp, 0f)
    }

    @Test
    fun `optical glass fx alpha always mirrors the enum value`() {
        OpticalGlass.entries.forEach { glass ->
            assertEquals(glass.fx, compute(neutralRecipe(), FilmGradeOptions(optics = glass)).opticsFxAlpha, 0f)
        }
    }

    @Test
    fun `optical glass does not change the color grade`() {
        val recipe = BuiltInFilmSimulations.NOSTALGIC_GLOW.recipe
        val clean = compute(recipe, FilmGradeOptions(optics = OpticalGlass.CLEAN))
        OpticalGlass.entries.forEach { glass ->
            val g = compute(recipe, FilmGradeOptions(optics = glass))
            assertEquals(clean.brightness, g.brightness, 0f)
            assertEquals(clean.contrast, g.contrast, 0f)
            assertEquals(clean.saturation, g.saturation, 0f)
            assertEquals(clean.bloomAlpha, g.bloomAlpha, 0f)
        }
    }

    @Test
    fun `OpticalGlass fromId resolves known ids and falls back to CLEAN`() {
        assertEquals(OpticalGlass.QUARTER_MIST, OpticalGlass.fromId("quarter"))
        assertEquals(OpticalGlass.DREAMY_SOFT, OpticalGlass.fromId("dreamy"))
        assertEquals(OpticalGlass.WARM_HALATION, OpticalGlass.fromId("halation"))
        assertEquals(OpticalGlass.CLEAN, OpticalGlass.fromId("nope"))
        assertEquals(OpticalGlass.CLEAN, OpticalGlass.fromId(null))
    }

    // ---------------------------------------------------------------------------------------
    // Recipe sliders → overlay alphas
    // ---------------------------------------------------------------------------------------

    @Test
    fun `recipe sliders map to overlay alphas using prototype multipliers`() {
        val recipe = neutralRecipe("cc").copy(bloom = 50, grain = 50, fade = 50, vignette = 50)
        val grade = compute(recipe)
        assertEquals(0.5f * 0.92f, grade.bloomAlpha, delta)
        assertEquals(0.5f * 0.42f, grade.grainAlpha, delta)
        assertEquals(0.5f * 0.20f, grade.fadeAlpha, delta)
        assertEquals(0.5f * 0.72f, grade.vignetteAlpha, delta)
    }

    @Test
    fun `positive warmth adds sepia while negative warmth does not`() {
        val cool = compute(neutralRecipe("cc", lut = 0).copy(warmth = -50))
        val neutral = compute(neutralRecipe("cc", lut = 0).copy(warmth = 0))
        val warm = compute(neutralRecipe("cc", lut = 0).copy(warmth = 50))
        assertEquals(0f, cool.sepia, delta)
        assertEquals(0f, neutral.sepia, delta)
        assertEquals(0.5f * 0.12f, warm.sepia, delta)
        // Warmth always shifts hue: warmer → negative degrees.
        assertEquals(-50 * 0.08f, warm.hueDegrees, delta)
        assertEquals(50 * 0.08f, cool.hueDegrees, delta)
    }

    @Test
    fun `exposure recipe adjustment shifts brightness`() {
        val dark = compute(neutralRecipe("cc", lut = 0).copy(exposure = -50))
        val bright = compute(neutralRecipe("cc", lut = 0).copy(exposure = 50))
        assertEquals(1f - 0.5f * 0.42f, dark.brightness, delta)
        assertEquals(1f + 0.5f * 0.42f, bright.brightness, delta)
    }

    // ---------------------------------------------------------------------------------------
    // Extreme values
    // ---------------------------------------------------------------------------------------

    @Test
    fun `extremely high recipe values are clamped cleanly`() {
        val extreme = FilmRecipe(
            filmId = "gh", presetId = null, lut = 10_000,
            bloom = 10_000, grain = 10_000, fade = 10_000, vignette = 10_000,
            exposure = 10_000, contrast = 10_000, warmth = 10_000, saturation = 10_000
        )
        val grade = compute(extreme, FilmGradeOptions(ev = 100f, mode = FilmCaptureMode.DREAMY, dreamyAmount = 10_000))
        assertEquals(2.2f, grade.contrast, 0f)
        assertEquals(2.4f, grade.saturation, 0f)
        assertEquals(0.6f, grade.sepia, 0f)
        assertEquals(1f, grade.bloomAlpha, 0f)
        assertEquals(0.5f, grade.grainAlpha, 0f)
        assertEquals(0.28f, grade.fadeAlpha, 0f)
        assertEquals(0.72f, grade.vignetteAlpha, 0f)
        assertTrue(grade.brightness.isFinite())
        assertTrue(grade.hueDegrees.isFinite())
    }

    @Test
    fun `extremely low recipe values are clamped cleanly`() {
        val extreme = FilmRecipe(
            filmId = "cc", presetId = null, lut = -10_000,
            bloom = -10_000, grain = -10_000, fade = -10_000, vignette = -10_000,
            exposure = -10_000, contrast = -10_000, warmth = -10_000, saturation = -10_000
        )
        val grade = compute(extreme, FilmGradeOptions(ev = -100f))
        assertEquals(0.4f, grade.contrast, 0f)
        assertEquals(0f, grade.saturation, 0f)
        assertEquals(0f, grade.sepia, 0f)
        assertEquals(0f, grade.bloomAlpha, 0f)
        assertEquals(0f, grade.grainAlpha, 0f)
        assertEquals(0f, grade.fadeAlpha, 0f)
        assertEquals(0f, grade.vignetteAlpha, 0f)
        assertTrue(grade.brightness.isFinite())
        assertTrue(grade.hueDegrees.isFinite())
    }

    @Test
    fun `Int extremes never produce NaN or infinite values`() {
        listOf(Int.MAX_VALUE, Int.MIN_VALUE).forEach { v ->
            BuiltInFilmSimulations.ALL.forEach { sim ->
                val recipe = FilmRecipe(
                    filmId = sim.id, presetId = null, lut = v,
                    bloom = v, grain = v, fade = v, vignette = v,
                    exposure = v, contrast = v, warmth = v, saturation = v
                )
                val grade = compute(recipe, FilmGradeOptions(mode = FilmCaptureMode.DREAMY, dreamyAmount = v))
                listOf(
                    grade.brightness, grade.contrast, grade.saturation, grade.sepia, grade.hueDegrees,
                    grade.bloomAlpha, grade.grainAlpha, grade.fadeAlpha, grade.vignetteAlpha
                ).forEach { assertFalse("NaN for ${sim.id} at $v", it.isNaN()) }
                assertTrue(grade.bloomAlpha in 0f..1f)
                assertTrue(grade.grainAlpha in 0f..0.5f)
                assertTrue(grade.fadeAlpha in 0f..0.28f)
                assertTrue(grade.vignetteAlpha in 0f..0.72f)
            }
        }
    }

    @Test
    fun `NEUTRAL grade is an identity grade`() {
        val n = ComputedFilmGrade.NEUTRAL
        assertEquals(1f, n.brightness, 0f)
        assertEquals(1f, n.contrast, 0f)
        assertEquals(1f, n.saturation, 0f)
        assertEquals(0f, n.bloomAlpha, 0f)
        assertFalse(n.isMono)
    }
}
