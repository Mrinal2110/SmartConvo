package app.smartconvo.engine.layout

import app.smartconvo.engine.extract.PdfText

/**
 * Some PDF fonts keep their characters under private codes: "2" at U+F032, the plain code plus F000. Left as it is, that
 * digit shows as a blank, and a price of 1250 looks like 150. Read here as the character the page shows.
 */
object PrivateCodes {
    private val CODES = '\uF021'..'\uF07E'

    /** Fonts whose characters are pictures: a bullet of theirs is not the digit or letter that shares its code. */
    private val PICTURE_FONT = Regex("dings|dingbat|awesome|icon", RegexOption.IGNORE_CASE)

    /** The Symbol font has real digits, but Greek letters and signs where others have letters. */
    private val SYMBOL_FONT = Regex("symbol", RegexOption.IGNORE_CASE)
    private val DIGITS = '\uF030'..'\uF039'

    /** Page text without its fonts: only a digit in a number is certain, so anything else stays as it is. */
    private val NUMBER = Regex("[\\d\\uF030-\\uF039][\\d\\uF030-\\uF039.,]*[\\d\\uF030-\\uF039]")

    fun plain(text: PdfText): PdfText = text.copy(pages = text.pages.map(::inNumbers), glyphs = text.glyphs?.map(::plain))

    fun plain(g: Glyph): Glyph =
        if (g.text.none { it in CODES } || PICTURE_FONT.containsMatchIn(g.font)) g
        else if (SYMBOL_FONT.containsMatchIn(g.font) && g.text.any { it in CODES && it !in DIGITS }) g
        else g.copy(text = decode(g.text))

    private fun plain(p: PageGlyphs): PageGlyphs =
        if (p.glyphs.none { g -> g.text.any { it in CODES } }) p
        else PageGlyphs(p.width, p.height, p.glyphs.map(::plain), p.pictures, p.hiddenText)

    internal fun inNumbers(page: String): String = if (page.none { it in CODES }) page else NUMBER.replace(page) { decode(it.value) }

    private fun decode(s: String): String = s.map { if (it in CODES) it - 0xF000 else it }.joinToString("")
}
