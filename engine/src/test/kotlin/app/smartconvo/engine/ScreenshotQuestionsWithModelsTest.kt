package app.smartconvo.engine

import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.ModelFixture
import app.smartconvo.engine.semantic.QaFixture
import app.smartconvo.engine.semantic.SemanticIndex
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every question from the phone screenshots, answered with the full on-device stack
 * (keyword + MiniLM search + MobileBERT reader). Prints a transcript to the CI log.
 */
class ScreenshotQuestionsWithModelsTest {
    private fun engine(name: String, dir: String, pages: Int): AnswerEngine {
        val l = Library("personal", InMemoryStore())
        l.add(PdfPages.build(name, (1..pages).map { javaClass.getResource("/$dir/page$it.txt")!!.readText() }))
        val sem = SemanticIndex(ModelFixture.require()).also { it.index(l.index) }
        return AnswerEngine(l, { LocalDate.of(2026, 12, 6) }, semantic = sem, qa = QaFixture.requireActive())
    }

    private val failures = mutableListOf<String>()

    private fun AnswerEngine.check(q: String, vararg want: String) {
        val t = System.nanoTime()
        val a = ask(q)
        val ms = (System.nanoTime() - t) / 1_000_000
        val ok = want.all { a.display.contains(it) }
        println("SHOT ${if (ok) "PASS" else "FAIL"} [${ms} ms] Q: $q\n     A: ${a.display}")
        if (!ok) failures += "$q -> ${a.display}"
    }

    @Test fun `resume and pitch deck screenshot questions`() {
        val r = engine("MM - D&A 7.1 (1).pdf", "resume", 3)
        r.check("where did mrinal work in 2020", "Google", "Aug 2019")
        r.check("when did mrinal work in google", "Aug 2019 to Mar 2023")
        r.check("i asked when?", "Aug 2019")
        r.check("there are no dates?", "Aug 2019")
        r.check("tell me about mrinal", "Data & Analytics professional")
        r.check("what's is MRINAL role?", "Nirmaan")
        r.check("currently what is he doing?", "Nirmaan")
        r.check("where is he working now?", "Nirmaan")
        r.check("how many people did he train on GA4?", "200")
        r.check("how big was his team at google?", "23")
        r.check("what database tools does he use?", "BigQuery")

        val d = engine("Forest Café & Co-Working — Pitch Deck-no speaker notes roof updated.pdf", "deck", 17)
        d.check("what is this about?", "Forest Café")
        d.check("who is this for", "Hyderabad’s builders")
        d.check("what it does", "co-working pavilion")
        d.check("where it is", "Hyderabad")
        d.check("is it free?", "free")
        d.check("what do you know?", "Forest Café")
        d.check("can you tell me anything about the document?", "Forest Café")
        d.check("how much is a day pass?", "₹500")
        d.check("how much is the monthly hot desk?", "6,500")
        d.check("how many seats are there?", "110")
        d.check("how much money do they need?", "2 Cr")
        d.check("when does it open?", "28 weeks")
        d.check("what is the rent?", "2.4 L")
        d.check("who is the founder?", "Abhi")
        d.check("what time do events end?", "10 pm")
        d.check("what is the meaning of life", "couldn't find")

        println("SHOT SUMMARY ${failures.size} failing:\n" + failures.joinToString("\n"))
        assertTrue(failures.size <= 3, "too many screenshot questions fail with the models on:\n" + failures.joinToString("\n"))
    }
}
