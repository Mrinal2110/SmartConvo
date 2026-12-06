package app.smartconvo.engine

import app.smartconvo.engine.extract.DocxExtractor
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.LibraryStore
import app.smartconvo.engine.library.Quota
import app.smartconvo.engine.math.Spelling
import app.smartconvo.engine.qa.AnswerEngine
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

fun docx(vararg paragraphs: Pair<String?, String>, tableRows: List<List<String>> = emptyList()): ByteArray {
    val body = StringBuilder()
    for ((style, text) in paragraphs) {
        body.append("<w:p>")
        if (style != null) body.append("<w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>")
        body.append("<w:r><w:t xml:space=\"preserve\">${text.replace("&", "&amp;").replace("<", "&lt;")}</w:t></w:r></w:p>")
    }
    if (tableRows.isNotEmpty()) {
        body.append("<w:tbl>")
        for (r in tableRows) {
            body.append("<w:tr>")
            for (c in r) body.append("<w:tc><w:p><w:r><w:t>$c</w:t></w:r></w:p></w:tc>")
            body.append("</w:tr>")
        }
        body.append("</w:tbl>")
    }
    val xml = """<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>"""
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry("[Content_Types].xml")); z.write("<Types/>".toByteArray()); z.closeEntry()
        z.putNextEntry(ZipEntry("word/document.xml")); z.write(xml.toByteArray()); z.closeEntry()
    }
    return out.toByteArray()
}

class EngineTest {
    private val today = LocalDate.of(2026, 12, 5)

    private fun lib(vararg docs: Pair<String, ByteArray>): Library {
        val l = Library("personal", InMemoryStore())
        for ((n, b) in docs) assertIs<CommitResult.Committed>(l.add(Importer.extract(n, b, null)))
        return l
    }

    private val staff = docx(
        "Heading1" to "Ravi Kumar",
        null to "Employee ID: EMP-00281",
        null to "Date of birth: 15 August 1995",
        null to "Annual leave: 24 days",
        "Heading1" to "Priya Sharma",
        null to "Employee ID: EMP-00305",
        null to "Date of birth: 2 March 1990",
        null to "Address: 14 Lake Road, Pune",
    )

    @Test fun `handoff illustrative exchange with follow-ups`() {
        val e = AnswerEngine(lib("Staff.docx" to staff), { today })
        val a1 = e.ask("When was Ravi born?")
        assertEquals("Ravi was born on 15 August 1995.", a1.display)
        assertEquals(Outcome.ANSWERED, a1.outcome)
        assertEquals("Staff.docx", a1.citations.single().docName)
        assertEquals("Ravi Kumar", a1.citations.single().locator.heading)

        val a2 = e.ask("How old is he?")
        assertEquals("As of 5 December 2026, Ravi is 31.", a2.display)
        assertEquals(Outcome.CALCULATED, a2.outcome)
        assertTrue(a2.calculation.any { "this phone's local date" in it })

        val a3 = e.ask("What's his ID?")
        assertEquals("His employee ID is EMP-00281.", a3.display)
        assertEquals("EMP-00281", a3.rawValue)
        assertTrue(a3.isIdentifier)
        // Spoken: the ID letter by letter, same sentence otherwise.
        assertEquals("His employee ID is E, M, P, hyphen, zero, zero, two, eight, one.", a3.spokenText())
        assertEquals(a2.display, a2.spokenText())

        val a4 = e.ask("And his address?")
        assertEquals(Outcome.MISSING, a4.outcome)
        assertEquals("I couldn't find Ravi's address in your documents.", a4.display)

        val a5 = e.ask("What about his annual leave?")
        assertEquals("His annual leave is 24 days.", a5.display)
        val a6 = e.ask("What's that per month on average?")
        assertEquals(Outcome.CALCULATED, a6.outcome)
        assertTrue(a6.display.startsWith("That averages 2 days per month"), a6.display)
    }

    @Test fun `subject switch and exact identifier lookup`() {
        val e = AnswerEngine(lib("Staff.docx" to staff), { today })
        assertEquals("Priya's address is 14 Lake Road, Pune.", e.ask("Where does Priya live?").display)
        val who = e.ask("Whose ID is EMP-00281?")
        assertEquals("EMP-00281 is the employee ID of Ravi Kumar.", who.display)
        val near = e.ask("Who has emp-00281?")
        assertEquals(Outcome.CLARIFICATION, near.outcome)
        assertEquals(listOf("EMP-00281"), near.options)
        assertEquals(Outcome.MISSING, e.ask("Find EMP-99999").outcome)
    }

    @Test fun `identifier spelling preserves every character`() {
        assertEquals("A, B, hyphen, zero, zero, nine, two, four", Spelling.spell("AB-00924"))
        assertTrue(Spelling.isIdentifier("AB-00924"))
        val l = lib("Pump.txt" to "Serial number: AB-00924\nModel: P-200\n".toByteArray())
        val e = AnswerEngine(l, { today })
        val a = e.ask("What is the serial number?")
        assertEquals("AB-00924", a.rawValue)
        assertEquals("AB-00924", a.citations.single().spanText)
        // AB–00924 (en dash) and AB-0092A are different identifiers.
        assertEquals(Outcome.CLARIFICATION, e.ask("Whose is AB–00924?").outcome)
        assertEquals(Outcome.MISSING, e.ask("Whose is AB-0092A?").outcome)
    }

    @Test fun `temperature range condition`() {
        val manual = "OPERATING CONDITIONS\nOperate the unit between 5–45 °C inclusive. Do not expose it to rain.\n".toByteArray()
        val e = AnswerEngine(lib("Manual.txt" to manual), { today })
        val yes = e.ask("Can I use it at 40 °C?")
        assertEquals("Yes, 40 °C is fine. The allowed range is 5 to 45 °C.", yes.display)
        val no = e.ask("Is it ok to run it at 50°C?")
        assertEquals(Outcome.CALCULATED, no.outcome)
        assertTrue(no.display.startsWith("No,"), no.display)
    }

    @Test fun `warranty expiry from purchase date`() {
        val card = "Warranty: 36 calendar months after purchase\nPurchase date: 15 January 2024\n".toByteArray()
        val e = AnswerEngine(lib("Warranty.txt" to card), { today })
        val a = e.ask("When does the warranty expire?")
        assertEquals(Outcome.CALCULATED, a.outcome)
        assertEquals("15 January 2027", a.rawValue)
        assertEquals(2, a.citations.size)

        val onlyDuration = AnswerEngine(lib("Card.txt" to "Warranty: 24 months\n".toByteArray()), { today })
        assertEquals(Outcome.MISSING, onlyDuration.ask("When does the warranty expire?").outcome)
    }

    @Test fun `ambiguous subjects ask which one and accept the answer`() {
        val manual = "PUMP\nSerial number: PX-100\n\nCONTROLLER\nSerial number: CX-200\n".toByteArray()
        val e = AnswerEngine(lib("Kit.txt" to manual), { today })
        val q = e.ask("What's the serial number?")
        assertEquals(Outcome.CLARIFICATION, q.outcome)
        assertEquals("Do you mean the serial number for the PUMP or the CONTROLLER?", q.display)
        val a = e.ask("the controller")
        assertEquals("CX-200", a.rawValue)
        val other = e.ask("I meant the pump")
        assertEquals("PX-100", other.rawValue)
    }

    @Test fun `conflicting documents show both citations`() {
        val e = AnswerEngine(lib("Manual.txt" to "Warranty: 24 months\n".toByteArray(), "Card.txt" to "Warranty: 36 months\n".toByteArray()), { today })
        val a = e.ask("How long is the warranty?")
        assertEquals(Outcome.CONFLICTING, a.outcome)
        assertEquals(2, a.citations.size)
    }

    @Test fun `unsupported and missing`() {
        val e = AnswerEngine(lib("Staff.docx" to staff), { today })
        assertEquals(Outcome.UNSUPPORTED, e.ask("Forecast next month's sales").outcome)
        assertEquals(Outcome.MISSING, e.ask("What is the refund policy?").outcome)
    }

    @Test fun `prose answer from extractive reader`() {
        val policy = "Leave Policy\n\nEmployees must apply for leave at least 7 days in advance through the HR portal. Sick leave does not need advance notice.\n".toByteArray()
        val e = AnswerEngine(lib("Policy.txt" to policy), { today })
        val a = e.ask("How far in advance must employees apply for leave?")
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertTrue(a.citations.single().spanText.startsWith("Employees must apply"), a.display)
    }

    @Test fun `percent of a field`() {
        val e = AnswerEngine(lib("Staff.docx" to staff), { today })
        val a = e.ask("What is 50% of Ravi's annual leave?")
        assertEquals("50% of 24 days is 12 days.", a.display)
    }

    @Test fun `table records are fields`() {
        val doc = docx("Heading1" to "Inventory", tableRows = listOf(listOf("Item", "SKU", "Price"), listOf("Kettle", "KT-0042", "₹1,299"), listOf("Toaster", "TS-0007", "₹2,150")))
        val e = AnswerEngine(lib("Stock.docx" to doc), { today })
        val a = e.ask("What is the SKU of the toaster?")
        assertEquals("TS-0007", a.rawValue)
        assertEquals(2, a.citations.single().locator.row)
    }

    @Test fun `topic change after a person conversation`() {
        val manual = "OPERATING CONDITIONS\nOperate the unit between 5–45 °C inclusive.\n".toByteArray()
        val card = "Warranty: 36 calendar months after purchase\nPurchase date: 15 January 2024\n".toByteArray()
        val e = AnswerEngine(lib("Staff.docx" to staff, "Manual.txt" to manual, "Warranty.txt" to card), { today })
        e.ask("When was Ravi born?")
        assertEquals("His employee ID is EMP-00281.", e.ask("What's his ID?").display)
        assertTrue(e.ask("Can I use it at 40 °C?").display.startsWith("Yes,"))
        assertEquals("15 January 2027", e.ask("When does the warranty expire?").rawValue)
        val m2 = "PUMP P-200 MANUAL\n\nSerial number: AB-00924\n\nMAINTENANCE\nClean the inlet filter every 3 months. Replace the seal kit once a year.\n".toByteArray()
        val e2 = AnswerEngine(lib("Pump-Manual.txt" to m2), { today })
        assertTrue("every 3 months" in e2.ask("How often should I clean the inlet filter?").display)
    }

    @Test fun `ambiguous numeric date asks instead of guessing`() {
        val doc = "ANITA DESAI\nDate of birth: 03/04/1995\nDate of joining: 25/06/2019\n".toByteArray()
        val e = AnswerEngine(lib("Records.txt" to doc), { today })
        val a = e.ask("How old is Anita?")
        assertEquals(Outcome.CLARIFICATION, a.outcome)
        assertEquals(listOf("3 April 1995", "4 March 1995"), a.options)
        // 25/06/2019 can only be day-first, so tenure is calculated.
        assertEquals("As of 5 December 2026, Anita has completed 7 years of service.", e.ask("How long has Anita worked here?").display)
    }

    @Test fun `averages with an inexact denominator are refused`() {
        val e = AnswerEngine(lib("Staff.docx" to staff), { today })
        e.ask("What is Ravi's annual leave?")
        val a = e.ask("What's that per week on average?")
        assertEquals(Outcome.MISSING, a.outcome)
        assertTrue("without a stated rule" in a.display, a.display)
    }

    @Test fun `pasted shop notice`() {
        val notice = "SHOP NOTICE\nOpening hours: 9 AM to 8 PM\nWeekly holiday: Tuesday\nRefund window: 7 days from the bill date\n".toByteArray()
        val e = AnswerEngine(lib("Shop-Notice.txt" to notice), { today })
        assertEquals("Tuesday", e.ask("What is the weekly holiday?").rawValue)
        // The user named no subject, so the answer doesn't put the document heading in the subject's place.
        assertEquals("The refund window is 7 days from the bill date.", e.ask("What is the refund window?").display)
        assertEquals("9 AM to 8 PM", e.ask("What are the opening hours?").rawValue)
    }

    @Test fun `library change resets context`() {
        val l = lib("Staff.docx" to staff)
        val e = AnswerEngine(l, { today })
        e.ask("When was Ravi born?")
        l.add(Importer.extract("Other.txt", "Hello world notes".toByteArray(), null))
        assertEquals(Outcome.CLARIFICATION, e.ask("How old is he?").outcome)
    }
}

class ImportAndQuotaTest {
    @Test fun `quota rejects 21st document and one byte overflow`() {
        val l = Library("m", InMemoryStore())
        repeat(Quota.MAX_DOCUMENTS) { i -> assertIs<CommitResult.Committed>(l.add(TxtExtractor.extract("d$i.txt", "doc $i".toByteArray()))) }
        val r = l.add(TxtExtractor.extract("x.txt", "one more".toByteArray()))
        assertIs<CommitResult.Rejected>(r)

        val big = Library("b", InMemoryStore())
        val line = "a".repeat(999) + "\n\n"
        val nearlyFull = line.repeat(10_000) // 9,990,000 bytes of extracted text
        assertIs<CommitResult.Committed>(big.add(TxtExtractor.extract("big.txt", nearlyFull.toByteArray())))
        val remaining = Quota.MAX_TEXT_BYTES - big.textBytes
        assertIs<CommitResult.Committed>(big.add(TxtExtractor.extract("fits.txt", "b".repeat(remaining.toInt()).toByteArray())))
        assertEquals(Quota.MAX_TEXT_BYTES, big.textBytes)
        assertIs<CommitResult.Rejected>(big.add(TxtExtractor.extract("over.txt", "c".toByteArray())))
    }

    @Test fun `failed replacement keeps previous revision`() {
        val failing = object : LibraryStore by InMemoryStore() {
            var fail = false
            override fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?) { if (fail) error("disk full") }
        }
        val l = Library("p", failing)
        val first = (l.add(TxtExtractor.extract("a.txt", "Warranty: 24 months".toByteArray())) as CommitResult.Committed).revision
        failing.fail = true
        assertIs<CommitResult.Rejected>(l.replace(first.docId, TxtExtractor.extract("a.txt", "Warranty: 36 months".toByteArray())))
        assertEquals(1, l.find(first.docId)!!.revision)
        assertEquals("24 months", l.index.fields.single().value)
    }

    @Test fun `txt encodings`() {
        assertEquals("héllo", TxtExtractor.decode("héllo".toByteArray(Charsets.UTF_8)))
        assertEquals("héllo", TxtExtractor.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "héllo".toByteArray(Charsets.UTF_16LE)))
        val e = assertFailsWith<ImportException> { TxtExtractor.decode(byteArrayOf(0x68, 0xE9.toByte(), 0x6C)) }
        assertTrue("UTF-8" in e.reason)
    }

    @Test fun `docx paragraphs headings and cells`() {
        val blocks = DocxExtractor.extract("t.docx", docx("Heading1" to "Ravi Kumar", null to "A & B", tableRows = listOf(listOf("x", "y")))).blocks
        assertEquals(BlockKind.HEADING, blocks[0].kind)
        assertEquals("A & B", blocks[1].text)
        assertEquals(BlockKind.CELL, blocks[2].kind)
    }

    @Test fun `bad files give specific reasons`() {
        assertTrue("password" in assertFailsWith<ImportException> { Importer.extract("x.docx", byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0, 0), null) }.reason)
        assertTrue("corrupt" in assertFailsWith<ImportException> { Importer.extract("x.pdf", "hello".toByteArray(), null) }.reason)
        assertTrue("Unsupported" in assertFailsWith<ImportException> { Importer.extract("x.bin", byteArrayOf(1, 0, 2, 0), null) }.reason)
    }

    @Test fun `pdf skipped pages are marked`() {
        val d = PdfPages.build("m.pdf", listOf("Serial number: AB-00924\nThis page has text.", "   ", "Warranty: 24 months for all parts"))
        assertEquals(listOf(2), d.notes.skippedPages)
        assertEquals(3, d.blocks.last().locator.page)
        val l = Library("p", InMemoryStore()).also { it.add(d) }
        val a = AnswerEngine(l).ask("What is the voltage?")
        assertTrue("had no readable text" in a.display, a.display)
    }

    @Test fun `spoken conflict leaves out line notes and sources`() {
        val r = AnswerRecord(
            Outcome.CONFLICTING,
            "Your documents don't agree on this. In “Shop Notice” (line 4), it's 7 days and in “Old Shop Notice” (line 2), it's 14 days.",
            "Your documents don't agree on this. In “Shop Notice” (line 4), it's 7 days and in “Old Shop Notice” (line 2), it's 14 days.",
        )
        assertEquals("Your documents don't agree on this. In \"Shop Notice\", it's 7 days and in \"Old Shop Notice\", it's 14 days.", r.spokenText())
    }
}
