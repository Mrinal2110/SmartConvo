package app.smartconvo.engine.rephrase

import app.smartconvo.engine.rephrase.FactGuard.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FactGuardTest {
    private val q = "how much is a day pass?"
    private val answer = "₹500"
    private val src = listOf("₹500 Day pass. Includes Wi-Fi, filtered water and one coffee.")

    private fun check(out: String) = FactGuard.check(out, q, answer, src)
    private fun reason(out: String) = (check(out) as Verdict.Rejected).reason

    @Test fun `a faithful rewording passes`() {
        assertEquals(Verdict.Ok, check("A day pass costs ₹500, and it includes Wi-Fi, filtered water and one coffee."))
        assertEquals(Verdict.Ok, check("It's ₹500 for a day pass."))
        assertEquals(Verdict.Ok, check("A day pass is 500 rupees."))
    }

    @Test fun `numbers must come from the evidence and the answer's numbers must stay`() {
        assertEquals("new number 450", reason("A day pass costs ₹450."))
        assertEquals("dropped number 500", reason("A day pass includes Wi-Fi and one coffee."))
        assertEquals("new number 2", reason("A day pass costs ₹500 and includes two coffees."))
        assertEquals(Verdict.Ok, FactGuard.check("He trained 200 people on GA4.", "how many people did he train", "200", listOf("Trained 200+ people on GA4")))
        assertEquals(setOf("120000"), FactGuard.numbers("₹1,20,000"))
    }

    @Test fun `names, months and identifiers must come from the evidence`() {
        assertEquals("new name hyderabad", reason("A day pass in Hyderabad costs ₹500."))
        assertEquals(
            "new name priya",
            (FactGuard.check("Priya's annual leave is 24 days.", "what is Priya's leave", "24 days", listOf("Annual leave: 24 days", "Ravi's annual leave is 24 days.")) as Verdict.Rejected).reason,
        )
        assertEquals(
            "new name june",
            (FactGuard.check("He joined Google in June 2019.", "when did he join google", "Aug 2019", listOf("Google, Aug 2019 – Mar 2023")) as Verdict.Rejected).reason,
        )
    }

    @Test fun `spelled-out months and sentence openers are not new names`() {
        assertEquals(Verdict.Ok, FactGuard.check("He has worked at Nirmaan since July 2025.", "where does he work", "Nirmaan, since Jul 2025", listOf("Nirmaan Organization (USA), Jul 2025 – Present")))
        assertEquals(Verdict.Ok, FactGuard.check("If the item is damaged, report it within 24 hours.", "what if the item is damaged", "report damage within 24 hours", listOf("Damaged items: report damage within 24 hours of delivery.")))
    }

    @Test fun `negations cannot be added or dropped`() {
        assertEquals("adds a negation", reason("A day pass does not cost ₹500."))
        assertIs<Verdict.Rejected>(FactGuard.check("Yes, it is free for ₹0.", "is it free", "It isn't described as free.", listOf("It isn't described as free.")))
    }

    @Test fun `empty, long, multi-sentence and invented content fall back`() {
        assertEquals("empty", reason("  "))
        assertEquals("too long", reason("A day pass costs ₹500. ".repeat(20)))
        assertEquals("more than 3 sentences", reason("It is ₹500. It has Wi-Fi. It has water. It has coffee."))
        assertIs<Verdict.Rejected>(check("A day pass costs ₹500 and is fully refundable, transferable and discounted for students."))
    }
}
