package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerCheck
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Origin
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.table.Money
import app.smartconvo.engine.table.Transactions
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

/**
 * Every answer passes four checks before it is shown. They are plain rules, not a second model, so the reason
 * an answer passed or failed can always be traced.
 *
 * 1. Type: a name question gets a name, a phone question a phone number, an email question an email,
 *    an amount question a number, a date question a date. A wrong type is blocked.
 * 2. Evidence: the value stated must be in the cited text (citations themselves are checked by [Evidence]).
 *    A value that isn't there is blocked.
 * 3. Math: a statement's printed totals are recalculated from its rows. When they disagree, the answer that
 *    rests on them is shown as not sure, with both figures.
 * 4. Confidence gate: answers resting on an unclear scan or a page whose reading order is uncertain are shown
 *    as not sure, with the page to check. "Not sure" is always better than confidently wrong.
 */
object AnswerChecks {
    enum class Expect { NAME, PHONE, EMAIL, AMOUNT, DATE }

    const val TYPE = "Type"
    const val EVIDENCE = "Evidence"
    const val MATH = "Math"
    const val CONFIDENCE = "Confidence"

    fun expect(q: String): Expect? {
        val s = q.lowercase().replace('’', '\'')
        return when {
            EMAIL_Q.containsMatchIn(s) -> Expect.EMAIL
            PHONE_Q.containsMatchIn(s) -> Expect.PHONE
            NAME_Q.containsMatchIn(s) -> Expect.NAME
            // "When should he go to emergency?", "When should I take it?": the answer is a condition or a time of day, not a date.
            DATE_Q.containsMatchIn(s) && !Regex("^when (should|do|to|must|can)\\b.*\\b(go|come|return|call|rush|take|use|stop|eat|contact|see|visit|report)\\b").containsMatchIn(s) -> Expect.DATE
            AMOUNT_Q.containsMatchIn(s) -> Expect.AMOUNT
            else -> null
        }
    }

    fun apply(q: String, a: AnswerRecord, idx: LibraryIndex): AnswerRecord {
        if (a.outcome != Outcome.ANSWERED && a.outcome != Outcome.CALCULATED) return a
        val checks = mutableListOf<AnswerCheck>()

        // 1. Type
        val expect = expect(q)
        val value = (a.rawValue?.takeIf { it.isNotBlank() } ?: a.display).trim()
        val typeOk = expect?.let { typeFits(it, value, a, idx) || (value != a.display.trim() && typeFits(it, a.display.trim(), a, idx)) }
        checks += AnswerCheck(TYPE, typeOk, when {
            expect == null -> "no fixed type asked"
            typeOk == true -> "${expect.name.lowercase()} as asked"
            else -> "expected a ${expect.name.lowercase()}, got “${value.take(40)}”"
        })
        if (typeOk == false) return blocked(a, checks, missingFor(expect!!))

        // 2. Evidence: a stated raw value must be in the text it cites.
        // Only figures and identifiers are held to the letter: wording may be rephrased, numbers may not.
        val raw = a.rawValue?.takeIf { it.isNotBlank() && a.outcome == Outcome.ANSWERED && it.length <= 60 }
        val figures = raw?.let { r -> FIGURE.findAll(r).map { it.value.replace(",", "") }.filter { it.any(Char::isDigit) }.toList() }.orEmpty()
        val evidenceOk = when {
            a.citations.isEmpty() -> null
            figures.isEmpty() -> true
            // Printed there word for word ("05.11.2026" is a date, not the figures 05.11 and 2026).
            DATE_VALUE.matches(raw!!.trim()) && a.citations.any { c -> Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(raw!!) + "(?![\\p{L}\\p{N}])").containsMatchIn(c.blockText) } -> true
            else -> { val cited = a.citations.joinToString(" ") { it.blockText }.replace(",", ""); app.smartconvo.engine.math.ValueText.supported(raw!!, a.citations.joinToString(" ") { it.blockText }) && figures.all { f -> Regex("(?<![0-9])(?<![0-9]\\.)" + Regex.escape(f) + "(?![0-9]|\\.[0-9])").containsMatchIn(cited) || (YEAR.matches(f) && Regex("['’`]\\s?" + f.takeLast(2) + "(?!\\d)").containsMatchIn(cited)) } }
        }
        checks += AnswerCheck(EVIDENCE, evidenceOk, when (evidenceOk) {
            null -> "no source to check"
            true -> a.citations.first().shortLabel().lowercase().let { "text is on $it" }
            false -> "“$raw” is not in the cited text"
        })
        if (evidenceOk == false) return blocked(a, checks, "I couldn't confirm that in the document, so I won't guess.")

        // 3. Math: printed statement totals against their rows.
        val math = mathCheck(q, a, idx)
        checks += math?.first ?: AnswerCheck(MATH, null, "not a total")

        // 4. Confidence gate
        val doubts = mutableListOf<String>()
        math?.second?.let { doubts += it }
        val page = a.citations.firstOrNull()?.locator?.page
        for (c in a.citations) {
            val doc = idx.docById[c.docId] ?: continue
            val block = doc.blocks.getOrNull(c.blockOrdinal) ?: continue
            if (block.origin == Origin.OCR && (block.confidence ?: 1f) < OCR_SURE) doubts += "the scan is unclear here"
            if (c.locator.page != null && c.locator.page in doc.notes.uncertainOrderPages) doubts += "the page's reading order is uncertain"
        }
        val sure = doubts.isEmpty()
        checks += AnswerCheck(CONFIDENCE, sure, if (sure) "shown as sure" else doubts.distinct().joinToString("; "))
        if (sure) return a.copy(checks = checks)
        val where = page?.let { " Check page $it." } ?: " Check the source."
        val note = "I'm not fully sure: ${doubts.distinct().joinToString("; ")}.$where"
        return a.copy(
            confidence = Confidence.UNSURE,
            display = a.display.trimEnd() + "\n" + note,
            speech = a.speech.trimEnd() + " " + note,
            checks = checks,
        )
    }

    private fun blocked(a: AnswerRecord, checks: List<AnswerCheck>, text: String) =
        AnswerRecord(Outcome.MISSING, text, text, checks = checks + AnswerCheck(CONFIDENCE, false, "blocked before showing"))

    private fun missingFor(e: Expect) = when (e) {
        Expect.NAME -> "I couldn't find a name for that."
        Expect.PHONE -> "I couldn't find a phone number for that."
        Expect.EMAIL -> "I couldn't find an email address for that."
        Expect.AMOUNT -> "I couldn't find an amount for that."
        Expect.DATE -> "I couldn't find a date for that."
    }

    private fun typeFits(e: Expect, value: String, a: AnswerRecord, idx: LibraryIndex): Boolean = when (e) {
        Expect.EMAIL -> '@' in value
        Expect.PHONE -> {
            val m = PHONE.find(value)
            // A number that its own label calls an account, customer, card or IFSC number is not a phone.
            m != null && a.citations.none { c ->
                val before = c.blockText.substring(0, c.start.coerceIn(0, c.blockText.length)).takeLast(40)
                NOT_PHONE_LABEL.containsMatchIn(before.substringAfterLast('\n'))
            }
        }
        // A name has letters; a bare long number or an amount is never a name.
        Expect.NAME -> {
            val head = value.substringBefore('\n').trim().trimEnd('.')
            !(Regex("^[\\d\\s,.+/-]{6,}$").matches(head) || Regex("^(?:the\\s+)?[A-Za-z ]{0,30}(?:number|no\\.?|id)\\s+is\\s+[\\dX]{6,}", RegexOption.IGNORE_CASE).containsMatchIn(head))
        }
        // "How much was paid?" is not answered by "Paid on: 3 June 2026".
        Expect.AMOUNT -> DAY_WRITTEN.replace(value, " ").any(Char::isDigit) || NO_COST.containsMatchIn(value)
        Expect.DATE -> value.any(Char::isDigit) || DATE_WORDS.containsMatchIn(value) || AFTER_SPAN.containsMatchIn(value)
    }

    /** Statement totals ("TOTAL WITHDRAWAL: Rs. 75,432.72") recalculated from the statement's own rows. */
    private fun mathCheck(q: String, a: AnswerRecord, idx: LibraryIndex): Pair<AnswerCheck, String?>? {
        if (!TOTAL_Q.containsMatchIn(q.lowercase())) return null
        val doc: DocumentRevision = a.citations.firstOrNull()?.let { idx.docById[it.docId] } ?: return null
        val statements = Transactions.of(doc).filter { it.txns.size >= 2 }
        if (statements.isEmpty()) return null
        val debits = statements.flatMap { it.debits }.fold(BigDecimal.ZERO) { s, t -> s + t.amount.abs() }
        val credits = statements.flatMap { it.credits }.fold(BigDecimal.ZERO) { s, t -> s + t.amount }
        val text = doc.blocks.joinToString("\n") { it.text }
        val wantDebit = DEBIT_WORDS.containsMatchIn(q.lowercase())
        val printed = (if (wantDebit) PRINTED_DEBIT else PRINTED_CREDIT).find(text)?.groupValues?.get(1)?.let { Money.parse(it)?.value?.abs() }
            ?: return Pair(AnswerCheck(MATH, null, "no printed total to compare"), null)
        val rows = if (wantDebit) debits else credits
        return if (printed.compareTo(rows) == 0) {
            Pair(AnswerCheck(MATH, true, "rows add up to the printed total, ${money(printed)}"), null)
        } else {
            val note = "the printed total is ${money(printed)} but the rows add up to ${money(rows)}"
            Pair(AnswerCheck(MATH, false, note), note)
        }
    }

    private fun money(v: BigDecimal): String = "₹" + NumberFormat.getNumberInstance(Locale("en", "IN")).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }.format(v)

    private fun squash(s: String) = s.lowercase().replace(Regex("[\\s,]+"), "")

    private val YEAR = Regex("(?:19|20)\\d{2}")
    private val DATE_VALUE = Regex("(?i)\\d{1,4}[./ -](?:\\d{1,2}|[a-z]{3,9})[./ ,-]+\\d{2,4}")
    private val FIGURE = Regex("\\d[\\d,]*(?:\\.\\d+)?")
    private const val OCR_SURE = 0.8f

    private val EMAIL_Q = Regex("\\be-?mail\\b|\\bmail id\\b")
    private val PHONE_Q = Regex("\\b(?:phone|mobile|(?<!blood |white |red |packed |sickle )cell(?!s| count| volume)|telephone)(?: ?(?:no|number|num))?\\b|\\bcontact number\\b")
    private val NAME_Q = Regex("^(?:what(?:'s| is) )?(?:the |my |his |her )?(?:account ?holder(?:'s)?|holder(?:'s)?|customer|candidate|applicant|student|employee|tenant|nominee)?\\s*name\\??$|\\bwhose (?:statement|account|document|file|bill)\\b|\\b(?:account )?holder name\\b")
    private val DATE_Q = Regex("^(?:and |so |ok,? )?(?:when|what date|which date|by when)\\b|\\b(?:due date|date of)\\b")
    private val DAY_WRITTEN = Regex("(?i)\\b\\d{1,2}(?:st|nd|rd|th)?[ -](?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?,?[ -]\\d{2,4}\\b|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? \\d{1,2},? \\d{4}\\b|\\b\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{4}\\b")
    private val AMOUNT_Q = Regex("\\bhow much\\b(?! (?:(?:prior|advance|written|more|extra|longer) )?(?:notice|time|leave|warranty)\\b)|\\b(?:what(?:'s| is| was| were) the )?(?:total|balance|amount|price|cost|fee|fees|charge|charges|salary|rent|deposit|withdrawals?)\\b(?! (?:type|number|no|id|name|date)\\b)")
    private val TOTAL_Q = Regex("\\btotal\\b|\\bhow much (?:did i|was|were|have i)\\b|\\b(?:all|sum of) (?:the )?(?:withdrawals|deposits|debits|credits|spends?|spent)\\b")
    private val DEBIT_WORDS = Regex("withdraw|debit|spen[dt]|paid|out\\b|sent")
    private val PRINTED_DEBIT = Regex("(?i)total\\s+(?:withdrawals?|debits?|dr)\\s*[:\\-]?\\s*((?:rs\\.?|inr|₹)?\\s*[\\d,]+(?:\\.\\d{1,2})?)")
    private val PRINTED_CREDIT = Regex("(?i)total\\s+(?:deposits?|credits?|cr)\\s*[:\\-]?\\s*((?:rs\\.?|inr|₹)?\\s*[\\d,]+(?:\\.\\d{1,2})?)")
    private val PHONE = Regex("(?<!\\d)(?:\\+?\\d{1,3}[\\s-]?)?\\(?\\d{2,5}\\)?[\\s-]?\\d{3,5}[\\s-]?\\d{3,5}(?!\\d)")
    private val NOT_PHONE_LABEL = Regex("(?i)\\b(account|a/c|acct|ifsc|customer id|cust id|card|ckyc|cif|crn|policy|folio|loan|gstin|pan)\\b[^\\n]{0,20}$")
    private val NO_COST = Regex("(?i)\\b(free|nil|no charge|no fee|zero|none|waived|not charged)\\b")
    // "Review after 5 days": a span from now answers "when" as well as a date does.
    private val AFTER_SPAN = Regex("(?i)\\b(after|in|within)\\s+\\d+\\s*(days?|weeks?|months?|hours?)\\b")
    private val DATE_WORDS = Regex("(?i)\\b(today|tomorrow|yesterday|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|monday|tuesday|wednesday|thursday|friday|saturday|sunday|weekly|monthly|daily|every)\\w*")
}
