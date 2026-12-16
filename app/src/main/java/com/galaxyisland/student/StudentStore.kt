package com.galaxyisland.student

import android.content.Context
import com.galaxyisland.care.objects
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class Lesson(val id: Long, val day: DayOfWeek, val start: LocalTime, val end: LocalTime, val subject: String, val room: String = "")

enum class TaskType { HOMEWORK, TEST }

data class SchoolTask(val id: Long, val subject: String, val title: String, val type: TaskType, val due: LocalDate, val done: Boolean = false)

data class Grade(val id: Long, val subject: String, val value: Double, val weight: Int = 1, val date: LocalDate = LocalDate.now())

data class StudentData(
    val lessons: List<Lesson> = emptyList(),
    val tasks: List<SchoolTask> = emptyList(),
    val grades: List<Grade> = emptyList(),
    /** Show the next lesson in the island this many minutes before it starts (0 = off). */
    val lessonHeadsUpMin: Int = 5,
    /** Evening reminder hour for things due tomorrow. */
    val eveningHour: Int = 18,
    /** True where 1 is the best grade (Slovakia, Czechia, Germany…); false where higher is better. */
    val lowIsBest: Boolean = true,
    /** Days in a row with some learning done (homework ticked, study help used, quiz finished). */
    val streak: Int = 0,
    val streakDay: LocalDate? = null,
)

object StudentStore {
    private const val PREFS = "student"
    private val _data = MutableStateFlow(StudentData())
    val data: StateFlow<StudentData> = _data.asStateFlow()
    private lateinit var appCtx: Context
    val current get() = _data.value

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        _data.value = load()
    }

    fun update(transform: (StudentData) -> StudentData) {
        val next = transform(_data.value)
        _data.value = next
        save(next)
    }

    fun subjects(): List<String> =
        (current.lessons.map { it.subject } + current.tasks.map { it.subject } + current.grades.map { it.subject })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()

    fun lessonsOn(day: DayOfWeek) = current.lessons.filter { it.day == day }.sortedBy { it.start }

    /** The lesson running now, or null. */
    fun currentLesson(now: LocalDateTime = LocalDateTime.now()): Lesson? =
        lessonsOn(now.dayOfWeek).firstOrNull { !now.toLocalTime().isBefore(it.start) && now.toLocalTime().isBefore(it.end) }

    /** The next lesson that hasn't started, looking up to a week ahead. */
    fun nextLesson(now: LocalDateTime = LocalDateTime.now()): Pair<Lesson, LocalDateTime>? {
        for (d in 0..7) {
            val date = now.toLocalDate().plusDays(d.toLong())
            val l = lessonsOn(date.dayOfWeek).firstOrNull { date.atTime(it.start).isAfter(now) }
            if (l != null) return l to date.atTime(l.start)
        }
        return null
    }

    /** Counts today towards the streak. Returns true the first time it's called on a new day. */
    fun markProgress(today: LocalDate = LocalDate.now()): Boolean {
        val d = current
        if (d.streakDay == today) return false
        val next = if (d.streakDay == today.minusDays(1)) d.streak + 1 else 1
        update { it.copy(streak = next, streakDay = today) }
        return true
    }

    /** The streak as it stands today (0 if the last learning day was before yesterday). */
    fun liveStreak(today: LocalDate = LocalDate.now()): Int {
        val d = current
        return if (d.streakDay == today || d.streakDay == today.minusDays(1)) d.streak else 0
    }

    fun openTasks() = current.tasks.filter { !it.done }.sortedWith(compareBy({ it.due }, { it.type != TaskType.TEST }))

    /** Weighted average per subject. */
    fun averages(): Map<String, Double> = current.grades.groupBy { it.subject }.mapValues { (_, g) ->
        g.sumOf { it.value * it.weight } / g.sumOf { it.weight }.coerceAtLeast(1)
    }

    /** The school data as JSON, so it can be moved into the Universe Student app. */
    fun exportJson(): String = JSONObject(appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", null) ?: "{}")
        .put("app", "universe-island").toString(2)

    // ---- persistence ----

    private fun load(): StudentData {
        val raw = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", null) ?: return StudentData()
        return runCatching {
            val o = JSONObject(raw)
            val d = StudentData()
            StudentData(
                lessons = o.optJSONArray("lessons").objects().map {
                    Lesson(it.getLong("id"), DayOfWeek.of(it.getInt("day")), LocalTime.parse(it.getString("start")),
                        LocalTime.parse(it.getString("end")), it.getString("subject"), it.optString("room"))
                },
                tasks = o.optJSONArray("tasks").objects().map {
                    SchoolTask(it.getLong("id"), it.getString("subject"), it.optString("title"), TaskType.valueOf(it.getString("type")),
                        LocalDate.parse(it.getString("due")), it.optBoolean("done"))
                },
                grades = o.optJSONArray("grades").objects().map {
                    Grade(it.getLong("id"), it.getString("subject"), it.getDouble("value"), it.optInt("weight", 1), LocalDate.parse(it.getString("date")))
                },
                lessonHeadsUpMin = o.optInt("headsUp", d.lessonHeadsUpMin),
                eveningHour = o.optInt("evening", d.eveningHour),
                lowIsBest = o.optBoolean("lowIsBest", d.lowIsBest),
                streak = o.optInt("streak", 0),
                streakDay = o.optString("streakDay").takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) },
            )
        }.getOrDefault(StudentData())
    }

    private fun save(d: StudentData) {
        val o = JSONObject()
            .put("lessons", JSONArray(d.lessons.map {
                JSONObject().put("id", it.id).put("day", it.day.value).put("start", it.start.toString()).put("end", it.end.toString())
                    .put("subject", it.subject).put("room", it.room)
            }))
            .put("tasks", JSONArray(d.tasks.map {
                JSONObject().put("id", it.id).put("subject", it.subject).put("title", it.title).put("type", it.type.name)
                    .put("due", it.due.toString()).put("done", it.done)
            }))
            .put("grades", JSONArray(d.grades.map {
                JSONObject().put("id", it.id).put("subject", it.subject).put("value", it.value).put("weight", it.weight).put("date", it.date.toString())
            }))
            .put("headsUp", d.lessonHeadsUpMin)
            .put("evening", d.eveningHour)
            .put("lowIsBest", d.lowIsBest)
            .put("streak", d.streak)
            .put("streakDay", d.streakDay?.toString() ?: "")
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("data", o.toString()).apply()
    }
}
