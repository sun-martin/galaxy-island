package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.core.IslandSnapshot
import com.galaxyisland.model.CallActivity
import com.galaxyisland.model.ChargingActivity
import com.galaxyisland.model.LiveActivity
import com.galaxyisland.model.MediaActivity
import com.galaxyisland.model.NavigationActivity
import com.galaxyisland.model.NotificationAlert
import com.galaxyisland.model.TimerActivity
import com.galaxyisland.overlay.IslandCallbacks
import com.galaxyisland.overlay.NoopCallbacks
import com.galaxyisland.overlay.ui.IslandDims
import com.galaxyisland.overlay.ui.IslandScene
import com.galaxyisland.settings.IslandConfig
import kotlin.math.max

/** Sample content for the preview only. Never pushed to the real island. */
enum class Sample(val label: String) { LIVE("Live"), MUSIC("Music"), CALL("Call"), TIMER("Timer"), CHARGING("Charging"), NAV("Maps"), MESSAGE("Message") }

fun sampleSnapshot(s: Sample): IslandSnapshot {
    val now = System.currentTimeMillis()
    val a: LiveActivity = when (s) {
        Sample.LIVE, Sample.MUSIC -> MediaActivity(
            "Sample song", "Preview artist", "", null, 0xFFFF375F.toInt(), true, 210_000, 64_000,
            SystemClock.elapsedRealtime(), 1f, "Preview", true, true, "preview", null,
        )
        Sample.CALL -> CallActivity("c", "Jana", "On call", false, now - 83_000, null, "Phone", emptyList(), "preview", null)
        Sample.TIMER -> TimerActivity("t", "Pasta", true, now + 420_000L, 600_000L, null, false, null, null)
        Sample.CHARGING -> ChargingActivity(76, true, false, "Charger", 31.5f, 42, null)
        Sample.NAV -> NavigationActivity(
            "n", "Turn right onto Main St", "", "12 min", null, "Maps", "preview", null,
            distance = "200\u00A0m", maneuver = com.galaxyisland.nav.Maneuver.RIGHT,
        )
        Sample.MESSAGE -> NotificationAlert(
            "m", "Messages", null, null, "Peter", "Are we still on for tonight?", false, now, emptyList(), null, "preview", null,
        )
    }
    return if (a is NotificationAlert) IslandSnapshot(emptyList(), a, 1) else IslandSnapshot(listOf(a))
}

/**
 * The top of a Galaxy phone with the island rendered by the very same composable the overlay uses.
 * Long-press / swipe work here too.
 */
@Composable
fun PhoneTopPreview(
    snapshot: IslandSnapshot,
    config: IslandConfig,
    modifier: Modifier = Modifier,
    callbacks: IslandCallbacks = NoopCallbacks,
) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp, bottomStart = 22.dp, bottomEnd = 22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF2B3A67), Color(0xFF0F1426), Color(0xFF05060A)))),
    ) {
        val camera = 13.dp
        val compact = com.galaxyisland.overlay.ui.compactHeight(camera.value, config).dp
        val camCenterY = 15.dp
        val dims = remember(maxWidth, config.scale, config.offsetYdp, config.heightExtraDp) {
            IslandDims(
                cameraW = camera, cameraH = camera, compactH = compact,
                pillTop = (camCenterY.value - compact.value / 2 + config.offsetYdp).coerceAtLeast(2f).dp,
                screenW = maxWidth, hasCutout = true, landscape = false,
            )
        }
        // Status bar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 26.dp).height(30.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("12:45"), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.Wifi, null, tint = Color.White, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Icon(Icons.Rounded.SignalCellularAlt, null, tint = Color.White, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Icon(Icons.Rounded.BatteryFull, null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
        // Camera hole
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = camCenterY - camera / 2).size(camera)
                .clip(CircleShape).background(Color(0xFF0B0D12))
        )
        IslandScene(
            snapshot = snapshot,
            config = config,
            dims = dims,
            density = LocalDensity.current.density,
            outsideTouches = 0,
            bands = null,
            callbacks = callbacks,
            onSizeRequest = null,
        )
    }
}
