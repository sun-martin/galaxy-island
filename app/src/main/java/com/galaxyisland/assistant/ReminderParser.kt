package com.galaxyisland.assistant

import com.galaxyisland.ai.OnDeviceAi
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * Turns "remind me to call mum when I leave work" into a [Reminder]. Works in English and Slovak
 * without any AI; Gemini Nano is only asked when the built-in rules can't understand the sentence.
 */
object ReminderParser {

    sealed interface Result {
        data class Ok(val reminder: Reminder) : Result
        data class NotUnderstood(val hint: String) : Result
    }

    const val HINT = "Try \"call mum when I leave work\", \"take out the bins at 19:30\", \"in 20 minutes check the oven\" or \"charge the watch when I plug in\"."

    suspend fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Result {
        rules(input, now)?.let { return Result.Ok(it) }
        ai(input, now)?.let { return Result.Ok(it) }
        return Result.NotUnderstood(HINT)
    }

    private val PLACE_WORDS = mapOf(
        "home" to listOf("home", "house", "domov", "doma", "domu", "z domu"),
        "work" to listOf("work", "office", "the office", "práce", "prace", "práca", "praca", "do práce", "do prace", "z práce", "z prace", "kancelárie"),
        "school" to listOf("school", "škola", "skola", "školy", "skoly", "do školy", "zo školy"),
    )

    fun rules(raw: String, now: LocalDateTime): Reminder? {
        var t = " " + raw.lowercase(Locale.ROOT).trim().trimEnd('.', '!', '?') + " "
        // Strip the polite opening.
        listOf(" remind me to ", " remind me that ", " remind me ", " reminder to ", " pripomeň mi, aby som ", " pripomeň mi, že ",
            " pripomeň mi ", " pripomen mi ", " nezabudni mi pripomenúť ").forEach { if (t.startsWith(it)) t = " " + t.removePrefix(it) }
        val id = System.currentTimeMillis()

        fun result(type: TriggerType, matched: String, at: Long = 0L, place: String = ""): Reminder? {
            val what = t.replace(matched, " ").replace(Regex("\\s+"), " ").trim().removePrefix("to ").trim()
            if (what.isBlank()) return null
            return Reminder(id, what.replaceFirstChar { it.uppercase() }, type, at, place)
        }

        // When I plug in / start charging
        Regex(" (when|once) i( am|'m)? (plug (it |my phone )?in|charg(e|ing)( my phone| the phone)?|put (it|my phone) on (the )?charg(er|ing)) |" +
            " keď (budem nabíjať|dám nabíjať|pripojím nabíjačku|zapojím (mobil|telefón)?) ").find(t)?.let { return result(TriggerType.CHARGING, it.value) }

        // When I connect headphones / earbuds
        Regex(" (when|once) i (connect|put on|plug in) (my )?(headphones|earbuds|buds|airpods) | keď (si )?(pripojím|nasadím) slúchadlá ").find(t)?.let {
            return result(TriggerType.HEADPHONES, it.value)
        }

        // When I leave / get to a place
        for ((place, words) in PLACE_WORDS) {
            for (w in words) {
                val leave = Regex(" (when|once|as soon as) i (leave|get out of|finish at|am leaving) (the )?${Regex.escape(w)} | keď (odídem|odchádzam|vyjdem) ${Regex.escape(w)} ")
                leave.find(t)?.let { return result(TriggerType.LEAVE, it.value, place = place) }
                val arrive = Regex(" (when|once|as soon as) i (get|arrive|am|'m|come) (to |at |back )?(the )?${Regex.escape(w)} | keď (prídem|dorazím|budem) ${Regex.escape(w)} ")
                arrive.find(t)?.let { return result(TriggerType.ARRIVE, it.value, place = place) }
            }
        }

        // In 20 minutes / in 2 hours / o 20 minút / za hodinu
        Regex(" (in|o|za) (\\d{1,3}|an?|one|half an?|pol) (min(ute)?s?|minút|minúty|minutu|minútu|h|hours?|hodín|hodiny|hodinu|hod) ").find(t)?.let { m ->
            val n = when (val g = m.groupValues[2]) { "a", "an", "one" -> 1.0; "half a", "half an", "pol" -> 0.5; else -> g.toDouble() }
            val unitMin = if (m.groupValues[3].startsWith("h")) 60 else 1
            val at = now.plusMinutes((n * unitMin).toLong().coerceAtLeast(1))
            return result(TriggerType.TIME, m.value, at = at.toMs())
        }

        // At 18:00 / at 6 pm / tomorrow at 8 / o 18:30 / zajtra o 7
        val tomorrow = Regex(" (tomorrow|zajtra) ").find(t)
        Regex(" (at|o|around|okolo) (\\d{1,2})([:.](\\d{2}))? ?(am|pm|a\\.m\\.|p\\.m\\.|hod(ín|in)?|tej)? ").find(t)?.let { m ->
            var h = m.groupValues[2].toInt()
            val min = m.groupValues[4].toIntOrNull() ?: 0
            val ampm = m.groupValues[5]
            if (ampm.startsWith("p") && h < 12) h += 12
            if (ampm.startsWith("a") && h == 12) h = 0
            if (h > 23 || min > 59) return null
            var day = if (tomorrow != null) now.toLocalDate().plusDays(1) else now.toLocalDate()
            var at = day.atTime(LocalTime.of(h, min))
            if (tomorrow == null && !at.isAfter(now)) {
                // "at 7" in the evening most likely means 19:00, otherwise tomorrow.
                at = if (ampm.isEmpty() && h < 12 && day.atTime(LocalTime.of(h + 12, min)).isAfter(now)) day.atTime(LocalTime.of(h + 12, min))
                else at.plusDays(1)
            }
            var matched = m.value
            tomorrow?.let { t = t.replace(it.value, " ") }
            return result(TriggerType.TIME, matched, at = at.toMs())
        }
        if (tomorrow != null) {
            // "tomorrow" alone: 9:00 tomorrow
            return result(TriggerType.TIME, tomorrow.value, at = now.toLocalDate().plusDays(1).atTime(9, 0).toMs())
        }
        return null
    }

    private suspend fun ai(input: String, now: LocalDateTime): Reminder? {
        if (!OnDeviceAi.ready) return null
        val prompt = """
            Turn the user's request into a reminder. Now is $now.
            Answer with JSON only: {"text": "...", "type": "TIME|LEAVE|ARRIVE|CHARGING|HEADPHONES", "datetime": "yyyy-MM-ddTHH:mm or empty", "place": "home|work|school or empty"}
            Request: $input
        """.trimIndent()
        val out = OnDeviceAi.ask(prompt, 8000) ?: return null
        return runCatching {
            val o = JSONObject(out.substring(out.indexOf('{'), out.lastIndexOf('}') + 1))
            val type = TriggerType.valueOf(o.getString("type").uppercase())
            val at = o.optString("datetime").takeIf { it.isNotBlank() }?.let { LocalDateTime.parse(it).toMs() } ?: 0L
            if (type == TriggerType.TIME && at <= System.currentTimeMillis()) return null
            val place = o.optString("place")
            if ((type == TriggerType.LEAVE || type == TriggerType.ARRIVE) && place !in Places.NAMES) return null
            Reminder(System.currentTimeMillis(), o.getString("text").ifBlank { input }, type, at, place)
        }.getOrNull()
    }

    private fun LocalDateTime.toMs() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
