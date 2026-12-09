package com.galaxyisland.handsfree

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.galaxyisland.R
import com.galaxyisland.ui.MainActivity

/**
 * Only runs while hands-free mode is active in a feed app. Android stops delivering motion sensors
 * and the microphone to apps that are in the background; a visible foreground service with a
 * notification is the legitimate way to keep them while Instagram is on screen.
 */
class HandsFreeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val voice = intent?.getBooleanExtra(EXTRA_VOICE, false) == true
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Hands-free scrolling", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while voice / motion control is listening"
            }
        )
        val open = PendingIntent.getActivity(
            this, 11,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, "handsfree")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Hands-free scrolling is on")
            .setContentText(if (voice) "Say \"next\", \"back\", \"like\" or \"pause\"" else "Flick or wave to scroll")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        var type = 0
        if (Build.VERSION.SDK_INT >= 34) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (voice && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, n, type)
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "handsfree"
        private const val NOTIFICATION_ID = 4712
        private const val EXTRA_VOICE = "voice"

        /** @return false when Android refused to start it from the background. */
        fun start(ctx: Context, voice: Boolean): Boolean = try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, HandsFreeService::class.java).putExtra(EXTRA_VOICE, voice))
            true
        } catch (_: Exception) {
            false
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, HandsFreeService::class.java)) }
        }
    }
}
