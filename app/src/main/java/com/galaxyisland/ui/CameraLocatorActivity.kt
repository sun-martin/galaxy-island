package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.galaxyisland.IslandApp
import com.galaxyisland.overlay.CutoutSpec
import kotlin.math.roundToInt

/**
 * Full-screen camera finder. Draws a ring where the app thinks the front camera is; the user can
 * confirm it or drag it exactly onto the lens. The island hides while this is open.
 */
class CameraLocatorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { GalaxyTheme { LocatorScreen(onDone = { finish() }) } }
    }

    override fun onResume() {
        super.onResume()
        IslandApp.instance.suspendIsland.value = true
    }

    override fun onPause() {
        super.onPause()
        IslandApp.instance.suspendIsland.value = false
    }
}

/** Automatic camera position in screen px: display cutout, refined by this window's own insets. */
private fun autoDetect(view: android.view.View): Triple<Float, Float, Float>? {
    val loc = IntArray(2)
    view.getLocationOnScreen(loc)
    val rect = view.rootWindowInsets?.displayCutout?.boundingRectTop?.takeIf { !it.isEmpty }
    val spec = CutoutSpec.detect(view.context)
    if (rect != null) {
        val hole = CutoutSpec.holeFromBoundingRect(rect)
        val cx = hole.centerX() + loc[0].toFloat()
        val cy = hole.centerY() + loc[1].toFloat()
        // Prefer the precise hole shape when both sources agree on the position.
        return if (spec.hasCutout && kotlin.math.abs(spec.centerX - cx) <= 4 && kotlin.math.abs(spec.centerY - cy) <= 6) {
            Triple(spec.centerX.toFloat(), spec.centerY.toFloat(), spec.width.toFloat())
        } else Triple(cx, cy, hole.width().toFloat())
    }
    return if (spec.hasCutout) Triple(spec.centerX.toFloat(), spec.centerY.toFloat(), spec.width.toFloat()) else null
}

@Composable
private fun LocatorScreen(onDone: () -> Unit) {
    val app = IslandApp.instance
    val view = LocalView.current
    val density = view.resources.displayMetrics.density
    var origin by remember { mutableStateOf(Offset.Zero) }       // our content's top-left on screen
    var cx by remember { mutableFloatStateOf(-1f) }                // screen px
    var cy by remember { mutableFloatStateOf(-1f) }
    var d by remember { mutableFloatStateOf(40f) }
    var source by remember { mutableStateOf("") }

    fun loadAuto() {
        val a = autoDetect(view)
        if (a != null) {
            cx = a.first; cy = a.second; d = a.third.coerceAtLeast(8f); source = "Found automatically"
        } else {
            cx = view.width / 2f; cy = 20 * density; d = 12 * density
            source = "Android reports no camera cutout. Drag the ring onto your camera."
        }
    }

    LaunchedEffect(Unit) {
        // Wait one frame so window insets and our position on screen are known.
        kotlinx.coroutines.delay(150)
        val c = app.settings.current
        val spec = CutoutSpec.detect(view.context)
        if (c.hasManualCamera) {
            val f = spec.screenWidth.toFloat() / c.camRefW
            cx = c.camX * f; cy = c.camY * f; d = c.camD * f
            source = "Your saved position"
        } else loadAuto()
    }
    DisposableEffect(Unit) { onDispose { app.suspendIsland.value = false } }

    val accent = Color(0xFF3E91FF)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { lc ->
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                origin = lc.positionInWindow() + Offset(loc[0].toFloat(), loc[1].toFloat())
            }
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    // Half speed for precision.
                    cx += drag.x * 0.5f
                    cy += drag.y * 0.5f
                }
            },
    ) {
        if (cx >= 0) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(cx - origin.x, cy - origin.y)
                val r = d / 2f
                // Faint crosshair through the lens.
                drawLine(accent.copy(alpha = 0.35f), Offset(0f, c.y), Offset(size.width, c.y), 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
                drawLine(accent.copy(alpha = 0.35f), Offset(c.x, 0f), Offset(c.x, size.height * 0.4f), 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
                // Ring hugging the lens, plus the island outline that will be centred on it.
                drawCircle(accent, r + 4 * density, c, style = Stroke(2.5f * density))
                val pillH = (maxOf(d / density + 10f, 30f)) * density
                val pillW = pillH * 3.2f
                drawRoundRect(
                    Color.White.copy(alpha = 0.35f),
                    topLeft = Offset(c.x - pillW / 2, c.y - pillH / 2),
                    size = androidx.compose.ui.geometry.Size(pillW, pillH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillH / 2, pillH / 2),
                    style = Stroke(1.5f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
                )
            }
        }

        Column(
            Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(t("Locate front camera"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(t("The blue ring should sit exactly around your camera lens. If it doesn't, drag anywhere on the screen or use the arrows. The dashed outline shows where the island will be."),
                color = Color(0xFFB0B2BC), fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 21.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(t(source), color = accent, fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))

            // Fine nudge pad (1 px per tap)
            NudgeButton(Icons.Rounded.KeyboardArrowUp) { cy -= 1f }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NudgeButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft) { cx -= 1f }
                Text(t("1 px"), color = Color(0xFF8E8E93), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp))
                NudgeButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight) { cx += 1f }
            }
            NudgeButton(Icons.Rounded.KeyboardArrowDown) { cy += 1f }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NudgeButton(Icons.Rounded.Remove) { d = (d - 2f).coerceAtLeast(6f) }
                Text(t("Ring size"), color = Color(0xFF8E8E93), fontSize = 15.sp)
                NudgeButton(Icons.Rounded.Add) { d += 2f }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    val spec = CutoutSpec.detect(view.context)
                    app.settings.update {
                        it.copy(
                            camX = cx.roundToInt(), camY = cy.roundToInt(), camD = d.roundToInt(),
                            camRefW = spec.screenWidth, offsetXdp = 0, offsetYdp = 0,
                        )
                    }
                    onDone()
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(t("Save — centre the island here"), fontSize = 16.sp) }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        app.settings.update { it.copy(camX = -1, camY = -1, camD = -1, camRefW = -1) }
                        loadAuto()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(t("Automatic")) }
                OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text(t("Cancel")) }
            }
        }
    }
}

@Composable
private fun NudgeButton(icon: ImageVector, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(24.dp))) {
        Icon(icon, null)
    }
}
