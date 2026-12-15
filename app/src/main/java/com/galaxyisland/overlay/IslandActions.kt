package com.galaxyisland.overlay

import android.content.Context
import com.galaxyisland.IslandApp
import com.galaxyisland.model.IslandAction
import com.galaxyisland.model.LiveActivity
import com.galaxyisland.model.NotificationAlert
import com.galaxyisland.model.CallActivity
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.settings.Feature
import com.galaxyisland.util.CallAudio
import com.galaxyisland.util.PhoneControl
import com.galaxyisland.util.Haptics
import com.galaxyisland.util.launchApp
import com.galaxyisland.util.sendSafely

enum class HapticKind { TICK, CLICK, HEAVY }

val MUTE_WORDS = listOf("mute", "unmute", "stlm", "mikrof", "ztlum", "stumm")
val SPEAKER_WORDS = listOf("speaker", "reproduk", "hlasit", "lautsprecher")
/** System phone apps: hang-up via TelecomManager works for these calls. */
val PHONE_APPS = setOf(
    "com.samsung.android.dialer", "com.samsung.android.incallui", "com.google.android.dialer",
    "com.android.dialer", "com.android.server.telecom", "com.android.incallui",
)

val END_WORDS = listOf("end", "hang", "ukonč", "ukonc", "zložiť", "zavesiť", "auflegen", "decline", "odmiet", "disconnect", "leave", "odpoj", "opustiť")

/** Everything the island UI can do. Real implementation below; the settings preview uses a no-op. */
interface IslandCallbacks {
    fun open(activity: LiveActivity)
    fun action(activity: LiveActivity, action: IslandAction)
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
    fun mediaSeek(ms: Long)
    fun mediaCustom(action: String)
    fun mediaSkipBy(ms: Long)
    fun callMute(call: CallActivity)
    fun quick(action: com.galaxyisland.util.QuickAction)
    fun callEnd(call: CallActivity)
    fun hide(activity: LiveActivity)
    fun clearNotification(alert: NotificationAlert)
    fun callSpeaker(call: CallActivity)
    /** Send one of the suggested replies through the app's own reply action. */
    fun sendReply(alert: NotificationAlert, text: String) {}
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
    override fun mediaSkipBy(ms: Long) {}
    override fun callMute(call: CallActivity) {}
    override fun quick(action: com.galaxyisland.util.QuickAction) {}
    override fun callEnd(call: CallActivity) {}
    override fun hide(activity: LiveActivity) {}
    override fun clearNotification(alert: NotificationAlert) {}
    override fun callSpeaker(call: CallActivity) {}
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

    override fun sendReply(alert: NotificationAlert, text: String) {
        val r = alert.reply ?: return open(alert)
        val fill = android.content.Intent().addFlags(android.content.Intent.FLAG_RECEIVER_FOREGROUND)
        val results = android.os.Bundle().apply { r.inputs.forEach { putCharSequence(it.resultKey, text) } }
        android.app.RemoteInput.addResultsToIntent(r.inputs, fill, results)
        val ok = runCatching { r.intent.send(context, 0, fill) }.isSuccess
        app.hub.removeTransient(alert.key)
        app.hub.flash(
            com.galaxyisland.model.StatusAlert(
                com.galaxyisland.model.StatusKind.INFO, if (ok) com.galaxyisland.i18n.t("Sent to {0}", alert.title) else "Couldn't send", text,
                feature = com.galaxyisland.settings.Feature.NOTIFICATIONS,
            ),
            1800,
        )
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
    override fun mediaSkipBy(ms: Long) { app.mediaTracker?.skipBy(ms) }

    override fun quick(action: com.galaxyisland.util.QuickAction) {
        val q = com.galaxyisland.util.QuickActions
        // Toggles keep the panel open; everything else closes it.
        if (action != com.galaxyisland.util.QuickAction.TORCH && action != com.galaxyisland.util.QuickAction.RINGER) q.closePanel.value++
        when (action) {
            com.galaxyisland.util.QuickAction.TORCH -> {
                val on = app.hub.get(com.galaxyisland.model.FlashlightActivity.KEY) != null
                if (!q.setTorch(context, !on)) info("Flashlight unavailable", "The camera may be in use")
            }
            com.galaxyisland.util.QuickAction.SCREENSHOT -> {
                // Let the panel close first so the island isn't in the picture.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    if (!q.screenshot()) info("Screenshot needs the accessibility host", "Turn it on in Permissions")
                }, 450)
            }
            com.galaxyisland.util.QuickAction.CAMERA -> if (!q.camera(context)) info("Couldn't open the camera", "")
            com.galaxyisland.util.QuickAction.RINGER -> q.cycleRinger(context)
            com.galaxyisland.util.QuickAction.TIMER -> app.timer.startCountdown(5 * 60_000L)
            com.galaxyisland.util.QuickAction.STOPWATCH -> app.timer.startStopwatch()
        }
    }

    /** Prefer the phone app's own button; otherwise use Android's mute and report if it was refused. */
    override fun callMute(call: CallActivity) {
        val own = call.actions.firstOrNull { a -> MUTE_WORDS.any { it in a.label.lowercase() } }
        if (own?.intent != null) { own.intent.sendSafely(context); return }
        val target = !CallAudio.isMuted(context)
        if (!CallAudio.setMuted(context, target)) info("Can't mute from here", "Your phone app keeps control of the microphone")
    }

    /** App's own hang-up button; for normal phone calls Android's TelecomManager.endCall(). */
    override fun callEnd(call: CallActivity) {
        val own = call.actions.firstOrNull { a -> END_WORDS.any { it in a.label.lowercase() } }
        if (own?.intent != null) { own.intent.sendSafely(context); return }
        if (call.packageName in PHONE_APPS && PhoneControl.endCall(context)) return
        info("Can't hang up from the island", com.galaxyisland.i18n.t("{0} doesn't allow it — opening the call", call.appLabel))
        open(call)
    }

    override fun hide(activity: LiveActivity) {
        if (activity.key == app.hub.snapshot.value.transient?.key) app.hub.dismissTransient()
        else app.hub.hide(activity.key)
    }

    /** Removes the notification itself (like swiping it away in the panel). */
    override fun clearNotification(alert: NotificationAlert) {
        val sbnKey = alert.key.removePrefix("notif:")
        app.listener?.let { l -> runCatching { l.cancelNotification(sbnKey) } }
        app.hub.removeTransient(alert.key)
    }

    override fun callSpeaker(call: CallActivity) {
        val own = call.actions.firstOrNull { a -> SPEAKER_WORDS.any { it in a.label.lowercase() } }
        if (own?.intent != null) { own.intent.sendSafely(context); return }
        val target = !CallAudio.isSpeaker(context)
        if (!CallAudio.setSpeaker(context, target)) info("Can't switch speaker from here", "Open the call to change audio")
    }

    private fun info(title: String, sub: String) {
        app.hub.flash(StatusAlert(StatusKind.INFO, title, sub, feature = Feature.CALLS, key = "status:callinfo"), 2500)
    }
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
