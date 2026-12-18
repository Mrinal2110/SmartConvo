package app.smartconvo.engine.extract

import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * RTF, old Office files (.doc, .xls, .ppt), Excel number formats and Word page numbers.
 * The files in testdata/formats/ were made with python-docx / openpyxl / python-pptx and converted to the
 * old formats and RTF by LibreOffice (see testdata/formats/README.md).
 */
class FileFormatsTest {
    private fun bytes(name: String) = javaClass.getResourceAsStream("/formats/$name")!!.readBytes()
    private fun read(name: String): ExtractedDocument = Importer.extract(name, bytes(name), null)
    private fun cell(doc: ExtractedDocument, header: String, row: Int) =
        doc.blocks.first { it.kind == BlockKind.CELL && it.header == header && it.locator.row == row }.text

    private fun ask(name: String, q: String): String {
        val l = Library("personal", InMemoryStore())
        l.add(read(name))
        return AnswerEngine(l, { LocalDate.of(2026, 12, 18) }).ask(q).display
    }

    // ------------------------------------------------------------------ Excel number formats

    @Test fun `xlsx dates, percentages and currency read as Excel shows them`() {
        val doc = read("formats.xlsx")
        assertEquals("1 Nov 2023", cell(doc, "Paid on", 1))      // dd/mm/yyyy, written without ambiguity
        assertEquals("29 Feb 2024", cell(doc, "Paid on", 2))
        assertEquals("12.5%", cell(doc, "Share", 1))
        assertEquals("₹45,000.50", cell(doc, "Amount", 1))
        assertEquals("-₹2,350.75", cell(doc, "Amount", 3))       // negative keeps its minus sign
        assertEquals("1 Nov 2023 14:30", cell(doc, "Paid on", 4)) // date with time
        assertEquals("$1,234,567.00", cell(doc, "Amount", 4))
        assertEquals("0.3", cell(doc, "Value", 1))                // General drops float noise (0.30000000000000004)
        assertEquals("99.50 €", cell(doc, "Value", 2))
    }

    @Test fun `number format codes`() {
        val f = NumberFormats
        assertEquals("1 Nov 2023", f.format("45231", "dd/mm/yyyy"))
        assertEquals("1 Nov 2023", f.format("45231", "m/d/yy"))
        assertEquals("1 Nov 2023", f.format("45231", f.builtin(14)))
        assertEquals("Nov 2023", f.format("45231", "mmm-yy"))
        assertEquals("1 Nov 2023", f.format("43769", "dd/mm/yyyy", date1904 = true)) // old Mac files count from 1904
        assertEquals("28 Feb 1900", f.format("59", "d-mmm-yyyy"))
        assertEquals("1 Mar 1900", f.format("61", "d-mmm-yyyy"))  // after Excel's 29 Feb 1900
        assertEquals("09:15", f.format("0.385416666666667", "h:mm"))
        assertEquals("2:30 PM", f.format("0.604166666666667", "h:mm AM/PM"))
        assertEquals("05:30", f.format("0.00381944444444444", "mm:ss")) // minutes, not months
        assertEquals("26:30:00", f.format("1.10416666666667", "[h]:mm:ss"))
        assertEquals("12.5%", f.format("0.125", "0.0%"))
        assertEquals("13%", f.format("0.125", "0%"))
        assertEquals("1,234.50", f.format("1234.5", "#,##0.00"))
        assertEquals("₹12,34,567", f.format("1234567", "[$₹-4009]#,##0"))  // lakh grouping for rupees
        assertEquals("-1,235", f.format("-1234.5", "#,##0;(#,##0)"))          // brackets become a minus sign
        assertEquals("1,235", f.format("1234567", "#,##0,"))                   // shown in thousands
        assertEquals("007", f.format("7", "000"))
        assertEquals("0.5", f.format("0.5", "General"))
        assertEquals("15000000000", f.format("1.5E+10", "0.00E+00")) // scientific falls back to General
        assertEquals("12345678901", f.format("12345678901", null))
        assertEquals("not a number", f.format("not a number", "0.00"))
    }

    @Test fun `a question about a formatted date gets the date, not a serial number`() {
        val a = ask("formats.xlsx", "when was the rent paid")
        assertTrue("1 Nov 2023" in a, a)
        assertTrue("45231" !in a, a)
    }

    // ------------------------------------------------------------------ Word page numbers

    @Test fun `word page numbers come from page breaks`() {
        val doc = read("policy.docx")
        assertEquals(3, doc.pageCount)
        assertEquals(1, doc.blocks.first { it.text.startsWith("Employees get 24 days") }.locator.page)
        assertEquals(2, doc.blocks.first { it.text == "Sick leave" }.locator.page)
        assertEquals(2, doc.blocks.first { it.text == "Casual" }.locator.page)
        assertEquals(3, doc.blocks.first { it.text.startsWith("Maternity") }.locator.page)
        // Citations show the page and the paragraph.
        assertTrue(doc.blocks.first { it.text.startsWith("Maternity") }.locator.describe().startsWith("page 3"))
    }

    private fun body(inner: String) = """<w:document xmlns:w="w"><w:body>$inner<w:sectPr/></w:body></w:document>"""
    private fun p(text: String, extra: String = "") = """<w:p>$extra<w:r><w:t>$text</w:t></w:r></w:p>"""

    @Test fun `word saved pages are used when word saved them`() {
        val xml = body(
            p("Intro") + p("Second paragraph on page one.") +
                """<w:p><w:r><w:lastRenderedPageBreak/><w:t>Starts page two.</w:t></w:r></w:p>""" +
                """<w:p><w:r><w:t>Runs across</w:t></w:r><w:r><w:lastRenderedPageBreak/><w:t> a page.</w:t></w:r></w:p>""" +
                p("On page three."),
        )
        val blocks = DocxExtractor.parse(xml)
        assertEquals(listOf(1, 1, 2, 2, 3), blocks.map { it.locator.page })
    }

    @Test fun `word explicit breaks count only when word saved no pages`() {
        // A file with saved pages ignores explicit breaks (they are already counted in the saved ones).
        val both = body(p("One") + """<w:p><w:r><w:br w:type="page"/></w:r><w:r><w:lastRenderedPageBreak/><w:t>Two</w:t></w:r></w:p>""")
        assertEquals(listOf(1, 2), DocxExtractor.parse(both).map { it.locator.page })
        val sections = body(p("One", """<w:pPr><w:sectPr><w:type w:val="nextPage"/></w:sectPr></w:pPr>""") + p("Two") +
            p("Three", """<w:pPr><w:sectPr><w:type w:val="continuous"/></w:sectPr></w:pPr>""") + p("Four", """<w:pPr><w:pageBreakBefore/></w:pPr>"""))
        assertEquals(listOf(1, 2, 2, 3), DocxExtractor.parse(sections).map { it.locator.page })
    }

    @Test fun `word without any page information keeps paragraph citations only`() {
        val blocks = DocxExtractor.parse(body(p("One") + p("Two")))
        assertTrue(blocks.all { it.locator.page == null })
        assertEquals("paragraph 2", blocks[1].locator.describe())
    }

    // ------------------------------------------------------------------ RTF

    @Test fun `rtf reads headings, paragraphs, tables and pages`() {
        val doc = read("policy.rtf")
        assertEquals(DocFormat.RTF, doc.format)
        val heading = doc.blocks.first { it.text == "Sick leave" }
        assertEquals(BlockKind.HEADING, heading.kind)
        assertEquals(2, heading.locator.page)
        assertEquals("12", cell(doc, "Days", 1))
        assertEquals(3, doc.blocks.first { it.text.startsWith("Maternity") }.locator.page)
        assertTrue(doc.blocks.none { "Times New Roman" in it.text || "Normal" == it.text }, "font table or stylesheet leaked")
    }

    @Test fun `rtf skips hidden groups and field codes but keeps field results`() {
        val rtf = """{\rtf1\ansi{\fonttbl{\f0 Arial;}}{\*\generator Some Writer 1.0;}{\info{\title Secret title}}
            |\pard Visit {\field{\*\fldinst HYPERLINK "https://example.com"}{\fldrslt our website}} today.\par
            |{\*\unknowndest this must not show}\pard Caf\'e9 costs \u8377? 250.\par}""".trimMargin()
        val doc = RtfReader.extract("note.rtf", rtf.toByteArray(Charsets.US_ASCII))
        val text = doc.blocks.joinToString("\n") { it.text }
        assertEquals("Visit our website today.\nCafé costs ₹ 250.", text)
        assertTrue(doc.blocks.all { it.locator.page == null }) // no page breaks, no page numbers
        assertEquals(DocFormat.RTF, FormatDetector.detect(rtf.toByteArray(), "note.txt"))
    }

    @Test fun `rtf question is answered`() {
        val a = ask("policy.rtf", "how many days of paid leave")
        assertTrue("24" in a, a)
    }

    // ------------------------------------------------------------------ old Office files

    @Test fun `old word doc reads text and tables`() {
        val doc = read("policy.doc")
        assertEquals(DocFormat.DOC, doc.format)
        assertEquals(DocFormat.DOC, FormatDetector.detect(bytes("policy.doc"), "upload"))
        assertEquals(BlockKind.HEADING, doc.blocks.first { it.text == "Leave Policy" }.kind)
        assertTrue(doc.blocks.any { it.text == "Employees get 24 days of paid leave every year." })
        assertEquals("8", cell(doc, "Days", 2))
        assertEquals("Sick", cell(doc, "Type", 2))
        assertTrue(doc.blocks.any { it.text == "Maternity leave is 26 weeks." })
    }

    @Test fun `old word doc text stream rules`() {
        // \r paragraph, \u0007 cell, \u0007\u0007 row end, \u000C page break, fields keep only their result.
        val raw = "Title\rA long first paragraph of text.\rName\u0007Days\u0007\u0007Casual\u000712\u0007\u0007After table.\r\u000CPage two \u0013 HYPERLINK x \u0014link\u0015 text.\r"
        val blocks = LegacyOffice.docBlocks(raw)
        assertEquals(listOf("Title", "A long first paragraph of text.", "Name", "Days", "Casual", "12", "After table.", "Page two link text."), blocks.map { it.text })
        assertEquals("Days", blocks.first { it.text == "12" }.header)
        assertEquals(2, blocks.last().locator.page)
    }

    @Test fun `old excel xls reads every sheet with formats`() {
        val doc = read("formats.xls")
        assertEquals(DocFormat.XLS, doc.format)
        assertEquals("1 Nov 2023", cell(doc, "Paid on", 1))
        assertEquals("12.5%", cell(doc, "Share", 1))
        assertEquals("₹45,000.50", cell(doc, "Amount", 1))
        assertEquals("Rent", cell(doc, "Item", 1))
        assertEquals(2, doc.blocks.first { it.text == "Notes" }.locator.page) // second sheet
        val a = ask("formats.xls", "what is the amount for internet")
        assertTrue("1,199" in a, a)
    }

    @Test fun `old powerpoint ppt reads slides in order with titles`() {
        val doc = read("deck.ppt")
        assertEquals(DocFormat.PPT, doc.format)
        val texts = doc.blocks.map { it.text }
        assertEquals("Greenleaf Farms", texts.first())
        assertEquals(BlockKind.HEADING, doc.blocks.first { it.text == "Funding" }.kind)
        assertEquals(2, doc.blocks.first { it.text.startsWith("We are raising") }.locator.page)
        assertTrue("Contact: hello@greenleaf.example" in texts) // a text box, not a placeholder
        val a = ask("deck.ppt", "who founded it")
        assertTrue("Kavya Rao" in a, a)
    }

    @Test fun `damaged old office files are refused with a message`() {
        val head = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        val junk = head + ByteArray(600) { 0xFF.toByte() }
        val e = assertFailsWith<ImportException> { Importer.extract("broken.doc", junk, null) }
        assertTrue(e.reason.isNotBlank())
        // A truncated real file.
        val cut = bytes("policy.doc").copyOf(3000)
        assertFailsWith<ImportException> { Importer.extract("cut.doc", cut, null) }
    }
}
