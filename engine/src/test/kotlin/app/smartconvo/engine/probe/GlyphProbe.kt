package app.smartconvo.engine.probe

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

class GlyphProbe {
    @Test fun probe() {
        val path = System.getProperty("smartconvo.debugPdf")?.takeIf { it.isNotBlank() }
        assumeTrue(path != null)
        val sb = StringBuilder()
        PDDocument.load(File(path!!)).use { d ->
            val s = object : PDFTextStripper() {
                override fun writeString(t: String?, positions: MutableList<TextPosition>) {
                    val txt = positions.joinToString("") { it.unicode ?: "?" }
                    if (txt.contains("Par") || txt.contains("11") || txt.contains("Penetra")) {
                        sb.append(positions.joinToString(" ") { tp -> "'${tp.unicode?.map { "%04x".format(it.code) }}' c=${tp.characterCodes.toList()} y=%.1f s=%.1f w=%.1f f=${tp.font?.name}".format(tp.yDirAdj, tp.fontSizeInPt, tp.widthDirAdj) }).append("\n---\n")
                    }
                }
            }
            s.startPage = 1; s.endPage = 1
            s.getText(d)
        }
        File("/tmp/glyphprobe.txt").writeText(sb.toString())
    }
}
