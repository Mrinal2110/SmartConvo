package app.smartconvo.engine.extract

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.ExtractionNotes
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.index.Timeline
import app.smartconvo.engine.layout.DocumentLayout
import app.smartconvo.engine.layout.PageGlyphs
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** A specific, user-facing reason an import failed. */
class ImportException(val reason: String) : Exception(reason)

object Limits {
    /** Largest uncompressed XML part read from a DOCX (guards against archive bombs). */
    const val MAX_DOCX_XML_BYTES = 40L * 1024 * 1024
}

object FormatDetector {
    fun detect(bytes: ByteArray, fileName: String): DocFormat {
        if (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) return DocFormat.PDF
        // Old Office (.doc, .xls, .ppt) and password-protected new Office files share one container format.
        if (bytes.size >= 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() && bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()) {
            val ole = try { OleFile.open(bytes) } catch (e: ImportException) {
                // A new-format name on an unreadable container is almost always a password-protected file.
                if (Regex("\\.(docx|docm|xlsx|xlsm|pptx)$").containsMatchIn(fileName.lowercase())) throw ImportException(LegacyOffice.PROTECTED) else throw e
            }
            return LegacyOffice.kindOf(ole)
        }
        if (RtfReader.looksLikeRtf(bytes)) return DocFormat.RTF
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            val lower = fileName.lowercase()
            if (lower.endsWith(".docx") || lower.endsWith(".docm") || DocxExtractor.looksLikeDocx(bytes)) return DocFormat.DOCX
            OfficeReaders.kindOf(bytes, fileName)?.let { return it }
            throw ImportException("This is a compressed archive, not a document. Supported imports are PDF, Word, Excel, PowerPoint, OpenDocument, EPUB, RTF and text files.")
        }
        val lower = fileName.lowercase()
        if (lower.endsWith(".pdf")) throw ImportException("This file is named .pdf but is not a valid PDF. It may be corrupt.")
        if (lower.endsWith(".docx")) throw ImportException("This file is named .docx but is not a valid Word document. It may be corrupt.")
        if (looksBinary(bytes)) throw ImportException("Unsupported file type. Supported imports are PDF, Word, Excel, PowerPoint, OpenDocument, EPUB, RTF and text files.")
        return DocFormat.TXT
    }

    private fun looksBinary(bytes: ByteArray): Boolean {
        if (bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
        ) return false // UTF-16 BOM
        val sample = bytes.take(4096)
        val nul = sample.count { it == 0.toByte() }
        return nul > 0
    }
}

object TxtExtractor {
    fun extract(name: String, bytes: ByteArray): ExtractedDocument {
        val text = decode(bytes)
        val blocks = mutableListOf<Block>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        // Group consecutive non-blank lines into paragraphs, keeping 1-based line ranges.
        var start = -1
        val buf = StringBuilder()
        // The last title seen, so every paragraph under it knows its section ("Purchase Order PO-118").
        var heading: String? = null
        fun flush(endLine: Int) {
            if (start >= 0) {
                val t = buf.toString().trim()
                // A title line sitting right on top of its text ("Room rent" / "Room rent is covered ...") is its own heading.
                val first = t.substringBefore('\n').trim()
                if (t.isNotEmpty() && start < endLine && '\n' in t && first.split(' ').size <= 6 && (isHeadingLike(first) || titleLine(first, t.substringAfter('\n'))) && !first.endsWith(':')) {
                    heading = first
                    blocks += Block(blocks.size, BlockKind.HEADING, first, SourceLocator(heading = first, lineStart = start, lineEnd = start))
                    blocks += Block(blocks.size, BlockKind.LINE, t.substringAfter('\n').trim(), SourceLocator(heading = first, lineStart = start + 1, lineEnd = endLine))
                } else if (t.isNotEmpty()) {
                    // A lone short title line ("Quotation - Bluepeak Traders") is a heading too.
                    val kind = if (start == endLine && (isHeadingLike(t) || loneTitle(t))) BlockKind.HEADING else BlockKind.LINE
                    if (kind == BlockKind.HEADING) heading = t
                    val rows = t.split('\n')
                    if (kind == BlockKind.LINE && rows.size > LONG_PARAGRAPH_LINES) {
                        // A hard-wrapped file with no blank lines would be one huge paragraph and every answer would
                        // show all of it: cut it at line ends that close a sentence, or every few lines when none do.
                        var from = 0
                        for (i in rows.indices) {
                            val ends = rows[i].trimEnd().lastOrNull()?.let { it in ".!?" } == true
                            if (ends || i - from + 1 >= CHUNK_LINES || i == rows.lastIndex) {
                                val chunk = rows.subList(from, i + 1).joinToString("\n").trim()
                                if (chunk.isNotEmpty()) blocks += Block(blocks.size, BlockKind.LINE, chunk, SourceLocator(heading = heading, lineStart = start + from, lineEnd = start + i))
                                from = i + 1
                            }
                        }
                    } else blocks += Block(blocks.size, kind, t, SourceLocator(heading = heading, lineStart = start, lineEnd = endLine))
                }
            }
            start = -1
            buf.clear()
        }
        // Markdown-style pipe tables ("| Item | Qty |") become table cells, like a Word table; "|---|" rules are dropped.
        var table = -1; var row = -1; var inTable = false
        lines.forEachIndexed { i, raw ->
            val line = raw.trimEnd()
            val lineNo = i + 1
            val pipeRow = PIPE_ROW.matches(line.trim())
            if (pipeRow) {
                flush(lineNo - 1)
                if (!inTable) { table++; row = -1; inTable = true }
                if (PIPE_RULE.matches(line.trim())) return@forEachIndexed
                row++
                // The row above a "|---|" rule is the header.
                val header = row == 0 && lines.getOrNull(i + 1)?.trim()?.let { PIPE_RULE.matches(it) } == true
                line.trim().removePrefix("|").removeSuffix("|").split('|').forEachIndexed { col, cell ->
                    val t = cell.trim()
                    if (t.isNotEmpty()) blocks += Block(
                        blocks.size, BlockKind.CELL, t, SourceLocator(table = table, row = row, column = col, lineStart = lineNo, lineEnd = lineNo),
                        role = if (header) "HEADER" else null,
                    )
                }
                return@forEachIndexed
            }
            inTable = false
            if (line.isBlank()) {
                flush(lineNo - 1)
            } else {
                // A "Label: value" line stands alone so field matching can cite exactly one line.
                val standalone = FieldPatterns.LABEL_VALUE.containsMatchIn(line) || isHeadingLike(line.trim())
                if (standalone) {
                    flush(lineNo - 1)
                    start = lineNo; buf.append(line); flush(lineNo)
                } else {
                    if (start < 0) start = lineNo else buf.append('\n')
                    buf.append(line)
                }
            }
        }
        flush(lines.size)
        if (blocks.isEmpty()) throw ImportException("The text file is empty.")
        return ExtractedDocument(name, DocFormat.TXT, blocks)
    }

    /** A paragraph longer than this many lines is a hard-wrapped file with no blank lines, cut into smaller blocks. */
    private const val LONG_PARAGRAPH_LINES = 8
    private const val CHUNK_LINES = 2
    private val PIPE_ROW = Regex("^\\|.*\\|.*\\|$")
    private val PIPE_RULE = Regex("^\\|[\\s:|-]+\\|$")

    private fun loneTitle(t: String): Boolean =
        t.length in 3..60 && t.split(' ').size in 2..6 && t[0].isUpperCase() && t.last().isLetterOrDigit() && ':' !in t &&
            !Regex("\\d\\s*(?:%|[a-zA-Z]{1,3}\\b)").containsMatchIn(t) && t.split(' ').count { it.firstOrNull()?.isUpperCase() == true } * 2 >= t.split(' ').size

    /** "Room rent" or "9.2 Friction" over a longer sentence: short, capitalised or numbered, no closing mark. */
    private fun titleLine(first: String, rest: String): Boolean =
        first.length in 2..50 && (first[0].isUpperCase() || first[0].isDigit()) && first.last().isLetterOrDigit() &&
            first.split(' ').size <= 5 && rest.trim().length > first.length * 2 && rest.trim().firstOrNull()?.isUpperCase() == true

    private fun isHeadingLike(t: String): Boolean =
        t.length in 2..60 && !t.endsWith('.') && !t.contains(':') &&
            (t.startsWith("#") || (t == t.uppercase() && t.any { it.isLetter() }))

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte())
            return strict(bytes.copyOfRange(3, bytes.size), Charsets.UTF_8)
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
            return strict(bytes.copyOfRange(2, bytes.size), Charsets.UTF_16LE)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            return strict(bytes.copyOfRange(2, bytes.size), Charsets.UTF_16BE)
        return strict(bytes, Charsets.UTF_8)
    }

    private fun strict(bytes: ByteArray, cs: Charset): String = try {
        cs.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString().trimStart('﻿')
    } catch (e: CharacterCodingException) {
        throw ImportException("The text file uses an encoding SmartConvo cannot read. Save a UTF-8 copy and import that.")
    }
}

/**
 * Minimal, dependency-free DOCX reader. Parses word/document.xml, keeping paragraphs,
 * headings and table cells. Macros and embedded objects are never executed or read.
 */
object DocxExtractor {
    fun looksLikeDocx(bytes: ByteArray): Boolean = try {
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            generateSequence { z.nextEntry }.any { it.name == "word/document.xml" }
        }
    } catch (e: Exception) { false }

    fun extract(name: String, bytes: ByteArray, images: ImageTextSource? = null): ExtractedDocument {
        val xml = readPart(bytes, "word/document.xml")
            ?: throw ImportException("This Word file has no document body. It may be corrupt or not a real .docx.")
        val places = mutableListOf<OfficePictures.Place>()
        val typed = parse(xml, places)
        val rels = if (places.isEmpty()) emptyMap() else OfficeReaders.relTargets(readPart(bytes, "word/_rels/document.xml.rels"), "word/")
        val (blocks, notes) = OfficePictures.add(bytes, typed, places.map { it.copy(part = rels[it.rel]) }, images)
        if (blocks.isEmpty()) throw ImportException("This Word document contains no readable text.")
        return ExtractedDocument(name, DocFormat.DOCX, blocks, notes, pageCount = blocks.mapNotNull { it.locator.page }.maxOrNull())
    }

    private fun readPart(bytes: ByteArray, part: String): String? {
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                var e: ZipEntry? = z.nextEntry
                while (e != null) {
                    if (e.name == part) return String(readBounded(z, Limits.MAX_DOCX_XML_BYTES), Charsets.UTF_8)
                    e = z.nextEntry
                }
            }
        } catch (e: ZipException) {
            throw ImportException("This Word file is damaged and cannot be opened.")
        }
        return null
    }

    private fun readBounded(input: InputStream, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw ImportException("This Word document is too large to process safely.")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private val TAG = Regex("<(/?)([A-Za-z0-9_:.-]+)([^>]*?)(/?)>|([^<]+)")
    private val VAL_ATTR = Regex("w:val=\"([^\"]*)\"")

    /**
     * Page numbers. Word saves where each page ended the last time it laid the document out
     * (w:lastRenderedPageBreak); when a file has those, they are the page numbers a reader sees in Word.
     * Files written by other tools often have none: then explicit breaks are counted instead (a page break,
     * "page break before" on a paragraph, a next-page section break). A file with neither gets no page
     * numbers, and citations keep using the paragraph number. Pages can drift if the file was edited
     * after Word last laid it out, or opens with other fonts; it is the best the file itself says.
     */
    internal fun parse(xml: String, pictures: MutableList<OfficePictures.Place>? = null): List<Block> {
        val rendered = xml.contains("lastRenderedPageBreak")
        val explicit = !rendered && (xml.contains("w:type=\"page\"") || xml.contains("w:pageBreakBefore") ||
            // Every body ends with one sectPr; more than one means section breaks inside the text.
            Regex("<w:sectPr\\b").findAll(xml).take(2).count() > 1)
        var page = 1
        var paraPage = 1
        var paraHasText = false
        var inSectPr = false
        var sectBreaks = false
        var paraSectBreak = false
        var paraBreakBefore = false
        val blocks = mutableListOf<Block>()
        var currentHeading: String? = null
        var paraIndex = 0
        var tableIndex = -1
        var tableDepth = 0
        var row = -1
        var col = -1
        val cellText = StringBuilder()
        val para = StringBuilder()
        var inPara = false
        var inText = false
        var paraStyle: String? = null
        var outlineLevel: Int? = null
        var cellPage = 1

        val paged = rendered || explicit
        fun pageOf() = if (paged) paraPage else null
        fun newPage() {
            page++
            // A break before any text puts this paragraph itself on the new page.
            if (!paraHasText) paraPage = page
        }

        // A picture's words go after the paragraph or table it stands in.
        val scanner = OfficePictures.Scanner()
        val waiting = mutableListOf<OfficePictures.Place>()
        fun placePictures() {
            for (p in waiting) pictures?.add(p.copy(at = blocks.size, locator = p.locator.copy(heading = currentHeading, paragraph = (paraIndex - 1).coerceAtLeast(0))))
            waiting.clear()
        }

        fun endParagraph() {
            val t = para.toString().replace(Regex("[ \\t]+"), " ").trim()
            if (tableDepth > 0) {
                if (t.isNotEmpty()) { if (cellText.isNotEmpty()) cellText.append('\n'); cellText.append(t) }
            } else if (t.isNotEmpty()) {
                val style = paraStyle?.lowercase() ?: ""
                val isHeading = outlineLevel != null || style.startsWith("heading") || style == "title" || style.startsWith("berschrift")
                if (isHeading) {
                    currentHeading = t
                    // "Heading2" / "berschrift2" carry the level; an outline level counts from 0; a title is level 1.
                    val level = style.takeLastWhile { it.isDigit() }.toIntOrNull() ?: outlineLevel?.plus(1) ?: 1
                    blocks += Block(blocks.size, BlockKind.HEADING, t, SourceLocator(page = pageOf(), heading = t, paragraph = paraIndex), level = level.coerceIn(1, 9))
                } else {
                    blocks += Block(blocks.size, BlockKind.PARAGRAPH, t, SourceLocator(page = pageOf(), heading = currentHeading, paragraph = paraIndex))
                }
                paraIndex++
            }
            para.clear(); paraStyle = null; outlineLevel = null
            // A next-page section break ends this paragraph's page.
            if (explicit && paraSectBreak) page++
            paraSectBreak = false; paraBreakBefore = false
            if (tableDepth == 0) placePictures()
        }

        for (m in TAG.findAll(xml)) {
            val text = m.groups[5]?.value
            if (text != null) {
                if (inText) { para.append(unescape(text)); if (text.isNotBlank()) paraHasText = true }
                continue
            }
            val closing = m.groupValues[1] == "/"
            val tag = m.groupValues[2]
            val attrs = m.groupValues[3]
            val selfClosing = m.groupValues[4] == "/"
            if (pictures != null && !tag.startsWith("w:")) {
                scanner.tag(tag, attrs, closing, selfClosing)?.let { waiting += it.copy(locator = SourceLocator(page = if (paged) page else null)) }
                continue
            }
            when (tag) {
                "w:p" -> if (!closing && !selfClosing) {
                    inPara = true; para.clear(); paraHasText = false; paraPage = page
                    // A table cell's first paragraph opens on the page where the cell starts.
                } else if (closing) { inPara = false; endParagraph() }
                "w:lastRenderedPageBreak" -> if (rendered) newPage()
                "w:pageBreakBefore" -> if (explicit && !closing && !Regex("w:val=\"(?:0|false|off)\"").containsMatchIn(attrs) && !paraBreakBefore) { paraBreakBefore = true; if (paraIndex > 0 || blocks.isNotEmpty()) newPage() }
                "w:sectPr" -> if (!closing && !selfClosing) { inSectPr = true; sectBreaks = inPara } else if (closing) {
                    // A section break that lives in a paragraph's properties ends that paragraph's page,
                    // unless it is continuous; the body's last sectPr closes the document.
                    if (sectBreaks) paraSectBreak = true
                    inSectPr = false; sectBreaks = false
                } else if (selfClosing && inPara) paraSectBreak = true
                "w:type" -> if (inSectPr && VAL_ATTR.find(attrs)?.groupValues?.get(1) == "continuous") sectBreaks = false
                "w:t" -> inText = !closing && !selfClosing
                "w:tab" -> if (inPara && !closing) para.append('\t')
                "w:br", "w:cr" -> if (inPara && !closing) {
                    if (explicit && tag == "w:br" && attrs.contains("w:type=\"page\"")) newPage() else para.append('\n')
                }
                "w:pStyle" -> VAL_ATTR.find(attrs)?.let { paraStyle = it.groupValues[1] }
                "w:outlineLvl" -> outlineLevel = VAL_ATTR.find(attrs)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it < 9 } ?: outlineLevel
                "w:tbl" -> if (!closing) { tableDepth++; if (tableDepth == 1) { tableIndex++; row = -1 } } else { tableDepth--; if (tableDepth == 0) placePictures() }
                "w:tr" -> if (!closing && tableDepth == 1) { row++; col = -1 }
                "w:tc" -> if (tableDepth == 1) {
                    if (!closing) { col++; cellText.clear(); cellPage = page } else {
                        val t = cellText.toString().trim()
                        if (t.isNotEmpty()) blocks += Block(
                            blocks.size, BlockKind.CELL, t,
                            SourceLocator(page = if (paged) cellPage else null, heading = currentHeading, table = tableIndex, row = row, column = col),
                        )
                        cellText.clear()
                    }
                }
            }
        }
        placePictures()
        return blocks
    }

    private fun unescape(s: String): String = s
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("&#x([0-9A-Fa-f]+);")) { String(Character.toChars(it.groupValues[1].toInt(16))) }
        .replace(Regex("&#([0-9]+);")) { String(Character.toChars(it.groupValues[1].toInt())) }
        .replace("&amp;", "&")
}

/** Builds a PDF document from per-page text produced by a platform PDF library. */
object PdfPages {
    /** Layout-aware reading from character positions (columns, tables, forms, headers and footers). */
    fun fromLayout(name: String, pages: List<PageGlyphs>): ExtractedDocument {
        val r = DocumentLayout.read(pages)
        if (r.blocks.none { it.kind != BlockKind.FURNITURE }) throw ImportException(
            "No readable text was found in this PDF. If it is a scan or photo, try a clearer copy."
        )
        val warnings = buildList {
            if (r.skippedPages.isNotEmpty()) add("Skipped ${r.skippedPages.size} page(s) with no usable text: ${r.skippedPages.joinToString()}.")
        }
        return ExtractedDocument(name, DocFormat.PDF, r.blocks, ExtractionNotes(r.skippedPages, emptyList(), warnings), pages.size)
    }

    /** Pages with fewer usable characters than this are treated as skipped (likely scanned). */
    const val MIN_PAGE_CHARS = 16

    fun build(name: String, pages: List<String>, uncertainOrderPages: List<Int> = emptyList()): ExtractedDocument {
        val blocks = mutableListOf<Block>()
        val skipped = mutableListOf<Int>()
        pages.forEachIndexed { i, raw ->
            val pageNo = i + 1
            val usable = raw.count { it.isLetterOrDigit() }
            if (usable < MIN_PAGE_CHARS) { skipped += pageNo; return@forEachIndexed }
            var heading: String? = null
            var paraIdx = 0
            // Printed lines on the page, blank ones not counted, for "page 2, line 7" in a source.
            var lineNo = 0
            var bufStart = 0
            raw.replace("\r\n", "\n").split(Regex("\n\\s*\n")).forEach { chunk ->
                // Keep "Label: value" lines separate inside a chunk so they cite cleanly.
                val lines = chunk.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                val buf = mutableListOf<String>()
                fun flush() {
                    if (buf.isNotEmpty()) {
                        blocks += Block(blocks.size, BlockKind.PARAGRAPH, buf.joinToString(" "), SourceLocator(page = pageNo, heading = heading, paragraph = paraIdx++, lineStart = bufStart, lineEnd = bufStart + buf.size - 1))
                        buf.clear()
                    }
                }
                for (l in lines) {
                    lineNo++
                    // Label lines, dated entries ("Analyst | Acme [Jan 2020 – Present]") and SECTION TITLES
                    // stand alone so they cite cleanly instead of merging a whole page into one paragraph.
                    if (FieldPatterns.LABEL_VALUE.containsMatchIn(l) || Timeline.isEntryLine(l) || FOOTER.containsMatchIn(l) || (buf.isNotEmpty() && Text.isSectionTitle(l))) {
                        flush()
                        blocks += Block(blocks.size, BlockKind.PARAGRAPH, l, SourceLocator(page = pageNo, heading = heading, paragraph = paraIdx++, lineStart = lineNo, lineEnd = lineNo))
                    } else if (lines.size > 1 && l.length in 2..60 && !l.endsWith('.') && l.first().isUpperCase() && buf.isEmpty() && l.split(' ').size <= 6) {
                        flush()
                        heading = l
                        blocks += Block(blocks.size, BlockKind.HEADING, l, SourceLocator(page = pageNo, heading = l, paragraph = paraIdx++, lineStart = lineNo, lineEnd = lineNo))
                    } else {
                        // A bullet or a table row ("Co-working day pass ₹500 Seat, Wi-Fi…") starts a new paragraph;
                        // wrapped continuation lines join it.
                        if (BULLET.containsMatchIn(l) || (buf.isNotEmpty() && isTableRow(buf.last()) && isTableRow(l))) flush()
                        if (buf.isEmpty()) bufStart = lineNo
                        buf += l
                    }
                }
                flush()
            }
        }
        if (blocks.isEmpty()) throw ImportException(
            "No readable text was found in this PDF. If it is a scan or photo, try a clearer copy."
        )
        val warnings = buildList {
            if (skipped.isNotEmpty()) add("Skipped ${skipped.size} page(s) with no usable text: ${skipped.joinToString()}.")
            if (uncertainOrderPages.isNotEmpty()) add("Reading order may be uncertain on page(s) ${uncertainOrderPages.joinToString()}.")
        }
        return ExtractedDocument(name, DocFormat.PDF, blocks, ExtractionNotes(skipped, uncertainOrderPages, warnings), pages.size)
    }

    private val BULLET = Regex("^(?:[•▪●◦‣∙·*–-]|o(?=\\s)|\\d{1,2}[.)](?=\\s))\\s*")

    /** A running footer with a page number: "Forest Café & Co-Working · 4 · Indicative layout". */
    private val FOOTER = Regex("\\s[·|•]\\s\\d{1,3}(?:\\s[·|•]\\s|\\s*$)")

    /** A short line that starts a new item and carries a figure: a row of a slide or price table. */
    private fun isTableRow(l: String): Boolean =
        l.split(' ').size <= 14 && (l.first().isUpperCase() || l.first() in "₹$€£") && l.any(Char::isDigit) &&
            !l.endsWith(',') && l.substringAfterLast(' ').lowercase() !in CONNECTORS

    private val CONNECTORS = setOf("and", "or", "of", "the", "a", "an", "to", "in", "for", "with", "by", "at", "from", "across", "–", "—", "-")

}

/** Shared pattern for "Label: value" lines. */
object FieldPatterns {
    /** "GSTIN 23AADCU2395N1ZY", "PAN ABCDE1234F": a tax or bank code after its name, with no colon. */
    val ID_NO_COLON = Regex("^\\s*(GSTIN|GST No\\.?|PAN|IFSC(?: Code)?|CIN|TAN|UPI ID)\\s+([A-Za-z0-9]{8,21})\\b")
    val LABEL_VALUE = Regex("^\\s*([\\p{L}][\\p{L}\\p{N} ./()&'’#-]{0,48}?)\\s*[:：]\\s*(\\S.*)$")
}
