package com.example.famecam.domain.model

enum class CaptureMode {
    PHOTO,
    VIDEO
}

enum class LensFacing {
    BACK,
    FRONT;

    fun toggled(): LensFacing = if (this == BACK) FRONT else BACK
}

enum class FlashMode {
    OFF,
    AUTO,
    ON
}

enum class AspectRatioOption(val label: String, val ratioValue: Float) {
    RATIO_4_3("4:3", 3f / 4f),
    RATIO_16_9("16:9", 9f / 16f);

    fun next(): AspectRatioOption = when (this) {
        RATIO_4_3 -> RATIO_16_9
        RATIO_16_9 -> RATIO_4_3
    }
}

enum class GridMode(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3x3"),
    GOLDEN_RATIO("Phi"),
    SQUARE("1:1");

    fun next(): GridMode {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

enum class TimerDuration(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    THREE_SEC(3, "3s"),
    FIVE_SEC(5, "5s"),
    TEN_SEC(10, "10s");

    fun next(): TimerDuration {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

enum class VideoQualityOption(val label: String, val badge: String) {
    HD("HD 720p", "HD"),
    FHD("Full HD 1080p", "FHD"),
    UHD("4K UHD", "4K")
}

/**
 * Immutable configuration snapshot that drives CameraX use-case binding.
 */
data class CameraSessionConfig(
    val captureMode: CaptureMode = CaptureMode.PHOTO,
    val lensFacing: LensFacing = LensFacing.BACK,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    val videoQuality: VideoQualityOption = VideoQualityOption.FHD
)
