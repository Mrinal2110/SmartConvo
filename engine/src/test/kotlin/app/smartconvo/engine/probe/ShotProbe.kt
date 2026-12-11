package app.smartconvo.engine.probe

import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.ModelFixture
import app.smartconvo.engine.semantic.QaFixture
import app.smartconvo.engine.semantic.SemanticIndex
import java.time.LocalDate
import kotlin.test.Test

/** Probe: -Psmartconvo.probeQ="deck|q1;q2" prints answers and routes for the screenshot fixtures (models on). */
class ShotProbe {
    @Test fun probe() {
        val spec = System.getProperty("smartconvo.probeQ").orEmpty()
        if (!spec.startsWith("deck|") && !spec.startsWith("resume|")) return
        val (dir, qs) = spec.split("|", limit = 2)
        val pages = if (dir == "deck") 17 else 3
        val l = Library("personal", InMemoryStore())
        l.add(PdfPages.build("$dir.pdf", (1..pages).map { javaClass.getResource("/$dir/page$it.txt")!!.readText() }))
        val sem = SemanticIndex(ModelFixture.require()).also { it.index(l.index) }
        val e = AnswerEngine(l, { LocalDate.of(2026, 12, 6) }, semantic = sem, qa = QaFixture.require())
        for (q in qs.split(";")) println("PROBE $q -> ${e.ask(q).display.replace('\n', ' ')} | R: ${e.lastRoute}")
    }
}
