package com.galaxyisland.util

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.LruCache

/** Cached app labels and icons for notification sources. */
class AppInfoCache(private val context: Context) {
    private val labels = LruCache<String, String>(128)
    private val icons = LruCache<String, Bitmap>(64)

    fun label(pkg: String): String {
        labels.get(pkg)?.let { return it }
        val pm = context.packageManager
        val l = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
        labels.put(pkg, l)
        return l
    }

    fun icon(pkg: String): Bitmap? {
        icons.get(pkg)?.let { return it }
        val bmp = try {
            context.packageManager.getApplicationIcon(pkg).toBitmap(96)
        } catch (_: Exception) {
            null
        } ?: return null
        icons.put(pkg, bmp)
        return bmp
    }
}

fun Drawable.toBitmap(sizePx: Int): Bitmap {
    if (this is BitmapDrawable && bitmap != null) {
        return Bitmap.createScaledBitmap(bitmap, sizePx, sizePx, true)
    }
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    setBounds(0, 0, sizePx, sizePx)
    draw(c)
    return bmp
}

fun Icon.loadBitmap(context: Context, sizePx: Int): Bitmap? = try {
    loadDrawable(context)?.toBitmap(sizePx)
} catch (_: Exception) {
    null
}

/** Downscale large bitmaps (album art can be several MB) to keep the overlay light. */
fun Bitmap.shrinkTo(maxPx: Int): Bitmap {
    val m = maxOf(width, height)
    if (m <= maxPx) return this
    val f = maxPx.toFloat() / m
    return Bitmap.createScaledBitmap(this, (width * f).toInt().coerceAtLeast(1), (height * f).toInt().coerceAtLeast(1), true)
}

/** A vivid accent colour from artwork, used for visualizer bars and the glow. */
fun Bitmap.vividColor(): Int? = try {
    val small = Bitmap.createScaledBitmap(this, 12, 12, true)
    var bestScore = -1f
    var best = Color.WHITE
    val hsv = FloatArray(3)
    for (x in 0 until small.width) for (y in 0 until small.height) {
        val c = small.getPixel(x, y)
        Color.colorToHSV(c, hsv)
        val score = hsv[1] * 0.7f + hsv[2] * 0.3f
        if (hsv[2] > 0.25f && score > bestScore) { bestScore = score; best = c }
    }
    Color.colorToHSV(best, hsv)
    hsv[1] = (hsv[1] * 1.1f).coerceAtMost(0.85f)
    hsv[2] = hsv[2].coerceAtLeast(0.8f)
    Color.HSVToColor(hsv)
} catch (_: Exception) {
    null
}

object Haptics {
    fun tick(context: Context) = play(context, VibrationEffect.EFFECT_TICK)
    fun click(context: Context) = play(context, VibrationEffect.EFFECT_CLICK)
    fun heavy(context: Context) = play(context, VibrationEffect.EFFECT_HEAVY_CLICK)

    private fun play(context: Context, effect: Int) {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            vibrator?.vibrate(VibrationEffect.createPredefined(effect))
        } catch (_: Exception) { }
    }
}

/**
 * Fire another app's PendingIntent (open app, notification action, call answer…).
 * On Android 14+ the sender must opt in to background activity starts; our overlay window /
 * SYSTEM_ALERT_WINDOW grant is what makes that allowed.
 */
fun PendingIntent.sendSafely(context: Context): Boolean = try {
    if (Build.VERSION.SDK_INT >= 34) {
        val opts = ActivityOptions.makeBasic()
        @Suppress("DEPRECATION")
        opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        send(context, 0, null, null, null, null, opts.toBundle())
    } else {
        send()
    }
    true
} catch (_: PendingIntent.CanceledException) {
    false
} catch (_: Exception) {
    false
}

fun launchApp(context: Context, pkg: String?): Boolean {
    if (pkg == null) return false
    val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    return try { context.startActivity(intent); true } catch (_: Exception) { false }
}
