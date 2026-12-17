package app.smartconvo.engine

import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.FolderReport
import app.smartconvo.engine.library.Folders
import app.smartconvo.engine.library.InMemoryFolderStore
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FolderTest {
    private val today = { LocalDate.of(2026, 12, 6) }

    private fun library(vararg docs: Pair<String, String>): Library {
        val l = Library("personal", InMemoryStore())
        docs.forEach { (name, text) -> l.add(TxtExtractor.extract(name, text.toByteArray())) }
        return l
    }

    private fun Library.id(name: String) = documents.first { it.name == name }.docId

    private val hr = "LEAVE POLICY 2025\nEmployees get 24 days of annual leave per year.\nSick leave: 12 days\n"
    private val oldHr = "LEAVE POLICY 2023\nEmployees get 18 days of annual leave per year.\nSick leave: 10 days\n"
    private val invoice = "TAX INVOICE\nBill to: Sharma Traders\nTotal due: ₹49,560\n"

    // ------------------------------------------------------------------ folders

    @Test fun `group, rename, add, remove and delete keep documents`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice, "Old-HR.txt" to oldHr)
        val store = InMemoryFolderStore()
        val f = Folders(l.id, store)
        assertEquals("New stack", f.suggestName())
        val hrFolder = f.create("", listOf(l.id("HR.txt"), l.id("Old-HR.txt")))
        assertEquals("New stack", hrFolder.name)
        assertEquals("New stack 2", f.suggestName())
        assertTrue(f.rename(hrFolder.id, "  Office   papers "))
        assertEquals("Office papers", f.find(hrFolder.id)!!.name)
        assertFalse(f.rename(hrFolder.id, "   "), "a blank name is refused")

        // A document can be in several stacks: adding it to another keeps it in the first.
        val money = f.create("Money", listOf(l.id("Invoice.txt")))
        f.add(money.id, listOf(l.id("Old-HR.txt")))
        assertEquals(listOf(l.id("HR.txt"), l.id("Old-HR.txt")), f.find(hrFolder.id)!!.docIds)
        assertEquals(listOf(hrFolder.id, money.id), f.stacksOf(l.id("Old-HR.txt")).map { it.id })
        f.remove(money.id, listOf(l.id("Old-HR.txt")))
        assertEquals(listOf(hrFolder.id), f.stacksOf(l.id("Old-HR.txt")).map { it.id })

        // Deleting a folder never deletes its documents.
        f.delete(money.id)
        assertEquals(3, l.documents.size)
        assertNull(f.find(money.id))

        // Saved folders load again (same store), in creation order.
        assertEquals(listOf("Office papers"), Folders(l.id, store).all.map { it.name })
    }

    @Test fun `deleting a document drops it from its folder`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val f = Folders(l.id, InMemoryFolderStore())
        val folder = f.create("Work", l.documents.map { it.docId })
        l.delete(l.id("Invoice.txt"))
        f.sync(l.documents.map { it.docId }.toSet())
        assertEquals(listOf(l.id("HR.txt")), f.find(folder.id)!!.docIds)
    }

    @Test fun `folder report is flagged when its documents change`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val f = Folders(l.id, InMemoryFolderStore())
        val folder = f.create("Work", listOf(l.id("HR.txt")))
        assertFalse(folder.reportNeedsUpdate(l.documents), "no report, nothing to update")
        f.attachReport(folder.id, FolderReport("summary", setOf(l.documents.first { it.name == "HR.txt" }.key), 0))
        assertFalse(f.find(folder.id)!!.reportNeedsUpdate(l.documents))
        f.add(folder.id, listOf(l.id("Invoice.txt")))
        assertTrue(f.find(folder.id)!!.reportNeedsUpdate(l.documents))
    }

    // ------------------------------------------------------------------ scope

    @Test fun `a folder scope answers only from its documents`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val e = AnswerEngine(l, today)
        e.setScope(setOf(l.id("Invoice.txt")))
        assertTrue("couldn't find" in e.ask("How much sick leave is there?").display)
        val total = e.ask("What is the total due?")
        assertTrue("₹49,560" in total.display)
        assertEquals("Invoice.txt", total.citations.single().docName)
        e.setScope(null)
        assertTrue("12 days" in e.ask("How much sick leave is there?").display)
    }

    @Test fun `folder name never changes an answer`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val f = Folders(l.id, InMemoryFolderStore())
        val folder = f.create("Invoices and bills", listOf(l.id("HR.txt")))
        val e = AnswerEngine(l, today)
        e.setScope(f.find(folder.id)!!.docIds.toSet())
        val before = e.ask("What is the total due?").display
        f.rename(folder.id, "Total due ₹1")
        e.setScope(f.find(folder.id)!!.docIds.toSet())
        e.newConversation()
        assertEquals(before, e.ask("What is the total due?").display)
        assertTrue("couldn't find" in before)
    }

    @Test fun `an empty folder says so`() {
        val l = library("HR.txt" to hr)
        val e = AnswerEngine(l, today)
        e.setScope(emptySet())
        assertTrue("no documents here" in e.ask("How much sick leave?").display)
    }

    @Test fun `changing scope starts a new conversation`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val e = AnswerEngine(l, today)
        e.ask("What is the total due?")
        e.setScope(setOf(l.id("HR.txt")))
        assertTrue(e.state.turns.isEmpty())
    }

    // ------------------------------------------------------------------ several documents

    @Test fun `answers across a folder cite the document each part came from`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val e = AnswerEngine(l, today)
        e.setScope(l.documents.map { it.docId }.toSet())
        val sick = e.ask("How much sick leave is there?")
        assertEquals(listOf("HR.txt"), sick.citations.map { it.docName }, sick.display)
        val total = e.ask("What is the total due?")
        assertEquals(listOf("Invoice.txt"), total.citations.map { it.docName }, total.display)
    }

    private val contractor = "CONTRACTOR TERMS\nContractors get 18 days of annual leave per year.\nSick leave: 10 days\n"

    @Test fun `conflicting labeled values show both documents and their lines`() {
        val l = library("HR.txt" to hr, "Contractor-Terms.txt" to contractor)
        val e = AnswerEngine(l, today)
        val a = e.ask("How much sick leave is there?")
        assertEquals(Outcome.CONFLICTING, a.outcome)
        assertTrue("12 days" in a.display && "10 days" in a.display, a.display)
        assertTrue("“HR”" in a.display && "“Contractor Terms”" in a.display && "line" in a.display, a.display)
        assertEquals(2, a.citations.size)
    }

    @Test fun `conflicting sentences show both documents`() {
        val l = library("HR.txt" to hr, "Contractor-Terms.txt" to contractor)
        val e = AnswerEngine(l, today)
        val a = e.ask("How many days of annual leave do I get?")
        assertEquals(Outcome.CONFLICTING, a.outcome, a.display)
        assertTrue("24 days" in a.display && "18 days" in a.display, a.display)
        assertEquals(setOf("HR.txt", "Contractor-Terms.txt"), a.citations.map { it.docName }.toSet())
    }

    @Test fun `a newer version answers and the older value is mentioned`() {
        val l = library("HR.txt" to hr, "Old-HR.txt" to oldHr)
        val e = AnswerEngine(l, today)
        val sick = e.ask("How much sick leave is there?")
        assertEquals(Outcome.ANSWERED, sick.outcome, sick.display)
        assertTrue(sick.display.startsWith("Sick leave") || "12 days" in sick.display.substringBefore("older"), sick.display)
        assertTrue("older version" in sick.display && "10 days" in sick.display, sick.display)
        assertEquals(listOf("HR.txt", "Old-HR.txt"), sick.citations.map { it.docName })
        e.newConversation()
        val annual = e.ask("How many days of annual leave do I get?")
        assertTrue("24 days" in annual.display && "older version" in annual.display, annual.display)
    }

    @Test fun `years in the title decide which version is newer`() {
        val l = library("Leave-Policy-2023.txt" to oldHr, "Leave-Policy-2025.txt" to hr)
        val a = AnswerEngine(l, today).ask("How much sick leave is there?")
        assertTrue("12 days" in a.display && "older version" in a.display && "Leave Policy 2023" in a.display, a.display)
    }

    @Test fun `one document in scope has no conflict`() {
        val l = library("HR.txt" to hr, "Old-HR.txt" to oldHr)
        val e = AnswerEngine(l, today)
        e.setScope(setOf(l.id("HR.txt")))
        val a = e.ask("How many days of annual leave do I get?")
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertTrue("24 days" in a.display && "18" !in a.display, a.display)
    }

    @Test fun `agreeing documents give one answer`() {
        val l = library("HR.txt" to hr, "HR-copy.txt" to hr.replace("LEAVE POLICY 2025", "LEAVE RULES"))
        val a = AnswerEngine(l, today).ask("How many days of annual leave do I get?")
        assertEquals(Outcome.ANSWERED, a.outcome, a.display)
    }

    @Test fun `answers start with the answer, not a file name`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice)
        val e = AnswerEngine(l, today)
        for (q in listOf("How many days of annual leave do I get?", "What is the total due?", "Is it true that sick leave is 15 days?", "What is the GST number?")) {
            val a = e.ask(q).display
            assertFalse(a.startsWith("According to") || a.startsWith("From ") || ".txt" in a, "$q -> $a")
        }
    }
}
