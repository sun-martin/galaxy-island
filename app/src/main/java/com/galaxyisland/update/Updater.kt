package com.galaxyisland.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val version: String, val number: Long, val apkUrl: String, val notes: String) : UpdateState
    data class Downloading(val version: String, val progress: Float) : UpdateState
    data class Ready(val version: String, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * One-tap updates from this app's GitHub Releases: one small request to check the latest version,
 * and the APK download when you tap Update. (The optional mini map also loads OpenStreetMap tiles.)
 */
object Updater {
    private const val API = "https://api.github.com/repos/sun-martin/galaxy-island/releases/latest"
    const val PAGE = "https://github.com/sun-martin/galaxy-island/releases/latest"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    fun installedNumber(ctx: Context): Long = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(0L)

    /** Checks at most once every 12 h unless [force]. */
    suspend fun check(ctx: Context, force: Boolean = false) {
        val prefs = ctx.getSharedPreferences("update", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("last", 0) < 12 * 3600_000L) {
            // Re-use the last known result so the card shows without a network request.
            val n = prefs.getLong("latestNumber", 0)
            if (n > installedNumber(ctx)) {
                _state.value = UpdateState.Available(
                    prefs.getString("latestVersion", "") ?: "", n, prefs.getString("latestUrl", "") ?: "", "",
                )
            }
            return
        }
        _state.value = UpdateState.Checking
        _state.value = withContext(Dispatchers.IO) {
            try {
                val c = (URL(API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000; readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val body = c.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name")                     // "v1.0.23"
                val number = tag.substringAfterLast('.').toLongOrNull() ?: 0L
                val assets = json.optJSONArray("assets")
                var url = ""
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.optString("name")
                    if (name == "UniverseIsland.apk" || (url.isEmpty() && name == "GalaxyIsland.apk")) url = a.optString("browser_download_url")
                }
                prefs.edit().putLong("last", now).putLong("latestNumber", number)
                    .putString("latestVersion", tag.removePrefix("v")).putString("latestUrl", url).apply()
                if (number > installedNumber(ctx) && url.isNotEmpty()) {
                    UpdateState.Available(tag.removePrefix("v"), number, url, json.optString("body"))
                } else UpdateState.UpToDate
            } catch (e: Exception) {
                UpdateState.Failed("Couldn't check for updates. Are you online?")
            }
        }
    }

    suspend fun download(ctx: Context, a: UpdateState.Available) {
        _state.value = UpdateState.Downloading(a.version, 0f)
        _state.value = withContext(Dispatchers.IO) {
            try {
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val out = File(dir, "UniverseIsland-${a.version}.apk")
                val c = (URL(a.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true; connectTimeout = 15_000; readTimeout = 30_000
                }
                val total = c.contentLengthLong.takeIf { it > 0 }
                c.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val r = input.read(buf)
                            if (r < 0) break
                            output.write(buf, 0, r)
                            done += r
                            if (total != null) _state.value = UpdateState.Downloading(a.version, done.toFloat() / total)
                        }
                    }
                }
                // Only hand the file to the installer if it is signed with the same key as this app
                // and is this app. A tampered or foreign APK is deleted instead.
                if (!isTrustedApk(ctx, out)) {
                    out.delete()
                    UpdateState.Failed("The downloaded file isn't a genuine Universe Island build, so it wasn't installed.")
                } else UpdateState.Ready(a.version, out)
            } catch (e: Exception) {
                UpdateState.Failed("Download failed. Try again, or use the download page.")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isTrustedApk(ctx: Context, apk: File): Boolean = runCatching {
        val pm = ctx.packageManager
        val flag = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        val downloaded = pm.getPackageArchiveInfo(apk.path, flag) ?: return false
        if (downloaded.packageName != ctx.packageName) return false
        fun sha(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        val mine = pm.getPackageInfo(ctx.packageName, flag).signingInfo?.apkContentsSigners?.map { sha(it.toByteArray()) }?.toSet()
        val theirs = downloaded.signingInfo?.apkContentsSigners?.map { sha(it.toByteArray()) }?.toSet()
        !mine.isNullOrEmpty() && mine == theirs
    }.getOrDefault(false)

    /** Version 1.0.37 briefly installed as a separate app under this name; offer to remove it. */
    const val OLD_PACKAGE = "com.universeisland"

    fun oldVersionInstalled(ctx: Context): Boolean =
        ctx.packageName != OLD_PACKAGE &&
            runCatching { ctx.packageManager.getPackageInfo(OLD_PACKAGE, 0); true }.getOrDefault(false)

    fun uninstallOld(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:$OLD_PACKAGE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** @return false if the user first has to allow installing from Universe Island (settings opened). */
    /** True while the user is in "Install unknown apps" settings because of us. */
    var awaitingPermission = false
        private set

    fun install(ctx: Context, file: File): Boolean {
        awaitingPermission = false
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            awaitingPermission = true
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
