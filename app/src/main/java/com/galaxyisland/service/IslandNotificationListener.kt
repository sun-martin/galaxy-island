package com.galaxyisland.service

import android.content.ComponentName
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Display
import android.view.WindowManager
import com.galaxyisland.IslandApp
import com.galaxyisland.media.MediaTracker
import com.galaxyisland.notify.NotificationParser
import com.galaxyisland.notify.Parsed
import com.galaxyisland.overlay.IslandWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The heart of the app. Notification access is what Android requires for:
 *  - reading other apps' notifications (messages, calls, navigation, downloads, timers)
 *  - MediaSessionManager.getActiveSessions() (music from Spotify, Samsung Music, YouTube Music…)
 *
 * The system keeps this service bound, so it also hosts the overlay window when the
 * accessibility host is off — no extra foreground service needed.
 */
class IslandNotificationListener : NotificationListenerService() {
    private val app get() = IslandApp.instance
    private var parser: NotificationParser? = null
    private var media: MediaTracker? = null
    private var window: IslandWindow? = null
    private var scope: CoroutineScope? = null
    private var connected = false
    private val lastAlerted = LinkedHashMap<String, Int>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        app.listenerConnected.value = true
        app.signals.acquire()
        parser = NotificationParser(this, app.appInfo)
        media = MediaTracker(this, ComponentName(this, IslandNotificationListener::class.java), app.hub, app.appInfo)
            .also { it.start() }
        app.mediaTracker = media
        app.listener = this

        // Pick up calls/navigation/downloads that were already running before we connected.
        runCatching { activeNotifications }.getOrNull()?.forEach { handle(it, isNewPost = false) }

        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch {
            combine(app.accessibilityHostActive, app.settings.config, app.hostRefresh) { a11y, cfg, _ ->
                !a11y && cfg.enabled && Settings.canDrawOverlays(this@IslandNotificationListener)
            }.distinctUntilChanged().collect { shouldShow -> if (shouldShow) showWindow() else hideWindow() }
        }
    }

    override fun onListenerDisconnected() {
        cleanup()
        // Samsung battery management can unbind us; ask the system to bind again.
        runCatching { requestRebind(ComponentName(this, IslandNotificationListener::class.java)) }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (!connected) return
        connected = false
        scope?.cancel()
        scope = null
        hideWindow()
        media?.stop()
        media = null
        if (app.mediaTracker != null) app.mediaTracker = null
        if (app.listener === this) app.listener = null
        app.hub.removeWhere { it.packageName != null && it.key != IslandApp.OWN_TIMER_KEY }
        app.signals.release()
        app.listenerConnected.value = false
    }

    private fun showWindow() {
        if (window?.isShowing == true) return
        val dm = getSystemService(DisplayManager::class.java)
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val ctx = createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val w = IslandWindow(ctx, ctx.getSystemService(WindowManager::class.java), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, "overlay")
        if (w.show()) window = w
    }

    private fun hideWindow() {
        window?.hide()
        window = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window?.refreshGeometry()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: NotificationListenerService.RankingMap?) {
        handle(sbn, isNewPost = true, rankingMap = rankingMap)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn, isNewPost = true)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        app.hub.remove(sbn.key)
        app.hub.remove("call:" + sbn.key)
        app.hub.removeTransient("notif:" + sbn.key)
        lastAlerted.remove(sbn.key)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: NotificationListenerService.RankingMap?) = onNotificationRemoved(sbn)

    private fun handle(sbn: StatusBarNotification, isNewPost: Boolean, rankingMap: NotificationListenerService.RankingMap? = null) {
        val p = parser ?: return
        val ranking = (rankingMap ?: runCatching { currentRanking }.getOrNull())?.let { map ->
            NotificationListenerService.Ranking().takeIf { map.getRanking(sbn.key, it) }
        }
        val freshUpdate = isNewPost && isNewContent(sbn)
        when (val r = p.parse(sbn, ranking, app.settings.current, freshUpdate)) {
            is Parsed.Ongoing -> app.hub.upsert(r.activity)
            is Parsed.Alert -> {
                // A notification that stopped being ongoing (e.g. a finished download) must not linger.
                app.hub.remove(sbn.key)
                app.hub.flash(r.alert, app.settings.current.notificationSec * 1000L)
            }
            Parsed.Ignore -> {
                app.hub.remove(sbn.key)
                app.hub.remove("call:" + sbn.key)
            }
        }
    }

    /** Apps re-post the same notification constantly; only alert when its text actually changed. */
    private fun isNewContent(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        val e = n.extras
        val sig = listOf(
            e?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
            e?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
            e?.getParcelableArray(android.app.Notification.EXTRA_MESSAGES)?.size,
        ).hashCode()
        val prev = lastAlerted[sbn.key]
        if (prev == sig) return false
        if (prev != null && (n.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE) != 0) {
            lastAlerted[sbn.key] = sig
            return false
        }
        lastAlerted[sbn.key] = sig
        if (lastAlerted.size > 200) lastAlerted.remove(lastAlerted.keys.first())
        // Ignore stale notifications replayed long after posting.
        return System.currentTimeMillis() - sbn.postTime < 60_000
    }
}
