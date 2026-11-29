package com.example.famecam.domain.repository

import com.example.famecam.domain.model.CameraSettings
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: StateFlow<CameraSettings>
    fun updateSettings(transform: (CameraSettings) -> CameraSettings)
}
