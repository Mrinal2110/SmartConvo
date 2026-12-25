package com.folenzo.app.engine.extract

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.ExtractedDocument
import com.folenzo.app.engine.SourceLocator
import com.folenzo.app.engine.extract.OleFile.Companion.le16
import com.folenzo.app.engine.extract.OleFile.Companion.le32

/**
 * Old Office files (Word .doc, Excel .xls, PowerPoint .ppt from Office 97-2003), read from their
 * compound-file streams ([OleFile]) into the same blocks as the new formats. Written for this app,
 * following Microsoft's published file format specs ([MS-DOC], [MS-XLS], [MS-PPT]); no office library.
 *
 * What is read: Word body text with tables and page breaks; every Excel sheet's cells, numbers shown with
 * their formats like the .xlsx reader; PowerPoint slide text in slide order with slide titles.
 * What is not: password-protected files (a clear message instead), Word 6/95 and Excel 5/95 files,
 * headers and footers, footnotes, comments, speaker notes and charts, the same as for the new formats.
 */
object LegacyOffice {
    const val PROTECTED = "This file is password-protected. Remove the password in Office (or save an unprotected copy) and import again."

    /** Which old format an OLE compound file holds, or a specific reason it can't be read. */
    fun kindOf(ole: OleFile): DocFormat {
        val names = ole.topLevel().map { it.lowercase() }.toSet()
        return when {
            "encryptedpackage" in names -> throw ImportException(PROTECTED) // a protected .docx/.xlsx/.pptx
            "worddocument" in names -> DocFormat.DOC
            "workbook" in names -> DocFormat.XLS
            "book" in names -> throw ImportException("This is an Excel 5.0/95 file, which is too old to read. Open it in Excel, save it as .xlsx and import again.")
            "powerpoint document" in names -> DocFormat.PPT
            else -> throw ImportException("This is an old Office file type that can't be read here. Save it as .docx, .xlsx or .pptx and import again.")
        }
    }

    fun extract(name: String, bytes: ByteArray): ExtractedDocument {
        val ole = OleFile.open(bytes)
        val kind = kindOf(ole)
        val blocks = try {
            when (kind) {
                DocFormat.DOC -> doc(ole)
                DocFormat.XLS -> xls(ole)
                DocFormat.PPT -> ppt(ole)
                else -> emptyList()
            }
        } catch (e: ImportException) { throw e } catch (e: Exception) { throw OleFile.damaged() }
        if (blocks.isEmpty()) throw ImportException("This file contains no readable text.")
        val out = blocks.mapIndexed { i, b -> b.copy(ordinal = i) }
        return ExtractedDocument(name, kind, out, pageCount = out.mapNotNull { it.locator.page }.maxOrNull())
    }

    // ------------------------------------------------------------------ Word .doc

    private fun doc(ole: OleFile): List<Block> {
        val wd = ole.stream("WordDocument") ?: throw OleFile.damaged()
        if (wd.size < 0x200 || le16(wd, 0) != 0xA5EC) throw OleFile.damaged()
        val nFib = le16(wd, 2)
        val flags = le16(wd, 0x0A)
        if (flags and 0x0100 != 0) throw ImportException(PROTECTED)
        if (nFib < 0x00C1) throw ImportException("This is a Word 6.0/95 file, which is too old to read. Open it in Word, save it as .docx and import again.")
        val table = ole.stream(if (flags and 0x0200 != 0) "1Table" else "0Table") ?: throw OleFile.damaged()

        // FIB: base (32 bytes), then the 16-bit, 32-bit and fc/lcb arrays, each preceded by its count.
        var p = 32
        val csw = le16(wd, p); p += 2 + csw * 2
        val cslw = le16(wd, p); val rgLw = p + 2; p += 2 + cslw * 4
        val ccpText = le32(wd, rgLw + 3 * 4)
        p += 2 // cbRgFcLcb
        val fcClx = le32(wd, p + 33 * 8); val lcbClx = le32(wd, p + 33 * 8 + 4)
        if (fcClx < 0 || lcbClx <= 0 || fcClx + lcbClx > table.size) throw OleFile.damaged()

        // Clx: skip property runs (0x01), then the piece table (0x02) that maps text positions to bytes.
        var c = fcClx
        while (c < fcClx + lcbClx && table[c].toInt() == 0x01) c += 3 + le16(table, c + 1).toShort().toInt()
        if (table[c].toInt() != 0x02) throw OleFile.damaged()
        val lcb = le32(table, c + 1); val plc = c + 5
        val n = (lcb - 4) / 12
        if (n <= 0 || plc + lcb > table.size) throw OleFile.damaged()
        val text = StringBuilder()
        for (i in 0 until n) {
            val cpStart = le32(table, plc + i * 4); val cpEnd = le32(table, plc + (i + 1) * 4)
            if (cpStart >= ccpText) break
            val len = (minOf(cpEnd, ccpText) - cpStart).coerceAtLeast(0)
            val pcd = plc + (n + 1) * 4 + i * 8
            val fcRaw = le32(table, pcd + 2)
            val compressed = fcRaw and 0x40000000 != 0
            val fc = fcRaw and 0x3FFFFFFF
            if (compressed) {
                val off = fc / 2
                for (k in 0 until len) { val o = off + k; if (o >= wd.size) break; text.append(cp1252(wd[o].toInt() and 0xFF)) }
            } else {
                val end = minOf(fc + len * 2, wd.size)
                if (fc in 0 until end) text.append(String(wd, fc, end - fc, Charsets.UTF_16LE))
            }
            if (text.length > 20_000_000) break
        }
        return docBlocks(text.toString())
    }

    /** Word's text stream → blocks: \r ends a paragraph, \u0007 ends a cell (two in a row end a table row), \u000C is a page break. */
    internal fun docBlocks(raw: String): List<Block> {
        val text = stripFields(raw)
        val out = mutableListOf<Block>()
        val paged = '\u000C' in text
        var page = 1; var paraIndex = 0; var heading: String? = null
        var tableIndex = -1; var row = 0; var col = 0; var inTable = false
        val cell = StringBuilder(); val para = StringBuilder()
        val paras = mutableListOf<Pair<String, Int>>() // pending running-text paragraphs (text, page) for heading detection

        fun flushParas() {
            for ((i, pp) in paras.withIndex()) {
                val (t, pg) = pp
                val next = paras.getOrNull(i + 1)?.first
                val isHeading = looksLikeHeading(t, next)
                if (isHeading) heading = t
                out += Block(0, if (isHeading) BlockKind.HEADING else BlockKind.PARAGRAPH, t,
                    SourceLocator(page = if (paged) pg else null, heading = heading, paragraph = paraIndex++), level = if (isHeading) 1 else null)
            }
            paras.clear()
        }
        fun clean(s: String) = s.replace('\u00A0', ' ').replace('\u000B', '\n').replace(Regex("[ \\t]+"), " ").replace(Regex(" *\\n *"), "\n").trim()

        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when (ch) {
                '\r' -> {
                    if (inTable) { cell.append('\n').append(para) } else { clean(para.toString()).takeIf { it.isNotEmpty() }?.let { paras += it to page } }
                    para.clear()
                }
                '\u0007' -> {
                    if (!inTable) { flushParas(); inTable = true; tableIndex++; row = 0; col = 0 }
                    cell.append('\n').append(para); para.clear()
                    val v = clean(cell.toString()); cell.clear()
                    if (v.isNotEmpty()) out += Block(0, BlockKind.CELL, v, SourceLocator(page = if (paged) page else null, heading = heading, table = tableIndex, row = row, column = col), section = heading)
                    col++
                    // A row ends with an extra mark right after the last cell's mark.
                    if (text.getOrNull(i + 1) == '\u0007') { i++; row++; col = 0
                        // The table ends when the next paragraph is not in a cell: look ahead for \r before \u0007.
                        val nextCr = text.indexOf('\r', i + 1).let { if (it < 0) Int.MAX_VALUE else it }
                        val nextCell = text.indexOf('\u0007', i + 1).let { if (it < 0) Int.MAX_VALUE else it }
                        if (nextCr < nextCell) inTable = false
                    }
                }
                '\u000C' -> {
                    if (!inTable) clean(para.toString()).takeIf { it.isNotEmpty() }?.let { paras += it to page }
                    para.clear(); page++
                }
                '\u001E' -> para.append('-')
                '\u001F', '\u0001', '\u0002', '\u0005', '\u0008' -> Unit
                else -> if (ch >= ' ' || ch == '\t' || ch == '\u000B') para.append(ch)
            }
            i++
        }
        clean(para.toString()).takeIf { it.isNotEmpty() }?.let { paras += it to page }
        flushParas()
        // Header-row roles, as the .docx reader's tables get from the engine's own table pass.
        return withHeaders(out)
    }

    /** Fields: keep the shown result (between 0x14 and 0x15), drop the field code (between 0x13 and 0x14). */
    private fun stripFields(s: String): String {
        if ('\u0013' !in s) return s
        val out = StringBuilder(s.length); var depth = 0; val inCode = ArrayDeque<Boolean>()
        for (ch in s) when (ch) {
            '\u0013' -> { depth++; inCode.addLast(true) }
            '\u0014' -> { if (inCode.isNotEmpty()) { inCode.removeLast(); inCode.addLast(false) } }
            '\u0015' -> { if (inCode.isNotEmpty()) inCode.removeLast(); depth = (depth - 1).coerceAtLeast(0) }
            else -> if (inCode.none { it }) out.append(ch)
        }
        return out.toString()
    }

    /** A short title-like line over a longer paragraph (no closing punctuation, few words). */
    private fun looksLikeHeading(t: String, next: String?): Boolean =
        t.length in 2..70 && '\n' !in t && t.split(' ').size <= 8 && (t[0].isUpperCase() || t[0].isDigit()) &&
            t.last() !in ".,;:!?" && next != null && next.length > t.length * 2

    private fun withHeaders(blocks: MutableList<Block>): List<Block> {
        val byTable = blocks.withIndex().filter { it.value.kind == BlockKind.CELL }.groupBy { it.value.locator.table }
        for ((_, cells) in byTable) {
            val first = cells.filter { it.value.locator.row == 0 }
            if (first.size >= 2 && first.none { NUMERIC.matches(it.value.text.trim()) }) {
                val header = first.associate { it.value.locator.column to it.value.text }
                for ((i, b) in cells) blocks[i] = if (b.locator.row == 0) b.copy(role = "HEADER") else b.copy(header = header[b.locator.column])
            }
        }
        return blocks
    }

    private val NUMERIC = Regex("[-+₹$€£]?[\\d,]+(?:\\.\\d+)?%?")

    // ------------------------------------------------------------------ Excel .xls (BIFF8)

    private class Rec(val type: Int, val data: ByteArray, val pos: Int)

    private fun records(s: ByteArray, from: Int): Sequence<Rec> = sequence {
        var p = from
        while (p + 4 <= s.size) {
            val type = le16(s, p); val len = le16(s, p + 2)
            if (p + 4 + len > s.size) break
            yield(Rec(type, s.copyOfRange(p + 4, p + 4 + len), p))
            p += 4 + len
        }
    }

    /** Reads strings that may run on into CONTINUE records (each continuation restarts with a flags byte). */
    private class Parts(val parts: List<ByteArray>) {
        var part = 0; var pos = 0
        fun left() = parts[part].size - pos
        fun next() { if (pos >= parts[part].size && part + 1 < parts.size) { part++; pos = 0 } }
        fun u8(): Int { next(); return parts[part][pos++].toInt() and 0xFF }
        fun u16(): Int = u8() or (u8() shl 8)
        fun i32(): Int = u16() or (u16() shl 16)
        fun skip(n: Int) { var k = n; while (k > 0) { next(); val m = minOf(k, left()); if (m <= 0) break; pos += m; k -= m } }
        fun string(): String {
            val cch = u16(); var flags = u8()
            val rich = if (flags and 0x08 != 0) u16() else 0
            val ext = if (flags and 0x04 != 0) i32() else 0
            val sb = StringBuilder(cch)
            while (sb.length < cch) {
                if (left() <= 0) { if (part + 1 >= parts.size) break; part++; pos = 0; flags = u8() }
                val high = flags and 0x01 != 0
                if (high) { if (left() < 2) { pos = parts[part].size; continue }; val lo = u8(); val hi = u8(); sb.append(((hi shl 8) or lo).toChar()) }
                else sb.append(cp1252(u8()))
            }
            skip(rich * 4); skip(ext)
            return sb.toString()
        }
    }

    private fun xlString(d: ByteArray, at: Int, cchBytes: Int = 2): String {
        val cch = if (cchBytes == 2) le16(d, at) else d[at].toInt() and 0xFF
        val flags = d[at + cchBytes].toInt() and 0xFF
        var p = at + cchBytes + 1
        if (flags and 0x08 != 0) p += 2
        if (flags and 0x04 != 0) p += 4
        return if (flags and 0x01 != 0) String(d, p, minOf(cch * 2, d.size - p), Charsets.UTF_16LE)
        else buildString { for (k in 0 until minOf(cch, d.size - p)) append(cp1252(d[p + k].toInt() and 0xFF)) }
    }

    private fun rk(v: Int): Double {
        val d = if (v and 0x02 != 0) (v shr 2).toDouble() else java.lang.Double.longBitsToDouble((v.toLong() and 0xFFFFFFFCL) shl 32)
        return if (v and 0x01 != 0) d / 100.0 else d
    }

    private fun xls(ole: OleFile): List<Block> {
        val s = ole.stream("Workbook") ?: throw OleFile.damaged()
        val formats = HashMap<Int, String>()
        val xfFormat = ArrayList<Int>()
        val sst = ArrayList<String>()
        val sheets = ArrayList<Pair<String, Int>>()
        var date1904 = false
        val all = records(s, 0).iterator()
        var first = true
        while (all.hasNext()) {
            val r = all.next()
            if (first) { first = false; if (r.type != 0x0809 || le16(r.data, 0) != 0x0600) throw ImportException("This Excel file is too old to read. Open it in Excel, save it as .xlsx and import again.") }
            when (r.type) {
                0x002F -> throw ImportException(PROTECTED)
                0x0022 -> date1904 = le16(r.data, 0) == 1
                0x041E -> formats[le16(r.data, 0)] = xlString(r.data, 2)
                0x00E0 -> xfFormat += le16(r.data, 2)
                0x0085 -> if ((r.data[5].toInt() and 0xFF) == 0) sheets += xlString(r.data, 6, cchBytes = 1) to le32(r.data, 0)
                0x00FC -> {
                    // SST and its CONTINUE records.
                    val parts = mutableListOf(r.data)
                    while (true) {
                        val peek = r.pos + 4 + r.data.size + parts.drop(1).sumOf { it.size + 4 }
                        if (peek + 4 > s.size || le16(s, peek) != 0x003C) break
                        val len = le16(s, peek + 2); parts += s.copyOfRange(peek + 4, peek + 4 + len)
                    }
                    val reader = Parts(parts)
                    reader.skip(4); val unique = reader.i32()
                    for (k in 0 until unique.coerceAtMost(2_000_000)) { if (reader.part == parts.lastIndex && reader.left() <= 0) break; sst += reader.string() }
                }
                0x000A -> break // end of the workbook globals
            }
        }
        fun fmt(ixfe: Int, v: Double): String {
            val id = xfFormat.getOrNull(ixfe) ?: 0
            val code = if (id == 0) null else formats[id] ?: NumberFormats.builtin(id)
            if (v.isNaN() || v.isInfinite()) return ""
            return NumberFormats.format(java.math.BigDecimal(v.toString()).toPlainString(), code, date1904)
        }
        val out = mutableListOf<Block>()
        for ((si, sheet) in sheets.withIndex()) {
            val rows = sortedMapOf<Int, MutableMap<Int, String>>()
            var pendingFormula: Pair<Int, Int>? = null
            fun put(row: Int, col: Int, v: String) {
                if (row > 20_000 || col >= 60 || v.isBlank()) return
                rows.getOrPut(row) { mutableMapOf() }[col] = v.replace('\u00A0', ' ').trim()
            }
            var started = false
            for (r in records(s, sheet.second)) {
                if (!started) { started = true; if (r.type != 0x0809) break; continue }
                val d = r.data
                when (r.type) {
                    0x000A -> break
                    0x00FD -> put(le16(d, 0), le16(d, 2), sst.getOrNull(le32(d, 6)) ?: "")
                    0x0204, 0x00D6 -> put(le16(d, 0), le16(d, 2), xlString(d, 6))
                    0x0203 -> put(le16(d, 0), le16(d, 2), fmt(le16(d, 4), java.lang.Double.longBitsToDouble(OleFile.le64(d, 6))))
                    0x027E -> put(le16(d, 0), le16(d, 2), fmt(le16(d, 4), rk(le32(d, 6))))
                    0x00BD -> {
                        val row = le16(d, 0); val c0 = le16(d, 2); val count = (d.size - 6) / 6
                        for (k in 0 until count) put(row, c0 + k, fmt(le16(d, 4 + k * 6), rk(le32(d, 6 + k * 6))))
                    }
                    0x0205 -> if (d[7].toInt() == 0) put(le16(d, 0), le16(d, 2), if (d[6].toInt() != 0) "TRUE" else "FALSE")
                    0x0006 -> {
                        val row = le16(d, 0); val col = le16(d, 2)
                        if (le16(d, 12) == 0xFFFF) when (d[6].toInt()) {
                            0 -> pendingFormula = row to col
                            1 -> put(row, col, if (d[8].toInt() != 0) "TRUE" else "FALSE")
                        } else put(row, col, fmt(le16(d, 4), java.lang.Double.longBitsToDouble(OleFile.le64(d, 6))))
                    }
                    0x0207 -> pendingFormula?.let { (row, col) -> put(row, col, xlString(d, 0)); pendingFormula = null }
                }
            }
            val width = rows.values.maxOfOrNull { (it.keys.maxOrNull() ?: 0) + 1 } ?: 0
            OfficeReaders.tableBlocks(sheet.first, rows.values.map { rr -> List(width) { rr[it] ?: "" } }, si, si + 1, out)
        }
        return out
    }

    // ------------------------------------------------------------------ PowerPoint .ppt

    private class PRec(val ver: Int, val instance: Int, val type: Int, val start: Int, val len: Int) {
        val body get() = start + 8
        val end get() = start + 8 + len
        val container get() = ver == 0xF
    }

    private fun prec(s: ByteArray, at: Int): PRec? {
        if (at < 0 || at + 8 > s.size) return null
        val vi = le16(s, at); val len = le32(s, at + 4)
        if (len < 0 || at + 8L + len > s.size) return null
        return PRec(vi and 0xF, vi ushr 4, le16(s, at + 2), at, len)
    }

    private fun children(s: ByteArray, r: PRec): List<PRec> {
        val out = ArrayList<PRec>(); var p = r.body
        while (p + 8 <= r.end) { val c = prec(s, p) ?: break; out += c; p = c.end }
        return out
    }

    private fun ppt(ole: OleFile): List<Block> {
        if ("EncryptedSummary".lowercase() in ole.topLevel().map { it.lowercase() }) throw ImportException(PROTECTED)
        val s = ole.stream("PowerPoint Document") ?: throw OleFile.damaged()
        val slides = slidesInOrder(ole, s) ?: scanSlides(s)
        val out = mutableListOf<Block>()
        for ((i, slideAt) in slides.withIndex()) {
            val page = i + 1
            val slide = prec(s, slideAt) ?: continue
            val texts = mutableListOf<Pair<Int, String>>() // text type, text
            collectText(s, slide, texts, 0)
            var title: String? = null
            val body = mutableListOf<String>()
            for ((type, t) in texts) {
                val paras = t.replace('\u000B', '\n').split('\r').map { it.replace(Regex("[ \\t]+"), " ").trim() }.filter { it.isNotEmpty() }
                if (paras.isEmpty()) continue
                if ((type == 0 || type == 6) && title == null) title = paras.joinToString(" ") else body += paras
            }
            if (title != null) out += Block(0, BlockKind.HEADING, title, SourceLocator(page = page, heading = title), section = "Slide $page", level = 1)
            for (t in body) out += Block(0, BlockKind.PARAGRAPH, t, SourceLocator(page = page, heading = title), section = "Slide $page")
        }
        return out
    }

    /** Text atoms in a slide's drawing, each with the text type of the TextHeaderAtom before it (0 title, 6 centred title). */
    private fun collectText(s: ByteArray, r: PRec, out: MutableList<Pair<Int, String>>, depth: Int) {
        if (depth > 40) return
        var type = 4
        for (c in children(s, r)) when {
            c.type == 0x0F9F && c.len >= 4 -> type = le32(s, c.body)
            c.type == 0x0FA0 -> out += type to String(s, c.body, c.len - c.len % 2, Charsets.UTF_16LE)
            c.type == 0x0FA8 -> out += type to buildString { for (k in 0 until c.len) append(cp1252(s[c.body + k].toInt() and 0xFF)) }
            c.container || c.type in 0xF000..0xF0FF -> collectText(s, c, out, depth + 1)
        }
    }

    /**
     * Slide order from the file's own index: Current User → last edit → persist directory (newest edit wins)
     * → document → slide list. Returns null when any step is missing, and the slides are then found by scanning.
     */
    private fun slidesInOrder(ole: OleFile, s: ByteArray): List<Int>? = try {
        val cu = ole.stream("Current User") ?: null
        val editAt = cu?.let { le32(it, 16) }
        if (editAt == null || editAt <= 0 || editAt >= s.size) null else {
            val persist = HashMap<Int, Int>()
            var at: Int = editAt; var docRef = -1; var guard = 0
            while (at > 0 && guard++ < 1000) {
                val edit = prec(s, at) ?: break
                if (edit.type != 0x0FF5) break
                if (docRef < 0) docRef = le32(s, edit.body + 12)
                val lastEdit = le32(s, edit.body + 8)
                val dirAt = le32(s, edit.body + 16)
                val dir = prec(s, dirAt)
                if (dir != null && dir.type == 0x1772) {
                    var p = dir.body
                    while (p + 4 <= dir.end) {
                        val head = le32(s, p); val id0 = head and 0xFFFFF; val count = head ushr 20; p += 4
                        for (k in 0 until count) { if (p + 4 > dir.end) break; persist.putIfAbsent(id0 + k, le32(s, p)); p += 4 }
                    }
                }
                at = lastEdit
            }
            val docAt = persist[docRef]
            val doc = docAt?.let { prec(s, it) }
            if (doc == null || doc.type != 0x03E8) null else {
                val list = children(s, doc).firstOrNull { it.type == 0x0FF0 && it.instance == 0 }
                list?.let { l -> children(s, l).filter { it.type == 0x03F3 }.mapNotNull { a -> persist[le32(s, a.body)] }.filter { prec(s, it)?.type == 0x03EE } }
                    ?.takeIf { it.isNotEmpty() }
            }
        }
    } catch (e: Exception) { null }

    /** Fallback: every slide container in the stream, in file order. */
    private fun scanSlides(s: ByteArray): List<Int> {
        val out = ArrayList<Int>(); var p = 0
        while (p + 8 <= s.size) {
            val r = prec(s, p) ?: break
            if (r.type == 0x03EE) out += r.start
            // Step into containers that hold slides; skip everything else.
            p = if (r.container && r.type != 0x03EE) r.body else r.end
        }
        return out
    }

    // ------------------------------------------------------------------ shared

    private val CP1252_HIGH = charArrayOf(
        '€', '\u0081', '‚', 'ƒ', '„', '…', '†', '‡', 'ˆ', '‰', 'Š', '‹', 'Œ', '\u008D', 'Ž', '\u008F',
        '\u0090', '‘', '’', '“', '”', '•', '–', '—', '˜', '™', 'š', '›', 'œ', '\u009D', 'ž', 'Ÿ',
    )

    private fun cp1252(b: Int): Char = if (b in 0x80..0x9F) CP1252_HIGH[b - 0x80] else b.toChar()
}
