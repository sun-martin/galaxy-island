package com.galaxyisland.photo

import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.care.Medicine
import java.text.Normalizer
import java.time.LocalTime
import java.util.Locale

/**
 * Turns a photo of a medicine plan (a doctor's list, a pharmacy printout, a hand-written plan)
 * into medicines with times. Understands clock times ("8:00, 20:00"), the European
 * morning-noon-evening pattern ("1-0-1", "1-0-1-0") and simple words like "morning" or "večer".
 * The person always checks the list before anything is saved.
 */
object MedicineImport {
    private val TIME = Regex("\\b(\\d{1,2})[:.](\\d{2})\\b(?!\\s?(?:mg|mcg|µg|ug|g|ml|%|IU|IE)\\b)", RegexOption.IGNORE_CASE)
    private val PATTERN = Regex("(?<![\\d/])((?:[0-9]{1,2}|½|¼)(?:[.,/][0-9])?)\\s*[-–]\\s*((?:[0-9]{1,2}|½|¼)(?:[.,/][0-9])?)\\s*[-–]\\s*((?:[0-9]{1,2}|½|¼)(?:[.,/][0-9])?)(?:\\s*[-–]\\s*((?:[0-9]{1,2}|½|¼)(?:[.,/][0-9])?))?(?![\\d/])")
    private val STRENGTH = Regex("\\b\\d+(?:[.,]\\d+)?\\s?(?:mg|mcg|µg|ug|g|ml|IU|IE|j|%)\\b", RegexOption.IGNORE_CASE)
    private val COUNT = Regex("\\b(\\d+(?:[.,]\\d+)?|½|¼)\\s?(tbl|tab|tablet\\w*|tabl\\w*|kaps\\w*|cap\\w*|caps\\w*|drops?|kvapk\\w*|kapk\\w*|tropf\\w*|pill\\w*|sáčok|sacok|puff\\w*|vdych\\w*)\\b", RegexOption.IGNORE_CASE)

    private val MORNING = listOf("morning", "breakfast", "rano", "raňajk", "ranajk", "snidan", "fruh", "morgens", "rano", "matin", "mattina", "manana", "dimineata")
    private val NOON = listOf("noon", "midday", "lunch", "obed", "poledne", "mittag", "poludnie", "midi", "pranzo", "mediodia", "pranz")
    private val EVENING = listOf("evening", "dinner", "vecer", "vecere", "abend", "wieczor", "soir", "sera", "noche", "seara")
    private val NIGHT = listOf("night", "bedtime", "before sleep", "pred spanim", "noc", "nacht", "schlafen", "coucher")

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    suspend fun parse(lines: List<TextLine>): List<Medicine> {
        if (lines.isEmpty()) return emptyList()
        if (OnDeviceAi.ready) ai(lines).takeIf { it.isNotEmpty() }?.let { return it }
        return builtIn(lines)
    }

    private suspend fun ai(lines: List<TextLine>): List<Medicine> {
        val prompt = buildString {
            appendLine("This is the text of a photographed medicine plan, row by row, cells separated by \" | \".")
            appendLine("List every medicine, one per line, exactly as: NAME|DOSE|TIMES")
            appendLine("NAME includes the strength (for example \"Aspirin 100 mg\"). DOSE is how much per time, for example \"1 tablet\", or empty.")
            appendLine("TIMES are 24-hour HH:MM separated by commas. For morning-noon-evening patterns like 1-0-1 use 08:00, 13:00 and 20:00; for four parts add 22:00 for night.")
            appendLine("Skip anything that is not a medicine. Output nothing else.")
            appendLine()
            append(PhotoText.table(lines))
        }
        val out = OnDeviceAi.ask(prompt, 45_000) ?: return emptyList()
        var id = System.currentTimeMillis()
        return out.lines().mapNotNull { line ->
            val p = line.split('|').map { it.trim() }
            if (p.size < 3 || p[0].isBlank()) return@mapNotNull null
            val ts = TIME.findAll(p[2]).mapNotNull { toTime(it) }.distinct().sorted().toList()
            if (ts.isEmpty()) return@mapNotNull null
            Medicine(id++, p[0], p[1], ts)
        }
    }

    private fun toTime(m: MatchResult): LocalTime? {
        val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
    }

    private fun builtIn(lines: List<TextLine>): List<Medicine> {
        var id = System.currentTimeMillis()
        val out = mutableListOf<Medicine>()
        for (row in PhotoText.rows(lines)) {
            val text = row.joinToString("  ") { it.text }
            val low = norm(text)
            val times = TIME.findAll(text).mapNotNull { toTime(it) }.toMutableSet()
            var dose = COUNT.find(text)?.value.orEmpty()
            PATTERN.find(text)?.let { p ->
                val parts = p.groupValues.drop(1).filter { it.isNotEmpty() }
                val slots = if (parts.size == 4) listOf(8, 12, 18, 22) else listOf(8, 13, 20)
                parts.forEachIndexed { i, v -> if (v != "0") times += LocalTime.of(slots[i], 0) }
                if (dose.isEmpty()) parts.firstOrNull { it != "0" }?.let { v -> if (parts.filter { it != "0" }.all { it == v }) dose = "$v×" }
            }
            if (MORNING.any { low.contains(it) }) times += LocalTime.of(8, 0)
            if (NOON.any { low.contains(it) }) times += LocalTime.of(13, 0)
            if (EVENING.any { low.contains(it) }) times += LocalTime.of(20, 0)
            if (NIGHT.any { low.contains(it) }) times += LocalTime.of(22, 0)
            if (times.isEmpty()) continue

            // The name: the words before the first number, plus the strength if there is one.
            val firstCell = row.first().text
            val words = Regex("^[\\p{L}][\\p{L}\\-®™ ]{2,}").find(firstCell.trim())?.value?.trim()
                ?: Regex("[\\p{L}][\\p{L}\\-®™]{2,}(?: [\\p{L}\\-]{2,})?").find(text)?.value?.trim()
                ?: continue
            if (norm(words).let { w -> (MORNING + NOON + EVENING + NIGHT).any { w.startsWith(it) } }) continue
            val strength = STRENGTH.find(text)?.value?.trim()
            val name = listOfNotNull(words, strength?.takeIf { !words.contains(it) }).joinToString(" ")
            out += Medicine(id++, name, dose, times.sorted())
        }
        return out.distinctBy { it.name.lowercase(Locale.ROOT) }
    }
}
