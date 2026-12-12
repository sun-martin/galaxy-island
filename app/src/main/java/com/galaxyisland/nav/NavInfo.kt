package com.galaxyisland.nav

import java.util.Locale

enum class Maneuver { LEFT, SLIGHT_LEFT, SHARP_LEFT, RIGHT, SLIGHT_RIGHT, SHARP_RIGHT, STRAIGHT, UTURN, ROUNDABOUT, EXIT, ARRIVE, TRANSIT, UNKNOWN }

/** What a navigation notification tells us, in a form the island can show big and clear. */
data class NavInfo(
    val distance: String,          // "200 m", "1,2 km"
    val instruction: String,       // "Turn left onto Main St"
    val maneuver: Maneuver,
    val stops: Int?,               // public transport: stops left
    val lines: List<String>,       // extra lines the app provides (next stops, lanes, etc.)
)

/**
 * Reads Google Maps, Mapy.cz, Waze, HERE, Sygic… navigation notifications. Works in English,
 * Slovak, Czech and German; anything unrecognised still shows the app's own text.
 */
object NavParser {
    private val DIST = Regex("""\b\d+(?:[.,]\d+)?\s?(?:m|km|ft|mi|yd)\b""", RegexOption.IGNORE_CASE)
    private val STOPS = Regex(
        """(\d+)\s*(?:stops?|zastáv\w*|zastávk\w*|zastávok|stanic\w*|Haltestellen|Halte\w*)""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(title: String, text: String, sub: String, big: String, textLines: List<String>): NavInfo {
        val all = listOf(title, text, sub, big) + textLines
        val distance = all.firstNotNullOfOrNull { DIST.find(it)?.value }?.replace(" ", " ") ?: ""
        // The instruction is the first line that isn't just a distance.
        val instruction = listOf(title, text, big).map { it.trim() }.firstOrNull { s ->
            s.isNotEmpty() && DIST.replace(s, "").trim(' ', '·', '-', ',').length > 2
        } ?: title.ifEmpty { text }
        val stops = all.firstNotNullOfOrNull { STOPS.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        val joined = all.joinToString(" ").lowercase(Locale.ROOT)
        val maneuver = when {
            stops != null || TRANSIT.any { it in joined } -> Maneuver.TRANSIT
            else -> maneuverOf(instruction.lowercase(Locale.ROOT))
        }
        val lines = (textLines + big.split('\n'))
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != title.trim() && it != text.trim() && it != instruction }
            .distinct()
            .take(5)
        return NavInfo(distance, instruction, maneuver, stops, lines)
    }

    private val TRANSIT = listOf(
        " bus", "tram", "metro", "subway", "train", "autobus", "električk", "elektrick", "vlak", "trolej", "stop ", "zastáv",
        "board", "nastúp", "nastup", "vystúp", "vystup", "get off",
    )

    fun maneuverOf(s: String): Maneuver {
        fun has(vararg w: String) = w.any { it in s }
        return when {
            has("arrive", "destination", "cieľ", "ciel", "cíl", "dorazíte", "dorazite", "ziel") -> Maneuver.ARRIVE
            has("u-turn", "uturn", "otoč", "otoc", "obrat", "wenden") -> Maneuver.UTURN
            has("roundabout", "kruhov", "kreisverkehr", "rondel") -> Maneuver.ROUNDABOUT
            has("exit", "výjazd", "vyjazd", "sjezd", "sjeď", "ausfahrt") -> Maneuver.EXIT
            has("slight left", "keep left", "mierne vľavo", "mierne doľava", "mírně vlevo", "drž sa vľavo", "držte se vlevo", "leicht links") -> Maneuver.SLIGHT_LEFT
            has("slight right", "keep right", "mierne vpravo", "mierne doprava", "mírně vpravo", "drž sa vpravo", "držte se vpravo", "leicht rechts") -> Maneuver.SLIGHT_RIGHT
            has("sharp left", "ostro vľavo", "ostře vlevo", "scharf links") -> Maneuver.SHARP_LEFT
            has("sharp right", "ostro vpravo", "ostře vpravo", "scharf rechts") -> Maneuver.SHARP_RIGHT
            has("left", "vľavo", "vlavo", "doľava", "dolava", "vlevo", "doleva", "links") -> Maneuver.LEFT
            has("right", "vpravo", "doprava", "rechts") -> Maneuver.RIGHT
            has("straight", "continue", "head ", "rovno", "pokračuj", "pokracuj", "geradeaus", "weiter") -> Maneuver.STRAIGHT
            else -> Maneuver.UNKNOWN
        }
    }
}
