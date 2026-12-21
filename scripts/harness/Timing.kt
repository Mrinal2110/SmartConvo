import app.smartconvo.engine.suite.*
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate
/** Upload time, background preparation and time per question. Usage: java -cp <same as quick.sh> TimingKt "file.csv::question 1|question 2" ... */
fun main(a: Array<String>) {
    for (spec in a) { val (path, qs) = spec.split("::"); val f = File(path); val bytes = f.readBytes()
        val t0 = System.nanoTime(); val l = ConversationSuite.libraryOf(listOf(f.name to bytes)); val t1 = System.nanoTime()
        val e = AnswerEngine(l, { LocalDate.of(2026, 12, 21) })
        val t2 = System.nanoTime(); e.prepare(); val t3 = System.nanoTime()
        println("${f.name} ${bytes.size/1024}KB blocks=${l.documents.sumOf{it.blocks.size}} UPLOAD ${(t1-t0)/1000000} ms, PREPARE ${(t3-t2)/1000000} ms")
        for (q in qs.split("|")) { e.newConversation(); val s = System.nanoTime(); e.ask(q); println("   ${(System.nanoTime()-s)/1000000} ms  [${e.lastRoute}] $q") } }
}
