package com.galaxyisland.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.TelecomManager

/** Hang up / answer ordinary phone calls. Needs the "Phone calls" permission (ANSWER_PHONE_CALLS). */
object PhoneControl {
    fun allowed(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    fun endCall(ctx: Context): Boolean {
        if (!allowed(ctx)) return false
        return runCatching { ctx.getSystemService(TelecomManager::class.java)?.endCall() == true }.getOrDefault(false)
    }
}
