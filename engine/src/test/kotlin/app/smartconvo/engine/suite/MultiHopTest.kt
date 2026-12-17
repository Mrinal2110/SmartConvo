package app.smartconvo.engine.suite

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Folder questions that need more than one document (testdata/multihop, made up): comparisons, time order,
 * bridge questions ("the extension of the person who approved the order"), and questions the folder can't
 * answer, which must abstain. An answer only passes when it also cites the expected file (supporting fact).
 */
class MultiHopTest {
    private val dir = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/multihop") }.first { it.isDirectory }

    @Test fun `folder multi-hop set`() {
        val files = dir.listFiles { f -> f.extension == "txt" }!!.sortedBy { it.name }.map { it.name to it.readBytes() }
        val engine = AnswerEngine(ConversationSuite.libraryOf(files), { LocalDate.of(2026, 12, 13) })
        val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        val failed = mutableListOf<String>()
        val byKind = LinkedHashMap<String, IntArray>()
        for (r in rows) {
            val (kind, q, expect) = r
            val evidence = r.getOrNull(3).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            engine.newConversation()
            val a = engine.ask(q)
            val cited = a.citations.map { it.docName }.toSet()
            val ok = if (expect == "-") a.outcome == Outcome.MISSING
            else a.outcome != Outcome.MISSING && expect.split("||").any { alt -> alt.split("&&").all { a.display.contains(it.trim(), true) } } &&
                evidence.all { it in cited } && ConversationSuite.soundsConversational(a.display) && !a.display.contains("don't agree")
            byKind.getOrPut(kind) { IntArray(2) }.let { it[1]++; if (ok) it[0]++ }
            println("HOP ${if (ok) "PASS" else "FAIL"} | $kind | $q | ${a.display.replace("\n", " / ")} | cites $cited | ${engine.lastRoute}")
            if (!ok) failed += "$q -> ${a.display}"
        }
        println("HOP set: ${rows.size - failed.size}/${rows.size} passed; " + byKind.entries.joinToString(", ") { "${it.key} ${it.value[0]}/${it.value[1]}" })
        assertEquals(emptyList(), failed)
    }
}
