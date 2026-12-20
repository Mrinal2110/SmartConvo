import app.smartconvo.engine.suite.*
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate

fun main(args: Array<String>) {
    val dir = File(args[0])
    val files = dir.listFiles { f -> f.extension.lowercase() in setOf("txt","pdf","docx","csv","xlsx") && f.name != "questions.tsv" && !f.name.endsWith(".blocks.txt") }!!.sortedBy { it.name }
    val l = ConversationSuite.libraryOf(files.map { it.name to it.readBytes() })
    for (d in l.documents) File(System.getProperty("blocks.dir", System.getProperty("java.io.tmpdir") + "/devblocks") + "/${d.name}.blocks.txt").also { it.parentFile.mkdirs() }.writeText(d.blocks.joinToString("\n") { "[${it.ordinal}] ${it.kind} p${it.locator.page} | ${it.text.replace("\n"," / ")}" })
    val e = AnswerEngine(l, { LocalDate.of(2026, 12, 20) })
    val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
    var pass = 0
    val out = StringBuilder()
    for (r in rows) {
        val ids = l.documents.filter { it.name == r[2] }.map { it.docId }.toSet()
        e.setScope(ids.takeIf { it.isNotEmpty() }); e.newConversation()
        val rec = runCatching { e.ask(r[3]) }.getOrNull()
        val a = rec?.display ?: "EXC"
        val answered = rec != null && (rec.outcome == app.smartconvo.engine.Outcome.ANSWERED || rec.outcome == app.smartconvo.engine.Outcome.CALCULATED)
        val ok = if (r[4] == "-") !answered else if (r[4].startsWith("!")) answered && !a.contains(r[4].drop(1), true) else r[4].split("||").any { alt -> alt.split("&&").all { a.contains(it.trim(), true) } }
        if (ok) pass++
        out.append("${if (ok) "PASS" else "FAIL"} ${r[0]} ${r[1]} | ${r[3]} | want ${r[4]} | ${e.lastRoute}\n    => ${a.replace("\n", " ⏎ ")}\n")
    }
    println("DEV $pass/${rows.size}"); print(out)
}
