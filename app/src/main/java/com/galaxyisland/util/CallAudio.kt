package com.galaxyisland.util

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Fallback mute / speaker control when the phone app's notification doesn't offer those buttons.
 * Uses public AudioManager APIs; some phone apps override them, so every call reports whether the
 * change actually took effect.
 */
object CallAudio {
    private fun am(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    fun isMuted(ctx: Context): Boolean = am(ctx)?.isMicrophoneMute == true

    fun setMuted(ctx: Context, on: Boolean): Boolean {
        val a = am(ctx) ?: return false
        runCatching { a.isMicrophoneMute = on }
        return a.isMicrophoneMute == on
    }

    @Suppress("DEPRECATION")
    fun isSpeaker(ctx: Context): Boolean {
        val a = am(ctx) ?: return false
        return if (Build.VERSION.SDK_INT >= 31) {
            a.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else a.isSpeakerphoneOn
    }

    @Suppress("DEPRECATION")
    fun setSpeaker(ctx: Context, on: Boolean): Boolean {
        val a = am(ctx) ?: return false
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                if (on) {
                    a.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        ?.let { a.setCommunicationDevice(it) }
                } else {
                    a.clearCommunicationDevice()
                }
            } else {
                a.isSpeakerphoneOn = on
            }
        }
        return isSpeaker(ctx) == on
    }
}
