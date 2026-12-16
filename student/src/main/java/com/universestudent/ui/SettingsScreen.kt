package com.universestudent.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.i18n.I18n
import com.universestudent.i18n.t
import com.universestudent.student.StudentScheduler
import com.universestudent.student.StudentStore
import java.time.LocalDate

@Composable
fun SettingsScreen(back: () -> Unit, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val data by StudentStore.data.collectAsState()
    var note by remember { mutableStateOf<String?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        note = runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(StudentStore.exportJson().toByteArray()) }
            t("Backup saved.")
        }.getOrElse { t("The backup couldn't be saved.") }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
        note = if (text != null && StudentStore.importJson(text)) {
            StudentScheduler.rescheduleAll(ctx)
            t("Backup restored.")
        } else t("This file isn't a Universe Student or Universe Island backup.")
    }

    OneUiScreen(title = "Settings", onBack = back) {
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
        group {
            NavRow("Timetable", t("{0} lessons a week", data.lessons.size), Icons.Rounded.ViewWeek, STUDENT) { go(Screen.TIMETABLE) }
            RowDivider()
            NavRow("Language", I18n.LANGS.first { it.code == I18n.code }.native, Icons.Rounded.Language, Color(0xFF0A84FF)) { go(Screen.LANGUAGE) }
        }
        group("Backup") {
            NavRow("Save a backup", "Timetable, homework, marks and goals in one file", Icons.Rounded.Download, Color(0xFF3E9B4F)) {
                save.launch("universe-student-${LocalDate.now()}.json")
            }
            RowDivider()
            NavRow("Restore a backup", "Replaces what's in the app now", Icons.Rounded.Upload, Color(0xFFC98A0B)) {
                open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
            note?.let { Text(it, fontSize = 15.sp, color = STUDENT, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
        }
        footnote("Coming from Universe Island? There, open the School screen and tap Save school data, then restore that file here.")
        footnote("Everything stays on this phone. Photos are read on the phone and the study helper uses the on-device AI when the phone has it. Nothing is sent to a server.")
    }
}
