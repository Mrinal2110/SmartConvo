package app.smartconvo.engine

/** Supported import formats. */
enum class DocFormat { PDF, DOCX, TXT }

enum class BlockKind { HEADING, PARAGRAPH, CELL, LINE }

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
)

/** Pages of a PDF that yielded no usable text (e.g. scanned images) or whose order is uncertain. */
data class ExtractionNotes(
    val skippedPages: List<Int> = emptyList(),
    val uncertainOrderPages: List<Int> = emptyList(),
    val warnings: List<String> = emptyList(),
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
}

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
) {
    /**
     * What to say aloud: the answer as shown, with an identifier read letter by letter and
     * location notes such as "(line 4)" left out. Sources are never part of it.
     */
    fun spokenText(): String {
        var t = speech
        if (isIdentifier && rawValue != null && spelledValue != null && rawValue in t) t = t.replace(rawValue, spelledValue)
        t = t.replace(Regex("\\s*\\((?:line|lines|p\\.|page|pages)\\s[^)]*\\)"), "")
        return t.replace('“', '"').replace('”', '"').replace(Regex("\\s+"), " ").trim()
    }
}
