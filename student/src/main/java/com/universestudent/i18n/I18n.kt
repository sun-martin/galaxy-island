package com.universestudent.i18n

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/**
 * The app's languages. Text is written in English in the code and translated where it's shown:
 * [t] looks the English text up in assets/i18n/<code>.json and falls back to English.
 *
 * Numbers inside a text are matched as "#", so "Every 8 s" finds the entry "Every # s" and the
 * translation gets the 8 back. Names and other words are passed as {0}, {1}… with [t] varargs.
 */
object I18n {
    data class Lang(val code: String, val native: String, val english: String)

    val LANGS = listOf(
        Lang("en", "English", "English"),
        Lang("sk", "Slovenčina", "Slovak"),
        Lang("cs", "Čeština", "Czech"),
        Lang("pl", "Polski", "Polish"),
        Lang("de", "Deutsch", "German"),
        Lang("it", "Italiano", "Italian"),
        Lang("ro", "Română", "Romanian"),
        Lang("fr", "Français", "French"),
        Lang("es", "Español", "Spanish"),
        Lang("pt", "Português", "Portuguese"),
        Lang("ga", "Gaeilge", "Irish"),
        Lang("hr", "Hrvatski", "Croatian"),
        Lang("sr", "Srpski", "Serbian"),
        Lang("bs", "Bosanski", "Bosnian"),
        Lang("sl", "Slovenščina", "Slovenian"),
        Lang("bg", "Български", "Bulgarian"),
        Lang("mk", "Македонски", "Macedonian"),
        Lang("sq", "Shqip", "Albanian"),
        Lang("el", "Ελληνικά", "Greek"),
    )

    /** Compose reads this, so changing the language redraws every screen. */
    var code by mutableStateOf("en")
        private set

    private var table: Map<String, String> = emptyMap()
    private lateinit var appCtx: Context
    private val NUM = Regex("\\d+(?:[.,]\\d+)?")

    /** True once the user picked a language (or the system language was set for this app). */
    var chosen = false
        private set

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        val prefs = appCtx.getSharedPreferences("lang", Context.MODE_PRIVATE)
        val saved = prefs.getString("code", null)
        // Language picked for this app in Android settings (Settings → Apps → Universe Student → Language)
        val perApp = if (Build.VERSION.SDK_INT >= 33)
            runCatching { appCtx.getSystemService(LocaleManager::class.java)?.applicationLocales?.get(0)?.language }.getOrNull()
        else null
        val c = when {
            perApp != null && LANGS.any { it.code == perApp } -> perApp
            saved != null -> saved
            else -> systemMatch()
        }
        chosen = saved != null || perApp != null
        load(c)
    }

    /** The phone's language if the app has it, else English. */
    fun systemMatch(): String {
        val sys = Locale.getDefault().language.let { if (it == "in") "id" else it }
        // Montenegrin phones report "sr"/"cnr"; Bosnian may come as "bs".
        return LANGS.firstOrNull { it.code == sys }?.code ?: if (sys == "cnr") "sr" else "en"
    }

    fun set(ctx: Context, c: String) {
        ctx.applicationContext.getSharedPreferences("lang", Context.MODE_PRIVATE).edit().putString("code", c).apply()
        chosen = true
        load(c)
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching {
                ctx.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(c)
            }
        }
    }

    private fun load(c: String) {
        table = if (c == "en") emptyMap() else runCatching {
            val o = JSONObject(appCtx.assets.open("i18n/$c.json").bufferedReader().use { it.readText() })
            buildMap { o.keys().forEach { k -> put(k, o.getString(k)) } }
        }.getOrDefault(emptyMap())
        // Dates, weekdays and number formats follow the app language too.
        runCatching { Locale.setDefault(Locale.forLanguageTag(if (c == "sr") "sr-Latn" else c)) }
        code = c
    }

    /** English name of the app language, for AI prompts ("Slovak"). */
    fun languageName(): String = LANGS.firstOrNull { it.code == code }?.english ?: "English"

    /** Language tag for speech recognition and text-to-speech. */
    fun localeTag(): String = when (code) {
        "sr" -> "sr-Latn-RS"
        "en" -> Locale.getDefault().toLanguageTag().takeIf { it.startsWith("en") } ?: "en-US"
        else -> code
    }

    fun tr(s: String): String {
        @Suppress("UNUSED_VARIABLE") val c = code // read the state so Compose redraws on change
        if (table.isEmpty() || s.isEmpty()) return s
        table[s]?.let { return it }
        // Numbers: "Every 8 s" -> "Every # s"
        if (!NUM.containsMatchIn(s)) return s
        val nums = NUM.findAll(s).map { it.value }.toList()
        val tpl = table[NUM.replace(s, "#")] ?: return s
        var i = 0
        return buildString {
            for (ch in tpl) {
                if (ch == '#' && i < nums.size) append(nums[i++]) else append(ch)
            }
        }
    }
}

/** Translate an English UI text. Unknown text is returned unchanged. */
fun t(s: String): String = I18n.tr(s)

/** Translate a text with {0}, {1}… filled in, e.g. t("Call {0}", name). */
fun t(s: String, vararg args: Any?): String {
    var out = I18n.tr(s)
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString() ?: "") }
    return out
}

/** Translate if the value is a String (handy for nullable subtitles). */
fun tn(s: String?): String? = s?.let { I18n.tr(it) }
