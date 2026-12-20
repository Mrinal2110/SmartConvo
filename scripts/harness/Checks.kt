import app.smartconvo.engine.Outcome
import java.io.File
import java.time.LocalDate

/**
 * One scoring rule for every 5-column set, used by both Dev and Reg so they can never disagree again.
 *
 * Expected column:
 *   a||b      any one of the alternatives must appear
 *   a&&b      every part must appear (inside one alternative)
 *   -         dore must say it can't find it: MISSING or UNSUPPORTED. A clarification or a
 *             "your documents disagree" reply is NOT a pass, because the user sees a guess.
 *   !x        dore answers, and never says x
 * Matching ignores case and thousands commas, so "56000" matches "56,000". A number must stand alone ("52" is not in "152").
 */
object Checks {
    private fun norm(s: String) = s.replace(",", "").replace(' ', ' ').lowercase()

    /** A whole number must stand alone ("52" is not in "152"); a decimal may begin a longer one (32.9 in 32.94, a rounding). */
    private fun has(a: String, x: String): Boolean =
        if (Regex("[\\d.]+").matches(x)) Regex("(?<![\\d.])" + Regex.escape(x) + (if ('.' in x) "" else "(?![\\d])")).containsMatchIn(a) else a.contains(x)

    fun answered(o: Outcome?) = o == Outcome.ANSWERED || o == Outcome.CALCULATED

    fun ok(expected: String, answer: String, outcome: Outcome?): Boolean {
        val a = norm(answer)
        return when {
            expected == "-" -> outcome == Outcome.MISSING || outcome == Outcome.UNSUPPORTED
            expected.startsWith("!") -> answered(outcome) && !a.contains(norm(expected.drop(1)))
            else -> expected.split("||").any { alt -> alt.split("&&").all { has(a, norm(it.trim())) } }
        }
    }

    /** A set may fix its own "today" with a line `# today: YYYY-MM-DD`, so date answers don't change with the calendar. */
    fun today(questions: File, default: LocalDate): LocalDate =
        questions.readLines().firstNotNullOfOrNull { Regex("^#\\s*today:\\s*(\\d{4}-\\d{2}-\\d{2})").find(it)?.groupValues?.get(1) }
            ?.let { LocalDate.parse(it) } ?: default
}
