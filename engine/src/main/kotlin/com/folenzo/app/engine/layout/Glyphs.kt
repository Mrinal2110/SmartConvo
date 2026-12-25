package com.folenzo.app.engine.layout

import com.folenzo.app.engine.Box
import kotlin.math.abs

/**
 * One character as the PDF library placed it. [y] is the baseline measured from the top of the page,
 * [size] the font size in points. The phone (PDFBox-Android) and the JVM tests (PDFBox) both fill this.
 */
data class Glyph(val text: String, val x: Float, val y: Float, val w: Float, val size: Float, val font: String)

/** All glyphs of one page, in any order. */
class PageGlyphs(
    val width: Float, val height: Float, val glyphs: List<Glyph>,
    /** Pictures drawn on the page, in the page as it is shown (origin top left). */
    val pictures: List<Picture> = emptyList(),
    /** Characters laid invisibly over the page: a scan that was made searchable already. */
    val hiddenText: Int = 0,
)

/** A picture on a page. The same picture drawn again (a logo on every page) has the same [key]. */
data class Picture(val box: Box, val key: String) {
    companion object {
        /**
         * Where a picture lands: the corners of its unit square under the drawing matrix (PDF order a, b, c, d, e, f), less
         * the crop box's corner, turned the way the page is shown and measured from the top left.
         */
        fun placed(m: FloatArray, cropX: Float, cropY: Float, cropW: Float, cropH: Float, rotation: Int): Box {
            val pts = listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f).map { (u, v) ->
                val x = m[0] * u + m[2] * v + m[4] - cropX
                val y = cropH - (m[1] * u + m[3] * v + m[5] - cropY)
                when (((rotation % 360) + 360) % 360) {
                    90 -> cropH - y to x
                    180 -> cropW - x to cropH - y
                    270 -> y to cropW - x
                    else -> x to y
                }
            }
            return Box(pts.minOf { it.first }, pts.minOf { it.second }, pts.maxOf { it.first }, pts.maxOf { it.second })
        }
    }
}

/** A word built from glyphs by their real gaps, not by the PDF library's guessed spaces. */
data class Word(
    val text: String, val x0: Float, val x1: Float, val y: Float, val size: Float, val font: String,
    /** True when only a gap (no space character) separates this word from the one before it. */
    val gapOnly: Boolean = false,
) {
    val top: Float get() = y - size * 0.8f
    val bottom: Float get() = y + size * 0.25f
}

/** Words of one baseline, left to right, cut into chunks where the gap is wider than a few spaces. */
class Line(val words: List<Word>, val typed: Set<String> = emptySet()) {
    val y: Float = words.map { it.y }.average().toFloat()
    val size: Float = words.map { it.size }.sorted()[words.size / 2]
    val x0: Float get() = words.first().x0
    val x1: Float get() = words.last().x1
    val text: String get() = words.joinToString(" ") { it.text }
    val chunks: List<List<Word>> by lazy { chunk(words, typed) }

    /** Chunks of the template text only: typed-in values sit inside blanks and never make a column. */
    val frame: List<List<Word>> by lazy {
        if (typed.isEmpty()) chunks else chunk(words.filter { DocumentLayout.family(it.font) !in typed }).ifEmpty { chunks }
    }

    companion object {
        /** A gap of about two and a half spaces or more separates layout chunks (columns, cells, label | value). */
        fun chunk(words: List<Word>, typed: Set<String> = emptySet()): List<List<Word>> {
            val out = mutableListOf<MutableList<Word>>()
            for (w in words) {
                val last = out.lastOrNull()?.last()
                // The blank a form value was typed into is not a layout gap ("you will pay Rs ____25000.00____ per month").
                val blank = typed.isNotEmpty() && (DocumentLayout.family(w.font) in typed || DocumentLayout.family(last?.font ?: "") in typed)
                val limit = if (blank) 9f else CHUNK_GAP
                if (last == null || w.x0 - last.x1 > limit * minOf(w.size, last.size)) out += mutableListOf(w) else out.last() += w
            }
            return out
        }

        const val CHUNK_GAP = 0.9f
    }
}

object Words {
    /**
     * Glyphs a reader can see. Text drawn off the page or too small to read (under half a point) is hidden
     * text: never shown, so never answered from. Hidden-text tricks in shared PDFs use exactly these.
     * Invisible OCR text laid over a scan is kept: that is the page's real words.
     */
    fun visible(page: PageGlyphs): List<Glyph> {
        if (page.width <= 0f || page.height <= 0f) return page.glyphs.filter { it.text.isNotEmpty() && it.size > 0.5f }
        // Rotated pages report positions already turned while the page size is not, so bound both axes by
        // the longer side: only text clearly outside the sheet counts as off the page.
        val side = maxOf(page.width, page.height); val m = side * 0.02f
        return page.glyphs.filter { g ->
            g.text.isNotEmpty() && g.size > 0.5f &&
                g.x + g.w >= -m && g.x <= side + m && g.y >= -m && g.y - g.size <= side + m
        }
    }

    /** Groups glyphs into lines (same baseline) and words (gaps), re-joining letter-spaced form text. */
    fun lines(page: PageGlyphs): List<Line> {
        val gs = visible(page).sortedWith(compareBy({ it.y }, { it.x }))
        val rows = mutableListOf<MutableList<Glyph>>()
        for (g in gs) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.last().y - g.y) <= 0.35f * minOf(g.size, row.last().size).coerceAtLeast(2f)) row += g
            else {
                // Text drawn out of order (a superscript, a later text run) may belong to an earlier line.
                val match = rows.asReversed().take(4).firstOrNull { r -> abs(r.last().y - g.y) <= 0.35f * minOf(g.size, r.last().size) }
                if (match != null) match += g else rows += mutableListOf(g)
            }
        }
        return attachRaised(rows).map { r ->
            val row = dropHiddenSpaces(r.sortedBy { it.x })
            Ligatures.repair(joinRaised(words(row)), explicitSpaces = row.any { it.text == " " })
        }.filter { it.isNotEmpty() }.map { Line(it) }.sortedBy { it.y }
    }

    /**
     * Small text set just above or below a line (the "th" of 11th, a footnote mark, a chemical index) is
     * part of that line, not a line of its own.
     */
    private fun attachRaised(rows: MutableList<MutableList<Glyph>>): List<List<Glyph>> {
        fun size(r: List<Glyph>) = r.map { it.size }.sorted()[r.size / 2]
        fun y(r: List<Glyph>) = r.map { it.y }.sorted()[r.size / 2]
        val out = rows.map { it.toMutableList() }.toMutableList()
        val gone = HashSet<Int>()
        for ((i, r) in out.withIndex()) {
            if (r.size > 6) continue
            val s = size(r); val ry = y(r)
            val x0 = r.minOf { it.x }; val x1 = r.maxOf { it.x + it.w }
            val host = out.withIndex().firstOrNull { (j, t) ->
                if (j == i || j in gone || t.size <= r.size) return@firstOrNull false
                val ts = size(t); val dy = y(t) - ry
                s <= 0.8f * ts && (dy in 0.1f * ts..0.6f * ts || -dy in 0.1f * ts..0.35f * ts) &&
                    t.any { g -> abs(g.x + g.w - x0) < 0.4f * ts || abs(x1 - g.x) < 0.4f * ts }
            } ?: continue
            host.value += r; gone += i
        }
        return out.filterIndexed { i, _ -> i !in gone }
    }

    /** "11" + raised "th" read as "11th"; a raised mark right after a word stays with that word. */
    private fun joinRaised(words: List<Word>): List<Word> {
        val out = mutableListOf<Word>()
        for (w in words) {
            val prev = out.lastOrNull()
            if (prev != null && w.size <= 0.8f * prev.size && w.y < prev.y - 0.1f * prev.size && w.x0 - prev.x1 < 0.15f * prev.size) {
                out[out.size - 1] = prev.copy(text = prev.text + w.text, x1 = w.x1)
            } else out += w
        }
        return out
    }

    /**
     * Spaces of another text layer drawn over real characters (the blank of a form field under its typed
     * value) are not word breaks: a space only counts where it covers no visible character.
     */
    private fun dropHiddenSpaces(row: List<Glyph>): List<Glyph> {
        val ink = row.filter { !it.text.isBlank() }
        if (ink.size == row.size) return row
        return row.filter { g ->
            // Judged by the space's middle: fonts whose boxes run a little wide ("Travel Agent" in some Word PDFs) make a real
            // space touch the letters on both sides, but only a hidden one sits on top of a character.
            !g.text.isBlank() || ink.none { c -> (g.x + g.w / 2).let { mid -> mid > c.x && mid < c.x + c.w } && minOf(c.x + c.w, g.x + g.w) - maxOf(c.x, g.x) > 0.3f * minOf(c.w, g.w).coerceAtLeast(0.5f) }
        }
    }

    /**
     * Splits one baseline into words. Inside a run of one font, the smallest gap is the run's own letter
     * spacing (zero for normal text, a few points for spaced-out form fields such as "J a n u a r y");
     * a word ends where the gap is clearly wider than that, or at a space character.
     */
    private fun words(row: List<Glyph>): List<Word> {
        val out = mutableListOf<Word>()
        var i = 0
        while (i < row.size) {
            // A run: same font and size, no gap wider than a column gap.
            var j = i + 1
            while (j < row.size && row[j].font == row[i].font && abs(row[j].size - row[i].size) < 0.5f &&
                row[j].x - (row[j - 1].x + row[j - 1].w) < 1.6f * row[i].size
            ) j++
            val run = row.subList(i, j)
            val gaps = run.zipWithNext().filter { (a, b) -> !a.text.isBlank() && !b.text.isBlank() }.map { (a, b) -> b.x - (a.x + a.w) }
            val base = gaps.sorted().let { if (it.isEmpty()) 0f else it[(it.size * 0.2).toInt()].coerceAtLeast(0f) }
            val size = run[0].size
            val buf = StringBuilder()
            var x0 = 0f; var x1 = 0f
            var gapOnly = false
            fun flush(nextGapOnly: Boolean = false) {
                val t = buf.toString()
                if (t.isNotBlank()) out += Word(t, x0, x1, run.first().y, size, run.first().font, gapOnly)
                buf.clear()
                gapOnly = nextGapOnly
            }
            for ((k, g) in run.withIndex()) {
                if (g.text.isBlank()) { flush(); continue }
                if (g.text == UNKNOWN) {
                    // A glyph without a character code (a font's own hyphen): keep it as "-" inside a word, else drop it.
                    val next = run.getOrNull(k + 1)
                    if (buf.isNotEmpty() && next != null && next.text.firstOrNull()?.isLetterOrDigit() == true && next.x - (g.x + g.w) < 0.2f * size) {
                        buf.append('-'); x1 = g.x + g.w
                    }
                    continue
                }
                if (buf.isNotEmpty()) {
                    val prev = run[k - 1]
                    val gap = g.x - (prev.x + prev.w)
                    if (prev.text.isBlank()) flush()
                    else if (prev.text != UNKNOWN && gap > base + 0.17f * size) flush(nextGapOnly = true)
                }
                if (buf.isEmpty()) x0 = g.x
                buf.append(Ligatures.plain(g.text).replace(NON_BREAKING_DASHES, "-").replace("\u00AD", ""))
                x1 = g.x + g.w
            }
            flush()
            i = j
        }
        return out
    }

    /** Text of a glyph the PDF gives no character for. */
    const val UNKNOWN = "\uFFFD"

    private val NON_BREAKING_DASHES = Regex("[\\u2010\\u2011\\u2012]")
}
