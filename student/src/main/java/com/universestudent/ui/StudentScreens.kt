@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.universestudent.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.focus.FocusTimer
import com.universestudent.ai.OnDeviceAi
import com.universestudent.i18n.I18n
import com.universestudent.i18n.t
import com.universestudent.student.Grade
import com.universestudent.student.Lesson
import com.universestudent.student.SchoolTask
import com.universestudent.student.StudentScheduler
import com.universestudent.student.StudentStore
import com.universestudent.student.StudyHelper
import com.universestudent.student.TaskType
import com.universestudent.photo.PhotoText
import com.universestudent.photo.TimetableImport
import com.universestudent.photo.HomeworkImport
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private val HM = DateTimeFormatter.ofPattern("H:mm")
internal val STUDENT = Color(0xFF34C3A0)

internal fun dayName(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() }
private fun dayShort(d: DayOfWeek) = d.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() }

internal fun dueText(d: LocalDate): String {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), d)
    return when {
        days < 0 -> t("Overdue")
        days == 0L -> t("Today")
        days == 1L -> t("Tomorrow")
        days < 7 -> dayName(d.dayOfWeek)
        else -> d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surface).padding(20.dp),
        content = content,
    )
}

/** Subject field with one-tap chips of subjects already used. */
@Composable
internal fun SubjectField(value: String, onChange: (String) -> Unit) {
    val subjects = remember(StudentStore.data.collectAsState().value) { StudentStore.subjects() }
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(t("Subject")) }, singleLine = true)
    if (subjects.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            subjects.forEach { s -> FilterChip(selected = s == value, onClick = { onChange(s) }, label = { Text(s) }) }
        }
    }
}

// ============================================================================
// Home
// ============================================================================

@Composable
fun StudentHomeScreen(go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val data by StudentStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    val now = LocalDateTime.now()
    val current = remember(data) { StudentStore.currentLesson(now) }
    val next = remember(data) { StudentStore.nextLesson(now) }
    val open = remember(data) { StudentStore.openTasks() }
    val avg = remember(data) { StudentStore.averages() }
    val today = remember(data) { StudentStore.lessonsOn(now.dayOfWeek) }
    val streak = remember(data) { StudentStore.liveStreak() }
    var cheer by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { StudentScheduler.rescheduleAll(ctx) }
    LaunchedEffect(cheer) { if (cheer != null) { kotlinx.coroutines.delay(3000); cheer = null } }

    OneUiScreen(title = "Today", subtitle = dayName(now.dayOfWeek) + ", " + now.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))) {
        item { ReminderPermissionCards() }
        item { NextLessonBlock(data.lessons.isEmpty(), current, next, now) { go(Screen.TIMETABLE) } }

        // Today, as a timetable column
        if (data.lessons.isNotEmpty()) group("Today") {
            if (today.isEmpty()) InfoText("No school today.")
            today.forEachIndexed { i, l ->
                if (i > 0) RowDivider()
                val isNow = current?.id == l.id
                val past = !isNow && l.end.isBefore(now.toLocalTime())
                Row(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = if (past) 0.45f else 1f }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(52.dp)) {
                        Text(l.start.format(HM), style = Tabular, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                        Text(l.end.format(HM), style = Tabular, fontSize = 13.sp, color = cs.onSurfaceVariant)
                    }
                    SubjectBadge(l.subject, 42.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.subject, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface, maxLines = 1)
                        if (l.room.isNotBlank()) Text(t("Room {0}", l.room), fontSize = 14.sp, color = cs.onSurfaceVariant)
                    }
                    if (isNow) Text(t("Now"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(STUDENT).padding(horizontal = 10.dp, vertical = 3.dp))
                }
            }
        }

        // Homework and tests
        group("To do") {
            if (streak > 0) {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalFireDepartment, null, tint = Color(0xFFE4573D), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("{0}-day learning streak", streak), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE4573D))
                }
            }
            androidx.compose.animation.AnimatedVisibility(cheer != null) {
                Text(cheer.orEmpty(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = STUDENT, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                if (open.isEmpty()) Text(t("Nothing due. Nice!"), fontSize = 16.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(4.dp, 10.dp))
                open.take(5).forEach { task -> TaskRow(task) { cheer = randomCheer() } }
            }
            RowDivider()
            NavRow("Add homework or a test", if (open.size > 5) t("See all {0}", open.size) else "Type it in or add a screenshot", Icons.Rounded.Add, STUDENT) { go(Screen.SCHOOL_TASKS) }
        }

        group {
            NavRow("Timetable", if (data.lessons.isEmpty()) "Not added yet" else t("{0} lessons a week", data.lessons.size),
                Icons.Rounded.ViewWeek, STUDENT) { go(Screen.TIMETABLE) }
            RowDivider()
            NavRow("My marks", if (avg.isEmpty()) "No marks yet" else t("Average {0}", "%.2f".format(avg.values.average())),
                Icons.Rounded.Grade, Color(0xFFC98A0B)) { go(Screen.GRADES) }
        }

        group("Focus time") {
            val focus by FocusTimer.session.collectAsState()
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                if (focus != null) {
                    Text(t("A focus session is running."), fontSize = 15.sp, lineHeight = 21.sp, color = STUDENT, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { go(Screen.FOCUS) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(t("Open the timer")) }
                } else {
                    Text(t("A countdown while you study. Put the phone down until it ends."), fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(10, 25, 45).forEach { m ->
                            OutlinedButton(onClick = {
                                FocusTimer.start(ctx, m)
                                go(Screen.FOCUS)
                            }, modifier = Modifier.weight(1f).height(48.dp)) { Text(t("{0} min", m), style = Tabular, fontSize = 16.sp) }
                        }
                    }
                }
                val week = remember(data) { StudentStore.focusWeek().sumOf { it.second } }
                val doneWeek = remember(data) { StudentStore.doneThisWeek() }
                if (week > 0 || doneWeek > 0) {
                    Spacer(Modifier.height(12.dp))
                    Text(t("This week: {0} min of focus, {1} things done", week, doneWeek), fontSize = 14.sp, color = cs.onSurfaceVariant)
                }
            }
        }

        group {
            NavRow("Settings", "Reminders, language, backup", Icons.Rounded.Settings, Color(0xFF8E8E93)) { go(Screen.SETTINGS) }
        }
    }
}

/**
 * The one big element: the lesson running now or the next one, as a solid block in the
 * subject's colour with its code set large, like a cell lifted out of the timetable.
 */
@Composable
private fun NextLessonBlock(noTimetable: Boolean, current: Lesson?, next: Pair<Lesson, LocalDateTime>?, now: LocalDateTime, open: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mod = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
    if (noTimetable) {
        Column(mod.background(cs.surface).border(1.5.dp, STUDENT.copy(alpha = 0.5f), RoundedCornerShape(28.dp)).padding(22.dp)) {
            Text(t("Add your timetable"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(t("Take a photo of it and it fills itself in. Then your next lesson shows here and on the island."),
                fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Button(onClick = open, colors = ButtonDefaults.buttonColors(containerColor = STUDENT)) {
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Add timetable"))
            }
        }
        return
    }
    val lesson = current ?: next?.first ?: return
    val look = subjectLook(lesson.subject)
    val label: String
    val big: String
    val small: String
    if (current != null) {
        label = t("Now")
        big = current.end.format(HM)
        small = t("ends at")
    } else {
        val at = next!!.second
        label = t("Next")
        val mins = ChronoUnit.MINUTES.between(now, at)
        if (at.toLocalDate() == now.toLocalDate() && mins in 0..99) { big = "${mins.coerceAtLeast(1)}"; small = t("minutes") }
        else {
            big = at.format(HM)
            small = when (at.toLocalDate()) {
                now.toLocalDate() -> t("today")
                now.toLocalDate().plusDays(1) -> t("tomorrow")
                else -> dayName(at.dayOfWeek)
            }
        }
    }
    Column(mod.background(look.color).clickable(onClick = open).padding(22.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.8f))
                Text(look.code, fontSize = 56.sp, lineHeight = 58.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(big, style = Tabular, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(small, fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(lesson.subject + if (lesson.room.isNotBlank()) "  ·  " + t("Room {0}", lesson.room) else "",
            fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
    }
}

/** A homework or test row with a round tick in the subject's colour. [onDone] fires when it gets ticked off. */
@Composable
private fun TaskRow(task: SchoolTask, onDone: () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    val overdue = task.due.isBefore(LocalDate.now()) && !task.done
    val color = subjectLook(task.subject).color
    val fill by androidx.compose.animation.core.animateFloatAsState(if (task.done) 1f else 0f, label = "tick")
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .background(color.copy(alpha = fill))
                .border(2.dp, color, CircleShape)
                .clickable {
                    val on = !task.done
                    StudentStore.update { d -> d.copy(tasks = d.tasks.map { if (it.id == task.id) it.copy(done = on) else it }) }
                    if (on) { StudentStore.markProgress(); onDone() }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (task.done) Icon(Icons.Rounded.Check, t("Done"), tint = Color.White, modifier = Modifier.size(20.dp).graphicsLayer { scaleX = fill; scaleY = fill })
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(task.subject, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface.copy(alpha = if (task.done) 0.5f else 1f))
                if (task.type == TaskType.TEST) {
                    Spacer(Modifier.width(8.dp))
                    Text(t("Test"), fontSize = 12.sp, color = Color(0xFFE4573D), fontWeight = FontWeight.Bold,
                        modifier = Modifier.border(1.dp, Color(0xFFE4573D), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
            if (task.title.isNotBlank()) Text(task.title, fontSize = 15.sp, color = cs.onSurfaceVariant)
        }
        Text(dueText(task.due), fontSize = 14.sp, fontWeight = if (overdue) FontWeight.Bold else FontWeight.Normal,
            color = if (overdue) Color(0xFFE4573D) else cs.onSurfaceVariant)
    }
}

// ============================================================================
// Timetable
// ============================================================================

@Composable
fun TimetableScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val data by StudentStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    var day by remember { mutableStateOf(LocalDate.now().dayOfWeek.let { if (it.value > 5) DayOfWeek.MONDAY else it }) }
    var subject by remember { mutableStateOf("") }
    var room by remember { mutableStateOf("") }
    val lessons = data.lessons.filter { it.day == day }.sortedBy { it.start }
    var start by remember(day, lessons.size) { mutableStateOf(lessons.lastOrNull()?.end?.plusMinutes(10) ?: LocalTime.of(8, 0)) }
    var end by remember(start) { mutableStateOf(start.plusMinutes(45)) }

    fun pick(initial: LocalTime, onPicked: (LocalTime) -> Unit) =
        TimePickerDialog(ctx, { _, h, m -> onPicked(LocalTime.of(h, m)) }, initial.hour, initial.minute, true).show()

    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Lesson>?>(null) }
    val keep = remember { mutableStateListOf<Long>() }
    var replace by remember { mutableStateOf(false) }
    var readerError by remember { mutableStateOf<String?>(null) }

    OneUiScreen(title = "Timetable", onBack = back) {
        group("From a photo") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Take a photo of your school timetable and I'll fill it in. Hold the phone straight above it so the day names are visible."),
                    fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
                if (I18n.code in PhotoText.unsupportedScript) {
                    Text(t("Photo reading works with Latin letters only, so Cyrillic or Greek text can't be read yet."), fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
                }
                PhotoButtons(enabled = !reading) { uri ->
                    reading = true; found = null
                    scope.launch {
                        val r = runCatching { TimetableImport.parse(PhotoText.words(ctx, uri)) }
                        readerError = r.exceptionOrNull()?.let { t("The photo reader is still being set up by Google Play services. Try again in a minute.") }
                        val lessons = r.getOrDefault(emptyList())
                        found = if (readerError != null) null else lessons; keep.clear(); keep.addAll(lessons.map { it.id }); replace = false
                        reading = false
                    }
                }
                if (reading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(t("Reading the photo…"), fontSize = 15.sp, color = cs.onSurfaceVariant)
                }
                readerError?.let { Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = cs.error) }
            }
        }
        found?.let { list ->
            if (list.isEmpty()) {
                item { NoticeCard(t("I couldn't find a timetable in this photo. Try a sharper photo taken straight from above with the day names visible, or add lessons by hand below."), t("OK")) { found = null } }
            } else {
                group(t("Found {0} lessons. Check them before adding.", list.size)) {
                    list.groupBy { it.day }.toSortedMap().forEach { (d, ls) ->
                        Text(dayName(d), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = STUDENT, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
                        ls.sortedBy { it.start }.forEach { l ->
                            Row(Modifier.fillMaxWidth().clickable { if (l.id in keep) keep.remove(l.id) else keep.add(l.id) }.padding(horizontal = 12.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(l.id in keep, { c -> if (c) keep.add(l.id) else keep.remove(l.id) })
                                Text("${l.start.format(HM)}–${l.end.format(HM)}", fontSize = 15.sp, color = cs.onSurfaceVariant, modifier = Modifier.width(108.dp))
                                Text(l.subject + if (l.room.isNotBlank()) " · " + l.room else "", fontSize = 17.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (data.lessons.isNotEmpty()) SwitchRow("Replace my current timetable", null, replace) { replace = it }
                    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { found = null }, modifier = Modifier.weight(1f)) { Text(t("Cancel")) }
                        Button(enabled = keep.isNotEmpty(), modifier = Modifier.weight(1f), onClick = {
                            val chosen = list.filter { it.id in keep }
                            StudentStore.update { it.copy(lessons = (if (replace) emptyList() else it.lessons) + chosen) }
                            StudentScheduler.rescheduleAll(ctx)
                            chosen.firstOrNull()?.let { day = it.day }
                            found = null
                        }) { Text(t("Add {0} lessons", keep.size)) }
                    }
                    InfoText("You can delete or fix any lesson afterwards in the list for each day.")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    FilterChip(selected = d == day, onClick = { day = d }, label = { Text(dayShort(d)) })
                }
            }
        }
        group(dayName(day)) {
            if (lessons.isEmpty()) InfoText("No lessons on this day yet.")
            lessons.forEachIndexed { i, l ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SubjectBadge(l.subject, 46.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.subject, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
                        Text("${l.start.format(HM)}–${l.end.format(HM)}" + if (l.room.isNotBlank()) "  ·  " + t("Room {0}", l.room) else "",
                            fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        StudentStore.update { d -> d.copy(lessons = d.lessons.filter { it.id != l.id }) }
                        StudentScheduler.rescheduleAll(ctx)
                    }) { Icon(Icons.Rounded.Close, t("Delete"), tint = cs.onSurfaceVariant) }
                }
            }
        }
        group("Add a lesson") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SubjectField(subject) { subject = it }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { pick(start) { start = it } }, modifier = Modifier.weight(1f)) { Text(t("From {0}", start.format(HM))) }
                    OutlinedButton(onClick = { pick(end) { end = it } }, modifier = Modifier.weight(1f)) { Text(t("To {0}", end.format(HM))) }
                }
                OutlinedTextField(room, { room = it }, Modifier.fillMaxWidth(), label = { Text(t("Room (optional)")) }, singleLine = true)
                Button(
                    enabled = subject.isNotBlank() && end.isAfter(start),
                    onClick = {
                        StudentStore.update { it.copy(lessons = it.lessons + Lesson(System.currentTimeMillis(), day, start, end, subject.trim(), room.trim())) }
                        StudentScheduler.rescheduleAll(ctx)
                        subject = ""; room = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(t("Add to {0}", dayName(day))) }
            }
        }
        group("Reminders") {
            SliderRow(
                "Show next lesson before it starts",
                if (data.lessonHeadsUpMin == 0) "Off" else t("{0} min", data.lessonHeadsUpMin),
                data.lessonHeadsUpMin.toFloat(), 0f..15f, 14,
            ) { v -> StudentStore.update { it.copy(lessonHeadsUpMin = v.toInt()) }; StudentScheduler.rescheduleAll(ctx) }
            RowDivider()
            SliderRow("Evening reminder", "${data.eveningHour}:00", data.eveningHour.toFloat(), 15f..21f, 5) { v ->
                StudentStore.update { it.copy(eveningHour = v.toInt()) }; StudentScheduler.rescheduleAll(ctx)
            }
        }
    }
}

// ============================================================================
// Homework and tests
// ============================================================================

@Composable
fun SchoolTasksScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val data by StudentStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    var type by remember { mutableStateOf(TaskType.HOMEWORK) }
    var subject by remember { mutableStateOf("") }
    var what by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
    var showDone by remember { mutableStateOf(false) }
    var cheer by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(cheer) { if (cheer != null) { kotlinx.coroutines.delay(3000); cheer = null } }

    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var readError by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf(false) }
    val drafts = remember { mutableStateListOf<HomeworkImport.Draft>() }
    val keep = remember { mutableStateListOf<Long>() }

    OneUiScreen(title = "Homework and tests", onBack = back) {
        item { ReminderPermissionCards() }
        group("From a screenshot") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Add a screenshot of your homework or tests (from EduPage, a class chat or the board) and I'll remind you before each one."),
                    fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
                PhotoButtons(enabled = !reading) { uri ->
                    reading = true; readError = null; found = false
                    scope.launch {
                        val r = runCatching { HomeworkImport.parse(PhotoText.lines(ctx, uri), data.lessons.map { it.subject }.distinct()) }
                        readError = r.exceptionOrNull()?.let { t("The photo reader is still being set up by Google Play services. Try again in a minute.") }
                        drafts.clear(); drafts.addAll(r.getOrDefault(emptyList()))
                        keep.clear(); keep.addAll(drafts.map { it.id })
                        found = readError == null
                        reading = false
                    }
                }
                if (reading) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = STUDENT); Text(t("Reading the photo…"), fontSize = 15.sp, color = cs.onSurfaceVariant) }
                readError?.let { Text(it, fontSize = 15.sp, color = cs.error) }
            }
        }
        if (found && drafts.isEmpty()) item {
            NoticeCard(t("I couldn't find homework or tests in this picture. Make sure the subject and the date are in the screenshot, or add them by hand below."), t("OK")) { found = false }
        }
        if (found && drafts.isNotEmpty()) group(t("Found {0}. Check them before adding.", drafts.size)) {
            drafts.forEachIndexed { i, d ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(d.id in keep, { c -> if (c) keep.add(d.id) else keep.remove(d.id) })
                    SubjectBadge(d.subject, 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.subject, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                        if (d.title.isNotBlank()) Text(d.title, fontSize = 14.sp, color = cs.onSurfaceVariant, maxLines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            val isTest = d.type == TaskType.TEST
                            Text(if (isTest) t("Test") else t("Homework"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                color = if (isTest) Color(0xFFE4573D) else STUDENT,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, if (isTest) Color(0xFFE4573D) else STUDENT, RoundedCornerShape(8.dp))
                                    .clickable { drafts[i] = d.copy(type = if (isTest) TaskType.HOMEWORK else TaskType.TEST) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp))
                            Text(if (d.dateGuessed) t("Pick a date") else dueText(d.due), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                color = if (d.dateGuessed) cs.error else cs.onSurface,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, if (d.dateGuessed) cs.error else cs.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        DatePickerDialog(ctx, { _, y, m, dd -> drafts[i] = d.copy(due = LocalDate.of(y, m + 1, dd), dateGuessed = false) },
                                            d.due.year, d.due.monthValue - 1, d.due.dayOfMonth).show()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                }
            }
            InfoText("Tap the type or the date to change it.")
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { found = false; drafts.clear() }, modifier = Modifier.weight(1f)) { Text(t("Cancel")) }
                Button(enabled = keep.isNotEmpty(), modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = STUDENT), onClick = {
                    val chosen = drafts.filter { it.id in keep }.map { it.toTask() }
                    StudentStore.update { it.copy(tasks = it.tasks + chosen) }
                    StudentScheduler.rescheduleAll(ctx)
                    found = false; drafts.clear()
                    cheer = t("Added. I'll remind you the evening before.")
                }) { Text(t("Add {0}", keep.size)) }
            }
        }
        group("Add") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(type == TaskType.HOMEWORK, { type = TaskType.HOMEWORK }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(t("Homework")) }
                    SegmentedButton(type == TaskType.TEST, { type = TaskType.TEST }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(t("Test")) }
                }
                SubjectField(subject) { subject = it }
                OutlinedTextField(what, { what = it }, Modifier.fillMaxWidth(),
                    label = { Text(if (type == TaskType.TEST) t("What's in the test (optional)") else t("What to do")) })
                OutlinedButton(onClick = {
                    DatePickerDialog(ctx, { _, y, m, d -> due = LocalDate.of(y, m + 1, d) }, due.year, due.monthValue - 1, due.dayOfMonth).show()
                }, modifier = Modifier.fillMaxWidth()) { Text(t("Due: {0}", dueText(due))) }
                Button(
                    enabled = subject.isNotBlank(),
                    onClick = {
                        StudentStore.update { it.copy(tasks = it.tasks + SchoolTask(System.currentTimeMillis(), subject.trim(), what.trim(), type, due)) }
                        StudentScheduler.rescheduleAll(ctx)
                        subject = ""; what = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (type == TaskType.TEST) t("Add test") else t("Add homework")) }
            }
        }
        val list = data.tasks.filter { showDone || !it.done }.sortedWith(compareBy({ it.done }, { it.due }))
        group(if (showDone) "All" else "To do") {
            if (list.isEmpty()) InfoText("Nothing due. Nice!")
            cheer?.let { Text(it, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = STUDENT, modifier = Modifier.padding(start = 20.dp, top = 10.dp)) }
            list.forEach { Box(Modifier.padding(horizontal = 16.dp)) { TaskRow(it) { cheer = randomCheer() } } }
            SwitchRow("Show finished", null, showDone) { showDone = it }
        }
        if (data.tasks.any { it.done }) {
            item {
                TextButton(onClick = { StudentStore.update { d -> d.copy(tasks = d.tasks.filter { !it.done }) } },
                    modifier = Modifier.padding(horizontal = 20.dp)) { Text(t("Delete finished")) }
            }
        }
        footnote("You get a reminder at the evening time you set in Timetable for anything due the next day, and again at 7:00 on the day.")
    }
}

// ============================================================================
// Study helper
// ============================================================================

@Composable
fun StudyScreen(back: (() -> Unit)?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val cs = MaterialTheme.colorScheme
    val ai by OnDeviceAi.state.collectAsState()
    val nextTest = remember { StudentStore.openTasks().firstOrNull { it.type == TaskType.TEST } }
    var subject by remember { mutableStateOf(nextTest?.subject ?: "") }
    var topic by remember { mutableStateOf(nextTest?.title ?: "") }
    var notes by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var resultKind by remember { mutableStateOf<StudyHelper.Kind?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var photoNote by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { OnDeviceAi.refresh() }

    OneUiScreen(title = "Help me learn", subtitle = if (ai == OnDeviceAi.State.READY) "Runs on your phone" else null, onBack = back) {
        item {
            Text(
                if (ai == OnDeviceAi.State.READY) t("Tell me what you're learning, or snap a photo of the board. I can explain it, quiz you or make a plan.")
                else t("This phone doesn't have the on-device AI, so I work from your own notes: paste them and I'll make notes, a quiz or a revision plan."),
                fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 30.dp, vertical = 4.dp),
            )
        }
        if (ai == OnDeviceAi.State.DOWNLOADABLE) {
            item { NoticeCard(t("Download the on-device AI for full lessons and better quizzes."), t("Download")) { OnDeviceAi.download(scope) } }
        }
        group {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SubjectField(subject) { subject = it }
                OutlinedTextField(topic, { topic = it }, Modifier.fillMaxWidth(), label = { Text(t("Topic, for example Photosynthesis")) }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 320.dp), label = { Text(t("Your notes (optional)")) })
                Text(t("Photo of the board, a handout or your notes"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                PhotoButtons(enabled = !reading && !busy) { uri ->
                    reading = true; photoNote = null
                    scope.launch {
                        val r = runCatching { PhotoText.plain(ctx, uri) }
                        val text = r.getOrDefault("")
                        if (r.isFailure) {
                            photoNote = t("The photo reader is still being set up by Google Play services. Try again in a minute.")
                        } else if (text.isBlank()) {
                            photoNote = t("I couldn't read any text in this photo. Try a sharper photo in good light.")
                        } else {
                            notes = if (notes.isBlank()) text else notes.trimEnd() + "\n\n" + text
                            photos++
                            photoNote = if (photos == 1) t("Added the text from the photo to your notes. Check it, then choose what to make.")
                                else t("Added the text from {0} photos to your notes.", photos)
                        }
                        reading = false
                    }
                }
                if (reading) LinearProgressIndicator(Modifier.fillMaxWidth())
                photoNote?.let { Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = STUDENT) }
                if (I18n.code in PhotoText.unsupportedScript) {
                    Text(t("Photo reading works with Latin letters only, so Cyrillic or Greek text can't be read yet."), fontSize = 14.sp, lineHeight = 20.sp, color = cs.onSurfaceVariant)
                }
                Text(t("What should I do?"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.padding(top = 6.dp))
                val ready = !busy && (subject.isNotBlank() || topic.isNotBlank() || notes.isNotBlank())
                StudyHelper.Kind.entries.forEach { k ->
                    val (icon, hint) = kindLook(k)
                    val selected = resultKind == k && (busy || result != null)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(if (selected) LEARN.copy(alpha = 0.12f) else Color.Transparent)
                            .border(1.dp, if (selected) LEARN else cs.onSurfaceVariant.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                            .clickable(enabled = ready) {
                                busy = true; result = null; resultKind = k
                                scope.launch {
                                    result = StudyHelper.run(k, subject.trim(), topic.trim(), notes.trim(),
                                        nextTest?.takeIf { it.subject.equals(subject.trim(), true) }?.due)
                                    busy = false
                                    StudentStore.markProgress()
                                }
                            }
                            .graphicsLayer { alpha = if (ready || selected) 1f else 0.5f }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, null, tint = LEARN, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t(k.label), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                            Text(t(hint), fontSize = 14.sp, color = cs.onSurfaceVariant)
                        }
                    }
                }
                if (!ready && !busy) Text(t("Write a subject, a topic or some notes first."), fontSize = 14.sp, color = cs.onSurfaceVariant)
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = STUDENT)
                    Text(t("Thinking…"), fontSize = 15.sp, color = cs.onSurfaceVariant)
                }
            }
        }
        result?.let { r ->
            val cards = if (resultKind == StudyHelper.Kind.QUIZ) parseQuiz(r) else emptyList()
            item {
                Card {
                    if (cards.size >= 2) {
                        QuizCards(cards, LEARN) { }
                    } else {
                        SelectionContainer { Text(r, fontSize = 17.sp, lineHeight = 25.sp, color = cs.onSurface) }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { clip.setText(AnnotatedString(r)) }) { Text(t("Copy")) }
                }
            }
        }
        footnote("Photos are read on your phone and aren't saved. Printed text and neat handwriting work best.")
        footnote("Answers can contain mistakes. Check important facts in your textbook.")
    }
}

private val LEARN = Color(0xFF6B4FD8)

private fun kindLook(k: StudyHelper.Kind): Pair<androidx.compose.ui.graphics.vector.ImageVector, String> = when (k) {
    StudyHelper.Kind.SUMMARY -> Icons.AutoMirrored.Rounded.ShortText to "The main ideas in a few lines"
    StudyHelper.Kind.LESSON -> Icons.Rounded.School to "Explained simply, with an example"
    StudyHelper.Kind.NOTES -> Icons.Rounded.EditNote to "Key facts and words to learn"
    StudyHelper.Kind.QUIZ -> Icons.Rounded.Quiz to "Flip cards to test yourself"
    StudyHelper.Kind.PLAN -> Icons.AutoMirrored.Rounded.EventNote to "What to learn on which day"
}

// ============================================================================
// Grades
// ============================================================================

@Composable
fun GradesScreen(back: (() -> Unit)?) {
    val data by StudentStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    var subject by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var weight by remember { mutableIntStateOf(1) }
    val avg = remember(data) { StudentStore.averages() }
    var editGoal by remember { mutableStateOf<String?>(null) }
    editGoal?.let { subj -> GoalDialog(subj, data.goals[subj]) { editGoal = null } }

    OneUiScreen(title = "Grades", subtitle = if (avg.isEmpty()) null else t("Overall average {0}", "%.2f".format(avg.values.average())), onBack = back) {
        group("Add a grade") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SubjectField(subject) { subject = it }
                OutlinedTextField(value, { value = it.replace(',', '.') }, Modifier.fillMaxWidth(), label = { Text(t("Grade, for example 2")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Counts"), color = cs.onSurface, modifier = Modifier.weight(1f))
                    listOf(1, 2, 3).forEach { w ->
                        FilterChip(selected = weight == w, onClick = { weight = w }, label = { Text("×$w") }, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Button(
                    enabled = subject.isNotBlank() && value.toDoubleOrNull() != null,
                    onClick = {
                        StudentStore.update { it.copy(grades = it.grades + Grade(System.currentTimeMillis(), subject.trim(), value.toDouble(), weight)) }
                        value = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(t("Add grade")) }
            }
        }
        data.grades.groupBy { it.subject }.toSortedMap().forEach { (subj, list) ->
            group {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(subj, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = cs.onSurface, modifier = Modifier.weight(1f))
                    Text("%.2f".format(avg[subj] ?: 0.0), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF9F0A))
                }
                GoalLine(subj, data.goals[subj], data.lowIsBest) { editGoal = subj }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEach { g ->
                        InputChip(selected = false, onClick = {
                            StudentStore.update { d -> d.copy(grades = d.grades.filter { it.id != g.id }) }
                        }, label = { Text((if (g.value % 1.0 == 0.0) g.value.toInt().toString() else g.value.toString()) + if (g.weight > 1) " ×${g.weight}" else "") },
                            trailingIcon = { Icon(Icons.Rounded.Close, t("Delete"), Modifier.size(14.dp)) })
                    }
                }
            }
        }
        group {
            SwitchRow("1 is the best grade", "Turn off where a higher number is better", data.lowIsBest) { on ->
                StudentStore.update { it.copy(lowIsBest = on) }
            }
        }
        footnote("Tap a grade to delete it. Grades are saved only on this phone.")
        footnote("Set a goal for a subject and I'll work out the mark you need next time to reach it.")
    }
}

/** "Goal 2: you need 1.5 or better next time" under a subject's marks. */
@Composable
private fun GoalLine(subject: String, goal: Double?, lowIsBest: Boolean, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Flag, null, tint = STUDENT, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        if (goal == null) {
            Text(t("Set a goal"), fontSize = 15.sp, color = STUDENT, fontWeight = FontWeight.SemiBold)
            return@Row
        }
        val avg = StudentStore.averages()[subject] ?: 0.0
        val reached = if (lowIsBest) avg <= goal + 0.0001 else avg >= goal - 0.0001
        val need = StudentStore.neededFor(subject, goal, 1)
        // The usual scale: 1–5 where 1 is best, otherwise up to 10 (or 100 for percentages).
        val maxSeen = StudentStore.current.grades.filter { it.subject == subject }.maxOfOrNull { it.value } ?: 5.0
        val top = when { lowIsBest -> 1.0; maxSeen <= 5.0 -> 5.0; maxSeen <= 10.0 -> 10.0; else -> 100.0 }
        val text = when {
            need == null -> t("Goal {0}", fmt(goal))
            reached -> t("Goal {0} reached. Keep it up!", fmt(goal))
            (lowIsBest && need < top) || (!lowIsBest && need > top) -> t("Goal {0}: not reachable with one mark. Aim for several good ones.", fmt(goal))
            lowIsBest -> t("Goal {0}: you need {1} or better next time", fmt(goal), fmt(need))
            else -> t("Goal {0}: you need at least {1} next time", fmt(goal), fmt(need))
        }
        Text(text, fontSize = 15.sp, lineHeight = 21.sp, color = if (reached) STUDENT else cs.onSurface, modifier = Modifier.weight(1f))
    }
}

private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)

@Composable
private fun GoalDialog(subject: String, goal: Double?, close: () -> Unit) {
    var text by remember { mutableStateOf(goal?.let { fmt(it) } ?: "") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(t("Goal for {0}", subject)) },
        text = {
            OutlinedTextField(text, { text = it.replace(',', '.') }, label = { Text(t("Average I want, for example 2")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        },
        confirmButton = {
            TextButton(enabled = text.toDoubleOrNull() != null, onClick = {
                val v = text.toDouble()
                StudentStore.update { it.copy(goals = it.goals + (subject to v)) }
                close()
            }) { Text(t("Save")) }
        },
        dismissButton = {
            TextButton(onClick = {
                if (goal != null) StudentStore.update { it.copy(goals = it.goals - subject) }
                close()
            }) { Text(if (goal != null) t("Remove goal") else t("Cancel")) }
        },
    )
}

// ============================================================================
// Language
// ============================================================================

@Composable
fun LanguageScreen(onBack: (() -> Unit)?, onChosen: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    OneUiScreen(title = "Language", subtitle = if (onBack == null) "Choose the language for the app" else null, onBack = onBack) {
        group {
            I18n.LANGS.forEachIndexed { i, l ->
                if (i > 0) RowDivider()
                Row(
                    Modifier.fillMaxWidth().clickable { I18n.set(ctx, l.code); onChosen() }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(l.native, fontSize = 17.sp, color = cs.onSurface)
                        if (l.native != l.english) Text(l.english, fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                    if (l.code == I18n.code) Icon(Icons.Rounded.Check, null, tint = cs.primary)
                }
            }
        }
    }
}
