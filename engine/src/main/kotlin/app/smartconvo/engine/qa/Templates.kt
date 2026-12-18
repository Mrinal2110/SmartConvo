package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.math.Dates
import app.smartconvo.engine.math.Numbers
import app.smartconvo.engine.math.ParsedDate
import app.smartconvo.engine.math.Quantity
import app.smartconvo.engine.math.Range
import app.smartconvo.engine.math.Spelling
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import app.smartconvo.engine.index.TimelineEntry

/**
 * Reviewed English response templates. Slots are bound only from validated fields or a
 * recorded calculation. Another language pack would supply its own implementation.
 */
object Templates {
    private fun rec(outcome: Outcome, text: String, speech: String = text, block: AnswerRecord.() -> AnswerRecord = { this }) =
        AnswerRecord(outcome, text, speech).block()

    fun empty() = rec(Outcome.CLARIFICATION, "Ask me something about your documents.")
    fun noDocuments() = rec(Outcome.MISSING, "Your library is empty. Import a PDF, DOCX or TXT file first.")
    fun emptyScope() = rec(Outcome.MISSING, "There are no documents here yet. Add some to this folder, or ask across all documents.")
    fun reset() = rec(Outcome.ANSWERED, "Okay, starting a new conversation.")

    fun unsupported() = rec(
        Outcome.UNSUPPORTED,
        "I can look up amounts in your files. Financial forecasts, advice and general-knowledge questions are outside this assistant's scope.",
    )

    fun needSubject(what: String) = rec(Outcome.CLARIFICATION, "Whose $what do you mean? Please include a name.")
    fun needOperand(what: String) = rec(Outcome.CLARIFICATION, "Which value should I use for $what?")

    fun needRecord() = rec(Outcome.CLARIFICATION, "Please choose one document or name the record to use for this calculation.")
    fun unverifiedRecord() = rec(Outcome.MISSING, "I couldn't verify which record this date belongs to.")

    /** [labels] tell options with the same name apart ("1. Ravi · staff.txt"). */
    fun whichEntity(options: List<app.smartconvo.engine.qa.Entity>, field: String?, labels: List<String>? = null): AnswerRecord {
        if (labels != null && labels.distinct().size == options.size && options.map { Text.normalize(it.name).trim() }.distinct().size < options.size) {
            val text = (if (field != null) "Which one do you mean for the ${field.lowercase()}? " else "Which one do you mean? ") + labels.joinToString("; ")
            return rec(Outcome.CLARIFICATION, text) { copy(options = labels) }
        }
        val names = options.map { it.name }.distinctBy { Text.normalize(it).trim() }
        val list = orList(names.map { "the $it".replace("the the ", "the ") })
        val text = if (field != null) "Do you mean the ${field.lowercase()} for $list?" else "Do you mean $list?"
        return rec(Outcome.CLARIFICATION, text) { copy(options = names) }
    }

    fun fact(subject: String?, pronoun: String?, f: Field): AnswerRecord {
        val label = labelPhrase(f.label)
        val value = f.value.trimEnd().trimEnd('.')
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
            // A whole sentence under a label ("Make-up Exams: There will be no make-up exams…") reads wrong as
            // "The make-up exams is There will be…": quote it instead.
            value.split(' ').size > 8 && value.firstOrNull()?.isUpperCase() == true -> "About the $label, the document says: $value."
            subject != null -> "${possessiveOf(subject)} $label is $value."
            else -> "The $label is $value."
        }
        val ident = Spelling.isIdentifier(value, f.label)
        return rec(Outcome.ANSWERED, text) {
            copy(
                subject = subject, field = f.label, rawValue = value, citations = listOf(f.citation),
                isIdentifier = ident, spelledValue = if (ident) Spelling.spell(value, value.any { it.isLowerCase() }) else null,
            )
        }
    }

    fun identifierOwner(raw: String, f: Field, subject: String?): AnswerRecord {
        val text = if (subject != null) "$raw is the ${labelPhrase(f.label)} of $subject." else "$raw is the ${labelPhrase(f.label)}."
        return rec(Outcome.ANSWERED, text) {
            copy(subject = subject, field = f.label, rawValue = raw, citations = listOf(f.citation), isIdentifier = true, spelledValue = Spelling.spell(raw))
        }
    }

    /**
     * An answer read from prose or a slide. A whole sentence from the document is shown as it is;
     * a table row or slide fragment is never pasted: the answer words are put into a short sentence
     * built from the question, and the source line stays in the evidence view.
     */
    fun prose(span: ReaderSpan, question: String = ""): AnswerRecord {
        val sentence = Phrasing.clean(span.citation.spanText)
        val answer = span.answer?.spanText?.let(Phrasing::clean)?.takeIf { it.isNotEmpty() && it != sentence }
            ?: Phrasing.answerIn(question, sentence)
        val cite = listOf(span.citation)
        // "Is there parking?": the whole short row ("6 cars and 30 bikes"), not only the span the model picked.
        Phrasing.thereIs(question, sentence)?.let { t -> return rec(Outcome.ANSWERED, t, t) { copy(rawValue = sentence, citations = cite) } }
        if (answer != null) {
            val text = Phrasing.sentence(question, answer)
                ?: if (Phrasing.isCleanSentence(sentence)) sentenceCase(sentence) else "${sentenceCase(answer)}."
            return rec(Outcome.ANSWERED, text, text) { copy(rawValue = answer, citations = cite) }
        }
        val text = sentenceCase(sentence)
        return rec(Outcome.ANSWERED, text, text) { copy(rawValue = sentence, citations = cite) }
    }

    /** Documents disagree: show every value with where it came from, and let the user choose. */
    fun conflicting(fields: List<Field>): AnswerRecord {
        val parts = fields.map { "${where(it.citation)} it's ${it.value}" }
        val text = "Your documents don't agree on this. ${joinAnd(parts).replaceFirstChar { it.uppercase() }}. Which one should I go with?"
        return rec(Outcome.CONFLICTING, text) {
            copy(field = fields.first().label, citations = fields.map { it.citation }, options = fields.map { it.citation.docName })
        }
    }

    /**
     * A newer version of the document answered; the older version's different value is mentioned once,
     * with its source kept under the evidence, so nothing is hidden.
     */
    fun withOlderVersion(answer: AnswerRecord, olderValue: String, older: Citation): AnswerRecord {
        val note = "An older version (${friendlyName(older.docName)}) says ${olderValue.trim().trimEnd('.')}."
        return answer.copy(display = answer.display.trimEnd() + " " + note, speech = answer.speech.trimEnd() + " " + note, citations = answer.citations + older)
    }

    fun conflictingPassages(spans: List<ReaderSpan>): AnswerRecord {
        val parts = spans.map { s -> "${where(s.citation)} it's ${(s.answer ?: s.citation).spanText.trim().trimEnd('.')}" }
        val cits = spans.map { it.citation }
        return rec(Outcome.CONFLICTING, "Your documents don't agree on this. ${joinAnd(parts).replaceFirstChar { it.uppercase() }}. Which one should I go with?") {
            copy(citations = cits, options = cits.map { it.docName })
        }
    }

    fun conflictingRanges(cits: List<Citation>): AnswerRecord {
        val parts = cits.map { "${where(it)} it's ${it.spanText}" }
        return rec(Outcome.CONFLICTING, "Your documents give different limits. ${joinAnd(parts).replaceFirstChar { it.uppercase() }}. Which one should I use?") {
            copy(citations = cits, options = cits.map { it.docName })
        }
    }

    fun missing(subject: String?, field: String?, docs: List<DocumentRevision>): AnswerRecord {
        val where = "your documents"
        val what = when {
            field != null && subject != null -> "${possessiveOf(subject)} $field"
            field != null -> "anything about $field"
            else -> "that"
        }
        val forWho = ""
        val skipped = docs.filter { it.notes.skippedPages.isNotEmpty() }
        val note = if (skipped.isEmpty()) "" else " Note: " + skipped.joinToString(" ") {
            "${it.notes.skippedPages.size} page(s) of ${friendlyName(it.name)} had no readable text, so the answer may be on a page I couldn't read."
        }
        return rec(Outcome.MISSING, "I couldn't find $what$forWho in $where.$note", "I couldn't find $what$forWho in $where.") {
            copy(subject = subject, field = field)
        }
    }

    fun missingIdentifier(raw: String, docs: List<DocumentRevision>) =
        rec(Outcome.MISSING, "I couldn't find $raw in your documents.") { copy(rawValue = raw) }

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
        val text = "${Numbers.plain(pct)}% of ${asWritten(f.value, q, q.amount)} is ${asWritten(f.value, q, result)}."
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
        val text = "The ${labelPhrase(f.label)} runs until ${Dates.display(end)}, which is $amount $unit after the ${labelPhrase(anchor.label)} of ${Dates.display(start)}."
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
        val text = if (ok) "Yes, ${q.display()} is fine. The allowed range is $allowed."
        else "No, ${q.display()} is outside the allowed range of $allowed."
        return rec(Outcome.CALCULATED, text) {
            copy(
                rawValue = if (ok) "yes" else "no", citations = listOf(cite),
                calculation = listOf("Source: “${cite.spanText}” (${cite.label()})", "Your value: ${q.display()}", "Within range: ${if (ok) "yes" else "no"}"),
            )
        }
    }

    // ---------------------------------------------------------------- dated entries

    fun needQuestion() = rec(Outcome.CLARIFICATION, "Which question should I answer? Please ask it again in full.")

    private fun entry(e: TimelineEntry) = "${role(e)} (${e.rangeText})"

    /** "Senior Analyst | Google" reads as "Senior Analyst at Google". */
    private fun role(e: TimelineEntry) = e.title.trim().replace(Regex("\\s*\\|\\s*"), " at ")

    /** "Google (2019 to 2023)": the organisation after "Role | Organisation", or the title, with years only. */
    fun shortEntry(e: TimelineEntry): String {
        val name = e.title.substringAfterLast('|').trim().ifEmpty { e.title.trim() }
        val years = when {
            e.end == null -> "${e.start.year} to now"
            e.end.year == e.start.year -> "${e.start.year}"
            else -> "${e.start.year} to ${e.end.year}"
        }
        return "$name ($years)"
    }

    fun timelineList(subject: String?, shown: List<TimelineEntry>, total: Int, year: Int?): AnswerRecord {
        // A short list only; the user can ask about any entry for details.
        val more = if (total > shown.size) " Plus ${total - shown.size} more." else ""
        val text = "Newest first: ${joinAnd(shown.map(::shortEntry))}.$more"
        return rec(Outcome.ANSWERED, text) { copy(subject = subject, citations = shown.map { it.citation }, rawValue = shown.joinToString("; ") { entry(it) }) }
    }

    fun timelineForYear(subject: String?, year: Int, covering: List<TimelineEntry>): AnswerRecord {
        val text = if (covering.size == 1) {
            val e = covering.single()
            if (subject != null) "In $year, $subject was ${role(e)}, ${e.rangeText}." else "In $year: ${role(e)}, ${e.rangeText}."
        } else {
            "In $year, ${subject?.let { "$it had" } ?: "there were"} ${covering.size} entries: ${covering.joinToString("; ") { entry(it) }}."
        }
        return rec(Outcome.ANSWERED, text) { copy(subject = subject, rawValue = covering.joinToString("; ") { entry(it) }, citations = covering.map { it.citation }) }
    }

    fun noEntryForYear(subject: String?, year: Int, all: List<TimelineEntry>, now: YearMonth): AnswerRecord {
        val earliest = all.minByOrNull { it.start }!!
        val latest = all.maxByOrNull { it.endOr(now) }!!
        val hint = when {
            year < earliest.start.year -> " The earliest entry starts in ${earliest.rangeText.substringBefore('–').substringBefore('-').trim()}: ${earliest.title}."
            year > latest.endOr(now).year -> " The latest entry is ${entry(latest)}."
            else -> " The entries around then are ${all.filter { it.endOr(now).year < year }.maxByOrNull { it.endOr(now) }?.let { entry(it) } ?: "none"} and ${all.filter { it.start.year > year }.minByOrNull { it.start }?.let { entry(it) } ?: "none"}."
        }
        val forWho = subject?.let { " for $it" } ?: ""
        return rec(Outcome.MISSING, "None of the dated entries$forWho cover $year.$hint") {
            copy(subject = subject, citations = listOf(earliest.citation, latest.citation).distinct())
        }
    }

    fun timelineDates(subject: String?, matched: List<TimelineEntry>): AnswerRecord {
        val text = if (matched.size == 1) {
            val e = matched.single()
            val range = e.rangeText.replace(Regex("\\s*[–—-]\\s*"), " to ")
            if (subject != null) "$subject was ${role(e)} from $range." else "${role(e)}: from $range."
        } else "${if (subject != null) "$subject has" else "There are"} ${matched.size} matching entries: ${matched.joinToString("; ") { entry(it) }}."
        return rec(Outcome.ANSWERED, text) { copy(subject = subject, rawValue = matched.joinToString("; ") { it.rangeText }, citations = matched.map { it.citation }) }
    }

    fun timelineDuration(subject: String?, e: TimelineEntry, now: YearMonth): AnswerRecord {
        val months = ChronoUnit.MONTHS.between(e.start, e.endOr(now))
        val y = months / 12; val m = months % 12
        val span = listOfNotNull(if (y > 0) "$y ${plural(y, "year")}" else null, if (m > 0 || y == 0L) "$m ${plural(m, "month")}" else null).joinToString(" and ")
        val text = "About $span${if (e.ongoing) " so far" else ""} (${e.rangeText}): ${role(e)}."
        return rec(Outcome.CALCULATED, text) {
            copy(
                subject = subject, rawValue = e.rangeText, citations = listOf(e.citation),
                calculation = listOf("Source: “${e.citation.spanText}” (${e.citation.label()})", "From ${e.start} to ${e.endOr(now)}${if (e.ongoing) " (today)" else ""}: $months months"),
            )
        }
    }

    fun noEntryFor(subject: String?, name: String, all: List<TimelineEntry>): AnswerRecord {
        val forWho = subject?.let { " for $it" } ?: ""
        val text = "I don't see $name in the history$forWho. It covers ${joinAnd(all.take(8).map(::shortEntry))}."
        return rec(Outcome.MISSING, text) { copy(subject = subject, citations = all.take(8).map { it.citation }) }
    }

    fun included(value: String, what: String, citation: Citation): AnswerRecord =
        rec(Outcome.ANSWERED, "For $value you get ${if (what.length > 1 && what[1].isLowerCase()) what.replaceFirstChar { it.lowercase() } else what}.") { copy(rawValue = what, citations = listOf(citation)) }

    fun noEarlierEntry(subject: String?, later: Boolean): AnswerRecord =
        rec(Outcome.ANSWERED, if (later) "That's the most recent entry${subject?.let { " for $it" } ?: ""}." else "That's the earliest entry${subject?.let { " for $it" } ?: ""}.")

    fun entryDescription(org: String, sentence: String, citation: Citation): AnswerRecord {
        val s = sentence.replaceFirstChar { it.lowercase() }
        val text = if (Regex("^(a|an|the)\\b", RegexOption.IGNORE_CASE).containsMatchIn(sentence)) "$org is $s." else "$org: ${sentence.replaceFirstChar { it.uppercase() }}."
        return rec(Outcome.ANSWERED, text) { copy(rawValue = sentence, citations = listOf(citation)) }
    }

    fun currentEntry(subject: String?, e: TimelineEntry, ongoing: Boolean): AnswerRecord {
        val since = e.rangeText.split(Regex("\\s*[–—-]\\s*|\\s+to\\s+")).first().trim()
        val text = when {
            ongoing && subject != null -> "$subject is currently ${role(e)}, since $since."
            ongoing -> "The current entry is ${role(e)}, since $since."
            subject != null -> "No entry is marked as current. $subject's most recent entry is ${entry(e)}."
            else -> "No entry is marked as current. The most recent is ${entry(e)}."
        }
        return rec(Outcome.ANSWERED, text) { copy(subject = subject, rawValue = e.title, citations = listOf(e.citation)) }
    }

    fun summary(subject: String?, span: Citation, latest: TimelineEntry?): AnswerRecord {
        val body = span.spanText.trim()
        val now = latest?.let { if (it.ongoing) " Current role: ${role(it)}, since ${it.rangeText.split(Regex("\\s*[–—-]\\s*")).first().trim()}." else " Most recent: ${entry(it)}." } ?: ""
        return rec(Outcome.ANSWERED, "$body$now", "$body$now") {
            copy(subject = subject, rawValue = body, citations = listOfNotNull(span, latest?.citation))
        }
    }

    // ---------------------------------------------------------------- whole-document questions

    fun docOverview(title: String, span: Citation, extra: Citation?, latest: TimelineEntry?): AnswerRecord {
        val body = span.spanText.trim()
        val more = extra?.spanText?.trim()?.let { " $it" } ?: ""
        val now = latest?.let { if (it.ongoing) " Current: ${role(it)}, since ${since(it)}." else " Most recent: ${entry(it)}." } ?: ""
        return rec(Outcome.ANSWERED, "It's about $title. $body$more$now", "It's about $title. $body$more$now") {
            copy(subject = title, rawValue = body, citations = listOfNotNull(span, extra, latest?.citation))
        }
    }

    fun docPurpose(title: String, span: Citation): AnswerRecord {
        val body = span.spanText.trim()
        return rec(Outcome.ANSWERED, sentenceCase(body), body) { copy(subject = title, rawValue = body, citations = listOf(span)) }
    }

    fun docFields(title: String, fields: List<Field>): AnswerRecord {
        val list = fields.joinToString("; ") { "${it.label}: ${it.value}" }
        return rec(Outcome.ANSWERED, "It's $title. $list.", "It's $title. $list.") {
            copy(subject = title, rawValue = list, citations = fields.map { it.citation })
        }
    }

    fun docAudience(title: String, who: String?, span: Citation): AnswerRecord {
        val body = span.spanText.trim()
        val text = if (who == null) sentenceCase(Phrasing.clean(body)) else "It's for $who."
        return rec(Outcome.ANSWERED, text, if (who != null) "It's for $who." else body) { copy(subject = title, rawValue = who ?: body, citations = listOf(span)) }
    }

    fun docLocation(title: String, place: String?, span: Citation): AnswerRecord {
        val body = span.spanText.trim()
        val text = if (place != null) "It's in $place. There's no street address given." else sentenceCase(Phrasing.clean(body))
        return rec(Outcome.ANSWERED, text, if (place != null) "It's in $place." else body) { copy(subject = title, rawValue = place ?: body, citations = listOf(span)) }
    }

    fun notFree(title: String, span: Citation, section: Boolean): AnswerRecord {
        val body = span.spanText.trim() + if (span.end < span.blockText.trimEnd().length) " …" else ""
        val prices = Phrasing.prices(span.blockText.ifBlank { body })
        val examples = if (prices.isEmpty()) "" else " Prices start at ${prices.first()}" + (if (prices.size > 1) ", for example ${joinAnd(prices.drop(1))}." else ".")
        val text = (if (section) "No, it isn't free." else "It isn't described as free.") + examples
        return rec(Outcome.ANSWERED, text, "It isn't described as free. $body") { copy(subject = title, rawValue = body, citations = listOf(span)) }
    }

    fun docSaysNothing(what: String, doc: DocumentRevision) =
        rec(Outcome.MISSING, "It doesn't say $what.")

    private fun since(e: TimelineEntry) = e.rangeText.split(Regex("\\s*[–—-]\\s*|\\s+to\\s+")).first().trim()

    fun section(title: String, body: List<Citation>): AnswerRecord {
        // Keep a spoken-length answer; the evidence sheet shows the full source blocks.
        val lines = body.map { Phrasing.clean(it.spanText).replace(Regex(":\\s+"), ": ") }.filter { it.isNotEmpty() }.let { ls ->
            val out = mutableListOf<String>(); var n = 0
            for (l in ls) { if (n >= 320) break; val cut = if (n + l.length > 320) l.take(320 - n).substringBeforeLast(' ') + " …" else l; out += cut; n += cut.length }
            out
        }
        val heading = title.lowercase().replaceFirstChar { it.uppercase() }
        return rec(Outcome.ANSWERED, "$heading: ${lines.joinToString("; ")}", lines.joinToString(". ")) {
            copy(rawValue = lines.joinToString("\n"), citations = body)
        }
    }

    // ---------------------------------------------------------------- verify and explain

    fun verdict(check: Check): AnswerRecord {
        val e = check.evidence
        return when (check.verdict) {
            Verdict.SUPPORTED -> rec(Outcome.ANSWERED, "${pick(e!!.spanText, "Yes, that's right.", "Yes, that's correct.", "Yes, it does say that.")} ${evidence(e)}", "Yes. ${evidence(e)}") {
                copy(rawValue = "yes", citations = listOf(e))
            }
            Verdict.CONTRADICTED -> rec(Outcome.ANSWERED, "${pick(e!!.spanText, "No, not quite. It actually says:", "No, that's not what it says. It says:", "No. It actually says:")} ${evidence(e)}", "No. It says: ${evidence(e)}") {
                copy(rawValue = "no", citations = listOf(e))
            }
            Verdict.NOT_MENTIONED -> rec(Outcome.MISSING, "I can't confirm that. Your documents don't mention it.")
        }
    }

    fun timelineVerdict(subject: String?, supported: Boolean, e: TimelineEntry): AnswerRecord {
        val range = e.rangeText.replace(Regex("\\s*[–—-]\\s*"), " to ")
        val fact = if (subject != null) "$subject was ${role(e)} from $range" else "${role(e)} ran from $range"
        val text = if (supported) "Yes. $fact." else "No. $fact."
        return rec(Outcome.ANSWERED, text) { copy(subject = subject, rawValue = if (supported) "yes" else "no", citations = listOf(e.citation)) }
    }

    fun notInTimeline(subject: String?, name: String, all: List<TimelineEntry>): AnswerRecord {
        val text = "No, your documents don't mention $name${subject?.let { " for $it" } ?: ""}."
        return rec(Outcome.MISSING, text) { copy(subject = subject, citations = all.take(8).map { it.citation }) }
    }

    /** "Explain the pricing": the section point by point, quoted as written. */
    fun explainSection(title: String, body: List<Citation>): AnswerRecord {
        // Table rows become "Item: price (what's included)"; header rows and page footers are left out.
        val lines = body.map { Phrasing.clean(it.spanText) }.filter { it.isNotEmpty() && !Phrasing.isTableChrome(it) }
            .map { Phrasing.priceLine(it) ?: it }
        val text = "Here's ${title.trim().lowercase().let { if (it.startsWith("the ")) it else "the $it" }}, point by point:\n" + lines.joinToString("\n") { "• $it" }
        return rec(Outcome.ANSWERED, text, lines.joinToString(". ")) { copy(rawValue = lines.joinToString("\n"), citations = body) }
    }

    /** "What does that mean?" after an answer: the whole passage it came from, or the working of a calculation. */
    fun explainLast(last: AnswerRecord, passage: Citation?): AnswerRecord {
        if (last.calculation.isNotEmpty()) {
            val text = "Here is how I worked it out:\n" + last.calculation.joinToString("\n") { "• $it" }
            return rec(Outcome.CALCULATED, text) { copy(calculation = last.calculation, citations = last.citations) }
        }
        val p = passage ?: return rec(Outcome.CLARIFICATION, "Which part should I explain? Ask about a word or a section of the document.")
        val full = p.blockText.trim()
        return rec(Outcome.ANSWERED, "Here's the full passage:\n“$full”", full) {
            copy(rawValue = full, citations = listOf(p.copy(start = 0, end = p.blockText.length)))
        }
    }

    // ---------------------------------------------------------------- helpers

    /** A computed amount written like the source value: "₹49,560" stays "₹4,956", not "4956". */
    private fun asWritten(source: String, q: Quantity, v: BigDecimal): String {
        val currency = Regex("^\\s*(₹|\\$|€|£|Rs\\.?\\s?|INR\\s?)").find(source)?.groupValues?.get(1)
        if (currency == null && q.unit != null) return q.display(v)
        val number = if (source.contains(',')) java.text.DecimalFormat("#,##0.##").format(v) else Numbers.plain(v)
        return (currency ?: "") + number
    }

    fun labelPhrase(label: String): String = label.trim().trimEnd(':').split(' ').joinToString(" ") { w ->
        if (w.length > 1 && w.all { !it.isLetter() || it.isUpperCase() }) w else w.lowercase()
    }

    private fun possessiveOf(name: String) = if (name.endsWith("s")) "$name'" else "$name's"
    private fun article(w: String) = if (w.first().lowercaseChar() in "aeiou") "an" else "a"
    private fun plural(n: Long, w: String) = if (n == 1L) w else "${w}s"
    /** "Leave-Policy.txt" → “Leave Policy”: a file name as a person would say it. */
    fun friendlyName(fileName: String): String {
        val stem = fileName.substringBeforeLast('.').replace(Regex("\\(\\d+\\)"), " ").replace(Regex("[-_]+"), " ").replace(Regex("\\s+"), " ").trim()
        return "“${stem.ifEmpty { fileName }}”"
    }

    /** "In “Leave Policy” (line 4),": used only when the answer depends on which document. */
    private fun where(c: Citation): String {
        val at = c.locator.describe()
        return "in ${friendlyName(c.docName)}" + (if (at.isBlank()) "," else " ($at),")
    }

    /** The evidence for a yes/no, as a tidy line: a sentence as written, a table row as "Item: price (…)". */
    private fun evidence(c: Citation): String {
        val t = Phrasing.clean(c.spanText).trimStart('•', '-', '*', ' ').trimEnd(':', ' ')
        val line = if (Phrasing.isCleanSentence(t)) t else (Phrasing.priceLine(t) ?: t.replace(Regex(":\\s+"), ": ")).trimEnd('.') + "."
        return line.replaceFirstChar { it.uppercase() }
    }

    private fun sentenceCase(s: String) = s.trim().replaceFirstChar { it.uppercase() }

    /** A little variety in fixed phrases, chosen by the evidence so the same answer always reads the same. */
    private fun pick(key: String, vararg options: String) = options[Math.floorMod(key.hashCode(), options.size)]
    private fun orList(xs: List<String>) = when (xs.size) {
        0 -> ""; 1 -> xs[0]; else -> xs.dropLast(1).joinToString(", ") + " or " + xs.last()
    }
    private fun joinAnd(xs: List<String>) = when (xs.size) {
        0 -> ""; 1 -> xs[0]; else -> xs.dropLast(1).joinToString(", ") + " and " + xs.last()
    }
}
