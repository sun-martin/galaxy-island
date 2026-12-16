@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.universestudent.ui

import android.app.DatePickerDialog
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.i18n.I18n
import com.universestudent.i18n.t
import com.universestudent.photo.HomeworkImport
import com.universestudent.student.SchoolTask
import com.universestudent.student.StudentScheduler
import com.universestudent.student.StudentStore
import com.universestudent.student.TaskType
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val TEST_RED = Color(0xFFE4573D)

/** What to open the add sheet with: a task to edit, or a subject / day / type to start from. */
data class AddRequest(
    val edit: SchoolTask? = null,
    val subject: String? = null,
    val due: LocalDate? = null,
    val type: TaskType? = null,
)

/** Any screen can open the add sheet through this. */
val LocalAddTask = compositionLocalOf<(AddRequest) -> Unit> { {} }

private fun shortDay(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> t("Today")
        today.plusDays(1) -> t("Tomorrow")
        else -> d.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() } +
            " " + d.dayOfMonth + "." + d.monthValue + "."
    }
}

/**
 * The quick way to add homework or a test, from anywhere in the app:
 * type or say one line ("maths test on Friday, fractions") and the rest fills itself in,
 * or tap a subject, a day and save. The due date jumps to the subject's next lesson.
 */
@Composable
fun AddTaskSheet(request: AddRequest, close: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val editing = request.edit
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val subjects = remember { StudentStore.quickSubjects() }
    var line by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(editing?.type ?: request.type ?: TaskType.HOMEWORK) }
    var subject by remember { mutableStateOf(editing?.subject ?: request.subject ?: "") }
    var what by remember { mutableStateOf(editing?.title ?: "") }
    var due by remember { mutableStateOf(editing?.due ?: request.due ?: request.subject?.let { StudentStore.nextLessonDate(it) } ?: LocalDate.now().plusDays(1)) }
    // Once the student picks a day by hand, choosing a subject no longer moves it.
    var dueChosen by remember { mutableStateOf(editing != null || request.due != null) }
    var typingOther by remember { mutableStateOf(subject.isNotBlank() && subjects.none { it.equals(subject, true) }) }
    var added by remember { mutableIntStateOf(0) }
    var understood by remember { mutableStateOf<String?>(null) }

    fun pickSubject(s: String) {
        subject = s
        if (!dueChosen) StudentStore.nextLessonDate(s)?.let { due = it }
    }

    /** Fills the fields from the typed or spoken line. */
    fun apply(text: String) {
        line = text
        if (text.isBlank()) { understood = null; return }
        val q = HomeworkImport.quick(text, StudentStore.quickSubjects())
        type = q.type
        if (q.subject != null) {
            subject = subjects.firstOrNull { it.equals(q.subject, true) } ?: q.subject
            typingOther = subjects.none { it.equals(subject, true) }
        }
        if (q.due != null) { due = q.due; dueChosen = true }
        else if (q.subject != null && !dueChosen) StudentStore.nextLessonDate(subject)?.let { due = it }
        what = q.what
        understood = listOfNotNull(
            if (q.type == TaskType.TEST) t("Test") else t("Homework"),
            q.subject?.let { subject },
            shortDay(due),
        ).joinToString(" · ")
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { apply(it) }
    }

    fun save(again: Boolean) {
        val s = subject.trim()
        if (s.isEmpty()) return
        if (editing != null) {
            StudentStore.update { d -> d.copy(tasks = d.tasks.map { if (it.id == editing.id) it.copy(subject = s, title = what.trim(), type = type, due = due) else it }) }
        } else {
            StudentStore.update { it.copy(tasks = it.tasks + SchoolTask(System.currentTimeMillis(), s, what.trim(), type, due)) }
        }
        StudentScheduler.rescheduleAll(ctx)
        if (again) {
            added++
            line = ""; what = ""; understood = null
            if (request.subject == null) subject = ""
            dueChosen = request.due != null
            due = request.due ?: LocalDate.now().plusDays(1)
        } else close()
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (editing == null && request.subject == null) runCatching { focus.requestFocus() } }

    ModalBottomSheet(onDismissRequest = close, sheetState = sheet, containerColor = cs.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing != null) t("Edit") else t("Add homework or a test"), fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = cs.onSurface, modifier = Modifier.weight(1f))
                if (editing != null) {
                    IconButton(onClick = {
                        StudentStore.update { d -> d.copy(tasks = d.tasks.filter { it.id != editing.id }) }
                        StudentScheduler.rescheduleAll(ctx)
                        close()
                    }) { Icon(Icons.Rounded.Delete, t("Delete"), tint = cs.onSurfaceVariant) }
                }
            }

            // 1. One line, typed or spoken
            if (editing == null) {
                OutlinedTextField(
                    line, { apply(it) },
                    Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text(t("Maths test on Friday, fractions")) },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, tint = STUDENT) },
                    trailingIcon = {
                        IconButton(onClick = {
                            runCatching {
                                speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, I18n.localeTag())
                                    .putExtra(RecognizerIntent.EXTRA_PROMPT, t("Say it, for example: Maths test on Friday")))
                            }
                        }) { Icon(Icons.Rounded.Mic, t("Say it"), tint = STUDENT) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (subject.isNotBlank()) save(again = false) }),
                )
                AnimatedVisibility(understood != null) {
                    Text(t("Got it: {0}", understood.orEmpty()), fontSize = 14.sp, color = STUDENT, fontWeight = FontWeight.SemiBold)
                }
                if (line.isEmpty()) Text(t("Type or say it in one go, or tap below."), fontSize = 14.sp, color = cs.onSurfaceVariant)
            }

            // 2. Homework or test
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(TaskType.HOMEWORK to t("Homework"), TaskType.TEST to t("Test")).forEach { (tt, label) ->
                    val on = type == tt
                    val c = if (tt == TaskType.TEST) TEST_RED else STUDENT
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (on) c else Color.Transparent)
                            .border(1.5.dp, if (on) c else cs.onSurfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                            .clickable { type = tt },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else cs.onSurface) }
                }
            }

            // 3. Subject: one tap on its timetable block
            Text(t("Subject"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                subjects.forEach { s ->
                    val on = s.equals(subject, true) && !typingOther
                    val look = subjectLook(s)
                    Row(
                        Modifier.clip(RoundedCornerShape(14.dp))
                            .background(if (on) look.color else look.color.copy(alpha = 0.12f))
                            .clickable { typingOther = false; pickSubject(s) }
                            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SubjectBadge(s, 28.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(s, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = if (on) Color.White else cs.onSurface)
                    }
                }
                Box(
                    Modifier.height(40.dp).clip(RoundedCornerShape(14.dp))
                        .border(1.dp, cs.onSurfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .background(if (typingOther) cs.surfaceVariant else Color.Transparent)
                        .clickable { typingOther = true; if (subjects.any { it.equals(subject, true) }) subject = "" }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(if (subjects.isEmpty()) t("Type a subject") else t("Other…"), fontSize = 15.sp, color = cs.onSurface) }
            }
            if (typingOther || subjects.isEmpty()) {
                OutlinedTextField(subject, { pickSubject(it) }, Modifier.fillMaxWidth(), label = { Text(t("Subject")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }

            // 4. When: the next lesson of the subject, or a quick day
            Text(t("Due"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            val today = LocalDate.now()
            val nextLesson = StudentStore.nextLessonDate(subject)
            val options = buildList {
                if (nextLesson != null) add(t("Next lesson") + " · " + shortDay(nextLesson) to nextLesson)
                add(t("Tomorrow") to today.plusDays(1))
                add(t("In 2 days") to today.plusDays(2))
                add(t("In a week") to today.plusDays(7))
            }.distinctBy { it.second }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (label, d) ->
                    FilterChip(selected = due == d, onClick = { due = d; dueChosen = true }, label = { Text(label, fontSize = 15.sp) },
                        leadingIcon = if (due == d) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null)
                }
                val custom = options.none { it.second == due }
                FilterChip(
                    selected = custom,
                    onClick = {
                        DatePickerDialog(ctx, { _, y, m, dd -> due = LocalDate.of(y, m + 1, dd); dueChosen = true }, due.year, due.monthValue - 1, due.dayOfMonth).show()
                    },
                    label = { Text(if (custom) shortDay(due) else t("Pick a date"), fontSize = 15.sp) },
                    leadingIcon = { Icon(Icons.Rounded.EditCalendar, null, Modifier.size(18.dp)) },
                )
            }

            // 5. What
            OutlinedTextField(what, { what = it }, Modifier.fillMaxWidth(),
                label = { Text(if (type == TaskType.TEST) t("What's in the test (optional)") else t("What to do (optional)")) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))

            if (added > 0) Text(t("Added {0}. Add the next one.", added), fontSize = 14.sp, color = STUDENT, fontWeight = FontWeight.SemiBold)

            // 6. Save
            Button(
                enabled = subject.isNotBlank(),
                onClick = { save(again = false) },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (type == TaskType.TEST) TEST_RED else STUDENT),
            ) {
                Text(
                    when {
                        editing != null -> t("Save")
                        type == TaskType.TEST -> t("Add test")
                        else -> t("Add homework")
                    } + if (subject.isNotBlank()) " · " + shortDay(due) else "",
                    fontSize = 17.sp,
                )
            }
            if (editing == null) {
                OutlinedButton(enabled = subject.isNotBlank(), onClick = { save(again = true) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(t("Save and add another"), fontSize = 16.sp)
                }
            }
            if (subject.isBlank()) Text(t("Pick a subject to save."), fontSize = 14.sp, color = cs.onSurfaceVariant)
        }
    }
}
