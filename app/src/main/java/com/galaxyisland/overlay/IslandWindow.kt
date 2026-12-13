package com.galaxyisland.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.galaxyisland.IslandApp
import com.galaxyisland.media.AudioVisualizer
import com.galaxyisland.model.MediaActivity
import com.galaxyisland.overlay.ui.IslandOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.max

/** Minimal lifecycle so Compose can run inside a window owned by a Service. */
private class OverlayLifecycleOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun create() {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() { registry.currentState = Lifecycle.State.RESUMED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}

/**
 * Owns the island's system window. The window is only as large as the island currently needs,
 * so touches everywhere else go straight to the app underneath.
 *
 * @param windowType TYPE_ACCESSIBILITY_OVERLAY (sits above the status bar) or
 *                   TYPE_APPLICATION_OVERLAY (fallback; status bar may take touches on top).
 */
private const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x00000040

class IslandWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val windowType: Int,
    val hostName: String,
) {
    private val app = IslandApp.instance
    private var view: ComposeView? = null
    private var owner: OverlayLifecycleOwner? = null
    private var scope: CoroutineScope? = null
    private val visualizer = AudioVisualizer(context)

    private val geometry = mutableStateOf(CutoutSpec.detect(context).withManual(app.settings.current))
    private val shiftPx = mutableIntStateOf(0)
    /** Where the system actually placed our window on screen (it may not honour y = 0). */
    private val originY = mutableIntStateOf(0)
    /** Camera measured from this window's own insets, in screen px: (cx, cy, diameter). */
    private var insetCamera: Triple<Int, Int, Int>? = null
    private val loc = IntArray(2)
    private val outsideTouches = mutableIntStateOf(0)
    private var curW = 1
    private var curH = 1
    private var visH = 1

    /**
     * Two windows: [view] draws the island and never moves sideways (full screen width, x = 0,
     * not touchable), and [touchView] is an invisible window sized and placed over the island
     * that catches taps and forwards them. Moving or resizing a window that draws makes One UI
     * show the old picture in the new place for a moment, which looked like the island bouncing
     * after it closed. Only the invisible touch window moves now.
     */
    private var touchView: View? = null

    private val lp = WindowManager.LayoutParams(
        1, 1, windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        setFitInsetsTypes(0)
        title = "UniverseIsland"
        x = 0
        y = 0
        disableMoveAnimation(this)
    }

    /** The invisible window over the island that receives touches. */
    private val touchLp = WindowManager.LayoutParams(
        1, 1, windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        setFitInsetsTypes(0)
        title = "UniverseIslandTouch"
        x = 0
        y = 0
        disableMoveAnimation(this)
    }
    private val touchLoc = IntArray(2)
    private val drawLoc = IntArray(2)

    /**
     * One UI animates an overlay window's position when its size changes. Our content is drawn
     * at the new place right away, so the island looked like it jumped sideways and slid back
     * after every collapse. Ask the system not to animate moves of this window.
     */
    private fun disableMoveAnimation(p: WindowManager.LayoutParams) {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            p.setCanPlayMoveAnimation(false)
        } else {
            runCatching {
                val f = WindowManager.LayoutParams::class.java.getField("privateFlags")
                f.setInt(p, f.getInt(p) or PRIVATE_FLAG_NO_MOVE_ANIMATION)
            }
        }
    }

    val isShowing get() = view != null

    @SuppressLint("ClickableViewAccessibility")
    fun show(): Boolean {
        if (view != null) return true
        val o = OverlayLifecycleOwner().also { it.create() }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            // Measure the camera from our own window's insets: same coordinate space we draw in.
            setOnApplyWindowInsetsListener { view, insets ->
                measureCutout(view, insets)
                insets
            }
            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> syncOrigin(view) }
            setContent {
                val suspended by app.suspendIsland.collectAsState()
                IslandOverlay(
                    hub = app.hub,
                    settings = app.settings,
                    geometry = geometry.value,
                    shiftPx = shiftPx.intValue,
                    originYpx = originY.intValue,
                    suspended = suspended,
                    outsideTouches = outsideTouches.intValue,
                    bands = visualizer.bands,
                    callbacks = IslandActions(context),
                    onSizeRequest = this@IslandWindow::request,
                )
            }
        }
        curW = 1; curH = 1; visH = 1
        lp.width = geometry.value.screenWidth.coerceAtLeast(1); lp.height = 1
        try {
            windowManager.addView(v, lp)
        } catch (e: Exception) {
            o.destroy()
            return false
        }
        val t = View(context).apply {
            setOnTouchListener { tv, ev -> forwardTouch(tv, ev) }
        }
        touchLp.width = 1; touchLp.height = 1
        runCatching { windowManager.addView(t, touchLp) }.onSuccess { touchView = t }
        o.resume()
        view = v
        owner = o
        app.islandVisibleHost.value = hostName
        startObservers()
        return true
    }

    fun hide() {
        scope?.cancel()
        scope = null
        visualizer.stop()
        view?.let { runCatching { windowManager.removeViewImmediate(it) } }
        touchView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        touchView = null
        owner?.destroy()
        view = null
        owner = null
        if (app.islandVisibleHost.value == hostName) app.islandVisibleHost.value = null
    }

    /** Re-read cutout position, e.g. after rotation or a display-resolution change. */
    fun refreshGeometry() {
        insetCamera = null
        recomputeGeometry()
        view?.requestApplyInsets()
    }

    private fun recomputeGeometry() {
        var g = CutoutSpec.detect(context)
        val ic = insetCamera
        if (ic != null && !g.isLandscape) {
            // Trust the window-relative measurement for position; keep the precise path size when
            // both agree on where the lens is.
            val agree = g.hasCutout && kotlin.math.abs(g.centerX - ic.first) <= 4 && kotlin.math.abs(g.centerY - ic.second) <= 6
            if (!agree) g = g.withCamera(ic.first, ic.second, ic.third)
        }
        g = g.withManual(app.settings.current)
        if (g != geometry.value) geometry.value = g
        apply(curW, curH)
    }

    private fun measureCutout(view: View, insets: WindowInsets) {
        val cutout = insets.displayCutout ?: return
        val rect = cutout.boundingRectTop.takeIf { !it.isEmpty } ?: return
        view.getLocationOnScreen(loc)
        val hole = CutoutSpec.holeFromBoundingRect(rect)
        val measured = Triple(hole.centerX() + loc[0], hole.centerY() + loc[1], hole.width())
        if (measured != insetCamera) {
            insetCamera = measured
            recomputeGeometry()
        }
    }

    private fun syncOrigin(view: View) {
        view.getLocationOnScreen(loc)
        if (originY.intValue != loc[1]) originY.intValue = loc[1]
        // Keep the pill centred on the lens even if the system nudged the window sideways.
        val g = geometry.value
        val offX = (app.settings.current.offsetXdp * g.density).toInt()
        val shift = g.centerX + offX - loc[0] - view.width / 2
        if (shiftPx.intValue != shift) shiftPx.intValue = shift
    }

    /** Hands a touch on the invisible window to the island drawn in the other window. */
    @SuppressLint("ClickableViewAccessibility")
    private fun forwardTouch(tv: View, ev: MotionEvent): Boolean {
        // Tap outside an expanded island collapses it (FLAG_WATCH_OUTSIDE_TOUCH).
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            outsideTouches.intValue++
            return true
        }
        val v = view ?: return false
        tv.getLocationOnScreen(touchLoc)
        v.getLocationOnScreen(drawLoc)
        val e = MotionEvent.obtain(ev)
        e.offsetLocation((touchLoc[0] - drawLoc[0]).toFloat(), (touchLoc[1] - drawLoc[1]).toFloat())
        val handled = v.dispatchTouchEvent(e)
        e.recycle()
        return handled || ev.actionMasked == MotionEvent.ACTION_DOWN
    }

    /**
     * Called by the island content. While an animation runs the windows only grow (so nothing is
     * clipped); once it settles they shrink to the exact size.
     */
    private fun request(widthPx: Int, heightPx: Int, settled: Boolean) {
        val w = if (settled) widthPx else max(widthPx, curW)
        val h = if (settled) heightPx else max(heightPx, curH)
        if (w == curW && h == curH) return
        apply(w, h)
    }

    private fun apply(w: Int, h: Int) {
        val v = view ?: return
        val g = geometry.value
        val width = w.coerceIn(1, g.screenWidth)
        val height = h.coerceAtLeast(1)
        curW = width
        curH = height
        val offX = (app.settings.current.offsetXdp * g.density).toInt()

        // Drawing window: full width at x = 0, only its height changes (top edge never moves).
        val shift = g.centerX + offX - g.screenWidth / 2
        if (shiftPx.intValue != shift) shiftPx.intValue = shift
        if (lp.width != g.screenWidth || visH != height) {
            visH = height
            lp.width = g.screenWidth
            lp.height = height
            lp.x = 0
            lp.y = 0
            runCatching { windowManager.updateViewLayout(v, lp) }
            v.post { if (view === v) syncOrigin(v) }
        }

        // Touch window: just over the island, so touches elsewhere reach the apps below.
        val t = touchView ?: return
        val desired = g.centerX + offX - width / 2
        touchLp.width = width
        touchLp.height = height
        touchLp.x = desired.coerceIn(0, (g.screenWidth - width).coerceAtLeast(0))
        touchLp.y = 0
        runCatching { windowManager.updateViewLayout(t, touchLp) }
    }

    private fun startObservers() {
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch {
            app.settings.config.collect { recomputeGeometry() }
        }
        // Real visualizer only while music is actually playing and the user opted in.
        s.launch {
            combine(app.hub.snapshot, app.settings.config) { snap, cfg ->
                cfg.realVisualizer && snap.activities.any { it is MediaActivity && it.isPlaying }
            }.distinctUntilChanged().collect { on ->
                if (on) visualizer.start() else visualizer.stop()
            }
        }
    }
}
