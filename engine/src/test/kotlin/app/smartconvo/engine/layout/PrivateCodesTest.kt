package app.smartconvo.engine.layout

import app.smartconvo.engine.Box
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A digit that a font keeps under a private code is read as the digit on the page. The price list here is made up. */
class PrivateCodesTest {
    private fun line(text: String, y: Float, font: String = "Arial", x: Float = 50f): List<Glyph> =
        text.mapIndexed { i, c -> Glyph(c.toString(), x + i * 5f, y, 5f, 10f, font) }

    private fun read(text: PdfText): String =
        Importer.extract("Prices.pdf", byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D), PdfTextSource { text }).blocks.joinToString("\n") { it.text }

    @Test
    fun `a price keeps its digit`() {
        val glyphs = line("Kettle price 1\uF03250 rupees", 100f) + line("Lamp price \uF031\uF036\uF030\uF033\uF030 rupees", 130f) +
            line("\uF032", 160f, "ABCDEF+Wingdings-Regular") + line("Prices do not include delivery", 160f, x = 70f)
        val text = read(PdfText(listOf(""), glyphs = listOf(PageGlyphs(600f, 800f, glyphs))))
        assertTrue("Kettle price 1250 rupees" in text, text)
        assertTrue("Lamp price 16030 rupees" in text, text)
        assertTrue("2 Prices" !in text && "2Prices" !in text, text)
    }

    @Test
    fun `the Symbol font has digits but no letters`() {
        fun text(code: String) = PrivateCodes.plain(Glyph(code, 0f, 0f, 5f, 10f, "ABCDEF+SymbolMT")).text
        assertEquals("2", text("\uF032"))
        assertEquals("\uF061", text("\uF061"))
    }

    @Test
    fun `a very long file, read without its fonts, keeps the digits of its numbers`() {
        assertEquals("1250 and 16030, 2,250.50", PrivateCodes.inNumbers("1\uF03250 and \uF031\uF036\uF030\uF033\uF030, \uF032,\uF0325\uF030.50"))
        assertEquals("\uF032 Tea and \uF06E coffee", PrivateCodes.inNumbers("\uF032 Tea and \uF06E coffee"))
        assertTrue("Kettle price 1250 rupees" in read(PdfText(listOf("Kettle price 1\uF03250 rupees\n"))))
    }

    @Test
    fun `the price is found again on the page to be lit`() {
        assertNotNull(SpanBoxes.find(line("Kettle price 1\uF03250", 100f), Box(50f, 90f, 200f, 104f), "price 1250"))
    }
}
