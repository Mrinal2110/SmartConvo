package app.smartconvo.engine

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.*
import app.smartconvo.engine.qa.AnswerEngine
import kotlin.test.*

/** Each fixture checks the decision and the original text supporting it. */
class ProofTest {
    private fun engine(text: String): AnswerEngine {
        val library = Library("test", InMemoryStore())
        assertIs<CommitResult.Committed>(library.add(Importer.extract("test.txt", text.toByteArray(), null)))
        return AnswerEngine(library)
    }

    @Test fun competingAmountsInEitherOrder() {
        for (values in listOf(listOf("18000", "21000"), listOf("21000", "18000"))) {
            val e = engine(values.joinToString("\n") { "Rent: $it" })
            for (q in listOf("What is the rent?", "What is 50% of rent?")) {
                val a = e.ask(q)
                assertEquals(Outcome.CONFLICTING, a.outcome, a.display)
                assertEquals(values.toSet(), a.citations.map { it.spanText }.toSet())
                assertTrue(a.calculation.isEmpty())
                assertFalse("Which document" in a.display)
            }
        }
    }

    @Test fun repeatedIdenticalValueIsNotAConflict() {
        val a = engine("Rent: 18000\nRent: 18000").ask("What is the rent?")
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertEquals("18000", a.citations.single().spanText)
    }

    @Test fun missingSalaryNeverUsesRent() {
        val e = engine("Rent: 18000\nDeposit: 90000")
        e.ask("What is the rent?")
        for (q in listOf("What is 50% of my salary?", "What is 50% of that?")) {
            val a = e.ask(q)
            assertTrue(a.outcome in setOf(Outcome.MISSING, Outcome.CLARIFICATION), a.display)
            assertTrue(a.citations.isEmpty() && a.calculation.isEmpty())
        }
    }

    @Test fun explicitAndImplicitOperands() {
        val e = engine("Rent: 18000\nSalary: 50000")
        e.ask("What is the rent?")
        for ((q, expected) in listOf("50% of that?" to "18000", "50% of my salary?" to "50000")) {
            val a = e.ask(q)
            assertEquals(Outcome.CALCULATED, a.outcome, a.display)
            assertEquals(expected, a.citations.single().spanText)
            assertEquals((expected.toInt() / 2).toString(), a.rawValue)
            assertTrue(a.calculation.isNotEmpty())
        }
    }

    @Test fun preserveAdjacentCondition() {
        val claim = "Dental treatment is covered."
        val condition = "This benefit applies only following an accident."
        for (separator in listOf(" ", "\n", "\n\n")) {
            val a = engine(claim + separator + condition).ask("Is dental treatment covered?")
            assertEquals(Outcome.ANSWERED, a.outcome)
            assertTrue(condition in a.display, a.display)
            assertTrue(a.citations.any { condition in it.spanText })
            assertTrue(a.citations.any { claim in it.spanText })
        }
    }

    @Test fun explicitFieldOverridesDemonstrative() {
        val e = engine("Rent: 18000")
        e.ask("What is the rent?")
        val a = e.ask("What is 50% of that salary?")
        assertTrue(a.outcome in setOf(Outcome.CLARIFICATION, Outcome.MISSING), a.display)
    }

    @Test fun invalidReaderOffsetsCannotProduceAnAnswer() {
        val l = Library("test", InMemoryStore())
        val text = "Visitors must enter through the east gate."
        l.add(Importer.extract("test.txt", text.toByteArray(), null))
        val reader = object : app.smartconvo.engine.qa.SpanReader {
            override fun read(queryTokens: List<String>, passages: List<app.smartconvo.engine.index.Passage>,
                              idx: app.smartconvo.engine.index.LibraryIndex): app.smartconvo.engine.qa.ReaderSpan {
                val p = passages.first()
                val c = Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal,
                    p.block.locator, 0, text.length + 1, text)
                return app.smartconvo.engine.qa.ReaderSpan(c, 1.0)
            }
        }
        val answer = AnswerEngine(l, reader = reader).ask("Where must visitors enter?")
        // The broken span is never shown. The Claude engine may still answer from the same sentence
        // through another reader, but only with offsets that lie inside the source text.
        if (answer.outcome != Outcome.MISSING) assertTrue(answer.citations.isNotEmpty())
        for (c in answer.citations) assertTrue(c.start >= 0 && c.end <= c.blockText.length && c.start < c.end)
    }

    @Test fun stopAtUnrelatedSentence() {
        val claim = "Dental treatment is covered."
        val a = engine("$claim Parking is only available on weekends.").ask("Is dental treatment covered?")
        assertEquals(claim, a.citations.single().spanText)
    }
}
