package app.smartconvo.engine.suite

import app.smartconvo.engine.extract.OcrPages
import app.smartconvo.engine.extract.OcrWord
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import java.io.File
import java.nio.file.Files

/**
 * Test-bench stand-in for the phone's OCR (ML Kit): pages with no text layer are rendered (pdftoppm) and read
 * with Tesseract, then fed through the same OcrPages.merge the app uses. Tesseract is not ML Kit, so scores
 * here are a guide to the engine's handling of scanned pages, not a measure of the phone's reader.
 * Used when -Dsmartconvo.ocr=tesseract; needs pdftoppm and tesseract on PATH.
 */
object TesseractPdf : PdfTextSource {
    private const val DPI = 200

    override fun read(bytes: ByteArray): PdfText {
        val base = JvmPdfGlyphs.read(bytes)
        val glyphs = base.glyphs ?: return base
        val need = glyphs.indices.filter { OcrPages.needsOcr(glyphs[it]) }
        if (need.isEmpty()) return base
        val dir = Files.createTempDirectory("ocr").toFile()
        try {
            val pdf = File(dir, "in.pdf").also { it.writeBytes(bytes) }
            val words = need.associateWith { i -> page(pdf, i, dir) }
            return OcrPages.merge(base, words.filterValues { it.isNotEmpty() }, unread = words.filterValues { it.isEmpty() }.keys.toList())
        } finally { dir.deleteRecursively() }
    }

    private fun page(pdf: File, i: Int, dir: File): List<OcrWord> {
        val prefix = File(dir, "p$i").path
        run("pdftoppm", "-r", "$DPI", "-f", "${i + 1}", "-l", "${i + 1}", "-singlefile", "-png", pdf.path, prefix)
        val png = File("$prefix.png").takeIf { it.exists() } ?: return emptyList()
        val tsv = run("tesseract", png.path, "-", "--psm", "3", "tsv")
        val k = 72f / DPI
        return tsv.lineSequence().drop(1).mapNotNull { line ->
            val c = line.split('\t')
            if (c.size < 12 || c[0] != "5" || c[11].isBlank()) return@mapNotNull null
            val (l, t, w, h) = (6..9).map { c[it].toFloat() }
            OcrWord(c[11], l * k, t * k, (l + w) * k, (t + h) * k, (c[10].toFloatOrNull() ?: 0f).coerceIn(0f, 100f) / 100f)
        }.toList()
    }

    private fun run(vararg cmd: String): String {
        val p = ProcessBuilder(*cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out
    }
}
