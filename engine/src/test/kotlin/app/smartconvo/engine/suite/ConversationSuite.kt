package app.smartconvo.engine.suite

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper

/** One line of testdata/questions.tsv. */
data class SuiteQuestion(val conversation: String, val category: String, val question: String, val expect: String) {
    /** "a && b || c": any alternative whose parts all appear in the answer. */
    fun accepts(answer: String): Boolean =
        expect.split("||").any { alt -> alt.split("&&").all { answer.contains(it.trim(), ignoreCase = true) } }
}

data class SuiteResult(val q: SuiteQuestion, val answer: String, val ms: Long) {
    val pass get() = q.accepts(answer)
}

object ConversationSuite {
    val documents = listOf("Mrinal-Resume.pdf", "Forest-Cafe-Pitch-Deck.pdf", "Leave-Policy.txt", "Invoice-INV-2026-0417.docx")

    fun questions(): List<SuiteQuestion> {
        var conversation = ""
        return resource("/questions.tsv").decodeToString().lines().mapNotNull { line ->
            when {
                line.isBlank() || line.startsWith("#") -> null
                line.startsWith("== ") -> { conversation = line.removePrefix("== ").trim(); null }
                else -> line.split('\t').let { SuiteQuestion(conversation, it[0], it[1], it[2]) }
            }
        }
    }

    /** Imports the sample files through the same path the app uses. */
    fun library(): Library {
        val l = Library("personal", InMemoryStore())
        for (name in documents) l.add(Importer.extract(name, resource("/$name"), JvmPdf))
        return l
    }

    fun run(engine: AnswerEngine): List<SuiteResult> {
        var conversation: String? = null
        return questions().map { q ->
            if (q.conversation != conversation) { engine.newConversation(); conversation = q.conversation }
            val t = System.nanoTime()
            val a = engine.ask(q.question).display
            SuiteResult(q, a, (System.nanoTime() - t) / 1_000_000)
        }
    }

    fun report(title: String, results: List<SuiteResult>) {
        println("SUITE $title: ${results.count { it.pass }}/${results.size} passed")
        for (r in results) {
            println("SUITE ${if (r.pass) "PASS" else "FAIL"} | ${r.q.conversation} | ${r.q.category} | ${r.q.question} | ${r.ms} ms")
            println("      ${r.answer.replace('\n', ' ')}")
        }
    }

    private fun resource(path: String): ByteArray = ConversationSuite::class.java.getResource(path)!!.readBytes()

    /** Positional text per page, as PdfBoxTextSource does on the phone. */
    private object JvmPdf : PdfTextSource {
        override fun read(bytes: ByteArray): PdfText = PDDocument.load(bytes).use { d ->
            val s = PDFTextStripper().apply { sortByPosition = true }
            PdfText((1..d.numberOfPages).map { p -> s.startPage = p; s.endPage = p; s.getText(d) })
        }
    }
}
