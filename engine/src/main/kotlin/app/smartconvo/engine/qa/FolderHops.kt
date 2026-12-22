package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.calc.Calculator
import app.smartconvo.engine.calc.Rational
import app.smartconvo.engine.calc.Units
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.math.Dates
import app.smartconvo.engine.math.ParsedDate
import java.time.LocalDate

/**
 * Questions that need more than one document of a folder (question types from MultiHop-RAG and HotpotQA,
 * own rules and own test data):
 *  - comparison: "which supplier offers the cheaper chairs?" (one value per document, then min or max);
 *  - time order: "which quote came first?" (each document's own date);
 *  - bridge: "the extension of the person who approved the order" (find the person in one document, then
 *    ask about them in the others);
 *  - two parts: "who approved the order and what is their extension?".
 * Every answer cites the lines it used, from every document involved.
 */
class FolderHops {

    fun answer(q: String, docs: List<DocumentRevision>, ask: (String, List<DocumentRevision>) -> AnswerRecord): AnswerRecord? {
        if (docs.size < 2) return null
        val s = q.lowercase().trim().trimEnd('?', '.', ' ')
        return twoParts(q, s, docs, ask) ?: compare(s, docs) ?: order(s, docs) ?: bridge(q, s, docs, ask)
    }

    // ------------------------------------------------------------------ comparison

    private data class Found(val doc: DocumentRevision, val block: Block, val range: IntRange, val value: Rational, val shown: String)

    private fun compare(s: String, docs: List<DocumentRevision>): AnswerRecord? {
        val m = COMPARE.find(s) ?: return null
        val what = m.groupValues[1]
        val adj = m.groupValues[2]
        val topic = Text.contentTokens(m.groupValues[3]).map { Text.stem(it) }
        val cues = (topic + (ADJ_CUES[adj] ?: emptyList())).toSet()
        val wantsMin = adj in SMALLER
        // "Which school is cheaper?" when each file states several prices (tuition, bus): naming one of them would be a guess.
        if (adj in MONEY_ADJ && topic.isEmpty() && docs.any { d -> prices(d).size > 1 } && docs.none { d -> d.blocks.any { PRICE_LABEL.containsMatchIn(it.text) || it.header?.let(PRICE_LABEL::containsMatchIn) == true } }) {
            val some = docs.flatMap { prices(it) }.distinctBy { it.lowercase() }.take(3)
            val t = "These files state more than one price. Which should I compare" + (if (some.size > 1) ", for example: ${some.joinToString("; ")}?" else "?")
            return AnswerRecord(Outcome.CLARIFICATION, t, t)
        }
        val found = docs.mapNotNull { d -> valueIn(d, cues, money = adj in MONEY_ADJ, time = adj in TIME_ADJ) }
        if (found.size < 2 || found.map { it.doc.docId }.distinct().size < 2) return null
        val sorted = found.sortedBy { it.value }
        val best = if (wantsMin) sorted.first() else sorted.last()
        if (found.count { it.value.compareTo(best.value) == 0 } > 1) {
            val t = "They're the same: ${found.joinToString(" and ") { "${party(it.doc)} at ${it.shown}" }}."
            return AnswerRecord(Outcome.ANSWERED, t, t, citations = found.map { cite(it) })
        }
        val others = found.filter { it !== best }
        val t = "${party(best.doc)}, at ${best.shown}, against ${others.joinToString(" and ") { "${it.shown} from ${party(it.doc)}" }}."
        return AnswerRecord(Outcome.ANSWERED, t, t, citations = listOf(cite(best)) + others.map { cite(it) }, subject = what)
    }

    /** What each price in the running text is for: the words before it ("The tuition fee is Rs 84,000" → "the tuition fee"). */
    private fun prices(d: DocumentRevision): List<String> = d.blocks.filter { it.kind != BlockKind.CELL && it.kind != BlockKind.FURNITURE }
        .flatMap { b -> PRICED.findAll(b.text).map { it.groupValues[1].replaceFirstChar { c -> c.lowercase() } } }.distinct()

    /** The first number on the line that best matches [cues] (a price, a number of days, a length of warranty). */
    private fun valueIn(d: DocumentRevision, cues: Set<String>, money: Boolean, time: Boolean): Found? {
        var best: Found? = null; var bestScore = 0
        for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.HEADING) continue
            for (r in Text.sentences(b.text)) {
                val sent = b.text.substring(r.first, r.last + 1)
                val toks = Text.contentTokens(sent).map { Text.stem(it) }.toSet()
                val score = cues.count { it in toks }
                if (score == 0 || score <= bestScore) continue
                if (DATE_LIKE.containsMatchIn(sent) && !time) continue
                val amount = Units.amounts(sent).firstOrNull { a ->
                    when {
                        // "2. The Lessee shall pay…": the clause's own number is not a value.
                        CLAUSE_NO.find(sent)?.let { a.range.first <= it.range.last } == true -> false
                        time -> a.unit?.def?.dim == "time"
                        money -> a.unit == null && Regex("(?:rs\\.?|inr|₹|\\$)\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(sent.substring(0, a.range.first))
                        else -> true
                    }
                } ?: continue
                val v = if (time) Units.convert(amount.value, amount.unit!!, Units.unit("day")!!) else amount.value
                val raw = sent.substring(amount.range.first, amount.range.last + 1).trim()
                val shown = if (money) moneyShown(sent, amount.range) else raw
                best = Found(d, b, r, v, shown); bestScore = score
            }
        }
        return best
    }

    private fun moneyShown(sent: String, r: IntRange): String {
        val before = sent.substring(0, r.first).trimEnd()
        val cur = Regex("(Rs\\.?|INR|₹|\\$)$", RegexOption.IGNORE_CASE).find(before)?.value
        val after = Regex("^\\s*(each|per \\w+|a \\w+)").find(sent.substring(r.last + 1))?.value?.trim()
        return listOfNotNull(cur, sent.substring(r.first, r.last + 1).trim(), after).joinToString(" ")
    }

    // ------------------------------------------------------------------ time order

    private fun order(s: String, docs: List<DocumentRevision>): AnswerRecord? {
        ARRIVED.find(s)?.let { m -> arrived(m.groupValues[1] == "first", docs)?.let { return it } }
        val m = ORDER.find(s) ?: return null
        val kind = m.groupValues[1]
        val first = m.groupValues[2] in setOf("first", "earliest", "oldest", "earlier", "older")
        // Documents of the kind asked about ("quote"), each with its own date.
        val dated = docs.filter { d -> kindMatches(d, kind) }.mapNotNull { d -> dateOf(d)?.let { d to it } }
        if (dated.size < 2) return null
        val sorted = dated.sortedBy { it.second.second }
        val pick = if (first) sorted.first() else sorted.last()
        val rest = sorted.filter { it !== pick }
        val t = "The ${party(pick.first)} $kind, dated ${Dates.display(pick.second.second)}. " +
            rest.joinToString(" ") { "The ${party(it.first)} one is dated ${Dates.display(it.second.second)}." }
        return AnswerRecord(Outcome.ANSWERED, t.trim(), t.trim(), citations = (listOf(pick) + rest).map { (d, p) -> p.first })
    }

    /** "Which came in first?": every file says when it was received ("Received on: 4 March 2026"). */
    private fun arrived(first: Boolean, docs: List<DocumentRevision>): AnswerRecord? {
        val dated = docs.map { d ->
            val hits = d.blocks.filter { RECEIVED.containsMatchIn(it.text) }.mapNotNull { b -> (Dates.find(b.text) as? ParsedDate.Exact)?.let { b to it } }
            val (b, p) = hits.singleOrNull() ?: return null
            val i = b.text.indexOf(p.raw).coerceAtLeast(0)
            Triple(d, Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, i, i + p.raw.length, b.text), p.date)
        }.sortedBy { it.third }
        val pick = if (first) dated.first() else dated.last()
        if (dated.count { it.third == pick.third } > 1) return null
        val rest = dated.filter { it !== pick }
        fun name(d: DocumentRevision) = Templates.friendlyName(d.name).trim('“', '”')
        val t = "${name(pick.first)} came ${if (first) "first" else "last"}, received on ${Dates.display(pick.third)}. " + rest.joinToString(" ") { "${name(it.first)} was received on ${Dates.display(it.third)}." }
        return AnswerRecord(Outcome.ANSWERED, t, t, citations = (listOf(pick) + rest).map { it.second })
    }

    private fun kindMatches(d: DocumentRevision, kind: String): Boolean {
        val k = Text.stem(kind)
        if (k in setOf("document", "file", "one")) return true
        val head = (d.name + " " + d.blocks.take(3).joinToString(" ") { it.text }).lowercase()
        return Text.contentTokens(head).any { Text.stem(it) == k || (KIND_SYNONYMS[k]?.contains(Text.stem(it)) == true) }
    }

    private fun dateOf(d: DocumentRevision): Pair<Citation, LocalDate>? {
        for (b in d.blocks.take(12)) {
            val p = Dates.find(b.text) as? ParsedDate.Exact ?: continue
            val i = b.text.indexOf(p.raw).coerceAtLeast(0)
            return Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, i, i + p.raw.length, b.text) to p.date
        }
        return null
    }

    // ------------------------------------------------------------------ bridge

    private fun bridge(q: String, s: String, docs: List<DocumentRevision>, ask: (String, List<DocumentRevision>) -> AnswerRecord): AnswerRecord? {
        val m = BRIDGE.find(s) ?: return null
        val role = m.groupValues[2]
        val clause = m.groupValues[3]
        val person = role in PERSON_ROLES
        val (name, from) = findBridge(clause, person, docs) ?: return null
        // Ask the outer question about that name, in the documents that mention it (other than where we found it).
        val original = q.trim().trimEnd('?', '.', ' ')
        val outer = (if (original.length == s.length) original else s).replaceRange(m.range, name).replace(Regex("\\s+"), " ") + "?"
        val mention = docs.filter { d -> d.docId != from.doc.docId && d.blocks.any { it.text.contains(name, true) || it.text.contains(name.substringBefore(' '), false) } }
        var a = ask(outer, mention.ifEmpty { docs })
        // "How much does one chair cost from Kestrel?": the price line of that supplier's own document.
        if (a.outcome == Outcome.MISSING && PRICE_ASKED.containsMatchIn(s)) {
            val cues = Text.contentTokens(s.replaceRange(m.range, "")).map { Text.stem(it) }.toSet() + listOf("price", "cost", "rs", "each").map { Text.stem(it) }
            mention.firstNotNullOfOrNull { d -> valueIn(d, cues, money = true, time = false) }?.let { f ->
                val t = "${f.shown.replaceFirstChar { it.uppercase() }}."
                a = AnswerRecord(Outcome.ANSWERED, t, t, citations = listOf(cite(f)))
            }
        }
        if (a.outcome == Outcome.MISSING) return null
        val lead = if (person) "$name ${clause.trim()}." else "That's $name."
        val text = "${a.display.trimEnd()}\n$lead".let { if (a.display.contains(name, true)) a.display else it }
        return a.copy(display = text, speech = text, citations = a.citations + from.cite)
    }

    private data class Hit(val doc: DocumentRevision, val cite: Citation)

    /** The person or organisation the clause points at ("who approved the order" → Meera Das). */
    private fun findBridge(clause: String, person: Boolean, docs: List<DocumentRevision>): Pair<String, Hit>? {
        val want = Text.contentTokens(clause).filter { it !in setOf("we", "us", "our") }.map { Text.stem(it) }.toSet()
        if (want.isEmpty()) return null
        var best: Triple<DocumentRevision, Block, Int>? = null
        for (d in docs) {
            val head = Text.contentTokens(d.name + " " + d.blocks.take(2).joinToString(" ") { it.text }).map { Text.stem(it) }.toSet()
            for (b in d.blocks) {
                if (b.kind == BlockKind.FURNITURE) continue
                val toks = Text.contentTokens(b.text).map { Text.stem(it) }.toSet()
                val score = 2 * want.count { it in toks } + want.count { it in head }
                val name = names(b.text, person).firstOrNull()
                if (name != null && score > 0 && (best == null || score > best.third)) best = Triple(d, b, score)
            }
        }
        val (d, b, _) = best ?: return null
        val name = names(b.text, person).first()
        val i = b.text.indexOf(name)
        return name to Hit(d, Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, i, i + name.length, b.text))
    }

    private fun names(text: String, person: Boolean): List<String> =
        (if (person) PERSON else ORG).findAll(text).map { it.value.trim() }
            .filter { n -> n.split(' ').none { it.lowercase() in NOT_NAME } && (!person || !ORG.containsMatchIn(n)) }.toList()

    // ------------------------------------------------------------------ two parts

    private fun twoParts(q: String, s: String, docs: List<DocumentRevision>, ask: (String, List<DocumentRevision>) -> AnswerRecord): AnswerRecord? {
        val m = TWO_PARTS.find(s) ?: return null
        val a1 = ask(m.groupValues[1] + "?", docs)
        if (a1.outcome == Outcome.MISSING) return null
        val name = PERSON.find(a1.display)?.value?.trim() ?: return null
        val second = m.groupValues[2].replace(Regex("\\b(their|his|her)\\b"), "$name's").replace(Regex("\\b(they|he|she|them|him)\\b"), name)
        val a2 = ask("$second?", docs)
        if (a2.outcome == Outcome.MISSING) return null
        val t = a1.display.trimEnd() + "\n" + a2.display.trimEnd()
        return AnswerRecord(Outcome.ANSWERED, t, t, citations = a1.citations + a2.citations)
    }

    // ------------------------------------------------------------------ shared

    /** Who a document is from: the name after "Quotation - ", else its first organisation name, else its title. */
    private fun party(d: DocumentRevision): String {
        val title = d.blocks.firstOrNull()?.text?.trim().orEmpty()
        Regex("^[^-–:]{2,40}\\s[-–:]\\s(.{2,60})$").find(title)?.groupValues?.get(1)?.trim()?.let { if (PAPER_KIND.containsMatchIn(it)) return title.split(Regex("\\s[-–:]\\s"))[0].trim() else if (ORG.containsMatchIn(it) || it.split(' ').size <= 4) return it }
        d.blocks.firstNotNullOfOrNull { ORG.find(it.text)?.value?.trim() }?.let { return it }
        return d.name.substringBeforeLast('.').replace(Regex("[-_]"), " ")
    }

    private fun cite(f: Found) = Citation(f.doc.docId, f.doc.revision, f.doc.name, f.block.ordinal, f.block.locator, f.range.first, f.range.last + 1, f.block.text)

    companion object {
        private val COMPARE = Regex("^(?:which (\\w+(?: \\w+)?)|who)\\s+(?:\\w+\\s+)?(?:the )?(cheaper|cheapest|costlier|lower|lowest|higher|highest|faster|fastest|quicker|quickest|sooner|slower|slowest|longer|longest|shorter|shortest|bigger|biggest|larger|largest|smaller|smallest|more|less|fewer)\\b(.*)$")
        private val SMALLER = setOf("cheaper", "cheapest", "lower", "lowest", "faster", "fastest", "quicker", "quickest", "sooner", "shorter", "shortest", "smaller", "smallest", "less", "fewer")
        private val MONEY_ADJ = setOf("cheaper", "cheapest", "costlier")
        private val TIME_ADJ = setOf("faster", "fastest", "quicker", "quickest", "sooner", "slower", "slowest")
        private val ADJ_CUES = mapOf(
            "cheaper" to listOf("price", "cost", "rs", "each"), "cheapest" to listOf("price", "cost", "rs", "each"), "costlier" to listOf("price", "cost", "rs", "each"),
            "faster" to listOf("deliveri", "deliver", "within", "day"), "fastest" to listOf("deliveri", "deliver", "within", "day"),
            "quicker" to listOf("deliveri", "deliver", "within", "day"), "sooner" to listOf("deliveri", "deliver", "within", "day"),
            "slower" to listOf("deliveri", "deliver", "within", "day"),
        ).mapValues { (_, v) -> v.map { Text.stem(it) } }
        private val ARRIVED = Regex("^which (?:\\w+ )?(?:came|arrived|was received|got here)(?: in)? (first|last)$")
        private val RECEIVED = Regex("(?i)\\b(?:received|arrived)\\b")
        private val ORDER = Regex("^which (\\w+) (?:came|come|was|is|arrived|is dated|was dated|was sent|was made)?\\s*(?:the )?(first|earliest|oldest|latest|last|newest|most recent|earlier|older|newer)\\b")
        private val KIND_SYNONYMS = mapOf("quot" to setOf("quotat", "quot", "estim"), "bill" to setOf("invoic", "bill"), "invoic" to setOf("invoic", "bill"))
        private val BRIDGE = Regex("\\b(the (person|supplier|company|vendor|firm|employee|manager|one|man|woman|seller|shop) (?:who|that|which|whom|we|i)\\s+([a-z' ]+?))(?=$|\\s+(?:in|on|at)\\s+the\\s+\\w+$)")
        private val PERSON_ROLES = setOf("person", "employee", "manager", "man", "woman")
        private val TWO_PARTS = Regex("^((?:who|which \\w+) [^?]+?) and ((?:what|where|when|how)\\b[^?]*\\b(?:their|his|her|they|he|she|them|him)\\b[^?]*)$")
        private val PRICE_ASKED = Regex("\\b(?:how much|cost|price|rate)\\b")
        private val PERSON = Regex("\\b[A-Z][a-z]+ [A-Z][a-z]+(?: [A-Z][a-z]+)?\\b")
        private val ORG = Regex("\\b(?:[A-Z][a-z]+ ){1,3}(?:Supplies|Traders|Labs?|Ltd|Limited|Inc|LLP|Pvt|Corp|Corporation|Company|Technologies|Solutions|Services|Enterprises|Industries|Bank|Group|Stores?)\\b")
        private val NOT_NAME = setOf("office", "manager", "purchase", "order", "quote", "quotation", "staff", "list", "riverside", "approved", "placed", "delivery", "warranty")
        /** "Sunrise Public School - Admission circular": the party stands before the dash. */
        private val PAPER_KIND = Regex("(?i)\\b(?:circular|letter|agreement|contract|quotation|quote|report|notice|policy|handbook|statement|brochure|receipt|invoice)$")
        private val PRICED = Regex("(?i)((?:the |a )?[a-z]+(?: [a-z]+){0,2})(?: is| costs?| are|:) (?:Rs\\.?|INR|₹|\\$)\\s*\\d")
        private val PRICE_LABEL = Regex("(?i)^\\s*(?:total|grand total|(?:unit |total )?price|amount|cost)\\b")
        private val CLAUSE_NO = Regex("^\\s*\\(?\\d{1,2}(?:\\.\\d{1,2})*[.)]\\s")
        private val DATE_LIKE = Regex("\\b(?:dated|date)\\b", RegexOption.IGNORE_CASE)
    }
}
