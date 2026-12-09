package com.galaxyisland.handsfree

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Wrist-flick and shake recognition, shared by Instagram Scroller and the live test panel in
 * settings so what you calibrate is exactly what runs.
 *
 * Sensitivity 0..1: higher = reacts to gentler movement.
 */
class MotionDetector(
    private val flickSensitivity: () -> Float,
    private val shakeSensitivity: () -> Float,
    private val onCommand: (HandsFreeCommand, String) -> Unit,
    /** Optional live levels for the calibration meter, each 0..1+ relative to its threshold. */
    private val onLevels: ((flick: Float, shake: Float) -> Unit)? = null,
) {
    private val main = Handler(Looper.getMainLooper())
    private var flickArmedAt = 0L
    private var shakeQuietUntil = 0L
    private var lastPeak = 0L
    private var peaks = 0
    private var pendingCmd = HandsFreeCommand.NEXT
    private val pendingFlick = Runnable { onCommand(pendingCmd, "wrist flick") }
    private var lastFlickLevel = 0f
    private var lastShakeLevel = 0f

    fun flickThreshold() = lerp(6.5f, 2.4f, flickSensitivity())
    fun shakeThreshold() = lerp(17f, 7f, shakeSensitivity())

    fun cancelPending() = main.removeCallbacks(pendingFlick)

    val gyro = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            // values[0] = rotation rate around the phone's X axis (rad/s); top edge away = negative.
            val wx = e.values[0]
            val th = flickThreshold()
            lastFlickLevel = abs(wx) / th
            onLevels?.invoke(lastFlickLevel, lastShakeLevel)
            val now = SystemClock.elapsedRealtime()
            if (now - flickArmedAt < 900 || now < shakeQuietUntil) return
            val cmd = when {
                wx < -th -> HandsFreeCommand.NEXT
                wx > th -> HandsFreeCommand.PREVIOUS
                else -> return
            }
            flickArmedAt = now
            // Wait briefly: if this jolt starts a shake, the shake (like) wins.
            main.removeCallbacks(pendingFlick)
            pendingCmd = cmd
            main.postDelayed(pendingFlick, 220)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    val accel = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
            val g = sqrt(x * x + y * y + z * z)
            val lin = if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) g else abs(g - 9.81f)
            val th = shakeThreshold()
            lastShakeLevel = lin / th
            onLevels?.invoke(lastFlickLevel, lastShakeLevel)
            if (lin < th) return
            val now = SystemClock.elapsedRealtime()
            main.removeCallbacks(pendingFlick) // it was a shake, not a flick
            if (now - lastPeak < 120) return    // same jolt
            peaks = if (now - lastPeak < 700) peaks + 1 else 1
            lastPeak = now
            if (peaks >= 2) {
                peaks = 0
                shakeQuietUntil = now + 1200
                onCommand(HandsFreeCommand.LIKE, "shake")
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
}
