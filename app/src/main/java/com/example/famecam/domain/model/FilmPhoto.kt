package com.example.famecam.domain.model

/**
 * A captured, graded film photo in the Film Roll.
 *
 * - [renderedUri]: MediaStore content URI of the graded JPEG.
 * - [originalPath]: absolute path to the ungraded original kept for non-destructive re-rendering.
 */
data class FilmPhoto(
    val id: String,
    val title: String,
    val renderedUri: String,
    val originalPath: String?,
    val width: Int,
    val height: Int,
    val mode: FilmCaptureMode,
    val filmId: String,
    val presetId: String?,
    val code: String,
    val recipe: FilmRecipe,
    val optics: OpticalGlass,
    val lensLabel: String,
    val aperture: String,
    val shutter: String,
    val iso: String,
    val wbKelvin: Int,
    val ev: Float,
    val afMode: AfMode,
    val focusPeaking: Int,
    val metering: MeteringMode,
    val guide: CompositionGuide,
    val aspect: FilmAspectRatio,
    val format: CaptureFormat,
    val favorite: Boolean,
    val timestampMillis: Long,
    val aebBracketEv: Float? = null
)

/**
 * Shooting metadata supplied by the UI at capture time and stamped onto the resulting [FilmPhoto].
 */
data class FilmCaptureMetadata(
    val title: String? = null,
    val filmId: String,
    val presetId: String?,
    val code: String,
    val lensLabel: String,
    val shutter: String,
    val iso: String,
    val wbKelvin: Int,
    val ev: Float,
    val afMode: AfMode,
    val focusPeaking: Int,
    val metering: MeteringMode,
    val guide: CompositionGuide,
    val format: CaptureFormat,
    val aebBracketEv: Float? = null
)
