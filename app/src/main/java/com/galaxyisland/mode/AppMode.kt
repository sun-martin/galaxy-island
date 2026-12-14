package com.galaxyisland.mode

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two ways to use the app, chosen on first launch and changeable in settings.
 *  - SIMPLE: bigger text, medicine reminders, a voice companion and family alerts.
 *  - STANDARD: every island feature plus the on-device assistant.
 */
enum class AppMode(val title: String, val description: String) {
    STANDARD(
        "Standard",
        "The full island plus an on-device assistant: notification summaries, reply suggestions and smart reminders.",
    ),
    STUDENT(
        "Student",
        "Your timetable in the island, reminders for homework and tests, a study helper and your grades.",
    ),
    SIMPLE(
        "Simple",
        "Big, clear screens with medicine reminders, a friendly voice companion and alerts to family if something seems wrong.",
    ),
}

object ModeStore {
    private const val PREFS = "app_mode"
    private val _mode = MutableStateFlow<AppMode?>(null)

    /** Null until the user has chosen. */
    val mode: StateFlow<AppMode?> = _mode.asStateFlow()

    fun init(ctx: Context) {
        _mode.value = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("mode", null)
            ?.let { n -> AppMode.entries.firstOrNull { it.name == n } }
    }

    fun set(ctx: Context, m: AppMode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", m.name).apply()
        _mode.value = m
        // Medicine alarms and routine checks only run in Simple mode; reminders work in both.
        com.galaxyisland.care.CareScheduler.rescheduleAll(ctx)
        com.galaxyisland.student.StudentScheduler.rescheduleAll(ctx)
    }

    val isSimple get() = _mode.value == AppMode.SIMPLE
    val isStandard get() = _mode.value == AppMode.STANDARD
    val isStudent get() = _mode.value == AppMode.STUDENT
}
