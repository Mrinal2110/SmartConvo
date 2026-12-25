package com.folenzo.app.communities

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Colors
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * What moves by itself on Home (0.9.96): the hashtags of a post slide through its first three, and small icons stand in the
 * description of a code pin. One thing moves at a time, the one in view that has waited longest, and nothing moves while the
 * page scrolls, while a finger is on a hashtag or under something that is open.
 */

internal const val KEYWORD_MS = 2_500L
private const val APART_MS = 450L
private const val REST_MS = 300L
internal const val ON_LINE = 3
internal val SoftOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private val WORD = Regex("^[\"'“‘(]?\\p{L}[\\p{L}\\p{M}'’-]{1,13}[\"'”’).,!?:;।]*$")

/** Which words of a description get an icon before them: one in a short one, two from 5 words, three from 10, four from 15. Never the first word, and never two side by side. */
internal fun iconSpots(text: String): List<IntRange> {
    val w = Regex("\\S+").findAll(text).take(28).toList(); val n = w.size
    val want = when { n < 2 -> 0; n < 5 -> 1; n < 10 -> 2; n < 15 -> 3; else -> 4 }
    val out = ArrayList<Int>()
    for (s in 0 until want) {
        var best = -1
        for (i in maxOf(if (n > 3) 2 else 1, n * s / want) until n * (s + 1) / want)
            if (WORD.matches(w[i].value) && (out.isEmpty() || i - out.last() > 1) && (best < 0 || w[i].value.length > w[best].value.length)) best = i
        if (best > 0) out += best
    }
    return out.map { w[it].range }
}

/** The icons the admin panel allows. */
internal fun iconPool(set: String): List<Glyph> = set.split(",").map { it.trim() }.let { names -> POST_ICONS.filter { it.key in names } }

/** One of [pool] that isn't in [not], and not of a colour that is there already when there is a choice. */
internal fun pickIcon(pool: List<Glyph>, not: List<Glyph>): Glyph? {
    val other = pool.filter { it !in not }; val fresh = other.filter { x -> not.none { it.hue == x.hue } }
    return fresh.ifEmpty { other.ifEmpty { pool } }.randomOrNull()
}

internal class HomeMoves {
    /** A finger is on a hashtag. */
    var finger = false
    /** Which of its hashtags each post shows. */
    val tagAt = mutableStateMapOf<String, Int>()
    private val tagMoved = HashMap<String, Long>()
    /** The icons of each code pin, in the order of its words. */
    private val icons = HashMap<String, SnapshotStateList<Glyph>>()
    private val badges = HashMap<Pair<String, Int>, LayoutCoordinates>()
    private val iconMoved = HashMap<Pair<String, Int>, Long>()
    private var last = 0L
    private var scrolled = 0L
    private fun now() = android.os.SystemClock.uptimeMillis()

    fun iconsOf(id: String, count: Int, pool: List<Glyph>): SnapshotStateList<Glyph> {
        val had = icons[id]
        if (had != null && had.size == count && had.all { it in pool }) return had
        val list = ArrayList<Glyph>(); repeat(count) { i -> (had?.getOrNull(i)?.takeIf { it in pool && it !in list } ?: pickIcon(pool, list))?.let { list += it } }
        return mutableStateListOf<Glyph>().apply { addAll(list) }.also { icons[id] = it }
    }
    fun badge(id: String, i: Int, at: LayoutCoordinates?) { if (at == null) badges.remove(id to i) else badges[id to i] = at }

    /** [tags]: the posts whose hashtags are in view, with how many they have. [busy]: something else has the screen. */
    suspend fun run(list: LazyListState, every: Long, pool: List<Glyph>, tags: () -> List<Pair<String, Int>>, top: () -> Float, end: () -> Float, busy: () -> Boolean) = coroutineScope {
        launch { snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { scrolled = now() } }
        fun quiet() = finger || busy() || list.isScrollInProgress || now() - scrolled < REST_MS
        launch { while (true) { delay(KEYWORD_MS); turn(::quiet) { tags().minByOrNull { tagMoved[it.first] ?: 0 }?.let { (id, n) -> tagAt[id] = ((tagAt[id] ?: 0) + 1) % n; tagMoved[id] = now() } != null } } }
        if (pool.size > 1) launch { while (true) { delay(every); turn(::quiet) { swap(pool, top(), end()) } } }
    }

    /** The two take turns, so they never move at the same moment. */
    private suspend fun turn(quiet: () -> Boolean, move: () -> Boolean) {
        (APART_MS - (now() - last)).takeIf { it > 0 }?.let { delay(it) }
        if (!quiet() && move()) last = now()
    }

    private fun swap(pool: List<Glyph>, top: Float, end: Float): Boolean {
        val b = badges.filter { (_, c) -> c.isAttached && c.positionInRoot().let { it.y > top && it.y + c.size.height < end && it.x >= 0 } }.keys.minByOrNull { iconMoved[it] ?: 0 } ?: return false
        val mine = icons[b.first] ?: return false; val was = mine.getOrNull(b.second) ?: return false
        val new = pickIcon(pool, mine)?.takeIf { it != was } ?: return false
        mine[b.second] = new; iconMoved[b] = now()
        return true
    }
}

private fun paint(hue: Hue, mode: String, dark: Boolean, alt: Boolean, ink: Color, bg: Color, line: Color): Pair<Color, Color> = when (mode) {
    "mono" -> if (alt) line to ink else ink to bg
    "soft" -> if (dark) when (hue) {
        Hue.INDIGO -> Color(0xFF312E81) to Color(0xFFC7D2FE); Hue.EMERALD -> Color(0xFF064E3B) to Color(0xFFA7F3D0); Hue.AMBER -> Color(0xFF78350F) to Color(0xFFFDE68A)
        Hue.ROSE -> Color(0xFF881337) to Color(0xFFFECDD3); Hue.SKY -> Color(0xFF0C4A6E) to Color(0xFFBAE6FD); Hue.VIOLET -> Color(0xFF4C1D95) to Color(0xFFDDD6FE)
    } else when (hue) {
        Hue.INDIGO -> Color(0xFFE0E7FF) to Color(0xFF4338CA); Hue.EMERALD -> Color(0xFFD1FAE5) to Color(0xFF047857); Hue.AMBER -> Color(0xFFFEF3C7) to Color(0xFF92400E)
        Hue.ROSE -> Color(0xFFFFE4E6) to Color(0xFFBE123C); Hue.SKY -> Color(0xFFE0F2FE) to Color(0xFF0369A1); Hue.VIOLET -> Color(0xFFEDE9FE) to Color(0xFF6D28D9)
    }
    else -> when (hue) {
        Hue.INDIGO -> Color(0xFF4F46E5); Hue.EMERALD -> Color(0xFF047857); Hue.AMBER -> Color(0xFFB45309); Hue.ROSE -> Color(0xFFE11D48); Hue.SKY -> Color(0xFF0369A1); Hue.VIOLET -> Color(0xFF7C3AED)
    } to Color.White
}

/** The description of a code pin with its icons. What is written never changes, and a screen reader hears only that. */
@Composable
internal fun IconText(text: AnnotatedString, id: String, moves: HomeMoves, look: HomeLook, style: TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    val pool = remember(look.iconSet) { iconPool(look.iconSet) }
    val at = remember(text) { iconSpots(text.text) }
    if (!look.iconsOn || pool.isEmpty() || at.isEmpty()) { Text(text, modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis); return }
    val mine = remember(id, at.size, pool) { moves.iconsOf(id, at.size, pool) }
    val shown = remember(text, mine.size) { buildAnnotatedString {
        var from = 0
        at.take(mine.size).forEachIndexed { i, r -> append(text.subSequence(from, r.first)); appendInlineContent("$i", "\uFFFD"); append('\u2060'); append(text.subSequence(r.first, r.last + 1)); from = r.last + 1 }
        append(text.subSequence(from, text.length))
    } }
    val inline = remember(mine, look.iconsColors) { mine.indices.associate { i -> "$i" to InlineTextContent(Placeholder(25.ds, 20.ds, PlaceholderVerticalAlign.Center)) { mine.getOrNull(i)?.let { g -> Badge(g, look.iconsColors, i % 2 == 1) { c -> moves.badge(id, i, c) } } } } }
    Text(shown, modifier.clearAndSetSemantics { this.text = AnnotatedString(text.text) }, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = inline)
}

@Composable
private fun Badge(g: Glyph, mode: String, alt: Boolean, place: (LayoutCoordinates?) -> Unit) {
    val still = LocalReduceMotion.current
    val k = remember { Animatable(1f) }
    var now by remember { mutableStateOf(g) }
    var old by remember { mutableStateOf<Glyph?>(null) }
    var way by remember { mutableStateOf(0) }
    LaunchedEffect(g) {
        if (g == now) return@LaunchedEffect
        old = now; now = g; way = (way + 1 + (0..1).random()) % 3
        if (!still) { k.snapTo(0f); k.animateTo(1f, tween(460, easing = SoftOut)) }
        old = null
    }
    DisposableEffect(Unit) { onDispose { place(null) } }
    val dark = Colors.p.dark; val ink = TextHi; val bg = Bg; val line = Line
    fun of(x: Glyph) = paint(x.hue, mode, dark, alt, ink, bg, line)
    val face = old?.let { lerp(of(it).first, of(now).first, k.value) } ?: of(now).first
    Box(Modifier.fillMaxSize().padding(start = 1.dp, end = 4.dp).onGloballyPositioned(place).clip(RoundedCornerShape(26)).background(face)) {
        old?.let { Mark(it, of(it).second) { gone(way, 1f - k.value, leaving = true) } }
        Mark(now, of(now).second) { if (old != null) gone(way, k.value, leaving = false) }
    }
}

/** The three ways an icon comes and goes: it blurs and grows, slides, or turns. [here]: 1 there, 0 away. */
private fun GraphicsLayerScope.gone(way: Int, here: Float, leaving: Boolean) {
    val far = 1f - here; alpha = here
    when (way) {
        0 -> { val s = 1f + far * (if (leaving) -0.28f else 0.25f); scaleX = s; scaleY = s; if (far > 0.01f && android.os.Build.VERSION.SDK_INT >= 31) renderEffect = BlurEffect(far * 4.dp.toPx(), far * 4.dp.toPx()) }
        1 -> translationY = size.height * 0.95f * far * (if (leaving) -1 else 1)
        else -> { val s = 1f - 0.45f * far; scaleX = s; scaleY = s; rotationZ = 8f * far * (if (leaving) -1 else 1) }
    }
}

@Composable
private fun Mark(g: Glyph, ink: Color, move: GraphicsLayerScope.() -> Unit) {
    val pen = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.3f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND } }
    Canvas(Modifier.fillMaxSize().graphicsLayer { move() }) {
        val s = size.minDimension * 13 / 20 / 24
        pen.color = ink.toArgb()
        drawIntoCanvas { c -> val n = c.nativeCanvas; n.save(); n.translate((size.width - 24 * s) / 2, (size.height - 24 * s) / 2); n.scale(s, s); n.drawPath(g.path, pen); n.restore() }
    }
}
