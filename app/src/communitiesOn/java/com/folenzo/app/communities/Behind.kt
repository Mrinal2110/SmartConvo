package com.folenzo.app.communities

import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.edged
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.TextHi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/*
 * What lives behind Community (0.9.96): small icons that a beam parts like water behind a person's own profile, and in Globe.kt
 * a dotted globe behind the Community page. Both only run while their page is really on the screen, always in steps of 1/60 s, are quieter
 * behind the page's own words, and stand still when the phone's movement is switched off.
 */

internal const val STEP = 1f / 60

// ---------- where the page's own words are ----------

/** The words of the page over a background, so it can be quieter behind them. */
internal class Hush {
    internal class Spot(val fixed: Boolean) { var at: LayoutCoordinates? = null; var text: TextLayoutResult? = null }
    val spots = LinkedHashSet<Spot>()
    /** The page's frames of frosted glass ([frosted]): what lives behind is blurred and paler inside them. */
    val frames = LinkedHashSet<Spot>()
    var glass: List<Box> = emptyList(); private set
    /** Left, top, right, bottom of each, in dp on the background; [fixed] ones don't scroll. */
    class Box(val l: Float, val t: Float, val r: Float, val b: Float, val fixed: Boolean)
    var boxes: List<Box> = emptyList(); private set

    fun look(on: LayoutCoordinates?, u: Float, scrolled: Float) {
        val o = on?.takeIf { it.isAttached }?.positionInRoot() ?: return
        glass = frames.mapNotNull { s ->
            val c = s.at?.takeIf { it.isAttached } ?: return@mapNotNull null
            val p = c.positionInRoot() - o
            if (c.size.width < 1 || c.size.height < 1) null else Box(p.x / u, p.y / u + scrolled, (p.x + c.size.width) / u, (p.y + c.size.height) / u + scrolled, false)
        }
        boxes = spots.mapNotNull { s ->
            val c = s.at?.takeIf { it.isAttached } ?: return@mapNotNull null
            val p = c.positionInRoot() - o; val text = s.text
            // Only as wide as what is written, not as the room it was given.
            val l = if (text == null || text.lineCount == 0) 0f else (0 until text.lineCount).minOf { text.getLineLeft(it) }
            val r = if (text == null || text.lineCount == 0) c.size.width.toFloat() else (0 until text.lineCount).maxOf { text.getLineRight(it) }
            val down = if (s.fixed) 0f else scrolled
            if (r - l < 2f) null else Box((p.x + l) / u, p.y / u + down, (p.x + r) / u, (p.y + c.size.height) / u + down, s.fixed)
        }
    }
}

internal val LocalHush = staticCompositionLocalOf<Hush?> { null }
/** Words that stay in place while the page under them scrolls. */
internal val LocalHushFixed = staticCompositionLocalOf { false }

/** Material's Text, which also tells the background behind the page where it stands. */
@Composable
internal fun HushText(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, letterSpacing: TextUnit = TextUnit.Unspecified, style: TextStyle = LocalTextStyle.current,
) {
    val spot = hushSpot()
    androidx.compose.material3.Text(text, modifier.then(spot?.let { s -> Modifier.onGloballyPositioned { s.at = it } } ?: Modifier), color = color, fontSize = fontSize, fontWeight = fontWeight, fontFamily = fontFamily, textAlign = textAlign, lineHeight = lineHeight,
        overflow = overflow, softWrap = softWrap, maxLines = maxLines, letterSpacing = letterSpacing, onTextLayout = { spot?.text = it }, style = style)
}

/** The same for anything else that is read: a number that rolls. */
@Composable
internal fun Modifier.hush(): Modifier { val s = hushSpot() ?: return this; return onGloballyPositioned { s.at = it } }

@Composable
private fun hushSpot(): Hush.Spot? {
    val hush = LocalHush.current ?: return null
    val fixed = LocalHushFixed.current
    val spot = remember(hush, fixed) { Hush.Spot(fixed) }
    DisposableEffect(hush, spot) { hush.spots += spot; onDispose { hush.spots -= spot } }
    return spot
}

private val GLASS_CORNER = 14.dp

/**
 * A frame of frosted glass over what lives behind the page. Without anything behind it, it is an ordinary frame. [edge]: draw
 * its own edge, unless what stands in it brings one.
 */
@Composable
internal fun Modifier.frosted(edge: Boolean = true): Modifier {
    val hush = LocalHush.current ?: return if (edge) edged() else this
    val spot = remember(hush) { Hush.Spot(false) }
    DisposableEffect(hush, spot) { hush.frames += spot; onDispose { hush.frames -= spot } }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(GLASS_CORNER)
    val dark = com.folenzo.app.ui.Colors.p.dark
    val fill = androidx.compose.ui.graphics.Brush.verticalGradient(if (dark) listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.045f)) else listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.34f)))
    return this.onGloballyPositioned { spot.at = it }.clip(shape).background(fill, shape)
        .then(if (edge) Modifier.border(1.dp, if (dark) Color.White.copy(alpha = 0.17f) else Color(0xFF0A0A0A).copy(alpha = 0.13f), shape) else Modifier)
}

// ---------- the clock both share ----------

/** A picture that moves in steps. All of it is measured in dp. */
internal abstract class Living {
    var wide = 0f; var high = 0f
    /** From the top of the phone to this picture, so it can find the middle of the screen. */
    var above = 0f
    /** Counts up whenever it should be drawn again. */
    var frame by mutableIntStateOf(0)
    /** A phone that can't keep up gets half the redraws, by itself. */
    var easy = false
    protected val rnd = Random(System.nanoTime())
    abstract fun step()
    abstract fun scrolled(by: Float)
    abstract fun tap(x: Float, y: Float, fast: Boolean)
    open fun drag(by: Float) {}
    abstract fun ready(): Boolean

    /** Runs until it is cancelled. [look] measures the words, a few times a second. */
    suspend fun run(scroll: ScrollState, u: Float, look: () -> Unit) {
        look(); frame++
        var old = 0L; var left = 0f; var top = scroll.value; var tick = 0; var slow = 0f
        while (true) withInfiniteAnimationFrameNanos { now ->
            val raw = if (old == 0L) STEP else (now - old) / 1e9f; old = now
            left += raw.coerceAtMost(0.05f)
            if (scroll.value != top) { scrolled((scroll.value - top) / u); top = scroll.value }
            if (left < STEP * (if (easy) 2 else 1) - 1e-3f) return@withInfiniteAnimationFrameNanos
            var n = 0
            while (left >= STEP - 1e-3f && n++ < 3) { step(); left -= STEP }
            if (left > STEP) left = 0f
            if (tick++ % 30 == 0 || tick == 17) look()
            if (!easy) { slow = if (raw > 0.026f) slow + 1 else (slow - 0.25f).coerceAtLeast(0f); if (slow > 45) easy = true }
            frame++
        }
    }
}

/** Lets a finger on the page reach the picture behind it, and takes nothing away from the page. */
@Composable
internal fun Modifier.callsBeam(live: Living?, scroll: ScrollState, near: Float, awake: () -> Boolean): Modifier {
    val still = LocalReduceMotion.current
    val up by rememberUpdatedState(awake)
    if (live == null || still) return this
    return pointerInput(live, scroll) {
        var before = Offset.Zero; var at = 0L
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!up()) return@awaitEachGesture
            val p = d.position / density; val fast = at != 0L && d.uptimeMillis - at < 320 && (p - before).getDistance() < near
            before = p; at = d.uptimeMillis
            live.tap(p.x, p.y, fast)
            var y = p.y
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == d.id } ?: break
                if (!c.pressed) break
                // A short page has nothing to scroll, so there the finger itself moves the picture.
                if (scroll.maxValue <= 1) live.drag(y - c.position.y / density)
                y = c.position.y / density
            }
        }
    }
}

private class Kept { var first: List<Hush.Box>? = null; var second = -1f; var third: List<Hush.Box> = emptyList(); var glass: List<Hush.Box> = emptyList() }

/** Draws [live] behind a page, and moves it only while [awake], and only if it [moves] at all. */
@Composable
internal fun Behind(live: Living, scroll: ScrollState, hush: Hush, awake: () -> Boolean, moves: Boolean, modifier: Modifier, sized: suspend (IntSize, Float) -> Unit, draw: (android.graphics.Canvas, Float, List<Hush.Box>, List<Hush.Box>, Boolean) -> Unit) {
    val still = LocalReduceMotion.current || !moves
    val up by rememberUpdatedState(awake)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val size = remember { androidx.compose.runtime.mutableStateOf(IntSize.Zero) }
    val u = androidx.compose.ui.platform.LocalDensity.current.density
    val kept = remember { Kept() }
    fun look() = hush.look(place[0], u, scroll.value / u)
    LaunchedEffect(live, u) { snapshotFlow { size.value }.collectLatest { s ->
        if (s.width == 0 || s.height == 0) return@collectLatest
        live.above = (place[0]?.takeIf { it.isAttached }?.positionInRoot()?.y ?: 0f) / u
        sized(s, u); live.frame++
    } }
    LaunchedEffect(live, still, u) {
        snapshotFlow { up() }.collectLatest { on ->
            if (!on) return@collectLatest
            if (still) { kotlinx.coroutines.delay(280); look(); live.frame++ } else live.run(scroll, u, ::look)
        }
    }
    Canvas(modifier.onGloballyPositioned { place[0] = it }.onSizeChanged { size.value = it }) {
        if (live.frame < 0 || !live.ready()) return@Canvas
        val top = scroll.value / u
        // The same list as long as nothing moved, so what is worked out from it is kept.
        if (hush.boxes !== kept.first || top != kept.second) {
            kept.first = hush.boxes; kept.second = top
            fun here(all: List<Hush.Box>) = all.mapNotNull { b -> val y = if (b.fixed) 0f else top; if (b.b - y < 0 || b.t - y > live.high) null else Hush.Box(b.l, b.t - y, b.r, b.b - y, b.fixed) }
            kept.third = here(hush.boxes); kept.glass = here(hush.glass)
        }
        val boxes = kept.third
        drawIntoCanvas { c -> val n = c.nativeCanvas; val s = n.save(); n.scale(u, u); draw(n, u, boxes, kept.glass, still); n.restoreToCount(s) }
    }
}

// ---------- the profile: icons on water ----------

/** How the icons and the beam behind the profile behave, as Bru set them on 25 Dec. What the panel can change is in [WaterLook]. */
private const val BEAM_SPEED = 1.3f
private const val WAKE = 84f
private const val PUSH = 1.7f * 2.1f
private const val SPRING = 0.045f
private const val TRAIL = 115
private const val BEHIND_WORDS = 0.35f
private const val SOFT_INK = 0.36f / 0.22f
private const val SOFT_BLUR = 2.1f
/** Room round a blurred icon on its sheet. */
private const val SOFT_ROOM = 4f

internal class Water(val look: WaterLook = WaterLook()) : Living() {
    private class Item(val glyph: Glyph, val s: Float, val rot: Float) {
        val half = s * (abs(cos(rot)) + abs(sin(rot))) / 2 + 4
        var homeX = 0f; var homeY = 0f; var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var q = -1f // not drawn yet
        val from = android.graphics.Rect(); val soft = android.graphics.Rect()
        /** 0: outside the frames, 1: over an edge, 2: whole inside one. */
        var g = 0
    }
    private class Ring(val x: Float, val y: Float, var r: Float, val most: Float, var o: Float)
    private var items = emptyArray<Item>()
    private var sheet: Bitmap? = null
    private var softSheet: Bitmap? = null
    private val rings = ArrayList<Ring>()
    private var drift = 0f
    // The beam: where it is, where it looks, how fast it turns, and the mark it goes to.
    private var x = 0f; private var y = 0f; private var a = 0f; private var av = 0f; private var toX = 0f; private var toY = 0f
    private var called = false; private var fast = false; private var steps = 0
    private val tx = FloatArray(TRAIL); private val ty = FloatArray(TRAIL); private var head = 0
    override fun ready() = items.isNotEmpty()

    private fun mark() { toX = 18 + rnd.nextFloat() * (wide - 36); toY = 22 + rnd.nextFloat() * (high - 44) }

    /** Lays the icons out with none on another, and paints them all once on one sheet: moving them is then nearly free. */
    suspend fun fill(px: IntSize, u: Float) {
        val w = px.width / u; val h = px.height / u
        val d = u.coerceAtMost(3f)
        val (list, made, blurred) = withContext(Dispatchers.Default) {
            val all = ALL_ICONS.filter { it.key in look.icons }; val bag = ArrayList<Glyph>(); val out = ArrayList<Item>()
            repeat(look.count) {
                if (bag.isEmpty()) bag += all.shuffled(rnd) // every icon once before any comes again
                val o = Item(bag.removeAt(bag.lastIndex), look.size * (0.65f + rnd.nextFloat() * 0.7f), (rnd.nextFloat() - 0.5f) * 0.6f)
                for (n in 0 until 140) {
                    val x = 16 + rnd.nextFloat() * (w - 32); val y = 18 + rnd.nextFloat() * (h - 36)
                    if (x - o.half < 6 || x + o.half > w - 6 || y - o.half < 6 || y + o.half > h - 6 || out.any { abs(it.homeX - x) < it.half + o.half && abs(it.homeY - y) < it.half + o.half }) continue
                    o.homeX = x; o.x = x; o.homeY = y; o.y = y; out += o; break
                }
            }
            val cell = ceil(out.maxOfOrNull { it.half * 2 }.let { (it ?: 1f) * d }).toInt() + 2; val across = (1024 / cell).coerceAtLeast(1)
            val b = Bitmap.createBitmap(cell * across, cell * ((out.size + across - 1) / across).coerceAtLeast(1), Bitmap.Config.ALPHA_8)
            val c = android.graphics.Canvas(b); val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.8f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            out.forEachIndexed { i, o ->
                val l = i % across * cell; val t = i / across * cell; val n = ceil(o.half * 2 * d).toInt()
                o.from.set(l, t, l + n, t + n)
                c.save(); c.translate(l + n / 2f, t + n / 2f); c.rotate(o.rot * 180 / PI.toFloat()); c.scale(o.s / 24 * d, o.s / 24 * d); c.translate(-12f, -12f); c.drawPath(o.glyph.path, pen); c.restore()
            }
            // The same icons once more, blurred, for behind the glass: blurred once, so drawing them is only copying.
            val room = ceil(SOFT_ROOM * d).toInt(); val wideCell = cell + room * 2; val per = (1024 / wideCell).coerceAtLeast(1)
            val f = Bitmap.createBitmap(wideCell * per, wideCell * ((out.size + per - 1) / per).coerceAtLeast(1), Bitmap.Config.ALPHA_8)
            val fc = android.graphics.Canvas(f); pen.maskFilter = android.graphics.BlurMaskFilter(SOFT_BLUR * d, android.graphics.BlurMaskFilter.Blur.NORMAL)
            // Blurred at its size on the screen, so the pen draws a path that is scaled already.
            out.forEachIndexed { i, o ->
                val l = i % per * wideCell; val t = i / per * wideCell; val n = ceil(o.half * 2 * d).toInt() + room * 2
                o.soft.set(l, t, l + n, t + n)
                val k = o.s / 24 * d
                val m = android.graphics.Matrix().apply { setTranslate(-12f, -12f); postScale(k, k); postRotate(o.rot * 180 / PI.toFloat()); postTranslate(l + n / 2f, t + n / 2f) }
                val p = android.graphics.Path(o.glyph.path).apply { transform(m) }
                pen.strokeWidth = 1.8f * k; repeat(2) { fc.drawPath(p, pen) }
            }
            Triple(out.toTypedArray(), b, f)
        }
        wide = w; high = h; sheet = made; softSheet = blurred; rings.clear(); drift = 0f
        mark(); x = toX; y = toY; mark(); a = atan2(toY - y, toX - x); av = 0f; called = false; fast = false; tx.fill(x); ty.fill(y)
        items = list
    }

    private fun turnIn(v: Float): Float { var a = v; while (a > PI) a -= 2 * PI.toFloat(); while (a < -PI) a += 2 * PI.toFloat(); return a }
    private fun edge(d: Float) = (d.coerceAtLeast(0f) / 28f).pow(1.6f) * 3.8f

    override fun step() {
        if (items.isEmpty()) return
        if (look.beam) roam()
        part()
    }

    private fun roam() {
        val dx = toX - x; val dy = toY - y; val d = hypot(dx, dy).coerceAtLeast(0.001f)
        if (d < 18) { called = false; fast = false; mark() }
        val ax = dx / d + edge(28 - x) - edge(x - (wide - 28)); val ay = dy / d + edge(28 - y) - edge(y - (high - 28)); val most = (if (fast) 7.2f else 4.2f) * look.speed.coerceAtLeast(1f)
        av += ((turnIn(atan2(ay, ax) - a) * 3.4f).coerceIn(-most, most) - av) * 0.18f; a = turnIn(a + av * STEP)
        // Called, but only circling its mark: it goes straight there.
        if (called && ++steps > 240) { a = atan2(dy, dx); av = 0f }
        val v = (if (fast) 270 else 120) * BEAM_SPEED * look.speed * STEP
        x = (x + cos(a) * v).coerceIn(3f, wide - 3); y = (y + sin(a) * v).coerceIn(3f, high - 3)
        head = (head + TRAIL - 1) % TRAIL; tx[head] = x; ty[head] = y
    }

    /** The icons give way to the beam and to each other, and come back. */
    private fun part() {
        var tall = 0f; val push = if (look.beam) PUSH * look.push else 0f
        for (o in items) {
            var sy = (((o.homeY - drift) % high) + high) % high - o.y; if (sy > high / 2) sy -= high; if (sy < -high / 2) sy += high
            o.vx += (o.homeX - o.x) * SPRING; o.vy += sy * SPRING
            val ox = o.x - x; val oy = o.y - y; val d2 = ox * ox + oy * oy
            if (d2 < WAKE * WAKE && d2 > 0.01f) { val l = sqrt(d2); val f = (1 - l / WAKE).let { it * it } * push; o.vx += ox / l * f; o.vy += oy / l * f }
            o.vx *= 0.84f; o.vy *= 0.84f; o.x += o.vx; o.y += o.vy
            if (o.y < -o.half) o.y += high + o.half * 2 else if (o.y > high + o.half) o.y -= high + o.half * 2
            if (o.x < -o.half) o.x += wide + o.half * 2 else if (o.x > wide + o.half) o.x -= wide + o.half * 2
            if (o.half > tall) tall = o.half
        }
        // They push each other apart instead of overlapping. Kept in order of height, so only near ones are compared.
        for (i in 1 until items.size) { val o = items[i]; var j = i - 1; while (j >= 0 && items[j].y > o.y) { items[j + 1] = items[j]; j-- }; items[j + 1] = o }
        repeat(2) { for (i in items.indices) { val p = items[i]; for (j in i + 1 until items.size) {
            val q = items[j]; if (q.y - p.y > p.half + tall + 8) break
            val lx = p.half + q.half - abs(q.x - p.x); val ly = p.half + q.half - abs(q.y - p.y); if (lx <= 0 || ly <= 0) continue
            if (lx < ly) { val s = lx / 2 * (if (q.x >= p.x) 1 else -1); p.x -= s; q.x += s } else { val s = ly / 2 * (if (q.y >= p.y) 1 else -1); p.y -= s; q.y += s }
        } } }
        for (r in rings) { r.r += (r.most - r.r) * 0.14f; r.o *= 0.9f }
        rings.removeAll { it.o < 0.04f }
    }

    override fun scrolled(by: Float) { drift += by * 0.18f }
    override fun tap(x: Float, y: Float, fast: Boolean) {
        if (items.isEmpty()) return
        toX = x.coerceIn(18f, wide - 18); toY = y.coerceIn(22f, high - 22); called = true; this.fast = fast; steps = 0
        rings += Ring(toX, toY, 4f, if (fast) 38f else 26f, 0.9f)
    }

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val to = android.graphics.RectF()
    private val round = android.graphics.Path()
    fun draw(c: android.graphics.Canvas, ink: Int, words: List<Hush.Box>, glass: List<Hush.Box>, still: Boolean) {
        val pic = sheet ?: return
        fun over(x: Float, y: Float, half: Float) = words.any { x + half > it.l - 4 && x - half < it.r + 4 && y + half > it.t - 2 && y - half < it.b + 2 }
        fun within(x: Float, y: Float, h: Float): Int {
            var v = 0
            for (g in glass) { if (x - h > g.l + 4 && x + h < g.r - 4 && y - h > g.t + 4 && y + h < g.b - 4) return 2; if (x + h > g.l && x - h < g.r && y + h > g.t && y - h < g.b) v = 1 }
            return v
        }
        pen.color = ink; pen.style = Paint.Style.FILL
        for (o in items) {
            val q = if (over(o.x, o.y, o.half - 3)) BEHIND_WORDS else 1f
            o.q = if (still || o.q < 0) q else o.q + (q - o.q) * 0.16f
            o.g = if (glass.isEmpty()) 0 else within(o.x, o.y, o.half + SOFT_ROOM)
        }
        round.rewind()
        for (g in glass) round.addRoundRect(g.l, g.t, g.r, g.b, GLASS_CORNER.value, GLASS_CORNER.value, android.graphics.Path.Direction.CW)
        // Outside the frames as it is.
        val whole = c.save()
        if (glass.isNotEmpty()) c.clipOutPath(round)
        for (o in items) if (o.g != 2) {
            pen.alpha = (255 * look.ink / 100f * o.q).toInt()
            to.set(o.x - o.half, o.y - o.half, o.x + o.half, o.y + o.half); c.drawBitmap(pic, o.from, to, pen)
        }
        if (!still) {
            pen.style = Paint.Style.STROKE; pen.strokeWidth = 1.1f
            for (r in rings) { pen.alpha = (255 * r.o * 0.3f).toInt(); c.drawCircle(r.x, r.y, r.r, pen) }
            var q = 1f
            if (look.beam) for (i in 1 until TRAIL) {
                val p = (head + i - 1) % TRAIL; val n = (head + i) % TRAIL; val l = 1 - i / TRAIL.toFloat()
                if (i % 4 == 1) q = if (over(tx[p], ty[p], 1f)) BEHIND_WORDS else 1f
                pen.alpha = (255 * l * l * 0.72f * q).toInt(); pen.strokeWidth = 0.6f + l * 1.9f
                c.drawLine(tx[p], ty[p], tx[n], ty[n], pen)
            }
        }
        c.restoreToCount(whole)
        // Inside them the same things, blurred and paler: the beam as two wide, faint strokes.
        val soft = softSheet
        if (glass.isEmpty() || soft == null) return
        c.save(); c.clipPath(round)
        pen.style = Paint.Style.FILL
        for (o in items) if (o.g != 0) {
            pen.alpha = (255 * SOFT_INK * look.ink / 100f * (0.3f + 0.7f * o.q)).toInt(); val h = o.half + SOFT_ROOM
            to.set(o.x - h, o.y - h, o.x + h, o.y + h); c.drawBitmap(soft, o.soft, to, pen)
        }
        if (!still) {
            pen.style = Paint.Style.STROKE; pen.strokeWidth = 1.1f
            for (r in rings) { pen.alpha = (255 * r.o * 0.14f).toInt(); c.drawCircle(r.x, r.y, r.r, pen) }
            var i = 1
            while (look.beam && i < TRAIL) {
                val p = (head + i - 1) % TRAIL; val n = (head + minOf(TRAIL - 1, i + 3)) % TRAIL; val l = 1 - i / TRAIL.toFloat()
                if (within(tx[p], ty[p], 8f) != 0) {
                    val q = if (over(tx[p], ty[p], 1f)) BEHIND_WORDS else 1f
                    pen.alpha = (255 * l * l * 0.07f * (0.5f + 0.5f * q)).toInt(); pen.strokeWidth = 8f * (0.4f + l * 0.6f); c.drawLine(tx[p], ty[p], tx[n], ty[n], pen)
                    pen.alpha = (255 * l * l * 0.17f * (0.5f + 0.5f * q)).toInt(); pen.strokeWidth = 3.4f * (0.4f + l * 0.6f); c.drawLine(tx[p], ty[p], tx[n], ty[n], pen)
                }
                i += 4
            }
        }
        c.restore()
    }
}

/** The icons behind a person's own profile. */
@Composable
internal fun WaterBehind(water: Water, scroll: ScrollState, hush: Hush, awake: () -> Boolean, modifier: Modifier = Modifier) {
    val ink = water.look.hex ?: TextHi.toArgb()
    Behind(water, scroll, hush, awake, water.look.moves, modifier, sized = { s, u -> water.fill(s, u) }) { c, _, words, glass, still -> water.draw(c, ink, words, glass, still) }
}
