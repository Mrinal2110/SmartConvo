package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerCheck
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.plan.QuestionPlan

/**
 * Last line against confident wrong answers: an answer that cannot be the kind of thing the question asked for
 * becomes "not found". A money, count or percent question needs a number; a date question that got a plain
 * number (an invoice number) has no date; an ID question (GSTIN, IFSC, PAN) needs a code, not a label.
 * Only shape is checked, never meaning, so a right answer of the right shape always passes.
 */
object ShapeGate {
    private val DIGIT = Regex("\\d")
    private val ONE_ROW = Regex("^1 [^:(]+\\([^)]*\\): (.+)$")
    private val LONG_NUMBER = Regex("(?<![\\d.,])\\d{5,}(?![\\d.,])")
    private val DATE = Regex(
        "\\b(\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|(19|20)\\d{2}|" +
            "jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|june?|july?|aug(ust)?|sep(t|tember)?|oct(ober)?|nov(ember)?|dec(ember)?|" +
            "monday|tuesday|wednesday|thursday|friday|saturday|sunday|today|tomorrow|yesterday|\\d{1,2}(:\\d{2})? ?(am|pm))\\b",
        RegexOption.IGNORE_CASE,
    )
    // "PAN" the card, not "Pan 40" the tablet: bare acronyms only in capitals, otherwise with "number"/"no".
    private val ID_WORD = Regex("\\b(GSTIN|IFSC|PAN|CIN|UPI ID)\\b|(?i)\\b(gstin|ifsc( code)?|(pan|cin|tan|gst|invoice|account|upi) ?(no\\.?|number|#|card|id))(?!\\w)")
    private val CODE = Regex("(?=[A-Za-z0-9@./-]*\\d)[A-Za-z0-9@][A-Za-z0-9@./-]{3,}")

    fun check(question: String, plan: QuestionPlan.Plan?, a: AnswerRecord): AnswerRecord {
        if (plan == null || a.outcome != Outcome.ANSWERED) return a
        val text = a.display.substringBefore("\nI'm not fully sure")
        val why = reason(question, plan, text) ?: return a
        val msg = "I couldn't find that in your documents."
        return AnswerRecord(Outcome.MISSING, msg, msg, checks = a.checks + AnswerCheck("type", false, "blocked: $why"))
    }

    private fun reason(q: String, plan: QuestionPlan.Plan, text: String): String? {
        if (plan.parts > 1 || plan.op == QuestionPlan.Op.YES_NO || plan.op == QuestionPlan.Op.MULTI) return null
        val line = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
        // A bare label ("Client:", "Bank Details:") is the question echoed back, not an answer.
        if (line.endsWith(":") && '\n' !in text.trim()) return "a label with no value"
        // "1 state name (District name: Gandhinagar): GUJARAT." — the value is what follows the last colon.
        // A count line ("60 citys: Mumbai, ...") leads with its number; a one-row cell line does not count anything.
        val value = ONE_ROW.matchEntire(line)?.groupValues?.get(1)
            ?: if (line.first().isDigit()) line else line.substringAfterLast(": ", line).ifBlank { line }
        if (ID_WORD.containsMatchIn(q) && !CODE.containsMatchIn(text)) return "no code for an ID question"
        val numeric = plan.kind == QuestionPlan.Kind.MONEY || plan.kind == QuestionPlan.Kind.PERCENT ||
            (plan.kind == QuestionPlan.Kind.QUANTITY && plan.op == QuestionPlan.Op.COUNT)
        if (numeric && !DIGIT.containsMatchIn(value) && !NUMBER_WORD.containsMatchIn(value)) return "no number for a ${plan.kind.name.lowercase()} question"
        if (plan.kind == QuestionPlan.Kind.DATE && LONG_NUMBER.containsMatchIn(value) && !DATE.containsMatchIn(value)) return "an ID number but no date for a date question"
        return null
    }

    private val NUMBER_WORD = Regex("\\b(no|none|zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|twenty|thirty|forty|fifty|hundred|thousand|lakh|crore|million|half|once|twice|free|nil)\\b", RegexOption.IGNORE_CASE)
}
