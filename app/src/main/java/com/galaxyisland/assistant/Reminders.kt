package com.galaxyisland.assistant

import com.galaxyisland.i18n.t
import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.galaxyisland.IslandApp
import com.galaxyisland.care.objects
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.settings.Feature
import com.galaxyisland.util.Notify
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class TriggerType { TIME, LEAVE, ARRIVE, CHARGING, HEADPHONES }

data class Reminder(
    val id: Long,
    val text: String,
    val type: TriggerType,
    val atMs: Long = 0L,
    /** Place name for LEAVE/ARRIVE: "home", "work" or "school". */
    val place: String = "",
) {
    fun describe(): String = when (type) {
        TriggerType.TIME -> {
            val z = Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault())
            val day = when (z.toLocalDate()) {
                LocalDate.now() -> t("today")
                LocalDate.now().plusDays(1) -> t("tomorrow")
                else -> z.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            }
            t("{0} at {1}", day, z.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")))
        }
        TriggerType.LEAVE -> t("when you leave {0}", t(Places.title(place)).lowercase())
        TriggerType.ARRIVE -> t("when you get to {0}", t(Places.title(place)).lowercase())
        TriggerType.CHARGING -> t("when you plug in your phone")
        TriggerType.HEADPHONES -> t("when you connect headphones")
    }
}

data class Place(val name: String, val lat: Double, val lng: Double)

object AssistantPrefs {
    private lateinit var appCtx: Context
    fun init(ctx: Context) { appCtx = ctx.applicationContext }
    private val p get() = appCtx.getSharedPreferences("assistant", Context.MODE_PRIVATE)
    var smartReplies: Boolean
        get() = p.getBoolean("smartReplies", true)
        set(v) { p.edit().putBoolean("smartReplies", v).apply() }
}

object Places {
    val NAMES = listOf("home", "work", "school")
    fun title(n: String) = when (n) { "home" -> "Home"; "work" -> "Work"; "school" -> "School"; else -> n }
}

/** Reminders you set in plain words. Stored only on this phone. */
object Reminders {
    private lateinit var appCtx: Context
    private val _list = MutableStateFlow<List<Reminder>>(emptyList())
    val list: StateFlow<List<Reminder>> = _list.asStateFlow()
    private val _places = MutableStateFlow<Map<String, Place>>(emptyMap())
    val places: StateFlow<Map<String, Place>> = _places.asStateFlow()
    const val ACTION_FIRE = "com.universeisland.reminder.FIRE"
    const val ACTION_GEOFENCE = "com.universeisland.reminder.GEOFENCE"
    private const val RADIUS_M = 150f

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        val p = appCtx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        _list.value = runCatching {
            JSONArray(p.getString("list", "[]")).objects().map {
                Reminder(it.getLong("id"), it.getString("text"), TriggerType.valueOf(it.getString("type")), it.optLong("at"), it.optString("place"))
            }
        }.getOrDefault(emptyList())
        _places.value = runCatching {
            JSONArray(p.getString("places", "[]")).objects().associate { it.getString("name") to Place(it.getString("name"), it.getDouble("lat"), it.getDouble("lng")) }
        }.getOrDefault(emptyMap())
    }

    private fun save() {
        appCtx.getSharedPreferences("reminders", Context.MODE_PRIVATE).edit()
            .putString("list", JSONArray(_list.value.map {
                JSONObject().put("id", it.id).put("text", it.text).put("type", it.type.name).put("at", it.atMs).put("place", it.place)
            }).toString())
            .putString("places", JSONArray(_places.value.values.map {
                JSONObject().put("name", it.name).put("lat", it.lat).put("lng", it.lng)
            }).toString())
            .apply()
    }

    /** @return null when it worked, otherwise what the user needs to do first. */
    fun add(ctx: Context, r: Reminder): String? {
        if (r.type == TriggerType.LEAVE || r.type == TriggerType.ARRIVE) {
            val place = _places.value[r.place] ?: return t("Save where {0} is first: go there and tap \"I'm here\" next to {1}.", t(Places.title(r.place)).lowercase(), t(Places.title(r.place)))
            if (!hasBackgroundLocation(ctx)) return t("Allow location \"All the time\" so the reminder works when the app is closed.")
            addGeofence(ctx, r, place)
        }
        _list.value = _list.value + r
        save()
        if (r.type == TriggerType.TIME) scheduleTime(ctx, r)
        return null
    }

    fun remove(ctx: Context, id: Long) {
        val r = _list.value.firstOrNull { it.id == id } ?: return
        _list.value = _list.value.filter { it.id != id }
        save()
        when (r.type) {
            TriggerType.TIME -> ctx.getSystemService(AlarmManager::class.java)?.cancel(timePi(ctx, r.id))
            TriggerType.LEAVE, TriggerType.ARRIVE ->
                runCatching { LocationServices.getGeofencingClient(ctx).removeGeofences(listOf(r.id.toString())) }
            else -> Unit
        }
    }

    fun fire(ctx: Context, id: Long) {
        val r = _list.value.firstOrNull { it.id == id } ?: return
        remove(ctx, id)
        Notify.post(ctx, 30_000 + (id % 9_000).toInt(), Notify.CH_REMINDER, "Reminder", r.text, Notify.openApp(ctx, "assistant", 41))
        IslandApp.instance.hub.flash(
            StatusAlert(StatusKind.INFO, r.text.replaceFirstChar { it.uppercase() }, "Reminder", feature = Feature.NOTIFICATIONS,
                key = "status:reminder:$id", contentIntent = Notify.openApp(ctx, "assistant", 42)),
            10_000,
        )
    }

    /** Charger or headphones connected. Called from SystemSignals. */
    fun onEvent(ctx: Context, type: TriggerType) {
        _list.value.filter { it.type == type }.forEach { fire(ctx, it.id) }
    }

    fun rescheduleAll(ctx: Context) {
        _list.value.forEach { r ->
            when (r.type) {
                TriggerType.TIME -> if (r.atMs < System.currentTimeMillis()) fire(ctx, r.id) else scheduleTime(ctx, r)
                TriggerType.LEAVE, TriggerType.ARRIVE -> _places.value[r.place]?.let { addGeofence(ctx, r, it) }
                else -> Unit
            }
        }
    }

    // ---- places ----

    fun hasLocation(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundLocation(ctx: Context) = hasLocation(ctx) &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Saves the current position as [name]. @return false if the location isn't available. */
    @SuppressLint("MissingPermission")
    suspend fun saveHere(ctx: Context, name: String): Boolean {
        if (!hasLocation(ctx)) return false
        val loc = runCatching {
            LocationServices.getFusedLocationProviderClient(ctx).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        }.getOrNull() ?: return false
        _places.value = _places.value + (name to Place(name, loc.latitude, loc.longitude))
        save()
        // Re-register reminders that use this place.
        _list.value.filter { it.place == name }.forEach { addGeofence(ctx, it, _places.value.getValue(name)) }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun addGeofence(ctx: Context, r: Reminder, p: Place) {
        if (!hasBackgroundLocation(ctx)) return
        val fence = Geofence.Builder()
            .setRequestId(r.id.toString())
            .setCircularRegion(p.lat, p.lng, RADIUS_M)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(if (r.type == TriggerType.LEAVE) Geofence.GEOFENCE_TRANSITION_EXIT else Geofence.GEOFENCE_TRANSITION_ENTER)
            .build()
        val req = GeofencingRequest.Builder()
            // Only real crossings count: setting "when I get home" while at home shouldn't fire at once.
            .setInitialTrigger(0)
            .addGeofence(fence)
            .build()
        runCatching { LocationServices.getGeofencingClient(ctx).addGeofences(req, geofencePi(ctx)) }
    }

    private fun geofencePi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 9_301, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_GEOFENCE),
            // Geofencing fills in the event, so this one has to be mutable.
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    // ---- time ----

    private fun timePi(ctx: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, (id % Int.MAX_VALUE).toInt(),
            Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun scheduleTime(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = timePi(ctx, r.id)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.atMs, pi)
        } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.atMs, pi)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Reminders.ACTION_FIRE -> Reminders.fire(ctx, intent.getLongExtra("id", -1))
            Reminders.ACTION_GEOFENCE -> {
                val ev = GeofencingEvent.fromIntent(intent) ?: return
                if (ev.hasError()) return
                ev.triggeringGeofences?.forEach { g -> g.requestId.toLongOrNull()?.let { Reminders.fire(ctx, it) } }
            }
        }
    }
}

/** Puts alarms and geofences back after a restart (Android clears them on reboot). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Reminders.rescheduleAll(ctx)
        com.galaxyisland.care.CareScheduler.rescheduleAll(ctx)
        com.galaxyisland.student.StudentScheduler.rescheduleAll(ctx)
    }
}
