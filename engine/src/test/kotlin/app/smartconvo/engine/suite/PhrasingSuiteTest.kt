package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * testdata/phrasing.tsv: the sample facts asked casually, tersely, in capitals, with typos, politely
 * and in Hinglish. Keyword search only (the weakest phone), so routing itself must cope.
 */
class PhrasingSuiteTest {
    @Test fun `free-form phrasing`() {
        val tsv = PhrasingSuiteTest::class.java.getResource("/phrasing.tsv")!!.readText()
        val results = ConversationSuite.run(AnswerEngine(ConversationSuite.library(), { LocalDate.of(2026, 12, 6) }), ConversationSuite.parse(tsv))
        ConversationSuite.report("phrasing", results)
        val known = setOf<String>()
        assertEquals(emptyList(), results.filter { !it.pass && it.q.question !in known }.map { "${it.q.question} -> ${it.answer} [${it.route}]" })
    }
}
