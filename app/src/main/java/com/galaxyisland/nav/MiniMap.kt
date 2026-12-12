package com.galaxyisland.nav

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.IMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File

fun hasLocation(ctx: Context) =
    ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Night map: invert, then calm the colours down so roads read as light lines on charcoal. */
private fun nightFilter(): ColorMatrixColorFilter {
    val invert = ColorMatrix(floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    ))
    val calm = ColorMatrix().apply { setSaturation(0.25f) }
    val dim = ColorMatrix().apply { setScale(0.82f, 0.86f, 0.95f, 1f) }
    invert.postConcat(calm)
    invert.postConcat(dim)
    return ColorMatrixColorFilter(invert)
}

/** Blue navigation arrow (direction) and dot (standing still), drawn in code. */
private fun arrowBitmap(sizePx: Int, arrow: Boolean): Bitmap {
    val b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = sizePx / 2f
    p.color = 0x553E91FF
    c.drawCircle(r, r, r, p)
    p.color = 0xFFFFFFFF.toInt()
    c.drawCircle(r, r, r * 0.55f, p)
    p.color = 0xFF3E91FF.toInt()
    if (arrow) {
        val path = Path().apply {
            moveTo(r, r * 0.45f)
            lineTo(r * 1.38f, r * 1.42f)
            lineTo(r, r * 1.2f)
            lineTo(r * 0.62f, r * 1.42f)
            close()
        }
        c.drawPath(path, p)
    } else {
        c.drawCircle(r, r, r * 0.38f, p)
    }
    return b
}

/** Follows you, turns the map in your direction of travel and zooms out as you go faster. */
private class FollowOverlay(provider: IMyLocationProvider, private val map: MapView) : MyLocationNewOverlay(provider, map) {
    override fun onLocationChanged(location: Location?, source: IMyLocationProvider?) {
        super.onLocationChanged(location, source)
        val l = location ?: return
        map.post {
            if (l.hasBearing() && l.speed > 1.5f) map.mapOrientation = -l.bearing
            val zoom = when {
                l.speed > 22f -> 15.0   // motorway
                l.speed > 9f -> 16.0    // city driving
                else -> 17.5            // walking
            }
            if (kotlin.math.abs(map.zoomLevelDouble - zoom) > 0.4) map.controller.zoomTo(zoom, 600L)
        }
    }
}

/**
 * Your live position on OpenStreetMap, following you, night-styled for the island. Only runs while
 * the navigation island is expanded. It shows where you are — not the route inside Google Maps,
 * which Android doesn't let other apps see. [overlay] draws the next turn / ETA on top.
 */
@Composable
fun MiniMap(dark: Boolean, onTap: () -> Unit, modifier: Modifier, overlay: @Composable BoxScope.() -> Unit = {}) {
    val ctx = LocalContext.current
    if (!hasLocation(ctx)) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Allow location in Universe Island to see the map", color = Color.Gray, fontSize = 12.sp)
        }
        return
    }
    val map = remember {
        Configuration.getInstance().apply {
            userAgentValue = ctx.packageName
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
        }
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(false)
            isClickable = false
            isTilesScaledToDpi = true
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(17.5)
            if (dark) overlayManager.tilesOverlay.setColorFilter(nightFilter())
            val px = (34 * ctx.resources.displayMetrics.density).toInt()
            val me = FollowOverlay(GpsMyLocationProvider(ctx).apply { locationUpdateMinTime = 1000 }, this).apply {
                setDirectionIcon(arrowBitmap(px, arrow = true))
                setPersonIcon(arrowBitmap(px, arrow = false))
                setPersonAnchor(0.5f, 0.5f)
                setDirectionAnchor(0.5f, 0.5f)
                enableMyLocation()
                enableFollowLocation()
            }
            overlays.add(me)
        }
    }
    DisposableEffect(Unit) {
        map.onResume()
        onDispose {
            map.overlays.filterIsInstance<MyLocationNewOverlay>().forEach { it.disableMyLocation() }
            map.onPause()
            map.onDetach()
        }
    }
    Box(modifier.clickable(onClick = onTap)) {
        AndroidView({ map }, Modifier.fillMaxSize())
        overlay()
        Text(
            "© OpenStreetMap", color = Color.White.copy(alpha = 0.6f), fontSize = 8.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
        )
    }
}
