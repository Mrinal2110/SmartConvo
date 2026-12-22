package app.smartconvo.engine.suite

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Words inside pictures on pages that also have typed text (testdata/picture-text), and in Word and PowerPoint files (testdata/picture-office), all made up. Tesseract stands in for
 * the phone's reader, so this checks the engine's part; where it isn't installed the test is skipped.
 */
class PictureTextTest {
    private fun dir(name: String) = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/$name") }.first { it.isDirectory }

    @Test fun `words in pictures are read and answered from`() = run("picture-text")

    @Test fun `backgrounds, turned pages and bills in pictures`() = run("picture-text-blind")

    @Test fun `pictures inside Word and PowerPoint files`() = run("picture-office")

    @Test fun `ticket in a table, white lettering, grouped pictures`() = run("picture-office-blind")

    @Test fun `side by side and upside-down pictures`() = run("picture-office-blind2")

    private fun run(set: String) {
        assumeTrue(listOf("tesseract", "pdftoppm").all { tool -> System.getenv("PATH").split(File.pathSeparator).any { File(it, tool).canExecute() } })
        val dir = dir(set)
        val failed = mutableListOf<String>()
        val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        for ((name, asked) in rows.groupBy { it[0] }) {
            val library = Library("personal", InMemoryStore())
            library.add(Importer.extract(name, File(dir, name).readBytes(), TesseractPdf, TesseractImage.takeIf { System.getProperty("smartconvo.probeQ") != "typed" }))
            library.documents.single().let { d -> d.blocks.forEach { if (System.getProperty("smartconvo.probeQ") == "blocks") println("PIC-BLOCK $name | ${it.kind} ${it.origin} ${it.confidence} | ${it.locator.describe()} | ${it.text.replace("\n", " / ")}") }; println("PIC-NOTES $name | ${d.notes}") }
            val engine = AnswerEngine(library, { LocalDate.of(2026, 12, 21) })
            for (r in asked) {
                engine.newConversation()
                val a = engine.ask(r[1])
                val ok = a.outcome != Outcome.MISSING && r[2].split("&&").all { if (it.startsWith("!")) !a.display.contains(it.drop(1), true) else a.display.contains(it, true) } &&
                    a.citations.any { it.locator.page == r[3].toIntOrNull() }
                val honest = r.getOrNull(5) == "known miss" && a.outcome in setOf(Outcome.MISSING, Outcome.CLARIFICATION)
                println("PIC $set ${if (ok) "PASS" else "FAIL"} ${r[4]} | $name | ${r[1]} | ${a.outcome} | ${a.display.replace("\n", " / ")} | ${a.citations.joinToString("; ") { it.label() }}")
                if (!ok && !honest) failed += "$name: ${r[1]} -> ${a.display}"
            }
        }
        assertEquals(emptyList(), failed)
    }
}
