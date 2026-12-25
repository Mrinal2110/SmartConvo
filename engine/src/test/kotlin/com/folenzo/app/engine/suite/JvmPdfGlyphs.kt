package com.folenzo.app.engine.suite

import com.folenzo.app.engine.extract.PdfText
import com.folenzo.app.engine.extract.PdfTextSource
import com.folenzo.app.engine.layout.Glyph
import com.folenzo.app.engine.layout.PageGlyphs
import com.folenzo.app.engine.layout.Picture
import com.folenzo.app.engine.layout.Words
import org.apache.pdfbox.contentstream.operator.Operator
import org.apache.pdfbox.contentstream.operator.text.SetTextRenderingMode
import org.apache.pdfbox.cos.COSBase
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.cos.COSObject
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition

/** Character positions per page with desktop PDFBox, the same way the app reads them with PDFBox-Android. */
object JvmPdfGlyphs : PdfTextSource {
    override fun read(bytes: ByteArray): PdfText = PDDocument.load(bytes).use { d ->
        val pages = mutableListOf<PageGlyphs>()
        val text = mutableListOf<String>()
        for (p in 1..d.numberOfPages) {
            val glyphs = mutableListOf<Glyph>()
            val pictures = mutableListOf<Picture>()
            var hidden = 0
            val crop = d.getPage(p - 1).cropBox
            val turn = d.getPage(p - 1).rotation
            val s = object : PDFTextStripper() {
                init { addOperator(SetTextRenderingMode()) }

                override fun processTextPosition(tp: TextPosition) {
                    if (graphicsState.textState.renderingMode == RenderingMode.NEITHER) hidden++
                    super.processTextPosition(tp)
                }

                override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
                    val name = operands.firstOrNull() as? COSName
                    val inline = operator.name == "BI"
                    if (inline || operator.name == "Do" && name != null && resources?.isImageXObject(name) == true) {
                        val key = if (inline) "inline-$p-${pictures.size}" else (resources.cosObject.getCOSDictionary(COSName.XOBJECT)?.getItem(name) as? COSObject)?.let { "${it.objectNumber} ${it.generationNumber}" } ?: "$p-${name!!.name}"
                        val m = graphicsState.currentTransformationMatrix
                        pictures += Picture(Picture.placed(floatArrayOf(m.scaleX, m.shearY, m.shearX, m.scaleY, m.translateX, m.translateY), crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height, turn), key)
                    }
                    super.processOperator(operator, operands)
                }

                override fun writeString(t: String?, positions: MutableList<TextPosition>) {
                    for (tp in positions) glyphs += Glyph(tp.unicode?.takeIf { it.isNotEmpty() && it != "\u0000" } ?: Words.UNKNOWN, tp.xDirAdj, tp.yDirAdj, tp.widthDirAdj, tp.fontSizeInPt, tp.font?.name ?: "")
                }
            }
            s.sortByPosition = false; s.startPage = p; s.endPage = p
            text += s.getText(d)
            pages += PageGlyphs(crop.width, crop.height, glyphs, pictures, hidden)
        }
        PdfText(text, glyphs = pages)
    }
}
