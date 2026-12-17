package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.structure.Resume
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Stress suite on made-up documents (testdata/stress): every date-range style, synonyms per field, brackets,
 * pipes, mixed bullets, invisible marks and odd spacing. Reported on its own line; every answer must also be
 * clean and faithful (SuiteResult.pass includes both).
 */
class StressSuiteTest {
    private val dir = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/stress") }.first { it.isDirectory }

    @Test fun `stress suite`() {
        val files = dir.listFiles { f -> f.extension in setOf("pdf", "txt", "docx") }!!.sortedBy { it.name }.map { it.name to it.readBytes() }
        val library = ConversationSuite.libraryOf(files, layout = true)
        // What the résumé reader made of each file, for checking by eye: build/stress-records.txt.
        File("build/stress-records.txt").writeText(library.documents.joinToString("\n") { d ->
            val r = Resume.of(d)
            (listOf("== ${d.name}: ${r.name} @ ${r.location}") +
                r.jobs.map { "  job ${it.role} | ${it.company} | ${it.rangeText} | ${it.points}" } +
                r.education.map { "  edu ${it.degree} | ${it.field} | ${it.school} | ${it.years} | ${it.level}" } +
                app.smartconvo.engine.table.Tables.of(d).map { t -> "  table ${t.columns} rows=${t.rows.map { it.label }} totals=${t.totals.size}" }).joinToString("\n")
        })
        val engine = AnswerEngine(library, { LocalDate.of(2026, 12, 11) })
        val results = ConversationSuite.run(engine, ConversationSuite.parse(File(dir, "questions.tsv").readText()))
        ConversationSuite.report("stress suite", results)
        assertEquals(emptyList(), results.filter { !it.pass }.map { "${it.q.question} -> ${it.answer}" })
    }
}
