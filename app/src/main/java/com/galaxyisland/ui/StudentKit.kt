package com.galaxyisland.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galaxyisland.i18n.t
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

// ============================================================================
// Subject look: a colour and an emoji for every subject
// ============================================================================

data class SubjectLook(val emoji: String, val color: Color)

private val PALETTE = listOf(
    Color(0xFF4F7CFF), Color(0xFFFF7A45), Color(0xFF2EC4B6), Color(0xFF7C4DFF), Color(0xFF43A047),
    Color(0xFFEC407A), Color(0xFFFFB300), Color(0xFF1E88E5), Color(0xFF00ACC1), Color(0xFFAB47BC),
)

private fun plain(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").trimStart { it.isDigit() || it == ' ' }

private val LOOKS: List<Pair<List<String>, SubjectLook>> = listOf(
    listOf("mat", "math", "ma", "rach") to SubjectLook("📐", Color(0xFF4F7CFF)),
    listOf("sjl", "sj", "slov", "cj", "cesk", "jazyk", "lit", "deutsch", "polski", "hrvat", "srps", "bosan", "romana", "lengua", "italiano", "francais", "portug", "gaeilge") to SubjectLook("📖", Color(0xFFFF7A45)),
    listOf("anj", "aj", "eng", "angl", "ingl", "engl", "nej", "nj", "nem", "germ", "fra", "fj", "spa", "ruj", "rus", "taj", "fren", "span") to SubjectLook("🗣️", Color(0xFF2EC4B6)),
    listOf("fyz", "phy", "fiz", "fis") to SubjectLook("⚛️", Color(0xFF7C4DFF)),
    listOf("che", "chem", "kem", "hem", "kim", "quim") to SubjectLook("🧪", Color(0xFF00BFA5)),
    listOf("bio", "prir", "scien", "nat") to SubjectLook("🌿", Color(0xFF43A047)),
    listOf("dej", "hist", "his", "stor", "povij", "istor", "gesch") to SubjectLook("🏛️", Color(0xFFA1887F)),
    listOf("geo", "zem", "erdk") to SubjectLook("🌍", Color(0xFF1E88E5)),
    listOf("inf", "ict", "comp", "it", "pro", "prog", "api", "tic") to SubjectLook("💻", Color(0xFF546E7A)),
    listOf("tsv", "tv", "pe", "sport", "teles", "tjeles", "wf", "eps", "edfis") to SubjectLook("⚽", Color(0xFFFF5252)),
    listOf("huv", "hv", "mus", "hud", "glazb", "muz") to SubjectLook("🎵", Color(0xFFEC407A)),
    listOf("vyv", "vv", "art", "vytv", "kunst", "likov", "plast", "desen") to SubjectLook("🎨", Color(0xFFFFB300)),
    listOf("etv", "et", "nbv", "nab", "rel", "etik", "ethi", "vjer") to SubjectLook("💭", Color(0xFF8D6E63)),
    listOf("obn", "ob", "obc", "citiz", "polit", "drus") to SubjectLook("⚖️", Color(0xFF5C6BC0)),
    listOf("tdk", "tech", "prx", "elk", "pcy", "thd", "tch", "dt", "pra", "dilna") to SubjectLook("🛠️", Color(0xFF607D8B)),
)

fun subjectLook(subject: String): SubjectLook {
    val p = plain(subject.trim())
    val first = p.split(' ', '-', '/').firstOrNull().orEmpty()
    for ((keys, look) in LOOKS) {
        if (keys.any { k -> first == k || (k.length >= 3 && first.startsWith(k)) }) return look
    }
    return SubjectLook("📚", PALETTE[(subject.lowercase(Locale.ROOT).hashCode() and 0x7fffffff) % PALETTE.size])
}

@Composable
fun SubjectBadge(subject: String, size: Dp = 44.dp) {
    val look = subjectLook(subject)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(look.color, look.color.copy(alpha = 0.72f)))),
        contentAlignment = Alignment.Center,
    ) { Text(look.emoji, fontSize = (size.value * 0.48f).sp) }
}

// ============================================================================
// Tiles
// ============================================================================

@Composable
fun FunTile(emoji: String, title: String, subtitle: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.78f))))
            .clickable(onClick = onClick)
            .padding(16.dp)
            .heightIn(min = 118.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = 22.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(t(title), fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(t(subtitle), fontSize = 14.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.88f), maxLines = 2)
    }
}

// ============================================================================
// Celebrations
// ============================================================================

private val CHEERS = listOf(
    "Great job! 🎉",
    "Done! You're on fire 🔥",
    "One less thing to worry about ✨",
    "Nice work! 💪",
    "Boom! Crossed off 🚀",
)

fun randomCheer(): String = t(CHEERS.random())

/** Colourful paper falling over the screen for about two seconds. Change [key] to fire again. */
@Composable
fun Confetti(key: Int, modifier: Modifier = Modifier) {
    if (key == 0) return
    val progress = remember(key) { Animatable(0f) }
    val pieces = remember(key) {
        List(70) {
            Triple(
                Offset(Random.nextFloat(), -Random.nextFloat() * 0.4f), // start (fraction of width/height)
                PALETTE.random(),
                Random.nextFloat() * 360f,
            ) to (0.6f + Random.nextFloat() * 0.8f)                     // speed
        }
    }
    LaunchedEffect(key) { progress.snapTo(0f); progress.animateTo(1f, tween(2200, easing = LinearEasing)) }
    if (progress.value >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        pieces.forEach { (piece, speed) ->
            val (start, color, rot) = piece
            val y = (start.y + p * 1.5f * speed) * size.height
            val x = start.x * size.width + kotlin.math.sin((p * 6f + start.x * 10f).toDouble()).toFloat() * 30f
            rotate(rot + p * 720f * speed, Offset(x, y)) {
                drawRect(color.copy(alpha = (1f - p).coerceIn(0f, 1f)), Offset(x - 6f, y - 10f), Size(12f, 20f))
            }
        }
    }
}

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
fun QuizCards(cards: List<QuizCard>, onFinished: (score: Int) -> Unit) {
    var index by remember(cards) { mutableIntStateOf(0) }
    var flipped by remember(cards) { mutableStateOf(false) }
    var score by remember(cards) { mutableIntStateOf(0) }
    val cs = MaterialTheme.colorScheme
    val accent = Color(0xFF8E5BFF)

    if (index >= cards.size) {
        Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (score == cards.size) "🏆" else if (score * 2 >= cards.size) "🌟" else "💪", fontSize = 56.sp)
            Text(if (score == cards.size) t("Perfect score! 🏆") else t("You got {0} of {1}!", score, cards.size),
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { index = 0; score = 0; flipped = false }) { Text(t("Try again")) }
        }
        return
    }
    val card = cards[index]
    Column(Modifier.fillMaxWidth()) {
        Text(t("Question {0} of {1}", index + 1, cards.size), fontSize = 14.sp, color = accent, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { index.toFloat() / cards.size }, modifier = Modifier.fillMaxWidth(), color = accent)
        Spacer(Modifier.height(12.dp))
        AnimatedContent(
            targetState = flipped to index,
            transitionSpec = { (fadeIn(tween(220)) + scaleIn(spring(Spring.DampingRatioMediumBouncy), 0.92f)) togetherWith fadeOut(tween(120)) },
            label = "card",
        ) { (isFlipped, _) ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 160.dp).clip(RoundedCornerShape(24.dp))
                    .background(if (isFlipped) Brush.linearGradient(listOf(Color(0xFF34C3A0), Color(0xFF2EA88A)))
                        else Brush.linearGradient(listOf(accent, Color(0xFF6A4BD8))))
                    .clickable { flipped = !flipped }
                    .padding(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (isFlipped) card.answer else card.question, fontSize = 20.sp, lineHeight = 27.sp,
                    fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!flipped) {
            Button(onClick = { flipped = true }, modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text(t("Show answer"), fontSize = 17.sp) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { flipped = false; index++; if (index >= cards.size) onFinished(score) },
                    modifier = Modifier.weight(1f).height(50.dp)) { Text(t("Not yet 🤔"), fontSize = 16.sp) }
                Button(onClick = { score++; flipped = false; index++; if (index >= cards.size) onFinished(score) },
                    modifier = Modifier.weight(1f).height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C3A0))) { Text(t("I knew it 👍"), fontSize = 16.sp) }
            }
        }
    }
}
