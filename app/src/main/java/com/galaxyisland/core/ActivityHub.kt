package com.galaxyisland.core

import com.galaxyisland.model.LiveActivity
import com.galaxyisland.settings.IslandConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the island should currently render. */
data class IslandSnapshot(
    /** Long-running activities, highest priority first. */
    val activities: List<LiveActivity> = emptyList(),
    /** A short-lived alert shown on top of everything else. */
    val transient: LiveActivity? = null,
    /** Incremented every time a new transient appears, used to re-trigger animations/haptics. */
    val transientSerial: Int = 0,
)

/**
 * Single source of truth for everything the island shows. All producers (notification listener,
 * media tracker, battery receiver, timer…) push into this hub; the overlay only observes it.
 * Must be called from the main thread.
 */
class ActivityHub(
    private val scope: CoroutineScope,
    private val config: StateFlow<IslandConfig>,
) {
    private val persistent = MutableStateFlow<Map<String, LiveActivity>>(emptyMap())
    private val hidden = HashMap<String, String>()
    private val hiddenKeys = MutableStateFlow<Set<String>>(emptySet())
    private val transient = MutableStateFlow<Pair<LiveActivity, Int>?>(null)
    private val queue = ArrayDeque<Pair<LiveActivity, Long>>()
    private var transientJob: Job? = null
    private var serial = 0


    val snapshot: StateFlow<IslandSnapshot> =
        combine(persistent, transient, config, hiddenKeys) { map, tr, cfg, _ ->
            val visible = map.values
                .filter { it.key !in hiddenKeys.value }
                .filter { cfg.has(it.feature) && (it.packageName == null || it.packageName !in cfg.excludedApps) }
                .sortedByDescending { it.priority }
            IslandSnapshot(visible, tr?.first?.takeIf { cfg.has(it.feature) }, tr?.second ?: 0)
        }.stateIn(scope, SharingStarted.Eagerly, IslandSnapshot())

    fun upsert(activity: LiveActivity) {
        // Something new happened (next song, new status): show it again after an X.
        hidden[activity.key]?.let { sig -> if (sig != signature(activity)) unhide(activity.key) }
        persistent.value = persistent.value + (activity.key to activity)
    }

    fun remove(key: String) {
        unhide(key)
        if (key in persistent.value) persistent.value = persistent.value - key
    }

    /** User closed this activity with X: keep it off the island until it changes or ends. */
    fun hide(key: String) {
        val a = persistent.value[key] ?: return
        hidden[key] = signature(a)
        hiddenKeys.value = hidden.keys.toSet()
    }

    private fun unhide(key: String) {
        if (hidden.remove(key) != null) hiddenKeys.value = hidden.keys.toSet()
    }

    private fun signature(a: LiveActivity): String = when (a) {
        is com.galaxyisland.model.MediaActivity -> a.title + "|" + a.artist
        is com.galaxyisland.model.NavigationActivity -> a.instruction
        is com.galaxyisland.model.LiveUpdateActivity -> a.title
        else -> a.key
    }

    fun removeWhere(predicate: (LiveActivity) -> Boolean) {
        val next = persistent.value.filterValues { !predicate(it) }
        if (next.size != persistent.value.size) persistent.value = next
    }

    fun get(key: String): LiveActivity? = persistent.value[key]

    /**
     * Show a transient alert for [durationMs]. An alert with the same key as the one on screen
     * replaces it in place (e.g. repeated volume presses) instead of queueing.
     */
    fun flash(activity: LiveActivity, durationMs: Long) {
        if (!config.value.enabled) return // island off = everything off
        val current = transient.value?.first
        when {
            current == null -> show(activity, durationMs, newSerial = true)
            current.key == activity.key -> show(activity, durationMs, newSerial = false)
            else -> {
                queue.removeAll { it.first.key == activity.key }
                if (queue.size >= 6) queue.removeFirst()
                queue.addLast(activity to durationMs)
            }
        }
    }

    /** Change the alert on screen (or waiting) in place, e.g. to add reply suggestions once ready. */
    fun updateTransient(key: String, transform: (LiveActivity) -> LiveActivity) {
        transient.value?.let { (a, s) -> if (a.key == key) transient.value = transform(a) to s }
        val i = queue.indexOfFirst { it.first.key == key }
        if (i >= 0) queue[i] = transform(queue[i].first) to queue[i].second
    }

    /** Keep the current transient on screen a little longer (user is interacting with it). */
    fun holdTransient(extraMs: Long) {
        val current = transient.value?.first ?: return
        show(current, extraMs, newSerial = false)
    }

    fun dismissTransient() {
        transientJob?.cancel()
        transient.value = null
        next()
    }

    fun removeTransient(key: String) {
        queue.removeAll { it.first.key == key }
        if (transient.value?.first?.key == key) dismissTransient()
    }

    private fun show(activity: LiveActivity, durationMs: Long, newSerial: Boolean) {
        transientJob?.cancel()
        if (newSerial) serial++
        transient.value = activity to serial
        transientJob = scope.launch {
            delay(durationMs)
            transient.value = null
            next()
        }
    }

    private fun next() {
        val (a, d) = queue.removeFirstOrNull() ?: return
        scope.launch {
            delay(250) // let the collapse animation breathe between alerts
            if (transient.value == null) show(a, d, newSerial = true) else queue.addFirst(a to d)
        }
    }
}
