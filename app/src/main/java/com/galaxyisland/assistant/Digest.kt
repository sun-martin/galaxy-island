package com.galaxyisland.assistant

import com.galaxyisland.IslandApp
import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.mode.ModeStore
import com.galaxyisland.model.NotificationAlert
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DigestItem(val time: Long, val app: String, val pkg: String, val title: String, val text: String)

/**
 * Recent notifications for "Catch me up", kept in memory only (never written to storage) and
 * forgotten when the app restarts. Also starts reply suggestions for new messages.
 */
object Digest {
    private const val MAX = 80
    private val _items = MutableStateFlow<List<DigestItem>>(emptyList())
    val items: StateFlow<List<DigestItem>> = _items.asStateFlow()
    /** Set when the user taps "Catch me up", so the next summary only covers newer items. */
    private var readUpTo = 0L

    fun onAlert(a: NotificationAlert) {
        if (a.contentHidden || a.text.isBlank()) return
        _items.value = (_items.value + DigestItem(a.postedAt, a.appLabel, a.packageName, a.title, a.text)).takeLast(MAX)
        if (ModeStore.isStandard && AssistantPrefs.smartReplies && a.reply != null) suggest(a)
    }

    fun clear() { _items.value = emptyList(); readUpTo = System.currentTimeMillis() }

    fun unread() = _items.value.filter { it.time > readUpTo }

    private fun suggest(a: NotificationAlert) {
        val app = IslandApp.instance
        app.scope.launch {
            val history = _items.value.filter { it.pkg == a.packageName && it.title == a.title }.map { it.text }.dropLast(1)
            val replies = OnDeviceAi.replies(a.title, history, a.text)
            if (replies.isNotEmpty()) {
                app.hub.updateTransient(a.key) { cur -> if (cur is NotificationAlert) cur.copy(suggestions = replies) else cur }
            }
        }
    }

    /** A short summary of what came in since the last catch-up. */
    suspend fun summary(): String {
        val list = unread()
        if (list.isEmpty()) return "Nothing new since your last catch-up."
        readUpTo = System.currentTimeMillis()
        if (OnDeviceAi.ready) {
            val prompt = buildString {
                appendLine("Summarize these phone notifications for the user in at most 4 short bullet points.")
                appendLine("Group by person or app, mention anything that needs an answer or action first, skip ads and promotions.")
                appendLine("Write in ${com.galaxyisland.i18n.I18n.languageName()}. Start each bullet with \"• \".")
                list.takeLast(40).forEach { appendLine("[${it.app}] ${it.title}: ${it.text.take(200)}") }
            }
            OnDeviceAi.ask(prompt)?.let { return it }
        }
        return basicSummary(list)
    }

    /** Built-in summary: who wrote, how many times, and the latest line. */
    fun basicSummary(list: List<DigestItem>): String {
        val groups = list.groupBy { it.app to it.title }.entries.sortedByDescending { e -> e.value.maxOf { it.time } }
        return groups.take(6).joinToString("\n") { (k, v) ->
            val (app, title) = k
            val who = if (title == app) app else "$title ($app)"
            val n = if (v.size > 1) com.galaxyisland.i18n.t("{0} notifications", v.size) else com.galaxyisland.i18n.t("1 notification")
            "• $who: " + com.galaxyisland.i18n.t("{0}, latest: “{1}”", n, v.last().text.take(80))
        } + if (groups.size > 6) "\n• " + com.galaxyisland.i18n.t("and {0} more", groups.size - 6) else ""
    }
}
