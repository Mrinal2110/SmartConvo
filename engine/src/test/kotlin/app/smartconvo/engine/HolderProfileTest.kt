package app.smartconvo.engine

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The document profile on a bank statement whose two-column header puts the bank's branch address between the
 * holder's address lines. Every wording here failed before the profile existed (reported from a real phone).
 */
class HolderProfileTest {
    private val text = """Mandapaka Mrinal
# FLAT NO-502, D BLOCK,AGRAHARA DASARAHALLI,MAGADI

PPBL Noida branch, Skymark One, Sector-98, Noida- Uttar Pradesh, India GSTIN - 09AAICP7470Q1ZG

ROAD,BANGALORE NORTH,BANGALORE,RAHEJA PARK,BASAVESHWARANAGAR,AGRAHARA KARNATAKA,INDIA,560079
7093260903 , mrinal.myindia@gmail.com

CKYC ID: XXXXXXXXXX5175*

Account statement for: 01 Nov 2023 to 30 Nov 2023 ACCOUNT OPENED ON: 1st Nov 2017

OPENING BALANCE: Rs. 16,305.03

TOTAL DEPOSIT: Rs. 62,206.00

TOTAL WITHDRAWAL: Rs. 75,432.72

CLOSING BALANCE: Rs. 3,078.31

ACCOUNT NUMBER: 917093260903

ACCOUNT TYPE: SAVINGS

IFSC: PYTM0123456

NOMINEE: LAKSHMI
"""
    private fun engine() = AnswerEngine(ConversationSuite.libraryOf(listOf("Statement Nov 23.txt" to text.toByteArray())))
    private val address = "Flat NO-502, D Block, Agrahara Dasarahalli, Magadi Road, Bangalore North, Bangalore, Raheja Park, Basaveshwaranagar, Agrahara Karnataka, India, 560079."

    @Test fun `whose document it is`() {
        val e = engine()
        assertEquals("It's Mandapaka Mrinal's statement.", e.ask("Whose statement is this?").display)
        assertEquals("Mandapaka Mrinal.", e.ask("What is the account holder name?").display)
        assertEquals("Mandapaka Mrinal.", e.ask("account holder name").display)
    }

    @Test fun `the holder's address joined across the bank's column`() {
        for (q in listOf("Any address on the file?", "What is the address?", "What's my address?", "Where do I live?", "address")) {
            assertEquals(address, engine().ask(q).display, q)
        }
    }

    @Test fun `phone is not the account number`() {
        assertEquals("7093260903.", engine().ask("Phone number?").display)
        assertEquals("7093260903.", engine().ask("What's my mobile number?").display)
    }

    @Test fun `email and labelled fields still work`() {
        val e = engine()
        assertEquals("mrinal.myindia@gmail.com.", e.ask("Email?").display)
        assertEquals("Nominee: LAKSHMI.", e.ask("Who is the nominee?").display)
    }

    @Test fun `every profile answer cites the text it came from`() {
        val e = engine()
        for (q in listOf("Whose statement is this?", "What is the address?", "Phone number?")) {
            val a = e.ask(q)
            assert(a.citations.isNotEmpty()) { q }
        }
    }
}
