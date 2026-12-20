import app.smartconvo.engine.suite.*
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate

fun main(args: Array<String>) {
    val dir = File(args[0])
    val files = dir.listFiles { f -> f.extension == "pdf" }!!.sortedBy { it.name }
    val lib = ConversationSuite.libraryOf(emptyList())
    for (f in files) {
        val r = runCatching { lib.add(app.smartconvo.engine.extract.Importer.extract(f.name, f.readBytes(), JvmPdfGlyphs)) }
        val res = r.getOrNull()
        if (r.isFailure || res is app.smartconvo.engine.library.CommitResult.Rejected) println("REJECT ${f.name}: ${r.exceptionOrNull()?.message ?: (res as app.smartconvo.engine.library.CommitResult.Rejected).reason}")
    }
    for (d in lib.documents) {
        File(dir, "${d.name}.blocks.txt").writeText(d.blocks.joinToString("\n") { "[${it.ordinal}] ${it.kind} p${it.locator.page} | ${it.text.replace("\n"," / ")}" })
        println("DOC ${d.name} type=${app.smartconvo.engine.structure.DocMap.type(d)} blocks=${d.blocks.size}")
    }
    val engine = AnswerEngine(lib, { LocalDate.of(2026, 12, 20) })
    val qs = ConversationSuite.parse(File(dir, args.getOrElse(1) { "questions.tsv" }).readText())
    val res = ConversationSuite.run(engine, qs)
    println("PASS ${res.count { it.q.accepts(it.answer) }}/${res.size}")
    for (r in res) println("${if (r.q.accepts(r.answer)) "PASS" else "FAIL"} | ${r.q.conversation} | ${r.q.category} | ${r.q.question} | want: ${r.q.expect} | route: ${r.route}\n    => ${r.answer.replace("\n", " ⏎ ")}")
}

