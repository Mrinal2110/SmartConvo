package app.smartconvo.engine.semantic

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.fail

/** Loads the real MiniLM files fetched by scripts/fetch-minilm.sh (once per test JVM). */
object ModelFixture {
    val dir = File(System.getProperty("smartconvo.minilm.dir") ?: "models/minilm")
    private val required = System.getProperty("smartconvo.requireModel") == "true"

    val embedder: MiniLmEmbedder? by lazy {
        val model = File(dir, "model.onnx")
        val vocab = File(dir, "vocab.txt")
        if (!model.exists() || !vocab.exists()) null
        else MiniLmEmbedder.load(model.absolutePath, vocab.readLines(Charsets.UTF_8), threads = 2)
    }

    /** The real embedder; skips the test when the model was not fetched (fails instead on CI). */
    fun require(): MiniLmEmbedder {
        val e = embedder
        if (e == null && required) fail("MiniLM model files missing in $dir; run scripts/fetch-minilm.sh")
        assumeTrue(e != null, "MiniLM model not fetched; run scripts/fetch-minilm.sh to enable model tests")
        return e!!
    }

    fun file(name: String): File? = File(dir, name).takeIf { it.exists() }
}
