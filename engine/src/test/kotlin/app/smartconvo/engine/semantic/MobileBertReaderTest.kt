package app.smartconvo.engine.semantic

import java.io.File
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The real int8 MobileBERT SQuAD 2.0 reader (CI fetches it; skipped locally without the files). */
class MobileBertReaderTest {
    @Test fun `model card example`() {
        val r = QaFixture.require()
        val ctx = "The game was played on February 7, 2016 at Levi's Stadium in the San Francisco Bay Area at Santa Clara, California."
        val s = assertNotNull(r.answer("What day was the game played on?", ctx))
        assertEquals("February 7, 2016", ctx.substring(s.start, s.end))
    }

    /** Same answers as the Hugging Face tokenizer + Python ONNX Runtime (scripts/mobilebert_reference.py). */
    @Test fun `matches the Python reference`() {
        val r = QaFixture.require()
        val ref = File(QaFixture.dir, "reference.tsv").takeIf { it.exists() } ?: return
        for (line in ref.readLines(Charsets.UTF_8).filter { it.isNotBlank() }) {
            val (q, c, _, _, want) = line.split('\t')
            val s = assertNotNull(r.bestUnfiltered(q, c), q)
            assertEquals(want, c.substring(s.start, s.end), "answer to “$q”")
        }
    }

    /**
     * Calibration: answerable questions must clear the thresholds and unanswerable ones must not.
     * Prints every score so the thresholds can be re-checked from the CI log.
     */
    @Test fun `abstains when the passage does not answer`() {
        val r = QaFixture.require()
        val answerable = listOf(
            Triple("How much is a co-working day pass?", "Café (self-service) ₹200–240 avg Chai, snacks, plates, bowls Co-working day pass ₹500 Seat, Wi-Fi, coffee and a snack Monthly hot desk ₹6,500 26 days", "₹500"),
            Triple("How many seats does the café pavilion have?", "Space Size Café + co-working pavilion ~110 seats Event lawn + deck + stage 120 seated Meeting room + call booths 8–10 seats", "110"),
            Triple("When do outdoor events stop?", "Outdoor amplified sound stops at 10 pm under Hyderabad police rules.", "10 pm"),
            Triple("How big was the team he led?", "Led a team of 23 analysts handling all digital data — ad spend analysis, conversion tracking and campaign performance.", "23"),
            Triple("What is the lease length?", "Lease risk 9-year registered lease with a 3-year lock-in for the owner", "9-year"),
        )
        val unanswerable = listOf(
            "What is the capital of France?" to "Space Size Café + co-working pavilion ~110 seats Event lawn + deck + stage 120 seated",
            "Who won the 2018 World Cup?" to "Led a team of 23 analysts handling all digital data — ad spend analysis, conversion tracking and campaign performance.",
            "What is his blood group?" to "Ravi Kumar works in Finance. Weekly holiday: Sunday. Annual leave: 24 days.",
            "Is there a swimming pool?" to "Honest food A forest to think in Room to meet Chai ₹30, samosa ₹25, plates ₹90–₹160.",
        )
        for ((q, c, want) in answerable) {
            val s = r.bestUnfiltered(q, c)
            println("QA-CAL answerable p=${s?.probability} margin=${s?.noAnswerMargin} “$q” -> “${s?.let { c.substring(it.start, it.end) }}”")
            val a = assertNotNull(r.answer(q, c), "should answer “$q”")
            assertTrue(c.substring(a.start, a.end).contains(want), "“$q” -> “${c.substring(a.start, a.end)}”")
        }
        for ((q, c) in unanswerable) {
            val s = r.bestUnfiltered(q, c)
            println("QA-CAL unanswerable p=${s?.probability} margin=${s?.noAnswerMargin} “$q” -> “${s?.let { c.substring(it.start, it.end) }}”")
            assertNull(r.answer(q, c), "should abstain on “$q”")
        }
    }

    /** Size, load time, latency and memory, printed for the PR (desktop CPU numbers, not a phone). */
    @Test fun `benchmark`() {
        QaFixture.require()
        val file = File(QaFixture.dir, "model.onnx")
        val rt = Runtime.getRuntime()
        fun rssKb(): Long = File("/proc/self/status").takeIf { it.exists() }?.readLines()?.firstOrNull { it.startsWith("VmRSS:") }
            ?.filter(Char::isDigit)?.toLong() ?: -1
        val rss0 = rssKb()
        val t0 = System.nanoTime()
        val r = MobileBertReader.load(file.absolutePath, File(QaFixture.dir, "vocab.txt").readLines(), threads = 2)
        val loadMs = (System.nanoTime() - t0) / 1e6
        val rss1 = rssKb()
        val ctx = "Designed and ran GA4 training for ~200 people across 20+ teams, customizing content for each group — achieved 85%+ adoption of the new analytics approach across the organization. " .repeat(3)
        r.answer("How many people did he train?", ctx) // warm-up
        val times = (1..10).map { val t = System.nanoTime(); r.answer("How many people did he train?", ctx); (System.nanoTime() - t) / 1e6 }
        val rss2 = rssKb()
        println("QA-BENCH model=${file.length()} bytes load=${"%.0f".format(loadMs)} ms median=${"%.0f".format(times.sorted()[5])} ms (~${ctx.length} chars, 2 threads) " +
            "rss: before=${rss0 / 1024} MB after-load=${rss1 / 1024} MB after-runs=${rss2 / 1024} MB heap=${(rt.totalMemory() - rt.freeMemory()) / 1048576} MB " +
            "cpu=${ManagementFactory.getOperatingSystemMXBean().availableProcessors} cores")
        r.close()
    }
}
