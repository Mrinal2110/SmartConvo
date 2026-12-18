package app.smartconvo.engine.eval

import app.smartconvo.engine.eval.AccuracyCheck.Stage
import app.smartconvo.engine.eval.AccuracyCheck.Verdict
import app.smartconvo.engine.suite.ConversationSuite
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccuracyCheckTest {
    private fun library() = ConversationSuite.libraryOf(listOf(
        "Leave-Policy.txt" to javaClass.getResource("/Leave-Policy.txt")!!.readBytes(),
        "Invoice-INV-2026-0417.docx" to javaClass.getResource("/Invoice-INV-2026-0417.docx")!!.readBytes(),
    ))

    private val today = { LocalDate.of(2026, 12, 11) }

    @Test fun `parses tab separated questions, notes, a header and pages`() {
        val (qs, skipped) = AccuracyCheck.parse(
            "document\tquestion\tphrase\tpage\n" +
                "# a note\n" +
                "Leave-Policy.txt\thow much sick leave is there?\tSick leave: 12 days\t\n" +
                "\twhat is the parking fee?\tNOT IN DOC\n" +
                "Scan.pdf\twhat is the fee?\tRs 500\tp. 2\n" +
                "only one column\n",
        )
        assertEquals(3, qs.size)
        assertEquals("Leave-Policy.txt", qs[0].document)
        assertNull(qs[0].page)
        assertTrue(qs[1].notInDoc)
        assertEquals(2, qs[2].page)
        assertEquals(1, skipped.size)
    }

    @Test fun `finds documents by exact name, name without extension, or its start`() {
        val docs = library().documents
        assertEquals(1, AccuracyCheck.documentsFor(docs, "leave-policy.txt").size)
        assertEquals(1, AccuracyCheck.documentsFor(docs, "Leave-Policy").size)
        assertEquals(1, AccuracyCheck.documentsFor(docs, "Invoice").size)
        assertEquals(2, AccuracyCheck.documentsFor(docs, "").size)
        assertTrue(AccuracyCheck.documentsFor(docs, "Bank letter").isEmpty())
    }

    @Test fun `scores right, wrong with the failing step, not in doc, and a missing document`() {
        val (qs, skipped) = AccuracyCheck.parse(
            "Leave-Policy.txt\thow many days of annual leave do I get?\tAnnual leave: 24 days\n" +
                // The answer cites the right line, but the expected phrase is not in the file: a wrong key shows as READING.
                "Leave-Policy.txt\thow many days of annual leave do I get?\tAnnual leave: 36 days\n" +
                "Leave-Policy.txt\twhat is the parking fee?\tNOT IN DOC\n" +
                "Bank letter.pdf\twhat is my balance?\t12,000\n",
        )
        val report = AccuracyCheck.run(library(), qs, skipped, today)
        val r = report.results
        assertEquals(Verdict.RIGHT, r[0].verdict, r[0].toString())
        assertNull(r[0].stage)
        assertEquals(Verdict.WRONG, r[1].verdict, r[1].toString())
        assertEquals(Stage.READING, r[1].stage)
        assertFalse(r[2].verdict == Verdict.WRONG, r[2].toString())
        assertEquals(Verdict.NOT_SURE, r[3].verdict)
        assertTrue(r[3].problem!!.contains("Bank letter.pdf"))
        assertEquals(1, report.wrong)
        assertFalse(report.passes)
        val md = report.markdown()
        assertTrue(md.contains("| Wrong | Reading the file |"), md)
        assertTrue(md.contains("Below the launch bar"), md)
    }

    @Test fun `launch bar needs nine in ten right and no wrong answers`() {
        fun report(right: Int, notSure: Int, wrong: Int): AccuracyCheck.Report {
            val q = AccuracyCheck.Question(1, "", "q", "p", null)
            val rs = List(right) { AccuracyCheck.Result(q, Verdict.RIGHT, null, "", "") } +
                List(notSure) { AccuracyCheck.Result(q, Verdict.NOT_SURE, Stage.PICKING, "", "") } +
                List(wrong) { AccuracyCheck.Result(q, Verdict.WRONG, Stage.PICKING, "", "") }
            return AccuracyCheck.Report(rs, emptyList())
        }
        assertTrue(report(45, 5, 0).passes)
        assertFalse(report(44, 6, 0).passes)
        assertFalse(report(49, 0, 1).passes)
    }

    @Test fun `an answer key from a publisher's reply is matched by figures or words`() {
        assertTrue(AccuracyCheck.agrees("A late fee of Rs 500 applies after the 5th", "Rs 500"))
        assertTrue(AccuracyCheck.agrees("Rs 500", "It is Rs 500 after the 5th."))
        assertFalse(AccuracyCheck.agrees("Rs 18,000", "It is Rs 500"))
        assertTrue(AccuracyCheck.agrees("Apply through the HR portal", "through the HR portal"))
        val (qs, _) = AccuracyCheck.parse(
            "Leave-Policy.txt\thow many days of annual leave do I get?\t=24 days a year\n" +
                "Leave-Policy.txt\thow many days of annual leave do I get?\t=30 days\n",
        )
        val r = AccuracyCheck.run(library(), qs, emptyList(), today).results
        assertEquals(Verdict.RIGHT, r[0].verdict, r[0].toString())
        assertEquals(Verdict.WRONG, r[1].verdict, r[1].toString())
        assertEquals(Stage.READING, r[1].stage)
    }
}
