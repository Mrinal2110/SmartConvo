package com.folenzo.app.engine.extract

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.ExtractedDocument
import com.folenzo.app.engine.SourceLocator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Small readers for the other everyday formats, written for this app (no office library):
 * Excel (.xlsx), PowerPoint (.pptx), OpenDocument text / sheets / slides (.odt, .ods, .odp) and EPUB.
 * All of them are zip files of XML. They produce the same blocks as PDF and Word: headings, paragraphs,
 * and table cells with their column headers, so every question type works the same way.
 *
 * Safety: entry count, entry size and total unpacked size are capped (zip bombs), entity expansion is
 * never performed (no DTDs are read), and nothing is written to disk.
 */
object OfficeReaders {
    private const val MAX_ENTRIES = 5_000
    private const val MAX_TOTAL = 120L * 1024 * 1024
    private const val MAX_SHEET_ROWS = 20_000
    private const val MAX_COLS = 60

    fun kindOf(bytes: ByteArray, fileName: String): DocFormat? {
        val lower = fileName.lowercase()
        EXTENSIONS.entries.firstOrNull { (ext, _) -> lower.endsWith(ext) }?.let { return it.value }
        val names = try { entryNames(bytes) } catch (e: Exception) { return null }
        return when {
            "xl/workbook.xml" in names -> DocFormat.XLSX
            "ppt/presentation.xml" in names -> DocFormat.PPTX
            "META-INF/container.xml" in names && names.any { it.endsWith(".opf") } -> DocFormat.EPUB
            "content.xml" in names -> when (mimetype(bytes)) {
                "application/vnd.oasis.opendocument.text" -> DocFormat.ODT
                "application/vnd.oasis.opendocument.spreadsheet" -> DocFormat.ODS
                "application/vnd.oasis.opendocument.presentation" -> DocFormat.ODP
                else -> null
            }
            else -> null
        }
    }

    fun extract(name: String, bytes: ByteArray, kind: DocFormat, images: ImageTextSource? = null): ExtractedDocument {
        val parts = unzip(bytes)
        val pictures = mutableListOf<OfficePictures.Place>()
        val typed = when (kind) {
            DocFormat.XLSX -> xlsx(parts)
            DocFormat.PPTX -> pptx(parts, pictures)
            DocFormat.ODT -> odfText(parts)
            DocFormat.ODS -> odfSheets(parts)
            DocFormat.ODP -> odfSlides(parts)
            DocFormat.EPUB -> epub(parts)
            else -> error("not an office format: $kind")
        }
        val (blocks, notes) = OfficePictures.add(bytes, typed, pictures, images)
        if (blocks.isEmpty()) throw ImportException("This file contains no readable text.")
        return ExtractedDocument(name, kind, blocks.mapIndexed { i, b -> b.copy(ordinal = i) }, notes, pageCount = blocks.mapNotNull { it.locator.page }.maxOrNull())
    }

    private val EXTENSIONS = linkedMapOf(
        ".xlsx" to DocFormat.XLSX, ".xlsm" to DocFormat.XLSX, ".pptx" to DocFormat.PPTX, ".ppsx" to DocFormat.PPTX,
        ".odt" to DocFormat.ODT, ".ods" to DocFormat.ODS, ".odp" to DocFormat.ODP, ".epub" to DocFormat.EPUB,
    )

    // ------------------------------------------------------------------ zip

    private fun entryNames(bytes: ByteArray): Set<String> = ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
        buildSet { var n = 0; while (true) { val e = z.nextEntry ?: break; add(e.name); if (++n > MAX_ENTRIES) break } }
    }

    private fun mimetype(bytes: ByteArray): String? = unzip(bytes, only = setOf("mimetype"))["mimetype"]?.toString(Charsets.US_ASCII)?.trim()

    internal fun unzip(bytes: ByteArray, only: Set<String>? = null): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                var count = 0
                while (true) {
                    val e = z.nextEntry ?: break
                    if (++count > MAX_ENTRIES) throw ImportException("This file has too many parts to open safely.")
                    if (e.isDirectory || (only != null && e.name !in only)) continue
                    if (!(e.name.endsWith(".xml") || e.name.endsWith(".rels") || e.name.endsWith(".opf") || e.name.endsWith(".xhtml") ||
                            e.name.endsWith(".html") || e.name.endsWith(".htm") || e.name == "mimetype")) continue
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val n = z.read(chunk); if (n < 0) break
                        total += n
                        if (buf.size() + n > Limits.MAX_DOCX_XML_BYTES || total > MAX_TOTAL) throw ImportException("This file is too large to process safely.")
                        buf.write(chunk, 0, n)
                    }
                    out[e.name] = buf.toByteArray()
                }
            }
        } catch (e: ZipException) {
            throw ImportException("This file is damaged and cannot be opened.")
        }
        return out
    }

    private fun text(parts: Map<String, ByteArray>, name: String) = parts[name]?.toString(Charsets.UTF_8)

    // ------------------------------------------------------------------ tiny XML scanning

    internal class Tag(val name: String, val attrs: String, val closing: Boolean, val selfClosing: Boolean, val text: String?)

    private val TOKEN = Regex("<!--.*?-->|<!\\[CDATA\\[(.*?)]]>|<[!?][^>]*>|<(/?)([A-Za-z0-9_:.-]+)([^>]*?)(/?)>|([^<]+)", RegexOption.DOT_MATCHES_ALL)

    internal fun scan(xml: String): Sequence<Tag> = TOKEN.findAll(xml).mapNotNull { m ->
        when {
            m.value.startsWith("<!--") || m.value.startsWith("<?") || (m.value.startsWith("<!") && !m.value.startsWith("<![CDATA[")) -> null
            m.value.startsWith("<![CDATA[") -> Tag("#text", "", false, false, m.groupValues[1])
            m.groupValues[6].isNotEmpty() -> Tag("#text", "", false, false, decode(m.groupValues[6]))
            else -> Tag(m.groupValues[3], m.groupValues[4], m.groupValues[2] == "/", m.groupValues[5] == "/", null)
        }
    }

    internal fun attr(attrs: String, name: String): String? =
        Regex("(?:^|\\s)" + Regex.escape(name) + "\\s*=\\s*\"([^\"]*)\"").find(attrs)?.groupValues?.get(1)?.let(::decode)
            ?: Regex("(?:^|\\s)" + Regex.escape(name) + "\\s*=\\s*'([^']*)'").find(attrs)?.groupValues?.get(1)?.let(::decode)

    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos|nbsp);")
    internal fun decode(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") -> e.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: ""
            e.startsWith("#") -> e.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) } ?: ""
            e == "amp" -> "&"; e == "lt" -> "<"; e == "gt" -> ">"; e == "quot" -> "\""; e == "apos" -> "'"; else -> " "
        }
    }

    private fun clean(s: String) = s.replace('\u00A0', ' ').replace(Regex("[ \\t]+"), " ").replace(Regex(" *\\n *"), "\n").trim()

    // ------------------------------------------------------------------ table helper

    /** Rows of one sheet or table → CELL blocks (header from the first row with text), plus a heading. */
    internal fun tableBlocks(title: String, rows: List<List<String>>, tableNo: Int, page: Int?, out: MutableList<Block>) {
        val nonEmpty = rows.filter { r -> r.any { it.isNotBlank() } }
        if (nonEmpty.isEmpty()) return
        out += Block(0, BlockKind.HEADING, title, SourceLocator(page = page, heading = title), section = title)
        val header = nonEmpty.first().takeIf { r -> r.count { it.isNotBlank() } >= 2 && r.none { looksNumeric(it) } }
        for ((ri, r) in nonEmpty.withIndex()) {
            for ((ci, v) in r.withIndex()) {
                if (v.isBlank()) continue
                val h = if (ri > 0) header?.getOrNull(ci)?.takeIf { it.isNotBlank() } else null
                out += Block(
                    0, BlockKind.CELL, v, SourceLocator(page = page, heading = title, table = tableNo, row = ri, column = ci),
                    section = title, header = h, role = if (ri == 0 && header != null) "HEADER" else null,
                )
            }
        }
    }

    private fun looksNumeric(s: String) = s.isNotBlank() && s.trim().matches(Regex("[-+₹$€£]?[\\d,]+(?:\\.\\d+)?%?"))

    // ------------------------------------------------------------------ XLSX

    // Lab DC-022: some writers prefix every element ("x:row", "x:c"); read by local name.
    private fun scanLocal(xml: String): Sequence<Tag> = scan(xml).map { t ->
        if (t.name.contains(':')) Tag(t.name.substringAfter(':'), t.attrs, t.closing, t.selfClosing, t.text) else t
    }

    private fun xlsx(parts: Map<String, ByteArray>): List<Block> {
        val shared = mutableListOf<String>()
        text(parts, "xl/sharedStrings.xml")?.let { xml ->
            val sb = StringBuilder(); var inSi = false; var inT = false; var inRph = false
            for (t in scanLocal(xml)) when {
                t.name == "si" && !t.closing -> { inSi = true; sb.clear(); if (t.selfClosing) { shared += ""; inSi = false } }
                t.name == "si" && t.closing -> { shared += clean(sb.toString()); inSi = false }
                t.name == "rPh" -> inRph = !t.closing && !t.selfClosing // phonetic hints are not part of the text
                t.name == "t" -> inT = !t.closing && !t.selfClosing
                t.text != null && inSi && inT && !inRph -> sb.append(t.text)
            }
        }
        val rels = relTargets(text(parts, "xl/_rels/workbook.xml.rels"), "xl/")
        val sheets = mutableListOf<Pair<String, String>>() // name, part
        var date1904 = false
        val cellFormats = xlsxCellFormats(text(parts, "xl/styles.xml"))
        text(parts, "xl/workbook.xml")?.let { xml ->
            for (t in scanLocal(xml)) if (t.name == "workbookPr" && !t.closing) {
                attr(t.attrs, "date1904")?.let { date1904 = it == "1" || it.equals("true", ignoreCase = true) }
            } else if (t.name == "sheet" && !t.closing) {
                val n = attr(t.attrs, "name") ?: "Sheet"
                val rid = attr(t.attrs, "r:id")
                val part = rid?.let { rels[it] } ?: "xl/worksheets/sheet${sheets.size + 1}.xml"
                sheets += n to part
            }
        }
        val out = mutableListOf<Block>()
        for ((si, sheet) in sheets.withIndex()) {
            val xml = text(parts, sheet.second) ?: continue
            val rows = sortedMapOf<Int, MutableMap<Int, String>>()
            var ref = ""; var type = ""; var style = 0; var inV = false; var inIs = false; val v = StringBuilder()
            for (t in scanLocal(xml)) when {
                t.name == "c" && !t.closing -> {
                    ref = attr(t.attrs, "r") ?: ""; type = attr(t.attrs, "t") ?: ""; v.clear()
                    style = attr(t.attrs, "s")?.toIntOrNull() ?: 0
                    if (t.selfClosing) ref = ""
                }
                (t.name == "v" || (t.name == "t" && inIs)) && !t.closing && !t.selfClosing -> inV = true
                (t.name == "v" || t.name == "t") && t.closing -> inV = false
                t.name == "is" -> inIs = !t.closing && !t.selfClosing
                t.text != null && inV -> v.append(t.text)
                t.name == "c" && t.closing && ref.isNotEmpty() -> {
                    val (col, row) = cellRef(ref) ?: continue
                    if (row > MAX_SHEET_ROWS || col >= MAX_COLS) continue
                    val raw = v.toString()
                    val value = when (type) {
                        "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                        "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                        // An ISO date cell ("2023-11-01T00:00:00"), written by some tools instead of a serial.
                        "d" -> isoDate(raw)
                        // A number shows as Excel shows it: dates, percentages and currency use the cell's format.
                        "", "n" -> NumberFormats.format(raw, cellFormats.getOrNull(style), date1904)
                        // "str" (formula string), "inlineStr" and "e" (error) carry their text directly.
                        else -> raw
                    }
                    if (value.isNotBlank()) rows.getOrPut(row) { mutableMapOf() }[col] = clean(value)
                }
            }
            val width = rows.values.maxOfOrNull { (it.keys.maxOrNull() ?: 0) + 1 } ?: 0
            tableBlocks(sheet.first, rows.values.map { r -> List(width) { r[it] ?: "" } }, si, si + 1, out)
        }
        return out
    }

    /**
     * styles.xml → the format code of each cell style (the "s" index on a cell), or null for General.
     * Custom codes come from numFmts; ids without one are Excel's built-in formats.
     */
    internal fun xlsxCellFormats(xml: String?): List<String?> {
        if (xml == null) return emptyList()
        val custom = HashMap<Int, String>()
        val out = mutableListOf<String?>()
        var inXfs = false
        for (t in scanLocal(xml)) when {
            t.name == "numFmt" && !t.closing -> {
                val id = attr(t.attrs, "numFmtId")?.toIntOrNull(); val code = attr(t.attrs, "formatCode")
                if (id != null && code != null) custom[id] = code
            }
            t.name == "cellXfs" -> inXfs = !t.closing && !t.selfClosing
            t.name == "xf" && !t.closing && inXfs -> {
                val id = attr(t.attrs, "numFmtId")?.toIntOrNull() ?: 0
                out += if (id == 0) null else custom[id] ?: NumberFormats.builtin(id)
            }
        }
        return out
    }

    private fun isoDate(raw: String): String {
        val s = raw.trim()
        return try {
            if (s.length <= 10) java.time.LocalDate.parse(s).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH))
            else java.time.LocalDateTime.parse(s.removeSuffix("Z")).let { dt ->
                dt.format(java.time.format.DateTimeFormatter.ofPattern(if (dt.toLocalTime() == java.time.LocalTime.MIDNIGHT) "d MMM yyyy" else "d MMM yyyy HH:mm", java.util.Locale.ENGLISH))
            }
        } catch (e: Exception) { s }
    }

    /** "C12" → (2, 12). */
    private fun cellRef(r: String): Pair<Int, Int>? {
        val m = Regex("^([A-Z]{1,3})(\\d+)$").find(r) ?: return null
        val col = m.groupValues[1].fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) } - 1
        return col to m.groupValues[2].toInt()
    }

    internal fun relTargets(xml: String?, base: String): Map<String, String> {
        if (xml == null) return emptyMap()
        return scan(xml).filter { it.name == "Relationship" && !it.closing }.mapNotNull { t ->
            val id = attr(t.attrs, "Id") ?: return@mapNotNull null
            val target = attr(t.attrs, "Target") ?: return@mapNotNull null
            id to (if (target.startsWith("/")) target.removePrefix("/") else base + target.removePrefix("./"))
        }.toMap()
    }

    // ------------------------------------------------------------------ PPTX

    private fun pptx(parts: Map<String, ByteArray>, pictures: MutableList<OfficePictures.Place>): List<Block> {
        val slideOrder = mutableListOf<String>()
        val rels = relTargets(text(parts, "ppt/_rels/presentation.xml.rels"), "ppt/")
        text(parts, "ppt/presentation.xml")?.let { xml ->
            for (t in scan(xml)) if (t.name == "p:sldId" && !t.closing) attr(t.attrs, "r:id")?.let { rels[it] }?.let { slideOrder += it }
        }
        if (slideOrder.isEmpty()) slideOrder += parts.keys.filter { Regex("^ppt/slides/slide\\d+\\.xml$").matches(it) }
            .sortedBy { Regex("\\d+").findAll(it).last().value.toInt() }
        val out = mutableListOf<Block>()
        for ((i, part) in slideOrder.withIndex()) {
            val xml = text(parts, part) ?: continue
            val page = i + 1
            // Shapes in order; a title placeholder becomes the slide's heading. Tables become cells.
            var inShape = false; var isTitle = false; var inPara = false; var inT = false
            val para = StringBuilder(); val shapeParas = mutableListOf<String>()
            var heading: String? = null
            val slideBlocks = mutableListOf<Block>()
            var inTable = false; var row = -1; var col = -1; val tableRows = mutableListOf<MutableList<String>>(); val cell = StringBuilder()
            var tables = 0
            val scanner = OfficePictures.Scanner(); val found = mutableListOf<OfficePictures.Place>()
            fun flushShape() {
                val texts = shapeParas.filter { it.isNotBlank() }
                if (texts.isEmpty()) return
                if (isTitle && heading == null) heading = texts.joinToString(" ")
                else for (t in texts) slideBlocks += Block(0, if (t.length <= 80 && heading == null && slideBlocks.isEmpty() && !t.trimEnd().endsWith('.')) BlockKind.HEADING else BlockKind.PARAGRAPH, t, SourceLocator(page = page))
                shapeParas.clear()
            }
            for (t in scan(xml)) {
              when {
                t.name == "p:sp" && !t.closing -> { inShape = true; isTitle = false }
                t.name == "p:sp" && t.closing -> { flushShape(); inShape = false }
                t.name == "p:ph" && !t.closing -> { val ty = attr(t.attrs, "type"); if (ty == "title" || ty == "ctrTitle") isTitle = true }
                t.name == "a:tbl" && !t.closing -> { inTable = true; tableRows.clear(); row = -1 }
                t.name == "a:tbl" && t.closing -> {
                    inTable = false
                    val title = (heading ?: "Slide $page") + if (tables > 0) " (table ${tables + 1})" else ""
                    tableBlocks(title, tableRows.map { it.toList() }, page * 100 + tables, page, slideBlocks); tables++
                }
                t.name == "a:tr" && !t.closing && inTable -> { tableRows += mutableListOf<String>(); row++; col = -1 }
                t.name == "a:tc" && !t.closing && inTable -> { col++; cell.clear(); if (t.selfClosing) tableRows.last() += "" }
                t.name == "a:tc" && t.closing && inTable -> tableRows.last() += clean(cell.toString())
                t.name == "a:p" && !t.closing -> { inPara = true; para.clear(); if (t.selfClosing) inPara = false }
                t.name == "a:p" && t.closing -> { inPara = false; if (inTable) cell.append(if (cell.isNotEmpty()) "\n" else "").append(para) else if (inShape) shapeParas += clean(para.toString()) }
                t.name == "a:br" -> para.append('\n')
                t.name == "a:t" -> inT = !t.closing && !t.selfClosing
                t.text != null && inT && inPara -> para.append(t.text)
              }
              if (t.text == null) scanner.tag(t.name, t.attrs, t.closing, t.selfClosing)?.let { found += it.copy(at = slideBlocks.size) }
            }
            val title = heading ?: slideBlocks.firstOrNull { it.kind == BlockKind.HEADING }?.text
            if (heading != null) out += Block(0, BlockKind.HEADING, heading!!, SourceLocator(page = page, heading = heading), section = "Slide $page", level = 1)
            if (found.isNotEmpty()) {
                val media = relTargets(text(parts, part.substringBeforeLast('/') + "/_rels/" + part.substringAfterLast('/') + ".rels"), part.substringBeforeLast('/') + "/")
                for (p in found) pictures += p.copy(at = out.size + p.at, part = media[p.rel]?.let(::normalize), locator = SourceLocator(page = page, heading = title), section = "Slide $page")
            }
            for (b in slideBlocks) out += b.copy(locator = b.locator.copy(heading = b.locator.heading ?: title), section = "Slide $page")
        }
        return out
    }

    // ------------------------------------------------------------------ OpenDocument

    private fun odfText(parts: Map<String, ByteArray>): List<Block> {
        val xml = text(parts, "content.xml") ?: return emptyList()
        val out = mutableListOf<Block>()
        var heading: String? = null; var para = 0
        odfWalk(xml, onHeading = { t, level -> heading = t; out += Block(0, BlockKind.HEADING, t, SourceLocator(heading = t), level = level) },
            onPara = { t -> out += Block(0, BlockKind.PARAGRAPH, t, SourceLocator(heading = heading, paragraph = para++)) },
            onTable = { name, rows, no -> tableBlocks(name, rows, no, null, out) })
        return out
    }

    private fun odfSheets(parts: Map<String, ByteArray>): List<Block> {
        val xml = text(parts, "content.xml") ?: return emptyList()
        val out = mutableListOf<Block>()
        odfWalk(xml, onHeading = { _, _ -> }, onPara = {}, onTable = { name, rows, no -> tableBlocks(name, rows, no, no + 1, out) })
        return out
    }

    private fun odfSlides(parts: Map<String, ByteArray>): List<Block> {
        val xml = text(parts, "content.xml") ?: return emptyList()
        val out = mutableListOf<Block>()
        // Each draw:page is a slide; its first short paragraph is the title.
        val pages = Regex("<draw:page\\b(.*?)</draw:page>", RegexOption.DOT_MATCHES_ALL).findAll(xml).toList()
        for ((i, m) in pages.withIndex()) {
            val page = i + 1
            val texts = mutableListOf<String>()
            odfWalk(m.value, onHeading = { t, _ -> texts += t }, onPara = { texts += it }, onTable = { name, rows, no -> tableBlocks(name, rows, page * 100 + no, page, out) })
            val title = texts.firstOrNull()?.takeIf { it.length <= 80 }
            for ((j, t) in texts.withIndex()) out += Block(0, if (j == 0 && title != null) BlockKind.HEADING else BlockKind.PARAGRAPH, t, SourceLocator(page = page, heading = title), section = "Slide $page")
        }
        return out
    }

    /** Walks ODF content: headings, paragraphs and tables (with repeated rows/columns capped). */
    private fun odfWalk(xml: String, onHeading: (String, Int) -> Unit, onPara: (String) -> Unit, onTable: (String, List<List<String>>, Int) -> Unit) {
        val sb = StringBuilder()
        var depth = 0 // nesting of text:p / text:h
        var isHeading = false; var headingLevel = 1
        var tableDepth = 0; var tableName = ""; var tables = 0
        val rows = mutableListOf<MutableList<String>>(); var rowRepeat = 1; var cellRepeat = 1
        val cell = StringBuilder(); var inCell = false
        for (t in scan(xml)) when {
            t.name == "table:table" && !t.closing && !t.selfClosing -> { tableDepth++; if (tableDepth == 1) { tableName = attr(t.attrs, "table:name") ?: "Table ${tables + 1}"; rows.clear() } }
            t.name == "table:table" && t.closing -> {
                if (tableDepth == 1) {
                    while (rows.isNotEmpty() && rows.last().all { it.isBlank() }) rows.removeAt(rows.size - 1)
                    onTable(tableName, rows.map { r -> r.dropLastWhile { it.isBlank() } }, tables++)
                }
                tableDepth--
            }
            tableDepth == 1 && t.name == "table:table-row" && !t.closing -> {
                rowRepeat = (attr(t.attrs, "table:number-rows-repeated")?.toIntOrNull() ?: 1).coerceIn(1, 50)
                rows += mutableListOf<String>()
                if (t.selfClosing) repeat(rowRepeat - 1) { rows += mutableListOf<String>() }
            }
            tableDepth == 1 && t.name == "table:table-row" && t.closing -> {
                val r = rows.last(); repeat(rowRepeat - 1) { if (r.any { it.isNotBlank() }) rows += r.toMutableList() }
                if (rows.size > MAX_SHEET_ROWS) rows.subList(MAX_SHEET_ROWS, rows.size).clear()
            }
            tableDepth == 1 && (t.name == "table:table-cell" || t.name == "table:covered-table-cell") && !t.closing -> {
                cellRepeat = (attr(t.attrs, "table:number-columns-repeated")?.toIntOrNull() ?: 1).coerceIn(1, MAX_COLS)
                cell.clear(); inCell = !t.selfClosing
                if (t.selfClosing && rows.isNotEmpty() && rows.last().size < MAX_COLS) repeat(cellRepeat) { if (rows.last().size < MAX_COLS) rows.last() += "" }
            }
            tableDepth == 1 && (t.name == "table:table-cell" || t.name == "table:covered-table-cell") && t.closing -> {
                inCell = false
                if (rows.isNotEmpty()) repeat(cellRepeat) { if (rows.last().size < MAX_COLS) rows.last() += clean(cell.toString()) }
            }
            (t.name == "text:p" || t.name == "text:h") && !t.closing -> {
                if (t.selfClosing) continue
                if (depth == 0) {
                    sb.clear(); isHeading = t.name == "text:h"
                    headingLevel = attr(t.attrs, "text:outline-level")?.toIntOrNull()?.coerceIn(1, 9) ?: 1
                }
                depth++
            }
            (t.name == "text:p" || t.name == "text:h") && t.closing -> {
                depth--
                if (depth == 0) {
                    val text = clean(sb.toString())
                    if (inCell) cell.append(if (cell.isNotEmpty()) "\n" else "").append(text)
                    else if (tableDepth == 0 && text.isNotBlank()) if (isHeading) onHeading(text, headingLevel) else onPara(text)
                }
            }
            t.name == "text:s" -> if (depth > 0) sb.append(" ".repeat((attr(t.attrs, "text:c")?.toIntOrNull() ?: 1).coerceIn(1, 8)))
            t.name == "text:tab" -> if (depth > 0) sb.append(' ')
            t.name == "text:line-break" -> if (depth > 0) sb.append('\n')
            t.name == "text:note" && !t.closing -> Unit
            t.text != null && depth > 0 -> sb.append(t.text)
        }
    }

    // ------------------------------------------------------------------ EPUB

    private fun epub(parts: Map<String, ByteArray>): List<Block> {
        val container = text(parts, "META-INF/container.xml") ?: return emptyList()
        val opfPath = scan(container).firstOrNull { it.name == "rootfile" && !it.closing }?.let { attr(it.attrs, "full-path") } ?: return emptyList()
        val opf = text(parts, opfPath) ?: return emptyList()
        val base = opfPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val manifest = HashMap<String, String>()
        val spine = mutableListOf<String>()
        for (t in scan(opf)) {
            if (t.name.endsWith("item") && !t.closing) { val id = attr(t.attrs, "id"); val href = attr(t.attrs, "href"); if (id != null && href != null) manifest[id] = base + href.substringBefore('#') }
            if (t.name.endsWith("itemref") && !t.closing) attr(t.attrs, "idref")?.let { spine += it }
        }
        val out = mutableListOf<Block>()
        for ((ci, id) in spine.withIndex()) {
            val html = manifest[id]?.let { text(parts, normalize(it)) } ?: continue
            htmlBlocks(html, ci + 1, out)
        }
        return out
    }

    private fun normalize(path: String): String {
        val segs = ArrayDeque<String>()
        for (s in path.split('/')) when (s) { "", "." -> Unit; ".." -> if (segs.isNotEmpty()) segs.removeLast(); else -> segs.addLast(s) }
        return segs.joinToString("/").replace("%20", " ")
    }

    /** XHTML chapter → headings, paragraphs and list items; scripts, styles and navigation skipped. */
    private fun htmlBlocks(html: String, chapter: Int, out: MutableList<Block>) {
        val sb = StringBuilder(); var kind: BlockKind? = null; var level: Int? = null; var skip = 0; var heading: String? = null; var para = 0
        val blockTags = setOf("p", "li", "h1", "h2", "h3", "h4", "h5", "h6", "td", "th", "dd", "dt", "blockquote", "div", "pre")
        fun flush() {
            val t = clean(sb.toString())
            if (t.isNotBlank() && kind != null) {
                if (kind == BlockKind.HEADING) { heading = t; out += Block(0, BlockKind.HEADING, t, SourceLocator(page = chapter, heading = t), section = "Chapter $chapter", level = level) }
                else out += Block(0, BlockKind.PARAGRAPH, t, SourceLocator(page = chapter, heading = heading, paragraph = para++), section = "Chapter $chapter")
            }
            sb.clear(); kind = null
        }
        for (t in scan(html)) {
            val n = t.name.lowercase().substringAfter(':')
            when {
                n in setOf("script", "style", "nav", "head") && !t.selfClosing -> if (t.closing) skip-- else skip++
                skip > 0 -> Unit
                n in blockTags && !t.closing -> {
                    flush()
                    val h = n.length == 2 && n[0] == 'h' && n[1].isDigit()
                    kind = if (h) BlockKind.HEADING else BlockKind.PARAGRAPH; level = if (h) n[1].digitToInt() else null
                }
                n in blockTags && t.closing -> flush()
                n == "br" -> sb.append('\n')
                t.text != null -> { if (kind == null) kind = BlockKind.PARAGRAPH; sb.append(t.text) }
            }
        }
        flush()
    }
}
