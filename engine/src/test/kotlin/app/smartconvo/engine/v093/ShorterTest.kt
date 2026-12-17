package app.smartconvo.engine.v093

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import kotlin.test.Test
import kotlin.test.assertTrue

class ShorterTest {
    @Test fun `make it shorter keeps the figure and drops the tail`() {
        val lib = Library("t", InMemoryStore())
        lib.add(Importer.extract("Warranty.txt", ("Zenbook Warranty\n\nThe warranty covers manufacturing defects in the motherboard for one year, which starts on the date printed on the original purchase invoice that came with the laptop.\n").toByteArray(), null))
        val e = AnswerEngine(lib, { java.time.LocalDate.of(2026, 12, 6) })
        val first = e.ask("What does the warranty cover?")
        val short = e.ask("make it shorter")
        println("DBG " + first.display + " || " + short.display)
        assertTrue(short.display.contains("one year") && short.display.length < first.display.length, short.display)
    }
}
