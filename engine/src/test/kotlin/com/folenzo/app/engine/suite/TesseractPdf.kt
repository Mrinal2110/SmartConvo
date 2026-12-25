package com.folenzo.app.engine.suite

import com.folenzo.app.engine.extract.ImageTextSource
import com.folenzo.app.engine.extract.ImageWords
import com.folenzo.app.engine.extract.OcrPages
import com.folenzo.app.engine.extract.OcrWord
import com.folenzo.app.engine.extract.PdfText
import com.folenzo.app.engine.extract.PdfTextSource
import com.folenzo.app.engine.extract.PictureArea
import com.folenzo.app.engine.extract.PictureText
import com.folenzo.app.engine.extract.PictureWords
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

/**
 * Test-bench stand-in for the phone's OCR (ML Kit): pages with no text layer are rendered (pdftoppm) and read
 * with Tesseract, then fed through the same OcrPages.merge the app uses. Tesseract is not ML Kit, so scores
 * here are a guide to the engine's handling of scanned pages, not a measure of the phone's reader.
 * Used when -Dfolenzo.ocr=tesseract; needs pdftoppm and tesseract on PATH.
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
        return words(png, 72f / DPI)
    }

    /** The words Tesseract reads in an image file, with their boxes times [k]. */
    internal fun words(png: File, k: Float): List<OcrWord> {
        val tsv = run("tesseract", png.path, "-", "--psm", "3", "tsv")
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

/** Stand-in for the phone's picture reader (PageOcr.withImages): same turning, enlarging and background. */
object TesseractImage : ImageTextSource {
    private const val MAX_SIDE = 2200.0

    override fun read(image: ByteArray, quarterTurns: Int): ImageWords? {
        val raw = ImageIO.read(image.inputStream()) ?: return null
        val k = minOf(MAX_SIDE / maxOf(raw.width, raw.height), 2.0)
        val turned = quarterTurns % 2 == 1
        val w = (raw.width * k).toInt(); val h = (raw.height * k).toInt()
        val out = BufferedImage(if (turned) h else w, if (turned) w else h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.color = if (raw.colorModel.hasAlpha() && mostlyLight(raw)) Color.BLACK else Color.WHITE
        g.fillRect(0, 0, out.width, out.height)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.translate(out.width / 2.0, out.height / 2.0); g.rotate(Math.PI / 2 * quarterTurns); g.translate(-w / 2.0, -h / 2.0)
        g.drawImage(raw, 0, 0, w, h, null); g.dispose()
        val png = File.createTempFile("pic", ".png")
        try { ImageIO.write(out, "png", png); return ImageWords(out.width, out.height, TesseractPdf.words(png, 1f)) } finally { png.delete() }
    }

    private fun mostlyLight(b: BufferedImage): Boolean {
        var light = 0; var solid = 0; var clear = 0
        for (y in 0 until b.height step 3) for (x in 0 until b.width step 3) {
            val c = Color(b.getRGB(x, y), true)
            if (c.alpha < 128) clear++ else { solid++; if (c.red * 299 + c.green * 587 + c.blue * 114 > 200_000) light++ }
        }
        return clear > 0 && light * 2 > solid
    }
}
