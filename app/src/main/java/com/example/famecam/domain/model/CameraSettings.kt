package com.example.famecam.domain.model

enum class CaptureFormat(val label: String) {
    JPEG_HEIF("JPEG / HEIF"),
    RAW_DNG("RAW (DNG)"),
    JPEG("JPEG"),
    RAW_PLUS_JPEG("RAW + JPEG");

    companion object {
        fun fromName(name: String?): CaptureFormat = entries.firstOrNull { it.name == name } ?: JPEG_HEIF
    }
}

enum class VolumeKeyAction(val label: String) {
    SHUTTER("Shutter"),
    ZOOM("Zoom");

    companion object {
        fun fromName(name: String?): VolumeKeyAction = entries.firstOrNull { it.name == name } ?: SHUTTER
    }
}

/** Persistent app-level camera preferences. */
data class CameraSettings(
    val grid: GridMode = GridMode.RULE_OF_THIRDS,
    val horizon: Boolean = true,
    val histogram: Boolean = false,
    val defaultOptics: OpticalGlass = OpticalGlass.CLEAN,
    val captureFormat: CaptureFormat = CaptureFormat.JPEG_HEIF,
    val ultraHdr: Boolean = true,
    val topShot: Boolean = true,
    val volumeKeyAction: VolumeKeyAction = VolumeKeyAction.SHUTTER,
    val shutterSound: Boolean = true,
    val locationTagging: Boolean = true,
    val preserveSettings: Boolean = true,
    val haptics: Boolean = true
)
