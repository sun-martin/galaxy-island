package com.galaxyisland.care

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class Medicine(val id: Long, val name: String, val dose: String, val times: List<LocalTime>) {
    val label get() = if (dose.isBlank()) name else "$name, $dose"
}

data class FamilyContact(val name: String, val phone: String)

data class CareData(
    val userName: String = "",
    val medicines: List<Medicine> = emptyList(),
    val family: List<FamilyContact> = emptyList(),
    /** Text family when a medicine isn't confirmed within 30 minutes. */
    val alertMissedDose: Boolean = true,
    /** Text family when the phone hasn't been used by the usual time. */
    val alertRoutine: Boolean = true,
    /** Minutes after the usual first phone use before family is told. */
    val routineGraceMin: Int = 120,
    /** Read reminders aloud. */
    val speak: Boolean = true,
    /** Keys "date|medId|HH:mm" -> time taken (epoch ms). Only the last two weeks are kept. */
    val taken: Map<String, Long> = emptyMap(),
    /** Minute of the day the phone was first used, per date (last 21 days). */
    val firstUse: Map<String, Int> = emptyMap(),
    val lastActive: Long = 0L,
    /** Alerts already sent, so each problem is reported once: "date|kind|detail". */
    val alertsSent: Set<String> = emptySet(),
)

val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

object CareStore {
    private const val PREFS = "care"
    private val _data = MutableStateFlow(CareData())
    val data: StateFlow<CareData> = _data.asStateFlow()
    private lateinit var appCtx: Context

    val current get() = _data.value

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        _data.value = load()
    }

    fun update(transform: (CareData) -> CareData) {
        val next = transform(_data.value)
        _data.value = next
        save(next)
    }

    fun doseKey(date: LocalDate, medId: Long, time: LocalTime) = "$date|$medId|${time.format(HHMM)}"

    fun isTaken(date: LocalDate, medId: Long, time: LocalTime) = current.taken.containsKey(doseKey(date, medId, time))

    fun markTaken(date: LocalDate, medId: Long, time: LocalTime) = update { d ->
        val cutoff = date.minusDays(14).toString()
        d.copy(
            taken = (d.taken + (doseKey(date, medId, time) to System.currentTimeMillis())).filterKeys { it.substringBefore('|') >= cutoff },
            lastActive = System.currentTimeMillis(),
        )
    }

    /** Today's doses in time order, with whether each one was taken. */
    fun todaysDoses(today: LocalDate = LocalDate.now()): List<Triple<Medicine, LocalTime, Long?>> =
        current.medicines.flatMap { m -> m.times.map { t -> Triple(m, t, current.taken[doseKey(today, m.id, t)]) } }
            .sortedBy { it.second }

    /** Called whenever the person uses the phone. */
    fun markActive(now: Long = System.currentTimeMillis()) {
        val d = current
        val date = LocalDate.now().toString()
        val minute = LocalTime.now().let { it.hour * 60 + it.minute }
        // Only count the morning start after 4:00, so a late-night check doesn't count as "woke up".
        val addFirst = minute >= 4 * 60 && !d.firstUse.containsKey(date)
        if (!addFirst && now - d.lastActive < 60_000) return // don't write prefs on every screen-on
        update {
            val fu = if (addFirst) (it.firstUse + (date to minute)).toList().sortedBy { p -> p.first }.takeLast(21).toMap() else it.firstUse
            it.copy(firstUse = fu, lastActive = now)
        }
    }

    /** Median first-use minute over the last two weeks, or null with fewer than 5 days of data. */
    fun usualFirstUse(): Int? {
        val today = LocalDate.now().toString()
        val v = current.firstUse.filterKeys { it != today }.values.sorted()
        if (v.size < 5) return null
        return v[v.size / 2]
    }

    fun alertSent(key: String) = current.alertsSent.contains(key)
    fun recordAlert(key: String) = update { d ->
        val cutoff = LocalDate.now().minusDays(3).toString()
        d.copy(alertsSent = (d.alertsSent + key).filter { it.substringBefore('|') >= cutoff }.toSet())
    }

    // ---- persistence ----

    private fun load(): CareData {
        val raw = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", null) ?: return CareData()
        return runCatching {
            val o = JSONObject(raw)
            val d = CareData()
            CareData(
                userName = o.optString("userName"),
                medicines = o.optJSONArray("medicines").objects().map { m ->
                    Medicine(
                        m.getLong("id"), m.getString("name"), m.optString("dose"),
                        m.optJSONArray("times").strings().mapNotNull { runCatching { LocalTime.parse(it, HHMM) }.getOrNull() },
                    )
                },
                family = o.optJSONArray("family").objects().map { FamilyContact(it.getString("name"), it.getString("phone")) },
                alertMissedDose = o.optBoolean("alertMissedDose", d.alertMissedDose),
                alertRoutine = o.optBoolean("alertRoutine", d.alertRoutine),
                routineGraceMin = o.optInt("routineGraceMin", d.routineGraceMin),
                speak = o.optBoolean("speak", d.speak),
                taken = o.optJSONObject("taken")?.let { t -> t.keys().asSequence().associateWith { t.getLong(it) } } ?: emptyMap(),
                firstUse = o.optJSONObject("firstUse")?.let { t -> t.keys().asSequence().associateWith { t.getInt(it) } } ?: emptyMap(),
                lastActive = o.optLong("lastActive"),
                alertsSent = o.optJSONArray("alertsSent").strings().toSet(),
            )
        }.getOrDefault(CareData())
    }

    private fun save(d: CareData) {
        val o = JSONObject()
            .put("userName", d.userName)
            .put("medicines", JSONArray(d.medicines.map { m ->
                JSONObject().put("id", m.id).put("name", m.name).put("dose", m.dose)
                    .put("times", JSONArray(m.times.map { it.format(HHMM) }))
            }))
            .put("family", JSONArray(d.family.map { JSONObject().put("name", it.name).put("phone", it.phone) }))
            .put("alertMissedDose", d.alertMissedDose)
            .put("alertRoutine", d.alertRoutine)
            .put("routineGraceMin", d.routineGraceMin)
            .put("speak", d.speak)
            .put("taken", JSONObject(d.taken as Map<*, *>))
            .put("firstUse", JSONObject(d.firstUse as Map<*, *>))
            .put("lastActive", d.lastActive)
            .put("alertsSent", JSONArray(d.alertsSent.toList()))
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("data", o.toString()).apply()
    }
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotEmpty() } }
