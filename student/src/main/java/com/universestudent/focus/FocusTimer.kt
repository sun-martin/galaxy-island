package com.universestudent.focus

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.universestudent.i18n.t
import com.universestudent.student.StudentStore
import com.universestudent.util.Notify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A study timer that keeps running with the app closed: a countdown in the notification shade,
 * and an alarm that says when the time is up. Finished minutes count towards the learning streak.
 */
object FocusTimer {
    const val ACTION_DONE = "com.universestudent.focus.DONE"
    const val ACTION_STOP = "com.universestudent.focus.STOP"
    private const val PREFS = "focus"

    data class Session(val startedAt: Long, val endsAt: Long, val minutes: Int, val subject: String)

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Reads a session that was running when the app was closed. */
    fun restore(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val end = p.getLong("end", 0)
        if (end == 0L) return
        val s = Session(p.getLong("start", 0), end, p.getInt("min", 0), p.getString("subject", "").orEmpty())
        if (end <= System.currentTimeMillis()) { finish(ctx, s); return }
        _session.value = s
        schedule(ctx, s)
        showCountdown(ctx, s)
    }

    fun start(ctx: Context, minutes: Int, subject: String = "") {
        val now = System.currentTimeMillis()
        val s = Session(now, now + minutes * 60_000L, minutes, subject.trim())
        _session.value = s
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("start", s.startedAt).putLong("end", s.endsAt).putInt("min", s.minutes).putString("subject", s.subject).apply()
        Notify.cancel(ctx, Notify.ID_FOCUS_DONE)
        schedule(ctx, s)
        showCountdown(ctx, s)
    }

    /** Stops early. The minutes already studied still count. */
    fun stop(ctx: Context) {
        val s = _session.value ?: return
        val done = ((System.currentTimeMillis() - s.startedAt) / 60_000L).toInt()
        clear(ctx)
        if (done >= 5) StudentStore.addFocus(done)
    }

    private fun finish(ctx: Context, s: Session) {
        clear(ctx)
        StudentStore.addFocus(s.minutes)
        val title = t("Focus time is over")
        val text = if (s.subject.isNotBlank()) t("{0} min of {1}. Take a short break.", s.minutes, s.subject)
        else t("{0} min done. Take a short break.", s.minutes)
        Notify.post(ctx, Notify.ID_FOCUS_DONE, Notify.CH_FOCUS_DONE, title, text, Notify.openApp(ctx, "focus", 61))
    }

    private fun clear(ctx: Context) {
        _session.value = null
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pi(ctx, ACTION_DONE))
        Notify.cancel(ctx, Notify.ID_FOCUS)
    }

    private fun pi(ctx: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, action.hashCode(), Intent(ctx, FocusReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(ctx: Context, s: Session) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val p = pi(ctx, ACTION_DONE)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.endsAt, p)
        } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.endsAt, p)
    }

    private fun showCountdown(ctx: Context, s: Session) {
        val stop = Notification.Action.Builder(null, t("Stop"), pi(ctx, ACTION_STOP)).build()
        Notify.post(
            ctx, Notify.ID_FOCUS, Notify.CH_FOCUS,
            if (s.subject.isNotBlank()) t("Focus: {0}", s.subject) else t("Focus time"),
            t("Put the phone down until the timer ends."),
            Notify.openApp(ctx, "focus", 60), listOf(stop), ongoing = true,
        ) {
            setUsesChronometer(true)
            setChronometerCountDown(true)
            setWhen(s.endsAt)
            setShowWhen(true)
            setOnlyAlertOnce(true)
            setCategory(Notification.CATEGORY_PROGRESS)
        }
    }

    fun onDone(ctx: Context) {
        val s = _session.value ?: run {
            // The app process may have been restarted: read it back from storage.
            restore(ctx); return
        }
        finish(ctx, s)
    }
}

class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            FocusTimer.ACTION_DONE -> FocusTimer.onDone(ctx)
            FocusTimer.ACTION_STOP -> {
                if (FocusTimer.session.value == null) FocusTimer.restore(ctx)
                FocusTimer.stop(ctx)
            }
        }
    }
}
