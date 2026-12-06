package app.smartconvo.engine

import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Whole-document questions from a real phone session with a 17-slide pitch deck.
 * The fixture is PDFBox 2.0.27 page text with sortByPosition, as the app extracts it.
 */
class DocumentQuestionsTest {
    private val name = "Forest Café & Co-Working — Pitch Deck-no speaker notes roof updated.pdf"
    private val pages = (1..17).map { javaClass.getResource("/deck/page$it.txt")!!.readText() }

    private fun engine(): AnswerEngine {
        val l = Library("personal", InMemoryStore())
        assertIs<CommitResult.Committed>(l.add(PdfPages.build(name, pages)))
        return AnswerEngine(l, today = { LocalDate.of(2026, 12, 6) })
    }

    private fun assertHas(answer: String, vararg parts: String) =
        parts.forEach { assertTrue(answer.contains(it), "expected “$it” in: $answer") }

    private fun AnswerEngine.say(q: String) = ask(q).display

    private fun assertNoFakeField(answer: String) =
        assertFalse(Regex("couldn't find (a|an) (doe|free|anything|that)\\b").containsMatchIn(answer), answer)

    @Test fun `what is this about and what do you know give the overview`() {
        for (q in listOf("what is this about?", "what do you know?", "can you tell me anything about the document?", "summarize this", "what is this?")) {
            val a = engine().ask(q)
            assertEquals(Outcome.ANSWERED, a.outcome, "$q -> ${a.display}")
            assertHas(a.display, "Forest Café & Co-Working", "Work, eat and gather in a forest garden")
            assertTrue(a.display.length < 450, a.display)
        }
    }

    @Test fun `who is this for`() {
        val a = engine().ask("who is this for")
        assertHas(a.display, "for Hyderabad’s builders")
        assertEquals(1, a.citations.single().locator.page)
    }

    @Test fun `what it does reads the solution slide`() {
        val e = engine()
        for (q in listOf("what it does", "what does it do?")) {
            val a = e.say(q)
            assertHas(a, "self-service café and co-working pavilion")
            assertNoFakeField(a)
        }
    }

    @Test fun `where it is`() {
        val e = engine()
        for (q in listOf("where it is", "where is it?")) assertHas(e.say(q), "Hyderabad")
    }

    @Test fun `is it free points at the prices`() {
        val a = engine().say("is it free?")
        assertHas(a, "doesn't describe", "free", "₹")
        assertNoFakeField(a)
    }

    @Test fun `ordinary questions answer with a short sentence`() {
        val e = engine()
        assertHas(e.say("when does it open?"), "Open in about 28 weeks")
        assertHas(e.say("what is the rent?"), "₹2.4 L/month rent")
        assertHas(e.say("who is the founder?"), "Abhi")
        assertHas(e.say("what are the risks?"), "Footfall below break-even")
        val missing = e.ask("what is the meaning of life")
        assertEquals(Outcome.MISSING, missing.outcome)
        assertHas(missing.display, "couldn't find an answer to that")
    }
}
