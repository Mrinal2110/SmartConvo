package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.LocalDate
import kotlin.test.Test

/**
 * Private documents a tester imported on a real phone (bank statements, leases…) never go into the
 * repository. Put them in a folder with a questions.tsv and run:
 *   ./gradlew :engine:test --tests '*RealDocumentsTest*' -Psmartconvo.realdocs=/path/to/folder -Psmartconvo.showTestOutput
 * Each document's extracted blocks are written next to it as <name>.blocks.txt for debugging.
 * This test only reports; committed regressions live in questions.tsv with made-up look-alike documents.
 */
class RealDocumentsTest {
    @Test fun `private documents`() {
        val dir = System.getProperty("smartconvo.realdocs.dir")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue(dir != null && File(dir, "questions.tsv").exists(), "no private document folder given")
        val files = dir!!.listFiles { f -> f.extension.lowercase() in setOf("pdf", "docx", "txt") && !f.name.endsWith(".blocks.txt") && !f.name.endsWith(".tables.txt") && !f.name.endsWith("check-report.md") }!!.sortedBy { it.name }
        val loaded = files.mapNotNull { f ->
            runCatching { f.name to f.readBytes() }.getOrNull()
        }
        val library = ConversationSuite.libraryOf(loaded.filter { (name, bytes) ->
            runCatching { ConversationSuite.libraryOf(listOf(name to bytes)) }.onFailure { println("IMPORT FAIL $name: ${it.message}") }.isSuccess
        })
        for (d in library.documents) File(dir, "${d.name}.blocks.txt").writeText(
            d.blocks.joinToString("\n") { "[${it.ordinal}] ${it.kind} ${it.locator.describe()} | ${it.text}" }
        )
        for (d in library.documents) File(dir, "${d.name}.tables.txt").writeText(
            app.smartconvo.engine.table.Tables.of(d).joinToString("\n\n") { t ->
                "TABLE ${t.number + 1} p${t.firstPage} title=${t.title} cols=${t.columns}\n" +
                    t.rows.joinToString("\n") { r -> "  ${r.number} [${r.group ?: ""}] " + r.cells.joinToString(" | ") { it?.text?.lines()?.first() ?: "" } } +
                    t.totals.joinToString("") { r -> "\n  TOTAL " + r.cells.joinToString(" | ") { it?.text?.lines()?.first() ?: "" } }
            }
        )
        val today = { LocalDate.of(2026, 12, 11) }
        val engine = AnswerEngine(library, today)
        val results = ConversationSuite.run(engine, ConversationSuite.parse(File(dir, "questions.tsv").readText()))
        ConversationSuite.report("private documents", results)
        File(dir, "check-report.md").writeText(checkReport(files, library, results))
    }

    /**
     * The launch-bar check on private documents: put accuracy.tsv (see AccuracyCheck for the columns) in the folder
     * with the documents and run
     *   ./gradlew :engine:test --tests '*RealDocumentsTest*' -Psmartconvo.realdocs=/path/to/folder -Psmartconvo.showTestOutput
     * Writes accuracy-report.md next to them. Scans need the phone's OCR: check those with Settings > Accuracy check.
     */
    @Test fun `accuracy check`() {
        val dir = System.getProperty("smartconvo.realdocs.dir")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue(dir != null && File(dir, "accuracy.tsv").exists(), "no accuracy.tsv in a private document folder")
        val readable = setOf("pdf", "docx", "docm", "xlsx", "xlsm", "pptx", "doc", "xls", "ppt", "rtf", "txt", "csv", "tsv", "odt", "ods", "odp", "epub")
        val files = dir!!.listFiles { f -> f.extension.lowercase() in readable && f.name != "accuracy.tsv" && !f.name.endsWith(".blocks.txt") && !f.name.endsWith(".tables.txt") }!!.sortedBy { it.name }
        val failed = ArrayList<String>()
        // One library, file by file: a file over 50 MB, or over the text allowance left, is noted with its reason.
        val library = ConversationSuite.libraryOf(emptyList())
        for (f in files) runCatching {
            val r = library.add(app.smartconvo.engine.extract.Importer.extract(f.name, f.readBytes(), if (System.getProperty("smartconvo.layout") != "off") JvmPdfGlyphs else ConversationSuite.JvmPdf))
            if (r is app.smartconvo.engine.library.CommitResult.Rejected) error(r.reason)
        }.onFailure { failed += "${f.name} could not be imported: ${it.message}" }
        val (questions, skipped) = app.smartconvo.engine.eval.AccuracyCheck.parse(File(dir, "accuracy.tsv").readText())
        val report = app.smartconvo.engine.eval.AccuracyCheck.run(library, questions, failed + skipped, { LocalDate.now() })
        File(dir, "accuracy-report.md").writeText(report.markdown())
        println("ACCURACY " + report.summary())
    }

    /**
     * One report per folder: each page's text and pictures, what the layout reader found on it, and every
     * question with its answer and PASS/FAIL. Written to check-report.md next to the documents.
     */
    private fun checkReport(files: List<File>, library: app.smartconvo.engine.library.Library, results: List<SuiteResult>): String = buildString {
        appendLine("# Document check").appendLine()
        val passed = results.count { it.pass }
        appendLine("Questions: **$passed / ${results.size} pass**").appendLine()
        for (f in files) {
            appendLine("## ${f.name}").appendLine()
            val doc = library.documents.firstOrNull { it.name == f.name }
            if (f.extension.lowercase() == "pdf") {
                val glyphs = runCatching { JvmPdfGlyphs.read(f.readBytes()).glyphs }.getOrNull()
                val images = runCatching { org.apache.pdfbox.pdmodel.PDDocument.load(f.readBytes()) }.getOrNull()
                appendLine("| Page | Text chars | Pictures | Status | Headings | Paragraphs | Fields | Table cells | Header/footer |")
                appendLine("|---|---|---|---|---|---|---|---|---|")
                val pages = glyphs?.size ?: 0
                for (i in 0 until pages) {
                    val chars = glyphs!![i].glyphs.count { it.text.isNotBlank() }
                    val pics = images?.getPage(i)?.resources?.let { r ->
                        r.xObjectNames.count { n -> runCatching { r.getXObject(n) is org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject }.getOrDefault(false) }
                    } ?: 0
                    val status = when {
                        chars >= 16 -> "text"
                        pics > 0 -> "no text: pictures only (OCR needed if they hold words)"
                        else -> "no text: drawn letters or empty (OCR needed)"
                    }
                    val bs = doc?.blocks?.filter { it.locator.page == i + 1 }.orEmpty()
                    fun n(k: app.smartconvo.engine.BlockKind) = bs.count { it.kind == k }
                    appendLine("| ${i + 1} | $chars | $pics | $status | ${n(app.smartconvo.engine.BlockKind.HEADING)} | ${n(app.smartconvo.engine.BlockKind.PARAGRAPH)} | ${n(app.smartconvo.engine.BlockKind.FIELD)} | ${n(app.smartconvo.engine.BlockKind.CELL)} | ${n(app.smartconvo.engine.BlockKind.FURNITURE)} |")
                }
                images?.close()
                appendLine()
            }
            if (doc == null) appendLine("**Not imported** (no usable text). It waits for the OCR step.").appendLine()
            else appendLine("Tables found: ${app.smartconvo.engine.table.Tables.of(doc).size}. Statements: ${app.smartconvo.engine.table.Transactions.of(doc).size}.").appendLine()
        }
        appendLine("## Questions").appendLine()
        val sources = library.documents.joinToString(" ") { d -> d.blocks.joinToString(" ") { it.text } }
        val checks = results.map { r -> AnswerChecks.clutter(r.q.question, r.answer) + (if (r.computed) emptyList() else AnswerChecks.unsupported(r.q.question, r.answer, sources)).map { "not in source: $it" } }
        appendLine("Clean and faithful: **${checks.count { it.isEmpty() }} / ${results.size}** (no clutter; every figure found in the documents)").appendLine()
        appendLine("| # | Document | Kind | Question | Expected | Answer | Result | Checks |")
        appendLine("|---|---|---|---|---|---|---|---|")
        results.forEachIndexed { i, r ->
            fun cell(t: String) = t.replace('\n', ' ').replace("|", "\\|").let { if (it.length > 160) it.take(157) + "…" else it }
            appendLine("| ${i + 1} | ${r.q.conversation} | ${r.q.category} | ${cell(r.q.question)} | ${cell(r.q.expect)} | ${cell(r.answer)} | ${if (r.pass) "PASS" else "FAIL"}" + (if (r.pass) "" else " (${r.route.ifEmpty { "-" }})") + " | ${checks[i].joinToString("; ").ifEmpty { "ok" }} |")
        }
    }
}
