package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Table and transaction questions on the made-up look-alike documents in testdata/lookalike (real documents
 * never go in the repository). Every value must come from the asked row and column.
 */
class LookalikeTablesTest {
    @Test fun `table questions on look-alike documents`() {
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/lookalike") }.first { it.isDirectory }
        val files = dir.listFiles { f -> f.extension == "pdf" }!!.sortedBy { it.name }.map { it.name to it.readBytes() }
        val library = ConversationSuite.libraryOf(files, layout = true)
        val engine = AnswerEngine(library, { LocalDate.of(2026, 12, 11) })
        val results = ConversationSuite.run(engine, ConversationSuite.parse(File(dir, "questions.tsv").readText()))
        ConversationSuite.report("look-alike tables", results)
        assertEquals(emptyList(), results.filter { !it.pass }.map { "${it.q.question} -> ${it.answer}" })
    }

    /** Known gaps: reported so progress shows, never failing the build. */
    @Test fun `known gaps on look-alike documents`() {
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/lookalike") }.first { it.isDirectory }
        val files = dir.listFiles { f -> f.extension == "pdf" }!!.sortedBy { it.name }.map { it.name to it.readBytes() }
        val engine = AnswerEngine(ConversationSuite.libraryOf(files, layout = true), { LocalDate.of(2026, 12, 11) })
        ConversationSuite.report("look-alike known gaps", ConversationSuite.run(engine, ConversationSuite.parse(File(dir, "known-gaps.tsv").readText())))
    }

    /**
     * Each fact asked many ways (testdata/lookalike/paraphrases.tsv). Reports the pass rate and fails on any
     * confidently wrong answer; the pass rate itself is a target to climb, checked with a floor.
     */
    @Test fun `paraphrases on look-alike documents`() {
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/lookalike") }.first { it.isDirectory }
        val files = dir.listFiles { f -> f.extension == "pdf" }!!.sortedBy { it.name }.map { it.name to it.readBytes() }
        val engine = AnswerEngine(ConversationSuite.libraryOf(files, layout = true), { LocalDate.of(2026, 12, 11) })
        val results = ConversationSuite.run(engine, ConversationSuite.parse(File(dir, "paraphrases.tsv").readText()))
        ConversationSuite.report("paraphrases", results)
        val passed = results.count { it.pass }
        println("PARAPHRASES ${passed}/${results.size}")
        for (r in results.filter { !it.pass }) println("PFAIL | ${r.q.question} | ${r.answer.replace('\n', ' ')} [${r.route}]")
        assert(passed * 100 >= results.size * PARAPHRASE_FLOOR) { "paraphrase pass rate fell below $PARAPHRASE_FLOOR%: $passed/${results.size}" }
    }

    private companion object { const val PARAPHRASE_FLOOR = 95 }
}
