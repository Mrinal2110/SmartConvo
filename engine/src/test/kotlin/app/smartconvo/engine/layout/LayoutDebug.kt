package app.smartconvo.engine.layout

import app.smartconvo.engine.suite.JvmPdfGlyphs
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

/** Prints lines, chunks and regions of one PDF page: -Psmartconvo.debugPdf=/path.pdf -Psmartconvo.debugPage=1 */
class LayoutDebug {
    @Test fun dump() {
        val path = System.getProperty("smartconvo.debugPdf")?.takeIf { it.isNotBlank() }
        assumeTrue(path != null)
        val page = System.getProperty("smartconvo.debugPage")?.toIntOrNull() ?: 1
        val all = JvmPdfGlyphs.read(File(path!!).readBytes()).glyphs!!
        val r = DocumentLayout.read(all)
        val sb0 = StringBuilder()
        for (b in r.blocks.filter { it.locator.page == page }) sb0.append("[${b.ordinal}] ${b.kind} ${b.locator.describe()} ${b.header ?: ""} ${b.role ?: ""} ${b.section ?: ""}| ${b.text.replace('\n', '/')}" + (if (b.fields.isNotEmpty()) "  FIELDS=" + b.fields.joinToString { "<" + it.label + "> = " + b.text.substring(it.start, it.end) } else "") + "\n")
        File(System.getProperty("java.io.tmpdir"), "layout-blocks.txt").writeText(sb0.toString())
        val g = all[page - 1]
        val lines = Words.lines(g)
        val sb = StringBuilder("TYPED " + DocumentLayout.typedFonts(all.map { Words.lines(it) }) + "\n")
        for (l in lines) sb.append("y=%.1f s=%.1f | ".format(l.y, l.size)).append(l.chunks.joinToString(" || ") { c -> "[%.0f-%.0f] ".format(c.first().x0, c.last().x1) + c.joinToString(" ") { it.text } }).append('\n')
        for (r in Regions.of(lines)) sb.append(when (r) {
            is Region.Text -> "TEXT ${r.lines.size} lines: ${r.lines.first().text.take(60)}"
            is Region.Table -> "TABLE cols=${r.columns.map { "%.0f-%.0f".format(it.start, it.endInclusive) }} header=${r.header} rows=${r.rows.size}"
            is Region.Grid -> "GRID ${r.pairs.map { it.first.text + "=" + it.second.text }}"
        }).append('\n')
        for (gl in g.glyphs.filter { it.font.contains("Courier") }.take(10)) sb.append("G '${gl.text}' x=%.1f w=%.1f y=%.1f s=%.1f f=${gl.font}\n".format(gl.x, gl.w, gl.y, gl.size))
        for (l in lines.filter { it.words.any { w -> w.font.contains("Courier") } }.take(5)) sb.append("W " + l.words.joinToString(" | ") { "${it.text}@%.1f-%.1f".format(it.x0, it.x1) } + "\n")
        File(System.getProperty("java.io.tmpdir"), "layout-debug.txt").writeText(sb.toString())
    }
}
