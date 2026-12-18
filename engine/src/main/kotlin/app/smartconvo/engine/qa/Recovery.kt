package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.knowledge.Knowledge

/**
 * The "try again before giving up" step, run after the first answer:
 *
 * 1. Nothing found: ask again in other words. Synonyms the documents actually use ("people under lease" →
 *    "residents"), then the textbook term behind everyday wording ("why do we go forward when the bus stops"
 *    → inertia). At most [Knowledge.RecoverySettings.maxRetries] tries.
 * 2. Found, but the wrong kind of value: a battery-capacity question answered with "45 W" (that's the
 *    charger). Look for a value in the right unit near the asked words; if there is none, say so plainly
 *    instead of passing the wrong value off.
 * 3. Found, but cut before an exception: "excluded during the first 30 days" must keep ", except for
 *    accidental injuries". The rest of the sentence is added when it holds except / unless / other than.
 *
 * Every retry goes through the normal engine, so its answer is checked and cited like any other.
 */
class Recovery(private val k: Knowledge = Knowledge.bundled) {

    fun improve(
        q: String, first: AnswerRecord, docs: List<DocumentRevision>, docWords: () -> Set<String>,
        previous: Pair<String, AnswerRecord>? = null, ask: (String) -> AnswerRecord,
    ): AnswerRecord {
        val a = recover(q, first, docs, docWords, previous, ask)
        // "When will it be paid?" answered with a line that holds no date or time is not an answer.
        if (a.outcome == Outcome.ANSWERED && a.calculation.isEmpty() && WHEN_Q.containsMatchIn(q.lowercase().trim()) && !TIME_IN.containsMatchIn(a.display)) {
            val t = "I couldn't find when that happens in your documents."
            return AnswerRecord(Outcome.MISSING, t, t)
        }
        // "Who is Friday's keynote speaker?" answered with Monday's line: a day or month the question names must be
        // in the answer's own sentence, or the answer belongs to a neighbour.
        if (a.outcome == Outcome.ANSWERED && a.calculation.isEmpty()) {
            val asked = DAY_OR_MONTH.findAll(q.lowercase()).map { it.value.take(3) }.toSet()
            val said = DAY_OR_MONTH.findAll(a.citations.joinToString(" ") { it.spanText }.lowercase() + " " + a.display.lowercase()).map { it.value.take(3) }.toSet()
            if (asked.isNotEmpty() && said.isNotEmpty() && asked.none { it in said }) {
                val t = "I couldn't find that for ${DAY_OR_MONTH.find(q)?.value ?: "that day"} in your documents."
                return AnswerRecord(Outcome.MISSING, t, t)
            }
        }
        // "Who signed the Bluepeak quote?" answered with a line that only shares the title words (Bluepeak, quote):
        // the line must hold the question's own action or role word.
        if (a.outcome == Outcome.ANSWERED && a.calculation.isEmpty() && a.field == null && WHO_Q.containsMatchIn(q.lowercase().trim()) && onlyTitleWords(q, a)) {
            val t = "I couldn't find that in your documents."
            return AnswerRecord(Outcome.MISSING, t, t)
        }
        return a
    }

    private fun onlyTitleWords(q: String, a: AnswerRecord): Boolean {
        val c = a.citations.singleOrNull() ?: return false
        val title = Text.contentTokens((c.locator.heading ?: "") + " " + c.docName.replace(Regex("[-_.]"), " ")).map { Text.stem(it) }.toSet()
        // Only a plain quoted line (not a record a reader built), and only for an action word ("signed", "approved").
        if (Text.normalize(c.spanText).trim() !in Text.normalize(a.display)) return false
        // Party verbs ("issued", "raised", "billed") are answered by the sender/receiver readers, not by a quoted line.
        val verbs = Regex("[a-z]{3,}ed\\b").findAll(q.lowercase()).map { it.value }.filter { it !in PARTY_VERBS }.toList()
        if (verbs.isEmpty()) return false
        val asked = verbs.flatMap { Text.contentTokens(it) }.map { Text.stem(it) }.filter { it !in title }
        if (asked.isEmpty()) return false
        val span = Text.contentTokens(c.spanText).map { Text.stem(it) }.toSet()
        fun same(w: String) = w in span || k.synonyms.any { g -> g.words.any { Text.stem(Text.normalize(it)) == w } && g.words.any { Text.stem(Text.normalize(it)) in span } }
        return asked.none { same(it) }
    }

    private fun recover(
        q: String, first: AnswerRecord, docs: List<DocumentRevision>, docWords: () -> Set<String>,
        previous: Pair<String, AnswerRecord>?, ask: (String) -> AnswerRecord,
    ): AnswerRecord {
        var a = first
        // An answer that shares no word with the question ("how does a rocket go up" -> "Newton's first law
        // describes it") is a miss in disguise: recover, and keep the first answer only if nothing better turns up.
        val offTopic = a.outcome == Outcome.ANSWERED && a.calculation.isEmpty() && offTopic(q, a)
        if (offTopic) a = a.copy(outcome = Outcome.MISSING)
        // Everyday wording of a textbook idea ("rocket goes up"): the passage that uses the asker's own words
        // together with the concept's terms beats a bare "what is <term>" lookup.
        val conceptTerms = if (a.outcome == Outcome.MISSING) concept(q.lowercase())?.terms else null
        conceptTerms?.let { t -> search(q + " " + t.joinToString(" "), docs, minCover = CONCEPT_COVER)?.let { return keepExceptions(it, docs) } }
        if (a.outcome == Outcome.MISSING) {
            for (v in variants(q, docWords()).take(k.recovery.maxRetries)) {
                val again = ask(v)
                if (again.outcome == Outcome.ANSWERED || again.outcome == Outcome.CALCULATED) { a = again; break }
            }
        }
        // Still nothing: a value in the unit the question wants ("how big is the battery" → mAh), then a
        // sentence search over the documents with one round of feedback terms.
        if (a.outcome == Outcome.MISSING) typeOf(q)?.let { t -> typedValue(q, t, docs)?.let { return it } }
        if (a.outcome == Outcome.MISSING) {
            // Everyday wording: search with the concept's textbook terms added ("rocket goes up" + third law).
            val withTerms = concept(q.lowercase())?.let { c -> q + " " + c.terms.joinToString(" ") }
            (search(q, docs) ?: withTerms?.let { search(it, docs, minCover = CONCEPT_COVER) })?.let { return keepExceptions(it, docs) }
            // A follow-up ("why does it happen?") borrows the topic words of the turn before (QuReTeC idea: add
            // chosen terms, don't rewrite), unless it names a new topic of its own (TopiOCQA's topic switch).
            carried(q, previous, docWords())?.let { extra -> nearPrevious(q, extra, previous!!.second, docs)?.let { return keepExceptions(it, docs) } }
        }
        if (offTopic && a.outcome == Outcome.MISSING) return first
        // "What is the notice period?" answered with a line that only mentions it ("Rent stays payable during the
        // notice period"): the line that gives the amount ("two months written notice") is the answer.
        if (a.outcome == Outcome.ANSWERED) amountFor(q, a, docs)?.let { return keepExceptions(it, docs) }
        // "What is friction?" answered with a sentence that only mentions it: prefer the one that defines it.
        if (a.outcome == Outcome.ANSWERED) definition(q, a, docs)?.let { a = it }
        if (a.outcome == Outcome.ANSWERED) a = withLeadIn(a)
        if (a.outcome == Outcome.ANSWERED) {
            typeOf(q)?.let { t -> if (wrongKind(a.display, t)) return typedValue(q, t, docs) ?: notThatKind(t, a) }
            a = keepExceptions(a, docs)
        }
        return a
    }

    /**
     * Topic words to carry from the previous turn into a follow-up, or null when this is not a follow-up or
     * it switches topic: the previous question's content words the documents use, plus the cited section title.
     */
    fun carried(q: String, previous: Pair<String, AnswerRecord>?, docWords: Set<String>): String? {
        val (pq, pa) = previous ?: return null
        if (pa.outcome == Outcome.MISSING) return null
        val own = Text.contentTokens(q).filter { it !in GENERIC }.map { Text.stem(it) }
        val before = (Text.contentTokens(pq) + Text.contentTokens(pa.citations.firstOrNull()?.locator?.heading ?: "")).filter { it !in GENERIC }.map { Text.stem(it) }.toSet()
        val followUp = FOLLOW_UP.containsMatchIn(q.lowercase())
        // A word the documents use that the last turn did not: the asker moved on.
        val newTopic = own.any { it in docWords && it !in before && it.length > 3 }
        if (!followUp || newTopic) return null
        val terms = before.filter { it in docWords && it !in own }
        return terms.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    /**
     * The best sentence for a follow-up, looked for only around the passage the last answer came from (that
     * block and the rest of its section): the question's own words count double, the carried topic words once,
     * and "why" wants a reason, "how much / how many" a number. Sentences already shown come last.
     */
    private fun nearPrevious(q: String, carried: String, last: AnswerRecord, docs: List<DocumentRevision>): AnswerRecord? {
        val c = last.citations.firstOrNull() ?: return null
        val doc = docs.firstOrNull { it.docId == c.docId } ?: return null
        val at = doc.blocks.getOrNull(c.blockOrdinal) ?: return null
        val heading = at.locator.heading
        val blocks = doc.blocks.filter { b ->
            b.kind != BlockKind.FURNITURE && b.kind != BlockKind.HEADING && b.kind != BlockKind.CELL &&
                (b.ordinal == at.ordinal || (heading != null && b.locator.heading == heading))
        }
        val own = Text.contentTokens(q).filter { it !in GENERIC }.map { Text.stem(it) }.toSet()
        val carry = Text.contentTokens(carried).map { Text.stem(it) }.toSet()
        val lq = q.lowercase().trim()
        val shown = Text.normalize(last.display)
        var best: Triple<app.smartconvo.engine.Block, IntRange, Double>? = null
        for (b in blocks) for (r in Text.sentences(b.text)) {
            val sent = b.text.substring(r.first, r.last + 1)
            val toks = Text.contentTokens(sent).map { Text.stem(it) }.toSet()
            var score = 2.0 * own.count { it in toks } + carry.count { it in toks }
            if (lq.startsWith("why") && REASON.containsMatchIn(sent)) score += 3
            if (Regex("^(?:how much|how many|up to how)").containsMatchIn(lq) && sent.any(Char::isDigit)) score += 3
            if (Regex("^(?:when|after how long|how long)").containsMatchIn(lq) && VALUE.containsMatchIn(sent)) score += 3
            if (Text.normalize(sent) in shown) score -= 0.5
            if (best == null || score > best.third) best = Triple(b, r, score)
        }
        val (b, r, score) = best ?: return null
        if (score < 2.5) return null
        val text = b.text.substring(r.first, r.last + 1).trim().replace(Regex("\\s+"), " ")
        val cite = Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, r.first, r.last + 1, b.text)
        return AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(cite))
    }

    /** True when none of the question's own words (stemmed, two letters or more) appear in the answer or its passage. */
    private fun offTopic(q: String, a: AnswerRecord): Boolean {
        if (a.field != null || a.subject != null || a.options.isNotEmpty()) return false  // a structured reader answered
        // "Contact details?" answered with the phone numbers or an email: on topic, even with no word in common.
        if (CONTACT_ASK.containsMatchIn(q) && (app.smartconvo.engine.structure.Contacts.phones(a.display).isNotEmpty() || '@' in a.display)) return false
        val asked = Text.contentTokens(q).filter { it !in GENERIC && it.length > 2 }.map { Text.stem(it) }.toSet()
        if (asked.isEmpty()) return false
        val seen = (Text.contentTokens(a.display) + a.citations.flatMap { Text.contentTokens(it.blockText) }).map { Text.stem(it) }.toSet()
        // A synonym counts as the same word ("tenants" answered with "residents").
        fun same(w: String) = w in seen || k.synonyms.any { g -> g.words.any { Text.stem(Text.normalize(it)) == w } && g.words.any { Text.stem(Text.normalize(it)) in seen } }
        return asked.none { same(it) }
    }

    // ------------------------------------------------------------------ 1. other words

    /** Rewordings to try, best first: synonyms the documents use, then a concept's textbook term. */
    fun variants(q: String, docWords: Set<String>): List<String> {
        val out = mutableListOf<String>()
        val s = q.lowercase()
        // Synonyms: swap a word the documents don't use for one from its group that they do.
        val words = Regex("[a-z][a-z'-]+").findAll(s).map { it.value }.toList()
        var swapped = s
        for (w in words) {
            if (Text.stem(w) in docWords) continue
            val group = k.synonyms.firstOrNull { g -> g.words.any { it.equals(w, true) || Text.stem(it) == Text.stem(w) } }
            val use = group?.words?.firstOrNull { it.lowercase() != w && Text.stem(Text.normalize(it)) in docWords }
                // WordNet and the business list: "earnings" asked, "salary" written. One-word swaps only.
                ?: if (w.length >= 4 && w !in GENERIC && w !in LOOSE && !app.smartconvo.engine.index.Synonyms.isFieldWord(Text.stem(w)))
                    app.smartconvo.engine.index.WordFamilies.of(w).firstOrNull { it.length >= 4 && !it.contains(' ') && it !in LOOSE && Text.stem(Text.normalize(it)) in docWords } else null
            if (use == null) continue
            swapped = swapped.replace(Regex("\\b${Regex.escape(w)}\\b"), use)
        }
        if (swapped != s) out += swapped
        // Word endings: "reserve" asked, "reservations" written; "pay" / "payment", "supervises" / "supervision".
        var derived = s
        for (w in words) {
            if (w.length < 3 || Text.stem(w) in docWords || w in GENERIC || w in LOOSE) continue
            val root = root(w) ?: continue
            val match = docWords.filter { d -> d != w && root(d) == root }.minByOrNull { it.length } ?: continue
            derived = derived.replace(Regex("\\b${Regex.escape(w)}\\b"), match)
        }
        if (derived != s && derived != swapped) out += derived
        // Concepts: everyday wording → the term the document would use.
        concept(s)?.let { c ->
            c.terms.firstOrNull { t -> Text.contentTokens(t).all { it in docWords } }?.let { term -> out += "what is $term" }
        }
        return out.distinct().filter { it != s }
    }

    /** A word's family root for word-ending matches: "reservations", "reserve" → "reserv"; "payment", "pay" → "pay". */
    private fun root(w: String): String? {
        var t = w.lowercase()
        if (t.length > 4 && t.endsWith("s") && !t.endsWith("ss")) t = t.dropLast(1)
        for (suf in DERIVATIONAL) if (t.length - suf.length >= 3 && t.endsWith(suf)) { t = t.dropLast(suf.length); break }
        if (t.length > 3 && t.endsWith("e")) t = t.dropLast(1)
        return t.takeIf { it.length >= 3 && it.length + 1 >= w.length / 2 }
    }

    /** The concept whose cue best matches the question: a cue phrase inside it, or most of a cue's words. */
    fun concept(s: String): Knowledge.Concept? {
        val q = s.lowercase()
        val qt = Text.contentTokens(q).map { Text.stem(it) }.toSet()
        var best: Knowledge.Concept? = null
        var bestScore = 0.0
        for (c in k.concepts) for (cue in c.cues) {
            val score = if (q.contains(cue)) 1.0 else {
                val ct = Text.contentTokens(cue).filter { it !in GENERIC }.map { Text.stem(it) }.distinct()
                if (ct.isEmpty()) 0.0 else ct.count { it in qt }.toDouble() / ct.size
            }
            if (score > bestScore) { bestScore = score; best = c }
        }
        return best.takeIf { bestScore >= CUE_MATCH }
    }

    // ------------------------------------------------------------------ 2. the right kind of value

    /** The answer type a question asks for, by its longest matching wording. */
    fun typeOf(q: String): Knowledge.AnswerType? {
        val s = " " + q.lowercase().replace(Regex("[^a-z0-9 ]"), " ") + " "
        return k.answerTypes.mapNotNull { t -> t.asks.filter { s.contains(" $it ") }.maxOfOrNull { it.length }?.let { t to it } }
            .maxByOrNull { it.second }?.first
    }

    /** True when the answer's values are all in a unit this question rules out (mAh asked, only W given). */
    fun wrongKind(text: String, t: Knowledge.AnswerType): Boolean {
        val units = VALUE.findAll(text).map { it.groupValues[2] }.toList()
        if (units.isEmpty()) return false
        val ok = units.any { u -> t.units.any { it.equals(u, ignoreCase = it.length > 1 || u.length > 1) && sameCase(it, u) } }
        val bad = units.any { u -> t.rejectUnits.any { it == u || it.equals(u, true) && u.length > 2 } }
        return !ok && bad
    }

    private fun sameCase(a: String, b: String) = a.length > 2 || a == b

    /** A value in an allowed unit, from the block that best matches the question's words. */
    private fun typedValue(q: String, t: Knowledge.AnswerType, docs: List<DocumentRevision>): AnswerRecord? {
        val asked = Text.contentTokens(q).toSet() + t.asks.flatMap { Text.contentTokens(it) }
        var best: Triple<DocumentRevision, app.smartconvo.engine.Block, MatchResult>? = null
        var bestScore = -1
        for (d in docs) for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE) continue
            val m = VALUE.findAll(b.text).firstOrNull { m -> t.units.any { it.equals(m.groupValues[2], ignoreCase = it.length > 1) } } ?: continue
            val score = Text.contentTokens(b.text).count { it in asked }
            if (score > bestScore) { bestScore = score; best = Triple(d, b, m) }
        }
        val (d, b, m) = best ?: return null
        val label = t.name.replace('_', ' ').replaceFirstChar { it.uppercase() }
        val cite = Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, m.range.first, m.range.last + 1, b.text)
        return AnswerRecord(Outcome.ANSWERED, "$label: ${m.value.trim()}.", "$label: ${m.value.trim()}.", citations = listOf(cite), rawValue = m.value.trim())
    }

    private fun notThatKind(t: Knowledge.AnswerType, wrong: AnswerRecord): AnswerRecord {
        val what = t.name.replace('_', ' ')
        val text = "I couldn't find the $what in your documents. The closest value is ${VALUE.find(wrong.display)?.value?.trim() ?: "a different measure"}, which measures ${measures(wrong.display)}."
        return AnswerRecord(Outcome.MISSING, text, text, citations = wrong.citations)
    }

    /** What the value's unit measures, from the units table ("18 W" → "power"). */
    private fun measures(display: String): String =
        app.smartconvo.engine.calc.Units.amounts(display).firstNotNullOfOrNull { it.unit?.def?.dim?.takeIf { d -> d != "percent" } } ?: "something else"

    // ------------------------------------------------------------------ sentence search with feedback

    /**
     * Scores every sentence by the rare question words it contains (idf-weighted), then re-scores once with
     * the strongest other words of the top three sentences (pseudo-relevance feedback, the RM3 idea from
     * Anserini, own code). Answers only when the best sentence holds most of the question's weight.
     */
    fun search(q: String, docs: List<DocumentRevision>, minCover: Double = k.recovery.minScore.coerceAtLeast(0.5)): AnswerRecord? {
        // A question about a person ("his address") needs that person's record, not any sentence with the word;
        // and one word alone is too little to trust a sentence match.
        if (PERSONAL.containsMatchIn(q.lowercase())) return null
        val askedRaw = Text.contentTokens(q).filter { it !in GENERIC }.map { Text.stem(it) }.distinct()
        if (askedRaw.size < MIN_SEARCH_WORDS) return null
        data class Sent(val d: DocumentRevision, val b: app.smartconvo.engine.Block, val r: IntRange, val toks: Set<String>)
        val sents = docs.flatMap { d -> d.blocks.filter { it.kind != BlockKind.FURNITURE && it.kind != BlockKind.CELL && it.kind != BlockKind.HEADING }.flatMap { b ->
            // A sentence also carries its section title's words ("9.3 Third law" over "A rocket rises ...").
            val head = Text.contentTokens(b.locator.heading ?: "").map { Text.stem(it) }
            val ranges = Text.sentences(b.text)
            val refs = app.smartconvo.engine.index.Coref.referents(b.text, ranges)
            ranges.mapIndexed { i, r -> Sent(d, b, r, (Text.contentTokens(b.text.substring(r.first, r.last + 1)).map { Text.stem(it) } + head + refs[i].map { Text.stem(it) }).toSet()) }
        } }
        if (sents.isEmpty()) return null
        val df = HashMap<String, Int>()
        for (s in sents) for (t in s.toks) df[t] = (df[t] ?: 0) + 1
        // A slip the spelling step left alone ("coverd") still matches its one-edit neighbour ("cover").
        // Numbers and IDs are never matched loosely: an ID the documents don't hold means no answer.
        if (askedRaw.any { t -> t.any(Char::isDigit) && t !in df }) return null
        val asked = askedRaw.map { t -> if (t in df || t.length < 4 || t.any(Char::isDigit)) t else df.keys.filter { it.length >= 4 && Typos.distance(t, it, 1) <= 1 }.maxByOrNull { df[it]!! } ?: t }.distinct()
        fun idf(t: String) = kotlin.math.ln(1.0 + sents.size.toDouble() / ((df[t] ?: 0) + 0.5))
        val expanded = asked.associateWith { t -> app.smartconvo.engine.index.Synonyms.expand(t) + t }
        // Words no document uses (a slip like "whn") can't be matched, so they don't count against a sentence.
        val qWeight = asked.sumOf { t -> expanded[t]!!.filter { it in df }.maxOfOrNull { idf(it) } ?: 0.0 }
        fun base(s: Sent) = asked.sumOf { t -> expanded[t]!!.filter { it in s.toks }.maxOfOrNull { idf(it) } ?: 0.0 }
        val first = sents.map { it to base(it) }.sortedByDescending { it.second }
        val top = first.take(3).filter { it.second > 0 }
        if (top.isEmpty()) return null
        val feedback = top.flatMap { it.first.toks }.filter { it !in asked && it !in GENERIC }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value * idf(it.key) }.take(FEEDBACK_TERMS).map { it.key }.toSet()
        val (best, score) = sents.map { s -> s to base(s) + FEEDBACK_WEIGHT * feedback.count { it in s.toks } }.maxByOrNull { it.second } ?: return null
        val covered = base(best)
        val matched = asked.count { t -> expanded[t]!!.any { it in best.toks } }
        if (matched < MIN_SEARCH_WORDS) return null
        if (covered < minCover * qWeight || score <= 0) return null
        // "This tendency is called inertia." leans on the sentence before it: show both.
        val prev = if (ANAPHORA.containsMatchIn(best.b.text.substring(best.r.first, best.r.last + 1))) Text.sentences(best.b.text).lastOrNull { it.last < best.r.first } else null
        val start = prev?.first ?: best.r.first
        var start2 = start
        // A heading line glued on top ("9.3 Third law\nFor every action ...") is not part of the answer.
        best.b.text.substring(start, best.r.last + 1).let { t -> val nl = t.indexOf('\n'); if (nl in 1..60 && !t.substring(0, nl).trimEnd().endsWith('.')) start2 = start + nl + 1 }
        // "... weighs as much as the ship. This upward push is called buoyancy." names the idea: keep it.
        val after = Text.sentences(best.b.text).firstOrNull { it.first > best.r.last }
            ?.takeIf { r -> best.b.text.substring(r.first, r.last + 1).let { ANAPHORA.containsMatchIn(it) && NAMES_IT.containsMatchIn(it) } }
        val end = after?.let { it.last + 1 } ?: (best.r.last + 1)
        val text = best.b.text.substring(start2, end).trim().replace(Regex("\\s+"), " ")
        val cite = Citation(best.d.docId, best.d.revision, best.d.name, best.b.ordinal, best.b.locator, start2, end, best.b.text)
        return AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(cite))
    }

    /** A sentence with an amount for "what is the <thing> period / fee / limit" when the answer has none. */
    private fun amountFor(q: String, a: AnswerRecord, docs: List<DocumentRevision>): AnswerRecord? {
        val m = AMOUNT_NOUN.find(q.lowercase().trim().trimEnd('?', '.', ' ')) ?: return null
        if (HAS_AMOUNT.containsMatchIn(a.display)) return null
        val modifier = m.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let { Text.stem(it) }
        val noun = m.groupValues[2]
        val c = a.citations.firstOrNull()
        val pool = docs.sortedByDescending { it.docId == c?.docId }
        for (d in pool) for (b in d.blocks.sortedByDescending { it.ordinal == c?.blockOrdinal }) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.HEADING) continue
            for (r in Text.sentences(b.text)) {
                val sent = b.text.substring(r.first, r.last + 1)
                val toks = Text.contentTokens(sent).map { Text.stem(it) }.toSet()
                if (modifier != null && modifier !in toks) continue
                if (modifier == null && Text.stem(noun) !in toks) continue
                val amt = (if (noun in TIME_NOUNS) DURATION_AMT else HAS_AMOUNT).find(sent) ?: continue
                if (Text.normalize(sent) in Text.normalize(a.display)) continue
                val text = sent.trim().replace(Regex("\\s+"), " ")
                val cite = Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, r.first, r.last + 1, b.text)
                return AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(cite), rawValue = amt.value.trim())
            }
        }
        return null
    }

    /** For "what is X": a sentence that says "X is ...", "X means ..." or "... is called X" beats a mere mention. */
    private fun definition(q: String, a: AnswerRecord, docs: List<DocumentRevision>): AnswerRecord? {
        val m = WHAT_IS.find(q.lowercase().trim()) ?: return null
        val term = m.groupValues[1].trim().trimEnd('?', '.', ' ')
        if (term.isEmpty() || term.split(' ').size > 4) return null
        val defines = Regex("(?i)^\\s*(?:an? |the )?${Regex.escape(term)}s? (?:is|are|means|refers to)\\b|\\b(?:is|are) called (?:an? |the )?${Regex.escape(term)}\\b|\\b${Regex.escape(term)}s? (?:is|are) (?:the|a|an) ")
        if (defines.containsMatchIn(a.display)) return null
        for (d in docs) for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL) continue
            for (r in Text.sentences(b.text)) {
                val sent = b.text.substring(r.first, r.last + 1)
                if (!defines.containsMatchIn(sent)) continue
                val text = sent.trim().replace(Regex("\\s+"), " ")
                val cite = Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, r.first, r.last + 1, b.text)
                return AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(cite))
            }
        }
        return null
    }

    /** "This tendency is called inertia." alone says nothing: add the sentence it points back to. */
    fun withLeadIn(a: AnswerRecord): AnswerRecord {
        val c = a.citations.singleOrNull() ?: return a
        if (!ANAPHORA.containsMatchIn(a.display) || a.display.length > 160) return a
        val prev = Text.sentences(c.blockText).lastOrNull { it.last < c.start } ?: return a
        var from = prev.first
        c.blockText.substring(prev.first, prev.last + 1).let { t -> val nl = t.indexOf('\n'); if (nl in 1..60 && !t.substring(0, nl).trimEnd().endsWith('.')) from = prev.first + nl + 1 }
        val lead = c.blockText.substring(from, prev.last + 1).trim().replace(Regex("\\s+"), " ")
        if (lead.length > 300) return a
        return a.copy(display = "$lead ${a.display}", speech = "$lead ${a.speech}", citations = listOf(c.copy(start = from)))
    }

    // ------------------------------------------------------------------ 3. exceptions and conditions

    /** Adds the rest of the sentence when the answer stops before "except", "unless" or "other than". */
    fun keepExceptions(a: AnswerRecord, docs: List<DocumentRevision>): AnswerRecord {
        val c = a.citations.singleOrNull() ?: return a
        if (EXCEPTION.containsMatchIn(a.display)) return a
        val text = c.blockText
        if (c.end >= text.length) return a
        val sentenceEnd = Regex("[.;](\\s|$)").find(text, c.end)?.range?.first ?: text.length
        val rest = text.substring(c.end, sentenceEnd)
        val m = EXCEPTION.find(rest) ?: return a
        val clause = rest.substring(m.range.first).trim().trimEnd(',', ' ')
        val display = a.display.trimEnd().trimEnd('.') + ", " + clause + "."
        return a.copy(display = display, speech = a.speech.trimEnd().trimEnd('.') + ", " + clause + ".")
    }

    companion object {
        private val CONTACT_ASK = Regex("(?i)\\b(?:cont[ae]ct|phone|mobile|call|reach|e-?mail|whats ?app|number)")
        private const val CUE_MATCH = 0.6
        private const val FEEDBACK_TERMS = 5
        private const val MIN_SEARCH_WORDS = 2
        private const val CONCEPT_COVER = 0.25
        private val FOLLOW_UP = Regex("\\b(?:it|its|it's|this|that|these|those|they|them|their|he|she|his|her)\\b|^(?:and|so|but|then|also)\\b|^(?:what about|how about)\\b")
        private val PARTY_VERBS = setOf("issued", "raised", "billed", "invoiced", "sent", "addressed", "charged", "prepared", "generated", "created", "received")
        private val AMOUNT_NOUN = Regex("^(?:what(?:'s| is| are)|how long is|how much is) (?:the |my |our )?([a-z]+ )?(period|limit|fee|fees|deposit|charge|charges|amount|rent|term|duration|cap|penalty|fine|interest|rate)$")
        private val TIME_NOUNS = setOf("period", "term", "duration")
        private val NUM_WORD = "(?:\\d[\\d,.]*|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|sixty|ninety)"
        private val DURATION_AMT = Regex("\\b$NUM_WORD\\s*(?:\\(\\d+\\)\\s*)?(?:days?|weeks?|months?|years?|hours?)\\b", RegexOption.IGNORE_CASE)
        private val HAS_AMOUNT = Regex("\\d|\\b(?:one|two|three|four|five|six|seven|eight|nine|ten|twelve|fifteen|twenty|thirty|sixty|ninety)\\s+(?:days?|weeks?|months?|years?|hours?|per ?cent)\\b", RegexOption.IGNORE_CASE)
        private val WHO_Q = Regex("^(?:who|whom)\\b")
        private val WHEN_Q = Regex("^(?:when|by when|what date|what time|till when|until when)\\b")
        private val TIME_IN = Regex("\\b\\d{1,2}(?::\\d{2})?\\s?(?:am|pm|a\\.m\\.|p\\.m\\.)|\\b(?:19|20)\\d{2}\\b|\\b\\d{1,2}[/.-]\\d{1,2}|\\b\\d{1,2}(?:st|nd|rd|th)\\b|\\b\\d+\\s*(?:days?|weeks?|months?|years?|hours?|hrs?|minutes?|mins?)\\b|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\b|\\b(?:mon|tues|wednes|thurs|fri|satur|sun)day|\\b(?:today|tomorrow|yesterday|daily|weekly|monthly|yearly|annually|morning|evening|night|noon|midnight|weekend|weekdays?|before|after|until|within|during|end of|start of|beginning|once|immediately|never|always|every|each|year|month|week|day|hour|quarter)\\b", RegexOption.IGNORE_CASE)
        private val REASON = Regex("\\b(?:because|due to|since|so that|as a result|that is why|this is why|caused by)\\b", RegexOption.IGNORE_CASE)
        private val NAMES_IT = Regex("\\b(?:is|are) (?:called|known as|termed)\\b", RegexOption.IGNORE_CASE)
        private val ANAPHORA = Regex("^\\s*(?:this|that|these|those|it|such)\\b", RegexOption.IGNORE_CASE)
        private val PERSONAL = Regex("\\b(his|her|hers|their|him|he|she|they|my|mine)\\b")
        private const val FEEDBACK_WEIGHT = 0.3
        private val WHAT_IS = Regex("^(?:(?:and |so )?what(?:'s| is| are| about)|define|meaning of|what do you mean by) (?:an? |the )?([a-z][a-z -]{1,40})\\??$")
        /** Words with so many senses that a WordNet swap misleads ("number" → "amount", "full" → "total"). */
        private val DAY_OR_MONTH = Regex("(?i)\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|january|february|march|april|june|july|august|september|october|november|december)\\b")
        private val DERIVATIONAL = listOf("isation", "ization", "ation", "ition", "ision", "ment", "ance", "ence", "ings", "ing", "ion", "ive", "ise", "ize", "ised", "ized", "ises", "izes", "ed", "al")
        private val LOOSE = setOf("number", "numbers", "second", "first", "third", "last", "full", "total", "amount", "part", "point",
            "time", "date", "name", "line", "place", "case", "kind", "type", "form", "item", "list", "unit", "rate", "term", "value",
            "level", "order", "state", "status", "record", "detail", "details", "note", "issue", "matter", "thing", "way", "side", "head")
        private val GENERIC = setOf("what", "how", "why", "when", "where", "which", "who", "does", "do", "did", "is", "are", "go", "goes", "get", "make", "happen", "happens", "tell", "explain", "mean", "work", "works")
        val VALUE = Regex("(\\d[\\d,]*(?:\\.\\d+)?)\\s?(mAh|Ah|Wh|kWh|kW|W|V|kV|mV|Hz|GB|TB|MB|mm|cm|kg|g|gm|lbs?|oz|inch(?:es)?|in|L|ml|litres?|liters?|rpm|km/h|kmph|mph|°C|°F|hours?|hrs?|minutes?|mins?|days?|weeks?|months?|years?)\\b")
        val EXCEPTION = Regex("(?i)\\b(except(?: for| when| if)?|unless|other than|excluding|but not|save for|provided that|subject to)\\b")
    }
}
