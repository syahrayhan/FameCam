package com.example.famecam.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.example.famecam.domain.model.DeviceOrientation
import com.example.famecam.domain.repository.SensorLevelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Virtual horizon backed by `TYPE_ROTATION_VECTOR` (fused, low drift) with an accelerometer
 * fallback. Values are low-pass smoothed. No-ops gracefully when no sensor exists (emulators).
 *
 * Conventions (portrait-locked activity):
 * - roll: rotation around the screen normal; 0° when the phone is held upright and level.
 * - pitch: forward/back tilt; 0° upright, ±90° when lying flat.
 * - isFlat: device lying (nearly) face-up/down, used for the flat-lay level.
 */
class OrientationSensorManager(context: Context) : SensorLevelProvider, SensorEventListener {

    private val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    override val isAvailable: Boolean
        get() = sensorManager != null && (rotationSensor != null || accelerometer != null)

    private val _orientation = MutableStateFlow(DeviceOrientation())
    override val orientation: StateFlow<DeviceOrientation> = _orientation.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val gravity = FloatArray(3)
    private var hasGravity = false
    private var smoothedRoll = 0f
    private var smoothedPitch = 0f
    private var hasSample = false
    private var started = false

    override fun start() {
        if (started) return
        val manager = sensorManager ?: return
        val sensor = rotationSensor ?: accelerometer ?: return
        started = runCatching {
            manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
    }

    override fun stop() {
        if (!started) return
        runCatching { sensorManager?.unregisterListener(this) }
        started = false
        hasSample = false
        hasGravity = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        // Gravity vector in device coordinates (x right, y up, z out of screen), unit-ish.
        val gx: Float
        val gy: Float
        val gz: Float
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                runCatching { SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values) }
                    .onFailure { return }
                // Third row of R maps world Z (up) into device coords.
                gx = rotationMatrix[6]
                gy = rotationMatrix[7]
                gz = rotationMatrix[8]
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (!hasGravity) {
                    event.values.copyInto(gravity, endIndex = 3)
                    hasGravity = true
                } else {
                    for (i in 0 until 3) gravity[i] = gravity[i] + ACCEL_ALPHA * (event.values[i] - gravity[i])
                }
                val norm = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2])
                if (norm < 0.1f) return
                gx = gravity[0] / norm
                gy = gravity[1] / norm
                gz = gravity[2] / norm
            }
            else -> return
        }

        val rollDeg = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
        val pitchDeg = Math.toDegrees(atan2(gz.toDouble(), sqrt((gx * gx + gy * gy).toDouble()))).toFloat()
        if (!rollDeg.isFinite() || !pitchDeg.isFinite()) return
        val isFlat = abs(gz) > FLAT_THRESHOLD

        if (!hasSample) {
            smoothedRoll = rollDeg
            smoothedPitch = pitchDeg
            hasSample = true
        } else {
            smoothedRoll = smoothAngle(smoothedRoll, rollDeg)
            smoothedPitch += SMOOTHING * (pitchDeg - smoothedPitch)
        }

        _orientation.value = DeviceOrientation(
            rollDegrees = normalize(smoothedRoll),
            pitchDegrees = smoothedPitch,
            isFlat = isFlat
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** Low-pass across the ±180° wrap. */
    private fun smoothAngle(current: Float, target: Float): Float {
        var delta = target - current
        while (delta > 180f) delta -= 360f
        while (delta < -180f) delta += 360f
        return current + SMOOTHING * delta
    }

    private fun normalize(angle: Float): Float {
        var a = angle
        while (a > 180f) a -= 360f
        while (a < -180f) a += 360f
        return a
    }

    private companion object {
        const val SMOOTHING = 0.18f
        const val ACCEL_ALPHA = 0.25f
        /** |gz| > cos(25°) ⇒ within 25° of lying flat. */
        const val FLAT_THRESHOLD = 0.906f
    }
}
