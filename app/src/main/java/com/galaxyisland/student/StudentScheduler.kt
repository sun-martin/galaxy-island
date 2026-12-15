package com.galaxyisland.student

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.galaxyisland.IslandApp
import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.i18n.t
import com.galaxyisland.mode.ModeStore
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.settings.Feature
import com.galaxyisland.util.Notify
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Student mode alarms:
 *  - a few minutes before each lesson the island shows what's next and where;
 *  - in the evening and in the morning, a reminder of homework and tests due.
 */
object StudentScheduler {
    const val ACTION_LESSON = "com.universeisland.student.LESSON"
    const val ACTION_DIGEST = "com.universeisland.student.DIGEST"
    private val HM = DateTimeFormatter.ofPattern("H:mm")

    fun rescheduleAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx, ACTION_LESSON))
        am.cancel(pi(ctx, ACTION_DIGEST))
        if (!ModeStore.isStudent) return
        scheduleLesson(ctx)
        scheduleDigest(ctx)
    }

    private fun scheduleLesson(ctx: Context) {
        val d = StudentStore.current
        if (d.lessonHeadsUpMin <= 0) return
        val now = LocalDateTime.now()
        // Next lesson whose heads-up time is still ahead.
        var probe = now
        repeat(60) {
            val (l, at) = StudentStore.nextLesson(probe) ?: return
            val fire = at.minusMinutes(d.lessonHeadsUpMin.toLong())
            if (fire.isAfter(now)) {
                exact(ctx, fire.ms(), ACTION_LESSON, l.id)
                return
            }
            probe = at
        }
    }

    private fun scheduleDigest(ctx: Context) {
        val now = LocalDateTime.now()
        val evening = now.toLocalDate().atTime(StudentStore.current.eveningHour, 0)
        val morning = now.toLocalDate().atTime(7, 0)
        val next = listOf(morning, evening, morning.plusDays(1)).first { it.isAfter(now) }
        exact(ctx, next.ms(), ACTION_DIGEST, 0)
    }

    private fun pi(ctx: Context, action: String, lessonId: Long = 0): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, action.hashCode(),
            Intent(ctx, StudentReceiver::class.java).setAction(action).putExtra("lesson", lessonId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun exact(ctx: Context, atMs: Long, action: String, lessonId: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val p = pi(ctx, action, lessonId)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, p)
        } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, p)
    }

    private fun LocalDateTime.ms() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun onLesson(ctx: Context, lessonId: Long) {
        scheduleLesson(ctx)
        val l = StudentStore.current.lessons.firstOrNull { it.id == lessonId } ?: return
        val due = StudentStore.openTasks().firstOrNull { it.subject.equals(l.subject, true) && it.due == LocalDate.now() }
        val sub = buildString {
            append(l.start.format(HM))
            if (l.room.isNotBlank()) append(" · ").append(t("Room {0}", l.room))
            if (due != null) append(" · ").append(if (due.type == TaskType.TEST) t("Test today") else t("Homework due"))
        }
        IslandApp.instance.hub.flash(
            StatusAlert(StatusKind.INFO, t("Next: {0}", l.subject), sub, feature = Feature.NOTIFICATIONS,
                key = "status:lesson", contentIntent = Notify.openApp(ctx, "student", 51)),
            15_000,
        )
    }

    fun onDigest(ctx: Context) {
        scheduleDigest(ctx)
        val today = LocalDate.now()
        val morning = LocalDateTime.now().hour < 12
        val day = if (morning) today else today.plusDays(1)
        // An early heads-up three days before a test, with the evening digest.
        if (!morning) {
            val soon = StudentStore.openTasks().filter { it.type == TaskType.TEST && it.due == today.plusDays(3) }
            if (soon.isNotEmpty()) {
                Notify.post(ctx, 55_000 + today.dayOfYear, Notify.CH_SCHOOL,
                    t("Test in 3 days: {0}", soon.joinToString { it.subject }),
                    t("A good time to start revising. Help me learn can make you flip cards from your notes."),
                    Notify.openApp(ctx, "student", 56))
            }
        }
        val items = StudentStore.openTasks().filter { it.due == day }
        if (items.isEmpty()) return
        val tests = items.filter { it.type == TaskType.TEST }
        val title = when {
            tests.isNotEmpty() && morning -> t("Test today: {0}", tests.joinToString { it.subject })
            tests.isNotEmpty() -> t("Test tomorrow: {0}", tests.joinToString { it.subject })
            morning -> t("Homework due today")
            else -> t("Homework due tomorrow")
        }
        val text = items.joinToString("\n") { "${it.subject}: ${it.title.ifBlank { if (it.type == TaskType.TEST) t("Test") else t("Homework") }}" }
        Notify.post(ctx, 52_000 + day.dayOfYear, Notify.CH_SCHOOL, title, text, Notify.openApp(ctx, "student", 53))
        IslandApp.instance.hub.flash(
            StatusAlert(StatusKind.INFO, title, items.first().title.ifBlank { items.first().subject }, feature = Feature.NOTIFICATIONS,
                key = "status:school", contentIntent = Notify.openApp(ctx, "student", 54)),
            12_000,
        )
    }
}

class StudentReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            StudentScheduler.ACTION_LESSON -> StudentScheduler.onLesson(ctx, intent.getLongExtra("lesson", 0))
            StudentScheduler.ACTION_DIGEST -> StudentScheduler.onDigest(ctx)
        }
    }
}

/** Study helper: lessons, notes and quizzes. Uses Gemini Nano on the phone when it's available. */
object StudyHelper {
    enum class Kind(val label: String) {
        SUMMARY("Summarize"),
        LESSON("Teach me"),
        NOTES("Make notes"),
        QUIZ("Quiz me"),
        PLAN("Study plan"),
    }

    private fun language(): String = com.galaxyisland.i18n.I18n.languageName()

    suspend fun run(kind: Kind, subject: String, topic: String, allNotes: String, testDate: LocalDate?): String {
        // Gemini Nano reads about 4,000 tokens, so very long photo text is cut.
        val notes = allNotes.take(6000)
        val lang = language()
        val about = listOf(subject, topic).filter { it.isNotBlank() }.joinToString(": ")
        if (OnDeviceAi.ready) {
            val tone = " Write for a student aged 10 to 15: friendly and encouraging, simple words, short sentences, a couple of fitting emojis are fine."
            val prompt = tone + " " + when (kind) {
                Kind.SUMMARY -> "Summarize this lecture for a secondary-school student in $lang" +
                    (if (about.isNotBlank()) " (topic: \"$about\")" else "") +
                    ": a one-sentence overview, then 5 to 8 short bullet points with the main ideas, terms and definitions. " +
                    "The text was read from photos, so ignore obvious reading errors." +
                    (if (notes.isNotBlank()) "\n$notes" else "")
                Kind.LESSON -> "You are a patient teacher for a secondary-school student. Write a short lesson in $lang about \"$about\": " +
                    "a simple explanation (max 6 sentences), one worked example, and 3 practice questions with answers at the end." +
                    (if (notes.isNotBlank()) " Base it on these class notes:\n$notes" else "")
                Kind.NOTES -> "Write clear study notes in $lang about \"$about\" for a student: 5 to 8 short bullet points with the key facts and terms." +
                    (if (notes.isNotBlank()) " Use only these class notes:\n$notes" else "")
                Kind.QUIZ -> "Write a quiz in $lang about \"$about\" for a student: 6 short questions, one per line, each followed on the next line by its short answer starting with \"→\". No numbering, no other text." +
                    (if (notes.isNotBlank()) " Use these class notes:\n$notes" else "")
                Kind.PLAN -> {
                    val days = testDate?.let { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), it).coerceAtLeast(1) } ?: 5
                    "Make a realistic study plan in $lang for a test on \"$about\" in $days days. One line per day, 20–40 minutes each, " +
                        "and finish with a short revision the day before." + (if (notes.isNotBlank()) " Topics from the notes:\n$notes" else "")
                }
            }
            OnDeviceAi.ask(prompt, 40_000)?.let { return it }
        }
        return offline(kind, about, notes, testDate)
    }

    /** Without on-device AI: work only from the student's own notes. */
    private fun offline(kind: Kind, about: String, notes: String, testDate: LocalDate?): String {
        val sentences = notes.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.split(' ').size >= 4 }
        return when (kind) {
            Kind.QUIZ -> {
                if (sentences.isEmpty()) return t("Paste your notes and I'll turn them into fill-in-the-gap questions.")
                sentences.take(8).mapIndexedNotNull { i, s ->
                    val word = s.split(Regex("[\\s,;:()]+")).filter { it.length >= 5 }.maxByOrNull { it.length } ?: return@mapIndexedNotNull null
                    "${i + 1}. " + s.replaceFirst(word, "_____") + "\n→ " + word.trim('.', '!', '?')
                }.joinToString("\n\n")
            }
            Kind.NOTES, Kind.SUMMARY -> {
                if (sentences.isEmpty()) return t("Paste your notes and I'll pick out the key points.")
                sentences.sortedByDescending { it.length }.take(6).sortedBy { sentences.indexOf(it) }.joinToString("\n") { "• $it" }
            }
            Kind.PLAN -> {
                val days = testDate?.let { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), it).toInt().coerceIn(1, 14) } ?: 5
                val f = DateTimeFormatter.ofPattern("EEE d.M.")
                (0 until days).joinToString("\n") { i ->
                    val d = LocalDate.now().plusDays(i.toLong())
                    val what = when {
                        i == days - 1 -> t("Quick revision of everything, then rest")
                        i == 0 -> t("Read through your notes and mark what you don't understand")
                        i % 2 == 1 -> t("Learn one part properly (30 min)")
                        else -> t("Test yourself without notes (20 min)")
                    }
                    "${d.format(f)}: $what"
                }
            }
            Kind.LESSON -> t("Lessons need the on-device AI (Gemini Nano), which this phone doesn't have. Try \"Make notes\" or \"Quiz me\" with your own notes.")
        }
    }
}
