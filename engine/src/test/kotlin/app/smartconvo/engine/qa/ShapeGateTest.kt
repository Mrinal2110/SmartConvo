package app.smartconvo.engine.qa

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The off-field check: a label worded differently from the question passes, a label about something else does not. */
class ShapeGateTest {
    @Test fun `the same thing in other words passes`() {
        assertNull(ShapeGate.offField("HRA", "House Rent Allowance"))
        assertNull(ShapeGate.offField("pf deduction", "Provident Fund"))
        assertNull(ShapeGate.offField("how much do I owe", "Total due"))
        assertNull(ShapeGate.offField("amount payable", "Total"))
        assertNull(ShapeGate.offField("whats the totl due", "Total due"))
    }

    @Test fun `another field is still refused`() {
        assertNotNull(ShapeGate.offField("What is the total amount payable?", "Delivery Terms"))
        assertNotNull(ShapeGate.offField("Whose account is this?", "Statement Period"))
        assertNotNull(ShapeGate.offField("When did the buyer accept the goods?", "Date"))
        assertNotNull(ShapeGate.offField("How much demurrage is payable?", "Total"))
        assertNotNull(ShapeGate.offField("What is the HRA?", "Provident Fund"))
    }
}
