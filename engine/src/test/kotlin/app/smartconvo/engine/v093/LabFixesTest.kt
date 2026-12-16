package app.smartconvo.engine.v093

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerChecks
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Lab regression tests: one per mistake record (DC-xxx). Each failed on 0.9.2. */
class LabFixesTest {
    private fun p(i: Int, text: String) = Block(i, BlockKind.PARAGRAPH, text, SourceLocator(page = 1, paragraph = i))

    private fun claim(text: String, value: String): Pair<AnswerRecord, LibraryIndex> {
        val lib = Library("t", InMemoryStore()).also { it.add(ExtractedDocument("Bill.pdf", DocFormat.PDF, listOf(p(0, text)), pageCount = 1)) }
        val d = lib.documents.single(); val b = d.blocks[0]
        val a = AnswerRecord(Outcome.ANSWERED, "It is $value.", "", rawValue = value,
            citations = listOf(Citation(d.docId, d.revision, d.name, 0, b.locator, 0, b.text.length, b.text)))
        return a to LibraryIndex(lib.documents)
    }

    @Test fun `DC-001 500 is not accepted when the source says 1500`() {
        val (a, idx) = claim("Lab Fee: Rs. 1,500", "500")
        assertEquals(Outcome.MISSING, AnswerChecks.apply("What is the lab fee?", a, idx).outcome)
    }

    @Test fun `DC-001 75 is not accepted when the source says 90`() {
        val (a, idx) = claim("Notice period: 90 days", "75 days")
        assertEquals(Outcome.MISSING, AnswerChecks.apply("How many days is the notice period?", a, idx).outcome)
    }

    @Test fun `DC-001 the right value still passes, with Indian grouping`() {
        val (a, idx) = claim("Sanctioned Loan Amount: Rs. 45,00,000", "45,00,000")
        assertEquals(Outcome.ANSWERED, AnswerChecks.apply("What is the loan amount?", a, idx).outcome)
    }

    private fun lib(vararg docs: Pair<String, String>): Pair<Library, Map<String, String>> {
        val l = Library("t", InMemoryStore())
        val ids = docs.associate { (n, t) -> n to (l.add(Importer.extract(n, t.toByteArray(), null)) as CommitResult.Committed).revision.docId }
        return l to ids
    }

    @Test fun `DC-002 another document's words do not change a misspelled question`() {
        val a = "Monthly Rent: Rs. 32,000\nSecurity Deposit: Rs. 1,60,000\n"
        val b = "Deposits\nRecurring deposits mature in 12 months.\nDeposits are insured. Deposits grow. Deposits.\n"
        val (l1, i1) = lib("Lease.txt" to a)
        val (l2, i2) = lib("Lease.txt" to a, "Bank.txt" to b)
        val e1 = AnswerEngine(l1, { LocalDate.of(2026, 12, 14) }).also { it.setScope(setOf(i1.getValue("Lease.txt"))) }
        val e2 = AnswerEngine(l2, { LocalDate.of(2026, 12, 14) }).also { it.setScope(setOf(i2.getValue("Lease.txt"))) }
        val q = "how much is the securty deposite"
        val r1 = e1.ask(q); val r2 = e2.ask(q)
        assertEquals(r1.outcome, r2.outcome); assertEquals(r1.display, r2.display)
    }

    @Test fun `DC-005 a failed retry leaves the person in focus`() {
        val t = "Employee Name: Suresh Rajan\nNet Pay: 92,360\nRent Allowance: 24,800\n\nEmployee Name: Kiran Suresh\nNet Pay: 41,440\nRent Allowance: 11,200\n"
        val (l, ids) = lib("Payslips.txt" to t)
        val e = AnswerEngine(l, { LocalDate.of(2026, 12, 14) }).also { it.setScope(setOf(ids.getValue("Payslips.txt"))) }
        e.ask("What is Kiran Suresh's net pay?")
        e.ask("What is Suresh Rajan's passprt numbr?") // nothing to find; retries must not move the focus
        val focus = e.state.entity?.name
        val r = e.ask("What is Suresh Rajan's rent allowance?")
        assertTrue("24,800" in r.display || "24800" in r.display, r.display + " focus=" + focus)
    }

    @Test fun `DC-009 Rs dot does not end a sentence`() {
        val s = Text.sentences("Maternity is covered after 24 months, up to Rs. 40,000. Claims go to the desk.")
        assertEquals(2, s.size)
    }
}
