package com.universestudent.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.universestudent.i18n.t
import java.io.File

private fun newPhotoUri(ctx: Context): Uri {
    val dir = File(ctx.cacheDir, "photos").apply { mkdirs() }
    // Keep only the last few photos; they're only needed while the text is read.
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
    val f = File(dir, "photo_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
}

/** "Take a photo" and "Choose a photo" side by side. [onPhoto] gets the picture to read. */
@Composable
fun PhotoButtons(enabled: Boolean = true, fontSize: TextUnit = TextUnit.Unspecified, onPhoto: (Uri) -> Unit) {
    val ctx = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pending
        if (ok && u != null) onPhoto(u)
        pending = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onPhoto) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            enabled = enabled,
            onClick = {
                val u = newPhotoUri(ctx)
                pending = u
                runCatching { camera.launch(u) }.onFailure { pending = null }
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(t("Take a photo"), fontSize = fontSize, textAlign = TextAlign.Center)
        }
        OutlinedButton(
            enabled = enabled,
            onClick = { runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Image, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(t("Choose a photo"), fontSize = fontSize, textAlign = TextAlign.Center)
        }
    }
}
