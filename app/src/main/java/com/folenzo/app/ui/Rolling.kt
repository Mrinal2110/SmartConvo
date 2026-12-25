package com.folenzo.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.launch

/*
 * Numbers that roll to their new value, digit by digit (0.9.96). The idea and the timing follow NumberFlow by Maxwell Barvian
 * (MIT, docs/third-party/number-flow-MIT.txt); the code is folenzo's own. At rest a number is plain text, so a list of them costs
 * nothing. Only folenzo's own counts use this: never a number somebody wrote, a date, a time or a fact about a file.
 */

/** 999, 1.2k, 1.2L, 1.2Cr. Never rounded up, so nothing looks bigger than it is. */
fun tiny(n: Int): String {
    fun one(tenths: Int, unit: String) = "${tenths / 10}" + (if (tenths % 10 == 0) "" else ".${tenths % 10}") + unit
    return when {
        n < 1_000 -> "$n"
        n < 100_000 -> one(n / 100, "k")
        n < 10_000_000 -> one(n / 10_000, "L")
        else -> one(n / 1_000_000, "Cr")
    }
}

/** What each number last showed, so one that changed while it was off the screen rolls when it is seen again. */
internal object SeenNumbers {
    private const val MOST = 400
    private val shown = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > MOST
    }
    operator fun get(key: String?): String? = key?.let { shown[it] }
    operator fun set(key: String?, text: String) { if (key != null) shown[key] = text }
    fun forget() = shown.clear()
}

/** The first number in [text] and what stands around it. */
internal class NumberIn(text: String) {
    private val at = Regex("\\d[\\d,]*(?:\\.\\d+)?").find(text)
    val before = if (at == null) text else text.substring(0, at.range.first)
    val after = if (at == null) "" else text.substring(at.range.last + 1)
    /** Each digit under its place: 0 for ones, 1 for tens, -1 for tenths. */
    val digits: Map<Int, Int>
    /** The marks between them, each under the place to its left. */
    val marks: Map<Int, Char>
    init {
        val s = at?.value.orEmpty(); val whole = s.substringBefore('.').count { it.isDigit() }
        val d = LinkedHashMap<Int, Int>(); val m = LinkedHashMap<Int, Char>(); var place = whole
        for (c in s) if (c.isDigit()) { place--; d[place] = c - '0' } else m[place] = c
        digits = d; marks = m
    }
    /** How much it is worth, for the way it rolls: "1.2k" is more than "999". */
    val worth: Double = (at?.value?.replace(",", "")?.toDoubleOrNull() ?: 0.0) * when { after.startsWith("k") || after.startsWith("K") -> 1e3; after.startsWith("L") || after.startsWith(" lakh") -> 1e5; after.startsWith("Cr") || after.startsWith(" crore") -> 1e7; else -> 1.0 }
}

/** Where a digit on its way from [from] to [to] stands: it goes the short way up when the number grew, down when it shrank. */
internal fun rollBy(from: Float, to: Int, up: Boolean): Float {
    val d = (to - from) % 10f
    return if (abs(d) < 0.001f) 0f else if (up) (if (d < 0) d + 10f else d) else (if (d > 0) d - 10f else d)
}

private val ROLL = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val ROLL_MS = 850

/** One move: where every place starts, how far it goes, and how present it is at both ends. */
private class Roll(val target: NumberIn, starts: Map<Int, Float>, val was: NumberIn, up: Boolean) {
    class Slot(val place: Int, val start: Float, val by: Float, val from: Float, val to: Float)
    val slots = (starts.keys + target.digits.keys).toSortedSet(reverseOrder()).map { p ->
        val to = target.digits[p]; val start = starts[p] ?: 0f
        Slot(p, start, if (to == null) 0f else rollBy(start, to, up), if (p in starts) 1f else 0f, if (to != null) 1f else 0f)
    }
    val marks = (was.marks.keys + target.marks.keys).associateWith { (was.marks[it] ?: target.marks[it])!! }
    fun mark(p: Int, k: Float) = (if (p in was.marks) 1f - k else 0f) + if (p in target.marks) k else 0f
    fun now(k: Float) = slots.filter { it.to > 0f }.associate { it.place to (((it.start + it.by * k) % 10f) + 10f) % 10f }
}

/** The measured pieces of a style: the ten digits and the marks. */
private class Pieces(private val m: TextMeasurer, private val style: TextStyle) {
    private val made = HashMap<String, TextLayoutResult>()
    operator fun get(s: String) = made.getOrPut(s) { m.measure(AnnotatedString(s), style, maxLines = 1, softWrap = false) }
    val wide = get("0").size.width
    val high = get("0").size.height
}

/**
 * [text] with its first number rolling whenever it changes. With a [key] it also rolls when it changed while it was away, and
 * with [up] a number seen for the first time counts up from 0.
 */
@Composable
fun Rolling(text: String, style: TextStyle, modifier: Modifier = Modifier, key: String? = null, up: Boolean = false) {
    val still = LocalReduceMotion.current
    val ink = style.color.takeOrElse { LocalContentColor.current }
    val k = remember(key) { Animatable(1f) }
    // What the number stood at when this was first shown.
    var last by remember(key) { mutableStateOf(SeenNumbers[key] ?: if (up) Regex("\\d[\\d,]*(?:\\.\\d+)?").replaceFirst(text, "0") else text) }
    var roll by remember(key) { mutableStateOf<Roll?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(text, key, still) {
        SeenNumbers[key] = text
        if (still) { last = text; roll = null; return@LaunchedEffect }
        if (last == text) return@LaunchedEffect
        val now = roll; val from = NumberIn(last); val to = NumberIn(text)
        val starts = now?.now(k.value) ?: from.digits.mapValues { it.value.toFloat() }
        if (to.digits.isEmpty() || from.digits.isEmpty()) { last = text; roll = null; return@LaunchedEffect }
        k.snapTo(0f); roll = Roll(to, starts, from, to.worth >= from.worth); last = text
        // On its own, so a new value picks up from where the digits stand.
        scope.launch { val mine = roll; k.animateTo(1f, tween(ROLL_MS, easing = ROLL)); if (roll === mine) roll = null }
    }
    val r = roll
    // Until the effect has run, the old number still stands, so nothing flashes.
    if (r == null) { Text(if (still) text else last, modifier.then(if (last != text) Modifier.semantics { this.text = AnnotatedString(text) } else Modifier), style = style, color = ink, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis); return }
    val m = rememberTextMeasurer(0); val plain = style.copy(color = ink); val pieces = remember(m, plain) { Pieces(m, plain) }
    Spacer(modifier.semantics { this.text = AnnotatedString(text) }.layout { measurable, limits ->
        val w = width(r, pieces, k.value).coerceIn(limits.minWidth.toFloat(), limits.maxWidth.toFloat()).toInt(); val h = pieces.high.coerceIn(limits.minHeight, limits.maxHeight)
        val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h)); val base = pieces["0"].firstBaseline.toInt()
        layout(w, h, mapOf(androidx.compose.ui.layout.FirstBaseline to base, androidx.compose.ui.layout.LastBaseline to base)) { p.place(0, 0) }
    }.drawBehind { draw(r, pieces, k.value) })
}

private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
private fun words(p: Pieces, s: String) = if (s.isEmpty()) 0f else p[s].size.width.toFloat()

private fun width(r: Roll, p: Pieces, k: Float): Float = words(p, r.target.before) + r.slots.sumOf { (lerp(it.from, it.to, k) * p.wide).toDouble() }.toFloat() +
    r.marks.entries.sumOf { (words(p, it.value.toString()) * r.mark(it.key, k)).toDouble() }.toFloat() + lerp(words(p, r.was.after), words(p, r.target.after), k)

private fun DrawScope.draw(r: Roll, p: Pieces, k: Float) = clipRect(0f, 0f, size.width, size.height) {
    var x = 0f; val high = p.high.toFloat()
    if (r.target.before.isNotEmpty()) { drawText(p[r.target.before], topLeft = Offset.Zero); x += words(p, r.target.before) }
    for (s in r.slots) {
        val here = lerp(s.from, s.to, k); val at = s.start + s.by * k; val low = floor(at)
        for (i in 0..1) {
            val away = low + i - at; if (abs(away) >= 1f) continue
            val d = (((low.toInt() + i) % 10) + 10) % 10
            drawText(p["$d"], topLeft = Offset(x - (1f - here) * p.wide / 2f, away * high), alpha = ((1f - abs(away) * 0.75f) * here).coerceIn(0f, 1f))
        }
        x += here * p.wide
        r.marks[s.place]?.let { c -> val a = r.mark(s.place, k); drawText(p["$c"], topLeft = Offset(x, 0f), alpha = a.coerceIn(0f, 1f)); x += words(p, "$c") * a }
    }
    if (r.was.after != r.target.after && r.was.after.isNotEmpty()) drawText(p[r.was.after], topLeft = Offset(x, 0f), alpha = 1f - k)
    if (r.target.after.isNotEmpty()) drawText(p[r.target.after], topLeft = Offset(x, 0f), alpha = if (r.was.after == r.target.after) 1f else k)
}

/** A count on its own, in the short form unless [text] says otherwise. */
@Composable
fun Rolling(n: Int, style: TextStyle, modifier: Modifier = Modifier, key: String? = null, up: Boolean = false, before: String = "", after: String = "", text: (Int) -> String = ::tiny) =
    Rolling(before + text(n) + after, style, modifier, key, up)
