package com.universestudent.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.i18n.t
import com.universestudent.util.Notify

/** Changes every time the activity resumes, so permission states are re-read. */
val LocalResumeTick = compositionLocalOf { 0 }

@Composable
internal fun NoticeCard(text: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Color(0xFFFF9F0A).copy(alpha = 0.16f)).padding(18.dp),
    ) {
        Text(t(text), fontSize = 16.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(10.dp))
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(t(button), fontSize = 16.sp) }
    }
}

/** Notification and exact-alarm permissions that reminders need. */
@Composable
internal fun ReminderPermissionCards() {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var asked by remember { mutableIntStateOf(0) }
    val canNotify = remember(tick, asked) { Notify.canPost(ctx) }
    val exact = remember(tick) {
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    if (!canNotify) {
        NoticeCard("Allow notifications so reminders can appear.", "Allow notifications") {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    if (!exact) {
        NoticeCard("Allow alarms so reminders come exactly on time.", "Allow alarms") {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + ctx.packageName)))
            }
        }
    }
}
