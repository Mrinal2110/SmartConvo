package app.smartconvo.engine.rephrase

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import java.io.File

/**
 * Optional last step: rewords a verified answer into 1–3 friendly sentences with a small chat model.
 * It sees only the question, the engine's answer and the quoted source sentence, and its text is used
 * only when [FactGuard] finds no new or changed facts. Identifiers, calculations, verdicts,
 * clarifications and "not found" replies are never reworded. Any failure returns the plain answer.
 */
class Rephraser(private val tokenizer: ByteBpeTokenizer, private val lm: OrtCausalLm) : AutoCloseable {

    class Result(val record: AnswerRecord, val reworded: Boolean, val note: String, val millis: Long, val run: OrtCausalLm.Output? = null)

    fun rephrase(question: String, plain: AnswerRecord, deadlineMs: Long = DEFAULT_DEADLINE_MS): Result {
        val started = System.currentTimeMillis()
        var out: OrtCausalLm.Output? = null
        fun keep(note: String) = Result(plain, false, note, System.currentTimeMillis() - started, out)
        val input = inputOf(plain) ?: return keep("not eligible")
        out = try {
            lm.generate(tokenizer.encode(prompt(question, input)), MAX_NEW_TOKENS, deadlineMs)
        } catch (e: Throwable) {
            return keep("model error: ${e.javaClass.simpleName}")
        }
        if (out.stop == OrtCausalLm.Stop.TIME) return keep("too slow")
        val text = clean(tokenizer.decode(out.ids))
        return when (val v = FactGuard.check(text, question, input.answer, input.sources)) {
            is FactGuard.Verdict.Rejected -> keep("guard: ${v.reason} [$text]")
            FactGuard.Verdict.Ok -> Result(
                plain.copy(display = text, speech = text, plainDisplay = plain.display),
                true, "ok", System.currentTimeMillis() - started, out,
            )
        }
    }

    override fun close() = lm.close()

    /** What the model sees. Null when this kind of answer must stay exactly as the engine wrote it. */
    class Input(val answer: String, val source: String, val sources: List<String>)

    companion object {
        const val MAX_NEW_TOKENS = 80
        const val DEFAULT_DEADLINE_MS = 8_000L
        private const val MAX_SOURCE_CHARS = 500

        fun inputOf(a: AnswerRecord): Input? {
            if (a.outcome != Outcome.ANSWERED) return null
            if (a.isIdentifier || a.isVerdict || a.calculation.isNotEmpty() || a.options.isNotEmpty()) return null
            val first = a.citations.firstOrNull() ?: return null
            val source = first.spanText.trim()
            if (source.isEmpty() || source.length > MAX_SOURCE_CHARS) return null
            val answer = a.speech.trim().ifEmpty { a.display.trim() }
            return Input(answer, source, listOf(a.display) + a.citations.map { it.spanText })
        }

        fun prompt(question: String, input: Input): String = buildString {
            append("<|im_start|>system\n").append(SYSTEM).append("<|im_end|>\n")
            append("<|im_start|>user\n").append(user(question.trim(), input.answer, input.source)).append("<|im_end|>\n")
            append("<|im_start|>assistant\n")
        }

        private fun user(q: String, a: String, s: String) = "Question: $q\nAnswer: $a\nSource: \"$s\""

        private const val SYSTEM = "You reword answers found in the user's own document. Write one to three short, " +
            "friendly sentences that answer the question. Use only facts from the answer and the source. Copy every " +
            "number, date, name and amount exactly. Do not add anything else."

        private fun clean(s: String): String = s.trim().removeSurrounding("\"").trim()

        /** Loads a model folder with model.onnx, vocab.json and merges.txt. */
        fun load(dir: File, style: ByteBpeTokenizer.Style, threads: Int): Rephraser {
            val tok = ByteBpeTokenizer.load(dir, style)
            val stops = setOf(tok.id("<|im_end|>"), tok.id("<|endoftext|>"))
            return Rephraser(tok, OrtCausalLm.load(File(dir, "model.onnx").absolutePath, stops, threads))
        }
    }
}
