package com.galaxyisland.model

import android.app.PendingIntent
import android.graphics.Bitmap
import com.galaxyisland.settings.Feature

/** An app-defined media button (e.g. YouTube Music "Like", Spotify "Add to library"). */
data class MediaCustomAction(val action: String, val label: String, val icon: Bitmap?)

/** A button taken from a real notification action. Tapping it fires the app's own PendingIntent. */
data class IslandAction(
    val label: String,
    val intent: PendingIntent?,
    val needsTextInput: Boolean = false,
)

/** Anything the island can show. Higher priority wins the main pill. */
sealed interface LiveActivity {
    val key: String
    val feature: Feature
    val priority: Int
    val packageName: String?
    val contentIntent: PendingIntent?
}

data class MediaActivity(
    val title: String,
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val accentArgb: Int?,
    val isPlaying: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    /** SystemClock.elapsedRealtime() at which [positionMs] was valid. */
    val positionUpdatedAt: Long,
    val speed: Float,
    val appLabel: String,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
    val customActions: List<MediaCustomAction> = emptyList(),
    /** Video app (YouTube, Netflix…): shown with a wide thumbnail and ±10 s controls. */
    val isVideo: Boolean = false,
) : LiveActivity {
    override val key = KEY
    override val feature = Feature.MEDIA
    override val priority = 50

    fun livePosition(nowElapsed: Long): Long {
        if (!isPlaying) return positionMs
        val p = positionMs + ((nowElapsed - positionUpdatedAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }

    companion object { const val KEY = "media" }
}

data class CallActivity(
    override val key: String,
    val caller: String,
    val status: String,
    val isIncoming: Boolean,
    /** Wall-clock start of the call when the app exposes a chronometer, else null. */
    val startedAtWall: Long?,
    val avatar: Bitmap?,
    val appLabel: String,
    val actions: List<IslandAction>,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
) : LiveActivity {
    override val feature = Feature.CALLS
    override val priority = if (isIncoming) 120 else 100
}

data class TimerActivity(
    override val key: String,
    val label: String,
    val countDown: Boolean,
    /** Countdown: wall-clock end time. Stopwatch: wall-clock start time. */
    val anchorWall: Long,
    val totalMs: Long?,
    /** When paused, the value to show (remaining or elapsed). */
    val pausedValueMs: Long?,
    val isOwn: Boolean,
    override val packageName: String?,
    override val contentIntent: PendingIntent?,
    /** Buttons from a clock app's notification (Pause, Lap, Reset…). */
    val actions: List<IslandAction> = emptyList(),
    /** False when the clock app doesn't expose the time; the island then shows "Running". */
    val timeKnown: Boolean = true,
) : LiveActivity {
    override val feature = Feature.TIMER
    override val priority = 70

    fun valueAt(nowWall: Long): Long = pausedValueMs
        ?: if (countDown) (anchorWall - nowWall).coerceAtLeast(0) else (nowWall - anchorWall).coerceAtLeast(0)

    fun fractionAt(nowWall: Long): Float? {
        val total = totalMs ?: return null
        if (total <= 0) return null
        return (valueAt(nowWall).toFloat() / total).coerceIn(0f, 1f)
    }
}

/** Rides, deliveries, sports scores, Android 16 "Live Updates" and other ongoing statuses. */
data class LiveUpdateActivity(
    override val key: String,
    val title: String,
    val text: String,
    /** Short status for the compact island, e.g. "4 min", "Arriving". */
    val chip: String,
    val progress: Float?,
    val icon: android.graphics.Bitmap?,
    val appIcon: android.graphics.Bitmap?,
    val appLabel: String,
    val actions: List<IslandAction>,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
) : LiveActivity {
    override val feature = Feature.LIVE_UPDATES
    override val priority = 75
}

data class NavigationActivity(
    override val key: String,
    val instruction: String,
    val detail: String,
    val eta: String,
    val icon: Bitmap?,
    val appLabel: String,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
    val actions: List<IslandAction> = emptyList(),
    /** "200 m" — distance to the next turn. */
    val distance: String = "",
    val maneuver: com.galaxyisland.nav.Maneuver = com.galaxyisland.nav.Maneuver.UNKNOWN,
    /** Public transport: stops left before getting off. */
    val stops: Int? = null,
    /** Extra lines from the app (next stops, lanes, street names…). */
    val lines: List<String> = emptyList(),
) : LiveActivity {
    override val feature = Feature.NAVIGATION
    override val priority = 80
}

data class ChargingActivity(
    val level: Int,
    val isCharging: Boolean,
    val isFull: Boolean,
    val source: String,
    val temperatureC: Float?,
    val minutesToFull: Long?,
    override val contentIntent: PendingIntent?,
) : LiveActivity {
    override val key = KEY
    override val feature = Feature.CHARGING
    override val priority = 30
    override val packageName: String? = null

    companion object { const val KEY = "charging" }
}

data class ProgressActivity(
    override val key: String,
    val title: String,
    val subtitle: String,
    val appLabel: String,
    val appIcon: Bitmap?,
    /** 0..1, or null when indeterminate. */
    val progress: Float?,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
) : LiveActivity {
    override val feature = Feature.PROGRESS
    override val priority = 40
}

data class RecordingActivity(
    override val key: String,
    val startedAtWall: Long,
    val title: String,
    val actions: List<IslandAction>,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
) : LiveActivity {
    override val feature = Feature.RECORDING
    override val priority = 90
}

/** The flashlight is on (from any app or the quick panel). Tap the island to switch it off. */
data class FlashlightActivity(val on: Boolean = true) : LiveActivity {
    override val key = KEY
    override val feature = Feature.DEVICES
    override val priority = 20
    override val packageName: String? = null
    override val contentIntent: PendingIntent? = null

    companion object { const val KEY = "torch" }
}

/** A message/alert from another app. Always transient. */
/** The app's own reply action, used to send a suggested reply without opening the app. */
class ReplyTarget(val intent: PendingIntent, val inputs: Array<android.app.RemoteInput>)

data class NotificationAlert(
    override val key: String,
    val appLabel: String,
    val appIcon: Bitmap?,
    val largeIcon: Bitmap?,
    val title: String,
    val text: String,
    val contentHidden: Boolean,
    val postedAt: Long,
    val actions: List<IslandAction>,
    val accentArgb: Int?,
    override val packageName: String,
    override val contentIntent: PendingIntent?,
    /** Short replies suggested on the phone (Standard mode). */
    val suggestions: List<String> = emptyList(),
    val reply: ReplyTarget? = null,
) : LiveActivity {
    override val feature = Feature.NOTIFICATIONS
    override val priority = 60
}

enum class StatusKind { HEADPHONES, BLUETOOTH, WIFI, VOLUME, BATTERY_LOW, BATTERY_FULL, CHARGER, TIMER_DONE, HANDSFREE, RINGER, SCREENSHOT, INFO }

/** Short system feedback (volume, Bluetooth, Wi-Fi…). Always transient. */
data class StatusAlert(
    val kind: StatusKind,
    val title: String,
    val subtitle: String = "",
    val progress: Float? = null,
    val connected: Boolean = true,
    override val feature: Feature,
    override val key: String = "status:${kind.name}",
    override val contentIntent: PendingIntent? = null,
) : LiveActivity {
    override val priority = 10
    override val packageName: String? = null
}
