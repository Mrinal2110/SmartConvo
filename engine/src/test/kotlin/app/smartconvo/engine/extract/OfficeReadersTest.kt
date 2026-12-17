package app.smartconvo.engine.extract

import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Small made-up files built in code, so no binary fixtures are needed. */
class OfficeReadersTest {
    private fun zip(vararg parts: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, s) in parts) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } }
        return bos.toByteArray()
    }

    private val xlsx = zip(
        "[Content_Types].xml" to "<Types/>",
        "xl/workbook.xml" to """<workbook xmlns:r="r"><sheets><sheet name="Expenses" sheetId="1" r:id="rId1"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""",
        "xl/sharedStrings.xml" to """<sst><si><t>Item</t></si><si><t>Amount</t></si><si><t>Office rent</t></si><si><r><t>Internet </t></r><r><t>plan</t></r></si><si><t>Tea &amp; snacks</t></si></sst>""",
        "xl/worksheets/sheet1.xml" to """<worksheet><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
            <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>45000</v></c></row>
            <row r="3"><c r="A3" t="s"><v>3</v></c><c r="B3"><v>1199</v></c></row>
            <row r="4"><c r="A4" t="s"><v>4</v></c><c r="B4"><v>2350</v></c></row>
            <row r="5"><c r="A5" t="inlineStr"><is><t>Courier</t></is></c><c r="B5"><v>480</v></c></row>
        </sheetData></worksheet>""",
    )

    private val pptx = zip(
        "ppt/presentation.xml" to """<p:presentation xmlns:p="p" xmlns:r="r"><p:sldIdLst><p:sldId id="256" r:id="rId2"/><p:sldId id="257" r:id="rId3"/></p:sldIdLst></p:presentation>""",
        "ppt/_rels/presentation.xml.rels" to """<Relationships><Relationship Id="rId2" Target="slides/slide1.xml"/><Relationship Id="rId3" Target="slides/slide2.xml"/></Relationships>""",
        "ppt/slides/slide1.xml" to """<p:sld xmlns:p="p" xmlns:a="a"><p:sp><p:nvSpPr><p:nvPr><p:ph type="ctrTitle"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>Greenleaf Farms</a:t></a:r></a:p></p:txBody></p:sp>
            <p:sp><p:txBody><a:p><a:r><a:t>Organic vegetables delivered to 40 towns.</a:t></a:r></a:p></p:txBody></p:sp></p:sld>""",
        "ppt/slides/slide2.xml" to """<p:sld xmlns:p="p" xmlns:a="a"><p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>Funding</a:t></a:r></a:p></p:txBody></p:sp>
            <p:sp><p:txBody><a:p><a:r><a:t>We are raising ₹2 crore in seed funding.</a:t></a:r></a:p><a:p><a:r><a:t>Founded in 2021 by Kavya Rao.</a:t></a:r></a:p></p:txBody></p:sp></p:sld>""",
    )

    private val odt = zip(
        "mimetype" to "application/vnd.oasis.opendocument.text",
        "content.xml" to """<office:document-content xmlns:office="o" xmlns:text="t" xmlns:table="tb"><office:body><office:text>
            <text:h text:outline-level="1">Hostel Rules</text:h>
            <text:p>Gates close at <text:span>10:30 PM</text:span> every night.</text:p>
            <text:p>Visitors<text:s/>are allowed only on Sundays.</text:p>
            <table:table table:name="Fees"><table:table-row><table:table-cell><text:p>Room</text:p></table:table-cell><table:table-cell><text:p>Monthly fee</text:p></table:table-cell></table:table-row>
            <table:table-row><table:table-cell><text:p>Single</text:p></table:table-cell><table:table-cell><text:p>₹9,500</text:p></table:table-cell></table:table-row>
            <table:table-row><table:table-cell><text:p>Shared</text:p></table:table-cell><table:table-cell><text:p>₹6,000</text:p></table:table-cell></table:table-row></table:table>
        </office:text></office:body></office:document-content>""",
    )

    private val ods = zip(
        "mimetype" to "application/vnd.oasis.opendocument.spreadsheet",
        "content.xml" to """<office:document-content xmlns:office="o" xmlns:text="t" xmlns:table="tb"><office:body><office:spreadsheet>
            <table:table table:name="Marks"><table:table-row><table:table-cell><text:p>Subject</text:p></table:table-cell><table:table-cell><text:p>Marks</text:p></table:table-cell></table:table-row>
            <table:table-row><table:table-cell><text:p>Maths</text:p></table:table-cell><table:table-cell><text:p>92</text:p></table:table-cell></table:table-row>
            <table:table-row><table:table-cell><text:p>Science</text:p></table:table-cell><table:table-cell><text:p>88</text:p></table:table-cell></table:table-row>
            <table:table-row table:number-rows-repeated="1048570"><table:table-cell table:number-columns-repeated="16384"/></table:table-row></table:table>
        </office:spreadsheet></office:body></office:document-content>""",
    )

    private val odp = zip(
        "mimetype" to "application/vnd.oasis.opendocument.presentation",
        "content.xml" to """<office:document-content xmlns:office="o" xmlns:text="t" xmlns:draw="d"><office:body><office:presentation>
            <draw:page draw:name="p1"><draw:frame><draw:text-box><text:p>Road Safety Week</text:p></draw:text-box></draw:frame><draw:frame><draw:text-box><text:p>The event runs from 11 to 17 January.</text:p></draw:text-box></draw:frame></draw:page>
        </office:presentation></office:body></office:document-content>""",
    )

    private val epub = zip(
        "mimetype" to "application/epub+zip",
        "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
        "OEBPS/book.opf" to """<package><manifest><item id="c1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>""",
        "OEBPS/text/ch1.xhtml" to """<html><head><title>x</title><style>p{}</style></head><body><h1>The River Town</h1><p>Meera lived beside the Godavari river.</p></body></html>""",
        "OEBPS/text/ch2.xhtml" to """<html><body><h2>The Journey</h2><p>She travelled to Hyderabad by train in 1998.</p><ul><li>She carried two bags.</li></ul></body></html>""",
    )

    private fun engine(name: String, bytes: ByteArray): AnswerEngine {
        val l = Library("personal", InMemoryStore())
        l.add(Importer.extract(name, bytes, null))
        return AnswerEngine(l, { LocalDate.of(2026, 12, 11) })
    }

    @Test fun `formats are detected by content as well as name`() {
        assertEquals(DocFormat.XLSX, FormatDetector.detect(xlsx, "upload.bin"))
        assertEquals(DocFormat.PPTX, FormatDetector.detect(pptx, "deck"))
        assertEquals(DocFormat.ODT, FormatDetector.detect(odt, "a"))
        assertEquals(DocFormat.ODS, FormatDetector.detect(ods, "b"))
        assertEquals(DocFormat.ODP, FormatDetector.detect(odp, "c"))
        assertEquals(DocFormat.EPUB, FormatDetector.detect(epub, "d"))
        assertFailsWith<ImportException> { FormatDetector.detect(zip("photo.jpg" to "x"), "photos.zip") }
    }

    @Test fun `spreadsheet cells keep their column headers`() {
        val doc = Importer.extract("Expenses.xlsx", xlsx, null)
        val rent = doc.blocks.first { it.text == "45000" }
        assertEquals(BlockKind.CELL, rent.kind)
        assertEquals("Amount", rent.header)
        assertTrue(doc.blocks.any { it.text == "Internet plan" })
        assertTrue(doc.blocks.any { it.text == "Tea & snacks" })
        assertTrue(doc.blocks.any { it.text == "Courier" })
    }

    @Test fun `slides keep order and titles`() {
        val doc = Importer.extract("Pitch.pptx", pptx, null)
        val texts = doc.blocks.map { it.text }
        assertEquals("Greenleaf Farms", texts.first())
        assertTrue(texts.indexOf("Funding") > texts.indexOf("Organic vegetables delivered to 40 towns."))
        assertEquals(2, doc.blocks.first { it.text.startsWith("We are raising") }.locator.page)
    }

    @Test fun `repeated empty spreadsheet rows do not blow up`() {
        val doc = Importer.extract("Marks.ods", ods, null)
        assertTrue(doc.blocks.size < 20, "got ${doc.blocks.size} blocks")
        assertEquals("Marks", doc.blocks.first { it.text == "92" }.header)
    }

    @Test fun `questions are answered from each format`() {
        val cases = listOf(
            Triple("Expenses.xlsx", xlsx, "how much is the office rent" to "45"),
            Triple("Pitch.pptx", pptx, "how much funding are they raising" to "2 crore"),
            Triple("Pitch.pptx", pptx, "who founded it" to "Kavya Rao"),
            Triple("Hostel.odt", odt, "when do the gates close" to "10:30"),
            Triple("Hostel.odt", odt, "what is the monthly fee for a single room" to "9,500"),
            Triple("Marks.ods", ods, "how many marks in science" to "88"),
            Triple("Week.odp", odp, "when does the event run" to "January"),
            Triple("Story.epub", epub, "where did she travel" to "Hyderabad"),
        )
        val fails = cases.mapNotNull { (n, b, qa) ->
            val a = engine(n, b).ask(qa.first).display
            if (qa.second.lowercase() in a.lowercase()) null else "$n | ${qa.first} -> $a"
        }
        assertTrue(fails.isEmpty(), fails.joinToString("\n"))
    }

    @Test fun `zip bombs and damaged files are refused`() {
        val many = zip(*Array(5_100) { "f$it.xml" to "<a/>" })
        assertFailsWith<ImportException> { OfficeReaders.unzip(many) }
        val big = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("content.xml")); val chunk = ByteArray(1 shl 20) { ' '.code.toByte() }; repeat(130) { z.write(chunk) }; z.closeEntry() }
        }.toByteArray()
        assertFailsWith<ImportException> { OfficeReaders.unzip(big) }
    }
}
