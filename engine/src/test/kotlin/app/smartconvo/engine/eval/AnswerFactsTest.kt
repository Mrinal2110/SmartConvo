package app.smartconvo.engine.eval

import app.smartconvo.engine.AnswerCheck
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnswerFactsTest {
    @Test fun `steps are fixed words`() {
        assertEquals("field_or_prose", AnswerFacts.step("recovered:field-or-prose"))
        assertEquals("doc", AnswerFacts.step("doc-invoice"))
        assertEquals("none", AnswerFacts.step(""))
        assertEquals("other", AnswerFacts.step("something-new"))
    }

    @Test fun `facts of an answer`() {
        val a = AnswerRecord(Outcome.ANSWERED, "x", "x", confidence = Confidence.UNSURE, checks = listOf(AnswerCheck("type", false)))
        assertEquals(mapOf("step" to "table", "recovered" to "yes", "confidence" to "unsure", "check" to "failed"),
            AnswerFacts.of(a, "recovered:table"))
        val m = AnswerRecord(Outcome.MISSING, "no", "no")
        assertEquals("none", AnswerFacts.of(m, "")["confidence"])
    }

    @Test fun `every step the engine takes on the test documents is a listed one`() {
        val docs = listOf("Leave-Policy.txt", "Invoice-INV-2026-0417.docx", "Arvind-Resume.pdf")
        val e = AnswerEngine(ConversationSuite.libraryOf(docs.map { it to File("../testdata/$it").readBytes() }))
        for (q in listOf("How many days of annual leave do I get?", "What is the total on the invoice?",
                "where did arvind work in 2020", "tell me about arvind", "what is the GST?")) {
            e.ask(q)
            assertTrue(AnswerFacts.step(e.lastRoute) != "other", "$q -> ${e.lastRoute}")
        }
    }
}
