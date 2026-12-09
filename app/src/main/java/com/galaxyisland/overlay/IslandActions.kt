package com.galaxyisland.overlay

import android.content.Context
import com.galaxyisland.IslandApp
import com.galaxyisland.model.IslandAction
import com.galaxyisland.model.LiveActivity
import com.galaxyisland.model.NotificationAlert
import com.galaxyisland.util.Haptics
import com.galaxyisland.util.launchApp
import com.galaxyisland.util.sendSafely

enum class HapticKind { TICK, CLICK, HEAVY }

/** Everything the island UI can do. Real implementation below; the settings preview uses a no-op. */
interface IslandCallbacks {
    fun open(activity: LiveActivity)
    fun action(activity: LiveActivity, action: IslandAction)
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
    fun mediaSeek(ms: Long)
    fun mediaCustom(action: String)
    fun timerToggle()
    fun timerAdd(ms: Long)
    fun timerCancel()
    fun dismissTransient()
    fun holdTransient()
    fun muteApp(packageName: String)
    fun haptic(kind: HapticKind)
}

object NoopCallbacks : IslandCallbacks {
    override fun open(activity: LiveActivity) {}
    override fun action(activity: LiveActivity, action: IslandAction) {}
    override fun mediaPlayPause() {}
    override fun mediaNext() {}
    override fun mediaPrevious() {}
    override fun mediaSeek(ms: Long) {}
    override fun mediaCustom(action: String) {}
    override fun timerToggle() {}
    override fun timerAdd(ms: Long) {}
    override fun timerCancel() {}
    override fun dismissTransient() {}
    override fun holdTransient() {}
    override fun muteApp(packageName: String) {}
    override fun haptic(kind: HapticKind) {}
}

class IslandActions(private val context: Context) : IslandCallbacks {
    private val app = IslandApp.instance

    override fun open(activity: LiveActivity) {
        val ok = activity.contentIntent?.sendSafely(context) ?: false
        if (!ok) launchApp(context, activity.packageName)
        if (activity is NotificationAlert) app.hub.removeTransient(activity.key)
    }

    override fun action(activity: LiveActivity, action: IslandAction) {
        // Inline reply would need a focusable keyboard window above other apps; open the
        // conversation instead so the user replies in the real app.
        val intent = action.intent
        if (action.needsTextInput || intent == null) {
            open(activity)
            return
        }
        intent.sendSafely(context)
        if (activity is NotificationAlert) app.hub.removeTransient(activity.key)
    }

    override fun mediaPlayPause() { app.mediaTracker?.playPause() }
    override fun mediaNext() { app.mediaTracker?.next() }
    override fun mediaPrevious() { app.mediaTracker?.previous() }
    override fun mediaSeek(ms: Long) { app.mediaTracker?.seekTo(ms) }
    override fun mediaCustom(action: String) { app.mediaTracker?.custom(action) }

    override fun timerToggle() = app.timer.toggle()
    override fun timerAdd(ms: Long) = app.timer.addMillis(ms)
    override fun timerCancel() = app.timer.cancel()

    override fun dismissTransient() = app.hub.dismissTransient()
    override fun holdTransient() = app.hub.holdTransient(8000)

    override fun muteApp(packageName: String) {
        app.settings.update { it.copy(excludedApps = it.excludedApps + packageName) }
        app.hub.dismissTransient()
    }

    override fun haptic(kind: HapticKind) {
        if (!app.settings.current.haptics) return
        when (kind) {
            HapticKind.TICK -> Haptics.tick(context)
            HapticKind.CLICK -> Haptics.click(context)
            HapticKind.HEAVY -> Haptics.heavy(context)
        }
    }
}
