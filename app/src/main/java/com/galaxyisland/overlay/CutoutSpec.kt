package com.galaxyisland.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface

/** Where the front camera is, in physical pixels of the current rotation. */
data class CutoutSpec(
    val centerX: Int,
    val centerY: Int,
    val width: Int,
    val height: Int,
    val screenWidth: Int,
    val screenHeight: Int,
    val statusBarHeight: Int,
    val rotation: Int,
    val hasCutout: Boolean,
    val density: Float,
) {
    val isLandscape get() = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270

    companion object {
        @SuppressLint("DiscouragedApi", "InternalInsetResource")
        fun detect(context: Context): CutoutSpec {
            val dm = context.getSystemService(DisplayManager::class.java)
            val display: Display = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val size = Point()
            @Suppress("DEPRECATION")
            display.getRealSize(size)
            val density = context.resources.displayMetrics.density
            val sbId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            val statusBar = if (sbId > 0) context.resources.getDimensionPixelSize(sbId) else (24 * density).toInt()

            val cutout = display.cutout
            // Prefer the exact hole shape (Android 12+); the bounding rect on Samsung often
            // extends up to the screen edge and would place the island too high.
            var hole: Rect? = null
            if (Build.VERSION.SDK_INT >= 31) {
                val path = cutout?.cutoutPath
                if (path != null) {
                    val r = RectF()
                    @Suppress("DEPRECATION")
                    path.computeBounds(r, true)
                    if (r.width() > 0 && r.height() > 0 && r.top < size.y / 3f) {
                        hole = Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
                    }
                }
            }
            if (hole == null) {
                hole = cutout?.boundingRectTop?.takeIf { !it.isEmpty }
            }
            return if (hole != null) {
                CutoutSpec(
                    centerX = hole.centerX(), centerY = hole.centerY(),
                    width = hole.width(), height = hole.height(),
                    screenWidth = size.x, screenHeight = size.y, statusBarHeight = statusBar,
                    rotation = display.rotation, hasCutout = true, density = density,
                )
            } else {
                // No top cutout (landscape, or a device without punch-hole): centre in the status bar.
                val h = (statusBar * 0.62f).toInt()
                CutoutSpec(
                    centerX = size.x / 2, centerY = statusBar / 2, width = 0, height = h,
                    screenWidth = size.x, screenHeight = size.y, statusBarHeight = statusBar,
                    rotation = display.rotation, hasCutout = false, density = density,
                )
            }
        }
    }
}
