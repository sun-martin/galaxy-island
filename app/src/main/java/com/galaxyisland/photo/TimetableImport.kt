package com.galaxyisland.photo

import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.i18n.I18n
import com.galaxyisland.student.Lesson
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Turns a photo of a school timetable into lessons. With Gemini Nano on the phone the table is
 * read by the AI; otherwise a built-in reader finds the day names and lays the cells out by
 * where they sit in the photo. The student always checks the result before it is saved.
 */
object TimetableImport {

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").trim().trim('.', ':', ',', ';', ' ')

    /** Day names and abbreviations in the app language first, then English and the other app languages. */
    private val dayWords: Map<String, DayOfWeek> by lazy {
        val m = LinkedHashMap<String, DayOfWeek>()
        val codes = listOf(I18n.code, "en") + I18n.LANGS.map { it.code }
        for (code in codes.distinct()) {
            val loc = Locale.forLanguageTag(if (code == "sr") "sr-Latn" else code)
            for (d in DayOfWeek.entries) {
                for (style in listOf(TextStyle.FULL, TextStyle.FULL_STANDALONE, TextStyle.SHORT, TextStyle.SHORT_STANDALONE)) {
                    val w = norm(d.getDisplayName(style, loc))
                    if (w.length >= 2) m.putIfAbsent(w, d)
                }
            }
        }
        // Two-letter school abbreviations (Slovak/Czech, German, Romance).
        listOf(
            "po" to DayOfWeek.MONDAY, "ut" to DayOfWeek.TUESDAY, "ut" to DayOfWeek.TUESDAY, "st" to DayOfWeek.WEDNESDAY,
            "cs" to DayOfWeek.THURSDAY, "stv" to DayOfWeek.THURSDAY, "pi" to DayOfWeek.FRIDAY, "pa" to DayOfWeek.FRIDAY,
            "mo" to DayOfWeek.MONDAY, "di" to DayOfWeek.TUESDAY, "mi" to DayOfWeek.WEDNESDAY, "do" to DayOfWeek.THURSDAY,
            "fr" to DayOfWeek.FRIDAY, "lu" to DayOfWeek.MONDAY, "ma" to DayOfWeek.TUESDAY, "me" to DayOfWeek.WEDNESDAY,
            "je" to DayOfWeek.THURSDAY, "ve" to DayOfWeek.FRIDAY, "mon" to DayOfWeek.MONDAY, "tue" to DayOfWeek.TUESDAY,
            "wed" to DayOfWeek.WEDNESDAY, "thu" to DayOfWeek.THURSDAY, "fri" to DayOfWeek.FRIDAY,
        ).forEach { (w, d) -> m.putIfAbsent(w, d) }
        m
    }

    fun dayOf(text: String): DayOfWeek? = dayWords[norm(text)]

    private val TIME = Regex("(\\d{1,2})[:.](\\d{2})")
    private val SLOT_NO = Regex("^(\\d{1,2})\\s*\\.?$")

    private fun times(text: String): List<LocalTime> = TIME.findAll(text).mapNotNull {
        val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt()
        if (h in 6..20 && m in 0..59) LocalTime.of(h, m) else null
    }.toList()

    /** Usual slot times when the photo has only lesson numbers: 8:00, 8:55, 9:50… (45 min + breaks). */
    private fun defaultSlot(n: Int): Pair<LocalTime, LocalTime> {
        val start = LocalTime.of(8, 0).plusMinutes(55L * (n - 1).coerceAtLeast(0) + if (n >= 3) 10 else 0)
        return start to start.plusMinutes(45)
    }

    suspend fun parse(lines: List<TextLine>): List<Lesson> {
        if (lines.isEmpty()) return emptyList()
        if (OnDeviceAi.ready) ai(lines).takeIf { it.isNotEmpty() }?.let { return it }
        return geometric(lines)
    }

    // ---- with Gemini Nano ----

    private suspend fun ai(lines: List<TextLine>): List<Lesson> {
        val prompt = buildString {
            appendLine("This is the text of a photographed school timetable, row by row, cells separated by \" | \".")
            appendLine("List every lesson, one per line, exactly as: DAY|START|END|SUBJECT|ROOM")
            appendLine("DAY is MON, TUE, WED, THU, FRI, SAT or SUN. START and END are 24-hour HH:MM. If the table only numbers the lessons, use 08:00-08:45, 08:55-09:40, 10:00-10:45, 10:55-11:40, 11:50-12:35, 12:45-13:30, 13:40-14:25, 14:35-15:20 for lessons 1 to 8.")
            appendLine("ROOM may be empty. Keep subject names as written. Output nothing else.")
            appendLine()
            append(PhotoText.table(lines))
        }
        val out = OnDeviceAi.ask(prompt, 45_000) ?: return emptyList()
        val days = mapOf("MON" to DayOfWeek.MONDAY, "TUE" to DayOfWeek.TUESDAY, "WED" to DayOfWeek.WEDNESDAY, "THU" to DayOfWeek.THURSDAY,
            "FRI" to DayOfWeek.FRIDAY, "SAT" to DayOfWeek.SATURDAY, "SUN" to DayOfWeek.SUNDAY)
        var id = System.currentTimeMillis()
        return out.lines().mapNotNull { line ->
            val p = line.split('|').map { it.trim() }
            if (p.size < 4) return@mapNotNull null
            val day = days[p[0].uppercase(Locale.ROOT).take(3)] ?: return@mapNotNull null
            val s = times(p[1]).firstOrNull() ?: return@mapNotNull null
            val e = times(p[2]).firstOrNull()?.takeIf { it.isAfter(s) } ?: s.plusMinutes(45)
            val subject = p[3].takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Lesson(id++, day, s, e, subject, p.getOrNull(4).orEmpty())
        }.distinctBy { Triple(it.day, it.start, it.subject) }
    }

    // ---- built in: lay the table out from where the text sits ----

    private val ROOM = Regex("^(?:[A-Za-z]{0,3}[\\s.-]?\\d{1,3}[a-zA-Z]?|[A-Z]{1,3}\\d?)$")

    private fun geometric(lines: List<TextLine>): List<Lesson> {
        val dayLabels = lines.mapNotNull { l -> dayOf(l.text)?.let { l to it } }
            .groupBy { it.second }.map { (_, v) -> v.minByOrNull { it.first.box.left + it.first.box.top }!! }
        if (dayLabels.size < 2) return emptyList()
        val xs = dayLabels.map { it.first.cx }; val ys = dayLabels.map { it.first.cy }
        val daysInColumn = (ys.max() - ys.min()) > (xs.max() - xs.min()) // days listed down the left side
        val labelSet = dayLabels.map { it.first }.toSet()
        val others = lines.filter { it !in labelSet }

        // Slot headers: lesson numbers or times running along the other axis.
        val firstDayEdge = if (daysInColumn) dayLabels.minOf { it.first.box.top } else dayLabels.minOf { it.first.box.left }
        val headers = others.filter { l ->
            val before = if (daysInColumn) l.box.bottom <= firstDayEdge + 4 else l.box.right <= firstDayEdge + 4
            before && (times(l.text).isNotEmpty() || SLOT_NO.matches(l.text.trim()))
        }
        val cells = others.filter { it !in headers && !SLOT_NO.matches(it.text.trim()) && times(it.text).isEmpty() }

        val sortedDays = dayLabels.sortedBy { if (daysInColumn) it.first.cy else it.first.cx }
        var id = System.currentTimeMillis()
        val lessons = mutableListOf<Lesson>()
        sortedDays.forEachIndexed { i, (label, day) ->
            // The band of this day reaches halfway to its neighbours.
            val pos = { l: TextLine -> if (daysInColumn) l.cy else l.cx }
            val prev = sortedDays.getOrNull(i - 1)?.first?.let(pos)
            val next = sortedDays.getOrNull(i + 1)?.first?.let(pos)
            val me = pos(label)
            val lo = prev?.let { (it + me) / 2 } ?: (me - (next?.let { it - me } ?: 200f) / 2)
            val hi = next?.let { (it + me) / 2 } ?: (me + (prev?.let { me - it } ?: 200f) / 2)
            val mine = cells.filter { val p = pos(it); p >= lo && p < hi }
                .filter { if (daysInColumn) it.box.left >= label.box.right - 4 else it.box.top >= label.box.bottom - 4 }
                .sortedBy { if (daysInColumn) it.cx else it.cy }
            // Cells that sit at the same slot (subject + room on two lines) belong together.
            val slots = mutableListOf<MutableList<TextLine>>()
            for (c in mine) {
                val last = slots.lastOrNull()?.last()
                val along = { l: TextLine -> if (daysInColumn) l.cx else l.cy }
                val size = if (daysInColumn) c.box.width() / 2f else c.box.height().toFloat()
                if (last != null && abs(along(last) - along(c)) < size.coerceAtLeast(20f)) slots.last() += c else slots += mutableListOf(c)
            }
            slots.forEachIndexed { n, slot ->
                val along = slot.map { if (daysInColumn) it.cx else it.cy }.average().toFloat()
                val header = headers.minByOrNull { abs((if (daysInColumn) it.cx else it.cy) - along) }
                val (start, end) = header?.let { h ->
                    val ts = times(h.text)
                    when {
                        ts.size >= 2 -> ts[0] to ts[1]
                        ts.size == 1 -> ts[0] to ts[0].plusMinutes(45)
                        else -> defaultSlot(SLOT_NO.find(h.text.trim())?.groupValues?.get(1)?.toInt() ?: (n + 1))
                    }
                } ?: defaultSlot(n + 1)
                val parts = slot.map { it.text.trim() }
                val room = parts.drop(1).firstOrNull { ROOM.matches(it) }
                    ?: parts.first().split(' ').lastOrNull()?.takeIf { parts.first().contains(' ') && ROOM.matches(it) && it.any(Char::isDigit) }
                val subject = parts.filter { it != room }.joinToString(" ").removeSuffix(room?.let { " $it" } ?: "").trim()
                if (subject.length >= 2 && subject.any { it.isLetter() }) lessons += Lesson(id++, day, start, end, subject, room.orEmpty())
            }
        }
        return lessons
    }
}
