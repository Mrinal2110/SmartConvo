package app.smartconvo.ui

import app.smartconvo.engine.Box
import app.smartconvo.engine.Citation
import app.smartconvo.engine.SourceLocator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spotlight step 1: a source is only marked when the quoted words are still there, and lands on the right spot. */
class SourceJumpTest {
    private val text = "The first shuttle leaves Pine Lodge at 5:40 am."
    private fun cite(start: Int, end: Int, block: String = text) =
        Citation("d1", 1, "Guide.pdf", 3, SourceLocator(page = 2), start, end, block)

    @Test fun samePassageMatches() {
        val at = text.indexOf("5:40 am")
        assertTrue(SourceJump.matches(text, cite(at, at + 7)))
    }

    @Test fun replacedOrRemovedFileDoesNotMatch() {
        val at = text.indexOf("5:40 am")
        assertFalse(SourceJump.matches(null, cite(at, at + 7)))
        assertFalse(SourceJump.matches("The first shuttle leaves Pine Lodge at 6:10 am.", cite(at, at + 7)))
    }

    @Test fun outOfRangeSpanDoesNotMatch() {
        assertFalse(SourceJump.matches("short", cite(30, 37)))
        assertFalse(SourceJump.matches(text, cite(10, 5)))
    }

    @Test fun boxScalesFromPointsToTheDrawnPage() {
        // A4 page (595 x 842 pt) drawn at 1190 x 1684 px: everything doubles.
        val r = SourceJump.onPage(Box(72f, 100f, 300f, 120f), 595f, 842f, 1190f, 1684f)
        assertArrayEquals(floatArrayOf(144f, 200f, 600f, 240f), r, 0.01f)
    }

    @Test fun boxIsKeptOnThePage() {
        val r = SourceJump.onPage(Box(-5f, 830f, 700f, 900f), 595f, 842f, 595f, 842f)
        assertArrayEquals(floatArrayOf(0f, 830f, 595f, 842f), r, 0.01f)
    }
}
