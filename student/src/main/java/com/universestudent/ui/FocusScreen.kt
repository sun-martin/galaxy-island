package com.universestudent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.focus.FocusTimer
import com.universestudent.i18n.t
import com.universestudent.student.StudentStore
import kotlinx.coroutines.delay
import java.time.format.TextStyle
import java.util.Locale

/** The focus timer: a ring that empties as time runs out, plus the week's focus minutes. */
@Composable
fun FocusScreen() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val session by FocusTimer.session.collectAsState()
    val data by StudentStore.data.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session) {
        while (session != null) { now = System.currentTimeMillis(); delay(500) }
    }
    var minutes by remember { mutableIntStateOf(data.focusMinutes) }
    var subject by remember { mutableStateOf("") }
    val streak = remember(data) { StudentStore.liveStreak() }

    OneUiScreen(title = "Focus", subtitle = "Study without the phone. The timer keeps running when you leave the app.") {
        item { ReminderPermissionCards() }
        item {
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val s = session
                val total = (s?.minutes ?: minutes) * 60_000L
                val left = if (s != null) (s.endsAt - now).coerceAtLeast(0) else total
                val fraction = if (total > 0) left.toFloat() / total else 0f
                Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                    val track = STUDENT.copy(alpha = 0.15f)
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 16.dp.toPx()
                        drawArc(track, 0f, 360f, false, style = Stroke(w))
                        drawArc(STUDENT, -90f, 360f * fraction, false, style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val secs = (left + 999) / 1000
                        Text("%d:%02d".format(secs / 60, secs % 60), style = Tabular, fontSize = 52.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
                        if (s != null && s.subject.isNotBlank()) Text(s.subject, fontSize = 16.sp, color = cs.onSurfaceVariant, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(18.dp))
                if (s == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 25, 45, 60).forEach { m ->
                            FilterChip(selected = minutes == m, onClick = { minutes = m },
                                label = { Text(t("{0} min", m), style = Tabular) }, modifier = Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SubjectField(subject) { subject = it }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            StudentStore.update { it.copy(focusMinutes = minutes) }
                            FocusTimer.start(ctx, minutes, subject)
                        },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = STUDENT),
                    ) { Text(t("Start"), fontSize = 18.sp) }
                } else {
                    OutlinedButton(onClick = { FocusTimer.stop(ctx) }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                        Text(t("Stop early"), fontSize = 17.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(t("Minutes you studied still count if you stop after 5 minutes."), fontSize = 14.sp, color = cs.onSurfaceVariant)
                }
            }
        }

        group("This week") {
            val week = remember(data) { StudentStore.focusWeek() }
            val max = (week.maxOfOrNull { it.second } ?: 0).coerceAtLeast(30)
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("{0} min today", StudentStore.focusToday()), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f))
                    if (streak > 0) {
                        Icon(Icons.Rounded.LocalFireDepartment, null, tint = Color(0xFFE4573D), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(t("{0}-day streak", streak), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE4573D))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    week.forEach { (day, m) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (m > 0) Text("$m", style = Tabular, fontSize = 11.sp, color = cs.onSurfaceVariant)
                            Box(Modifier.fillMaxWidth().height((90f * m / max).coerceAtLeast(4f).dp).clip(RoundedCornerShape(6.dp))
                                .background(if (m > 0) STUDENT else STUDENT.copy(alpha = 0.15f)))
                            Spacer(Modifier.height(4.dp))
                            Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()), fontSize = 12.sp, color = cs.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(t("{0} min this week", week.sumOf { it.second }), fontSize = 14.sp, color = cs.onSurfaceVariant)
            }
        }
        footnote("When the time is up you get a notification. Finished sessions count towards your learning streak.")
    }
}
