package com.folenzo.app.engine.slides

import com.folenzo.app.engine.extract.ImportException
import com.folenzo.app.engine.extract.OfficeReaders
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reads a PowerPoint file (.pptx, .ppsx) as slides with their design, written for this app (no office library).
 * A slide says little itself: most of its look comes from its layout, the layout's master and the theme, so each thing is
 * looked up in that order. Hidden slides and speaker notes are left out.
 */
class SlideDeck private constructor(private val bytes: ByteArray, private val parts: Map<String, ByteArray>, val width: Float, val height: Float, private val order: List<String>, private val plainText: Node?) {
    val count get() = order.size
    private val trees = HashMap<String, Node?>()
    private val links = HashMap<String, Map<String, Link>>()

    internal class Link(val part: String, val kind: String)

    /** Slide [index], or one with nothing on it when it is damaged. */
    @Synchronized fun slide(index: Int): Slide = try {
        SlideMaker(this, order[index], index + 1, plainText).make()
    } finally { trees.keys.removeAll { it.startsWith("ppt/slides/") || it.startsWith("ppt/charts/") || it.startsWith("ppt/diagrams/") } }

    /** The picture files named in [names], in one pass over the file. */
    fun pictures(names: Set<String>): Map<String, ByteArray> {
        if (names.isEmpty()) return emptyMap()
        val out = HashMap<String, ByteArray>()
        var room = MOST_PICTURES
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                while (out.size < names.size) {
                    val e = z.nextEntry ?: break
                    if (e.name !in names) continue
                    val buf = ByteArrayOutputStream(); val chunk = ByteArray(16 * 1024)
                    while (true) { val n = z.read(chunk); if (n < 0) break; room -= n; if (room < 0) return out; buf.write(chunk, 0, n) }
                    out[e.name] = buf.toByteArray()
                }
            }
        } catch (_: java.io.IOException) { } // the pictures before the damage are still shown
        return out
    }

    internal fun tree(part: String?): Node? = part?.let { p -> trees.getOrPut(p) { parts[p]?.toString(Charsets.UTF_8)?.let(SlideXml::read) } }

    /** What the ids in [part] stand for. */
    internal fun links(part: String): Map<String, Link> = links.getOrPut(part) {
        val folder = part.substringBeforeLast('/', "")
        parts["$folder/_rels/${part.substringAfterLast('/')}.rels"]?.toString(Charsets.UTF_8)?.let(SlideXml::read)?.all("Relationship").orEmpty()
            .filter { it["TargetMode"] != "External" }
            .mapNotNull { r -> val id = r["Id"]; val to = r["Target"]; if (id == null || to == null) null else id to Link(path(folder, to), r["Type"].orEmpty().substringAfterLast('/')) }.toMap()
    }
    internal fun linked(part: String, kind: String) = links(part).values.firstOrNull { it.kind == kind }?.part

    companion object {
        private const val MOST_PICTURES = 64L * 1024 * 1024
        private const val MOST_SLIDES = 500

        /** For a file whose name and type say nothing. */
        fun looksLike(bytes: ByteArray): Boolean = try { OfficeReaders.kindOf(bytes, "") == com.folenzo.app.engine.DocFormat.PPTX } catch (_: Exception) { false }

        fun open(bytes: ByteArray): SlideDeck {
            val parts = OfficeReaders.unzip(bytes)
            fun tree(name: String) = parts[name]?.toString(Charsets.UTF_8)?.let(SlideXml::read)
            val main = tree("ppt/presentation.xml") ?: throw ImportException("This file is damaged and cannot be opened.")
            val rels = tree("ppt/_rels/presentation.xml.rels")?.all("Relationship").orEmpty().associate { it["Id"] to path("ppt", it["Target"].orEmpty()) }
            val all = main.child("sldIdLst")?.all("sldId").orEmpty().mapNotNull { rels[it["r:id"]] }.filter { it in parts }
            // Only the first tag of a slide says whether it is hidden.
            val seen = all.filterNot { p -> parts.getValue(p).let { String(it, 0, minOf(it.size, 4096), Charsets.UTF_8) }.let { Regex("<\\w+:sld\\b[^>]*\\bshow=\"(0|false)\"").containsMatchIn(it) } }
            val order = seen.ifEmpty { all }.take(MOST_SLIDES)
            if (order.isEmpty()) throw ImportException("This presentation has no slides.")
            val size = main.child("sldSz")
            val w = (size?.num("cx") ?: 9_144_000f) / EMU; val h = (size?.num("cy") ?: 6_858_000f) / EMU
            return SlideDeck(bytes, parts, w.coerceIn(36f, 5000f), h.coerceIn(36f, 5000f), order, main.child("defaultTextStyle"))
        }

        private fun path(folder: String, target: String): String {
            if (target.startsWith("/")) return target.drop(1)
            val out = ArrayList<String>()
            for (s in "$folder/$target".split('/')) when (s) { "", "." -> Unit; ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1); else -> out += s }
            return out.joinToString("/").replace("%20", " ")
        }
    }
}

/** Where something stands, before the groups around it have moved it. */
internal class Spot(val x: Float, val y: Float, val w: Float, val h: Float, val turn: Float = 0f, val flipH: Boolean = false, val flipV: Boolean = false)

/** A group moves, stretches, turns and flips what is in it. */
internal class Move(private val out: Spot, private val cx: Float, private val cy: Float, private val cw: Float, private val ch: Float) {
    fun of(s: Spot): Spot {
        val sx = if (cw > 0) out.w / cw else 1f; val sy = if (ch > 0) out.h / ch else 1f
        val side = (((s.turn % 180) + 180) % 180).let { it in 45f..135f } // lying on its side, its width runs downwards
        val w = s.w * if (side) sy else sx; val h = s.h * if (side) sx else sy
        val mx = out.x + out.w / 2; val my = out.y + out.h / 2
        var x = out.x + (s.x + s.w / 2 - cx) * sx - mx; var y = out.y + (s.y + s.h / 2 - cy) * sy - my
        if (out.flipH) x = -x
        if (out.flipV) y = -y
        val a = out.turn * PI / 180
        val nx = (x * cos(a) - y * sin(a)).toFloat(); val ny = (x * sin(a) + y * cos(a)).toFloat()
        val one = out.flipH != out.flipV
        return Spot(mx + nx - w / 2, my + ny - h / 2, w, h, out.turn + if (one) -s.turn else s.turn, s.flipH != out.flipH, s.flipV != out.flipV)
    }
}

/** Theme, colours and picture links of the part being read: the slide, its layout or its master. */
internal class Setting(val part: String, val colors: SlideColors, val theme: Node?)

internal class SlideMaker(private val deck: SlideDeck, private val part: String, private val number: Int, private val plainText: Node?) {
    private val slide = deck.tree(part)
    private val layoutPart = deck.linked(part, "slideLayout")
    private val layout = deck.tree(layoutPart)
    private val masterPart = layoutPart?.let { deck.linked(it, "slideMaster") }
    private val master = deck.tree(masterPart)
    private val theme = masterPart?.let { deck.tree(deck.linked(it, "theme")) }
    private val styles = master?.child("txStyles")
    private val plainColors = SlideColors(SlideColors.scheme(theme), mapOf(master?.child("clrMap")))
    private val shapes = ArrayList<Shape>()

    private fun mapped(n: Node?): SlideColors = n?.at("clrMapOvr", "overrideClrMapping")?.let { plainColors.mapped(mapOf(it)) } ?: plainColors
    private fun mapOf(n: Node?): Map<String, String> = COLOR_NAMES.mapNotNull { k -> n?.get(k)?.let { k to it } }.toMap()

    fun make(): Slide {
        val own = Setting(part, if (slide?.at("clrMapOvr", "overrideClrMapping") != null) mapped(slide) else mapped(layout), theme)
        val onLayout = Setting(layoutPart ?: part, own.colors, theme); val onMaster = Setting(masterPart ?: part, own.colors, theme)
        val back = listOf(slide to own, layout to onLayout, master to onMaster).firstNotNullOfOrNull { (n, s) -> n?.at("cSld", "bg")?.let { background(it, s) } }
        if (slide?.on("showMasterSp") != false) {
            if (layout?.on("showMasterSp") != false) tree(master?.at("cSld", "spTree"), onMaster, emptyList(), 0)
            tree(layout?.at("cSld", "spTree"), onLayout, emptyList(), 0)
        }
        tree(slide?.at("cSld", "spTree"), own, emptyList(), 0)
        return Slide(back, shapes)
    }

    private fun background(bg: Node, s: Setting): Fill? {
        bg.child("bgPr")?.let { return fill(it, s, null) }
        val ref = bg.child("bgRef") ?: return null
        val i = ref["idx"]?.toIntOrNull() ?: 0
        val color = s.colors.of(ref)
        return if (i >= 1001) themed("bgFillStyleLst", i - 1001, s, color) else themed("fillStyleLst", i - 1, s, color)
    }

    private fun themed(list: String, i: Int, s: Setting, color: Int?): Fill? {
        val n = theme?.find(list)?.children?.getOrNull(i) ?: return null
        val at = masterPart?.let { deck.linked(it, "theme") } ?: s.part
        return fillOf(n, Setting(at, s.colors, theme), color)
    }

    // ------------------------------------------------------------------ the things on a slide

    private fun tree(n: Node?, s: Setting, moves: List<Move>, deep: Int) {
        if (n == null || deep > 30) return
        for (c in n.children) if (shapes.size < MOST) runCatching { one(c, s, moves, deep) }
    }

    private fun one(c: Node, s: Setting, moves: List<Move>, deep: Int) {
        if (c.children.firstOrNull { it.name.startsWith("nv") }?.child("cNvPr")?.on("hidden") == true) return
        when (c.name) {
            "sp", "cxnSp" -> shape(c, s, moves)
            "pic" -> picture(c, s, moves)
            "grpSp" -> {
                val f = c.at("grpSpPr", "xfrm")
                val at = spot(f)
                val off = f?.child("chOff"); val ext = f?.child("chExt")
                val move = if (at == null) null else Move(at, (off?.num("x") ?: 0f) / EMU, (off?.num("y") ?: 0f) / EMU, (ext?.num("cx") ?: 0f) / EMU, (ext?.num("cy") ?: 0f) / EMU)
                tree(c, s, listOfNotNull(move) + moves, deep + 1)
            }
            "graphicFrame" -> frame(c, s, moves, deep)
            // The newest kinds of things come with an older copy that everybody can draw.
            "AlternateContent" -> {
                val before = shapes.size
                c.child("Fallback")?.let { tree(it, s, moves, deep + 1) }
                if (shapes.size == before) c.child("Choice")?.let { tree(it, s, moves, deep + 1) }
            }
        }
    }

    private fun spot(f: Node?): Spot? {
        val off = f?.child("off") ?: return null; val ext = f.child("ext") ?: return null
        return Spot((off.num("x") ?: 0f) / EMU, (off.num("y") ?: 0f) / EMU, (ext.num("cx") ?: 0f) / EMU, (ext.num("cy") ?: 0f) / EMU, (f.num("rot") ?: 0f) / 60_000f, f.on("flipH") == true, f.on("flipV") == true)
    }

    private fun placeholder(c: Node): Node? = c.children.firstOrNull { it.name.startsWith("nv") }?.at("nvPr", "ph")

    /** The same place on the layout and the master: what a title or a text box on a slide takes its look from. */
    private fun above(ph: Node?, s: Setting): List<Node> {
        if (ph == null || s.part != part) return emptyList()
        val kind = ph["type"] ?: "body"; val idx = ph["idx"]
        fun all(n: Node?) = n?.at("cSld", "spTree")?.children.orEmpty().filter { placeholder(it) != null }
        val onLayout = all(layout).let { l ->
            (if (idx != null) l.firstOrNull { placeholder(it)!!["idx"] == idx } else null) ?: l.firstOrNull { plain(placeholder(it)!!["type"]) == plain(kind) && (idx == null || kind != "body") }
        }
        val k = plain(onLayout?.let { placeholder(it)!!["type"] } ?: kind)
        val onMaster = all(master).firstOrNull { plain(placeholder(it)!!["type"]) == k }
        return listOfNotNull(onLayout, onMaster)
    }

    private fun plain(kind: String?) = when (kind) { "ctrTitle", "title" -> "title"; "dt", "ftr", "sldNum" -> kind; else -> "body" }

    private fun shape(c: Node, s: Setting, moves: List<Move>) {
        val ph = placeholder(c)
        if (ph != null && s.part != part) return // a layout's own placeholders only say where things go
        val above = above(ph, s)
        val pr = c.child("spPr")
        val props = listOfNotNull(pr) + above.mapNotNull { it.child("spPr") }
        val at = moves.fold(props.firstNotNullOfOrNull { spot(it.child("xfrm")) } ?: return) { a, m -> m.of(a) }
        val own = props.firstOrNull { it.child("custGeom") != null || it.child("prstGeom") != null }
        val kind = own?.child("prstGeom")?.get("prst") ?: if (c.name == "cxnSp") "line" else "rect"
        val made = own?.child("custGeom")?.let { SlideOutlines.drawn(it, at.w, at.h) } ?: SlideOutlines.ready(kind, at.w, at.h, sizes(own?.child("prstGeom")))
        val style = c.child("style")
        // The shape's own look comes first, then its style, then that of its place on the layout.
        fun styled(ref: String) = style?.child(ref)?.takeIf { (it["idx"]?.toIntOrNull() ?: 0) > 0 }
        val filled = listOfNotNull(pr).firstOrNull { p -> p.children.any { it.name in FILLS } }
        val fill = if (SlideOutlines.isLine(kind)) null else if (filled != null) fill(filled, s, null) else styled("fillRef").let { r ->
            if (r != null) themed("fillStyleLst", r["idx"]!!.toInt() - 1, s, s.colors.of(r)) else props.firstOrNull { p -> p.children.any { it.name in FILLS } }?.let { fill(it, s, null) }
        }
        val edge = styled("lnRef")
        val line = line((if (edge != null) listOfNotNull(pr) else props).mapNotNull { it.child("ln") }, edge, s)
        val body = c.child("txBody")
        val text = body?.let { text(it, s, ph, above, style, c) }
        // The words of a diagram have a place of their own.
        val words = spot(c.child("txXfrm"))?.takeIf { text != null }
        val shadow = shadow(props.firstNotNullOfOrNull { it.child("effectLst") } ?: style?.child("effectRef")?.let { r -> theme?.find("effectStyleLst")?.children?.getOrNull((r["idx"]?.toIntOrNull() ?: 0) - 1)?.child("effectLst") }, s)
        val seen = fill != null || line != null
        if (!seen && text == null) return
        shapes += Shape(at.x, at.y, at.w, at.h, at.turn, at.flipH, at.flipV, if (seen) made.outlines else emptyList(), fill, line, shadow.takeIf { seen }, if (words == null) text else null, made.text)
        if (words != null) moves.fold(words) { a, m -> m.of(a) }.let { shapes += Shape(it.x, it.y, it.w, it.h, it.turn, text = text) }
    }

    private fun sizes(geom: Node?): Map<String, Float> = geom?.child("avLst")?.all("gd").orEmpty().mapNotNull { g -> g["fmla"]?.removePrefix("val ")?.trim()?.toFloatOrNull()?.let { (g["name"] ?: "") to it / 100_000f } }.toMap()

    private fun picture(c: Node, s: Setting, moves: List<Move>) {
        val ph = placeholder(c)
        val props = listOfNotNull(c.child("spPr")) + above(ph, s).mapNotNull { it.child("spPr") }
        val at = moves.fold(props.firstNotNullOfOrNull { spot(it.child("xfrm")) } ?: return) { a, m -> m.of(a) }
        val pr = props.first()
        val made = pr.child("custGeom")?.let { SlideOutlines.drawn(it, at.w, at.h) } ?: pr.child("prstGeom").let { SlideOutlines.ready(it?.get("prst") ?: "rect", at.w, at.h, sizes(it)) }
        val line = line(listOfNotNull(pr.child("ln")), c.at("style", "lnRef"), s)
        // Behind a picture with see-through parts stands the shape's own colour.
        if (pr.children.any { it.name in FILLS && it.name != "noFill" }) shapes += Shape(at.x, at.y, at.w, at.h, at.turn, at.flipH, at.flipV, made.outlines, fill(pr, s, null))
        val image = c.child("blipFill")?.let { pictureFill(it, s) }
        if (image != null || line != null) shapes += Shape(at.x, at.y, at.w, at.h, at.turn, at.flipH, at.flipV, made.outlines, image, line, shadow(pr.child("effectLst"), s))
    }

    private fun frame(c: Node, s: Setting, moves: List<Move>, deep: Int) {
        val at = moves.fold(spot(c.child("xfrm")) ?: above(placeholder(c), s).firstNotNullOfOrNull { spot(it.at("spPr", "xfrm")) } ?: return) { a, m -> m.of(a) }
        val data = c.at("graphic", "graphicData") ?: return
        data.child("tbl")?.let { shapes += Shape(at.x, at.y, at.w, at.h, table = table(it, s)); return }
        data.child("chart")?.get("r:id")?.let { id ->
            val chart = deck.links(s.part)[id]?.part ?: return
            // A chart copied from another file can bring its own colours.
            val colors = deck.tree(deck.linked(chart, "themeOverride"))?.let { SlideColors.scheme(it) }?.takeIf { it.isNotEmpty() }?.let { s.colors.with(it) } ?: s.colors
            val own = Setting(chart, colors, theme)
            shapes += SlideCharts(colors, ::font) { n -> fill(n, own, null) to line(listOfNotNull(n.child("ln")), null, own) }.draw(deck.tree(chart) ?: return, at)
            return
        }
        data.child("relIds")?.get("r:dm")?.let { id -> // SmartArt: PowerPoint keeps a finished drawing beside it
            val links = deck.links(s.part)
            val drawing = deck.tree(links[id]?.part)?.find("dataModelExt")?.get("relId")?.let { links[it]?.part } ?: links.values.singleOrNull { it.kind == "diagramDrawing" }?.part
            if (drawing == null) { plainDiagram(deck.tree(links[id]?.part) ?: return, s, at); return }
            tree(deck.tree(drawing)?.child("spTree"), Setting(drawing, s.colors, theme), listOf(Move(at, 0f, 0f, at.w, at.h)), deep + 1)
            return
        }
        // Something from another program, kept with a picture of itself.
        data.find("pic")?.let { picture(it, s, moves) }
    }

    /** A diagram whose drawing was left out, as some other programs do: its words, each in a box. */
    private fun plainDiagram(data: Node, s: Setting, at: Spot) {
        val says = data.child("ptLst")?.all("pt").orEmpty().filter { (it["type"] ?: "node") == "node" }
            .mapNotNull { p -> p.child("t")?.all("p")?.joinToString(" ") { x -> x.all("r").joinToString("") { it.child("t")?.text.orEmpty() } }?.trim()?.ifBlank { null } }.take(24)
        val columns = if (says.size > 4) 2 else 1
        val rows = (says.size + columns - 1) / columns
        val gap = 8f; val w = (at.w - gap * (columns - 1)) / columns; val h = (at.h - gap * (rows - 1)) / rows.coerceAtLeast(1)
        val none = Space(0f, null)
        says.forEachIndexed { i, t ->
            val para = Para(listOf(Run(t, (h * 0.3f).coerceIn(8f, 24f), s.colors.named("lt1") ?: WHITE, font(null))), Align.CENTER, 0f, 0f, none, none, Space(null, 1f), null, 18f, false)
            shapes += Shape(at.x + i % columns * (w + gap), at.y + i / columns * (h + gap), w, h, outlines = SlideOutlines.ready("roundRect", w, h, mapOf("adj" to 0.1f)).outlines, fill = Fill.Solid(s.colors.named("accent1") ?: BLACK),
                text = TextBox(listOf(para), Edges(6f, 4f, 6f, 4f), Anchor.MIDDLE, true, true, 0))
        }
    }

    // ------------------------------------------------------------------ colours, lines and shadows

    private fun fill(holder: Node, s: Setting, own: Int?): Fill? = holder.children.firstOrNull { it.name in FILLS }?.let { fillOf(it, s, own) }

    private fun fillOf(n: Node, s: Setting, own: Int?): Fill? = when (n.name) {
        "solidFill" -> s.colors.of(n, own)?.let { Fill.Solid(it) }
        "gradFill" -> {
            val stops = n.child("gsLst")?.all("gs").orEmpty().mapNotNull { g -> s.colors.of(g, own)?.let { (g.num("pos") ?: 0f) / 100_000f to it } }.sortedBy { it.first }
            when (stops.size) { 0 -> null; 1 -> Fill.Solid(stops[0].second); else -> Fill.Gradient(stops, (n.child("lin")?.num("ang") ?: 0f) / 60_000f, n.child("path") != null) }
        }
        "blipFill" -> pictureFill(n, s, own)
        // A fine pattern reads as the mix of its two colours.
        "pattFill" -> { val a = s.colors.of(n.child("fgClr"), own); val b = s.colors.of(n.child("bgClr"), own); if (a != null && b != null) Fill.Solid(mix(b, a, 0.3f)) else (b ?: a)?.let { Fill.Solid(it) } }
        else -> null
    }

    private fun mix(a: Int, b: Int, k: Float): Int = listOf(24, 16, 8, 0).fold(0) { c, i -> c or (((a ushr i and 255) * (1 - k) + (b ushr i and 255) * k).toInt() shl i) }

    private fun pictureFill(n: Node, s: Setting, own: Int? = null): Fill? {
        val blip = n.child("blip") ?: return null
        val image = blip["r:embed"]?.let { deck.links(s.part)[it]?.part } ?: return null
        fun edges(e: Node?) = Edges((e?.num("l") ?: 0f) / 100_000f, (e?.num("t") ?: 0f) / 100_000f, (e?.num("r") ?: 0f) / 100_000f, (e?.num("b") ?: 0f) / 100_000f)
        return Fill.Picture(image, edges(n.child("srcRect")), edges(n.at("stretch", "fillRect")), (blip.child("alphaModFix")?.num("amt") ?: 100_000f) / 100_000f, n.child("tile") != null,
            if (blip.child("grayscl") != null) BLACK to WHITE else blip.child("duotone")?.children?.mapNotNull { c -> s.colors.one(c, own) }?.takeIf { it.size == 2 }?.let { it[0] to it[1] })
    }

    private fun line(own: List<Node>, ref: Node?, s: Setting): Line? {
        val i = ref?.get("idx")?.toIntOrNull() ?: 0
        val base = if (i > 0) theme?.find("lnStyleLst")?.children?.getOrNull(i - 1) else null
        val all = own + listOfNotNull(base)
        val holder = all.firstOrNull { l -> l.children.any { it.name in FILLS } } ?: return null
        val fill = fill(holder, s, ref?.let { s.colors.of(it) }) ?: return null
        val w = (all.firstNotNullOfOrNull { it.num("w") } ?: 9525f) / EMU
        val dash = when (all.firstNotNullOfOrNull { it.child("prstDash") }?.get("val")) {
            "dot", "sysDot" -> listOf(1f, 1.5f); "dash" -> listOf(4f, 3f); "sysDash" -> listOf(3f, 1f); "lgDash" -> listOf(8f, 3f)
            "dashDot", "sysDashDot" -> listOf(4f, 3f, 1f, 3f); "lgDashDot" -> listOf(8f, 3f, 1f, 3f); "lgDashDotDot", "sysDashDotDot" -> listOf(8f, 3f, 1f, 3f, 1f, 3f); else -> emptyList()
        }
        fun end(n: String) = all.firstNotNullOfOrNull { it.child(n) }?.get("type")?.takeIf { it != "none" }
        return Line(w, fill, dash.map { it * w.coerceAtLeast(0.5f) }, all.any { it["cap"] == "rnd" }, end("headEnd"), end("tailEnd"))
    }

    private fun shadow(effects: Node?, s: Setting): Shadow? {
        val n = effects?.child("outerShdw") ?: return null
        val far = (n.num("dist") ?: 0f) / EMU; val a = (n.num("dir") ?: 0f) / 60_000.0 * PI / 180
        return Shadow(s.colors.of(n) ?: return null, (n.num("blurRad") ?: 0f) / EMU, (far * cos(a)).toFloat(), (far * sin(a)).toFloat())
    }

    // ------------------------------------------------------------------ words

    private fun font(name: String?): String {
        val fonts = theme?.find("fontScheme")
        val real = when { name == null -> fonts?.at("minorFont", "latin")?.get("typeface"); name.startsWith("+mj") -> fonts?.at("majorFont", "latin")?.get("typeface"); name.startsWith("+mn") -> fonts?.at("minorFont", "latin")?.get("typeface"); else -> name }
        return real?.ifBlank { null } ?: "Calibri"
    }

    /** [near] are the list styles that belong to the shape, [far] those of the whole deck, both nearest first. */
    private fun text(body: Node, s: Setting, ph: Node?, above: List<Node>, style: Node?, holder: Node?, near: List<Node>? = null, bold: Boolean = false, color: Int? = null): TextBox? {
        val bodies = listOf(body) + above.mapNotNull { it.child("txBody") }
        val lists = near ?: bodies.mapNotNull { it.child("lstStyle") }
        val kind = ph?.let { plain(it["type"]) }
        val far = listOfNotNull(when (kind) { "title" -> styles?.child("titleStyle"); "body" -> styles?.child("bodyStyle"); else -> null }, if (kind == null || kind !in setOf("title", "body")) plainText else null, if (kind == null || kind !in setOf("title", "body")) styles?.child("otherStyle") else null)
        val props = bodies.mapNotNull { it.child("bodyPr") }
        val fit = props.firstOrNull { p -> p.children.any { it.name.endsWith("Autofit") || it.name.endsWith("AutoFit") } }?.children?.firstOrNull { it.name.endsWith("utofit") || it.name.endsWith("utoFit") }
        val scale = if (fit?.name == "normAutofit") (fit.num("fontScale") ?: 100_000f).let { if (it <= 100) it / 100 else it / 100_000 } else 1f
        val less = if (fit?.name == "normAutofit") (fit.num("lnSpcReduction") ?: 0f).let { if (it in 1f..100f) it / 100 else it / 100_000 } else 0f
        val refColor = color ?: style?.child("fontRef")?.let { s.colors.of(it) }
        val refFont = style?.child("fontRef")?.get("idx")?.let { if (it == "major") "+mj-lt" else null }
        val counts = IntArray(10)
        val kinds = arrayOfNulls<String>(10)

        val paras = body.all("p").map { p ->
            val own = p.child("pPr")
            val level = (own?.get("lvl")?.toIntOrNull() ?: 0).coerceIn(0, 8)
            fun at(l: List<Node>) = l.flatMap { listOfNotNull(it.child("lvl${level + 1}pPr"), it.child("defPPr")) }
            val nearP = at(lists); val farP = at(far)
            val chain = listOfNotNull(own) + nearP + farP
            val nearR = nearP.mapNotNull { it.child("defRPr") }; val farR = farP.mapNotNull { it.child("defRPr") }

            fun sized(r: Node?) = ((listOfNotNull(r) + nearR + farR).firstNotNullOfOrNull { it.num("sz") } ?: 1800f) / 100 * scale
            fun run(r: Node?, words: String): Run {
                val all = listOfNotNull(r) + nearR + farR
                fun ink(l: List<Node>) = l.firstNotNullOfOrNull { n -> n.children.firstOrNull { it.name in FILLS }?.let { f -> when (val x = fillOf(f, s, null)) { is Fill.Solid -> x.color; is Fill.Gradient -> x.stops[0].second; else -> if (f.name == "noFill") 0 else null } } }
                val link = r?.child("hlinkClick")?.get("r:id")?.isNotEmpty() == true
                val c = (if (link) s.colors.named("hlink") else null) ?: ink(listOfNotNull(r) + nearR) ?: refColor ?: ink(farR) ?: s.colors.named("tx1") ?: BLACK
                val raise = (all.firstNotNullOfOrNull { it.num("baseline") } ?: 0f) / 100_000f
                val caps = all.firstNotNullOfOrNull { it["cap"] } == "all"
                val face = (listOfNotNull(r) + nearR).firstNotNullOfOrNull { it.child("latin")?.get("typeface") } ?: refFont ?: farR.firstNotNullOfOrNull { it.child("latin")?.get("typeface") }
                return Run(if (caps) words.uppercase() else words, sized(r), c, font(face), all.firstNotNullOfOrNull { it.on("b") } ?: bold, all.firstNotNullOfOrNull { it.on("i") } == true,
                    link || all.firstNotNullOfOrNull { it["u"] }.let { it != null && it != "none" }, all.firstNotNullOfOrNull { it["strike"] }.let { it != null && it != "noStrike" }, raise, (all.firstNotNullOfOrNull { it.num("spc") } ?: 0f) / 100 * scale)
            }
            val runs = p.children.mapNotNull { r ->
                when (r.name) {
                    "r" -> run(r.child("rPr"), r.child("t")?.text.orEmpty().replace('\u000B', '\n'))
                    "br" -> run(r.child("rPr"), "\n")
                    "fld" -> run(r.child("rPr"), if (r["type"] == "slidenum") number.toString() else r.child("t")?.text.orEmpty())
                    "m", "oMath", "oMathPara" -> run(null, maths(r))
                    else -> null
                }?.takeIf { it.text.isNotEmpty() }
            }
            fun space(name: String, other: Space) = chain.firstNotNullOfOrNull { it.child(name) }?.let { n ->
                n.child("spcPts")?.num("val")?.let { Space(it / 100 * scale, null) } ?: n.child("spcPct")?.let { v -> v.num("val")?.let { Space(null, if (v["val"]!!.endsWith("%")) it / 100 else it / 100_000) } }
            } ?: other
            val line = space("lnSpc", Space(null, 1f)).let { if (it.part != null && less > 0) Space(null, (it.part - less).coerceAtLeast(0.6f)) else it }
            val mark = chain.firstNotNullOfOrNull { c -> c.children.firstOrNull { it.name in MARKS } }
            val blank = runs.all { it.text.isBlank() }
            val sign = if (blank || mark == null) null else when (mark.name) {
                "buChar" -> mark["char"]
                "buAutoNum" -> { val t = mark["type"] ?: "arabicPeriod"; if (kinds[level] != t) { counts[level] = (mark["startAt"]?.toIntOrNull() ?: 1) - 1; kinds[level] = t }; numbered(++counts[level], t) }
                "buBlip" -> "•"
                else -> null
            }
            if (!blank) for (i in (if (mark?.name == "buAutoNum") level + 1 else level) until 10) { counts[i] = 0; kinds[i] = null }
            val lead = runs.firstOrNull { it.text.isNotBlank() } ?: runs.firstOrNull()
            val bullet = if (sign == null || lead == null) null else {
                val face = if (mark?.name == "buAutoNum") lead.font else chain.firstNotNullOfOrNull { c -> c.children.firstOrNull { it.name == "buFont" || it.name == "buFontTx" } }?.get("typeface")?.let(::font) ?: lead.font
                val size = chain.firstNotNullOfOrNull { c -> c.children.firstOrNull { it.name.startsWith("buSz") } }?.let { z -> when (z.name) { "buSzPct" -> z.num("val")?.let { lead.size * if (z["val"]!!.endsWith("%")) it / 100 else it / 100_000 }; "buSzPts" -> z.num("val")?.let { it / 100 * scale }; else -> null } } ?: lead.size
                Bullet(symbols(sign, face), chain.firstNotNullOfOrNull { it.child("buClr") }?.let { s.colors.of(it) } ?: lead.color, if (sign == "•") size * 1.25f else size, face) // a phone's round bullet is a small one
            }
            Para(runs, when (chain.firstNotNullOfOrNull { it["algn"] }) { "ctr" -> Align.CENTER; "r" -> Align.END; "just", "dist" -> Align.JUSTIFY; else -> Align.START },
                (chain.firstNotNullOfOrNull { it.num("marL") } ?: 0f) / EMU, (chain.firstNotNullOfOrNull { it.num("indent") } ?: 0f) / EMU,
                space("spcBef", Space(0f, null)), space("spcAft", Space(0f, null)), line, bullet, sized(p.child("endParaRPr")), chain.firstNotNullOfOrNull { it.on("rtl") } == true)
        }
        if (paras.none { p -> p.runs.any { it.text.isNotBlank() } }) return null
        fun inset(n: String, other: Float) = (props.firstNotNullOfOrNull { it.num(n) } ?: other) / EMU
        return TextBox(paras, Edges(inset("lIns", 91_440f), inset("tIns", 45_720f), inset("rIns", 91_440f), inset("bIns", 45_720f)),
            when (props.firstNotNullOfOrNull { it["anchor"] }) { "ctr" -> Anchor.MIDDLE; "b" -> Anchor.BOTTOM; else -> Anchor.TOP },
            props.firstNotNullOfOrNull { it["wrap"] } != "none", fit?.name == "normAutofit",
            when (props.firstNotNullOfOrNull { it["vert"] }) { "vert", "eaVert", "wordArtVert" -> 90; "vert270" -> 270; else -> 0 }, props.firstNotNullOfOrNull { it.on("anchorCtr") } == true,
            (props.firstNotNullOfOrNull { it["numCol"] }?.toIntOrNull() ?: 1).coerceIn(1, 16), (props.firstNotNullOfOrNull { it.num("spcCol") } ?: 0f) / EMU)
    }

    private fun maths(n: Node): String = if (n.name == "t") n.text else n.children.joinToString("") { maths(it) }

    /** Symbol fonts aren't on a phone, so their usual bullets become the same signs in ordinary writing. */
    private fun symbols(s: String, font: String): String {
        val f = font.lowercase()
        if ("wingdings" !in f && f != "symbol" && "webdings" !in f) return s
        return s.map { c -> when ((c.code and 0xFF).toChar()) { '§' -> "▪"; 'Ø' -> "➢"; 'ü' -> "✓"; 'û' -> "✗"; 'q' -> "❑"; 'v' -> "❖"; 'n' -> "■"; 'o', '¨' -> "□"; 'l' -> "●"; 'à', 'è' -> "➔"; 'u' -> "◆"; 'w' -> "◆"; 'ð' -> "⇨"; 'þ' -> "☑"; else -> "•" } }.joinToString("")
    }

    private fun numbered(n: Int, kind: String): String {
        val v = when {
            kind.startsWith("alpha") -> { var x = n; var t = ""; while (x > 0) { t = ('a' + (x - 1) % 26) + t; x = (x - 1) / 26 }; if ("Uc" in kind) t.uppercase() else t }
            kind.startsWith("roman") -> { var x = n; val t = StringBuilder(); for ((k, r) in ROMAN) while (x >= k) { t.append(r); x -= k }; if ("Uc" in kind) t.toString() else t.toString().lowercase() }
            else -> n.toString()
        }
        return when { kind.endsWith("ParenBoth") -> "($v)"; kind.endsWith("ParenR") -> "$v)"; kind.endsWith("Period") -> "$v."; else -> v }
    }

    // ------------------------------------------------------------------ tables

    private fun table(t: Node, s: Setting): Table {
        val pr = t.child("tblPr")
        val id = pr?.child("tableStyleId")?.text.orEmpty()
        val kept = deck.tree("ppt/tableStyles.xml")?.all("tblStyle")?.firstOrNull { it["styleId"].equals(id.trim(), true) }
        val usual = if (kept == null) USUAL[id.trim().uppercase()] else null // PowerPoint's own first choice is often only named, not written out
        val rows = t.all("tr")
        val cols = t.child("tblGrid")?.all("gridCol").orEmpty().map { (it.num("w") ?: 0f) / EMU }
        fun on(n: String) = pr?.on(n) == true
        return Table(cols, rows.mapIndexed { r, row ->
            Table.Row((row.num("h") ?: 0f) / EMU, row.all("tc").mapIndexed { c, cell ->
                val band = if (on("bandRow")) (r - if (on("firstRow")) 1 else 0) else -1
                val parts = listOfNotNull("firstRow".takeIf { on(it) && r == 0 }, "lastRow".takeIf { on(it) && r == rows.size - 1 }, "firstCol".takeIf { on(it) && c == 0 }, "lastCol".takeIf { on(it) && c == cols.size - 1 },
                    if (band >= 0) (if (band % 2 == 0) "band1H" else "band2H") else null, if (on("bandCol")) (if (c % 2 == 0) "band1V" else "band2V") else null, "wholeTbl")
                val looks = parts.mapNotNull { kept?.child(it) }
                val tc = cell.child("tcPr")
                val accent = usual?.let { s.colors.named(it) ?: BLACK }; val white = s.colors.named("bg1") ?: WHITE
                val fill = if (tc?.children?.any { it.name in FILLS } == true) fill(tc, s, null) else if (accent != null) Fill.Solid(if (r == 0 && on("firstRow")) accent else SlideColors.lighter(accent, if (band >= 0 && band % 2 == 0) 0.4f else 0.2f))
                    else looks.firstNotNullOfOrNull { l -> l.child("tcStyle")?.let { st -> st.child("fill")?.let { fill(it, s, null) } ?: st.child("fillRef")?.let { f -> themed("fillStyleLst", (f["idx"]?.toIntOrNull() ?: 0) - 1, s, s.colors.of(f)) } } }
                fun edge(own: String, styled: String, inner: String?): Line? {
                    tc?.child(own)?.let { return line(listOf(it), null, s) }
                    if (accent != null) return Line(1f, Fill.Solid(white), emptyList(), false, null, null)
                    // The lines between cells are named apart from those around a whole part.
                    return looks.firstNotNullOfOrNull { l -> l.at("tcStyle", "tcBdr")?.let { b -> (if (inner != null && l.name == "wholeTbl") b.child(inner) else b.child(styled)) }?.let { e -> e.child("ln")?.let { line(listOf(it), null, s) } ?: e.child("lnRef")?.let { line(emptyList(), it, s) } } }
                }
                val wide = cell["gridSpan"]?.toIntOrNull() ?: 1; val high = cell["rowSpan"]?.toIntOrNull() ?: 1
                val tone = looks.firstNotNullOfOrNull { l -> l.child("tcTxStyle")?.let { s.colors.of(it) } } ?: if (accent != null && r == 0 && on("firstRow")) white else null
                val bold = looks.any { it.child("tcTxStyle")?.get("b") == "on" } || accent != null && (r == 0 && on("firstRow") || c == 0 && on("firstCol"))
                val box = cell.child("txBody")?.let { text(it, s, null, emptyList(), null, null, listOfNotNull(it.child("lstStyle")), bold, tone) }?.let { b ->
                    fun m(n: String, other: Float) = (tc?.num(n) ?: other) / EMU
                    TextBox(b.paras, Edges(m("marL", 91_440f), m("marT", 45_720f), m("marR", 91_440f), m("marB", 45_720f)), when (tc?.get("anchor")) { "ctr" -> Anchor.MIDDLE; "b" -> Anchor.BOTTOM; else -> Anchor.TOP }, true, false, when (tc?.get("vert")) { "vert" -> 90; "vert270" -> 270; else -> 0 })
                }
                Table.Cell(box, fill, edge("lnL", "left", if (c > 0) "insideV" else null), edge("lnT", "top", if (r > 0) "insideH" else null), edge("lnR", "right", if (c + wide < cols.size) "insideV" else null), edge("lnB", "bottom", if (r + high < rows.size) "insideH" else null),
                    wide, high, cell.on("hMerge") == true || cell.on("vMerge") == true)
            })
        })
    }

    private companion object {
        const val MOST = 5_000
        const val BLACK = 0xFF shl 24
        const val WHITE = -1
        val FILLS = setOf("solidFill", "gradFill", "blipFill", "pattFill", "noFill", "grpFill")
        val MARKS = setOf("buNone", "buChar", "buAutoNum", "buBlip")
        val COLOR_NAMES = listOf("bg1", "tx1", "bg2", "tx2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")
        val ROMAN = listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")
        val USUAL = mapOf("{5C22544A-7EE6-4342-B048-85BDC9FD1C3A}" to "accent1", "{21E4AEA4-8DFA-4A89-87EB-49C32662AFE0}" to "accent2", "{F5AB1C69-6EDB-4FF4-983F-18BD219EF322}" to "accent3",
            "{00A15C55-8517-42AA-B614-E9B94910E393}" to "accent4", "{7DF18680-E054-41AD-8BC1-D1AEF772440D}" to "accent5", "{93296810-A885-4BE3-A3E7-6D5BEEA58F35}" to "accent6", "{073A0DAA-6AF3-43AB-8588-CEC1D06C72B9}" to "tx1")
    }
}
