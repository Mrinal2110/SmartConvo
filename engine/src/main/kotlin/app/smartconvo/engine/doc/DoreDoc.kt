package app.smartconvo.engine.doc

import app.smartconvo.engine.Block
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractionNotes

/**
 * DoRe Document, format version 1: the one shape every upload becomes, whatever it was (PDF, scan,
 * Word, Excel, PowerPoint, OpenDocument, EPUB, text) and whoever read it (the phone's readers or the
 * cloud helper). Search, answers, citations and the viewer all read this shape.
 *
 * It is a view over the stored blocks plus what can be worked out from them (heading levels, the
 * outline tree, lists, whole tables, language, page provenance), so old documents get it too, without
 * a re-import. [DoreJson] writes and reads it, so the cloud can hand back the same shape.
 */
data class DoreDoc(
    val formatVersion: Int,
    val name: String,
    val format: DocFormat,
    /** Main language as a BCP 47 tag ("en", "hi", "te"), or "und" with the script ("und-Latn") when unsure. */
    val language: String,
    /** Share of letters per script ("Latn" 0.97, "Deva" 0.03), largest first. */
    val scripts: Map<String, Float>,
    val pageCount: Int?,
    val pages: List<PageInfo>,
    val blocks: List<Node>,
    val outline: List<OutlineNode>,
    val tables: List<TableNode>,
    val lists: List<ListNode>,
    val notes: ExtractionNotes,
) {
    companion object {
        const val FORMAT_VERSION = 1
    }
}

/** Where a page's text came from. */
enum class PageSource { TYPED, OCR, CLOUD, SKIPPED }

data class PageInfo(val page: Int, val source: PageSource, val confidence: Float? = null)

/** What a block is, in words every part of DoRe (and the cloud) shares. */
enum class NodeType { HEADING, PARAGRAPH, LINE, LIST_ITEM, TABLE_CELL, FIELD, FURNITURE }

/** A list item's marker: kind (bullet, number, letter...), the marker as printed, and nesting depth from 1. */
data class ListInfo(val kind: String, val marker: String, val depth: Int)

/**
 * One block in reading order. [block] is the stored block itself (text, locator, box, fields, origin);
 * the rest is worked out: its [type], heading [level], [list] marker, and the outline part it sits in.
 */
data class Node(
    val block: Block,
    val type: NodeType,
    val level: Int?,
    val list: ListInfo?,
    /** Index into [DoreDoc.outline] of the innermost part this block belongs to, or null before the first part. */
    val part: Int?,
) {
    val id: Int get() = block.ordinal
}

/** One part of the outline. [parent] indexes [DoreDoc.outline]; -1 for a top-level part. */
data class OutlineNode(
    val number: String?,
    val title: String,
    val level: Int,
    val titleBlock: Int,
    val body: IntRange,
    val pages: IntRange?,
    val parent: Int,
)

/** A whole table: column names, then rows of cell block ids (null for an empty cell). */
data class TableNode(
    val id: Int,
    val title: String?,
    val columns: List<String>,
    val pages: List<Int>,
    val rows: List<TableRowNode>,
)

data class TableRowNode(val cells: List<Int?>, val group: String?, val total: Boolean)

/** Consecutive list items, with the line that introduced them when there is one ("You must:"). */
data class ListNode(val label: Int?, val items: List<Int>)
