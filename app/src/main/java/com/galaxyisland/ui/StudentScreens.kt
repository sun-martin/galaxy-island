@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyisland.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.IslandApp
import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.i18n.I18n
import com.galaxyisland.i18n.t
import com.galaxyisland.student.Grade
import com.galaxyisland.student.Lesson
import com.galaxyisland.student.SchoolTask
import com.galaxyisland.student.StudentScheduler
import com.galaxyisland.student.StudentStore
import com.galaxyisland.student.StudyHelper
import com.galaxyisland.student.TaskType
import com.galaxyisland.photo.PhotoText
import com.galaxyisland.photo.TimetableImport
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
private val STUDENT = Color(0xFF34C3A0)

private fun dayName(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() }
private fun dayShort(d: DayOfWeek) = d.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() }

private fun dueText(d: LocalDate): String {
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
private fun SubjectField(value: String, onChange: (String) -> Unit) {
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
    LaunchedEffect(Unit) { StudentScheduler.rescheduleAll(ctx) }

    OneUiScreen(title = "School", subtitle = dayName(now.dayOfWeek) + ", " + now.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))) {
        item {
            Text(
                t("The island shows your next lesson a few minutes before it starts, and reminds you about homework and tests the evening before."),
                fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 30.dp, vertical = 4.dp),
            )
        }
        item { IslandPowerCard(large = false, go = go) }
        item {
            Card {
                if (data.lessons.isEmpty()) {
                    Text(t("Add your timetable to see your next lesson here and in the island."), fontSize = 16.sp, color = cs.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { go(Screen.TIMETABLE) }) { Text(t("Add timetable")) }
                } else {
                    if (current != null) {
                        Text(t("Now"), fontSize = 15.sp, color = STUDENT, fontWeight = FontWeight.SemiBold)
                        Text(current.subject, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                        Text(t("Until {0}", current.end.format(HM)) + if (current.room.isNotBlank()) " · " + t("Room {0}", current.room) else "",
                            fontSize = 15.sp, color = cs.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (next != null) {
                        val (l, at) = next
                        Text(t("Next"), fontSize = 15.sp, color = STUDENT, fontWeight = FontWeight.SemiBold)
                        Text(l.subject, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                        val whenText = if (at.toLocalDate() == now.toLocalDate()) at.format(HM) else dayName(at.dayOfWeek) + " " + at.format(HM)
                        Text(whenText + if (l.room.isNotBlank()) " · " + t("Room {0}", l.room) else "", fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Homework and tests"), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f))
                    TextButton(onClick = { go(Screen.SCHOOL_TASKS) }) { Text(t("Add")) }
                }
                if (open.isEmpty()) Text(t("Nothing due. Nice!"), fontSize = 15.sp, color = cs.onSurfaceVariant)
                open.take(4).forEach { task -> TaskRow(task) }
                if (open.size > 4) TextButton(onClick = { go(Screen.SCHOOL_TASKS) }) { Text(t("See all {0}", open.size)) }
            }
        }
        group {
            NavRow("Timetable", if (data.lessons.isEmpty()) "Not added yet" else t("{0} lessons a week", data.lessons.size),
                Icons.Rounded.CalendarMonth, STUDENT) { go(Screen.TIMETABLE) }
            RowDivider()
            NavRow("Study helper", "Lessons, notes, quizzes and study plans", Icons.Rounded.School, Color(0xFF8E5BFF)) { go(Screen.STUDY) }
            RowDivider()
            NavRow("Grades", if (avg.isEmpty()) "Add your marks to see averages" else t("Average {0}", "%.2f".format(avg.values.average())),
                Icons.Rounded.Grade, Color(0xFFFF9F0A)) { go(Screen.GRADES) }
            RowDivider()
            NavRow("Focus for 25 minutes", "A timer in the island while you study", Icons.Rounded.Timer, Color(0xFFFF453A)) {
                IslandApp.instance.timer.startCountdown(25 * 60_000L, "Focus")
            }
        }
        group {
            NavRow("Island settings", "Everything else the island can do", Icons.Rounded.Settings, Color(0xFF8E8E93)) { go(Screen.CLASSIC) }
            RowDivider()
            NavRow("App mode", "Student", Icons.Rounded.Tune, Color(0xFFFF6B4A)) { go(Screen.MODE) }
            RowDivider()
            NavRow("Language", I18n.LANGS.first { it.code == I18n.code }.native, Icons.Rounded.Language, Color(0xFF0A84FF)) { go(Screen.LANGUAGE) }
        }
    }
}

@Composable
private fun TaskRow(task: SchoolTask) {
    val cs = MaterialTheme.colorScheme
    val overdue = task.due.isBefore(LocalDate.now())
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = task.done, onCheckedChange = { on ->
            StudentStore.update { d -> d.copy(tasks = d.tasks.map { if (it.id == task.id) it.copy(done = on) else it }) }
        })
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (task.type == TaskType.TEST) {
                    Text(t("Test"), fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFFF453A)).padding(horizontal = 6.dp, vertical = 1.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(task.subject, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
            }
            if (task.title.isNotBlank()) Text(task.title, fontSize = 15.sp, color = cs.onSurfaceVariant)
        }
        Text(dueText(task.due), fontSize = 15.sp, color = if (overdue) Color(0xFFFF453A) else cs.onSurfaceVariant)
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
                        val r = runCatching { TimetableImport.parse(PhotoText.lines(ctx, uri)) }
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
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${l.start.format(HM)}–${l.end.format(HM)}", fontSize = 15.sp, color = cs.onSurfaceVariant, modifier = Modifier.width(108.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.subject, fontSize = 17.sp, color = cs.onSurface)
                        if (l.room.isNotBlank()) Text(t("Room {0}", l.room), fontSize = 15.sp, color = cs.onSurfaceVariant)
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

    OneUiScreen(title = "Homework and tests", onBack = back) {
        item { ReminderPermissionCards() }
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
            list.forEach { Box(Modifier.padding(horizontal = 12.dp)) { TaskRow(it) } }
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
fun StudyScreen(back: () -> Unit) {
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
    var busy by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var photoNote by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { OnDeviceAi.refresh() }

    OneUiScreen(title = "Study helper", subtitle = if (ai == OnDeviceAi.State.READY) "Runs on your phone" else null, onBack = back) {
        item {
            Text(
                if (ai == OnDeviceAi.State.READY) t("Tell me the subject and topic, or paste your class notes. I'll explain it, make notes, quiz you or plan your revision.")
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
                Text(t("Photo of the board, a handout or your notes"), fontSize = 15.sp, color = cs.onSurface)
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
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudyHelper.Kind.entries.forEach { k ->
                        Button(enabled = !busy && (subject.isNotBlank() || topic.isNotBlank() || notes.isNotBlank()), onClick = {
                            busy = true; result = null
                            scope.launch {
                                result = StudyHelper.run(k, subject.trim(), topic.trim(), notes.trim(),
                                    nextTest?.takeIf { it.subject.equals(subject.trim(), true) }?.due)
                                busy = false
                            }
                        }) { Text(t(k.label)) }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        result?.let { r ->
            item {
                Card {
                    SelectionContainer { Text(r, fontSize = 16.sp, lineHeight = 23.sp, color = cs.onSurface) }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { clip.setText(AnnotatedString(r)) }) { Text(t("Copy")) }
                }
            }
        }
        footnote("Photos are read on your phone and aren't saved. Printed text and neat handwriting work best.")
        footnote("Answers can contain mistakes. Check important facts in your textbook.")
    }
}

// ============================================================================
// Grades
// ============================================================================

@Composable
fun GradesScreen(back: () -> Unit) {
    val data by StudentStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    var subject by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var weight by remember { mutableIntStateOf(1) }
    val avg = remember(data) { StudentStore.averages() }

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
    }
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
