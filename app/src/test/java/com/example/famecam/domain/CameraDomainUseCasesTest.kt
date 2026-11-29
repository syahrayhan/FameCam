package com.example.famecam.domain

import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.FlashMode
import com.example.famecam.domain.usecase.ComputeZoomPresetsUseCase
import com.example.famecam.domain.usecase.CycleFlashModeUseCase
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraDomainUseCasesTest {

    private val computeZoomPresets = ComputeZoomPresetsUseCase()
    private val cycleFlashMode = CycleFlashModeUseCase()

    @Test
    fun `computeZoomPresets produces ultrawide 1x 2x 3x for wide-range camera`() {
        val presets = computeZoomPresets(minZoom = 0.5f, maxZoom = 10f)
        assertEquals(listOf(0.5f, 1f, 2f, 3f), presets)
    }

    @Test
    fun `computeZoomPresets produces 1x 2x for limited digital zoom camera`() {
        val presets = computeZoomPresets(minZoom = 1f, maxZoom = 2.5f)
        assertEquals(listOf(1f, 2f), presets)
    }

    @Test
    fun `computeZoomPresets handles single focal length camera`() {
        val presets = computeZoomPresets(minZoom = 1f, maxZoom = 1f)
        assertEquals(listOf(1f), presets)
    }

    @Test
    fun `cycleFlashMode cycles OFF to AUTO to ON to OFF in PHOTO mode`() {
        assertEquals(FlashMode.AUTO, cycleFlashMode(FlashMode.OFF, CaptureMode.PHOTO, hasFlashUnit = true))
        assertEquals(FlashMode.ON, cycleFlashMode(FlashMode.AUTO, CaptureMode.PHOTO, hasFlashUnit = true))
        assertEquals(FlashMode.OFF, cycleFlashMode(FlashMode.ON, CaptureMode.PHOTO, hasFlashUnit = true))
    }

    @Test
    fun `cycleFlashMode cycles OFF to ON to OFF in VIDEO mode`() {
        assertEquals(FlashMode.ON, cycleFlashMode(FlashMode.OFF, CaptureMode.VIDEO, hasFlashUnit = true))
        assertEquals(FlashMode.OFF, cycleFlashMode(FlashMode.ON, CaptureMode.VIDEO, hasFlashUnit = true))
    }

    @Test
    fun `cycleFlashMode returns OFF when hardware has no flash unit`() {
        assertEquals(FlashMode.OFF, cycleFlashMode(FlashMode.OFF, CaptureMode.PHOTO, hasFlashUnit = false))
    }

    @Test
    fun `formatters format zoom duration and exposure cleanly`() {
        assertEquals("0.5x", Formatters.formatZoomRatio(0.5f))
        assertEquals("1x", Formatters.formatZoomRatio(1.0f))
        assertEquals("2.4x", Formatters.formatZoomRatio(2.38f))
        assertEquals("00:05", Formatters.formatRecordingDuration(5_000L))
        assertEquals("01:02:03", Formatters.formatRecordingDuration(3_723_000L))
        assertEquals("+1.0 EV", Formatters.formatExposureEv(2, 0.5f))
        assertEquals("-0.5 EV", Formatters.formatExposureEv(-1, 0.5f))
    }
}
