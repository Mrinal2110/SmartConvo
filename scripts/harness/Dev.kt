import app.smartconvo.engine.suite.*
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate

fun main(args: Array<String>) {
    val dir = File(args[0])
    val files = dir.listFiles { f -> f.extension.lowercase() in setOf("txt","pdf","docx","csv","xlsx") && f.name != "questions.tsv" && !f.name.endsWith(".blocks.txt") }!!.sortedBy { it.name }
    val l = ConversationSuite.libraryOf(files.map { it.name to it.readBytes() })
    for (d in l.documents) File(System.getProperty("blocks.dir", System.getProperty("java.io.tmpdir") + "/devblocks") + "/${d.name}.blocks.txt").also { it.parentFile.mkdirs() }.writeText(d.blocks.joinToString("\n") { "[${it.ordinal}] ${it.kind} p${it.locator.page} | ${it.text.replace("\n"," / ")}" })
    val today = Checks.today(File(dir, "questions.tsv"), LocalDate.of(2026, 12, 20))
    val e = AnswerEngine(l, { today })
    val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
    var pass = 0
    var cw = 0 // confident wrong: a failed answer stated as an answer, not as "not found" or a question back
    val out = StringBuilder()
    for (r in rows) {
        val ids = l.documents.filter { it.name == r[2] }.map { it.docId }.toSet()
        e.setScope(ids.takeIf { it.isNotEmpty() }); e.newConversation()
        val rec = runCatching { e.ask(r[3]) }.getOrNull()
        val a = rec?.display ?: "EXC"
        val ok = Checks.ok(r[4], a, rec?.outcome)
        if (ok) pass++ else if (rec?.outcome == app.smartconvo.engine.Outcome.ANSWERED || rec?.outcome == app.smartconvo.engine.Outcome.CALCULATED) cw++
        val confident = !ok && (rec?.outcome == app.smartconvo.engine.Outcome.ANSWERED || rec?.outcome == app.smartconvo.engine.Outcome.CALCULATED)
        out.append("${if (ok) "PASS" else "FAIL"} ${r[0]} ${r[1]} | ${r[3]} | want ${r[4]} | ${e.lastRoute} | plan ${e.lastPlan}\n    =>${if (confident) "!" else ""} ${a.replace("\n", " ⏎ ")}\n")
    }
    println("DEV $pass/${rows.size} confident-wrong $cw"); print(out)
}
