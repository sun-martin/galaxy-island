package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.IslandApp

enum class Screen {
    HOME, FEATURES, APPEARANCE, ANIMATION, TIMER, HANDSFREE, PERMISSIONS, BATTERY, ABOUT, LOG,
    /** Mode switch, assistant (Standard) and the Simple-mode screens. */
    MODE, ASSISTANT, COMPANION, MEDICINES, FAMILY,
    /** Language picker and the Student-mode screens. */
    LANGUAGE, TIMETABLE, SCHOOL_TASKS, STUDY, GRADES, CALENDAR,
    /** The full island settings, reached from the Simple-mode home. */
    CLASSIC,
}

/** Changes every time the activity resumes, so permission states are re-read. */
val LocalResumeTick = compositionLocalOf { 0 }

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)
    private var requestedScreen by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestedScreen = screenFrom(intent)
        setContent {
            GalaxyTheme {
                CompositionLocalProvider(LocalResumeTick provides resumeTick) {
                    AppRoot(requestedScreen) { requestedScreen = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedScreen = screenFrom(intent)
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        IslandApp.instance.hostRefresh.value++
    }

    private fun screenFrom(i: Intent?): Screen? = when (i?.getStringExtra(EXTRA_SCREEN)) {
        "timer" -> Screen.TIMER
        "permissions" -> Screen.PERMISSIONS
        "handsfree" -> Screen.HANDSFREE
        "assistant" -> Screen.ASSISTANT
        "family" -> Screen.FAMILY
        "companion" -> Screen.COMPANION
        "simple" -> Screen.HOME
        "student" -> Screen.HOME
        else -> null
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
    }
}

@Composable
private fun AppRoot(requested: Screen?, consumed: () -> Unit) {
    val ctx = LocalContext.current
    val mode by com.galaxyisland.mode.ModeStore.mode.collectAsState()
    // First launch: the language, then the mode, before anything else.
    var langChosen by remember { mutableStateOf(com.galaxyisland.i18n.I18n.chosen) }
    if (!langChosen) {
        LanguageScreen(onBack = null) { langChosen = true }
        return
    }
    if (mode == null) {
        ModeChoiceScreen(onBack = null) { m -> com.galaxyisland.mode.ModeStore.set(ctx, m) }
        return
    }
    var onboarding by remember { mutableStateOf(!Onboarding.done(ctx)) }
    if (onboarding) {
        OnboardingScreen { onboarding = false }
        return
    }
    var stack by remember { mutableStateOf(listOf(Screen.HOME)) }
    LaunchedEffect(requested) {
        if (requested != null) {
            if (stack.last() != requested) stack = if (requested == Screen.HOME) listOf(Screen.HOME) else listOf(Screen.HOME, requested)
            consumed()
        }
    }
    val go: (Screen) -> Unit = { stack = stack + it }
    val back: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) }
    BackHandler(enabled = stack.size > 1, onBack = back)

    AnimatedContent(
        targetState = stack,
        transitionSpec = {
            val forward = targetState.size >= initialState.size
            (slideInHorizontally(tween(320)) { w -> if (forward) w / 4 else -w / 4 } + fadeIn(tween(260)))
                .togetherWith(slideOutHorizontally(tween(320)) { w -> if (forward) -w / 6 else w / 6 } + fadeOut(tween(180)))
        },
        contentKey = { it.last() },
        label = "nav",
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) { s ->
        when (s.last()) {
            Screen.HOME -> when (mode) {
                com.galaxyisland.mode.AppMode.SIMPLE -> SimpleHomeScreen(go)
                com.galaxyisland.mode.AppMode.STUDENT -> StudentHomeScreen(go)
                else -> HomeScreen(go)
            }
            Screen.LANGUAGE -> LanguageScreen(onBack = back) { back() }
            Screen.TIMETABLE -> TimetableScreen(back)
            Screen.SCHOOL_TASKS -> SchoolTasksScreen(back)
            Screen.STUDY -> StudyScreen(back)
            Screen.GRADES -> GradesScreen(back)
            Screen.CALENDAR -> StudentCalendarScreen(back) { go(Screen.SCHOOL_TASKS) }
            Screen.CLASSIC -> HomeScreen(go)
            Screen.MODE -> ModeChoiceScreen(onBack = back) { m ->
                com.galaxyisland.mode.ModeStore.set(ctx, m)
                stack = listOf(Screen.HOME)
            }
            Screen.ASSISTANT -> AssistantScreen(back)
            Screen.COMPANION -> CompanionScreen(back)
            Screen.MEDICINES -> MedicinesScreen(back)
            Screen.FAMILY -> FamilyScreen(back)
            Screen.FEATURES -> FeaturesScreen(back)
            Screen.APPEARANCE -> AppearanceScreen(back)
            Screen.ANIMATION -> AnimationScreen(back)
            Screen.TIMER -> TimerScreen(back)
            Screen.PERMISSIONS -> PermissionsScreen(back)
            Screen.BATTERY -> BatteryScreen(back)
            Screen.ABOUT -> AboutScreen(back)
            Screen.HANDSFREE -> HandsFreeScreen(back)
            Screen.LOG -> LogScreen(back)
        }
    }
}

@Composable
private fun HomeScreen(go: (Screen) -> Unit) {
    val app = IslandApp.instance
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    val perms = remember(tick) { PermissionState.read(ctx) }
    val config by app.settings.config.collectAsState()
    val live by app.hub.snapshot.collectAsState()
    val host by app.islandVisibleHost.collectAsState()
    val listener by app.listenerConnected.collectAsState()
    var sample by remember { mutableStateOf(Sample.LIVE) }

    val status = when {
        !config.enabled -> "Turned off" to Color(0xFF8E8E93)
        host == "accessibility" -> "Running above the status bar" to Color(0xFF30D158)
        host == "overlay" -> "Running (overlay mode)" to Color(0xFF30D158)
        !perms.notificationAccess -> "Needs notification access" to Color(0xFFFF9F0A)
        !perms.accessibility && !perms.overlay -> "Needs a display permission" to Color(0xFFFF9F0A)
        !listener -> "Starting… (check battery settings)" to Color(0xFFFF9F0A)
        else -> "Waiting for the system to start the service" to Color(0xFFFF9F0A)
    }

    OneUiScreen(title = "Universe Island", subtitle = status.first) {
        item { UpdateCard() }
        item {
            // Plain-words explanation for people opening the app for the first time.
            Text(
                t("The black island around your camera shows what's happening: music, calls, timers, directions. Tap it to open the app, hold it to see more, swipe it sideways to switch."),
                fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 30.dp, vertical = 4.dp),
            )
        }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                val snap = if (sample == Sample.LIVE) live else sampleSnapshot(sample)
                PhoneTopPreview(snap, config)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Sample.entries.forEach { s ->
                        FilterChip(
                            selected = sample == s, onClick = { sample = s },
                            label = { Text(if (s == Sample.LIVE) "Live" else "${s.label} (sample)") },
                        )
                    }
                }
                Text(
                    if (sample == Sample.LIVE) {
                        if (live.activities.isEmpty() && live.transient == null) "Nothing is active right now. Play music or start a timer to see it live."
                        else "Showing what's live on your phone. Long-press the island to expand it."
                    } else "Sample data, shown only in this preview. Long-press to expand.",
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                )
            }
        }
        group {
            SwitchRow(
                "Universe Island", if (perms.canRun) "Show the island around the camera" else "Finish setup to turn it on",
                checked = config.enabled, enabled = true, icon = Icons.Rounded.AutoAwesome, iconColor = Color(0xFF3E91FF),
            ) { on -> app.settings.update { it.copy(enabled = on) } }
            RowDivider()
            SwitchRow(
                "Always show the island", "Small black pill around the camera even when nothing is active",
                checked = config.showWhenIdle, enabled = config.enabled,
            ) { on -> app.settings.update { it.copy(showWhenIdle = on) } }
        }
        if (perms.missingRequired > 0 || !perms.accessibility) {
            item {
                SetupCard(perms) { go(Screen.PERMISSIONS) }
            }
        }
        item { DoublePopupCard() }
        if (com.galaxyisland.mode.ModeStore.isStandard) {
            group {
                NavRow("Assistant", "Catch up, reply suggestions and smart reminders, all on your phone",
                    Icons.Rounded.AutoAwesome, Color(0xFF8E5BFF)) { go(Screen.ASSISTANT) }
            }
        }
        group("Customise") {
            NavRow("Live activities", t("{0} of {1} enabled", config.features.size, com.galaxyisland.settings.Feature.entries.size),
                Icons.Rounded.Widgets, Color(0xFF5E5CE6)) { go(Screen.FEATURES) }
            RowDivider()
            NavRow(
                "Locate front camera", if (config.hasManualCamera) "Saved position" else "Automatic",
                Icons.Rounded.CenterFocusStrong, Color(0xFF64D2FF),
            ) { ctx.startActivity(android.content.Intent(ctx, CameraLocatorActivity::class.java)) }
            RowDivider()
            NavRow("Appearance", "${config.style.title} · ${config.appearance.title}", Icons.Rounded.Palette, Color(0xFFFF375F)) { go(Screen.APPEARANCE) }
            RowDivider()
            NavRow("Animation & gestures", "Speed, bounce, auto-collapse, haptics", Icons.Rounded.Tune, Color(0xFF0A84FF)) { go(Screen.ANIMATION) }
            RowDivider()
            NavRow("Timer & stopwatch", "Runs live in the island", Icons.Rounded.Timer, Color(0xFFFF9F0A)) { go(Screen.TIMER) }
            RowDivider()
            NavRow("Scroll Pilot", if (config.handsFree) "On · voice & movement" else "Scroll Reels & TikTok by voice or movement",
                Icons.Rounded.Swipe, Color(0xFFBF5AF2)) { go(Screen.HANDSFREE) }
        }
        group("System") {
            NavRow(
                "Permissions", if (perms.missingRequired == 0) "All required permissions granted" else t("{0} required step(s) left", perms.missingRequired),
                Icons.Rounded.Security, Color(0xFF30D158),
                trailing = if (perms.missingRequired == 0) null else "Action needed", trailingColor = Color(0xFFFF9F0A),
            ) { go(Screen.PERMISSIONS) }
            RowDivider()
            NavRow("Battery optimisation", if (perms.batteryUnrestricted) "Unrestricted" else "Recommended for Samsung",
                Icons.Rounded.BatteryChargingFull, Color(0xFF34C759)) { go(Screen.BATTERY) }
            RowDivider()
            NavRow("App mode", com.galaxyisland.mode.ModeStore.mode.value?.title ?: "Not chosen",
                Icons.Rounded.Tune, Color(0xFFFF6B4A)) { go(Screen.MODE) }
            RowDivider()
            NavRow("Language", com.galaxyisland.i18n.I18n.LANGS.first { it.code == com.galaxyisland.i18n.I18n.code }.native,
                Icons.Rounded.Language, Color(0xFF0A84FF)) { go(Screen.LANGUAGE) }
            RowDivider()
            NavRow("Setup guide", "Walk through the setup again", Icons.Rounded.AutoAwesome, Color(0xFF3E91FF)) {
                Onboarding.setDone(ctx, false)
                (ctx as? android.app.Activity)?.recreate()
            }
            RowDivider()
            NavRow("Notification log", "Something didn't show? See why", Icons.Rounded.Info, Color(0xFFFF9F0A)) { go(Screen.LOG) }
            RowDivider()
            NavRow("About", "Version, limitations and privacy", Icons.Rounded.Info, Color(0xFF8E8E93)) { go(Screen.ABOUT) }
        }
    }
}

@Composable
private fun SetupCard(perms: PermissionState, onClick: () -> Unit) {
    val steps = listOf(
        "Notification access" to perms.notificationAccess,
        "Island above status bar (accessibility)" to perms.accessibility,
        "Or: display over other apps" to (perms.overlay || perms.accessibility),
    )
    Column(
        Modifier
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
            .padding(20.dp),
    ) {
        Text(t("Finish setup"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(10.dp))
        steps.forEach { (label, ok) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Box(
                    Modifier.size(10.dp).clip(CircleShape)
                        .background(if (ok) Color(0xFF30D158) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                )
                Spacer(Modifier.width(10.dp))
                Text(t(label), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.material3.Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(t("Open setup")) }
    }
}
