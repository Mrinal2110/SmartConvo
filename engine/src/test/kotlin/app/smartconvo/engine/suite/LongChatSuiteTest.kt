package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * testdata/long-chats.tsv: whole conversations, not single questions. Small talk must not break the
 * thread: after a greeting, an opinion question or a rude line, follow-ups still refer to the earlier topic.
 */
class LongChatSuiteTest {
    @Test fun `long natural chats`() {
        val tsv = LongChatSuiteTest::class.java.getResource("/long-chats.tsv")!!.readText()
        val results = ConversationSuite.run(AnswerEngine(ConversationSuite.library(), { LocalDate.of(2026, 12, 12) }), ConversationSuite.parse(tsv))
        ConversationSuite.report("long chats", results)
        assertEquals(emptyList(), results.filter { !it.pass }.map { "${it.q.conversation}: ${it.q.question} -> ${it.answer} [${it.route}]" })
    }
}
