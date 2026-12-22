package app.smartconvo.engine.suite

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.math.DateFinder
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Everyday Indian papers of many kinds and layouts (testdata/everyday-papers, all made up; drawn by scripts/harness/papers).
 * A known miss may start to be answered rightly, but a wrong answer always fails.
 */
class EverydayPapersTest {
    private val dir = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/everyday-papers") }.first { it.isDirectory }

    @Test fun `dates, amounts, names and numbers on everyday papers`() {
        val failed = mutableListOf<String>()
        val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        for ((name, questions) in rows.groupBy { it[0] }) {
            val engine = AnswerEngine(ConversationSuite.libraryOf(listOf(name to File(dir, name).readBytes())), { LocalDate.of(2026, 12, 22) })
            for (row in questions) {
                engine.newConversation()
                val a = engine.ask(row[1])
                val none = a.outcome != Outcome.ANSWERED && a.outcome != Outcome.CALCULATED
                val ok = if (row[2] == "-") none else if (none) row.getOrNull(3) == "known miss" else row[2].split("||").any { alt -> alt.split("&&").all { says(a.display, it) } }
                if (!ok) failed += "$name: ${row[1]} -> ${a.display} (${engine.lastRoute}), expected ${row[2]}"
            }
        }
        assertEquals(emptyList(), failed)
    }

    private fun says(answer: String, want: String) = when {
        want.startsWith("D:") -> want.drop(2).split('-').map(String::toInt).let { (d, m, y) -> DateFinder.all(answer).any { it.date == LocalDate.of(y, m, d) } }
        want.startsWith("N:") -> Regex("\\d[\\d,]*(?:\\.\\d+)?").findAll(answer).any { it.value.replace(",", "").toDouble() == want.drop(2).toDouble() }
        else -> plain(want.removePrefix("=")) in plain(answer)
    }

    private fun plain(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
}
