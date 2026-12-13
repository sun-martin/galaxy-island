package com.galaxyisland.notify

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.galaxyisland.model.CallActivity
import com.galaxyisland.model.IslandAction
import com.galaxyisland.model.LiveActivity
import com.galaxyisland.model.LiveUpdateActivity
import com.galaxyisland.model.NavigationActivity
import com.galaxyisland.model.NotificationAlert
import com.galaxyisland.model.ReplyTarget
import com.galaxyisland.model.ProgressActivity
import com.galaxyisland.model.RecordingActivity
import com.galaxyisland.model.TimerActivity
import com.galaxyisland.settings.IslandConfig
import com.galaxyisland.util.AppInfoCache
import com.galaxyisland.util.loadBitmap
import com.galaxyisland.util.vividColor

/** Result of classifying one notification. */
sealed interface Parsed {
    data class Ongoing(val activity: LiveActivity) : Parsed
    data class Alert(val alert: NotificationAlert) : Parsed
    data object Ignore : Parsed
}

/**
 * Turns StatusBarNotifications into island activities using only public Notification fields
 * (category, template, extras, chronometer, progress, actions).
 */
class NotificationParser(
    private val context: Context,
    private val appInfo: AppInfoCache,
) {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    /** Why the last notification was ignored (shown in the notification log). */
    var lastReason = ""
        private set

    private fun ignore(reason: String): Parsed { lastReason = reason; return Parsed.Ignore }

    fun parse(
        sbn: StatusBarNotification,
        ranking: NotificationListenerService.Ranking?,
        config: IslandConfig,
        isNewPost: Boolean,
    ): Parsed {
        lastReason = ""
        val n = sbn.notification ?: return ignore("empty notification")
        val pkg = sbn.packageName
        if (pkg == context.packageName) return ignore("Universe Island itself")
        val extras = n.extras ?: Bundle()
        val template = extras.getString(Notification.EXTRA_TEMPLATE) ?: ""
        val ongoing = sbn.isOngoing || (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val appLabel = appInfo.label(pkg)

        // Media notifications are handled by MediaTracker through the session itself.
        if (template.endsWith("MediaStyle") || n.category == Notification.CATEGORY_TRANSPORT) return ignore("media (shown via music player)")

        // 1. Calls (phone app, WhatsApp, Telegram, Messenger, Signal… all use CallStyle or CATEGORY_CALL),
        //    plus voice/meeting apps that use a plain ongoing notification (Discord, Teams, Zoom, Meet, Slack…)
        val channelLc = n.channelId.orEmpty().lowercase()
        val voiceLike = pkg in VOIP_APPS && ongoing && (
            CALL_HINTS.any { it in channelLc } || CALL_HINTS.any { it in title.lowercase() } || CALL_HINTS.any { it in text.lowercase() }
            )
        val missed = n.category == CATEGORY_MISSED_CALL ||
            MISSED_WORDS.any { it in title.lowercase() || it in text.lowercase() }
        val actionLabels = n.actions.orEmpty().mapNotNull { it.title?.toString()?.lowercase() }
        val hasAnswer = actionLabels.any { l -> ANSWER_WORDS.any { it in l } }
        val ringing = hasAnswer || RING_HINTS.any { it in channelLc }
        // A live call: in progress, ringing full-screen, or offering an Answer button.
        val liveCall = ongoing || n.fullScreenIntent != null || ringing || template.endsWith("CallStyle")
        if (!missed && liveCall && (n.category == Notification.CATEGORY_CALL || template.endsWith("CallStyle") || voiceLike ||
                (ringing && pkg in VOIP_APPS) || (ringing && pkg in com.galaxyisland.overlay.PHONE_APPS))
        ) {
            return Parsed.Ongoing(parseCall(sbn, n, extras, title, text, appLabel))
        }

        // 2. Turn-by-turn navigation
        if (ongoing && (pkg in NAV_PACKAGES || n.category == CATEGORY_NAVIGATION)) {
            val icon = n.getLargeIcon()?.loadBitmap(context, 128)
            val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
            val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()
            val info = com.galaxyisland.nav.NavParser.parse(title, text, subText, big, textLines)
            return Parsed.Ongoing(
                NavigationActivity(
                    key = sbn.key, instruction = info.instruction.ifEmpty { "Navigating" },
                    detail = if (text != info.instruction) text else "",
                    eta = subText, icon = icon, appLabel = appLabel, packageName = pkg,
                    contentIntent = n.contentIntent, actions = actionsOf(n, 2),
                    distance = info.distance, maneuver = info.maneuver, stops = info.stops, lines = info.lines,
                )
            )
        }

        // 3. Screen recording
        val channel = n.channelId.orEmpty().lowercase()
        val voice = pkg in VOICE_RECORDERS
        if (ongoing && (voice || pkg.contains("screenrecord", true) || channel.contains("screen_record") ||
                channel.contains("screenrecord"))
        ) {
            val start = if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) n.`when` else sbn.postTime
            return Parsed.Ongoing(
                RecordingActivity(
                    key = sbn.key, startedAtWall = start, title = title.ifEmpty { if (voice) "Voice recording" else "Screen recording" },
                    actions = actionsOf(n), packageName = pkg, contentIntent = n.contentIntent,
                )
            )
        }

        // 4. Running timers / stopwatches from clock apps
        val chrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.`when` > 0
        if (ongoing && n.category != Notification.CATEGORY_ALARM && (chrono || pkg in CLOCK_APPS)) {
            val words = (channelLc + " " + title + " " + text).lowercase()
            val countDown = if (chrono) extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
            else TIMER_WORDS.any { it in words } && STOPWATCH_WORDS.none { it in words }
            val acts = actionsOf(n, 3)
            // A "Resume/Continue/Start" button means it's paused right now.
            val paused = acts.any { a -> RESUME_WORDS.any { it in a.label.lowercase() } }
            val shownMs = parseClock(title) ?: parseClock(text) ?: parseClock(subText)
            val now = System.currentTimeMillis()
            val label = when {
                chrono && title.isNotEmpty() && parseClock(title) == null -> title
                countDown -> "Timer"
                else -> "Stopwatch"
            }
            val activity = when {
                chrono && !paused -> TimerActivity(
                    sbn.key, label, countDown, n.`when`, null, null, false, pkg, n.contentIntent, acts,
                )
                shownMs != null -> TimerActivity(
                    sbn.key, label, countDown,
                    anchorWall = if (countDown) now + shownMs else now - shownMs,
                    totalMs = null, pausedValueMs = if (paused) shownMs else null, isOwn = false,
                    packageName = pkg, contentIntent = n.contentIntent, actions = acts,
                )
                else -> TimerActivity(
                    sbn.key, label, countDown, now, null, null, false, pkg, n.contentIntent, acts, timeKnown = false,
                )
            }
            return Parsed.Ongoing(activity)
        }

        // 4b. Alarm ringing (Samsung Clock, Google Clock…): snooze / dismiss right from the island
        if (n.category == Notification.CATEGORY_ALARM && (ongoing || n.fullScreenIntent != null) && n.actions.orEmpty().isNotEmpty()) {
            return Parsed.Ongoing(
                LiveUpdateActivity(
                    key = sbn.key, title = title.ifEmpty { "Alarm" }, text = text, chip = "Alarm",
                    progress = null, icon = null, appIcon = appInfo.icon(pkg), appLabel = appLabel,
                    actions = actionsOf(n, 3), packageName = pkg, contentIntent = n.contentIntent ?: n.fullScreenIntent,
                )
            )
        }

        // 5. Rides, deliveries and Android 16 Live Updates (promoted ongoing notifications)
        val promoted = extras.getBoolean(EXTRA_REQUEST_PROMOTED) || (n.flags and FLAG_PROMOTED_ONGOING) != 0
        if (ongoing && (promoted || pkg in LIVE_APPS)) {
            val maxP = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val p = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            val chip = extras.getCharSequence(EXTRA_SHORT_CRITICAL_TEXT)?.toString()
                ?: subText.ifEmpty { if (maxP > 0) "${p * 100 / maxP}%" else "" }
            return Parsed.Ongoing(
                LiveUpdateActivity(
                    key = sbn.key, title = title.ifEmpty { appLabel }, text = text, chip = chip,
                    progress = if (maxP > 0) (p.toFloat() / maxP).coerceIn(0f, 1f) else null,
                    icon = n.getLargeIcon()?.loadBitmap(context, 128), appIcon = appInfo.icon(pkg),
                    appLabel = appLabel, actions = actionsOf(n), packageName = pkg, contentIntent = n.contentIntent,
                )
            )
        }

        // 6. Progress: downloads, app installs, uploads
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        if (ongoing && (max > 0 || indeterminate)) {
            val p = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            val label = when {
                pkg == "com.android.vending" || pkg == "com.sec.android.app.samsungapps" -> "Installing"
                pkg.contains("download", true) || channel.contains("download") -> "Downloading"
                else -> appLabel
            }
            return Parsed.Ongoing(
                ProgressActivity(
                    key = sbn.key, title = title.ifEmpty { label }, subtitle = text.ifEmpty { label },
                    appLabel = appLabel, appIcon = appInfo.icon(pkg),
                    progress = if (indeterminate || max <= 0) null else (p.toFloat() / max).coerceIn(0f, 1f),
                    packageName = pkg, contentIntent = n.contentIntent,
                )
            )
        }

        // 6. Everything else may become a transient alert
        // Clock apps' stopwatch/timer status is a live activity, never a message (no duplicate pop-up).
        if (pkg in CLOCK_APPS && n.category != Notification.CATEGORY_ALARM) return ignore("clock status (shown as stopwatch/timer)")
        if (ongoing) return ignore("ongoing, not a recognised live activity")
        if (!isNewPost) return ignore("update without new text")
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return ignore("group summary")
        if (pkg in config.excludedApps) return ignore("app muted on the island")
        if (ranking != null) {
            if (ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return ignore("silent / low importance")
            if (!ranking.matchesInterruptionFilter()) return ignore("blocked by Do Not Disturb")
        }
        if (title.isEmpty() && text.isEmpty()) return ignore("no text")
        return Parsed.Alert(parseAlert(sbn, n, extras, title, text, appLabel, config))
    }

    private fun parseCall(
        sbn: StatusBarNotification, n: Notification, extras: Bundle,
        title: String, text: String, appLabel: String,
    ): CallActivity {
        var caller = title
        var avatar: Bitmap? = null
        val answerOffered = n.actions.orEmpty().any { a -> ANSWER_WORDS.any { it in a.title?.toString()?.lowercase().orEmpty() } }
        var incoming = answerOffered || (n.fullScreenIntent != null && !extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        if (Build.VERSION.SDK_INT >= 31) {
            val person = parcelable<Person>(extras, Notification.EXTRA_CALL_PERSON)
            person?.name?.toString()?.takeIf { it.isNotBlank() }?.let { caller = it }
            avatar = person?.icon?.loadBitmap(context, 128)
            val type = extras.getInt(Notification.EXTRA_CALL_TYPE, 0)
            if (type != 0) incoming = type == Notification.CallStyle.CALL_TYPE_INCOMING ||
                type == Notification.CallStyle.CALL_TYPE_SCREENING || answerOffered
        }
        if (avatar == null) avatar = n.getLargeIcon()?.loadBitmap(context, 128)
        val started = if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.`when` > 0) n.`when` else null
        return CallActivity(
            key = "call:" + sbn.key,
            caller = caller.ifEmpty { "Call" },
            status = text.ifEmpty { if (incoming) "Incoming call" else "On call" },
            isIncoming = incoming,
            startedAtWall = if (incoming) null else started,
            avatar = avatar,
            appLabel = appLabel,
            actions = actionsOf(n, 5),
            packageName = sbn.packageName,
            contentIntent = n.contentIntent ?: n.fullScreenIntent,
        )
    }

    private fun parseAlert(
        sbn: StatusBarNotification, n: Notification, extras: Bundle,
        title: String, text: String, appLabel: String, config: IslandConfig,
    ): NotificationAlert {
        var t = title
        var body = text
        // MessagingStyle (WhatsApp, Messenger, Telegram, Signal, Google Messages…): newest message.
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        val last = messages?.lastOrNull() as? Bundle
        if (last != null) {
            last.getCharSequence("text")?.toString()?.let { body = it }
            val sender = if (Build.VERSION.SDK_INT >= 28) {
                parcelable<Person>(last, "sender_person")?.name?.toString()
            } else null
            val convo = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            val who = sender ?: last.getCharSequence("sender")?.toString()
            t = when {
                convo != null && who != null -> "$who · $convo"
                who != null -> who
                else -> t
            }
        } else {
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let { body = it }
        }

        val locked = keyguard?.isKeyguardLocked == true
        val secret = n.visibility == Notification.VISIBILITY_SECRET ||
            (n.visibility == Notification.VISIBILITY_PRIVATE && locked)
        val hide = !config.showNotificationContent || (locked && config.hideContentWhenLocked) || secret
        if (hide) {
            val pub = n.publicVersion?.extras
            t = pub?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel
            body = pub?.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "New notification"
        }
        val appIcon = appInfo.icon(sbn.packageName)
        val large = if (hide) null else n.getLargeIcon()?.loadBitmap(context, 128)
        return NotificationAlert(
            key = "notif:" + sbn.key,
            appLabel = appLabel,
            appIcon = appIcon,
            largeIcon = large,
            title = t.ifEmpty { appLabel },
            text = body,
            contentHidden = hide,
            postedAt = sbn.postTime,
            actions = if (hide) emptyList() else actionsOf(n),
            accentArgb = if (n.color != Notification.COLOR_DEFAULT && n.color != 0) n.color else appIcon?.vividColor(),
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            reply = if (hide) null else n.actions.orEmpty().firstOrNull { a ->
                a.actionIntent != null && a.remoteInputs.orEmpty().any { it.allowFreeFormInput }
            }?.let { a -> ReplyTarget(a.actionIntent, a.remoteInputs) },
        )
    }

    private fun actionsOf(n: Notification, max: Int = 3): List<IslandAction> =
        n.actions.orEmpty().take(max).mapNotNull { a ->
            val label = a.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            IslandAction(label, a.actionIntent, needsTextInput = !a.remoteInputs.isNullOrEmpty())
        }

    @Suppress("DEPRECATION")
    private inline fun <reified T : Parcelable> parcelable(b: Bundle, key: String): T? =
        if (Build.VERSION.SDK_INT >= 33) b.getParcelable(key, T::class.java) else b.getParcelable<T>(key)

    companion object {
        private const val CATEGORY_NAVIGATION = "navigation"
        private const val CATEGORY_MISSED_CALL = "missed_call"
        /** Voice recorders and live captions/transcribers shown like screen recording. */
        val VOICE_RECORDERS = setOf(
            "com.sec.android.app.voicenote", "com.google.android.apps.recorder", "com.coffeebeanventures.easyvoicerecorder",
            "com.samsung.android.app.notes", "com.otter.ai", "com.microsoft.office.onenote",
        )
        val CLOCK_APPS = setOf(
            "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock",
            "com.oneplus.deskclock", "com.miui.clock",
        )
        private val TIMER_WORDS = listOf("timer", "časovač", "casovac", "odpočet", "countdown", "minutka")
        private val STOPWATCH_WORDS = listOf("stopwatch", "stopky", "stoppuhr", "lap", "kolo")
        private val RESUME_WORDS = listOf("resume", "continue", "start", "pokrač", "spust", "weiter", "pokracovat")
        private val CLOCK_RE = Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?:[.,](\d{1,2}))?""")

        /** "1:02:03", "02:03", "02:03.45" → milliseconds. */
        fun parseClock(s: String): Long? {
            val m = CLOCK_RE.find(s) ?: return null
            val h = m.groupValues[1].toLongOrNull() ?: 0L
            val min = m.groupValues[2].toLong()
            val sec = m.groupValues[3].toLong()
            val frac = m.groupValues[4].let { if (it.isEmpty()) 0L else it.padEnd(2, '0').take(2).toLong() * 10 }
            return ((h * 60 + min) * 60 + sec) * 1000 + frac
        }
        private val ANSWER_WORDS = listOf("answer", "accept", "prijať", "prijat", "zdvihn", "přijmout", "annehmen", "join", "pripojiť")
        private val RING_HINTS = listOf("incoming", "ring", "prichádz", "call_invite", "calls_high")
        private val MISSED_WORDS = listOf("missed", "zmeškan", "nepřijat", "neprijat", "verpasst", "nieodebran")
        // Android 16 Live Updates (constants spelled out so older SDKs compile).
        private const val EXTRA_REQUEST_PROMOTED = "android.requestPromotedOngoing"
        private const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
        private const val FLAG_PROMOTED_ONGOING = 0x00040000
        val LIVE_APPS = setOf(
            "ee.mtakso.client", "com.ubercab", "com.ubercab.eats", "com.wolt.android", "com.glovo",
            "com.global.foodpanda.android", "com.deliveroo.orderapp", "com.lyft.android", "com.bolt.food",
            "sk.foodora", "com.google.android.apps.fitness", "com.strava", "com.flightradar24free",
            "com.sec.android.app.shealth", "com.nike.plusgps", "com.runtastic.android",
            // live sports scores
            "com.fotmob.android", "com.sofascore.results", "de.motain.iliga", "com.espn.score_center",
            "com.livescore", "com.flashscore.android",
            // e-scooters & bikes
            "com.limebike", "com.tier.app", "com.bird", "ee.mtakso.scooters", "com.dott.app",
            // travel & tickets
            "com.ryanair.cheapflights", "com.wizzair.WizzAirApp", "com.booking", "com.airbnb.android",
            "com.idos.idos", "sk.ims.mhd", "com.google.android.apps.walletnfcrel",
            // parcels & food
            "cz.packeta.app", "com.dpd.mobile", "com.bolt.courier", "com.mcdonalds.app",
            // screen sharing, casting, Find My, Samsung features
            "com.samsung.android.smartmirroring", "com.samsung.android.fmm", "com.google.android.apps.chromecast.app",
            "com.samsung.android.app.sharelive", "com.samsung.android.app.routines", "com.samsung.android.bixby.agent",
            // more delivery, taxi, transport
            "com.wolt.courier", "sk.hopin.taxi", "com.taxify.driver", "com.freenow.android", "com.blablacar.android",
            "com.flixbus.app", "cz.cd.mujvlak.an", "sk.zssk.app", "com.regiojet.app",
        )
        val VOIP_APPS = setOf(
            "com.discord", "com.microsoft.teams", "us.zoom.videomeetings", "com.google.android.apps.meetings",
            "com.google.android.apps.tachyon", "com.Slack", "com.skype.raider", "org.telegram.messenger",
            "com.whatsapp", "com.facebook.orca", "org.thoughtcrime.securesms", "com.viber.voip",
            "com.instagram.android", "com.snapchat.android", "com.facebook.katana", "jp.naver.line.android",
            "com.kakao.talk", "com.whatsapp.w4b", "com.microsoft.teams2", "com.webex.meetings", "com.gotomeeting",
        )
        private val CALL_HINTS = listOf("call", "voice", "meeting", "huddle", "hovor", "hlas", "stage")
        val NAV_PACKAGES = setOf(
            "com.google.android.apps.maps",
            "com.waze",
            "com.here.app.maps",
            "net.osmand",
            "net.osmand.plus",
            "com.sygic.aura",
            "cz.seznam.mapy",
            "com.tomtom.gplay.navapp", "com.mapfactor.navigator", "com.citymapper.app.release", "com.yandex.yandexnavi",
        )
    }
}
