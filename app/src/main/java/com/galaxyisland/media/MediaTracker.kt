package com.galaxyisland.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.galaxyisland.core.ActivityHub
import com.galaxyisland.model.MediaActivity
import com.galaxyisland.model.MediaCustomAction
import com.galaxyisland.util.toBitmap
import com.galaxyisland.util.AppInfoCache
import com.galaxyisland.util.shrinkTo
import com.galaxyisland.util.vividColor

/**
 * Follows every active MediaSession (Spotify, Samsung Music, YouTube Music, podcasts…) through the
 * public MediaSessionManager API. Requires notification-listener access, which is what lets
 * getActiveSessions() return sessions from other apps.
 */
class MediaTracker(
    private val context: Context,
    private val listener: ComponentName,
    private val hub: ActivityHub,
    private val appInfo: AppInfoCache,
) {
    private val main = Handler(Looper.getMainLooper())
    private val msm = context.getSystemService(MediaSessionManager::class.java)
    private val callbacks = mutableMapOf<MediaController, MediaController.Callback>()
    private var controllers: List<MediaController> = emptyList()
    private val lastPlayingAt = mutableMapOf<String, Long>()
    private var artCacheKey: Any? = null
    private var artCache: Pair<Bitmap?, Int?> = null to null
    private val lingerRunnable = Runnable { recompute() }
    private val iconCache = HashMap<String, Bitmap?>()

    /** The controller currently shown, so the island's buttons control the right app. */
    var active: MediaController? = null
        private set

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        bind(list ?: emptyList())
    }

    fun start() {
        try {
            msm?.addOnActiveSessionsChangedListener(sessionsListener, listener, main)
            bind(msm?.getActiveSessions(listener) ?: emptyList())
        } catch (_: SecurityException) {
            // Notification access not granted (yet). The listener restarts us when it is.
        }
    }

    fun stop() {
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessionsListener) }
        callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        callbacks.clear()
        controllers = emptyList()
        main.removeCallbacks(lingerRunnable)
        hub.remove(MediaActivity.KEY)
        active = null
    }

    private fun bind(list: List<MediaController>) {
        callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        callbacks.clear()
        controllers = list
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = recompute()
                override fun onMetadataChanged(metadata: MediaMetadata?) = recompute()
                override fun onSessionDestroyed() = recompute()
            }
            c.registerCallback(cb, main)
            callbacks[c] = cb
        }
        recompute()
    }

    private fun isPlaying(c: MediaController): Boolean {
        val s = c.playbackState?.state ?: return false
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING ||
            s == PlaybackState.STATE_FAST_FORWARDING || s == PlaybackState.STATE_REWINDING
    }

    fun recompute() {
        main.removeCallbacks(lingerRunnable)
        val now = SystemClock.elapsedRealtime()
        controllers.filter(::isPlaying).forEach { lastPlayingAt[it.packageName] = now }

        // Prefer something that is playing; otherwise keep a recently paused session visible
        // for a short while so the user can resume it from the island.
        val playing = controllers.firstOrNull(::isPlaying)
        val candidate = playing ?: controllers
            .filter { it.metadata != null && now - (lastPlayingAt[it.packageName] ?: 0L) < PAUSE_LINGER_MS }
            .maxByOrNull { lastPlayingAt[it.packageName] ?: 0L }

        if (candidate == null || candidate.metadata == null) {
            active = null
            hub.remove(MediaActivity.KEY)
            return
        }
        active = candidate
        hub.upsert(build(candidate))
        if (playing == null) {
            val left = PAUSE_LINGER_MS - (now - (lastPlayingAt[candidate.packageName] ?: now))
            main.postDelayed(lingerRunnable, left.coerceAtLeast(1000))
        }
    }

    private fun build(c: MediaController): MediaActivity {
        val md = c.metadata
        val st = c.playbackState
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val rawArt = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        // Shrinking + colour extraction only when the artwork actually changes.
        val key = rawArt?.let { System.identityHashCode(it) to (title + artist) }
        if (key != artCacheKey) {
            artCacheKey = key
            val small = rawArt?.shrinkTo(256)
            artCache = small to small?.vividColor()
        }
        val actions = st?.actions ?: 0L
        return MediaActivity(
            title = title,
            artist = artist,
            album = album,
            art = artCache.first,
            accentArgb = artCache.second,
            isPlaying = isPlaying(c),
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0,
            positionMs = st?.position?.coerceAtLeast(0) ?: 0,
            positionUpdatedAt = st?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            appLabel = appInfo.label(c.packageName),
            canSkipNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L || st == null,
            canSkipPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L || st == null,
            packageName = c.packageName,
            contentIntent = c.sessionActivity,
            customActions = customActionsOf(c, st),
            isVideo = c.packageName in VIDEO_APPS,
        )
    }

    /** The app's own extra buttons (like, shuffle, repeat, add to library…), with the app's icons. */
    private fun customActionsOf(c: MediaController, st: PlaybackState?): List<MediaCustomAction> {
        val list = st?.customActions ?: return emptyList()
        if (list.isEmpty()) return emptyList()
        val res = runCatching { context.packageManager.getResourcesForApplication(c.packageName) }.getOrNull()
        return list.take(2).map { ca ->
            val key = c.packageName + ":" + ca.icon
            val icon = iconCache.getOrPut(key) {
                if (res == null || ca.icon == 0) null
                else runCatching { res.getDrawable(ca.icon, null)?.toBitmap(72) }.getOrNull()
            }
            MediaCustomAction(ca.action, ca.name?.toString().orEmpty(), icon)
        }
    }

    fun skipBy(ms: Long) {
        val c = active ?: return
        val st = c.playbackState ?: return
        val now = SystemClock.elapsedRealtime()
        val pos = st.position + if (st.state == PlaybackState.STATE_PLAYING) ((now - st.lastPositionUpdateTime) * st.playbackSpeed).toLong() else 0L
        val dur = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val target = (pos + ms).coerceAtLeast(0).let { if (dur > 0) it.coerceAtMost(dur) else it }
        c.transportControls.seekTo(target)
    }

    fun custom(action: String) {
        active?.transportControls?.sendCustomAction(action, null)
    }

    fun playPause() {
        val c = active ?: return
        if (isPlaying(c)) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() = active?.transportControls?.skipToNext()
    fun previous() = active?.transportControls?.skipToPrevious()
    fun seekTo(ms: Long) = active?.transportControls?.seekTo(ms)

    companion object {
        const val PAUSE_LINGER_MS = 45_000L
        val VIDEO_APPS = setOf(
            "com.google.android.youtube", "com.google.android.apps.youtube.kids", "app.revanced.android.youtube",
            "com.netflix.mediaclient", "tv.twitch.android.app", "com.amazon.avod.thirdpartyclient",
            "com.disney.disneyplus", "com.wbd.stream", "com.hbo.hbonow", "com.samsung.android.video",
            "org.videolan.vlc", "com.mxtech.videoplayer.ad", "com.google.android.apps.youtube.creator",
            "com.sec.android.app.sbrowser", "com.android.chrome", "org.mozilla.firefox", "com.vimeo.android.videoapp",
            "com.zhiliaoapp.musically", "com.instagram.android", "com.facebook.katana", "com.plexapp.android",
            "com.google.android.videos", "com.skyshowtime.skyshowtime.google", "com.voyo.android", "com.markiza.voyo",
            "com.apple.atve.androidtv.appletv", "com.crunchyroll.crunchyroid", "com.brave.browser", "com.opera.browser",
        )
    }
}
