package app.smartconvo.engine.v093

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.index.WordFamilies
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import kotlin.test.Test
import kotlin.test.assertTrue

class WordFamiliesTest {
    @Test fun `wordnet groups load`() {
        assertTrue("salary" in WordFamilies.of("earnings"), WordFamilies.of("earnings").toString())
    }

    @Test fun `a question in other words finds the document's own word`() {
        val lib = Library("t", InMemoryStore())
        lib.add(Importer.extract("Offer.txt", "Offer of Employment\n\nYour annual salary will be Rs. 9,60,000, paid monthly.\nYou will be entitled to 24 days of paid vacation each calendar year.\n".toByteArray(), null))
        val a = AnswerEngine(lib, { java.time.LocalDate.of(2026, 12, 6) }).ask("What are my yearly earnings?")
        assertTrue(a.display.contains("9,60,000"), a.display)
    }
}
