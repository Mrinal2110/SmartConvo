package app.smartconvo.engine

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.time.LocalDate
import kotlin.test.*

/** One independent conversation per fixture. A passing decision also needs the right proof. */
class AccuracyCases {
    @TestFactory
    fun evaluate(): List<DynamicTest> {
        val rows = checkNotNull(javaClass.getResource("/accuracy.tsv")).readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
        require(rows.isNotEmpty())
        return rows.map { row ->
            val columns = row.split('\t')
            require(columns.size == 6) { "Expected six columns in $row" }
            val (name, source, questions, decision, value) = columns
            val evidence = columns.last()
            DynamicTest.dynamicTest("$decision · $name") {
                val library = Library("evaluation", InMemoryStore())
                source.split(" || ").forEachIndexed { i, content ->
                    val bytes = content.replace("\\n", "\n").toByteArray()
                    assertIs<CommitResult.Committed>(library.add(Importer.extract("fixture$i.txt", bytes, null)))
                }
                val engine = AnswerEngine(library, { LocalDate.of(2026, 12, 14) })
                val turns = questions.split(" >> ")
                turns.dropLast(1).forEach { engine.ask(it) }
                val a = engine.ask(turns.last())
                assertEquals(Outcome.valueOf(decision), a.outcome, a.display)
                if (value != "-") assertEquals(value, a.rawValue, a.display)
                assertEquals(a.outcome == Outcome.CALCULATED, a.calculation.isNotEmpty())
                if (a.outcome in setOf(Outcome.ANSWERED, Outcome.CALCULATED, Outcome.CONFLICTING))
                    assertTrue(a.citations.isNotEmpty(), a.display)
                val spans = a.citations.map { c ->
                    val doc = assertNotNull(library.find(c.docId))
                    assertEquals(doc.revision, c.revision)
                    val block = doc.blocks[c.blockOrdinal]
                    assertEquals(block.locator, c.locator)
                    assertEquals(block.text, c.blockText)
                    block.text.substring(c.start, c.end).also { assertTrue(it.isNotBlank()) }
                }
                if (evidence == "-") assertTrue(spans.isEmpty(), a.display)
                else for (part in evidence.split(" | ")) {
                    assertTrue(spans.any { part in it }, "Missing proof for $part in $spans")
                }
            }
        }
    }
}
