package app.smartconvo.engine

import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.FolderLinks
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Versions
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Made-up look-alike folders: an invoice with its payment, a lease with its addendum, unrelated papers. */
class FolderLinksTest {
    private val today = { LocalDate.of(2026, 12, 11) }

    private fun library(vararg docs: Pair<String, String>): Library {
        val l = Library("personal", InMemoryStore())
        docs.forEach { (name, text) -> l.add(TxtExtractor.extract(name, text.toByteArray())) }
        return l
    }

    private val invoice = """
        TAX INVOICE
        Invoice No: INV-2026-104
        Date: 02 Nov 2026
        From: Greenline Supplies Pvt Ltd
        Bill to: Sharma Traders
        Contact: accounts@greenline.example
        Office chairs (6) Rs 42,000.00
        GST 18% Rs 7,560.00
        Total due: Rs 49,560.00
    """.trimIndent()

    private val statement = """
        ACCOUNT STATEMENT
        Account No: XXXX XXXX 4417
        Customer: Sharma Traders
        12 Nov 2026  NEFT to Greenline Supplies Pvt Ltd ref INV-2026-104  Rs 49,560.00 Dr
        15 Nov 2026  UPI Chai Point  Rs 240.00 Dr
    """.trimIndent()

    private val unpaid = """
        TAX INVOICE
        Invoice No: INV-2026-131
        Bill to: Sharma Traders
        Total due: Rs 18,880.00
    """.trimIndent()

    private val lease = """
        RESIDENTIAL LEASE AGREEMENT
        Agreement No: LA-7781
        Landlord: Mr. Rajesh Menon
        Tenant: Priya Nair
        Monthly rent: Rs 32,000
        Security deposit: Rs 96,000
    """.trimIndent()

    private val addendum = """
        ADDENDUM TO LEASE AGREEMENT LA-7781
        This addendum changes the lease between Mr. Rajesh Menon and Priya Nair.
        From 1 January 2027 the monthly rent is Rs 34,000.
        Parking slot B-14 is added to the lease.
    """.trimIndent()

    private val recipe = "MASALA CHAI\nBoil water with ginger and cardamom.\nAdd tea, milk and sugar.\n"

    @Test fun `shared people, companies and references are found across documents`() {
        val l = library("Invoice.txt" to invoice, "Statement.txt" to statement)
        val links = FolderLinks.links(l.documents)
        val values = links.map { it.kind to it.value }
        assertTrue(FolderLinks.Kind.REFERENCE to "INV-2026-104" in values, values.toString())
        assertTrue(links.any { it.kind == FolderLinks.Kind.COMPANY && "Greenline" in it.value }, values.toString())
        assertTrue(links.any { it.kind == FolderLinks.Kind.AMOUNT && "49,560" in it.value }, values.toString())
    }

    @Test fun `how are these documents connected`() {
        val l = library("Invoice.txt" to invoice, "Statement.txt" to statement)
        val a = AnswerEngine(l, today).ask("How are these documents connected?")
        assertTrue("INV-2026-104" in a.display && "Greenline" in a.display, a.display)
        assertTrue(a.citations.map { it.docName }.toSet() == setOf("Invoice.txt", "Statement.txt"), a.citations.toString())
    }

    @Test fun `an invoice is matched to its payment`() {
        val l = library("Invoice.txt" to invoice, "Statement.txt" to statement)
        val a = AnswerEngine(l, today).ask("Was the invoice paid?")
        assertTrue(a.display.startsWith("It looks paid") && "49,560" in a.display && "“Statement”" in a.display, a.display)
        assertEquals(listOf("Invoice.txt", "Statement.txt"), a.citations.map { it.docName })
    }

    @Test fun `an unpaid invoice says no payment was found`() {
        val l = library("Invoice-131.txt" to unpaid, "Statement.txt" to statement)
        val a = AnswerEngine(l, today).ask("Has invoice INV-2026-131 been paid?")
        assertTrue("couldn't find a payment" in a.display && "18,880" in a.display, a.display)
    }

    @Test fun `an addendum is linked to its agreement`() {
        val l = library("Lease.txt" to lease, "Lease-Addendum.txt" to addendum)
        val rel = FolderLinks.relations(l.documents)
        assertTrue(rel.any { it.from.name == "Lease-Addendum.txt" && it.to.name == "Lease.txt" && it.verb == "adds to" }, rel.toString())
        val a = AnswerEngine(l, today).ask("how are they linked?")
        assertTrue("adds to" in a.display && "LA-7781" in a.display && "Rajesh Menon" in a.display, a.display)
    }

    @Test fun `which documents mention a name`() {
        val l = library("Invoice.txt" to invoice, "Statement.txt" to statement, "Chai.txt" to recipe)
        val a = AnswerEngine(l, today).ask("Which documents mention Sharma Traders?")
        assertTrue("“Invoice”" in a.display && "“Statement”" in a.display && "Chai" !in a.display, a.display)
    }

    @Test fun `unrelated documents say they share nothing`() {
        val l = library("Chai.txt" to recipe, "Invoice.txt" to invoice)
        val a = AnswerEngine(l, today).ask("what do these documents have in common?")
        assertTrue("couldn't find" in a.display, a.display)
    }

    @Test fun `folder overview lists each document and the links`() {
        val l = library("Lease.txt" to lease, "Lease-Addendum.txt" to addendum, "Chai.txt" to recipe)
        val a = AnswerEngine(l, today).ask("Summarise this folder")
        assertTrue("3 documents" in a.display && "“Lease Addendum”" in a.display && "Rajesh Menon" in a.display, a.display)
    }

    @Test fun `version order needs a clear signal`() {
        val l = library("Leave-Policy-2023.txt" to "LEAVE POLICY\nSick leave: 10 days", "Leave-Policy-2025.txt" to "LEAVE POLICY\nSick leave: 12 days",
            "Shop-Notice.txt" to "SHOP NOTICE\nRefund: 7 days", "Old-Shop-Notice.txt" to "OLD SHOP NOTICE\nRefund: 14 days",
            "HR.txt" to "LEAVE RULES\nSick leave: 12 days", "Contractor-Terms.txt" to "CONTRACTOR TERMS\nSick leave: 10 days")
        fun d(n: String) = l.documents.first { it.name == n }
        assertEquals("Leave-Policy-2025.txt", Versions.newer(d("Leave-Policy-2023.txt"), d("Leave-Policy-2025.txt"))?.name)
        assertEquals("Shop-Notice.txt", Versions.newer(d("Shop-Notice.txt"), d("Old-Shop-Notice.txt"))?.name)
        assertNull(Versions.newer(d("HR.txt"), d("Contractor-Terms.txt")))
    }

    @Test fun `a single document never uses folder answers`() {
        val l = library("Invoice.txt" to invoice)
        val a = AnswerEngine(l, today).ask("Was the invoice paid?")
        assertTrue(!a.display.startsWith("It looks paid"), a.display)
    }
}
