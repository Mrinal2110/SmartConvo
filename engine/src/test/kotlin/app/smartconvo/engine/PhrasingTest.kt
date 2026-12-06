package app.smartconvo.engine

import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.Phrasing
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Slide and table text is turned into short sentences instead of being pasted (pitch-deck screenshots). */
class PhrasingTest {
    private val deck by lazy {
        val l = Library("personal", InMemoryStore())
        l.add(PdfPages.build("Forest-Cafe-Pitch-Deck.pdf", (1..17).map { javaClass.getResource("/deck/page$it.txt")!!.readText() }))
        AnswerEngine(l, { LocalDate.of(2026, 12, 6) })
    }

    private fun say(q: String) = deck.ask(q).display

    private fun assertBuilt(answer: String) {
        assertFalse(Regex("\\[|]|__|·|\\|").containsMatchIn(answer), "raw slide text or placeholders in: $answer")
    }

    @Test fun `prices are answered in a sentence`() {
        assertEquals("A day pass is ₹500.", say("how much is a day pass?"))
        assertEquals("The monthly hot desk is ₹6,500.", say("how much is the monthly hot desk?"))
    }

    @Test fun `counts, people and yes-no answers are sentences`() {
        assertEquals("The café has about 110 seats.", say("how many seats does the café have?"))
        assertEquals("Yes, there's parking for 6 cars and 30 bikes.", say("is there parking?"))
        assertEquals("The founder is Abhi.", say("who is the founder?"))
    }

    @Test fun `no slide fragments or template placeholders`() {
        for (q in listOf("when will it open?", "who is the founder?", "where is it?", "who is it for?", "is it free?", "explain the pricing in simple words")) {
            val a = say(q)
            assertBuilt(a)
            println("$q -> $a")
        }
        val pricing = say("explain the pricing in simple words")
        assertTrue("Co-working day pass: ₹500 (seat, Wi-Fi, coffee and a snack)" in pricing, pricing)
        assertFalse("Product Price" in pricing, pricing)
        assertTrue(say("is it free?").startsWith("No, it isn't free. Prices start at ₹"))
    }

    @Test fun `a slide row answering when becomes a sentence`() {
        val row = "₹2 Cr to open site one Structure Offer Opens [Equity / debt / landowner [__% for ₹__] ~28 weeks after funding revenue share]"
        val answer = Phrasing.answerIn("when will it open?", row)
        assertEquals("~28 weeks after funding", answer)
        assertEquals("It opens in about 28 weeks after funding.", Phrasing.sentence("when will it open?", answer!!))
    }

    @Test fun `placeholders are cleaned`() {
        assertEquals("Abhi · Founder, Business Guild", Phrasing.clean("Abhi · Founder, Business Guild · [email] · [phone]"))
        assertEquals("Equity / debt / landowner revenue share", Phrasing.clean("Equity / debt / landowner [__% for ₹__] revenue share"))
    }

    @Test fun `sentences built from model answers`() {
        assertEquals("It opens in about 28 weeks.", Phrasing.sentence("when will it open?", "~28 weeks"))
        assertEquals("It opens in about 28 weeks after funding.", Phrasing.sentence("When will it open?", "about 28 weeks after funding"))
        assertEquals("The evening events run from 5 to 10 pm.", Phrasing.sentence("what time do the evening events run?", "5 to 10 pm"))
        assertEquals("The founder is Abhi.", Phrasing.sentence("who is the founder?", "Abhi"))
    }

    @Test fun `the repeat check catches an answer followed by the same quote`() {
        val suite = app.smartconvo.engine.suite.ConversationSuite
        assertTrue(suite.repeatsItself("Parking 6 cars. “Parking 6 cars, 30 bikes for guests”"))
        assertTrue(suite.repeatsItself("Employees get 24 days of leave. “Employees get 24 days of leave.”"))
        assertFalse(suite.repeatsItself("Yes, there's parking for 6 cars and 30 bikes."))
    }

    @Test fun `deck answers never repeat themselves`() {
        val suite = app.smartconvo.engine.suite.ConversationSuite
        for (q in listOf("how much is a day pass?", "is there parking?", "who is it for?", "where is it?", "when will it open?", "is it true that the day pass costs ₹500?")) {
            val a = say(q)
            assertFalse(suite.repeatsItself(a), "$q -> $a")
        }
    }
}
