package com.galaxyisland.overlay.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.ForkRight
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.Straight
import androidx.compose.material.icons.rounded.TurnSharpRight
import androidx.compose.material.icons.rounded.TurnSharpLeft
import androidx.compose.material.icons.rounded.TurnSlightRight
import androidx.compose.material.icons.rounded.TurnSlightLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.model.CallActivity
import com.galaxyisland.nav.Maneuver
import com.galaxyisland.model.ChargingActivity
import com.galaxyisland.model.IslandAction
import com.galaxyisland.model.LiveActivity
import com.galaxyisland.model.MediaActivity
import com.galaxyisland.model.NavigationActivity
import com.galaxyisland.model.NotificationAlert
import com.galaxyisland.model.ProgressActivity
import com.galaxyisland.model.RecordingActivity
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.model.TimerActivity
import com.galaxyisland.overlay.HapticKind
import com.galaxyisland.overlay.IslandCallbacks
import com.galaxyisland.timer.formatDuration
import com.galaxyisland.timer.formatElapsed
import kotlinx.coroutines.delay

private val Tnum = TextStyle(fontFeatureSettings = "tnum")

// ---------------------------------------------------------------- clocks

@Composable
fun rememberWallClock(periodMs: Long = 500L): Long {
    val v by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(periodMs) }
    }
    return v
}

@Composable
fun rememberElapsedClock(periodMs: Long = 500L): Long {
    val v by produceState(SystemClock.elapsedRealtime()) {
        while (true) { value = SystemClock.elapsedRealtime(); delay(periodMs) }
    }
    return v
}

// ---------------------------------------------------------------- dispatch

@Composable
fun IslandContent(
    mode: Mode,
    a: LiveActivity?,
    dims: IslandDims,
    c: IslandColors,
    accent: Color,
    bands: FloatArray?,
    cb: IslandCallbacks,
) {
    val theme = AppThemes.of(a?.packageName)
    val washed = theme != null && a !is MediaActivity &&
        (mode == Mode.EXPANDED || mode == Mode.ALERT_EXPANDED || (mode == Mode.ALERT && a is NotificationAlert))
    Box(Modifier.fillMaxSize().then(if (washed) Modifier.appWash(theme!!) else Modifier)) {
        when (mode) {
            Mode.HIDDEN, Mode.IDLE -> Unit
            Mode.COMPACT -> Compact(a, dims, c, accent, bands)
            Mode.EXPANDED -> Expanded(a, dims, c, accent, bands, cb)
            Mode.ALERT -> Alert(a, dims, c, accent)
            Mode.ALERT_EXPANDED -> if (a is NotificationAlert) NotificationExpanded(a, dims, c, accent, cb)
            Mode.QUICK -> QuickPanel(dims, c, cb)
        }
        if (a != null && (mode == Mode.EXPANDED || mode == Mode.ALERT_EXPANDED)) {
            CloseButton(dims, c, Modifier.align(Alignment.TopEnd)) { cb.hide(a); cb.haptic(HapticKind.TICK) }
        }
    }
}

/** Icon size in the compact pill (~iPhone proportions). */
fun glyphSize(dims: IslandDims): Dp = dims.compactH * 0.64f

/** Gap between content and the pill's side edge = gap to its top/bottom edge. */
fun earInset(dims: IslandDims): Dp = (dims.compactH - glyphSize(dims)) / 2

@Composable
private fun SideFrame(
    dims: IslandDims,
    leading: @Composable RowScope.() -> Unit,
    trailing: @Composable RowScope.() -> Unit,
) {
    // Equal ears either side of the lens; content sits as far from the side edge as from the
    // top and bottom, which is what makes the iPhone island look "concentric".
    val inset = earInset(dims)
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).padding(start = inset, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
            content = leading,
        )
        Spacer(Modifier.width(dims.cameraW + HoleGap * 2))
        Row(
            Modifier.weight(1f).padding(end = inset, start = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            content = trailing,
        )
    }
}

@Composable
private fun T(
    text: String,
    color: Color,
    size: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = 1,
    modifier: Modifier = Modifier,
    tnum: Boolean = false,
) = Text(
    text = com.galaxyisland.i18n.t(text), color = color, fontSize = size, fontWeight = weight, maxLines = lines,
    overflow = TextOverflow.Ellipsis, modifier = modifier, style = if (tnum) Tnum else TextStyle.Default,
    lineHeight = (size.value * 1.22f).sp,
)

// ---------------------------------------------------------------- compact

@Composable
private fun Compact(a: LiveActivity?, dims: IslandDims, c: IslandColors, accent: Color, bands: FloatArray?) {
    val glyph = glyphSize(dims)
    when (a) {
        is MediaActivity -> SideFrame(dims,
            { Art(a.art, glyph, glyph * 0.3f, c) },
            { Bars(a.isPlaying, accent, bands, Modifier.size(width = glyph, height = glyph * 0.72f)) })
        is CallActivity -> SideFrame(dims,
            { Glyph(Icons.Rounded.Call, accent, glyph) },
            { CallTime(a, accent, 13) })
        is TimerActivity -> SideFrame(dims,
            {
                val now = rememberWallClock(250)
                val f = a.fractionAt(now)
                if (f != null) Ring(f, TimerOrange, c.track, glyph) else Glyph(Icons.Rounded.Timer, TimerOrange, glyph)
            },
            {
                val now = rememberWallClock(250)
                val v = a.valueAt(now)
                T(
                    if (!a.timeKnown) a.label else if (a.countDown) formatDuration(v) else formatElapsed(v),
                    TimerOrange, 14.sp, FontWeight.SemiBold, tnum = true,
                )
            })
        is NavigationActivity -> SideFrame(dims,
            { ManeuverIcon(a, glyph, accent) },
            {
                // Compact text: "500m" / "3 st." — short enough for the narrow pill.
                val short = a.stops?.let { "$it st." } ?: a.distance.replace("\u00A0", "").replace(" ", "").ifEmpty { "Go" }
                T(short, c.fg, 13.sp, FontWeight.SemiBold, tnum = true)
            })
        is ChargingActivity -> SideFrame(dims,
            { Glyph(Icons.Rounded.Bolt, ChargeGreen, glyph) },
            { T("${a.level}%", ChargeGreen, 14.sp, FontWeight.SemiBold, tnum = true) })
        is ProgressActivity -> SideFrame(dims,
            { AppIcon(a.appIcon, glyph, Icons.Rounded.Download, c) },
            { if (a.progress != null) Ring(a.progress, accent, c.track, glyph) else Glyph(Icons.Rounded.Download, accent, glyph) })
        is com.galaxyisland.model.LiveUpdateActivity -> SideFrame(dims,
            { AppIcon(a.icon ?: a.appIcon, glyph, Icons.Rounded.Notifications, c) },
            {
                if (a.chip.isNotEmpty()) T(a.chip, accent, 13.sp, FontWeight.SemiBold, tnum = true)
                else if (a.progress != null) Ring(a.progress, accent, c.track, glyph)
            })
        is com.galaxyisland.model.FlashlightActivity -> SideFrame(dims,
            { Glyph(Icons.Rounded.FlashlightOn, TorchYellow, glyph) },
            { T("On", TorchYellow, 13.sp, FontWeight.SemiBold) })
        is RecordingActivity -> SideFrame(dims,
            { RecDot(glyph * 0.55f) },
            {
                val now = rememberWallClock(500)
                T(formatElapsed(now - a.startedAtWall), RecRed, 13.sp, FontWeight.SemiBold, tnum = true)
            })
        else -> Unit
    }
}

@Composable
fun BubbleContent(a: LiveActivity, c: IslandColors, accent: Color, size: Dp) {
    val g = size - 12.dp
    when (a) {
        is MediaActivity -> Art(a.art, g, g / 2, c)
        is CallActivity -> Glyph(Icons.Rounded.Call, CallGreen, g)
        is TimerActivity -> {
            val now = rememberWallClock(500)
            val f = a.fractionAt(now)
            if (f != null) Ring(f, TimerOrange, c.track, g) else Glyph(Icons.Rounded.Timer, TimerOrange, g)
        }
        is NavigationActivity -> NavIcon(a.icon, g)
        is ChargingActivity -> Glyph(Icons.Rounded.Bolt, ChargeGreen, g)
        is ProgressActivity -> if (a.progress != null) Ring(a.progress, accent, c.track, g) else Glyph(Icons.Rounded.Download, accent, g)
        is RecordingActivity -> RecDot(g * 0.55f)
        is com.galaxyisland.model.FlashlightActivity -> Glyph(Icons.Rounded.FlashlightOn, TorchYellow, g)
        is com.galaxyisland.model.LiveUpdateActivity -> AppIcon(a.appIcon ?: a.icon, g, Icons.Rounded.Notifications, c)
        else -> Glyph(Icons.Rounded.Notifications, accent, g)
    }
}

// ---------------------------------------------------------------- expanded

@Composable
private fun ExpandedFrame(
    dims: IslandDims,
    c: IslandColors,
    left: String,
    right: String,
    rightColor: Color = c.dim,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().height(dims.compactH), verticalAlignment = Alignment.CenterVertically) {
            T(left, c.dim, 12.sp, FontWeight.Medium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(dims.cameraW + 28.dp))
            // Leave room for the X button in the corner.
            Box(Modifier.weight(1f).padding(end = 26.dp), contentAlignment = Alignment.CenterEnd) {
                T(right, rightColor, 12.sp, FontWeight.Medium, tnum = true)
            }
        }
        body()
    }
}

@Composable
private fun Expanded(a: LiveActivity?, dims: IslandDims, c: IslandColors, accent: Color, bands: FloatArray?, cb: IslandCallbacks) {
    when (a) {
        is MediaActivity -> MediaExpanded(a, dims, c, accent, bands, cb)
        is CallActivity -> CallExpanded(a, dims, c, cb)
        is TimerActivity -> TimerExpanded(a, dims, c, cb)
        is NavigationActivity -> ExpandedFrame(dims, c, a.appLabel, a.eta, accent) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ManeuverIcon(a, 56.dp, accent)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    // Big: "in 200 m" or "3 stops"; small: what to do there.
                    val headline = a.stops?.let { "$it ${stopsWord(it)}" } ?: a.distance
                    if (headline.isNotEmpty()) {
                        T(headline, c.fg, 26.sp, FontWeight.Bold, tnum = true)
                        T(a.instruction, c.fg.copy(alpha = 0.85f), 14.sp, lines = 2)
                    } else {
                        T(a.instruction, c.fg, 20.sp, FontWeight.SemiBold, lines = 2)
                    }
                    if (a.detail.isNotEmpty() && a.detail != a.instruction) T(a.detail, c.dim, 13.sp)
                }
            }
            // Next stops / extra lines the map app provides.
            if (a.lines.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                a.lines.take(NAV_LINES).forEach { line ->
                    Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                        Spacer(Modifier.width(8.dp))
                        T(line, c.dim, 13.sp)
                    }
                }
            }
            if (com.galaxyisland.IslandApp.instance.settings.current.navMiniMap) {
                Spacer(Modifier.height(10.dp))
                com.galaxyisland.nav.MiniMap(
                    dark = c.bg == Color.Black,
                    onTap = { cb.open(a) },
                    modifier = Modifier.fillMaxWidth().height(NAV_MAP_H).clip(RoundedCornerShape(20.dp)),
                ) {
                    // Next turn and arrival drawn over the map, like a real nav screen.
                    Row(
                        Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ManeuverIcon(a, 20.dp, accent)
                        Spacer(Modifier.width(6.dp))
                        T(a.stops?.let { "$it ${stopsWord(it)}" } ?: a.distance.ifEmpty { a.instruction }, Color.White, 13.sp, FontWeight.SemiBold, tnum = true)
                    }
                    if (a.eta.isNotEmpty()) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(14.dp))
                                .background(accent).padding(horizontal = 10.dp, vertical = 6.dp),
                        ) { T(a.eta, Color.White, 13.sp, FontWeight.SemiBold, tnum = true) }
                    }
                }
            }
            if (a.actions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                ActionRow(a, a.actions, c, cb)
            }
        }
        is ChargingActivity -> ChargingExpanded(a, dims, c)
        is ProgressActivity -> ExpandedFrame(dims, c, a.appLabel, a.progress?.let { "${(it * 100).toInt()}%" } ?: "") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a.appIcon, 38.dp, Icons.Rounded.Download, c)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(a.title, c.fg, 15.sp, FontWeight.SemiBold)
                    T(a.subtitle, c.dim, 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearBar(a.progress, accent, c.track, Modifier.fillMaxWidth().height(5.dp))
        }
        is com.galaxyisland.model.LiveUpdateActivity -> ExpandedFrame(dims, c, a.appLabel, a.chip, accent) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a.icon ?: a.appIcon, 42.dp, Icons.Rounded.Notifications, c)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(a.title, c.fg, 16.sp, FontWeight.SemiBold)
                    if (a.text.isNotEmpty()) T(a.text, c.dim, 13.sp, lines = 2)
                }
            }
            if (a.progress != null) {
                Spacer(Modifier.height(10.dp))
                LinearBar(a.progress, accent, c.track, Modifier.fillMaxWidth().height(6.dp))
            }
            if (a.actions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                ActionRow(a, a.actions, c, cb)
            }
        }
        is com.galaxyisland.model.FlashlightActivity -> ExpandedFrame(dims, c, "Flashlight", "On", TorchYellow) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(Icons.Rounded.FlashlightOn, TorchYellow, 34.dp)
                Spacer(Modifier.width(12.dp))
                T("Flashlight is on", c.fg, 17.sp, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Pill("Turn off", TorchYellow, Color.Black, Modifier.width(110.dp)) {
                    cb.quick(com.galaxyisland.util.QuickAction.TORCH); cb.haptic(HapticKind.CLICK)
                }
            }
        }
        is RecordingActivity -> ExpandedFrame(dims, c, "Recording", "") {
            val now = rememberWallClock(500)
            Row(verticalAlignment = Alignment.CenterVertically) {
                RecDot(14.dp)
                Spacer(Modifier.width(12.dp))
                T(a.title, c.fg, 16.sp, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                T(formatElapsed(now - a.startedAtWall), RecRed, 18.sp, FontWeight.SemiBold, tnum = true)
            }
            if (a.actions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                ActionRow(a, a.actions, c, cb)
            }
        }
        else -> Unit
    }
}

@Composable
private fun MediaExpanded(a: MediaActivity, dims: IslandDims, c: IslandColors, accent: Color, bands: FloatArray?, cb: IslandCallbacks) {
    val now = rememberElapsedClock(500)
    val pos = a.livePosition(now)
    // Album-tinted backdrop, like One UI's media player: a soft wash of the artwork colour.
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.35f),
                        radius = size.width * 0.85f,
                    )
                )
            }
    ) {
        ExpandedFrame(dims, c, a.appLabel, if (a.isPlaying) "Now playing" else "Paused", accent) {
            Row(
                Modifier.clip(RoundedCornerShape(18.dp)).clickable { cb.open(a) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.shadow(10.dp, RoundedCornerShape(16.dp), spotColor = accent, ambientColor = accent)) {
                    if (a.isVideo) VideoThumb(a.art, c) else Art(a.art, 66.dp, 16.dp, c)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    T(a.title.ifEmpty { "Unknown title" }, c.fg, 18.sp, FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    T(a.artist.ifEmpty { a.album }, c.dim, 14.sp)
                }
                Spacer(Modifier.width(8.dp))
                Bars(a.isPlaying, accent, bands, Modifier.size(width = 30.dp, height = 24.dp))
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(formatElapsed(pos), c.dim, 12.sp, tnum = true, modifier = Modifier.width(40.dp))
                val frac = if (a.durationMs > 0) (pos.toFloat() / a.durationMs).coerceIn(0f, 1f) else null
                SeekBar(
                    frac, c, accent,
                    Modifier
                        .weight(1f)
                        .height(20.dp)
                        .pointerInput(a.durationMs) {
                            detectTapGestures { o ->
                                if (a.durationMs > 0) {
                                    cb.mediaSeek((o.x / size.width * a.durationMs).toLong())
                                    cb.haptic(HapticKind.TICK)
                                }
                            }
                        },
                )
                Box(Modifier.width(44.dp), contentAlignment = Alignment.CenterEnd) {
                    T(if (a.durationMs > 0) "-" + formatElapsed(a.durationMs - pos) else "", c.dim, 12.sp, tnum = true)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val left = a.customActions.getOrNull(0)
                val right = a.customActions.getOrNull(1)
                if (a.isVideo && left == null) {
                    RoundButton(Icons.Rounded.Replay10, c.fg, 40.dp, 26.dp) { cb.mediaSkipBy(-10_000); cb.haptic(HapticKind.TICK) }
                } else CustomActionButton(left, c) { left?.let { cb.mediaCustom(it.action); cb.haptic(HapticKind.TICK) } }
                RoundButton(Icons.Rounded.SkipPrevious, c.fg, 48.dp, 34.dp, enabled = a.canSkipPrevious) {
                    cb.mediaPrevious(); cb.haptic(HapticKind.TICK)
                }
                // Signature play button: solid disc, like Samsung's premium media controls.
                Box(
                    Modifier
                        .size(60.dp)
                        .shadow(12.dp, CircleShape, spotColor = accent, ambientColor = accent)
                        .clip(CircleShape)
                        .background(AppThemes.of(a.packageName)?.accent ?: c.fg)
                        .clickable { cb.mediaPlayPause(); cb.haptic(HapticKind.CLICK) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (a.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause",
                        tint = AppThemes.of(a.packageName)?.onAccent ?: c.bg, modifier = Modifier.size(34.dp),
                    )
                }
                RoundButton(Icons.Rounded.SkipNext, c.fg, 48.dp, 34.dp, enabled = a.canSkipNext) {
                    cb.mediaNext(); cb.haptic(HapticKind.TICK)
                }
                if (a.isVideo && right == null) {
                    RoundButton(Icons.Rounded.Forward10, c.fg, 40.dp, 26.dp) { cb.mediaSkipBy(10_000); cb.haptic(HapticKind.TICK) }
                } else CustomActionButton(right, c) { right?.let { cb.mediaCustom(it.action); cb.haptic(HapticKind.TICK) } }
            }
        }
    }
}

/** 16:9 video frame for YouTube & co. (the session's thumbnail; tapping reopens the video). */
@Composable
private fun VideoThumb(bitmap: Bitmap?, c: IslandColors) {
    val img = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(12.dp)).background(c.track),
        contentAlignment = Alignment.Center,
    ) {
        if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.size(26.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.OpenInFull, "Open video", tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

/** App-provided media button (like, shuffle, repeat…). Keeps its slot even when absent, for balance. */
@Composable
private fun CustomActionButton(action: com.galaxyisland.model.MediaCustomAction?, c: IslandColors, onClick: () -> Unit) {
    if (action == null) {
        Spacer(Modifier.size(40.dp))
        return
    }
    val img = remember(action.icon) { action.icon?.asImageBitmap() }
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (img != null) {
            Image(img, action.label, colorFilter = ColorFilter.tint(c.fg.copy(alpha = 0.85f)), modifier = Modifier.size(22.dp))
        } else {
            T(action.label.take(1).uppercase(), c.fg, 15.sp, FontWeight.SemiBold)
        }
    }
}

/** Thicker seek bar with a thumb; the played part glows in the artwork colour. */
@Composable
private fun SeekBar(fraction: Float?, c: IslandColors, accent: Color, modifier: Modifier) {
    val f by animateFloatAsState(fraction ?: 0f, tween(300), label = "seek")
    Canvas(modifier) {
        val h = 5.dp.toPx()
        val top = (size.height - h) / 2
        val r = CornerRadius(h / 2, h / 2)
        drawRoundRect(c.track, Offset(0f, top), Size(size.width, h), r)
        if (fraction != null) {
            val w = size.width * f
            drawRoundRect(
                Brush.horizontalGradient(listOf(accent.copy(alpha = 0.7f), c.fg), startX = 0f, endX = w.coerceAtLeast(1f)),
                Offset(0f, top), Size(w, h), r,
            )
            drawCircle(c.fg, 6.dp.toPx(), Offset(w.coerceIn(6.dp.toPx(), size.width - 6.dp.toPx()), size.height / 2))
        }
    }
}

@Composable
private fun CallExpanded(a: CallActivity, dims: IslandDims, c: IslandColors, cb: IslandCallbacks) {
    val tint = AppThemes.of(a.packageName)?.accent ?: CallGreen
    ExpandedFrame(dims, c, a.appLabel, if (a.isIncoming) "Incoming" else "", tint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(a.avatar, a.caller, 46.dp, tint)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(a.caller, c.fg, 17.sp, FontWeight.SemiBold)
                if (a.startedAtWall != null) CallTime(a, tint, 13) else T(a.status, c.dim, 13.sp)
            }
        }
        if (a.isIncoming) {
            if (a.actions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                ActionRow(a, a.actions, c, cb)
            }
        } else {
            Spacer(Modifier.height(14.dp))
            CallControls(a, c, cb)
        }
    }
}

/** Ongoing call: mute, speaker, keypad, end — like the in-call screen. */
@Composable
private fun CallControls(a: CallActivity, c: IslandColors, cb: IslandCallbacks) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val audio by produceState(Pair(false, false)) {
        while (true) {
            value = com.galaxyisland.util.CallAudio.isMuted(ctx) to com.galaxyisland.util.CallAudio.isSpeaker(ctx)
            delay(600)
        }
    }
    val l = { words: List<String> -> a.actions.firstOrNull { act -> words.any { it in act.label.lowercase() } } }
    val isPhone = a.packageName in com.galaxyisland.overlay.PHONE_APPS
    val canSpeaker = isPhone || l(com.galaxyisland.overlay.SPEAKER_WORDS) != null
    val canEnd = l(com.galaxyisland.overlay.END_WORDS) != null || (isPhone && com.galaxyisland.util.PhoneControl.allowed(ctx))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        val th = AppThemes.of(a.packageName)
        CallKey(if (audio.first) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", audio.first, c, theme = th) {
            cb.callMute(a); cb.haptic(HapticKind.CLICK)
        }
        if (canSpeaker) {
            CallKey(Icons.AutoMirrored.Rounded.VolumeUp, "Speaker", audio.second, c, theme = th) {
                cb.callSpeaker(a); cb.haptic(HapticKind.CLICK)
            }
        }
        if (isPhone) CallKey(Icons.Rounded.Dialpad, "Keypad", false, c) { cb.open(a) }
        else CallKey(Icons.Rounded.OpenInFull, "Open", false, c) { cb.open(a) }
        if (canEnd) {
            CallKey(Icons.Rounded.CallEnd, "End", false, c, danger = true) {
                cb.callEnd(a); cb.haptic(HapticKind.HEAVY)
            }
        }
    }
    // The call app's other buttons (Discord "Deafen", Teams "Raise hand", video…)
    val extras = callExtras(a)
    if (extras.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        ActionRow(a, extras, c, cb)
    }
}

fun callExtras(a: CallActivity) = a.actions.filter { act ->
    val l = act.label.lowercase()
    com.galaxyisland.overlay.MUTE_WORDS.none { it in l } &&
        com.galaxyisland.overlay.SPEAKER_WORDS.none { it in l } &&
        com.galaxyisland.overlay.END_WORDS.none { it in l }
}.take(2)

@Composable
private fun CallKey(
    icon: ImageVector, label: String, on: Boolean, c: IslandColors, danger: Boolean = false,
    theme: AppTheme? = null, onClick: () -> Unit,
) {
    val onBg = theme?.accent ?: c.fg
    val onFg = theme?.onAccent ?: c.bg
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .background(when { danger -> RecRed; on -> onBg; else -> c.track })
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = when { danger -> Color.White; on -> onFg; else -> c.fg }, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        T(label, c.dim, 12.sp)
    }
}

@Composable
private fun TimerExpanded(a: TimerActivity, dims: IslandDims, c: IslandColors, cb: IslandCallbacks) {
    val now = rememberWallClock(200)
    val v = a.valueAt(now)
    ExpandedFrame(dims, c, a.label, if (a.pausedValueMs != null) "Paused" else "", TimerOrange) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val f = a.fractionAt(now)
            Box(contentAlignment = Alignment.Center) {
                Ring(f ?: 1f, TimerOrange, c.track, 50.dp, stroke = 5.dp)
                Icon(Icons.Rounded.Timer, null, tint = TimerOrange, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            T(
                if (!a.timeKnown) "Running" else if (a.countDown) formatDuration(v) else formatElapsed(v),
                TimerOrange, 36.sp, FontWeight.Light, tnum = true, modifier = Modifier.weight(1f),
            )
        }
        if (!a.isOwn && a.actions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            ActionRow(a, a.actions, c, cb)
        }
        if (a.isOwn) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (a.pausedValueMs != null) "Resume" else "Pause", TimerOrange.copy(alpha = 0.22f), TimerOrange, Modifier.weight(1f)) {
                    cb.timerToggle(); cb.haptic(HapticKind.CLICK)
                }
                if (a.countDown) {
                    Pill("+1:00", c.track, c.fg, Modifier.weight(1f)) { cb.timerAdd(60_000); cb.haptic(HapticKind.TICK) }
                }
                Pill("Cancel", c.track, c.fg, Modifier.weight(1f)) { cb.timerCancel(); cb.haptic(HapticKind.CLICK) }
            }
        }
    }
}

@Composable
private fun ChargingExpanded(a: ChargingActivity, dims: IslandDims, c: IslandColors) {
    ExpandedFrame(dims, c, a.source, if (a.isFull) "Full" else "Charging", ChargeGreen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BatteryGlyph(a.level, ChargeGreen, c, Modifier.size(width = 66.dp, height = 30.dp), charging = a.isCharging)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                T("${a.level}%", c.fg, 26.sp, FontWeight.SemiBold, tnum = true)
                val details = buildList {
                    a.temperatureC?.let { add("%.1f °C".format(it)) }
                    a.minutesToFull?.let { add(if (it >= 60) com.galaxyisland.i18n.t("full in {0} h {1} min", it / 60, it % 60) else com.galaxyisland.i18n.t("full in {0} min", it)) }
                }.joinToString(" · ")
                if (details.isNotEmpty()) T(details, c.dim, 13.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- alerts

@Composable
private fun Alert(a: LiveActivity?, dims: IslandDims, c: IslandColors, accent: Color) {
    when (a) {
        is NotificationAlert -> NotificationHeader(a, dims, c) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NotifIcon(a, 40.dp, c)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    T(a.title, c.fg, 14.sp, FontWeight.SemiBold)
                    T(a.text, c.dim, 13.sp)
                }
            }
        }
        is ChargingActivity -> SideFrame(dims,
            {
                Glyph(Icons.Rounded.Bolt, ChargeGreen, glyphSize(dims) * 0.85f)
                Spacer(Modifier.width(6.dp))
                T(if (a.isFull) "Charged" else "Charging", c.fg, 13.sp, FontWeight.SemiBold)
            },
            {
                BatteryGlyph(a.level, ChargeGreen, c, Modifier.size(width = 26.dp, height = 13.dp), charging = true, fillFromZero = true)
                Spacer(Modifier.width(6.dp))
                T("${a.level}%", ChargeGreen, 14.sp, FontWeight.SemiBold, tnum = true)
            })
        is StatusAlert -> {
            val color = statusColor(a)
            SideFrame(dims,
                {
                    Glyph(statusIcon(a), color, glyphSize(dims) * 0.85f)
                    Spacer(Modifier.width(6.dp))
                    T(a.title, c.fg, 13.sp, FontWeight.SemiBold)
                },
                {
                    if (a.kind == StatusKind.VOLUME && a.progress != null) {
                        LinearBar(a.progress, c.fg, c.track, Modifier.width(64.dp).height(6.dp))
                    } else {
                        T(a.subtitle, color, 13.sp, FontWeight.Medium, tnum = true)
                    }
                })
        }
        else -> Compact(a, dims, c, accent, null)
    }
}

@Composable
private fun NotificationHeader(a: NotificationAlert, dims: IslandDims, c: IslandColors, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().height(dims.compactH - 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a.appIcon, 14.dp, Icons.Rounded.Notifications, c)
                Spacer(Modifier.width(5.dp))
                T(a.appLabel, c.dim, 12.sp, FontWeight.Medium)
            }
            Spacer(Modifier.width(dims.cameraW + 24.dp))
            Box(Modifier.weight(1f).padding(end = 26.dp), contentAlignment = Alignment.CenterEnd) { T("now", c.dim, 12.sp) }
        }
        body()
    }
}

@Composable
private fun NotificationExpanded(a: NotificationAlert, dims: IslandDims, c: IslandColors, accent: Color, cb: IslandCallbacks) {
    NotificationHeader(a, dims, c) {
        Row(verticalAlignment = Alignment.Top) {
            NotifIcon(a, 40.dp, c)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T(a.title, c.fg, 15.sp, FontWeight.SemiBold)
                T(a.text, c.dim, 13.sp, lines = 4)
            }
        }
        Spacer(Modifier.weight(1f))
        if (a.suggestions.isNotEmpty() && a.reply != null) {
            // Replies suggested on the phone; one tap sends it through the app's own reply action.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                a.suggestions.forEach { text ->
                    Pill(text, accent.copy(alpha = 0.18f), c.fg, corner = 18.dp) {
                        cb.sendReply(a, text); cb.haptic(HapticKind.CLICK)
                    }
                }
            }
        }
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            a.actions.take(2).forEach { act ->
                val th = AppThemes.of(a.packageName)
                Pill(
                    if (act.needsTextInput) "${act.label} ↗" else act.label,
                    if (th != null) th.accent else accent.copy(alpha = 0.22f),
                    th?.onAccent ?: c.fg, Modifier.weight(1f),
                    corner = th?.corner ?: 18.dp, brush = th?.gradient?.let { th.buttonBrush() },
                ) {
                    cb.action(a, act); cb.haptic(HapticKind.CLICK)
                }
            }
            Pill("Clear", c.track, c.fg, Modifier.weight(1f), icon = Icons.Rounded.Close) {
                cb.clearNotification(a); cb.haptic(HapticKind.CLICK)
            }
            if (a.actions.size < 2) {
                Pill("Mute app", c.track, c.dim, Modifier.weight(1f), icon = Icons.Rounded.NotificationsOff) {
                    cb.muteApp(a.packageName); cb.haptic(HapticKind.CLICK)
                }
            }
        }
    }
}

private fun statusIcon(s: StatusAlert): ImageVector = when (s.kind) {
    StatusKind.HEADPHONES -> if (s.connected) Icons.Rounded.Headphones else Icons.Rounded.HeadsetOff
    StatusKind.BLUETOOTH -> if (s.connected) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled
    StatusKind.WIFI -> if (s.connected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff
    StatusKind.VOLUME -> if (s.connected) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff
    StatusKind.BATTERY_LOW -> Icons.Rounded.BatteryAlert
    StatusKind.BATTERY_FULL -> Icons.Rounded.BatteryFull
    StatusKind.CHARGER -> Icons.Rounded.PowerOff
    StatusKind.TIMER_DONE -> Icons.Rounded.Alarm
    StatusKind.HANDSFREE -> Icons.Rounded.RecordVoiceOver
    StatusKind.RINGER -> if (s.connected) Icons.Rounded.NotificationsActive else if (s.title == "Silent") Icons.Rounded.NotificationsOff else Icons.Rounded.Vibration
    StatusKind.SCREENSHOT -> Icons.Rounded.Screenshot
    StatusKind.INFO -> Icons.Rounded.Notifications
}

// ---------------------------------------------------------------- building blocks

@Composable
private fun Glyph(icon: ImageVector, tint: Color, size: Dp) =
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))

@Composable
private fun Art(bitmap: Bitmap?, size: Dp, corner: Dp, c: IslandColors) {
    val img = remember(bitmap) { bitmap?.asImageBitmap() }
    if (img != null) {
        Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(corner)))
    } else {
        Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(c.track), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = c.fg, modifier = Modifier.size(size * 0.6f))
        }
    }
}

@Composable
private fun AppIcon(bitmap: Bitmap?, size: Dp, fallback: ImageVector, c: IslandColors) {
    val img = remember(bitmap) { bitmap?.asImageBitmap() }
    if (img != null) Image(img, null, modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
    else Icon(fallback, null, tint = c.fg, modifier = Modifier.size(size))
}

@Composable
private fun NotifIcon(a: NotificationAlert, size: Dp, c: IslandColors) {
    Box {
        val large = remember(a.largeIcon) { a.largeIcon?.asImageBitmap() }
        if (large != null) {
            Image(large, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
            Box(Modifier.align(Alignment.BottomEnd).size(size * 0.42f).clip(CircleShape).background(c.bg).padding(1.5.dp)) {
                AppIcon(a.appIcon, size * 0.42f - 3.dp, Icons.Rounded.Notifications, c)
            }
        } else {
            AppIcon(a.appIcon, size, Icons.Rounded.Notifications, c)
        }
    }
}

@Composable
private fun NavIcon(bitmap: Bitmap?, size: Dp) {
    val img = remember(bitmap) { bitmap?.asImageBitmap() }
    if (img != null) Image(img, null, modifier = Modifier.size(size))
    else Icon(Icons.Rounded.Navigation, null, tint = NavBlue, modifier = Modifier.size(size))
}

@Composable
private fun Avatar(bitmap: Bitmap?, name: String, size: Dp, color: Color) {
    val img = remember(bitmap) { bitmap?.asImageBitmap() }
    if (img != null) {
        Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).uppercase().ifEmpty { "?" }, color = color, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CallTime(a: CallActivity, color: Color, sizeSp: Int) {
    val start = a.startedAtWall
    if (start == null) {
        T(if (a.isIncoming) "Incoming" else a.status, color, sizeSp.sp, FontWeight.SemiBold)
    } else {
        val now = rememberWallClock(500)
        T(formatElapsed(now - start), color, sizeSp.sp, FontWeight.SemiBold, tnum = true)
    }
}

@Composable
private fun RecDot(size: Dp) {
    val t = rememberInfiniteTransition(label = "rec")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "recA")
    Box(Modifier.size(size).graphicsLayer { alpha = a }.clip(CircleShape).background(RecRed))
}

@Composable
fun Ring(fraction: Float, color: Color, track: Color, size: Dp, stroke: Dp = 3.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(300), label = "ring")
    Canvas(Modifier.size(size)) {
        val s = stroke.toPx()
        val inset = s / 2
        val arcSize = Size(this.size.width - s, this.size.height - s)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(s))
        drawArc(color, -90f, 360f * f, false, Offset(inset, inset), arcSize, style = Stroke(s, cap = StrokeCap.Round))
    }
}

@Composable
fun LinearBar(fraction: Float?, color: Color, track: Color, modifier: Modifier, barHeight: Dp? = null) {
    val f by animateFloatAsState((fraction ?: 0f).coerceIn(0f, 1f), tween(250), label = "bar")
    val t = rememberInfiniteTransition(label = "indet")
    val sweep by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100)), label = "sweep")
    Canvas(modifier) {
        val h = barHeight?.toPx() ?: size.height
        val top = (size.height - h) / 2
        val r = CornerRadius(h / 2, h / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, h), r)
        if (fraction == null) {
            val w = size.width * 0.3f
            drawRoundRect(color, Offset((size.width + w) * sweep - w, top), Size(w, h), r)
        } else {
            drawRoundRect(color, Offset(0f, top), Size(size.width * f, h), r)
        }
    }
}

/**
 * Audio bars. With the optional real visualizer the heights follow the actual spectrum,
 * otherwise they run a tempo animation while playback is active and settle when paused.
 */
@Composable
fun Bars(playing: Boolean, color: Color, bands: FloatArray?, modifier: Modifier) {
    val count = 4
    val t = rememberInfiniteTransition(label = "bars")
    val durations = intArrayOf(520, 380, 610, 450)
    val anim = (0 until count).map { i ->
        t.animateFloat(
            0.2f, 1f,
            infiniteRepeatable(tween(durations[i], easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(i * 110)),
            label = "b$i",
        )
    }
    val real = bands != null && bands.any { it > 0.03f }
    val smooth = (0 until count).map { i ->
        animateFloatAsState(if (real) bands!![i % bands.size] else 0f, tween(90), label = "r$i")
    }
    val level by animateFloatAsState(if (playing) 1f else 0f, tween(350), label = "level")
    Canvas(modifier) {
        val gap = size.width * 0.14f
        val bw = (size.width - gap * (count - 1)) / count
        for (i in 0 until count) {
            val v = if (real) smooth[i].value.coerceAtLeast(0.1f) else anim[i].value
            val h = size.height * (0.16f + 0.84f * v * level)
            drawRoundRect(
                color, Offset(i * (bw + gap), (size.height - h) / 2), Size(bw, h), CornerRadius(bw / 2, bw / 2),
            )
        }
    }
}

@Composable
private fun BatteryGlyph(
    level: Int, color: Color, c: IslandColors, modifier: Modifier,
    charging: Boolean, fillFromZero: Boolean = false,
) {
    val anim = remember { Animatable(if (fillFromZero) 0f else level / 100f) }
    LaunchedEffect(level) { anim.animateTo(level / 100f, tween(if (fillFromZero) 900 else 300, easing = FastOutSlowInEasing)) }
    val t = rememberInfiniteTransition(label = "charge")
    val pulse by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Canvas(modifier) {
        val nub = size.width * 0.07f
        val bodyW = size.width - nub - size.width * 0.03f
        val stroke = size.height * 0.08f
        val r = CornerRadius(size.height * 0.28f, size.height * 0.28f)
        drawRoundRect(c.dim, Offset.Zero, Size(bodyW, size.height), r, style = Stroke(stroke))
        drawRoundRect(c.dim, Offset(bodyW + size.width * 0.03f, size.height * 0.3f), Size(nub, size.height * 0.4f),
            CornerRadius(nub / 2, nub / 2))
        val pad = stroke * 1.8f
        val fillW = (bodyW - pad * 2) * anim.value
        drawRoundRect(
            color.copy(alpha = if (charging) pulse else 1f),
            Offset(pad, pad), Size(fillW.coerceAtLeast(0f), size.height - pad * 2),
            CornerRadius(r.x * 0.6f, r.y * 0.6f),
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, tint: Color, box: Dp, iconSize: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(box).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (enabled) tint else tint.copy(alpha = 0.3f), modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun Pill(
    label: String, bg: Color, fg: Color, modifier: Modifier = Modifier,
    icon: ImageVector? = null, corner: Dp = 18.dp, brush: Brush? = null, onClick: () -> Unit,
) {
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(corner))
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(bg))
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
        }
        T(label, fg, 13.sp, FontWeight.SemiBold)
    }
}

private val declineWords = listOf("decline", "reject", "end", "hang", "odmiet", "ukonč", "zložiť", "zavesiť", "ablehnen", "auflegen", "stop")
private val acceptWords = listOf("answer", "accept", "prijať", "prijat", "annehmen", "zdvihnúť")

@Composable
private fun ActionRow(owner: LiveActivity, actions: List<IslandAction>, c: IslandColors, cb: IslandCallbacks) {
    val th = AppThemes.of(owner.packageName)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.take(3).forEachIndexed { i, act ->
            val l = act.label.lowercase()
            val decline = declineWords.any { it in l }
            val accept = acceptWords.any { it in l }
            // First button gets the app's signature style, the rest are quieter — like in the apps.
            val primary = th != null && !decline && !accept && i == 0
            val (bg, fg) = when {
                decline -> RecRed to Color.White
                accept -> CallGreen to Color.White
                primary -> th!!.accent to th.onAccent
                th != null -> th.accent.copy(alpha = 0.2f) to c.fg
                else -> c.track to c.fg
            }
            Pill(
                act.label, bg, fg, Modifier.weight(1f),
                icon = if (decline && owner is CallActivity) Icons.Rounded.Close else null,
                corner = th?.corner ?: 18.dp,
                brush = if (primary) th?.gradient?.let { th.buttonBrush() } else null,
            ) {
                cb.action(owner, act); cb.haptic(HapticKind.CLICK)
            }
        }
    }
}


/** Soft wash of the app's colours in the top-left corner (Discord blurple, WhatsApp green, Instagram gradient…). */
private fun Modifier.appWash(theme: AppTheme): Modifier = drawBehind {
    val colors = theme.gradient ?: listOf(theme.accent, theme.accent)
    drawRect(
        Brush.radialGradient(
            listOf(colors.first().copy(alpha = 0.30f), colors.last().copy(alpha = 0.10f), Color.Transparent),
            center = Offset(size.width * 0.1f, size.height * 0.2f),
            radius = size.width * 0.9f,
        )
    )
}


/** Small X in the top-right corner: closes this item on the island (until something new happens). */
@Composable
private fun CloseButton(dims: IslandDims, c: IslandColors, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .padding(top = (dims.compactH - 26.dp) / 2, end = 12.dp)
            .size(26.dp)
            .clip(CircleShape)
            .background(c.track)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Close, "Close", tint = c.fg, modifier = Modifier.size(15.dp))
    }
}


/** Tap the idle island: one-tap system actions, each doing the real thing. */
@Composable
private fun QuickPanel(dims: IslandDims, c: IslandColors, cb: IslandCallbacks) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val torchOn by com.galaxyisland.IslandApp.instance.hub.snapshot.collectAsState()
    val isTorch = torchOn.activities.any { it is com.galaxyisland.model.FlashlightActivity }
    val ringer by produceState(com.galaxyisland.util.QuickActions.ringerMode(ctx)) {
        while (true) { value = com.galaxyisland.util.QuickActions.ringerMode(ctx); delay(700) }
    }
    val ringerIcon = when (ringer) {
        android.media.AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration
        android.media.AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.NotificationsOff
        else -> Icons.Rounded.NotificationsActive
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(dims.compactH), verticalAlignment = Alignment.CenterVertically) {
            T("Quick actions", c.dim, 12.sp, FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            QuickKey(Icons.Rounded.FlashlightOn, if (isTorch) "On" else "Light", isTorch, TorchYellow, c) { cb.quick(com.galaxyisland.util.QuickAction.TORCH) }
            QuickKey(Icons.Rounded.Screenshot, "Shot", false, c.fg, c) { cb.quick(com.galaxyisland.util.QuickAction.SCREENSHOT) }
            QuickKey(Icons.Rounded.PhotoCamera, "Camera", false, c.fg, c) { cb.quick(com.galaxyisland.util.QuickAction.CAMERA) }
            QuickKey(ringerIcon, com.galaxyisland.util.QuickActions.ringerLabel(ringer).substringBefore(' '), ringer != android.media.AudioManager.RINGER_MODE_NORMAL, NavBlue, c) { cb.quick(com.galaxyisland.util.QuickAction.RINGER) }
            QuickKey(Icons.Rounded.Timer, "5 min", false, TimerOrange, c) { cb.quick(com.galaxyisland.util.QuickAction.TIMER) }
            QuickKey(Icons.Rounded.Timelapse, "Stopw.", false, TimerOrange, c) { cb.quick(com.galaxyisland.util.QuickAction.STOPWATCH) }
        }
    }
}

@Composable
private fun QuickKey(icon: ImageVector, label: String, on: Boolean, onColor: Color, c: IslandColors, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(if (on) onColor else c.track).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = if (on) Color.Black else c.fg, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        T(label, c.dim, 11.sp)
    }
}


const val NAV_LINES = 4
val NAV_MAP_H = 160.dp

fun stopsWord(n: Int) = if (n == 1) "stop" else "stops"

/** The map app's own arrow when it provides one, otherwise our arrow for the detected turn. */
@Composable
private fun ManeuverIcon(a: NavigationActivity, size: Dp, tint: Color) {
    if (a.icon != null && a.maneuver != com.galaxyisland.nav.Maneuver.TRANSIT) {
        NavIcon(a.icon, size)
        return
    }
    val icon = when (a.maneuver) {
        Maneuver.LEFT -> Icons.Rounded.TurnLeft
        Maneuver.RIGHT -> Icons.Rounded.TurnRight
        Maneuver.SLIGHT_LEFT -> Icons.Rounded.TurnSlightLeft
        Maneuver.SLIGHT_RIGHT -> Icons.Rounded.TurnSlightRight
        Maneuver.SHARP_LEFT -> Icons.Rounded.TurnSharpLeft
        Maneuver.SHARP_RIGHT -> Icons.Rounded.TurnSharpRight
        Maneuver.STRAIGHT -> Icons.Rounded.Straight
        Maneuver.UTURN -> Icons.Rounded.UTurnLeft
        Maneuver.ROUNDABOUT -> Icons.Rounded.RoundaboutRight
        Maneuver.EXIT -> Icons.Rounded.ForkRight
        Maneuver.ARRIVE -> Icons.Rounded.Flag
        Maneuver.TRANSIT -> Icons.Rounded.DirectionsBus
        Maneuver.UNKNOWN -> Icons.Rounded.Navigation
    }
    Icon(icon, null, tint = tint, modifier = Modifier.size(size))
}
