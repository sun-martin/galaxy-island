package com.galaxyisland.overlay.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateValueAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import com.galaxyisland.core.ActivityHub
import com.galaxyisland.core.IslandSnapshot
import com.galaxyisland.model.CallActivity
import com.galaxyisland.model.ChargingActivity
import com.galaxyisland.model.LiveActivity
import com.galaxyisland.model.MediaActivity
import com.galaxyisland.model.NavigationActivity
import com.galaxyisland.model.NotificationAlert
import com.galaxyisland.model.ProgressActivity
import com.galaxyisland.model.RecordingActivity
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.TimerActivity
import com.galaxyisland.overlay.CutoutSpec
import com.galaxyisland.overlay.HapticKind
import com.galaxyisland.overlay.IslandCallbacks
import com.galaxyisland.settings.Appearance
import com.galaxyisland.settings.IslandConfig
import com.galaxyisland.settings.IslandStyle
import com.galaxyisland.settings.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Mode { HIDDEN, IDLE, COMPACT, EXPANDED, ALERT, ALERT_EXPANDED, QUICK;
    val isOpen get() = this == EXPANDED || this == ALERT_EXPANDED || this == QUICK
}

/** Device-independent island metrics derived from the real camera cutout. */
data class IslandDims(
    val cameraW: Dp,
    val cameraH: Dp,
    val compactH: Dp,
    val pillTop: Dp,
    val screenW: Dp,
    val hasCutout: Boolean,
    val landscape: Boolean,
) {
    val expandedW: Dp get() = min(screenW.value - 16f, 420f).dp

    companion object {
        fun from(g: CutoutSpec, cfg: IslandConfig, originYpx: Int = 0): IslandDims {
            val d = g.density
            val camW = (g.width / d).dp
            val camH = (g.height / d).dp
            val compact = compactHeight(camH.value, cfg).dp
            // Relative to our window's real top edge, so the lens is centred vertically too.
            val top = (((g.centerY - originYpx) / d) - compact.value / 2f + cfg.offsetYdp).coerceAtLeast(1f).dp
            return IslandDims(camW, camH, compact, top, (g.screenWidth / d).dp, g.hasCutout, g.isLandscape)
        }
    }
}

data class IslandColors(val bg: Color, val bg2: Color, val fg: Color, val dim: Color, val track: Color, val accent: Color)

@Composable
fun islandColors(config: IslandConfig): IslandColors {
    val light = when (config.appearance) {
        Appearance.BLACK -> false
        Appearance.LIGHT -> true
        Appearance.AUTO -> !isSystemInDarkTheme()
    }
    val accent = Color(config.accent.toInt())
    return if (light) {
        IslandColors(Color(0xFFF4F4F7), Color(0xFFE6E6EB), Color(0xFF111114), Color(0xFF55555D), Color(0x1F000000), accent)
    } else {
        IslandColors(Color.Black, Color(0xFF1A1A1E), Color.White, Color(0xFFAEAEB6), Color(0x33FFFFFF), accent)
    }
}

/** Entry point used by the real overlay window. */
@Composable
fun IslandOverlay(
    hub: ActivityHub,
    settings: SettingsRepository,
    geometry: CutoutSpec,
    shiftPx: Int,
    originYpx: Int,
    suspended: Boolean,
    outsideTouches: Int,
    bands: StateFlow<FloatArray>,
    callbacks: IslandCallbacks,
    onSizeRequest: (Int, Int, Boolean) -> Unit,
) {
    val snapshot by hub.snapshot.collectAsState()
    val config by settings.config.collectAsState()
    val bandValues by bands.collectAsState()
    val dims = remember(geometry, originYpx, config.scale, config.offsetYdp, config.heightExtraDp) {
        IslandDims.from(geometry, config, originYpx)
    }
    Box(Modifier.fillMaxSize().offset { IntOffset(shiftPx, 0) }) {
        IslandScene(
            snapshot = snapshot,
            config = config,
            dims = dims,
            density = geometry.density,
            suspended = suspended,
            outsideTouches = outsideTouches,
            bands = bandValues,
            callbacks = callbacks,
            onSizeRequest = onSizeRequest,
        )
    }
}

private val DpSizeConverter: TwoWayConverter<DpSize, AnimationVector2D> = TwoWayConverter(
    convertToVector = { AnimationVector2D(it.width.value, it.height.value) },
    convertFromVector = { DpSize(it.v1.dp, it.v2.dp) },
)

private val BubbleGap = 6.dp
private val Margin = 22.dp

/**
 * The island and its satellite bubble. Shared by the overlay and the in-app live preview.
 */
@Composable
fun IslandScene(
    snapshot: IslandSnapshot,
    config: IslandConfig,
    dims: IslandDims,
    density: Float,
    outsideTouches: Int,
    bands: FloatArray?,
    callbacks: IslandCallbacks,
    onSizeRequest: ((Int, Int, Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    suspended: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    var alertExpanded by remember { mutableStateOf(false) }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var pulse by remember { mutableIntStateOf(0) }

    val activities = snapshot.activities
    val transient = snapshot.transient
    val primary = activities.firstOrNull { it.key == selectedKey } ?: activities.firstOrNull()
    val secondary = activities.firstOrNull { it.key != primary?.key }
    var collapsedIncoming by remember { mutableStateOf<String?>(null) }
    var quickOpen by remember { mutableStateOf(false) }
    val incomingCall = primary is CallActivity && primary.isIncoming && collapsedIncoming != primary.key
    val hidden = suspended || !config.enabled || (dims.landscape && config.hideInLandscape)

    val mode = when {
        hidden -> Mode.HIDDEN
        transient != null -> if (alertExpanded && transient is NotificationAlert) Mode.ALERT_EXPANDED else Mode.ALERT
        primary == null && quickOpen -> Mode.QUICK
        primary == null -> if (config.showWhenIdle && dims.hasCutout) Mode.IDLE else Mode.HIDDEN
        expanded || incomingCall -> Mode.EXPANDED
        else -> Mode.COMPACT
    }
    val item: LiveActivity? = when (mode) {
        Mode.ALERT, Mode.ALERT_EXPANDED -> transient
        Mode.COMPACT, Mode.EXPANDED -> primary
        else -> null
    }

    LaunchedEffect(transient?.key) { alertExpanded = false }
    LaunchedEffect(primary == null) { if (primary == null) expanded = false }
    LaunchedEffect(expanded, quickOpen, interaction) {
        if (expanded || quickOpen) {
            delay(config.autoCollapseSec * 1000L)
            expanded = false
            quickOpen = false
        }
    }
    LaunchedEffect(primary != null) { if (primary != null) quickOpen = false }
    val closeQuick by com.galaxyisland.util.QuickActions.closePanel.collectAsState()
    LaunchedEffect(closeQuick) { if (closeQuick > 0) quickOpen = false }
    LaunchedEffect(outsideTouches) {
        if (outsideTouches > 0) {
            expanded = false
            alertExpanded = false
            quickOpen = false
        }
    }
    LaunchedEffect(snapshot.transientSerial) {
        if (snapshot.transientSerial > 0 && transient != null) {
            callbacks.haptic(if (transient is StatusAlert && transient.kind.name == "TIMER_DONE") HapticKind.HEAVY else HapticKind.TICK)
        }
    }

    val colors = islandColors(config)
    val accent = accentFor(item, colors.accent)
    val extra = config.widthExtraDp.dp
    val target: DpSize = when (mode) {
        Mode.HIDDEN -> if (dims.hasCutout) DpSize(dims.cameraW, dims.cameraH) else DpSize(0.dp, 0.dp)
        Mode.IDLE -> DpSize(pillW(IDLE_EAR, dims, config, extra), dims.compactH)
        Mode.COMPACT -> DpSize(pillW(compactWidth(item), dims, config, extra), dims.compactH)
        Mode.EXPANDED -> DpSize(dims.expandedW, dims.compactH + expandedBody(item))
        Mode.ALERT -> alertSize(item, dims, config, extra)
        Mode.ALERT_EXPANDED -> DpSize(dims.expandedW, dims.compactH + alertExpandedBody(item))
        Mode.QUICK -> DpSize(dims.expandedW, dims.compactH + QUICK_BODY)
    }
    val cornerTarget: Dp = when (mode) {
        Mode.HIDDEN -> dims.cameraH / 2
        Mode.IDLE, Mode.COMPACT -> dims.compactH / 2
        Mode.EXPANDED, Mode.ALERT_EXPANDED, Mode.QUICK -> 38.dp
        Mode.ALERT -> if (item is NotificationAlert) 32.dp else target.height / 2
    }
    val topExtraTarget = if (mode == Mode.HIDDEN) (dims.compactH - dims.cameraH) / 2 else 0.dp
    val showBubble = mode == Mode.COMPACT && secondary != null

    // Window size the overlay needs for the *target* state.
    val bubbleSpace = if (showBubble) (BubbleGap + dims.compactH) * 2 else 0.dp
    fun px(dp: Dp) = (dp.value * density).roundToInt()
    val reqW = px(target.width + bubbleSpace + Margin * 2)
    val reqH = px(dims.pillTop + topExtraTarget + target.height + Margin)
    val latestReq by rememberUpdatedState(reqW to reqH)
    LaunchedEffect(reqW, reqH) { onSizeRequest?.invoke(reqW, reqH, false) }

    val speed = config.animationSpeed.coerceIn(0.4f, 2.5f)
    val damping = (1f - config.bounciness * 0.6f).coerceIn(0.35f, 1f)
    val stiffness = Spring.StiffnessMediumLow * 1.4f * speed * speed
    // Opening may bounce (user's bounciness setting). Closing never overshoots: a bouncy spring
    // squeezed the island smaller than the pill and back, which read as it sliding away.
    val closing = !mode.isOpen
    val sizeSpec = if (closing) spring<DpSize>(dampingRatio = 1f, stiffness = stiffness * 1.25f)
        else spring(dampingRatio = damping, stiffness = stiffness)
    val size by animateValueAsState(
        targetValue = target,
        typeConverter = DpSizeConverter,
        animationSpec = sizeSpec,
        label = "islandSize",
        finishedListener = { onSizeRequest?.invoke(latestReq.first, latestReq.second, true) },
    )
    val corner by animateDpAsState(cornerTarget, spring(dampingRatio = 1f, stiffness = if (closing) stiffness * 1.25f else stiffness), label = "corner")
    val topExtra by animateDpAsState(topExtraTarget, spring(dampingRatio = 1f, stiffness = stiffness), label = "top")
    val alpha by animateFloatAsState(
        if (mode == Mode.HIDDEN) 0f else 1f,
        tween(((if (mode == Mode.HIDDEN) 260 else 120) / speed).toInt()),
        label = "alpha",
    )
    val elevated = mode == Mode.EXPANDED || mode == Mode.ALERT_EXPANDED || mode == Mode.QUICK || (mode == Mode.ALERT && item is NotificationAlert)
    // Shadow fades with the shape instead of vanishing the moment the island starts closing.
    val shadowDp by animateDpAsState(if (elevated) 14.dp else 0.dp, tween(((if (elevated) 200 else 260) / speed).toInt()), label = "shadow")
    val shape = RoundedCornerShape(corner.coerceAtMost(size.height / 2).coerceAtLeast(0.dp))

    // Gesture handlers always see the latest state.
    val state by rememberUpdatedState(Triple(mode, item, activities))
    val cfgNow by rememberUpdatedState(config)
    val onTap: () -> Unit = {
        val (m, it, _) = state
        interaction++
        callbacks.haptic(HapticKind.TICK)
        when (m) {
            Mode.COMPACT -> if (cfgNow.tapToExpand) {
                expanded = true
                pulse++
                callbacks.haptic(HapticKind.CLICK)
            } else it?.let { a -> callbacks.open(a) }
            Mode.EXPANDED, Mode.ALERT_EXPANDED -> it?.let { a -> callbacks.open(a); expanded = false }
            Mode.ALERT -> when {
                it is StatusAlert && it.contentIntent == null -> callbacks.dismissTransient()
                it != null -> callbacks.open(it)
            }
            Mode.IDLE -> if (cfgNow.quickActions) { quickOpen = true; pulse++; callbacks.haptic(HapticKind.CLICK) }
            Mode.QUICK -> quickOpen = false
            else -> Unit
        }
        Unit
    }
    val onLongPress: () -> Unit = {
        val (m, it, _) = state
        interaction++
        callbacks.haptic(HapticKind.HEAVY)
        when (m) {
            Mode.COMPACT -> if (cfgNow.tapToExpand) it?.let { a -> callbacks.open(a) } else { expanded = true; pulse++ }
            Mode.EXPANDED -> { expanded = false; collapsedIncoming = it?.key }
            Mode.ALERT -> if (it is NotificationAlert) { alertExpanded = true; callbacks.holdTransient() }
            Mode.ALERT_EXPANDED -> alertExpanded = false
            else -> Unit
        }
        Unit
    }
    val onSwipe: (Float, Float) -> Unit = { dx, dy ->
        val (m, it, list) = state
        interaction++
        if (abs(dx) > abs(dy)) {
            if (m == Mode.ALERT || m == Mode.ALERT_EXPANDED) {
                callbacks.dismissTransient()
            } else if (list.size > 1) {
                val idx = list.indexOfFirst { a -> a.key == it?.key }.coerceAtLeast(0)
                val next = if (dx < 0) (idx + 1) % list.size else (idx - 1 + list.size) % list.size
                selectedKey = list[next].key
                callbacks.haptic(HapticKind.TICK)
            }
        } else if (dy < 0) { // swipe up: dismiss / collapse
            when (m) {
                Mode.ALERT, Mode.ALERT_EXPANDED -> callbacks.dismissTransient()
                else -> { expanded = false; quickOpen = false; collapsedIncoming = it?.key }
            }
        } else { // swipe down: expand
            when (m) {
                Mode.COMPACT -> { expanded = true; callbacks.haptic(HapticKind.CLICK) }
                Mode.IDLE -> if (cfgNow.quickActions) { quickOpen = true; pulse++; callbacks.haptic(HapticKind.CLICK) }
                Mode.ALERT -> if (it is NotificationAlert) { alertExpanded = true; callbacks.holdTransient() }
                else -> Unit
            }
        }
        Unit
    }

    Box(modifier.fillMaxSize()) {
        val pillTop = dims.pillTop + topExtra

        val luxuryHalo = config.edgeLighting && mode == Mode.EXPANDED && item is MediaActivity
        if ((config.style == IslandStyle.GLOW && mode != Mode.HIDDEN && mode != Mode.IDLE) || luxuryHalo) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = pillTop)
                    .size(size)
                    .graphicsLayer { this.alpha = alpha * (if (luxuryHalo && config.style != IslandStyle.GLOW) 0.45f else 0.75f) }
                    .blur(14.dp, BlurredEdgeTreatment.Unbounded)
                    .background(accent.copy(alpha = 0.85f), shape)
            )
        }

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = pillTop)
                .size(size)
                .graphicsLayer { this.alpha = alpha }
                .shadow(shadowDp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(backgroundBrush(config, colors))
                .then(
                    if (config.style == IslandStyle.OUTLINE && mode != Mode.HIDDEN) Modifier.border(1.dp, accent.copy(alpha = 0.7f), shape)
                    else if (config.style == IslandStyle.GLASS && mode != Mode.HIDDEN) Modifier.border(0.6.dp, Color.White.copy(alpha = 0.12f), shape)
                    else Modifier
                )
                .islandGestures(
                    enabled = mode != Mode.HIDDEN,
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                    onSwipe = { dx, dy -> onSwipe(dx, dy) },
                )
        ) {
            AnimatedContent(
                targetState = Pair(mode, item),
                contentKey = { (m, a) -> m to a?.key },
                transitionSpec = {
                    val top = TransformOrigin(0.5f, 0f)
                    if (initialState.first.isOpen && !targetState.first.isOpen) {
                        // Closing: the big content shrinks up into the camera while fading, instead of
                        // being cut off by the edges; the small content appears once the pill is there.
                        // Short overlap so the pill is never an empty black blob mid-close.
                        (fadeIn(tween((150 / speed).toInt(), delayMillis = (60 / speed).toInt())) +
                            scaleIn(tween((200 / speed).toInt(), delayMillis = (50 / speed).toInt()), initialScale = 0.96f, transformOrigin = top))
                            .togetherWith(
                                fadeOut(tween((120 / speed).toInt())) +
                                    scaleOut(tween((200 / speed).toInt(), easing = FastOutSlowInEasing), targetScale = 0.55f, transformOrigin = top)
                            )
                    } else {
                        (fadeIn(tween((220 / speed).toInt(), delayMillis = (70 / speed).toInt())) +
                            scaleIn(tween((260 / speed).toInt()), initialScale = 0.9f, transformOrigin = top))
                            .togetherWith(fadeOut(tween((90 / speed).toInt())))
                    }
                },
                contentAlignment = Alignment.TopCenter,
                label = "content",
                modifier = Modifier.fillMaxSize(),
            ) { (m, a) ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .wrapContentSize(Alignment.TopCenter, unbounded = true)
                        .requiredSize(sizeFor(m, a, dims, config, extra))
                ) {
                    IslandContent(m, a, dims, colors, accentFor(a, colors.accent), bands, callbacks)
                }
            }
        }

        // Samsung-style effects: a light ripple when the island opens, then edge lighting
        // running around the rim while it's expanded (faster while music plays).
        if (config.edgeLighting) {
            LaunchedEffect(mode == Mode.EXPANDED) { if (mode == Mode.EXPANDED) pulse++ }
            OpenRipple(
                trigger = pulse, color = accent, pillSize = size, corner = corner,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = pillTop),
            )
            if (mode == Mode.EXPANDED || mode == Mode.ALERT_EXPANDED || mode == Mode.QUICK) {
                EdgeLight(
                    color = accent, pillSize = size, corner = corner,
                    fast = item is MediaActivity && item.isPlaying,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = pillTop).graphicsLayer { this.alpha = alpha },
                )
            }
        }

        if (showBubble && secondary != null) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = pillTop)
                    .offset(x = size.width / 2 + BubbleGap + dims.compactH / 2)
                    .size(dims.compactH)
                    .clip(CircleShape)
                    .background(colors.bg)
                    .islandGestures(
                        enabled = true,
                        onTap = { selectedKey = secondary.key; interaction++; callbacks.haptic(HapticKind.TICK) },
                        onLongPress = { selectedKey = secondary.key; expanded = true; callbacks.haptic(HapticKind.HEAVY) },
                        onSwipe = { _, _ -> },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BubbleContent(secondary, colors, accentFor(secondary, colors.accent), dims.compactH)
            }
        }
    }
}

private fun backgroundBrush(config: IslandConfig, c: IslandColors): Brush =
    if (config.style == IslandStyle.GLASS) Brush.verticalGradient(listOf(c.bg2, c.bg))
    else Brush.verticalGradient(listOf(c.bg, c.bg))

fun accentFor(a: LiveActivity?, fallback: Color): Color = when (a) {
    is MediaActivity -> a.accentArgb?.let { Color(it) } ?: AppThemes.of(a.packageName)?.accent ?: fallback
    is CallActivity -> AppThemes.of(a.packageName)?.accent ?: CallGreen
    is TimerActivity -> TimerOrange
    is ChargingActivity -> ChargeGreen
    is RecordingActivity -> RecRed
    is NavigationActivity -> AppThemes.of(a.packageName)?.accent ?: NavBlue
    is com.galaxyisland.model.LiveUpdateActivity -> AppThemes.of(a.packageName)?.accent ?: fallback
    is NotificationAlert -> AppThemes.of(a.packageName)?.accent ?: a.accentArgb?.let { Color(it) } ?: fallback
    is StatusAlert -> statusColor(a)
    is com.galaxyisland.model.FlashlightActivity -> TorchYellow
    else -> fallback
}

val CallGreen = Color(0xFF34C759)
val TorchYellow = Color(0xFFFFD60A)
val ChargeGreen = Color(0xFF30D158)
val TimerOrange = Color(0xFFFF9F0A)
val RecRed = Color(0xFFFF453A)
val NavBlue = Color(0xFF0A84FF)

fun statusColor(s: StatusAlert): Color = when {
    !s.connected -> Color(0xFF8E8E93)
    s.kind.name == "BATTERY_LOW" -> RecRed
    s.kind.name == "BATTERY_FULL" || s.kind.name == "CHARGER" -> ChargeGreen
    s.kind.name == "TIMER_DONE" -> TimerOrange
    s.kind.name == "VOLUME" -> Color.White
    else -> NavBlue
}

private const val IDLE_EAR = 34f
val QUICK_BODY = 92.dp

/** Black margin between the camera lens and the content on each side. */
val HoleGap = 6.dp

/** Pill height: camera + breathing room, then the user's height setting. */
fun compactHeight(cameraHdp: Float, cfg: IslandConfig): Float =
    ((max(cameraHdp + 10f, 30f) + cfg.heightExtraDp) * cfg.scale).coerceAtLeast(cameraHdp + 4f)

/**
 * iPhone-style symmetric pill: lens in the exact middle, two equal "ears" either side.
 * [ear] is the width of one ear; the width setting is shared equally by both sides.
 */
private fun pillW(ear: Float, dims: IslandDims, config: IslandConfig, extra: Dp): Dp =
    (dims.cameraW + (HoleGap + (ear * config.scale).dp) * 2 + extra).coerceAtLeast(dims.cameraW + 40.dp)

// Kept narrow so status-bar icons (clock, Wi-Fi, notifications) stay visible beside the island.
private fun compactWidth(a: LiveActivity?): Float = when (a) {
    is MediaActivity -> 46f
    is CallActivity -> 50f
    is TimerActivity -> 50f
    // Tight so it doesn't cover the status-bar chips Maps adds next to the clock ("📍 7 min").
    is NavigationActivity -> 42f
    is ChargingActivity -> 46f
    is ProgressActivity -> 44f
    is com.galaxyisland.model.FlashlightActivity -> 40f
    is com.galaxyisland.model.LiveUpdateActivity -> 44f
    is RecordingActivity -> 48f
    else -> 46f
}

/** Expanded notification: room for a row of suggested replies when there are any. */
private fun alertExpandedBody(a: LiveActivity?): Dp =
    if (a is NotificationAlert && a.suggestions.isNotEmpty() && a.reply != null) 194.dp else 150.dp

private fun expandedBody(a: LiveActivity?): Dp = when (a) {
    is MediaActivity -> 182.dp
    is CallActivity -> if (a.isIncoming) 108.dp else 140.dp + (if (callExtras(a).isNotEmpty()) 46.dp else 0.dp)
    is com.galaxyisland.model.LiveUpdateActivity -> 68.dp + (if (a.progress != null) 16.dp else 0.dp) + (if (a.actions.isNotEmpty()) 50.dp else 0.dp)
    is TimerActivity -> if (a.isOwn || a.actions.isNotEmpty()) 116.dp else 82.dp
    is NavigationActivity -> 90.dp + (if (a.actions.isNotEmpty()) 48.dp else 0.dp) +
        (if (a.lines.isNotEmpty()) 8.dp + 20.dp * minOf(a.lines.size, NAV_LINES) else 0.dp) +
        (if (com.galaxyisland.IslandApp.instance.settings.current.navMiniMap) NAV_MAP_H + 10.dp else 0.dp)
    is ChargingActivity -> 86.dp
    is ProgressActivity -> 76.dp
    is com.galaxyisland.model.FlashlightActivity -> 64.dp
    is RecordingActivity -> if (a.actions.isEmpty()) 64.dp else 104.dp
    else -> 64.dp
}

private fun alertSize(a: LiveActivity?, dims: IslandDims, config: IslandConfig, extra: Dp): DpSize = when (a) {
    is NotificationAlert -> DpSize(dims.expandedW, dims.compactH + 54.dp)
    is ChargingActivity -> DpSize(pillW(78f, dims, config, extra), dims.compactH)
    else -> DpSize(pillW(84f, dims, config, extra), dims.compactH)
}

/** Final (non-animated) size for content of a given mode, so text never reflows mid-animation. */
private fun sizeFor(m: Mode, a: LiveActivity?, dims: IslandDims, config: IslandConfig, extra: Dp): DpSize = when (m) {
    Mode.HIDDEN -> DpSize(dims.cameraW, dims.cameraH)
    Mode.IDLE -> DpSize(pillW(IDLE_EAR, dims, config, extra), dims.compactH)
    Mode.COMPACT -> DpSize(pillW(compactWidth(a), dims, config, extra), dims.compactH)
    Mode.EXPANDED -> DpSize(dims.expandedW, dims.compactH + expandedBody(a))
    Mode.ALERT -> alertSize(a, dims, config, extra)
    Mode.ALERT_EXPANDED -> DpSize(dims.expandedW, dims.compactH + alertExpandedBody(a))
    Mode.QUICK -> DpSize(dims.expandedW, dims.compactH + QUICK_BODY)
}

/**
 * Tap, long-press and four-direction swipe in one detector. Child buttons (play/pause etc.)
 * consume their events first, so they never also trigger "open app".
 */
fun Modifier.islandGestures(
    enabled: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onSwipe: (Float, Float) -> Unit,
): Modifier = if (!enabled) this else pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var total = Offset.Zero
        // 1 = released (tap), 2 = moved beyond slop (swipe), 3 = consumed by a child
        val outcome: Int? = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var r = 0
            while (r == 0) {
                val ev = awaitPointerEvent()
                val ch = ev.changes.firstOrNull { it.id == down.id }
                if (ch == null) {
                    r = 3
                } else if (!ch.pressed) {
                    r = if (ch.isConsumed) 3 else 1
                } else {
                    total += ch.positionChange()
                    if (ch.isConsumed) r = 3 else if (total.getDistance() > slop) r = 2
                }
            }
            r
        }
        when (outcome) {
            null -> {
                if (!down.isConsumed) onLongPress()
                // Swallow the rest of the gesture.
                do {
                    val ev = awaitPointerEvent()
                    ev.changes.forEach { it.consume() }
                } while (ev.changes.any { it.pressed })
            }
            1 -> onTap()
            2 -> {
                var released = false
                while (!released) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id }
                    if (ch == null || !ch.pressed) released = true else {
                        total += ch.positionChange()
                        ch.consume()
                    }
                }
                if (total.getDistance() > slop * 2) onSwipe(total.x, total.y)
            }
            else -> Unit
        }
    }
}


/** Light ring that expands from the rim and fades, like a Samsung edge-lighting pulse. */
@Composable
private fun OpenRipple(trigger: Int, color: Color, pillSize: DpSize, corner: Dp, modifier: Modifier) {
    val p = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            p.snapTo(0f)
            p.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier.size(pillSize)) {
        val t = p.value
        if (t >= 1f) return@Canvas
        // Two staggered rings for depth.
        for (k in 0..1) {
            val lag = k * 0.22f
            val tt = ((t - lag) / (1f - lag)).coerceIn(0f, 1f)
            if (tt <= 0f || tt >= 1f) continue
            val grow = 20.dp.toPx() * tt
            val cr = corner.toPx().coerceAtMost(size.minDimension / 2) + grow
            drawRoundRect(
                color = (if (k == 0) color else Color.White).copy(alpha = (1f - tt) * (if (k == 0) 0.9f else 0.5f)),
                topLeft = Offset(-grow, -grow),
                size = Size(size.width + grow * 2, size.height + grow * 2),
                cornerRadius = CornerRadius(cr, cr),
                style = Stroke(width = (3.5f * (1f - tt) + 0.8f) * density),
            )
        }
    }
}

/** A comet of light travelling around the island's rim (Samsung "edge lighting"). */
@Composable
private fun EdgeLight(color: Color, pillSize: DpSize, corner: Dp, fast: Boolean, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "edge")
    val angle by t.animateFloat(
        0f, 360f, infiniteRepeatable(tween(if (fast) 2400 else 4800, easing = LinearEasing)), label = "edgeAngle",
    )
    val breathe by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breathe")
    Canvas(modifier.size(pillSize)) {
        val s = 1.8.dp.toPx()
        val r = corner.toPx().coerceAtMost(size.minDimension / 2)
        val outer = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r))) }
        val inner = Path().apply {
            val ri = (r - s).coerceAtLeast(0f)
            addRoundRect(RoundRect(s, s, size.width - s, size.height - s, CornerRadius(ri, ri)))
        }
        val ring = Path().apply { op(outer, inner, PathOperation.Difference) }
        val c = center
        val brush = Brush.sweepGradient(
            0f to Color.Transparent,
            0.55f to Color.Transparent,
            0.78f to color.copy(alpha = 0.55f * breathe),
            0.93f to color.copy(alpha = breathe),
            0.985f to Color.White.copy(alpha = breathe),
            1f to Color.Transparent,
            center = c,
        )
        // Faint full rim so the shape reads as lit glass, plus the travelling highlight.
        drawPath(ring, color.copy(alpha = 0.18f))
        clipPath(ring) {
            rotate(angle, c) { drawCircle(brush, radius = size.maxDimension, center = c) }
        }
    }
}
