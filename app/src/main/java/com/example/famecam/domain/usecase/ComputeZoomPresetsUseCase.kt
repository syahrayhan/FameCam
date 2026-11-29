package com.example.famecam.domain.usecase

import kotlin.math.abs

/**
 * Computes clean, ergonomic zoom preset pills (e.g., 0.5x, 1x, 2x, 5x)
 * tailored to the active camera sensor's hardware [minZoom] and [maxZoom].
 */
class ComputeZoomPresetsUseCase {

    operator fun invoke(minZoom: Float, maxZoom: Float): List<Float> {
        val safeMin = minZoom.coerceAtLeast(0.1f)
        val safeMax = maxZoom.coerceAtLeast(safeMin)
        val presets = mutableListOf<Float>()

        // Ultra-wide lens support (typically 0.5x or 0.6x)
        if (safeMin < 0.95f) {
            presets += (safeMin * 10f).toInt() / 10f
        }

        // Standard 1x lens
        if (1f in safeMin..safeMax) {
            presets += 1f
        } else if (presets.isEmpty()) {
            presets += safeMin
        }

        // Telephoto / digital steps
        val candidates = listOf(2f, 3f, 5f)
        for (candidate in candidates) {
            if (candidate <= safeMax + 0.05f && presets.size < 4) {
                if (presets.none { abs(it - candidate) < 0.15f }) {
                    presets += candidate
                }
            }
        }

        return presets.distinct().sorted()
    }
}
