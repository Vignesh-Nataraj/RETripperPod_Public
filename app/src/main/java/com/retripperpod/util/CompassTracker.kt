package com.retripperpod.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Rotation-vector heading in degrees clockwise from magnetic north. */
class CompassTracker private constructor(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sensors.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val rotation = FloatArray(9)
    private val orientation = FloatArray(3)
    private val mutableHeading = MutableStateFlow<Float?>(null)
    val heading: StateFlow<Float?> = mutableHeading
    val available: Boolean get() = sensor != null
    private var users = 0
    private var lastUpdate = 0L

    // Acquire and release on the main thread.
    fun acquire() {
        users++
        if (users == 1 && sensor != null) sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }
    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) {
            sensors.unregisterListener(this)
            mutableHeading.value = null
        }
    }
    override fun onSensorChanged(event: SensorEvent) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastUpdate < 500) return
        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        SensorManager.getOrientation(rotation, orientation)
        val degrees = (Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f
        val old = mutableHeading.value
        if (old == null || kotlin.math.abs(((degrees - old + 540f) % 360f) - 180f) >= 1f) {
            lastUpdate = now
            mutableHeading.value = degrees
        }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    companion object {
        @Volatile private var instance: CompassTracker? = null
        fun get(context: Context): CompassTracker = instance ?: synchronized(this) {
            instance ?: CompassTracker(context.applicationContext).also { instance = it }
        }
        fun direction(degrees: Float): String {
            val directions = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
            return directions[(((degrees + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)]
        }
    }
}
