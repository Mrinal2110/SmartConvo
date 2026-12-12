package app.smartconvo.engine

import app.smartconvo.engine.structure.Corrections
import app.smartconvo.engine.structure.DocMap
import app.smartconvo.engine.suite.ConversationSuite
import java.io.File
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocMapTest {
    private fun doc(name: String) = ConversationSuite.libraryOf(listOf(name to File("../testdata/lookalike/$name").readBytes())).documents.single()

    @Test fun `invoice digest is built from checked facts`() {
        val d = DocMap.digest(doc("Invoice-Parties.pdf"))
        assertEquals(DocMap.Type.INVOICE, d.type)
        assertTrue(d.summary!!.startsWith("A tax invoice from Copperleaf Studio"), d.summary)
        assertTrue("41,300.00" in d.summary!!, d.summary)
        assertTrue(d.facts.filter { it.citation != null }.all { it.verified }, d.facts.toString())
        assertTrue(d.warnings.isEmpty(), d.warnings.toString()) // 35,000 + 6,300 = 41,300; items add up to 35,000
    }

    @Test fun `résumé digest names the current role`() {
        val d = DocMap.digest(doc("Resume-Brackets.pdf"), today = YearMonth.of(2026, 12))
        assertEquals(DocMap.Type.RESUME, d.type)
        assertTrue(d.summary!!.contains("Arjun Mehta") && d.summary!!.contains("Senior Data Analyst at Kestrel Retail"), d.summary)
    }

    @Test fun `corrections apply on top and can be undone`() {
        val invoice = doc("Invoice-Parties.pdf")
        val c = Corrections()
        c.correct(invoice.docId, "Total", "41,500.00")
        assertEquals("41,500.00", DocMap.digest(invoice, c).facts.first { it.label == "Total" }.value)
        val copy = Corrections().also { it.load(c.save()) }
        assertEquals(listOf("41,500.00"), copy.history(invoice.docId, "Total"))
        assertNull(c.undo(invoice.docId, "Total"))
        assertEquals("41,300.00", DocMap.digest(invoice, c).facts.first { it.label == "Total" }.value)
    }

    @Test fun `elements name what each block is`() {
        val d = doc("Invoice-Parties.pdf")
        val kinds = d.blocks.map { DocMap.element(it) }.toSet()
        assertTrue(DocMap.Element.TABLE_CELL in kinds && DocMap.Element.TITLE in kinds && DocMap.Element.FURNITURE in kinds, kinds.toString())
    }

    @Test fun `folder links use names read from records`() {
        val lib = ConversationSuite.libraryOf(listOf(
            "Invoice-Parties.pdf" to File("../testdata/lookalike/Invoice-Parties.pdf").readBytes(),
            "Note.txt" to "Reminder: Meera Kapoor will collect the logo files on Friday.".toByteArray(),
        ))
        val links = app.smartconvo.engine.library.FolderLinks.links(lib.documents)
        assertTrue(links.any { it.value.startsWith("Meera Kapoor") && it.docs.size == 2 }, links.toString())
    }
}
