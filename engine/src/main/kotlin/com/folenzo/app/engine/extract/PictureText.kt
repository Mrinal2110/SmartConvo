package com.folenzo.app.engine.extract

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.Box
import com.folenzo.app.engine.ExtractedDocument
import com.folenzo.app.engine.Origin
import com.folenzo.app.engine.SourceLocator
import com.folenzo.app.engine.layout.DocumentLayout
import com.folenzo.app.engine.layout.PageGlyphs
import com.folenzo.app.engine.layout.Words

/** A part of a page (0-based [page]) covered by a picture that may hold words, in points from the top left. */
data class PictureArea(val page: Int, val box: Box)

/** What the reader found in one picture; words are in page points like the typed text. */
data class PictureWords(val area: PictureArea, val words: List<OcrWord>)

/**
 * Words inside pictures on pages that also have typed text (a poster in a notice, a price list pasted as a picture, a
 * screenshot in a letter). Only the picture's part of the page is read, and its words are added as blocks of their own
 * where the picture stands, marked as read from an image. The typed text around them is not touched.
 */
object PictureText {
    /**
     * The pictures worth reading, in reading order. Left out: pages that are read whole as scans, scans that already
     * carry hidden text, small icons, and a picture seen before (a logo on every page is read once).
     */
    fun areas(pages: List<PageGlyphs>): List<PictureArea> {
        val seen = HashSet<String>()
        return pages.flatMapIndexed { i, page ->
            if (page.pictures.isEmpty() || OcrPages.needsOcr(page)) return@flatMapIndexed emptyList()
            val (w, h) = shownSize(page)
            val fresh = page.pictures.filter { seen.add(it.key) }.mapNotNull { clip(it.box, w, h) }
            joinStrips(fresh).filter { b ->
                val bw = b.x1 - b.x0; val bh = b.y1 - b.y0
                minOf(bw, bh) >= MIN_SHORT && maxOf(bw, bh) >= MIN_LONG && !(page.hiddenText >= HIDDEN && bw * bh >= w * h / 2)
            }.let(::outermost).sortedWith(compareBy({ it.y0 }, { it.x0 })).map { PictureArea(i, it) }
        }
    }

    /** The page as shown: a picture may reach past the unturned page's size when the page is turned. */
    private fun shownSize(p: PageGlyphs): Pair<Float, Float> = maxOf(p.width, p.pictures.maxOf { it.box.x1 }.coerceAtMost(p.height)) to maxOf(p.height, p.pictures.maxOf { it.box.y1 }.coerceAtMost(p.width))

    private fun clip(b: Box, w: Float, h: Float): Box? =
        Box(b.x0.coerceIn(0f, w), b.y0.coerceIn(0f, h), b.x1.coerceIn(0f, w), b.y1.coerceIn(0f, h)).takeIf { it.x1 > it.x0 && it.y1 > it.y0 }

    /** Scanners and design tools cut one picture into strips; strips that touch along a whole side are one picture. */
    private fun joinStrips(boxes: List<Box>): List<Box> {
        val out = boxes.toMutableList()
        if (out.size > MAX_STRIPS) return out
        var joined = true
        while (joined) {
            joined = false
            search@ for (a in out.indices) for (b in a + 1 until out.size) {
                val p = out[a]; val q = out[b]
                fun near(x: Float, y: Float) = kotlin.math.abs(x - y) <= 1.5f
                val stacked = near(p.x0, q.x0) && near(p.x1, q.x1) && (near(p.y1, q.y0) || near(q.y1, p.y0))
                val beside = near(p.y0, q.y0) && near(p.y1, q.y1) && (near(p.x1, q.x0) || near(q.x1, p.x0))
                if (stacked || beside) { out[a] = p.union(q); out.removeAt(b); joined = true; break@search }
            }
        }
        return out
    }

    /** A picture lying inside another is read with it. */
    private fun outermost(boxes: List<Box>): List<Box> = boxes.distinct().let { all ->
        all.filter { b -> all.none { o -> o !== b && o.x0 <= b.x0 + 1 && o.y0 <= b.y0 + 1 && o.x1 >= b.x1 - 1 && o.y1 >= b.y1 - 1 } }
    }

    /** Puts the words read in pictures into the document, or notes which pages still have pictures to read. */
    internal fun add(doc: ExtractedDocument, text: PdfText): ExtractedDocument {
        val pages = text.glyphs ?: return doc
        val areas = areas(pages)
        if (areas.isEmpty()) return doc
        val read = text.pictures ?: return doc.copy(notes = doc.notes.copy(picturePages = areas.map { it.page + 1 }.distinct()))
        var blocks = doc.blocks
        val unclear = ArrayList<String>()
        for (p in read.sortedWith(compareBy({ it.area.page }, { it.area.box.y0 }, { it.area.box.x0 }))) {
            val page = pages.getOrNull(p.area.page) ?: continue
            val words = OcrRepair.repair(fresh(p.words, page))
            if (!worthKeeping(words)) continue
            unclear += doubtful(words)
            blocks = insert(blocks, p.area, blocksOf(words, page.width, page.height, p.area.page + 1))
        }
        val left = areas.filter { a -> read.none { it.area == a } }.map { it.page + 1 }.distinct()
        val warnings = doc.notes.warnings + listOfNotNull(
            if (left.isNotEmpty()) "Words in pictures on page ${left.joinToString(", ")} weren't read." else null,
            unclearNote(unclear),
        )
        return doc.copy(blocks = blocks, notes = doc.notes.copy(warnings = warnings, skippedPages = doc.notes.skippedPages.filter { s -> blocks.none { it.locator.page == s } }))
    }

    /** Words that aren't typed on the page already: a caption printed over the picture is read by both. */
    private fun fresh(words: List<OcrWord>, page: PageGlyphs): List<OcrWord> {
        val typed = Words.lines(page).flatMap { it.words }
        return words.filter { w ->
            val cx = (w.left + w.right) / 2; val cy = (w.top + w.bottom) / 2
            readable(w) && typed.none { t -> cx in t.x0..t.x1 && cy in t.top..t.bottom }
        }
    }

    internal fun readable(w: OcrWord) = w.confidence >= JUNK && w.text.any { it.isLetterOrDigit() }

    /** Amounts, dates and numbers the reader wasn't sure of. */
    internal fun doubtful(words: List<OcrWord>): List<String> = words.filter { it.confidence < OcrPages.UNCLEAR && OcrPages.isKeyValue(it.text) }.map { it.text.trim() }

    internal fun unclearNote(unclear: List<String>): String? = if (unclear.isEmpty()) null else "Unclear in a picture: " + unclear.distinct().take(12).joinToString(", ")

    /** A photo without words gives a few stray letters; real text gives words the reader is sure of. */
    internal fun worthKeeping(words: List<OcrWord>): Boolean {
        val real = words.count { it.confidence >= OcrPages.UNCLEAR && it.text.count(Char::isLetterOrDigit) >= 2 }
        return real >= 1 && real * 2 >= words.size
    }

    /** The picture's words laid out on their own, so a price list in a picture is a table like any other. */
    internal fun blocksOf(words: List<OcrWord>, width: Float, height: Float, pageNo: Int?): List<Block> {
        val glyphs = OcrPages.glyphs(words, width, height)
        val read = DocumentLayout.read(listOf(glyphs)).blocks.ifEmpty {
            // Too few letters for the page reader ("SALE 20%"): one line of text each.
            Words.lines(glyphs).mapIndexed { i, l -> Block(i, BlockKind.PARAGRAPH, l.text, SourceLocator(page = 1), DocumentLayout.box(l.words)) }
        }
        val sure = words.map { it.confidence }.average().toFloat()
        val doubtful = doubtful(words)
        return read.map { b ->
            b.copy(
                // A title inside a picture is not a heading of the document.
                kind = if (b.kind == BlockKind.HEADING || b.kind == BlockKind.FURNITURE) BlockKind.PARAGRAPH else b.kind,
                level = null, section = null, origin = Origin.OCR,
                confidence = if (doubtful.any { it in b.text }) OcrPages.UNCLEAR / 2 else sure,
                locator = b.locator.copy(page = pageNo, heading = null, lineStart = null, lineEnd = null),
            )
        }
    }

    /** Puts [added] after the last block that stands above the picture, never inside a table. */
    private fun insert(blocks: List<Block>, area: PictureArea, added: List<Block>): List<Block> {
        if (added.isEmpty()) return blocks
        val pageNo = area.page + 1
        val here = blocks.indices.filter { blocks[it].locator.page == pageNo && blocks[it].kind != BlockKind.FURNITURE }
        val above = here.lastOrNull { i -> blocks[i].box?.let { b -> (b.y0 + b.y1) / 2 < area.box.y0 + 2 && b.x0 < area.box.x1 && b.x1 > area.box.x0 } == true }
        var at = when {
            above != null -> above + 1
            here.any { blocks[it].box != null } -> here.first()
            here.isNotEmpty() -> here.last() + 1
            else -> blocks.indexOfLast { (it.locator.page ?: 0) <= pageNo } + 1
        }
        while (at in 1 until blocks.size && blocks[at].kind == BlockKind.CELL && blocks[at - 1].kind == BlockKind.CELL && blocks[at].locator.table == blocks[at - 1].locator.table) at++
        val before = blocks.getOrNull(at - 1)?.takeIf { it.locator.page == pageNo }
        val tables = (blocks.mapNotNull { it.locator.table }.maxOrNull() ?: -1) + 1
        val placed = added.map { b -> b.copy(section = before?.section, locator = b.locator.copy(heading = before?.locator?.heading, table = b.locator.table?.plus(tables))) }
        val out = (blocks.subList(0, at) + placed + blocks.subList(at, blocks.size)).toMutableList()
        // Paragraphs of the page are counted again, with the picture's among them.
        var para = 0
        for (i in out.indices) {
            var l = out[i].locator
            if (l.page == pageNo && l.paragraph != null) l = l.copy(paragraph = para++)
            out[i] = out[i].copy(ordinal = i, locator = l)
        }
        return out
    }

    internal const val MIN_SHORT = 14f
    internal const val MIN_LONG = 40f
    private const val HIDDEN = 20
    private const val JUNK = 0.35f
    private const val MAX_STRIPS = 200
}
