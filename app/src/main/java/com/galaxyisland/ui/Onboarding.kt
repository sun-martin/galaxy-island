package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Onboarding {
    fun done(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("onboarded", false)
    fun setDone(ctx: Context, v: Boolean = true) =
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("onboarded", v).apply()
}

/** Five calm screens, one thing per screen, plain words. Shown on first launch and from Home. */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    val p = remember(tick) { PermissionState.read(ctx) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val total = 5
    fun next() { if (step < total - 1) step++ else { Onboarding.setDone(ctx); onFinish() } }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 28.dp, vertical = 20.dp),
    ) {
        // progress dots
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(total) { i ->
                Box(
                    Modifier.padding(3.dp).size(if (i == step) 22.dp else 8.dp, 8.dp).clip(CircleShape)
                        .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                )
            }
        }
        AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "step", modifier = Modifier.weight(1f)) { s ->
            when (s) {
                0 -> Page(
                    Icons.Rounded.AutoAwesome, Color(0xFF3E91FF), "Welcome to Universe Island",
                    "Your front camera becomes a small live display. Music, calls, timers, messages and charging show up right around it. Tap it to see more.\n\nSetup takes about a minute.",
                )
                1 -> Page(
                    Icons.Rounded.NotificationsActive, Color(0xFF5E5CE6), "Step 1: Let it see notifications",
                    "This is how the island knows a song is playing, someone is calling or a message arrived. Everything stays on your phone.\n\nTap the button, find Universe Island and switch it on.",
                    done = p.notificationAccess,
                    hint = "Switch is grey? Go back, tap \"App info\" below, then ⋮ (top right) → Allow restricted settings.",
                )
                2 -> Page(
                    Icons.Rounded.Layers, Color(0xFF0A84FF), "Step 2: Put it around the camera",
                    "Open Installed apps (or Downloaded apps) → Universe Island overlay → switch it on → Allow.\n\nThis lets the island sit over the status bar so you can tap it. It can't read your screen or what you type.",
                    done = p.accessibility,
                    hint = "Switch is grey? Same fix: App info → ⋮ → Allow restricted settings.",
                )
                3 -> Page(
                    Icons.Rounded.BatteryChargingFull, Color(0xFF30D158), "Step 3: Keep it running",
                    "Samsung sometimes puts apps to sleep. Choose \"Allow\" so the island doesn't disappear. It uses very little battery.",
                    done = p.batteryUnrestricted,
                )
                else -> Page(
                    Icons.Rounded.Check, Color(0xFF30D158), "You're all set!",
                    "Try it now: play a song, start a timer or plug in your charger.\n\nYou can change the look, size and features any time in the app.",
                    done = true,
                )
            }
        }
        val (primary, onPrimary) = when (step) {
            0 -> "Start setup" to { next() }
            1 -> (if (p.notificationAccess) "Next" else "Allow notifications") to { if (p.notificationAccess) next() else SystemScreens.notificationAccess(ctx) }
            2 -> (if (p.accessibility) "Next" else "Open settings") to { if (p.accessibility) next() else SystemScreens.accessibility(ctx) }
            3 -> (if (p.batteryUnrestricted) "Next" else "Allow") to { if (p.batteryUnrestricted) next() else SystemScreens.ignoreBatteryOptimizations(ctx) }
            else -> "Finish" to { next() }
        }
        Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(t(primary), fontSize = 17.sp) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (step in 1..2) TextButton(onClick = { SystemScreens.appInfo(ctx) }) { Text(t("App info")) } else Spacer(Modifier.width(1.dp))
            when (step) {
                0 -> TextButton(onClick = { Onboarding.setDone(ctx); onFinish() }) { Text(t("Skip setup")) }
                2 -> TextButton(onClick = { SystemScreens.overlay(ctx); next() }) { Text(t("Use simple mode instead")) }
                in 1..3 -> TextButton(onClick = { next() }) { Text(if (step == 1) "Later" else "Skip") }
                else -> Spacer(Modifier.width(1.dp))
            }
        }
    }
}

@Composable
private fun Page(icon: ImageVector, color: Color, title: String, body: String, done: Boolean = false, hint: String? = null) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(if (done) Color(0xFF30D158) else color), contentAlignment = Alignment.Center) {
            Icon(if (done) Icons.Rounded.Check else icon, null, tint = Color.White, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(t(title), fontSize = 27.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(14.dp))
        Text(t(body), fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (done) {
            Spacer(Modifier.height(16.dp))
            Text(t("Done ✓"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF30D158))
        } else if (hint != null) {
            Spacer(Modifier.height(16.dp))
            Text(t(hint), fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
        }
    }
}
