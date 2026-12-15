package com.galaxyisland.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.galaxyisland.model.ChargingActivity
import com.galaxyisland.model.StatusAlert
import com.galaxyisland.model.StatusKind
import com.galaxyisland.settings.Feature
import com.galaxyisland.settings.SettingsRepository

/**
 * Battery, charger, audio-device, Wi-Fi and volume events. Uses only runtime-registered receivers
 * and callbacks, so it costs nothing while no host service is alive.
 */
class SystemSignals(
    private val context: Context,
    private val hub: ActivityHub,
    private val settings: SettingsRepository,
) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val batteryManager = context.getSystemService(BatteryManager::class.java)
    private val camera = context.getSystemService(android.hardware.camera2.CameraManager::class.java)
    private val torchOn = HashSet<String>()

    /** Flashlight switched on by any app or the quick panel → shown on the island until it's off. */
    private val torchCallback = object : android.hardware.camera2.CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (enabled) torchOn += cameraId else torchOn -= cameraId
            if (torchOn.isEmpty()) hub.remove(com.galaxyisland.model.FlashlightActivity.KEY)
            else hub.upsert(com.galaxyisland.model.FlashlightActivity())
        }
    }

    private var lastRinger = -1
    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
            if (mode == lastRinger || mode < 0) return
            val first = lastRinger < 0
            lastRinger = mode
            if (first && warmingUp()) return
            hub.flash(
                StatusAlert(
                    StatusKind.RINGER, com.galaxyisland.util.QuickActions.ringerLabel(mode), "",
                    connected = mode == AudioManager.RINGER_MODE_NORMAL, feature = Feature.VOLUME,
                ),
                1800,
            )
        }
    }

    private var refs = 0
    private var registeredAt = 0L

    private var lastPlugged: Boolean? = null
    private var lastLevel = -1
    private var fullAnnounced = false
    private var lowAnnounced = 100
    private var lastVolume = -1

    fun acquire() {
        refs++
        if (refs == 1) start()
    }

    fun release() {
        refs = (refs - 1).coerceAtLeast(0)
        if (refs == 0) stop()
    }

    private fun start() {
        registeredAt = SystemClock.elapsedRealtime()
        val batteryFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(context, batteryReceiver, batteryFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(
            context, volumeReceiver, IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            context, ringerReceiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        runCatching { camera?.registerTorchCallback(torchCallback, main) }
        lastVolume = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        audio?.registerAudioDeviceCallback(deviceCallback, main)
        try {
            val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            connectivity?.registerNetworkCallback(req, wifiCallback, main)
        } catch (_: Exception) { }
    }

    private fun stop() {
        runCatching { context.unregisterReceiver(batteryReceiver) }
        runCatching { context.unregisterReceiver(volumeReceiver) }
        runCatching { context.unregisterReceiver(ringerReceiver) }
        runCatching { camera?.unregisterTorchCallback(torchCallback) }
        hub.remove(com.galaxyisland.model.FlashlightActivity.KEY)
        runCatching { audio?.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { connectivity?.unregisterNetworkCallback(wifiCallback) }
        hub.remove(ChargingActivity.KEY)
        lastPlugged = null
    }

    /** True for a short window after registration, when callbacks replay the current state. */
    private fun warmingUp() = SystemClock.elapsedRealtime() - registeredAt < 2500

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            // POWER_CONNECTED/DISCONNECTED carry no extras: read the sticky battery intent instead.
            val b = if (intent.action == Intent.ACTION_BATTERY_CHANGED) intent
            else c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
            onBattery(b)
        }
    }

    private fun onBattery(b: Intent) {
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) level * 100 / scale else return
        val status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugType = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val plugged = plugType != 0
        val full = status == BatteryManager.BATTERY_STATUS_FULL || (plugged && pct >= 100)
        val tempRaw = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val temp = if (tempRaw == Int.MIN_VALUE) null else tempRaw / 10f
        val source = when (plugType) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            8 /* BATTERY_PLUGGED_DOCK, API 33 */ -> "Dock"
            else -> "Battery"
        }
        val remaining = runCatching { batteryManager?.computeChargeTimeRemaining() ?: -1 }.getOrDefault(-1)
        val minutes = if (plugged && remaining > 0) remaining / 60000 else null
        val activity = ChargingActivity(
            level = pct, isCharging = plugged && !full, isFull = full, source = source,
            temperatureC = temp, minutesToFull = minutes, contentIntent = null,
        )
        val cfg = settings.current
        val wasPlugged = lastPlugged

        if (plugged) {
            if (cfg.chargingPersistent) hub.upsert(activity) else hub.remove(ChargingActivity.KEY)
            if (wasPlugged == false) {
                hub.flash(activity, 3500)
                com.galaxyisland.assistant.Reminders.onEvent(context, com.galaxyisland.assistant.TriggerType.CHARGING)
                fullAnnounced = full
            } else if (wasPlugged == null) {
                fullAnnounced = full
            }
            if (full && !fullAnnounced) {
                fullAnnounced = true
                hub.flash(
                    StatusAlert(StatusKind.BATTERY_FULL, "Fully charged", com.galaxyisland.i18n.t("{0}% · you can unplug", pct), 1f,
                        feature = Feature.CHARGING),
                    4000,
                )
            }
            lowAnnounced = 100
        } else {
            hub.remove(ChargingActivity.KEY)
            if (wasPlugged == true) {
                hub.flash(
                    StatusAlert(StatusKind.CHARGER, "Charger disconnected", "$pct%", pct / 100f,
                        connected = false, feature = Feature.CHARGING),
                    2500,
                )
            }
            fullAnnounced = false
            val threshold = when { pct <= 5 -> 5; pct <= 15 -> 15; else -> 100 }
            if (threshold < lowAnnounced && wasPlugged != null && lastLevel > pct) {
                hub.flash(
                    StatusAlert(StatusKind.BATTERY_LOW, "Low battery", com.galaxyisland.i18n.t("{0}% remaining", pct), pct / 100f,
                        feature = Feature.BATTERY),
                    4500,
                )
            }
            lowAnnounced = threshold
        }
        lastPlugged = plugged
        lastLevel = pct
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
            if (stream != AudioManager.STREAM_MUSIC) return
            val am = audio ?: return
            val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (v == lastVolume) return
            lastVolume = v
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val frac = v.toFloat() / max
            hub.flash(
                StatusAlert(
                    StatusKind.VOLUME, "Volume", "${(frac * 100).toInt()}%", frac,
                    connected = v > 0, feature = Feature.VOLUME,
                ),
                1800,
            )
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (warmingUp()) return
            announce(added, connected = true)
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            announce(removed, connected = false)
        }
    }

    private fun announce(devices: Array<out AudioDeviceInfo>, connected: Boolean) {
        val d = devices.firstOrNull { it.isSink && it.type in HEADSET_TYPES } ?: return
        val bluetooth = d.type in BT_TYPES
        if (connected) com.galaxyisland.assistant.Reminders.onEvent(context, com.galaxyisland.assistant.TriggerType.HEADPHONES)
        val name = d.productName?.toString()?.takeIf { it.isNotBlank() && it != android.os.Build.MODEL }
            ?: if (bluetooth) "Bluetooth audio" else "Headphones"
        hub.flash(
            StatusAlert(
                kind = if (bluetooth) StatusKind.BLUETOOTH else StatusKind.HEADPHONES,
                title = name,
                subtitle = if (connected) "Connected" else "Disconnected",
                connected = connected,
                feature = Feature.DEVICES,
            ),
            2800,
        )
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        private val networks = mutableSetOf<Network>()

        override fun onAvailable(network: Network) {
            val first = networks.isEmpty()
            networks += network
            if (first && !warmingUp()) {
                hub.flash(StatusAlert(StatusKind.WIFI, "Wi-Fi", "Connected", feature = Feature.WIFI), 2200)
            }
        }

        override fun onLost(network: Network) {
            networks -= network
            if (networks.isEmpty()) {
                hub.flash(
                    StatusAlert(StatusKind.WIFI, "Wi-Fi", "Disconnected", connected = false, feature = Feature.WIFI),
                    2200,
                )
            }
        }
    }

    companion object {
        // Sent by the system on every stream volume change. Not part of the public SDK constants
        // but stable since Android 4 and the only callback-based way to observe volume keys.
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"

        private val BT_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )
        private val HEADSET_TYPES = BT_TYPES + setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}
