package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.ModelFixture
import app.smartconvo.engine.semantic.QaFixture
import app.smartconvo.engine.semantic.SemanticIndex
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** testdata/questions.tsv over the four sample documents, with and without the on-device models. */
class ConversationSuiteTest {
    private val today = { LocalDate.of(2026, 12, 6) }

    /** The full stack every phone with 3 GB+ RAM runs: keyword + MiniLM search + MobileBERT answers. All must pass. */
    @Test fun `with MiniLM and MobileBERT`() {
        val library = ConversationSuite.library()
        val semantic = SemanticIndex(ModelFixture.require()).also { it.index(library.index) }
        val results = ConversationSuite.run(AnswerEngine(library, today, semantic = semantic, qa = QaFixture.requireActive()))
        ConversationSuite.report("with models", results)
        assertEquals(emptyList(), results.filter { !it.pass }.map { "${it.q.question} -> ${it.answer}" })
    }

    /**
     * Keyword search and sentence readers only (phones with 2 GB RAM or less). Known gaps are listed so a
     * new failure still breaks the build.
     */
    @Test fun `keyword only`() {
        val results = ConversationSuite.run(AnswerEngine(ConversationSuite.library(), today))
        ConversationSuite.report("keyword only", results)
        val known = setOf(
            "what time do the evening events run?", // the slide says "By evening, 5 to 10 pm": no word of the question but "evening"
        )
        assertEquals(emptyList(), results.filter { !it.pass && it.q.question !in known }.map { "${it.q.question} -> ${it.answer}" })
    }
}
