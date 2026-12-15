package com.galaxyisland.core

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** An app notification channel that pops up on its own while the island also shows it. */
data class PopupChannel(val pkg: String, val channelId: String, val channelName: String, val appLabel: String) {
    val key get() = "$pkg|$channelId"
}

/**
 * Android doesn't let one app switch off another app's pop-ups. What we can do is notice which
 * channels still pop up (their importance is "high") while the island shows the same message,
 * and take the user straight to that channel's setting. A channel drops off the list as soon
 * as one of its notifications arrives without pop-up importance.
 */
object PopupTracker {
    private const val PREFS = "popups"
    private lateinit var appCtx: Context
    private val _channels = MutableStateFlow<List<PopupChannel>>(emptyList())
    val channels: StateFlow<List<PopupChannel>> = _channels.asStateFlow()
    /** Channels the user opened settings for or chose to ignore; hidden until they pop up again. */
    private val hidden = mutableSetOf<String>()

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        runCatching {
            val arr = JSONArray(p.getString("list", "[]"))
            _channels.value = (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                PopupChannel(it.getString("pkg"), it.getString("ch"), it.optString("name"), it.optString("app"))
            }
        }
        hidden += p.getStringSet("hidden", emptySet()).orEmpty()
    }

    /** Called for every message the island showed. */
    fun onShown(pkg: String, ranking: NotificationListenerService.Ranking?) {
        if (!::appCtx.isInitialized || ranking == null || pkg == appCtx.packageName) return
        val channel = ranking.channel ?: return
        val key = "$pkg|${channel.id}"
        val pops = ranking.importance >= NotificationManager.IMPORTANCE_HIGH
        val list = _channels.value
        if (pops) {
            val ignored = hidden.contains("ignore:$key")
            if (ignored) return
            // Still popping up after the user visited its settings: show it again.
            hidden.remove(key)
            if (list.none { it.key == key }) {
                val label = runCatching { appCtx.packageManager.getApplicationLabel(appCtx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                _channels.value = list + PopupChannel(pkg, channel.id, channel.name?.toString().orEmpty(), label)
            }
        } else if (list.any { it.key == key }) {
            _channels.value = list.filter { it.key != key }
            hidden.remove(key)
        }
        save()
    }

    /** Channels to show the user right now. */
    fun visible(all: List<PopupChannel>) = all.filter { it.key !in hidden && "ignore:${it.key}" !in hidden }

    /** Opens the exact setting for that kind of message (where "Pop-up" is), or the app's notification page. */
    fun openSettings(ctx: Context, c: PopupChannel) {
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, c.pkg)
            .putExtra(Settings.EXTRA_CHANNEL_ID, c.channelId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val appIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, c.pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(channelIntent) }.onFailure { runCatching { ctx.startActivity(appIntent) } }
        // Hide it for now; if its next message still pops up, it comes back.
        hidden += c.key
        _channels.value = _channels.value.toList()
        save()
    }

    /** "Keep it this way": never suggest this channel again. */
    fun ignore(c: PopupChannel) {
        hidden += "ignore:${c.key}"
        _channels.value = _channels.value.filter { it.key != c.key }
        save()
    }

    private fun save() {
        val arr = JSONArray(_channels.value.map { JSONObject().put("pkg", it.pkg).put("ch", it.channelId).put("name", it.channelName).put("app", it.appLabel) })
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("list", arr.toString()).putStringSet("hidden", hidden.toSet()).apply()
    }
}
