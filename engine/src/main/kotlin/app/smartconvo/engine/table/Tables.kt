package app.smartconvo.engine.table

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.Text

/** One cell: its text and the block it was read from (for citations and the page box). */
class TableCell(val text: String, val block: Block, val doc: DocumentRevision)

/**
 * A row of a table. [number] counts data rows only, from 1, across pages. [group] is the group title the row
 * sits under ("CLEANING"); [filled] marks columns whose value was carried down from a merged cell above.
 */
class TableRow(
    val number: Int,
    val cells: List<TableCell?>,
    val page: Int?,
    val group: String?,
    val filled: Set<Int> = emptySet(),
) {
    fun text(col: Int): String? = cells.getOrNull(col)?.text?.takeIf { it.isNotBlank() }
    /** The row's name: its first text cell (the item, the description, the date). */
    val label: String get() = cells.firstOrNull { it != null && !Money.isMoney(it.text) }?.text?.lineSequence()?.first().orEmpty()
}

/**
 * A table as the layout reader found it: column names, data rows, and the rows that are not data
 * (Subtotal / Total / Amount due) kept apart so they are never added twice.
 */
class DocTable(
    val doc: DocumentRevision,
    /** 0-based table number inside the document, as in the block locators. */
    val number: Int,
    val title: String?,
    val columns: List<String>,
    val rows: List<TableRow>,
    val totals: List<TableRow>,
) {
    val hasHeader: Boolean get() = columns.any { !it.startsWith(UNNAMED) }
    val firstPage: Int? get() = (rows + totals).mapNotNull { it.page }.minOrNull()

    private val prepared = java.util.concurrent.ConcurrentHashMap<String, Any>()

    /**
     * Facts about this table that no question changes (which columns are numbers, their different values, a word index):
     * worked out once, normally in the background at upload ([app.smartconvo.engine.library.Prepare]), and kept with the table.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> once(fact: String, make: () -> T): T = (prepared[fact] ?: make().also { prepared[fact] = it }) as T

    /** The different non-blank cell texts of a column, in the order they first appear. */
    fun distinct(col: Int): Set<String> = once("distinct$col") { rows.mapNotNullTo(LinkedHashSet()) { it.text(col) } }

    /** Cell texts of a column by their words: a phrase of the question is looked up instead of being compared with every cell. */
    fun phrases(col: Int): PhraseIndex = once("phrases$col") { PhraseIndex(distinct(col)) }

    companion object {
        const val UNNAMED = "Column "
    }
}

/** Finds the texts that a question contains as a run of whole words, as [Text.containsPhrase] would, without reading each text. */
class PhraseIndex(texts: Collection<String>) {
    private class Entry(val order: Int, val text: String)
    private val byWords = HashMap<String, MutableList<Entry>>()
    private var longest = 0

    init {
        texts.forEachIndexed { i, t ->
            val words = Text.tokens(t)
            if (words.isNotEmpty()) {
                longest = maxOf(longest, words.size)
                byWords.getOrPut(words.joinToString(SEP)) { ArrayList(1) } += Entry(i, t)
            }
        }
    }

    /** The texts whose words stand together in [question], in their original order. */
    fun inside(question: List<String>): List<String> {
        val hits = LinkedHashSet<String>()
        for (from in question.indices) for (to in from + 1..minOf(question.size, from + longest)) hits += question.subList(from, to).joinToString(SEP)
        return hits.flatMap { byWords[it].orEmpty() }.sortedBy { it.order }.map { it.text }
    }

    /** The texts of two words or more whose words are all in [words], wherever they stand. */
    fun madeOf(words: Set<String>): List<String> =
        byWords.entries.filter { (k, _) -> SEP in k && k.split(SEP).all { it in words } }.flatMap { it.value }.sortedBy { it.order }.map { it.text }

    companion object {
        private const val SEP = "\u0001"

        /**
         * The [values] the question really names. "Mumbai Indians" is one team: the "Indian" (a player's origin) and the "Mumbai"
         * inside it are not asked for, unless the question also says them on their own.
         */
        fun outermost(question: List<String>, values: Collection<String>): Set<String> {
            val words = values.associateWith { Text.tokens(it) }
            fun at(v: List<String>, i: Int) = v.isNotEmpty() && i + v.size <= question.size && question.subList(i, i + v.size) == v
            return values.filterTo(LinkedHashSet()) { value ->
                val own = words.getValue(value)
                val places = question.indices.filter { at(own, it) }
                val longer = words.values.filter { it.size > own.size }
                places.isEmpty() || places.any { p -> longer.none { l -> question.indices.any { i -> at(l, i) && i <= p && p + own.size <= i + l.size } } }
            }
        }
    }
}

/** Builds tables from a document's CELL blocks. */
object Tables {
    /** Documents whose tables stay read. With fewer than the library holds, each question would read them all again. */
    internal const val KEPT = 1000
    private val TOTAL_ROW = Regex("(?i)^\\s*(sub\\s*-?total|grand\\s+total|total|amount\\s+due|balance\\s+due|net\\s+payable|tax|gst|vat)\\b")
    private val cache = object : LinkedHashMap<String, List<DocTable>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<DocTable>>?) = size > KEPT
    }

    fun of(doc: DocumentRevision): List<DocTable> = synchronized(cache) { cache.getOrPut(doc.key) { read(doc) } }

    private fun read(doc: DocumentRevision): List<DocTable> {
        val cells = doc.blocks.filter { it.kind == BlockKind.CELL && it.locator.table != null && it.locator.row != null && it.locator.column != null }
        return cells.groupBy { it.locator.table!! }.toSortedMap().flatMap { (t, bs) -> build(doc, t, bs) }.filter { it.rows.isNotEmpty() }
    }

    /**
     * Two tables printed side by side ("Kitchen Cleaning | General Cleaning") come out of the layout as one wide
     * table. Cut it where, on most rows, both halves hold a name and an amount of their own.
     */
    private fun sideBySideCut(rows: List<List<TableCell?>>, width: Int): Int? {
        if (width < 4) return null
        val data = rows.filter { r -> r.count { it != null } >= 2 }
        if (data.size < 3) return null
        fun half(r: List<TableCell?>, from: Int, to: Int): Boolean {
            val cs = r.subList(from, to).filterNotNull()
            return cs.any { isValue(it.text) } && cs.any { !isValue(it.text) && it.text.any(Char::isLetter) }
        }
        return (2..width - 2).map { k -> k to data.count { r -> half(r, 0, k) && half(r, k, width) } }
            .filter { (_, n) -> n * 2 >= data.size }
            .maxByOrNull { it.second }?.first
    }

    private val VALUE_WORDS = Regex("(?i)^(at cost|based on .*|n/?a|free|included|no charge|actual cost)$")

    /** A price cell: an amount, or a word price such as "At Cost". */
    fun isValue(t: String) = Money.isMoney(t) || VALUE_WORDS.matches(t.trim())

    /**
     * Two neighbouring columns that never both hold text on one row are one column printed unevenly
     * ("Blinds" set a little left of "Windows"): they are merged.
     */
    private fun mergeSparse(blocks: List<Block>): List<Block> {
        var bs = blocks
        var k = 0
        while (true) {
            val width = bs.maxOf { it.locator.column!! } + 1
            if (k >= width - 1) return bs
            val rows = bs.filter { it.role != "HEADER" }.groupBy { it.locator.row!! }.values
            val clash = rows.any { r -> r.any { it.locator.column == k } && r.any { it.locator.column == k + 1 } }
            val bothText = rows.flatten().filter { it.locator.column == k || it.locator.column == k + 1 }.none { isValue(it.text) }
            val headerClash = bs.filter { it.role == "HEADER" }.let { h -> h.any { it.locator.column == k } && h.any { it.locator.column == k + 1 } }
            if (!clash && bothText && !headerClash) {
                bs = bs.map { b -> val c = b.locator.column!!; if (c > k) b.copy(locator = b.locator.copy(column = c - 1)) else b }
            } else k++
        }
    }

    private fun build(doc: DocumentRevision, t: Int, blocks: List<Block>): List<DocTable> {
        val width = blocks.maxOf { it.locator.column!! } + 1
        val matrix = blocks.filter { it.role != "HEADER" }.groupBy { it.locator.row!! }.toSortedMap().values.map { bs ->
            arrayOfNulls<TableCell>(width).also { a -> for (b in bs) a[b.locator.column!!] = TableCell(b.text, b, doc) }.toList()
        }
        // A header row whose names are all different ("Company | CTC | Internship | Process | Notes", or a CSV with 40 named columns)
        // is one wide table, never two side by side; tables printed side by side repeat their column names ("Item | Price | Item | Price").
        val header = blocks.filter { it.role == "HEADER" }.map { it.text.trim().lowercase() }.filter { it.isNotEmpty() }
        val oneWide = header.size >= 3 && header.size == width && header.toSet().size == header.size
        val cut = if (oneWide) null else sideBySideCut(matrix, width)
        if (cut != null) {
            fun part(from: Int, to: Int) = blocks.filter { it.locator.column!! in from until to }
                .map { it.copy(locator = it.locator.copy(column = it.locator.column!! - from)) }
            return listOfNotNull(part(0, cut).takeIf { it.isNotEmpty() }, part(cut, width).takeIf { it.isNotEmpty() }).map { one(doc, t, mergeSparse(it)) }
        }
        return listOf(one(doc, t, mergeSparse(blocks)))
    }

    private fun one(doc: DocumentRevision, t: Int, blocks: List<Block>): DocTable {
        val width = blocks.maxOf { it.locator.column!! } + 1
        val byRow = blocks.groupBy { it.locator.row!! }.toSortedMap()
        var columns: List<String>? = null
        var title: String? = null
        val raw = mutableListOf<Triple<List<TableCell?>, String?, Int?>>() // cells, role, page
        for ((_, bs) in byRow) {
            val role = bs.firstNotNullOfOrNull { it.role }
            val cells = arrayOfNulls<TableCell>(width)
            for (b in bs) cells[b.locator.column!!] = TableCell(b.text, b, doc)
            if (role == "HEADER" && columns == null) {
                columns = (0 until width).map { k -> cells[k]?.text?.replace('\n', ' ')?.trim() ?: "${DocTable.UNNAMED}${k + 1}" }
                continue
            }
            raw += Triple(cells.toList(), role, bs.firstNotNullOfOrNull { it.locator.page })
        }
        // A first row holding one name and nothing else, over rows of several cells, is the table's title ("Kitchen Cleaning").
        if (raw.size >= 2 && raw[0].first.count { it != null } == 1 && raw[0].first[0] != null && !Money.isMoney(raw[0].first[0]!!.text) &&
            raw.drop(1).count { r -> r.first.count { it != null } >= 2 } * 2 >= raw.size - 1
        ) {
            title = raw.removeAt(0).first[0]!!.text.replace('\n', ' ').trim()
        }
        val cols = columns ?: (0 until width).map { "${DocTable.UNNAMED}${it + 1}" }
        // One name over a whole name | price table ("General Cleaning") is the table's title.
        if (title == null && width >= 2 && cols.count { !it.startsWith(DocTable.UNNAMED) } == 1 && !cols[0].startsWith(DocTable.UNNAMED) && Columns.roleOf(cols[0]) == ColumnRole.OTHER) title = cols[0]
        val rows = mutableListOf<TableRow>()
        val totals = mutableListOf<TableRow>()
        var group: String? = null
        var last: List<TableCell?>? = null
        for ((cells, role, page) in raw) {
            val filledCount = cells.count { it != null }
            val first = cells.firstOrNull { it != null }?.text.orEmpty()
            // A lone cell without a figure across a table of several columns is a group title.
            if (width >= 2 && filledCount == 1 && !Money.isMoney(first) && rows.isNotEmpty() && first.length <= 60 && !first.contains('\n')) {
                group = first.trim().trim('*').trim(); continue
            }
            if (role == "TOTAL" || cells.any { c -> c != null && TOTAL_ROW.containsMatchIn(c.text) && !Money.isMoney(c.text) } && cells.count { it != null && Money.isMoney(it.text) } >= 1 && filledCount <= 3) {
                totals += TableRow(0, cells, page, group); continue
            }
            // A merged first cell ("Door" over Interior / Exterior / …) is carried down into the rows it covers.
            val filled = mutableSetOf<Int>()
            val out = cells.toMutableList()
            // Only a group name sitting beside the row's own name ("Door" | "Interior" | Rs 3,500) is merged; an item
            // that is merely printed one column further left ("Blinds" | | Rs 100) is not.
            val lastLabels = last?.count { c -> c != null && !Money.isMoney(c.text) && c.text.any(Char::isLetter) } ?: 0
            if (width >= 3 && out[0] == null && last != null && last[0] != null && lastLabels >= 2 && out[1] != null && !Money.isMoney(out[1]!!.text) &&
                !Money.isMoney(last[0]!!.text) &&
                cols[0].let { h -> !h.contains("date", ignoreCase = true) }
            ) {
                out[0] = last[0]; filled += 0
            }
            val row = TableRow(rows.size + 1, out, page, group, filled)
            rows += row
            last = out
        }
        return DocTable(doc, t, title, cols, rows, totals)
    }
}
