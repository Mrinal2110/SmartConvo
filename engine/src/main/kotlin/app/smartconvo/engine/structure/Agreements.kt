package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Leases, rental and other signed agreements: who the parties are, how many people the agreement covers,
 * who has signed it and when, the unit and address, the rent and the agreement date.
 *
 * Read from the document's own wording ("between you, the resident(s) ...: A, B, C and us, the owner: X")
 * and from e-sign "Signature Details" tables (Signer | IP address | Date signed). Every answer cites the
 * block it came from; when a part is not in the document the handler returns null and the general reader
 * gets its turn.
 */
object Agreements {
    data class Person(val name: String, val block: Block)
    data class Signature(val name: String, val signedAt: String, val block: Block)
    /** The lease term as written ("begins on the 8th day of December, 2026, and ends ... the 7th day of July, 2027"). */
    data class Term(val start: java.time.LocalDate, val end: java.time.LocalDate, val block: Block)

    data class Agreement(
        val doc: DocumentRevision,
        val residents: List<Person>,
        val owner: Person?,
        val signatures: List<Signature>,
        val unit: Pair<String, Block>?,
        val rent: Pair<String, Block>?,
        val date: Pair<String, Block>?,
        val term: Term? = null,
    ) {
        val isAgreement: Boolean get() = residents.isNotEmpty() || signatures.isNotEmpty()

        /** Each signer once, with the first time they signed. */
        val signers: List<Signature> get() = signatures.groupBy { norm(it.name) }.values.map { g -> g.first() }
    }

    private val cache = java.util.WeakHashMap<DocumentRevision, Agreement>()

    fun of(doc: DocumentRevision): Agreement = synchronized(cache) { cache.getOrPut(doc) { read(doc) } }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val s = q.lowercase().replace('’', '\'')
        val agreements = docs.map { of(it) }.filter { it.isAgreement }
        if (agreements.isEmpty()) return null
        // In a mixed chat only a question that names an agreement (or its people) is about one.
        if (agreements.size < docs.size && !AGREEMENT_WORDS.containsMatchIn(s)) return null
        val a = agreements.first()
        // "the signed document" names the document, it doesn't ask about signing.
        val t = s.replace(SIGNED_DOC, " ")
        return when {
            TOTAL_RENT_Q.containsMatchIn(s) && a.rent != null -> totalRent(a)
            a.term != null && TERM_Q.containsMatchIn(s) && !SIGNED_Q.containsMatchIn(t) -> term(a, s)
            APARTMENT_Q.containsMatchIn(t) && a.unit != null -> a.unit.let { (v, b) -> answered("$v.", listOf(cite(a.doc, b))) }
            SIGNED_Q.containsMatchIn(t) -> signed(a, t)
            COUNT_Q.containsMatchIn(s) -> count(a, s)
            WHO_Q.containsMatchIn(s) -> who(a, s)
            RENT_Q.containsMatchIn(s) -> a.rent?.let { (v, b) -> answered("The rent is $v.", listOf(cite(a.doc, b))) }
            UNIT_Q.containsMatchIn(s) -> a.unit?.let { (v, b) -> answered("$v.", listOf(cite(a.doc, b))) }
            DATE_Q.containsMatchIn(s) -> a.date?.let { (v, b) -> answered("It's dated $v.", listOf(cite(a.doc, b))) }
            else -> null
        }
    }

    // ------------------------------------------------------------------ answers

    private fun count(a: Agreement, s: String): AnswerRecord? {
        if (a.residents.isEmpty()) return null
        val n = a.residents.size
        val names = list(a.residents.map { it.name })
        val people = if (n == 1) "1 resident" else "$n residents"
        val cites = (a.residents.map { it.block } + listOfNotNull(a.owner?.block)).distinctBy { it.ordinal }.map { cite(a.doc, it) }
        val text = if (PARTIES.containsMatchIn(s) && a.owner != null)
            "There are ${n + 1} parties: $people ($names) and the owner, ${a.owner.name}."
        else "$people: $names." + (a.owner?.let { " The owner is ${it.name}." } ?: "")
        return answered(text.replaceFirstChar { it.uppercase() }, cites)
    }

    private fun who(a: Agreement, s: String): AnswerRecord? {
        if (OWNER.containsMatchIn(s)) return a.owner?.let { answered("The owner is ${it.name}.", listOf(cite(a.doc, it.block))) }
        if (a.residents.isEmpty()) return null
        val names = list(a.residents.map { it.name })
        val cites = (a.residents.map { it.block } + listOfNotNull(a.owner?.block)).distinctBy { it.ordinal }.map { cite(a.doc, it) }
        val text = if (PARTIES.containsMatchIn(s) && a.owner != null) "The parties are the residents $names, and the owner, ${a.owner.name}."
            else "The residents are $names."
        return answered(text, cites)
    }

    private fun signed(a: Agreement, s: String): AnswerRecord? {
        val signers = a.signers
        if (signers.isEmpty()) {
            // A form with signature lines but no e-sign record: say what is known, not a placeholder.
            return null
        }
        val named = signers.firstOrNull { sig -> norm(sig.name).split(' ').any { it.length >= 3 && Regex("\\b$it\\b").containsMatchIn(s) } }
        if (named != null && DID_Q.containsMatchIn(s)) {
            return answered("Yes, ${named.name} signed on ${named.signedAt}.", listOf(cite(a.doc, named.block)))
        }
        if (WHEN.containsMatchIn(s)) return signedWhen(a, signers)
        val shown = signers.take(StructureQuestions.MAX_LIST)
        val lines = shown.joinToString("\n") { "• ${it.name}, ${it.signedAt}" }
        val more = if (signers.size > shown.size) "\n+ ${signers.size - shown.size} more" else ""
        val head = when {
            WHEN.containsMatchIn(s) -> "It was signed by ${signers.size} ${if (signers.size == 1) "person" else "people"}:"
            YES_NO.containsMatchIn(s) -> "Yes, ${signers.size} ${if (signers.size == 1) "person has" else "people have"} signed it:"
            else -> "Signed by ${signers.size} ${if (signers.size == 1) "person" else "people"}:"
        }
        val speech = "$head " + shown.joinToString(", ") { "${it.name} on ${it.signedAt.substringBefore(' ')}" }
        return answered("$head\n$lines$more", shown.map { cite(a.doc, it.block) }, speech)
    }

    /** "When was it signed?": the date(s) first; who signed at what time only as detail. */
    private fun signedWhen(a: Agreement, signers: List<Signature>): AnswerRecord {
        val days = signers.map { it.signedAt.substringBefore(',').trim() }.distinct()
        val cites = signers.map { cite(a.doc, it.block) }
        if (days.size == 1) {
            val times = signers.map { it.signedAt.substringAfter(',', "").trim() }.filter { it.isNotEmpty() }
            val span = if (signers.size > 1 && times.size >= 2) " All ${signers.size} signatures are from that day, ${times.first()} to ${times.last()}." else ""
            return answered("It was signed on ${days[0]}.$span", cites, "It was signed on ${days[0]}.")
        }
        val lines = signers.take(StructureQuestions.MAX_LIST).joinToString("\n") { "• ${it.name}, ${it.signedAt}" }
        return answered("It was signed between ${days.first()} and ${days.last()}:\n$lines", cites, "It was signed between ${days.first()} and ${days.last()}.")
    }

    private fun term(a: Agreement, s: String): AnswerRecord {
        val t = a.term!!
        val c = listOf(cite(a.doc, t.block))
        val len = length(t)
        return when {
            START_Q.containsMatchIn(s) -> answered("The lease starts on ${pretty(t.start)}.", c)
            END_Q.containsMatchIn(s) -> answered("The lease ends on ${pretty(t.end)}.", c)
            else -> answered("The lease runs from ${pretty(t.start)} to ${pretty(t.end)}" + (len?.let { ", $it" } ?: "") + ".", c)
        }
    }

    /** Rent × whole months of the term, working shown; when the term isn't whole months, the parts without a made-up total. */
    private fun totalRent(a: Agreement): AnswerRecord? {
        val (rentText, rentBlock) = a.rent ?: return null
        val t = a.term ?: return answered("The rent is $rentText. The lease term isn't stated in a way I can total.", listOf(cite(a.doc, rentBlock)))
        val cites = listOf(cite(a.doc, rentBlock), cite(a.doc, t.block)).distinctBy { it.blockOrdinal }
        val months = wholeMonths(t)
        val m = Regex("^(\\D*?)([\\d,]+(?:\\.\\d+)?)").find(rentText) ?: return null
        val cur = m.groupValues[1]
        val amount = m.groupValues[2].replace(",", "").toBigDecimalOrNull() ?: return null
        if (months == null) return answered("The rent is $rentText, and the lease runs from ${pretty(t.start)} to ${pretty(t.end)} (${length(t)}). That isn't whole months, so there's no single total in the lease.", cites)
        val total = amount.multiply(java.math.BigDecimal(months)).setScale(amount.scale().coerceAtLeast(0), java.math.RoundingMode.HALF_UP)
        val shown = java.text.DecimalFormat(if (total.scale() > 0) "#,##0.00" else "#,##0").format(total)
        val each = rentText.substringBefore(" per month")
        return answered("The total rent is $cur$shown: $each a month × $months months (${pretty(t.start)} to ${pretty(t.end)}). Other charges are extra.", cites,
            "The total rent is $cur$shown, that is $each a month for $months months.")
    }

    /** Months covered when the term ends the day before a month-day matching its start (8 Dec to 7 Jul = 7). */
    private fun wholeMonths(t: Term): Long? {
        val m = java.time.temporal.ChronoUnit.MONTHS.between(t.start, t.end.plusDays(1))
        return m.takeIf { it > 0 && t.start.plusMonths(it) == t.end.plusDays(1) }
    }

    private fun length(t: Term): String? {
        wholeMonths(t)?.let { return if (it % 12 == 0L) "${it / 12} year${if (it == 12L) "" else "s"}" else "$it months" }
        val days = java.time.temporal.ChronoUnit.DAYS.between(t.start, t.end) + 1
        return if (days > 0) "$days days" else null
    }

    private fun pretty(d: java.time.LocalDate) = "${d.dayOfMonth} ${d.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)} ${d.year}"

    private fun list(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }

    // ------------------------------------------------------------------ reading

    private fun read(doc: DocumentRevision): Agreement {
        val text = doc.blocks.filter { it.kind != BlockKind.CELL }
        var residents = emptyList<Person>()
        var owner: Person? = null
        var unit: Pair<String, Block>? = null
        var rent: Pair<String, Block>? = null
        var date: Pair<String, Block>? = null
        var term: Term? = null
        val early = text.take(400)
        for ((i, b) in early.withIndex()) {
            val t = b.text.replace(Regex("\\s+"), " ")
            // A sentence can run on into the next block ("Apartment No. 188, at 9 Main St" | "(street address) in ...").
            val joined = (t + " " + (early.getOrNull(i + 1)?.text ?: "")).replace(Regex("\\s+"), " ")
            // Names typed on the lines after the label: read up to three blocks on.
            val run = (listOf(t) + early.drop(i + 1).take(3).map { it.text }).joinToString(" ").replace(Regex("\\s+"), " ")
            if (residents.isEmpty()) RESIDENTS.find(run)?.let { m ->
                val names = splitNames(m.groupValues[1])
                if (names.isNotEmpty()) residents = names.map { Person(it, b) }
            }
            if (owner == null) OWNER_LINE.find(t)?.let { m -> clean(m.groupValues[1]).takeIf { it.length >= 3 }?.let { owner = Person(it, b) } }
            if (unit == null) UNIT.find(joined)?.let { m ->
                val no = m.groupValues[1]
                val street = clean(m.groupValues[2])
                val city = m.groupValues.getOrNull(3)?.trim().orEmpty()
                val state = m.groupValues.getOrNull(4)?.trim().orEmpty()
                val zip = m.groupValues.getOrNull(5)?.trim().orEmpty()
                val place = listOf(city, listOf(state, zip).filter { it.isNotEmpty() }.joinToString(" ")).filter { it.isNotEmpty() }.joinToString(", ")
                unit = "Apartment $no at $street" + (if (place.isNotEmpty()) ", $place" else "") to b
            }
            if (rent == null) RENT.find(joined)?.let { m ->
                val cur = m.groupValues[1].let { c -> if (c == "$") "$" else if (c == "₹") "₹" else c.uppercase().trimEnd('.').let { u -> if (u == "RS") "Rs " else "$u " } }
                rent = "$cur${m.groupValues[2]} per month" to b
            }
            if (date == null) DATED.find(t)?.let { m -> date = m.groupValues[1].trim() to b }
            if (term == null) TERM.find(joined)?.let { m ->
                val g = m.groupValues
                val start = day(g[1], g[2], g[3]); val end = day(g[4], g[5], g[6])
                if (start != null && end != null && end.isAfter(start)) term = Term(start, end, b)
            }
        }
        return Agreement(doc, residents, owner, signatures(doc), unit, rent, date, term)
    }

    /** Rows of every table that has a "Signer" column and a date column. */
    private fun signatures(doc: DocumentRevision): List<Signature> {
        val out = mutableListOf<Signature>()
        val cells = doc.blocks.filter { it.kind == BlockKind.CELL && it.locator.table != null }
        for ((_, t) in cells.groupBy { it.locator.page to it.locator.table }) {
            val rows = t.groupBy { it.locator.row ?: 0 }.toSortedMap()
            val header = rows.values.firstOrNull() ?: continue
            val nameCol = header.firstOrNull { SIGNER_HEAD.matches(it.text.trim()) }?.locator?.column ?: continue
            val dateCol = header.firstOrNull { DATE_HEAD.containsMatchIn(it.text) }?.locator?.column ?: continue
            for ((_, r) in rows.entries.drop(1)) {
                val name = r.firstOrNull { it.locator.column == nameCol } ?: continue
                val at = r.firstOrNull { it.locator.column == dateCol }?.text?.trim() ?: continue
                val who = clean(name.text).replace(ROLE_TAIL, "").replace(Regex("^\\d+[.)]?\\s+"), "").trim()
                if (who.count { it.isLetter() } < 3 || !Regex("\\d").containsMatchIn(at)) continue
                out += Signature(who, tidyTime(at), name)
            }
        }
        return out
    }

    private fun splitNames(raw: String): List<String> =
        raw.split(Regex("\\s*(?:,|;|\\band\\b|&)\\s*")).map { clean(it) }
            .filter { n -> n.count { it.isLetter() } >= 3 && n.split(' ').size in 1..5 && !NOT_NAME.containsMatchIn(n) }
            .distinctBy { norm(it) }

    private fun clean(s: String): String = s.replace(app.smartconvo.engine.index.LibraryIndex.PLACEHOLDER, "")
        .replace(Regex("\\([^)]*\\)"), "").replace(Regex("\\s+"), " ").trim().trim(',', ';', '.', ':', ' ')

    /** "10/23/2026 08:04:11 AM" → "10/23/2026, 8:04 AM": seconds are noise in an answer. */
    private fun tidyTime(s: String): String {
        val m = Regex("^(\\S+)\\s+0?(\\d{1,2}):(\\d{2})(?::\\d{2})?\\s*([AaPp][Mm])?").find(s.trim()) ?: return s.trim()
        return "${m.groupValues[1]}, ${m.groupValues[2]}:${m.groupValues[3]}" + (m.groupValues[4].takeIf { it.isNotEmpty() }?.let { " ${it.uppercase()}" } ?: "")
    }

    private fun day(d: String, month: String, y: String): java.time.LocalDate? {
        val mi = MONTHS.indexOfFirst { month.lowercase().startsWith(it) }
        if (mi < 0) return null
        return runCatching { java.time.LocalDate.of(y.toInt(), mi + 1, d.toInt()) }.getOrNull()
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z ]"), "").trim()

    private val RESIDENTS = Regex("(?i)\\b(?:resident\\(s\\)|residents|tenant\\(s\\)|tenants|lessee\\(s\\)|lessees)(?!\\w)[^:]{0,80}:\\s*([^:]+?)(?=\\s+and us\\b|\\s+and the (?:owner|landlord|lessor)\\b|$)")
    private val OWNER_LINE = Regex("(?i)\\b(?:and )?(?:us, )?the (?:owner|landlord|lessor)\\s*:\\s*([^(;:]{3,80})")
    private val UNIT = Regex("(?i)\\bapartment no\\.?\\s*([\\w-]+)\\s*,?\\s*at\\s+(.+?)\\s*\\(street address\\)(?:\\s*in\\s+([A-Za-z .'-]+?)\\s*\\(city\\)\\s*,?\\s*([A-Za-z .]+?)\\s*,?\\s*(\\d{5,6}))?")
    private val RENT = Regex("(?i)\\byou will pay (\\$|rs\\.?|₹|inr)\\s*([\\d,]+(?:\\.\\d{2})?)\\s*(?:per month|/ ?month|monthly|(?=\\s*$))")
    // "begins on the 8th day of December , 2026 , and ends at 11:59 p.m. the 7th day of July , 2027"
    private val TERM = Regex("(?i)\\bterm\\b[^.]{0,60}?\\bbegins? on (?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: day)?(?: of)? ([A-Za-z]{3,9})\\s*,?\\s*(\\d{4})\\s*,?\\s*and ends?(?: at \\d{1,2}:\\d{2}\\s*[ap]\\.?\\s?m\\.?)?(?: on)? (?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: day)?(?: of)? ([A-Za-z]{3,9})\\s*,?\\s*(\\d{4})")
    private val DATED = Regex("(?i)\\bdate of (?:this |the )?(?:lease|rental|tenancy)?\\s*(?:contract|agreement)\\s*:\\s*((?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? \\d{1,2},? \\d{4}|\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4})")
    private val SIGNER_HEAD = Regex("(?i)signer(?:'s)?(?: name)?|signed by|signatory")
    private val DATE_HEAD = Regex("(?i)\\bdate\\b|\\bsigned (?:on|at)\\b|\\btime\\b")
    private val NOT_NAME = Regex("(?i)\\b(list|people|signing|contract|lease|agreement|owner|resident|residents|tenant|you|us|date|signed|signature|initials|name|here)\\b")
    private val ROLE_TAIL = Regex("(?i)\\s+(?:co-?applicant|primary|applicant|guarantor|co-?signer|authori[sz]ed agent|agent|owner|manager|witness)$")
    private val SIGNED_DOC = Regex("\\bsigned (?:lease|document|contract|agreement|copy|file|pdf|form)\\b")
    private val APARTMENT_Q = Regex("\\b(apartment|appartment|apt|unit|flat)(?: (?:no|number|#))?\\b|\\baddress\\b|^where\\b")

    private val AGREEMENT_WORDS = Regex("\\b(lease|rental|rent|tenan(?:t|ts|cy)|residents?|landlord|owner|lessor|lessee|agreement|contract|signed|sign(?:ed|ature|er|ers)?|apartment|flat|unit|parties|people)\\b")
    private val SIGNED_Q = Regex("\\b(signed|signatures?|signers?|signatory|signatories)\\b|\\bwho (?:has |have )?sign|\\bdid \\w+(?: \\w+)? sign\\b")
    private val DID_Q = Regex("^(?:did|has|have|is)\\b")
    private val YES_NO = Regex("^(?:has|have|is|did|was)\\b|\\bany ?one\\b|\\banybody\\b|\\bsomeone\\b")
    private val WHEN = Regex("\\bwhen\\b|\\bwhat (?:date|time|day)\\b")
    private val COUNT_Q = Regex("\\bhow many (?:parties|people|persons|tenants|residents|occupants|names|members|adults|signatories|lessees)\\b|\\b(?:number|no\\.?|count) of (?:parties|people|persons|tenants|residents|occupants|lessees)\\b")
    private val WHO_Q = Regex("\\b(?:who|which (?:people|persons)|list|names?)\\b.*\\b(parties|tenants?|residents?|lessees?|occupants|owner|landlord|lessor|people|persons)\\b|\\b(parties|tenants|residents) (?:in|on|of|under|named)\\b")
    private val PARTIES = Regex("\\bpart(?:y|ies)\\b")
    private val OWNER = Regex("\\b(owner|landlord|lessor|property manager)\\b")
    private val RENT_Q = Regex("\\b(?:what(?:'s| is)? (?:the )?(?:monthly )?rent|rent amount|how much (?:is )?(?:the )?rent|monthly rent|rent per month)\\b")
    private val UNIT_Q = Regex("\\b(apartment|appartment|apt|unit|flat|address|premises|which (?:apartment|unit|flat)|where)\\b")
    private val TOTAL_RENT_Q = Regex("\\btotal (?:rent|amount of rent|lease (?:amount|cost|value))\\b|\\brent\\b.*\\b(?:in total|altogether|for the (?:whole|entire|full) (?:lease|term)|over the (?:lease|term))\\b|\\b(?:whole|entire|full) lease\\b.*\\b(?:cost|rent)\\b")
    private val TERM_Q = Regex("\\blease term\\b|\\bterm of (?:the |this )?lease\\b|\\bhow long (?:is|does) (?:the |this |my )?(?:lease|contract|agreement|tenancy)\\b|\\b(?:lease|contract|tenancy) (?:period|duration|length)\\b|\\bwhen (?:does|will|is) (?:the |this |my )?(?:lease|contract|agreement|tenancy) (?:start|begin|end|expire|finish|over|up)\\b|\\b(?:start|end|expiry|expiration|move[- ]in|commencement) date\\b")
    private val START_Q = Regex("\\b(?:start|begin|starts|begins|commence\\w*|move[- ]in)\\b")
    private val END_Q = Regex("\\b(?:end|ends|expire\\w*|expiry|finish|over|up)\\b")
    private val DATE_Q = Regex("\\bdated\\b|\\bdate of (?:the |this )?(?:lease|contract|agreement|document)\\b|\\bwhen was (?:the |this |it )?(?:lease|contract|agreement|document)? ?(?:made|written|drawn|dated|created)\\b|\\bwhat(?:'s| is) the date\\b")
}
