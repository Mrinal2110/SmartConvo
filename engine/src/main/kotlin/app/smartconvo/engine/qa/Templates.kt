package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.math.Dates
import app.smartconvo.engine.math.Numbers
import app.smartconvo.engine.math.ParsedDate
import app.smartconvo.engine.math.Quantity
import app.smartconvo.engine.math.Range
import app.smartconvo.engine.math.Identifiers
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Reviewed English response templates. Slots are bound only from validated fields or a
 * recorded calculation. Another language pack would supply its own implementation.
 */
object Templates {
    private fun rec(outcome: Outcome, text: String, block: AnswerRecord.() -> AnswerRecord = { this }) =
        AnswerRecord(outcome, text).block()

    fun empty() = rec(Outcome.CLARIFICATION, "Ask me something about your documents.")
    fun noDocuments() = rec(Outcome.MISSING, "Your library is empty. Import a PDF, DOCX or TXT file first.")
    fun reset() = rec(Outcome.ANSWERED, "Okay, starting a new conversation.")

    fun unsupported() = rec(
        Outcome.UNSUPPORTED,
        "I can look up amounts in your files. Financial forecasts, advice and general-knowledge questions are outside this assistant's scope.",
    )

    fun needSubject(what: String) = rec(Outcome.CLARIFICATION, "Whose $what do you mean? Please include a name.")
    fun needOperand(what: String) = rec(Outcome.CLARIFICATION, "Which value should I use for $what?")

    fun whichEntity(options: List<Entity>, field: String?, names: List<String>): AnswerRecord {
        if (names != options.map { it.name }) {
            return rec(Outcome.CLARIFICATION, "Which record do you mean?") { copy(options = names) }
        }
        val list = orList(names.map { "the $it".replace("the the ", "the ") })
        val text = if (field != null) "Do you mean the ${field.lowercase()} for $list?" else "Do you mean $list?"
        return rec(Outcome.CLARIFICATION, text) { copy(options = names) }
    }

    fun fact(subject: String?, pronoun: String?, f: Field): AnswerRecord {
        val label = labelPhrase(f.label)
        val value = f.value
        val possessive = when (pronoun) {
            "his", "he", "him" -> "His"
            "her", "she", "hers" -> "Her"
            "their", "they", "them" -> "Their"
            "its", "it" -> "Its"
            else -> null
        }
        val isBirth = Regex("birth|dob", RegexOption.IGNORE_CASE).containsMatchIn(f.label)
        val text = when {
            isBirth && subject != null -> "$subject was born on $value."
            possessive != null -> "$possessive $label is $value."
            subject != null -> "${possessiveOf(subject)} $label is $value."
            else -> "The $label is $value."
        }
        val ident = Identifiers.isIdentifier(value, f.label)
        return rec(Outcome.ANSWERED, text) {
            copy(
                subject = subject, field = f.label, rawValue = value, citations = listOf(f.citation),
                isIdentifier = ident,
            )
        }
    }

    fun identifierOwner(raw: String, f: Field, subject: String?): AnswerRecord {
        val text = if (subject != null) "$raw is the ${labelPhrase(f.label)} of $subject." else "$raw is listed as the ${labelPhrase(f.label)} in ${f.citation.docName}."
        return rec(Outcome.ANSWERED, text) {
            copy(subject = subject, field = f.label, rawValue = raw, citations = listOf(f.citation), isIdentifier = true)
        }
    }

    fun prose(span: ReaderSpan): AnswerRecord {
        val sentence = span.citation.spanText.trim()
        return rec(Outcome.ANSWERED, "According to ${span.citation.docName}: “$sentence”") {
            copy(rawValue = sentence, citations = listOf(span.citation))
        }
    }

    fun conflicting(fields: List<Field>): AnswerRecord {
        val parts = fields.map { "${it.citation.docName} lists ${it.value}" }
        val text = if (fields.map { it.citation.docId }.distinct().size == 1) {
            "I found different values for ${fields.first().label.lowercase()}: ${joinAnd(fields.map { it.value })}. Please check the source."
        } else "${joinAnd(parts).replaceFirstChar { it.uppercase() }}. Which document should I use?"
        return rec(Outcome.CONFLICTING, text) {
            copy(field = fields.first().label, citations = fields.map { it.citation }, options = fields.map { it.citation.docName })
        }
    }

    fun conflictingRanges(cits: List<Citation>): AnswerRecord {
        val parts = cits.map { "${it.docName} gives ${it.spanText}" }
        return rec(Outcome.CONFLICTING, "${joinAnd(parts)}. Which one should I use?") {
            copy(citations = cits, options = cits.map { it.docName })
        }
    }

    fun missing(subject: String?, field: String?, docs: List<DocumentRevision>): AnswerRecord {
        val where = docNames(docs)
        val what = field?.let { "${article(it)} $it" } ?: "that"
        val forWho = subject?.let { " for $it" } ?: ""
        val skipped = docs.filter { it.notes.skippedPages.isNotEmpty() }
        val note = if (skipped.isEmpty()) "" else " Note: " + skipped.joinToString(" ") {
            "${it.notes.skippedPages.size} page(s) of ${it.name} had no readable text, so the answer may be on a page I couldn't read."
        }
        return rec(Outcome.MISSING, "I couldn't find $what$forWho in $where.$note") {
            copy(subject = subject, field = field)
        }
    }

    fun missingIdentifier(raw: String, docs: List<DocumentRevision>) =
        rec(Outcome.MISSING, "I couldn't find $raw in ${docNames(docs)}.") { copy(rawValue = raw) }

    fun confirmIdentifier(raw: String, candidates: List<Citation>): AnswerRecord {
        val names = candidates.map { it.spanText }
        return rec(Outcome.CLARIFICATION, "I couldn't find $raw exactly. Did you mean ${orList(names)}?") {
            copy(rawValue = raw, citations = candidates, options = names)
        }
    }

    fun ambiguousDate(f: Field, d: ParsedDate.Ambiguous): AnswerRecord {
        val opts = d.options.map { Dates.display(it) }
        return rec(Outcome.CLARIFICATION, "The ${labelPhrase(f.label)} is written as ${d.raw}, which could mean ${orList(opts)}. Which is it?") {
            copy(field = f.label, rawValue = f.value, citations = listOf(f.citation), options = opts)
        }
    }

    fun cannotCalculate(reason: String, f: Field) =
        rec(Outcome.MISSING, reason) { copy(field = f.label, rawValue = f.value, citations = listOf(f.citation)) }

    fun age(subject: String, years: Long, from: LocalDate, ref: LocalDate, f: Field, tenure: Boolean): AnswerRecord {
        val text = if (tenure) "As of ${Dates.display(ref)}, $subject has completed $years ${plural(years, "year")} of service."
        else "As of ${Dates.display(ref)}, $subject is $years."
        return rec(Outcome.CALCULATED, text) {
            copy(
                subject = subject, field = f.label, rawValue = years.toString(), citations = listOf(f.citation),
                calculation = listOf(
                    "${f.label}: ${f.value} (${f.citation.label()})",
                    "Reference date: ${Dates.display(ref)} (this phone's local date)",
                    "Rule: completed years between ${Dates.display(from)} and ${Dates.display(ref)} = $years",
                ),
            )
        }
    }

    fun perPeriod(
        subject: String?, f: Field, q: Quantity, result: BigDecimal, unit: String?, target: String,
        factor: Pair<BigDecimal, Boolean>, rounded: Boolean,
    ): AnswerRecord {
        val shown = q.copy(unit = unit).display(result)
        val approx = if (rounded) "about " else ""
        val basis = "${q.display()} of ${labelPhrase(f.label)} per ${q.period}"
        val text = "That averages $approx$shown per $target, based on $basis."
        val op = if (factor.second) "÷" else "×"
        return rec(Outcome.CALCULATED, text) {
            copy(
                subject = subject, field = f.label, rawValue = Numbers.plain(result), citations = listOf(f.citation),
                calculation = listOfNotNull(
                    "${f.label}: ${f.value} (${f.citation.label()})",
                    "${Numbers.plain(q.amount)} $op ${Numbers.plain(factor.first)} = ${Numbers.plain(result)}${if (rounded) " (rounded to 2 decimal places)" else ""}",
                    "This is an average. It does not establish an accrual or payment schedule.",
                ),
            )
        }
    }

    fun percent(pct: BigDecimal, f: Field, q: Quantity, result: BigDecimal): AnswerRecord {
        val text = "${Numbers.plain(pct)}% of ${q.display()} is ${q.display(result)}."
        return rec(Outcome.CALCULATED, text) {
            copy(
                field = f.label, rawValue = Numbers.plain(result), citations = listOf(f.citation),
                calculation = listOf(
                    "${f.label}: ${f.value} (${f.citation.label()})",
                    "${Numbers.plain(q.amount)} × ${Numbers.plain(pct)} ÷ 100 = ${Numbers.plain(result)}",
                ),
            )
        }
    }

    fun expiry(f: Field, anchor: Field, start: LocalDate, end: LocalDate, amount: Long, unit: String): AnswerRecord {
        val text = "Calculated end date: ${Dates.display(end)}. The source gives “${f.value}” and “${anchor.value}”."
        return rec(Outcome.CALCULATED, text) {
            copy(
                field = f.label, rawValue = Dates.display(end), citations = listOf(f.citation, anchor.citation),
                calculation = listOf(
                    "${f.label}: ${f.value} (${f.citation.label()})",
                    "${anchor.label}: ${anchor.value} (${anchor.citation.label()})",
                    "${Dates.display(start)} + $amount $unit = ${Dates.display(end)} (calendar arithmetic)",
                    "The document defines the period; check it for whether the end date itself is covered.",
                ),
            )
        }
    }

    fun rangeResult(ok: Boolean, q: Quantity, r: Range, cite: Citation): AnswerRecord {
        val allowed = when {
            r.min != null && r.max != null -> "${Numbers.plain(r.min)} to ${q.copy(amount = r.max).display(r.max)}"
            r.max != null -> "${if (r.inclusive) "up to" else "below"} ${q.display(r.max)}"
            else -> "${if (r.inclusive) "at least" else "above"} ${q.display(r.min!!)}"
        }
        val text = if (ok) "Yes. ${cite.docName} allows $allowed, and ${q.display()} is within that range."
        else "No. ${cite.docName} allows $allowed, and ${q.display()} is outside that range."
        return rec(Outcome.CALCULATED, text) {
            copy(
                rawValue = if (ok) "yes" else "no", citations = listOf(cite),
                calculation = listOf("Source: “${cite.spanText}” (${cite.label()})", "Your value: ${q.display()}", "Within range: ${if (ok) "yes" else "no"}"),
            )
        }
    }

    // ---------------------------------------------------------------- helpers

    fun labelPhrase(label: String): String = label.trim().trimEnd(':').split(' ').joinToString(" ") { w ->
        if (w.length > 1 && w.all { !it.isLetter() || it.isUpperCase() }) w else w.lowercase()
    }

    private fun possessiveOf(name: String) = if (name.endsWith("s")) "$name'" else "$name's"
    private fun article(w: String) = if (w.first().lowercaseChar() in "aeiou") "an" else "a"
    private fun plural(n: Long, w: String) = if (n == 1L) w else "${w}s"
    private fun docNames(docs: List<DocumentRevision>) = when {
        docs.size == 1 -> docs.first().name
        else -> "the selected documents"
    }
    private fun orList(xs: List<String>) = when (xs.size) {
        0 -> ""; 1 -> xs[0]; else -> xs.dropLast(1).joinToString(", ") + " or " + xs.last()
    }
    private fun joinAnd(xs: List<String>) = when (xs.size) {
        0 -> ""; 1 -> xs[0]; else -> xs.dropLast(1).joinToString(", ") + " and " + xs.last()
    }
}
