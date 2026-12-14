package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.core.NotificationLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogScreen(onBack: () -> Unit) {
    val entries by NotificationLog.entries.collectAsState()
    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    OneUiScreen("Notification log", "What the island received and why", onBack) {
        item {
            Row(Modifier.padding(horizontal = 20.dp)) {
                TextButton(onClick = { NotificationLog.clear() }) { Text(t("Clear log")) }
            }
        }
        if (entries.isEmpty()) {
            footnote("Nothing yet. Leave this screen open or come back after a call or message arrives. The log is kept in memory only and is cleared when the app restarts.")
        }
        group {
            entries.forEachIndexed { i, e ->
                if (i > 0) RowDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row {
                        Text(fmt.format(Date(e.time)), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text(e.app, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    }
                    if (e.title.isNotEmpty()) Text(e.title, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        e.result, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                        color = if (e.shown) Color(0xFF30D158) else Color(0xFFFF9F0A),
                    )
                    Text(e.details, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        footnote("If a call didn't appear, take a screenshot of its line here and send it — the details show exactly how that app labels its call.")
    }
}
