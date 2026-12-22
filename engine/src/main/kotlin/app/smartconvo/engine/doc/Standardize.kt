package app.smartconvo.engine.doc

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.Origin
import app.smartconvo.engine.extract.OcrPages
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.structure.Outline
import app.smartconvo.engine.table.Tables
import java.util.Collections
import java.util.LinkedHashMap

/** Builds the [DoreDoc] view of a stored document. Pure and cached per revision. */
object Standardize {
    private val cache: MutableMap<String, DoreDoc> = Collections.synchronizedMap(object : LinkedHashMap<String, DoreDoc>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, DoreDoc>) = size > 16
    })

    fun of(doc: DocumentRevision): DoreDoc = cache.getOrPut(doc.key) { build(doc) }

    /** For a document not yet in a library (import checks, the cloud round trip, tests). */
    fun of(doc: ExtractedDocument): DoreDoc = build(
        // A fresh id per call: the outline and table caches are keyed by document id.
        DocumentRevision("import-" + java.util.UUID.randomUUID(), 0, doc.name, doc.format, doc.blocks, doc.notes, doc.textBytes, 0L, doc.pageCount),
    )

    private fun build(doc: DocumentRevision): DoreDoc {
        val blocks = doc.blocks
        val levels = headingLevels(doc)
        val outline = outline(doc, levels)
        val partOf = partIndex(blocks.size, outline)
        val listInfo = lists(blocks)
        val nodes = blocks.mapIndexed { i, b ->
            val list = listInfo.items[i]
            val type = when {
                b.kind == BlockKind.HEADING -> NodeType.HEADING
                b.kind == BlockKind.CELL -> NodeType.TABLE_CELL
                b.kind == BlockKind.FIELD -> NodeType.FIELD
                b.kind == BlockKind.FURNITURE -> NodeType.FURNITURE
                list != null -> NodeType.LIST_ITEM
                b.kind == BlockKind.LINE -> NodeType.LINE
                else -> NodeType.PARAGRAPH
            }
            Node(b, type, levels[i], list, partOf[i])
        }
        val (language, scripts) = Language.of(blocks.filter { it.kind != BlockKind.FURNITURE }.joinToString(" ") { it.text })
        return DoreDoc(
            formatVersion = DoreDoc.FORMAT_VERSION,
            name = doc.name,
            format = doc.format,
            language = language,
            scripts = scripts,
            pageCount = doc.pageCount,
            pages = pages(doc),
            blocks = nodes,
            outline = outline,
            tables = tables(doc),
            lists = listInfo.groups,
            notes = doc.notes,
        )
    }

    // ------------------------------------------------------------------ headings and outline

    /**
     * Heading levels: the reader's own level when it gave one (Word styles, HTML h1-h6, PDF heading sizes).
     * Documents stored before levels existed get them from the heading boxes: a taller single-line box is a
     * higher level. Otherwise a heading is level 1.
     */
    private fun headingLevels(doc: DocumentRevision): Array<Int?> {
        val out = arrayOfNulls<Int>(doc.blocks.size)
        val legacy = doc.blocks.filter { it.kind == BlockKind.HEADING && it.level == null && it.box != null && '\n' !in it.text }
        val ranks = legacy.map { Math.round((it.box!!.y1 - it.box.y0) * 2) }.distinct().sortedDescending()
        for ((i, b) in doc.blocks.withIndex()) {
            if (b.kind != BlockKind.HEADING) continue
            out[i] = b.level ?: b.box?.takeIf { '\n' !in b.text && ranks.size > 1 }?.let { (ranks.indexOf(Math.round((it.y1 - it.y0) * 2)) + 1).coerceIn(1, 6) } ?: 1
        }
        return out
    }

    /**
     * The outline tree: the parts the document numbers or titles ([Outline]), each placed under the
     * nearest earlier part of a lower level.
     */
    private fun outline(doc: DocumentRevision, levels: Array<Int?>): List<OutlineNode> {
        val parts = Outline.of(doc).parts
        val stack = ArrayDeque<Int>()
        return parts.mapIndexed { k, p ->
            val level = maxOf(p.level, levels.getOrNull(p.titleBlock) ?: 1)
            while (stack.isNotEmpty() && partLevel(parts, levels, stack.last()) >= level) stack.removeLast()
            val node = OutlineNode(p.number, p.title, level, p.titleBlock, p.body, p.pages, stack.lastOrNull() ?: -1)
            stack.addLast(k)
            node
        }
    }

    private fun partLevel(parts: List<app.smartconvo.engine.structure.Part>, levels: Array<Int?>, k: Int) =
        maxOf(parts[k].level, levels.getOrNull(parts[k].titleBlock) ?: 1)

    /** The innermost part each block falls in: the last part whose title is at or before it. */
    private fun partIndex(n: Int, outline: List<OutlineNode>): Array<Int?> {
        val out = arrayOfNulls<Int>(n)
        var k = -1
        val starts = outline.map { it.titleBlock }
        for (i in 0 until n) {
            while (k + 1 < starts.size && starts[k + 1] <= i) k++
            if (k >= 0) out[i] = k
        }
        return out
    }

    // ------------------------------------------------------------------ lists

    private class ListResult(val items: Array<ListInfo?>, val groups: List<ListNode>)

    /**
     * List items are running-text blocks that start with a marker (bullet, number, letter, roman, tick,
     * box). Consecutive items form one list; furniture between them (a page footer) does not break it.
     * Depth comes from how far an item is indented against the list's other items, or, without boxes,
     * from the order marker kinds first appear in ("1." then "(a)" then "(i)").
     */
    private fun lists(blocks: List<Block>): ListResult {
        val items = arrayOfNulls<ListInfo>(blocks.size)
        val markers = blocks.map { b ->
            if (b.kind == BlockKind.PARAGRAPH || b.kind == BlockKind.LINE) ListMarkers.of(b.text) else null
        }
        val groups = mutableListOf<ListNode>()
        var i = 0
        while (i < blocks.size) {
            if (markers[i] == null) { i++; continue }
            val run = mutableListOf<Int>()
            var j = i
            while (j < blocks.size && (markers[j] != null || blocks[j].kind == BlockKind.FURNITURE)) {
                if (markers[j] != null) run += j
                j++
            }
            val xs = run.mapNotNull { blocks[it].box?.x0 }.let { if (it.size == run.size) it else null }
            val kindOrder = run.map { markers[it]!!.kind }.distinct()
            val indents = xs?.map { Math.round(it / 6f) }?.distinct()?.sorted()
            for ((n, at) in run.withIndex()) {
                val m = markers[at]!!
                val depth = if (indents != null && indents.size > 1) indents.indexOf(Math.round(xs[n] / 6f)) + 1 else kindOrder.indexOf(m.kind) + 1
                items[at] = ListInfo(m.kind.name.lowercase(), m.token.trim(), depth.coerceIn(1, 6))
            }
            val before = (i - 1 downTo 0).firstOrNull { blocks[it].kind != BlockKind.FURNITURE }
            val label = before?.takeIf { b -> blocks[b].text.trimEnd().endsWith(':') || blocks[b].kind == BlockKind.HEADING }
            groups += ListNode(label, run)
            i = j
        }
        return ListResult(items, groups)
    }

    // ------------------------------------------------------------------ tables and pages

    private fun tables(doc: DocumentRevision): List<TableNode> = Tables.of(doc).mapIndexed { k, t ->
        val rows = t.rows.map { r -> TableRowNode(r.cells.map { it?.block?.ordinal }, r.group, false) } +
            t.totals.map { r -> TableRowNode(r.cells.map { it?.block?.ordinal }, r.group, true) }
        TableNode(k, t.title, t.columns, (t.rows + t.totals).mapNotNull { it.page }.distinct().sorted(), rows)
    }

    private fun pages(doc: DocumentRevision): List<PageInfo> {
        val count = doc.pageCount ?: doc.blocks.mapNotNull { it.locator.page }.maxOrNull() ?: return emptyList()
        if (doc.format != DocFormat.PDF) return emptyList()
        val byPage = doc.blocks.filter { it.locator.page != null }.groupBy { it.locator.page!! }
        val legacyOcr = legacyOcrPages(doc)
        return (1..count).map { p ->
            val bs = byPage[p].orEmpty()
            when {
                p in doc.notes.skippedPages || bs.isEmpty() -> PageInfo(p, PageSource.SKIPPED)
                bs.any { it.origin == Origin.CLOUD } -> PageInfo(p, PageSource.CLOUD, bs.mapNotNull { it.confidence }.minOrNull())
                bs.all { it.origin == Origin.OCR } || p in legacyOcr -> PageInfo(p, PageSource.OCR, bs.mapNotNull { it.confidence }.maxOrNull())
                else -> PageInfo(p, PageSource.TYPED)
            }
        }
    }

    /** Documents stored before blocks carried their origin say which pages were scans in a note. */
    private fun legacyOcrPages(doc: DocumentRevision): Set<Int> =
        doc.notes.warnings.firstOrNull { it.startsWith(SCAN_NOTE) }?.removePrefix(SCAN_NOTE)
            ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet() ?: emptySet()

    private const val SCAN_NOTE = "Read from a scan: page "

    /** Confidence below which an OCR block is flagged as unsure. */
    const val UNSURE = OcrPages.UNCLEAR
}
