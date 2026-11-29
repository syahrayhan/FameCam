package com.example.famecam.domain.model

/**
 * Film camera shooting modes (mirrors the Open Design prototype mode rail).
 */
enum class FilmCaptureMode(val label: String) {
    FILM("Film"),
    DREAMY("Dreamy"),
    PORTRAIT("Portrait"),
    MANUAL("Manual")
}

/**
 * Output frame aspect ratios. [ratio] is always expressed as long edge / short edge
 * (landscape orientation), e.g. 3:2 = 1.5.
 */
enum class FilmAspectRatio(val label: String, val ratio: Float) {
    RATIO_3_2("3:2", 3f / 2f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_1_1("1:1", 1f),
    RATIO_65_24("65:24", 65f / 24f);

    companion object {
        fun fromLabel(label: String?): FilmAspectRatio = entries.firstOrNull { it.label == label } ?: RATIO_4_3
    }
}

/**
 * Simulated optical filter glass placed in front of the lens.
 * [fx] is the overlay alpha used by the viewfinder / renderer for the glass effect.
 */
enum class OpticalGlass(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val fx: Float
) {
    CLEAN("clean", "Clean", "Clean", "No filter glass", 0f),
    QUARTER_MIST("quarter", "1/4 Mist", "1/4", "Black mist diffusion", 0.46f),
    DREAMY_SOFT("dreamy", "Dreamy Soft", "Dream", "Wide soft-focus glow", 0.58f),
    WARM_HALATION("halation", "Warm Halation", "Halo", "Warm highlight bleed", 0.52f);

    companion object {
        fun fromId(id: String?): OpticalGlass = entries.firstOrNull { it.id == id } ?: CLEAN
    }
}

/** Virtual prime lens stop mapped to a zoom ratio. */
data class LensStop(val mm: Int, val zoom: Float) {
    val label: String get() = "${mm}mm"
}

val LENS_STOPS: List<LensStop> = listOf(
    LensStop(16, 0.5f),
    LensStop(24, 0.8f),
    LensStop(35, 1.3f),
    LensStop(50, 1.9f),
    LensStop(85, 3.2f),
    LensStop(135, 5.0f)
)

const val ZOOM_MIN: Float = 0.5f
const val ZOOM_MAX: Float = 5.0f

val ISO_STEPS: List<Int> = listOf(64, 100, 200, 400, 800, 1600, 3200)

val SHUTTER_STEPS: List<String> = listOf(
    "1/4000s", "1/2000s", "1/1000s", "1/500s", "1/250s", "1/125s", "1/60s", "1/30s", "1/8s"
)

val WB_STEPS: List<Int> = listOf(3200, 4000, 4800, 5400, 6000, 6800, 7500)

/** Default manual indexes used by the prototype (ISO 100, 1/125s). */
const val DEFAULT_ISO_INDEX: Int = 1
const val DEFAULT_SHUTTER_INDEX: Int = 5

/** Base CSS-filter-like grade of a film stock at 100% LUT strength. */
data class FilmGradeBase(
    val brightness: Float,
    val contrast: Float,
    val saturate: Float,
    val sepia: Float,
    val hue: Float
)

/**
 * User-tunable film recipe. Ranges: lut/bloom/grain/fade/vignette 0..100,
 * exposure/contrast/warmth/saturation -50..50 (saturation may be -100 for mono stocks).
 */
data class FilmRecipe(
    val filmId: String = "cc",
    val presetId: String? = null,
    val lut: Int = 78,
    val bloom: Int = 14,
    val grain: Int = 24,
    val fade: Int = 18,
    val vignette: Int = 24,
    val exposure: Int = 0,
    val contrast: Int = 12,
    val warmth: Int = -4,
    val saturation: Int = -8
)

data class SwatchOption(
    val id: String,
    val label: String,
    val startColorHex: Long,
    val endColorHex: Long
)

val SWATCH_OPTIONS: List<SwatchOption> = listOf(
    SwatchOption("coral", "Coral", 0xFFFF7E5F, 0xFFFEB47B),
    SwatchOption("amber", "Amber", 0xFFF59E0B, 0xFFFDE68A),
    SwatchOption("violet", "Violet", 0xFF7F5AF0, 0xFFE84393),
    SwatchOption("mint", "Mint", 0xFF16F2B3, 0xFF0DB4F7),
    SwatchOption("mono", "Mono", 0xFF27272A, 0xFFD4D4D8)
)

/**
 * A film simulation (built-in stock or user custom preset).
 * Custom presets reference a built-in [baseFilmId] whose [grade] drives the color math.
 */
data class FilmSimulation(
    val id: String,
    val label: String,
    val code: String,
    val isCustom: Boolean,
    val isMono: Boolean,
    val swatchStartHex: Long,
    val swatchEndHex: Long,
    val baseFilmId: String = id,
    val grade: FilmGradeBase,
    val recipe: FilmRecipe
)

object BuiltInFilmSimulations {

    val CLASSIC_CHROME = FilmSimulation(
        id = "cc", label = "Classic Chrome", code = "CC", isCustom = false, isMono = false,
        swatchStartHex = 0xFFD9C3AD, swatchEndHex = 0xFF7E736B,
        grade = FilmGradeBase(1.00f, 1.08f, 0.94f, 0.03f, -2f),
        recipe = FilmRecipe("cc", null, 78, 14, 24, 18, 24, 0, 12, -4, -8)
    )

    val CLASSIC_NEG = FilmSimulation(
        id = "cn", label = "Classic Neg", code = "CN", isCustom = false, isMono = false,
        swatchStartHex = 0xFFF3C98B, swatchEndHex = 0xFFA45C3C,
        grade = FilmGradeBase(1.02f, 1.11f, 1.12f, 0.06f, 0f),
        recipe = FilmRecipe("cn", null, 86, 18, 26, 14, 18, 2, 16, 8, 12)
    )

    val NOSTALGIC_GLOW = FilmSimulation(
        id = "ng", label = "Nostalgic Glow", code = "NG", isCustom = false, isMono = false,
        swatchStartHex = 0xFFFFD9B8, swatchEndHex = 0xFFD98F7A,
        grade = FilmGradeBase(1.05f, 0.97f, 1.04f, 0.11f, -6f),
        recipe = FilmRecipe("ng", null, 76, 48, 22, 26, 22, 4, -6, 16, -2)
    )

    val ETHEREAL_MIST = FilmSimulation(
        id = "em", label = "Ethereal Mist", code = "EM", isCustom = false, isMono = false,
        swatchStartHex = 0xFFE6EFF0, swatchEndHex = 0xFF9FB8C4,
        grade = FilmGradeBase(1.07f, 0.93f, 0.92f, 0.05f, 4f),
        recipe = FilmRecipe("em", null, 70, 64, 14, 34, 16, 6, -10, 4, -12)
    )

    val PASTEL_400H = FilmSimulation(
        id = "p4", label = "Pastel 400H", code = "P4", isCustom = false, isMono = false,
        swatchStartHex = 0xFFF7DFD2, swatchEndHex = 0xFFB9A8C9,
        grade = FilmGradeBase(1.06f, 0.95f, 0.96f, 0.08f, -4f),
        recipe = FilmRecipe("p4", null, 72, 36, 18, 24, 14, 8, -8, 6, -6)
    )

    val GOLDEN_HALATION = FilmSimulation(
        id = "gh", label = "Golden Halation", code = "GH", isCustom = false, isMono = false,
        swatchStartHex = 0xFFFFCF87, swatchEndHex = 0xFFE8754F,
        grade = FilmGradeBase(1.03f, 1.08f, 1.14f, 0.18f, -8f),
        recipe = FilmRecipe("gh", null, 88, 56, 20, 16, 26, 3, 10, 24, 14)
    )

    val VELVET_ACROS = FilmSimulation(
        id = "va", label = "Velvet Acros", code = "VA", isCustom = false, isMono = true,
        swatchStartHex = 0xFF43434A, swatchEndHex = 0xFFD3D3D6,
        grade = FilmGradeBase(1.01f, 1.19f, 0f, 0f, 0f),
        recipe = FilmRecipe("va", null, 92, 8, 36, 10, 34, -2, 26, 0, -100)
    )

    val KYOTO_DUSK = FilmSimulation(
        id = "kd", label = "Kyoto Dusk", code = "KD", isCustom = false, isMono = false,
        swatchStartHex = 0xFFB6A4E8, swatchEndHex = 0xFFE88FA6,
        grade = FilmGradeBase(0.98f, 1.11f, 0.92f, 0.04f, 11f),
        recipe = FilmRecipe("kd", null, 84, 40, 24, 20, 28, -2, 14, -18, -4)
    )

    val ALL: List<FilmSimulation> = listOf(
        CLASSIC_CHROME, CLASSIC_NEG, NOSTALGIC_GLOW, ETHEREAL_MIST,
        PASTEL_400H, GOLDEN_HALATION, VELVET_ACROS, KYOTO_DUSK
    )

    val DEFAULT: FilmSimulation = CLASSIC_CHROME

    /** Returns the built-in film for [id], falling back to Classic Chrome (prototype behavior). */
    fun byId(id: String?): FilmSimulation = ALL.firstOrNull { it.id == id } ?: DEFAULT

    val INITIAL_CUSTOM_PRESETS: List<FilmSimulation> = listOf(
        FilmSimulation(
            id = "custom-amber-film", label = "Amber Film", code = "AF", isCustom = true, isMono = false,
            swatchStartHex = 0xFFF59E0B, swatchEndHex = 0xFFFDE68A,
            baseFilmId = "cn",
            grade = CLASSIC_NEG.grade,
            recipe = FilmRecipe("cn", "custom-amber-film", 80, 30, 28, 18, 24, 4, 14, 22, 8)
        )
    )
}

/**
 * Fully-resolved render parameters consumed by both the live viewfinder (Compose) and the
 * still-image processor so preview and output match exactly.
 */
data class ComputedFilmGrade(
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val sepia: Float,
    val hueDegrees: Float,
    val bloomAlpha: Float,
    val grainAlpha: Float,
    val fadeAlpha: Float,
    val vignetteAlpha: Float,
    val opticsFxAlpha: Float,
    val opticsBlurDp: Float,
    val isMono: Boolean
) {
    companion object {
        val NEUTRAL = ComputedFilmGrade(
            brightness = 1f, contrast = 1f, saturation = 1f, sepia = 0f, hueDegrees = 0f,
            bloomAlpha = 0f, grainAlpha = 0f, fadeAlpha = 0f, vignetteAlpha = 0f,
            opticsFxAlpha = 0f, opticsBlurDp = 0f, isMono = false
        )
    }
}
