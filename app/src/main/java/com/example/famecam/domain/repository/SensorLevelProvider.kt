package com.example.famecam.domain.repository

import com.example.famecam.domain.model.DeviceOrientation
import kotlinx.coroutines.flow.StateFlow

/** Virtual horizon / spirit-level source. */
interface SensorLevelProvider {
    val orientation: StateFlow<DeviceOrientation>
    fun start()
    fun stop()
}
