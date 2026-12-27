package com.example.sip

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs

/**
 * Detects a deliberate face-down flip using the device accelerometer while ringing
 * and triggers a one-shot silence callback (without declining the call).
 */
class FlipToSilenceDetector(context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var activeListener: SensorEventListener? = null

    fun start(onFlippedFaceDown: () -> Unit) {
        stop()
        val sm = sensorManager ?: return
        val sensor = accelerometer ?: return

        val listener = object : SensorEventListener {
            private var sawNotFaceDown = false
            private var triggered = false

            override fun onSensorChanged(event: SensorEvent) {
                if (triggered || event.values.size < 3) return
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                if (z > -2.5f) {
                    sawNotFaceDown = true
                }
                val isFaceDownFlat = z < -7.5f && abs(x) < 4.5f && abs(y) < 4.5f
                if (sawNotFaceDown && isFaceDownFlat) {
                    triggered = true
                    stop()
                    onFlippedFaceDown()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        activeListener = listener
        runCatching {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        val listener = activeListener ?: return
        activeListener = null
        runCatching { sensorManager?.unregisterListener(listener) }
    }
}
