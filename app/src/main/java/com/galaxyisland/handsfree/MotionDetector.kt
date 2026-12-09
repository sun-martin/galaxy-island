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
 * Wrist-flick and shake recognition, shared by Instagram Scroller and the live test panel.
 *
 * A *flick* is one quick tilt that then settles. A *shake* is fast back-and-forth movement.
 * Both start the same way, so a flick is only accepted after a short look-ahead window shows the
 * movement stopped; if it keeps oscillating it is treated as a shake (like) instead.
 *
 * Sensitivity 0..1: higher = reacts to gentler movement.
 */
class MotionDetector(
    private val flickSensitivity: () -> Float,
    private val shakeSensitivity: () -> Float,
    private val onCommand: (HandsFreeCommand, String) -> Unit,
    /** Optional live levels for the calibration meter, each relative to its threshold (1 = triggers). */
    private val onLevels: ((flick: Float, shake: Float) -> Unit)? = null,
) {
    private val main = Handler(Looper.getMainLooper())

    fun flickThreshold() = lerp(6.5f, 2.4f, flickSensitivity())
    /** Linear acceleration (m/s², gravity removed) counted as a shake jolt. */
    fun shakeThreshold() = lerp(17f, 7f, shakeSensitivity())
    /** Rotation speed (rad/s) counted as one swing of a shake. */
    private fun shakeSwing() = lerp(8.5f, 3.6f, shakeSensitivity())

    // ---- state
    private var quietUntil = 0L            // after a like, ignore everything briefly
    private var flickCooldownUntil = 0L
    private var pendingCmd: HandsFreeCommand? = null
    private var pendingAt = 0L
    private var activeSamples = 0          // movement samples inside the look-ahead window
    private var windowSign = 0
    private var reversalsInWindow = 0

    // gyro-swing shake detection
    private var swingAxis = -1
    private var swingSign = 0
    private var swingCount = 0
    private var swingStart = 0L
    private var lastSwingAt = 0L

    // accelerometer jolt shake detection
    private var lastPeak = 0L
    private var peaks = 0

    private var flickLevel = 0f
    private var shakeLevel = 0f

    private val decideFlick = Runnable {
        val cmd = pendingCmd ?: return@Runnable
        pendingCmd = null
        // Jolting, or swinging back and forth more than once: that was the start of a shake.
        // (A normal flick-and-return is a single reversal and passes.)
        if (activeSamples >= 4 || reversalsInWindow >= 2) {
            // Clearly shaking but the shake detectors haven't fired yet: it's a like.
            like(SystemClock.elapsedRealtime())
            return@Runnable
        }
        flickCooldownUntil = SystemClock.elapsedRealtime() + 700
        onCommand(cmd, "wrist flick")
    }

    fun cancelPending() {
        main.removeCallbacks(decideFlick)
        pendingCmd = null
    }

    private fun like(now: Long) {
        cancelPending()
        swingCount = 0
        peaks = 0
        quietUntil = now + 1300
        flickCooldownUntil = now + 1300
        onCommand(HandsFreeCommand.LIKE, "shake")
    }

    val gyro = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val now = SystemClock.elapsedRealtime()
            val wx = e.values[0]; val wy = e.values[1]; val wz = e.values[2]
            val mag = sqrt(wx * wx + wy * wy + wz * wz)
            val th = flickThreshold()
            val swing = shakeSwing()
            flickLevel = abs(wx) / th
            shakeLevel = maxOf(shakeLevel * 0.9f, mag / swing * 0.9f)
            onLevels?.invoke(flickLevel, shakeLevel)
            if (now < quietUntil) return

            // --- look-ahead: count direction changes while a flick is pending
            if (pendingCmd != null) {
                val d = if (abs(wx) >= abs(wz)) wx else wz
                if (abs(d) > th * 0.8f) {
                    val sgn = if (d > 0) 1 else -1
                    if (windowSign != 0 && sgn != windowSign) reversalsInWindow++
                    windowSign = sgn
                }
            }

            // --- shake as back-and-forth swings on the dominant axis
            val axis = when { abs(wx) >= abs(wy) && abs(wx) >= abs(wz) -> 0; abs(wy) >= abs(wz) -> 1; else -> 2 }
            val v = e.values[axis]
            if (abs(v) > swing) {
                val sign = if (v > 0) 1 else -1
                if (now - lastSwingAt > 450) { swingCount = 0; swingSign = 0; swingStart = now }
                if (swingSign != 0 && sign != swingSign && (axis == swingAxis || swingAxis == -1)) {
                    swingCount++
                }
                swingAxis = axis
                swingSign = sign
                lastSwingAt = now
                // three direction changes within ~0.9 s = shake
                if (swingCount >= 3 && now - swingStart < 900) { like(now); return }
            }

            // --- flick candidate (top edge away = next, towards you = previous)
            if (pendingCmd == null && now >= flickCooldownUntil) {
                val cmd = when {
                    wx < -th -> HandsFreeCommand.NEXT
                    wx > th -> HandsFreeCommand.PREVIOUS
                    else -> null
                }
                if (cmd != null) {
                    pendingCmd = cmd
                    pendingAt = now
                    activeSamples = 0
                    reversalsInWindow = 0
                    windowSign = if (cmd == HandsFreeCommand.NEXT) -1 else 1
                    main.postDelayed(decideFlick, LOOK_AHEAD_MS)
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    val accel = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
            val g = sqrt(x * x + y * y + z * z)
            val lin = if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) g else abs(g - 9.81f)
            val th = shakeThreshold()
            shakeLevel = maxOf(shakeLevel, lin / th)
            onLevels?.invoke(flickLevel, shakeLevel)
            val now = SystemClock.elapsedRealtime()
            if (now < quietUntil) return
            if (pendingCmd != null && lin > th * 0.6f) activeSamples += 2 // jolting = not a clean flick
            if (lin < th) return
            if (now - lastPeak < 110) return // same jolt
            peaks = if (now - lastPeak < 650) peaks + 1 else 1
            lastPeak = now
            if (peaks >= 2) like(now)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)

    companion object {
        /** How long a flick is watched before it scrolls. */
        const val LOOK_AHEAD_MS = 360L
    }
}
