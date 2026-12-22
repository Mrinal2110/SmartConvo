package app.smartconvo.engine.layout

import app.smartconvo.engine.Box

/**
 * Where a quoted sentence sits on a PDF page, line by line, so Spotlight can light the answer's own words instead of
 * the whole paragraph around them.
 *
 * The page's glyphs are matched to [span] by letters and digits only (spaces, hyphens and the reader's line joins are
 * ignored), inside the cited paragraph's [block] box. Null when the words can't be found there: the caller then lights
 * the paragraph as before, so nothing is ever lit that the answer did not quote.
 */
object SpanBoxes {

    fun find(glyphs: List<Glyph>, block: Box, span: String): List<Box>? {
        val want = key(span)
        if (want.length < 3) return null
        val pad = 2f
        val inside = glyphs.filter { g ->
            val cx = g.x + g.w / 2f
            cx >= block.x0 - pad && cx <= block.x1 + pad && g.y >= block.y0 - pad && g.y - g.size * 0.8f <= block.y1 + pad
        }
        if (inside.isEmpty()) return null
        // Reading order: lines top to bottom (a baseline within half a letter is the same line), then left to right.
        val lines = mutableListOf<MutableList<Glyph>>()
        for (g in inside.sortedBy { it.y }) {
            val line = lines.lastOrNull()
            if (line != null && kotlin.math.abs(line.first().y - g.y) <= maxOf(line.first().size, g.size) * 0.5f) line += g else lines += mutableListOf(g)
        }
        val ordered = lines.flatMap { l -> l.sortedBy { it.x } }
        val lineOf = HashMap<Glyph, Int>()
        lines.forEachIndexed { i, l -> l.forEach { lineOf[it] = i } }
        // One key character per letter or digit, remembering which glyph it came from.
        val sb = StringBuilder(); val owner = ArrayList<Int>()
        ordered.forEachIndexed { i, g -> for (ch in key(PrivateCodes.plain(g).text)) { sb.append(ch); owner += i } }
        val at = sb.indexOf(want)
        if (at < 0 || sb.indexOf(want, at + 1) >= 0) return null
        val hit = ordered.subList(owner[at], owner[at + want.length - 1] + 1)
        return hit.groupBy { lineOf[it] ?: 0 }.toSortedMap().values.map { l ->
            Box(l.minOf { it.x }, l.minOf { it.y - it.size * 0.8f }, l.maxOf { it.x + it.w }, l.maxOf { it.y + it.size * 0.25f })
        }
    }

    /** Letters and digits only, lower case: the same words read from the page or from dore's text compare equal. */
    internal fun key(s: String): String = buildString { for (c in s) if (c.isLetterOrDigit()) append(c.lowercaseChar()) }
}
