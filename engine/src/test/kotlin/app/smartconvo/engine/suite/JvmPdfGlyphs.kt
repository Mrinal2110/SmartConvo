package app.smartconvo.engine.suite

import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.layout.Glyph
import app.smartconvo.engine.layout.PageGlyphs
import app.smartconvo.engine.layout.Words
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition

/** Character positions per page with desktop PDFBox, the same way the app reads them with PDFBox-Android. */
object JvmPdfGlyphs : PdfTextSource {
    override fun read(bytes: ByteArray): PdfText = PDDocument.load(bytes).use { d ->
        val pages = mutableListOf<PageGlyphs>()
        val text = mutableListOf<String>()
        for (p in 1..d.numberOfPages) {
            val glyphs = mutableListOf<Glyph>()
            val s = object : PDFTextStripper() {
                override fun writeString(t: String?, positions: MutableList<TextPosition>) {
                    for (tp in positions) glyphs += Glyph(tp.unicode?.takeIf { it.isNotEmpty() && it != "\u0000" } ?: Words.UNKNOWN, tp.xDirAdj, tp.yDirAdj, tp.widthDirAdj, tp.fontSizeInPt, tp.font?.name ?: "")
                }
            }
            s.sortByPosition = false; s.startPage = p; s.endPage = p
            text += s.getText(d)
            val box = d.getPage(p - 1).cropBox
            pages += PageGlyphs(box.width, box.height, glyphs)
        }
        PdfText(text, glyphs = pages)
    }
}
