package com.galaxyisland.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Every kind of live activity the island can show. Users can switch each one off. */
enum class Feature(val title: String, val description: String) {
    MEDIA("Music & media", "Spotify, Samsung Music, YouTube Music and any app with a media session"),
    CALLS("Calls", "Incoming and ongoing calls from the phone app, WhatsApp, Telegram, Messenger…"),
    NOTIFICATIONS("Notifications", "New messages and alerts from your apps"),
    TIMER("Timer & stopwatch", "Built-in timer/stopwatch plus clock apps that show a running timer"),
    CHARGING("Charging", "Charger connected, charging level, fully charged"),
    NAVIGATION("Navigation", "Google Maps, Waze and other turn-by-turn navigation"),
    RECORDING("Screen recording", "Shows while a screen recorder is running"),
    PROGRESS("Downloads & installs", "Download and app-installation progress"),
    LIVE_UPDATES("Rides, deliveries & live updates", "Bolt, Uber, Wolt, Glovo, sports scores and Android 16 Live Updates"),
    DEVICES("Bluetooth & headphones", "Headphones or Bluetooth audio connected / disconnected"),
    VOLUME("Volume", "Media volume level when you press the volume keys"),
    WIFI("Wi-Fi", "Wi-Fi connected / disconnected"),
    HANDSFREE("Scroll Pilot feedback", "Confirms voice and motion commands"),
    BATTERY("Battery alerts", "Low battery warnings at 15% and 5%"),
}

enum class Appearance(val title: String) { BLACK("Black (OLED)"), AUTO("Follow system"), LIGHT("Light") }

enum class IslandStyle(val title: String, val description: String) {
    CLASSIC("Classic", "Pure black pill, like the original"),
    GLOW("Glow", "Soft accent glow around the island"),
    OUTLINE("Outline", "Thin accent outline, great on dark wallpapers"),
    GLASS("Glass", "Subtle sheen and depth"),
}

data class IslandConfig(
    val enabled: Boolean = true,
    val features: Set<Feature> = Feature.entries.toSet(),
    val scale: Float = 1f,
    val offsetYdp: Int = 0,
    val offsetXdp: Int = 0,
    val widthExtraDp: Int = 0,
    /** Added to the pill height (dp). Negative = slimmer. */
    val heightExtraDp: Int = 0,
    val animationSpeed: Float = 1f,
    val bounciness: Float = 0.55f,
    val autoCollapseSec: Int = 6,
    val notificationSec: Int = 5,
    val appearance: Appearance = Appearance.BLACK,
    val accent: Long = 0xFF3E91FFL,
    val style: IslandStyle = IslandStyle.CLASSIC,
    val showWhenIdle: Boolean = false,
    val showNotificationContent: Boolean = true,
    val hideContentWhenLocked: Boolean = true,
    val haptics: Boolean = true,
    /** Tap opens the big island (long-press opens the app). Off = iPhone behaviour. */
    val tapToExpand: Boolean = true,
    /** Tap the idle island for flashlight, screenshot, camera, sound mode, timer. */
    val quickActions: Boolean = true,
    /** Live OpenStreetMap mini map of your position in the expanded navigation island. */
    val navMiniMap: Boolean = false,
    /** Samsung-style edge lighting and ripple when the island opens. */
    val edgeLighting: Boolean = true,
    /** Hands-free scrolling in feed apps. */
    val handsFree: Boolean = false,
    val handsFreeVoice: Boolean = true,
    val handsFreeMotion: Boolean = true,
    val handsFreeWave: Boolean = false,
    val handsFreeShake: Boolean = true,
    /** 0..1, higher = reacts more readily. */
    val voiceSensitivity: Float = 0.5f,
    /** Only react to commands that start with "island" / "ostrov". */
    val voiceWakeWord: Boolean = false,
    /** Seconds between swipes when auto-scroll is on. */
    val autoScrollSec: Int = 12,
    /** Auto-scroll switches itself off after this many minutes (0 = never). */
    val autoScrollLimitMin: Int = 30,
    val flickSensitivity: Float = 0.5f,
    val shakeSensitivity: Float = 0.5f,
    val handsFreeApps: Set<String> = com.galaxyisland.handsfree.HandsFreeController.SUPPORTED_APPS.keys.toSet(),
    val hideInLandscape: Boolean = true,
    val realVisualizer: Boolean = false,
    val chargingPersistent: Boolean = false,
    val excludedApps: Set<String> = emptySet(),
    /** Manual camera position from "Locate front camera", in portrait screen px; -1 = automatic. */
    val camX: Int = -1,
    val camY: Int = -1,
    val camD: Int = -1,
    /** Screen width when calibrated, so a resolution change (FHD+/QHD+) rescales it. */
    val camRefW: Int = -1,
) {
    val hasManualCamera get() = camX >= 0 && camY >= 0 && camD > 0 && camRefW > 0

    fun has(feature: Feature) = feature == Feature.HANDSFREE || feature in features
}

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("island_settings", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(load())
    val config: StateFlow<IslandConfig> = _config.asStateFlow()

    val current: IslandConfig get() = _config.value

    fun update(transform: (IslandConfig) -> IslandConfig) {
        val next = transform(_config.value)
        _config.value = next
        save(next)
    }

    fun reset() = update {
        IslandConfig(excludedApps = it.excludedApps, camX = it.camX, camY = it.camY, camD = it.camD, camRefW = it.camRefW)
    }

    private fun load(): IslandConfig {
        val d = IslandConfig()
        val featureNames = prefs.getStringSet("features", null)
        return IslandConfig(
            enabled = prefs.getBoolean("enabled", d.enabled),
            features = (featureNames?.mapNotNull { n -> Feature.entries.firstOrNull { it.name == n } }?.toSet()
                ?: d.features) + (if (prefs.contains("featLive")) emptySet() else setOf(Feature.LIVE_UPDATES)),
            scale = prefs.getFloat("scale", d.scale),
            offsetYdp = prefs.getInt("offsetY", d.offsetYdp),
            offsetXdp = prefs.getInt("offsetX", d.offsetXdp),
            widthExtraDp = prefs.getInt("widthExtra", d.widthExtraDp),
            heightExtraDp = prefs.getInt("heightExtra", d.heightExtraDp),
            animationSpeed = prefs.getFloat("animSpeed", d.animationSpeed),
            bounciness = prefs.getFloat("bounce", d.bounciness),
            autoCollapseSec = prefs.getInt("autoCollapse", d.autoCollapseSec),
            notificationSec = prefs.getInt("notifSec", d.notificationSec),
            appearance = enumOr(prefs.getString("appearance", null), d.appearance),
            accent = prefs.getLong("accent", d.accent),
            style = enumOr(prefs.getString("style", null), d.style),
            showWhenIdle = prefs.getBoolean("showIdle", d.showWhenIdle),
            showNotificationContent = prefs.getBoolean("notifContent", d.showNotificationContent),
            hideContentWhenLocked = prefs.getBoolean("hideLocked", d.hideContentWhenLocked),
            haptics = prefs.getBoolean("haptics", d.haptics),
            tapToExpand = prefs.getBoolean("tapExpand", d.tapToExpand),
            quickActions = prefs.getBoolean("quick", d.quickActions),
            navMiniMap = prefs.getBoolean("navMap", d.navMiniMap),
            edgeLighting = prefs.getBoolean("edgeLight", d.edgeLighting),
            handsFree = prefs.getBoolean("hf", d.handsFree),
            handsFreeVoice = prefs.getBoolean("hfVoice", d.handsFreeVoice),
            handsFreeMotion = prefs.getBoolean("hfMotion", d.handsFreeMotion),
            handsFreeWave = prefs.getBoolean("hfWave", d.handsFreeWave),
            handsFreeShake = prefs.getBoolean("hfShake", d.handsFreeShake),
            voiceSensitivity = prefs.getFloat("sensVoice", d.voiceSensitivity),
            voiceWakeWord = prefs.getBoolean("wake", d.voiceWakeWord),
            autoScrollSec = prefs.getInt("autoSec", d.autoScrollSec),
            autoScrollLimitMin = prefs.getInt("autoLimit", d.autoScrollLimitMin),
            flickSensitivity = prefs.getFloat("sensFlick", d.flickSensitivity),
            shakeSensitivity = prefs.getFloat("sensShake", d.shakeSensitivity),
            // v2: all supported apps on by default (earlier builds only had Instagram).
            handsFreeApps = prefs.getStringSet("hfApps2", null)?.toSet() ?: d.handsFreeApps,
            hideInLandscape = prefs.getBoolean("hideLandscape", d.hideInLandscape),
            realVisualizer = prefs.getBoolean("realViz", d.realVisualizer),
            chargingPersistent = prefs.getBoolean("chargePersist", d.chargingPersistent),
            excludedApps = prefs.getStringSet("excluded", null)?.toSet() ?: d.excludedApps,
            camX = prefs.getInt("camX", -1),
            camY = prefs.getInt("camY", -1),
            camD = prefs.getInt("camD", -1),
            camRefW = prefs.getInt("camRefW", -1),
        )
    }

    private fun save(c: IslandConfig) {
        prefs.edit()
            .putBoolean("enabled", c.enabled)
            .putStringSet("features", c.features.map { it.name }.toSet())
            .putBoolean("featLive", true)
            .putFloat("scale", c.scale)
            .putInt("offsetY", c.offsetYdp)
            .putInt("offsetX", c.offsetXdp)
            .putInt("widthExtra", c.widthExtraDp)
            .putInt("heightExtra", c.heightExtraDp)
            .putFloat("animSpeed", c.animationSpeed)
            .putFloat("bounce", c.bounciness)
            .putInt("autoCollapse", c.autoCollapseSec)
            .putInt("notifSec", c.notificationSec)
            .putString("appearance", c.appearance.name)
            .putLong("accent", c.accent)
            .putString("style", c.style.name)
            .putBoolean("showIdle", c.showWhenIdle)
            .putBoolean("notifContent", c.showNotificationContent)
            .putBoolean("hideLocked", c.hideContentWhenLocked)
            .putBoolean("haptics", c.haptics)
            .putBoolean("tapExpand", c.tapToExpand)
            .putBoolean("quick", c.quickActions)
            .putBoolean("navMap", c.navMiniMap)
            .putBoolean("edgeLight", c.edgeLighting)
            .putBoolean("hf", c.handsFree)
            .putBoolean("hfVoice", c.handsFreeVoice)
            .putBoolean("hfMotion", c.handsFreeMotion)
            .putBoolean("hfWave", c.handsFreeWave)
            .putBoolean("hfShake", c.handsFreeShake)
            .putFloat("sensVoice", c.voiceSensitivity)
            .putBoolean("wake", c.voiceWakeWord)
            .putInt("autoSec", c.autoScrollSec)
            .putInt("autoLimit", c.autoScrollLimitMin)
            .putFloat("sensFlick", c.flickSensitivity)
            .putFloat("sensShake", c.shakeSensitivity)
            .putStringSet("hfApps2", c.handsFreeApps)
            .putBoolean("hideLandscape", c.hideInLandscape)
            .putBoolean("realViz", c.realVisualizer)
            .putBoolean("chargePersist", c.chargingPersistent)
            .putStringSet("excluded", c.excludedApps)
            .putInt("camX", c.camX)
            .putInt("camY", c.camY)
            .putInt("camD", c.camD)
            .putInt("camRefW", c.camRefW)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
