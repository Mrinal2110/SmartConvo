package app.smartconvo.engine.table

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Big data tables (a CSV or sheet with one row per customer, policy or claim): find the row the question names
 * by its key ("customer 2", "policy 521585", "Mark Taylor"), then the column the question asks for ("credit limit",
 * "annual premium"). Column names are read as words, so "policy_annual_premium" and "Policy Annual Premium" are one.
 * Also counts rows: all of them, or those holding a value the question names ("how many loans were rejected").
 */
object RowLookup {
    private val KEYISH = Regex("(?i)\\b(id|no|num|number|code|ref|reference|name|account|policy|claim|customer|member|card|loan|invoice|order|employee|patient|label|item|title|description|particulars|service|product|test|milestone|district|state|states|city|town|village|country|region|subdivision|zone|brand|company|school|college|university|institute|hospital|movie|film|area)\\b")
    private val STOP = setOf("what", "whats", "is", "the", "a", "an", "of", "for", "to", "in", "on", "and", "with", "by", "which", "who", "how",
        "much", "many", "was", "were", "are", "does", "do", "did", "has", "have", "my", "his", "her", "their", "there", "this", "that", "number", "no", "id", "tell", "me", "show", "give", "value")

    /** "policy_annual_premium", "PolicyAnnualPremium", "Policy Annual Premium" → [policy, annual, premium]. */
    /** Question words, plus "00" and "14" for a year range "2000-2014", the way data sets shorten years in column names (fatalities_00_14). */
    private fun qwords(q: String): List<String> = words(q) + Regex("\\b(?:19|20)(\\d{2})\\s*(?:-|–|to)\\s*(?:19|20)(\\d{2})\\b").findAll(q).flatMap { listOf(it.groupValues[1], it.groupValues[2]) }

    fun words(s: String): List<String> = s.replace(CAMEL, "$1 $2").lowercase().split(NOT_WORD).filter { it.isNotEmpty() }
    private val CAMEL = Regex("([a-z]{2,})([A-Z])")
    private val NOT_WORD = Regex("[^a-z0-9]+")

    /** Everyday words for the words data sets use in column names. Read from knowledge/tables.json. */
    private val SYN: Map<String, List<String>> by lazy {
        @Suppress("UNCHECKED_CAST")
        val raw = RowLookup::class.java.classLoader!!.getResourceAsStream("knowledge/tables.json")?.bufferedReader(Charsets.UTF_8)?.use { app.smartconvo.engine.knowledge.Json.parse(it.readText()) as Map<String, Any?> }
        @Suppress("UNCHECKED_CAST")
        (raw?.get("column_words") as? Map<String, List<String>>).orEmpty()
    }
    private fun expand(w: String): List<String> = listOf(w) + SYN[w].orEmpty()

    /** How well a column's name covers the question's words: each column word matched counts, unmatched ones cost a little. */
    private fun score(colName: String, want: List<String>): Int {
        // "sex ratio" for a column written SEXRATIO: two question words written together count as one.
        val want = want + want.zipWithNext { a, b -> a + b }
        val cw = words(colName)
        // A word the question itself uses beats one reached through an everyday synonym ("city" over "live" → address).
        val direct = cw.count { c -> want.any { same(it, c) } }
        val matched = cw.count { c -> want.any { w -> expand(w).any { same(it, c) } } }
        if (matched == 0) return 0
        // Units and numbers in a column name ("Density (1/km*km)", "Area (1000 ha)") are not words the question must use.
        val unmatched = cw.count { c -> want.none { w -> expand(w).any { same(it, c) } } && !(c.all(Char::isDigit) || c in UNITS) }
        return direct * 10 + (matched - direct) * 8 - unmatched
    }

    private val TIME_UNITS = setOf("days", "weeks", "months", "years", "hours", "minutes", "episodes", "nights")
    private val ID_WORDS = setOf("id", "code", "no", "num", "number", "ids", "codes")
    private val UNITS = setOf("km", "ha", "kg", "tons", "tonnes", "rs", "inr", "usd", "lpa", "cr", "lakh", "mins", "minutes", "hrs", "hours", "pct", "percent", "in", "per", "of", "sq", "m", "cm", "mm")
    private fun stem(w: String) = w.removeSuffix("s").removeSuffix("e")
    /** Data sets misspell their columns ("deductable"): two words match when they differ by a letter or two. */
    private fun same(a: String, b: String): Boolean {
        val x = stem(a); val y = stem(b)
        if (x == y) return true
        // "Northern" is not a misspelt "Southern", nor "Eastern" "Western": a typo keeps the first letter.
        if (x.length < 6 || y.length < 6 || kotlin.math.abs(x.length - y.length) > 2 || x[0] != y[0]) return false
        val d = Array(x.length + 1) { IntArray(y.length + 1) }
        for (i in 0..x.length) d[i][0] = i
        for (j in 0..y.length) d[0][j] = j
        for (i in 1..x.length) for (j in 1..y.length) d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
        return d[x.length][y.length] <= 2
    }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val tables = docs.flatMap { Tables.of(it) }.filter { it.hasHeader && it.rows.size >= 20 && it.columns.size >= 3 }
        if (tables.isEmpty()) return null
        val qWords = qwords(q)
        val content = qWords.filter { it !in STOP }
        for (t in tables) {
            narrowed(q, qWords, t)?.let { return it }
            count(q, qWords, t)?.let { return it }
            // 1. The row: a key cell whose value is written in the question, in a column whose name the question also uses or that looks like a key.
            val ql = q.lowercase()
            extreme(q, qWords, t)?.let { return it }
            val tokens = Regex("[A-Za-z0-9][A-Za-z0-9/-]*").findAll(q).map { it.value.lowercase() }.toSet()
            val keyCols = t.columns.indices.filter { c -> KEYISH.containsMatchIn(words(t.columns[c]).joinToString(" ")) }
            val hits = mutableListOf<Pair<TableRow, List<Int>>>()
            val keyColWords = keyCols.associateWith { words(t.columns[it]) }
            // The same name repeats over many rows; whether the question holds it is worked out once per name.
            val shortForms = Regex("\\b[A-Z]{2,6}\\b").containsMatchIn(q)
            val named = HashMap<String, Boolean>()
            fun holds(v: String) = named.getOrPut(v) { words(v).filter { it.length >= 3 && it !in STOP && !it.all(Char::isDigit) }.let { vw -> vw.size >= 2 && vw.all { w -> qWords.any { same(it, w) } } } || shortForms && shortName(v, q) }
            for (r in t.rows) {
                val used = keyCols.filter { c -> r.text(c)?.lowercase()?.let { v -> v.isNotEmpty() && v in tokens && (v.any(Char::isLetter) || namedBefore(ql, keyColWords.getValue(c), v) || v.length >= 5) } == true }
                    .ifEmpty {
                        // An item named in words ("a family of four, Bangalore", "knee replacement"): every content word of the row's name is in the question.
                        keyCols.filter { c -> r.text(c)?.let { holds(it) } == true }
                    }
                if (used.isEmpty()) continue
                // A person's name split over columns ("Mark" | "Taylor") must match in full.
                val nameCols = keyCols.filter { c -> "name" in keyColWords.getValue(c) }
                if (used.any { it in nameCols } && nameCols.any { c -> r.text(c)?.lowercase()?.let { !it.contains(' ') && it !in tokens } == true }) continue
                hits += r to used
            }
            // "Vimala Public School" also contains every word of a row named "Public School": keep the rows whose name matched most fully.
            // "Gujarat or Tamil Nadu": both rows were asked for, however many words each name has.
            if (hits.size > 1 && !Regex("(?i)\\bor\\b").containsMatchIn(q)) {
                fun strength(h: Pair<TableRow, List<Int>>) = h.second.maxOf { c -> words(h.first.text(c) ?: "").count { it.length >= 2 && it !in STOP } }
                val best = hits.maxOf { strength(it) }
                hits.retainAll { strength(it) == best }
                // Six "Govt Boys Sr Sec School" rows: the question's other words ("Jahangirpuri") pick the one whose cells hold them.
                if (hits.size > 1) {
                    fun extra(h: Pair<TableRow, List<Int>>): Int {
                        val nameWords = h.second.flatMap { words(h.first.text(it) ?: "") }.toSet()
                        val rest = content.filter { w -> w.length >= 4 && nameWords.none { same(it, w) } }
                        val cellWords = h.first.cells.filterNotNull().flatMap { words(it.text) }.toSet()
                        return rest.count { w -> cellWords.any { same(it, w) } }
                    }
                    val most = hits.maxOf { extra(it) }
                    if (most > 0) hits.retainAll { extra(it) == most }
                }
            }
            if (hits.isEmpty()) {
                // "customer 99999" when no row has it: say so plainly instead of answering from somewhere else.
                for (c in keyCols) {
                    val ws = words(t.columns[c]).filter { it !in setOf("id", "no", "num", "number", "code") }
                    for (w in ws) {
                        val m = Regex("\\b" + Regex.escape(stem(w)) + "\\w*\\s+(?:(?:id|no|num|number|code|#)\\.?\\s*)?:?\\s*#?([a-z]{0,4}\\d[\\w-]*)").find(ql) ?: continue
                        val v = m.groupValues[1]
                        if (t.rows.none { it.text(c)?.lowercase() == v } && t.rows.count { it.text(c) != null } >= t.rows.size / 2) {
                            val text = "No row in ${t.title ?: t.doc.name} has ${words(t.columns[c]).joinToString(" ")} $v."
                            return AnswerRecord(Outcome.MISSING, text, text, citations = emptyList())
                        }
                    }
                }
                // "VC of Hogwarts University" when no row is named that: rows are named "… University", so say there is no such row.
                unknownName(q, t, keyCols)?.let { return it }
                continue
            }
            if (hits.size > 3) continue
            val keyUsed = hits.flatMap { it.second }.toSet()
            // 2. The column: the most question words in its name, not counting the key's own words.
            val keyWords = keyUsed.flatMap { words(t.columns[it]) }.toSet() + hits.flatMap { (r, u) -> u.mapNotNull { r.text(it)?.lowercase() } }
            // "How much experience" asks for years, not money.
            val money = Regex("(?i)\\bhow much\\b(?!\\s+(experience|time|weight|space|data|storage|work|leave|notice))|\\b(cost|costs|price|expensive|spend|fees?|charges?)\\b").containsMatchIn(q)
            val want = (content.filter { w -> w !in keyWords && keyWords.none { same(it, w) } } + if (money) listOf("cost") else emptyList()).distinct()
            if (want.isEmpty()) continue
            // "Who …?" asks for a person: a column holding names wins a tie.
            val who = Regex("(?i)^\\s*who(se|m)?\\b").containsMatchIn(q)
            val idAsked = qWords.any { it in ID_WORDS }
            // "Which city is …": the word after which/what names the column asked for, and wins a tie ("city" over "job title").
            val asked = Regex("(?i)^\\s*(?:which|what)\\s+([a-z]+)").find(q)?.groupValues?.get(1)?.lowercase()?.takeIf { it !in STOP }
            // On a tie, the column holding the rarer question word wins: "population density" → Density, since four columns say "population".
            fun rarity(c: Int) = words(t.columns[c]).filter { cw -> want.any { w -> expand(w).any { same(it, cw) } } }.minOfOrNull { cw -> t.columns.count { o -> words(o).any { same(it, cw) } } } ?: 99
            // The "who" bonus breaks ties only: "Who is the owner of control X?" must not get the "Capability name" column when no column says owner.
            val scored = t.columns.indices.filter { it !in keyUsed }.map { c -> val base = score(t.columns[c], want); c to base + (if (who && base > 0 && "name" in words(t.columns[c])) 5 else 0) + (if (asked != null && words(t.columns[c]).any { same(it, asked) }) 5 else 0) -
                // "Which project is loan X for?" asks for the project's name: an id or code column loses a tie unless the question asks for one.
                (if (!idAsked && words(t.columns[c]).any { it in ID_WORDS }) 2 else 0) }.filter { it.second >= 5 }
                .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { rarity(it.first) })
            // "PIN code of Banaras Hindu University" when the PIN sits at the end of the address cell: quote it from there.
            if (scored.isEmpty() && want.any { it in setOf("pin", "pincode", "postal", "zip") } && hits.size == 1) {
                val (r, _) = hits.single()
                val ac = t.columns.indices.firstOrNull { c -> words(t.columns[c]).any { it == "address" } && r.text(c) != null }
                val cell = ac?.let { r.cells[it] }
                val pin = cell?.let { Regex("(?<!\\d)(\\d{3}\\s?\\d{3})(?!\\d)").findAll(it.text).lastOrNull()?.value }
                if (cell != null && pin != null) {
                    val text = "PIN code: $pin, from the address \"${cell.text.trim()}\"."
                    return AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(cite(cell.doc, cell.block)))
                }
            }
            val col0 = scored.firstOrNull()?.first ?: continue
            // "How much has been paid out on loan X?": when only the "cost" that "how much" adds reaches the column (Interest Rate),
            // and the question's own words reach no column, the table doesn't say. Not found beats a sibling column.
            val own = want.filter { it != "cost" || Regex("(?i)\\bcosts?\\b").containsMatchIn(q) }
            if (money && own.isNotEmpty() && score(t.columns[col0], own) == 0 && words(t.columns[col0]).any { it in setOf("rate", "interest", "percent", "pct") }) continue
            // "female population" with columns Population and Female: the qualifier names its own column, and that column wins.
            val col = scored.map { it.first }.firstOrNull { c -> c != col0 && words(t.columns[c]).let { cw -> cw.isNotEmpty() && cw.all { w -> want.any { same(it, w) } } } &&
                words(t.columns[c]).none { w -> words(t.columns[col0]).any { same(it, w) } } && want.any { w -> words(t.columns[col0]).none { same(it, w) } && words(t.columns[c]).any { same(it, w) } } } ?: col0
            val name = words(t.columns[col]).joinToString(" ").replaceFirstChar { it.uppercase() }
            val parts = hits.mapNotNull { (r, u) ->
                val cell = r.cells.getOrNull(col) ?: return@mapNotNull null
                // Name the row by its readable name when the table has one ("Kota coaching (JEE / NEET)", not "item id kota").
                val labelCol = t.columns.indices.firstOrNull { c -> words(t.columns[c]).any { it in setOf("label", "item", "title", "description", "particulars") } && words(t.columns[c]).none { it == "id" } && r.text(c) != null }
                val key = if (labelCol != null) r.text(labelCol)!! else u.joinToString(", ") { "${words(t.columns[it]).joinToString(" ")} ${r.text(it)}" }
                // What the figure is per ("a month", "per cycle"), when the table says.
                val basis = t.columns.indices.firstOrNull { c -> c != col && words(t.columns[c]).any { it in setOf("basis", "per", "frequency", "period") } }?.let { r.text(it) }
                Triple(key, cell.text + (basis?.let { " ($it)" } ?: ""), cell)
            }
            if (parts.isEmpty()) continue
            // "Is loan X repaid?" is a yes/no question: a figure from the "Repaid to IBRD" column does not answer it.
            if (Regex("(?i)^\\s*(is|are|was|were|has|have|does|do|did)\\b").containsMatchIn(q) && parts.all { it.third.text.replace(",", "").trim().toBigDecimalOrNull() != null }) continue
            val text = if (parts.size == 1) "$name for ${parts[0].first}: ${parts[0].second}."
            else "$name:\n" + parts.joinToString("\n") { "• ${it.first}: ${it.second}" }
            return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = parts.map { cite(it.third.doc, it.third.block) })
        }
        return null
    }

    /**
     * A capitalised name in the question ("Hogwarts University") that no row has, in a name column whose values end in the same kind
     * of word ("… University", "… School") at least three times: the user asked about a row that isn't there.
     */
    private fun unknownName(q: String, t: DocTable, keyCols: List<Int>): AnswerRecord? {
        val phrases = Regex("\\b([A-Z][a-zA-Z&.'-]+(?:\\s+(?:of\\s+|and\\s+|&\\s+|the\\s+)?[A-Z][a-zA-Z&.'-]+)+)").findAll(q).map { it.value.trim() }.toList()
        for (p in phrases) {
            // "VC of Hogwarts University": leading column names ("VC") are what is asked, not part of the name.
            val pWords = p.split(Regex("\\s+"))
            val lead = pWords.takeWhile { w -> w.lowercase() in SMALL || t.columns.any { col -> words(col).any { cw -> expand(w.lowercase()).any { same(it, cw) } } } }.size
            val name = pWords.drop(lead).dropWhile { it.lowercase() in SMALL }.joinToString(" ")
            val pw = words(name).filter { it.length >= 3 && it !in STOP && it !in SMALL }
            if (pw.size < 2) continue
            val kind = pw.last()
            for (c in keyCols.filter { c -> "name" in words(t.columns[c]) }) {
                val vals = t.rows.mapNotNull { it.text(c)?.lowercase() }
                if (vals.count { v -> words(v).any { same(it, kind) } } < 3) continue
                // Some row holds every distinctive word of the name: it is there, just written differently.
                if (vals.any { v -> pw.all { w -> words(v).any { same(it, w) } } }) return null
                val text = "No row in ${t.title ?: t.doc.name} is named $name."
                return AnswerRecord(Outcome.MISSING, text, text, citations = emptyList())
            }
        }
        // "Median income in Ontario": one capitalised place or name (not an acronym, not the first word) that no cell or column holds,
        // in a table keyed by such names (states, cities, schools): there is no such row.
        val single = Regex("(?<=\\s)([A-Z][a-z]{3,})\\b").findAll(q).map { it.value }.filter { w ->
            val wl = w.lowercase()
            wl !in STOP && t.columns.none { col -> words(col).any { cw -> expand(wl).any { same(it, cw) } } } && t.columns.indices.none { c -> t.distinct(c).any { v -> words(v).any { same(it, wl) } } }
        }.toList()
        if (single.isNotEmpty()) {
            val keyed = keyCols.plus(t.columns.indices.filter { c -> !numericCol(t, c) }).distinct().any { c -> t.rows.mapNotNull { it.text(c) }.let { v -> v.size >= 20 && v.toSet().size >= v.size * 8 / 10 && v.count { x -> x.firstOrNull()?.isUpperCase() == true } * 10 >= v.size * 9 } }
            if (keyed) {
                val text = "No row in ${t.title ?: t.doc.name} has ${single.joinToString(" or ")}."
                return AnswerRecord(Outcome.MISSING, text, text, citations = emptyList())
            }
        }
        return null
    }

    /** "customer 2", "customer ID 2", "policy number 521585": the column's own word written just before the value. */
    private fun namedBefore(ql: String, colWords: List<String>, v: String): Boolean = v in ql && colWords.filter { it !in setOf("id", "no", "num", "number", "code") }.any { w ->
        Regex("\\b" + Regex.escape(stem(w)) + "\\w*\\s+(?:(?:id|no|num|number|code|#)\\.?\\s*)?:?\\s*" + Regex.escape(v) + "(?![\\w.])").containsMatchIn(ql)
    }

    /** "What is the highest credit limit?": the largest (or smallest) number in the column the question names, and whose row it is. */
    private fun extreme(q: String, qWords: List<String>, t: DocTable): AnswerRecord? {
        // "Which is the oldest school?": the earliest founding year, or the highest age when the table has ages.
        val ageWord = Regex("(?i)\\b(oldest|earliest|newest|latest|youngest|most recent)\\b").find(q)?.value?.lowercase()
        val ageCol = t.columns.indices.firstOrNull { c -> words(t.columns[c]).any { it == "age" } && numericCol(t, c) }
        val sinceCol = t.columns.indices.firstOrNull { c -> words(t.columns[c]).any { it in setOf("found", "founded", "established", "estd", "inception", "year", "since", "started") } && numericCol(t, c) }
        val older = ageWord in setOf("oldest", "earliest")
        val byAge: Pair<Int, Boolean>? = when {
            ageWord == null -> null
            ageCol != null && ageWord != "earliest" && ageWord != "latest" && ageWord != "most recent" -> ageCol to older
            sinceCol != null -> sinceCol to !older
            else -> null
        }
        val hi = byAge?.second ?: Regex("(?i)\\b(highest|largest|biggest|maximum|max|most expensive|costliest|top|most)\\b|\\bcosts? the most\\b").containsMatchIn(q)
        val lo = if (byAge != null) !byAge.second else Regex("(?i)\\b(lowest|smallest|minimum|min|least|fewest|cheapest)\\b").containsMatchIn(q)
        if (hi == lo || Regex("(?i)\\b(which|who)\\b.*\\b(most|least)\\b.*\\b(claims|rows|times|often)\\b").containsMatchIn(q)) return null
        val ext = setOf("highest", "largest", "biggest", "maximum", "max", "lowest", "smallest", "minimum", "min", "least", "fewest", "top")
        // "the highest maximum salary": the first word asks for the extreme, a second one names the column (salary_max).
        val qualifiers = qWords.filter { it in ext }.drop(1).map { when (it) { "maximum" -> "max"; "minimum" -> "min"; else -> it } }
        val content = qWords.filter { it !in STOP && it !in ext } + qualifiers
        if (content.isEmpty() && byAge == null) return null
        fun numeric(c: Int) = t.once("halfNumeric$c") { t.rows.count { r -> r.text(c)?.replace(",", "")?.toBigDecimalOrNull() != null } >= t.rows.size / 2 }
        mostRows(q, t, hi)?.let { return it }
        val money = Regex("(?i)\\b(cost|costs|price|expensive|costliest|cheapest|spend)\\b").containsMatchIn(q)
        // "Which city has the most …": "city" names the City column, so it is no reason to rank by City Tier.
        val whichWord = Regex("(?i)^\\s*(?:which|what)\\s+([a-z]+)\\b").find(q)?.groupValues?.get(1)?.lowercase()?.takeIf { w -> t.columns.indices.any { c -> !numericCol(t, c) && words(t.columns[c]).let { it.size == 1 && same(it[0], w) } } }
        val measured = content.filter { whichWord == null || !same(it, whichWord) }
        val col0 = byAge?.first ?: t.columns.indices.map { c -> c to score(t.columns[c], measured) }.filter { it.second >= 5 && numeric(it.first) }.maxByOrNull { it.second }?.first
            // A table of ranges ("low_inr", "high_inr"): the most costly is the highest top of a range, the cheapest the lowest bottom.
            ?: (if (money) t.columns.indices.filter { numeric(it) }.firstOrNull { c -> words(t.columns[c]).any { it == (if (hi) "high" else "low") || it == (if (hi) "max" else "min") } }
                ?: t.columns.indices.filter { numeric(it) }.firstOrNull { c -> words(t.columns[c]).any { it in setOf("price", "amount", "cost", "inr", "rs", "total", "fee") } } else null)
            ?: return null
        val col = if (byAge != null) col0 else band(q, col0, t, pins(q, qWords, t).map { it.second }) ?: return bandUnclear(t)
        // "minimum payment due" is a column's own name, not a request for the smallest value.
        if (qualifiers.isEmpty() && words(t.columns[col]).any { Regex("(?i)^(highest|largest|maximum|max|lowest|smallest|minimum|min|least|top)$").matches(it) }) return null
        val asked0 = q.lowercase()
        if (t.columns.indices.any { c -> val cw = words(t.columns[c]); t.distinct(c).any { namedBefore(asked0, cw, it.lowercase()) } }) return null
        // "Highest wheat production in 2015", "… in Punjab": the values the question names narrow the rows first.
        val pinned = pins(q, qWords, t).filter { it.first != col }
        var pool = (if (pinned.isEmpty()) t.rows else t.rows.filter { r -> pinned.all { (c, v) -> r.text(c)?.trim() == v } }.ifEmpty { t.rows }).filterNot { it in totalRows(t) }
        // "Highest close in 2016" over one row per day: the year is in the date, and only that year's rows count.
        val year = YEAR.findAll(q).map { it.value }.toSet().singleOrNull()?.takeIf { y -> pinned.none { y in it.second } && !t.columns[col].contains(y) }
        val dateCol = if (year == null) null else dateColumn(t)
        if (year != null && dateCol != null) {
            pool = pool.filter { r -> r.text(dateCol)?.let(::yearOf) == year }
            if (pool.isEmpty()) {
                val text = "No row in ${t.title ?: t.doc.name} has a ${words(t.columns[dateCol]).joinToString(" ")} in $year."
                return AnswerRecord(Outcome.MISSING, text, text)
            }
        }
        val nums = pool.mapNotNull { r -> r.text(col)?.replace(",", "")?.toBigDecimalOrNull()?.let { r to it } }
        if (nums.size < pool.size / 2 || nums.isEmpty()) return null
        // "Which card type has the highest total spend?", "On which expense type was the most money spent?": a category
        // that repeats over many rows is ranked by its sum, not by its single biggest row.
        if (Regex("(?i)\\b(total|in all|overall|altogether|most money|spent the most|spend the most|most spent|the most money)\\b").containsMatchIn(q) || Regex("(?i)\\bmost\\b.*\\bspent\\b").containsMatchIn(q)) {
            // The words after which/what name the category column ("expense type" → "Exp Type", over "Card Type").
            val asked = Regex("(?i)^\\s*(?:on |in |for |at )?(?:which|what)\\s+([a-z]+)(?:\\s+([a-z]+))?").find(q)?.groupValues?.drop(1)?.filter { it.isNotEmpty() && it.lowercase() !in STOP }?.map { it.lowercase() }.orEmpty()
            fun hits(c: Int) = asked.count { w -> words(t.columns[c]).any { cw -> expand(w).any { same(it, cw) } || (cw.length >= 3 && w.startsWith(cw)) } }
            val cat = t.columns.indices.filter { c -> c != col && !numericCol(t, c) && hits(c) > 0 }.maxByOrNull { hits(it) }
            if (cat != null) {
                val groups = nums.groupBy { (r, _) -> r.text(cat)?.trim().orEmpty() }.filterKeys { it.isNotEmpty() }
                if (groups.size in 2..(nums.size / 2)) {
                    val sums = groups.mapValues { (_, rs) -> rs.fold(java.math.BigDecimal.ZERO) { a, (_, n) -> a + n } }
                    val (name, sum) = if (hi) sums.maxBy { it.value } else sums.minBy { it.value }
                    val text = "$name has the ${if (hi) "highest" else "lowest"} total ${words(t.columns[col]).joinToString(" ")}: ${sum.stripTrailingZeros().toPlainString()}, over ${groups[name]!!.size} rows (${groups.size} ${words(t.columns[cat]).joinToString(" ")} values, ${nums.size} rows in ${t.title ?: t.doc.name})."
                    return AnswerRecord(Outcome.CALCULATED, text, text, citations = groups[name]!!.take(3).mapNotNull { it.first.cells[col] }.map { cite(it.doc, it.block) },
                        calculation = sums.entries.sortedByDescending { it.value }.map { "${it.key}: ${it.value.stripTrailingZeros().toPlainString()}" })
                }
            }
        }
        val (row, v) = if (hi) nums.maxBy { it.second } else nums.minBy { it.second }
        val cell = row.cells[col]!!
        // "Which company has the lowest rating?" names the row by its company; otherwise by the table's label or name column.
        val askedCol = Regex("(?i)^\\s*(?:which|what)\\s+([a-z]+)").find(q)?.groupValues?.get(1)?.lowercase()?.let { w -> t.columns.indices.filter { c -> c != col && row.text(c) != null && words(t.columns[c]).any { cw -> expand(w).any { same(it, cw) } } && words(t.columns[c]).none { it in setOf("id", "no", "num", "code") } && row.text(c)!!.any(Char::isLetter) }.maxByOrNull { c -> if (words(t.columns[c]).any { it in setOf("label", "name", "title", "description") }) 1 else 0 } }
        // Of several name columns (State Name, Dist Name), the one that tells the rows apart names the row, never a pinned one.
        // "When was the June rainfall in Lakshadweep lowest?": the row is named by its year or date.
        val whenCol = if (Regex("(?i)^\\s*(when|in which (year|month)|which (year|month))\\b").containsMatchIn(q)) t.columns.indices.firstOrNull { c -> c != col && (yearCol(t, c) || words(t.columns[c]).any { it in setOf("year", "date", "month") }) && row.text(c) != null } else null
        val labelCol = whenCol ?: askedCol ?: t.columns.indices.filter { c -> c !in pinned.map { it.first } && words(t.columns[c]).any { it in setOf("label", "item", "title", "description", "particulars", "name") } && words(t.columns[c]).none { it == "id" } && row.text(c) != null }
            .maxWithOrNull(compareBy<Int>({ c -> if (words(t.columns[c]).firstOrNull() == "name") 1 else 0 }, { c -> pool.mapNotNull { it.text(c) }.toSet().size }))
            // A table with no Name column (State | Capital | Population): the first text column whose values tell the rows apart.
            ?: t.columns.indices.firstOrNull { c -> c != col && !numericCol(t, c) && row.text(c) != null && t.rows.mapNotNull { it.text(c) }.let { v -> v.size >= t.rows.size / 2 && v.toSet().size * 10 >= v.size * 9 } }
        if (labelCol != null) {
            val among = (pinned.map { it.second } + listOfNotNull(year.takeIf { dateCol != null })).let { if (it.isEmpty()) "" else " for " + it.joinToString(", ") }
            val text = "${if (hi) "Highest" else "Lowest"} ${words(t.columns[col]).joinToString(" ")}$among: ${cell.text} (${row.text(labelCol)}), out of ${nums.size} rows."
            return AnswerRecord(Outcome.CALCULATED, text, text, citations = listOf(cite(cell.doc, cell.block), cite(row.cells[labelCol]!!.doc, row.cells[labelCol]!!.block)), calculation = listOf("${if (hi) "max" else "min"} of ${nums.size} values in ${t.columns[col]}"))
        }
        val key = row.label.takeIf { it.isNotEmpty() && it != cell.text }?.let { " (row: ${t.columns.getOrNull(row.cells.indexOfFirst { c -> c?.text?.lineSequence()?.first() == it })?.let { c -> words(c).joinToString(" ") + " " } ?: ""}$it)" } ?: ""
        val text = "${if (hi) "Highest" else "Lowest"} ${words(t.columns[col]).joinToString(" ")}: ${cell.text}$key, out of ${nums.size} rows."
        return AnswerRecord(Outcome.CALCULATED, text, text, citations = listOf(cite(cell.doc, cell.block)), calculation = listOf("${if (hi) "max" else "min"} of ${nums.size} values in ${t.columns[col]}"))
    }

    private val ROW_NOUNS = setOf("transactions", "orders", "invoices", "purchases", "bookings", "claims", "loans", "payments", "rows", "records", "entries")

    /**
     * "Which city has the most transactions?" over one row per transaction: the value that repeats most, not the highest number.
     * Only for things a row can be, and only when the table itself uses the word: "most stores" is not a count of sales rows.
     */
    private fun mostRows(q: String, t: DocTable, hi: Boolean): AnswerRecord? {
        val m = Regex("(?i)^\\s*(?:which|what)\\s+([a-z]+)\\s+(?:has|have|had|saw|made|placed|got)\\s+(?:the\\s+)?(?:most|fewest|least)\\s+(?:number of\\s+)?([a-z]+)\\s*(?:in\\s+((?:19|20)\\d{2})\\s*)?\\??\\s*$").find(q) ?: return null
        val (what, noun, year) = m.destructured
        if (noun.lowercase() !in ROW_NOUNS) return null
        val generic = noun.lowercase() in setOf("rows", "records", "entries")
        if (!generic && (t.columns + listOfNotNull(t.title, t.doc.name)).none { n -> words(n).any { same(it, noun.lowercase()) } }) return null
        // A figure column for the counted thing ("Transactions (lakh)") holds the answer itself.
        if (t.columns.indices.any { c -> numericCol(t, c) && words(t.columns[c]).let { w -> w.any { same(it, noun.lowercase()) } && w.none { it in setOf("id", "no", "num", "number", "code") } } }) return null
        val c = t.columns.indices.filter { !numericCol(t, it) && words(t.columns[it]).let { w -> w.size == 1 && same(w[0], what.lowercase()) } }.singleOrNull() ?: return null
        var rows = t.rows.filterNot { it in totalRows(t) }
        if (year.isNotEmpty()) {
            val d = t.columns.indices.filter { k -> rows.count { r -> r.text(k)?.let(::yearOf) != null } * 10 >= rows.size * 9 }.singleOrNull() ?: return null
            rows = rows.filter { r -> r.text(d)?.let(::yearOf) == year }
        }
        val groups = rows.filter { !it.text(c).isNullOrBlank() }.groupBy { it.text(c)!!.trim() }
        if (groups.size < 2 || groups.size * 2 > rows.size) return null
        val edge = if (hi) groups.values.maxOf { it.size } else groups.values.minOf { it.size }
        val top = groups.filterValues { it.size == edge }
        val text = "${top.keys.joinToString(" and ")} ${if (top.size > 1) "have" else "has"} the ${if (hi) "most" else "fewest"} ${noun.lowercase()}${if (year.isEmpty()) "" else " in $year"}: $edge of ${rows.size} rows in ${t.title ?: t.doc.name}, one row each."
        return AnswerRecord(Outcome.CALCULATED, text, text, citations = top.values.flatten().take(3).mapNotNull { it.cells.getOrNull(c) }.map { cite(it.doc, it.block) },
            calculation = groups.entries.sortedByDescending { it.value.size }.take(12).map { "${it.key}: ${it.value.size}" })
    }

    /** "How many customers are there?" counts rows; "How many loans were rejected?" counts rows holding "Rejected". */
    /** Column names shorten words: "apr" for April, "li" for literacy, "sqkm" for square km. */
    private fun abbrev(c: String, w: String) = (c.length >= 2 && w.startsWith(c)) || (c.length in 2..4 && w.length > c.length && c.take(2) == w.take(2))
    private val VAGUE = setOf("more", "less", "higher", "lower", "much", "many", "value", "amount", "figure", "number", "price", "rate", "cost", "level", "total", "what", "were", "was", "recorded", "reported", "listed", "given", "show", "shown", "there")
    private val COUNT_VERBS = setOf("given", "reported", "recorded", "listed", "having", "shown", "registered", "normal", "rate", "percentage", "percent", "amount", "value", "level")

    private fun count(q: String, qWords: List<String>, t: DocTable): AnswerRecord? {
        if (!Regex("(?i)^\\s*how many\\b|\\b(number|count) of\\b").containsMatchIn(q)) return null
        // A bank or wallet statement's transactions are counted by the statement reader, which knows them as transactions.
        if (Regex("(?i)\\btransactions?\\b").containsMatchIn(q) && Transactions.of(t.doc).any { s -> s.parts.any { it === t } }) return null
        val content = qWords.filter { it !in STOP && it != "total" }
        val cols = t.columns.indices
        val ql0 = q.lowercase()
        // "How many murders were reported in Gonda?": a named row and a number column for the counted thing is a lookup, not a count.
        val keyCols0 = cols.filter { c -> KEYISH.containsMatchIn(words(t.columns[c]).joinToString(" ")) && !numericCol(t, c) }
        val namesRow = keyCols0.any { c -> t.distinct(c).any { x -> x.trim().lowercase().let { v -> v.length >= 3 && v in ql0 && v.any(Char::isLetter) && Regex("(?<![a-z0-9])" + Regex.escape(v) + "(?![a-z0-9])").containsMatchIn(ql0) } } }
        val counted = Regex("(?i)(?:^\\s*how many|\\bnumber of)\\s+([a-z]+(?:\\s+(?:with|of)\\s+[a-z]+)?)").find(q)?.groupValues?.get(1)?.let { words(it).filter { w -> w !in STOP } }.orEmpty()
        // "How many days was Tamil season 1?" asks for a length, not for how many rows say Tamil. Unless the rows themselves are days
        // (a column named for the unit) or the question sets a threshold, the row count is the wrong thing.
        val unit = counted.firstOrNull()?.takeIf { it in TIME_UNITS }
        if (unit != null && !Regex("(?i)\\b(above|over|more than|greater than|exceeding|below|under|less than|fewer than|at least|at most)\\b").containsMatchIn(q) &&
            cols.none { c -> words(t.columns[c]).any { stem(it) == stem(unit) } }) {
            val text = "I couldn't find how many $unit in ${t.doc.name}. Counting its rows would not answer that."
            return AnswerRecord(Outcome.MISSING, text, text)
        }
        if (namesRow && counted.isNotEmpty() && cols.any { c -> numericCol(t, c) && words(t.columns[c]).none { it in setOf("code", "id", "no", "num") } && score(t.columns[c], counted) >= 5 }) return null
        // "How many districts have murders above 52?": rows whose number in the named column passes the threshold.
        Regex("(?i)\\b(above|over|more than|greater than|exceeding|below|under|less than|fewer than)\\s+(\\d[\\d,]*(?:\\.\\d+)?)").find(q)?.let { m ->
            val limit = m.groupValues[2].replace(",", "").toBigDecimalOrNull() ?: return@let
            val up = m.groupValues[1].lowercase() in setOf("above", "over", "more than", "greater than", "exceeding")
            val col = cols.filter { numericCol(t, it) }.map { it to score(t.columns[it], content) }.filter { it.second >= 5 }.maxByOrNull { it.second }?.first ?: return@let
            // "How many districts have male population above …" over a "Population" column: the qualifier ("male", "total",
            // "internet") must be in the column's name or the table's title, or another column was counted.
            val phrase = Regex("(?i)\\b(?:have|has|with|where|whose)\\s+(.+?)\\s+" + Regex.escape(m.groupValues[1])).find(q)?.groupValues?.get(1)
            if (phrase != null) {
                val cw = words(t.columns[col]); val tw = words((t.title ?: "") + " " + t.doc.name.replace(Regex("[_.-]"), " "))
                val missing = words(phrase).filter { w -> w.length >= 3 && w !in STOP && !w.all(Char::isDigit) && counted.none { same(it, w) } && w !in COUNT_VERBS && cw.none { c -> expand(w).any { same(it, c) } || abbrev(c, w) } && !cw.joinToString("").contains(w) && tw.none { same(it, w) } }
                if (missing.isNotEmpty()) return null
            }
            val pool = t.rows.filterNot { it in totalRows(t) }.let { rs -> val pinned = pins(q, qWords, t).filter { it.first != col }; rs.filter { r -> pinned.all { (c, v) -> r.text(c)?.trim() == v } } }
            val hit = pool.filter { r -> r.text(col)?.replace(",", "")?.trim()?.toBigDecimalOrNull()?.let { if (up) it > limit else it < limit } == true }
            val text = "${hit.size} rows have ${words(t.columns[col]).joinToString(" ")} ${if (up) "above" else "below"} ${m.groupValues[2]}, out of ${pool.size} in ${t.title ?: t.doc.name}."
            return AnswerRecord(Outcome.CALCULATED, text, text, citations = hit.take(3).mapNotNull { it.cells.getOrNull(col) }.map { cite(it.doc, it.block) }, calculation = listOf("${hit.size} of ${pool.size} rows counted"))
        }
        // "How many districts of Punjab are listed?": count the different districts, not the rows (one per district per year).
        Regex("(?i)^\\s*how many\\s+(?:different\\s+|unique\\s+)?([a-z]+)").find(q)?.groupValues?.get(1)?.lowercase()?.let { noun ->
            val pinned = pins(q, qWords, t)
            // "How many employees does Flipkart have?" names one row: that is a lookup, not a count.
            val ql = q.lowercase()
            if (cols.any { c -> c !in pinned.map { it.first } && KEYISH.containsMatchIn(words(t.columns[c]).joinToString(" ")) && t.distinct(c).any { x -> x.trim().lowercase().let { v -> v.length >= 3 && v in ql && v.any(Char::isLetter) && Regex("(?<![a-z0-9])" + Regex.escape(v) + "(?![a-z0-9])").containsMatchIn(ql) } } }) return@let
            val nc = cols.firstOrNull { c -> c !in pinned.map { it.first } && !numericCol(t, c) && words(t.columns[c]).any { cw -> expand(noun).any { same(it, cw) } } } ?: return@let
            val pool = t.rows.filter { r -> pinned.all { (c, v) -> r.text(c)?.trim() == v } }
            val distinct = pool.mapNotNull { it.text(nc)?.trim()?.takeIf { v -> v.isNotEmpty() } }.toSet()
            if (distinct.size < 5 || distinct.size >= pool.size) return@let
            val where = if (pinned.isEmpty()) "" else " for " + pinned.joinToString(", ") { it.second }
            val text = "${distinct.size} different ${words(t.columns[nc]).joinToString(" ")} values$where in ${t.title ?: t.doc.name} (${pool.size} rows)."
            return AnswerRecord(Outcome.CALCULATED, text, text, citations = pool.take(3).mapNotNull { it.cells.getOrNull(nc) }.map { cite(it.doc, it.block) }, calculation = listOf("${distinct.size} distinct values of ${t.columns[nc]} in ${pool.size} rows"))
        }
        // A value the question names: a short text cell equal to one of its words ("Rejected", "Auto", "Female").
        val filters = cols.mapNotNull { c ->
            val values = t.distinct(c).map { it.trim() }.filter { v -> v.length in 2..30 && v.any(Char::isLetter) }.toSet()
            if (values.size !in 2..30) return@mapNotNull null
            val v = values.firstOrNull { v -> words(v).let { vw -> vw.isNotEmpty() && vw.all { w -> content.any { q -> expand(q).any { same(it, w) } } } } } ?: return@mapNotNull null
            c to v
        }.let { fs ->
            // "How many states have Chandigarh as their capital?": Chandigarh is in State and in Capital; keep the column the question names.
            fs.groupBy { it.second.lowercase() }.values.flatMap { same -> if (same.size < 2) same else same.filter { (c, _) -> words(t.columns[c]).any { cw -> content.any { same(it, cw) } } }.ifEmpty { same } }
        }
        // "How many claims were fraud?": a yes/no column whose name the question uses ("fraud_reported" = Y).
        val flags = cols.filter { c -> t.distinct(c).asSequence().map { it.trim().lowercase() }.let { v -> v.any() && v.all { it in setOf("y", "n", "yes", "no", "true", "false", "?") } } &&
            words(t.columns[c]).any { w -> content.any { same(it, w) } } }
        if (flags.isNotEmpty() && filters.isEmpty()) {
            val c = flags.first()
            val yes = t.rows.filter { it.text(c)?.trim()?.lowercase() in setOf("y", "yes", "true") }
            val text = "${yes.size} rows where ${words(t.columns[c]).joinToString(" ")} is yes, out of ${t.rows.size} in ${t.title ?: t.doc.name}."
            return AnswerRecord(Outcome.CALCULATED, text, text, citations = yes.take(3).mapNotNull { it.cells.getOrNull(c) }.map { cite(it.doc, it.block) }, calculation = listOf("${yes.size} of ${t.rows.size} rows counted"))
        }
        // "How many properties are listed in Narela?": a place among hundreds of values, so no short-value filter caught it.
        // Count the rows whose text column names it; never fall back to counting every row.
        if (filters.isEmpty()) Regex("\\b(?:in|at|from)\\s+([A-Z][\\w.'&-]*(?:[ ,]+[A-Z0-9][\\w.'&-]*)*)\\s*\\??\\s*$").find(q.trim())?.let { m ->
            val place = m.groupValues[1].trim().trimEnd(',')
            // "How many blocks are there in Karnataka?" with a Blocks column: the number is in a cell, not a count of rows.
            if (counted.isNotEmpty() && cols.any { c -> numericCol(t, c) && score(t.columns[c], counted) >= 5 }) return null
            if (t.title?.contains(place, true) == true || t.doc.name.contains(place, true)) return@let
            // "How many daycare centres are in Germany?" over a table where no column, cell or title says daycare: counting the rows that
            // mention Germany drops the counted thing. Not found beats a count of something else.
            val generic = setOf("rows", "entries", "records", "items", "lines", "listings", "properties", "places", "times")
            val noun = counted.filter { it !in generic && it.length >= 3 }
            if (noun.isNotEmpty()) {
                val where = (t.columns + listOfNotNull(t.title, t.doc.name)).flatMap { words(it) }
                fun seen(w: String) = where.any { same(it, w) || abbrev(it, w) } || cols.any { c -> t.distinct(c).any { v -> words(v).any { same(it, w) } } }
                if (noun.size >= 2 && noun.any { !seen(it) }) {
                    val text = "I couldn't find ${noun.joinToString(" ")} in ${t.title ?: t.doc.name}, so I can't count them."
                    return AnswerRecord(Outcome.MISSING, text, text)
                }
            }
            val re = Regex("(?i)(?<![\\w])" + Regex.escape(place) + "(?![\\w])")
            val best = cols.filter { !numericCol(t, it) }.map { c -> c to t.rows.filter { r -> r.text(c)?.let { re.containsMatchIn(it) } == true } }
                .maxByOrNull { it.second.size } ?: return null
            if (best.second.isEmpty()) return null
            val (c, hit) = best
            val exact = hit.count { it.text(c)?.trim().equals(place, true) }
            val col = words(t.columns[c]).joinToString(" ")
            val text = "${hit.size} rows mention $place in $col" + (if (exact in 1 until hit.size) " ($exact list it as the whole $col)" else "") + ", out of ${t.rows.size} in ${t.title ?: t.doc.name}."
            return AnswerRecord(Outcome.CALCULATED, text, text, citations = hit.take(3).mapNotNull { it.cells.getOrNull(c) }.map { cite(it.doc, it.block) }, calculation = listOf("${hit.size} of ${t.rows.size} rows counted"))
        }
        // "How many bowlers in 2016?": that year's rows only, by the Year column or the year of the date.
        val year = YEAR.find(q)?.value?.takeIf { y -> filters.isNotEmpty() && filters.none { y in it.second } }
        val yearCol = if (year == null) null else t.columns.indices.firstOrNull { c -> "year" in words(t.columns[c]) && t.distinct(c).all { YEARISH.matches(it.trim()) } }
        val dateCol = if (year == null || yearCol != null) null else dateColumn(t)
        val dated = year?.takeIf { yearCol != null || dateCol != null }
        fun inYear(r: TableRow) = dated == null || (if (yearCol != null) r.text(yearCol)?.trim()?.startsWith(dated) == true else r.text(dateCol!!)?.let(::yearOf) == dated)
        val rows = if (filters.isEmpty()) t.rows else t.rows.filter { r -> inYear(r) && filters.all { (c, v) -> r.text(c)?.trim().equals(v, true) } }
        // "How many 5-star hotels?": a number joined to a column's word ("5-star" → Star Rating = 5).
        if (filters.isEmpty()) Regex("(?i)\\b(\\d+(?:\\.\\d+)?)[- ]([a-z]{3,})\\b").find(q)?.let { m ->
            val n = m.groupValues[1].toBigDecimal(); val w = m.groupValues[2].lowercase()
            val c = cols.firstOrNull { c -> numericCol(t, c) && words(t.columns[c]).any { cw -> same(cw, w) || same(cw, w.removeSuffix("s")) } } ?: return@let
            val hit = t.rows.filter { r -> r.text(c)?.replace(",", "")?.trim()?.toBigDecimalOrNull()?.compareTo(n) == 0 }
            val text = "${hit.size} rows where ${words(t.columns[c]).joinToString(" ")} is ${m.groupValues[1]}, out of ${t.rows.size} in ${t.title ?: t.doc.name}."
            return AnswerRecord(Outcome.CALCULATED, text, text, citations = hit.take(3).mapNotNull { it.cells.getOrNull(c) }.map { cite(it.doc, it.block) }, calculation = listOf("${hit.size} of ${t.rows.size} rows counted"))
        }
        // "How many 5-star hotels are listed?": "listed" doesn't make every row count when the question also names a kind.
        val extraWords = content.filter { w -> w.any(Char::isDigit) || (counted.none { same(it, w) } && w !in setOf("listed", "included", "there", "total", "altogether", "file", "sheet", "table", "data", "list", "rows", "entries", "records")) }
        if (filters.isEmpty() && extraWords.isNotEmpty() && Regex("(?i)\\b(listed|included|are there)\\b").containsMatchIn(q)) return null
        if (filters.isEmpty() && !Regex("(?i)\\b(are there|in total|total|altogether|listed|included|in (the|this) (file|sheet|table|data|list))\\b").containsMatchIn(q) && content.size > 1) return null
        val what = if (filters.isEmpty()) "rows" else "rows where " + filters.joinToString(" and ") { (c, v) -> "${words(t.columns[c]).joinToString(" ")} is $v" } + (dated?.let { " and the year is $it" } ?: "")
        val text = "${rows.size} $what in ${t.title ?: t.doc.name}."
        val cites = (if (filters.isEmpty()) t.rows.take(1) + t.rows.takeLast(1) else rows.take(3)).mapNotNull { r -> (filters.firstOrNull()?.let { r.cells.getOrNull(it.first) } ?: r.cells.firstOrNull { it != null }) }
            .map { cite(it.doc, it.block) }
        return AnswerRecord(Outcome.CALCULATED, text, text, citations = cites, calculation = listOf("${rows.size} of ${t.rows.size} data rows counted"))
    }

    /** Only the several-key exact-row reading, for use ahead of readers that would otherwise take the question. */
    fun exactRow(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val qWords = words(q)
        return docs.flatMap { Tables.of(it) }.filter { it.hasHeader && it.rows.size >= 20 && it.columns.size >= 3 }.firstNotNullOfOrNull { narrowed(q, qWords, it) }
    }

    private val SMALL = setOf("of", "and", "for", "the", "in", "at", "&")

    /** "IIT Bombay" for "Indian Institute Of Technology Bombay": a capitalised short form in the question spells the first words' initials, and the rest are written out. */
    private fun shortName(v: String, q: String): Boolean {
        val vw = v.lowercase().split(Regex("[^a-z0-9&]+")).filter { it.isNotEmpty() && it !in SMALL }
        if (vw.size < 3) return false
        val qw = words(q)
        return Regex("\\b[A-Z]{2,6}\\b").findAll(q).any { m ->
            val x = m.value.lowercase()
            // "school ID", "PIN", "VC" are field words, not a name's initials ("International Delhi …").
            if (x in setOf("id", "no", "pin", "dob", "pan", "gst", "ifsc", "vc", "hq", "uhid", "mrn", "ip", "op")) return@any false
            x.length < vw.size && vw.take(x.length).joinToString("") { it.take(1) } == x &&
                // "NIT Surathkal" for "National Institute Of Technology Karnataka Surathkal": the place, the last word, is enough.
                (vw.drop(x.length).all { w -> qw.any { same(it, w) } } || vw.last().length >= 4 && qw.any { same(it, vw.last()) })
        }
    }

    /** Letters only, so "Ph.D." = "PhD" and "Under Graduate" = "undergraduate". */
    private fun squash(s: String) = s.lowercase().filter(Char::isLetterOrDigit)

    /**
     * Long tables keyed by several columns at once (state × level × gender, programme × level × year): every value the question
     * names narrows the rows; when exactly one row is left, answer the number column the question asks for.
     */
    /** A column left blank in older years (girls, boys) is still a number column: judge it by the cells that are filled. */
    /** A summary row ("Total", "Grand Total", "All India") is not one of the things being ranked or counted. */
    private fun totalRows(t: DocTable): Set<TableRow> = t.once("totalRows") { t.rows.filterTo(HashSet()) { r -> r.cells.take(3).any { c -> c != null && TOTAL.matches(c.text) } } }
    private val TOTAL = Regex("(?i)^\\s*(zz\\s*)?(grand\\s+)?total(\\s*\\(.*\\))?\\s*$|^\\s*all\\s+india\\s*$")
    /** Works out now what the first question about [t] would otherwise wait for. */
    fun prepare(t: DocTable) {
        if (!t.hasHeader || t.rows.size < 20 || t.columns.size < 3) return
        totalRows(t)
        for (c in t.columns.indices) { numericCol(t, c); yearCol(t, c); t.distinct(c) }
        pins("", emptyList(), t)
    }

    private fun numericCol(t: DocTable, c: Int): Boolean = t.once("numeric$c") { numericNow(t, c) }
    private fun numericNow(t: DocTable, c: Int) = t.rows.mapNotNull { r -> r.text(c)?.trim()?.takeIf { it.isNotEmpty() } }.let { f -> f.isNotEmpty() && f.count { it.replace(",", "").toBigDecimalOrNull() != null } >= f.size * 9 / 10 }
    private val YEARISH = Regex("\\d{4}(-\\d{2,4})?")
    private fun yearCol(t: DocTable, c: Int): Boolean = t.once("years$c") { yearNow(t, c) }
    private fun yearNow(t: DocTable, c: Int) = t.rows.mapNotNull { r -> r.text(c)?.trim()?.takeIf { it.isNotEmpty() } }.let { f -> f.size >= t.rows.size / 2 && f.all { YEARISH.matches(it) } }

    /** Every value the question names in a key column (a state, a district, a year, a level): column → the value. */
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private fun monthOf(q: String): Pair<Int, Int>? = Regex("(?i)\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+((?:19|20)\\d{2})\\b").find(q)
        ?.let { it.groupValues[2].toInt() to MONTHS.indexOf(it.groupValues[1].lowercase()) + 1 }
    private val DATE_CELL = Regex("\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4}")
    private val YMD = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.]\\d{1,2}$")
    private val DMY = Regex("^\\d{1,2}[-/.](\\d{1,2})[-/.](\\d{4})$")
    private fun ym(v: String): Pair<Int, Int>? {
        YMD.find(v.trim())?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        DMY.find(v.trim())?.let { return it.groupValues[2].toInt() to it.groupValues[1].toInt() }
        return null
    }

    /** The first column that holds dates: most rows have one, and nearly all of them are dates. */
    internal fun dateColumn(t: DocTable): Int? =
        t.columns.indices.firstOrNull { c -> t.once("dated$c") { t.rows.mapNotNull { it.text(c)?.takeIf(String::isNotBlank) }.let { v -> v.size >= t.rows.size / 2 && v.count { yearOf(it) != null } * 10 >= v.size * 9 } } }

    private fun pins(q: String, qWords: List<String>, t: DocTable): List<Pair<Int, String>> {
        val content = qWords.filter { it !in STOP }
        val month = monthOf(q)
        val qs = squash(q); val qSquashed = q.lowercase().split(Regex("\\s+")).map(::squash).toSet()
        fun numeric(c: Int) = numericCol(t, c)
        return t.columns.indices.filter { !numeric(it) || t.once("yearish$it") { t.distinct(it).all { v -> YEARISH.matches(v.trim()) } } }.mapNotNull { c ->
            val values = t.once("short$c") { t.distinct(c).asSequence().map { it.trim() }.filter { it.length in 2..40 }.toSet() }
            // A date column has a value per day (hundreds), but a date written in the question still pins its rows.
            val dates = values.size > 120 && t.once("dates$c") { values.count { DATE_CELL.matches(it) } * 10 >= values.size * 9 }
            if (values.size < 2 || (values.size > 120 && !dates)) return@mapNotNull null
            val hit = values.filter { v ->
                if (YEARISH.matches(v)) return@filter v in q && Regex("(?<![\\d-])" + Regex.escape(v) + "(?![\\d-])").containsMatchIn(q)
                // A date cell ("2024-01-01") must be written in the question as it stands: its parts "2024", "01" are in "2024-01-02" too.
                if (DATE_CELL.matches(v)) return@filter v in q && Regex("(?<![\\d])" + Regex.escape(v) + "(?![\\d])").containsMatchIn(q) ||
                    // "May 2019" for a monthly table dated "31-05-2019": the only date of that month in the column.
                    month?.let { ym -> ym(v) == ym && values.count { ym(it) == ym } == 1 } == true
                val vw = words(v).filter { it !in STOP && it !in SMALL }
                vw.isNotEmpty() && (vw.all { w -> content.any { same(it, w) } } || (squash(v).length >= 3 && squash(v) in qSquashed) || (vw.size >= 2 && squash(v).length >= 6 && squash(v) in qs))
            }.maxByOrNull { squash(it).length } ?: return@mapNotNull null
            c to hit
        }.let { found -> PhraseIndex.outermost(Text.tokens(q), found.map { it.second }).let { asked -> found.filter { it.second in asked } } }
    }

    private val YEAR = Regex("(?<![\\d-])(?:19|20)\\d{2}(?![\\d-])")
    /** The year a date cell falls in ("2016-03-01", "2016-03-01T00:00", "31-05-2019"), or null when the cell is not a date. */
    private val YEAR_FIRST = Regex("^((?:19|20)\\d{2})[-/.]\\d{1,2}[-/.]\\d{1,2}(?!\\d)")
    private val YEAR_LAST = Regex("^\\d{1,2}[-/. ](?:\\d{1,2}|[A-Za-z]{3,9})[-/. ]((?:19|20)\\d{2})(?!\\d)")
    internal fun yearOf(v: String): String? = YEAR_FIRST.find(v.trim())?.groupValues?.get(1)
        ?: YEAR_LAST.find(v.trim())?.groupValues?.get(1)

    /**
     * Columns that differ by a band ("under3_30h_plus", "under3_1_to_29h", "under3_no_care"): the numbers in the question, and a plain
     * "no", pick between them. Returns [chosen] when nothing in the question says otherwise, a better column, or null when it can't tell.
     */
    private fun band(q: String, chosen: Int, t: DocTable, known: List<String>): Int? {
        fun numbers(c: Int) = Regex("\\d+").findAll(t.columns[c]).map { it.value }.filter { it.length <= 3 }.toSet()
        // "no_care", not "Invoice No".
        fun none(c: Int) = words(t.columns[c]).let { w -> w.indexOf("no").let { it in 0 until w.size - 1 } }
        val cols = t.columns.indices.filter { numericCol(t, it) }
        val asked = Regex("(?<![\\d.,/]|\\d-)\\d{1,3}(?![\\d/%]|[.,]\\d|-\\d)").findAll(q).map { it.value }.filter { n -> known.none { k -> Regex("(?<!\\d)$n(?!\\d)").containsMatchIn(k) } }.toSet()
            .filter { n -> cols.any { n in numbers(it) } }.toSet()
        val saysNo = Regex("(?i)\\b(no|without|not|none|any)\\b").containsMatchIn(q)
        if (asked.all { it in numbers(chosen) } && (saysNo || !none(chosen))) return chosen
        val ok = cols.filter { c -> asked.all { it in numbers(c) } && (saysNo || !none(c)) }
        if (asked.isEmpty()) return null
        return ok.singleOrNull()
    }

    private fun bandUnclear(t: DocTable): AnswerRecord {
        val text = "I couldn't tell which column of ${t.title ?: t.doc.name} you mean. Several differ only by their range."
        return AnswerRecord(Outcome.MISSING, text, text)
    }

    private fun narrowed(q: String, qWords: List<String>, t: DocTable): AnswerRecord? {
        val content = qWords.filter { it !in STOP }
        fun numeric(c: Int) = numericCol(t, c)
        val filters = pins(q, qWords, t)
        // "Rice in Ludhiana in 2030" when the table stops at 2017: say there is no such row, never answer from another year.
        if (filters.isNotEmpty()) {
            val asked = Regex("(?<![\\d-])(19|20)\\d{2}(?![\\d-])").findAll(q).map { it.value }.toList()
            val yc = t.columns.indices.firstOrNull { yearCol(t, it) }
            if (yc != null && asked.isNotEmpty() && filters.none { it.first == yc }) {
                val years = t.rows.mapNotNull { it.text(yc)?.trim()?.take(4)?.toIntOrNull() }
                if (years.isNotEmpty() && asked.none { y -> y.toInt() in years }) {
                    val text = "No row in ${t.title ?: t.doc.name} has ${words(t.columns[yc]).joinToString(" ")} ${asked.joinToString(" or ")} for ${filters.joinToString(", ") { it.second }}. The table covers ${years.min()} to ${years.max()}."
                    return AnswerRecord(Outcome.MISSING, text, text, citations = emptyList())
                }
            }
        }
        if (filters.size < 2) return null
        val rows = t.rows.filter { r -> filters.all { (c, v) -> r.text(c)?.trim() == v } }
        if (rows.size != 1) return null
        val row = rows.single()
        val used = filters.map { it.first }.toSet()
        val keyWords = used.flatMap { words(t.columns[it]) }.toSet() + filters.flatMap { words(it.second) }
        val want = content.filter { w -> keyWords.none { same(it, w) } }
        val nums = t.columns.indices.filter { it !in used && numeric(it) }
        val scored = nums.map { c -> c to score(t.columns[c], want) }.filter { it.second >= 5 }
        val best = scored.maxOfOrNull { it.second }
        // "girls enrolled" names two columns equally (enrolled, girls): show both rather than guess.
        val cols = (if (best != null) scored.filter { it.second == best }.map { it.first }.take(3) else listOfNotNull(nums.singleOrNull()))
            .filter { row.cells.getOrNull(it) != null }
            .let { cs -> if (cs.size == 1) listOf(band(q, cs[0], t, filters.map { it.second }) ?: return bandUnclear(t)) else cs }
        if (cols.isEmpty() || cols.any { row.cells.getOrNull(it) == null }) return null
        val where = filters.joinToString(", ") { it.second }
        fun label(c: Int) = words(t.columns[c]).joinToString(" ").replaceFirstChar { it.uppercase() }
        val text = if (cols.size == 1) "${label(cols[0])} for $where: ${row.cells[cols[0]]!!.text}."
            else "For $where:\n" + cols.joinToString("\n") { "• ${label(it)}: ${row.cells[it]!!.text}" }
        return AnswerRecord(Outcome.ANSWERED, text, text.replace(":\n• ", ": ").replace("\n• ", "; "), citations = cols.map { cite(row.cells[it]!!.doc, row.cells[it]!!.block) })
    }
}
