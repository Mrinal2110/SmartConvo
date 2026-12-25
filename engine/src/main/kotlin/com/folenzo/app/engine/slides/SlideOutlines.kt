package com.folenzo.app.engine.slides

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Puts one outline together. Angles are in degrees, clockwise from three o'clock. */
internal class Pen {
    private val ops = StringBuilder()
    private val pts = ArrayList<Float>()
    private var x = 0f
    private var y = 0f

    private fun put(op: Char, vararg p: Float): Pen { ops.append(op); p.forEach { pts += it }; if (p.isNotEmpty()) { x = p[p.size - 2]; y = p[p.size - 1] }; return this }
    fun m(px: Float, py: Float) = put('M', px, py)
    fun l(px: Float, py: Float) = put(if (ops.isEmpty()) 'M' else 'L', px, py)
    fun c(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float) = put('C', ax, ay, bx, by, px, py)
    fun q(ax: Float, ay: Float, px: Float, py: Float) = c(x + (ax - x) * 2 / 3, y + (ay - y) * 2 / 3, px + (ax - px) * 2 / 3, py + (ay - py) * 2 / 3, px, py)
    fun z() = put('Z')
    fun poly(vararg p: Float): Pen { m(p[0], p[1]); for (i in 2 until p.size step 2) l(p[i], p[i + 1]); return z() }

    /** Goes on from where it is, as if that were the point at [from] on an ellipse of [rx] by [ry]. */
    fun arc(rx: Float, ry: Float, from: Float, sweep: Float): Pen {
        if (rx <= 0f && ry <= 0f || sweep == 0f) return this
        fun real(deg: Float): Double { // the angle seen, turned into the ellipse's own
            val a = deg * PI / 180
            val t = atan2(rx * sin(a), ry * cos(a))
            return t + Math.round((a - t) / (2 * PI)) * 2 * PI
        }
        val s = sweep.coerceIn(-360f, 360f)
        val a0 = real(from); val total = if (abs(s) >= 359.99f) s * PI / 180 else real(from + s) - a0
        val cx = x - rx * cos(a0); val cy = y - ry * sin(a0)
        val n = ceil(abs(total) / (PI / 2) - 1e-6).toInt().coerceIn(1, 8)
        val d = total / n; val k = 4.0 / 3 * tan(d / 4)
        var a = a0
        repeat(n) {
            val b = a + d
            c((cx + rx * (cos(a) - k * sin(a))).toFloat(), (cy + ry * (sin(a) + k * cos(a))).toFloat(), (cx + rx * (cos(b) + k * sin(b))).toFloat(), (cy + ry * (sin(b) - k * cos(b))).toFloat(), (cx + rx * cos(b)).toFloat(), (cy + ry * sin(b)).toFloat())
            a = b
        }
        return this
    }
    fun oval(l: Float, t: Float, r: Float, b: Float): Pen = m(r, (t + b) / 2).arc((r - l) / 2, (b - t) / 2, 0f, 360f).z()
    /** A box with its own radius on each corner, from the top left clockwise. */
    fun box(l: Float, t: Float, r: Float, b: Float, tl: Float, tr: Float, br: Float, bl: Float): Pen =
        m(l, t + tl).arc(tl, tl, 180f, 90f).l(r - tr, t).arc(tr, tr, 270f, 90f).l(r, b - br).arc(br, br, 0f, 90f).l(l + bl, b).arc(bl, bl, 90f, 90f).z()

    fun done(filled: Boolean = true, stroked: Boolean = true, shade: Float = 0f) = Outline(ops.toString(), pts.toFloatArray(), filled, stroked, shade)
}

/** The outlines of PowerPoint's ready-made shapes, and of shapes people drew themselves. */
internal object SlideOutlines {
    class Made(val outlines: List<Outline>, val text: Edges)

    /** Shapes that are only a line, so they are never filled. */
    fun isLine(kind: String) = kind == "line" || kind == "lineInv" || "Connector" in kind && !kind.startsWith("flow")

    fun ready(kind: String, w: Float, h: Float, sizes: Map<String, Float>): Made {
        val s = min(w, h)
        val all = Edges(0f, 0f, w, h)
        fun a(name: String, other: Float) = sizes[name] ?: other
        fun first(other: Float) = sizes["adj"] ?: sizes["adj1"] ?: other
        fun one(p: Pen, t: Edges = all) = Made(listOf(p.done()), t)
        fun open(p: Pen, t: Edges = all) = Made(listOf(p.done(filled = false)), t)
        fun inside(part: Float) = Edges(w * part, h * part, w * (1 - part), h * (1 - part))
        fun flat(vararg p: Float, t: Edges = all) = one(Pen().poly(*FloatArray(p.size) { if (it % 2 == 0) p[it] * w else p[it] * h }), t)
        val cx = w / 2; val cy = h / 2

        fun ring(points: Int, turn: Float = -90f): Made { // a regular shape that touches its box
            val raw = List(points) { i -> val r = (turn + 360f * i / points) * PI / 180; cos(r).toFloat() to sin(r).toFloat() }
            val x0 = raw.minOf { it.first }; val x1 = raw.maxOf { it.first }; val y0 = raw.minOf { it.second }; val y1 = raw.maxOf { it.second }
            return one(Pen().poly(*raw.flatMap { listOf((it.first - x0) / (x1 - x0) * w, (it.second - y0) / (y1 - y0) * h) }.toFloatArray()), inside(0.15f))
        }
        fun star(points: Int, deep: Float): Made {
            val p = Pen()
            val sx = if (points == 5) 1.05146f else 1f; val sy = if (points == 5) 1.10557f else 1f
            repeat(points * 2) { i ->
                val r = (-90 + 180f * i / points) * PI / 180; val k = if (i % 2 == 0) 1f else deep * 2
                p.l(cx + cx * sx * k * cos(r).toFloat(), cy * sy + cy * sy * k * sin(r).toFloat())
            }
            return one(p.z(), inside(0.25f))
        }
        fun arrow(down: Boolean, back: Boolean, both: Boolean): Made {
            // Drawn pointing right along [long], then turned.
            val long = if (down) h else w; val across = if (down) w else h
            val thick = a("adj1", 0.5f).coerceIn(0f, 1f) * across; val head = min(a("adj2", 0.5f) * s, if (both) long / 2 else long)
            val t = (across - thick) / 2; val b = across - t
            val p = if (both) floatArrayOf(0f, across / 2, head, 0f, head, t, long - head, t, long - head, 0f, long, across / 2, long - head, across, long - head, b, head, b, head, across)
            else floatArrayOf(0f, t, long - head, t, long - head, 0f, long, across / 2, long - head, across, long - head, b, 0f, b)
            val out = FloatArray(p.size)
            for (i in p.indices step 2) { val along = if (back) long - p[i] else p[i]; if (down) { out[i] = p[i + 1]; out[i + 1] = along } else { out[i] = along; out[i + 1] = p[i + 1] } }
            return one(Pen().poly(*out), if (down) Edges(t, 0f, b, h) else Edges(0f, t, w, b))
        }
        fun callout(body: Pen, box: Edges): Made {
            val px = cx + a("adj1", -0.20833f) * w; val py = cy + a("adj2", 0.625f) * h
            val dx = px - cx; val dy = py - cy
            val tail = Pen()
            if (abs(dx) / w > abs(dy) / h) { val x = if (dx > 0) w else 0f; val m = if (dy > 0) h * 0.7f else h * 0.3f; tail.poly(x, m - h * 0.12f, px, py, x, m + h * 0.12f) }
            else { val y = if (dy > 0) h else 0f; val m = if (dx > 0) w * 0.7f else w * 0.3f; tail.poly(m - w * 0.12f, y, px, py, m + w * 0.12f, y) }
            return Made(listOf(tail.done(), body.done(), tail.done(stroked = false)), box)
        }
        fun rounded(r: Float, box: Edges = Edges(r * 0.29f, r * 0.29f, w - r * 0.29f, h - r * 0.29f)) = one(Pen().box(0f, 0f, w, h, r, r, r, r), box)
        fun wedge(from: Float, sweep: Float, hole: Float, joined: Boolean): Pen {
            fun point(deg: Float, k: Float): Pair<Float, Float> {
                val r = deg * PI / 180; val d = hypot(cos(r) / (cx * k).coerceAtLeast(1e-4f), sin(r) / (cy * k).coerceAtLeast(1e-4f))
                return (cx + (cos(r) / d).toFloat()) to (cy + (sin(r) / d).toFloat())
            }
            val o = point(from, 1f)
            val p = Pen().m(o.first, o.second).arc(cx, cy, from, sweep)
            if (hole > 0) { val i = point(from + sweep, hole); p.l(i.first, i.second).arc(cx * hole, cy * hole, from + sweep, -sweep).z() } else if (joined) p.l(cx, cy).z()
            return p
        }

        return when (kind) {
            "rect", "flowChartProcess", "actionButtonBlank", "textRect" -> flat(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
            "line", "straightConnector1" -> open(Pen().m(0f, 0f).l(w, h))
            "lineInv" -> open(Pen().m(0f, h).l(w, 0f))
            "bentConnector2" -> open(Pen().m(0f, 0f).l(w, 0f).l(w, h))
            "bentConnector3" -> open((a("adj1", 0.5f) * w).let { Pen().m(0f, 0f).l(it, 0f).l(it, h).l(w, h) })
            "bentConnector4" -> open(Pen().m(0f, 0f).l(a("adj1", 0.5f) * w, 0f).l(a("adj1", 0.5f) * w, a("adj2", 0.5f) * h).l(w, a("adj2", 0.5f) * h).l(w, h))
            "bentConnector5" -> open(Pen().m(0f, 0f).l(a("adj1", 0.5f) * w, 0f).l(a("adj1", 0.5f) * w, a("adj2", 0.5f) * h).l(a("adj3", 0.5f) * w, a("adj2", 0.5f) * h).l(a("adj3", 0.5f) * w, h).l(w, h))
            "curvedConnector2" -> open(Pen().m(0f, 0f).c(cx, 0f, w, cy, w, h))
            "curvedConnector3", "curvedConnector4", "curvedConnector5" -> open((a("adj1", 0.5f) * w).let { Pen().m(0f, 0f).q(it, 0f, it, cy).q(it, h, w, h) })
            "roundRect", "flowChartAlternateProcess" -> rounded(first(0.16667f).coerceIn(0f, 0.5f) * s)
            "flowChartTerminator" -> rounded(s / 2)
            "round1Rect" -> one((first(0.16667f).coerceIn(0f, 0.5f) * s).let { Pen().box(0f, 0f, w, h, 0f, it, 0f, 0f) })
            "round2SameRect" -> { val t = a("adj1", 0.16667f).coerceIn(0f, 0.5f) * s; val b = a("adj2", 0f).coerceIn(0f, 0.5f) * s; one(Pen().box(0f, 0f, w, h, t, t, b, b)) }
            "round2DiagRect" -> { val t = a("adj1", 0.16667f).coerceIn(0f, 0.5f) * s; val b = a("adj2", 0f).coerceIn(0f, 0.5f) * s; one(Pen().box(0f, 0f, w, h, t, b, t, b)) }
            "snip1Rect" -> { val d = first(0.16667f).coerceIn(0f, 0.5f) * s; one(Pen().poly(0f, 0f, w - d, 0f, w, d, w, h, 0f, h)) }
            "snip2SameRect" -> { val d = a("adj1", 0.16667f).coerceIn(0f, 0.5f) * s; val e = a("adj2", 0f).coerceIn(0f, 0.5f) * s; one(Pen().poly(d, 0f, w - d, 0f, w, d, w, h - e, w - e, h, e, h, 0f, h - e, 0f, d)) }
            "snip2DiagRect" -> { val e = a("adj1", 0f).coerceIn(0f, 0.5f) * s; val d = a("adj2", 0.16667f).coerceIn(0f, 0.5f) * s; one(Pen().poly(e, 0f, w - d, 0f, w, d, w, h - e, w - e, h, d, h, 0f, h - d, 0f, e)) }
            "snipRoundRect" -> { val r = a("adj1", 0.16667f).coerceIn(0f, 0.5f) * s; val d = a("adj2", 0.16667f).coerceIn(0f, 0.5f) * s; one(Pen().m(0f, r).arc(r, r, 180f, 90f).l(w - d, 0f).l(w, d).l(w, h).l(0f, h).z()) }
            "ellipse", "flowChartConnector" -> one(Pen().oval(0f, 0f, w, h), inside(0.1464f))
            "flowChartOr" -> Made(listOf(Pen().oval(0f, 0f, w, h).done(), Pen().m(cx, 0f).l(cx, h).m(0f, cy).l(w, cy).done(filled = false)), inside(0.1464f))
            "triangle", "flowChartExtract" -> { val at = first(0.5f); flat(at, 0f, 1f, 1f, 0f, 1f, t = Edges(w * at / 2, cy, w * (at + 1) / 2, h)) }
            "flowChartMerge" -> flat(0f, 0f, 1f, 0f, 0.5f, 1f, t = Edges(w / 4, 0f, w * 3 / 4, cy))
            "rtTriangle" -> flat(0f, 0f, 1f, 1f, 0f, 1f, t = Edges(w / 12, h * 7 / 12, w * 7 / 12, h * 11 / 12))
            "diamond", "flowChartDecision" -> flat(0.5f, 0f, 1f, 0.5f, 0.5f, 1f, 0f, 0.5f, t = inside(0.25f))
            "parallelogram" -> { val d = min(first(0.25f) * s, w); one(Pen().poly(d, 0f, w, 0f, w - d, h, 0f, h), Edges(d / 2, h * 0.1f, w - d / 2, h * 0.9f)) }
            "flowChartInputOutput" -> flat(0.2f, 0f, 1f, 0f, 0.8f, 1f, 0f, 1f, t = Edges(w * 0.2f, 0f, w * 0.8f, h))
            "trapezoid" -> { val d = min(first(0.25f) * s, w / 2); one(Pen().poly(d, 0f, w - d, 0f, w, h, 0f, h), Edges(d * 2 / 3, h / 5, w - d * 2 / 3, h)) }
            "flowChartManualOperation" -> flat(0f, 0f, 1f, 0f, 0.8f, 1f, 0.2f, 1f, t = Edges(w * 0.2f, 0f, w * 0.8f, h))
            "flowChartManualInput" -> flat(0f, 0.2f, 1f, 0f, 1f, 1f, 0f, 1f)
            "pentagon" -> ring(5)
            "heptagon" -> ring(7)
            "decagon" -> ring(10, 0f)
            "dodecagon" -> ring(12, 15f)
            "hexagon" -> { val d = min(a("adj", 0.25f) * s, w / 2); one(Pen().poly(0f, cy, d, 0f, w - d, 0f, w, cy, w - d, h, d, h), inside(0.12f)) }
            "flowChartPreparation" -> flat(0f, 0.5f, 0.2f, 0f, 0.8f, 0f, 1f, 0.5f, 0.8f, 1f, 0.2f, 1f, t = Edges(w * 0.2f, 0f, w * 0.8f, h))
            "octagon" -> { val d = first(0.29289f) * s; one(Pen().poly(0f, d, d, 0f, w - d, 0f, w, d, w, h - d, w - d, h, d, h, 0f, h - d), Edges(d / 2, d / 2, w - d / 2, h - d / 2)) }
            "plus" -> { val d = first(0.25f) * s; one(Pen().poly(0f, d, d, d, d, 0f, w - d, 0f, w - d, d, w, d, w, h - d, w - d, h - d, w - d, h, d, h, d, h - d, 0f, h - d)) }
            "homePlate", "flowChartOffpageConnector" -> { val d = min(first(0.5f) * s, w); if (kind == "homePlate") one(Pen().poly(0f, 0f, w - d, 0f, w, cy, w - d, h, 0f, h), Edges(0f, 0f, w - d / 2, h)) else flat(0f, 0f, 1f, 0f, 1f, 0.8f, 0.5f, 1f, 0f, 0.8f) }
            "chevron" -> { val d = min(first(0.5f) * s, w); one(Pen().poly(0f, 0f, w - d, 0f, w, cy, w - d, h, 0f, h, d, cy), Edges(min(d, w / 2), 0f, max(w - d, w / 2), h)) }
            "rightArrow" -> arrow(down = false, back = false, both = false)
            "leftArrow" -> arrow(down = false, back = true, both = false)
            "downArrow" -> arrow(down = true, back = false, both = false)
            "upArrow" -> arrow(down = true, back = true, both = false)
            "leftRightArrow" -> arrow(down = false, back = false, both = true)
            "upDownArrow" -> arrow(down = true, back = false, both = true)
            "notchedRightArrow" -> { val t = h * (1 - a("adj1", 0.5f)) / 2; val d = min(a("adj2", 0.5f) * s, w); val n = d * a("adj1", 0.5f); one(Pen().poly(0f, t, w - d, t, w - d, 0f, w, cy, w - d, h, w - d, h - t, 0f, h - t, n, cy), Edges(n, t, w - d / 2, h - t)) }
            "bentArrow" -> { val t = a("adj1", 0.25f) * s; val half = a("adj2", 0.25f) * s; val d = a("adj3", 0.25f) * s; val r = a("adj4", 0.4375f) * s; val y = half - t / 2
                val inner = (r - t).coerceAtLeast(0f); one(Pen().m(0f, h).l(0f, y + r).arc(r, r, 180f, 90f).l(w - d, y).l(w - d, 0f).l(w, half).l(w - d, half * 2).l(w - d, y + t).l(t + inner, y + t).arc(inner, inner, 270f, -90f).l(t, h).z()) }
            "quadArrow" -> { val t = a("adj1", 0.225f) * s / 2; val b = a("adj2", 0.225f) * s; val d = a("adj3", 0.225f) * s
                one(Pen().poly(0f, cy, d, cy - b, d, cy - t, cx - t, cy - t, cx - t, d, cx - b, d, cx, 0f, cx + b, d, cx + t, d, cx + t, cy - t, w - d, cy - t, w - d, cy - b, w, cy, w - d, cy + b, w - d, cy + t, cx + t, cy + t, cx + t, h - d, cx + b, h - d, cx, h, cx - b, h - d, cx - t, h - d, cx - t, cy + t, d, cy + t, d, cy + b)) }
            "star4" -> star(4, first(0.125f)); "star5" -> star(5, first(0.19098f)); "star6" -> star(6, first(0.28868f)); "star7" -> star(7, first(0.34601f)); "star8" -> star(8, first(0.375f))
            "star10" -> star(10, first(0.42533f)); "star12" -> star(12, first(0.375f)); "star16" -> star(16, first(0.375f)); "star24" -> star(24, first(0.375f)); "star32" -> star(32, first(0.375f))
            "irregularSeal1", "irregularSeal2" -> star(12, 0.32f)
            "sun" -> { val r = 0.5f - first(0.25f); fun p(ang: Double, f: Float) = listOf(cx + w * f * cos(ang).toFloat(), cy + h * f * sin(ang).toFloat())
                val rays = List(8) { i -> val m = i * 45 * PI / 180; val d = 11 * PI / 180; val k = r + 0.06f; Pen().poly(*(p(m, 0.5f) + p(m + d, k) + p(m - d, k)).toFloatArray()).done() }
                Made(rays + Pen().oval(cx - r * w, cy - r * h, cx + r * w, cy + r * h).done(), inside(0.25f)) }
            "arc" -> { val from = deg(sizes["adj1"], 270f); val to = deg(sizes["adj2"], 0f); val sweep = turn(to - from)
                Made(listOf(wedge(from, sweep, 0f, true).done(stroked = false), wedge(from, sweep, 0f, false).done(filled = false)), all) }
            "pie", "chord" -> { val from = deg(sizes["adj1"], if (kind == "pie") 0f else 45f); val to = deg(sizes["adj2"], 270f); one(wedge(from, turn(to - from), 0f, kind == "pie").z(), inside(0.1464f)) }
            "pieWedge" -> one(Pen().m(0f, h).arc(w, h, 180f, 90f).l(w, h).z())
            "blockArc" -> { val from = deg(sizes["adj1"], 180f); val to = deg(sizes["adj2"], 0f); one(wedge(from, turn(to - from), (1 - 2 * a("adj3", 0.25f)).coerceIn(0.001f, 1f), false)) }
            "donut" -> { val d = first(0.25f) * s; val p = Pen().oval(0f, 0f, w, h).m(w - d, cy).arc(cx - d, cy - d, 0f, -360f).z(); one(p, inside(0.1464f)) }
            "noSmoking" -> { val d = first(0.1875f) * s; val k = sqrt(0.5f); val rx = cx - d; val ry = cy - d
                Made(listOf(Pen().oval(0f, 0f, w, h).m(w - d, cy).arc(rx, ry, 0f, -360f).z().done(), Pen().poly(cx - rx * k + d * 0.35f, cy - ry * k - d * 0.35f, cx + rx * k + d * 0.35f, cy + ry * k - d * 0.35f, cx + rx * k - d * 0.35f, cy + ry * k + d * 0.35f, cx - rx * k - d * 0.35f, cy - ry * k + d * 0.35f).done()), inside(0.1464f)) }
            "frame" -> { val d = first(0.125f) * s; one(Pen().poly(0f, 0f, w, 0f, w, h, 0f, h).poly(d, d, d, h - d, w - d, h - d, w - d, d), Edges(d, d, w - d, h - d)) }
            "halfFrame" -> { val t = a("adj1", 0.33333f) * s; val l = a("adj2", 0.33333f) * s; one(Pen().poly(0f, 0f, w, 0f, w - t * w / h, t, l, t, l, h - l * h / w, 0f, h)) }
            "corner" -> { val b = a("adj1", 0.5f) * s; val l = a("adj2", 0.5f) * s; one(Pen().poly(0f, 0f, l, 0f, l, h - b, w, h - b, w, h, 0f, h), Edges(0f, h - b, w, h)) }
            "diagStripe" -> { val k = first(0.5f); one(Pen().poly(0f, h * k, w * k, 0f, w, 0f, 0f, h)) }
            "can", "flowChartMagneticDisk" -> { val r = (if (kind == "can") first(0.25f) * s else h / 3) / 2
                Made(listOf(Pen().m(0f, r).arc(cx, r, 180f, -180f).l(w, h - r).arc(cx, r, 0f, 180f).z().done(), Pen().oval(0f, 0f, w, 2 * r).done(shade = 0.3f)), Edges(0f, 2 * r, w, h - r / 2)) }
            "cube" -> { val d = first(0.25f) * s; Made(listOf(Pen().poly(0f, d, w - d, d, w - d, h, 0f, h).done(), Pen().poly(0f, d, d, 0f, w, 0f, w - d, d).done(shade = 0.2f), Pen().poly(w - d, d, w, 0f, w, h - d, w - d, h).done(shade = -0.2f)), Edges(0f, d, w - d, h)) }
            "bevel" -> { val d = first(0.125f) * s; Made(listOf(Pen().poly(d, d, w - d, d, w - d, h - d, d, h - d).done(), Pen().poly(0f, 0f, w, 0f, w - d, d, d, d).done(shade = 0.2f), Pen().poly(0f, 0f, d, d, d, h - d, 0f, h).done(shade = 0.4f), Pen().poly(0f, h, d, h - d, w - d, h - d, w, h).done(shade = -0.2f), Pen().poly(w, 0f, w, h, w - d, h - d, w - d, d).done(shade = -0.4f)), Edges(d, d, w - d, h - d)) }
            "foldedCorner" -> { val d = first(0.16667f) * s; Made(listOf(Pen().poly(0f, 0f, w, 0f, w, h - d, w - d, h, 0f, h).done(), Pen().poly(w - d, h, w - d * 0.8f, h - d * 0.8f, w, h - d).done(shade = -0.2f)), Edges(0f, 0f, w, h - d)) }
            "plaque" -> { val r = first(0.16667f) * s; one(Pen().m(0f, r).arc(r, r, 90f, -90f).l(w - r, 0f).arc(r, r, 180f, -90f).l(w, h - r).arc(r, r, 270f, -90f).l(r, h).arc(r, r, 0f, -90f).z(), Edges(r * 0.7f, r * 0.7f, w - r * 0.7f, h - r * 0.7f)) }
            "teardrop" -> { val k = first(1f); one(Pen().m(0f, cy).arc(cx, cy, 180f, 90f).q(cx + cx * k / 2, 0f, cx + cx * k, cy - cy * k).q(w, cy - cy * k / 2, w, cy).arc(cx, cy, 0f, 180f).z(), inside(0.1464f)) }
            "heart" -> one(Pen().m(cx, h / 4).c(w * 0.7083f, -h / 3, w * 1.4583f, h / 4, cx, h).c(-w * 0.4583f, h / 4, w * 0.2917f, -h / 3, cx, h / 4).z(), Edges(w / 6, h / 4, w * 5 / 6, h * 2 / 3))
            "moon" -> { val k = first(0.5f) * w; one(Pen().m(w, h).arc(w, cy, 90f, 180f).c(k * 0.9f + w * 0.1f, h * 0.2f, k * 0.9f + w * 0.1f, h * 0.8f, w, h).z()) }
            "lightningBolt" -> flat(0.392f, 0f, 0.594f, 0.281f, 0.512f, 0.314f, 0.767f, 0.557f, 0.682f, 0.593f, 1f, 1f, 0.46f, 0.689f, 0.563f, 0.642f, 0.228f, 0.45f, 0.351f, 0.393f, 0f, 0.181f, t = inside(0.35f))
            "cloud", "cloudCallout" -> { val puffs = floatArrayOf(0.09f, 0.35f, 0.14f, 0.23f, 0.24f, 0.11f, 0.42f, 0.09f, 0.55f, 0.03f, 0.69f, 0.03f, 0.8f, 0.07f, 0.89f, 0.14f, 0.975f, 0.33f, 0.99f, 0.47f, 0.94f, 0.66f, 0.86f, 0.8f, 0.71f, 0.88f, 0.55f, 0.96f, 0.4f, 0.93f, 0.24f, 0.88f, 0.1f, 0.78f, 0.03f, 0.63f, 0.03f, 0.47f)
                val p = Pen().m(puffs[0] * w, puffs[1] * h); val n = puffs.size / 2
                for (i in 1..n) { val x0 = puffs[(i - 1) * 2]; val y0 = puffs[(i - 1) * 2 + 1]; val x1 = puffs[i % n * 2]; val y1 = puffs[i % n * 2 + 1]
                    val nx = (y1 - y0) * 0.55f; val ny = -(x1 - x0) * 0.55f; p.c((x0 + nx) * w, (y0 + ny) * h, (x1 + nx) * w, (y1 + ny) * h, x1 * w, y1 * h) }
                val dots = if (kind == "cloud") emptyList() else { val px = cx + a("adj1", -0.20833f) * w; val py = cy + a("adj2", 0.625f) * h; listOf(0.72f to 0.05f, 0.88f to 0.035f, 1f to 0.02f).map { (k, r) -> val x = cx + (px - cx) * k; val y = cy + (py - cy) * k; Pen().oval(x - r * s, y - r * s, x + r * s, y + r * s).done() } }
                Made(dots + p.z().done(), inside(0.17f)) }
            "wedgeRectCallout" -> callout(Pen().poly(0f, 0f, w, 0f, w, h, 0f, h), all)
            "wedgeRoundRectCallout" -> { val r = a("adj3", 0.16667f) * s; callout(Pen().box(0f, 0f, w, h, r, r, r, r), Edges(r * 0.29f, r * 0.29f, w - r * 0.29f, h - r * 0.29f)) }
            "wedgeEllipseCallout" -> { val px = cx + a("adj1", -0.20833f) * w; val py = cy + a("adj2", 0.625f) * h; val at = (atan2((py - cy) / h, (px - cx) / w) * 180 / PI).toFloat()
                fun rim(d: Float): Pair<Float, Float> { val r = d * PI / 180; return cx + cx * cos(r).toFloat() to cy + cy * sin(r).toFloat() }
                val p = Pen().m(px, py); for (i in 0..48) rim(at + 11f + (338f) * i / 48).let { p.l(it.first, it.second) }; one(p.z(), inside(0.1464f)) }
            "leftBracket" -> { val r = min(first(0.08333f) * s, cy); one(Pen().m(w, h).arc(w, r, 90f, 90f).l(0f, r).arc(w, r, 180f, 90f), Edges(w * 0.29f, 0f, w, h)) }
            "rightBracket" -> { val r = min(first(0.08333f) * s, cy); one(Pen().m(0f, 0f).arc(w, r, 270f, 90f).l(w, h - r).arc(w, r, 0f, 90f), Edges(0f, 0f, w * 0.71f, h)) }
            "leftBrace" -> { val r = min(a("adj1", 0.08333f) * s, h / 4); val m = a("adj2", 0.5f) * h; one(Pen().m(w, h).arc(cx, r, 90f, 90f).l(cx, m + r).arc(cx, r, 0f, -90f).arc(cx, r, 90f, -90f).l(cx, r).arc(cx, r, 180f, 90f), Edges(cx, 0f, w, h)) }
            "rightBrace" -> { val r = min(a("adj1", 0.08333f) * s, h / 4); val m = a("adj2", 0.5f) * h; one(Pen().m(0f, 0f).arc(cx, r, 270f, 90f).l(cx, m - r).arc(cx, r, 180f, -90f).arc(cx, r, 270f, -90f).l(cx, h - r).arc(cx, r, 0f, 90f), Edges(0f, 0f, cx, h)) }
            "bracketPair" -> { val r = first(0.16667f) * s; one(Pen().m(r, 0f).arc(r, r, 270f, -90f).l(0f, h - r).arc(r, r, 180f, -90f).m(w - r, 0f).arc(r, r, 270f, 90f).l(w, h - r).arc(r, r, 0f, 90f)) }
            "mathPlus" -> { val d = first(0.2352f) * s / 2; val x = w * 0.1325f; val y = h * 0.1325f; one(Pen().poly(x, cy - d, cx - d, cy - d, cx - d, y, cx + d, y, cx + d, cy - d, w - x, cy - d, w - x, cy + d, cx + d, cy + d, cx + d, h - y, cx - d, h - y, cx - d, cy + d, x, cy + d)) }
            "mathMinus" -> { val d = first(0.2352f) * h / 2; val x = w * 0.1325f; one(Pen().poly(x, cy - d, w - x, cy - d, w - x, cy + d, x, cy + d)) }
            "mathEqual" -> { val d = a("adj1", 0.2352f) * h; val g = a("adj2", 0.1176f) * h / 2; val x = w * 0.1325f; one(Pen().poly(x, cy - g - d, w - x, cy - g - d, w - x, cy - g, x, cy - g).poly(x, cy + g, w - x, cy + g, w - x, cy + g + d, x, cy + g + d)) }
            "mathMultiply" -> { val d = first(0.2352f) * s * 0.3536f; val x = w * 0.2f; val y = h * 0.2f; one(Pen().poly(x + d, y - d, cx, cy - 2 * d, w - x - d, y - d, w - x + d, y + d, cx + 2 * d, cy, w - x + d, h - y - d, w - x - d, h - y + d, cx, cy + 2 * d, x + d, h - y + d, x - d, h - y - d, cx - 2 * d, cy, x - d, y + d)) }
            "flowChartDocument" -> one(Pen().m(0f, 0f).l(w, 0f).l(w, h * 0.802f).c(cx, h * 0.802f, cx, h * 1.11f, 0f, h * 0.934f).z(), Edges(0f, 0f, w, h * 0.8f))
            "flowChartPredefinedProcess" -> Made(listOf(Pen().poly(0f, 0f, w, 0f, w, h, 0f, h).done(), Pen().m(w / 8, 0f).l(w / 8, h).m(w * 7 / 8, 0f).l(w * 7 / 8, h).done(filled = false)), Edges(w / 8, 0f, w * 7 / 8, h))
            "flowChartDelay" -> one(Pen().m(0f, 0f).l(cx, 0f).arc(cx, cy, 270f, 180f).l(0f, h).z(), Edges(0f, h * 0.15f, w * 0.85f, h * 0.85f))
            "flowChartDisplay" -> one(Pen().m(0f, cy).l(w / 6, 0f).l(w * 5 / 6, 0f).arc(w / 6, cy, 270f, 180f).l(w / 6, h).z(), Edges(w / 6, 0f, w * 5 / 6, h))
            "uturnArrow" -> { val t = a("adj1", 0.25f) * s; val half = a("adj2", 0.25f) * s; val d = a("adj3", 0.25f) * s; val end = a("adj5", 0.75f) * h
                val x = w - half; val r = min(a("adj4", 0.4375f) * s, (x + t / 2) / 2); val inner = (r - t).coerceAtLeast(0f)
                one(Pen().m(0f, h).l(0f, r).arc(r, r, 180f, 90f).l(x + t / 2 - r, 0f).arc(r, r, 270f, 90f).l(x + t / 2, end - d).l(w, end - d).l(x, end).l(x - half, end - d).l(x - t / 2, end - d).l(x - t / 2, t + inner).arc(inner, inner, 0f, -90f).l(t + inner, t).arc(inner, inner, 270f, -90f).l(t, h).z()) }
            "circularArrow" -> { val t = a("adj1", 0.125f) * s; val wide = a("adj5", 0.125f) * s; val from = deg(sizes["adj4"], 180f); val to = deg(sizes["adj3"], 340f); val head = deg(sizes["adj2"], 19f)
                val ro = cx - wide + t / 2; val rp = cy - wide + t / 2; val ri = ro - t; val rq = rp - t; val sweep = turn(to - from)
                fun at(d: Float, x: Float, y: Float) = (cx + x * cos(d * PI / 180).toFloat()) to (cy + y * sin(d * PI / 180).toFloat())
                val p0 = at(from, ro, rp); val wing = at(from + sweep, cx, cy); val tip = at(from + sweep + head, (ro + ri) / 2, (rp + rq) / 2); val low = at(from + sweep, ri - wide + t / 2, rq - wide + t / 2); val back = at(from + sweep, ri, rq)
                one(Pen().m(p0.first, p0.second).arc(ro, rp, from, sweep).l(wing.first, wing.second).l(tip.first, tip.second).l(low.first, low.second).l(back.first, back.second).arc(ri, rq, from + sweep, -sweep).z()) }
            "gear6", "gear9" -> { val n = if (kind == "gear6") 6 else 9; val p = Pen(); val step = 360f / n
                for (i in 0 until n) for ((d, k) in listOf(-0.3f to 0.74f, -0.17f to 1f, 0.17f to 1f, 0.3f to 0.74f)) { val r = (-90 + (i + d) * step) * PI / 180; p.l(cx + cx * k * cos(r).toFloat(), cy + cy * k * sin(r).toFloat()) }
                one(p.z(), inside(0.25f)) }
            "ribbon2", "ribbon" -> { val up = kind == "ribbon2"; val d = a("adj1", 0.16667f) * h; val l = w * (1 - a("adj2", 0.5f)) / 2; val e = w / 8
                fun y(v: Float) = if (up) h - v else v
                val tail = Pen().poly(0f, y(d), l + e, y(d), l + e, y(h), 0f, y(h), e, y((h + d) / 2)).poly(w, y(d), w - l - e, y(d), w - l - e, y(h), w, y(h), w - e, y((h + d) / 2))
                Made(listOf(tail.done(shade = -0.15f), Pen().poly(l, y(0f), w - l, y(0f), w - l, y(h - d), l, y(h - d)).done()), if (up) Edges(l, d, w - l, h) else Edges(l, 0f, w - l, h - d)) }
            "wave", "doubleWave" -> { val d = first(0.125f) * h; one(Pen().m(0f, d).c(w / 3, -d * 7 / 3, w * 2 / 3, d * 13 / 3, w, d).l(w, h - d).c(w * 2 / 3, h + d * 7 / 3, w / 3, h - d * 13 / 3, 0f, h - d).z(), Edges(0f, 2 * d, w, h - 2 * d)) }
            else -> flat(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        }
    }

    /** Angles are kept as 60,000ths of a degree; the reader has divided every size by 100,000. */
    private fun deg(kept: Float?, other: Float) = kept?.let { it * 100_000f / 60_000f } ?: other
    private fun turn(d: Float) = (((d % 360) + 360) % 360).let { if (it == 0f) 360f else it }

    // ------------------------------------------------------------------ shapes people drew

    fun drawn(geom: Node, w: Float, h: Float): Made? {
        val at = Values(w * EMU, h * EMU)
        for (list in listOf("avLst", "gdLst")) geom.child(list)?.all("gd")?.forEach { g -> at.learn(g["name"] ?: "", g["fmla"] ?: "") }
        val outs = geom.child("pathLst")?.all("path").orEmpty().map { path ->
            // A path has a size of its own, or uses the shape's.
            val sx = path.num("w")?.takeIf { it > 0 }?.let { w / it } ?: (1 / EMU); val sy = path.num("h")?.takeIf { it > 0 }?.let { h / it } ?: (1 / EMU)
            val pen = Pen()
            fun x(n: Node) = at.of(n["x"]) * sx
            fun y(n: Node) = at.of(n["y"]) * sy
            for (step in path.children) {
                val p = step.all("pt")
                when (step.name) {
                    "moveTo" -> p.firstOrNull()?.let { pen.m(x(it), y(it)) }
                    "lnTo" -> p.firstOrNull()?.let { pen.l(x(it), y(it)) }
                    "cubicBezTo" -> if (p.size >= 3) pen.c(x(p[0]), y(p[0]), x(p[1]), y(p[1]), x(p[2]), y(p[2]))
                    "quadBezTo" -> if (p.size >= 2) pen.q(x(p[0]), y(p[0]), x(p[1]), y(p[1]))
                    "arcTo" -> pen.arc(at.of(step["wR"]) * sx, at.of(step["hR"]) * sy, at.of(step["stAng"]) / 60_000f, at.of(step["swAng"]) / 60_000f)
                    "close" -> pen.z()
                }
            }
            val fill = path["fill"]
            pen.done(filled = fill != "none", stroked = path.on("stroke") != false, shade = when (fill) { "lighten" -> 0.4f; "lightenLess" -> 0.2f; "darken" -> -0.4f; "darkenLess" -> -0.2f; else -> 0f })
        }.filter { it.ops.isNotEmpty() }
        if (outs.isEmpty()) return null
        val r = geom.child("rect")
        val box = if (r == null) Edges(0f, 0f, w, h) else Edges(at.of(r["l"]) / EMU, at.of(r["t"]) / EMU, at.of(r["r"]) / EMU, at.of(r["b"]) / EMU)
        return Made(outs, if (box.r - box.l > 1 && box.b - box.t > 1) box else Edges(0f, 0f, w, h))
    }

    /** The small sums a drawn shape is described with. */
    private class Values(w: Float, h: Float) {
        private val known = HashMap<String, Float>().apply {
            put("w", w); put("h", h); put("l", 0f); put("t", 0f); put("r", w); put("b", h); put("hc", w / 2); put("vc", h / 2); put("ss", min(w, h)); put("ls", max(w, h))
            for (k in listOf(2, 3, 4, 5, 6, 8, 10, 12, 32)) { put("wd$k", w / k); put("hd$k", h / k) }
            for (k in listOf(2, 4, 6, 8, 16, 32)) put("ssd$k", min(w, h) / k)
            put("cd2", 10_800_000f); put("cd4", 5_400_000f); put("cd8", 2_700_000f); put("3cd4", 16_200_000f); put("3cd8", 8_100_000f); put("5cd8", 13_500_000f); put("7cd8", 18_900_000f)
        }

        fun of(s: String?): Float = s?.let { it.toFloatOrNull() ?: known[it] } ?: 0f

        fun learn(name: String, sum: String) {
            val p = sum.trim().split(Regex("\\s+"))
            val a = of(p.getOrNull(1)); val b = of(p.getOrNull(2)); val c = of(p.getOrNull(3))
            fun rad(v: Float) = v / 60_000.0 * PI / 180
            val v = when (p[0]) {
                "val" -> a; "*/" -> if (c == 0f) 0f else (a.toDouble() * b / c).toFloat(); "+-" -> a + b - c; "+/" -> if (c == 0f) 0f else (a + b) / c
                "?:" -> if (a > 0) b else c; "abs" -> abs(a); "max" -> max(a, b); "min" -> min(a, b); "pin" -> if (b < a) a else if (b > c) c else b
                "sqrt" -> sqrt(a.coerceAtLeast(0f)); "mod" -> sqrt(a.toDouble() * a + b.toDouble() * b + c.toDouble() * c).toFloat()
                "sin" -> (a * sin(rad(b))).toFloat(); "cos" -> (a * cos(rad(b))).toFloat(); "tan" -> (a * tan(rad(b))).toFloat()
                "at2" -> (atan2(b, a) * 180 / PI * 60_000).toFloat()
                "cat2" -> (a * cos(atan2(c.toDouble(), b.toDouble()))).toFloat(); "sat2" -> (a * sin(atan2(c.toDouble(), b.toDouble()))).toFloat()
                else -> 0f
            }
            known[name] = v
        }
    }
}

/** PowerPoint counts in these; one point holds 12,700. */
internal const val EMU = 12_700f
