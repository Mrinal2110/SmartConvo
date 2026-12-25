package com.folenzo.app.engine.voice

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.engine.ExtractionNotes
import com.folenzo.app.engine.SourceLocator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ListenScriptTest {
    private fun doc(vararg blocks: Block) = DocumentRevision("d", 1, "Lease.pdf", DocFormat.PDF, blocks.toList(), ExtractionNotes(), 0, 0, pageCount = 2)
    private fun b(o: Int, kind: BlockKind, text: String, page: Int = 1, table: Int? = null, row: Int? = null, col: Int? = null) =
        Block(o, kind, text, SourceLocator(page = page, table = table, row = row, column = col))

    @Test fun `passages, headings and tables become parts in reading order`() {
        val parts = ListenScript.build(
            doc(
                b(0, BlockKind.FURNITURE, "Page 1 of 2"),
                b(1, BlockKind.HEADING, "Rent"),
                b(2, BlockKind.PARAGRAPH, "The tenant will pay Rs. 18,500 per month."),
                b(3, BlockKind.CELL, "Item", 2, 1, 0, 0), b(4, BlockKind.CELL, "Amount", 2, 1, 0, 1),
                b(5, BlockKind.CELL, "Deposit", 2, 1, 1, 0), b(6, BlockKind.CELL, "₹55,000", 2, 1, 1, 1),
            ),
        )
        assertEquals(listOf(ListenScript.Kind.HEADING, ListenScript.Kind.TEXT, ListenScript.Kind.ROW, ListenScript.Kind.ROW), parts.map { it.kind })
        assertEquals("Rent.", parts[0].spoken)
        assertEquals("The tenant will pay 18,500 rupees per month.", parts[1].spoken)
        assertEquals("A table with columns Item, Amount.", parts[2].spoken)
        assertEquals("Item: Deposit; Amount: 55,000 rupees.", parts[3].spoken)
        assertEquals(setOf(5, 6), parts[3].ordinals)
        assertEquals(2, parts[3].page)
    }

    @Test fun `voice text skips links and bullets and applies the person's pronunciations`() {
        assertEquals("See link for details.", ListenScript.voice("See https://example.com/a?b=1 for details."))
        assertEquals("Pay on time", ListenScript.voice("• Pay on time"))
        assertEquals("G S T is extra, and so is G S T.", ListenScript.voice("GST is extra, and so is gst.", mapOf("GST" to "G S T")))
        assertEquals("The capacity is 5,000 milliamp hours.", ListenScript.voice("The capacity is 5,000 mAh."))
    }

    @Test fun `long passages split on sentence ends`() {
        val text = (1..60).joinToString(" ") { "Sentence number $it ends here." }
        val parts = ListenScript.chunks(text, max = 200)
        assertTrue(parts.all { it.length <= 200 })
        assertTrue(parts.all { it.endsWith(".") })
        assertEquals(text, parts.joinToString(" "))
    }

    @Test fun `the voice position maps to a word on screen`() {
        val same = ListenScript.Part(0, 0, setOf(0), 1, ListenScript.Kind.TEXT, "Pay the rent today", "Pay the rent today")
        assertEquals("rent", same.shown.substring(ListenScript.wordAt(same, 8)!!))
        val expanded = ListenScript.Part(0, 0, setOf(0), 1, ListenScript.Kind.TEXT, "It is 5 kg in total", "It is 5 kilograms in total")
        assertEquals("total", expanded.shown.substring(ListenScript.wordAt(expanded, expanded.spoken.indexOf("total"))!!))
    }

    @Test fun `time left`() {
        val p = ListenScript.Part(0, 0, setOf(0), 1, ListenScript.Kind.TEXT, "x", (1..320).joinToString(" ") { "word" })
        assertEquals(2, ListenScript.minutesLeft(listOf(p), 0, 1f))
        assertEquals(1, ListenScript.minutesLeft(listOf(p), 0, 2f))
        assertEquals("1 h 05 min", ListenScript.durationLabel(65))
    }
}
