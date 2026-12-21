package app.smartconvo.engine.table

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** A made-up sheet: preparing it at upload changes when the work is done, never the answer. */
class BigTableTest {
    private val cities = listOf("Mumbai", "Pune", "New Delhi", "Chennai")
    private val csv = buildString {
        appendLine("Order ID,Customer,City,Amount")
        for (i in 1..400) appendLine("OR${1000 + i},Customer ${'A' + i % 26}${'a' + i % 7},${cities[i % 4]},${i * 10}")
    }.toByteArray()

    private val questions = listOf(
        "how many orders in Pune", "total amount in New Delhi", "what is the average amount", "what is the amount for order OR1123",
        "who is the customer for OR1300", "which city has the highest total amount", "how many rows have amount above 3900", "what is the refund policy",
    )

    private fun engine() = AnswerEngine(ConversationSuite.libraryOf(listOf("orders.csv" to csv)), { LocalDate.of(2026, 12, 21) })

    private fun AnswerEngine.all() = questions.map { newConversation(); ask(it).display }

    @Test fun `a prepared document gives the same answers`() {
        assertEquals(engine().all(), engine().also { it.prepare() }.all())
    }

    @Test fun `a question asked while the document is being prepared gets the whole answer`() {
        val expected = engine().all()
        val e = engine()
        val preparing = thread { e.prepare() }
        assertEquals(expected, e.all())
        preparing.join()
    }

    @Test fun `a total counts every row but spells out only the first ones`() {
        val e = engine()
        val text = e.ask("total amount in New Delhi").display
        // Rows 2, 6, … 398: 100 rows adding up to 200,000.
        assertContains(text.replace(",", ""), "200000")
        assertContains(text, "and 50 more")
    }

    private val auction = buildString {
        appendLine("Player,Team,Year,Origin,Fee")
        for (i in 0 until 24) appendLine("Player${'A' + i},${if (i % 2 == 0) "Mumbai Indians" else "Pune Warriors"},${2015 + i % 3},${if (i % 4 < 2) "Indian" else "Overseas"},${(i + 1) * 100}")
    }.toByteArray()

    private fun askAuction(q: String) = AnswerEngine(ConversationSuite.libraryOf(listOf("auction.csv" to auction)), { LocalDate.of(2026, 12, 21) }).ask(q).display.replace(",", "")

    @Test fun `a total over a name many rows share is never one row's figure`() {
        // Rows 1, 3, … 23 → 100 + 300 + … + 2300.
        assertContains(askAuction("total fee for Mumbai Indians"), "14400")
    }

    @Test fun `a name inside a longer name is not a second condition`() {
        assertEquals(setOf("Mumbai Indians"), PhraseIndex.outermost(app.smartconvo.engine.index.Text.tokens("fee for Mumbai Indians"), listOf("Mumbai Indians", "Indian", "Mumbai")))
        assertEquals(setOf("Mumbai Indians", "Indian"), PhraseIndex.outermost(app.smartconvo.engine.index.Text.tokens("Indian players in Mumbai Indians"), listOf("Mumbai Indians", "Indian")))
    }

    @Test fun `a total for a year counts that year's rows only`() {
        // Mumbai Indians in 2015: rows 1, 7, 13, 19 → 100 + 700 + 1300 + 1900.
        assertContains(askAuction("total fee paid by Mumbai Indians in 2015"), "4000")
        assertContains(askAuction("how many Overseas players in 2016"), "4 rows")
    }

    @Test fun `volume means the volume column, not the average daily volume`() {
        val csv = "Month,Volume (in Mn.),Avg. Daily Volume (in Mn.)\nJanuary,410.5,1.9\nFebruary,612.0,2.4\nMarch,598.2,2.9\n".toByteArray()
        val e = AnswerEngine(ConversationSuite.libraryOf(listOf("months.csv" to csv)), { LocalDate.of(2026, 12, 21) })
        assertContains(e.ask("Which month had the highest volume?").display, "February")
        assertContains(e.ask("Which month had the highest average daily volume?").display, "March")
    }

    @Test fun `names are found only as whole words, in the sheet's order`() {
        val names = PhraseIndex(listOf("New Delhi", "Delhi", "Pune", "Navi Mumbai"))
        assertEquals(listOf("New Delhi", "Delhi"), names.inside(listOf("sales", "in", "new", "delhi")))
        assertEquals(emptyList(), names.inside(listOf("mumbai", "punekar")))
        assertEquals(listOf("Navi Mumbai"), names.madeOf(setOf("mumbai", "navi", "delhi")))
    }
}
