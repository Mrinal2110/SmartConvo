package app.smartconvo.engine.layout

import kotlin.math.abs

/** A rectangular part of a page that is read on its own, in order. */
sealed class Region {
    abstract val top: Float

    /** Running text: lines of one column, top to bottom. */
    class Text(val lines: List<Line>) : Region() {
        override val top get() = lines.first().y
    }

    /**
     * A table: [columns] are x-ranges, [rows] hold one list of cell texts per column (a cell may span
     * several lines), [header] the column names when the table has a header row.
     */
    class Table(
        val columns: List<ClosedFloatingPointRange<Float>>,
        val header: List<String>?,
        val rows: List<TableRow>,
        val title: String? = null,
    ) : Region() {
        override val top get() = rows.firstOrNull()?.top ?: 0f
    }

    /** Labels and values placed apart (a value row over a label row, label | value pairs). */
    class Grid(val pairs: List<Pair<Cell, Cell>>) : Region() {
        override val top get() = pairs.minOf { minOf(it.first.top, it.second.top) }
    }
}

/** A piece of text with its words, so its box and fonts stay known. */
class Cell(val words: List<Word>) {
    val text: String get() = joinLines(words)
    val top: Float get() = words.minOf { it.top }
    val x0: Float get() = words.minOf { it.x0 }
    val x1: Float get() = words.maxOf { it.x1 }

    companion object {
        /** Words in reading order; a new baseline starts a new line. */
        fun joinLines(words: List<Word>): String {
            val sb = StringBuilder()
            var lastY = Float.NaN
            for (w in words) {
                if (sb.isNotEmpty()) sb.append(if (abs(w.y - lastY) > 0.35f * w.size) '\n' else ' ')
                sb.append(w.text); lastY = w.y
            }
            return sb.toString()
        }
    }
}

class TableRow(val cells: List<Cell?>, val role: String? = null) {
    val top: Float get() = cells.filterNotNull().minOfOrNull { it.top } ?: 0f
}

/**
 * Splits a page into regions. Lines are grouped into horizontal bands; a band whose text leaves a
 * vertical gap (a gutter) running all the way down it is cut into columns. Each columnar band is then
 * read as a table (cells line up, some columns hold figures), a grid of labels and values, or columns
 * of running text (each read top to bottom). Plain bands are running text.
 */
object Regions {
    fun of(lines: List<Line>, depth: Int = 0): List<Region> {
        if (lines.isEmpty()) return emptyList()
        // Pages set in two columns of running text are read column by column first, so a column that runs
        // longer than its neighbour, or pauses for a blank line, still reads in order.
        if (depth == 0) textColumns(lines)?.let { groups -> return mergeTables(groups.flatMap { bands(it, 1) }) }
        return mergeTables(bands(lines, depth))
    }

    /**
     * Finds one gutter running down most of the page between two columns of prose. Returns the lines in
     * reading order as groups: full-width lines stay where they are; between them the left column comes
     * first, then the right one. Null when the page is not set in text columns (tables fail the prose test).
     */
    internal fun textColumns(lines: List<Line>): List<List<Line>>? {
        if (lines.size < 12) return null
        val minX = lines.minOf { it.x0 }; val maxX = lines.maxOf { it.x1 }
        val width = maxX - minX
        if (width < 200f) return null
        val cover = IntArray(width.toInt() + 2)
        for (l in lines) for (c in l.frame) for (x in (c.first().x0 - minX).toInt()..(c.last().x1 - minX).toInt().coerceAtMost(cover.size - 1)) cover[x]++
        val allowed = maxOf(1, lines.size / 12)
        // The widest low-coverage strip in the middle half of the page.
        var best: IntRange? = null
        var x = (width * 0.25f).toInt()
        while (x < (width * 0.75f).toInt()) {
            if (cover[x] <= allowed) {
                val start = x
                while (x < cover.size && cover[x] <= allowed) x++
                if (x - start >= 6 && (best == null || x - start > best.last - best.first)) best = start until x
            } else x++
        }
        val strip = best ?: return null
        val a = minX + strip.first; val b = minX + strip.last + 1
        fun crosses(l: Line) = l.frame.any { c -> c.first().x0 < a - 1f && c.last().x1 > b + 1f }
        val split = lines.filter { !crosses(it) }
        val lefts = split.map { l -> l.words.filter { (it.x0 + it.x1) / 2 < a } }.filter { it.isNotEmpty() }
        val rights = split.map { l -> l.words.filter { (it.x0 + it.x1) / 2 >= a } }.filter { it.isNotEmpty() }
        if (lefts.size < 6 || rights.size < 6) return null
        fun prose(parts: List<List<Word>>): Boolean {
            val texts = parts.map { ws -> ws.joinToString(" ") { it.text } }
            val oneChunk = parts.count { ws -> Line.chunk(ws).size == 1 }
            val letters = texts.sumOf { t -> t.count { it.isLetter() } }
            val chars = texts.sumOf { t -> t.count { !it.isWhitespace() } }.coerceAtLeast(1)
            // Amounts and dates in their own cells mean a table, not prose.
            val pieces = parts.flatMap { ws -> Line.chunk(ws) }.map { c -> c.joinToString(" ") { it.text } }
            val figures = pieces.count { Values.isFigure(it) }
            return oneChunk * 10 >= parts.size * 6 && letters * 10 >= chars * 6 && texts.count { it.length >= 25 } * 2 >= texts.size &&
                figures * 10 < pieces.size
        }
        if (!prose(lefts) || !prose(rights)) return null
        val typed = lines.first().typed
        val out = mutableListOf<List<Line>>()
        var seg = mutableListOf<Line>()
        var full = mutableListOf<Line>()
        fun flushSeg() {
            if (seg.isEmpty()) return
            val l = seg.mapNotNull { ln -> ln.words.filter { (it.x0 + it.x1) / 2 < a }.takeIf { it.isNotEmpty() }?.let { Line(it, typed) } }
            val r = seg.mapNotNull { ln -> ln.words.filter { (it.x0 + it.x1) / 2 >= a }.takeIf { it.isNotEmpty() }?.let { Line(it, typed) } }
            if (l.isNotEmpty()) out += l
            if (r.isNotEmpty()) out += r
            seg = mutableListOf()
        }
        for (l in lines) {
            if (crosses(l)) { flushSeg(); full += l } else { if (full.isNotEmpty()) { out += full; full = mutableListOf() }; seg += l }
        }
        flushSeg(); if (full.isNotEmpty()) out += full
        return out
    }

    private fun bands(lines: List<Line>, depth: Int): List<Region> {
        if (lines.isEmpty()) return emptyList()
        val pitch = typicalPitch(lines)
        val out = mutableListOf<Region>()
        var band = mutableListOf<Line>()
        var columnar = false
        fun close() {
            if (band.isEmpty()) return
            out += if (columnar) columnarBand(band, depth) else listOf(Region.Text(band.toList()))
            band = mutableListOf(); columnar = false
        }
        for (l in lines) {
            val outer = depth == 0
            if (band.isEmpty()) { band += l; columnar = gutters(band, outer).isNotEmpty(); continue }
            val gap = l.y - band.last().y
            val far = gap > 2.6f * pitch
            val joined = band + l
            val keep = when {
                far -> false
                // A line that bridges one of the band's gutters (a totals line under a table) starts a new band.
                columnar -> !breaksColumns(l, gutters(band, outer), gutters(joined, outer), outer)
                else -> gutters(listOf(l), outer).isEmpty()
            }
            if (keep) band += l else { close(); band += l; columnar = gutters(band, outer).isNotEmpty() }
        }
        close()
        return out
    }

    /**
     * A line ends a columnar band when it closes one of the band's gutters (a totals line, a full-width
     * sentence) or when it is a lone piece of text inside a gutter (a centred group title such as "CLEANING").
     */
    private fun breaksColumns(l: Line, old: List<ClosedFloatingPointRange<Float>>, joined: List<ClosedFloatingPointRange<Float>>, outer: Boolean): Boolean {
        val pieces = if (outer) l.frame else l.chunks
        if (joined.isEmpty()) return true
        if (old.any { g -> joined.none { it.start < g.endInclusive && it.endInclusive > g.start } }) return true
        if (pieces.size == 1) {
            val c = pieces[0]
            if (old.any { g -> c.first().x0 > g.start + 2f && c.last().x1 < g.endInclusive - 2f }) return true
        }
        return false
    }

    private fun typicalPitch(lines: List<Line>): Float {
        val gaps = lines.zipWithNext { a, b -> b.y - a.y }.filter { it > 0.5f }.sorted()
        val sizes = lines.map { it.size }.sorted()
        val body = sizes[sizes.size / 2]
        return if (gaps.isEmpty()) body * 1.3f else gaps[gaps.size / 3].coerceIn(body * 0.9f, body * 2.2f)
    }

    /** Vertical gaps between all chunks of [lines], wider than about one and a half letters. */
    fun gutters(lines: List<Line>, outer: Boolean = true): List<ClosedFloatingPointRange<Float>> {
        val spans = lines.flatMap { l -> (if (outer) l.frame else l.chunks).map { c -> c.first().x0 to c.last().x1 } }.sortedBy { it.first }
        if (spans.size < 2) return emptyList()
        val size = lines.map { it.size }.sorted()[lines.size / 2]
        val out = mutableListOf<ClosedFloatingPointRange<Float>>()
        var end = spans[0].second
        for ((a, b) in spans.drop(1)) {
            if (a - end >= 1.2f * size) out += end..a
            end = maxOf(end, b)
        }
        return out
    }

    private fun columnOf(x0: Float, x1: Float, cuts: List<ClosedFloatingPointRange<Float>>): Int {
        val mid = (x0 + x1) / 2
        return cuts.count { mid > it.start }
    }

    private fun columnarBand(band: List<Line>, depth: Int): List<Region> {
        val outer = depth == 0
        // A row of column titles over a row of figures opens a table of its own, whatever stands above it.
        val opens = titlesOver(band)
        if (opens > 0) return bands(band.take(opens), depth) + bands(band.drop(opens), depth)
        val cuts = gutters(band, outer)
        val n = cuts.size + 1
        // Cells per line and column.
        val grid = band.map { l ->
            val cells = arrayOfNulls<MutableList<Word>>(n)
            val pieces = if (outer) l.frame else l.chunks
            for (c in pieces) {
                val k = columnOf(c.first().x0, c.last().x1, cuts)
                (cells[k] ?: mutableListOf<Word>().also { cells[k] = it }).addAll(c)
            }
            // Typed-in values join the column they were typed in.
            for (w in l.words) if (l.typed.isNotEmpty() && DocumentLayout.family(w.font) in l.typed && pieces.none { w in it }) {
                val k = columnOf(w.x0, w.x1, cuts)
                (cells[k] ?: mutableListOf<Word>().also { cells[k] = it }).add(w)
            }
            cells.map { c -> c?.sortedBy { it.x0 }?.toMutableList() }
        }
        // "Receipt No: CH-88213" lines above a table's header row ("Item  Qty  Amount") are label | value pairs,
        // not rows of that table.
        val headerAt = grid.indexOfFirst { r -> r.count { it != null } >= 3 && r.filterNotNull().all { c -> Values.isLabel(c.joinToString(" ") { it.text }) && !c.joinToString(" ") { it.text }.trim().endsWith(":") } }
        if (headerAt > 0 && grid.take(headerAt).all { r -> r[0] != null && r.count { it != null } == 2 && r[0]!!.joinToString(" ") { it.text }.trim().endsWith(":") && Values.isLabel(r[0]!!.joinToString(" ") { it.text }) }) {
            val pairs = grid.take(headerAt).map { r -> Cell(r[0]!!) to Cell(r.drop(1).filterNotNull().flatten().sortedBy { it.x0 }) }
            return listOf(Region.Grid(pairs)) + columnarBand(band.drop(headerAt), depth)
        }
        val filled = grid.map { r -> r.count { it != null } }
        val cellTexts = (0 until n).map { k -> grid.mapNotNull { it[k]?.joinToString(" ") { w -> w.text } } }
        val numericCols = cellTexts.count { col -> col.size >= 1 && col.count { Values.isFigure(it) } * 5 >= col.size * 3 }
        val avgWords = grid.flatMap { r -> r.filterNotNull() }.map { it.size }.average()
        val multiCellLines = filled.count { it >= 2 }
        val labelish = { t: String -> Values.isLabel(t) }

        // Label | value pairs: two columns, the left one short names ("Invoice number", "Date due").
        // A spec sheet adds section titles and tick rows ("✓ 5G") in the label column, so most labels (not all)
        // being short names is enough when the paired rows' values are short too.
        val pairedLabels = grid.filter { r -> r[0] != null && r[1] != null }.map { r -> r[0]!!.joinToString(" ") { it.text } }
        val pairedValues = grid.filter { r -> r[0] != null && r[1] != null }.map { r -> r[1]!!.size }
        val mostlyLabels = cellTexts[0].all { labelish(it) } ||
            (pairedLabels.size >= 4 && pairedLabels.count { labelish(it) } * 10 >= pairedLabels.size * 9 && pairedValues.average() <= 8 &&
                cellTexts[0].count { labelish(it) || it.length <= 30 } * 10 >= cellTexts[0].size * 9)
        if (n == 2 && multiCellLines >= 1 && mostlyLabels && multiCellLines * 2 >= band.size) {
            // Keep reading order: runs of label | value pairs become grids; single lines between them (section
            // titles, tick rows) stay text in their place.
            val out = mutableListOf<Region>()
            var pairs = mutableListOf<Pair<Cell, Cell>>()
            var singles = mutableListOf<Line>()
            fun flushPairs() { if (pairs.isNotEmpty()) { out += Region.Grid(pairs); pairs = mutableListOf() } }
            fun flushSingles() { if (singles.isNotEmpty()) { out += Region.Text(singles); singles = mutableListOf() } }
            for (r in grid) {
                // "Contents: Bags    Declared value: Rs. 4,500": two labelled values, not a label and its value.
                if (r[0] != null && r[1] != null && (OWN_VALUE.containsMatchIn(r[1]!!.joinToString(" ") { w -> w.text }) && !r[0]!!.last().text.endsWith(":") ||
                        // Two addresses side by side ("From" and "To").
                        r.all { it!!.joinToString(" ") { w -> w.text }.let { t -> Regex("[a-z], [A-Z]").containsMatchIn(t) && t.length < 60 } })) {
                    flushPairs(); flushSingles()
                    for (c in r.filterNotNull()) out += Region.Text(listOf(Line(c, band.first().typed)))
                } else if (r[0] != null && r[1] != null) { flushSingles(); pairs += Cell(r[0]!!) to Cell(r[1]!!) }
                else { flushPairs(); singles += Line(r.filterNotNull().flatten().sortedBy { it.x0 }, band.first().typed) }
            }
            flushPairs(); flushSingles()
            return out
        }
        // A value row over (or under) a row of labels: "Rs. 12,500.00 … / OPENING BALANCE …".
        if (band.size in 2..4 && n >= 2) {
            // "Folio No. | 9912 | Investor | Smita" over "Scheme | Index Fund | Mode | SIP": two sets of label | value side by side.
            sideBySide(grid, n)?.let { return listOf(it) }
            // A row of labels between other rows names the values under it, not those over it.
            val names = grid.indexOfFirst { r -> r.count { it != null } >= 2 && r.filterNotNull().all { c -> c.joinToString(" ") { it.text }.let { Values.isLabel(it) && ',' !in it && ':' !in it } } }
            if (names in 1 until band.size - 1) return bands(band.take(names), depth) + bands(band.drop(names), depth)
            gridOf(grid, n)?.let { return listOf(it) }
        }

        val table = n >= 2 && multiCellLines >= 1 && (
            (numericCols >= 1 && n >= 3) ||
                (numericCols >= 1 && multiCellLines >= 2) ||
                (n >= 3 && avgWords <= 3.5 && multiCellLines * 3 >= band.size)
            ) && !looksLikeProse(cellTexts)
        if (table) {
            val end = tableEnd(band, grid)
            if (end < band.size) return splitSideBySide(tableOf(band.take(end), grid.take(end), cuts)) + bands(band.drop(end), depth)
            return splitSideBySide(tableOf(band, grid, cuts))
        }

        // Dates set flush right on the same line as a title ("Data Analyst | Orbit   [Mar 2020 – Jul 2023]") belong
        // to that line, not to a column of their own read after everything else.
        if (n == 2 && sideDates(grid)) return listOf(Region.Text(band))

        // Columns of running text: each column is read top to bottom, and may itself hold structure.
        return (0 until n).flatMap { k ->
            val colLines = band.mapNotNull { l ->
                val ws = l.words.filter { w -> columnOf(w.x0, w.x1, cuts) == k }
                if (ws.isEmpty()) null else Line(ws, l.typed)
            }
            if (depth >= 2) listOf(Region.Text(colLines)) else of(colLines, depth + 1)
        }
    }

    /**
     * Where the table stops and the lines under it begin ("Net pay: Rs 50,660", "Delivery: within 10 days"). Short lines
     * under a table's first column leave its gutters open, so they would be read as more of the last row's first cell.
     * They are text of their own when the last row is the total, or when they stand further off than a wrapped line does
     * and no row above wraps in that column.
     */
    private fun tableEnd(band: List<Line>, grid: List<List<MutableList<Word>?>>): Int {
        fun lone(i: Int) = grid[i][0] != null && grid[i].count { it != null } == 1
        val last = grid.indices.lastOrNull { !lone(it) } ?: return band.size
        if (last == band.size - 1 || last == 0) return band.size
        val total = Values.TOTAL_ROW.containsMatchIn(grid[last][0]?.joinToString(" ") { it.text }.orEmpty())
        val apart = band[last + 1].y - band[last].y > 1.5f * band[last].size
        val wraps = (1 until last).any { lone(it) }
        return if (apart && (total || !wraps)) last + 1 else band.size
    }

    private val SIDE_DATE = Regex("(?i)\\b(?:19|20)\\d{2}\\b|\\b(?:present|current|now|till date|to date)\\b")

    /** Every cell of the right column is a short date or period on a line that also has text on the left. */
    private fun sideDates(grid: List<List<MutableList<Word>?>>): Boolean {
        val right = grid.filter { it[1] != null }
        if (right.isEmpty()) return false
        return right.all { r ->
            val t = r[1]!!.joinToString(" ") { it.text }
            r[0] != null && r[1]!!.size <= 6 && SIDE_DATE.containsMatchIn(t) && t.count { it.isLetter() } <= 24
        }
    }

    /** Sentences that wrap from line to line (cards, paragraphs) are text, not a table. */
    private fun looksLikeProse(cols: List<List<String>>): Boolean {
        var wraps = 0; var lines = 0
        for (col in cols) for ((a, b) in col.zipWithNext()) {
            lines++
            if (a.split(' ').size >= 4 && !a.trimEnd().endsWith('.') && b.firstOrNull()?.isLowerCase() == true) wraps++
        }
        return lines > 0 && wraps * 3 >= lines
    }

    /** "Bill No : 6641": a label with its value in one piece. */
    private val OWN_VALUE = Regex("[A-Za-z.)]\\s?: ?\\S")

    /** The row, after the first, whose three or more pieces are all names and stand over as many figures; -1 when none does. */
    private fun titlesOver(band: List<Line>): Int {
        fun text(ws: List<Word>) = ws.joinToString(" ") { it.text }
        val rows = band.map { l -> l.chunks.map(::text) }
        return (1 until band.size - 1).firstOrNull { i ->
            val r = rows[i]; val under = rows[i + 1]
            r.size >= 3 && under.size == r.size && rows[i - 1].size != r.size && r.all { t -> Values.isLabel(t) && t.none(Char::isDigit) && ':' !in t } &&
                under.count { t -> t.any(Char::isDigit) } * 2 > under.size
        } ?: -1
    }

    private fun sideBySide(grid: List<List<MutableList<Word>?>>, n: Int): Region.Grid? {
        if (n < 4 || n % 2 != 0 || grid.size < 2) return null
        fun text(ws: List<Word>) = ws.joinToString(" ") { it.text }
        for (r in grid) for (k in 0 until n step 2) {
            if ((r[k] == null) != (r[k + 1] == null)) return null
            if (r[k]?.let { Values.isLabel(text(it)) } == false) return null
        }
        // The values must look like values somewhere in every set, or this is a row of titles.
        if ((1 until n step 2).none { k -> grid.any { r -> r[k]?.let { text(it).any(Char::isDigit) } == true } }) return null
        if ((0 until n step 2).any { k -> grid.any { r -> r[k]?.let { text(it).any(Char::isDigit) } == true } }) return null
        return Region.Grid(grid.flatMap { r -> (0 until n step 2).mapNotNull { k -> r[k]?.let { Cell(it) to Cell(r[k + 1]!!) } } }.ifEmpty { return null })
    }

    private fun gridOf(grid: List<List<MutableList<Word>?>>, n: Int): Region.Grid? {
        fun text(ws: List<Word>) = ws.joinToString(" ") { it.text }
        // Labels carry no commas or figures ("OPENING BALANCE", "IFSC", "Presenter"); an address line is not a label row.
        val labelRow = grid.indexOfFirst { r ->
            r.count { it != null } >= 2 && r.filterNotNull().all { c -> Values.isLabel(text(c)) && ',' !in text(c) && !OWN_VALUE.containsMatchIn(text(c)) }
        }
        if (labelRow < 0) return null
        val valueRows = grid.indices.filter { it != labelRow && grid[it].any { c -> c != null } }
        if (valueRows.isEmpty()) return null
        // Two or more rows of figures under one header row ("Item | Qty | Rate | Amount") are a short table: each row
        // keeps its own figures. As labels over values, all the amounts would run together under "Amount".
        if (n >= 3 && labelRow == 0 && valueRows.size >= 2 && valueRows.count { grid[it].count { c -> c != null } == n } >= 2 &&
            (0 until n).count { k -> valueRows.mapNotNull { grid[it][k] }.let { c -> c.size >= 2 && c.all { Values.isFigure(text(it)) } } } >= 2
        ) return null
        // The same with two columns: things on the left, an amount against each on the right ("Charge | Amount").
        if (n == 2 && labelRow == 0 && valueRows.size >= 2 && valueRows.all { r ->
                val a = grid[r][0]?.let(::text); val b = grid[r][1]?.let(::text)
                a != null && b != null && !Values.isFigure(a) && a.any(Char::isLetter) && Values.isFigure(b)
            }) return null
        val valueCells = valueRows.flatMap { grid[it].filterNotNull() }.map { text(it) }
        val labelStyled = grid[labelRow].filterNotNull().flatten().all { w -> w.text == w.text.uppercase() || BOLD_FONT.containsMatchIn(w.font) }
        val figures = valueCells.count { v -> v.any { it.isDigit() } || '@' in v }
        if (!labelStyled && figures * 2 < valueCells.size) return null
        val pairs = mutableListOf<Pair<Cell, Cell>>()
        for (k in 0 until n) {
            val label = grid[labelRow][k] ?: continue
            val values = valueRows.mapNotNull { grid[it][k] }.flatten()
            if (values.isEmpty()) continue
            pairs += Cell(label) to Cell(values)
        }
        // "PAWN TICKET" over "Loan Date: 03 Sep 2026": what stands under it has a label of its own.
        if (pairs.any { OWN_VALUE.containsMatchIn(it.second.text.lines().first()) }) return null
        return if (pairs.size >= 2) Region.Grid(pairs) else null
    }

    private val BOLD_FONT = Regex("bold|black|heavy", RegexOption.IGNORE_CASE)

    /**
     * Rows: a line with cells in two or more columns starts a row; a line with a single cell continues the
     * row above in that column ("Sent to: …", the time under the date, a wrapped description). Lines of
     * label words before the first row are the header.
     */
    private fun tableOf(band: List<Line>, grid: List<List<MutableList<Word>?>>, cuts: List<ClosedFloatingPointRange<Float>>): Region.Table {
        val n = cuts.size + 1
        var header: List<String>? = null
        val rows = mutableListOf<MutableList<MutableList<Word>?>>()
        // Columns of figures (amount, balance): a row starts on a line with a figure there; other lines continue it.
        val figureCols = (0 until n).filter { k ->
            val col = grid.mapNotNull { it[k]?.joinToString(" ") { w -> w.text } }
            col.size >= 2 && col.count { Values.isFigure(it) } * 5 >= col.size * 3
        }.toSet().let { f -> if (f.size > 1) f - 0 else f } // a date/time first column alone does not start rows
        for ((i, r) in grid.withIndex()) {
            val cells = r.filterNotNull()
            val hasFigure = figureCols.isEmpty() || r.indices.any { it in figureCols && r[it] != null }
            val isHeader = rows.isEmpty() && header == null && cells.size >= 2 && cells.all { c -> Values.isLabel(c.joinToString(" ") { it.text }) }
            if (isHeader) { header = r.map { c -> c?.joinToString(" ") { it.text } ?: "" }; continue }
            if ((cells.size >= 2 && hasFigure) || rows.isEmpty()) rows += r.map { it?.toMutableList() }.toMutableList()
            else {
                val row = rows.last()
                for (k in r.indices) if (r[k] != null) row[k] = (row[k] ?: mutableListOf()).also { it.addAll(r[k]!!) }
            }
        }
        val edges = (0 until n).map { k ->
            val lo = if (k == 0) band.minOf { it.x0 } else cuts[k - 1].endInclusive
            val hi = if (k == n - 1) band.maxOf { it.x1 } else cuts[k].start
            lo..hi
        }
        val tableRows = rows.map { r ->
            val cells = r.map { ws -> ws?.let { Cell(it) } }
            val first = cells.firstOrNull { it != null }?.text.orEmpty()
            TableRow(cells, if (Values.TOTAL_ROW.containsMatchIn(first)) "TOTAL" else null)
        }
        return Region.Table(edges, header, tableRows)
    }

    /** "Item | price | Item | price" side by side is two tables, read left then right. */
    private fun splitSideBySide(t: Region.Table): List<Region> {
        val n = t.columns.size
        if (n != 4 && n != 6) return listOf(t)
        val figure = (0 until n).map { k -> t.rows.mapNotNull { it.cells[k]?.text }.let { col -> col.isNotEmpty() && col.count { Values.isFigure(it) } * 2 >= col.size } }
        val half = n / 2
        if (figure.subList(0, half) != figure.subList(half, n) || figure.none { it }) return listOf(t)
        fun part(from: Int) = Region.Table(
            t.columns.subList(from, from + half), t.header?.subList(from, from + half),
            t.rows.map { r -> TableRow(r.cells.subList(from, from + half), r.role) }.filter { r -> r.cells.any { it != null } },
        )
        return listOf(part(0), part(half))
    }

    /** Tables cut apart by spacing (one band per row) are joined back when their columns line up. */
    private fun mergeTables(regions: List<Region>): List<Region> {
        val out = mutableListOf<Region>()
        for (r in regions) {
            val prev = out.lastOrNull()
            val map = if (r is Region.Table && prev is Region.Table) columnMap(prev, r) else null
            if (map != null && prev is Region.Table && r is Region.Table) {
                // Rows of the second part move into the first part's columns.
                val moved = r.rows.map { row -> TableRow(List(prev.columns.size) { j -> map.indexOf(j).takeIf { it >= 0 }?.let { row.cells[it] } }, row.role) }
                out[out.size - 1] = Region.Table(prev.columns, prev.header ?: r.header, prev.rows + moved, prev.title)
            } else out += r
        }
        return out
    }


    /**
     * For each column of [b], the column of [a] it continues, or null when [b] is not the same table. A page
     * may leave a column empty (no credits on the last page), so [b] can have fewer columns than [a].
     */
    fun columnMap(a: Region.Table, b: Region.Table): IntArray? {
        if (b.columns.size > a.columns.size) return null
        if (a.header != null && b.header != null && a.header.map { it.lowercase() } != b.header.map { it.lowercase() }) return null
        fun aligned(x: ClosedFloatingPointRange<Float>, y: ClosedFloatingPointRange<Float>) =
            abs(x.start - y.start) < 40f || abs(x.endInclusive - y.endInclusive) < 40f
        val map = IntArray(b.columns.size)
        var from = 0
        for ((k, col) in b.columns.withIndex()) {
            // Text columns line up at the start, right-aligned figures at the end; take the best-overlapping one.
            val j = (from until a.columns.size).filter { aligned(a.columns[it], col) }
                .maxByOrNull { minOf(a.columns[it].endInclusive, col.endInclusive) - maxOf(a.columns[it].start, col.start) } ?: return null
            map[k] = j; from = j + 1
        }
        return if (b.columns.size == a.columns.size || b.columns.size >= 2) map else null
    }
}

/** Shapes of values used by the layout reader. */
object Values {
    private val FIGURE = Regex("^[-+−]?\\s*(?:[₹$€£]|Rs\\.?|INR|USD)?\\s*[-+]?\\d[\\d,]*(?:\\.\\d+)?\\s*(?:%|[A-Za-z/ .]{0,14})?$|\\d{1,2}[ /.-](?:\\d{1,2}|[A-Za-z]{3,9})[ /.-]\\d{2,4}|^\\d{1,2}:\\d{2}")
    val TOTAL_ROW = Regex("^(?:sub\\s*total|total|grand total|amount due|balance due|closing balance|opening balance)\\b", RegexOption.IGNORE_CASE)

    /** A number, amount, percentage, date or time (with a short unit such as "/ each"). */
    fun isFigure(t: String): Boolean {
        val s = t.trim()
        return s.isNotEmpty() && s.count { it.isDigit() } * 4 >= s.count { it.isLetterOrDigit() } && FIGURE.containsMatchIn(s)
    }

    /** Short label words with no figures: "OPENING BALANCE", "Date due", "IFSC". */
    fun isLabel(t: String): Boolean {
        val s = t.trim().trimEnd(':')
        if (s.isEmpty() || s.length > 40 || s.any { it.isDigit() } || '@' in s) return false
        val words = s.split(Regex("\\s+"))
        return words.size <= 5 && s.count { it.isLetter() } >= 2
    }
}
