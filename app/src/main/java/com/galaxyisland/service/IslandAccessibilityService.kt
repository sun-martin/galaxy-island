package com.galaxyisland.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.galaxyisland.IslandApp
import com.galaxyisland.overlay.IslandWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Optional, recommended host. TYPE_ACCESSIBILITY_OVERLAY is the only overlay type a normal app
 * may place *above* the status bar, which is where the camera is — so taps on the island reach
 * the island instead of pulling down the notification shade.
 *
 * This service declares canRetrieveWindowContent=false and ignores every event: it cannot read
 * the screen, see what you type, or act on your behalf.
 */
class IslandAccessibilityService : AccessibilityService() {
    private val app get() = IslandApp.instance
    private var window: IslandWindow? = null
    private var scope: CoroutineScope? = null
    private var active = false
    private var handsFree: com.galaxyisland.handsfree.HandsFreeController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = true
        app.signals.acquire()
        val w = IslandWindow(
            this, getSystemService(WindowManager::class.java),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, "accessibility",
        )
        window = w
        com.galaxyisland.util.QuickActions.accessibility = this
        handsFree = com.galaxyisland.handsfree.HandsFreeController(this)
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch {
            app.settings.config.map { Triple(it.enabled, it.handsFree, it.handsFreeApps) }.distinctUntilChanged().collect {
                handsFree?.reevaluate()
            }
        }
        s.launch {
            app.settings.config.map { it.enabled }.distinctUntilChanged().collect { enabled ->
                if (enabled) {
                    if (w.show()) app.accessibilityHostActive.value = true
                } else {
                    w.hide()
                    app.accessibilityHostActive.value = false
                }
            }
        }
    }

    /**
     * Only the package name of the app in front is used (to switch hands-free mode on in
     * Instagram/TikTok and off elsewhere). Window content is never read.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        handsFree?.onForegroundApp(pkg)
    }
    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window?.refreshGeometry()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (!active) return
        active = false
        scope?.cancel()
        scope = null
        window?.hide()
        window = null
        handsFree?.stop()
        handsFree = null
        app.accessibilityHostActive.value = false
        if (com.galaxyisland.util.QuickActions.accessibility === this) com.galaxyisland.util.QuickActions.accessibility = null
        app.signals.release()
    }
}
