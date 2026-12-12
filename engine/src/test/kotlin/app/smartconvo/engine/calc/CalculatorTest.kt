package app.smartconvo.engine.calc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CalculatorTest {
    private fun shown(q: String) = Calculator.answer(q)?.display

    @Test fun `plain sums`() {
        assertEquals("30,000.", shown("what is 2,500 x 12"))
        assertEquals("8,100.", shown("18% of 45000"))
        assertEquals("500.", shown("calculate (1200 + 800) / 4"))
        assertEquals("15.", shown("10 plus 5"))
        assertEquals("1,024.", shown("2^10"))
        assertEquals("3.33.", shown("10 divided by 3"))
    }

    @Test fun `document questions are not sums`() {
        assertNull(Calculator.answer("what is the rent per month?"))
        assertNull(Calculator.answer("how much per week"))
        assertNull(Calculator.answer("what is clause 4(2)"))
        assertNull(Calculator.answer("call 98450-12345"))
        assertNull(Calculator.answer("what happened on 12/03/2024"))
    }

    @Test fun `divide by zero is explained`() {
        assertEquals(app.smartconvo.engine.Outcome.MISSING, Calculator.answer("5/0")?.outcome)
    }

    @Test fun durations() {
        assertEquals(55, Durations.parse("4 years and 7 months")?.totalMonths)
        assertEquals(60, Durations.parse("five years")?.totalMonths)
        assertEquals(240, Durations.parse("240 days")?.days)
    }
}
