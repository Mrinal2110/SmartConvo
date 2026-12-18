package app.smartconvo.engine.eval

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate

/**
 * The accuracy check behind Bru's launch bar: on real questions over real documents, dore must cite the right
 * line at least 9 times in 10 and never be wrong (it says "not sure" instead).
 *
 * A questions file is plain text, one question per line, columns split by a tab:
 *
 *     document <TAB> question <TAB> a short phrase from the right line <TAB> page
 *
 * - document: the file's name as shown in dore (or the start of it). Empty = ask the whole library.
 * - phrase: a few words that appear on the line that answers the question, as printed. Write NOT IN DOC
 *   when the documents don't answer the question: then "not found" is the right answer.
 * - phrase starting with "=": an answer key instead of a line ("=Rs 500 after the 5th", a publisher's reply). The
 *   answer is right when it agrees with the key: the figures of one are all in the other, or, without figures,
 *   most of the longer words of the shorter one are in the other. Used by the Community check.
 * - page: optional, for PDFs and scans. When given, the cited line must be on that page.
 * - Lines starting with # are notes. A first line starting with "document" is taken as a header.
 *
 * Every answer gets one verdict:
 * - RIGHT: shown as sure and a cited line holds the phrase (on the page given), or NOT IN DOC and dore didn't answer.
 * - NOT_SURE: dore said it isn't sure, asked which one was meant, or said the document doesn't say.
 * - WRONG: shown as sure but citing another line, or answering a NOT IN DOC question.
 *
 * For every answer that isn't RIGHT it also says which step failed, so work goes where it helps:
 * - READING: the phrase isn't anywhere in the text dore read from the file (extraction or OCR missed it).
 * - FINDING: the text is there, but the search didn't bring that line up among the top passages.
 * - PICKING: the line was found, but another line was chosen (or dore held back).
 *
 * Nothing here sends anything anywhere: it runs on the documents already on the phone or computer.
 */
object AccuracyCheck {
    const val NOT_IN_DOC = "NOT IN DOC"

    /** Launch bar: at least this share RIGHT, and no WRONG at all (Bru, 18 Dec). */
    const val RIGHT_SHARE = 0.9
    const val WRONG_ALLOWED = 0

    /** How many passages the search step is judged on (the prose reader looks at the top 12). */
    const val SEARCH_DEPTH = 12

    data class Question(val line: Int, val document: String, val question: String, val expected: String, val page: Int?) {
        val notInDoc: Boolean get() = expected.equals(NOT_IN_DOC, ignoreCase = true)
        /** An answer key ("=…") rather than a phrase from the line. */
        val key: String? get() = expected.takeIf { it.startsWith("=") }?.drop(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    enum class Verdict { RIGHT, NOT_SURE, WRONG }
    enum class Stage { READING, FINDING, PICKING }

    data class Result(
        val question: Question,
        val verdict: Verdict,
        /** Null when RIGHT, or for a NOT IN DOC question. */
        val stage: Stage?,
        val answer: String,
        /** Where the answer pointed: "file, page 2: “…line…”", or empty. */
        val cited: String,
        /** Problems with the question itself (document not found), shown instead of a verdict reason. */
        val problem: String? = null,
    )

    data class Report(val results: List<Result>, val skipped: List<String>) {
        val total get() = results.size
        val right get() = results.count { it.verdict == Verdict.RIGHT }
        val notSure get() = results.count { it.verdict == Verdict.NOT_SURE }
        val wrong get() = results.count { it.verdict == Verdict.WRONG }
        val passes get() = total > 0 && right >= Math.ceil(total * RIGHT_SHARE).toInt() && wrong <= WRONG_ALLOWED
        fun stageCount(s: Stage) = results.count { it.stage == s }

        fun summary(): String =
            "$right of $total right, $notSure not sure, $wrong wrong. " +
                (if (passes) "Meets the launch bar." else "Below the launch bar (needs ${Math.ceil(total * RIGHT_SHARE).toInt()} right and $WRONG_ALLOWED wrong).")

        /** The full report as Markdown, for saving next to the documents. Holds document text: it stays on the device. */
        fun markdown(title: String = "dore accuracy check"): String = buildString {
            appendLine("# $title").appendLine()
            appendLine("**${summary()}**").appendLine()
            if (results.any { it.stage != null }) {
                appendLine("Where the misses came from: reading the file ${stageCount(Stage.READING)}, finding the line ${stageCount(Stage.FINDING)}, picking the line ${stageCount(Stage.PICKING)}.").appendLine()
            }
            if (skipped.isNotEmpty()) {
                appendLine("Lines skipped: ").appendLine()
                skipped.forEach { appendLine("- $it") }
                appendLine()
            }
            appendLine("| # | Verdict | Step | Document | Question | Expected | dore said | Cited |")
            appendLine("|---|---|---|---|---|---|---|---|")
            for ((i, r) in results.withIndex()) {
                val q = r.question
                val expected = q.expected + (q.page?.let { " (p. $it)" } ?: "")
                appendLine("| ${i + 1} | ${r.verdict.label()} | ${r.problem ?: r.stage?.label() ?: ""} | ${cell(q.document)} | ${cell(q.question)} | ${cell(expected)} | ${cell(r.answer.take(160))} | ${cell(r.cited)} |")
            }
        }

        private fun cell(s: String) = s.replace("|", "\\|").replace(Regex("\\s+"), " ").trim()
    }

    fun Verdict.label() = when (this) { Verdict.RIGHT -> "Right"; Verdict.NOT_SURE -> "Not sure"; Verdict.WRONG -> "Wrong" }
    fun Stage.label() = when (this) { Stage.READING -> "Reading the file"; Stage.FINDING -> "Finding the line"; Stage.PICKING -> "Picking the line" }

    /** Reads a questions file. Lines that can't be used are listed in the second value, with their line number. */
    fun parse(text: String): Pair<List<Question>, List<String>> {
        val out = ArrayList<Question>()
        val skipped = ArrayList<String>()
        for ((n, raw) in text.removePrefix("\uFEFF").lines().withIndex()) {
            val line = raw.trimEnd('\r')
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            val cols = line.split('\t').map { it.trim() }
            if (n == 0 && cols.first().equals("document", ignoreCase = true)) continue
            if (cols.size < 3 || cols[1].isEmpty() || cols[2].isEmpty()) {
                skipped += "Line ${n + 1}: needs document, question and phrase separated by tabs"
                continue
            }
            val page = cols.getOrNull(3)?.takeIf { it.isNotEmpty() }?.let { p -> p.removePrefix("p.").removePrefix("page").trim().toIntOrNull() }
            if (cols.getOrNull(3)?.isNotEmpty() == true && page == null) skipped += "Line ${n + 1}: page \"${cols[3]}\" is not a number, so it was ignored"
            out += Question(n + 1, cols[0], cols[1], cols[2], page)
        }
        return out to skipped
    }

    /**
     * Asks every question on its own (a fresh conversation each time, so one answer never leans on another) and
     * scores it. [onProgress] gets (done, total) after each question.
     */
    fun run(
        library: Library,
        questions: List<Question>,
        skipped: List<String> = emptyList(),
        today: () -> LocalDate = { LocalDate.now() },
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): Report {
        val engine = AnswerEngine(library, today)
        val docs = library.documents
        val results = ArrayList<Result>()
        for ((i, q) in questions.withIndex()) {
            results += score(engine, docs, q, skipped)
            onProgress(i + 1, questions.size)
        }
        return Report(results, skipped)
    }

    /** The documents a question's first column names: exact name, else name without extension, else the start of a name. */
    fun documentsFor(docs: List<DocumentRevision>, name: String): List<DocumentRevision> {
        if (name.isBlank()) return docs
        val n = name.trim().lowercase()
        docs.filter { it.name.lowercase() == n }.ifEmpty { null }?.let { return it }
        docs.filter { it.name.lowercase().substringBeforeLast('.') == n.substringBeforeLast('.') }.ifEmpty { null }?.let { return it }
        return docs.filter { it.name.lowercase().startsWith(n) }
    }

    private fun score(engine: AnswerEngine, all: List<DocumentRevision>, q: Question, notes: List<String> = emptyList()): Result {
        val docs = documentsFor(all, q.document)
        if (docs.isEmpty()) {
            // A file that dore refused (it could not be read, or the phone ran out of memory) is named in the notes with the
            // reason: say that, not just "no document named".
            val stem = q.document.trim().lowercase().let { n -> n.substringBeforeLast('.').ifEmpty { n } }
            val refused = notes.firstOrNull { it.lowercase().startsWith(stem) }
            return Result(q, Verdict.NOT_SURE, null, "", "", problem = refused ?: "No document named “${q.document}” in dore")
        }
        engine.setScope(if (q.document.isBlank()) null else docs.map { it.docId }.toSet())
        engine.newConversation()
        val a = runCatching { engine.ask(q.question) }.getOrElse { e ->
            return Result(q, Verdict.NOT_SURE, Stage.PICKING, "Error: ${e.message ?: e::class.simpleName}", "")
        }
        val shownAsSure = (a.outcome == Outcome.ANSWERED || a.outcome == Outcome.CALCULATED) && a.confidence == Confidence.SURE
        val cited = describeCitations(a)
        if (q.notInDoc) {
            return if (shownAsSure) Result(q, Verdict.WRONG, null, a.display, cited)
            else Result(q, Verdict.RIGHT, null, a.display, cited)
        }
        val key = q.key
        val phrase = squash(q.expected)
        val hit = if (key != null) agrees(a.display, key) && (q.page == null || a.citations.any { pageFits(q.page, it.locator.page) })
            else a.citations.any { c -> squash(c.blockText).contains(phrase) && pageFits(q.page, c.locator.page) }
        if (shownAsSure && hit) return Result(q, Verdict.RIGHT, null, a.display, cited)
        val verdict = if (shownAsSure) Verdict.WRONG else Verdict.NOT_SURE
        val holds: (String) -> Boolean = if (key != null) { t -> agrees(t, key) } else { t -> squash(t).contains(phrase) }
        return Result(q, verdict, stageOf(engine, docs, q, holds), a.display, cited)
    }

    /** Same rule as the cloud's learning.reply_supported: one side's figures all in the other, or shared words. */
    internal fun agrees(answer: String, key: String): Boolean {
        if (answer.isBlank() || key.isBlank()) return false
        fun figures(s: String) = Regex("\\d[\\d,]*(?:\\.\\d+)?").findAll(s).map { it.value.replace(",", "") }.toSet()
        val a = figures(answer); val k = figures(key)
        if (a.isNotEmpty() && k.isNotEmpty()) return a.containsAll(k) || k.containsAll(a)
        if (a.isNotEmpty() || k.isNotEmpty()) return false
        fun words(s: String) = Regex("[a-z]{4,}").findAll(s.lowercase()).map { it.value }.toSet()
        val wa = words(answer); val wk = words(key)
        val small = minOf(wa.size, wk.size)
        return small > 0 && wa.intersect(wk).size >= 0.6 * small
    }

    /** Which step lost the right line: it was never read, never found by the search, or found but not picked. */
    private fun stageOf(engine: AnswerEngine, docs: List<DocumentRevision>, q: Question, holds: (String) -> Boolean): Stage {
        val ids = docs.map { it.docId }.toSet()
        val holders = docs.flatMap { d -> d.blocks.filter { b -> holds(b.text) && pageFits(q.page, b.locator.page) }.map { b -> d.docId to b.ordinal } }.toSet()
        if (holders.isEmpty()) return Stage.READING
        val asked = Text.contentTokens(q.question)
        val query = (asked.flatMap { Synonyms.expand(it) } + asked).distinct()
        val found = engine.library.index.search(query, SEARCH_DEPTH) { p -> p.doc.docId in ids }
            .any { (p, _) -> (p.doc.docId to p.block.ordinal) in holders }
        return if (found) Stage.PICKING else Stage.FINDING
    }

    private fun pageFits(expected: Int?, actual: Int?) = expected == null || actual == null || expected == actual

    /** Lower case, accents and short forms as the engine reads them, every run of spaces or line breaks as one space. */
    internal fun squash(s: String): String = Text.normalize(s).replace(Regex("\\s+"), " ").trim()

    private fun describeCitations(a: AnswerRecord): String = a.citations.take(2).joinToString("; ") { c ->
        val line = c.spanText.ifBlank { c.blockText }.replace(Regex("\\s+"), " ").trim().take(100)
        "${c.label()}: “$line”"
    }
}
