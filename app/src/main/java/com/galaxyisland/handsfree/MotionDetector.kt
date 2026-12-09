package com.galaxyisland.handsfree

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.max

/**
 * Wrist flick and sideways shake, told apart by *direction*, so neither has to wait:
 *
 *  - Flick  = tipping the top edge away from / towards you (rotation around the phone's X axis)
 *             → next / previous, fired on the spot.
 *  - Shake  = moving the phone left-right (sideways acceleration, or twisting around the Y/Z axes),
 *             two quick opposite swings → like.
 *
 * Shared by Instagram Scroller and the live test panel. Sensitivity 0..1: higher = gentler movement.
 */
class MotionDetector(
    private val flickSensitivity: () -> Float,
    private val shakeSensitivity: () -> Float,
    private val onCommand: (HandsFreeCommand, String) -> Unit,
    /** Optional live levels for the calibration meter, each relative to its threshold (1 = triggers). */
    private val onLevels: ((flick: Float, shake: Float) -> Unit)? = null,
) {
    /** Flick rotation speed around X (rad/s). */
    fun flickThreshold() = lerp(6.0f, 2.2f, flickSensitivity())
    /** Sideways acceleration (m/s²) for one shake swing. */
    fun shakeThreshold() = lerp(13f, 4.5f, shakeSensitivity())
    /** Sideways twist speed (rad/s around Y/Z) for one shake swing. */
    private fun twistThreshold() = lerp(7.5f, 3.0f, shakeSensitivity())

    private var flickCooldownUntil = 0L
    private var quietUntil = 0L
    private var lastSideMotion = 0L

    // shake: alternating sideways swings
    private var swingSign = 0
    private var swings = 0
    private var lastSwing = 0L

    private var flickLevel = 0f
    private var shakeLevel = 0f

    fun cancelPending() = Unit // nothing is ever pending now

    private fun swing(sign: Int, now: Long) {
        if (now - lastSwing > 450) { swings = 0; swingSign = 0 }
        if (sign != swingSign) {          // only a change of direction counts
            swings++
            swingSign = sign
            lastSwing = now
        }
        if (swings >= 2) {                // left-right (or right-left) = shake
            swings = 0
            swingSign = 0
            quietUntil = now + 900
            flickCooldownUntil = now + 900
            onCommand(HandsFreeCommand.LIKE, "shake")
        }
    }

    val gyro = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val now = SystemClock.elapsedRealtime()
            val wx = e.values[0]; val wy = e.values[1]; val wz = e.values[2]
            val th = flickThreshold()
            val tw = twistThreshold()
            val side = if (abs(wy) >= abs(wz)) wy else wz
            flickLevel = abs(wx) / th
            shakeLevel = max(shakeLevel * 0.85f, abs(side) / tw)
            onLevels?.invoke(flickLevel, shakeLevel)
            if (now < quietUntil) return

            // Sideways twist (part of a shake)
            if (abs(side) > tw && abs(side) > abs(wx)) {
                lastSideMotion = now
                swing(if (side > 0) 1 else -1, now)
                return
            }
            if (abs(side) > tw * 0.6f) lastSideMotion = now

            // Flick: clearly around X and not in the middle of a sideways shake.
            if (now >= flickCooldownUntil && now - lastSideMotion > 180 &&
                abs(wx) > th && abs(wx) > 1.5f * max(abs(wy), abs(wz))
            ) {
                flickCooldownUntil = now + 600
                onCommand(if (wx < 0) HandsFreeCommand.NEXT else HandsFreeCommand.PREVIOUS, "wrist flick")
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    val accel = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            // X = the phone's left-right axis. (Held upright, gravity is mostly on Y, so even the
            // raw accelerometer's X is a good sideways signal.)
            val ax = e.values[0]
            val ay = e.values[1]; val az = e.values[2]
            val th = shakeThreshold()
            val linY = if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) ay else 0f
            shakeLevel = max(shakeLevel * 0.85f, abs(ax) / th)
            onLevels?.invoke(flickLevel, shakeLevel)
            val now = SystemClock.elapsedRealtime()
            if (now < quietUntil) return
            if (abs(ax) > th * 0.6f) lastSideMotion = now
            if (abs(ax) > th && abs(ax) > abs(linY) && abs(ax) > abs(az) * 0.8f) {
                swing(if (ax > 0) 1 else -1, now)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
}
