package app.smartconvo.engine.probe

import app.smartconvo.engine.layout.Region
import app.smartconvo.engine.layout.Regions
import app.smartconvo.engine.layout.Words
import app.smartconvo.engine.suite.JvmPdfGlyphs
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

/** Dumps lines (with word chunks and positions) and regions of one page: -Psmartconvo.debugPdf=… -Psmartconvo.probeQ=<page> */
class LinesProbe {
    @Test fun probe() {
        val path = System.getProperty("smartconvo.debugPdf")?.takeIf { it.isNotBlank() }
        assumeTrue(path != null)
        val page = System.getProperty("smartconvo.probeQ")?.toIntOrNull() ?: 1
        val pg = JvmPdfGlyphs.read(File(path!!).readBytes()).glyphs!![page - 1]
        val sb = StringBuilder("page ${pg.width}x${pg.height}\n")
        val lines = Words.lines(pg)
        for (l in lines) sb.append("y=%.1f s=%.1f ".format(l.y, l.size) + l.chunks.joinToString(" || ") { c -> "[%.0f-%.0f] ".format(c.first().x0, c.last().x1) + c.joinToString(" ") { it.text } } + "\n")
        sb.append("--- regions\n")
        for (r in Regions.of(lines)) sb.append(when (r) {
            is Region.Text -> "TEXT ${r.lines.size} lines: " + r.lines.joinToString(" / ") { it.text }.take(300)
            is Region.Table -> "TABLE cols=${r.columns.size} rows=${r.rows.size} header=${r.header}"
            is Region.Grid -> "GRID ${r.pairs.size}"
        }).append('\n')
        File("/tmp/lines.txt").writeText(sb.toString())
    }
}
