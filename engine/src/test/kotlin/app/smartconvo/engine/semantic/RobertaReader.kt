package app.smartconvo.engine.semantic

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.LongBuffer
import java.util.regex.Pattern
import kotlin.math.exp

/**
 * Benchmark-only reader: deepset/tinyroberta-squad2 (CC BY 4.0), int8 ONNX from onnx-community. Same contract
 * and decoding as [MobileBertReader] (best start+end pair, at most 30 tokens, SQuAD 2.0 no-answer at <s>), with
 * a byte-level BPE tokenizer that keeps character offsets. Lives in test sources: it ships only if it wins.
 */
class RobertaReader(dir: File, threads: Int = 2, val minProbability: Double = 0.20, val minMargin: Double = 0.0) : ExtractiveQa {
    private val env = OrtEnvironment.getEnvironment()
    private val session = env.createSession(File(dir, "model_int8.onnx").absolutePath, OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(threads); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    })
    private val vocab = readVocab(File(dir, "vocab.json").readText())
    private val ranks: Map<Pair<String, String>, Int> = File(dir, "merges.txt").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#version") }.withIndex()
        .associate { (i, l) -> (l.substringBefore(' ') to l.substringAfter(' ')) to i }
    private val cache = HashMap<String, List<Pair<String, IntRange>>>()
    private val startName = session.outputNames.first { "start" in it }
    private val endName = session.outputNames.first { "end" in it }

    data class Tok(val id: Int, val start: Int, val end: Int)

    /** Byte-level BPE with offsets: each token's character range in [text] (leading space trimmed, like trim_offsets). */
    fun encode(text: String): List<Tok> {
        val out = ArrayList<Tok>()
        val m = SPLIT.matcher(text)
        while (m.find()) {
            val piece = m.group(); val base = m.start()
            // byte index -> char index inside the piece
            val byteToChar = ArrayList<Int>()
            var ci = 0
            while (ci < piece.length) {
                val cp = piece.codePointAt(ci); val n = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
                repeat(n) { byteToChar += ci }
                ci += Character.charCount(cp)
            }
            var b = 0
            for ((sym, _) in bpe(piece)) {
                val nb = sym.length // one stand-in char per byte
                val cs = byteToChar[b]; val ce = byteToChar[b + nb - 1] + 1
                var s = base + cs
                while (s < base + ce && text[s].isWhitespace()) s++
                out += Tok(vocab[sym] ?: UNK, s, base + ce)
                b += nb
            }
        }
        return out
    }

    private fun bpe(piece: String): List<Pair<String, IntRange>> = cache.getOrPut(piece) {
        var symbols = piece.toByteArray(Charsets.UTF_8).map { BYTE_TO_CHAR[it.toInt() and 0xFF].toString() }.toMutableList()
        while (symbols.size > 1) {
            var best = -1; var bestRank = Int.MAX_VALUE
            for (i in 0 until symbols.size - 1) { val r = ranks[symbols[i] to symbols[i + 1]] ?: continue; if (r < bestRank) { bestRank = r; best = i } }
            if (best < 0) break
            val a = symbols[best]; val c = symbols[best + 1]
            val merged = ArrayList<String>(symbols.size); var i = 0
            while (i < symbols.size) { if (i < symbols.size - 1 && symbols[i] == a && symbols[i + 1] == c) { merged += a + c; i += 2 } else { merged += symbols[i]; i++ } }
            symbols = merged
        }
        symbols.map { it to IntRange.EMPTY }
    }

    override fun answer(question: String, passage: String): QaSpan? =
        best(question, passage)?.takeIf { it.probability >= minProbability && it.noAnswerMargin >= minMargin }

    fun best(question: String, passage: String): QaSpan? {
        val q = encode(question).take(64)
        val ctx = encode(passage)
        if (q.isEmpty() || ctx.isEmpty()) return null
        val room = MAX_TOKENS - q.size - 4
        var best: QaSpan? = null; var from = 0; var windows = 0
        while (windows < 3) {
            val w = ctx.subList(from, minOf(ctx.size, from + room))
            run(q, w)?.let { s -> if (best == null || s.probability > best!!.probability) best = s }
            windows++
            if (from + room >= ctx.size) break
            from += 128
        }
        return best
    }

    private fun run(q: List<Tok>, w: List<Tok>): QaSpan? {
        // <s> q </s></s> ctx </s>
        val ids = ArrayList<Long>()
        ids += 0L; q.forEach { ids += it.id.toLong() }; ids += 2L; ids += 2L
        val ctxStart = ids.size
        w.forEach { ids += it.id.toLong() }; ids += 2L
        val n = ids.size.toLong()
        val inputs = LinkedHashMap<String, OnnxTensor>()
        try {
            inputs["input_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(ids.toLongArray()), longArrayOf(1, n))
            inputs["attention_mask"] = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(ids.size) { 1 }), longArrayOf(1, n))
            session.run(inputs).use { res ->
                @Suppress("UNCHECKED_CAST") val st = (res.get(startName).get().value as Array<FloatArray>)[0]
                @Suppress("UNCHECKED_CAST") val en = (res.get(endName).get().value as Array<FloatArray>)[0]
                val ctxEnd = ctxStart + w.size
                fun probs(l: FloatArray): DoubleArray {
                    val idx = listOf(0) + (ctxStart until ctxEnd); val mx = idx.maxOf { l[it].toDouble() }
                    val e = DoubleArray(l.size); var sum = 0.0
                    for (i in idx) { e[i] = exp(l[i] - mx); sum += e[i] }
                    for (i in idx) e[i] /= sum
                    return e
                }
                val ps = probs(st); val pe = probs(en)
                var bi = -1; var bj = -1; var bs = Float.NEGATIVE_INFINITY
                for (i in ctxStart until ctxEnd) for (j in i until minOf(ctxEnd, i + 30)) { val sc = st[i] + en[j]; if (sc > bs) { bs = sc; bi = i; bj = j } }
                if (bi < 0) return null
                return QaSpan(w[bi - ctxStart].start, w[bj - ctxStart].end, ps[bi] * pe[bj], (bs - (st[0] + en[0])).toDouble())
            }
        } finally { inputs.values.forEach { it.close() } }
    }

    override fun close() = session.close()

    companion object {
        const val MAX_TOKENS = 384
        const val UNK = 3
        private val SPLIT: Pattern = Pattern.compile("'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+", Pattern.UNICODE_CHARACTER_CLASS)
        private val BYTE_TO_CHAR: CharArray = CharArray(256).also { t ->
            var next = 256
            for (b in 0 until 256) {
                val printable = b in '!'.code..'~'.code || b in '¡'.code..'¬'.code || b in '®'.code..'ÿ'.code
                t[b] = if (printable) b.toChar() else (next++).toChar()
            }
        }

        fun readVocab(json: String): Map<String, Int> {
            @Suppress("UNCHECKED_CAST")
            val m = app.smartconvo.engine.knowledge.Json.parse(json) as Map<String, Any?>
            return m.mapValues { (it.value as Double).toInt() }
        }
    }
}
