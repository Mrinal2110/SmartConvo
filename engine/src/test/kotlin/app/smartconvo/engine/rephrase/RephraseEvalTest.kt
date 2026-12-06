package app.smartconvo.engine.rephrase

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.ModelFixture
import app.smartconvo.engine.semantic.QaFixture
import app.smartconvo.engine.semantic.SemanticIndex
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Before/after evaluation of one rephraser model (chosen with -Psmartconvo.rephraser=<name>, see
 * scripts/fetch-rephraser.sh). Every question is answered by the full engine first; eligible answers
 * are reworded and guarded. Writes engine/build/rephrase/<name>.md and cases.tsv, and prints the table.
 */
class RephraseEvalTest {
    private val name = System.getProperty("smartconvo.rephraser.name").orEmpty()
    private val dir = File(System.getProperty("smartconvo.rephraser.dir").orEmpty())
    private val outDir = File(System.getProperty("smartconvo.rephraser.out") ?: "build/rephrase").apply { mkdirs() }

    private fun engine(lib: Library) = AnswerEngine(
        lib, { LocalDate.of(2026, 12, 6) },
        semantic = SemanticIndex(ModelFixture.require()).also { it.index(lib.index) }, qa = QaFixture.require(),
    )

    private fun pdf(name: String, folder: String, pages: Int) = Library("personal", InMemoryStore()).apply {
        add(PdfPages.build(name, (1..pages).map { javaClass.getResource("/$folder/page$it.txt")!!.readText() }))
    }

    private fun txt(name: String, text: String) = Library("personal", InMemoryStore()).apply { add(TxtExtractor.extract(name, text.toByteArray())) }

    /** Questions per document, asked in order (follow-ups depend on earlier turns). */
    private val sets: List<Pair<() -> Library, List<String>>> = listOf(
        { pdf("MM - D&A 7.1 (1).pdf", "resume", 3) } to listOf(
            "where did mrinal work in 2020", "when did mrinal work in google", "tell me about mrinal",
            "what's is MRINAL role?", "currently what is he doing?", "where is he working now?",
            "how many people did he train on GA4?", "how big was his team at google?", "what database tools does he use?",
        ),
        { pdf("Forest Café & Co-Working — Pitch Deck-no speaker notes roof updated.pdf", "deck", 17) } to listOf(
            "what is this about?", "who is this for", "what it does", "where it is", "is it free?",
            "how much is a day pass?", "how much is the monthly hot desk?", "how many seats are there?",
            "how much money do they need?", "when does it open?", "what is the rent?", "who is the founder?",
            "what time do events end?", "what is the meaning of life",
        ),
        { txt("Mixer manual.txt", MIXER) } to listOf(
            "how do I clean it?", "how long can it run at a time?", "what is the warranty?", "what is the serial number?",
            "can I put the jar in the dishwasher?", "what should I do if it smells of burning?",
        ),
        { txt("Shop policy.txt", SHOP) } to listOf(
            "what is the refund window?", "when is the shop closed?", "do you deliver?", "how do I pay?",
            "what if the item is damaged?", "Can I return opened food items?",
        ),
    )

    @Test fun `before and after`() {
        assumeTrue(name.isNotEmpty() && File(dir, "model.onnx").exists(), "No rephraser model; run scripts/fetch-rephraser.sh <name>")
        val style = if (name.startsWith("qwen")) ByteBpeTokenizer.Style.QWEN2 else ByteBpeTokenizer.Style.SMOLLM2
        val rssBefore = Mem.rssMb()
        val t0 = System.nanoTime()
        val rephraser = Rephraser.load(dir, style, threads = 4)
        val loadMs = (System.nanoTime() - t0) / 1_000_000
        val rssLoaded = Mem.rssMb()

        val rows = mutableListOf<Row>()
        val cases = StringBuilder("id\tquestion\tanswer\tsource\n")
        for ((makeLib, questions) in sets) {
            val e = engine(makeLib())
            for (q in questions) {
                val plain = e.ask(q)
                val input = Rephraser.inputOf(plain)
                if (input != null) cases.append("${rows.size}\t${tsv(q)}\t${tsv(input.answer)}\t${tsv(input.source)}\n")
                val r = rephraser.rephrase(q, plain, deadlineMs = 60_000)
                rows += Row(q, plain, r, input != null)
            }
        }
        val peak = Mem.peakMb()
        rephraser.close()

        val eligible = rows.filter { it.eligible }
        val ok = eligible.count { it.result.reworded }
        val runs = eligible.mapNotNull { it.result.run }
        val report = buildString {
            appendLine("## Rephraser: $name")
            appendLine()
            appendLine("Model file ${File(dir, "model.onnx").length() / 1_000_000} MB · load ${loadMs} ms · RSS before ${rssBefore} MB, after load ${rssLoaded} MB, peak ${peak} MB (JVM process, CI runner)")
            appendLine("Questions ${rows.size} · eligible ${eligible.size} · reworded ${ok} · fell back ${eligible.size - ok} (${pct(eligible.size - ok, eligible.size)})")
            if (runs.isNotEmpty()) {
                val ms = eligible.map { it.result.millis }.sorted()
                appendLine("Time per eligible answer: median ${ms[ms.size / 2]} ms, max ${ms.last()} ms · prompt ${runs.map { it.promptTokens }.average().toInt()} tokens avg · " +
                    "prefill ${runs.map { it.prefillMs }.average().toInt()} ms avg · decode ${"%.1f".format(runs.sumOf { it.ids.size } * 1000.0 / runs.sumOf { it.decodeMs }.coerceAtLeast(1))} tokens/s")
            }
            appendLine()
            appendLine("| # | Question | Before (engine) | After | Result | ms |")
            appendLine("|---|---|---|---|---|---|")
            rows.forEachIndexed { i, r ->
                val after = if (r.result.reworded) r.result.record.display else "—"
                val res = when { !r.eligible -> "not eligible"; r.result.reworded -> "reworded"; else -> "fallback: " + r.result.note }
                appendLine("| $i | ${md(r.q)} | ${md(r.plain.display)} | ${md(after)} | ${md(res)} | ${if (r.eligible) r.result.millis else ""} |")
            }
        }
        File(outDir, "$name.md").writeText(report)
        File(outDir, "cases.tsv").writeText(cases.toString())
        println(report)

        // The guard is the contract: a reworded answer never carries a number the evidence doesn't.
        for (r in rows.filter { it.result.reworded }) {
            val evidence = (listOf(r.plain.display) + r.plain.citations.map { it.spanText }).joinToString(" ")
            assertEquals(emptySet(), FactGuard.numbers(r.result.record.display) - FactGuard.numbers(evidence), r.q)
            assertEquals(r.plain.citations, r.result.record.citations)
        }
    }

    private class Row(val q: String, val plain: AnswerRecord, val result: Rephraser.Result, val eligible: Boolean)

    private fun pct(a: Int, b: Int) = if (b == 0) "n/a" else "${a * 100 / b}%"
    private fun md(s: String) = s.replace("|", "\\|").replace("\n", " ")
    private fun tsv(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    companion object {
        val MIXER = """
            Mixer Grinder MG-750 — User Manual
            Serial number: MG750-24-118803
            Cleaning: Unplug the mixer. Wipe the body with a damp cloth. Wash the jars and blades in warm soapy water and dry them before storing. Do not put the jars in a dishwasher.
            Running time: Run the mixer for at most 3 minutes at a time, then let it rest for 2 minutes.
            Warranty: 2 years on the product and 5 years on the motor from the date of purchase.
            Safety: If you notice a burning smell, switch off the mixer at once, unplug it and contact an authorised service centre.
        """.trimIndent()

        val SHOP = """
            Green Basket Store — Customer Policy
            Refunds: Unused items can be returned within 7 days of the bill date with the original bill. Opened food items cannot be returned.
            Weekly holiday: Tuesday. Opening hours: 9 AM to 8 PM on all other days.
            Home delivery is free for orders above ₹499 within 3 km of the store.
            We accept cash, UPI and debit cards. Credit cards are accepted for bills above ₹1,000.
            Damaged items: report damage within 24 hours of delivery and we will replace the item or refund the full amount.
        """.trimIndent()
    }
}

/** Resident memory of this process from /proc (Linux CI only). */
object Mem {
    private fun field(key: String): Long = File("/proc/self/status").takeIf { it.exists() }?.readLines()
        ?.firstOrNull { it.startsWith("$key:") }?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
    fun rssMb() = field("VmRSS") / 1024
    fun peakMb() = field("VmHWM") / 1024
}
