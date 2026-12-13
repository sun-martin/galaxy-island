package com.galaxyisland.care

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.galaxyisland.ai.OnDeviceAi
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
        val t = said.lowercase(Locale.ROOT).trim()
        val d = CareStore.current
        fun has(vararg w: String) = w.any { t.contains(it) }
        val slovak = has("ď", "č", "š", "ž", "ľ", "ť", "ň", "ý", "á", "é", "í", "ú", "ô") ||
            has("som", "mám", "prosím", "ďakujem", "lieky", "koľko", "dnes", "zavolaj")

        // Needs help: call the first family member and tell everyone.
        if (has("i need help", "call for help", "help me please", "emergency", "potrebujem pomoc", "zavolaj pomoc", "pomôž mi", "pomoz mi", "núdza")) {
            val first = d.family.firstOrNull()
            if (first != null) {
                FamilyAlert.send(ctx, "Universe Island: ${d.userName.ifBlank { "Your family member" }} asked for help just now. Please call them.", "You asked for help")
                return Result.Call(
                    if (slovak) "Volám ${first.name} a dávam vedieť rodine. Ak ide o život, volajte 112." else "I'm calling ${first.name} now and letting your family know. If it's an emergency, call 112.",
                    first,
                )
            }
            return Result.Say(if (slovak) "Ak ide o núdzu, volajte 112. Rodinu si môžete pridať v nastaveniach." else "If it's an emergency, please call 112. You can add family members in settings so I can call them.")
        }

        // "Call Peter"
        if (has("call ", "zavolaj ", "vytoč ")) {
            val c = d.family.firstOrNull { t.contains(it.name.lowercase(Locale.ROOT)) }
                ?: d.family.firstOrNull { c -> c.name.lowercase(Locale.ROOT).split(' ').any { part -> part.length > 2 && t.contains(part.take(4)) } }
            if (c != null) return Result.Call(if (slovak) "Volám ${c.name}." else "Calling ${c.name}.", c)
        }

        // Medicines
        val doses = CareStore.todaysDoses()
        if (has("took my", "have taken", "i took", "vzal som", "vzala som", "užil som", "užila som", "zobral som", "zobrala som") && doses.isNotEmpty()) {
            val now = LocalTime.now()
            val due = doses.filter { it.third == null && !it.second.isAfter(now.plusMinutes(60)) }
            val match = due.firstOrNull { t.contains(it.first.name.lowercase(Locale.ROOT)) } ?: due.lastOrNull()
            if (match != null) {
                CareStore.markTaken(LocalDate.now(), match.first.id, match.second)
                return Result.Say(if (slovak) "Výborne, zapísala som ${match.first.name} o ${match.second.format(HHMM)} ako užitý." else "Well done. I've marked your ${match.first.name} for ${match.second.format(HHMM)} as taken.")
            }
        }
        if (has("medicine", "medication", "pill", "tablet", "liek", "tablet")) {
            if (doses.isEmpty()) return Result.Say(if (slovak) "Zatiaľ nemáte pridané žiadne lieky." else "You haven't added any medicines yet.")
            val open = doses.filter { it.third == null }
            val next = open.firstOrNull { it.second.isAfter(LocalTime.now()) }
            val missed = open.filter { !it.second.isAfter(LocalTime.now()) }
            return Result.Say(buildString {
                if (slovak) {
                    append(if (missed.isEmpty()) "Dnes ste si vzali všetko, čo bolo treba. " else "Ešte ste nepotvrdili: ${missed.joinToString { "${it.first.name} o ${it.second.format(HHMM)}" }}. ")
                    if (next != null) append("Ďalší je ${next.first.name} o ${next.second.format(HHMM)}.")
                } else {
                    append(if (missed.isEmpty()) "You've taken everything that was due today. " else "You haven't confirmed ${missed.joinToString { "${it.first.name} at ${it.second.format(HHMM)}" }} yet. ")
                    if (next != null) append("Next is ${next.first.name} at ${next.second.format(HHMM)}.")
                }
            }.trim())
        }

        // Time and date
        if (has("what time", "koľko je hodín", "kolko je hodin", "čas")) {
            return Result.Say(if (slovak) "Je ${LocalTime.now().format(HHMM)}." else "It's ${LocalTime.now().format(HHMM)}.")
        }
        if (has("what day", "date today", "aký je dnes", "aky je dnes", "dátum", "datum")) {
            val f = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(if (slovak) Locale.forLanguageTag("sk") else Locale.getDefault())
            return Result.Say((if (slovak) "Dnes je " else "Today is ") + LocalDate.now().format(f) + ".")
        }

        // Open conversation: Gemini Nano on the phone.
        val name = d.userName.ifBlank { null }
        val prompt = buildString {
            appendLine("You are a warm, patient companion talking with an older person${name?.let { " called $it" } ?: ""} on their phone.")
            appendLine("Use short, simple sentences (at most 3). Be kind and curious and ask a gentle follow-up question.")
            appendLine("Reply in the same language they use. Never give medical advice; suggest asking their doctor or family instead.")
            appendLine("It is ${LocalTime.now().format(HHMM)} on ${LocalDate.now().dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }}.")
            history.takeLast(8).forEach { appendLine((if (it.fromUser) "Them: " else "You: ") + it.text) }
            appendLine("Them: $said")
            append("You:")
        }
        OnDeviceAi.ask(prompt)?.let { return Result.Say(it.removePrefix("You:").trim()) }

        // Built-in answers when Gemini Nano isn't available.
        if (has("hello", "hi ", "good morning", "dobré ráno", "dobre rano", "ahoj", "dobrý deň", "dobry den")) {
            return Result.Say(if (slovak) "Dobrý deň${name?.let { ", $it" } ?: ""}! Ako sa dnes máte?" else "Hello${name?.let { ", $it" } ?: ""}! How are you feeling today?")
        }
        if (has("sad", "lonely", "alone", "smutn", "sám", "sama", "osamel")) {
            return Result.Say(if (slovak) "To ma mrzí. Chcete, aby som zavolala niekomu z rodiny? Alebo mi povedzte, čo vás trápi." else "I'm sorry you feel that way. Would you like me to call someone from your family? Or tell me what's on your mind.")
        }
        if (has("tired", "unavená", "unavený", "unavena", "unaveny", "spal", "spala")) {
            return Result.Say(if (slovak) "Oddych je dôležitý. Pili ste dnes dosť vody?" else "Rest is important. Have you had enough water today?")
        }
        val en = listOf(
            "That's interesting. Tell me more.",
            "I'm listening. How does that make you feel?",
            "Thank you for telling me. What else happened today?",
            "Have you spoken with your family today?",
        )
        val sk = listOf(
            "To je zaujímavé. Povedzte mi viac.",
            "Počúvam vás. Ako sa pri tom cítite?",
            "Ďakujem, že mi to hovoríte. Čo ešte sa dnes stalo?",
            "Rozprávali ste sa dnes s rodinou?",
        )
        val pool = if (slovak) sk else en
        return Result.Say(pool[fallbackTurn++ % pool.size])
    }

    fun dial(ctx: Context, c: FamilyContact) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
