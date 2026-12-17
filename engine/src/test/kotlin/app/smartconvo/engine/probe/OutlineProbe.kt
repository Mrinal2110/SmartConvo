package app.smartconvo.engine.probe

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.structure.Outline
import app.smartconvo.engine.structure.StructureQuestions
import app.smartconvo.engine.suite.JvmPdfGlyphs
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

class OutlineProbe {
    @Test fun probe() {
        val path = System.getProperty("smartconvo.debugPdf")?.takeIf { it.isNotBlank() }
        assumeTrue(path != null)
        val f = File(path!!)
        val l = Library("p", InMemoryStore())
        l.add(Importer.extract(f.name, f.readBytes(), JvmPdfGlyphs))
        val d = l.documents.first()
        val o = Outline.of(d)
        val sb = StringBuilder("word=${o.numberWord}\n")
        for (p in o.parts) sb.append("${p.number} | ${p.title} | L${p.level} | ${p.body} | ${p.pages}\n")
        val sq = StructureQuestions()
        for (q in (System.getProperty("smartconvo.probeQ") ?: "").split(";").filter { it.isNotBlank() }) sb.append("Q $q => ${sq.answer(q, l.documents)?.display}\n")
        File("/tmp/outline.txt").writeText(sb.toString())
    }
}
