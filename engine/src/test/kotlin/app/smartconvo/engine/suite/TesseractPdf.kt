package app.smartconvo.engine.suite

import app.smartconvo.engine.extract.OcrPages
import app.smartconvo.engine.extract.OcrWord
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.extract.PictureArea
import app.smartconvo.engine.extract.PictureText
import app.smartconvo.engine.extract.PictureWords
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
        val areas = PictureText.areas(glyphs)
        if (need.isEmpty() && areas.isEmpty()) return base
        val dir = Files.createTempDirectory("ocr").toFile()
        try {
            val pdf = File(dir, "in.pdf").also { it.writeBytes(bytes) }
            val words = need.associateWith { i -> page(pdf, i, dir) }
            val scans = OcrPages.merge(base, words.filterValues { it.isNotEmpty() }, unread = words.filterValues { it.isEmpty() }.keys.toList())
            return scans.copy(pictures = areas.map { a -> PictureWords(a, picture(pdf, a, dir)) })
        } finally { dir.deleteRecursively() }
    }

    /** Only the picture's part of the page is drawn and read, as on the phone. */
    private fun picture(pdf: File, a: PictureArea, dir: File): List<OcrWord> {
        val s = DPI / 72f
        val x = (a.box.x0 * s).toInt(); val y = (a.box.y0 * s).toInt()
        val crop = arrayOf("-cropbox", "-x", "$x", "-y", "$y", "-W", "${((a.box.x1 - a.box.x0) * s).toInt()}", "-H", "${((a.box.y1 - a.box.y0) * s).toInt()}")
        return page(pdf, a.page, dir, crop).map { it.copy(left = it.left + x / s, right = it.right + x / s, top = it.top + y / s, bottom = it.bottom + y / s) }
    }

    private fun page(pdf: File, i: Int, dir: File, crop: Array<String> = emptyArray()): List<OcrWord> {
        val prefix = File(dir, "p$i").path
        run("pdftoppm", "-r", "$DPI", "-f", "${i + 1}", "-l", "${i + 1}", *crop, "-singlefile", "-png", pdf.path, prefix)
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
