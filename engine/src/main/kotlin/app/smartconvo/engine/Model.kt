package app.smartconvo.engine

/**
 * Supported import formats. New values go at the end: the name is stored in the library database and
 * in DoRe JSON. RTF is Rich Text; DOC, XLS and PPT are the old (Office 97-2003) Word, Excel and PowerPoint files.
 */
enum class DocFormat { PDF, DOCX, TXT, XLSX, PPTX, ODT, ODS, ODP, EPUB, RTF, DOC, XLS, PPT }

/**
 * HEADING, PARAGRAPH, LINE: running text. CELL: one table cell (locator has table, row, column; row 0 of a
 * PDF table may be its header). FIELD: a label and its value placed apart on the page (a grid, a form).
 * FURNITURE: a running page header or footer; kept for citations and page questions, never searched.
 */
enum class BlockKind { HEADING, PARAGRAPH, CELL, LINE, FIELD, FURNITURE }

/** A rectangle on a PDF page in points, origin at the top left. */
data class Box(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
    fun union(o: Box) = Box(minOf(x0, o.x0), minOf(y0, o.y0), maxOf(x1, o.x1), maxOf(y1, o.y1))
}

/**
 * A value inside a block's text with the words that name it. [typed] marks a value filled into a form
 * (different font from the template text). [label] is template text around the value, verbatim.
 */
data class FieldSpan(val label: String, val start: Int, val end: Int, val typed: Boolean = false)

/**
 * Where a piece of extracted text came from. A citation opens exactly this
 * location: page for PDF, heading/paragraph or table cell for DOCX, line range for TXT.
 */
data class SourceLocator(
    val page: Int? = null,
    val heading: String? = null,
    val paragraph: Int? = null,
    val table: Int? = null,
    val row: Int? = null,
    val column: Int? = null,
    val lineStart: Int? = null,
    val lineEnd: Int? = null,
) {
    fun describe(): String = buildList {
        page?.let { add("page $it") }
        heading?.let { add(it) }
        if (table != null && row != null && column != null) add("table ${table + 1}, row ${row + 1}, column ${column + 1}")
        else paragraph?.let { add("paragraph ${it + 1}") }
        if (lineStart != null) add(if (lineEnd != null && lineEnd != lineStart) "lines $lineStart–$lineEnd" else "line $lineStart")
    }.joinToString(", ")
}

/** One unit of immutable extracted text. */
data class Block(
    val ordinal: Int,
    val kind: BlockKind,
    val text: String,
    val locator: SourceLocator,
    /** Where the text sits on its page (PDF only), for highlighting in the viewer. */
    val box: Box? = null,
    /** Labelled values found by layout (grids, forms, typed-in values), as spans of [text]. */
    val fields: List<FieldSpan> = emptyList(),
    /** The part of a bundled file this block belongs to ("Utility and Services Addendum", a slide title). */
    val section: String? = null,
    /** CELL only: the column's header text, and HEADER / GROUP / TOTAL for rows that are not data. */
    val header: String? = null,
    val role: String? = null,
    /** HEADING only: 1 for a top-level title, 2 for a sub-heading, and so on, as the reader saw it. */
    val level: Int? = null,
    /** How the text was read: from the file's own text, by OCR on the phone, or by the cloud helper. */
    val origin: Origin = Origin.TYPED,
    /** The reader's confidence, 0..1, when it gave one (OCR). Null means read from the file's own text. */
    val confidence: Float? = null,
)

/** How a block's text was read. */
enum class Origin { TYPED, OCR, CLOUD }

/** Pages of a PDF that yielded no usable text (e.g. scanned images) or whose order is uncertain. */
data class ExtractionNotes(
    val skippedPages: List<Int> = emptyList(),
    val uncertainOrderPages: List<Int> = emptyList(),
    val warnings: List<String> = emptyList(),
    /** Pages with pictures whose words haven't been read yet (page 1 for a file without page numbers). Known only during import; not stored. */
    val picturePages: List<Int> = emptyList(),
)

/** Output of an extractor, before it is committed to a library. */
data class ExtractedDocument(
    val name: String,
    val format: DocFormat,
    val blocks: List<Block>,
    val notes: ExtractionNotes = ExtractionNotes(),
    val pageCount: Int? = null,
) {
    /** Quota convention: UTF-8 bytes of extracted source text, counted once. */
    val textBytes: Long by lazy { blocks.sumOf { it.text.toByteArray(Charsets.UTF_8).size.toLong() } }
}

/** A committed, immutable document revision inside a library. */
data class DocumentRevision(
    val docId: String,
    val revision: Int,
    val name: String,
    val format: DocFormat,
    val blocks: List<Block>,
    val notes: ExtractionNotes,
    val textBytes: Long,
    val importedAtMillis: Long,
    val pageCount: Int? = null,
) {
    val key: String get() = "$docId@$revision"

    /** The id and revision name one immutable text. Hashing every block made each cache lookup read a whole big sheet again. */
    override fun hashCode(): Int = docId.hashCode() * 31 + revision
}

/** A located span of original text. Values shown or copied always come from here. */
data class Citation(
    val docId: String,
    val revision: Int,
    val docName: String,
    val blockOrdinal: Int,
    val locator: SourceLocator,
    val start: Int,
    val end: Int,
    val blockText: String,
) {
    val spanText: String get() = blockText.substring(start, end)
    fun label(): String = listOf(docName, locator.describe()).filter { it.isNotBlank() }.joinToString(", ")

    /** "Page 2 · row 7": where it is, without the file name or a section heading repeated on every source. */
    fun shortLabel(): String = buildList {
        locator.page?.let { add("Page $it") }
        val row = locator.row
        if (locator.table != null && row != null) add("row ${row + 1}")
        else if (locator.lineStart != null) add(if (locator.lineEnd != null && locator.lineEnd != locator.lineStart) "lines ${locator.lineStart}–${locator.lineEnd}" else "line ${locator.lineStart}")
        else if (locator.page == null) locator.paragraph?.let { add("paragraph ${it + 1}") }
    }.joinToString(" · ").ifEmpty { "Source" }
}

/** How sure an answer is. */
enum class Confidence { SURE, UNSURE }

/** One check an answer went through: [passed] is null when the check did not apply to this answer. */
data class AnswerCheck(val name: String, val passed: Boolean?, val note: String = "")

enum class Outcome { ANSWERED, CALCULATED, CLARIFICATION, MISSING, UNSUPPORTED, CONFLICTING }

/** The answer record returned for every turn. */
data class AnswerRecord(
    val outcome: Outcome,
    val display: String,
    val speech: String,
    val subject: String? = null,
    val field: String? = null,
    val rawValue: String? = null,
    val citations: List<Citation> = emptyList(),
    val calculation: List<String> = emptyList(),
    val options: List<String> = emptyList(),
    /** True when rawValue is an identifier the UI should offer copy/spell actions for. */
    val isIdentifier: Boolean = false,
    val spelledValue: String? = null,
    /** How sure dore is: SURE shows the answer, UNSURE shows it with "check page N", and a blocked answer is MISSING. */
    val confidence: Confidence = Confidence.SURE,
    /** The checks this answer went through before it was shown, for "Did I make a mistake?" and the review page. */
    val checks: List<AnswerCheck> = emptyList(),
) {
    /**
     * What to say aloud: the answer as shown, with an identifier read letter by letter and
     * location notes such as "(line 4)" left out. Sources are never part of it.
     */
    fun spokenText(): String {
        var t = speech
        if (isIdentifier && rawValue != null && spelledValue != null && rawValue in t) t = t.replace(rawValue, spelledValue)
        t = t.replace(Regex("\\s*\\((?:line|lines|p\\.|page|pages)\\s[^)]*\\)"), "")
        t = app.smartconvo.engine.voice.SpokenUnits.expand(t)
        return t.replace('“', '"').replace('”', '"').replace(Regex("\\s+"), " ").trim()
    }
}
