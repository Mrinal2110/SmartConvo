package app.smartconvo.engine.rephrase

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Greedy text generation with a decoder-only ONNX export (Hugging Face "past_key_values" layout,
 * float32 cache), run with the ONNX Runtime the app already ships. The prompt is fed in short chunks
 * so the logits buffer stays small (chunk x vocabulary floats), then one token per step.
 */
class OrtCausalLm private constructor(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val stopIds: Set<Int>,
) : AutoCloseable {
    private val names = session.inputNames
    private val layers = names.count { it.startsWith("past_key_values.") && it.endsWith(".key") }
    private val kvShape: LongArray = (session.inputInfo.getValue("past_key_values.0.key").info as TensorInfo).shape
    private val hasPositions = "position_ids" in names

    /** Why generation stopped, for the evaluation report. */
    enum class Stop { END, LENGTH, TIME }

    class Output(val ids: IntArray, val stop: Stop, val promptTokens: Int, val prefillMs: Long, val decodeMs: Long)

    fun generate(prompt: IntArray, maxNewTokens: Int, deadlineMs: Long): Output {
        val started = System.nanoTime()
        val out = ArrayList<Int>()
        var past: OrtSession.Result? = null
        var pastLen = 0
        var stop = Stop.LENGTH
        var prefillMs = 0L
        try {
            var feed = prompt
            var step = 0
            while (true) {
                // Prompt in chunks; the next token only depends on the last chunk's final logits.
                var next = -1
                var off = 0
                while (off < feed.size) {
                    val chunk = feed.copyOfRange(off, minOf(feed.size, off + CHUNK))
                    val result = run(chunk, past, pastLen)
                    past?.close(); past = result
                    pastLen += chunk.size; off += chunk.size
                    if (off >= feed.size) next = argmaxLast(result, chunk.size)
                }
                if (step == 0) prefillMs = (System.nanoTime() - started) / 1_000_000
                if (next in stopIds) { stop = Stop.END; break }
                out += next
                step++
                if (out.size >= maxNewTokens) { stop = Stop.LENGTH; break }
                if ((System.nanoTime() - started) / 1_000_000 > deadlineMs) { stop = Stop.TIME; break }
                feed = intArrayOf(next)
            }
        } finally {
            past?.close()
        }
        val total = (System.nanoTime() - started) / 1_000_000
        return Output(out.toIntArray(), stop, prompt.size, prefillMs, total - prefillMs)
    }

    private fun run(chunk: IntArray, past: OrtSession.Result?, pastLen: Int): OrtSession.Result {
        val n = chunk.size.toLong()
        val owned = ArrayList<OnnxTensor>()
        try {
            val inputs = HashMap<String, ai.onnxruntime.OnnxTensorLike>()
            fun longs(values: LongArray, shape: LongArray) = OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape).also { owned += it }
            inputs["input_ids"] = longs(LongArray(chunk.size) { chunk[it].toLong() }, longArrayOf(1, n))
            inputs["attention_mask"] = longs(LongArray(pastLen + chunk.size) { 1L }, longArrayOf(1, pastLen + n))
            if (hasPositions) inputs["position_ids"] = longs(LongArray(chunk.size) { (pastLen + it).toLong() }, longArrayOf(1, n))
            for (i in 0 until layers) for (kind in KINDS) {
                val name = "past_key_values.$i.$kind"
                inputs[name] = if (past == null) {
                    OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, kvShape[1], 0, kvShape[3])).also { owned += it }
                } else {
                    past.get("present.$i.$kind").get() as OnnxTensor
                }
            }
            return session.run(inputs, (listOf("logits") + (0 until layers).flatMap { i -> KINDS.map { "present.$i.$it" } })
                .toSet())
        } finally {
            owned.forEach { it.close() }
        }
    }

    private fun argmaxLast(result: OrtSession.Result, rows: Int): Int {
        val logits = result.get("logits").get() as OnnxTensor
        val shape = logits.info.shape
        val vocab = shape[2].toInt()
        val buf = logits.floatBuffer
        val base = (rows - 1) * vocab
        var best = 0; var bestV = Float.NEGATIVE_INFINITY
        for (v in 0 until vocab) { val x = buf.get(base + v); if (x > bestV) { bestV = x; best = v } }
        return best
    }

    override fun close() = session.close()

    companion object {
        private val KINDS = listOf("key", "value")
        private const val CHUNK = 32

        fun load(modelPath: String, stopIds: Set<Int>, threads: Int): OrtCausalLm {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(threads)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                // Phones first: no arena that keeps peak buffers, no pre-packed weight copies.
                setCPUArenaAllocator(false)
                setMemoryPatternOptimization(false)
                addConfigEntry("session.disable_prepacking", "1")
            }
            return OrtCausalLm(env, env.createSession(modelPath, opts), stopIds)
        }
    }
}
