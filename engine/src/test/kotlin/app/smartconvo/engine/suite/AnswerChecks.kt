package app.smartconvo.engine.suite

/**
 * Separate, rule-based checks on one answer, so a report says which part failed, not only that it failed:
 * clean (no document clutter), faithful (every figure in the answer is in the documents or the question).
 * No model judges anything here.
 */
object AnswerChecks {
    private val CONTACT = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+")
    private val CONTACT_ASKED = Regex("(?i)\\b(e-?mail|mail|phone|mobile|number|contact|reach|call|linkedin|details|address)\\b")
    private val HEADER_ONLY = Regex("(?i)^(item|items|qty|quantity|rate|amount|description|subtotal|total|date|particulars|balance|debit|credit)\\.?$")
    /** Padding that says nothing (common machine-writing tells): answers start with the answer. */
    private val FILLER = Regex("(?i)^(certainly|absolutely|of course|great question|sure thing)\\b|\\b(i hope this helps|feel free to|it(?:'s| is) worth noting|in conclusion|as an ai|delve into|let me know if)\\b")
    private val FIGURE = Regex("\\d[\\d,]*(?:\\.\\d+)?")

    /** Clutter found in an answer: empty when clean. */
    fun clutter(question: String, answer: String): List<String> {
        val out = mutableListOf<String>()
        if ('|' in answer) out += "pipe"
        if (Regex("[\\u200B-\\u200F\\uFEFF\\uE000-\\uF8FF]").containsMatchIn(answer)) out += "invisible"
        if (Regex("(?<=\\S)\\s*[•●▪■◦➢]").containsMatchIn(answer.lines().joinToString(" ") { it.removePrefix("• ") })) out += "bullet"
        if (Regex("(?<=[\\p{L}:;,.])\\s+o\\s+(?=[A-Z])").containsMatchIn(answer)) out += "sub-bullet"
        val opens = answer.count { it == '[' }; val closes = answer.count { it == ']' }
        if (opens != closes) out += "bracket"
        if (Regex("(?i)\\bpage \\d+ of \\d+").containsMatchIn(answer)) out += "page furniture"
        if (CONTACT.containsMatchIn(answer) && !CONTACT_ASKED.containsMatchIn(question) && answer.length < 200) out += "contact line"
        if (HEADER_ONLY.matches(answer.trim())) out += "table header"
        if (FILLER.containsMatchIn(answer)) out += "filler"
        // Table rules ("-----") or rows pasted cell by cell ("Item, Qty, Rate, Amount,") are copy-paste, not an answer.
        if (Regex("-{3,}|_{3,}|={3,}").containsMatchIn(answer)) out += "table rule"
        if (answer.lines().count { l -> l.trimEnd().endsWith(",") || l.split(", ").size >= 5 && l.split(", ").all { it.length <= 16 } } >= 2) out += "pasted rows"
        return out
    }

    /** Figures in the answer found in neither the documents nor the question (empty when faithful). */
    fun unsupported(question: String, answer: String, sources: String): List<String> {
        val src = norm(sources) + " " + norm(question)
        return FIGURE.findAll(answer).map { it.value.trimEnd(',', '.') }.filter { it.length >= 2 }
            .filter { f -> norm(f) !in src }.distinct().toList()
    }

    private fun norm(s: String) = s.replace(",", "").replace(' ', ' ')
}
