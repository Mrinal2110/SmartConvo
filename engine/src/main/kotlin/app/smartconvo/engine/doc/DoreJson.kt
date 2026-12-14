package app.smartconvo.engine.doc

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Box
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.ExtractionNotes
import app.smartconvo.engine.FieldSpan
import app.smartconvo.engine.Origin
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.knowledge.Json

/**
 * Writes a [DoreDoc] as JSON (the shared format, also produced by the cloud helper's /v1/recover) and
 * reads such JSON back into an [ExtractedDocument] ready for the library.
 *
 * Reading treats the JSON as untrusted: sizes are capped, unknown types are refused, numbers are
 * range-checked, and blocks keep only what the format allows. Field names are snake_case so the
 * Python side and this side read the same file.
 */
object DoreJson {
    const val MAX_JSON_CHARS = 40_000_000
    const val MAX_BLOCKS = 200_000
    const val MAX_BLOCK_CHARS = 20_000

    // ------------------------------------------------------------------ write

    fun encode(doc: DoreDoc): String = buildString {
        append('{')
        field("dore", doc.formatVersion); append(',')
        field("name", doc.name); append(',')
        field("format", doc.format.name); append(',')
        field("language", doc.language); append(',')
        key("scripts"); append('{'); doc.scripts.entries.forEachIndexed { k, (s, v) -> if (k > 0) append(','); field(s, round(v)) }; append('}'); append(',')
        doc.pageCount?.let { field("page_count", it); append(',') }
        key("pages"); array(doc.pages) { p ->
            append('{'); field("page", p.page); append(','); field("source", p.source.name.lowercase())
            p.confidence?.let { append(','); field("confidence", round(it)) }; append('}')
        }
        append(',')
        key("notes"); append('{')
        key("skipped_pages"); ints(doc.notes.skippedPages); append(',')
        key("uncertain_order_pages"); ints(doc.notes.uncertainOrderPages); append(',')
        key("warnings"); array(doc.notes.warnings) { str(it) }
        append('}'); append(',')
        key("blocks"); array(doc.blocks) { node(it) }
        append(',')
        key("outline"); array(doc.outline) { o ->
            append('{'); o.number?.let { field("number", it); append(',') }
            field("title", o.title); append(','); field("level", o.level); append(',')
            field("block", o.titleBlock); append(','); key("body"); ints(listOf(o.body.first, o.body.last)); append(',')
            o.pages?.let { key("pages"); ints(listOf(it.first, it.last)); append(',') }
            field("parent", o.parent); append('}')
        }
        append(',')
        key("tables"); array(doc.tables) { t ->
            append('{'); field("id", t.id); append(','); t.title?.let { field("title", it); append(',') }
            key("columns"); array(t.columns) { str(it) }; append(',')
            key("pages"); ints(t.pages); append(',')
            key("rows"); array(t.rows) { r ->
                append('{'); key("cells"); array(r.cells) { c -> if (c == null) append("null") else append(c) }
                r.group?.let { append(','); field("group", it) }
                if (r.total) { append(','); key("total"); append("true") }
                append('}')
            }
            append('}')
        }
        append(',')
        key("lists"); array(doc.lists) { l ->
            append('{'); l.label?.let { field("label", it); append(',') }; key("items"); ints(l.items); append('}')
        }
        append('}')
    }

    private fun StringBuilder.node(n: Node) {
        val b = n.block
        append('{')
        field("id", b.ordinal); append(',')
        field("type", n.type.name.lowercase()); append(',')
        field("text", b.text)
        n.level?.let { append(','); field("level", it) }
        n.list?.let { l -> append(','); key("list"); append('{'); field("kind", l.kind); append(','); field("marker", l.marker); append(','); field("depth", l.depth); append('}') }
        n.part?.let { append(','); field("part", it) }
        val loc = b.locator
        loc.page?.let { append(','); field("page", it) }
        loc.heading?.let { append(','); field("heading", it) }
        loc.paragraph?.let { append(','); field("paragraph", it) }
        loc.table?.let { append(','); field("table", it) }
        loc.row?.let { append(','); field("row", it) }
        loc.column?.let { append(','); field("col", it) }
        loc.lineStart?.let { append(','); field("line_start", it) }
        loc.lineEnd?.let { append(','); field("line_end", it) }
        b.box?.let { x -> append(','); key("box"); append('[').append(round(x.x0)).append(',').append(round(x.y0)).append(',').append(round(x.x1)).append(',').append(round(x.y1)).append(']') }
        if (b.fields.isNotEmpty()) {
            append(','); key("fields"); array(b.fields) { f ->
                append('{'); field("label", f.label); append(','); field("start", f.start); append(','); field("end", f.end)
                if (f.typed) { append(','); key("typed"); append("true") }; append('}')
            }
        }
        b.section?.let { append(','); field("section", it) }
        b.header?.let { append(','); field("header", it) }
        b.role?.let { append(','); field("role", it) }
        append(','); field("origin", b.origin.name.lowercase())
        b.confidence?.let { append(','); field("confidence", round(it)) }
        append('}')
    }

    private fun round(f: Float): String = if (f == Math.round(f).toFloat()) Math.round(f).toString() else String.format(java.util.Locale.ROOT, "%.2f", f).trimEnd('0').trimEnd('.')

    private fun StringBuilder.key(k: String) { str(k); append(':') }
    private fun StringBuilder.field(k: String, v: String) { key(k); str(v) }
    private fun StringBuilder.field(k: String, v: Int) { key(k); append(v) }
    private fun StringBuilder.ints(v: List<Int>) { append('['); v.forEachIndexed { i, x -> if (i > 0) append(','); append(x) }; append(']') }
    private fun <T> StringBuilder.array(v: List<T>, each: StringBuilder.(T) -> Unit) {
        append('['); v.forEachIndexed { i, x -> if (i > 0) append(','); each(x) }; append(']')
    }

    private fun StringBuilder.str(s: String) {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' -> append(String.format(java.util.Locale.ROOT, "\\u%04x", c.code))
            else -> append(c)
        }
        append('"')
    }

    // ------------------------------------------------------------------ read

    /**
     * Reads DoRe JSON into a document. Blocks without an origin are taken as read by the cloud helper.
     * Only the stored parts are read: types, levels, lists, outline and tables are worked out again by
     * [Standardize], so a sender can't make them disagree with the blocks.
     */
    fun decode(json: String, fallbackName: String = "Document"): ExtractedDocument {
        if (json.length > MAX_JSON_CHARS) throw ImportException("The document is too large.")
        val root = try { Json.parse(json) } catch (e: RuntimeException) { throw ImportException("The document data is damaged.") }
        val o = root as? Map<*, *> ?: throw ImportException("The document data is damaged.")
        val version = (o["dore"] as? Double)?.toInt() ?: throw ImportException("This is not a DoRe document.")
        if (version < 1 || version > DoreDoc.FORMAT_VERSION) throw ImportException("This document needs a newer version of the app.")
        val name = (o["name"] as? String)?.take(200)?.ifBlank { null } ?: fallbackName
        val format = (o["format"] as? String)?.let { f -> DocFormat.entries.firstOrNull { it.name == f } } ?: DocFormat.PDF
        val raw = o["blocks"] as? List<*> ?: throw ImportException("The document has no text.")
        if (raw.size > MAX_BLOCKS) throw ImportException("The document is too large.")
        val blocks = raw.mapNotNull { (it as? Map<*, *>)?.let(::block) }.mapIndexed { i, b -> b.copy(ordinal = i) }
        if (blocks.isEmpty()) throw ImportException("The document has no text.")
        val notes = (o["notes"] as? Map<*, *>)?.let { n ->
            ExtractionNotes(intList(n["skipped_pages"]), intList(n["uncertain_order_pages"]), (n["warnings"] as? List<*>)?.mapNotNull { (it as? String)?.take(500) }?.take(50) ?: emptyList())
        } ?: ExtractionNotes()
        val pageCount = int(o["page_count"])?.takeIf { it in 1..100_000 }
        return ExtractedDocument(name, format, blocks, notes, pageCount)
    }

    private fun block(m: Map<*, *>): Block? {
        val text = (m["text"] as? String)?.trim()?.take(MAX_BLOCK_CHARS)?.ifEmpty { null } ?: return null
        val kind = when (m["type"]) {
            "heading" -> BlockKind.HEADING
            "paragraph", "list_item" -> BlockKind.PARAGRAPH
            "line" -> BlockKind.LINE
            "table_cell" -> BlockKind.CELL
            "field" -> BlockKind.FIELD
            "furniture" -> BlockKind.FURNITURE
            else -> return null
        }
        val page = int(m["page"])?.takeIf { it >= 1 }
        val table = int(m["table"])?.takeIf { it >= 0 }; val row = int(m["row"])?.takeIf { it >= 0 }; val col = int(m["col"])?.takeIf { it >= 0 }
        // A table cell needs its place in the table; without it, it is plain text.
        val cellOk = table != null && row != null && col != null
        val box = (m["box"] as? List<*>)?.mapNotNull { (it as? Double)?.toFloat()?.takeIf { f -> f.isFinite() } }?.takeIf { it.size == 4 && it[0] <= it[2] && it[1] <= it[3] }?.let { Box(it[0], it[1], it[2], it[3]) }
        val fields = (m["fields"] as? List<*>)?.mapNotNull { f ->
            val fm = f as? Map<*, *> ?: return@mapNotNull null
            val s = int(fm["start"]) ?: return@mapNotNull null; val e = int(fm["end"]) ?: return@mapNotNull null
            if (s < 0 || e > text.length || s >= e) null else FieldSpan((fm["label"] as? String)?.take(200) ?: "", s, e, fm["typed"] == true)
        }?.take(50) ?: emptyList()
        val origin = when (m["origin"]) { "typed" -> Origin.TYPED; "ocr" -> Origin.OCR; else -> Origin.CLOUD }
        return Block(
            ordinal = 0,
            kind = if (kind == BlockKind.CELL && !cellOk) BlockKind.PARAGRAPH else kind,
            text = text,
            locator = SourceLocator(
                page = page, heading = (m["heading"] as? String)?.take(300), paragraph = int(m["paragraph"])?.takeIf { it >= 0 },
                table = if (cellOk) table else null, row = if (cellOk) row else null, column = if (cellOk) col else null,
                lineStart = int(m["line_start"])?.takeIf { it >= 0 }, lineEnd = int(m["line_end"])?.takeIf { it >= 0 },
            ),
            box = box,
            fields = fields,
            section = (m["section"] as? String)?.take(300),
            header = (m["header"] as? String)?.take(300),
            role = (m["role"] as? String)?.takeIf { it in ROLES },
            level = if (kind == BlockKind.HEADING) int(m["level"])?.coerceIn(1, 9) else null,
            origin = origin,
            confidence = (m["confidence"] as? Double)?.toFloat()?.takeIf { it in 0f..1f },
        )
    }

    private val ROLES = setOf("HEADER", "GROUP", "TOTAL")

    private fun int(v: Any?): Int? = (v as? Double)?.takeIf { it.isFinite() && it == Math.floor(it) && kotlin.math.abs(it) < 1e9 }?.toInt()
    private fun intList(v: Any?): List<Int> = (v as? List<*>)?.mapNotNull { int(it) }?.take(10_000) ?: emptyList()
}
