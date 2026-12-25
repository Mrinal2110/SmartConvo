package com.folenzo.app.engine.extract

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.ExtractedDocument
import com.folenzo.app.engine.SourceLocator
import com.darkrockstudios.libs.rtfparserkmp.parser.RtfListener
import com.darkrockstudios.libs.rtfparserkmp.parser.ByteArrayRtfSource
import com.darkrockstudios.libs.rtfparserkmp.parser.standard.StandardRtfParser
import com.darkrockstudios.libs.rtfparserkmp.rtf.Command
import com.darkrockstudios.libs.rtfparserkmp.rtf.CommandType

/**
 * Rich Text Format (.rtf) → the same blocks as Word: headings, paragraphs and table cells.
 *
 * The RTF syntax itself is read by RtfParserKmp (Apache-2.0), copied into the engine with its README,
 * LICENSE and NOTICE under engine/src/main/kotlin/com/darkrockstudios/libs/rtfparserkmp.
 * This listener turns its events into blocks:
 * - a paragraph ends at \par; \pard resets its style; \intbl marks text inside a table, \cell ends a cell
 *   and \row ends a row;
 * - a heading is a paragraph with \outlinelevelN or a style whose stylesheet name is "heading N" or "title";
 * - explicit page breaks (\page, \pagebb) give page numbers when the file has any, as Word's do;
 * - font tables, stylesheets, document info, pictures, field codes and any {\* ...} group are skipped;
 *   field results (the visible text of a link or a date field) and list numbers are kept.
 */
object RtfReader {
    fun looksLikeRtf(bytes: ByteArray): Boolean {
        var i = 0
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) i = 3
        while (i < bytes.size && (bytes[i] == ' '.code.toByte() || bytes[i] == '\n'.code.toByte() || bytes[i] == '\r'.code.toByte())) i++
        val head = "{\\rtf"
        if (bytes.size < i + head.length) return false
        return head.indices.all { bytes[i + it] == head[it].code.toByte() }
    }

    fun extract(name: String, bytes: ByteArray): ExtractedDocument {
        val listener = Collector()
        try {
            StandardRtfParser().parse(ByteArrayRtfSource(bytes), listener)
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            // A truncated or damaged file: keep what was read before the damage, if anything.
            if (listener.blocks.isEmpty()) throw ImportException("This RTF file is damaged and cannot be opened.")
        }
        listener.finish()
        val blocks = listener.blocks
        if (blocks.isEmpty()) throw ImportException("This RTF document contains no readable text.")
        // Page numbers only when the file has page breaks; a file without any stays page-less like a plain note.
        val paged = listener.pageBreaks > 0
        val out = blocks.mapIndexed { i, b -> b.copy(ordinal = i, locator = if (paged) b.locator else b.locator.copy(page = null)) }
        return ExtractedDocument(name, DocFormat.RTF, out, pageCount = if (paged) listener.page else null)
    }

    private val BODY = setOf(Command.rtf, Command.pntext, Command.fldrslt, Command.listtext)

    private class Collector : RtfListener {
        val blocks = mutableListOf<Block>()
        var page = 1
        var pageBreaks = 0

        private var dest: Command? = Command.rtf
        private val stack = ArrayDeque<Command?>()
        /** Destination is a {\* ...} group or one we do not read. */
        private var skipping = false
        private val skipStack = ArrayDeque<Boolean>()

        // Stylesheet: style number → name.
        private val styles = HashMap<Int, String>()
        private var styleNo: Int? = null
        private val styleName = StringBuilder()

        private val para = StringBuilder()
        private var paraStyle: Int? = null
        private var outline: Int? = null
        private var paraPage = 1
        private var inTable = false
        private var heading: String? = null
        private var paraIndex = 0

        private var tableIndex = -1
        private var row = -1
        private var col = -1
        private var tableOpen = false
        private val cell = StringBuilder()

        override fun processGroupStart() {
            stack.addLast(dest); skipStack.addLast(skipping)
        }

        override fun processGroupEnd() {
            if (dest == Command.stylesheet || styleNo != null) flushStyle()
            dest = stack.removeLastOrNull() ?: Command.rtf
            skipping = skipStack.removeLastOrNull() ?: false
        }

        private fun flushStyle() {
            val n = styleNo ?: return
            val name = styleName.toString().trim().trimEnd(';').trim()
            if (name.isNotEmpty()) styles[n] = name
            styleNo = null; styleName.clear()
        }

        override fun processString(string: String) {
            if (skipping) return
            when {
                dest == Command.stylesheet -> {
                    styleName.append(string)
                    if (';' in string) flushStyle()
                }
                dest in BODY -> {
                    if (para.isEmpty() && string.isBlank()) return
                    if (para.isEmpty()) paraPage = page
                    para.append(string)
                }
            }
        }

        override fun processCommand(command: Command, parameter: Int, hasParameter: Boolean, optional: Boolean) {
            if (command == Command.optionalcommand) { skipping = true; return }
            if (command.commandType == CommandType.Destination) {
                dest = command
                // Only body text and the stylesheet are read; every other destination group is skipped.
                skipping = command !in BODY && command != Command.stylesheet
                return
            }
            if (dest == Command.stylesheet) {
                if (command == Command.s || command == Command.cs || command == Command.ds || command == Command.ts) {
                    flushStyle(); styleNo = if (command == Command.s && hasParameter) parameter else -1
                }
                return
            }
            if (skipping || dest !in BODY) return
            when (command) {
                Command.par -> endParagraph()
                Command.line -> para.append('\n')
                Command.tab -> para.append('\t')
                Command.pard -> { paraStyle = null; outline = null; inTable = false }
                Command.s -> paraStyle = parameter
                Command.outlinelevelN -> outline = parameter.takeIf { it in 0..8 }
                Command.intbl -> inTable = true
                Command.cell -> endCell()
                Command.row -> endRow()
                Command.page -> { endParagraph(); page++; pageBreaks++ }
                Command.pagebb -> if (para.isEmpty()) { page++; pageBreaks++ }
                Command.sect -> endParagraph()
                else -> Unit
            }
        }

        private fun text() = para.toString().replace('\u00A0', ' ').replace(Regex("[ \\t]+"), " ").replace(Regex(" *\\n *"), "\n").trim()

        private fun endParagraph() {
            val t = text()
            para.clear()
            if (inTable) {
                // A paragraph mark inside a cell: keep the cell's lines together.
                if (t.isNotEmpty()) { if (cell.isNotEmpty()) cell.append('\n'); cell.append(t) }
                return
            }
            if (tableOpen) closeTable()
            if (t.isEmpty()) return
            val style = paraStyle?.let { styles[it] }?.lowercase() ?: ""
            val styleLevel = Regex("^heading\\s*(\\d)").find(style)?.groupValues?.get(1)?.toIntOrNull()
            val isHeading = outline != null || styleLevel != null || style == "title"
            if (isHeading) {
                heading = t
                val level = styleLevel ?: outline?.plus(1) ?: 1
                blocks += Block(0, BlockKind.HEADING, t, SourceLocator(page = paraPage, heading = t, paragraph = paraIndex), level = level.coerceIn(1, 9))
            } else {
                blocks += Block(0, BlockKind.PARAGRAPH, t, SourceLocator(page = paraPage, heading = heading, paragraph = paraIndex))
            }
            paraIndex++
        }

        private fun endCell() {
            val t = text(); para.clear()
            if (t.isNotEmpty()) { if (cell.isNotEmpty()) cell.append('\n'); cell.append(t) }
            if (!tableOpen) { tableOpen = true; tableIndex++; row = 0; col = -1 }
            col++
            val v = cell.toString().trim(); cell.clear()
            if (v.isNotEmpty()) blocks += Block(
                0, BlockKind.CELL, v,
                SourceLocator(page = paraPage.coerceAtLeast(1), heading = heading, table = tableIndex, row = row, column = col),
                section = heading,
            )
        }

        private fun endRow() {
            if (!tableOpen) { tableOpen = true; tableIndex++; row = 0 } else row++
            col = -1
            inTable = false
        }

        private fun closeTable() { tableOpen = false }

        fun finish() {
            if (para.isNotBlank()) endParagraph()
            // Header-row role, as the other readers give: the first row of a table whose cells are all words.
            val byTable = blocks.withIndex().filter { it.value.kind == BlockKind.CELL }.groupBy { it.value.locator.table }
            for ((_, cells) in byTable) {
                val first = cells.filter { it.value.locator.row == 0 }
                if (first.size >= 2 && first.none { it.value.text.trim().matches(Regex("[-+₹$€£]?[\\d,]+(?:\\.\\d+)?%?")) }) {
                    val header = first.associate { it.value.locator.column to it.value.text }
                    for ((i, b) in cells) {
                        blocks[i] = if (b.locator.row == 0) b.copy(role = "HEADER") else b.copy(header = header[b.locator.column])
                    }
                }
            }
        }
    }
}
