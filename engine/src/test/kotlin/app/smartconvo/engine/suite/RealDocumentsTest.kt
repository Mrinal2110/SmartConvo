package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.ModelFixture
import app.smartconvo.engine.semantic.QaFixture
import app.smartconvo.engine.semantic.SemanticIndex
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.LocalDate
import kotlin.test.Test

/**
 * Private documents a tester imported on a real phone (bank statements, leases…) never go into the
 * repository. Put them in a folder with a questions.tsv and run:
 *   ./gradlew :engine:test --tests '*RealDocumentsTest*' -Psmartconvo.realdocs=/path/to/folder -Psmartconvo.showTestOutput
 * Each document's extracted blocks are written next to it as <name>.blocks.txt for debugging.
 * This test only reports; committed regressions live in questions.tsv with made-up look-alike documents.
 */
class RealDocumentsTest {
    @Test fun `private documents`() {
        val dir = System.getProperty("smartconvo.realdocs.dir")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue(dir != null && File(dir, "questions.tsv").exists(), "no private document folder given")
        val files = dir!!.listFiles { f -> f.extension.lowercase() in setOf("pdf", "docx", "txt") && !f.name.endsWith(".blocks.txt") }!!.sortedBy { it.name }
        val loaded = files.mapNotNull { f ->
            runCatching { f.name to f.readBytes() }.getOrNull()
        }
        val library = ConversationSuite.libraryOf(loaded.filter { (name, bytes) ->
            runCatching { ConversationSuite.libraryOf(listOf(name to bytes)) }.onFailure { println("IMPORT FAIL $name: ${it.message}") }.isSuccess
        })
        for (d in library.documents) File(dir, "${d.name}.blocks.txt").writeText(
            d.blocks.joinToString("\n") { "[${it.ordinal}] ${it.kind} ${it.locator.describe()} | ${it.text}" }
        )
        val today = { LocalDate.of(2026, 12, 11) }
        val semantic = ModelFixture.embedder?.let { e -> SemanticIndex(e).also { it.index(library.index) } }
        val engine = AnswerEngine(library, today, semantic = semantic, qa = QaFixture.reader)
        val results = ConversationSuite.run(engine, ConversationSuite.parse(File(dir, "questions.tsv").readText()))
        ConversationSuite.report("private documents (models=${semantic != null})", results)
    }
}
