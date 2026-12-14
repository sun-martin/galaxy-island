package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.update.UpdateState
import com.galaxyisland.update.Updater
import kotlinx.coroutines.launch

/** Shows only when there's something to do: an update to install, a download in progress… */
@Composable
fun UpdateCard(autoCheck: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Updater.state.collectAsState()
    val tick = LocalResumeTick.current
    LaunchedEffect(Unit) { if (autoCheck) Updater.check(ctx) }
    // Coming back from "Allow install" settings: continue with the install.
    LaunchedEffect(tick) {
        val s = Updater.state.value
        // Only right after the user allowed installs; never re-open the installer after they cancelled it.
        if (s is UpdateState.Ready && Updater.awaitingPermission && ctx.packageManager.canRequestPackageInstalls()) Updater.install(ctx, s.file)
    }
    // The old build (com.galaxyisland) is still installed: two islands would fight over the camera.
    val oldInstalled = androidx.compose.runtime.remember(tick) { Updater.oldVersionInstalled(ctx) }
    val (title, body, button, action) = if (oldInstalled) Quad(
        "Remove the extra copy",
        "Version 1.0.37 installed as a second Universe Island. This one replaces it, so uninstall the extra copy to avoid two islands.",
        "Uninstall extra copy", { Updater.uninstallOld(ctx) },
    ) else when (val s = state) {
        is UpdateState.Available -> Quad(
            "Update available", t("Version {0} is ready. It installs over this one and keeps your settings.", s.version),
            "Update now", { scope.launch { Updater.download(ctx, s) } },
        )
        is UpdateState.Downloading -> Quad(t("Downloading {0}…", s.version), null, null, null)
        is UpdateState.Ready -> Quad(
            "Ready to install", "Tap Install, then Install again on the next screen.", "Install",
            { if (!Updater.install(ctx, s.file)) Unit },
        )
        is UpdateState.Failed -> Quad("Update", s.message, "Try again", { scope.launch { Updater.check(ctx, force = true) } })
        else -> return
    }
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth()
            .clip(RoundedCornerShape(26.dp)).background(Color(0xFF3E91FF).copy(alpha = 0.16f)).padding(20.dp),
    ) {
        Text(t(title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(t(body), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val s = state
        if (s is UpdateState.Downloading) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
        }
        if (button != null && action != null) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = action, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text(t(button), fontSize = 16.sp) }
        }
    }
}

private data class Quad(val a: String, val b: String?, val c: String?, val d: (() -> Unit)?)
