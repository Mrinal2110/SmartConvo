import app.smartconvo.engine.suite.*
import app.smartconvo.engine.extract.*
import app.smartconvo.engine.library.*
import app.smartconvo.engine.structure.*
import java.io.File
fun main(a: Array<String>) {
    val f = File(a[0]); val l = Library("personal", InMemoryStore())
    l.add(if (f.extension == "words") Importer.extract(f.nameWithoutExtension + ".pdf", "%PDF-1.4".toByteArray(), words(f)) else Importer.extract(f.name, f.readBytes(), TesseractPdf))
    val d = l.documents[0]; val p = PaperFacts.of(d)
    if (a.contains("-p")) { p.pairs.forEach { println("PAIR ${it.near} listed=${it.line.listed} [${it.label}] => [${it.value}]") } }
    if (a.contains("-l")) p.lines.forEach { println("LINE ${it.index} ${it.block.kind} [${it.text}]") }
    if (a.contains("-d")) p.dates.forEach { println("DATE ${it.date} ${it.near} listed=${it.line.listed} end=${it.rangeEnd} label=[${it.label}] lead=[${it.lead}] line=${it.line.index}") }
    for (q in a.drop(1).filter { !it.startsWith("-") }) { println("  late: ${Papers.labelledAnswer(q, l.documents)?.display}"); println("Q $q\n  direct: ${Papers.answer(q, l.documents)?.let { it.outcome.name + " " + it.display }}"); val e = app.smartconvo.engine.qa.AnswerEngine(l, { java.time.LocalDate.of(2026,12,22) }); val r = e.ask(q); println("  engine: ${e.lastRoute} ${r.outcome} ${r.display}\n   ${r.checks}") }
}
