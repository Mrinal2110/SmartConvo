package app.smartconvo.engine.plan

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanExecutorTest {
    private val text = """
        Hostel fees
        Issued by: Green Hall

        The room rent is 4,500 per month and the mess charge is 2,200 per month. A refundable deposit of 10,000 is paid once.
    """.trimIndent()

    private fun docs() = Library("t", InMemoryStore()).also { it.add(Importer.extract("fees.txt", text.toByteArray(), null)) as CommitResult.Committed }.documents

    private fun ask(q: String) = PlanExecutor.answer(q, docs())

    @Test fun `sum and difference are computed and cited`() {
        val s = ask("What is the sum of the room rent and the mess charge?")!!
        assertEquals(Outcome.ANSWERED, s.outcome); assertTrue(s.display.startsWith("6,700"), s.display); assertEquals(2, s.citations.size)
        assertTrue(ask("What is the room rent minus the mess charge?")!!.display.startsWith("2,300"))
    }

    @Test fun `comparisons and scaling`() {
        assertTrue(ask("Is the deposit greater than the room rent?")!!.display.startsWith("Yes"))
        assertTrue(ask("Is the mess charge greater than the room rent?")!!.display.startsWith("No"))
        assertTrue(ask("If the room rent is doubled, what is it?")!!.display.startsWith("9,000"))
        assertTrue(ask("Which is larger, the deposit or the room rent?")!!.display.contains("deposit (10,000) is larger"))
    }

    @Test fun `an operand that is missing or not a number never answers`() {
        assertNull(ask("What is the sum of the room rent and the laundry fee?"))
        assertNull(ask("What is the room rent?")) // not an operation: left to the normal readers
    }
}
