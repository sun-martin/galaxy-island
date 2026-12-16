package com.universestudent.photo

import com.universestudent.ai.OnDeviceAi
import com.universestudent.i18n.I18n
import com.universestudent.student.Lesson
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

    /** Same words with accents kept: "št" is Thursday, "st" is Wednesday in Slovak. */
    private val exactDayWords: Map<String, DayOfWeek> by lazy {
        val m = HashMap<String, DayOfWeek>()
        val codes = listOf(I18n.code, "en") + I18n.LANGS.map { it.code }
        for (code in codes.distinct()) {
            val loc = Locale.forLanguageTag(if (code == "sr") "sr-Latn" else code)
            for (d in DayOfWeek.entries) for (style in listOf(TextStyle.FULL, TextStyle.FULL_STANDALONE, TextStyle.SHORT, TextStyle.SHORT_STANDALONE)) {
                val w = d.getDisplayName(style, loc).lowercase(Locale.ROOT).trim('.', ' ')
                if (w.length >= 2) m.putIfAbsent(w, d)
            }
        }
        m["št"] = DayOfWeek.THURSDAY; m["čt"] = DayOfWeek.THURSDAY; m["st"] = DayOfWeek.WEDNESDAY
        m
    }

    fun dayOf(text: String): DayOfWeek? =
        exactDayWords[text.lowercase(Locale.ROOT).trim().trim('.', ':', ',', ';', ' ')] ?: dayWords[norm(text)]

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

    /** [words] are single words with their boxes, from [PhotoText.words]. */
    suspend fun parse(words: List<TextLine>): List<Lesson> {
        if (words.isEmpty()) return emptyList()
        // The layout reader is exact for grid timetables; the AI is the fallback for unusual ones.
        geometric(words).takeIf { it.size >= 3 }?.let { return it }
        if (OnDeviceAi.ready) ai(words).takeIf { it.isNotEmpty() }?.let { return it }
        return geometric(words)
    }

    // ---- with Gemini Nano ----

    private suspend fun ai(lines: List<TextLine>): List<Lesson> {
        val prompt = buildString {
            appendLine("This is the text of a photographed school timetable, row by row, words separated by \" | \".")
            appendLine("List every lesson, one per line, exactly as: DAY|START|END|SUBJECT|ROOM")
            appendLine("DAY is MON, TUE, WED, THU, FRI, SAT or SUN. START and END are 24-hour HH:MM. If the table only numbers the lessons, use 08:00-08:45, 08:55-09:40, 10:00-10:45, 10:55-11:40, 11:50-12:35, 12:45-13:30, 13:40-14:25, 14:35-15:20 for lessons 1 to 8.")
            appendLine("Cells often hold three things: the SUBJECT (a school subject such as Maths, Matematika, MAT, SJL, Biology), the TEACHER (a person's name, initials or a short code such as Nov, Mgr. Nováková, J. Smith) and the ROOM (usually a number such as 112 or U3).")
            appendLine("SUBJECT must be the school subject, never the teacher. Leave the teacher out completely. ROOM may be empty. Keep subject names as written. Output nothing else.")
            appendLine()
            appendLine("Words marked with * are printed small: in school timetables those are almost always the teacher or the room, not the subject.")
            appendLine()
            val big = median(lines.map { it.box.height().toFloat() }.sortedDescending().take((lines.size / 3).coerceAtLeast(1)))
            append(PhotoText.rows(lines).joinToString("\n") { r -> r.joinToString(" | ") { w -> if (w.box.height() < big * 0.6f) "*" + w.text else w.text } })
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

    // ---- telling the subject from the teacher and the room ----

    /** Beginnings of subject names in the app's languages (lower case, no accents). */
    private val SUBJECT_STARTS = listOf(
        // Slovak / Czech
        "matem", "sloven", "cesk", "jazyk", "literat", "anglic", "nemeck", "nemcin", "francuz", "spaniel", "spanel", "rusk", "talian", "fyzik",
        "chemi", "biolog", "prirodo", "prirodove", "geograf", "zemepis", "dejepis", "histor", "obcian", "obcan", "etick", "etik", "nabozen",
        "informat", "technik", "technick", "telesn", "sport", "hudob", "vytvarn", "umeni", "kultur", "ekonom", "ucto", "psycholog", "filozof",
        "seminar", "konverz", "pracovn", "svet prace", "zdravotn", "triedn", "vlastiv", "prvouk", "pisan", "citan", "lating",
        // English
        "math", "english", "literature", "physics", "chemistry", "biology", "geography", "history", "science", "computing", "computer",
        "information", "physical educ", "music", "drama", "religio", "ethics", "citizenship", "economics", "business", "design", "technology",
        "french", "german", "spanish", "latin", "art and", "form time", "tutor",
        // German
        "mathe", "deutsch", "englisch", "physik", "chemie", "erdkunde", "geschichte", "sozialkunde", "politik", "ethik", "religion",
        "musik", "kunst", "informatik", "latein", "franzos", "spanisch", "wirtschaft", "sachunterricht",
        // Polish
        "matemat", "polski", "angiel", "niemiec", "fizyk", "chemia", "przyrod", "wychowanie", "muzyk", "plastyk", "religia", "etyka",
        // Italian / Spanish / Portuguese / French / Romanian
        "italiano", "inglese", "fisica", "chimica", "scienze", "storia", "educazione", "religione", "tedesco", "francese", "spagnolo", "tecnolog",
        "lengua", "castellano", "ingles", "quimica", "educacion", "plastica", "valores", "aleman", "portugues", "ciencias", "educacao", "espanhol",
        "mathemat", "francais", "anglais", "allemand", "espagnol", "physique", "histoire", "musique", "philosoph",
        "romana", "limba", "engleza", "franceza", "germana", "chimie", "biologie", "geografie", "istorie", "educatie", "muzica", "religie", "desen",
        // Croatian / Serbian / Bosnian / Slovenian / Albanian / Irish
        "hrvatsk", "srpsk", "bosans", "slovensc", "engles", "njemac", "nemack", "nemsc", "kemij", "hemij", "povijest", "istorij", "zgodovin",
        "tjelesn", "fizick", "glazb", "muzick", "likovn", "vjeronau", "veronau", "priroda", "narav", "drustv", "domovin",
        "gjuh", "shqip", "anglisht", "kimi", "biologj", "gjeograf", "edukim", "muzik",
        "mata", "gaeilge", "bearla", "eolaiocht", "stair", "tireolaiocht", "ceol", "ealain", "corpoideachas", "reiligiun", "fraincis", "gearmainis",
    )

    /** Common short subject codes on printed timetables (EduPage, Bakaláři, UK/DE schools…). */
    private val SUBJECT_CODES = setOf(
        "sjl", "sj", "mat", "ma", "anj", "aj", "nej", "nj", "fj", "fra", "ruj", "rj", "spj", "taj", "fyz", "fy", "che", "ch", "bio", "bi",
        "geo", "ge", "dej", "obn", "ob", "obv", "etv", "et", "nbv", "nab", "inf", "if", "tsv", "tv", "thd", "tch", "vyv", "vv", "huv", "hv",
        "svp", "pvc", "see", "kaj", "kan", "kon", "ekn", "ucl", "umk", "psv", "pri", "vla", "prv", "sem", "lit", "lat", "ozv", "tec", "tee",
        "cj", "pc", "ov", "vkz", "vz", "pp",
        "eng", "ger", "fre", "spa", "phy", "chem", "his", "hist", "geog", "pe", "art", "mus", "re", "rs", "ict", "cs", "dt", "pshe", "sci",
        "deu", "mu", "ku", "sp", "ek", "ph", "wf", "pol", "wos", "edb", "hr", "hj", "tzk", "lk", "gk", "vj", "pid", "svt", "eps", "tic",
    )

    private val TITLE = Regex("^(?:mgr|ing|bc|phdr|paeddr|rndr|mudr|judr|doc|prof|dr|mr|mrs|ms|miss|sir|frau|herr|sig|sra|sr|mme|m)\\.?\\s", RegexOption.IGNORE_CASE)
    private val INITIAL_NAME = Regex("^\\p{Lu}\\.\\s?\\p{Lu}\\p{Ll}+|^\\p{Lu}\\p{Ll}+,?\\s\\p{Lu}\\.?$|^\\p{Lu}\\p{Ll}+\\s\\p{Lu}\\p{Ll}+(?:ová|ova|ský|ská|cký|cká|ski|ska|ić|ic|escu|eanu)$")
    private val SURNAME = Regex("\\p{Ll}(?:ová|ova|ský|ská|cký|cká|ný|ná|ski|ska|cka|ović|ević|ić|escu|eanu|oglu)$")
    private val ROOM_TOKEN = Regex("^(?:(?:uč|uc|tr|č|c|r|rm|room|raum|sala|aula|učebňa)\\.?\\s?)?[A-Za-z]{0,3}[-.]?\\d{1,3}[a-zA-Z]?$", RegexOption.IGNORE_CASE)

    /** A capitalised word with a typical surname ending ("Nováková", "Kovačević"); lower-case words like "výchova" are not. */
    private fun looksLikeSurname(w: String) = w.firstOrNull()?.isUpperCase() == true && SURNAME.containsMatchIn(w)

    /** Matches a subject name ("Matematika", "Biology"), not just a short code. */
    private fun isSubjectName(text: String): Boolean {
        val n = norm(text)
        return n.split(' ', '-', '/').any { w -> w.length >= 3 && SUBJECT_STARTS.any { w.startsWith(it) } } ||
            SUBJECT_STARTS.any { it.contains(' ') && n.startsWith(it) }
    }

    internal fun isSubject(text: String): Boolean {
        val n = norm(text)
        if (n in SUBJECT_CODES) return true
        return n.split(' ', '-', '/').any { w -> w.length >= 3 && SUBJECT_STARTS.any { w.startsWith(it) } } ||
            SUBJECT_STARTS.any { it.contains(' ') && n.startsWith(it) }
    }

    private fun isTeacher(text: String): Boolean {
        val t = text.trim()
        if (isSubject(t)) return false
        return TITLE.containsMatchIn(t) || INITIAL_NAME.containsMatchIn(t) || t.split(' ').any { looksLikeSurname(it) }
    }

    /**
     * A cell of the table is usually subject + teacher + room, on one line or several. The
     * subject is the part that looks like a school subject; failing that, the biggest text in
     * the cell (timetables print the subject largest). Teachers are left out.
     */
    private fun readCell(lines: List<Pair<String, Int>>): Pair<String, String>? {
        var room = ""
        val pieces = mutableListOf<Pair<String, Int>>() // text, letter height
        for ((text, height) in lines) {
            val kept = text.trim().split(Regex("\\s+")).filter { tok ->
                val isRoom = ROOM_TOKEN.matches(tok) && tok.any(Char::isDigit)
                if (isRoom && room.isEmpty()) room = tok
                !isRoom && !ROOM_WORD.matches(tok)
            }.joinToString(" ").trim().trim(',', ';', '/', '|', '-', '·')
            if (kept.length >= 1 && kept.any { it.isLetter() }) pieces += kept to height
        }
        if (pieces.isEmpty()) return null
        // 1. A real subject name wins. 2. Otherwise the biggest text that isn't a person (timetables
        //    print the subject largest; short codes like "MAT" land here). 3. Only a teacher: skip.
        val raw = pieces.filter { isSubjectName(it.first) }.maxByOrNull { it.second }?.first
            ?: pieces.filter { !isTeacher(it.first) }.maxByOrNull { it.second }?.first
            ?: return null
        val subject = withoutTeacher(raw)
        if (subject.length < 2 && norm(subject) !in SUBJECT_CODES) return null
        return subject to room
    }

    private val ROOM_WORD = Regex("^(?:uč|uc|učebňa|ucebna|tr|trieda|č|room|rm|raum|sala|aula|salle|učionica|ucionica|soba)\\.?:?$", RegexOption.IGNORE_CASE)

    /** "MAT Nov" → "MAT", "Slovenský jazyk Mgr. Nováková" → "Slovenský jazyk". */
    private fun withoutTeacher(text: String): String {
        val words = text.split(' ').filter { it.isNotBlank() }
        val first = words.indexOfFirst { isSubject(it) }
        if (first >= 0) {
            val out = mutableListOf(words[first])
            for (w in words.drop(first + 1)) {
                val continues = isSubject(w) || w.firstOrNull()?.isLowerCase() == true || w.all { !it.isLetter() } && w.length <= 2
                if (!continues) break
                out += w
            }
            return out.joinToString(" ")
        }
        return words.filter { w -> !looksLikeSurname(w) && !TITLE.containsMatchIn("$w ") }.joinToString(" ").ifBlank { text }
    }

    private fun median(v: List<Float>) = v.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }

    /**
     * Lays the table out from where each word sits. Works with days down the side (EduPage,
     * most school systems) or across the top. Lesson columns come from the header (numbers or
     * times); without a header, from where the big subject words sit. Inside each cell the
     * big word is the subject; small ones are the teacher and the room.
     */
    private fun geometric(words: List<TextLine>): List<Lesson> {
        val candidates = words.mapNotNull { l -> dayOf(l.text)?.let { l to it } }
        if (candidates.size < 2) return emptyList()
        val daysInColumn = candidates.map { it.first.cy }.let { it.max() - it.min() } >
            candidates.map { it.first.cx }.let { it.max() - it.min() }
        // Real day labels line up along one edge; drop stray matches inside the table.
        val edge = median(candidates.map { if (daysInColumn) it.first.cx else it.first.cy })
        val tol = median(candidates.map { (if (daysInColumn) it.first.box.width() else it.first.box.height()).toFloat() }) * 2f + 20f
        val aligned = candidates.filter { abs((if (daysInColumn) it.first.cx else it.first.cy) - edge) < tol }
            .sortedBy { if (daysInColumn) it.first.cy else it.first.cx }
        if (aligned.size < 2 || aligned.size > 7) return emptyList()
        // Days always run in order; if one was misread (št → st), count on from the first.
        val inOrder = aligned.zipWithNext().all { (a, b) -> b.second > a.second }
        val dayLabels = if (inOrder) aligned else aligned.mapIndexed { i, (l, _) -> l to aligned[0].second.plus(i.toLong()) }

        val across = { l: TextLine -> if (daysInColumn) l.cy else l.cx } // which day
        val along = { l: TextLine -> if (daysInColumn) l.cx else l.cy }  // which lesson
        val labelSet = dayLabels.map { it.first }.toSet()
        val labelEnd = if (daysInColumn) dayLabels.maxOf { it.first.box.right } else dayLabels.maxOf { it.first.box.bottom }
        // The first day's band starts halfway between its label and the next one's, mirrored upwards.
        val firstBand = across(dayLabels[0].first) - (across(dayLabels[1].first) - across(dayLabels[0].first)) / 2
        val beforeDays = { l: TextLine -> across(l) < firstBand }

        // ---- lesson columns ----
        val headerWords = words.filter { it !in labelSet && beforeDays(it) }
        val rangeHeaders = headerWords.filter { times(it.text).size >= 2 }
        val numberHeaders = headerWords.filter { SLOT_NO.matches(it.text.trim()) }
        data class Col(val pos: Float, val start: LocalTime, val end: LocalTime)
        var cols: List<Col> = when {
            rangeHeaders.size >= 2 -> rangeHeaders.map { h -> val ts = times(h.text); Col(along(h), ts[0], ts[1]) }
            numberHeaders.size >= 2 -> numberHeaders.map { h ->
                val n = h.text.trim().trimEnd('.').toInt()
                // A time range printed right under or beside the number wins over the default.
                val near = headerWords.filter { times(it.text).isNotEmpty() && abs(along(it) - along(h)) < h.box.width() * 3 + 30 }
                    .minByOrNull { abs(along(it) - along(h)) }?.let { times(it.text) }
                val (s0, e0) = when {
                    near != null && near.size >= 2 -> near[0] to near[1]
                    near != null && near.size == 1 -> near[0] to near[0].plusMinutes(45)
                    else -> defaultSlot(n)
                }
                Col(along(h), s0, e0)
            }
            else -> emptyList()
        }.sortedBy { it.pos }.distinctBy { (it.pos / 8).toInt() }

        val body = words.filter { it !in labelSet && !beforeDays(it) &&
            (if (daysInColumn) it.box.left >= labelEnd - 4 else it.box.top >= labelEnd - 4) &&
            !SLOT_NO.matches(it.text.trim()) && times(it.text).isEmpty() }
        if (body.isEmpty()) return emptyList()

        // No header: the big words (subjects) mark the columns.
        if (cols.size < 2) {
            val big = median(body.map { it.box.height().toFloat() }.sortedDescending().take((body.size / 3).coerceAtLeast(1)))
            val anchors = body.filter { it.box.height() >= big * 0.75f }.map(along).sorted()
            val centers = mutableListOf<MutableList<Float>>()
            for (a in anchors) if (centers.isNotEmpty() && a - centers.last().last() < big * 1.5f) centers.last() += a else centers += mutableListOf(a)
            cols = centers.map { it.average().toFloat() }.mapIndexed { n, p -> val (s0, e0) = defaultSlot(n + 1); Col(p, s0, e0) }
                .distinctBy { (it.pos / 8).toInt() }
        }
        if (cols.isEmpty()) return emptyList()
        val spacing = if (cols.size >= 2) median(cols.zipWithNext { a, b -> b.pos - a.pos }) else Float.MAX_VALUE

        // ---- fill the cells ----
        var id = System.currentTimeMillis()
        val lessons = mutableListOf<Lesson>()
        dayLabels.forEachIndexed { i, (label, day) ->
            val me = across(label)
            val prev = dayLabels.getOrNull(i - 1)?.first?.let(across)
            val next = dayLabels.getOrNull(i + 1)?.first?.let(across)
            val lo = prev?.let { (it + me) / 2 } ?: (me - (next?.let { it - me } ?: 400f) / 2)
            val hi = next?.let { (it + me) / 2 } ?: (me + (prev?.let { me - it } ?: 400f) / 2)
            val inDay = body.filter { across(it) >= lo && across(it) < hi }
            val byCol = inDay.groupBy { w ->
                val c = cols.minByOrNull { abs(it.pos - along(w)) }!!
                if (abs(c.pos - along(w)) <= spacing * 0.6f) c else null
            }
            for (c in cols) {
                val cellWords = byCol[c] ?: continue
                // Words on the same line inside the cell form one piece ("Telesná výchova").
                val pieces = PhotoText.rows(cellWords).map { r -> r.joinToString(" ") { it.text } to r.maxOf { it.box.height() } }
                val (subject, room) = readCell(pieces) ?: continue
                lessons += Lesson(id++, day, c.start, c.end, subject, room)
            }
        }
        return lessons
    }
}
