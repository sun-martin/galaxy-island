package com.galaxyisland.care

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.galaxyisland.ai.OnDeviceAi
import com.galaxyisland.i18n.t
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

data class Turn(val fromUser: Boolean, val text: String)

/**
 * A friendly conversation partner for Simple mode. Practical questions (medicines, time, calling
 * family) are answered directly. Everything else goes to Gemini Nano on the phone when it's
 * available, or to a small set of warm built-in answers when it isn't.
 */
object Companion {
    sealed interface Result {
        val reply: String
        data class Say(override val reply: String) : Result
        data class Call(override val reply: String, val contact: FamilyContact) : Result
    }

    private var fallbackTurn = 0

    suspend fun answer(ctx: Context, said: String, history: List<Turn>): Result {
        val low = said.lowercase(Locale.ROOT).trim()
        val d = CareStore.current
        fun has(vararg w: String) = w.any { it.isNotBlank() && low.contains(it) }

        // Needs help: call the first family member and tell everyone.
        if (has("i need help", "call for help", "help me please", "emergency", "potrebujem pomoc", "zavolaj pomoc", "pomôž mi", "pomoz mi", "núdza")) {
            val first = d.family.firstOrNull()
            if (first != null) {
                FamilyAlert.send(ctx, t("Universe Island: {0} asked for help just now. Please call them.", d.userName.ifBlank { t("Your family member") }), t("You asked for help"))
                return Result.Call(t("I'm calling {0} now and letting your family know. If it's an emergency, call 112.", first.name), first)
            }
            return Result.Say(t("If it's an emergency, please call 112. You can add family members in settings so I can call them."))
        }

        // "Call Peter"
        if (has("call ", "zavolaj ", "vytoč ")) {
            val c = d.family.firstOrNull { low.contains(it.name.lowercase(Locale.ROOT)) }
                ?: d.family.firstOrNull { c -> c.name.lowercase(Locale.ROOT).split(' ').any { part -> part.length > 2 && low.contains(part.take(4)) } }
            if (c != null) return Result.Call(t("Calling {0}.", c.name), c)
        }

        // Medicines
        val doses = CareStore.todaysDoses()
        if (has("took my", "have taken", "i took", "vzal som", "vzala som", "užil som", "užila som", "zobral som", "zobrala som") && doses.isNotEmpty()) {
            val now = LocalTime.now()
            val due = doses.filter { it.third == null && !it.second.isAfter(now.plusMinutes(60)) }
            val match = due.firstOrNull { low.contains(it.first.name.lowercase(Locale.ROOT)) } ?: due.lastOrNull()
            if (match != null) {
                CareStore.markTaken(LocalDate.now(), match.first.id, match.second)
                return Result.Say(t("Well done. I've marked your {0} for {1} as taken.", match.first.name, match.second.format(HHMM)))
            }
        }
        if (has("medicine", "medication", "pill", "tablet", "liek", "lék", "lek", "lijek", "lijekov", "лек", "φάρμακ", "medic", "farmac", "leki", "ilaç", "tablet")) {
            if (doses.isEmpty()) return Result.Say(t("You haven't added any medicines yet."))
            val open = doses.filter { it.third == null }
            val next = open.firstOrNull { it.second.isAfter(LocalTime.now()) }
            val missed = open.filter { !it.second.isAfter(LocalTime.now()) }
            return Result.Say(buildString {
                append(
                    if (missed.isEmpty()) t("You've taken everything that was due today.")
                    else t("You haven't confirmed {0} yet.", missed.joinToString { t("{0} at {1}", it.first.name, it.second.format(HHMM)) })
                )
                if (next != null) append(" ").append(t("Next is {0} at {1}.", next.first.name, next.second.format(HHMM)))
            }.trim())
        }

        // Time and date
        if (has("what time", "koľko je hodín", "kolko je hodin", "čas", t("What time is it?").lowercase().trimEnd('?'))) {
            return Result.Say(t("It's {0}.", LocalTime.now().format(HHMM)))
        }
        if (has("what day", "date today", "aký je dnes", "aky je dnes", "dátum", "datum", t("What day is it today?").lowercase().trimEnd('?'))) {
            val f = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
            return Result.Say(t("Today is {0}.", LocalDate.now().format(f)))
        }

        // Open conversation: Gemini Nano on the phone.
        val name = d.userName.ifBlank { null }
        val prompt = buildString {
            appendLine("You are a warm, patient companion talking with an older person${name?.let { " called $it" } ?: ""} on their phone.")
            appendLine("Use short, simple sentences (at most 3). Be kind and curious and ask a gentle follow-up question.")
            appendLine("Reply in ${com.galaxyisland.i18n.I18n.languageName()} unless they clearly write in another language. Never give medical advice; suggest asking their doctor or family instead.")
            appendLine("It is ${LocalTime.now().format(HHMM)} on ${LocalDate.now().dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }}.")
            history.takeLast(8).forEach { appendLine((if (it.fromUser) "Them: " else "You: ") + it.text) }
            appendLine("Them: $said")
            append("You:")
        }
        OnDeviceAi.ask(prompt)?.let { return Result.Say(it.removePrefix("You:").trim()) }

        // Built-in answers when Gemini Nano isn't available.
        if (has("hello", "hi ", "good morning", "dobré ráno", "dobre rano", "ahoj", "dobrý deň", "dobry den", t("Hello").lowercase())) {
            return Result.Say(if (name != null) t("Hello, {0}! How are you feeling today?", name) else t("Hello! How are you feeling today?"))
        }
        if (has("sad", "lonely", "alone", "smutn", "sám", "sama", "osamel")) {
            return Result.Say(t("I'm sorry you feel that way. Would you like me to call someone from your family? Or tell me what's on your mind."))
        }
        if (has("tired", "unavená", "unavený", "unavena", "unaveny", "spal", "spala")) {
            return Result.Say(t("Rest is important. Have you had enough water today?"))
        }
        val pool = listOf(
            "That's interesting. Tell me more.",
            "I'm listening. How does that make you feel?",
            "Thank you for telling me. What else happened today?",
            "Have you spoken with your family today?",
        )
        return Result.Say(t(pool[fallbackTurn++ % pool.size]))
    }

    fun dial(ctx: Context, c: FamilyContact) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
