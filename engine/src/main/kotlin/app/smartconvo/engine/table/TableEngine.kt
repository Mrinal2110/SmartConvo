package app.smartconvo.engine.table

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/**
 * Lab (slice 2): a deterministic engine for general tables (staff lists, marks, price lists, sales sheets).
 * It reads a question frame (operation, measure column, filters), works only on the cells, and cites every
 * cell it used. No model and no weights. Statements, invoices and fee charts stay with [TableQuestions],
 * which runs first; this engine answers only what that one does not.
 *
 * Operations: lookup, filter, count, sum, average, minimum, maximum, top N, group by and two-value comparison.
 */
object TableEngine {
    enum class Op { LOOKUP, LIST, COUNT, SUM, AVG, MAX, MIN, TOP, GROUP, COMPARE }

    private data class Col(val k: Int, val name: String, val tokens: Set<String>, val numeric: Boolean, val year: Boolean, val unique: Boolean)
    private data class Filter(val col: Col, val values: Set<String>, val shown: List<String>) // normalized cell values, any of
    private data class Cmp(val col: Col, val op: String, val v: BigDecimal)

    private val COUNT = Regex("(?i)^\\s*how many\\b|\\bnumber of\\b|\\bcount\\b")
    private val SUM = Regex("(?i)\\b(?:total|sum|altogether|combined|in all)\\b")
    private val AVG = Regex("(?i)\\b(?:average|mean|avg)\\b")
    private val MAX = Regex("(?i)\\b(?:highest|most|maximum|max|largest|biggest|greatest|best|top|latest|newest|recent(?:ly)?|last)\\b")
    private val MIN = Regex("(?i)\\b(?:lowest|least|minimum|min|smallest|cheapest|fewest|earliest|oldest|first|worst)\\b")
    private val TOP_N = Regex("(?i)\\b(?:top|best|highest|first)\\s+(\\d{1,2}|three|five|ten)\\b|\\b(\\d{1,2}|three|five|ten)\\s+(?:highest|top|best)\\b")
    private val BOTTOM_N = Regex("(?i)\\b(?:bottom|lowest|last)\\s+(\\d{1,2}|three|five|ten)\\b")
    private val GROUP = Regex("(?i)\\b(?:by|per|for each|each)\\s+(\\w+)")
    private val CMP = Regex("(?i)\\b(more than|greater than|above|over|at least|less than|below|under|at most|fewer than|>=|<=|>|<)\\s*(?:rs\\.?|₹|inr)?\\s*([\\d,]+(?:\\.\\d+)?)\\s*(%|k|lakh|lakhs|l)?")
    private val YEARS = Regex("\\b(?:19|20)\\d{2}\\b")
    private val COMPARE = Regex("(?i)\\bcompare\\b|\\bdifference between\\b|\\bversus\\b|\\bvs\\.?\\b")
    private val COUNT_GENERIC = setOf("rows", "entries", "records", "items", "lines", "listings", "properties", "places", "times", "people", "ones")
    private val HOW_MUCH = Regex("(?i)\\bhow much\\b|\\bcosts?\\b")
    private val STOP_COUNT = setOf("are", "were", "is", "was", "the", "there", "does", "did", "have", "has", "in", "of", "for", "with", "from", "and")
    private val WHO = Regex("(?i)^\\s*(?:who|whom|which|name|list|show)\\b")
    private val NUMBER_WORDS = mapOf("three" to 3, "five" to 5, "ten" to 10)

    /** Everyday words for common measure columns ("earns" asks about the salary). */
    private val CONCEPTS = mapOf(
        "earn" to setOf("salary", "pay", "income", "wage", "ctc", "earning"),
        "paid" to setOf("salary", "pay", "amount", "wage"),
        "cost" to setOf("price", "amount", "rate", "cost", "mrp"),
        "expensive" to setOf("price", "rate", "cost", "mrp"),
        "costly" to setOf("price", "rate", "cost", "mrp"),
        "cheap" to setOf("price", "rate", "cost", "mrp"),
        "cheapest" to setOf("price", "rate", "cost", "mrp"),
        "join" to setOf("joining", "join", "doj", "joined"),
        "score" to setOf("mark", "score", "total", "grade"),
        "sold" to setOf("sale", "sales", "quantity", "units"),
        "live" to setOf("location", "city", "address"),
        "based" to setOf("location", "city", "office"),
    )

    private fun lemma(t: String): String = when {
        t.length > 5 && t.endsWith("ing") -> t.dropLast(3)
        t.length > 4 && t.endsWith("ed") -> t.dropLast(2)
        t.length > 3 && t.endsWith("s") && !t.endsWith("ss") -> t.dropLast(1)
        else -> t
    }

    private fun words(s: String): Set<String> = Text.contentTokens(s).flatMap { listOf(it, lemma(it)) }.toSet()

    fun number(s: String): BigDecimal? {
        val t = s.trim().replace(CURRENCY_BEFORE, "").replace(MARK_AFTER, "").replace(",", "")
        return t.takeIf { PLAIN_NUMBER.matches(it) }?.toBigDecimalOrNull()
    }
    private val CURRENCY_BEFORE = Regex("(?i)^(?:rs\\.?|inr|₹|\\$|€|£)\\s*")
    private val MARK_AFTER = Regex("(?i)\\s*(?:/-|%)$")
    private val PLAIN_NUMBER = Regex("-?\\d+(?:\\.\\d+)?")
    private val SPACES = Regex("\\s+")

    private fun norm(s: String) = Text.normalize(s).replace(SPACES, " ").trim()

    fun answer(q: String, docs: List<app.smartconvo.engine.DocumentRevision>): AnswerRecord? {
        val tables = docs.flatMap { Tables.of(it) }.filter { it.hasHeader && it.rows.size >= 2 && it.columns.size >= 2 }
        if (tables.isEmpty()) return null
        // The question may arrive with "HRA" already spelled out ("house rent allowance"): its initials name the column too.
        val qWords = words(q) + Text.contentTokens(q).let { ts -> (2..4).flatMap { n -> ts.windowed(n).map { w -> w.joinToString("") { it.take(1) } } } }
        val ql = q.lowercase()
        val qTokens = Text.tokens(q)
        var best: Pair<DocTable, Int>? = null
        for (t in tables) {
            // Columns named, distinct cell values named, and the sheet's own title ("Sales Q1").
            val score = t.columns.count { c -> words(c).any { it in qWords || Synonyms.expand(it).any { s -> s in qWords } } } +
                cellPhrases(t).inside(qTokens).size +
                (t.title ?: t.rows.firstOrNull()?.cells?.firstNotNullOfOrNull { it }?.block?.section).orEmpty().let { words(it).count { w -> w in qWords } }
            if (score > 0 && (best == null || score > best.second)) best = t to score
        }
        val table = best?.first ?: return null
        return answerTable(q, ql, qWords, table, docs)
    }

    /** Every different cell that can name something: words, or a code such as "B2". */
    private fun cellPhrases(t: DocTable): PhraseIndex = t.once("cellPhrases") {
        PhraseIndex(t.rows.asSequence().flatMap { r -> r.cells.asSequence().filterNotNull().map { it.text } }.filter { v -> v.length >= 2 && (!v.any(Char::isDigit) || CODE.matches(v)) }.toCollection(LinkedHashSet()))
    }

    /** The most rows one answer spells out. The figure is always worked out from all of them; a phone can't show thousands. */
    private const val LISTED = 50

    /** The rows an answer rests on, in the sheet's order. Past [LISTED] it says how many more there are, so a cut list never looks whole. */
    private fun <T> listed(all: List<T>, separator: String = ", ", say: (T) -> String): String =
        all.take(LISTED).joinToString(separator) { say(it) } + if (all.size > LISTED) "${separator}and ${all.size - LISTED} more" else ""

    /** Works out now what the first question about [t] would otherwise wait for. */
    fun prepare(t: DocTable) {
        if (!t.hasHeader || t.rows.size < 2 || t.columns.size < 2) return
        cellPhrases(t)
        columns(t).filter { !it.numeric }.forEach { t.phrases(it.k) }
        rowNames(t)
    }

    /** Every word of the table's cells, singular, for "is this word anywhere in the sheet?". */
    private fun vocabulary(t: DocTable): Set<String> = t.once("vocabulary") { t.columns.indices.flatMapTo(HashSet()) { c -> t.distinct(c).asSequence().flatMap { words(it) }.map { it.removeSuffix("s") }.asIterable() } }

    /** The label column's names by their first word ("Meera" → Meera Iyer), as many times as they are printed. */
    private fun rowNames(t: DocTable): Map<String, List<String>> = t.once("rowNames") {
        val label = columns(t).let { cols -> cols.firstOrNull { !it.numeric && it.unique } ?: cols.firstOrNull { !it.numeric } }
        if (label == null) emptyMap() else t.rows.mapNotNull { it.text(label.k) }.filter { ' ' in it }.groupBy { Text.tokens(it.substringBefore(' ')).joinToString(" ") }
    }

    private fun columns(t: DocTable): List<Col> = t.once("columns") { readColumns(t) }
    private fun readColumns(t: DocTable): List<Col> = t.columns.mapIndexed { k, name ->
        val vals = t.rows.mapNotNull { it.text(k) }
        val nums = vals.mapNotNull { number(it) }
        val numeric = vals.isNotEmpty() && nums.size * 5 >= vals.size * 4
        val year = numeric && nums.all { it.scale() <= 0 && it.toInt() in 1900..2100 } || Regex("(?i)\\byear\\b").containsMatchIn(name) && numeric
        Col(k, name, words(name), numeric, year, vals.toSet().size == vals.size)
    }

    private fun mentions(c: Col, qWords: Set<String>): Boolean {
        if (c.tokens.any { it in qWords }) return true
        if (c.tokens.any { t -> Synonyms.expand(t).any { it in qWords } }) return true
        return CONCEPTS.any { (verb, cols) -> (verb in qWords) && c.tokens.any { it in cols } }
    }

    private fun answerTable(q: String, ql: String, qWords: Set<String>, t: DocTable, docs: List<app.smartconvo.engine.DocumentRevision>): AnswerRecord? {
        val cols = columns(t)
        // A serial-number column ("1.", "2.") tells the rows apart but names none of them.
        val serial = cols.filter { c -> t.rows.mapNotNull { it.text(c.k)?.trim() }.let { v -> v.isNotEmpty() && v.all { Regex("\\d{1,3}[.)]").matches(it) } } }.toSet()
        val label = cols.firstOrNull { !it.numeric && it.unique && it !in serial } ?: cols.firstOrNull { !it.numeric && it !in serial } ?: cols.firstOrNull { !it.numeric } ?: return null
        // Filters: cell values named in the question ("Sales", "Hyderabad", "Arjun Das").
        val filters = mutableListOf<Filter>()
        for (c in cols.filter { !it.numeric }) {
            // Short codes ("A", "B2") count only next to their column's name: "section A".
            val qt = Text.tokens(q)
            fun short(v: String) = v.length == 1 || (v.length == 2 && v.any(Char::isDigit))
            val hit = HashSet<String>()
            t.phrases(c.k).inside(qt).filterNotTo(hit, ::short)
            if (c == label) t.phrases(c.k).madeOf(qt.toSet()).filterNotTo(hit, ::short)
            t.once("codes${c.k}") { t.distinct(c.k).filter(::short) }.filterTo(hit) { v -> c.tokens.any { h -> Regex("(?i)\\b${Regex.escape(h)}\\s+${Regex.escape(v)}\\b").containsMatchIn(q) } }
            val named = if (hit.isEmpty()) emptyList() else t.distinct(c.k).filter { it in hit }
            if (named.isNotEmpty()) filters += Filter(c, named.map(::norm).toSet(), named)
        }
        val asked = PhraseIndex.outermost(Text.tokens(q), filters.flatMap { it.shown })
        filters.replaceAll { f -> f.shown.filter { it in asked }.let { left -> if (left.size == f.shown.size) f else Filter(f.col, left.map(::norm).toSet(), left) } }
        filters.removeAll { it.shown.isEmpty() }
        // A first name alone ("Meera") names one row when it is unique.
        if (filters.none { it.col == label }) {
            val qt = Text.tokens(q); val names = rowNames(t)
            // A first word such as "Al-Amin" is several words, so runs of up to four are looked up.
            val byFirst = (1..4).flatMap { n -> qt.windowed(n).map { it.joinToString(" ") } }.distinct().flatMap { names[it].orEmpty() }
            if (byFirst.size == 1) filters += Filter(label, setOf(norm(byFirst.single())), byFirst)
        }
        val cmp = CMP.find(ql)?.let { m ->
            var v = number(m.groupValues[2]) ?: return@let null
            when (m.groupValues[3].lowercase()) { "k" -> v *= BigDecimal(1000); "lakh", "lakhs", "l" -> v *= BigDecimal(100000) }
            val target = cols.filter { it.numeric && mentions(it, qWords) }.firstOrNull() ?: cols.filter { it.numeric && !it.year }.singleOrNull() ?: return@let null
            Cmp(target, m.groupValues[1].lowercase(), v)
        }
        val numericMentioned = cols.filter { it.numeric && mentions(it, qWords) }
        val textMentioned = cols.filter { !it.numeric && it != label && mentions(it, qWords) && filters.none { f -> f.col == it } }
        val groupCol = GROUP.findAll(ql).mapNotNull { m -> val w = words(m.groupValues[1]); cols.firstOrNull { c -> !c.numeric && c.tokens.any { it in w } } }.firstOrNull()

        // "What is Rahul Verma's basic pay?" over a sheet with no Rahul Verma: say so, never read another row.
        if (filters.isEmpty() && cmp == null && (numericMentioned.isNotEmpty() || textMentioned.isNotEmpty())) {
            POSSESSOR.find(q)?.groupValues?.get(1)?.takeIf { who -> who.split(' ').none { it.lowercase() in qWordsIgnored } }?.let { who ->
                val names = t.rows.mapNotNull { it.text(label.k) }
                if (names.none { n -> Text.containsPhrase(n, who) || Text.containsPhrase(who, n) } && docs.none { d -> d.blocks.any { b -> Text.containsPhrase(b.text, who) } }) {
                    val msg = "I couldn't find $who in ${t.title ?: t.doc.name}."
                    return AnswerRecord(Outcome.MISSING, msg, msg)
                }
            }
        }
        val op = when {
            COMPARE.containsMatchIn(ql) && filters.sumOf { it.values.size } >= 2 -> Op.COMPARE
            groupCol != null && (SUM.containsMatchIn(ql) || AVG.containsMatchIn(ql) || COUNT.containsMatchIn(ql) || numericMentioned.isNotEmpty()) -> Op.GROUP
            COUNT.containsMatchIn(ql) && !countsMeasure(ql, numericMentioned) -> Op.COUNT
            AVG.containsMatchIn(ql) && !(Regex("^\\s*(in |on )?(which|what)\\b").containsMatchIn(ql) && (MAX.containsMatchIn(ql) || MIN.containsMatchIn(ql)) && numericMentioned.any { c -> c.tokens.any { it in setOf("avg", "average", "mean") } }) -> Op.AVG
            TOP_N.containsMatchIn(ql) || BOTTOM_N.containsMatchIn(ql) -> Op.TOP
            SUM.containsMatchIn(ql) -> Op.SUM
            MAX.containsMatchIn(ql) && (numericMentioned.isNotEmpty() || WHO.containsMatchIn(ql)) -> Op.MAX
            MIN.containsMatchIn(ql) && (numericMentioned.isNotEmpty() || WHO.containsMatchIn(ql)) -> Op.MIN
            filters.isNotEmpty() || cmp != null -> if (pinsOneRow(t, filters, label) && (numericMentioned.isNotEmpty() || textMentioned.isNotEmpty())) Op.LOOKUP else Op.LIST
            else -> return null
        }
        // Nothing in the question points at this table: leave it to the other readers.
        if (filters.isEmpty() && cmp == null && numericMentioned.isEmpty() && textMentioned.isEmpty() && groupCol == null) return null

        var rows = matching(t, filters)
        if (op == Op.COMPARE) rows = t.rows.filter { r -> filters.any { f -> r.text(f.col.k)?.let(::norm) in f.values } }
        cmp?.let { c ->
            rows = rows.filter { r ->
                val v = r.text(c.col.k)?.let(::number) ?: return@filter false
                when (c.op) {
                    "more than", "greater than", "above", "over", ">" -> v > c.v
                    "at least", ">=" -> v >= c.v
                    "less than", "below", "under", "fewer than", "<" -> v < c.v
                    else -> v <= c.v
                }
            }
        }
        val measure = numericMentioned.firstOrNull { cmp == null || it != cmp.col } ?: numericMentioned.firstOrNull()
            ?: cmp?.col
            ?: if (op in setOf(Op.SUM, Op.AVG, Op.MAX, Op.MIN, Op.TOP, Op.GROUP, Op.COMPARE)) cols.filter { it.numeric && !it.year }.singleOrNull() else null
        // "Total paid by Chennai in 2018" is about that year's rows. A year that can't be tied to rows is said, never dropped.
        val yearsAsked = YEARS.findAll(ql.replace(CMP, " ")).map { it.value }.toSet()
            .filterNot { y -> filters.any { f -> f.shown.any { y in it } } || t.columns.any { y in it } || y in (t.title ?: "") || y in t.doc.name }.toSet()
        var yearPart = emptyList<String>()
        if (yearsAsked.isNotEmpty() && op in setOf(Op.SUM, Op.AVG, Op.COUNT, Op.GROUP, Op.LIST) && cmp?.col?.year != true) {
            val yc = cols.firstOrNull { it.year }?.k
            val dc = if (yc == null) RowLookup.dateColumn(t) else null
            if (yc == null && dc == null) {
                val text = "I can't tell which rows of ${t.title ?: t.doc.name} are from ${yearsAsked.joinToString(" or ")}."
                return AnswerRecord(Outcome.MISSING, text, text)
            }
            rows = rows.filter { r -> (if (yc != null) r.text(yc)?.trim()?.take(4) else r.text(dc!!)?.let(RowLookup::yearOf)) in yearsAsked }
            yearPart = listOf("${t.columns[yc ?: dc!!]}: ${yearsAsked.joinToString(" or ")}")
        }
        val noun = label.name.lowercase().let { if (it.endsWith("s")) it else it + "s" }
        val where = describe(filters.filter { it.col != label || op == Op.LIST }, cmp, yearPart)

        fun cite(r: TableRow, k: Int): Citation? = r.cells.getOrNull(k)?.let { c -> Citation(t.doc.docId, t.doc.revision, t.doc.name, c.block.ordinal, c.block.locator, 0, c.block.text.length, c.block.text) }
        fun name(r: TableRow) = r.text(label.k) ?: r.label
        fun rec(text: String, cites: List<Citation?>) = AnswerRecord(Outcome.ANSWERED, text, text.replace('\n', ' '), citations = cites.filterNotNull().distinct().take(12))

        // "What is Asha's blood group?" names one row but asks for something no column holds: say so,
        // never answer with the row's name or a neighbouring column.
        if (op == Op.LIST && cmp == null && rows.size == 1 && pinsOneRow(t, filters, label) && VALUE_Q.containsMatchIn(ql)) {
            val used = filters.flatMap { f -> f.shown.flatMap { words(it) } }.toSet()
            val left = qWords.filter { it !in used && it !in ASK_WORDS && it.length > 2 }
            if (left.isNotEmpty()) {
                val who = name(rows.single())
                // "How much is the Regular plan?": the table's one price column is what "how much" asks for.
                val heads = t.columns.flatMap { words(it) }.toSet()
                val price = t.columns.indices.filter { k -> words(t.columns[k]).any { it in CONCEPTS.getValue("cost") || it == "fee" || it == "charge" } && rows.single().text(k)?.any(Char::isDigit) == true }.singleOrNull()
                if (price != null && HOW_MUCH.containsMatchIn(ql) && left.all { it in heads || it == "much" })
                    return rec("$who: ${t.columns[price]} ${rows.single().text(price)!!.trim()}.", listOf(cite(rows.single(), price), cite(rows.single(), label.k)))
                val msg = "I couldn't find that for $who. ${t.title ?: t.doc.name} has: ${t.columns.joinToString(", ")}."
                return AnswerRecord(Outcome.MISSING, msg, msg, citations = listOfNotNull(cite(rows.single(), label.k)))
            }
        }
        // "How much was breakfast?": one row, and the table has one column of amounts ("Charge | Amount").
        if (op == Op.LIST && cmp == null && rows.size == 1 && pinsOneRow(t, filters, label) && HOW_MUCH.containsMatchIn(ql)) {
            val used = filters.flatMap { f -> f.shown.flatMap { words(it) } }.toSet()
            val amount = cols.filter { it.numeric && !it.year }.singleOrNull()?.takeIf { c -> c.tokens.any { it in setOf("amount", "price", "cost", "fee", "charge", "total") } }
            val value = amount?.let { rows.single().text(it.k) }?.trim()
            if (amount != null && value != null && value.any(Char::isDigit) && qWords.all { it in used || it in ASK_WORDS || it == "much" || it.length <= 2 })
                return rec("${name(rows.single())}: ${amount.name} $value.", listOf(cite(rows.single(), amount.k), cite(rows.single(), label.k)))
        }
        if (rows.isEmpty()) return AnswerRecord(Outcome.MISSING, "No ${noun} in ${t.title ?: "the table"} match$where.", "No ${noun} match$where.")
        return when (op) {
            Op.LIST -> {
                val show = textMentioned.firstOrNull()
                // "Who hosted the Tamil season?" filtered on Language and listing the Language column: the list only repeats the key
                // ("5 seasons (Language: Tamil): Tamil, Tamil, …"). That answers nothing.
                // "Who won the Kannada seasons?" filtered on Language, listing the Premiere column because it is the first unique one:
                // the rows' names are not what was asked. A plain list answers only "which …" / "list …" questions, or "who" over names.
                val personLabel = label.tokens.any { it in setOf("name", "names", "employee", "person", "student", "member", "contestant", "player", "candidate", "customer", "who") }
                val listAsk = Regex("^\\s*(which|list|name|show|give|what are|what were)\\b").containsMatchIn(ql) || Regex("^\\s*how many( [a-z]+){1,2} (are|were|is|was|exist|have there been)\\b").containsMatchIn(ql) || (WHO.containsMatchIn(ql) && personLabel) ||
                    (Regex("^\\s*when\\b").containsMatchIn(ql) && label.tokens.any { it in setOf("date", "day", "year", "month") })
                if (show == null && cmp == null && filters.none { it.col == label } && label.tokens.none { it in qWords } && !listAsk) {
                    val text = "I couldn't find that in ${t.title ?: t.doc.name}. It has: ${t.columns.joinToString(", ")}."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
                // The same holds with a bracket value the question never asked for ("Telugu (16-Jul-17), Telugu (…)" for a host question),
                // and with two spellings of the key repeated ("X, Y, X, Y").
                val names = rows.map { norm(name(it)) }
                val keyOnly = filters.filter { it.col == label }.flatMap { it.values }.toSet()
                // A word the bracket column shares with another column ("season" in Season and Season Premiere) does not ask for it.
                val showAsked = show != null && show.tokens.any { w -> w in qWords && cols.none { o -> o != show && w in o.tokens } }
                // "Who hosted the Tamil season?" reaching Season Start Date only through "season", which seven columns share: the bracket
                // column was never asked for, so the list ("Person 11 (25-Jun-17), …") answers nothing. A count still stands: the number is what was asked.
                if (show != null && !showAsked && cmp == null && !Regex("^\\s*how many\\b").containsMatchIn(ql)) {
                    val text = "I couldn't find that in ${t.title ?: t.doc.name}. It has: ${t.columns.joinToString(", ")}."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
                if (!showAsked && cmp == null && (names.size == 1 || names.distinct().size < names.size) && keyOnly.isNotEmpty() && names.all { it in keyOnly }) {
                    val text = "I couldn't find that in ${t.title ?: t.doc.name}. It has: ${t.columns.joinToString(", ")}."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
                val items = rows.map { r -> name(r) + (show?.let { s -> r.text(s.k)?.let { " ($it)" } } ?: "") + (cmp?.let { c -> r.text(c.col.k)?.let { " — ${fmt(number(it)!!)}" } } ?: "") }
                // Every row says the same ("Kannada (Pune)" five times, one per contestant): say it once.
                if (show != null && cmp == null && rows.size > 1 && items.distinct().size == 1 && rows.mapNotNull { it.text(show.k) }.distinct().size == 1) {
                    val r = rows.first()
                    return rec("${name(r)}: ${show.name} ${r.text(show.k)} (the same on all ${rows.size} rows).", listOf(cite(r, show.k), cite(r, label.k)))
                }
                rec("${rows.size} ${if (rows.size == 1) noun.removeSuffix("s") else noun}$where: ${listed(items) { it }}.", rows.take(LISTED).flatMap { r -> listOf(cite(r, label.k)) + filters.map { cite(r, it.col.k) } + listOfNotNull(cmp?.let { cite(r, it.col.k) }) })
            }
            Op.LOOKUP -> {
                val all = (numericMentioned + textMentioned).distinct()
                val overlap = { c: Col -> c.tokens.count { it in qWords } }
                val bestOverlap = all.maxOf(overlap)
                val targets = all.filter { overlap(it) == bestOverlap }
                // "How much has been paid out on loan X?" reaching Loans Held, Loan Type and Loan Status only through "loan": the question
                // picks no column, because the only words that reach them are the key column's own.
                val keyWords = filters.flatMap { it.col.tokens }.toSet()
                if (targets.size > 2 && targets.all { c -> c.tokens.filter { it in qWords }.all { it in keyWords } }) {
                    val text = "I couldn't tell which column you mean. ${t.title ?: t.doc.name} has: ${targets.joinToString(", ") { it.name }}."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
                val r = rows.singleOrNull() ?: return rec(listed(rows, "; ") { r -> name(r) + ": " + targets.joinToString(", ") { c -> "${c.name} ${show(r, c)}" } } + ".", rows.take(LISTED).flatMap { r -> targets.map { cite(r, it.k) } })
                // The row is there but the asked cell is empty ("Capital" for Jammu and Kashmir): say the table leaves it blank, never "(blank)".
                if (targets.all { r.text(it.k).isNullOrBlank() }) {
                    val text = "The table leaves ${targets.joinToString(" and ") { it.name }} blank for ${name(r)}."
                    return AnswerRecord(Outcome.MISSING, text, text, citations = listOfNotNull(cite(r, label.k)))
                }
                rec("${name(r)}: " + targets.joinToString(", ") { c -> "${c.name} ${show(r, c)}" } + ".", targets.map { cite(r, it.k) } + cite(r, label.k))
            }
            Op.COUNT -> {
                // "How many electric cars does Hyundai make?" over a table where nothing says electric: counting Hyundai's rows drops the
                // qualifier. When the counted thing has a qualifier, every word of it must be somewhere in the table, its title or its file name.
                // A bare noun ("transactions", "respondents") names what the rows are, which tables seldom spell out.
                val counted = Regex("^\\s*how many\\s+([a-z]+(?:\\s+[a-z]+)?)").find(ql)?.groupValues?.get(1)?.let { words(it) }.orEmpty()
                    .filter { it.length >= 3 && it !in COUNT_GENERIC && it + "s" !in COUNT_GENERIC && it !in STOP_COUNT }
                val seenWords = (t.columns + listOfNotNull(t.title, t.doc.name)).flatMap { words(it) }.map { it.removeSuffix("s") }.toSet()
                val unseen = counted.filter { w -> w.removeSuffix("s") !in seenWords && w.removeSuffix("s") !in vocabulary(t) }
                if (unseen.isNotEmpty() && counted.size >= 2) {
                    val text = "I couldn't find ${unseen.joinToString(" ")} in ${t.title ?: t.doc.name}, so I can't count them."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
                rec("${rows.size} ${if (rows.size == 1) noun.removeSuffix("s") else noun}$where: ${listed(rows) { name(it) }}.", rows.take(LISTED).flatMap { r -> listOf(cite(r, label.k)) + filters.map { cite(r, it.col.k) } })
            }
            Op.SUM, Op.AVG -> {
                val m = measure ?: return null
                val vals = rows.mapNotNull { r -> r.text(m.k)?.let(::number)?.let { r to it } }
                if (vals.isEmpty()) return null
                val total = vals.fold(BigDecimal.ZERO) { a, p -> a + p.second }
                val v = if (op == Op.SUM) total else total.divide(BigDecimal(vals.size), 2, RoundingMode.HALF_UP).stripTrailingZeros()
                val what = if (op == Op.SUM) "Total" else "Average"
                val missing = rows.size - vals.size
                rec("$what ${m.name}$where: ${fmt(v)} (from ${vals.size} ${noun}: ${listed(vals) { "${name(it.first)} ${fmt(it.second)}" }})" +
                    (if (missing > 0) ". $missing had no value and were left out." else "."), vals.take(LISTED).map { cite(it.first, m.k) })
            }
            Op.MAX, Op.MIN, Op.TOP -> {
                // "Which city had the most transactions?" must not pick City Tier through "city", the label's own word: the measure is
                // the numeric column with the most question words outside the label's. A tie between two columns is a guess.
                val cand = cols.filter { it.numeric && !it.year && it != label }
                // "Which city …" over City and City Tier: the asked column's word is no reason to rank by the other.
                val which = Regex("^\\s*(?:which|what)\\s+([a-z]+)").find(ql)?.groupValues?.get(1)?.let { words(it) }.orEmpty().filter { w -> cols.any { !it.numeric && it.tokens == setOf(w) } }
                val own = label.tokens + which
                val hits = { c: Col -> c.tokens.count { it in qWords && it !in own && it.length > 1 } }
                // Reached by the label's or the asked column's word alone: the table has no figure for what was asked.
                if (cand.none { hits(it) > 0 } && measure != null && measure.tokens.any { it in qWords } && measure.tokens.filter { it in qWords }.all { it in own }) {
                    val text = "I couldn't find a figure for that in ${t.title ?: t.doc.name}. It has: ${t.columns.joinToString(", ")}."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
                val best = cand.maxOfOrNull(hits) ?: 0
                val m = if (best > 0) {
                    // "volume" over "Volume (in Mn.)" and "Avg. Daily Volume (in Mn.)": the column that says nothing more is the one meant.
                    val tied = cand.filter { hits(it) == best }
                    val extra = { c: Col -> words(c.name.replace(Regex("\\(.*?\\)"), " ")).count { it !in qWords } }
                    val top = tied.filter { c -> extra(c) == tied.minOf(extra) }
                    if (top.size > 1) {
                        val text = "I couldn't tell which figure you mean. ${t.title ?: t.doc.name} has: ${top.joinToString(", ") { it.name }}."
                        return AnswerRecord(Outcome.MISSING, text, text)
                    }
                    top.single()
                } else measure ?: cols.filter { it.numeric }.singleOrNull() ?: return null
                // "… in 2022": keep only that year's rows. A year the table can't scope to is not ignored.
                var rows = rows
                val years = YEARS.findAll(ql).map { it.value }.toSet()
                if (years.isNotEmpty() && !m.year) {
                    val yc = cols.firstOrNull { it.year && it != m }
                    val named = t.columns.any { c -> years.any { y -> c.contains(y) || Regex("(?<!\\d)${y.takeLast(2)}(?!\\d)").containsMatchIn(c) } }
                    if (yc != null) {
                        rows = rows.filter { r -> r.text(yc.k)?.trim()?.let { v -> years.any { v.startsWith(it) } } == true }
                        if (rows.isEmpty()) {
                            val text = "${t.title ?: t.doc.name} has no rows for ${years.joinToString(" or ")}."
                            return AnswerRecord(Outcome.MISSING, text, text)
                        }
                    } else if (!named && t.rows.none { r -> r.cells.any { c -> c != null && years.any { y -> c.text.contains(y) } } }) {
                        val text = "${t.title ?: t.doc.name} doesn't break its figures down by year, so I can't say for ${years.joinToString(" or ")}."
                        return AnswerRecord(Outcome.MISSING, text, text)
                    }
                }
                val vals = rows.mapNotNull { r -> r.text(m.k)?.let(::number)?.let { r to it } }
                if (vals.isEmpty()) return null
                val low = op == Op.MIN || BOTTOM_N.containsMatchIn(ql) || (op == Op.TOP && MIN.containsMatchIn(ql) && !MAX.containsMatchIn(ql))
                val sorted = if (low) vals.sortedBy { it.second } else vals.sortedByDescending { it.second }
                if (op == Op.TOP) {
                    val n = (TOP_N.find(ql) ?: BOTTOM_N.find(ql))!!.groupValues.drop(1).first { it.isNotEmpty() }.let { it.toIntOrNull() ?: NUMBER_WORDS.getValue(it.lowercase()) }
                    val top = sorted.take(n)
                    return rec("${if (low) "Lowest" else "Top"} ${top.size} by ${m.name}$where:\n" + top.mapIndexed { i, p -> "${i + 1}. ${name(p.first)}: ${show(p.first, m)}" }.joinToString("\n"), top.map { cite(it.first, m.k) })
                }
                val edge = sorted.first().second
                val tied = sorted.takeWhile { it.second.compareTo(edge) == 0 }
                val word = if (m.year) (if (low) "earliest" else "latest") else (if (low) "lowest" else "highest")
                val who = listed(tied, " and ") { name(it.first) }.replace(" and and ", " and ")
                rec((if (tied.size > 1) "Tied for the $word ${m.name}$where: $who (${show(tied.first().first, m)})." else "$who has the $word ${m.name}$where: ${show(tied.first().first, m)}."),
                    tied.flatMap { listOf(cite(it.first, m.k), cite(it.first, label.k)) })
            }
            Op.GROUP -> {
                val g = groupCol ?: return null
                val m = measure
                val groups = rows.groupBy { it.text(g.k) ?: "(blank)" }
                val lines = groups.map { (k, rs) ->
                    if (m == null || COUNT.containsMatchIn(ql)) "$k: ${rs.size}"
                    else {
                        val vs = rs.mapNotNull { it.text(m.k)?.let(::number) }
                        val tot = vs.fold(BigDecimal.ZERO, BigDecimal::add)
                        "$k: " + fmt(if (AVG.containsMatchIn(ql) && vs.isNotEmpty()) tot.divide(BigDecimal(vs.size), 2, RoundingMode.HALF_UP).stripTrailingZeros() else tot)
                    }
                }
                val what = when { m == null || COUNT.containsMatchIn(ql) -> "Number of $noun"; AVG.containsMatchIn(ql) -> "Average ${m.name}"; else -> "Total ${m.name}" }
                rec("$what by ${g.name}$where:\n" + listed(lines, "\n") { it }, rows.mapNotNull { r -> m?.let { cite(r, it.k) } ?: cite(r, g.k) })
            }
            Op.COMPARE -> {
                val m = measure ?: return null
                val vals = rows.mapNotNull { r -> r.text(m.k)?.let(::number)?.let { r to it } }
                if (vals.size != 2) return null
                val (a, b) = vals
                val diff = (a.second - b.second).abs()
                rec("${name(a.first)}: ${show(a.first, m)}; ${name(b.first)}: ${show(b.first, m)}. Difference: ${fmt(diff)}.", vals.map { cite(it.first, m.k) })
            }
        }
    }

    /** The filters name exactly one row through a column whose values are all different (a name, a flat, a vehicle). */
    private fun pinsOneRow(t: DocTable, filters: List<Filter>, label: Col): Boolean =
        filters.any { f -> f.col == label || (f.col.unique && f.values.size == 1) } &&
            matching(t, filters).size == 1

    /** The rows every filter keeps. Each different cell text is compared once, not once per row. */
    private fun matching(t: DocTable, filters: List<Filter>): List<TableRow> {
        if (filters.isEmpty()) return t.rows
        val wanted = filters.map { f -> f.col.k to t.distinct(f.col.k).filterTo(HashSet()) { norm(it) in f.values } }
        return t.rows.filter { r -> wanted.all { (k, texts) -> r.text(k) in texts } }
    }

    private val CODE = Regex("(?i)[a-z]{1,4}[- ]?\\d{1,5}[a-z]?|\\d{1,5}[- ]?[a-z]{1,3}")
    private val POSSESSOR = Regex("\\b([A-Z][a-z]+(?: [A-Z][a-z]+){0,2})'s\\b")
    private val qWordsIgnored = setOf("what", "who", "which", "when", "how", "is", "the", "my", "your", "today", "this", "that")
    private val VALUE_Q = Regex("^\\s*(what|what's|how much|how many|when|which|where|who)\\b")
    private val ASK_WORDS = setOf("what", "how", "much", "many", "when", "which", "where", "who", "get", "got", "does", "did", "have", "has", "the", "for")

    /** "How many marks in science?" asks for a value of the Marks column, not for a number of rows. */
    private fun countsMeasure(ql: String, numeric: List<Col>): Boolean {
        val w = Regex("how many ([a-z]+)").find(ql)?.groupValues?.get(1) ?: return false
        val ws = words(w)
        return numeric.any { c -> c.tokens.any { it in ws } }
    }

    private val ID_COLUMN = setOf("id", "code", "number", "num", "pin", "pincode", "zip", "phone", "mobile", "account", "policy", "roll", "serial", "year")
    private fun show(r: TableRow, c: Col): String {
        // Quoted exactly as printed: reformatting rounded 0.063 to 0.06, which changes the user's figure.
        val raw = r.text(c.k)?.trim() ?: return "(blank)"
        // Thousands commas only: every digit stays. An ID, code or year is no amount and keeps its bare digits.
        if (!c.numeric || c.year || c.tokens.any { it in ID_COLUMN } || Regex("(?i)\\b(no|id)\\b").containsMatchIn(c.name) || !Regex("\\d{4,9}(\\.\\d+)?").matches(raw)) return raw
        return fmt(BigDecimal(raw.substringBefore('.'))) + raw.dropWhile { it != '.' }
    }

    private fun describe(filters: List<Filter>, cmp: Cmp?, years: List<String>): String {
        val parts = filters.map { f -> "${f.col.name}: ${f.shown.joinToString(" or ")}" } + years +
            listOfNotNull(cmp?.let { "with ${it.col.name} ${it.op} ${fmt(it.v)}" })
        return if (parts.isEmpty()) "" else " (" + parts.joinToString(", ") + ")"
    }

    /** Indian digit grouping (CLDR en-IN: #,##,##0.##): 1,47,000 and 12,34,56,789, as Indian documents write them. */
    fun fmt(v: BigDecimal): String {
        val plain = v.setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        val neg = plain.startsWith("-")
        val body = plain.removePrefix("-")
        val int = body.substringBefore('.'); val frac = body.substringAfter('.', "")
        val grouped = if (int.length <= 3) int else {
            val last3 = int.takeLast(3); val rest = int.dropLast(3)
            rest.reversed().chunked(2).joinToString(",").reversed() + "," + last3
        }
        return (if (neg) "-" else "") + grouped + (if (frac.isNotEmpty()) ".$frac" else "")
    }
}
