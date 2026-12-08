package com.galaxyisland.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Optional real spectrum from the global audio output mix (audio session 0).
 * Needs RECORD_AUDIO. Some devices/OS versions refuse session 0; then [available] stays false and
 * the island falls back to its tempo animation.
 */
class AudioVisualizer(private val context: Context) {
    private var visualizer: Visualizer? = null
    private val _bands = MutableStateFlow(FloatArray(BANDS))
    val bands: StateFlow<FloatArray> = _bands
    val available = MutableStateFlow(false)

    fun hasPermission() =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (visualizer != null || !hasPermission()) return
        try {
            val v = Visualizer(0)
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(128)
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, rate: Int) {}
                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, rate: Int) {
                    if (fft != null) _bands.value = toBands(fft)
                }
            }, (Visualizer.getMaxCaptureRate() / 2).coerceAtMost(20_000), false, true)
            v.enabled = true
            visualizer = v
            available.value = true
        } catch (_: Throwable) {
            available.value = false
            stop()
        }
    }

    fun stop() {
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        visualizer = null
        available.value = false
        _bands.value = FloatArray(BANDS)
    }

    private fun toBands(fft: ByteArray): FloatArray {
        val n = fft.size / 2
        val out = FloatArray(BANDS)
        // Logarithmic band edges so bass, mids and highs each get a bar.
        val edges = intArrayOf(1, 3, 7, 16, 40, n.coerceAtLeast(41))
        for (b in 0 until BANDS) {
            var sum = 0.0
            var count = 0
            for (k in edges[b] until edges[b + 1].coerceAtMost(n)) {
                sum += hypot(fft[2 * k].toDouble(), fft[2 * k + 1].toDouble())
                count++
            }
            val mag = if (count == 0) 0.0 else sum / count
            out[b] = (ln(1 + mag) / ln(1 + 90.0)).toFloat().coerceIn(0f, 1f)
        }
        return out
    }

    companion object { const val BANDS = 5 }
}
