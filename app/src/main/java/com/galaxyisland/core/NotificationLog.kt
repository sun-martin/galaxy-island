package com.galaxyisland.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One notification as the island saw it — for troubleshooting "why didn't it show?". */
data class LogEntry(
    val time: Long,
    val app: String,
    val packageName: String,
    val title: String,
    val details: String,
    val result: String,
    val shown: Boolean,
)

/** In-memory only (cleared when the app restarts); nothing is written to storage. */
object NotificationLog {
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries

    fun add(e: LogEntry) {
        val list = _entries.value
        val last = list.firstOrNull()
        // Skip identical repeats (apps re-post the same notification many times a second).
        if (last != null && last.packageName == e.packageName && last.title == e.title && last.result == e.result) return
        _entries.value = (listOf(e) + list).take(60)
    }

    fun clear() { _entries.value = emptyList() }
}
