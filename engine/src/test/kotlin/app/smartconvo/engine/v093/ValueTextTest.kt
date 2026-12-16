package app.smartconvo.engine.v093

import app.smartconvo.engine.math.Numbers
import app.smartconvo.engine.math.ValueText
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ValueTextTest {
    private fun one(s: String) = ValueText.values(s).single()

    @Test fun `Indian money forms read as one amount`() {
        assertEquals(0, one("up to Rs. 40,000 per year").amount.compareTo(BigDecimal("40000")))
        assertEquals(0, one("₹1,50,000/-").amount.compareTo(BigDecimal("150000")))
        assertEquals(0, one("Rs 1.5 lakh").amount.compareTo(BigDecimal("150000")))
        assertEquals(0, one("INR 2 crore").amount.compareTo(BigDecimal("20000000")))
        assertEquals(0, one("45,00,000 rupees").amount.compareTo(BigDecimal("4500000")))
        assertEquals(ValueText.Kind.MONEY, one("Rs. 500").kind)
    }

    @Test fun `percent and plain numbers`() {
        assertEquals(ValueText.Kind.PERCENT, one("8.6% per annum").kind)
        assertEquals(0, one("12.50 percent").amount.compareTo(BigDecimal("12.5")))
        assertEquals(ValueText.Kind.NUMBER, one("372 units").kind)
    }

    @Test fun `support compares amounts, not characters`() {
        assertTrue(ValueText.supported("Rs. 1.5 lakh", "Deposit: Rs. 1,50,000"))
        assertFalse(ValueText.supported("Rs. 500", "Lab Fee: Rs. 1,500"))
        assertFalse(ValueText.supported("8.6%", "Interest: 6.8% a year"))
        assertTrue(ValueText.supported("2,287", "Total Amount Due: Rs. 2,287"))
    }

    @Test fun `Numbers reads Indian grouping as one number`() {
        assertEquals(0, Numbers.quantities("Deposit 1,60,000").single().amount.compareTo(BigDecimal("160000")))
    }
}
