package app.smartconvo.engine

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * "What's Arvind's email?" with a résumé and an HR policy in the library: the answer is the person's own
 * address only. The policy's "contact HR at hr@..." belongs to HR, not to Arvind.
 */
class PersonEmailTest {
    private fun engine() = AnswerEngine(ConversationSuite.libraryOf(listOf(
        "Leave-Policy.txt" to File("../testdata/Leave-Policy.txt").readBytes(),
        "Arvind-Resume.pdf" to File("../testdata/Mrinal-Resume.pdf").readBytes(),
    )))

    @Test fun `a named person's email comes from their own document only`() {
        val a = engine().ask("What's Arvind's email?")
        assertFalse("hr@acme.example" in a.display, a.display)
        assertEquals("name@example.com.", a.display)
    }

    @Test fun `asking for HR's email still finds HR's address`() {
        val a = engine().ask("What is the HR email?")
        assertTrue("hr@acme.example" in a.display, a.display)
        assertFalse("name@example.com" in a.display, a.display)
    }
}
