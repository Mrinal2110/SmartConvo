package app.smartconvo.engine

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A scanned property brochure (made-up names): the contact line reads as
 * "NAME 9876501234 198765 43210" because OCR merges numbers and turns the "|"
 * separator into "1", and the site address sits under a "Site Address:" label
 * that reflow glued to the disclaimer.
 */
class BrochureTest {
    private fun engine() = AnswerEngine(
        ConversationSuite.libraryOf(listOf("Site-Brochure.pdf" to File("../testdata/brochure/Site-Brochure.pdf").readBytes()))
    )

    private fun ask(q: String): String = engine().ask(q).display

    @Test fun phoneQuestionsGiveBothNumbers() {
        for (q in listOf("Phone number?", "Mobile number?", "Contact details?", "Contect details?", "Who to contact?")) {
            val a = ask(q)
            assertTrue("9876501234" in a && "98765 43210" in a, "$q => $a")
            assertFalse("198765" in a, "$q kept the misread separator: $a")
        }
    }

    @Test fun locationGivesTheSiteNotTheOffice() {
        for (q in listOf("Location?", "Address?", "Where is the site?", "Site address?")) {
            val a = ask(q)
            assertTrue("Lakshmi Vihar" in a, "$q => $a")
            assertFalse(".." in a, "$q => $a")
        }
    }

    @Test fun officeAddressGivesTheOffice() {
        val a = ask("Office address?")
        assertFalse("Lakshmi Vihar" in a, a)
    }
}
