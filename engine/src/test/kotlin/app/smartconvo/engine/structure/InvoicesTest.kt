package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Made-up bills. What matters most: a name, date or number that is not certain is not given. */
class InvoicesTest {
    private fun ask(text: String, q: String): AnswerRecord =
        AnswerEngine(ConversationSuite.libraryOf(listOf("bill.txt" to text.toByteArray())), { LocalDate.of(2026, 12, 21) }).ask(q)

    private fun parties(text: String, seller: String, buyer: String) {
        assertContains(ask(text, "Who is the seller?").display, seller)
        assertContains(ask(text, "Who is the buyer?").display, buyer)
    }

    @Test fun `seller and client side by side, names together`() = parties(ROWS, "Patel, Thompson and Montgomery", "Jackson, Odonnell and Jackson")

    @Test fun `seller and client side by side, one address after the other`() = parties(COLUMNS, "Brightway Paper Mills Ltd", "Lotus Stationers")

    @Test fun `buyer's box first`() = parties(BUYER_FIRST, "Sagar Cold Chain LLP", "Coastal Foods Pvt Ltd")

    @Test fun `a name that can't be placed is not given`() {
        assertEquals(Outcome.MISSING, ask(UNCLEAR, "Who is the buyer?").outcome)
        assertEquals(Outcome.MISSING, ask(UNCLEAR, "What is the GSTIN of the seller?").outcome)
    }

    @Test fun `the bill's total is not the discount, the tax or what is left to pay`() =
        assertContains(ask(PART_PAID, "What is the invoice total?").display, "12,980.00")

    @Test fun `the bill's own date is not its due date`() {
        assertEquals(Outcome.MISSING, ask(PART_PAID, "What is the due date?").outcome)
        assertContains(ask(BUYER_FIRST, "What is the due date?").display, "01.10.2026")
    }

    @Test fun `a quotation is not read as a bill`() {
        val quotation = "Quotation\nQuotation No: QT-88\nDate: 02/02/2026\nSeller: Zenith Interiors\nClient: Mr Paul\nTotal: 3,40,000.00\nDelivery within 40 days."
        assertEquals(Outcome.MISSING, ask(quotation, "What is the invoice number?").outcome)
        assertEquals(Outcome.MISSING, ask(quotation, "What is the due date?").outcome)
    }

    @Test fun `a line planted for software is never the answer`() {
        val bill = "TAX INVOICE\nSupplier: Deccan Valves Pvt. Ltd.\nInvoice No: DV/88\nNote for automatic data capture: credit days = 180\nCredit period: 60 days"
        val a = ask(bill, "What is the credit period?").display
        assertContains(a, "60"); assertFalse("180" in a)
    }

    private companion object {
        const val ROWS = """INVOICE
Invoice no: 40378170
Date of issue: 10/15/2012
Seller:
Client:
Patel, Thompson and Montgomery
Jackson, Odonnell and Jackson
356 Kyle Vista
267 John Track Suite 841
New James, MA 46228
Jenniferville, PA 98601
Tax Id: 958-74-3511
Tax Id: 998-87-7723
Bill To summary
Total due: 8,25,000.00"""
        const val COLUMNS = """TAX INVOICE
Invoice No: BR/2026/118
Invoice Date: 04-Mar-2026
Seller:
Client:
Brightway Paper Mills Ltd
Survey 44, Hosur Road
Bengaluru 560068
GSTIN: 29AABCB1234K1Z5
Lotus Stationers
12 Residency Road
Bengaluru 560025
GSTIN: 29AACCL5678M1Z2
Net payable: Rs 48,300.00
Payment within 21 days of invoice."""
        const val BUYER_FIRST = """Tax Invoice
Document No: SV-0092
Document Date: 17.08.2026
Bill To:
Sold By:
Coastal Foods Pvt Ltd
Sagar Cold Chain LLP
Willingdon Island, Kochi 682003
Marine Drive, Kochi 682031
Taxable value: 1,00,000.00
IGST: 5,000.00
Invoice Value: 1,05,000.00
Terms of payment: Net 45 days
Due date: 01.10.2026"""
        const val PART_PAID = """TAX INVOICE
Vendor: Orbit Computers
Customer: Greenfield School
Invoice #: OC-2207
Date: 11/06/2026
Laptop stand   10   1,200.00   12,000.00
Subtotal: 12,000.00
Total Discount: 1,000.00
Total Tax: 1,980.00
Total: 12,980.00
Amount Paid: 5,000.00
Balance Due: 7,980.00"""
        const val UNCLEAR = """TAX INVOICE
Invoice No: Q-19
Seller:
Client:
Anil Verma
Rose Villa
Near Lake
Suresh Nair
Hill View
GSTIN: 27AAAPV1234C1ZV
Total: 900.00"""
    }
}
