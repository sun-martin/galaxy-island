package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.BuildConfigShim
import com.galaxyisland.IslandApp
import com.galaxyisland.overlay.ui.rememberWallClock
import com.galaxyisland.settings.Appearance
import com.galaxyisland.settings.Feature
import com.galaxyisland.settings.IslandStyle
import com.galaxyisland.timer.TimerMode
import com.galaxyisland.timer.formatDuration
import com.galaxyisland.timer.formatElapsed
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val app get() = IslandApp.instance

// ------------------------------------------------------------------ live activities

@Composable
fun FeaturesScreen(onBack: () -> Unit) {
    val config by app.settings.config.collectAsState()
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var micGranted by remember(tick) { mutableStateOf(PermissionState.read(ctx).microphone) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micGranted = ok
        if (ok) app.settings.update { it.copy(realVisualizer = true) }
    }
    OneUiScreen("Live activities", "Choose what the island shows", onBack) {
        group {
            Feature.entries.filter { it != Feature.HANDSFREE }.forEachIndexed { i, f ->
                if (i > 0) RowDivider()
                SwitchRow(f.title, f.description, checked = config.has(f)) { on ->
                    app.settings.update { c -> c.copy(features = if (on) c.features + f else c.features - f) }
                }
            }
        }
        group("Notifications") {
            SwitchRow("Show message content", "Off: only the app name and \"New notification\"",
                checked = config.showNotificationContent) { on -> app.settings.update { it.copy(showNotificationContent = on) } }
            RowDivider()
            SwitchRow("Hide content on lock screen", "Respects each app's private/secret visibility too",
                checked = config.hideContentWhenLocked) { on -> app.settings.update { it.copy(hideContentWhenLocked = on) } }
            RowDivider()
            SliderRow("Show notifications for", "${config.notificationSec} s", config.notificationSec.toFloat(), 2f..12f, 9) { v ->
                app.settings.update { it.copy(notificationSec = v.roundToInt()) }
            }
        }
        footnote("Do Not Disturb and each app's notification importance are respected: silent notifications never pop up on the island.")
        item { DoublePopupCard() }
        group("Pop-ups only on the island") {
            InfoText(
                "Android doesn't allow one app to switch off another app's pop-up. The only workaround is deleting the notification right after it arrives, and then you'd lose it from your notification panel. Instead, switch off the pop-up for each app below. The message still appears on the island, plays its sound and stays in your notification panel."
            )
            val installed = MESSAGING_APPS.filter { (pkg, _) ->
                runCatching { ctx.packageManager.getApplicationInfo(pkg, 0) }.isSuccess
            }
            if (installed.isEmpty()) InfoText("No supported messaging apps found.")
            installed.forEach { (pkg, name) ->
                RowDivider()
                NavRow(name, "Turn off \"Pop up\" (or \"Show as pop-up\")", trailing = "Open") {
                    runCatching {
                        ctx.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }
        footnote("On One UI: open the app, tap Notification categories (or the message category), and switch off \"Pop up\". Leave \"Show as pop-up\" off and \"Alert\" on. On the island, messages then show for the time set above (increase it if you like).")
        group("Navigation (Google Maps, Mapy.cz, Waze…)") {
            val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) app.settings.update { it.copy(navMiniMap = true) }
            }
            SwitchRow(
                "Mini map",
                if (com.galaxyisland.nav.hasLocation(ctx)) "Your live position on a small map when you open the navigation island"
                else "Shows your live position — needs location permission",
                checked = config.navMiniMap && com.galaxyisland.nav.hasLocation(ctx),
            ) { on ->
                if (on && !com.galaxyisland.nav.hasLocation(ctx)) locLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                else app.settings.update { it.copy(navMiniMap = on) }
            }
        }
        footnote("The island shows the turn arrow, the distance to the turn (\"in 200 m turn left\") and, on public transport, how many stops are left — exactly what your map app puts in its navigation notification. The mini map uses OpenStreetMap and shows where you are, not the route inside Google Maps (Android doesn't let apps see each other's screens). If it stops following you while Maps is open, set Location to \"Allow all the time\" in App info.")
        group("Music") {
            SwitchRow(
                "Real audio visualizer",
                if (micGranted) "Bars follow the actual sound (uses the Visualizer API)" else "Needs microphone permission — no audio is recorded or stored",
                checked = config.realVisualizer && micGranted,
            ) { on ->
                if (on && !micGranted) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                else app.settings.update { it.copy(realVisualizer = on) }
            }
        }
        footnote("Without it, the bars play a tempo animation while music is playing and rest when paused. Android only exposes the system audio spectrum through the microphone permission; the app never records.")
        group("Charging") {
            SwitchRow("Keep showing while charging", "Off: a short charging animation when you plug in",
                checked = config.chargingPersistent) { on -> app.settings.update { it.copy(chargingPersistent = on) } }
        }
        if (config.excludedApps.isNotEmpty()) {
            group("Muted apps") {
                config.excludedApps.sorted().forEachIndexed { i, pkg ->
                    if (i > 0) RowDivider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app.appInfo.label(pkg), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                            Text(pkg, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { app.settings.update { it.copy(excludedApps = it.excludedApps - pkg) } }) { Text(t("Unmute")) }
                    }
                }
            }
        }
        footnote("Long-press a notification on the island and choose \"Mute app\" to stop an app from appearing.")
    }
}

private val MESSAGING_APPS = listOf(
    "com.whatsapp" to "WhatsApp",
    "com.whatsapp.w4b" to "WhatsApp Business",
    "com.facebook.orca" to "Messenger",
    "com.instagram.android" to "Instagram",
    "org.telegram.messenger" to "Telegram",
    "org.thoughtcrime.securesms" to "Signal",
    "com.viber.voip" to "Viber",
    "com.snapchat.android" to "Snapchat",
    "com.discord" to "Discord",
    "com.samsung.android.messaging" to "Samsung Messages",
    "com.google.android.apps.messaging" to "Google Messages",
    "com.microsoft.teams" to "Teams",
    "com.google.android.gm" to "Gmail",
    "com.sec.android.app.clockpackage" to "Clock (stopwatch & timer)",
    "com.google.android.deskclock" to "Google Clock",
)

// ------------------------------------------------------------------ appearance

private val accents = listOf(
    0xFF3E91FFL, 0xFF30D158L, 0xFFFF9F0AL, 0xFFFF375FL, 0xFFBF5AF2L, 0xFF64D2FFL, 0xFFFFD60AL, 0xFFFFFFFFL,
)

@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val config by app.settings.config.collectAsState()
    val ctx = LocalContext.current
    var sample by remember { mutableStateOf(Sample.MUSIC) }
    OneUiScreen("Appearance", "Size, position, colours and style", onBack) {
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                PhoneTopPreview(sampleSnapshot(sample), config)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Sample.entries.filter { it != Sample.LIVE }.forEach { s ->
                        FilterChip(selected = sample == s, onClick = { sample = s }, label = { Text(t(s.label)) })
                    }
                }
            }
        }
        group("Style") {
            IslandStyle.entries.forEachIndexed { i, st ->
                if (i > 0) RowDivider()
                ChoiceRow(st.title, st.description, config.style == st) { app.settings.update { it.copy(style = st) } }
            }
        }
        group("Colour mode") {
            Appearance.entries.forEachIndexed { i, ap ->
                if (i > 0) RowDivider()
                ChoiceRow(ap.title, null, config.appearance == ap) { app.settings.update { it.copy(appearance = ap) } }
            }
        }
        group("Accent colour") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                accents.forEach { argb ->
                    val selected = config.accent == argb
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(Color(argb.toInt()))
                            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { app.settings.update { it.copy(accent = argb) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) Icon(Icons.Rounded.Check, null, tint = if (argb == 0xFFFFFFFFL) Color.Black else Color.White)
                    }
                }
            }
        }
        group("Size & position") {
            NavRow(
                "Locate front camera",
                if (config.hasManualCamera) "Using your saved position" else "Automatic — tap to check or fine-tune",
                Icons.Rounded.CenterFocusStrong, Color(0xFF3E91FF),
            ) { ctx.startActivity(android.content.Intent(ctx, CameraLocatorActivity::class.java)) }
            RowDivider()
            SliderRow("Size", "${(config.scale * 100).roundToInt()}%", config.scale, 0.8f..1.3f, 9) { v ->
                app.settings.update { it.copy(scale = (v * 20).roundToInt() / 20f) }
            }
            RowDivider()
            SliderRow("Width", signedDp(config.widthExtraDp), config.widthExtraDp.toFloat(), -40f..60f, 19) { v ->
                app.settings.update { it.copy(widthExtraDp = v.roundToInt()) }
            }
            RowDivider()
            SliderRow("Height", signedDp(config.heightExtraDp), config.heightExtraDp.toFloat(), -8f..16f, 23) { v ->
                app.settings.update { it.copy(heightExtraDp = v.roundToInt()) }
            }
            RowDivider()
            SliderRow("Vertical offset", "${config.offsetYdp} dp", config.offsetYdp.toFloat(), -10f..40f, 49) { v ->
                app.settings.update { it.copy(offsetYdp = v.roundToInt()) }
            }
            RowDivider()
            SliderRow("Horizontal offset", "${config.offsetXdp} dp", config.offsetXdp.toFloat(), -40f..40f, 79) { v ->
                app.settings.update { it.copy(offsetXdp = v.roundToInt()) }
            }
        }
        footnote("The island centres itself on your camera automatically using Android's DisplayCutout API. Offsets are only for fine-tuning.")
        group("Behaviour") {
            SwitchRow("Always show the island", "Keep a small black pill around the camera even when nothing is active",
                checked = config.showWhenIdle) { on -> app.settings.update { it.copy(showWhenIdle = on) } }
            RowDivider()
            SwitchRow("Quick actions", "Tap the small island when nothing is playing: flashlight, screenshot, camera, sound mode, timer (needs \"Always show the island\")",
                checked = config.quickActions) { on -> app.settings.update { it.copy(quickActions = on) } }
            RowDivider()
            SwitchRow("Hide in landscape", "The camera is at the side in landscape, so the island hides",
                checked = config.hideInLandscape) { on -> app.settings.update { it.copy(hideInLandscape = on) } }
        }
        item {
            TextButton(onClick = { app.settings.reset() }, modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(t("Reset all settings to default"))
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(t(title), fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(t(subtitle), fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(
            Modifier.size(22.dp).clip(CircleShape)
                .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        }
    }
}

private fun signedDp(v: Int) = if (v > 0) "+$v dp" else "$v dp"

// ------------------------------------------------------------------ animation

@Composable
fun AnimationScreen(onBack: () -> Unit) {
    val config by app.settings.config.collectAsState()
    OneUiScreen("Animation & gestures", "How the island moves and responds", onBack) {
        item {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                PhoneTopPreview(sampleSnapshot(Sample.TIMER), config)
            }
        }
        footnote("Long-press the preview to feel the current spring settings.")
        group("Motion") {
            SliderRow("Animation speed", "%.1f×".format(config.animationSpeed), config.animationSpeed, 0.5f..2f, 14) { v ->
                app.settings.update { it.copy(animationSpeed = (v * 10).roundToInt() / 10f) }
            }
            RowDivider()
            SliderRow("Bounciness", "${(config.bounciness * 100).roundToInt()}%", config.bounciness, 0f..1f, 9) { v ->
                app.settings.update { it.copy(bounciness = (v * 10).roundToInt() / 10f) }
            }
            RowDivider()
            SliderRow("Auto-collapse after", "${config.autoCollapseSec} s", config.autoCollapseSec.toFloat(), 2f..20f, 17) { v ->
                app.settings.update { it.copy(autoCollapseSec = v.roundToInt()) }
            }
        }
        group("Samsung effects") {
            SwitchRow("Edge lighting", "Light ripple when the island opens and a glow running around its edge",
                checked = config.edgeLighting) { on -> app.settings.update { it.copy(edgeLighting = on) } }
            RowDivider()
            SwitchRow("Tap to open big island", "Tap shows controls (play, skip, like…). Long-press opens the app. Off = iPhone behaviour",
                checked = config.tapToExpand) { on -> app.settings.update { it.copy(tapToExpand = on) } }
        }
        group("Feedback") {
            SwitchRow("Haptic feedback", "Subtle vibration on taps, expand and alerts", checked = config.haptics,
                icon = Icons.Rounded.Vibration) { on -> app.settings.update { it.copy(haptics = on) } }
        }
        group("Gestures") {
            GestureRow("Tap", if (config.tapToExpand) "Open the big island with controls; tap it again to open the app" else "Open the app behind the activity")
            RowDivider()
            GestureRow(if (config.tapToExpand) "Long-press" else "Long-press or swipe down",
                if (config.tapToExpand) "Open the app directly" else "Expand for controls (play/pause, timer, call buttons…)")
            RowDivider()
            GestureRow("Swipe down", "Expand for controls")
            RowDivider()
            GestureRow("Swipe left / right", "Switch between running activities")
            RowDivider()
            GestureRow("Swipe up", "Dismiss a notification or collapse")
            RowDivider()
            GestureRow("Tap outside", "Collapse the expanded island")
            RowDivider()
            GestureRow("Tap the small bubble", "Bring the second activity to the front")
        }
    }
}

@Composable
private fun GestureRow(gesture: String, action: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(t(gesture), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        Text(t(action), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------ timer

@Composable
fun TimerScreen(onBack: () -> Unit) {
    val state by app.timer.state.collectAsState()
    var minutes by remember { mutableIntStateOf(5) }
    val now = rememberWallClock(200)
    val running = state.mode != TimerMode.NONE
    OneUiScreen("Timer & stopwatch", "Lives in the island while it runs", onBack) {
        item {
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val v = state.valueAt(now)
                Text(
                    when (state.mode) {
                        TimerMode.NONE -> formatDuration(minutes * 60_000L)
                        TimerMode.COUNTDOWN -> formatDuration(v)
                        TimerMode.STOPWATCH -> formatElapsed(v)
                    },
                    fontSize = 64.sp, fontWeight = FontWeight.Light,
                    color = if (running) Color(0xFFFF9F0A) else MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Text(
                    when {
                        state.mode == TimerMode.NONE -> "Ready"
                        !state.running -> "Paused"
                        state.mode == TimerMode.COUNTDOWN -> "Timer running"
                        else -> "Stopwatch running"
                    },
                    fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                if (!running) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { minutes = (minutes - 1).coerceAtLeast(1) }) { Text(t("−1 min")) }
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(onClick = { minutes = (minutes + 1).coerceAtMost(600) }) { Text(t("+1 min")) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { app.timer.startCountdown(minutes * 60_000L) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9F0A)),
                        ) { Text(t("Start timer")) }
                        OutlinedButton(onClick = { app.timer.startStopwatch() }) { Text(t("Stopwatch")) }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { app.timer.toggle() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9F0A)),
                        ) { Text(if (state.running) "Pause" else "Resume") }
                        if (state.mode == TimerMode.COUNTDOWN) OutlinedButton(onClick = { app.timer.addMillis(60_000) }) { Text(t("+1:00")) }
                        OutlinedButton(onClick = { app.timer.cancel() }) { Text(if (state.mode == TimerMode.STOPWATCH) "Reset" else "Cancel") }
                    }
                }
            }
        }
        group("Quick start") {
            listOf(1, 3, 5, 10, 15, 25, 45, 60).chunked(4).forEachIndexed { i, row ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { m ->
                        OutlinedButton(onClick = { app.timer.startCountdown(m * 60_000L) }, modifier = Modifier.weight(1f)) {
                            Text(t("{0} min", m), fontSize = 15.sp)
                        }
                    }
                }
            }
        }
        footnote("When a timer ends you get a sound, a vibration and an alert on the island — even if Universe Island was closed. For to-the-second accuracy allow \"Alarms & reminders\" in Permissions.\n\nRunning timers and stopwatches from clock apps that show a live counter in their notification appear on the island automatically.")
    }
}

// ------------------------------------------------------------------ permissions

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var refresh by remember { mutableIntStateOf(0) }
    val p = remember(tick, refresh) { PermissionState.read(ctx) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val phoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    OneUiScreen("Permissions", "What each one is for — nothing is bypassed", onBack) {
        group("Required") {
            PermissionRow(
                Icons.Rounded.NotificationsActive, Color(0xFF5E5CE6), "Notification access", p.notificationAccess,
                "Reads notifications to show messages, calls, navigation, downloads and timers, and lets the island see and control music sessions. Nothing leaves your phone.",
            ) { SystemScreens.notificationAccess(ctx) }
        }
        group("Choose how the island is drawn") {
            PermissionRow(
                Icons.Rounded.Accessibility, Color(0xFF0A84FF), "Accessibility host (recommended)", p.accessibility,
                "The only way Android lets an app draw above the status bar — where the camera is — so the island can be tapped. The service cannot read the screen, see what you type or act for you.",
                buttonLabel = "Open Accessibility → Installed apps → Universe Island",
            ) { SystemScreens.accessibility(ctx) }
            RowDivider()
            PermissionRow(
                Icons.Rounded.Layers, Color(0xFF64D2FF), "Display over other apps", p.overlay,
                "Fallback if you don't want the accessibility host. The island is drawn under the status bar, so on some One UI versions taps on it may pull down the notification panel instead; use the vertical offset in Appearance if needed.",
            ) { SystemScreens.overlay(ctx) }
        }
        footnote("Greyed-out switch? Android 13+ restricts these settings for apps installed from an APK. Open App info, tap ⋮ (top right) → \"Allow restricted settings\", then try again.")
        item {
            TextButton(onClick = { SystemScreens.appInfo(ctx) }, modifier = Modifier.padding(horizontal = 20.dp)) { Text(t("Open App info")) }
        }
        group("Optional") {
            if (Build.VERSION.SDK_INT >= 33) {
                PermissionRow(
                    Icons.Rounded.Notifications, Color(0xFFFF375F), "Post notifications", p.postNotifications,
                    "Only used for the \"timer finished\" alert with sound.",
                ) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                RowDivider()
            }
            PermissionRow(
                Icons.Rounded.Call, Color(0xFF34C759), "Phone calls", p.phoneCalls,
                "Lets the island's red End button hang up normal phone calls. Universe Island never makes calls or reads your call log.",
            ) { phoneLauncher.launch(Manifest.permission.ANSWER_PHONE_CALLS) }
            RowDivider()
            PermissionRow(
                Icons.Rounded.Alarm, Color(0xFFFF9F0A), "Alarms & reminders", p.exactAlarms,
                "Makes timers end exactly on time while the phone sleeps. Without it Android may deliver the alarm a little late.",
            ) { SystemScreens.exactAlarms(ctx) }
            RowDivider()
            PermissionRow(
                Icons.Rounded.Mic, Color(0xFFBF5AF2), "Microphone", p.microphone,
                "Only for the optional real audio visualizer. Android requires this permission to read the output spectrum; nothing is recorded.",
            ) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            RowDivider()
            PermissionRow(
                Icons.Rounded.BatteryChargingFull, Color(0xFF30D158), "Unrestricted battery", p.batteryUnrestricted,
                "Stops One UI from putting the island to sleep. Universe Island has no polling loops; it reacts to system events only.",
            ) { SystemScreens.ignoreBatteryOptimizations(ctx) }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector, color: Color, title: String, granted: Boolean, why: String,
    buttonLabel: String = "Allow", onRequest: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color)
            Spacer(Modifier.width(14.dp))
            Text(t(title), fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(
                if (granted) "Allowed" else "Off", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = if (granted) Color(0xFF30D158) else Color(0xFFFF9F0A),
            )
        }
        Text(t(why), fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, start = 48.dp))
        if (!granted) {
            Button(onClick = onRequest, modifier = Modifier.padding(top = 10.dp, start = 48.dp)) {
                Text(t(buttonLabel), fontSize = 15.sp)
            }
        }
    }
}

// ------------------------------------------------------------------ battery

@Composable
fun BatteryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    val p = remember(tick) { PermissionState.read(ctx) }
    OneUiScreen("Battery optimisation", "Keep the island alive on One UI", onBack) {
        group {
            Column(Modifier.padding(20.dp)) {
                Text(
                    if (p.batteryUnrestricted) "Universe Island is unrestricted ✓" else "Universe Island may be put to sleep",
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    color = if (p.batteryUnrestricted) Color(0xFF30D158) else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(t("One UI aggressively stops background apps. If the island disappears after a while, allow the steps below. Universe Island itself uses no wake locks, no polling and no foreground service: it only reacts to events Android already sends."),
                    fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!p.batteryUnrestricted) {
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { SystemScreens.ignoreBatteryOptimizations(ctx) }) { Text(t("Allow unrestricted battery")) }
                }
            }
        }
        group("On your Galaxy (One UI 6–8)") {
            Step(1, "Settings → Apps → Universe Island → Battery → choose \"Unrestricted\".")
            RowDivider()
            Step(2, "Settings → Battery → Background usage limits → Never auto sleeping apps → + → add Universe Island.")
            RowDivider()
            Step(3, "Make sure Universe Island is NOT in \"Sleeping apps\" or \"Deep sleeping apps\".")
            RowDivider()
            Step(4, "Optional: open Recents, tap the Universe Island icon → \"Keep open\" (lock) so clearing recents doesn't stop it.")
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { SystemScreens.appInfo(ctx) }) { Text(t("App info")) }
                OutlinedButton(onClick = { SystemScreens.appNotifications(ctx) }) { Text(t("App notifications")) }
            }
        }
        footnote("Always On Display: Android does not let third-party apps draw on the AOD screen, so the island is shown only while the screen is on.")
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Text("$n", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Text(t(text), fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

// ------------------------------------------------------------------ about

@Composable
fun AboutScreen(onBack: () -> Unit) {
    OneUiScreen("About", "Universe Island ${BuildConfigShim.versionName(LocalContext.current)}", onBack) {
        group("What Android does not allow — and what we do instead") {
            Limit("Copy to clipboard feedback", "Since Android 10 only the app in front can read the clipboard, so a background island can't detect copies. Android 13+ already shows its own copy confirmation.")
            RowDivider()
            Limit("Mute / speaker during calls", "Only the default phone app can control the call audio route. The island shows the call app's own notification buttons (answer, decline, hang up and any others it offers).")
            RowDivider()
            Limit("Inline reply", "Typing needs a keyboard window above other apps. \"Reply\" opens the conversation in the real app instead.")
            RowDivider()
            Limit("Always On Display", "Third-party apps can't draw on AOD. The island appears when the screen is on.")
            RowDivider()
            Limit("Background blur", "Apps can't blur other apps' content behind an overlay; the island uses shadows, glow and depth instead.")
            RowDivider()
            Limit("Navigation & screen recording", "Detected from the apps' ongoing notifications (Google Maps, Waze, HERE, OsmAnd, Sygic, Mapy.cz, Samsung/Android screen recorders). What's shown is what those apps put in their notification.")
        }
        group("Updates") {
            UpdateCard(autoCheck = false)
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val ctx = LocalContext.current
            NavRow("Check for updates", "Installs over this version, settings are kept") {
                scope.launch { com.galaxyisland.update.Updater.check(ctx, force = true) }
            }
        }
        group("Privacy") {
            InfoText("Everything happens on your phone. No analytics, no ads, no accounts. The only internet use is checking GitHub for a new version and downloading it when you tap Update. Notification content is only kept in memory while it is on screen.")
        }
        group("Built with") {
            InfoText("Kotlin · Jetpack Compose · NotificationListenerService · MediaSession · DisplayCutout · WindowManager overlays · AudioDeviceCallback · ConnectivityManager · BatteryManager · AlarmManager")
        }
    }
}

@Composable
private fun Limit(title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(t(title), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(t(text), fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
