package app.smartconvo.engine

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.Part
import app.smartconvo.engine.qa.Role
import app.smartconvo.engine.suite.ConversationSuite
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatMessagesTest {
    @Test fun `each turn is a user message and an answer with typed parts`() {
        val lib = ConversationSuite.libraryOf(listOf("Invoice-Parties.pdf" to File("../testdata/lookalike/Invoice-Parties.pdf").readBytes()))
        val e = AnswerEngine(lib)
        e.ask("who is it billed to?")
        val m = e.messages()
        assertEquals(listOf(Role.USER, Role.ASSISTANT), m.map { it.role })
        val a = m[1]
        assertTrue(a.text.startsWith("Meera Kapoor"), a.text)
        assertTrue(a.parts.any { it is Part.Source } && a.parts.any { it is Part.Evidence }, a.parts.toString())
        assertTrue(a.sourceHint!!.contains("p. 1"), a.sourceHint)
        assertTrue("Invoice" !in a.spoken || a.spoken == a.text)
    }
}
