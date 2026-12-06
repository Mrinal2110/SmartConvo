package app.smartconvo.engine.semantic

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.fail

/** Loads the MobileBERT answer reader fetched by scripts/fetch-mobilebert.sh (once per test JVM). */
object QaFixture {
    val dir = File(System.getProperty("smartconvo.mobilebert.dir") ?: "models/mobilebert")
    private val required = System.getProperty("smartconvo.requireModel") == "true"

    val reader: MobileBertReader? by lazy {
        val model = File(dir, "model.onnx")
        val vocab = File(dir, "vocab.txt")
        if (!model.exists() || !vocab.exists()) null
        else MobileBertReader.load(model.absolutePath, vocab.readLines(Charsets.UTF_8), threads = 2)
    }

    fun require(): MobileBertReader {
        val r = reader
        if (r == null && required) fail("MobileBERT files missing in $dir; run scripts/fetch-mobilebert.sh")
        assumeTrue(r != null, "MobileBERT not fetched; run scripts/fetch-mobilebert.sh to enable answer-reader tests")
        return r!!
    }
}
