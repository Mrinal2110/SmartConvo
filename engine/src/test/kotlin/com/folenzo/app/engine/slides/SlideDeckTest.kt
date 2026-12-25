package com.folenzo.app.engine.slides

import com.folenzo.app.engine.extract.ImportException
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A small PowerPoint file, written part by part, read back as slides with their design. */
class SlideDeckTest {
    private val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private fun rels(vararg r: Triple<String, String, String>) = "<Relationships>" + r.joinToString("") { (id, kind, to) -> "<Relationship Id=\"$id\" Type=\"$rel/$kind\" Target=\"$to\"/>" } + "</Relationships>"
    private fun spot(x: Int, y: Int, w: Int, h: Int, more: String = "") = "<a:xfrm $more><a:off x=\"${x * 12700}\" y=\"${y * 12700}\"/><a:ext cx=\"${w * 12700}\" cy=\"${h * 12700}\"/></a:xfrm>"
    private fun box(at: String, look: String, kind: String = "rect", words: String = "") = "<p:sp><p:nvSpPr><p:cNvPr id=\"9\" name=\"x\"/><p:nvPr/></p:nvSpPr><p:spPr>$at<a:prstGeom prst=\"$kind\"><a:avLst/></a:prstGeom>$look</p:spPr>$words</p:sp>"
    private fun fill(c: String) = "<a:solidFill>$c</a:solidFill>"
    private fun theme(name: String) = "<a:schemeClr val=\"$name\"/>"
    private fun slide(body: String, more: String = "") = "<?xml version=\"1.0\"?><p:sld $more><p:cSld><p:spTree>$body</p:spTree></p:cSld></p:sld>"

    private fun deck(vararg slides: String, extra: Map<String, String> = emptyMap(), links: List<Triple<String, String, String>> = emptyList()): ByteArray {
        val parts = LinkedHashMap<String, String>()
        parts["ppt/presentation.xml"] = "<p:presentation><p:sldIdLst>" + slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"s$it\"/>" } + "</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\"/></p:presentation>"
        parts["ppt/_rels/presentation.xml.rels"] = rels(*slides.indices.map { Triple("s$it", "slide", "slides/slide${it + 1}.xml") }.toTypedArray())
        slides.forEachIndexed { i, s -> parts["ppt/slides/slide${i + 1}.xml"] = s; parts["ppt/slides/_rels/slide${i + 1}.xml.rels"] = rels(Triple("l", "slideLayout", "../slideLayouts/slideLayout1.xml"), *links.toTypedArray()) }
        parts["ppt/slideLayouts/slideLayout1.xml"] = "<p:sldLayout><p:cSld><p:spTree>" + box(spot(0, 500, 960, 40), fill(theme("accent1"))) +
            "<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"t\"/><p:nvPr><p:ph type=\"title\"/></p:nvPr></p:nvSpPr><p:spPr>${spot(40, 20, 880, 80)}</p:spPr><p:txBody><a:bodyPr anchor=\"b\"/><a:p><a:r><a:t>Click to add title</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sldLayout>"
        parts["ppt/slideLayouts/_rels/slideLayout1.xml.rels"] = rels(Triple("m", "slideMaster", "../slideMasters/slideMaster1.xml"))
        parts["ppt/slideMasters/slideMaster1.xml"] = "<p:sldMaster><p:cSld><p:bg><p:bgPr>${fill(theme("bg2"))}</p:bgPr></p:bg><p:spTree/></p:cSld><p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\"/>" +
            "<p:txStyles><p:titleStyle><a:lvl1pPr algn=\"ctr\"><a:defRPr sz=\"4400\" b=\"1\">${fill(theme("tx2"))}<a:latin typeface=\"+mj-lt\"/></a:defRPr></a:lvl1pPr></p:titleStyle></p:txStyles></p:sldMaster>"
        parts["ppt/slideMasters/_rels/slideMaster1.xml.rels"] = rels(Triple("t", "theme", "../theme/theme1.xml"))
        fun c(n: String, v: String) = "<a:$n><a:srgbClr val=\"$v\"/></a:$n>"
        parts["ppt/theme/theme1.xml"] = "<a:theme><a:themeElements><a:clrScheme>" + c("dk1", "111111") + c("lt1", "FFFFFF") + c("dk2", "223344") + c("lt2", "EEDDCC") + c("accent1", "336699") + c("accent2", "CC3300") +
            "</a:clrScheme><a:fontScheme><a:majorFont><a:latin typeface=\"Georgia\"/></a:majorFont><a:minorFont><a:latin typeface=\"Calibri\"/></a:minorFont></a:fontScheme></a:themeElements></a:theme>"
        parts += extra
        return ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> parts.forEach { (n, v) -> z.putNextEntry(ZipEntry(n)); z.write(v.toByteArray()); z.closeEntry() } } }.toByteArray()
    }

    @Test fun aTitleTakesItsLookFromTheLayoutAndTheMaster() {
        val d = SlideDeck.open(deck(slide("<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"t\"/><p:nvPr><p:ph type=\"title\"/></p:nvPr></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:p><a:r><a:t>Tea &amp; ginger</a:t></a:r></a:p></p:txBody></p:sp>")))
        assertEquals(960f to 540f, d.width to d.height)
        val s = d.slide(0)
        assertEquals(0xFFEEDDCC.toInt(), assertIs<Fill.Solid>(s.background).color)
        assertEquals("Tea & ginger", s.words, "the layout's own \"Click to add title\" is never shown")
        assertEquals(0xFF336699.toInt(), assertIs<Fill.Solid>(s.shapes[0].fill).color, "the layout's bar stands behind")
        val t = s.shapes[1]
        assertEquals(listOf(40f, 20f, 880f, 80f), listOf(t.x, t.y, t.w, t.h))
        assertEquals(Anchor.BOTTOM, t.text!!.anchor)
        val p = t.text!!.paras.single()
        assertEquals(Align.CENTER, p.align)
        p.runs.single().let { assertEquals(44f, it.size); assertTrue(it.bold); assertEquals("Georgia", it.font); assertEquals(0xFF223344.toInt(), it.color) }
    }

    @Test fun hiddenSlidesAreLeftOut() {
        val d = SlideDeck.open(deck(slide(""), slide("", "show=\"0\""), slide("")))
        assertEquals(2, d.count)
    }

    @Test fun aGroupMovesAndTurnsWhatIsInIt() {
        val inner = box(spot(0, 0, 10, 10), fill("<a:srgbClr val=\"FF0000\"/>"))
        val group = "<p:grpSp><p:nvGrpSpPr><p:cNvPr id=\"3\" name=\"g\"/></p:nvGrpSpPr><p:grpSpPr><a:xfrm rot=\"5400000\"><a:off x=\"${100 * 12700}\" y=\"${100 * 12700}\"/><a:ext cx=\"${200 * 12700}\" cy=\"${200 * 12700}\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"${100 * 12700}\" cy=\"${100 * 12700}\"/></a:xfrm></p:grpSpPr>$inner</p:grpSp>"
        val s = SlideDeck.open(deck(slide(group))).slide(0).shapes.last()
        // Twice as big, and a quarter turn brings the top left corner to the top right.
        assertEquals(20f, s.w); assertEquals(90f, s.turn)
        assertEquals(280f, s.x, 0.01f); assertEquals(100f, s.y, 0.01f)
    }

    @Test fun bulletsAndNumbersAreWrittenOut() {
        fun p(pr: String, t: String) = "<a:p>$pr<a:r><a:t>$t</a:t></a:r></a:p>"
        val num = "<a:pPr><a:buAutoNum type=\"alphaLcParenR\"/></a:pPr>"
        val s = SlideDeck.open(deck(slide(box(spot(0, 0, 100, 100), "", words = "<p:txBody><a:bodyPr/>" + p(num, "one") + p(num, "two") + p("<a:pPr><a:buFont typeface=\"Wingdings\"/><a:buChar char=\"§\"/></a:pPr>", "x") + p("", "y") + "</p:txBody>")))).slide(0)
        assertEquals(listOf("a)", "b)", "▪", null), s.shapes.last().text!!.paras.map { it.bullet?.text })
    }

    @Test fun aChartIsDrawnFromItsKeptNumbers() {
        val chart = "<c:chartSpace><c:chart><c:autoTitleDeleted val=\"1\"/><c:plotArea><c:barChart><c:barDir val=\"col\"/><c:grouping val=\"clustered\"/><c:ser><c:idx val=\"0\"/><c:cat><c:strRef><c:strCache><c:ptCount val=\"2\"/><c:pt idx=\"0\"><c:v>Mon</c:v></c:pt><c:pt idx=\"1\"><c:v>Tue</c:v></c:pt></c:strCache></c:strRef></c:cat>" +
            "<c:val><c:numRef><c:numCache><c:ptCount val=\"2\"/><c:pt idx=\"0\"><c:v>5</c:v></c:pt><c:pt idx=\"1\"><c:v>10</c:v></c:pt></c:numCache></c:numRef></c:val></c:ser></c:barChart><c:catAx/><c:valAx/></c:plotArea></c:chart></c:chartSpace>"
        val frame = "<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id=\"4\" name=\"c\"/></p:nvGraphicFramePr><p:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"5080000\" cy=\"3810000\"/></p:xfrm><a:graphic><a:graphicData><c:chart r:id=\"c1\"/></a:graphicData></a:graphic></p:graphicFrame>"
        val s = SlideDeck.open(deck(slide(frame), extra = mapOf("ppt/charts/chart1.xml" to chart), links = listOf(Triple("c1", "chart", "../charts/chart1.xml")))).slide(0)
        assertTrue("Mon" in s.words && "Tue" in s.words)
        val bars = s.shapes.drop(1).filter { (it.fill as? Fill.Solid)?.color == 0xFF336699.toInt() }
        assertEquals(2, bars.size)
        assertEquals(2f, bars[1].h / bars[0].h, 0.01f)
    }

    @Test fun badFilesAreRefusedOrLeftBlank() {
        assertFailsWith<ImportException> { SlideDeck.open("not a zip".toByteArray()) }
        assertFalse(SlideDeck.looksLike("not a zip".toByteArray()))
        assertTrue(SlideDeck.looksLike(deck(slide(""))))
        // Cut off in the middle, and nested far too deep: whatever can be read is shown, and nothing goes wrong.
        assertEquals("", SlideDeck.open(deck("<p:sld><p:cSld><p:spTree><p:sp a=\"")).slide(0).words)
        assertEquals("", SlideDeck.open(deck(slide("<p:grpSp>".repeat(50_000)))).slide(0).words)
        // A picture on another computer is never fetched.
        val away = box(spot(0, 0, 10, 10), "<a:blipFill><a:blip r:link=\"p\"/></a:blipFill>")
        assertNull(SlideDeck.open(deck(slide(away))).slide(0).shapes.drop(1).firstOrNull()?.fill)
    }

    @Test fun everyReadyMadeShapeCanBeMadeAtAnySize() {
        val names = Regex("\"([a-zA-Z0-9]+)\"(?=[^\"\\n]*(?:\"[^\"\\n]*\"[^\"\\n]*)*->)").findAll(java.io.File("src/main/kotlin/com/folenzo/app/engine/slides/SlideOutlines.kt").readText()).map { it.groupValues[1] }.toSet()
        assertTrue(names.size > 100)
        for (n in names) for ((w, h) in listOf(100f to 60f, 1f to 300f, 40f to 40f)) for (o in SlideOutlines.ready(n, w, h, emptyMap()).outlines) {
            assertTrue(o.points.all { it.isFinite() }, "$n $w x $h")
            assertEquals(o.points.size, o.ops.sumOf { c -> when (c) { 'M', 'L' -> 2; 'C' -> 6; else -> 0.toInt() } }, n)
        }
    }
}
