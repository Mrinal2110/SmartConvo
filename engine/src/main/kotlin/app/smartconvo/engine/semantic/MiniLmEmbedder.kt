package app.smartconvo.engine.semantic

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer

/**
 * all-MiniLM-L6-v2 sentence embeddings through ONNX Runtime, fully on device:
 * WordPiece ids -> transformer -> mean pooling over real tokens -> L2 normalisation,
 * matching the model's sentence-transformers configuration (max 256 tokens, mean pooling, Normalize).
 *
 * The engine compiles against the ONNX Runtime Java API only; the Android app ships
 * `onnxruntime-android` and the JVM tests use `onnxruntime`, which expose the same classes.
 */
class MiniLmEmbedder private constructor(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val tokenizer: WordPieceTokenizer,
    private val maxTokens: Int,
    override val modelId: String,
) : TextEmbedder {
    override val dimension = 384
    private val hasTokenTypes = "token_type_ids" in session.inputNames
    private val pooledOutput = session.outputNames.firstOrNull { it == "sentence_embedding" }

    override fun embed(texts: List<String>): List<FloatArray> {
        if (texts.isEmpty()) return emptyList()
        val out = ArrayList<FloatArray>(texts.size)
        // Sort by length so each batch pads little, then restore the caller's order.
        val order = texts.indices.sortedBy { texts[it].length }
        val result = arrayOfNulls<FloatArray>(texts.size)
        for (chunk in order.chunked(BATCH)) {
            val encoded = chunk.map { tokenizer.encode(texts[it], maxTokens) }
            val vecs = run(encoded)
            chunk.forEachIndexed { i, original -> result[original] = vecs[i] }
        }
        result.forEach { out += it!! }
        return out
    }

    private fun run(batch: List<IntArray>): List<FloatArray> {
        val n = batch.size
        val len = batch.maxOf { it.size }
        val ids = LongArray(n * len)
        val mask = LongArray(n * len)
        for ((r, seq) in batch.withIndex()) for ((c, id) in seq.withIndex()) {
            ids[r * len + c] = id.toLong(); mask[r * len + c] = 1
        }
        val shape = longArrayOf(n.toLong(), len.toLong())
        val tensors = LinkedHashMap<String, OnnxTensor>()
        try {
            tensors["input_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape)
            tensors["attention_mask"] = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape)
            if (hasTokenTypes) tensors["token_type_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(n * len)), shape)
            session.run(tensors).use { res ->
                if (pooledOutput != null) {
                    @Suppress("UNCHECKED_CAST")
                    val pooled = res.get(pooledOutput).get().value as Array<FloatArray>
                    return pooled.map { Vectors.normalize(it.copyOf()) }
                }
                @Suppress("UNCHECKED_CAST")
                val hidden = res.get(0).value as Array<Array<FloatArray>>
                return List(n) { r ->
                    val v = FloatArray(dimension)
                    var count = 0
                    for (c in 0 until len) {
                        if (mask[r * len + c] == 0L) continue
                        val h = hidden[r][c]
                        for (d in 0 until dimension) v[d] += h[d]
                        count++
                    }
                    for (d in 0 until dimension) v[d] /= count.coerceAtLeast(1)
                    Vectors.normalize(v)
                }
            }
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    override fun close() = session.close()

    companion object {
        private const val BATCH = 16
        const val MODEL_ID = "all-MiniLM-L6-v2/qint8_arm64/v1"

        /** Loads the model from a file path (memory-mapped by the native runtime, so the Java heap stays small). */
        fun load(modelPath: String, vocab: List<String>, threads: Int = 2, maxTokens: Int = 256, modelId: String = MODEL_ID): MiniLmEmbedder {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(threads)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val session = env.createSession(modelPath, opts)
            return MiniLmEmbedder(env, session, WordPieceTokenizer(vocab), maxTokens, modelId)
        }
    }
}
