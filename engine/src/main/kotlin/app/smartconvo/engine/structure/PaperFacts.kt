package app.smartconvo.engine.structure

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.math.DateFinder
import java.time.LocalDate

/**
 * What an everyday paper (a bill, receipt, ticket, letter, certificate, policy) states, read once per document: each printed value with
 * the words that name it. The label of a value may stand before it on the line ("Date : 11/06/26"), in the cell to its left, in the
 * cell or line above it, or in the sentence around it. Nothing here knows any one layout.
 */
class PaperFacts private constructor(val doc: DocumentRevision) {
    /** One printed line, or one line of a table cell. */
    class Line(val text: String, val block: Block, val start: Int, val index: Int) {
        val page get() = block.locator.page
        var x0 = 0f; var x1 = 0f; var y = 0f; var h = 0f; var placed = false
        /** In a table that lists things (transactions, items): its dates and amounts belong to the rows, not to the paper. */
        var listed = false
    }
    class Labelled(val label: String, val value: String, val line: Line, val from: Int, val near: Near)
    /** Where the label stood, surest first. */
    enum class Near { INLINE, LEFT, ABOVE }
    class DateAt(val date: LocalDate, val text: String, val line: Line, val from: Int, val label: String, val sentence: String, /** The words right before it: "by", "till", "on this the". */ val lead: String, val timed: Boolean, val rangeEnd: Boolean, val near: Near?)

    val lines: List<Line>
    val dates: List<DateAt>
    val pairs: List<Labelled>

    // Asked for while the dates are being read, so they stand before the block that reads them.
    private val byBlock by lazy { lines.groupBy { it.block.ordinal } }
    private val byCell by lazy { lines.filter { it.block.locator.table != null }.groupBy { listOf(it.page, it.block.locator.table, it.block.locator.row, it.block.locator.column) } }
    private val byPage by lazy { lines.filter { it.placed }.groupBy { it.page } }

    init {
        lines = readLines()
        val monthFirst = DateFinder.monthFirst(lines.asSequence().map { it.text })
        dates = lines.flatMap { l -> datesIn(l, monthFirst) }
        pairs = lines.flatMap(::pairsIn) + stacks()
    }

    private fun readLines(): List<Line> {
        val out = mutableListOf<Line>()
        for (b in doc.blocks) {
            if (b.kind == BlockKind.FURNITURE && b.text.length > 120) continue
            val parts = b.text.split('\n')
            var at = 0
            for ((i, p) in parts.withIndex()) {
                if (p.isNotBlank() && !Planted.isFor(p)) out += Line(p, b, at, out.size).also { l ->
                    b.box?.let { bx -> l.x0 = bx.x0; l.x1 = bx.x1; l.h = (bx.y1 - bx.y0) / parts.size; l.y = bx.y0 + l.h * (i + .5f); l.placed = true }
                }
                at += p.length + 1
            }
        }
        val cells = out.filter { it.block.locator.table != null }.groupBy { Triple(it.page, it.block.locator.table, it.block.locator.column) }
        for ((_, col) in cells) {
            // Three or more dates, or lines of amounts, under one another in one column: a list of things that happened or were bought.
            val rows = col.groupBy { it.block.locator.row }.values
            // "Issue Date : 03.02.2022" carries its own label: a fact beside the list, not an entry of it.
            fun entry(r: List<Line>) = COLON.find(r.first().text)?.let { labelish(it.groupValues[1]) } != true
            if (rows.count { r -> entry(r) && DateFinder.all(r.first().text).size == 1 && r.first().text.length < 24 && !named(r.first(), out) } >= 3) {
                val t = col.first().block.locator
                out.filter { it.page == col.first().page && it.block.locator.table == t.table && (it.block.locator.row ?: 0) >= rows.first { r -> entry(r) && DateFinder.all(r.first().text).isNotEmpty() && !named(r.first(), out) }.first().block.locator.row!! }.forEach { it.listed = true }
            }
        }
        return out
    }

    /** "Due Date | 19-11-2026": a value with its name beside it is no entry of a list. */
    private fun named(l: Line, all: List<Line>): Boolean {
        val c = l.block.locator
        return all.any { val o = it.block.locator; it.page == l.page && o.table == c.table && o.row == c.row && o.column == (c.column ?: 0) - 1 && DATE_NAME.containsMatchIn(it.text) }
    }

    /** The text beside a line, on its left: the previous cell of the row, or what stands there on the page. */
    private fun left(l: Line): Line? {
        val c = l.block.locator
        if (c.table != null && c.row != null && c.column != null) {
            for (k in c.column - 1 downTo 0) byCell[listOf(l.page, c.table, c.row, k)]?.let { cell ->
                // The cells may hold several lines each: the one at the same height.
                val own = byBlock.getValue(l.block.ordinal)
                val level = (if (cell.size == own.size) cell[own.indexOf(l)] else if (l.placed) cell.minBy { kotlin.math.abs(it.y - l.y) } else cell.last())
                // "Total | Deductible: 1,000 | 11,007.00": a pair of its own between a label and its value is stepped over.
                if (k > 0 && COLON.containsMatchIn(level.text) && !labelish(level.text)) return@let
                return level
            }
        }
        if (!l.placed) return null
        return byPage.getValue(l.page).filter { it !== l && it.x1 <= l.x0 + 3 && kotlin.math.abs(it.y - l.y) < .6f * minOf(it.h, l.h).coerceAtLeast(6f) }.maxByOrNull { it.x1 }
    }

    /** One of a row of column titles: every cell names something, and the row under it holds figures. */
    private fun heading(l: Line): Boolean {
        val c = l.block.locator; val row = c.row ?: return false; c.table ?: return false
        fun cells(r: Int) = (0..12).mapNotNull { k -> byCell[listOf(l.page, c.table, r, k)]?.first()?.text }
        val own = cells(row)
        return own.size >= 3 && own.all { t -> labelish(t) && t.none(Char::isDigit) } && cells(row + 1).let { b -> b.size >= 2 && b.count { t -> t.any(Char::isDigit) } * 2 >= b.size - 1 }
    }

    /** A value under its own column title: no name for what stands beside it. */
    private fun filled(l: Line): Boolean {
        val c = l.block.locator; val row = c.row ?: return false
        return row > 0 && byCell[listOf(l.page, c.table, row - 1, c.column)]?.first()?.let(::heading) == true
    }

    /** The title of the column a listed cell stands in. */
    private fun title(l: Line): String? {
        val c = l.block.locator; val row = c.row ?: return null
        for (r in row - 1 downTo 0) { val t = byCell[listOf(l.page, c.table, r, c.column)]?.last()?.text ?: return null; if (labelish(t)) return t; if (DateFinder.all(t).isEmpty()) return null }
        return null
    }

    /** The text over a line: the line before it in its block, the cell over it, or what stands there on the page. */
    private fun above(l: Line): Line? {
        val own = byBlock.getValue(l.block.ordinal)
        own.getOrNull(own.indexOf(l) - 1)?.let { return it }
        val c = l.block.locator
        if (c.table != null && c.row != null && c.column != null && c.row > 0) byCell[listOf(l.page, c.table, c.row - 1, c.column)]?.let { return it.last() }
        if (l.placed) return byPage.getValue(l.page).filter { it.block !== l.block && it.y < l.y && l.y - it.y < 2.6f * l.h.coerceIn(8f, 16f) && minOf(it.x1, l.x1) - maxOf(it.x0, l.x0) > 0 }.maxByOrNull { it.y }
        return lines.getOrNull(l.index - 1)
    }

    private fun datesIn(l: Line, monthFirst: Boolean): List<DateAt> {
        val found = DateFinder.all(l.text, monthFirst)
        return found.mapIndexed { i, f ->
            val t = l.text
            val prev = found.getOrNull(i - 1)
            val between = prev?.let { t.substring(it.range.last + 1, f.range.first) }
            val rangeEnd = between != null && RANGE.containsMatchIn(between.trim()) || prev == null && Regex("(?i)^\\W*(to|till|until)\\b").containsMatchIn(t.substring(0, f.range.first))
            var from = prev?.range?.last?.plus(1) ?: 0
            // "Start Date* 22-Dec-2026": the words before it on the line. Another labelled value on the same line ends them.
            var before = t.substring(from, f.range.first)
            if (rangeEnd && prev != null) before = t.substring(found.getOrNull(i - 2)?.range?.last?.plus(1) ?: 0, prev.range.first)
            val parts = before.split(GAP).filter { it.isNotBlank() }
            // "Check-in .... Fri, 25 Dec 2026", "Advance received .... Rs. 5,000 on 02 Dec 2026": the name stands before the dots.
            before = parts.lastOrNull()?.let { l0 -> if (parts.size > 1 && FILLED.matches(l0.trim())) parts[parts.size - 2] else l0 } ?: before
            // "Ref: BPA/HR/0318 18th August 2026" says nothing about the date; "Ref No. 4471 Dt. 09.09.2026" says "Dt.".
            if (Regex("\\b\\d{6}\\W*$").containsMatchIn(before)) before = ""
            // "Patna 800001   16.01.2027": the end of an address is no name for a date either.
            else if (REFERENCE.containsMatchIn(before)) before = DATE_WORD.find(before)?.value.orEmpty()
            // "Blood Group: B+   DOI: 12-05-2015": the last name on the line is the date's.
            else COLON.findAll(before).lastOrNull()?.takeIf { it.range.first > 0 && it.range.last >= before.trimEnd().length - 1 && labelish(it.groupValues[1]) }?.let { before = it.groupValues[1] }
            // "Certificate No. INC/2026/77410 Date: 08/08/2026": the words after the number are the date's.
            if (before.length < 60) Regex("^.*\\d\\S*\\s+([A-Z][A-Za-z]*(?: [A-Za-z]+){0,2}\\W*)$").find(before)?.let { before = it.groupValues[1] }
            var label = tidy(before); var near: Near? = Near.INLINE
            if (label.none(Char::isLetter)) {
                near = null
                val side = left(l)?.takeIf { labelish(it.text) && !filled(it) }
                val over = above(l)?.takeIf { labelish(it.text) && it.block.kind != BlockKind.HEADING }
                val over2 = generateSequence(above(l)) { above(it) }.take(2).firstNotNullOfOrNull { h -> columns(h.text.substringBefore(':'), t) }?.firstOrNull { f.range.first in it.second }
                if (over2 != null) { label = tidy(over2.first); near = Near.ABOVE } else if (side != null && !(over != null && OCCASION.containsMatchIn(over.text) && !OCCASION.containsMatchIn(side.text))) { label = tidy(side.text); near = Near.LEFT } else if (over != null) { label = tidy(over.text); near = Near.ABOVE } else label = ""
            }
            // "Neha Chauhan | 22-Oct-1986" under "Date of Birth": in a list the column's title says what the date is, the row whose.
            if (l.listed && near == Near.LEFT) title(l)?.let { label = "$label ${tidy(it)}" }
            val (sentence, at) = sentence(l, f.range.first)
            val lead = sentence.substring(0, at.coerceIn(0, sentence.length)).split(Regex("[,;(]|(?<=[a-z]{3})\\.\\s")).let { ps -> ps.last().ifBlank { ps.getOrElse(ps.size - 2) { "" } } }.trim().split(WS).takeLast(6).joinToString(" ")
            val after = t.substring(f.range.last + 1).take(14)
            DateAt(f.date, t.substring(f.range), l, l.start + f.range.first, label, sentence, lead, CLOCK.containsMatchIn(after), rangeEnd, near)
        }
    }

    /** The sentence a value stands in (a printed line may break it), and where in it the value starts. */
    private fun sentence(l: Line, at: Int): Pair<String, Int> {
        val b = l.block
        if (b.kind == BlockKind.CELL || b.kind == BlockKind.FIELD) return if (l.listed) lines.filter { it.block.locator.table == b.locator.table && it.page == l.page && it.block.locator.row == b.locator.row }.joinToString(" ") { it.text } to 0 else l.text to at
        val whole = if (doc.format == app.smartconvo.engine.DocFormat.TXT) joined(l).let { (t, from) -> t to from + at } else b.text to l.start + at
        val all = app.smartconvo.engine.index.Text.sentences(whole.first.replace('\n', ' '))
        val i = all.indexOfFirst { whole.second in it }
        if (i < 0) return l.text to at
        var r = all[i]
        // "… at 10.30 a.m. in the society clubhouse." is one sentence.
        all.getOrNull(i + 1)?.takeIf { n -> Regex("(?i)\\b(a\\.m|p\\.m|rs|no|dt)\\.\\s*$").containsMatchIn(whole.first.substring(r)) && whole.first.substring(n).trimStart().firstOrNull()?.isLowerCase() == true }?.let { r = r.first..it.last }
        return whole.first.replace('\n', ' ').substring(r) to whole.second - r.first
    }

    /** In a plain text file every line is a block: a sentence goes on while the lines are full and unfinished. */
    private fun joined(l: Line): Pair<String, Int> {
        var a = l.index; var z = l.index
        fun runsOn(x: Line, y: Line) = x.text.length > 50 && !Regex("\\S\\s{4,}\\S").containsMatchIn(x.text) && !x.text.trimEnd().endsWith('.') && y.block.ordinal - x.block.ordinal <= 1
        while (a > 0 && l.index - a < 3 && runsOn(lines[a - 1], lines[a])) a--
        while (z < lines.size - 1 && z - l.index < 3 && runsOn(lines[z], lines[z + 1])) z++
        val head = lines.subList(a, l.index).joinToString("") { it.text + "\n" }
        return head + lines.subList(l.index, z + 1).joinToString("\n") { it.text } to head.length
    }

    private fun pairsIn(l: Line): List<Labelled> {
        val out = mutableListOf<Labelled>()
        val t = l.text
        val marks = COLON.findAll(t).filter { m -> labelish(m.groupValues[1]) }.toList()
        for ((i, m) in marks.withIndex()) {
            val end = marks.getOrNull(i + 1)?.range?.first ?: t.length
            val from = m.range.last + 1
            val v = t.substring(from.coerceAtMost(end), end).split(GAP).firstOrNull { it.isNotBlank() }.orEmpty()
            if (v.isNotBlank()) out += Labelled(tidy(m.groupValues[1]), v.trim(), l, l.start + t.indexOf(v, from), Near.INLINE)
            else if (i == marks.size - 1) lines.getOrNull(l.index + 1)?.takeIf { n -> COLON.find(n.text) == null && (n.block === l.block || n.block.ordinal == l.block.ordinal + 1) }?.let { n -> out += Labelled(tidy(m.groupValues[1]), n.text.trim(), n, n.start, Near.ABOVE) }
        }
        for (f in l.block.fields) if (f.start >= l.start && f.start < l.start + t.length && l.block.text.substring(f.start, f.end).isNotBlank()) out += Labelled(tidy(f.label), l.block.text.substring(f.start, f.end).lines().first().trim().trimStart(':', ' '), l, f.start, Near.INLINE)
        if (marks.isEmpty()) {
            // "NET PAYABLE     2,85,485.00": a wide gap or a run of dots parts the label from its value.
            t.trim().split(GAP).filter { it.isNotBlank() }.takeIf { it.size in 2..6 && it.size % 2 == 0 }?.chunked(2)?.takeIf { ps -> ps.all { (a, v) -> labelish(a) && ',' !in a && (v.any(Char::isDigit) || ps.size == 1) } }?.forEach { (a, v) -> out += Labelled(tidy(a), v.trim(), l, l.start + t.indexOf(v), Near.INLINE) }
            // "TOTAL RM 12.50"
            AMOUNT_END.find(t)?.let { m -> if (labelish(m.groupValues[1])) out += Labelled(tidy(m.groupValues[1]), m.groupValues[2], l, l.start + t.length - m.groupValues[2].length, Near.INLINE) }
            // "Insured  MRS. HEMA CHANDRASEKHAR", "DL No. KL07 20150012345"
            val two = t.trim().split(Regex("\\s{2,}"))
            if (out.isEmpty() && two.size >= 2 && labelish(two[0]) && two[0].split(WS).size <= 4) out += Labelled(tidy(two[0]), upToNextName(two[1], two.size > 2), l, l.start + t.indexOf(two[1]), Near.INLINE)
            NUMBERED.find(t)?.let { m -> out += Labelled(tidy(m.groupValues[1]), m.groupValues[2], l, l.start + m.groups[2]!!.range.first, Near.INLINE) }
            val heads = above(l)
            columns(heads?.text.orEmpty(), t)?.let { cs -> return out + cs.map { (h, r) -> Labelled(tidy(h), t.substring(r), l, l.start + r.first, Near.ABOVE) } }
            // Two boxes of label-over-value side by side: what stands across is the other box's label, not a value.
            val stacked = heading(l) || labelish(t) && byBlock.getValue(l.block.ordinal).size >= 3
            if (out.isEmpty() || !labelish(t)) {
                val side = left(l).takeIf { !stacked }
                // The cell beside it is a label unless it is a value of its own ("Aarav | 12").
                if (side != null && labelish(side.text) && !l.listed && !filled(side)) out += Labelled(tidy(side.text.trim().trimStart(':')), t.trim().trimStart(':', ' '), l, l.start, Near.LEFT)
                heads?.takeIf { labelish(it.text) && it.text.trim().split(WS).size <= 5 && !l.listed && !heading(l) }?.let { out += Labelled(tidy(it.text), t.trim().trimStart(':', ' '), l, l.start, Near.ABOVE) }
            }
        }
        for (o in out.toList()) NUMBERED.find(o.value)?.takeIf { it.range.last >= o.value.length - 2 }?.let { m -> out += Labelled(tidy(m.groupValues[1]), m.groupValues[2], o.line, o.from + m.groups[2]!!.range.first, Near.INLINE) }
        // "… for Loan A/c No. TW-5567120", inside a line.
        CODED.findAll(t).forEach { m -> if (out.none { it.value == m.groupValues[2] }) out += Labelled(tidy(m.groupValues[1]), m.groupValues[2], l, l.start + m.groups[2]!!.range.first, Near.INLINE) }
        return out
    }

    /** "MRS. HEMA CHANDRASEKHAR Agent": the next label ran into the value. */
    private fun upToNextName(v: String, more: Boolean): String {
        if (!more) return v.trim()
        val ws = v.trim().split(WS)
        val caps = ws.takeWhile { w -> w == w.uppercase() }
        return if (caps.isNotEmpty() && caps.size < ws.size) caps.joinToString(" ") else v.trim()
    }

    /** Columns too tight to tell apart: "Principal (Rs) Value Date" over "2,00,000.00 01-Apr-2025". Paired only when both sides count the same. */
    private fun columns(heads: String, values: String): List<Pair<String, IntRange>>? {
        if (heads.length !in 8..90 || !labelish(heads.replace("(", " ")) && heads.any(Char::isDigit)) return null
        val vs = VALUE_TOKEN.findAll(values).toList()
        if (vs.size < 2 || values.length - vs.sumOf { it.value.length } > vs.size + 2) return null
        var hs = heads.trim().split(HEAD_END).map { it.trim() }.filter { it.isNotEmpty() }
        // "Departs Arrives" over two dates.
        if (hs.size != vs.size) hs = heads.trim().split(WS)
        if (hs.size != vs.size) return null
        val fits = hs.zip(vs).all { (h, v) -> h.contains("date", true) == DateFinder.all(v.value).isNotEmpty() || DateFinder.all(v.value).isNotEmpty() && MOMENT.containsMatchIn(h) }
        return if (fits) hs.zip(vs) { h, v -> h to v.range } else null
    }

    /** "TOTAL / CASH / CHANGE" in one box and "12.50 / 15.00 / 2.50" in the box beside it. */
    private fun stacks(): List<Labelled> {
        val out = mutableListOf<Labelled>()
        val blocks = byBlock.values.filter { it.size >= 2 && it[0].placed }
        for (names in blocks) {
            if (names.any { !labelish(it.text) }) continue
            val v = blocks.filter { it.size == names.size && it[0].page == names[0].page && it[0].x0 >= names[0].x1 - 3 && kotlin.math.abs(it[0].y - names[0].y) < names[0].h * .6f && it.all { x -> VALUE_ONLY.matches(x.text.trim()) } }.minByOrNull { it[0].x0 } ?: continue
            names.zip(v) { n, x -> out += Labelled(tidy(n.text), x.text.trim(), x, x.start, Near.LEFT) }
        }
        return out
    }

    companion object {
        private val WS = Regex("\\s+")
        private val GAP = Regex("\\s{3,}|\\t|\\s*\\|\\s*|\\.{4,}|_{3,}")
        private val RANGE = Regex("(?i)^(-|–|—|to|till|until|upto|up to|and)\\W*(midnight of|the)?$|\\bto\\b[^\\d]{0,20}$")
        private val DATE_NAME = Regex("(?i)\\b(date|dt|due|dated|issued|valid|from|to|till|until|on|by|do[bij])\\b")
        private val FILLED = Regex("(?i)(mon|tue|wed|thu|fri|sat|sun)[a-z]*,?|(rs\\.?|inr|₹)\\s*[\\d,.]+(/-)?\\s*(on|dated|paid on)?")
        private val REFERENCE = Regex("(?i)^\\W*(our |your )?(ref|reference|letter no|file no|no\\b\\.?(?= ?:? ?\\S*/\\S*\\d)).*\\d")
        private val DATE_WORD = Regex("(?i)\\b(date|dated|dt)\\b\\W*$")
        private val NUMBERED = Regex("^\\s*([A-Z][A-Za-z./]*(?:\\s[A-Z][A-Za-z./]*){0,2}\\s(?:No\\.?|NO\\.?|Number|NUMBER))\\s+((?:[A-Z0-9/-]*\\d[A-Z0-9/-]*\\s?){1,4})(?=\\s|$)")
        private val CODED = Regex("\\b((?:[A-Z][A-Za-z/]*\\s){0,2}[A-Z][A-Za-z/.]*\\s(?:No\\.?|Number))\\s*:?\\s+((?=[A-Z0-9/-]*\\d{3})[A-Z0-9][A-Z0-9/-]{4,})(?![\\w])")
        private val HEAD_END = Regex("(?<=\\b(?:Date|date|DATE)|\\)|%|\\bNo\\.|\\b(?:Number|Value|Amount|Period|Balance)(?!\\s+(?:Date|\\()))\\s+")
        private val OCCASION = Regex("(?i)\\b(date|time|dt|day|departs?|departure|arrives?|arrival|valid\\w*|expiry|due|from|to|till|until|on|by|start|end|issued?|dob|doj|doi|period)\\b")
        private val MOMENT = Regex("(?i)^(?:expected |scheduled )?(delivery|pick-?up|journey|return|booking|departs?|departure|arrives?|arrival|from|to|start|end|issued|expiry|validity|check-?in|check-?out|dob|due)$")
        private val VALUE_TOKEN = Regex("\\d{1,2}([-/. ])(?:[A-Za-z]{3,9}|\\d{1,2})\\1\\d{2,4}(?!\\d)(?:,? \\d{1,2}:\\d{2}(?: ?[AaPp][Mm])?)?|\\d{5} \\d{5}(?!\\d)|[A-Z]{1,5}[0-9/-]*\\d{4,}|(?:Rs\\.?\\s?|₹\\s?)?\\d[\\d,.]*%?")
        private val CLOCK = Regex("^[\\s,]*(at\\s)?\\d{1,2}[:.]\\d{2}")
        private val COLON = Regex("([A-Za-z][A-Za-z0-9 ./&()'’#-]{0,45}?)\\s*(?:[:#]\\s*[-:]?|\\s:-)(?=\\s|[A-Z0-9₹$(+]|$)")
        private val AMOUNT_END = Regex("(?i)^(.*[A-Za-z)%:*].*?)\\s+((?:(?:rm|rs\\.?|inr|usd|₹|\\$|€|£)\\s*)?-?\\d[\\d,]*\\.\\d{2}|(?:rm|rs\\.?|inr|₹|\\$|€|£)\\s*\\d[\\d,]*)\\s*(?:/-|cr|dr|only)?$")
        internal val VALUE_ONLY = Regex("(?i)^\\W*(?:(?:rm|rs\\.?|inr|usd|₹|\\$|€|£)\\s*)?-?\\d[\\d,]*(?:\\.\\d+)?\\s*(?:%|/-|cr|dr|sr|s|only)?\\W*$")

        fun tidy(s: String) = s.replace(WS, " ").trim().trim(':', '*', '-', '–', '.', ',', '=', '(', '|', ' ', '•').trim()

        /** Words that could name a value: short, mostly letters, not itself a date, amount or code. */
        fun labelish(s: String): Boolean {
            val t = s.trim()
            if (t.length !in 2..60 || t.count(Char::isLetter) < 2) return false
            val words = t.split(WS)
            if (words.size > 8 || DateFinder.all(t).isNotEmpty()) return false
            // "GST @ 6%" and "Rate (Rs.)" are labels; "KL 07 CJ 4412" and "12658 / CHENNAI MAIL" are values.
            return words.count { w -> w.count(Char::isDigit) >= 2 && !w.contains('%') } == 0
        }

        private val cache = java.util.WeakHashMap<DocumentRevision, PaperFacts>()
        fun of(doc: DocumentRevision): PaperFacts = synchronized(cache) { cache.getOrPut(doc) { PaperFacts(doc) } }
    }
}
