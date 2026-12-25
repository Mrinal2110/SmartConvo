package com.folenzo.app.engine

import com.folenzo.app.engine.extract.TxtExtractor
import com.folenzo.app.engine.library.FolderReport
import com.folenzo.app.engine.library.Folders
import com.folenzo.app.engine.library.InMemoryFolderStore
import com.folenzo.app.engine.library.InMemoryStore
import com.folenzo.app.engine.library.Library
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FolderTest {
    private fun library(vararg docs: Pair<String, String>): Library {
        val l = Library("personal", InMemoryStore())
        docs.forEach { (name, text) -> l.add(TxtExtractor.extract(name, text.toByteArray())) }
        return l
    }

    private fun Library.id(name: String) = documents.first { it.name == name }.docId

    private val hr = "LEAVE POLICY 2025\nEmployees get 24 days of annual leave per year.\nSick leave: 12 days\n"
    private val oldHr = "LEAVE POLICY 2023\nEmployees get 18 days of annual leave per year.\nSick leave: 10 days\n"
    private val invoice = "TAX INVOICE\nBill to: Sharma Traders\nTotal due: ₹49,560\n"

    @Test fun `group, rename, add, remove and delete keep documents`() {
        val l = library("HR.txt" to hr, "Invoice.txt" to invoice, "Old-HR.txt" to oldHr)
        val store = InMemoryFolderStore()
        val f = Folders(l.id, store)
        assertEquals("New tag", f.suggestName())
        val hrFolder = f.create("", listOf(l.id("HR.txt"), l.id("Old-HR.txt")))
        assertEquals("New tag", hrFolder.name)
        assertEquals("New tag 2", f.suggestName())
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
}
