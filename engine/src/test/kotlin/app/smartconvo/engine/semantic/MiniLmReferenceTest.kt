package app.smartconvo.engine.semantic

import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Checks the Kotlin tokenizer and ONNX pipeline against reference outputs produced by the
 * Hugging Face tokenizer and Python ONNX Runtime (scripts/minilm_reference.py, run on CI),
 * and the int8 model shipped in the app against the fp32 original.
 */
class MiniLmReferenceTest {
    private data class Row(val text: String, val ids: List<Int>, val quantized: FloatArray, val fp32: FloatArray)

    private fun rows(): List<Row> {
        ModelFixture.require()
        val f = ModelFixture.file("reference.tsv")
        assumeTrue(f != null, "reference.tsv not generated (scripts/minilm_reference.py)")
        return f!!.readLines(Charsets.UTF_8).filter { it.isNotBlank() }.map { line ->
            val (t, ids, q, fp) = line.split('\t')
            Row(t.replace("\\t", "\t"), ids.split(',').map { it.toInt() },
                q.split(',').map { it.toFloat() }.toFloatArray(), fp.split(',').map { it.toFloat() }.toFloatArray())
        }
    }

    @Test fun `token ids match the Hugging Face tokenizer exactly`() {
        val rs = rows()
        val tok = WordPieceTokenizer(ModelFixture.file("vocab.txt")!!.readLines(Charsets.UTF_8))
        for (r in rs) assertEquals(r.ids, tok.encode(r.text, 256).toList(), "tokens for: ${r.text.take(60)}")
    }

    @Test fun `embeddings match python onnx runtime and stay close to fp32`() {
        val e = ModelFixture.require()
        val rs = rows()
        val got = e.embed(rs.map { it.text })
        for ((i, r) in rs.withIndex()) {
            val vsPython = Vectors.dot(got[i], r.quantized)
            val vsFp32 = Vectors.dot(got[i], r.fp32)
            println("reference cos python-int8=%.5f fp32=%.5f  %s".format(vsPython, vsFp32, r.text.take(50)))
            assertTrue(vsPython > 0.999, "int8 Kotlin vs int8 Python cosine $vsPython for ${r.text.take(60)}")
            assertTrue(vsFp32 > 0.95, "int8 vs fp32 cosine $vsFp32 for ${r.text.take(60)}")
        }
    }
}
