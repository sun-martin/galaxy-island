package com.galaxyisland.ui

import com.galaxyisland.i18n.t
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.assistant.Digest
import com.galaxyisland.assistant.AssistantPrefs
import com.galaxyisland.assistant.Places
import com.galaxyisland.assistant.ReminderParser
import com.galaxyisland.assistant.Reminders
import com.galaxyisland.care.CareScheduler
import com.galaxyisland.care.CareStore
import com.galaxyisland.care.Companion
import com.galaxyisland.care.FamilyAlert
import com.galaxyisland.care.FamilyContact
import com.galaxyisland.care.HHMM
import com.galaxyisland.care.Medicine
import com.galaxyisland.care.Turn
import com.galaxyisland.mode.AppMode
import com.galaxyisland.mode.ModeStore
import com.galaxyisland.util.Notify
import com.galaxyisland.util.Speaker
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// ============================================================================
// Mode choice: first launch, and later from settings
// ============================================================================

@Composable
fun ModeChoiceScreen(onBack: (() -> Unit)?, onChosen: (AppMode) -> Unit) {
    val current by ModeStore.mode.collectAsState()
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(cs.background).verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = cs.onBackground) }
        }
        Spacer(Modifier.height(if (onBack == null) 48.dp else 8.dp))
        Text(t("How do you want to use Universe Island?"), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
        Spacer(Modifier.height(10.dp))
        Text(t("You can change this at any time in settings."), fontSize = 16.sp, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        ModeCard(AppMode.STANDARD, Icons.Rounded.AutoAwesome, Color(0xFF3E91FF), selected = current == AppMode.STANDARD,
            points = listOf("Every island feature", "Catch up on notifications in a few lines", "Reply suggestions in the island", "\"Remind me when I leave work\"")) { onChosen(AppMode.STANDARD) }
        Spacer(Modifier.height(14.dp))
        ModeCard(AppMode.STUDENT, Icons.Rounded.School, Color(0xFF34C3A0), selected = current == AppMode.STUDENT,
            points = listOf("Next lesson shown in the island", "Reminders for homework and tests", "Study helper: lessons, notes, quizzes", "Grades and averages")) { onChosen(AppMode.STUDENT) }
        Spacer(Modifier.height(14.dp))
        ModeCard(AppMode.SIMPLE, Icons.Rounded.Favorite, Color(0xFFFF6B4A), selected = current == AppMode.SIMPLE,
            points = listOf("Big text and buttons", "Medicine reminders read out loud", "Talk with a friendly companion", "Text family if a medicine is missed")) { onChosen(AppMode.SIMPLE) }
        Spacer(Modifier.height(20.dp))
        Text(t("The assistant and the companion run on your phone. What you say and your notifications aren't sent to any server."),
            fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun ModeCard(mode: AppMode, icon: ImageVector, color: Color, selected: Boolean, points: List<String>, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(cs.surface)
            .then(if (selected) Modifier.border(2.dp, color, RoundedCornerShape(28.dp)) else Modifier)
            .clickable(onClick = onClick).padding(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Text(t(mode.title), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f))
            if (selected) Text(t("Current"), fontSize = 15.sp, color = color, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        Text(t(mode.description), fontSize = 16.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        points.forEach {
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Check, null, tint = color, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t(it), fontSize = 15.sp, color = cs.onSurface)
            }
        }
    }
}

// ============================================================================
// Shared bits
// ============================================================================

@Composable
internal fun BigButton(title: String, subtitle: String?, icon: ImageVector, color: Color, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 84.dp).clip(RoundedCornerShape(26.dp)).background(cs.surface)
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(t(title), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            if (subtitle != null) Text(t(subtitle), fontSize = 16.sp, color = cs.onSurfaceVariant)
        }
    }
}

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
    val exact = remember(tick) { PermissionState.read(ctx).exactAlarms }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    if (!canNotify) {
        NoticeCard("Allow notifications so reminders can appear.", "Allow notifications") {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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

private fun speechIntent(prompt: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, com.galaxyisland.i18n.I18n.localeTag())

private fun spoken(result: androidx.activity.result.ActivityResult): String? =
    result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }

// ============================================================================
// Simple mode
// ============================================================================

@Composable
fun SimpleHomeScreen(go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val care by CareStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    val hour = LocalTime.now().hour
    val hello = when { hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }
    val today = LocalDate.now()
    val doses = remember(care) { CareStore.todaysDoses(today) }
    LaunchedEffect(Unit) { CareStore.markActive() }

    OneUiScreen(
        title = if (care.userName.isBlank()) hello else t("{0}, {1}", t(hello), care.userName),
        subtitle = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
    ) {
        item { ReminderPermissionCards() }
        item { IslandPowerCard(large = true, go = go) }
        item { DoublePopupCard() }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).padding(20.dp)) {
                Text(t("Today's medicines"), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Spacer(Modifier.height(8.dp))
                if (doses.isEmpty()) {
                    Text(t("No medicines added yet."), fontSize = 18.sp, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { go(Screen.MEDICINES) }) { Text(t("Add a medicine"), fontSize = 17.sp) }
                }
                doses.forEach { (m, t, takenAt) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.format(HHMM), fontSize = 18.sp, color = cs.onSurfaceVariant)
                            Text(m.label, fontSize = 21.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
                        }
                        if (takenAt != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF30D158), modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(t("Taken"), fontSize = 18.sp, color = Color(0xFF30D158), fontWeight = FontWeight.Medium)
                            }
                        } else {
                            Button(
                                onClick = {
                                    CareStore.markTaken(today, m.id, t)
                                    Notify.cancel(ctx, CareScheduler.notificationId(m.id, t))
                                },
                                modifier = Modifier.heightIn(min = 52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF30D158)),
                            ) { Text(t("I took it"), fontSize = 18.sp, color = Color.White) }
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("Talk with me", "Ask anything or just chat", Icons.Rounded.RecordVoiceOver, Color(0xFFFF6B4A)) { go(Screen.COMPANION) }
                care.family.forEach { c ->
                    BigButton(t("Call {0}", c.name), c.phone, Icons.Rounded.Call, Color(0xFF30D158)) { Companion.dial(ctx, c) }
                }
                BigButton("My medicines", t("{0} added", care.medicines.size), Icons.Rounded.Medication, Color(0xFF5E5CE6)) { go(Screen.MEDICINES) }
                BigButton("Family & alerts", if (care.family.isEmpty()) "Add who to call and tell" else care.family.joinToString { it.name },
                    Icons.Rounded.FamilyRestroom, Color(0xFF0A84FF)) { go(Screen.FAMILY) }
                BigButton("Island settings", "Everything else", Icons.Rounded.Settings, Color(0xFF8E8E93)) { go(Screen.CLASSIC) }
                BigButton("Language", com.galaxyisland.i18n.I18n.LANGS.first { it.code == com.galaxyisland.i18n.I18n.code }.native,
                    Icons.Rounded.Language, Color(0xFF5AC8FA)) { go(Screen.LANGUAGE) }
            }
        }
        item {
            TextButton(onClick = { go(Screen.MODE) }, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(t("Change mode"), fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun CompanionScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val turns = remember { mutableStateListOf<Turn>() }
    var typing by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val name = CareStore.current.userName

    fun send(text: String) {
        if (text.isBlank() || thinking) return
        turns += Turn(true, text)
        thinking = true
        scope.launch {
            val r = Companion.answer(ctx, text, turns.dropLast(1))
            turns += Turn(false, r.reply)
            thinking = false
            Speaker.say(ctx, r.reply)
            if (r is Companion.Result.Call) Companion.dial(ctx, r.contact)
            list.animateScrollToItem(turns.size)
        }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res -> spoken(res)?.let(::send) }
    LaunchedEffect(Unit) {
        OnDeviceAi.refresh()
        val hi = if (name.isBlank()) t("Hello! How are you today?") else t("Hello, {0}! How are you today?", name)
        turns += Turn(false, hi)
        Speaker.say(ctx, hi)
    }
    DisposableEffect(Unit) { onDispose { Speaker.stop() } }

    Column(Modifier.fillMaxSize().background(cs.background).windowInsetsPadding(WindowInsets.systemBars).imePadding()) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = cs.onBackground) }
            Text(t("Talk with me"), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(turns) { t ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (t.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                    Text(
                        t(t.text), fontSize = 21.sp, lineHeight = 28.sp,
                        color = if (t.fromUser) Color.White else cs.onSurface,
                        modifier = Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(22.dp))
                            .background(if (t.fromUser) Color(0xFFFF6B4A) else cs.surface).padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            if (thinking) item { Text(t("…"), fontSize = 28.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp)) }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(96.dp).clip(CircleShape).background(Color(0xFFFF6B4A))
                    .clickable { runCatching { speech.launch(speechIntent("Say something")) } },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Mic, "Speak", tint = Color.White, modifier = Modifier.size(48.dp)) }
            Text(t("Tap and speak"), fontSize = 17.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    typing, { typing = it }, Modifier.weight(1f),
                    placeholder = { Text(t("Or type here"), fontSize = 18.sp) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 18.sp), singleLine = true,
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { send(typing); typing = "" }, modifier = Modifier.height(56.dp)) { Text(t("Send"), fontSize = 17.sp) }
            }
        }
    }
}

@Composable
fun MedicinesScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val care by CareStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    val times = remember { mutableStateListOf<LocalTime>() }

    fun pickTime(onPicked: (LocalTime) -> Unit) {
        val now = LocalTime.now()
        TimePickerDialog(ctx, { _, h, m -> onPicked(LocalTime.of(h, m)) }, now.hour, 0, true).show()
    }

    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Medicine>?>(null) }
    val keep = remember { mutableStateListOf<Long>() }
    var readerError by remember { mutableStateOf<String?>(null) }

    OneUiScreen(title = "My medicines", onBack = back) {
        item { ReminderPermissionCards() }
        group("From a photo") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(t("Take a photo of your medicine plan from the doctor or pharmacy, and I'll add the medicines and times for you."),
                    fontSize = 18.sp, lineHeight = 25.sp, color = cs.onSurface)
                if (com.galaxyisland.i18n.I18n.code in com.galaxyisland.photo.PhotoText.unsupportedScript) {
                    Text(t("Photo reading works with Latin letters only, so Cyrillic or Greek text can't be read yet."), fontSize = 16.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant)
                }
                PhotoButtons(enabled = !reading, fontSize = 17.sp) { uri ->
                    reading = true; found = null
                    scope.launch {
                        val r = runCatching {
                            com.galaxyisland.photo.MedicineImport.parse(com.galaxyisland.photo.PhotoText.lines(ctx, uri))
                        }
                        readerError = r.exceptionOrNull()?.let { t("The photo reader is still being set up by Google Play services. Try again in a minute.") }
                        val meds = r.getOrDefault(emptyList())
                        found = if (readerError != null) null else meds; keep.clear(); keep.addAll(meds.map { it.id })
                        reading = false
                    }
                }
                if (reading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(t("Reading the photo…"), fontSize = 17.sp, color = cs.onSurfaceVariant)
                }
                readerError?.let { Text(it, fontSize = 17.sp, lineHeight = 24.sp, color = cs.error) }
            }
        }
        found?.let { list ->
            if (list.isEmpty()) {
                item { NoticeCard(t("I couldn't find medicines with times in this photo. Try a sharper photo in good light, or add them by hand below."), t("OK")) { found = null } }
            } else {
                group(t("Found {0} medicines. Please check them.", list.size)) {
                    list.forEach { m ->
                        Row(Modifier.fillMaxWidth().clickable { if (m.id in keep) keep.remove(m.id) else keep.add(m.id) }.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(m.id in keep, { c -> if (c) keep.add(m.id) else keep.remove(m.id) })
                            Column(Modifier.weight(1f)) {
                                Text(m.label, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
                                Text(m.times.joinToString("  ") { it.format(HHMM) }, fontSize = 18.sp, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                    Text(t("Compare with the paper before saving. Untick anything that's wrong and add it by hand."),
                        fontSize = 16.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { found = null }, modifier = Modifier.weight(1f).height(54.dp)) { Text(t("Cancel"), fontSize = 17.sp) }
                        Button(enabled = keep.isNotEmpty(), modifier = Modifier.weight(1f).height(54.dp), onClick = {
                            val chosen = list.filter { it.id in keep }
                            CareStore.update { it.copy(medicines = it.medicines + chosen) }
                            CareScheduler.rescheduleAll(ctx)
                            found = null
                        }) { Text(t("Add {0}", keep.size), fontSize = 17.sp) }
                    }
                }
            }
        }
        care.medicines.forEach { m ->
            group {
                Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.label, fontSize = 21.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
                        Text(m.times.joinToString("  ") { it.format(HHMM) }, fontSize = 18.sp, color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        CareScheduler.forgetMedicine(ctx, m)
                        CareStore.update { d -> d.copy(medicines = d.medicines.filter { it.id != m.id }) }
                    }) { Icon(Icons.Rounded.Delete, t("Remove {0}", m.name), tint = cs.onSurfaceVariant) }
                }
            }
        }
        group("Add a medicine") {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(t("Name, for example Aspirin")) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 19.sp), singleLine = true)
                OutlinedTextField(dose, { dose = it }, Modifier.fillMaxWidth(), label = { Text(t("How much, for example 1 tablet")) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 19.sp), singleLine = true)
                Text(t("When"), fontSize = 17.sp, color = cs.onSurface)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    times.sorted().forEach { t ->
                        InputChip(selected = true, onClick = { times.remove(t) }, label = { Text(t.format(HHMM), fontSize = 17.sp) },
                            trailingIcon = { Icon(Icons.Rounded.Close, "Remove", Modifier.size(16.dp)) })
                    }
                    AssistChip(onClick = { pickTime { if (it !in times) times += it } }, label = { Text(t("Add a time"), fontSize = 16.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Add, null) })
                }
                Button(
                    enabled = name.isNotBlank() && times.isNotEmpty(),
                    onClick = {
                        val m = Medicine(System.currentTimeMillis(), name.trim(), dose.trim(), times.sorted())
                        CareStore.update { it.copy(medicines = it.medicines + m) }
                        CareScheduler.rescheduleAll(ctx)
                        name = ""; dose = ""; times.clear()
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) { Text(t("Save medicine"), fontSize = 18.sp) }
            }
        }
        footnote("At each time the island and a notification remind you, and the phone reads it out. If it isn't marked as taken within 30 minutes, you're reminded again and, if you turned it on, your family gets a text.")
    }
}

@Composable
fun FamilyScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val care by CareStore.data.collectAsState()
    val cs = MaterialTheme.colorScheme
    val tick = LocalResumeTick.current
    var smsAsked by remember { mutableIntStateOf(0) }
    val canSms = remember(tick, smsAsked) { FamilyAlert.canSend(ctx) }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { smsAsked++ }
    var userName by remember { mutableStateOf(care.userName) }
    var cName by remember { mutableStateOf("") }
    var cPhone by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }

    OneUiScreen(title = "Family & alerts", onBack = back) {
        group("Your name") {
            Column(Modifier.padding(20.dp)) {
                OutlinedTextField(userName, { userName = it; CareStore.update { d -> d.copy(userName = it.trim()) } },
                    Modifier.fillMaxWidth(), label = { Text(t("Used in greetings and messages to family")) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 19.sp), singleLine = true)
            }
        }
        group("Family") {
            care.family.forEachIndexed { i, c ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 20.sp, color = cs.onSurface)
                        Text(c.phone, fontSize = 16.sp, color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = { CareStore.update { d -> d.copy(family = d.family - c) } }) {
                        Icon(Icons.Rounded.Delete, t("Remove {0}", c.name), tint = cs.onSurfaceVariant)
                    }
                }
            }
            if (care.family.size < 3) {
                if (care.family.isNotEmpty()) RowDivider()
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(cName, { cName = it }, Modifier.fillMaxWidth(), label = { Text(t("Name, for example Peter")) },
                        textStyle = LocalTextStyle.current.copy(fontSize = 19.sp), singleLine = true)
                    OutlinedTextField(cPhone, { cPhone = it }, Modifier.fillMaxWidth(), label = { Text(t("Phone number")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        textStyle = LocalTextStyle.current.copy(fontSize = 19.sp), singleLine = true)
                    Button(
                        enabled = cName.isNotBlank() && cPhone.count { it.isDigit() } >= 6,
                        onClick = {
                            CareStore.update { it.copy(family = it.family + FamilyContact(cName.trim(), cPhone.trim())) }
                            cName = ""; cPhone = ""
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(t("Add family member"), fontSize = 17.sp) }
                }
            }
        }
        group("When to tell them") {
            SwitchRow("A medicine is missed", "If it isn't marked as taken within 30 minutes", care.alertMissedDose) { on ->
                CareStore.update { it.copy(alertMissedDose = on) }
            }
            RowDivider()
            SwitchRow("The day starts unusually late", "If the phone isn't used by the usual time", care.alertRoutine) { on ->
                CareStore.update { it.copy(alertRoutine = on) }
            }
            RowDivider()
            SliderRow(
                "Wait before telling them", if (care.routineGraceMin % 60 != 0) t("{0} h {1} min", care.routineGraceMin / 60, care.routineGraceMin % 60) else t("{0} h", care.routineGraceMin / 60),
                care.routineGraceMin.toFloat(), 60f..240f, 5,
            ) { v -> CareStore.update { it.copy(routineGraceMin = ((v / 30).toInt() * 30).coerceIn(60, 240)) } }
            InfoText(CareStore.usualFirstUse()?.let { t("Usually the phone is first used around {0}.", LocalTime.of(it / 60, it % 60).format(HHMM)) }
                ?: "The app needs about 5 days to learn when the day usually starts.")
            RowDivider()
            SwitchRow("Read reminders out loud", null, care.speak) { on -> CareStore.update { it.copy(speak = on) } }
        }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                if (!canSms) {
                    NoticeCard("Allow text messages so the app can tell your family. Messages go only to the people above.", "Allow text messages") {
                        smsLauncher.launch(Manifest.permission.SEND_SMS)
                    }
                } else if (care.family.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            val n = FamilyAlert.send(ctx, t("Universe Island test: this is how alerts about {0} will look.", care.userName.ifBlank { t("your family member") }), t("Test message"))
                            testResult = if (n > 0) t("Test sent to {0}.", n) else t("Couldn't send the test.")
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(t("Send a test message"), fontSize = 17.sp) }
                    testResult?.let { Text(t(it), fontSize = 15.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                }
            }
        }
        footnote("Messages are normal text messages from this phone, so your usual SMS charges apply. Nothing is sent anywhere else.")
    }
}

// ============================================================================
// Standard mode: the on-device assistant
// ============================================================================

@Composable
fun AssistantScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val tick = LocalResumeTick.current
    val ai by OnDeviceAi.state.collectAsState()
    val bytes by OnDeviceAi.progress.collectAsState()
    val digest by Digest.items.collectAsState()
    val reminders by Reminders.list.collectAsState()
    val places by Reminders.places.collectAsState()
    var summary by remember { mutableStateOf<String?>(null) }
    var summarizing by remember { mutableStateOf(false) }
    var replies by remember { mutableStateOf(AssistantPrefs.smartReplies) }
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var locAsked by remember { mutableIntStateOf(0) }
    val hasLoc = remember(tick, locAsked) { Reminders.hasLocation(ctx) }
    val hasBgLoc = remember(tick, locAsked) { Reminders.hasBackgroundLocation(ctx) }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { locAsked++ }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { locAsked++ }

    fun addReminder(text: String) {
        if (text.isBlank()) return
        scope.launch {
            message = when (val r = ReminderParser.parse(text)) {
                is ReminderParser.Result.Ok -> Reminders.add(ctx, r.reminder) ?: run { input = ""; t("Got it: {0}, {1}.", r.reminder.text, r.reminder.describe()) }
                is ReminderParser.Result.NotUnderstood -> t("I didn't catch when.") + " " + t(r.hint)
            }
        }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res -> spoken(res)?.let { input = it; addReminder(it) } }
    LaunchedEffect(Unit) { OnDeviceAi.refresh() }

    OneUiScreen(title = "Assistant", subtitle = "Runs on your phone", onBack = back) {
        group("On-device AI") {
            Column(Modifier.padding(20.dp)) {
                Text(t(ai.label), fontSize = 16.sp, color = cs.onSurface)
                if (ai == OnDeviceAi.State.DOWNLOADABLE) {
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { OnDeviceAi.download(scope) }) { Text(t("Download Gemini Nano")) }
                }
                if (ai == OnDeviceAi.State.DOWNLOADING) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    bytes?.let { Text(t("{0} MB so far", it / 1_000_000), fontSize = 15.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
        }
        group("Catch me up") {
            Column(Modifier.padding(20.dp)) {
                Text(
                    if (digest.isEmpty()) "New notifications will be collected here while the app runs. They stay in memory and are never saved."
                    else t("{0} new notifications since your last catch-up.", Digest.unread().size),
                    fontSize = 15.sp, color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    enabled = !summarizing && Digest.unread().isNotEmpty(),
                    onClick = { summarizing = true; scope.launch { summary = Digest.summary(); summarizing = false } },
                ) { Text(if (summarizing) "Summarizing…" else "Summarize") }
                summary?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(t(it), fontSize = 16.sp, lineHeight = 23.sp, color = cs.onSurface)
                }
            }
        }
        group {
            SwitchRow("Reply suggestions", "Short replies appear in the island under new messages. Tap one to send it.", replies) { on ->
                replies = on; AssistantPrefs.smartReplies = on
            }
        }
        item { ReminderPermissionCards() }
        group("Reminders") {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(t("Call mum when I leave work")) }, singleLine = true)
                    IconButton(onClick = { runCatching { speech.launch(speechIntent("What should I remind you about?")) } }) {
                        Icon(Icons.Rounded.Mic, "Say it", tint = cs.primary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(enabled = input.isNotBlank(), onClick = { addReminder(input) }) { Text(t("Add reminder")) }
                message?.let { Text(t(it), fontSize = 15.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)) }
                if (message == null) Text(t(ReminderParser.HINT), fontSize = 15.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            }
            reminders.forEach { r ->
                RowDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.text, fontSize = 16.sp, color = cs.onSurface)
                        Text(r.describe().replaceFirstChar { it.uppercase() }, fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = { Reminders.remove(ctx, r.id) }) { Icon(Icons.Rounded.Close, "Delete reminder", tint = cs.onSurfaceVariant) }
                }
            }
        }
        group("Places") {
            Places.NAMES.forEachIndexed { i, n ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Places.title(n), fontSize = 16.sp, color = cs.onSurface)
                        Text(if (places.containsKey(n)) "Saved" else "Not set", fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        if (!hasLoc) locLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        else scope.launch { message = if (Reminders.saveHere(ctx, n)) t("{0} saved.", t(Places.title(n))) else "Couldn't get your location. Is location on?" }
                    }) { Text(t("I'm here")) }
                }
            }
            if (hasLoc && !hasBgLoc) {
                InfoText("For \"when I leave\" and \"when I get to\" reminders, allow location \"All the time\". Android only uses it to notice when you cross the edge of a saved place.")
                TextButton(onClick = { bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)) {
                    Text(t("Allow all the time"))
                }
            }
        }
        if (ai == OnDeviceAi.State.READY) {
            group("Ask") {
                Column(Modifier.padding(20.dp)) {
                    OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), placeholder = { Text(t("Ask anything. It's answered on the phone")) })
                    Spacer(Modifier.height(8.dp))
                    Button(enabled = question.isNotBlank(), onClick = {
                        answer = "…"
                        scope.launch { answer = OnDeviceAi.ask(question) ?: "No answer this time. Try asking again." }
                    }) { Text(t("Ask")) }
                    answer?.let { Text(t(it), fontSize = 16.sp, lineHeight = 23.sp, color = cs.onSurface, modifier = Modifier.padding(top = 12.dp)) }
                }
            }
        }
        footnote("Summaries, reply suggestions and reminders are worked out on this phone. Reminders and places are saved only on this phone.")
    }
}

/**
 * The island's main on/off switch, for the Student and Simple home screens (Standard has it on
 * its own home). [large] gives bigger text and a taller row for Simple mode. If setup isn't
 * finished, switching on opens the permissions screen instead.
 */
@Composable
internal fun IslandPowerCard(large: Boolean, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val app = com.galaxyisland.IslandApp.instance
    val tick = LocalResumeTick.current
    val perms = remember(tick) { PermissionState.read(ctx) }
    val config by app.settings.config.collectAsState()
    val cs = MaterialTheme.colorScheme
    val on = config.enabled && perms.canRun
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface)
            .clickable { if (perms.canRun) app.settings.update { it.copy(enabled = !config.enabled) } else go(Screen.PERMISSIONS) }
            .padding(horizontal = 20.dp, vertical = if (large) 20.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(Icons.Rounded.AutoAwesome, if (on) Color(0xFF3E91FF) else Color(0xFF8E8E93))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t("Island"), fontSize = if (large) 21.sp else 17.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
            Text(
                when {
                    !perms.canRun -> t("Finish setup to turn it on")
                    on -> t("On · shown around the camera")
                    else -> t("Off · nothing is shown")
                },
                fontSize = if (large) 17.sp else 15.sp, lineHeight = if (large) 23.sp else 21.sp, color = cs.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = on,
            onCheckedChange = { v -> if (perms.canRun) app.settings.update { it.copy(enabled = v) } else go(Screen.PERMISSIONS) },
            modifier = if (large) Modifier.graphicsLayer { scaleX = 1.25f; scaleY = 1.25f } else Modifier,
        )
    }
}

/**
 * "Seeing messages twice?": apps whose notifications still pop up on their own while the
 * island shows them. One tap opens the exact setting where Pop-up is turned off. Shows
 * nothing when there's nothing to fix.
 */
@Composable
internal fun DoublePopupCard() {
    val ctx = LocalContext.current
    val all by com.galaxyisland.core.PopupTracker.channels.collectAsState()
    val list = com.galaxyisland.core.PopupTracker.visible(all)
    if (list.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).padding(vertical = 16.dp)) {
        Text(t("Seeing messages twice?"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            t("These apps also show their own pop-up at the top of the screen. Tap one and turn off \"Pop-up\" (or \"Show as pop-up\"). The message still shows on the island, with sound."),
            fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(6.dp))
        list.take(6).forEach { c ->
            Row(
                Modifier.fillMaxWidth().clickable { com.galaxyisland.core.PopupTracker.openSettings(ctx, c) }.padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = remember(c.pkg) {
                    runCatching { ctx.packageManager.getApplicationIcon(c.pkg) }.getOrNull()?.let { d ->
                        val b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                        val cv = android.graphics.Canvas(b); d.setBounds(0, 0, 96, 96); d.draw(cv); b.asImageBitmap()
                    }
                }
                if (icon != null) androidx.compose.foundation.Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                else IconBadge(Icons.Rounded.Notifications, Color(0xFF8E8E93))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.appLabel, fontSize = 17.sp, color = cs.onSurface)
                    if (c.channelName.isNotBlank()) Text(c.channelName, fontSize = 14.sp, color = cs.onSurfaceVariant)
                }
                Text(t("Fix"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cs.primary)
                IconButton(onClick = { com.galaxyisland.core.PopupTracker.ignore(c) }) {
                    Icon(Icons.Rounded.Close, t("Keep it this way"), tint = cs.onSurfaceVariant)
                }
            }
        }
    }
}
