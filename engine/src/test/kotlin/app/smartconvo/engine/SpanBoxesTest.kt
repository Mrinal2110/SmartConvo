package app.smartconvo.engine

import app.smartconvo.engine.layout.Glyph
import app.smartconvo.engine.layout.SpanBoxes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpanBoxesTest {
    /** Lays out [lines] as 10 pt glyphs, 6 pt wide, starting at x 50, one line every 14 pt from y 100. */
    private fun page(vararg lines: String): List<Glyph> = lines.flatMapIndexed { i, l ->
        l.mapIndexedNotNull { j, c -> if (c == ' ') null else Glyph(c.toString(), 50f + j * 6f, 100f + i * 14f, 6f, 10f, "Helvetica") }
    }

    private val block = Box(40f, 90f, 600f, 160f)

    @Test fun litsOnlyTheQuotedSentenceAcrossTwoLines() {
        val g = page(
            "Annual leave is 24 days a year. Sick leave needs a",
            "doctor's note when longer than 3 days. Notice is 60 days.",
        )
        val boxes = assertNotNull(SpanBoxes.find(g, block, "Sick leave needs a doctor's note when longer than 3 days."))
        assertEquals(2, boxes.size)
        // Starts at "Sick", not at the start of the paragraph.
        assertEquals(50f + "Annual leave is 24 days a year. ".length * 6f, boxes[0].x0)
        // Ends after "days." on the second line, before "Notice".
        assertTrue(boxes[1].x1 <= 50f + "doctor's note when longer than 3 days.".length * 6f + 0.1f)
    }

    @Test fun nothingWhenTheWordsAreNotThere() {
        assertNull(SpanBoxes.find(page("Annual leave is 24 days a year."), block, "Notice period is 60 days"))
    }

    @Test fun nothingWhenTheWordsAreOutsideTheParagraph() {
        assertNull(SpanBoxes.find(page("Annual leave is 24 days a year."), Box(40f, 300f, 600f, 340f), "Annual leave"))
    }

    @Test fun nothingWhenTheQuoteIsAmbiguous() {
        assertNull(SpanBoxes.find(page("Pay rent. Pay rent."), block, "Pay rent"))
    }
}
