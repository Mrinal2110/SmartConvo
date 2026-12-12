package app.smartconvo.engine.extract

import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.layout.PageGlyphs

/** Per-page text from a platform PDF library (PDFBox-Android on the phone). */
data class PdfText(
    val pages: List<String>,
    val uncertainOrderPages: List<Int> = emptyList(),
    /** Character positions per page; when present the layout reader is used instead of plain page text. */
    val glyphs: List<PageGlyphs>? = null,
    /** 1-based pages whose text came from OCR (scans), so answers can say so. */
    val ocrPages: List<Int> = emptyList(),
)

fun interface PdfTextSource {
    /** Throws [ImportException] for encrypted or damaged files. */
    fun read(bytes: ByteArray): PdfText
}

/** Identifies the format and extracts text locally. */
object Importer {
    fun extract(fileName: String, bytes: ByteArray, pdf: PdfTextSource?): ExtractedDocument {
        if (bytes.isEmpty()) throw ImportException("The file is empty.")
        if (bytes.size > Limits.MAX_FILE_BYTES) throw ImportException("The file is larger than 50 MB and cannot be imported.")
        return when (FormatDetector.detect(bytes, fileName)) {
            DocFormat.TXT -> TxtExtractor.extract(fileName, bytes)
            DocFormat.DOCX -> DocxExtractor.extract(fileName, bytes)
            DocFormat.XLSX, DocFormat.PPTX, DocFormat.ODT, DocFormat.ODS, DocFormat.ODP, DocFormat.EPUB -> OfficeReaders.extract(fileName, bytes, FormatDetector.detect(bytes, fileName))
            DocFormat.PDF -> {
                val source = pdf ?: throw ImportException("PDF support is not available in this build.")
                val text = source.read(bytes)
                val glyphs = text.glyphs
                val doc = when {
                    glyphs == null -> PdfPages.build(fileName, text.pages, text.uncertainOrderPages)
                    // Plain text set as a PDF (one size, one column, no forms or tables): read it line by line,
                    // as the layout reader would only merge its lines into long paragraphs.
                    app.smartconvo.engine.layout.DocumentLayout.isPlain(glyphs) ->
                        PdfPages.build(fileName, glyphs.map { pg -> app.smartconvo.engine.layout.Words.lines(pg).joinToString("\n") { it.text } }, emptyList())
                    else -> PdfPages.fromLayout(fileName, glyphs)
                }
                if (text.ocrPages.isEmpty()) doc
                else doc.copy(notes = doc.notes.copy(warnings = doc.notes.warnings + "Read from a scan: page ${text.ocrPages.joinToString(", ")}"))
            }
        }
    }
}
