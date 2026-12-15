package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import android.Manifest
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.galaxyisland.handsfree.MotionDetector
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.IslandApp
import kotlin.math.roundToInt
import com.galaxyisland.handsfree.HandsFreeController

@Composable
fun HandsFreeScreen(onBack: () -> Unit) {
    val app = IslandApp.instance
    val ctx = LocalContext.current
    val config by app.settings.config.collectAsState()
    val active by app.handsFreeActive.collectAsState()
    val tick = LocalResumeTick.current
    var refresh by remember { mutableIntStateOf(0) }
    val perms = remember(tick, refresh) { PermissionState.read(ctx) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    OneUiScreen(
        "Scroll Pilot",
        if (active) "Listening now" else "Hands-free scrolling for Reels, TikTok, Shorts and more",
        onBack,
    ) {
        group {
            SwitchRow(
                "Scroll Pilot",
                if (perms.accessibility) "Turns on by itself when a chosen app is open" else "Needs the accessibility host — see below",
                checked = config.handsFree, enabled = perms.accessibility, icon = Icons.Rounded.Swipe, iconColor = Color(0xFFBF5AF2),
            ) { on -> app.settings.update { it.copy(handsFree = on) } }
        }
        if (!perms.accessibility) {
            item {
                Button(onClick = { SystemScreens.accessibility(ctx) }, modifier = Modifier.padding(horizontal = 28.dp)) {
                    Text(t("Turn on the accessibility host"))
                }
            }
        }
        group("Control with") {
            SwitchRow(
                "Voice", if (perms.microphone) "Say a command (Slovak or English)" else "Needs microphone permission",
                checked = config.handsFreeVoice && perms.microphone, icon = Icons.Rounded.Mic, iconColor = Color(0xFFFF375F),
            ) { on ->
                if (on && !perms.microphone) mic.launch(Manifest.permission.RECORD_AUDIO)
                app.settings.update { it.copy(handsFreeVoice = on) }
            }
            RowDivider()
            SwitchRow(
                "Wrist flick", "Tip the top of the phone away = next, towards you = back (instant)",
                checked = config.handsFreeMotion, icon = Icons.Rounded.Sensors, iconColor = Color(0xFF0A84FF),
            ) { on -> app.settings.update { it.copy(handsFreeMotion = on) } }
            RowDivider()
            SwitchRow(
                "Shake to like", "Shake the phone sideways (left-right) = like the reel you're watching",
                checked = config.handsFreeShake, icon = Icons.Rounded.Vibration, iconColor = Color(0xFFFF2D55),
            ) { on -> app.settings.update { it.copy(handsFreeShake = on) } }
            RowDivider()
            SwitchRow(
                "Hand wave", "Wave over the top of the screen = next (uses the proximity sensor; may not work on every model)",
                checked = config.handsFreeWave, icon = Icons.Rounded.WavingHand, iconColor = Color(0xFFFF9F0A),
            ) { on -> app.settings.update { it.copy(handsFreeWave = on) } }
        }
        group("Sensitivity") {
            SliderRow("Voice", sensLabel(config.voiceSensitivity), config.voiceSensitivity, 0f..1f, 3) { v ->
                app.settings.update { it.copy(voiceSensitivity = v) }
            }
            InfoText("Low: waits until you finish the word and ignores unclear speech. High: reacts while you're speaking and accepts near-misses (in a noisy room this can trigger by mistake).")
            RowDivider()
            SliderRow("Wrist flick", sensLabel(config.flickSensitivity), config.flickSensitivity, 0f..1f, 9) { v ->
                app.settings.update { it.copy(flickSensitivity = v) }
            }
            RowDivider()
            SliderRow("Shake to like", sensLabel(config.shakeSensitivity), config.shakeSensitivity, 0f..1f, 9) { v ->
                app.settings.update { it.copy(shakeSensitivity = v) }
            }
        }
        item { MotionTester(config.flickSensitivity, config.shakeSensitivity) }
        footnote("Try it here: move the phone and watch the bars. When a bar crosses the line, that movement counts. If normal scrolling or walking triggers it, lower the sensitivity; if your flick doesn't reach the line, raise it.")
        group("Voice commands") {
            Cmd("Next", "\"next\", \"ďalej\", \"dole\" — add a number: \"next 3\", \"ďalej tri\"")
            RowDivider()
            Cmd("Back", "\"back\", \"späť\", \"hore\" (also with a number)")
            RowDivider()
            Cmd("Like", "\"like\", \"páči\", \"lajk\" — likes the post you're looking at")
            RowDivider()
            Cmd("Pause / play", "\"pause\" / \"pauza\", then \"play\" / \"pokračuj\" — auto-scroll waits while paused")
            RowDivider()
            Cmd("Volume", "\"louder\" / \"hlasnejšie\", \"quieter\" / \"tichšie\", \"mute\" / \"stlm\"")
            RowDivider()
            Cmd("Phone", "\"go back\" / \"vráť sa\", \"home\" / \"domov\", \"recent apps\", \"notifications\", \"lock screen\" / \"zamkni\", \"screenshot\"")
            RowDivider()
            Cmd("Voice", "\"help\" / \"pomoc\" shows the commands · \"stop listening\" / \"nepočúvaj\" turns voice off until you reopen the app")
        }
        group("Auto-scroll") {
            Cmd("Start", "\"auto\", \"automaticky\" — or set the speed: \"auto 8\", \"auto every five seconds\"")
            RowDivider()
            Cmd("Speed", "\"faster\" / \"rýchlejšie\", \"slower\" / \"pomalšie\"")
            RowDivider()
            Cmd("Stop", "\"stop auto\", \"zastav\"")
            RowDivider()
            SliderRow("Swipe every", "${config.autoScrollSec} s", config.autoScrollSec.toFloat().coerceIn(3f, 60f), 3f..60f, 56) { v ->
                app.settings.update { it.copy(autoScrollSec = v.roundToInt()) }
            }
            RowDivider()
            SliderRow(
                "Turn off after", if (config.autoScrollLimitMin == 0) "Never" else "${config.autoScrollLimitMin} min",
                config.autoScrollLimitMin.toFloat(), 0f..120f, 7,
            ) { v -> app.settings.update { it.copy(autoScrollLimitMin = (v / 15).roundToInt() * 15) } }
            InfoText("Auto-scroll also waits during phone and video calls and while the screen is off.")
        }
        group("Voice options") {
            SwitchRow(
                "Wake word \"island\"",
                "Only react when you start with \"island\" or \"ostrov\" (\"island next\") — nothing triggers by accident",
                checked = config.voiceWakeWord,
            ) { on -> app.settings.update { it.copy(voiceWakeWord = on) } }
        }
        group("Works in") {
            HandsFreeController.SUPPORTED_APPS.entries.forEachIndexed { i, (pkg, name) ->
                if (i > 0) RowDivider()
                SwitchRow(name, null, checked = pkg in config.handsFreeApps) { on ->
                    app.settings.update { c -> c.copy(handsFreeApps = if (on) c.handsFreeApps + pkg else c.handsFreeApps - pkg) }
                }
            }
        }
        footnote(
            "Every action happens only when you give a command — nothing is liked automatically, and auto-scroll runs only after you ask for it. " +
                "While it's on you'll see a \"Scroll Pilot is on\" notification and Android's green microphone dot. " +
                "Speech is recognised by your phone's speech service (offline when available); Universe Island never records or stores audio. " +
                "Silent: on Android 13+ the phone's built-in on-device recogniser listens without any tones; otherwise the start tone is muted (system sounds only — Instagram's sound stays on)."
        )
    }
}

@Composable
private fun Cmd(action: String, words: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(com.galaxyisland.i18n.t(action), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(120.dp))
        Column(Modifier.weight(1f)) {
            Text(com.galaxyisland.i18n.t(words), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun sensLabel(v: Float) = when {
    v < 0.2f -> "Very low"
    v < 0.4f -> "Low"
    v < 0.6f -> "Medium"
    v < 0.8f -> "High"
    else -> "Very high"
}

/** Live calibration: the same detector the Scroller uses, with meters and the last detected gesture. */
@Composable
private fun MotionTester(flickSens: Float, shakeSens: Float) {
    val ctx = LocalContext.current
    var flick by remember { mutableFloatStateOf(0f) }
    var shake by remember { mutableFloatStateOf(0f) }
    var last by remember { mutableStateOf("Move the phone to test") }
    val fs by rememberUpdatedState(flickSens)
    val ss by rememberUpdatedState(shakeSens)
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val detector = MotionDetector(
            flickSensitivity = { fs }, shakeSensitivity = { ss },
            onCommand = { cmd, src -> last = t("Detected: {0} ({1})", t(cmd.label), t(src)) },
            onLevels = { f, s ->
                // Smooth decay so peaks stay visible.
                flick = maxOf(f, flick * 0.92f)
                shake = maxOf(s, shake * 0.92f)
            },
        )
        sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(detector.gyro, it, SensorManager.SENSOR_DELAY_GAME) }
        (sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
            ?.let { sm.registerListener(detector.accel, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose {
            detector.cancelPending()
            sm?.unregisterListener(detector.gyro)
            sm?.unregisterListener(detector.accel)
        }
    }
    Column(
        Modifier
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(20.dp),
    ) {
        Text(t("Test movement"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(12.dp))
        Meter("Wrist flick", flick, Color(0xFF0A84FF))
        Spacer(Modifier.height(10.dp))
        Meter("Sideways shake", shake, Color(0xFFFF2D55))
        Spacer(Modifier.height(12.dp))
        Text(t(last), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Meter(label: String, level: Float, color: Color) {
    // Scale: threshold sits at 2/3 of the bar.
    val f = (level / 1.5f).coerceIn(0f, 1f)
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    val line = MaterialTheme.colorScheme.onSurface
    Column {
        Text(t(label), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val r = CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(track, cornerRadius = r)
            drawRoundRect(if (level >= 1f) color else color.copy(alpha = 0.55f), size = Size(size.width * f, size.height), cornerRadius = r)
            val x = size.width / 1.5f
            drawLine(line, Offset(x, -3f), Offset(x, size.height + 3f), strokeWidth = 2.5f)
        }
    }
}
