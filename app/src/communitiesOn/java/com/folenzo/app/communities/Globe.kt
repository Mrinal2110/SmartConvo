package com.folenzo.app.communities

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.folenzo.app.ui.Colors
import com.folenzo.app.ui.TextHi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The globe behind the Community page (0.9.96): dots where there is land, a soft glow, small stars around it, and three beams that circle it.
 * It turns slowly, scrolling turns it faster, a tap calls the nearest beam and a double tap calls it fast.
 */

private const val SPEED = 1.2f
private const val ORBIT = 12f
private const val LOW = 0.2f
private const val LONG = 88
private const val CELL = 6
private val CT = cos(0.22f)
private val ST = sin(0.22f)
private const val TWO_PI = (2 * PI).toFloat()
private const val LEVELS = 16

/** What the panel can change is in [GlobeLook]. */
internal class Globe(val look: GlobeLook = GlobeLook()) : Living() {
    private val strength = look.ink / 100f
    private class Star(var a: Float, val q: Float, val u: Float, val k: Float, val v: Float, val p: Float, val w: Float, val o: Float, val kind: Int, val s: Float, val x: Float = 0f, val y: Float = 0f)
    private class Beam(var th: Float, val v: Float, var p: Float) {
        var ph = 0f; var off = 0f; var to: FloatArray? = null; var fast = false
        val x = FloatArray(LONG); val y = FloatArray(LONG); val z = FloatArray(LONG); var n = 0; var head = -1
        fun add(a: Float, b: Float, c: Float) { head = (head + 1) % LONG; x[head] = a; y[head] = b; z[head] = c; if (n < LONG) n++ }
        /** The i-th point, the oldest first. */
        fun at(i: Int) = (head - n + 1 + i + 2 * LONG) % LONG
    }
    private class Ring(val x: Float, val y: Float, var r: Float, val most: Float, var o: Float)

    private var cx = 0f; private var cy = 0f; private var gr = 0f
    private var land = FloatArray(0) // x, y, z of each dot
    private var halo = emptyList<Star>(); private var far = emptyList<Star>()
    private val beams = List(look.beams) { Beam(it * 2.1f + rnd.nextFloat() * TWO_PI, (0.45f + rnd.nextFloat() * 0.35f) * (if (it % 2 == 1) -1 else 1), rnd.nextFloat() * TWO_PI) }
    private val rings = ArrayList<Ring>()
    private var time = 0f; private var rot = -1.36f; private var vel = 0f; private var sR = sin(rot); private var cR = cos(rot)
    private var shade = FloatArray(0); private var sw = 0; private var sh = 0; private var shadeOf: List<Hush.Box>? = null
    private var stars: Array<Bitmap?> = arrayOfNulls(3); private var starsAt = 0f
    override fun ready() = land.isNotEmpty() && gr > 0

    suspend fun fill(px: IntSize, u: Float) {
        if (land.isEmpty()) land = withContext(Dispatchers.Default) { lay() }
        wide = px.width / u; high = px.height / u
        cx = wide / 2; cy = (high + above) / 2 - above; gr = minOf(wide, high) * look.size / 100f // the middle of the screen, not of the page
        sw = ceil(wide / CELL).toInt() + 1; sh = ceil(high / CELL).toInt() + 1; shade = FloatArray(sw * sh) { 1f }; shadeOf = null
        halo = List(look.stars) { i -> val t = rnd.nextFloat() * 2 - 1
            Star(rnd.nextFloat() * TWO_PI, sqrt(1 - t * t), t, 1.04f + rnd.nextFloat().pow(1.7f) * 0.95f, 0.05f + rnd.nextFloat() * 0.06f, rnd.nextFloat() * TWO_PI, 0.7f + rnd.nextFloat() * 1.6f, 0.35f + rnd.nextFloat() * 0.65f, if (i % 11 == 0) 2 else if (i % 4 == 0) 1 else 0, 0.9f + rnd.nextFloat() * 0.9f) }
        far = List(look.stars / 4) { Star(0f, 0f, 0f, 0f, 0f, rnd.nextFloat() * TWO_PI, 0.4f + rnd.nextFloat(), 0.2f + rnd.nextFloat() * 0.35f, 0, 0.8f + rnd.nextFloat() * 0.7f, rnd.nextFloat() * wide, rnd.nextFloat() * high) }
        beams.forEach { it.n = 0; it.head = -1 }; rings.clear()
        if (starsAt != u) { stars = arrayOf(null, starPicture(12, u, false), starPicture(18, u, true)); starsAt = u }
        glow = null
        repeat(LONG) { step() } // the beams have their tails from the first moment
    }

    /** The dots of an even net over the ball that fall on land. */
    private fun lay(): FloatArray {
        val map = android.util.Base64.decode(LAND, android.util.Base64.DEFAULT)
        fun isLand(lat: Double, lon: Double): Boolean {
            val i = minOf(119, floor((90 - lat) / 1.5).toInt()) * 240 + minOf(239, floor((lon + 180) / 1.5).toInt())
            return map[i shr 3].toInt() and (128 shr (i and 7)) != 0
        }
        val out = ArrayList<Float>(); val turn = PI * (3 - sqrt(5.0))
        for (i in 0 until look.dots) {
            val y = 1 - i / (look.dots - 1.0) * 2; val q = sqrt((1 - y * y).coerceAtLeast(0.0)); val lon = (turn * i + PI) % (2 * PI) - PI
            if (isLand(Math.toDegrees(asin(y)), Math.toDegrees(lon))) { out += (sin(lon) * q).toFloat(); out += -y.toFloat(); out += (cos(lon) * q).toFloat() }
        }
        return out.toFloatArray()
    }

    private fun starPicture(size: Int, u: Float, cross: Boolean): Bitmap {
        val b = Bitmap.createBitmap(ceil(size * u).toInt(), ceil(size * u).toInt(), Bitmap.Config.ALPHA_8); val c = android.graphics.Canvas(b); c.scale(u, u); c.translate(size / 2f, size / 2f)
        val r = if (cross) 7f else 5.5f; val soft = Paint(Paint.ANTI_ALIAS_FLAG); soft.shader = RadialGradient(0f, 0f, r, ((if (cross) 0.35f else 0.4f) * 255).toInt() shl 24, 0, Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, r, soft)
        val full = Paint(Paint.ANTI_ALIAS_FLAG)
        if (!cross) c.drawCircle(0f, 0f, 1.15f, full)
        else c.drawPath(android.graphics.Path().apply { for (i in 0 until 8) { val a = i * PI.toFloat() / 4; val l = if (i % 2 == 1) 1.05f else 6.6f; if (i == 0) moveTo(sin(a) * l, -cos(a) * l) else lineTo(sin(a) * l, -cos(a) * l) }; close() }, full)
        return b
    }

    private fun turnIn(a: Float) = atan2(sin(a), cos(a))

    override fun step() {
        if (gr <= 0) return
        time += STEP; rot = turnIn(rot + 0.18f * look.spin * STEP + vel); val hv = vel * 0.5f; vel = if (abs(vel) < 1e-5f) 0f else vel * 0.92f; sR = sin(rot); cR = cos(rot)
        for (s in halo) s.a += s.v * look.spin * STEP + hv
        beams.forEachIndexed { i, b ->
            b.p += STEP * 0.65f * SPEED * look.speed; val want = sin(b.p + i * 1.4f) * 1.15f; val to = b.to
            if (to != null) {
                val t = turnIn(to[0] - b.th); val f = to[1] - b.ph; val k = (if (b.fast) 5.4f else 2.6f) * STEP
                b.th += t * k; b.ph += f * k; b.off = b.ph - want; if (abs(t) < 0.04f && abs(f) < 0.04f) { b.to = null; b.fast = false }
            } else { b.th += b.v * SPEED * look.speed * STEP; b.off *= 0.985f; b.ph = want + b.off } // glides back to its own path
            val c = cos(b.ph); val x = sin(b.th) * c; val y = -sin(b.ph); val z = cos(b.th) * c; val r = gr + ORBIT; val zz = z * cR - x * sR
            b.add(cx + (x * cR + z * sR) * r, cy + (y * CT + zz * ST) * r, zz * CT - y * ST)
        }
        for (r in rings) { r.r += (r.most - r.r) * 0.14f; r.o *= 0.9f }
        rings.removeAll { it.o < 0.03f }
    }

    override fun scrolled(by: Float) { vel = (vel + by * 0.00055f).coerceIn(-0.08f, 0.08f) }
    override fun drag(by: Float) = scrolled(by)
    override fun tap(x: Float, y: Float, fast: Boolean) {
        if (gr <= 0) return
        rings += Ring(x, y, 4f, if (fast) 34f else 24f, 0.75f)
        val r = gr + ORBIT; var nx = (x - cx) / r; var ny = (y - cy) / r; val l = hypot(nx, ny); if (l > 1) { nx /= l; ny /= l }
        val nz = sqrt((1 - nx * nx - ny * ny).coerceAtLeast(0f)); val yy = ny * CT - nz * ST; val z = ny * ST + nz * CT
        val b = beams.minByOrNull { if (it.n == 0) 1e9f else hypot(it.x[it.head] - x, it.y[it.head] - y) } ?: return
        b.to = floatArrayOf(atan2(nx * cR - z * sR, nx * sR + z * cR), asin((-yy).coerceIn(-1f, 1f)).coerceIn(-1.35f, 1.35f)); b.fast = fast
    }

    /** A coarse map of the screen with soft edges around the words, so each dot only looks up one number. */
    private fun shadeOver(words: List<Hush.Box>) {
        shade.fill(1f); val soft = 14f
        for (w in words) {
            val r1 = minOf(sh - 1, floor((w.b + soft) / CELL).toInt()); val c1 = minOf(sw - 1, floor((w.r + soft) / CELL).toInt())
            for (i in maxOf(0, floor((w.t - soft) / CELL).toInt())..r1) for (j in maxOf(0, floor((w.l - soft) / CELL).toInt())..c1) {
                val x = (j + 0.5f) * CELL; val y = (i + 0.5f) * CELL; val d = hypot(maxOf(w.l - x, 0f, x - w.r), maxOf(w.t - y, 0f, y - w.b))
                val q = LOW + (1 - LOW) * ((d - 3) / (soft - 3)).coerceIn(0f, 1f); val k = i * sw + j; if (q < shade[k]) shade[k] = q
            }
        }
    }
    private fun dim(x: Float, y: Float) = if (x < 0 || y < 0 || x >= wide || y >= high) 0f else shade[(y / CELL).toInt() * sw + (x / CELL).toInt()]

    private var glow: Paint? = null; private var ball: Paint? = null; private var lookOf = 0
    private val round = android.graphics.Path()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dots = Paint().apply { strokeCap = Paint.Cap.BUTT }
    private val to = android.graphics.RectF()
    private val heap = Array(3 * LEVELS) { FloatArray(64) }; private val many = IntArray(3 * LEVELS)

    private fun alpha(ink: Int, a: Float) = (ink and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24)
    private fun still(ink: Int, dark: Boolean) {
        val k = strength * if (dark) 0.87f else 0.42f; val r = gr * 1.95f; val from = 0.9f / 1.95f
        val at = floatArrayOf(0f, 0.09f, 0.16f, 0.3f, 0.5f, 0.75f, 1f); val a = floatArrayOf(0.2f, 0.2f, 0.13f, 0.075f, 0.034f, 0.01f, 0f)
        glow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = RadialGradient(cx, cy, r, IntArray(7) { alpha(ink, a[it] * k) }, FloatArray(7) { from + at[it] * (1 - from) }, Shader.TileMode.CLAMP) }
        val b = if (dark) intArrayOf(0xFF2E2E2E.toInt(), 0xFF1F1F1F.toInt(), 0xFF151515.toInt()) else intArrayOf(0xFFFFFFFF.toInt(), 0xFFF4F4F5.toInt(), 0xFFE6E6E9.toInt())
        ball = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = RadialGradient(cx + gr * 0.18f, cy - gr * 0.18f, gr * 1.26f, IntArray(3) { alpha(b[it], strength) }, floatArrayOf(0.08f, 0.62f, 1f), Shader.TileMode.CLAMP) }
        round.reset(); round.addCircle(cx, cy, gr, android.graphics.Path.Direction.CW)
    }

    private fun star(c: android.graphics.Canvas, s: Star, x: Float, y: Float, a: Float) {
        if (a < 0.02f) return
        pen.alpha = (a.coerceAtMost(1f) * strength * 255).toInt(); val pic = stars[s.kind]
        if (pic != null) { val n = (if (s.kind == 2) 18 else 12) * (0.75f + s.s * 0.25f); to.set(x - n / 2, y - n / 2, x + n / 2, y + n / 2); c.drawBitmap(pic, null, to, pen) }
        else { val h = s.s / 2; c.drawRect(x - h, y - h, x + h, y + h, pen) }
    }

    private fun trails(c: android.graphics.Canvas, front: Boolean) {
        for (b in beams) {
            val n = b.n - 1; if (n < 1) continue
            for (i in 1..n) {
                val p = b.at(i - 1); val q = b.at(i)
                if ((b.z[p] + b.z[q] >= 0) != front) continue
                if (!front && hypot(b.x[q] - cx, b.y[q] - cy) < gr) continue // hidden by the globe
                val f = i / n.toFloat()
                pen.alpha = (255 * strength * (if (front) 0.08f + f * 0.62f else 0.03f + f * 0.2f) * dim(b.x[q], b.y[q])).toInt(); pen.strokeWidth = if (front) 0.6f + f * 1.15f else 0.5f + f * 0.65f
                c.drawLine(b.x[p], b.y[p], b.x[q], b.y[q], pen)
            }
            val h = b.head
            if (front && b.z[h] >= 0) { pen.alpha = (255 * strength * 0.85f * dim(b.x[h], b.y[h])).toInt(); c.drawCircle(b.x[h], b.y[h], 1.8f, pen) }
        }
    }

    fun draw(c: android.graphics.Canvas, ink: Int, dark: Boolean, words: List<Hush.Box>) {
        if (words !== shadeOf) { shadeOver(words); shadeOf = words }
        if (glow == null || lookOf != ink) { still(ink, dark); lookOf = ink }
        c.save(); @Suppress("DEPRECATION") if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(round); c.drawCircle(cx, cy, gr * 1.95f, glow!!); c.restore()
        c.drawCircle(cx, cy, gr, ball!!)
        pen.color = ink; pen.style = Paint.Style.FILL; val lit = if (dark) 0.9f else 0.8f; val every = if (easy) 2 else 1
        for (i in far.indices step every) { val s = far[i]; if (hypot(s.x - cx, s.y - cy) > gr + 3) star(c, s, s.x, s.y, s.o * (0.65f + 0.35f * sin(time * s.w + s.p)) * dim(s.x, s.y) * lit) }
        for (i in halo.indices step every) {
            val s = halo[i]; val r = gr * s.k; val z = cos(s.a) * s.q; val x = cx + sin(s.a) * s.q * r; val y = cy + (s.u * CT + z * ST) * r; val d = hypot(x - cx, y - cy) - gr
            if (d > 1) star(c, s, x, y, s.o * (0.62f + 0.38f * sin(time * s.w + s.p)) * minOf(1f, (d - 1) / 8) * dim(x, y) * lit)
        }
        trails(c, false)
        // The thin edge, in short pieces so it too is quieter behind words.
        pen.style = Paint.Style.STROKE; pen.strokeWidth = 1.25f; to.set(cx - gr + 0.5f, cy - gr + 0.5f, cx + gr - 0.5f, cy + gr - 0.5f)
        for (i in 0 until 72) { val m = (i + 0.5f) * PI.toFloat() / 36; pen.alpha = (255 * strength * 0.16f * dim(cx + cos(m) * gr, cy + sin(m) * gr)).toInt(); c.drawArc(to, i * 5f, 5f, false, pen) }
        // The land: dots of the same size and strength go to the screen together.
        many.fill(0); val strong = if (dark) 0.62f else 0.58f; var i = 0
        while (i < land.size) {
            val ox = land[i]; val oy = land[i + 1]; val oz = land[i + 2]; val zz = oz * cR - ox * sR; val z = zz * CT - oy * ST
            if (z >= -0.05f) {
                val x = cx + (ox * cR + oz * sR) * gr; val y = cy + (oy * CT + zz * ST) * gr; val a = maxOf(0.04f, (z + 0.05f) * strong) * dim(x, y)
                val k = (i / 3 % 3) * LEVELS + (a / 0.66f * (LEVELS - 1)).roundToInt().coerceIn(0, LEVELS - 1)
                var l = heap[k]; val n = many[k]; if (n + 2 > l.size) { l = l.copyOf(l.size * 2); heap[k] = l }
                l[n] = x; l[n + 1] = y; many[k] = n + 2
            }
            i += 3
        }
        for (k in many.indices) if (many[k] > 0) { dots.color = alpha(ink, strength * maxOf(0.012f, (k % LEVELS) * 0.66f / (LEVELS - 1))); dots.strokeWidth = 1.15f + (k / LEVELS) * 0.17f; c.drawPoints(heap[k], 0, many[k], dots) }
        pen.style = Paint.Style.FILL; trails(c, true)
        pen.style = Paint.Style.STROKE; pen.strokeWidth = 1f
        for (r in rings) { pen.alpha = (255 * strength * r.o).toInt(); c.drawCircle(r.x, r.y, r.r, pen) }
    }
}

/** The globe behind the Community page. */
@Composable
internal fun GlobeBehind(globe: Globe, scroll: ScrollState, hush: Hush, awake: () -> Boolean, modifier: Modifier = Modifier) {
    val ink = globe.look.hex ?: TextHi.toArgb(); val dark = Colors.p.dark
    Behind(globe, scroll, hush, awake, globe.look.moves, modifier, sized = { s, u -> globe.fill(s, u) }) { c, _, words, _, _ -> globe.draw(c, ink, dark, words) }
}

/** Land and sea, 240 squares across and 120 down, one bit each. Cut from Natural Earth (public domain), taken from world-atlas 2.0.2 (ISC). */
private const val LAND = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAD/wAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAB//8////44AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAPx/n////+AAAA/AAYAAAAfAAAAAAAAAAAAAAAAEO3v4f////+AAAPgAAAAAAAAcAAAAAAAAAAAAAADAAAfgP////+AAAHAAAAAAAAAMAAAAAAAAAAAAAAA9jjCAAP///+AAAAAAAAHgAAP/8AAPAAAAAAAAAAcAAAAAAD///8AAAAAAAAYAAD//gAAAAAAAAAAAAAe6zs/AAB///4AAAAAAABgDA/////wGAAAAwAEAAAI/wM//AAf//4AAAAAAABwHf/////z/+AABAB//wPI/+sEP4A///wAAAAf8AACHf////////8B8wH/////ww3mB4Af/8AAAAD//xjf7v///////////7A////////+B/g//gAAAAH//4///f///////////GH////////0P5Af4AH4AAPx+H///////////////AAf///////Ng+AP4ADAAA/n////////////////+AD///////8COMAHwAAAAD/P///////////////v8AD/7/////4APwABgAAAAH/P//////////////wfAAA+AH////4APzAAAAAAAD/D/////////////JhgAAAFAAf///8AH/gAAAAAIAOD////////////4AHAAAAQAAP////wH/gAAAAAMBuP////////////wAPgAACAAAH////+f/8AAAAAWAhf////////////AAPAAAAAAAT////+f/+AAAAA3H//////////////+AOAAAAAAAB/////f/8AAAAAHn//////////////+AIAAAAAAAB//////8wAAAAAMf//////////////9AAAAAAAAAA//////2HAAAAAF///////////////4AAAAAAAAAAf/////+AgAAAAD///////////////4AAAAAAAAAAf//////wAAAAAB///yfx/////////wAAAAAAAAAAf/////yAAAAAAB/z/gPj/////////jAAAAAAAAAAf/////gAAAAAA/wY/gDx////////8HAAAAAAAAAAf/////AAAAAAA/gGfnn4////////wAAAAAAAAAAAf////+AAAAAAA/ACY//4///////1gGAAAAAAAAAAP////8AAAAAAA/ACM//4///////hwEAAAAAAAAAAH////4AAAAAAAOLgA//////////4wcAAAAAAAAAAH////4AAAAAAAN/gDC/////////wz8AAAAAAAAAAB////wAAAAAAAf/gAA/////////wDgAAAAAAAAAAA////AAAAAAAA//8YB/////////4EAAAAAAAAAAAAX///AAAAAAAA///f//////////4AAAAAAAAAAAAAX/5BAAAAAAAB//////z///////4AAAAAAAAAAAAAb/gBAAAAAAAH////8/5///////4AAAAAAAAAAAAAF/gBoAAAAAAP////+/4f//////wAAAAAAAAAAAAAE/gAAAAAAAAP////+f8wH/////gAAAAAAAAAAAAAAfgAAAAAAAAf/////P/4D/////IAAAAAAAAAAAAAAPgAQAAAAAAf/////v/8D/+f/4AAAAAAAAAAAAAAAPgwOAAAAAAf/////n/4Af8P+AAAAAAAAAAAAAAAAHxwAwAAAAAf/////n/wAfwH+wAAAAAAAAAAAAAAAB/gAAAAAAAf/////z/gAfgH+AMAAAAAAAAAAAAAAAT8AAAAAAAf/////z+AAfAF/AIAAAAAAAAAAAAAAAB+AAAAAAAf/////94AAOAB/gIAAAAAAAAAAAAAAAAMAAAAAAAf//////AAAOAA/gCAAAAAAAAAAAAAAAAEBQAAAAAP/////+MAAGAAHAFAAAAAAAAAAAAAAAACDfgAAAAH//////8AAGAACAAAAAAAAAAAAAAAAAABP/wAAAAH//////4AABABgADAAAAAAAAAAAAAAAAAP/4AAAAD//////4AABAAQABAAAAAAAAAAAAAAAAAP//gAAAA/H////wAAAACYBgAAAAAAAAAAAAAAAAAH//wAAAAAA////wAAAADYDAAAAAAAAAAAAAAAAAAP//wAAAAAA////gAAAABoPgAAAAAAAAAAAAAAAAAf//4AAAAAA///+AAAAAA4fuQAAAAAAAAAAAAAAAA///+AAAAAA///8AAAAAAYfASAAAAAAAAAAAAAAAA////AAAAAA///4AAAAAAcfYBYAAAAAAAAAAAAAAA////8AAAAAf//4AAAAAAOCEh/AAAAAAAAAAAAAAA/////AAAAAP//wAAAAAAGAAAPgAAAAAAAAAAAAAA/////gAAAAP//wAAAAAADIABPwIAAAAAAAAAAAAAf////gAAAAH//wAAAAAAAOAAPYCAAAAAAAAAAAAAP////AAAAAH//4AAAAAAAACAAMAAAAAAAAAAAAAAP///+AAAAAH//4AAAAAAAAAAAAAAAAAAAAAAAAAAH///+AAAAAH//4AAAAAAAAAHhAAAAAAAAAAAAAAAH///8AAAAAP//4IAAAAAAAAvjAAAAAAAAAAAAAAAD///8AAAAAP//4cAAAAAAAB/jgAAAAAAAAAAAAAAA///8AAAAAP//h4AAAAAAAD/7gAAAAAAAAAAAAAAAf//8AAAAAP//B4AAAAAAAH//wAAAAAAAAAAAAAAAf//4AAAAAH/+AwAAAAAAAf//4AQAAAAAAAAAAAAAf//4AAAAAH//BwAAAAAAB///8AIAAAAAAAAAAAAAf//gAAAAAD//BwAAAAAAD///+AAAAAAAAAAAAAAAf/8AAAAAAD/+BgAAAAAAD////AAAAAAAAAAAAAAAf/8AAAAAAD/8AAAAAAAAD////AAAAAAAAAAAAAAAf/8AAAAAAD/8AAAAAAAAD////AAAAAAAAAAAAAAA//4AAAAAAB/4AAAAAAAAB////AAAAAAAAAAAAAAA//wAAAAAAA/wAAAAAAAAB////AAAAAAAAAAAAAAA//gAAAAAAA/gAAAAAAAAB/h//AAAAAAAAAAAAAAA//AAAAAAAA+AAAAAAAAAB+Av+AAAAAAAAAAAAAAA/8AAAAAAAAAAAAAAAAAAAAAP8AAQAAAAAAAAAAAB/8AAAAAAAAAAAAAAAAAAAAAH8AAIAAAAAAAAAAAB/4AAAAAAAAAAAAAAAAAAAAADQAAOAAAAAAAAAAAB/gAAAAAAAAAAAAAAAAAAAAAAAAAMAAAAAAAAAAAB+AAAAAAAAAAAAAAAAAAAAAAAYAAIAAAAAAAAAAAB+AAAAAAAAAAAAAAAAAAAAAAAYAAwAAAAAAAAAAAD8AAAAAAAAAAAAAAAAAAAAAAAAADAAAAAAAAAAAAD4AAAAAAAAAAAAAAAAAAAAAAAAAHAAAAAAAAAAAAD8AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAD4AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAADwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAADwYAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAB4AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA+AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
