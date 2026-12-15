package com.galaxyisland.timer

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.galaxyisland.R
import com.galaxyisland.service.TimerAlarmReceiver
import com.galaxyisland.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class TimerMode { NONE, COUNTDOWN, STOPWATCH }

data class TimerState(
    val mode: TimerMode = TimerMode.NONE,
    val running: Boolean = false,
    /** COUNTDOWN running: wall-clock end. STOPWATCH running: wall-clock start. */
    val anchorWall: Long = 0,
    /** Value frozen while paused (remaining for countdown, elapsed for stopwatch). */
    val pausedValueMs: Long = 0,
    val totalMs: Long = 0,
    val label: String = "Timer",
) {
    fun valueAt(now: Long): Long = when {
        mode == TimerMode.NONE -> 0
        !running -> pausedValueMs
        mode == TimerMode.COUNTDOWN -> (anchorWall - now).coerceAtLeast(0)
        else -> (now - anchorWall).coerceAtLeast(0)
    }
}

/**
 * The app's own timer and stopwatch. State is persisted with wall-clock anchors so it survives
 * process death; completion is guaranteed by an AlarmManager alarm in addition to the in-process
 * coroutine.
 */
class TimerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onFinished: (TimerState) -> Unit,
) {
    private val prefs = context.getSharedPreferences("timer", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<TimerState> = _state.asStateFlow()
    private var finishJob: Job? = null

    init {
        createChannel()
        val s = _state.value
        if (s.mode == TimerMode.COUNTDOWN && s.running) {
            // Deferred so the owner has finished constructing us before onFinished runs.
            if (s.anchorWall <= System.currentTimeMillis()) android.os.Handler(android.os.Looper.getMainLooper()).post { finish() } else armFinish(s)
        }
    }

    fun startCountdown(durationMs: Long, label: String = "Timer") {
        if (durationMs <= 0) return
        set(TimerState(TimerMode.COUNTDOWN, true, System.currentTimeMillis() + durationMs, 0, durationMs, label))
    }

    fun startStopwatch() {
        set(TimerState(TimerMode.STOPWATCH, true, System.currentTimeMillis(), 0, 0, "Stopwatch"))
    }

    fun pause() {
        val s = _state.value
        if (!s.running || s.mode == TimerMode.NONE) return
        set(s.copy(running = false, pausedValueMs = s.valueAt(System.currentTimeMillis())))
    }

    fun resume() {
        val s = _state.value
        if (s.running || s.mode == TimerMode.NONE) return
        val now = System.currentTimeMillis()
        val anchor = if (s.mode == TimerMode.COUNTDOWN) now + s.pausedValueMs else now - s.pausedValueMs
        set(s.copy(running = true, anchorWall = anchor))
    }

    fun toggle() = if (_state.value.running) pause() else resume()

    fun addMillis(ms: Long) {
        val s = _state.value
        if (s.mode != TimerMode.COUNTDOWN) return
        set(
            if (s.running) s.copy(anchorWall = s.anchorWall + ms, totalMs = s.totalMs + ms)
            else s.copy(pausedValueMs = s.pausedValueMs + ms, totalMs = s.totalMs + ms)
        )
    }

    fun cancel() = set(TimerState())

    /** Called by the alarm receiver or the in-process coroutine. Idempotent. */
    fun finish() {
        val s = _state.value
        if (s.mode != TimerMode.COUNTDOWN || !s.running) return
        if (s.anchorWall - System.currentTimeMillis() > 1500) { armFinish(s); return } // early wake-up
        set(TimerState())
        postFinishedNotification(s)
        onFinished(s)
    }

    private fun set(s: TimerState) {
        _state.value = s
        save(s)
        finishJob?.cancel()
        cancelAlarm()
        if (s.mode == TimerMode.COUNTDOWN && s.running) armFinish(s)
    }

    private fun armFinish(s: TimerState) {
        finishJob?.cancel()
        finishJob = scope.launch {
            delay((s.anchorWall - System.currentTimeMillis()).coerceAtLeast(0))
            finish()
        }
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmIntent()
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.anchorWall, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.anchorWall, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.anchorWall, pi)
        }
    }

    private fun cancelAlarm() {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent())
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 7, Intent(context, TimerAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun openTimerIntent(): PendingIntent = PendingIntent.getActivity(
        context, 8,
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, "timer")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun createChannel() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL, "Timer finished", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts when a Universe Island timer ends"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
            enableVibration(true)
        }
        nm.createNotificationChannel(ch)
    }

    private fun postFinishedNotification(s: TimerState) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 33 && !nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(com.galaxyisland.i18n.t("{0} finished", com.galaxyisland.i18n.t(s.label)))
            .setContentText(com.galaxyisland.i18n.t("Your {0} timer is done", formatDuration(s.totalMs)))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openTimerIntent())
            .build()
        try { nm.notify(NOTIFICATION_ID, n) } catch (_: SecurityException) { }
    }

    private fun load() = TimerState(
        mode = TimerMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: TimerMode.NONE,
        running = prefs.getBoolean("running", false),
        anchorWall = prefs.getLong("anchor", 0),
        pausedValueMs = prefs.getLong("paused", 0),
        totalMs = prefs.getLong("total", 0),
        label = prefs.getString("label", "Timer") ?: "Timer",
    )

    private fun save(s: TimerState) {
        prefs.edit().putString("mode", s.mode.name).putBoolean("running", s.running)
            .putLong("anchor", s.anchorWall).putLong("paused", s.pausedValueMs)
            .putLong("total", s.totalMs).putString("label", s.label).apply()
    }

    companion object {
        const val CHANNEL = "timer_done"
        const val NOTIFICATION_ID = 4711
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms + 999) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Elapsed-style formatting (rounds down), for stopwatch and call durations. */
fun formatElapsed(ms: Long): String {
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
