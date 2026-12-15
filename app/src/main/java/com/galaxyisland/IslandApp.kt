package com.galaxyisland

import android.app.Application
import com.galaxyisland.core.ActivityHub
import com.galaxyisland.core.SystemSignals
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.model.TimerActivity
import com.galaxyisland.settings.Feature
import com.galaxyisland.settings.SettingsRepository
import com.galaxyisland.timer.TimerController
import com.galaxyisland.timer.TimerMode
import com.galaxyisland.timer.formatDuration
import com.galaxyisland.util.AppInfoCache
import com.galaxyisland.util.Haptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class IslandApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settings: SettingsRepository private set
    lateinit var hub: ActivityHub private set
    lateinit var timer: TimerController private set
    lateinit var signals: SystemSignals private set
    lateinit var appInfo: AppInfoCache private set

    /** Set by the notification listener while it can control media sessions. */
    var mediaTracker: com.galaxyisland.media.MediaTracker? = null

    /** The connected notification listener, used to clear a notification from the island. */
    var listener: com.galaxyisland.service.IslandNotificationListener? = null

    /** True while the accessibility host is connected; it takes over from the overlay host. */
    val accessibilityHostActive = MutableStateFlow(false)
    /** True while the notification listener is connected. */
    val listenerConnected = MutableStateFlow(false)
    /** True while the camera locator is open, so the island doesn't cover the lens. */
    val suspendIsland = MutableStateFlow(false)

    /** True while hands-free scrolling is listening in a feed app. */
    val handsFreeActive = MutableStateFlow(false)

    /** Bumped by the UI after the user returns from a permission screen, so hosts re-check. */
    val hostRefresh = MutableStateFlow(0)
    /** True while some host has the island window on screen. */
    val islandVisibleHost = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsRepository(this)
        com.galaxyisland.i18n.I18n.init(this)
        com.galaxyisland.mode.ModeStore.init(this)
        com.galaxyisland.student.StudentStore.init(this)
        com.galaxyisland.core.PopupTracker.init(this)
        com.galaxyisland.care.CareStore.init(this)
        com.galaxyisland.assistant.AssistantPrefs.init(this)
        com.galaxyisland.assistant.Reminders.init(this)
        com.galaxyisland.util.Notify.ensureChannels(this)
        // Simple mode notices when the phone is used, to spot a day that starts unusually late.
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    if (com.galaxyisland.mode.ModeStore.isSimple) com.galaxyisland.care.CareStore.markActive()
                }
            },
            android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_USER_PRESENT)
                addAction(android.content.Intent.ACTION_SCREEN_ON)
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        hub = ActivityHub(scope, settings.config)
        appInfo = AppInfoCache(this)
        signals = SystemSignals(this, hub, settings)
        timer = TimerController(this, scope) { finished ->
            hub.flash(
                StatusAlert(
                    StatusKind.TIMER_DONE, com.galaxyisland.i18n.t("{0} finished", com.galaxyisland.i18n.t(finished.label)),
                    formatDuration(finished.totalMs), 0f, feature = Feature.TIMER,
                    contentIntent = timer.openTimerIntent(),
                ),
                8000,
            )
            if (settings.current.haptics) Haptics.heavy(this)
        }
        scope.launch {
            timer.state.collect { s ->
                if (s.mode == TimerMode.NONE) {
                    hub.remove(OWN_TIMER_KEY)
                } else {
                    val countDown = s.mode == TimerMode.COUNTDOWN
                    hub.upsert(
                        TimerActivity(
                            key = OWN_TIMER_KEY,
                            label = s.label,
                            countDown = countDown,
                            anchorWall = s.anchorWall,
                            totalMs = if (countDown) s.totalMs else null,
                            pausedValueMs = if (s.running) null else s.pausedValueMs,
                            isOwn = true,
                            packageName = null,
                            contentIntent = timer.openTimerIntent(),
                        )
                    )
                }
            }
        }
    }

    companion object {
        const val OWN_TIMER_KEY = "own_timer"
        lateinit var instance: IslandApp private set
    }
}
