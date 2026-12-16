package com.universestudent.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.universestudent.R
import com.universestudent.i18n.t
import com.universestudent.ui.MainActivity

/** Notifications: school reminders, the next lesson, and the focus timer. */
object Notify {
    const val CH_SCHOOL = "school"
    const val CH_LESSON = "lesson"
    const val CH_FOCUS = "focus"
    const val CH_FOCUS_DONE = "focus_done"

    const val ID_FOCUS = 70_001
    const val ID_FOCUS_DONE = 70_002
    const val ID_LESSON = 70_003

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_SCHOOL, t("Homework and tests"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = t("Homework and tests due soon")
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_LESSON, t("Next lesson"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = t("Your next lesson, a few minutes before it starts")
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_FOCUS, t("Focus timer"), NotificationManager.IMPORTANCE_LOW).apply {
                description = t("The countdown while you study")
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_FOCUS_DONE, t("Focus finished"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = t("Tells you when a focus session is over")
                enableVibration(true)
            }
        )
    }

    fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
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
        configure: Notification.Builder.() -> Unit = {},
    ) {
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val n = Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF34C3A0.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(content)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setCategory(Notification.CATEGORY_REMINDER)
            .apply { actions.forEach { addAction(it) } }
            .apply(configure)
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.notify(id, n) }
    }

    fun cancel(ctx: Context, id: Int) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(id)
    }
}
