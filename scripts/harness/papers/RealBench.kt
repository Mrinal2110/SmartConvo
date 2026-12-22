import app.smartconvo.engine.suite.*
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.extract.*
import app.smartconvo.engine.layout.PageGlyphs
import app.smartconvo.engine.library.*
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.Callable

/** args: questions.tsv (id \t doc path \t question), out.tsv, [blocks dir]. A .words file is OCR words: page size line, then text\tl\tt\tr\tb\tconf */
fun words(f: File): PdfTextSource {
    val ls = f.readLines(); val (w, h) = ls[0].split(' ').map { it.toFloat() }
    val ws = ls.drop(1).map { it.split('\t') }.map { OcrWord(it[0], it[1].toFloat(), it[2].toFloat(), it[3].toFloat(), it[4].toFloat(), it.getOrNull(5)?.toFloat() ?: 1f) }
    return PdfTextSource { OcrPages.merge(PdfText(listOf(""), glyphs = listOf(PageGlyphs(w, h, emptyList()))), mapOf(0 to ws)) }
}
fun main(a: Array<String>) {
    val qs = File(a[0]).readLines().filter { it.isNotBlank() }.map { it.split('\t') }.groupBy { it[1] }
    val pool = Executors.newFixedThreadPool(4)
    val res = qs.map { (path, rows) -> pool.submit(Callable {
        try {
            val f = File(path); val l = Library("personal", InMemoryStore())
            val doc = if (f.extension == "words") Importer.extract(f.nameWithoutExtension + ".pdf", "%PDF-1.4".toByteArray(), words(f)) else Importer.extract(f.name, f.readBytes(), TesseractPdf)
            l.add(doc)
            a.getOrNull(2)?.let { d -> File(d, f.name + ".txt").writeText(l.documents[0].blocks.joinToString("\n") { "[${it.ordinal}] ${it.kind} p${it.locator.page} t${it.locator.table} r${it.locator.row} c${it.locator.column} | ${it.text.replace("\n", " / ")} | ${it.fields.joinToString { s -> s.label + "=>" + it.text.substring(s.start, s.end) }}" }) }
            val e = AnswerEngine(l, { LocalDate.of(2026, 12, 22) })
            rows.map { r -> e.newConversation()
                val x = runCatching { e.ask(r[2]) }
                val y = x.getOrNull()
                listOf(r[0], y?.outcome?.name ?: "EXC", e.lastRoute, (y?.display ?: x.exceptionOrNull().toString()).replace("\n", " ⏎ ").replace("\t", " ")).joinToString("\t") }
        } catch (t: Throwable) { rows.map { r -> listOf(r[0], "REFUSED", "", t.toString().take(200).replace("\n"," ")).joinToString("\t") } }
    }) }.flatMap { it.get() }
    pool.shutdown(); File(a[1]).writeText(res.joinToString("\n") + "\n")
}
