package com.folenzo.app.engine

import com.folenzo.app.engine.index.Text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Hindi (Devanagari) words keep their vowel signs, and Indian digits read as 0-9. */
class IndicTextTest {
    @Test
    fun hindiWordsStayWhole() {
        assertEquals(listOf("किराया"), Text.tokens("किराया"))
        assertEquals(listOf("मासिक", "किराया", "देय", "है"), Text.tokens("मासिक किराया देय है।"))
    }

    @Test
    fun vowelSignsStillTellWordsApart() {
        assertNotEquals(Text.tokens("कुल"), Text.tokens("कल"))
    }

    @Test
    fun indianDigitsReadAsNumbers() {
        assertEquals(Text.tokens("₹12,000"), Text.tokens("₹१२,०००"))
        assertEquals(listOf("15"), Text.tokens("१५"))
    }

    @Test
    fun latinAccentsAreStillDropped() {
        assertEquals(Text.tokens("cafe"), Text.tokens("Café"))
    }
}
