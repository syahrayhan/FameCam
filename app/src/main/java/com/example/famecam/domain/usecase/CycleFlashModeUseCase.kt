package com.example.famecam.domain.usecase

import com.example.famecam.domain.model.CaptureMode
import com.example.famecam.domain.model.FlashMode

/**
 * Cycles flash mode cleanly depending on capture mode:
 * - In PHOTO mode: OFF -> AUTO -> ON -> OFF
 * - In VIDEO mode (torch): OFF -> ON -> OFF (AUTO torch is not applicable)
 */
class CycleFlashModeUseCase {

    operator fun invoke(current: FlashMode, captureMode: CaptureMode, hasFlashUnit: Boolean): FlashMode {
        if (!hasFlashUnit) return FlashMode.OFF
        return when (captureMode) {
            CaptureMode.PHOTO -> when (current) {
                FlashMode.OFF -> FlashMode.AUTO
                FlashMode.AUTO -> FlashMode.ON
                FlashMode.ON -> FlashMode.OFF
            }
            CaptureMode.VIDEO -> when (current) {
                FlashMode.OFF -> FlashMode.ON
                FlashMode.AUTO, FlashMode.ON -> FlashMode.OFF
            }
        }
    }
}
