package com.galaxyisland.ui

import android.Manifest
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
        "Instagram Scroller",
        if (active) "Listening now" else "Instagram, TikTok, YouTube Shorts and more",
        onBack,
    ) {
        group {
            SwitchRow(
                "Instagram Scroller",
                if (perms.accessibility) "Turns on by itself when a chosen app is open" else "Needs the accessibility host — see below",
                checked = config.handsFree, enabled = perms.accessibility, icon = Icons.Rounded.Swipe, iconColor = Color(0xFFBF5AF2),
            ) { on -> app.settings.update { it.copy(handsFree = on) } }
        }
        if (!perms.accessibility) {
            item {
                Button(onClick = { SystemScreens.accessibility(ctx) }, modifier = Modifier.padding(horizontal = 28.dp)) {
                    Text("Turn on the accessibility host")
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
                "Wrist flick", "Flick the top of the phone away = next, towards you = back",
                checked = config.handsFreeMotion, icon = Icons.Rounded.Sensors, iconColor = Color(0xFF0A84FF),
            ) { on -> app.settings.update { it.copy(handsFreeMotion = on) } }
            RowDivider()
            SwitchRow(
                "Shake to like", "Shake the phone twice quickly = like the reel you're watching",
                checked = config.handsFreeShake, icon = Icons.Rounded.Vibration, iconColor = Color(0xFFFF2D55),
            ) { on -> app.settings.update { it.copy(handsFreeShake = on) } }
            RowDivider()
            SwitchRow(
                "Hand wave", "Wave over the top of the screen = next (uses the proximity sensor; may not work on every model)",
                checked = config.handsFreeWave, icon = Icons.Rounded.WavingHand, iconColor = Color(0xFFFF9F0A),
            ) { on -> app.settings.update { it.copy(handsFreeWave = on) } }
        }
        group("Voice commands") {
            Cmd("Next", "\"next\", \"ďalej\", \"ďalšie\", \"dole\"")
            RowDivider()
            Cmd("Back", "\"back\", \"späť\", \"naspäť\", \"hore\"")
            RowDivider()
            Cmd("Like this post", "\"like\", \"páči\", \"lajk\" — double-taps the post you're looking at")
            RowDivider()
            Cmd("Pause / play", "\"pause\", \"pauza\", \"stop\", \"pusti\"")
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
            "Every action happens only when you give a command — nothing is liked or scrolled automatically. " +
                "While it's on you'll see an \"Instagram Scroller is on\" notification and Android's green microphone dot. " +
                "Speech is recognised by your phone's speech service (offline when available); Galaxy Island never records or stores audio. " +
                "Silent: on Android 13+ the phone's built-in on-device recogniser listens without any tones; otherwise the start tone is muted (system sounds only — Instagram's sound stays on)."
        )
    }
}

@Composable
private fun Cmd(action: String, words: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(action, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(120.dp))
        Column(Modifier.weight(1f)) {
            Text(words, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
