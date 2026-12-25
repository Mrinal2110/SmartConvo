package com.folenzo.app.engine.extract

import com.folenzo.app.engine.layout.Glyph
import com.folenzo.app.engine.layout.PageGlyphs

/** One word recognised on a page image, with its box in page points (origin top left) and the reader's confidence (0..1). */
data class OcrWord(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val confidence: Float = 1f)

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
        // Words on one printed line share a baseline. Boxes differ ("Description" hangs lower than "Date" because of
        // the p), so words whose boxes overlap mostly in height are put on the line's median baseline; otherwise a
        // header row splits and its cells come out of order.
        val lineBase = HashMap<OcrWord, Float>()
        val rightEnd = HashMap<OcrWord, Float>()
        val sorted = words.filter { it.text.isNotBlank() && it.right > it.left && it.bottom > it.top }.sortedBy { (it.top + it.bottom) / 2 }
        var line = mutableListOf<OcrWord>()
        fun close() {
            if (line.isEmpty()) return
            val b = line.map { it.bottom - (it.bottom - it.top) * 0.2f }.sorted()[line.size / 2]
            line.forEach { lineBase[it] = b }
            // A box now and then reaches into the next word, which would mix up their letters: it ends just before that word.
            line.sortedBy { it.left }.zipWithNext { p, q -> if (p.right > q.left && q.left > p.left && q.right > p.right - (p.right - p.left) * 0.1f) rightEnd[p] = maxOf(q.left - (q.bottom - q.top) * 0.25f, p.left + (q.left - p.left) * 0.6f) }
            line = mutableListOf()
        }
        for (w in sorted) {
            if (line.isNotEmpty()) {
                // Against the line's own extent (its median box), so a slow drift can't chain two rows together.
                val top = line.map { it.top }.sorted()[line.size / 2]; val bottom = line.map { it.bottom }.sorted()[line.size / 2]
                val overlap = minOf(bottom, w.bottom) - maxOf(top, w.top)
                if (overlap < 0.6f * minOf(bottom - top, w.bottom - w.top)) close()
            }
            line += w
        }
        close()
        for (w in words) {
            val t = w.text.trim()
            if (t.isEmpty() || w.right <= w.left || w.bottom <= w.top) continue
            val h = w.bottom - w.top
            val cw = ((rightEnd[w] ?: w.right) - w.left) / t.length
            // Baseline: the line's shared one (a little above the box bottoms, for descenders); size from the box height.
            val base = lineBase[w] ?: (w.bottom - h * 0.2f)
            val size = (h * 0.9f).coerceAtLeast(4f)
            t.forEachIndexed { i, ch -> out += Glyph(ch.toString(), w.left + i * cw, base, cw, size, FONT) }
        }
        return PageGlyphs(width, height, out)
    }

    /**
     * Fills the pages that had no text layer with recognised text. [ocr] maps a 0-based page index to its
     * words; pages it does not cover stay as they were.
     */
    fun merge(text: PdfText, ocr: Map<Int, List<OcrWord>>, unread: List<Int> = emptyList(), repair: Boolean = true): PdfText {
        val glyphs = text.glyphs ?: return text
        val withUnread = text.copy(unreadScanPages = (text.unreadScanPages + unread.map { it + 1 }).distinct().sorted())
        if (ocr.isEmpty()) return withUnread
        val ocr = if (repair) ocr.mapValues { (_, ws) -> OcrRepair.repair(ws) } else ocr
        val pages = glyphs.mapIndexed { i, pg -> ocr[i]?.let { glyphs(it, pg.width, pg.height) } ?: pg }
        val plain = text.pages.mapIndexed { i, s -> ocr[i]?.let { ws -> lines(ws) } ?: s }
        val unclear = ocr.values.flatten().filter { it.confidence < UNCLEAR && isKeyValue(it.text) }.map { it.text.trim() }
        return withUnread.copy(
            pages = plain, glyphs = pages,
            ocrPages = (text.ocrPages + ocr.keys.map { it + 1 }).distinct().sorted(),
            unclearWords = (text.unclearWords + unclear).distinct().take(MAX_UNCLEAR),
            ocrConfidence = text.ocrConfidence + ocr.filterValues { it.isNotEmpty() }.map { (i, ws) -> (i + 1) to ws.map { it.confidence }.average().toFloat() },
        )
    }

    /**
     * A page was read but gave (almost) nothing usable although it has ink: handwriting, or a script the
     * bundled reader does not cover (it reads Latin letters; Tamil, Telugu, Kannada, Bengali are not read).
     */
    fun looksUnread(words: List<OcrWord>, inkShare: Double): Boolean {
        if (inkShare < 0.004) return false // a blank page
        val real = words.count { w -> w.text.count { it.isLetterOrDigit() } >= 3 && w.confidence >= UNCLEAR }
        return real < 5 || real < words.size * 0.3
    }

    /** Amounts, dates and IDs: the values an answer depends on, worth flagging when the scan is unclear. */
    internal fun isKeyValue(t: String) = t.any { it.isDigit() } && t.count { it.isLetterOrDigit() } >= 2

    /** Below this ML Kit confidence a word is treated as unclear. */
    const val UNCLEAR = 0.6f
    private const val MAX_UNCLEAR = 12
    /** Warning prefix on the document; answers that use one of these words say the scan is unclear. */
    const val UNCLEAR_NOTE = "Unclear in the scan: "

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
