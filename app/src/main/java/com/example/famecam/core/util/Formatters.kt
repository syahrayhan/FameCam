package com.example.famecam.core.util

import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.FilmRecipe
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure formatting utilities for camera telemetry (zoom, recording timer, exposure).
 */
object Formatters {

    /**
     * Formats a zoom ratio cleanly for camera UI pills:
     * - 0.5f -> "0.5x"
     * - 1.0f -> "1x"
     * - 2.0f -> "2x"
     * - 1.34f -> "1.3x"
     */
    fun formatZoomRatio(ratio: Float): String {
        val roundedTenth = (ratio * 10f).roundToInt() / 10f
        val isWhole = abs(roundedTenth - roundedTenth.roundToInt()) < 0.05f
        return if (isWhole) {
            "${roundedTenth.roundToInt()}x"
        } else {
            String.format(Locale.US, "%.1fx", roundedTenth)
        }
    }

    /**
     * Formats elapsed milliseconds as MM:SS or HH:MM:SS for video recording HUD.
     */
    fun formatRecordingDuration(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L)) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Formats exposure compensation in EV units (e.g., "+1.0 EV", "0.0 EV", "-0.7 EV").
     */
    fun formatExposureEv(index: Int, stepEv: Float): String {
        val ev = index * stepEv
        val sign = if (ev > 0.001f) "+" else ""
        return String.format(Locale.US, "%s%.1f EV", sign, ev)
    }

    /** Prototype `signed(n)`: "+12", "+0", "-4". */
    fun signed(value: Int): String = if (value >= 0) "+$value" else value.toString()

    /**
     * Compact one-line recipe summary, e.g. "CC · LUT 78 · Bloom 14 · Grain 24 · Fade 18 · Con +12".
     * Zero-valued optional fields are omitted. [code] defaults to the base film's code.
     */
    fun recipeSummary(recipe: FilmRecipe?, code: String? = null): String {
        if (recipe == null) return "Film recipe"
        val filmCode = code ?: BuiltInFilmSimulations.byId(recipe.filmId).code
        val parts = buildList {
            add("LUT ${recipe.lut}")
            if (recipe.bloom != 0) add("Bloom ${recipe.bloom}")
            if (recipe.grain != 0) add("Grain ${recipe.grain}")
            if (recipe.fade != 0) add("Fade ${recipe.fade}")
            if (recipe.exposure != 0) add("Exp ${signed(recipe.exposure)}")
            if (recipe.contrast != 0) add("Con ${signed(recipe.contrast)}")
            if (recipe.warmth != 0) add("Warm ${signed(recipe.warmth)}")
            if (recipe.saturation != 0) add("Sat ${signed(recipe.saturation)}")
        }
        return filmCode + " · " + parts.joinToString(" · ")
    }

    /** Full list of recipe pills, starting with "<code> <label>" of the base film. */
    fun recipePills(recipe: FilmRecipe, code: String? = null, label: String? = null): List<String> {
        val base = BuiltInFilmSimulations.byId(recipe.filmId)
        return listOf(
            "${code ?: base.code} ${label ?: base.label}",
            "LUT ${recipe.lut}",
            "Bloom ${recipe.bloom}",
            "Grain ${recipe.grain}",
            "Fade ${recipe.fade}",
            "Vig ${recipe.vignette}",
            "Exp ${signed(recipe.exposure)}",
            "Con ${signed(recipe.contrast)}",
            "Warm ${signed(recipe.warmth)}",
            "Sat ${signed(recipe.saturation)}"
        )
    }

    /** "+0.7 EV", "+0.0 EV", "-1.3 EV" (prototype keeps the + sign on zero). */
    fun formatEv(ev: Float): String {
        val rounded = (ev * 10f).roundToInt() / 10f
        val sign = if (rounded >= 0f) "+" else "-"
        return String.format(Locale.US, "%s%.1f EV", sign, abs(rounded))
    }

    /** "35mm" for a lens stop, else the 26mm-equivalent of [zoom] (prototype `getFocalLabel`). */
    fun formatFocalLength(zoom: Float, lensMm: Int? = null): String =
        if (lensMm != null && lensMm > 0) "${lensMm}mm" else "${(zoom * 26f).roundToInt()}mm"

    /** "Just now", "Today · 09:38", "Yesterday · 18:02" or "12 Nov · 09:38". */
    fun formatTimestamp(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = nowMillis - timestampMillis
        if (diff in 0L until 60_000L) return "Just now"
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMillis))
        val then = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val sameYear = then.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && dayDiff == 0 -> "Today · $time"
            sameYear && dayDiff == 1 -> "Yesterday · $time"
            sameYear -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestampMillis)) + " · $time"
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timestampMillis)) + " · $time"
        }
    }
}
