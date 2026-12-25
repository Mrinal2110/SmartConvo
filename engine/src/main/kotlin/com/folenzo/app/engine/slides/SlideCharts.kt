package com.folenzo.app.engine.slides

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Draws the everyday charts (columns, bars, lines, areas, pies, rings and dots) from the numbers PowerPoint keeps with
 * them, as plain shapes and words. A chart in 3-D is drawn flat.
 */
internal class SlideCharts(private val colors: SlideColors, private val font: (String?) -> String, private val look: (Node) -> Pair<Fill?, Line?>) {
    private class Series(val kind: String, val name: String, val labels: List<String>, val xs: List<Float?>, val values: List<Float?>, val pr: Node?, val points: Map<Int, Node>, val marks: Node?, val tone: Int, val at: Int, val dots: Boolean, val format: String)
    private class Words(val size: Float, val color: Int, val bold: Boolean)

    private val out = ArrayList<Shape>()

    fun draw(root: Node, at: Spot): List<Shape> {
        val chart = root.child("chart") ?: return out
        val plot = chart.child("plotArea") ?: return out
        root.child("spPr")?.let { look(it) }?.let { (f, l) -> if (f != null || l != null) box(at.x, at.y, at.w, at.h, f, l) }
        val base = words(root.child("txPr"), Words(10f, colors.named("tx1") ?: DARK, false))
        val plots = plot.children.filter { it.name.endsWith("Chart") }
        val series = plots.flatMap { p ->
            p.all("ser").map { s ->
                val i = s.child("idx")?.get("val")?.toIntOrNull() ?: 0
                val cat = s.child("cat") ?: s.child("xVal"); val values = s.child("val") ?: s.child("yVal")
                Series(p.name, kept(s.child("tx")).firstOrNull() ?: s.at("tx", "v")?.text ?: "Series ${i + 1}", kept(cat).map { it.orEmpty() }, kept(cat).map { it?.toFloatOrNull() }, kept(values).map { it?.toFloatOrNull() },
                    s.child("spPr"), s.all("dPt").mapNotNull { d -> d.child("spPr")?.let { (d.child("idx")?.get("val")?.toIntOrNull() ?: 0) to it } }.toMap(), s.child("dLbls") ?: p.child("dLbls"),
                    accent(i), i, (s.at("marker", "symbol") ?: p.child("marker"))?.get("val") != "none", values?.find("formatCode")?.let { it.text } ?: "")
            }
        }.filter { it.values.isNotEmpty() }
        if (series.isEmpty()) return out

        var l = at.x + 6; var t = at.y + 6; var r = at.x + at.w - 6; var b = at.y + at.h - 6
        val round = plots.any { it.name.startsWith("pie") || it.name.startsWith("doughnut") || it.name.startsWith("ofPie") }
        // ---- the title
        val title = chart.child("title")
        val hidden = chart.child("autoTitleDeleted")?.on("val") == true
        val says = title?.find("rich")?.all("p")?.joinToString("\n") { p -> p.all("r").joinToString("") { it.child("t")?.text.orEmpty() } }?.ifBlank { null } ?: if (title != null || !hidden && series.size == 1) series[0].name.takeIf { series.size == 1 } else null
        if (says != null && (title != null || !hidden)) {
            val w = words(title?.find("rich") ?: title?.child("txPr"), Words(base.size * 1.2f, base.color, true))
            val high = w.size * 1.25f * says.split('\n').sumOf { ceil(wide(it, w.size) / (r - l)).toInt().coerceAtLeast(1) } + 4
            write(says, l, t, r - l, high, w)
            if (title?.child("overlay")?.on("val") != true) t += high + 4
        }
        // ---- the names of the colours
        chart.child("legend")?.let { legend ->
            val w = words(legend.child("txPr"), base)
            val names = if (round) series[0].labels.mapIndexed { i, n -> n to pointFill(series[0], i, true) } else series.map { it.name to seriesFill(it) }.let { all ->
                // Beside a pile of values the names stand in the order of the pile, the top one first.
                if ((legend.child("legendPos")?.get("val") ?: "r") in setOf("r", "l") && plots.any { it.child("grouping")?.get("val") in setOf("stacked", "percentStacked") && it.child("barDir")?.get("val") != "bar" }) all.reversed() else all
            }
            val sq = w.size * 0.6f
            when (val side = legend.child("legendPos")?.get("val") ?: "r") {
                "t", "b" -> {
                    val widths = names.map { sq + 5 + wide(it.first, w.size) + 12 }
                    val rows = ArrayList<MutableList<Int>>(); var used = Float.MAX_VALUE
                    widths.forEachIndexed { i, x -> if (used + x > r - l) { rows += mutableListOf<Int>(); used = 0f }; rows.last() += i; used += x }
                    val high = w.size * 1.4f
                    var y = if (side == "t") t else b - rows.size * high
                    for (row in rows) { var x = (l + r) / 2 - row.sumOf { widths[it].toDouble() }.toFloat() / 2; for (i in row) { box(x, y + (high - sq) / 2, sq, sq, names[i].second, null); write(names[i].first, x + sq + 5, y, widths[i], high, w, Align.START); x += widths[i] }; y += high }
                    if (side == "t") t += rows.size * high + 4 else b -= rows.size * high + 4
                }
                else -> {
                    val across = min(names.maxOf { wide(it.first, w.size) } + sq + 14, (r - l) * 0.4f); val high = w.size * 1.5f
                    val x = if (side == "l") l else r - across; var y = (t + b) / 2 - names.size * high / 2
                    for ((n, f) in names) { box(x, y + (high - sq) / 2, sq, sq, f, null); write(n, x + sq + 5, y, across - sq, high, w, Align.START); y += high }
                    if (side == "l") l += across + 6 else r -= across + 6
                }
            }
        }
        if (r - l < 20 || b - t < 20) return out
        plot.child("spPr")?.let { look(it) }?.first?.takeIf { round.not() }?.let { box(l, t, r - l, b - t, it, null) }
        if (round) pie(plots.first(), series, l, t, r, b, base) else axes(plot, plots, series, l, t, r, b, base)
        return out
    }

    private fun accent(i: Int): Int = colors.named("accent${i % 6 + 1}") ?: DARK

    private fun seriesFill(s: Series): Fill {
        val (f, l) = s.pr?.let { look(it) } ?: (null to null)
        return (if (s.kind.startsWith("line") || s.kind.startsWith("scatter")) l?.fill ?: f else f ?: l?.fill) ?: Fill.Solid(s.tone)
    }
    private fun pointFill(s: Series, i: Int, varied: Boolean): Fill = s.points[i]?.let { look(it).first } ?: if (varied && s.pr?.children?.any { it.name.endsWith("Fill") } != true) Fill.Solid(accent(i)) else seriesFill(s)

    /** The numbers or words of a series, each at its own place; a missing one is null. */
    private fun kept(n: Node?): List<String?> {
        val c = n?.children?.firstNotNullOfOrNull { x -> if (x.name.endsWith("Lit")) x else x.child("strCache") ?: x.child("numCache") ?: x.child("multiLvlStrCache")?.child("lvl") } ?: return emptyList()
        val pts = c.all("pt").associate { (it["idx"]?.toIntOrNull() ?: 0) to it.child("v")?.text }
        val size = max(c.child("ptCount")?.get("val")?.toIntOrNull() ?: 0, (pts.keys.maxOrNull() ?: -1) + 1).coerceAtMost(2_000)
        return List(size) { pts[it] }
    }

    private fun words(n: Node?, other: Words): Words {
        val d = n?.all("p")?.firstNotNullOfOrNull { p -> p.at("pPr", "defRPr") ?: p.at("r", "rPr") } ?: return other
        return Words(d.num("sz")?.div(100) ?: other.size, colors.of(d.child("solidFill")) ?: other.color, d.on("b") ?: other.bold)
    }

    private fun wide(s: String, size: Float) = s.length * size * 0.52f

    private fun box(x: Float, y: Float, w: Float, h: Float, f: Fill?, l: Line?) { out += Shape(x, y, w, h, outlines = SlideOutlines.ready("rect", w, h, emptyMap()).outlines, fill = f, line = l) }
    private fun path(p: Pen, f: Fill?, l: Line?, x: Float = 0f, y: Float = 0f, w: Float = 1f, h: Float = 1f) { out += Shape(x, y, w, h, outlines = listOf(p.done(filled = f != null)), fill = f, line = l) }
    private fun stroke(f: Fill, w: Float) = Line(w, f, emptyList(), true, null, null)

    private fun write(s: String, x: Float, y: Float, w: Float, h: Float, look: Words, align: Align = Align.CENTER, turn: Float = 0f) {
        val none = Space(0f, null)
        val paras = s.split('\n').map { Para(listOf(Run(it, look.size, look.color, font(null), look.bold)), align, 0f, 0f, none, none, Space(null, 1f), null, look.size, false) }
        out += Shape(x, y, w, h, turn, text = TextBox(paras, Edges(0f, 0f, 0f, 0f), Anchor.MIDDLE, align == Align.CENTER, false, 0))
    }

    /** A number the way the chart's format shows it, in short. */
    private fun shown(v: Float, format: String): String {
        val part = '%' in format
        val x = if (part) v * 100.0 else v.toDouble()
        val places = Regex("0\\.(0+)").find(format)?.groupValues?.get(1)?.length ?: if (format.isEmpty() || format == "General") (if (abs(x - x.roundToLong()) < 1e-4) 0 else if (abs(x) < 1) 2 else 1) else 0
        val s = String.format(java.util.Locale.ENGLISH, if (',' in format) "%,.${places}f" else "%.${places}f", x)
        val sign = Regex("[$€£₹¥]").find(format)?.value.orEmpty()
        return (if (s.startsWith("-")) "-$sign${s.drop(1)}" else sign + s) + if (part) "%" else ""
    }

    private fun pie(plot: Node, series: List<Series>, l: Float, t: Float, r: Float, b: Float, base: Words) {
        val d = min(r - l, b - t) * 0.94f; val x = (l + r) / 2 - d / 2; val y = (t + b) / 2 - d / 2
        val ring = plot.name.startsWith("doughnut")
        val hole = if (ring) (plot.child("holeSize")?.num("val") ?: 50f) / 100 else 0f
        val rings = if (ring) series else series.take(1)
        val varied = plot.child("varyColors")?.on("val") != false
        rings.forEachIndexed { n, s ->
            val all = s.values.sumOf { abs(it ?: 0f).toDouble() }.toFloat()
            if (all <= 0) return@forEachIndexed
            val outer = 1f - (1f - hole) * (rings.size - 1 - n) / rings.size; val inner = if (ring) outer - (1f - hole) / rings.size else 0f
            var from = -90f + (plot.child("firstSliceAng")?.num("val") ?: 0f)
            s.values.forEachIndexed { i, v ->
                val sweep = abs(v ?: 0f) / all * 360f
                if (sweep > 0f) {
                    val ro = d / 2 * outer; val ri = d / 2 * inner; val a = from * PI / 180; val e = (from + sweep) * PI / 180
                    val p = Pen().m(d / 2 + ro * cos(a).toFloat(), d / 2 + ro * sin(a).toFloat()).arc(ro, ro, from, sweep)
                    if (ri > 0) p.l(d / 2 + ri * cos(e).toFloat(), d / 2 + ri * sin(e).toFloat()).arc(ri, ri, from + sweep, -sweep) else if (sweep < 359.9f) p.l(d / 2, d / 2)
                    path(p.z(), pointFill(s, i, varied), (s.points[i] ?: s.pr)?.let { look(it).second }, x, y, d, d)
                    label(s, i, v!!, sweep / 360)?.let { says ->
                        val w = words(s.marks?.child("txPr"), base); val m = (from + sweep / 2) * PI / 180; val far = if (ring) (ro + ri) / 2 else if (s.marks?.child("dLblPos")?.get("val") == "outEnd") ro + w.size else ro * 0.65f
                        write(says, x + d / 2 + far * cos(m).toFloat() - 50, y + d / 2 + far * sin(m).toFloat() - w.size, 100f, w.size * 2, w)
                    }
                }
                from += sweep
            }
        }
    }

    private fun label(s: Series, i: Int, v: Float, part: Float?): String? {
        val m = s.marks ?: return null
        fun on(n: String) = m.child(n)?.on("val") == true
        return listOfNotNull(s.name.takeIf { on("showSerName") }, s.labels.getOrNull(i).takeIf { on("showCatName") }, shown(v, m.child("numFmt")?.get("formatCode") ?: s.format).takeIf { on("showVal") }, part?.let { shown(it, "0%") }.takeIf { on("showPercent") }).joinToString(" ").ifBlank { null }
    }

    private fun axes(plot: Node, plots: List<Node>, series: List<Series>, l0: Float, t0: Float, r0: Float, b0: Float, base: Words) {
        val bars = plots.firstOrNull { it.name.startsWith("bar") }
        val lying = bars?.child("barDir")?.get("val") == "bar"
        val dotted = plots.all { it.name.startsWith("scatter") || it.name.startsWith("bubble") }
        val valAxes = plot.all("valAx")
        val valAx = if (dotted) valAxes.lastOrNull() else valAxes.firstOrNull()
        val catAx = if (dotted) valAxes.firstOrNull() else plot.child("catAx") ?: plot.child("dateAx")
        fun grouping(p: String) = plots.firstOrNull { it.name == p }?.child("grouping")?.get("val")
        fun stacked(p: String) = grouping(p) == "stacked" || grouping(p) == "percentStacked"
        val whole = plots.any { grouping(it.name) == "percentStacked" }
        val n = series.maxOf { it.values.size }
        val sums = plots.associate { p -> p.name to List(n) { i -> series.filter { it.kind == p.name }.sumOf { abs(it.values.getOrNull(i) ?: 0f).toDouble() }.toFloat() } }
        fun value(s: Series, i: Int): Float? = s.values.getOrNull(i)?.let { v -> if (grouping(s.kind) == "percentStacked") sums.getValue(s.kind)[i].let { if (it == 0f) 0f else v / it } else v }

        // ---- how far the numbers run
        val ends = ArrayList<Float>().apply { add(0f) }
        for (p in plots) { val of = series.filter { it.kind == p.name }
            for (i in 0 until n) if (stacked(p.name)) { ends += of.sumOf { max(value(it, i) ?: 0f, 0f).toDouble() }.toFloat(); ends += of.sumOf { min(value(it, i) ?: 0f, 0f).toDouble() }.toFloat() } else of.forEach { s -> value(s, i)?.let { ends += it } } }
        val scale = scale(ends, valAx, if (whole) 1f else null)
        val xs = if (dotted) scale(series.flatMap { it.xs.filterNotNull() } + 0f, catAx, null) else null
        val format = if (whole) "0%" else valAx?.child("numFmt")?.get("formatCode")?.takeIf { it != "General" } ?: series[0].format.takeIf { '%' in it } ?: ""
        val vw = words(valAx?.child("txPr"), base); val cw = words(catAx?.child("txPr"), base)
        fun seen(a: Node?) = a != null && a.child("delete")?.on("val") != true && a.child("tickLblPos")?.get("val") != "none"
        val labels = series.maxByOrNull { it.labels.size }!!.labels.let { x -> List(n) { x.getOrNull(it)?.ifBlank { null } ?: if (x.isEmpty()) "${it + 1}" else "" } }
        val numbers = scale.ticks.map { shown(it, format) }

        // ---- room for the words around it
        var l = l0; val t = t0 + vw.size * 0.6f; var r = r0 - 4; var b = b0
        val sideWords = if (lying) labels.maxOf { wide(it, cw.size) }.coerceAtMost((r - l) * 0.35f) else numbers.maxOf { wide(it, vw.size) }
        fun named(a: Node?) = a?.child("title")?.find("rich")?.all("p")?.joinToString(" ") { p -> p.all("r").joinToString("") { it.child("t")?.text.orEmpty() } }?.ifBlank { null }
        val under = if (lying) valAx else catAx; val beside = if (lying) catAx else valAx
        named(beside)?.let { s -> val w = words(beside?.child("title")?.find("rich"), base); val h = b - t; write(s, l + w.size * 0.7f - h / 2, (t + b) / 2 - w.size, h, w.size * 2, w, turn = -90f); l += w.size * 1.8f }
        named(under)?.let { s -> val w = words(under?.child("title")?.find("rich"), base); write(s, l, b - w.size * 1.5f, r - l, w.size * 1.5f, w); b -= w.size * 1.8f }
        if (seen(beside)) l += sideWords + 6
        val slot = (r - l) / max(n, 1)
        val leaning = !lying && !dotted && labels.any { x -> x.split(' ').any { wide(it, cw.size) > slot } } && n > 1
        val lines = if (lying || dotted || leaning) 1 else labels.maxOf { ceil(wide(it, cw.size) / slot).toInt().coerceIn(1, 3) }
        val underHigh = if (leaning) min(labels.maxOf { wide(it, cw.size) } * 0.71f + cw.size, (b - t) * 0.35f) else (if (lying) vw.size else cw.size) * 1.25f * lines + 4
        if (seen(under)) b -= underHigh
        if (lying && seen(valAx)) r -= wide(numbers.last(), vw.size) / 2
        val w = r - l; val h = b - t
        fun along(v: Float) = (v - scale.low) / (scale.high - scale.low)
        fun vy(v: Float) = b - along(v) * h
        fun vx(v: Float) = l + along(v) * w
        val edges = !lying && n > 1 && valAx?.child("crossBetween")?.get("val") == "midCat" // the first and last value stand at the sides
        fun mid(i: Int) = if (edges) l + i * w / (n - 1) else l + (i + 0.5f) * w / n
        val faint = stroke(Fill.Solid(0xFF868686.toInt()), 0.75f)
        fun lineOf(a: Node?, part: String?) = (if (part == null) a else a?.child(part))?.child("spPr")?.let { p -> if (p.child("ln")?.child("noFill") != null) null else look(p).second ?: faint } ?: if (part == null && a?.at("spPr", "ln", "noFill") != null) null else faint

        // ---- the lines across, and what they stand for
        if (valAx?.child("majorGridlines") != null) lineOf(valAx, "majorGridlines")?.let { g -> for (v in scale.ticks) path(if (lying) Pen().m(vx(v), t).l(vx(v), b) else Pen().m(l, vy(v)).l(r, vy(v)), null, g) }
        if (seen(valAx)) scale.ticks.forEachIndexed { i, v -> if (lying) write(numbers[i], vx(v) - 40, b + 2, 80f, vw.size * 1.3f, vw) else write(numbers[i], l - sideWords - 6, vy(v) - vw.size, sideWords, vw.size * 2, vw, Align.END) }
        val back = catAx?.at("scaling", "orientation")?.get("val") == "maxMin"
        if (seen(catAx)) {
            if (xs != null) xs.ticks.forEach { v -> write(shown(v, ""), l + (v - xs.low) / (xs.high - xs.low) * w - 40, b + 2, 80f, cw.size * 1.3f, cw) }
            else { val every = if (leaning) ceil(cw.size * 1.2f / slot).toInt().coerceAtLeast(1) else 1
                labels.forEachIndexed { i, s -> if (i % every == 0) when {
                    lying -> { val y = if (back) t + (i + 0.5f) * h / n else b - (i + 0.5f) * h / n; write(s, l - sideWords - 6, y - cw.size, sideWords, cw.size * 2, cw, Align.END) }
                    leaning -> { val long = wide(s, cw.size) + 4; val m = mid(i); write(s, m - long / 2 - long * 0.354f, b + 4 + long * 0.354f, long, cw.size * 1.3f, cw, Align.END, turn = -45f) }
                    else -> write(s, mid(i) - slot / 2, b + 3, slot, cw.size * 1.25f * lines, cw)
                } } }
        }

        // ---- the values
        fun mark(s: Series, i: Int, v: Float, x: Float, y: Float) { label(s, i, v, null)?.let { says -> val k = words(s.marks?.child("txPr"), base); write(says, x - 50, y - k.size, 100f, k.size * 2, k) } }
        val zero = 0f.coerceIn(scale.low, scale.high)
        for (p in plots.sortedBy { if (it.name.startsWith("area")) 0 else if (it.name.startsWith("bar")) 1 else 2 }) {
            val of = series.filter { it.kind == p.name }
            val up = FloatArray(n); val down = FloatArray(n)
            val varied = p.child("varyColors")?.on("val") == true && of.size == 1
            when {
                p.name.startsWith("bar") -> {
                    val piled = stacked(p.name)
                    val gap = (p.child("gapWidth")?.num("val") ?: 150f) / 100; val over = if (piled) 1f else (p.child("overlap")?.num("val") ?: 0f) / 100
                    val room = (if (lying) h else w) / n; val k = if (piled) 1 else of.size
                    val thick = room / (k - (k - 1) * over + gap); val used = thick * (k - (k - 1) * over)
                    of.forEachIndexed { j, s -> for (i in 0 until n) {
                        val v = value(s, i) ?: continue
                        val from = if (!piled) zero else if (v >= 0) up[i] else down[i]; val to = if (piled) from + v else v
                        if (piled) if (v >= 0) up[i] = to else down[i] = to
                        val a = from.coerceIn(scale.low, scale.high); val z = to.coerceIn(scale.low, scale.high)
                        val side = (room - used) / 2 + (if (piled) 0f else j * thick * (1 - over))
                        val f = pointFill(s, i, varied); val edge = (s.points[i] ?: s.pr)?.let { look(it).second }
                        if (lying) { val y = if (back) t + i * room + side else b - (i + 1) * room + (if (piled) side else room - side - thick); box(min(vx(a), vx(z)), y, abs(vx(z) - vx(a)), thick, f, edge)
                            val says = s.values[i]!!; val tw = words(s.marks?.child("txPr"), base).size; mark(s, i, says, if (piled) (vx(a) + vx(z)) / 2 else vx(z) + tw * 1.6f, y + thick / 2)
                        } else { val x = l + i * room + side; box(x, min(vy(a), vy(z)), thick, abs(vy(z) - vy(a)), f, edge)
                            val tw = words(s.marks?.child("txPr"), base).size; mark(s, i, s.values[i]!!, x + thick / 2, if (piled || s.marks?.child("dLblPos")?.get("val") in setOf("ctr", "inEnd", "inBase")) (vy(a) + vy(z)) / 2 else vy(z) + if (v < 0) tw * 0.8f else -tw * 0.8f) }
                    } }
                }
                p.name.startsWith("area") -> of.forEach { s ->
                    val pen = Pen(); val low = up.copyOf()
                    fun x(i: Int) = if (valAx?.child("crossBetween")?.get("val") == "between") mid(i) else if (n > 1) l + i * w / (n - 1) else l
                    for (i in 0 until n) { val v = (value(s, i) ?: 0f) + if (stacked(p.name)) low[i] else 0f; pen.l(x(i), vy(v)); if (stacked(p.name)) up[i] = v }
                    for (i in n - 1 downTo 0) pen.l(x(i), vy(if (stacked(p.name)) low[i] else zero))
                    path(pen.z(), seriesFill(s), null)
                }
                else -> of.forEach { s ->
                    val line = s.pr?.let { look(it).second }
                    val none = s.pr?.at("ln", "noFill") != null || p.name.startsWith("bubble") || p.child("scatterStyle")?.get("val") == "lineMarker" && s.pr?.child("ln") == null
                    val pts = (0 until n).mapNotNull { i -> val v = value(s, i) ?: return@mapNotNull null
                        val y = if (stacked(p.name)) { up[i] += v; up[i] } else v
                        val x = if (xs != null) l + ((s.xs.getOrNull(i) ?: (i + 1f)) - xs.low) / (xs.high - xs.low) * w else mid(i)
                        Triple(i, x, vy(y.coerceIn(scale.low, scale.high))) }
                    if (!none && pts.size > 1) { val pen = Pen(); pts.forEach { pen.l(it.second, it.third) }; path(pen, null, line ?: stroke(Fill.Solid(s.tone), 2.25f)) }
                    if (s.dots && (none || pts.size < 40)) { val d = 5f; pts.forEach { (i, x, y) -> path(Pen().oval(x - d / 2, y - d / 2, x + d / 2, y + d / 2), pointFill(s, i, false), null) } }
                    pts.forEach { (i, x, y) -> mark(s, i, s.values[i]!!, x, y - base.size) }
                }
            }
        }
        if (catAx?.child("delete")?.on("val") != true) lineOf(catAx, null)?.let { path(if (lying) Pen().m(vx(zero), t).l(vx(zero), b) else Pen().m(l, vy(zero)).l(r, vy(zero)), null, it) }
    }

    private class Scale(val low: Float, val high: Float, val ticks: List<Float>)

    /** Round numbers from the lowest to the highest value, or the ends somebody chose. */
    private fun scale(values: List<Float>, axis: Node?, top: Float?): Scale {
        val own = axis?.child("scaling")
        val setLow = own?.child("min")?.num("val"); val setHigh = own?.child("max")?.num("val") ?: top
        val lo = setLow ?: values.minOrNull() ?: 0f; val hi = max(setHigh ?: values.maxOrNull() ?: 1f, lo + 1e-6f)
        val raw = (hi - lo) / 5.0; val ten = 10.0.pow(floor(log10(raw)))
        val step = axis?.child("majorUnit")?.num("val")?.toDouble()?.takeIf { it > 0 && (hi - lo) / it < 60 } ?: (listOf(1.0, 2.0, 5.0, 10.0).first { it * ten >= raw * 0.999 } * ten)
        val low = setLow?.toDouble() ?: (floor(lo / step + 1e-6) * step); var high = setHigh?.toDouble() ?: (ceil(hi / step - 1e-6) * step)
        if (setHigh == null && high - hi < step * 0.05) high += step
        val count = floor((high - low) / step + 1e-6).toInt().coerceIn(1, 60)
        return Scale(low.toFloat(), high.toFloat(), List(count + 1) { (low + it * step).toFloat() })
    }

    private companion object { const val DARK = 0xFF404040.toInt() }
}
