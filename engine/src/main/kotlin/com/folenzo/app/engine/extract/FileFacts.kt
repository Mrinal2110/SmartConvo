package com.folenzo.app.engine.extract

import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.engine.Origin

/**
 * The few facts about a My Space file that may be shared, with "Share anonymous usage stats" on, so folenzo learns
 * what people bring and how well it reads (Bru, 18 Dec): the kind of file, a page-count range, whether pages were
 * scanned, and why an import failed. Only fixed choices from design/analytics.json, never a name or any text.
 */
object FileFacts {
    /** For import_success. */
    fun imported(doc: DocumentRevision, pasted: Boolean = false): Map<String, String> = mapOf(
        "format" to if (pasted) "pasted" else format(doc.name, doc.format),
        "pages" to pages(doc.pageCount),
        "scan" to scan(doc),
    )

    /** For import_failed: the file's kind from its name's ending, and the reason in one word. */
    fun failed(fileName: String, reason: String): Map<String, String> = mapOf(
        "format" to formatOfName(fileName),
        "reason" to reasonOf(reason),
    )

    fun format(name: String, format: DocFormat): String = when (format) {
        DocFormat.TXT -> if (CsvReader.isCsv(name)) "csv" else "txt"
        else -> format.name.lowercase()
    }

    fun formatOfName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf", "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "rtf", "doc", "xls", "ppt", "txt", "csv" -> ext
            "docm" -> "docx"
            "xlsm" -> "xlsx"
            "tsv" -> "csv"
            else -> "other"
        }
    }

    fun pages(count: Int?): String = when {
        count == null || count <= 0 -> "none"
        count == 1 -> "1"
        count <= 5 -> "2-5"
        count <= 20 -> "6-20"
        count <= 100 -> "21-100"
        else -> "101+"
    }

    /** "all" when every page with text came from OCR (or none could be read), "some" for mixed files. */
    fun scan(doc: DocumentRevision): String {
        // A typed page with words read from a picture on it is still a typed page.
        val ocrPages = doc.blocks.filter { it.locator.page != null }.groupBy { it.locator.page!! }.filterValues { bs -> bs.all { it.origin == Origin.OCR } }.keys
        val typedPages = doc.blocks.filter { it.origin != Origin.OCR }.mapNotNull { it.locator.page }.toSet()
        val unread = doc.notes.skippedPages.toSet() - ocrPages
        val scanned = ocrPages + unread
        return when {
            scanned.isEmpty() -> "none"
            typedPages.isEmpty() || (typedPages - scanned).isEmpty() -> "all"
            else -> "some"
        }
    }

    fun reasonOf(reason: String): String {
        val r = reason.lowercase()
        return when {
            "password" in r -> "protected"
            "scan" in r -> "unread_scan"
            "larger than" in r || "too large" in r || "too many parts" in r -> "too_large"
            "damaged" in r || "corrupt" in r || "not a valid" in r || "no document body" in r -> "corrupt"
            "unsupported" in r || "too old" in r || "archive" in r || "old office" in r || "photos aren't" in r || "encoding" in r -> "unsupported"
            "library already has" in r || "quota" in r || "space" in r -> "limit"
            else -> "other"
        }
    }
}
