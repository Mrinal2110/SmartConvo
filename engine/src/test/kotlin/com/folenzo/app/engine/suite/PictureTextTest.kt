package com.folenzo.app.engine.suite

import com.folenzo.app.engine.extract.Importer
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Words inside pictures on pages that also have typed text (testdata/picture-text), and in Word and PowerPoint files (testdata/picture-office), all made up. Tesseract stands in for
 * the phone's reader, so this checks the engine's part; where it isn't installed the test is skipped.
 */
class PictureTextTest {
    private fun dir(name: String) = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/$name") }.first { it.isDirectory }

    @Test fun `words in pictures are read`() = run("picture-text")

    @Test fun `backgrounds, turned pages and bills in pictures`() = run("picture-text-blind")

    @Test fun `pictures inside Word and PowerPoint files`() = run("picture-office")

    @Test fun `ticket in a table, white lettering, grouped pictures`() = run("picture-office-blind")

    @Test fun `side by side and upside-down pictures`() = run("picture-office-blind2")

    private fun run(set: String) {
        assumeTrue(listOf("tesseract", "pdftoppm").all { tool -> System.getenv("PATH").split(File.pathSeparator).any { File(it, tool).canExecute() } })
        val dir = dir(set)
        val failed = mutableListOf<String>()
        val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        for ((name, wanted) in rows.groupBy { it[0] }) {
            val blocks = Importer.extract(name, File(dir, name).readBytes(), TesseractPdf, TesseractImage).blocks
            for (r in wanted) for (words in r[2].split("&&").filter { !it.startsWith("!") }) {
                val found = blocks.any { it.locator.page == r[3].toIntOrNull() && it.text.contains(words, true) }
                println("PIC $set ${if (found) "PASS" else "FAIL"} ${r[4]} | $name | $words")
                if (!found && r.getOrNull(5) != "known miss") failed += "$name: $words"
            }
        }
        assertEquals(emptyList(), failed)
    }
}
