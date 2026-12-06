package app.smartconvo.engine.semantic

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Real all-MiniLM-L6-v2 on the JVM: questions worded differently from the document must find
 * the right passage, and questions the documents can't answer must still say so.
 */
class ParaphraseSearchTest {
    private val today = LocalDate.of(2026, 12, 5)

    companion object {
        val MANUAL = """
            P-200 MIXER GRINDER

            Warranty: 2 years from the date of purchase.
            Motor: 750 W

            CARE AND CLEANING

            Wipe the body with a soft damp cloth. Do not immerse the motor unit in water.
            The jars and blades are dishwasher safe.

            RETURNS

            You can return the product within 10 days of delivery if it is unused and in its original packaging.

            TROUBLESHOOTING

            If the appliance stops suddenly, the overload protector has tripped. Switch off, wait 5 minutes and press the reset button under the base.
            A burning smell during the first few uses is normal and goes away on its own.

            SERVICE

            For repairs, contact the authorised service centre on 1800-200-3000 between 9 am and 6 pm.
        """.trimIndent().toByteArray()

        val HR = """
            REMOTE WORK

            Employees may work from a location outside the office for up to two days a week with their manager's approval.

            EXPENSES

            Travel costs are reimbursed within 15 working days of submitting the claim with original receipts.

            CODE OF CONDUCT

            Staff must not accept gifts worth more than 2,000 rupees from vendors.
        """.trimIndent().toByteArray()

        /** Question -> start of the source text the answer must cite. */
        val PARAPHRASES = listOf(
            "How long is it covered?" to "2 years",
            "How do I clean it?" to "Wipe the body",
            "Can I send it back if I change my mind?" to "You can return the product",
            "It shut off out of nowhere, what do I do?" to "If the appliance stops suddenly",
            "Who should I phone when it breaks down?" to "For repairs, contact",
            "Can I do my job from home?" to "Employees may work from a location outside the office",
            "How soon will I get my money back after a business trip?" to "Travel costs are reimbursed",
            "Is it fine to take a present from a supplier?" to "Staff must not accept gifts",
        )

        /** Nothing in either document answers these. */
        val UNANSWERABLE = listOf(
            "What is the capital of France?",
            "Who won the football match yesterday?",
            "What is the battery life?",
            "What is the dress code?",
            "How many sick days do I get?",
            "Does it come in red?",
        )
    }

    private fun lib(): Library {
        val l = Library("personal", InMemoryStore())
        for ((n, b) in listOf("Manual.txt" to MANUAL, "HR Policy.txt" to HR)) {
            assertIs<CommitResult.Committed>(l.add(Importer.extract(n, b, null)))
        }
        return l
    }

    /** The answer quotes the passage (source block) that holds [expected]. */
    private fun AnswerRecord.cites(expected: String) = citations.any { it.blockText.contains(expected) }

    @Test fun `paraphrased questions find the right passage`() {
        val l = lib()
        val sem = SemanticIndex(ModelFixture.require())
        val wrong = mutableListOf<String>()
        val unanswered = mutableListOf<String>()
        var keywordRight = 0
        for ((q, expected) in PARAPHRASES) {
            val a = AnswerEngine(l, { today }, semantic = sem).ask(q)
            val k = AnswerEngine(l, { today }).ask(q)
            if (k.outcome == Outcome.ANSWERED && k.cites(expected)) keywordRight++
            println("paraphrase %-58s hybrid=%-8s keyword=%-8s %s".format(q, a.outcome, k.outcome, a.citations.firstOrNull()?.spanText?.take(60)))
            when {
                a.outcome == Outcome.ANSWERED && a.cites(expected) -> Unit
                a.outcome == Outcome.MISSING -> unanswered += q
                else -> wrong += "$q -> ${a.outcome}: ${a.display}"
            }
        }
        val right = PARAPHRASES.size - wrong.size - unanswered.size
        println("paraphrase summary: hybrid $right/${PARAPHRASES.size} right, ${unanswered.size} declined, ${wrong.size} wrong; keyword-only $keywordRight/${PARAPHRASES.size}")
        // A wrong passage is worse than "I couldn't find it": never allowed.
        assertTrue(wrong.isEmpty(), "Answered from the wrong passage:\n" + wrong.joinToString("\n"))
        assertTrue(right >= PARAPHRASES.size - 2, "Only $right of ${PARAPHRASES.size} paraphrases answered; declined: $unanswered")
        // The core examples must work.
        for (q in listOf("How long is it covered?", "How do I clean it?", "Can I send it back if I change my mind?", "Can I do my job from home?")) {
            assertTrue(q !in unanswered, "Declined: $q")
        }
        assertTrue(right >= keywordRight + 4, "MiniLM should add answers keyword search can't give (hybrid $right, keyword $keywordRight)")
    }

    @Test fun `questions the documents cannot answer still say missing`() {
        val l = lib()
        val sem = SemanticIndex(ModelFixture.require())
        val wrong = UNANSWERABLE.map { it to AnswerEngine(l, { today }, semantic = sem).ask(it) }
            .filter { (_, a) -> a.outcome == Outcome.ANSWERED }
        assertTrue(wrong.isEmpty(), "Answered although the documents don't say:\n" + wrong.joinToString("\n") { "${it.first} -> ${it.second.display}" })
    }

    @Test fun `follow-up about the product in focus uses the subject`() {
        val l = lib()
        val e = AnswerEngine(l, { today }, semantic = SemanticIndex(ModelFixture.require()))
        e.ask("What is the motor power of the P-200?")
        val a = e.ask("And how long is it covered?")
        assertEquals(Outcome.ANSWERED, a.outcome, a.display)
        assertTrue(a.cites("2 years"), a.display)
    }

    /** Prints the similarity of the best sentence for every question; used to set the reader threshold. */
    @Test fun `calibration report`() {
        val l = lib()
        val sem = SemanticIndex(ModelFixture.require())
        sem.index(l.index)
        val reader = SemanticSentenceReader(sem)
        fun top(q: String): List<SemanticSentenceReader.Scored> {
            val v = sem.embedQuery(q)
            val shortlist = HybridRetrieval.fuse(emptyList(), sem.search(v, l.index, 12), 8, 0.0)
            return reader.score(v, shortlist)
        }
        fun show(kind: String, q: String): Double {
            val t = top(q)
            println("calibration %s %.3f  %s".format(kind, t.firstOrNull()?.cosine ?: 0.0, q))
            t.take(3).forEach { println("      %.3f  %s".format(it.cosine, it.citation.spanText.take(70))) }
            return t.firstOrNull()?.cosine ?: 0.0
        }
        val pos = PARAPHRASES.map { (q, _) -> show("positive", q) }
        val neg = UNANSWERABLE.map { q -> show("negative", q) }
        println("calibration threshold %.2f: lowest positive %.3f, highest negative %.3f".format(SemanticSentenceReader.DEFAULT_MIN_SENTENCE, pos.min(), neg.max()))
    }

    @Test fun `embedding latency on this machine`() {
        val e = ModelFixture.require()
        val passages = l().index.passages.map { SemanticIndex.passageText(it) }
        e.embed(passages) // warm-up
        val t0 = System.nanoTime()
        repeat(5) { e.embed(passages) }
        val perPassage = (System.nanoTime() - t0) / 1e6 / (5 * passages.size)
        val t1 = System.nanoTime()
        repeat(20) { e.embed(listOf("How long is it covered?")) }
        println("latency: %.1f ms per passage (batched), %.1f ms per query".format(perPassage, (System.nanoTime() - t1) / 1e6 / 20))
    }

    private fun l() = lib()
}
