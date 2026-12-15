package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The four checks every answer passes before it is shown. */
class AnswerChecksTest {
    private fun library(vararg blocks: Block, name: String = "Statement.pdf"): Library =
        Library("t", InMemoryStore()).also { it.add(ExtractedDocument(name, DocFormat.PDF, blocks.toList(), pageCount = 1)) }

    private fun p(i: Int, text: String) = Block(i, BlockKind.PARAGRAPH, text, SourceLocator(page = 1, paragraph = i))

    private fun cell(i: Int, row: Int, col: Int, text: String, header: String, role: String? = null) =
        Block(i, BlockKind.CELL, text, SourceLocator(page = 1, table = 0, row = row, column = col), header = header, role = role)

    private fun answer(lib: Library, text: String, block: Int, value: String): AnswerRecord {
        val d = lib.documents.single(); val b = d.blocks[block]
        val s = b.text.indexOf(value)
        return AnswerRecord(Outcome.ANSWERED, text, text, rawValue = value,
            citations = listOf(Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, s, s + value.length, b.text)))
    }

    @Test fun `a phone question answered with an account number is blocked`() {
        val lib = library(p(0, "Mandapaka Mrinal"), p(1, "ACCOUNT NUMBER: 917093260903"))
        val idx = LibraryIndex(lib.documents)
        val checked = AnswerChecks.apply("Phone number?", answer(lib, "917093260903.", 1, "917093260903"), idx)
        assertEquals(Outcome.MISSING, checked.outcome)
        assertEquals(false, checked.checks.first { it.name == AnswerChecks.TYPE }.passed)
    }

    @Test fun `a name question answered with a number is blocked`() {
        val lib = library(p(0, "ACCOUNT NUMBER: 917093260903"))
        val a = AnswerRecord(Outcome.ANSWERED, "The ACCOUNT NUMBER is 917093260903.", "", rawValue = "917093260903",
            citations = answer(lib, "x", 0, "917093260903").citations)
        assertEquals(Outcome.MISSING, AnswerChecks.apply("What is the account holder name?", a, LibraryIndex(lib.documents)).outcome)
    }

    @Test fun `a figure that is not in the cited text is blocked`() {
        val lib = library(p(0, "CLOSING BALANCE: Rs. 3,078.31"))
        val a = answer(lib, "Rs. 3,078.31", 0, "3,078.31").let { it.copy(rawValue = "3,708.31", display = "Rs. 3,708.31.") }
        val checked = AnswerChecks.apply("closing balance?", a, LibraryIndex(lib.documents))
        assertEquals(Outcome.MISSING, checked.outcome)
        assertEquals(false, checked.checks.first { it.name == AnswerChecks.EVIDENCE }.passed)
    }

    @Test fun `a right answer passes every check and is shown as sure`() {
        val lib = library(p(0, "Mandapaka Mrinal"), p(1, "7093260903 , mrinal.myindia@gmail.com"))
        val checked = AnswerChecks.apply("Phone number?", answer(lib, "7093260903.", 1, "7093260903"), LibraryIndex(lib.documents))
        assertEquals(Outcome.ANSWERED, checked.outcome)
        assertEquals(Confidence.SURE, checked.confidence)
        assertTrue(checked.checks.none { it.passed == false })
    }

    @Test fun `printed total that the rows don't add up to is shown as not sure`() {
        val h = listOf("Date", "Details", "Withdrawal", "Deposit", "Balance")
        var i = 2
        val rows = listOf(
            listOf("01 Nov 2023", "Opening", "", "", "10,000.00"),
            listOf("02 Nov 2023", "UPI/DR/Rapido", "500.00", "", "9,500.00"),
            listOf("05 Nov 2023", "UPI/DR/Swiggy", "4,500.00", "", "5,000.00"),
            listOf("09 Nov 2023", "Salary", "", "2,000.00", "7,000.00"),
        )
        val cells = h.mapIndexed { c, t -> cell(i++, 0, c, t, t, "HEADER") } +
            rows.flatMapIndexed { r, row -> row.mapIndexedNotNull { c, t -> if (t.isEmpty()) null else cell(i++, r + 1, c, t, h[c]) } }
        val lib = library(p(0, "Mandapaka Mrinal"), p(1, "TOTAL WITHDRAWAL: Rs. 4,500.00"), *cells.toTypedArray())
        val checked = AnswerChecks.apply("What is the total withdrawal?", answer(lib, "Rs. 4,500.00.", 1, "4,500.00"), LibraryIndex(lib.documents))
        assertEquals(Confidence.UNSURE, checked.confidence, checked.checks.toString())
        assertTrue("rows add up to ₹5,000.00" in checked.display, checked.display)
        assertTrue("Check page 1" in checked.display)
    }
}
