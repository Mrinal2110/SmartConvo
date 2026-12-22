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
    /** 1-based scanned pages the reader could not read (handwriting or an unsupported script). */
    val unreadScanPages: List<Int> = emptyList(),
    /** Amounts, dates and IDs the reader was not sure of; answers using them say so. */
    val unclearWords: List<String> = emptyList(),
    /** 1-based OCR page to the reader's mean word confidence on it (0..1). */
    val ocrConfidence: Map<Int, Float> = emptyMap(),
    /** Words read in pictures on pages that also have typed text; null when no picture has been looked at yet. */
    val pictures: List<PictureWords>? = null,
)

fun interface PdfTextSource {
    /** Throws [ImportException] for encrypted or damaged files. */
    fun read(bytes: ByteArray): PdfText
}

/** Identifies the format and extracts text locally. */
object Importer {
    /**
     * Blocks on scanned pages say they came from OCR, with the page's mean confidence; a block holding a
     * word the reader was unsure of gets that word's low confidence instead, so answers can say so.
     */
    internal fun markOcr(doc: ExtractedDocument, text: PdfText): ExtractedDocument {
        if (text.ocrPages.isEmpty()) return doc
        val pages = text.ocrPages.toSet()
        return doc.copy(blocks = doc.blocks.map { b ->
            val page = b.locator.page
            if (page == null || page !in pages) b else {
                val unsure = text.unclearWords.any { it.isNotBlank() && it in b.text }
                b.copy(origin = app.smartconvo.engine.Origin.OCR, confidence = if (unsure) OcrPages.UNCLEAR / 2 else text.ocrConfidence[page])
            }
        })
    }

    const val UNREAD_SCAN = "This looks like a scan I can't read yet. I read printed English; handwriting and other scripts aren't supported yet."

    /** [images] reads pictures inside Word and PowerPoint files; without it, `notes.picturePages` says there are some to read. */
    fun extract(fileName: String, bytes: ByteArray, pdf: PdfTextSource?, images: ImageTextSource? = null): ExtractedDocument {
        if (bytes.isEmpty()) throw ImportException("The file is empty.")
        return when (FormatDetector.detect(bytes, fileName)) {
            DocFormat.RTF -> RtfReader.extract(fileName, bytes)
            DocFormat.DOC, DocFormat.XLS, DocFormat.PPT -> LegacyOffice.extract(fileName, bytes)
            DocFormat.TXT -> if (CsvReader.isCsv(fileName)) CsvReader.extract(fileName, bytes) else TxtExtractor.extract(fileName, bytes)
            DocFormat.DOCX -> DocxExtractor.extract(fileName, bytes, images)
            DocFormat.XLSX, DocFormat.PPTX, DocFormat.ODT, DocFormat.ODS, DocFormat.ODP, DocFormat.EPUB -> OfficeReaders.extract(fileName, bytes, FormatDetector.detect(bytes, fileName), images)
            DocFormat.PDF -> {
                val source = pdf ?: throw ImportException("PDF support is not available in this build.")
                val text = app.smartconvo.engine.layout.PrivateCodes.plain(source.read(bytes))
                val glyphs = text.glyphs
                val doc = try { when {
                    glyphs == null -> PdfPages.build(fileName, text.pages, text.uncertainOrderPages)
                    // Plain text set as a PDF (one size, one column, no forms or tables): read it line by line,
                    // as the layout reader would only merge its lines into long paragraphs.
                    app.smartconvo.engine.layout.DocumentLayout.isPlain(glyphs) ->
                        PdfPages.build(fileName, glyphs.map { pg -> app.smartconvo.engine.layout.Words.lines(pg).joinToString("\n") { it.text } }, emptyList())
                    else -> PdfPages.fromLayout(fileName, glyphs)
                } } catch (e: ImportException) {
                    // Say why honestly when the only pages are scans we could not read.
                    if (text.unreadScanPages.isNotEmpty()) throw ImportException(UNREAD_SCAN) else throw e
                }
                val notes = buildList {
                    if (text.ocrPages.isNotEmpty()) add("Read from a scan: page ${text.ocrPages.joinToString(", ")}")
                    if (text.unreadScanPages.isNotEmpty()) add("Couldn't read the scan on page ${text.unreadScanPages.joinToString(", ")}. It may be handwriting or a language other than English.")
                    if (text.unclearWords.isNotEmpty()) add(OcrPages.UNCLEAR_NOTE + text.unclearWords.joinToString(", "))
                }
                val marked = PictureText.add(markOcr(doc, text), text)
                if (notes.isEmpty()) marked else marked.copy(notes = marked.notes.copy(warnings = marked.notes.warnings + notes))
            }
        }
    }
}
