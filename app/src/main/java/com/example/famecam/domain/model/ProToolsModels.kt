package com.example.famecam.domain.model

enum class CompositionGuide(val label: String) {
    OFF("Off"),
    THIRDS("3×3"),
    PHI("Phi"),
    SPIRAL("Spiral"),
    TRIANGLES("Triangles"),
    SYMMETRY("Roots"),
    DIAGONAL("Diagonal"),
    SQUARE("Square");

    companion object {
        fun fromName(name: String?): CompositionGuide = entries.firstOrNull { it.name == name } ?: THIRDS
    }
}

/** Viewfinder framing mask. [ratio] is width / height in portrait viewfinder space; null = off. */
enum class AspectMaskOption(val label: String, val ratio: Float?) {
    OFF("Off", null),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_3_2("3:2", 3f / 2f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_1("1:1", 1f),
    RATIO_4_5("4:5", 4f / 5f);

    companion object {
        fun fromName(name: String?): AspectMaskOption = entries.firstOrNull { it.name == name } ?: OFF
    }
}

data class WbPreset(val id: String, val label: String, val kelvin: Int, val tint: Int) {
    companion object {
        val AUTO = WbPreset("auto", "Auto", 5400, 0)
        val DAYLIGHT = WbPreset("daylight", "Daylight", 5500, 0)
        val CLOUDY = WbPreset("cloudy", "Cloudy", 6500, 6)
        val SHADE = WbPreset("shade", "Shade", 7500, 8)
        val TUNGSTEN = WbPreset("tungsten", "Tungsten", 3200, -4)
        val FLUORESCENT = WbPreset("fluorescent", "Fluorescent", 4200, 10)

        /** Marker preset used when the user dials Kelvin / tint by hand. */
        val CUSTOM = WbPreset("custom", "Custom", 5400, 0)

        val ALL: List<WbPreset> = listOf(AUTO, DAYLIGHT, CLOUDY, SHADE, TUNGSTEN, FLUORESCENT)

        fun fromId(id: String?): WbPreset = (ALL + CUSTOM).firstOrNull { it.id == id } ?: AUTO
    }
}

enum class AfMode(val label: String) {
    AF_S("AF-S"),
    AF_C("AF-C"),
    MF("MF");

    companion object {
        fun fromName(name: String?): AfMode = entries.firstOrNull { it.name == name } ?: AF_S
    }
}

enum class HistogramMode(val label: String) {
    LUMA("LUMA"),
    RGB("RGB");

    companion object {
        fun fromName(name: String?): HistogramMode = entries.firstOrNull { it.name == name } ?: LUMA
    }
}

enum class MeteringMode(val label: String) {
    MATRIX("Matrix"),
    CENTER("Center"),
    SPOT("Spot");

    companion object {
        fun fromName(name: String?): MeteringMode = entries.firstOrNull { it.name == name } ?: MATRIX
    }
}

enum class ProToolTab(val label: String) {
    COMPOSE("Compose"),
    EXPOSURE("Expose"),
    FOCUS("Focus"),
    LIGHT("Light"),
    LEVEL("Level"),
    CAPTURE("Capture"),
    SETUPS("Setups")
}

/** Point in normalized viewfinder space, 0..1 on both axes. */
data class NormalizedPoint(val x: Float, val y: Float) {
    fun clamped(): NormalizedPoint = NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

const val GUIDE_COLOR_DEFAULT: Long = 0xFFFFD166
val PEAK_COLORS: List<Long> = listOf(0xFFFF5F5F, 0xFFFFD166, 0xFF4ADE80, 0xFF60A5FA)

/**
 * Snapshot of every pro tool setting. Defaults mirror the prototype's initial camera state.
 * - [manualFocus], [peakStrength]: 0..100
 * - [focusLoupe]: 1 or 2 (×)
 * - [aebShots]: 0 (off), 3 or 5
 * - [intervalSec]: 1..10
 */
data class ProToolsConfig(
    val guide: CompositionGuide = CompositionGuide.THIRDS,
    val guideFlipH: Boolean = false,
    val guideFlipV: Boolean = false,
    val guideFlipDiag: Boolean = false,
    val guideColorHex: Long = GUIDE_COLOR_DEFAULT,
    val guideOpacity: Float = 0.72f,
    val aspectMask: AspectMaskOption = AspectMaskOption.OFF,
    val isoAuto: Boolean = true,
    val shutterAuto: Boolean = true,
    val wbPreset: WbPreset = WbPreset.AUTO,
    val wbKelvin: Int = 5400,
    val wbTint: Int = 0,
    val aeAfLock: Boolean = false,
    val splitMetering: Boolean = false,
    val splitFocus: NormalizedPoint = NormalizedPoint(0.50f, 0.42f),
    val splitMeter: NormalizedPoint = NormalizedPoint(0.50f, 0.62f),
    val afMode: AfMode = AfMode.AF_S,
    val manualFocus: Int = 45,
    val focusPeaking: Boolean = false,
    val peakStrength: Int = 70,
    val peakColorHex: Long = 0xFFFF5F5F,
    val focusLoupe: Int = 1,
    val histogramMode: HistogramMode = HistogramMode.LUMA,
    val zebra: Boolean = false,
    val shadowClip: Boolean = false,
    val metering: MeteringMode = MeteringMode.MATRIX,
    val virtualHorizon: Boolean = false,
    val flatLevel: Boolean = false,
    val rollOffset: Float = 0f,
    val pitchOffset: Float = 0f,
    val aebShots: Int = 0,
    val intervalOn: Boolean = false,
    val intervalSec: Int = 2
)

data class ProSetup(
    val id: String,
    val label: String,
    val builtIn: Boolean,
    val description: String,
    val config: ProToolsConfig
)

object BuiltInProSetups {
    val EDITORIAL_GRID = ProSetup(
        id = "setup-editorial",
        label = "Editorial Grid",
        builtIn = true,
        description = "Thirds, center metering, level",
        config = ProToolsConfig(
            guide = CompositionGuide.THIRDS,
            guideColorHex = 0xFFFFD166,
            guideOpacity = 0.72f,
            aspectMask = AspectMaskOption.OFF,
            histogramMode = HistogramMode.LUMA,
            zebra = false,
            shadowClip = false,
            metering = MeteringMode.CENTER,
            virtualHorizon = true,
            flatLevel = false,
            afMode = AfMode.AF_S,
            manualFocus = 45,
            focusPeaking = false,
            peakStrength = 70,
            peakColorHex = 0xFFFF5F5F,
            focusLoupe = 1,
            isoAuto = true,
            shutterAuto = true,
            wbPreset = WbPreset.DAYLIGHT,
            wbKelvin = 5500,
            wbTint = 0,
            splitMetering = false,
            aebShots = 0
        )
    )

    val STUDIO_FLAT = ProSetup(
        id = "setup-studio",
        label = "Studio Flat",
        builtIn = true,
        description = "Square grid, spot metering, flat-lay",
        config = ProToolsConfig(
            guide = CompositionGuide.SQUARE,
            guideColorHex = 0xFF60A5FA,
            guideOpacity = 0.6f,
            aspectMask = AspectMaskOption.RATIO_1_1,
            histogramMode = HistogramMode.RGB,
            zebra = true,
            shadowClip = true,
            metering = MeteringMode.SPOT,
            virtualHorizon = false,
            flatLevel = true,
            afMode = AfMode.MF,
            manualFocus = 62,
            focusPeaking = true,
            peakStrength = 85,
            peakColorHex = 0xFF4ADE80,
            focusLoupe = 2,
            isoAuto = false,
            shutterAuto = false,
            wbPreset = WbPreset.TUNGSTEN,
            wbKelvin = 3200,
            wbTint = -4,
            splitMetering = true,
            aebShots = 0
        )
    )

    val ALL: List<ProSetup> = listOf(EDITORIAL_GRID, STUDIO_FLAT)
}

/** 24-bin normalized (0..1) histograms. */
class HistogramData(
    val luma: FloatArray,
    val red: FloatArray,
    val green: FloatArray,
    val blue: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HistogramData) return false
        return luma.contentEquals(other.luma) &&
            red.contentEquals(other.red) &&
            green.contentEquals(other.green) &&
            blue.contentEquals(other.blue)
    }

    override fun hashCode(): Int {
        var result = luma.contentHashCode()
        result = 31 * result + red.contentHashCode()
        result = 31 * result + green.contentHashCode()
        result = 31 * result + blue.contentHashCode()
        return result
    }

    override fun toString(): String = "HistogramData(bins=${luma.size})"

    companion object {
        const val BIN_COUNT = 24
        val EMPTY = HistogramData(
            FloatArray(BIN_COUNT), FloatArray(BIN_COUNT), FloatArray(BIN_COUNT), FloatArray(BIN_COUNT)
        )
    }
}

data class DeviceOrientation(
    val rollDegrees: Float = 0f,
    val pitchDegrees: Float = 0f,
    val isFlat: Boolean = false
)
