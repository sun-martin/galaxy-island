package com.galaxyisland.nav

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Box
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
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File

fun hasLocation(ctx: Context) =
    ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * Your live position on OpenStreetMap, following you, dark-styled for the island. Only runs while
 * the navigation island is expanded. It shows where you are — not the route inside Google Maps,
 * which Android doesn't let other apps see.
 */
@Composable
fun MiniMap(dark: Boolean, modifier: Modifier) {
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
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(17.0)
            if (dark) overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            val me = MyLocationNewOverlay(GpsMyLocationProvider(ctx), this).apply {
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
    Box(modifier) {
        AndroidView({ map }, Modifier.fillMaxSize())
        Text(
            "© OpenStreetMap", color = Color.White.copy(alpha = 0.7f), fontSize = 8.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
        )
    }
}

