package com.galaxyisland.ui

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.galaxyisland.service.IslandAccessibilityService
import com.galaxyisland.service.IslandNotificationListener

/** Snapshot of everything the app may need, re-read whenever the user returns to the app. */
data class PermissionState(
    val notificationAccess: Boolean,
    val accessibility: Boolean,
    val overlay: Boolean,
    val postNotifications: Boolean,
    val exactAlarms: Boolean,
    val microphone: Boolean,
    val batteryUnrestricted: Boolean,
    val phoneCalls: Boolean,
) {
    /** The island can appear at all. */
    val canRun get() = notificationAccess && (accessibility || overlay)
    val missingRequired get() = listOf(notificationAccess, accessibility || overlay).count { !it }

    companion object {
        fun read(ctx: Context): PermissionState {
            val pkg = ctx.packageName
            val a11yName = ComponentName(ctx, IslandAccessibilityService::class.java).flattenToString()
            val enabledA11y = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pm = ctx.getSystemService(PowerManager::class.java)
            return PermissionState(
                notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(pkg),
                accessibility = enabledA11y.split(':').any { it.equals(a11yName, ignoreCase = true) },
                overlay = Settings.canDrawOverlays(ctx),
                postNotifications = Build.VERSION.SDK_INT < 33 ||
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
                exactAlarms = Build.VERSION.SDK_INT < 31 || am?.canScheduleExactAlarms() == true,
                microphone = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(pkg) == true,
                phoneCalls = ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED,
            )
        }
    }
}

object SystemScreens {
    fun notificationAccess(ctx: Context) = open(
        ctx,
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(ctx, IslandNotificationListener::class.java).flattenToString(),
        ),
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    )

    fun accessibility(ctx: Context) = open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun overlay(ctx: Context) = open(
        ctx,
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
    )

    fun exactAlarms(ctx: Context) = if (Build.VERSION.SDK_INT >= 31) open(
        ctx,
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")),
    ) else Unit

    @android.annotation.SuppressLint("BatteryLife")
    fun ignoreBatteryOptimizations(ctx: Context) = open(
        ctx,
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    )

    fun appInfo(ctx: Context) = open(
        ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
    )

    fun appNotifications(ctx: Context) = open(
        ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
    )

    private fun open(ctx: Context, vararg intents: Intent) {
        for (i in intents) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {
            }
        }
    }
}
