package com.galaxyisland.care

import com.galaxyisland.i18n.t
import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.galaxyisland.IslandApp
import com.galaxyisland.R
import com.galaxyisland.mode.ModeStore
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.settings.Feature
import com.galaxyisland.util.Notify
import com.galaxyisland.util.Speaker
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Alarms for medicine times and the regular "is everything normal?" check. Simple mode only. */
object CareScheduler {
    const val ACTION_DOSE = "com.universeisland.care.DOSE"
    const val ACTION_CHECK = "com.universeisland.care.CHECK"
    const val ACTION_TAKEN = "com.universeisland.care.TAKEN"
    const val ACTION_SNOOZE = "com.universeisland.care.SNOOZE"
    const val ACTION_ROUTINE = "com.universeisland.care.ROUTINE"
    private const val ROUTINE_EVERY_MS = 30 * 60_000L
    const val CHECK_AFTER_MS = 30 * 60_000L

    fun rescheduleAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val simple = ModeStore.isSimple
        // Cancel everything we may have set, then set what's needed now.
        CareStore.current.medicines.forEach { m -> m.times.forEach { t -> am.cancel(dosePi(ctx, ACTION_DOSE, m.id, t)) } }
        am.cancel(routinePi(ctx))
        if (!simple) return
        CareStore.current.medicines.forEach { m -> m.times.forEach { t -> scheduleDose(ctx, m.id, t, nextOccurrence(t)) } }
        scheduleRoutine(ctx)
    }

    fun forgetMedicine(ctx: Context, m: Medicine) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        m.times.forEach { t -> am.cancel(dosePi(ctx, ACTION_DOSE, m.id, t)); am.cancel(dosePi(ctx, ACTION_CHECK, m.id, t)) }
    }

    private fun nextOccurrence(t: LocalTime): Long {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(t)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun scheduleDose(ctx: Context, medId: Long, time: LocalTime, atMs: Long, action: String = ACTION_DOSE) {
        exact(ctx, atMs, dosePi(ctx, action, medId, time))
    }

    private fun scheduleRoutine(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + ROUTINE_EVERY_MS, routinePi(ctx))
    }

    private fun exact(ctx: Context, atMs: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        }
    }

    fun dosePi(ctx: Context, action: String, medId: Long, time: LocalTime): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, requestCode(action, medId, time),
            Intent(ctx, CareReceiver::class.java).setAction(action)
                .putExtra("med", medId).putExtra("time", time.format(HHMM)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun routinePi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 7_100, Intent(ctx, CareReceiver::class.java).setAction(ACTION_ROUTINE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun requestCode(action: String, medId: Long, time: LocalTime) =
        (action.hashCode() * 31 + medId.hashCode()) * 31 + time.toSecondOfDay()

    fun notificationId(medId: Long, time: LocalTime) = 20_000 + ((medId.hashCode() * 31 + time.toSecondOfDay()) and 0xFFFF)

    /** Routine check: has the phone been used today by the usual time? */
    fun checkRoutine(ctx: Context) {
        scheduleRoutine(ctx)
        if (!ModeStore.isSimple) return
        val pm = ctx.getSystemService(PowerManager::class.java)
        if (pm?.isInteractive == true) { CareStore.markActive(); return }
        val d = CareStore.current
        if (!d.alertRoutine || d.family.isEmpty()) return
        val usual = CareStore.usualFirstUse() ?: return
        val today = LocalDate.now()
        if (d.firstUse.containsKey(today.toString())) return
        val nowMin = LocalTime.now().let { it.hour * 60 + it.minute }
        if (nowMin < usual + d.routineGraceMin || nowMin > 22 * 60) return
        val key = "$today|routine"
        if (CareStore.alertSent(key)) return
        CareStore.recordAlert(key)
        val who = d.userName.ifBlank { t("Your family member") }
        val usualText = LocalTime.of(usual / 60, usual % 60).format(HHMM)
        FamilyAlert.send(
            ctx,
            t("Universe Island: {0} hasn't used their phone yet today. They usually do by {1}. You may want to give them a call.", who, usualText),
            reason = t("The phone hasn't been used since yesterday"),
        )
    }
}

class CareReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val medId = intent.getLongExtra("med", -1)
        val time = intent.getStringExtra("time")?.let { runCatching { LocalTime.parse(it, HHMM) }.getOrNull() }
        val med = CareStore.current.medicines.firstOrNull { it.id == medId }
        val today = LocalDate.now()
        when (intent.action) {
            CareScheduler.ACTION_ROUTINE -> CareScheduler.checkRoutine(ctx)
            CareScheduler.ACTION_DOSE -> {
                if (med == null || time == null || !ModeStore.isSimple) return
                // Set tomorrow's alarm first so a crash below can't break the schedule.
                CareScheduler.scheduleDose(ctx, med.id, time, today.plusDays(1).atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                if (CareStore.isTaken(today, med.id, time)) return
                remind(ctx, med, time, again = false)
                CareScheduler.scheduleDose(ctx, med.id, time, System.currentTimeMillis() + CareScheduler.CHECK_AFTER_MS, CareScheduler.ACTION_CHECK)
            }
            CareScheduler.ACTION_SNOOZE -> {
                if (med == null || time == null) return
                Notify.cancel(ctx, CareScheduler.notificationId(med.id, time))
                // Fires as a fresh reminder in 10 minutes (which also re-arms tomorrow's alarm and the 30-minute check).
                CareScheduler.scheduleDose(ctx, med.id, time, System.currentTimeMillis() + 10 * 60_000L)
            }
            CareScheduler.ACTION_CHECK -> {
                if (med == null || time == null || !ModeStore.isSimple) return
                if (CareStore.isTaken(today, med.id, time)) return
                remind(ctx, med, time, again = true)
                val d = CareStore.current
                val key = "${CareStore.doseKey(today, med.id, time)}|missed"
                if (d.alertMissedDose && d.family.isNotEmpty() && !CareStore.alertSent(key)) {
                    CareStore.recordAlert(key)
                    val who = d.userName.ifBlank { t("Your family member") }
                    FamilyAlert.send(
                        ctx,
                        t("Universe Island: {0} hasn't confirmed taking {1} (due at {2}). You may want to check in.", who, med.label, time.format(HHMM)),
                        reason = t("{0} wasn't confirmed", med.name),
                    )
                }
            }
            CareScheduler.ACTION_TAKEN -> {
                if (med == null || time == null) return
                CareStore.markTaken(today, med.id, time)
                Notify.cancel(ctx, CareScheduler.notificationId(med.id, time))
                IslandApp.instance.hub.flash(
                    StatusAlert(StatusKind.INFO, t("Well done"), t("{0} marked as taken", med.name), feature = Feature.NOTIFICATIONS), 2500,
                )
            }
        }
    }

    private fun remind(ctx: Context, med: Medicine, time: LocalTime, again: Boolean) {
        val title = if (again) t("Did you take {0}?", med.name) else t("Time for {0}", med.name)
        val text = if (again) t("It was due at {0}. Tap Taken when you've had it.", time.format(HHMM)) else med.label + ". " + t("Tap Taken when you've had it.")
        val taken = Notification.Action.Builder(
            Icon.createWithResource(ctx, R.mipmap.ic_launcher), t("Taken"),
            CareScheduler.dosePi(ctx, CareScheduler.ACTION_TAKEN, med.id, time),
        ).build()
        val snooze = Notification.Action.Builder(
            Icon.createWithResource(ctx, R.mipmap.ic_launcher), t("In 10 minutes"),
            CareScheduler.dosePi(ctx, CareScheduler.ACTION_SNOOZE, med.id, time),
        ).build()
        Notify.post(
            ctx, CareScheduler.notificationId(med.id, time), Notify.CH_MEDICINE, title, text,
            Notify.openApp(ctx, "simple", 31), listOf(taken, snooze), ongoing = true,
        )
        IslandApp.instance.hub.flash(
            StatusAlert(StatusKind.INFO, title, med.dose.ifBlank { time.format(HHMM) }, feature = Feature.NOTIFICATIONS,
                key = "status:medicine", contentIntent = Notify.openApp(ctx, "simple", 32)),
            12_000,
        )
        if (CareStore.current.speak) {
            Speaker.say(ctx, if (again) t("Just checking. Did you take your {0}? It was due at {1}.", med.name, time.format(HHMM))
                else t("It's time to take your {0}.", med.name + if (med.dose.isNotBlank()) ", ${med.dose}" else ""))
        }
    }
}

/** Sends a text message to every family contact. Needs the SMS permission, asked for in settings. */
object FamilyAlert {
    fun canSend(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** @return how many contacts the message was sent to. */
    fun send(ctx: Context, message: String, reason: String): Int {
        val contacts = CareStore.current.family
        if (contacts.isEmpty()) return 0
        if (!canSend(ctx)) {
            Notify.post(ctx, 7_201, Notify.CH_FAMILY, "Couldn't alert your family",
                t(reason) + ". " + t("Allow text messages in Universe Island so your family can be told."), Notify.openApp(ctx, "family", 33))
            return 0
        }
        val sms = runCatching {
            if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
        }.getOrNull() ?: return 0
        var sent = 0
        contacts.forEach { c ->
            runCatching {
                val parts = sms.divideMessage(message)
                if (parts.size > 1) sms.sendMultipartTextMessage(c.phone, null, parts, null, null)
                else sms.sendTextMessage(c.phone, null, message, null, null)
                sent++
            }
        }
        if (sent > 0) {
            Notify.post(ctx, 7_202, Notify.CH_FAMILY, "Your family was told",
                t(reason) + ". " + t("A text was sent to {0}.", contacts.joinToString { it.name }), Notify.openApp(ctx, "family", 34))
        }
        return sent
    }
}
