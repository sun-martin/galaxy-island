package com.universestudent.photo

import com.universestudent.ai.OnDeviceAi
import com.universestudent.i18n.I18n
import com.universestudent.student.SchoolTask
import com.universestudent.student.TaskType
import com.universestudent.ui.subjectCode
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Reads homework and tests from a screenshot or photo (EduPage, a class chat, the board…).
 * Each item gets a subject, what to do, a due date and whether it's a test. The student checks
 * everything before it's saved; [Draft.dateGuessed] marks items whose date wasn't found.
 */
object HomeworkImport {

    data class Draft(
        val id: Long,
        val subject: String,
        val title: String,
        val type: TaskType,
        val due: LocalDate,
        val dateGuessed: Boolean,
    ) {
        fun toTask() = SchoolTask(id, subject, title, type, due)
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    // ---- words that tell a test from homework ----

    private val TEST_WORDS = listOf(
        "test", "pisomk", "pisomn", "previerk", "skusan", "diktat", "kontroln", "exam", "quiz", "kviz", "zkouseni", "pisemk",
        "sprawdzian", "kartkowk", "klassenarbeit", "klausur", "verifica", "compito in classe", "examen", "controle", "interro",
        "lucrare", "provjer", "kontrolni", "ispit", "preverjanj", "kontrolna", "provim", "diagonism",
    )

    private fun typeOf(text: String): TaskType = if (TEST_WORDS.any { norm(text).contains(it) }) TaskType.TEST else TaskType.HOMEWORK

    // ---- dates ----

    private val DMY = Regex("(?<!\\d)(\\d{1,2})\\.\\s?(\\d{1,2})\\.(?:\\s?(\\d{4}|\\d{2})(?!\\d))?")
    private val ISO = Regex("(\\d{4})-(\\d{2})-(\\d{2})")
    private val SLASH = Regex("(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?(?![\\d/])")
    private val DAY_MONTH = Regex("(?<!\\d)(\\d{1,2})\\.?\\s+(\\p{L}{3,})")
    private val MONTH_DAY = Regex("(\\p{L}{3,})\\.?\\s+(\\d{1,2})(?!\\d)")

    private val TODAY_WORDS = listOf("today", "dnes", "heute", "dzis", "dzisiaj", "oggi", "azi", "aujourd", "hoy", "hoje", "inniu", "danas", "danes", "sot")
    private val TOMORROW_WORDS = listOf("tomorrow", "zajtra", "zitra", "morgen", "jutro", "domani", "maine", "demain", "manana", "amanha", "amarach", "sutra", "jutri", "neser")

    /** Full month names in the app languages (no accents), e.g. "december", "decembra", "listopad". */
    private val monthNames: List<Pair<String, Month>> by lazy {
        val codes = listOf(I18n.code, "en") + I18n.LANGS.map { it.code }
        codes.distinct().flatMap { code ->
            val loc = Locale.forLanguageTag(if (code == "sr") "sr-Latn" else code)
            Month.entries.flatMap { mo -> listOf(TextStyle.FULL, TextStyle.FULL_STANDALONE).map { st -> norm(mo.getDisplayName(st, loc)).trim('.') to mo } }
        }.filter { it.first.length >= 3 && it.first.all { c -> c.isLetter() } }.distinct()
    }

    /** "dec", "dec.", "december", "decembra" → December; "listov" is not "listopad". */
    private fun monthOf(word: String): Month? {
        val w = norm(word).trim('.')
        if (w.length < 3) return null
        return monthNames.firstOrNull { (full, _) -> full.startsWith(w) || (w.length >= full.length - 1 && w.startsWith(full.dropLast(1))) }?.second
    }

    /** A date in the year that makes sense: dates more than two months in the past mean next year. */
    private fun dated(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? = runCatching {
        if (year != null) return@runCatching LocalDate.of(if (year < 100) 2000 + year else year, month, day)
        val d = LocalDate.of(today.year, month, day)
        if (d.isBefore(today.minusMonths(2))) d.plusYears(1) else d
    }.getOrNull()

    /** The date written in [text], and the text without it. */
    fun findDate(text: String, today: LocalDate = LocalDate.now()): Pair<LocalDate, String>? {
        ISO.find(text)?.let { m ->
            runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
                ?.let { return it to text.removeRange(m.range) }
        }
        DMY.find(text)?.let { m ->
            dated(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull(), today)?.let { return it to text.removeRange(m.range) }
        }
        SLASH.find(text)?.let { m ->
            dated(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull(), today)?.let { return it to text.removeRange(m.range) }
        }
        DAY_MONTH.find(text)?.let { m ->
            monthOf(m.groupValues[2])?.let { mo -> dated(m.groupValues[1].toInt(), mo.value, null, today)?.let { return it to text.removeRange(m.range) } }
        }
        MONTH_DAY.find(text)?.let { m ->
            monthOf(m.groupValues[1])?.let { mo -> dated(m.groupValues[2].toInt(), mo.value, null, today)?.let { return it to text.removeRange(m.range) } }
        }
        val words = text.split(Regex("[\\s,;:()]+")).filter { it.isNotBlank() }
        for (w in words) {
            val n = norm(w).trim('.', '!')
            if (TOMORROW_WORDS.any { n == it }) return today.plusDays(1) to text.replace(w, "")
            if (TODAY_WORDS.any { n.startsWith(it) && n.length <= it.length + 3 }) return today to text.replace(w, "")
            // Short day words ("po", "do") are ordinary words too; only trust them on their own.
            TimetableImport.dayOf(w)?.takeIf { w.trim('.', ':').length >= 3 || words.size <= 2 }?.let { d -> return nextDay(today, d) to text.replace(w, "") }
        }
        return null
    }

    /** The next such weekday after today ("by Friday" on a Friday means next week). */
    private fun nextDay(today: LocalDate, d: DayOfWeek): LocalDate {
        var x = today.plusDays(1)
        while (x.dayOfWeek != d) x = x.plusDays(1)
        return x
    }

    // ---- subjects ----

    /** Finds a subject in [text]: the student's own timetable subjects first, then common subject names. */
    private data class Found(val subject: String, val matched: String, val strong: Boolean)

    private fun findSubject(text: String, known: List<String>): Found? {
        val low = norm(text)
        val words = text.split(Regex("[\\s,;:()|·•-]+")).filter { it.isNotBlank() }
        // "fyziky", "matematiku" → the timetable's FYZ / MAT.
        for (k in known) {
            val c = norm(subjectCode(k))
            if (c.length >= 3) words.firstOrNull { w -> w.length > c.length && norm(w).startsWith(c) }?.let { return Found(k, it, true) }
        }
        for (s in known.sortedByDescending { it.length }) {
            val n = norm(s)
            if (n.length >= 4 && low.contains(n)) return Found(s, s, true)
            words.firstOrNull { w -> norm(w) == n || w.equals(subjectCode(s), ignoreCase = true) && w.length >= 2 }?.let { return Found(s, it, true) }
        }
        // A word like "Matematika" or "MAT" that isn't in the timetable yet.
        val w = words.firstOrNull { it.length >= 2 && it.first().isLetter() && TimetableImport.isSubject(it) } ?: return null
        val i = words.indexOf(w)
        val next = words.getOrNull(i + 1)
        val both = next != null && next.first().isLowerCase() && TimetableImport.isSubject("$w $next")
        return if (both) Found("$w $next", "$w $next", false) else Found(w, w, false)
    }

    private const val LABEL_WORDS = "term[ií]n|deadline|due|until|odovzda[tť]\\w*|odevzd\\w*|zadan[eé]|bis|f[aä]llig|do|na|for|pre|abgabe|scadenza|entrega|pour"
    /** Labels like "Termín:" or a dangling "do" left behind after the date was taken out. */
    private val LABEL_START = Regex("(?i)^\\s*($LABEL_WORDS)\\b\\s*[:.]?\\s*")
    private val LABEL_COLON = Regex("(?i)\\b($LABEL_WORDS)\\s*:")
    private val LABEL_END = Regex("(?i)\\s($LABEL_WORDS)\\s*[:.]?\\s*$")

    private fun clean(s: String) = s.replace(LABEL_COLON, " ").replace(LABEL_START, "").replace(LABEL_END, "")
        .replace(Regex("\\s{2,}"), " ").trim(' ', ',', ';', ':', '-', '–', '·', '|', '•')

    // ---- one line typed or spoken by the student ----

    /** What [quick] understood: any part may be missing. */
    data class Quick(val subject: String?, val type: TaskType, val due: LocalDate?, val what: String)

    private val FILLER_END = Regex("(?i)\\s(on|in|at|by|v|vo|na|do|am|im|bis|le|el|en|il|w|we|u|za|pe|em|ar)\\s*$")
    private val FILLER_START = Regex("(?i)^\\s*(on|in|at|by|v|vo|na|do|am|im|bis|le|el|en|il|w|we|u|za|pe|em|ar)\\s+")

    /**
     * Reads a line like "maths test on Friday, fractions", "zajtra SJL sloh" or "BIO 18.12. pracovný zošit"
     * into a subject, homework or test, a due date and what to do.
     */
    fun quick(text: String, known: List<String>, today: LocalDate = LocalDate.now()): Quick {
        val type = typeOf(text)
        val found = findDate(text, today)
        var rest = found?.second ?: text
        val hit = findSubject(rest, known)
        if (hit != null) {
            val i = rest.indexOf(hit.matched, ignoreCase = true)
            if (i >= 0) rest = rest.removeRange(i, i + hit.matched.length)
        }
        var what = clean(rest)
        repeat(2) { what = what.replace(FILLER_END, "").replace(FILLER_START, "").trim(' ', ',', ';', ':', '-', '–') }
        // "test" on its own is the type, not a description.
        if (type == TaskType.TEST && norm(what).let { w -> TEST_WORDS.any { w.startsWith(it) } && w.split(' ').size <= 1 }) what = ""
        return Quick(hit?.subject, type, found?.first, what.replaceFirstChar { it.uppercase() })
    }

    // ---- reading ----

    suspend fun parse(lines: List<TextLine>, known: List<String>, today: LocalDate = LocalDate.now()): List<Draft> {
        if (lines.isEmpty()) return emptyList()
        if (OnDeviceAi.ready) ai(lines, known, today).takeIf { it.isNotEmpty() }?.let { return it }
        return builtIn(lines, known, today)
    }

    private suspend fun ai(lines: List<TextLine>, known: List<String>, today: LocalDate): List<Draft> {
        val prompt = buildString {
            appendLine("This text was read from a screenshot of a student's homework and tests (a school app, a class chat or the board).")
            appendLine("Today is ${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} $today.")
            if (known.isNotEmpty()) appendLine("The student's subjects: ${known.distinct().joinToString()}.")
            appendLine("List every homework and test, one per line, exactly as: TYPE|SUBJECT|DUE|WHAT")
            appendLine("TYPE is TEST or HOMEWORK. DUE is the due date as YYYY-MM-DD (work out words like tomorrow or Friday from today), or ? if none is given. WHAT is a short description. Ignore teacher names, app menus and anything else. Output nothing else.")
            appendLine()
            append(PhotoText.rows(lines).joinToString("\n") { r -> r.joinToString("  ") { it.text } })
        }
        val out = OnDeviceAi.ask(prompt, 45_000) ?: return emptyList()
        var id = System.currentTimeMillis()
        return out.lines().mapNotNull { line ->
            val p = line.split('|').map { it.trim() }
            if (p.size < 3 || p[1].isBlank()) return@mapNotNull null
            val date = runCatching { LocalDate.parse(p[2]) }.getOrNull()
            Draft(id++, p[1], p.getOrNull(3).orEmpty(), if (p[0].uppercase().startsWith("TEST")) TaskType.TEST else TaskType.HOMEWORK,
                date ?: today.plusDays(1), date == null)
        }
    }

    private class Building(var subject: String?, val parts: MutableList<String>, var date: LocalDate?, var testHint: Boolean)

    private fun builtIn(lines: List<TextLine>, known: List<String>, today: LocalDate): List<Draft> {
        val rows = PhotoText.rows(lines).map { r -> r.joinToString(" ") { it.text }.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Draft>()
        var id = System.currentTimeMillis()
        var headerDate: LocalDate? = null
        var cur: Building? = null

        fun flush() {
            val c = cur ?: return
            cur = null
            val title = clean(c.parts.joinToString(" "))
            val date = c.date ?: headerDate
            if (c.subject == null && (date == null || title.length < 3)) return
            val subject = c.subject ?: title.split(' ').first()
            val what = if (c.subject == null) title.removePrefix(subject).trim() else title
            out += Draft(id++, subject, what, if (c.testHint || typeOf(what) == TaskType.TEST) TaskType.TEST else TaskType.HOMEWORK,
                date ?: today.plusDays(1), date == null)
        }

        for (row in rows) {
            val found = findDate(row, today)
            val date = found?.first
            // Weekday names next to a date ("Piatok 18.12.") belong to the date.
            val rest = clean((found?.second ?: row).split(' ').filter { w -> date == null || TimetableImport.dayOf(w) == null }.joinToString(" "))
            val hit = findSubject(rest, known)
            val c0 = cur
            // A subject name inside the text of an item that only has its heading so far ("Pracovný zošit…" under
            // "Matematika") is part of the homework, not a new subject. Timetable subjects always start a new item.
            val subjectHit = hit?.takeIf { it.strong || c0 == null || c0.subject == null || c0.parts.isNotEmpty() || c0.date != null }
            val subject = subjectHit?.subject
            val letters = rest.count { it.isLetter() }

            // Skip app chrome: clocks, single symbols, very short words.
            if (date == null && subject == null && letters < 3) continue

            if (date != null && subject == null && letters < 4) {
                // A row that is only a date: either the due date of the item above,
                // or a heading for the items below it.
                val c = cur
                // Once the list is grouped under day headings, every date row is a new heading.
                if (c != null && c.date == null && c.subject != null && headerDate == null) { c.date = date; flush() }
                else { flush(); headerDate = date }
                continue
            }
            if (subject != null) {
                flush()
                // Take the subject off the front ("MAT - písomka…"), but leave a sentence whole ("test z fyziky").
                val m = subjectHit!!.matched
                val what = if (rest.startsWith(m, ignoreCase = true)) clean(rest.substring(m.length)) else rest
                cur = Building(subject, if (what.isNotBlank()) mutableListOf(what) else mutableListOf(), date, typeOf(row) == TaskType.TEST)
                continue
            }
            val c = cur
            if (c == null) {
                cur = Building(null, mutableListOf(rest), date, typeOf(row) == TaskType.TEST)
            } else {
                if (c.parts.size < 3) c.parts += rest
                if (date != null && c.date == null) c.date = date
                if (typeOf(row) == TaskType.TEST) c.testHint = true
            }
        }
        flush()
        return out.filter { it.subject.length >= 2 }.distinctBy { Triple(it.subject.lowercase(), it.due, it.title.lowercase()) }
    }
}
