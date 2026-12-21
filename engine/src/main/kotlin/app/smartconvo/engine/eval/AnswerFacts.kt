package app.smartconvo.engine.eval

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.Outcome

/**
 * How dore reached an answer, in fixed words only, for the cloud's learning loop (sent with "Share anonymous
 * usage stats" on, on the question_* events): which engine step answered, whether the recovery step (other
 * words, typo fixes) was needed, how sure the answer was, and whether a check failed. Never the question,
 * the answer or any text of the file. Same choices as design/analytics.json.
 */
object AnswerFacts {
    val STEPS = listOf(
        "age", "calculator", "claim", "doc", "exact", "expiry", "explain", "field_or_prose", "folder", "folder_hops",
        "follow_up", "holder", "label_intent", "library", "per_period", "percent", "plan", "range", "spec",
        "statement_field", "structure", "summary", "table", "table_engine", "tax_bill", "tenure", "timeline",
        "which_entity", "two_part", "small_talk", "none", "other",
    )

    /** [route] is the engine's lastRoute after the answer, e.g. "recovered:field-or-prose". */
    fun of(answer: AnswerRecord, route: String): Map<String, String> {
        val recovered = route.startsWith("recovered")
        return mapOf(
            "step" to step(route),
            "recovered" to if (recovered) "yes" else "no",
            "confidence" to when {
                answer.outcome != Outcome.ANSWERED && answer.outcome != Outcome.CALCULATED -> "none"
                answer.confidence == Confidence.SURE -> "sure"
                else -> "unsure"
            },
            "check" to when {
                answer.checks.any { it.passed == false } -> "failed"
                answer.checks.any { it.passed == true } -> "passed"
                else -> "none"
            },
        )
    }

    fun step(route: String): String {
        val base = route.removePrefix("recovered").removePrefix(":").ifBlank { return "none" }
        val name = if (base.startsWith("doc-")) "doc" else base.replace('-', '_')
        // The invoice reader is one of the structure readers; the cloud knows only the listed words.
        if (name == "invoice") return "structure"
        return if (name in STEPS) name else "other"
    }
}
