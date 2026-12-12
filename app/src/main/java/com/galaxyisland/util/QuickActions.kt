package com.galaxyisland.util

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.MediaStore

enum class QuickAction(val label: String) {
    TORCH("Flashlight"), SCREENSHOT("Screenshot"), CAMERA("Camera"), RINGER("Sound"), TIMER("5 min"), STOPWATCH("Stopwatch")
}

/** Real system actions for the island's quick-actions panel. Each returns a short result for feedback. */
object QuickActions {
    /** Bumped when an action should close the panel (screenshot, camera, timer…). */
    val closePanel = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** Set by the accessibility host; needed for the screenshot action. */
    var accessibility: AccessibilityService? = null

    private fun torchId(ctx: Context): String? {
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return null
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val c = cm.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }

    fun setTorch(ctx: Context, on: Boolean): Boolean {
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return false
        val id = torchId(ctx) ?: return false
        return runCatching { cm.setTorchMode(id, on) }.isSuccess
    }

    fun screenshot(): Boolean =
        accessibility?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) == true

    fun camera(ctx: Context): Boolean = runCatching {
        ctx.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    fun ringerMode(ctx: Context): Int = ctx.getSystemService(AudioManager::class.java)?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

    /** Sound → Vibrate → (Silent, only if Do Not Disturb access is granted) → Sound. */
    fun cycleRinger(ctx: Context): Int {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return AudioManager.RINGER_MODE_NORMAL
        val canSilence = ctx.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
        val next = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> if (canSilence) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        runCatching { am.ringerMode = next }
        return am.ringerMode
    }

    fun ringerLabel(mode: Int) = when (mode) {
        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
        AudioManager.RINGER_MODE_SILENT -> "Silent"
        else -> "Sound on"
    }
}
