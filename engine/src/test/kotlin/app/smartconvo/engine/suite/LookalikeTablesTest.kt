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
}
