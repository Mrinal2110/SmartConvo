package app.smartconvo.engine.semantic

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

/**
 * Reader head-to-head on testdata/reader-bench.tsv (question, passage, expected words or "-" for no answer):
 * answer accuracy, no-answer correctness and time per call, for MobileBERT and tinyroberta. Report only.
 */
class ReaderBenchTest {
    private val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/reader-bench.tsv") }.first { it.isFile }

    @Test fun `reader head to head`() {
        val mb = QaFixture.reader
        val rob = File(QaFixture.dir.parentFile, "tinyroberta").takeIf { File(it, "model_int8.onnx").exists() }?.let { RobertaReader(it) }
        assumeTrue(mb != null && rob != null, "both models needed")
        val rows = file.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        for ((name, r) in listOf("mobilebert" to mb!!, "tinyroberta" to rob!!)) {
            repeat(3) { r.answer(rows[0][0], rows[0][1]) } // warm up
            var hit = 0; var answerable = 0; var abstainOk = 0; var unanswerable = 0; var ms = 0L
            for ((q, p, expect) in rows) {
                val t0 = System.nanoTime()
                val s = r.answer(q, p)
                ms += (System.nanoTime() - t0) / 1_000_000
                val got = s?.let { p.substring(it.start, it.end) }
                if (expect == "-") { unanswerable++; if (got == null) abstainOk++ }
                else { answerable++; if (got != null && expect.split("||").any { got.contains(it, true) || it.contains(got, true) && got.length >= 2 }) hit++ }
                println("BENCH $name | $q | ${got ?: "(abstain)"} | want $expect")
            }
            println("BENCH $name: answers $hit/$answerable, abstains $abstainOk/$unanswerable, ${ms / rows.size} ms per call")
        }
    }
}
