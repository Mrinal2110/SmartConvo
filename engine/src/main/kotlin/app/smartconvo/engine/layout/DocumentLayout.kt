package app.smartconvo.engine.layout

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Box
import app.smartconvo.engine.FieldSpan
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.extract.FieldPatterns
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.index.Timeline
import kotlin.math.abs

/**
 * Reads a PDF from glyph positions: running headers and footers, printed page numbers, sections of a
 * bundled file, columns, tables, label/value grids and values typed into forms. Produces the blocks the
 * index searches, each with its page box.
 */
object DocumentLayout {
    class Result(val blocks: List<Block>, val skippedPages: List<Int>, val sections: List<Section>)

    /** A part of a bundled file: PDF pages [first]..[last], titled as printed. */
    data class Section(val title: String, val first: Int, val last: Int)

    /**
     * True when the PDF has no layout to read: nearly every line in one font size and one weight, each
     * line a single run of text (no columns, tables or forms), no typed-in values, and one even line pitch
     * (no paragraph gaps): a text dump printed to PDF.
     */
    fun isPlain(pages: List<PageGlyphs>): Boolean {
        val raw = pages.map { Words.lines(it) }
        val all = raw.flatten()
        if (all.size < 5) return false
        if (typedFonts(raw).isNotEmpty()) return false
        val modal = all.groupingBy { (it.size * 2).toInt() }.eachCount().maxOf { it.value }
        val multiChunk = all.count { it.chunks.size > 1 }
        val bold = all.count { l -> l.words.all { BOLD.containsMatchIn(it.font) } }
        // A text dump has one line pitch throughout; written documents leave gaps between paragraphs.
        val gaps = raw.flatMap { ls -> ls.zipWithNext { a, b -> b.y - a.y } }.filter { it > 0 }
        val pitch = gaps.groupingBy { (it * 2).toInt() }.eachCount().maxByOrNull { it.value }?.key ?: return false
        val even = gaps.count { kotlin.math.abs((it * 2).toInt() - pitch) <= 1 }
        return modal >= all.size * 0.95 && multiChunk <= all.size * 0.03 && bold <= all.size * 0.03 && even >= gaps.size * 0.9
    }

    fun read(pages: List<PageGlyphs>): Result {
        val raw = pages.map { Words.lines(it) }
        val typedFonts = typedFonts(raw)
        val lines = if (typedFonts.isEmpty()) raw else raw.map { ls -> ls.map { Line(it.words, typedFonts) } }
        val bodySize = bodyFontSize(lines)
        val furniture = furniture(pages, lines)
        val sections = sections(pages, lines, furniture, bodySize)
        val blocks = mutableListOf<Block>()
        val headingStyles = HashMap<Int, HeadingStyle>()
        val skipped = mutableListOf<Int>()
        var tableNo = -1
        var openTable: Region.Table? = null
        var titled = false
        for ((i, pageLines) in lines.withIndex()) {
            val pageNo = i + 1
            if (pageLines.sumOf { l -> l.text.count { it.isLetterOrDigit() } } < 16) { skipped += pageNo; continue }
            val section = sections.lastOrNull { pageNo >= it.first }?.title
            val body = pageLines.filter { it !in furniture[i] }
            var heading: String? = null
            var para = 0
            // The lines of the page as a reader counts them, top to bottom, for "page 2, line 7" in a source.
            fun linesOf(box: Box?): Pair<Int, Int>? {
                if (box == null) return null
                val at = pageLines.indices.filter { k -> val l = pageLines[k]; (l.y - l.size * 0.3f) in box.y0..box.y1 && l.x0 < box.x1 && l.x1 > box.x0 }
                return if (at.isEmpty()) null else at.first() + 1 to at.last() + 1
            }
            fun add(kind: BlockKind, text: String, box: Box?, fields: List<FieldSpan> = emptyList(), table: Int? = null, row: Int? = null, col: Int? = null, header: String? = null, role: String? = null, style: HeadingStyle? = null) {
                if (text.isBlank()) return
                if (kind == BlockKind.HEADING) { heading = text; style?.let { headingStyles[blocks.size] = it } }
                val lines = linesOf(box)
                blocks += Block(
                    blocks.size, kind, text,
                    SourceLocator(page = pageNo, heading = heading, paragraph = if (table == null) para++ else null, table = table, row = row, column = col, lineStart = lines?.first, lineEnd = lines?.second),
                    box, fields, section, header, role,
                )
            }
            // A running header that tops the first page is also the document's title ("Model Leave Benefit
            // Act, 1981" on every page): the first time, it is read as the title; after that, as furniture.
            val titleLine = if (titled || body.isEmpty()) null else furniture[i].filter { l ->
                l.y < pages[i].height * 0.09f && l.y < body.first().y && l.text.count(Char::isLetter) >= 4 && !PAGE_NO.containsMatchIn(l.text) &&
                    (l.size >= bodySize * 1.15f || l.words.all { BOLD.containsMatchIn(it.font) })
            }.minByOrNull { it.y }
            if (!body.isEmpty()) titled = true
            titleLine?.let { l -> add(BlockKind.HEADING, l.text.trim(), box(l.words), style = HeadingStyle(l.size, l.words.all { BOLD.containsMatchIn(it.font) })) }
            for (region in Regions.of(body)) when (region) {
                is Region.Text -> for (p in paragraphs(region.lines, bodySize, typedFonts)) add(p.kind, p.text, p.box, p.fields, style = HeadingStyle(p.size, p.bold))
                is Region.Grid -> for ((label, value) in region.pairs) {
                    val l = label.text.replace('\n', ' ').trim().trimEnd(':').trim()
                    val v = value.text
                    val text = "$l: $v"
                    add(BlockKind.FIELD, text, box(label.words + value.words), listOf(FieldSpan(l, text.length - v.length, text.length)))
                }
                // A row of labels that no table rows followed (a line of checkboxes) is plain text.
                is Region.Table -> if (region.rows.isEmpty()) add(BlockKind.PARAGRAPH, region.header.orEmpty().joinToString("  "), null) else {
                    // A table continues from the previous region or page when its columns line up (a repeated header is dropped).
                    val prevTable = openTable
                    val lastKind = blocks.lastOrNull { it.kind != BlockKind.FURNITURE }?.kind
                    val firstOnPage = blocks.none { it.locator.page == pageNo && it.kind != BlockKind.FURNITURE }
                    val map = prevTable?.let { Regions.columnMap(it, region) }
                    val continues = prevTable != null && map != null &&
                        (lastKind == BlockKind.CELL || firstOnPage && (region.header == null || region.header == prevTable.header))
                    if (!continues) tableNo++
                    val colOf = { k: Int -> if (continues) map!![k] else k }
                    val header = if (continues) prevTable!!.header else region.header
                    var rowNo = if (continues) (blocks.lastOrNull { it.locator.table == tableNo }?.locator?.row ?: -1) + 1 else 0
                    if (!continues && header != null) {
                        header.forEachIndexed { k, h -> add(BlockKind.CELL, h, null, table = tableNo, row = rowNo, col = k, header = h, role = "HEADER") }
                        rowNo++
                    }
                    for (r in region.rows) {
                        r.cells.forEachIndexed { k, c ->
                            val col = colOf(k)
                            if (c != null) add(BlockKind.CELL, c.text, box(c.words), table = tableNo, row = rowNo, col = col, header = header?.getOrNull(col)?.takeIf { it.isNotBlank() }, role = r.role)
                        }
                        rowNo++
                    }
                    // A continued table keeps the first page's columns, which are complete.
                    openTable = if (continues) prevTable else region
                }
            }
            // Headers and footers last, so they never interrupt a table or a paragraph.
            for (l in furniture[i]) if (l !== titleLine) blocks += Block(blocks.size, BlockKind.FURNITURE, l.text, SourceLocator(page = pageNo), box(l.words), section = section)
        }
        val levelled = headingLevels(blocks, headingStyles)
        return Result(runningTitles(repeatedAsFurniture(levelled, pages.size), pages.size), skipped, sections)
    }

    /** Size and weight of a heading's first line, which rank the heading against the document's other headings. */
    data class HeadingStyle(val size: Float, val bold: Boolean)

    /**
     * Heading levels from how headings look, in reading order. The first heading is level 1. A heading in a
     * smaller style than the one above it goes one level deeper; one in a larger or equal style closes the
     * deeper parts and sits beside the heading of that style. A style keeps the level it first got. Sizes
     * within half a point are one style; at one size, bold ranks above regular. A numbered heading
     * ("4.2 Late fees") is at least as deep as its number says.
     */
    internal fun headingLevels(blocks: List<Block>, styles: Map<Int, HeadingStyle>): List<Block> {
        if (styles.isEmpty()) return blocks
        fun key(s: HeadingStyle) = Math.round(s.size * 2) * 2 + if (s.bold) 1 else 0
        val seen = HashMap<Int, Int>()
        val stack = ArrayList<Int>() // style keys of the open headings, outermost first
        return blocks.mapIndexed { i, b ->
            if (b.kind != BlockKind.HEADING) return@mapIndexed b
            val s = styles[i] ?: return@mapIndexed b.copy(level = (stack.size + 1).coerceAtMost(6))
            val k = key(s)
            val known = seen[k]
            if (known != null && known <= stack.size + 1) {
                while (stack.size >= known) stack.removeAt(stack.size - 1)
            } else {
                while (stack.isNotEmpty() && stack.last() <= k) stack.removeAt(stack.size - 1)
            }
            stack += k
            val byLook = stack.size.coerceAtMost(6)
            seen.putIfAbsent(k, byLook)
            val byNumber = NUMBER_DEPTH.find(b.text.trimStart())?.groupValues?.get(1)?.count { it == '.' }?.plus(1) ?: 1
            b.copy(level = maxOf(byLook, byNumber).coerceAtMost(6))
        }
    }

    private val NUMBER_DEPTH = Regex("^(\\d{1,2}(?:\\.\\d{1,2}){1,3})\\b")

    /**
     * A title printed at the top of many pages ("Payment of Gratuity Act, 1972") is a running header, even when
     * it sits on one line with the page's first real heading ("…, 1972Section: 2"): the repeated part becomes
     * furniture and the rest stays. Its first appearance stays as the document's title.
     */
    private fun runningTitles(blocks: List<Block>, pageCount: Int): List<Block> {
        if (pageCount < 4) return blocks
        val firsts = blocks.filter { it.kind != BlockKind.FURNITURE }.groupBy { it.locator.page }.mapNotNull { (_, bs) -> bs.firstOrNull() }
        val counts = firsts.groupingBy { Text.normalize(it.text).trim() }.eachCount()
        val need = maxOf(3, (pageCount * 0.25).toInt())
        val titles = counts.filter { (t, n) -> n >= need && t.length in 4..80 }.keys
        if (titles.isEmpty()) return blocks
        val firstSet = firsts.toSet()
        val seen = HashSet<String>()
        val out = mutableListOf<Block>()
        for (b in blocks) {
            if (b !in firstSet) { out += b; continue }
            val norm = Text.normalize(b.text).trim()
            val title = titles.firstOrNull { norm == it } ?: titles.firstOrNull { norm.startsWith(it) && norm.length > it.length + 2 }
            if (title == null) { out += b; continue }
            val firstTime = seen.add(title)
            if (norm == title) { out += if (firstTime) b else b.copy(kind = BlockKind.FURNITURE, fields = emptyList()); continue }
            // Split the glued line: the repeated prefix is as long (in letters) as the title.
            var letters = 0; var cut = 0
            val want = title.count { it.isLetterOrDigit() }
            while (cut < b.text.length && letters < want) { if (b.text[cut].isLetterOrDigit()) letters++; cut++ }
            val rest = b.text.substring(cut).trim()
            out += b.copy(kind = BlockKind.FURNITURE, text = b.text.substring(0, cut).trim(), fields = emptyList())
            if (rest.isNotEmpty()) out += b.copy(text = rest, fields = emptyList(), kind = BlockKind.PARAGRAPH)
        }
        return out.mapIndexed { i, b -> if (b.ordinal == i) b else b.copy(ordinal = i) }
    }

    /** A paragraph printed on many pages (a footnote, a disclaimer) is page furniture, not content. */
    private fun repeatedAsFurniture(blocks: List<Block>, pageCount: Int): List<Block> {
        if (pageCount < 3) return blocks
        val pagesOf = HashMap<String, MutableSet<Int>>()
        for (b in blocks) if (b.kind == BlockKind.PARAGRAPH && b.text.length >= 20) pagesOf.getOrPut(Text.normalize(b.text)) { HashSet() } += b.locator.page ?: 0
        val need = maxOf(3, (pageCount * 0.3).toInt())
        return blocks.map { b ->
            if (b.kind == BlockKind.PARAGRAPH && (pagesOf[Text.normalize(b.text)]?.size ?: 0) >= need) b.copy(kind = BlockKind.FURNITURE, fields = emptyList()) else b
        }
    }

    fun box(words: List<Word>): Box? = if (words.isEmpty()) null else Box(words.minOf { it.x0 }, words.minOf { it.top }, words.maxOf { it.x1 }, words.maxOf { it.bottom })

    private fun bodyFontSize(lines: List<List<Line>>): Float {
        val counts = HashMap<Int, Int>()
        for (l in lines.flatten()) for (w in l.words) counts.merge((w.size * 2).toInt(), w.text.length, Int::plus)
        return (counts.maxByOrNull { it.value }?.key ?: 20) / 2f
    }

    // ------------------------------------------------------------------ typed-in form values

    /** Font family without subset prefix and style: "ABCDEF+CourierNewPS-BoldMT" → "couriernew". */
    fun family(font: String): String = font.substringAfter('+').lowercase()
        .replace(Regex("[-,_ ]?(bold|italic|oblique|regular|roman|book|medium|light|semibold|black)"), "")
        .replace(Regex("(ps)?(mt)?$"), "").replace(Regex("[-, ]"), "")

    /**
     * Fonts used for values typed into a form: a monospace font next to proportional template text, or a
     * minority family that sits inside lines of another family on several lines.
     */
    internal fun typedFonts(lines: List<List<Line>>): Set<String> {
        val chars = HashMap<String, Int>()
        val inline = HashMap<String, Int>()
        val sameLine = HashMap<String, Int>()
        for (l in lines.flatten()) {
            for (w in l.words) chars.merge(family(w.font), w.text.length, Int::plus)
            val fams = l.words.map { family(it.font) }.toSet()
            if (fams.size > 1) for (f in fams) sameLine.merge(f, 1, Int::plus)
            // Inline: the family touches another family inside one run of text (same chunk), as a value on a blank does.
            val seen = HashSet<String>()
            for (c in l.chunks) for ((a, b) in c.zipWithNext()) {
                val fa = family(a.font); val fb = family(b.font)
                if (fa != fb) { seen += fa; seen += fb }
            }
            for (f in seen) inline.merge(f, 1, Int::plus)
        }
        val total = chars.values.sum().coerceAtLeast(1)
        val main = chars.maxByOrNull { it.value }?.key
        return chars.keys.filter { f ->
            // A typewriter font beside template text on a few lines; any other minority font must sit inside the
            // running text itself on a good share of its lines (a bold amount column or a heading font does not).
            f != main && !SYMBOL_FONT.containsMatchIn(f) &&
                (MONO.containsMatchIn(f) && (sameLine[f] ?: 0) >= 3 ||
                    (inline[f] ?: 0) >= 3 && chars[f]!! * 5 < total && (inline[f] ?: 0) * 4 >= lineCount(lines, f))
        }.toSet()
    }

    /** Lines that use family [f] at all. */
    private fun lineCount(lines: List<List<Line>>, f: String) = lines.sumOf { ls -> ls.count { l -> l.words.any { family(it.font) == f } } }

    private val MONO = Regex("courier|mono|consol|typewriter|ocr")
    private val SYMBOL_FONT = Regex("symbol|dingbat|wingding|webding|icon|emoji")

    // ------------------------------------------------------------------ running text

    class Para(val kind: BlockKind, val text: String, val box: Box?, val fields: List<FieldSpan>, val size: Float = 0f, val bold: Boolean = false)

    /**
     * Joins lines of one column into paragraphs. A new paragraph starts after a wider gap, at a heading
     * (larger or bold short line, or a numbered clause title such as "6. RENT AND CHARGES."), a bullet,
     * a "Label: value" line or a dated entry. Typed-in values keep their place and become fields named by
     * the template words around them.
     */
    fun paragraphs(lines: List<Line>, bodySize: Float, typedFonts: Set<String>): List<Para> {
        val out = mutableListOf<Para>()
        val buf = mutableListOf<Line>()
        fun flush() {
            if (buf.isEmpty()) return
            out += para(BlockKind.PARAGRAPH, buf.toList(), typedFonts)
            buf.clear()
        }
        val pitch = lines.zipWithNext { a, b -> b.y - a.y }.filter { it > 0 }.sorted().let { if (it.isEmpty()) bodySize * 1.3f else it[it.size / 3] }
        for ((i, l) in lines.withIndex()) {
            val text = l.text
            val typedOnly = l.words.all { family(it.font) in typedFonts }
            val big = l.size >= bodySize * 1.2f
            val bold = l.words.all { BOLD.containsMatchIn(it.font) } && !typedOnly
            val shortLine = text.length <= 70 && (!text.trimEnd().endsWith('.') || ABBREVIATION_END.containsMatchIn(text)) && !text.trimEnd().endsWith(',')
            // A large title may have a colon ("FrostLine refrigerators: compare models"); with no figure after it, it's no label.
            val bigTitle = l.size >= bodySize * 1.3f && text.substringAfter(':').none { it.isDigit() }
            val gapBefore = if (i == 0) 0f else l.y - lines[i - 1].y
            // A line right under a paragraph line of the same size and style continues it (address blocks), even if bold or large.
            val continues = buf.isNotEmpty() && gapBefore <= 1.45f * pitch && abs(buf.last().size - l.size) < 0.5f &&
                (big || buf.last().words.all { BOLD.containsMatchIn(it.font) })
            // A bold run inside a paragraph is emphasis, not a title: it starts in lower case or follows an unfinished line.
            val midSentence = text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() == true ||
                !big && buf.isNotEmpty() && gapBefore <= 1.3f * pitch && !buf.last().text.trimEnd().let { t -> t.endsWith('.') || t.endsWith(':') || t.endsWith('?') || t.endsWith('!') }
            // A line whose sentence carries on in lower case on the next line, same size, opens a paragraph.
            val next = lines.getOrNull(i + 1)
            val wrapsOn = next != null && abs(next.size - l.size) < 0.5f && next.y - l.y <= 1.45f * pitch &&
                next.text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() == true && !text.trimEnd().endsWith('.')
            val isHeading = !continues && !midSentence && !wrapsOn && !typedOnly && shortLine && text.any { it.isLetter() } && (big || (bold && text.split(' ').size <= 10)) &&
                (bigTitle || !FieldPatterns.LABEL_VALUE.containsMatchIn(text)) && !VALUE_IN_LINE.containsMatchIn(text) && !notTitle(text)
            when {
                isHeading -> {
                    // Consecutive title lines of the same size form one heading ("Business Guild:" / "Connecting …").
                    val prev = out.lastOrNull()
                    if (big && buf.isEmpty() && prev != null && prev.kind == BlockKind.HEADING && i > 0 && abs(lines[i - 1].size - l.size) < 0.5f && gapBefore < 2.2f * l.size &&
                        lines[i - 1].text == prev.text.substringAfterLast('\n')
                    ) {
                        out[out.size - 1] = Para(BlockKind.HEADING, prev.text + "\n" + text, prev.box?.let { b -> box(l.words)?.let { b.union(it) } }, emptyList(), prev.size, prev.bold)
                    } else { flush(); out += para(BlockKind.HEADING, listOf(l), typedFonts) }
                }
                labelLine(text) && !CLAUSE.containsMatchIn(text) || Timeline.isEntryLine(text) -> {
                    flush(); out += para(BlockKind.PARAGRAPH, listOf(l), typedFonts)
                }
                else -> {
                    val newPara = buf.isNotEmpty() && (gapBefore > 1.45f * pitch || BULLET.containsMatchIn(text) || CLAUSE.containsMatchIn(text) ||
                        (buf.size == 1 && Text.isSectionTitle(buf[0].text) && !notTitle(buf[0].text)))
                    if (newPara) flush()
                    if (CLAUSE.containsMatchIn(text)) {
                        // "6. RENT AND CHARGES. Unless modified…": the clause title is a heading of its own.
                        val m = CLAUSE.find(text)!!
                        flush()
                        out += Para(BlockKind.HEADING, m.value.trim().trimEnd('.'), box(l.words), emptyList(), l.size, l.words.all { BOLD.containsMatchIn(it.font) })
                    }
                    buf += l
                }
            }
        }
        flush()
        return out
    }

    /** A date, an amount or a code with digits: a line holding one is a value, not a title ("Invoice number QX42ZP7B-0001"). */
    private val VALUE_IN_LINE = Regex("\\b(?=[A-Z0-9-]*\\d)(?=[A-Z0-9-]*[A-Z])[A-Z0-9-]{6,}\\b|\\b\\d{1,2},? \\d{4}\\b|[₹$€£]\\s?\\d|\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}")

    /** "Due date: …" on a line of its own; "delivered to you if: (a) …" inside a sentence is not a label. */
    private fun labelLine(text: String): Boolean =
        FieldPatterns.LABEL_VALUE.find(text)?.groupValues?.get(1)?.firstOrNull()?.isUpperCase() == true || LEADER_LINE.containsMatchIn(text)

    /** "Check-out .................. Mon, 28 Dec 2026": dots lead from a name to its value. */
    private val LEADER_LINE = Regex("^[A-Z][^.]{1,40}?\\s?\\.{4,}\\s?\\S")

    /** Address, contact or list lines are never titles: two commas, an e-mail, a long digit run, mostly figures. */
    internal fun notTitle(text: String): Boolean =
        text.count { it == ',' } >= 2 || '@' in text || DATE_OR_MONEY.containsMatchIn(text) || Regex("\\d{6,}").containsMatchIn(text.replace(" ", "")) ||
            text.count { it.isLetter() } * 2 < text.count { !it.isWhitespace() }

    private val DATE_OR_MONEY = Regex("(?i)\\b\\d{1,2}(st|nd|rd|th)?[ -](jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?[ -]\\d{2,4}\\b|\\brs\\.?\\s?\\d|[₹$€£]\\s?\\d")

    private val BOLD = Regex("bold|black|heavy|semibold", RegexOption.IGNORE_CASE)
    /** A name that ends in an abbreviation's full stop is still a title: "Gulf Coast Plumbing Co." */
    private val ABBREVIATION_END = Regex("\\b(Co|Ltd|Inc|Pvt|Corp|Bros|LLC|LLP|Dept|Govt|St|Dr|Jr|Sr)\\.\\s*$")
    private val BULLET = Regex("^(?:[•▪●◦‣∙·*–→✓✕-]|\\d{1,2}[.)](?=\\s))\\s*")
    /** A numbered clause title in capitals: "6. RENT AND CHARGES." / "XIII. WAIVER/SEVERABILITY CLAUSE." */
    private val CLAUSE = Regex("^(?:\\d{1,2}|[IVXL]{1,6})\\.\\s+[A-Z][A-Z0-9 ,&/'’()-]{2,60}\\.")

    /** Text of lines in reading order, with spans for typed-in values and the words around them. */
    private fun para(kind: BlockKind, ls: List<Line>, typedFonts: Set<String>): Para {
        val sb = StringBuilder()
        val spans = mutableListOf<Triple<Int, Int, Boolean>>() // start, end, typed
        val words = ls.flatMap { it.words }
        // Short stacked lines (an address, a name over a company) keep their line breaks: each line is its own part.
        val stacked = ls.size >= 2 && ls.all { l -> l.text.length <= 48 && !l.text.trimEnd().endsWith('.') && ListMarkers.of(l.text.trimStart()) == null } &&
            ls.zipWithNext().all { (a, b) -> b.text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() != true }
        val lineStarts = if (stacked) ls.drop(1).map { it.words.first() }.toSet() else emptySet()
        for (w in words) {
            if (sb.isNotEmpty()) sb.append(if (w in lineStarts) '\n' else ' ')
            val start = sb.length
            sb.append(w.text)
            spans += Triple(start, sb.length, family(w.font) in typedFonts)
        }
        val text = sb.toString()
        val fields = mutableListOf<FieldSpan>()
        var i = 0
        while (i < spans.size) {
            if (!spans[i].third) { i++; continue }
            var j = i
            // A typed value continues over typed words; a single comma between names stays inside it.
            while (j + 1 < spans.size && spans[j + 1].third) j++
            val start = spans[i].first; val end = spans[j].second
            val before = (i - 1 downTo maxOf(0, i - 10)).takeWhile { k -> !spans[k].third && !text.substring(spans[k].first, spans[k].second).let { it.endsWith('.') && it.length > 3 } }
                .reversed().joinToString(" ") { k -> text.substring(spans[k].first, spans[k].second) }
            val after = (j + 1 until minOf(spans.size, j + 7)).takeWhile { k -> !spans[k].third }
                .map { k -> text.substring(spans[k].first, spans[k].second) }
                .let { ws -> val cut = ws.indexOfFirst { it.endsWith('.') || it.endsWith(';') || it.endsWith(':') }; if (cut >= 0) ws.take(cut + 1) else ws }
                .joinToString(" ")
            val label = listOf(before, after).filter { it.isNotBlank() }.joinToString(" … ")
            if (text.substring(start, end).any { it.isLetterOrDigit() }) fields += FieldSpan(label.trim().trimEnd(',', ';'), start, end, typed = true)
            i = j + 1
        }
        return Para(kind, text, box(words), fields, ls.first().size, ls.first().words.all { BOLD.containsMatchIn(it.font) })
    }

    // ------------------------------------------------------------------ headers, footers, page numbers, sections

    /** Lines near the top or bottom edge that repeat on most pages (numbers ignored), or carry a page number. */
    private fun furniture(pages: List<PageGlyphs>, lines: List<List<Line>>): List<Set<Line>> {
        fun edge(l: Line, p: PageGlyphs) = l.y < p.height * 0.09f || l.y > p.height * 0.91f
        // Digits stay in the key: rows of a table ("03 Nov 2023 Money Sent") must not pass for a running header.
        fun key(l: Line) = Text.normalize(l.text).split(' ').filter { it.isNotBlank() }.take(4).joinToString(" ")
        val counts = HashMap<String, Int>()
        for ((i, ls) in lines.withIndex()) ls.filter { edge(it, pages[i]) }.map { key(it) }.toSet().forEach { counts.merge(it, 1, Int::plus) }
        val need = maxOf(2, (pages.size * 0.3).toInt())
        return lines.mapIndexed { i, ls ->
            ls.filter { l ->
                edge(l, pages[i]) && ((counts[key(l)] ?: 0) >= need && l.chunks.size < 3 || PAGE_NO.containsMatchIn(l.text)) ||
                    l.y > pages[i].height * 0.75f && PAGE_NO.matches(l.text.trim())
            }.toSet()
        }
    }

    val PAGE_NO = Regex("(?i)\\bpage\\s+(\\d{1,4})\\s*(?:of|/)\\s*(\\d{1,4})\\b|^\\s*(\\d{1,4})\\s*/\\s*(\\d{1,4})\\s*$|^\\s*page\\s+(\\d{1,4})\\s*$")

    /**
     * Splits a bundled file into its parts: a part starts where the printed "Page 1 of N" restarts, or where a
     * page opens with a large title. Slides (wide pages) are one part each, named by their title.
     */
    private fun sections(pages: List<PageGlyphs>, lines: List<List<Line>>, furniture: List<Set<Line>>, bodySize: Float): List<Section> {
        val starts = mutableListOf<Pair<Int, String>>()
        val slides = pages.isNotEmpty() && pages.count { it.width > it.height * 1.2f } * 2 > pages.size
        for ((i, ls) in lines.withIndex()) {
            val body = ls.filter { it !in furniture[i] }
            if (body.isEmpty()) continue
            val printed = furniture[i].firstNotNullOfOrNull { l -> PAGE_NO.find(l.text)?.groupValues?.get(1)?.toIntOrNull() }
            val topZone = body.filter { it.y < pages[i].height * 0.3f }
            val maxSize = topZone.maxOfOrNull { it.size } ?: 0f
            val title = topZone.filter { it.size >= maxSize - 0.5f && it.size >= bodySize * 1.25f && !notTitle(it.text) }.take(2).joinToString(" ") { it.text.trim() }
            val restart = printed == 1
            when {
                slides -> starts += i + 1 to (title.ifBlank { body.first().text })
                restart -> starts += i + 1 to (title.ifBlank { body.first().text.take(60) })
                printed == null && title.isNotBlank() && (starts.isEmpty() || i == 0 || title.length >= 6) -> starts += i + 1 to title
                starts.isEmpty() -> starts += i + 1 to (title.ifBlank { body.first().text.take(60) })
            }
        }
        return starts.mapIndexed { k, (first, title) ->
            Section(title.replace(Regex("\\s+"), " ").trim(), first, (starts.getOrNull(k + 1)?.first ?: (pages.size + 1)) - 1)
        }
    }
}
