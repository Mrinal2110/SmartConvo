package app.smartconvo.engine.extract

import app.smartconvo.engine.layout.Glyph
import app.smartconvo.engine.layout.PageGlyphs

/** One word recognised on a page image, with its box in page points (origin top left). */
data class OcrWord(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Turns recognised words from a scanned page into the same glyphs a typed PDF gives, so the layout
 * reader (columns, tables, label | value pairs, headings by size) works on scans unchanged: one document
 * model for typed and scanned pages. Each word's box is shared out between its characters.
 */
object OcrPages {
    const val FONT = "OCR"

    /** A page needs OCR when it has (almost) no text layer: a scan or a photo inside a PDF. */
    fun needsOcr(page: PageGlyphs): Boolean = page.glyphs.count { it.text.isNotBlank() } < MIN_GLYPHS

    fun glyphs(words: List<OcrWord>, width: Float, height: Float): PageGlyphs {
        val out = ArrayList<Glyph>(words.sumOf { it.text.length })
        for (w in words) {
            val t = w.text.trim()
            if (t.isEmpty() || w.right <= w.left || w.bottom <= w.top) continue
            val h = w.bottom - w.top
            val cw = (w.right - w.left) / t.length
            // Baseline a little above the box bottom (descenders); size from the box height.
            val base = w.bottom - h * 0.2f
            val size = (h * 0.9f).coerceAtLeast(4f)
            t.forEachIndexed { i, ch -> out += Glyph(ch.toString(), w.left + i * cw, base, cw, size, FONT) }
        }
        return PageGlyphs(width, height, out)
    }

    /**
     * Fills the pages that had no text layer with recognised text. [ocr] maps a 0-based page index to its
     * words; pages it does not cover stay as they were.
     */
    fun merge(text: PdfText, ocr: Map<Int, List<OcrWord>>): PdfText {
        val glyphs = text.glyphs ?: return text
        if (ocr.isEmpty()) return text
        val pages = glyphs.mapIndexed { i, pg -> ocr[i]?.let { glyphs(it, pg.width, pg.height) } ?: pg }
        val plain = text.pages.mapIndexed { i, s -> ocr[i]?.let { ws -> lines(ws) } ?: s }
        return text.copy(pages = plain, glyphs = pages, ocrPages = (text.ocrPages + ocr.keys.map { it + 1 }).distinct().sorted())
    }

    /** Words in reading order as plain lines (for the plain-text fallback). */
    private fun lines(words: List<OcrWord>): String {
        val sorted = words.sortedWith(compareBy({ it.top }, { it.left }))
        val out = StringBuilder()
        var lastBottom = Float.NEGATIVE_INFINITY
        var lastTop = Float.NEGATIVE_INFINITY
        for (w in sorted) {
            val sameLine = w.top < lastBottom - (lastBottom - lastTop) * 0.5f
            if (out.isNotEmpty()) out.append(if (sameLine) ' ' else '\n')
            out.append(w.text)
            if (!sameLine) { lastTop = w.top; lastBottom = w.bottom }
        }
        return out.toString()
    }

    private const val MIN_GLYPHS = 20
}
