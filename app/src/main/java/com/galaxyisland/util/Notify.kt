package com.galaxyisland.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import com.galaxyisland.R
import com.galaxyisland.ui.MainActivity
import java.util.Locale

/** Notifications for medicine reminders, family alerts and assistant reminders. */
object Notify {
    const val CH_MEDICINE = "medicine"
    const val CH_REMINDER = "reminders"
    const val CH_FAMILY = "family"
    const val CH_SCHOOL = "school"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_MEDICINE, "Medicine reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Time to take a medicine"
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDER, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders you set with the assistant"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SCHOOL, "School", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Homework, tests and your next lesson"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_FAMILY, "Family alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Shows when a message was sent to your family"
            }
        )
    }

    fun canPost(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openApp(ctx: Context, screen: String, request: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, request,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, screen)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun post(
        ctx: Context,
        id: Int,
        channel: String,
        title: String,
        text: String,
        content: PendingIntent?,
        actions: List<Notification.Action> = emptyList(),
        ongoing: Boolean = false,
    ) {
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val n = Notification.Builder(ctx, channel)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(com.galaxyisland.i18n.t(title))
            .setContentText(com.galaxyisland.i18n.t(text))
            .setStyle(Notification.BigTextStyle().bigText(com.galaxyisland.i18n.t(text)))
            .setContentIntent(content)
            .setAutoCancel(true)
            .setOngoing(ongoing)
            .setCategory(if (channel == CH_MEDICINE) Notification.CATEGORY_REMINDER else Notification.CATEGORY_REMINDER)
            .apply { actions.forEach { addAction(it) } }
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.notify(id, n) }
    }

    fun cancel(ctx: Context, id: Int) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(id)
    }
}

/** Reads text aloud with the phone's own text-to-speech voice. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = ArrayDeque<String>()

    fun say(ctx: Context, text: String) {
        val t = tts
        if (t != null && ready) {
            t.speak(text, TextToSpeech.QUEUE_ADD, null, "ui-${System.nanoTime()}")
            return
        }
        pending.addLast(text)
        if (t != null) return
        tts = TextToSpeech(ctx.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.forLanguageTag(com.galaxyisland.i18n.I18n.localeTag())
                tts?.setSpeechRate(0.9f) // a little slower is easier to follow
                while (pending.isNotEmpty()) tts?.speak(pending.removeFirst(), TextToSpeech.QUEUE_ADD, null, "ui-${System.nanoTime()}")
            } else pending.clear()
        }
    }

    fun stop() { tts?.stop() }
}
