@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.universestudent.ui

import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.i18n.t
import com.universestudent.student.SchoolTask
import com.universestudent.student.StudentScheduler
import com.universestudent.student.StudentStore
import com.universestudent.student.TaskType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val TEST_RED = Color(0xFFE4573D)

/**
 * A month view of homework and tests. Each day shows small dots in the subject colours (a red
 * ring for tests); tapping a day lists its lessons and what's due, and lets you add something
 * for that day.
 */
@Composable
fun StudentCalendarScreen(back: (() -> Unit)?, openTasks: () -> Unit) {
    val ctx = LocalContext.current
    val data by StudentStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    val today = LocalDate.now()
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var selected by remember { mutableStateOf(today) }
    val byDay = remember(data) { data.tasks.groupBy { it.due } }

    OneUiScreen(title = "Calendar", onBack = back) {
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).padding(14.dp)) {
                // Month header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, t("Previous month")) }
                    Text(
                        month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) } + " " + month.year,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, t("Next month")) }
                }
                Spacer(Modifier.height(6.dp))
                // Weekday names, Monday first
                Row {
                    DayOfWeek.entries.forEach { d ->
                        Text(d.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()), fontSize = 13.sp, color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(4.dp))
                val first = month.atDay(1)
                val offset = first.dayOfWeek.value - 1
                val cells = offset + month.lengthOfMonth()
                for (week in 0 until (cells + 6) / 7) {
                    Row {
                        for (col in 0 until 7) {
                            val n = week * 7 + col - offset + 1
                            if (n < 1 || n > month.lengthOfMonth()) { Spacer(Modifier.weight(1f).height(54.dp)); continue }
                            val date = month.atDay(n)
                            DayCell(date, today, selected, byDay[date].orEmpty(), Modifier.weight(1f)) { selected = date }
                        }
                    }
                }
            }
        }

        // The chosen day
        val tasks = byDay[selected].orEmpty().sortedBy { it.type != TaskType.TEST }
        val lessons = if (selected.dayOfWeek.value <= 5 || data.lessons.any { it.day == selected.dayOfWeek })
            StudentStore.lessonsOn(selected.dayOfWeek) else emptyList()
        group(dayName(selected.dayOfWeek) + ", " + selected.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG))) {
            if (tasks.isEmpty()) InfoText("Nothing due on this day.")
            tasks.forEach { task ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SubjectBadge(task.subject, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(task.subject, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface.copy(alpha = if (task.done) 0.5f else 1f))
                            if (task.type == TaskType.TEST) {
                                Spacer(Modifier.width(8.dp))
                                Text(t("Test"), fontSize = 12.sp, color = TEST_RED, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.border(1.dp, TEST_RED, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        }
                        if (task.title.isNotBlank()) Text(task.title, fontSize = 15.sp, color = cs.onSurfaceVariant)
                        if (task.done) Text(t("Done"), fontSize = 13.sp, color = STUDENT)
                    }
                    if (task.type == TaskType.TEST) {
                        IconButton(onClick = { addToPhoneCalendar(ctx, task) }) {
                            Icon(Icons.Rounded.EventAvailable, t("Add to phone calendar"), tint = STUDENT)
                        }
                    }
                }
            }
            if (lessons.isNotEmpty()) {
                RowDivider()
                Text(t("Lessons"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    lessons.take(8).forEach { l -> SubjectBadge(l.subject, 34.dp) }
                }
            }
        }
        item { QuickAdd(selected) }
        group {
            NavRow("All homework and tests", t("{0} to do", StudentStore.openTasks().size), Icons.Rounded.EventAvailable, STUDENT) { openTasks() }
        }
        footnote("Tests have a red ring. You get a reminder three days before a test, the evening before, and on the morning of the day.")
    }
}

@Composable
private fun DayCell(date: LocalDate, today: LocalDate, selected: LocalDate, tasks: List<SchoolTask>, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isSel = date == selected
    val isToday = date == today
    val weekend = date.dayOfWeek.value >= 6
    val hasTest = tasks.any { it.type == TaskType.TEST && !it.done }
    Column(
        modifier.height(54.dp).padding(2.dp).clip(RoundedCornerShape(14.dp))
            .background(if (isSel) STUDENT else Color.Transparent)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .then(if (hasTest) Modifier.border(2.dp, if (isSel) Color.White else TEST_RED, CircleShape) else Modifier)
                .then(if (isToday && !isSel) Modifier.background(STUDENT.copy(alpha = 0.15f)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text("${date.dayOfMonth}", style = Tabular, fontSize = 15.sp,
                fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                color = when { isSel -> Color.White; weekend -> cs.onSurfaceVariant; else -> cs.onSurface })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.height(8.dp).padding(top = 2.dp)) {
            tasks.filter { !it.done }.take(3).forEach { task ->
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) Color.White else subjectLook(task.subject).color))
            }
        }
    }
}

/** Add homework or a test for the chosen day without leaving the calendar. */
@Composable
private fun QuickAdd(day: LocalDate) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var type by remember { mutableStateOf(TaskType.HOMEWORK) }
    var subject by remember { mutableStateOf("") }
    var what by remember { mutableStateOf("") }
    var added by remember(day) { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("Add for this day"), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(type == TaskType.HOMEWORK, { type = TaskType.HOMEWORK }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(t("Homework")) }
            SegmentedButton(type == TaskType.TEST, { type = TaskType.TEST }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(t("Test")) }
        }
        SubjectField(subject) { subject = it }
        OutlinedTextField(what, { what = it }, Modifier.fillMaxWidth(),
            label = { Text(if (type == TaskType.TEST) t("What's in the test (optional)") else t("What to do")) })
        Button(enabled = subject.isNotBlank(), modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = STUDENT), onClick = {
            StudentStore.update { it.copy(tasks = it.tasks + SchoolTask(System.currentTimeMillis(), subject.trim(), what.trim(), type, day)) }
            StudentScheduler.rescheduleAll(ctx)
            subject = ""; what = ""; added = true
        }) { Text(if (type == TaskType.TEST) t("Add test") else t("Add homework")) }
        if (added) Text(t("Added. I'll remind you the evening before."), fontSize = 14.sp, color = STUDENT)
    }
}

/** Opens the phone's calendar app with the test filled in, as an all-day event. Nothing is saved without the user. */
private fun addToPhoneCalendar(ctx: android.content.Context, task: SchoolTask) {
    val start = task.due.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, t("Test") + ": " + task.subject)
        .putExtra(CalendarContract.Events.DESCRIPTION, task.title)
        .putExtra(CalendarContract.Events.ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 86_400_000L)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }
}
