package app.smartconvo.engine.suite

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper

/**
 * One line of testdata/questions.tsv. [scope] lists the file names a conversation is limited to
 * ("== Name @ a.txt, b.docx", like asking inside a folder); empty means all documents.
 */
data class SuiteQuestion(
    val conversation: String, val category: String, val question: String, val expect: String,
    val scope: List<String> = emptyList(),
) {
    /** "a && b || c": any alternative whose parts all appear in the answer. */
    fun accepts(answer: String): Boolean =
        expect.split("||").any { alt -> alt.split("&&").all { answer.contains(it.trim(), ignoreCase = true) } }
}

data class SuiteResult(val q: SuiteQuestion, val answer: String, val ms: Long, val route: String = "", val computed: Boolean = false) {
    val conversational get() = ConversationSuite.soundsConversational(answer) && !ConversationSuite.repeatsItself(answer)
    val clean get() = AnswerChecks.clutter(q.question, answer).isEmpty()
    val pass get() = q.accepts(answer) && conversational && clean
}

object ConversationSuite {
    val documents = listOf("Arvind-Resume.pdf", "Forest-Cafe-Pitch-Deck.pdf", "Leave-Policy.txt", "Invoice-INV-2026-0417.docx")

    /**
     * Answers open with the answer, like a colleague would: never with a file name or "According to …",
     * "This file says …". A file name may appear only where documents disagree and the user must choose.
     */
    fun soundsConversational(answer: String): Boolean {
        val a = answer.trim()
        if (OPENERS.containsMatchIn(a)) return false
        return documents.none { a.contains(it, ignoreCase = true) || a.startsWith(it.substringBeforeLast('.'), ignoreCase = true) }
    }

    /** True when the reply says the same thing twice (an answer, then a quote with the same words). */
    fun repeatsItself(answer: String): Boolean {
        val parts = answer.split(Regex("[.!?\n•;“”\"]+")).map { p -> p.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim() }
            .filter { it.split(' ').size >= 3 }
        return parts.indices.any { i -> parts.indices.any { j -> i != j && parts[j].contains(parts[i]) } }
    }

    private val OPENERS = Regex("^(according to|from |as per|this (file|document|pdf)|the (file|document|pdf)|in the (file|document))", RegexOption.IGNORE_CASE)

    fun questions(): List<SuiteQuestion> = parse(resource("/questions.tsv").decodeToString())

    /** Parses the questions.tsv format (also used for private document sets, see RealDocumentsTest). */
    fun parse(tsv: String): List<SuiteQuestion> {
        var conversation = ""
        var scope = emptyList<String>()
        return tsv.lines().mapNotNull { line ->
            when {
                line.isBlank() || line.startsWith("#") -> null
                line.startsWith("== ") -> {
                    val head = line.removePrefix("== ")
                    conversation = head.substringBefore('@').trim()
                    scope = head.substringAfter('@', "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    null
                }
                else -> line.split('\t').let { SuiteQuestion(conversation, it[0], it[1], it[2], scope) }
            }
        }
    }

    /** Imports the sample files through the same path the app uses. */
    fun library(): Library = libraryOf(documents.map { it to resource("/$it") })

    /**
     * [layout] reads PDFs from glyph positions (the new layout reader). The sample suite stays on plain text
     * until the index uses the new blocks; real-document runs use the layout reader.
     */
    fun libraryOf(files: List<Pair<String, ByteArray>>, layout: Boolean = System.getProperty("smartconvo.layout") != "off"): Library {
        val l = Library("personal", InMemoryStore())
        // A refused file must say why, not vanish: the accuracy check then reported
        // "No document named …" for it.
        for ((name, bytes) in files) (l.add(Importer.extract(name, bytes, if (System.getProperty("smartconvo.ocr") == "tesseract") TesseractPdf else if (layout) JvmPdfGlyphs else JvmPdf)) as? CommitResult.Rejected)
            ?.let { throw IllegalStateException(it.reason) }
        return l
    }

    fun run(engine: AnswerEngine, questions: List<SuiteQuestion> = questions()): List<SuiteResult> {
        var conversation: String? = null
        return questions.map { q ->
            if (q.conversation != conversation) {
                val ids = engine.library.documents.filter { it.name in q.scope }.map { it.docId }.toSet()
                engine.setScope(ids.takeIf { q.scope.isNotEmpty() })
                engine.newConversation()
                conversation = q.conversation
            }
            val t = System.nanoTime()
            val rec = engine.ask(q.question)
            val computed = rec.outcome == app.smartconvo.engine.Outcome.CALCULATED || rec.calculation.isNotEmpty()
            SuiteResult(q, rec.display, (System.nanoTime() - t) / 1_000_000, engine.lastRoute, computed)
        }
    }

    fun report(title: String, results: List<SuiteResult>) {
        println("SUITE $title: ${results.count { it.pass }}/${results.size} passed")
        for (r in results) {
            println("SUITE ${if (r.pass) "PASS" else "FAIL"} | ${r.q.conversation} | ${r.q.category} | ${r.q.question} | ${r.ms} ms | R: ${r.route}")
            println("      ${r.answer.replace('\n', ' ')}")
        }
    }

    private fun resource(path: String): ByteArray = ConversationSuite::class.java.getResource(path)!!.readBytes()

    /** Positional text per page, as PdfBoxTextSource does on the phone. */
    object JvmPdf : PdfTextSource {
        override fun read(bytes: ByteArray): PdfText = PDDocument.load(bytes).use { d ->
            val s = PDFTextStripper().apply { sortByPosition = true }
            PdfText((1..d.numberOfPages).map { p -> s.startPage = p; s.endPage = p; s.getText(d) })
        }
    }
}
