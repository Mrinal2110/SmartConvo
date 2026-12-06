package app.smartconvo.engine.semantic

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer
import kotlin.math.exp

/** An answer found inside a passage: a character range of the passage text, never generated text. */
data class QaSpan(val start: Int, val end: Int, val probability: Double, val noAnswerMargin: Double)

/** Picks the exact answer words inside a passage, or abstains. */
interface ExtractiveQa : AutoCloseable {
    fun answer(question: String, passage: String): QaSpan?
    override fun close() = Unit
}

/**
 * MobileBERT fine-tuned on SQuAD 2.0 (csarron/mobilebert-uncased-squad-v2, MIT), int8 ONNX, run
 * fully on the phone. It reads `[CLS] question [SEP] passage [SEP]` and scores every token as the
 * start or end of the answer; SQuAD 2.0 training also teaches it to point at [CLS] when the passage
 * does not answer the question, which is how it abstains.
 *
 * It only ever returns a range of the passage it was given: no text is generated.
 */
class MobileBertReader private constructor(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val tokenizer: WordPieceTokenizer,
    private val maxTokens: Int,
    private val stride: Int,
    private val maxWindows: Int,
    /** Minimum P(start) * P(end) of the best span. */
    val minProbability: Double,
    /** The best span must beat the no-answer score by this much (logit units). */
    val minMargin: Double,
) : ExtractiveQa {
    private val hasTokenTypes = "token_type_ids" in session.inputNames
    private val startName = session.outputNames.firstOrNull { "start" in it } ?: session.outputNames.first()
    private val endName = session.outputNames.firstOrNull { "end" in it } ?: session.outputNames.elementAt(1)

    override fun answer(question: String, passage: String): QaSpan? =
        bestUnfiltered(question, passage)?.takeIf { it.probability >= minProbability && it.noAnswerMargin >= minMargin }

    /** The best span before thresholds, for calibration. */
    fun bestUnfiltered(question: String, passage: String): QaSpan? {
        val q = tokenizer.piecesWithOffsets(question).take(MAX_QUESTION_TOKENS).map { it.id }
        val ctx = tokenizer.piecesWithOffsets(passage)
        if (q.isEmpty() || ctx.isEmpty()) return null
        val room = maxTokens - q.size - 3
        var best: QaSpan? = null
        var from = 0
        var windows = 0
        while (windows < maxWindows) {
            val window = ctx.subList(from, minOf(ctx.size, from + room))
            run(q, window)?.let { s -> if (best == null || s.probability > best!!.probability) best = s }
            windows++
            if (from + room >= ctx.size) break
            from += stride
        }
        return best
    }

    /** Best span in one window, mapped back to passage characters (before thresholds). */
    private fun run(q: List<Int>, window: List<WordPieceTokenizer.Piece>): QaSpan? {
        val n = q.size + window.size + 3
        val ids = LongArray(n); val types = LongArray(n); val mask = LongArray(n) { 1 }
        var k = 0
        ids[k++] = tokenizer.clsId.toLong()
        for (id in q) ids[k++] = id.toLong()
        ids[k++] = tokenizer.sepId.toLong()
        val ctxStart = k
        for (p in window) { types[k] = 1; ids[k++] = p.id.toLong() }
        types[k] = 1; ids[k] = tokenizer.sepId.toLong()
        val shape = longArrayOf(1, n.toLong())
        val tensors = LinkedHashMap<String, OnnxTensor>()
        try {
            tensors["input_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape)
            tensors["attention_mask"] = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape)
            if (hasTokenTypes) tensors["token_type_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(types), shape)
            session.run(tensors).use { res ->
                @Suppress("UNCHECKED_CAST")
                val start = (res.get(startName).get().value as Array<FloatArray>)[0]
                @Suppress("UNCHECKED_CAST")
                val end = (res.get(endName).get().value as Array<FloatArray>)[0]
                return bestSpan(start, end, ctxStart, window)
            }
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    private fun bestSpan(start: FloatArray, end: FloatArray, ctxStart: Int, window: List<WordPieceTokenizer.Piece>): QaSpan? {
        val ctxEnd = ctxStart + window.size // exclusive
        // Softmax over [CLS] + passage tokens (question tokens can never be the answer).
        fun probs(logits: FloatArray): DoubleArray {
            val idx = listOf(0) + (ctxStart until ctxEnd)
            val mx = idx.maxOf { logits[it].toDouble() }
            val e = DoubleArray(logits.size)
            var sum = 0.0
            for (i in idx) { e[i] = exp(logits[i] - mx); sum += e[i] }
            for (i in idx) e[i] /= sum
            return e
        }
        val ps = probs(start); val pe = probs(end)
        var bi = -1; var bj = -1; var bScore = Float.NEGATIVE_INFINITY
        for (i in ctxStart until ctxEnd) {
            for (j in i until minOf(ctxEnd, i + MAX_ANSWER_TOKENS)) {
                val sc = start[i] + end[j]
                if (sc > bScore) { bScore = sc; bi = i; bj = j }
            }
        }
        if (bi < 0) return null
        val nullScore = start[0] + end[0]
        val s = window[bi - ctxStart].start
        val e = window[bj - ctxStart].end
        return QaSpan(s, e, ps[bi] * pe[bj], (bScore - nullScore).toDouble())
    }

    override fun close() = session.close()

    companion object {
        const val MAX_QUESTION_TOKENS = 64
        const val MAX_ANSWER_TOKENS = 30

        /** Defaults calibrated on CI (MobileBertReaderTest); see README "Answer reader". */
        const val DEFAULT_MIN_PROBABILITY = 0.20
        const val DEFAULT_MIN_MARGIN = 0.0

        fun load(
            modelPath: String, vocab: List<String>, threads: Int = 2, maxTokens: Int = 320, stride: Int = 128, maxWindows: Int = 3,
            minProbability: Double = DEFAULT_MIN_PROBABILITY, minMargin: Double = DEFAULT_MIN_MARGIN,
        ): MobileBertReader {
            val env = OrtEnvironment.getEnvironment()
            runCatching { env.setTelemetry(false) } // offline app: no ONNX Runtime telemetry
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(threads)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            return MobileBertReader(env, env.createSession(modelPath, opts), WordPieceTokenizer(vocab), maxTokens, stride, maxWindows, minProbability, minMargin)
        }
    }
}
