import app.smartconvo.engine.suite.*
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate

fun main(args: Array<String>) {
    val td = File(args[0])
    val out = StringBuilder()
    // 1. main conversation suite
    val lib = ConversationSuite.libraryOf(ConversationSuite.documents.map { it to File(td, it).readBytes() })
    val eng = AnswerEngine(lib, { LocalDate.of(2026, 12, 11) })
    for (r in ConversationSuite.run(eng, ConversationSuite.parse(File(td, "questions.tsv").readText()))) out.append("main|${r.q.question}|${r.q.accepts(r.answer)}|${r.answer.replace("\n"," / ")}\n")
    // 2. dev sets: id, category, file, question, expected
    for (dir in td.listFiles()!!.filter { it.isDirectory && File(it, "questions.tsv").exists() }.sortedBy { it.name }) {
        val rows = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("==") }.map { it.split('\t') }.filter { it.size == 5 }
        if (rows.isEmpty()) continue
        val files = dir.listFiles { f -> f.extension.lowercase() in setOf("txt","pdf","docx","xlsx","csv") && f.name != "questions.tsv" }!!.sortedBy { it.name }
        val l = runCatching { ConversationSuite.libraryOf(files.map { it.name to it.readBytes() }) }.getOrNull() ?: continue
        val today = Checks.today(File(dir, "questions.tsv"), LocalDate.of(2026, 12, 20))
        val e = AnswerEngine(l, { today })
        for (r in rows) {
            val ids = l.documents.filter { it.name == r[2] }.map { it.docId }.toSet()
            e.setScope(ids.takeIf { it.isNotEmpty() }); e.newConversation()
            val rec = runCatching { e.ask(r[3]) }.getOrNull()
            val a = rec?.display ?: "EXC"
            val ok = Checks.ok(r[4], a, rec?.outcome)
            out.append("${dir.name}|${r[3]}|$ok|${a.replace("\n"," / ")}\n")
        }
    }
    File(args[1]).writeText(out.toString())
    val lines = out.lines().filter { it.isNotBlank() }
    println("REG ${lines.count { it.split('|')[2] == "true" }}/${lines.size}")
}
