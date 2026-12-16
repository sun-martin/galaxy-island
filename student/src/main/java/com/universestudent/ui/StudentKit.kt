package com.universestudent.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universestudent.i18n.t
import java.text.Normalizer
import java.util.Locale

/** Tabular figures, so times and countdowns don't jump around. */
val Tabular = TextStyle(fontFeatureSettings = "tnum")

// ============================================================================
// Subjects look like timetable blocks: a solid colour and a short bold code
// ============================================================================

data class SubjectLook(val code: String, val color: Color)

/** Solid tones that read well with white text on both light and dark backgrounds. */
private val PALETTE = listOf(
    Color(0xFF3D6BE0), Color(0xFFE4573D), Color(0xFF1B9E8A), Color(0xFF6B4FD8), Color(0xFF3E9B4F),
    Color(0xFFD6457A), Color(0xFFC98A0B), Color(0xFF1D82C4), Color(0xFF56657A), Color(0xFF8B6A55),
)

private fun plain(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").trimStart { it.isDigit() || it == ' ' }

/** Subject families share a colour, so Maths is always blue, PE always coral, and so on. */
private val FAMILIES: List<Pair<List<String>, Color>> = listOf(
    listOf("mat", "math", "ma") to PALETTE[0],
    listOf("tsv", "tv", "pe", "sport", "teles", "tjeles", "wf", "eps") to PALETTE[1],
    listOf("che", "chem", "kem", "hem", "kim", "quim") to PALETTE[2],
    listOf("fyz", "phy", "fiz", "fis") to PALETTE[3],
    listOf("bio", "prir", "scien", "nat") to PALETTE[4],
    listOf("huv", "hv", "mus", "hud", "glazb", "muz", "vyv", "vv", "art", "vytv", "kunst", "likov", "plast") to PALETTE[5],
    listOf("sjl", "sj", "slov", "cj", "cesk", "jazyk", "lit", "deutsch", "polski", "hrvat", "srps", "romana", "lengua") to PALETTE[6],
    listOf("anj", "aj", "eng", "angl", "ingl", "nej", "nj", "nem", "germ", "fra", "fj", "spa", "ruj", "rus") to PALETTE[7],
    listOf("inf", "ict", "comp", "it", "pro", "prog", "api", "tdk", "tech", "prx", "elk", "pcy", "thd") to PALETTE[8],
    listOf("dej", "hist", "his", "stor", "geo", "zem", "obn", "obc", "etv", "et", "nbv", "nab", "rel", "etik") to PALETTE[9],
)

/** "Matematika" → "MAT", "Slovenský jazyk" → "SJ", "1AJ" stays "1AJ". */
fun subjectCode(subject: String): String {
    val s = subject.trim()
    if (s.length <= 4 && !s.contains(' ')) return s.uppercase(Locale.ROOT)
    val words = s.split(' ', '-', '/').filter { it.isNotBlank() && it.first().isLetter() }
    return if (words.size >= 2) words.take(3).joinToString("") { it.first().uppercase() }
    else s.filter { it.isLetterOrDigit() }.take(3).uppercase(Locale.ROOT)
}

fun subjectLook(subject: String): SubjectLook {
    val first = plain(subject.trim()).split(' ', '-', '/').firstOrNull().orEmpty()
    val color = FAMILIES.firstOrNull { (keys, _) -> keys.any { k -> first == k || (k.length >= 3 && first.startsWith(k)) } }?.second
        ?: PALETTE[(subject.lowercase(Locale.ROOT).hashCode() and 0x7fffffff) % PALETTE.size]
    return SubjectLook(subjectCode(subject), color)
}

/** A small timetable block: solid subject colour with the code in bold white. */
@Composable
fun SubjectBadge(subject: String, size: Dp = 44.dp) {
    val look = subjectLook(subject)
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(look.color), contentAlignment = Alignment.Center) {
        Text(look.code, color = Color.White, fontWeight = FontWeight.ExtraBold, maxLines = 1,
            fontSize = (size.value * if (look.code.length >= 3) 0.3f else 0.38f).sp, letterSpacing = 0.sp)
    }
}

// ============================================================================
// A short word of praise for ticking things off
// ============================================================================

private val CHEERS = listOf("Great job!", "Done. One less thing to worry about.", "Nice work!", "Crossed off.")

fun randomCheer(): String = t(CHEERS.random())

// ============================================================================
// Quiz as flip cards
// ============================================================================

data class QuizCard(val question: String, val answer: String)

/** Reads "question / → answer" pairs out of a quiz text. Returns empty when it doesn't look like one. */
fun parseQuiz(text: String): List<QuizCard> {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val cards = mutableListOf<QuizCard>()
    var q: String? = null
    for (l in lines) {
        val isAnswer = l.startsWith("→") || l.startsWith("->") || l.lowercase(Locale.ROOT).startsWith("answer:") || l.startsWith("A:")
        if (isAnswer && q != null) {
            val ans = l.removePrefix("→").removePrefix("->").trim()
                .replace(Regex("^(?i)(answer|a)\\s*:\\s*"), "").trim('*', ' ')
            cards += QuizCard(q, ans)
            q = null
        } else if (!isAnswer) {
            q = l.trimStart('*', '#', ' ').replace(Regex("^(?:Q\\d*[:.]|\\d+[.)])\\s*"), "").trim('*', ' ')
        }
    }
    return cards.filter { it.question.length > 3 && it.answer.isNotEmpty() }
}

/** One card at a time: read, guess, flip, say if you knew it. Score at the end. */
@Composable
fun QuizCards(cards: List<QuizCard>, accent: Color, onFinished: (score: Int) -> Unit) {
    var index by remember(cards) { mutableIntStateOf(0) }
    var flipped by remember(cards) { mutableStateOf(false) }
    var score by remember(cards) { mutableIntStateOf(0) }
    val cs = MaterialTheme.colorScheme

    if (index >= cards.size) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text("$score / ${cards.size}", style = Tabular, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold, color = accent)
            Text(if (score == cards.size) t("Perfect score!") else t("You got {0} of {1}!", score, cards.size),
                fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { index = 0; score = 0; flipped = false }) { Text(t("Try again")) }
        }
        return
    }
    val card = cards[index]
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Question {0} of {1}", index + 1, cards.size), fontSize = 14.sp, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(t("{0} right", score), style = Tabular, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = accent)
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { index.toFloat() / cards.size }, modifier = Modifier.fillMaxWidth(), color = accent, trackColor = accent.copy(alpha = 0.15f))
        Spacer(Modifier.height(14.dp))
        AnimatedContent(targetState = flipped to index, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "card") { (isFlipped, _) ->
            Column(
                Modifier.fillMaxWidth().heightIn(min = 170.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (isFlipped) accent else cs.surfaceVariant)
                    .border(1.5.dp, if (isFlipped) accent else accent.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                    .clickable { flipped = !flipped }
                    .padding(22.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(if (isFlipped) t("Answer") else t("Question"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (isFlipped) Color.White.copy(alpha = 0.8f) else accent)
                Spacer(Modifier.height(6.dp))
                Text(if (isFlipped) card.answer else card.question, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                    color = if (isFlipped) Color.White else cs.onSurface)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!flipped) {
            Button(onClick = { flipped = true }, modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text(t("Show answer"), fontSize = 17.sp) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { flipped = false; index++; if (index >= cards.size) onFinished(score) },
                    modifier = Modifier.weight(1f).height(50.dp)) { Text(t("Not yet"), fontSize = 16.sp) }
                Button(onClick = { score++; flipped = false; index++; if (index >= cards.size) onFinished(score) },
                    modifier = Modifier.weight(1f).height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                    Text(t("I knew it"), fontSize = 16.sp)
                }
            }
        }
    }
}
