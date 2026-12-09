package com.galaxyisland.handsfree

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.galaxyisland.IslandApp
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.settings.Feature
import java.util.Locale

enum class HandsFreeCommand(val label: String) {
    NEXT("Next"), PREVIOUS("Back"), LIKE("Like"), PAUSE("Pause / play")
}

/**
 * Hands-free control for feed apps (Instagram, TikTok, YouTube Shorts).
 *
 * Every action is triggered by the user — a spoken command, a wrist flick or a hand wave — and
 * performed as a single swipe or tap gesture through the accessibility service. Nothing is
 * automated: the app never likes, follows or scrolls on its own.
 */
class HandsFreeController(private val service: AccessibilityService) {
    private val app = IslandApp.instance
    private val main = Handler(Looper.getMainLooper())
    private val sensors = service.getSystemService(SensorManager::class.java)
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var currentApp: String? = null
    private var lastAction = 0L
    private var listening = false
    private val audio = service.getSystemService(AudioManager::class.java)
    /** True when the phone's silent on-device recogniser is in use (no beeps, no restarts). */
    private var onDevice = false
    private var onDeviceFailed = false
    private val mutedStreams = mutableListOf<Int>()

    val isRunning get() = running

    /** Called on every foreground-app change. */
    fun onForegroundApp(pkg: String) {
        if (pkg in IGNORED || pkg == service.packageName || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        val cfg = app.settings.current
        val wanted = cfg.handsFree && pkg in cfg.handsFreeApps
        when {
            wanted && !running -> start(pkg)
            !wanted && running -> stop()
            wanted -> currentApp = pkg
        }
    }

    fun stop() {
        if (!running) return
        running = false
        currentApp = null
        main.removeCallbacksAndMessages(null)
        stopVoice()
        unmuteBeep()
        runCatching { sensors?.unregisterListener(motionListener) }
        runCatching { sensors?.unregisterListener(shakeListener) }
        runCatching { sensors?.unregisterListener(proximityListener) }
        HandsFreeService.stop(service)
        app.handsFreeActive.value = false
    }

    private fun start(pkg: String) {
        running = true
        currentApp = pkg
        app.handsFreeActive.value = true
        val cfg = app.settings.current
        // A foreground service keeps sensors and the microphone available while another app is in front.
        val fgs = HandsFreeService.start(service, voice = cfg.handsFreeVoice && hasMic())
        val parts = mutableListOf<String>()
        if (cfg.handsFreeMotion) {
            val gyro = sensors?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            if (gyro != null) {
                sensors?.registerListener(motionListener, gyro, SensorManager.SENSOR_DELAY_GAME)
                parts += "flick"
            }
        }
        if (cfg.handsFreeShake) {
            val acc = sensors?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
                ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (acc != null) {
                sensors?.registerListener(shakeListener, acc, SensorManager.SENSOR_DELAY_GAME)
                parts += "shake"
            }
        }
        if (cfg.handsFreeWave) {
            val prox = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            if (prox != null) {
                sensors?.registerListener(proximityListener, prox, SensorManager.SENSOR_DELAY_NORMAL)
                parts += "wave"
            }
        }
        if (cfg.handsFreeVoice) {
            if (!hasMic()) {
                feedback("Voice needs the microphone permission", "Open Galaxy Island → Instagram Scroller")
            } else if (!SpeechRecognizer.isRecognitionAvailable(service)) {
                feedback("Voice unavailable", "No speech recognition app on this phone")
            } else {
                parts += "voice"
                startVoice()
            }
        }
        val how = if (parts.isEmpty()) "nothing enabled" else parts.joinToString(" · ")
        feedback("Instagram Scroller on", if (fgs) how else "$how (limited in background)")
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ actions

    fun perform(cmd: HandsFreeCommand, source: String) {
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAction < 650) return // one command at a time
        lastAction = now
        val m = service.resources.displayMetrics
        val w = m.widthPixels.toFloat()
        val h = m.heightPixels.toFloat()
        val ok = when (cmd) {
            HandsFreeCommand.NEXT -> service.dispatchGesture(swipe(w / 2, h * 0.72f, w / 2, h * 0.26f), null, null)
            HandsFreeCommand.PREVIOUS -> service.dispatchGesture(swipe(w / 2, h * 0.28f, w / 2, h * 0.74f), null, null)
            HandsFreeCommand.PAUSE -> service.dispatchGesture(tap(w / 2, h * 0.45f), null, null)
            HandsFreeCommand.LIKE -> doubleTap(w / 2, h * 0.45f) // double-tap = like the post you're viewing
        }
        if (ok) feedback(cmd.label, source)
        else feedback("Gesture blocked", "Turn the Galaxy Island accessibility service off and on")
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): GestureDescription {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 230)).build()
    }

    private fun tap(x: Float, y: Float): GestureDescription {
        val p = Path().apply { moveTo(x, y) }
        return GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 55)).build()
    }

    /**
     * Two separate taps, the second sent as soon as the first has been delivered. Packing both into
     * one GestureDescription is merged into a single tap on some devices, which pauses instead of liking.
     */
    private fun doubleTap(x: Float, y: Float): Boolean {
        val second = Runnable { service.dispatchGesture(tap(x, y + 2f), null, null) }
        return service.dispatchGesture(tap(x, y), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { main.postDelayed(second, 45) }
            override fun onCancelled(gestureDescription: GestureDescription?) { main.postDelayed(second, 45) }
        }, main)
    }

    private fun feedback(title: String, subtitle: String) {
        app.hub.flash(
            StatusAlert(StatusKind.HANDSFREE, title, subtitle, feature = Feature.HANDSFREE, key = "status:HANDSFREE"),
            1400,
        )
    }

    // ------------------------------------------------------------------ motion

    private var flickArmedAt = 0L
    private val motionListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            // values[0] = rotation rate around the phone's X axis (rad/s).
            // Top edge tipping away from you is a negative rate.
            val wx = e.values[0]
            val now = SystemClock.elapsedRealtime()
            if (now - flickArmedAt < 900 || now < shakeQuietUntil) return
            val cmd = when {
                wx < -FLICK -> HandsFreeCommand.NEXT
                wx > FLICK -> HandsFreeCommand.PREVIOUS
                else -> return
            }
            flickArmedAt = now
            // Wait a moment: if this jolt is the start of a shake, the shake (like) wins.
            main.removeCallbacks(pendingFlick)
            pendingFlickCmd = cmd
            main.postDelayed(pendingFlick, 220)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var pendingFlickCmd = HandsFreeCommand.NEXT
    private val pendingFlick = Runnable { perform(pendingFlickCmd, "wrist flick") }

    // Shake = two strong jolts within 0.7 s (gravity removed). Likes the reel you're watching.
    private var shakeQuietUntil = 0L
    private var lastPeak = 0L
    private var peaks = 0
    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
            val g = kotlin.math.sqrt(x * x + y * y + z * z)
            val lin = if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) g else kotlin.math.abs(g - 9.81f)
            if (lin < SHAKE) return
            val now = SystemClock.elapsedRealtime()
            main.removeCallbacks(pendingFlick) // it was a shake, not a flick
            if (now - lastPeak < 120) return    // same jolt
            peaks = if (now - lastPeak < 700) peaks + 1 else 1
            lastPeak = now
            if (peaks >= 2) {
                peaks = 0
                shakeQuietUntil = now + 1200
                perform(HandsFreeCommand.LIKE, "shake")
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var nearSince = 0L
    private val proximityListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val max = e.sensor.maximumRange
            val near = e.values[0] < max.coerceAtMost(5f)
            val now = SystemClock.elapsedRealtime()
            if (near) {
                nearSince = now
            } else if (nearSince > 0) {
                val held = now - nearSince
                nearSince = 0
                // A quick wave (not the phone lying face-down or in a pocket).
                if (held in 60..900) perform(HandsFreeCommand.NEXT, "hand wave")
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    // ------------------------------------------------------------------ voice

    private fun startVoice() {
        if (recognizer == null) {
            // Android 13+: the on-device recogniser is silent and can listen continuously in one
            // session, so there is no start beep and no restart every few seconds.
            onDevice = !onDeviceFailed && Build.VERSION.SDK_INT >= 33 &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(service) }.getOrDefault(false)
            recognizer = runCatching {
                if (onDevice && Build.VERSION.SDK_INT >= 33) SpeechRecognizer.createOnDeviceSpeechRecognizer(service)
                else SpeechRecognizer.createSpeechRecognizer(service)
            }.getOrNull()
            recognizer?.setRecognitionListener(voiceListener)
        }
        listen()
    }

    /**
     * The classic recogniser plays a short tone each time it starts listening. Silence the system
     * and notification streams for that moment only; media volume (Instagram's sound) is untouched.
     */
    private fun muteBeep() {
        val am = audio ?: return
        main.removeCallbacks(unmuteRunnable)
        for (s in BEEP_STREAMS) {
            if (s in mutedStreams) continue
            val already = runCatching { am.isStreamMute(s) }.getOrDefault(true)
            if (!already && runCatching { am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0) }.isSuccess) {
                mutedStreams += s
            }
        }
        main.postDelayed(unmuteRunnable, 1200)
    }

    private val unmuteRunnable = Runnable { unmuteBeep() }

    private fun unmuteBeep() {
        val am = audio ?: return
        for (s in mutedStreams) runCatching { am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0) }
        mutedStreams.clear()
    }

    private fun stopVoice() {
        listening = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun listen() {
        if (!running || recognizer == null) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, service.packageName)
            if (onDevice && Build.VERSION.SDK_INT >= 33) {
                // One long session split into segments: no restarts, no tones.
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 30 * 60_000L)
            } else {
                // Longer sessions = fewer restarts.
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 8000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 8000L)
            }
        }
        listening = true
        handledThisUtterance = false
        if (!onDevice) muteBeep()
        runCatching { recognizer?.startListening(i) }
    }

    private fun relisten(delayMs: Long) {
        main.postDelayed({ if (running) listen() }, delayMs)
    }

    private var handledThisUtterance = false

    private fun handleSpeech(texts: List<String>) {
        if (handledThisUtterance) return
        val cmd = texts.firstNotNullOfOrNull { parseCommand(it) } ?: return
        handledThisUtterance = true
        perform(cmd, "voice")
    }

    private val voiceListener = object : RecognitionListener {
        override fun onPartialResults(partial: Bundle?) {
            partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.let(::handleSpeech)
        }

        override fun onResults(results: Bundle?) {
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.let(::handleSpeech)
            relisten(150)
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.let(::handleSpeech)
            handledThisUtterance = false // next segment = next command
        }

        override fun onEndOfSegmentedSession() {
            relisten(150)
        }

        override fun onError(error: Int) {
            if (onDevice && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                    error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
            ) {
                // No on-device model for this language: fall back to the classic recogniser (muted).
                onDeviceFailed = true
                stopVoice()
                startVoice()
                return
            }
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    feedback("Voice blocked", "Allow the microphone for Galaxy Island")
                    stopVoice()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> relisten(1200)
                else -> relisten(250) // no match / timeout: keep listening
            }
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        private const val FLICK = 4.2f
        /** m/s² without gravity (≈ 1.4 g); with a raw accelerometer gravity is included, so it still needs a real shake. */
        private const val SHAKE = 11.5f
        private val BEEP_STREAMS = intArrayOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)
        private val IGNORED = setOf("com.android.systemui", "android", "com.samsung.android.app.cocktailbarservice")

        val SUPPORTED_APPS = linkedMapOf(
            "com.instagram.android" to "Instagram",
            "com.zhiliaoapp.musically" to "TikTok",
            "com.ss.android.ugc.trill" to "TikTok (Asia)",
            "com.google.android.youtube" to "YouTube (Shorts)",
            "com.facebook.katana" to "Facebook (Reels)",
            "com.google.android.apps.youtube.music" to "YouTube Music (Samples)",
            "com.snapchat.android" to "Snapchat (Spotlight)",
            "com.pinterest" to "Pinterest",
            "com.instagram.barcelona" to "Threads",
        )

        /** English + Slovak/Czech keywords. Matches the last word spoken so phrases still work. */
        fun parseCommand(text: String): HandsFreeCommand? {
            val t = " " + text.lowercase(Locale.ROOT).trim() + " "
            fun has(vararg w: String) = w.any { t.contains(" $it ") || t.endsWith(" $it") }
            return when {
                has("next", "down", "skip", "ďalej", "dalej", "ďalšie", "dalsie", "ďalší", "dalsi", "dole", "dolu", "další") -> HandsFreeCommand.NEXT
                has("back", "up", "previous", "späť", "spat", "naspäť", "naspat", "hore", "zpět", "zpet", "predchádzajúce") -> HandsFreeCommand.PREVIOUS
                has("like", "lajk", "páči", "paci", "srdiečko", "srdce", "líbí") -> HandsFreeCommand.LIKE
                has("pause", "play", "stop", "pauza", "stoj", "pusti", "pusť") -> HandsFreeCommand.PAUSE
                else -> null
            }
        }
    }
}
