package app.smartconvo.engine

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.SearchScope
import app.smartconvo.engine.extract.PdfPages
import kotlin.test.*

class BetaTest {
    private val warranty = "Warranty: 36 calendar months after purchase"
    private val purchase = "Purchase date: 15 January 2024"
    private val expiry = "When does the warranty expire?"

    private fun library(vararg texts: String) = Library("personal", InMemoryStore()).apply {
        texts.forEachIndexed { i, text ->
            assertIs<CommitResult.Committed>(add(Importer.extract("source$i.txt", text.toByteArray(), null)))
        }
    }

    @Test fun unrelatedReceiptCannotStartWarranty() {
        for (lib in listOf(library(warranty, purchase), library(purchase, warranty))) {
            val answer = AnswerEngine(lib).ask(expiry)
            assertEquals(Outcome.MISSING, answer.outcome)
            assertTrue(answer.calculation.isEmpty())
            assertEquals("36 calendar months after purchase", answer.citations.single().spanText)
        }
    }

    @Test fun unknownRecordLabelsCannotJoinTwoProducts() {
        for (label in listOf("Appliance", "Product type", "Serial number", "Asset category")) {
            val fridge = "$label: Fridge\n$warranty"
            val laptop = "$label: Laptop\n$purchase"
            for (text in listOf("$fridge\n$laptop", "$laptop\n$fridge")) {
                val a = AnswerEngine(library(text)).ask("When does the fridge warranty expire?")
                assertEquals(Outcome.MISSING, a.outcome, "$text -> ${a.display}")
                assertEquals(warranty.substringAfter(": "), a.citations.single().spanText)
                assertTrue(warranty.substringAfter(": ") in a.display)
                assertFalse("2027" in a.display || "2024" in a.display)
                assertTrue(a.calculation.isEmpty())
            }
        }
    }

    @Test fun unidentifiedRecordsOnOnePdfPageCannotShareDates() {
        val lib = library()
        lib.add(PdfPages.build("two.pdf", listOf("Asset: Fridge\n$warranty\nAsset: Laptop\n$purchase")))
        val a = AnswerEngine(lib).ask(expiry)
        assertEquals(Outcome.MISSING, a.outcome)
        assertEquals(warranty.substringAfter(": "), a.citations.single().spanText)
    }

    @Test fun explicitDateFromAnotherUnidentifiedRecordCannotOverrideTerms() {
        val doc = "Asset: Fridge\n$warranty\nAsset: Laptop\nWarranty expiry date: 14 January 2027"
        val a = AnswerEngine(library(doc)).ask("When does the fridge warranty expire?")
        assertEquals(Outcome.MISSING, a.outcome)
        assertFalse("2027" in a.display)
    }

    @Test fun statedWarrantyExpiryTakesPriorityOverArithmetic() {
        val a = AnswerEngine(library("$warranty\n$purchase\nWarranty expiry date: 14 January 2027")).ask(expiry)
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertEquals("14 January 2027", a.citations.single().spanText)
        assertEquals("14 January 2027", a.rawValue)
        assertTrue(a.calculation.isEmpty())
    }

    @Test fun samePageProductsAreSeparate() {
        val lib = library()
        lib.add(PdfPages.build("combined.pdf", listOf("Product: Fridge\n$warranty\nProduct: Laptop\n$purchase")))
        val answer = AnswerEngine(lib).ask("When does the fridge warranty expire?")
        assertEquals(Outcome.MISSING, answer.outcome, answer.display)
        assertTrue(answer.citations.none { it.spanText.contains("2024") })
    }

    @Test fun unrelatedQualifiedDateInSameRecord() {
        val eng = AnswerEngine(library("$warranty\nLaptop purchase date: 15 January 2024"))
        assertEquals(Outcome.MISSING, eng.ask(expiry).outcome)
    }

    @Test fun repeatedNamesNeedExplicitChoice() {
        val eng = AnswerEngine(library("Name: Ravi\nEmployee ID: EMP-111", "Name: Ravi\nEmployee ID: EMP-222"))
        val choice = eng.ask("What is Ravi's ID?")
        assertEquals(Outcome.CLARIFICATION, choice.outcome)
        assertEquals(2, choice.options.toSet().size)
        assertEquals("EMP-222", eng.ask(choice.options.last()).rawValue)
        assertEquals("EMP-222", eng.ask("What's his ID?").rawValue)
    }

    @Test fun disagreeingDatesAndAmbiguousDatesCannotStartCalculations() {
        val conflict = AnswerEngine(library("$warranty\n$purchase\nPurchase date: 5 March 2025")).ask(expiry)
        assertEquals(Outcome.CONFLICTING, conflict.outcome)
        assertEquals(2, conflict.citations.size)
        val ambiguous = AnswerEngine(library("$warranty\nPurchase date: 01/02/2025")).ask(expiry)
        assertEquals(Outcome.CLARIFICATION, ambiguous.outcome)
    }

    @Test fun noScopeLeakThroughContextIdentifiersOrNearMatches() {
        val lib = library("Rent: 12000", "Name: Ravi\nEmployee ID: EMP-00281\nAnnual leave: 24 days")
        val eng = AnswerEngine(lib)
        val first = SearchScope.Source(lib.documents.first().docId, 1)
        assertEquals("24 days", eng.ask("What is Ravi's annual leave?").rawValue)
        for (q in listOf("What is 50% of that?", "Whose ID is EMP-00281?", "Who has emp-00281?", "What's his ID?")) {
            val a = eng.ask(q, first)
            assertTrue(a.outcome == Outcome.MISSING || a.outcome == Outcome.CLARIFICATION, a.display)
            assertTrue(a.citations.isEmpty() && a.options.isEmpty())
            assertFalse("source1" in a.display || "Ravi" in a.display)
        }
    }

    @Test fun staleScopeNeverFallsBackToWholeLibrary() {
        val lib = library("Rent: 12000", "Rent: 15000")
        val eng = AnswerEngine(lib)
        val first = SearchScope.Source(lib.documents.first().docId, 1)
        assertEquals("12000", eng.ask("What is the rent?", first).rawValue)
        lib.replace(first.docId, Importer.extract("new.txt", "Rent: 9000".toByteArray(), null))
        assertEquals(Outcome.MISSING, eng.ask("What is the rent?", first).outcome)
        lib.delete(first.docId)
        assertTrue(eng.ask("What is the rent?", first).citations.isEmpty())
    }

    @Test fun chapterPositionDoesNotRestrictBookScope() {
        val lib = library("CHAPTER 4\nAuthor: Priya\nCHAPTER 12\nTopic: Compounding", "Topic: Economics")
        val eng = AnswerEngine(lib)
        val book = SearchScope.Source(lib.documents.first().docId, 1)
        eng.ask("Who is the author in chapter 4?", book)
        // The Claude engine answers from the chapter section ("Chapter 12, Topic: Compounding."), not a bare field.
        val a = eng.ask("What is the topic in chapter 12?", book)
        assertTrue("Compounding" in a.display && "Economics" !in a.display, a.display)
    }

    @Test fun missingAndUncertainPageCoverage() {
        val lib = library()
        lib.add(PdfPages.build("mixed.pdf", listOf("", "$warranty\n$purchase"), listOf(2)))
        val engine = AnswerEngine(lib)
        assertEquals(Outcome.MISSING, engine.ask(expiry).outcome)
        assertTrue("read" in engine.ask("What is the address?").display)
    }

    @Test fun competingRangesInOneParagraph() {
        val e = AnswerEngine(library("Operating range 5–45 °C and storage range 1–55 °C."))
        assertEquals(Outcome.CONFLICTING, e.ask("Can I use it at 40 °C?").outcome)
    }
}
