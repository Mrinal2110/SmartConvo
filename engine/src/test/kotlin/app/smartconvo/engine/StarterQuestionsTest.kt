package app.smartconvo.engine

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The starter questions the app offers before the first question (app Suggestions in TalkScreen.kt). Each must get
 * the right answer on a sample of its kind of paper; change both places together.
 */
class StarterQuestionsTest {
    private val statement = """HDFC Bank Account Statement
Account: Savings XX4821
Statement period: 01 Nov 2026 to 30 Nov 2026
Opening balance: Rs 52,340.00

Date,Description,Debit,Credit,Balance
01/11/2026,Salary credit,,85000.00,137340.00
03/11/2026,Rent transfer,25000.00,,112340.00
15/11/2026,Credit card payment,38500.00,,71700.00
28/11/2026,Interest credit,,210.00,67590.00

Closing balance: Rs 67,590.00
"""
    private val lib = Library("personal", InMemoryStore()).apply {
        add(Importer.extract("Bank-Statement-Nov.txt", statement.toByteArray(), null))
        for (f in listOf("payslip/Payslip-Nov-2026.txt", "stress/Invoice-Plain.txt", "stress/Lease-Clauses.txt")) {
            val b = File("../testdata", f); add(Importer.extract(b.name, b.readBytes(), null))
        }
    }

    private fun check(docName: String?, question: String, expected: String) {
        val engine = AnswerEngine(lib)
        docName?.let { n -> engine.setScope(setOf(lib.documents.first { it.name.startsWith(n) }.docId)) }
        val a = engine.ask(question)
        assertEquals(Outcome.ANSWERED, a.outcome, "$question -> ${a.display}")
        assertTrue(expected in a.display, "$question -> ${a.display}")
    }

    @Test fun home() {
        check(null, "What was my closing balance?", "67,590")
        check(null, "What's my net pay?", "58,850")
        check(null, "What's the total on my invoice?", "4,925.76")
        check(null, "Which files mention rent?", "Lease")
    }

    @Test fun statement() {
        check("Bank", "What is this about?", "Statement")
        check("Bank", "What was the opening balance?", "52,340")
        check("Bank", "What was the closing balance?", "67,590")
    }

    @Test fun invoice() {
        check("Invoice", "Who is it from?", "Marigold Traders")
        check("Invoice", "What is the total?", "4,925.76")
        check("Invoice", "When is it due?", "28/03/2026")
    }

    @Test fun payslip() {
        check("Payslip", "What is the net pay?", "58,850")
        check("Payslip", "Who is it for?", "Kavya Reddy")
        check("Payslip", "What is this about?", "ACME")
    }

    @Test fun stack() {
        val engine = AnswerEngine(lib).apply { setScope(lib.documents.take(3).map { it.docId }.toSet()) }
        assertTrue("3 documents" in engine.ask("Which files are in this stack?").display)
        assertTrue("Payslip" in engine.ask("Summarize these files").display)
    }
}
