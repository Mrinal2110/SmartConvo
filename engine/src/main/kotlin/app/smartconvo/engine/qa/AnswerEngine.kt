package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Passage
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.math.Dates
import app.smartconvo.engine.math.Numbers
import app.smartconvo.engine.math.ParsedDate
import app.smartconvo.engine.math.Quantity
import app.smartconvo.engine.math.Spelling
import app.smartconvo.engine.semantic.HybridRetrieval
import app.smartconvo.engine.semantic.SemanticIndex
import app.smartconvo.engine.semantic.SemanticSentenceReader
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Deterministic question answering over one library: exact identifier lookup, labeled
 * field matching, document-grounded calculations and an extractive reader for prose.
 * Every value shown comes from an original source span or a recorded calculation.
 *
 * With [semantic] set, prose questions combine keyword hits with MiniLM similarity. Without it
 * (low-memory phones, model unavailable) search is exact + keyword only, with the same evidence checks.
 */
class AnswerEngine(
    private val library: Library,
    private val today: () -> LocalDate = { LocalDate.now() },
    private val reader: SpanReader = LexicalSentenceReader(),
    private val semantic: SemanticIndex? = null,
) {
    private val semanticReader = semantic?.let { SemanticSentenceReader(it) }

    val state = ConversationState()

    fun newConversation() = state.reset()

    fun ask(question: String): AnswerRecord {
        val q = question.trim()
        if (state.libraryGeneration != library.generation) {
            // Library changed (import, replacement or deletion): earlier evidence may be stale.
            state.reset()
            state.libraryGeneration = library.generation
        }
        val idx = library.index
        val answer = when {
            q.isEmpty() -> Templates.empty()
            idx.docs.isEmpty() -> Templates.noDocuments()
            RESET.containsMatchIn(q) -> { state.reset(); Templates.reset() }
            else -> answer(q, idx, forced = null)
        }
        state.remember(q, answer)
        return answer
    }

    // ---------------------------------------------------------------- routing

    private fun answer(q: String, idx: LibraryIndex, forced: Entity?): AnswerRecord {
        // 1. A pending clarification can be answered with "the controller", "the second one"…
        if (forced == null) state.pending?.let { p ->
            state.pending = null
            chooseOption(q, p.options)?.let { chosen ->
                state.focus(chosen, null)
                return answer(p.question, idx, chosen)
            }
        }
        if (UNSUPPORTED.containsMatchIn(q)) return Templates.unsupported()

        val qTokens = Text.contentTokens(q)
        val resolution = forced?.let { Resolution(listOf(it), null, false) } ?: resolveEntity(q, qTokens, idx)

        // 2. A correction ("I meant the controller") swaps the subject and repeats the last question.
        if (forced == null && CORRECTION.containsMatchIn(q) && resolution.candidates.size == 1 && state.lastQuestion != null) {
            val e = resolution.candidates.single()
            state.focus(e, resolution.alias)
            return answer(state.lastQuestion!!, idx, e)
        }
        if (resolution.candidates.size > 1) {
            state.pending = Pending(q, resolution.candidates)
            return Templates.whichEntity(resolution.candidates, describeField(qTokens, resolution))
        }
        val entity = resolution.candidates.singleOrNull()
        if (entity != null) state.focus(entity, resolution.alias)
        val alias = if (entity != null) state.alias ?: entity.name else null
        val pronoun = PRONOUN.find(q)?.value?.lowercase()
        val subjectWords = entity?.subjects?.flatMap { it.aliases }?.toSet() ?: emptySet()
        val fieldTokens = qTokens.filter { it !in subjectWords && it !in INTENT_WORDS }
        val ctx = Ctx(q, idx, entity, alias, pronoun, fieldTokens, resolution.fromContext)

        // 3. Identifiers typed in the question go to exact lookup.
        IDENT.findAll(q).map { it.value }.firstOrNull { isLookupIdentifier(it, idx) }?.let { return exactLookup(it, ctx) }

        // 4. Calculations and conditions.
        if (AGE.containsMatchIn(q)) return age(ctx, tenure = false)
        if (TENURE.containsMatchIn(q)) return age(ctx, tenure = true)
        PERCENT_OF.find(q)?.let { return percentOf(ctx, Numbers.parseNumber(it.groupValues[1])) }
        PER_PERIOD.find(q)?.let { m -> return perPeriod(ctx, periodWord(m.value)) }
        if (EXPIRY.containsMatchIn(q)) expiry(ctx)?.let { return it }
        val qQty = Numbers.quantities(q).firstOrNull { it.unit != null }
        if (qQty != null && CONDITION.containsMatchIn(q)) return rangeCheck(ctx, qQty)

        // 5. Labeled field lookup, then the extractive reader for prose.
        return fieldOrProse(ctx)
    }

    private data class Ctx(
        val q: String, val idx: LibraryIndex, val entity: Entity?, val alias: String?,
        val pronoun: String?, val fieldTokens: List<String>, val fromContext: Boolean,
    )

    private data class Resolution(val candidates: List<Entity>, val alias: String?, val fromContext: Boolean)

    private fun resolveEntity(q: String, qTokens: List<String>, idx: LibraryIndex): Resolution {
        val qSet = Text.tokens(q).toSet()
        val scored = idx.subjects.mapNotNull { s ->
            val full = Text.containsPhrase(q, s.name)
            val hits = s.aliases.filter { a -> !a.contains(' ') && a in qSet }
            val score = hits.size + if (full) 2 else 0
            if (score > 0) Triple(s, score, if (full) s.name else hits.firstOrNull()) else null
        }
        if (scored.isNotEmpty()) {
            val best = scored.maxOf { it.second }
            val top = scored.filter { it.second == best }
            val entities = top.groupBy { Text.normalize(it.first.name).trim() }.map { (_, v) -> Entity(v.first().first.name, v.map { it.first }) }
            val aliasRaw = top.first().third?.let { a -> originalCase(q, a) }
            if (entities.size == 1) return Resolution(entities, aliasRaw, false)
            // Prefer the entity in focus, then entities that actually have the requested field.
            state.entity?.let { cur -> entities.firstOrNull { it.key == cur.key }?.let { return Resolution(listOf(it), aliasRaw, false) } }
            val ft = qTokens.filter { t -> entities.none { e -> e.subjects.any { t in it.aliases } } }
            val withField = entities.filter { e -> bestFields(idx, e, ft).isNotEmpty() }
            if (withField.size == 1) return Resolution(withField, aliasRaw, false)
            return Resolution(entities, aliasRaw, false)
        }
        // "the other one" / "what about the other model?"
        if (OTHER.containsMatchIn(q) && state.recentEntities.size >= 2) {
            val other = state.recentEntities.reversed().firstOrNull { it.key != state.entity?.key }
            if (other != null) return Resolution(listOf(other), null, true)
        }
        val cur = state.entity
        if (cur != null && (PRONOUN.containsMatchIn(q) || FOLLOW_UP.containsMatchIn(q) || qTokens.size <= 2)) {
            return Resolution(listOf(cur), null, true)
        }
        return Resolution(emptyList(), null, false)
    }

    private fun chooseOption(q: String, options: List<Entity>): Entity? {
        ORDINALS.entries.firstOrNull { (w, _) -> Regex("\\b$w\\b", RegexOption.IGNORE_CASE).containsMatchIn(q) }?.let { (_, i) ->
            return options.getOrNull(if (i < 0) options.size - 1 else i)
        }
        val qSet = Text.tokens(q).toSet()
        val hits = options.filter { e -> Text.containsPhrase(q, e.name) || e.subjects.any { s -> s.aliases.any { !it.contains(' ') && it in qSet } } }
        return hits.singleOrNull()
    }

    // ---------------------------------------------------------------- fields

    /** Fields for [entity] (or the whole library) that match the requested tokens, best first. */
    private fun bestFields(idx: LibraryIndex, entity: Entity?, req: List<String>): List<Pair<Field, Double>> {
        if (req.isEmpty()) return emptyList()
        val expanded = req.flatMap { Synonyms.expand(it) }.toSet()
        val pool = if (entity != null) idx.fields.filter { it.subjectKey in entity.keys } else idx.fields
        val scored = pool.mapNotNull { f ->
            val lt = f.labelTokens
            if (lt.isEmpty()) return@mapNotNull null
            val matched = lt.count { it in expanded }
            if (matched == 0) return@mapNotNull null
            val unmatched = lt.count { it !in expanded && it !in GENERIC_LABEL_WORDS }
            val score = matched.toDouble() / lt.size + (if (lt.last() in expanded) 0.5 else 0.0) - 0.6 * unmatched
            if (score >= 0.75) f to score else null
        }
        if (scored.isEmpty()) return emptyList()
        val best = scored.maxOf { it.second }
        return scored.filter { it.second >= best - 1e-9 }
    }

    private fun fieldOrProse(c: Ctx): AnswerRecord {
        val matches = bestFields(c.idx, c.entity, c.fieldTokens)
        if (matches.isNotEmpty()) {
            val bySubject = matches.groupBy { m -> c.idx.subject(m.first.subjectKey)?.let { Text.normalize(it.name).trim() } }
            if (c.entity == null && bySubject.size > 1) {
                val entities = bySubject.keys.filterNotNull().map { k ->
                    Entity(c.idx.subjects.first { Text.normalize(it.name).trim() == k }.name, c.idx.subjects.filter { Text.normalize(it.name).trim() == k })
                }
                if (entities.size > 1) {
                    state.pending = Pending(c.q, entities)
                    return Templates.whichEntity(entities, matches.first().first.label)
                }
            }
            val distinct = matches.distinctBy { it.first.value }
            if (distinct.size > 1) {
                val docs = distinct.map { it.first.citation.docId }.toSet()
                if (docs.size > 1) return Templates.conflicting(distinct.map { it.first }).also { state.lastField = null }
            }
            val f = distinct.first().first
            if (c.entity == null) c.idx.subject(f.subjectKey)?.let { s ->
                state.focus(Entity(s.name, c.idx.subjects.filter { Text.normalize(it.name) == Text.normalize(s.name) }), null)
            }
            state.lastField = f
            state.lastQuestion = c.q
            val alias = c.alias ?: c.idx.subject(f.subjectKey)?.name
            return Templates.fact(alias, c.pronoun, f)
        }
        state.lastQuestion = c.q
        // Prose: retrieve passages (restricted to the entity when known) and read a span.
        val restrict: (Passage) -> Boolean = if (c.entity != null) { p -> p.subjectKey in c.entity.keys } else { _ -> true }
        val queryTokens = (c.fieldTokens.flatMap { Synonyms.expand(it) } + c.fieldTokens).distinct()
        val passages = c.idx.search(queryTokens + (c.entity?.subjects?.flatMap { it.aliases }?.filter { !it.contains(' ') } ?: emptyList()), 12, restrict)
        val span = if (c.fieldTokens.isEmpty()) null else readProse(c, passages, restrict)
        if (span != null) {
            state.lastField = null
            return Templates.prose(span)
        }
        val fieldName = describeField(c.fieldTokens, null)
        val docs = c.entity?.subjects?.map { it.docId }?.distinct()?.mapNotNull { c.idx.docById[it] } ?: c.idx.docs
        return Templates.missing(c.alias, fieldName, docs)
    }

    /**
     * Lexical reader over the keyword shortlist, or over the hybrid shortlist when MiniLM is on.
     * If the lexical reader abstains (the question uses other words than the document), the
     * semantic reader may pick a sentence, subject to its similarity and margin thresholds.
     */
    private fun readProse(c: Ctx, keyword: List<Pair<Passage, Double>>, restrict: (Passage) -> Boolean): ReaderSpan? {
        val keywordOnly = { reader.read(c.fieldTokens, keyword.map { it.first }, c.idx) }
        val sem = semantic ?: return keywordOnly()
        return try {
            // While background indexing runs, this searches the vectors that are ready; keyword search covers the rest.
            sem.tryIndex(c.idx)
            val qVec = sem.embedQuery(semanticQuery(c))
            val shortlist = HybridRetrieval.fuse(keyword, sem.search(qVec, c.idx, 12, restrict), 8, SemanticSentenceReader.DEFAULT_MIN_PASSAGE)
            reader.read(c.fieldTokens, shortlist.map { it.passage }, c.idx)
                ?: semanticReader?.read(qVec, shortlist.filter { it.cosine != null })
        } catch (e: Exception) {
            keywordOnly() // a model failure must never block an answer that keyword search can give
        } catch (e: OutOfMemoryError) {
            keywordOnly()
        }
    }

    /** The question with its resolved subject, so "how long is it covered?" is about the product in focus. */
    private fun semanticQuery(c: Ctx): String {
        val name = c.entity?.name ?: return c.q
        return if (Text.containsPhrase(c.q, name)) c.q else "$name: ${c.q}"
    }

    private fun describeField(tokens: List<String>, r: Resolution?): String? {
        val t = if (r == null) tokens else tokens.filter { tok -> r.candidates.none { e -> e.subjects.any { tok in it.aliases } } }.filter { it !in INTENT_WORDS }
        if (t.isEmpty()) return null
        return Synonyms.canonicalFor(t) ?: t.joinToString(" ")
    }

    // ---------------------------------------------------------------- exact identifiers

    private fun isLookupIdentifier(token: String, idx: LibraryIndex): Boolean {
        if (!token.any { it.isDigit() } || token.length < 3) return false
        if (!(token.any { it.isLetter() } || token.any { it in "-–/_" })) return false
        if (Dates.find(token) != null) return false
        // A product name such as "P-200" in a heading is a subject, not a lookup.
        return idx.subjects.none { it.name.contains(token) }
    }

    private fun exactLookup(raw: String, c: Ctx): AnswerRecord {
        val exact = c.idx.exactOccurrences(raw)
        if (exact.isEmpty()) {
            val candidates = (c.idx.nearOccurrences(raw) + confusableVariants(raw).flatMap { c.idx.exactOccurrences(it) })
                .distinctBy { it.spanText }
            return if (candidates.isEmpty()) Templates.missingIdentifier(raw, c.idx.docs)
            else Templates.confirmIdentifier(raw, candidates)
        }
        val asField = c.idx.fields.firstOrNull { f -> f.value == raw }
        if (asField != null) {
            val s = c.idx.subject(asField.subjectKey)
            if (s != null) state.focus(Entity(s.name, c.idx.subjects.filter { Text.normalize(it.name) == Text.normalize(s.name) }), null)
            state.lastField = asField
            return Templates.identifierOwner(raw, asField, s?.name)
        }
        val cit = exact.first()
        val sentence = Text.sentences(cit.blockText).firstOrNull { cit.start in it } ?: (0 until cit.blockText.length)
        return Templates.prose(ReaderSpan(cit.copy(start = sentence.first, end = sentence.last + 1), 1.0))
    }

    private fun confusableVariants(raw: String): List<String> {
        val swaps = mapOf('O' to '0', '0' to 'O', 'I' to '1', '1' to 'I', 'l' to '1', 'S' to '5', '5' to 'S', 'B' to '8', '8' to 'B')
        return raw.indices.mapNotNull { i -> swaps[raw[i]]?.let { raw.substring(0, i) + it + raw.substring(i + 1) } }
    }

    // ---------------------------------------------------------------- calculations

    private fun dateField(c: Ctx, words: Set<String>): Field? {
        val e = c.entity ?: return null
        return c.idx.fields.filter { it.subjectKey in e.keys && it.labelTokens.any { t -> t in words } }
            .firstOrNull { Dates.find(it.value) != null }
    }

    private fun age(c: Ctx, tenure: Boolean): AnswerRecord {
        if (c.entity == null) return Templates.needSubject(if (tenure) "length of service" else "age")
        val words = if (tenure) Synonyms.expand("joining") + setOf("joining", "join", "joined", "hire", "start") else setOf("birth", "dob", "born", "birthdate")
        val f = dateField(c, words) ?: return Templates.missing(c.alias, if (tenure) "joining date" else "date of birth", c.entity.subjects.mapNotNull { c.idx.docById[it.docId] }.distinct())
        val parsed = Dates.find(f.value)
        if (parsed is ParsedDate.Ambiguous) return Templates.ambiguousDate(f, parsed)
        val from = (parsed as ParsedDate.Exact).date
        val ref = today()
        if (from.isAfter(ref)) return Templates.cannotCalculate("The ${f.label.lowercase()} ${Dates.display(from)} is after today's date.", f)
        val years = Dates.completedYears(from, ref)
        state.lastField = f
        state.lastQuestion = c.q
        return Templates.age(c.alias ?: c.entity.name, years, from, ref, f, tenure)
    }

    private fun sourceQuantity(c: Ctx): Pair<Field, Quantity>? {
        val f = bestFields(c.idx, c.entity, c.fieldTokens).firstOrNull()?.first ?: state.lastField ?: return null
        val qty = Numbers.firstQuantity(f.value) ?: return null
        val period = Numbers.periodOf(f.value) ?: Numbers.periodOf(f.label)
        return f to qty.copy(period = period)
    }

    private fun perPeriod(c: Ctx, target: String): AnswerRecord {
        val (f, qty) = sourceQuantity(c) ?: return Templates.needOperand("the amount to average")
        val from = qty.period ?: return Templates.cannotCalculate(
            "The document gives ${f.value} for ${f.label.lowercase()} but doesn't say what period it covers.", f,
        )
        val factor = PERIOD_FACTORS[from to target]
            ?: return Templates.cannotCalculate("I can't convert a per-$from amount into a per-$target average without a stated rule.", f)
        val (result, rounded) = if (factor.second) Numbers.divide(qty.amount, factor.first) else qty.amount.multiply(factor.first) to false
        state.lastField = f
        val unitShown = qty.unit
        return Templates.perPeriod(c.alias ?: c.idx.subject(f.subjectKey)?.name, f, qty, result, unitShown, target, factor, rounded)
    }

    private fun percentOf(c: Ctx, pct: BigDecimal): AnswerRecord {
        val (f, qty) = sourceQuantity(c) ?: return Templates.needOperand("the amount to take a percentage of")
        val result = qty.amount.multiply(pct).divide(BigDecimal(100))
        state.lastField = f
        return Templates.percent(pct, f, qty, result)
    }

    private fun expiry(c: Ctx): AnswerRecord? {
        val candidates = bestFields(c.idx, c.entity, c.fieldTokens).map { it.first }
            .ifEmpty { c.idx.fields.filter { f -> f.labelTokens.any { it in EXPIRY_LABELS } && (c.entity == null || f.subjectKey in c.entity.keys) } }
        val f = candidates.firstOrNull() ?: return null
        Dates.find(f.value)?.let { return null } // a stated date is a plain fact
        val m = DURATION_FROM.find(f.value)
        if (m == null) {
            val q = Numbers.firstQuantity(f.value)
            if (q?.unit in setOf("days", "weeks", "months", "years")) return Templates.cannotCalculate(
                "The ${f.label.lowercase()} is ${f.value}, but the documents don't say when it starts, so I can't work out the end date.", f,
            )
            return null
        }
        val amount = m.groupValues[1].toLong()
        val unit = Numbers.normalizeUnit(m.groupValues[2])!!
        val anchorWord = Text.stem(Text.normalize(m.groupValues[3]))
        val anchors = c.idx.fields.filter { a -> anchorWord in a.labelTokens && Dates.find(a.value) != null }
            .sortedByDescending { if (it.citation.docId == f.citation.docId) 1 else 0 }
        val anchor = anchors.firstOrNull() ?: return Templates.cannotCalculate(
            "${f.label} is ${f.value}, but I couldn't find the ${m.groupValues[3].lowercase()} date needed to work out when it ends.", f,
        )
        val start = when (val d = Dates.find(anchor.value)) {
            is ParsedDate.Exact -> d.date
            is ParsedDate.Ambiguous -> return Templates.ambiguousDate(anchor, d)
            null -> return null
        }
        val end = Dates.add(start, amount, unit)
        state.lastField = f
        return Templates.expiry(f, anchor, start, end, amount, unit)
    }

    private fun rangeCheck(c: Ctx, qty: Quantity): AnswerRecord {
        val words = c.fieldTokens.filter { !it.all(Char::isDigit) && it.length > 1 && it != qty.unit?.lowercase() }
        val restrict: (Passage) -> Boolean = if (c.entity != null) { p -> p.subjectKey in c.entity.keys } else { _ -> true }
        val withRanges = c.idx.passages.filter(restrict).mapNotNull { p ->
            val r = Numbers.ranges(p.block.text).filter { it.unit == qty.unit }
            if (r.isEmpty()) null else p to r
        }
        if (withRanges.isEmpty()) return Templates.missing(c.alias, describeField(words, null) ?: "limit in ${qty.unit}", c.idx.docs)
        val expanded = words.flatMap { Synonyms.expand(it) }.toSet()
        val ranked = withRanges.map { (p, r) -> Triple(p, r, p.tokens.count { it in expanded }) }.sortedByDescending { it.third }
        val top = ranked.filter { it.third == ranked.first().third }
        val distinct = top.distinctBy { it.second.first().raw }
        if (distinct.size > 1) {
            return Templates.conflictingRanges(distinct.map { (p, r, _) -> cite(p, r.first().raw) })
        }
        val (p, ranges, _) = top.first()
        val range = ranges.first()
        val v = qty.amount
        val okLow = range.min == null || (if (range.inclusive) v >= range.min else v > range.min)
        val okHigh = range.max == null || (if (range.inclusive) v <= range.max else v < range.max)
        return Templates.rangeResult(okLow && okHigh, qty, range, cite(p, range.raw))
    }

    private fun cite(p: Passage, raw: String): Citation {
        val i = p.block.text.indexOf(raw).coerceAtLeast(0)
        return Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, i, (i + raw.length).coerceAtMost(p.block.text.length), p.block.text)
    }

    private fun periodWord(s: String): String {
        val l = s.lowercase()
        return when {
            "month" in l -> "month"
            "week" in l -> "week"
            "quarter" in l -> "quarter"
            "day" in l || "daily" in l -> "day"
            "year" in l || "annual" in l -> "year"
            else -> "month"
        }
    }

    private fun originalCase(q: String, aliasNorm: String): String {
        val m = Regex("\\b" + Regex.escape(aliasNorm) + "\\w*", RegexOption.IGNORE_CASE).find(q) ?: return aliasNorm
        return m.value.replaceFirstChar { it.uppercase() }
    }

    companion object {
        private val RESET = Regex("^(new conversation|start over|reset( the)? conversation|clear (the )?chat)\\b", RegexOption.IGNORE_CASE)
        private val UNSUPPORTED = Regex(
            "\\b(forecast|predict(ion)?s?|projection|project(ed)? (sales|revenue|profit)|should i (buy|sell|invest)|invest(ment)? advice|stock price|share price|" +
                "next (month|year|quarter)'?s? (sales|revenue|profit|income)|weather|latest news|tell me a joke|write (me )?(a|an) (poem|story|essay))\\b",
            RegexOption.IGNORE_CASE,
        )
        private val CORRECTION = Regex("^(no[,.]?\\s+)?(i meant|i mean|not that|actually)\\b", RegexOption.IGNORE_CASE)
        private val PRONOUN = Regex("\\b(he|she|his|her|him|hers|it|its|they|their|them|this|that)\\b", RegexOption.IGNORE_CASE)
        private val FOLLOW_UP = Regex("^(and|what about|how about|also)\\b", RegexOption.IGNORE_CASE)
        private val OTHER = Regex("\\b(the other|other one|other model|the second one)\\b", RegexOption.IGNORE_CASE)
        private val ORDINALS = linkedMapOf("first" to 0, "1st" to 0, "second" to 1, "2nd" to 1, "third" to 2, "3rd" to 2, "fourth" to 3, "last" to -1)
        private val IDENT = Regex("(?<![\\p{L}\\p{N}])[\\p{L}\\p{N}]+(?:[-–/_.][\\p{L}\\p{N}]+)+(?![\\p{L}\\p{N}])|(?<![\\p{L}\\p{N}])(?=[\\p{L}]*\\p{N})(?=\\p{N}*\\p{L})[\\p{L}\\p{N}]{3,}(?![\\p{L}\\p{N}])")
        private val AGE = Regex("\\b(how old|what age|his age|her age|their age|age of|current age|years old)\\b", RegexOption.IGNORE_CASE)
        private val TENURE = Regex("\\b(how long has .* (worked|been (here|with|employed))|years of service|tenure|length of service)\\b", RegexOption.IGNORE_CASE)
        private val PERCENT_OF = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:%|percent)\\s+of\\b", RegexOption.IGNORE_CASE)
        private val PER_PERIOD = Regex("\\b(per (month|week|day|quarter|year)|a (month|week|day)|monthly|weekly|quarterly|daily|each (month|week|day))\\b", RegexOption.IGNORE_CASE)
        private val EXPIRY = Regex("\\b(expir\\w*|valid (until|till)|when does .* (end|run out|lapse)|last (covered )?day|end date|until when)\\b", RegexOption.IGNORE_CASE)
        private val CONDITION = Regex("\\b(can (i|we|you)|is it (ok|okay|safe|allowed|fine)|may i|safe|allowed|within|okay|ok to|permitted|exceed|over the limit|too (hot|cold|heavy|much))\\b", RegexOption.IGNORE_CASE)
        private val DURATION_FROM = Regex("(\\d+)\\s*(?:calendar\\s+)?(days?|weeks?|months?|years?)\\s+(?:after|from|following|since)\\s+(?:the\\s+)?(?:date\\s+of\\s+)?([\\p{L}]+)", RegexOption.IGNORE_CASE)
        private val EXPIRY_LABELS = setOf("warranty", "expiry", "validity", "guarantee", "coverage", "expire")
        private val INTENT_WORDS = setOf("old", "age", "average", "averag", "month", "week", "day", "year", "quarter", "monthly", "weekly", "daily", "percent", "expire", "expiry", "until", "when", "long", "use", "other", "one", "mean", "meant", "actually", "work", "worked", "safe", "allowed", "ok", "okay", "within")
        private val GENERIC_LABEL_WORDS = setOf("date", "no", "details", "detail", "name", "total", "amount", "period", "info", "current", "official", "full", "registered", "primary", "annual", "yearly")

        /** (from, to) -> (factor, divide?) */
        private val PERIOD_FACTORS: Map<Pair<String, String>, Pair<BigDecimal, Boolean>> = mapOf(
            ("year" to "month") to (BigDecimal(12) to true),
            ("year" to "quarter") to (BigDecimal(4) to true),
            ("year" to "week") to (BigDecimal(52) to true),
            ("year" to "day") to (BigDecimal(365) to true),
            ("month" to "year") to (BigDecimal(12) to false),
            ("month" to "quarter") to (BigDecimal(3) to false),
            ("week" to "year") to (BigDecimal(52) to false),
            ("day" to "week") to (BigDecimal(7) to false),
            ("quarter" to "year") to (BigDecimal(4) to false),
            ("year" to "year") to (BigDecimal.ONE to false),
            ("month" to "month") to (BigDecimal.ONE to false),
        )
    }
}

/** A span chosen by a reader, always inside an original block. */
data class ReaderSpan(val citation: Citation, val confidence: Double)

/**
 * The reader selects an answer span from candidate passages or abstains (returns null).
 * V1 ships a lexical sentence reader; a MiniLM/MobileBERT QA reader can implement this interface.
 */
interface SpanReader {
    fun read(queryTokens: List<String>, passages: List<Passage>, idx: LibraryIndex): ReaderSpan?
}

class LexicalSentenceReader(private val minCoverage: Double = 0.6) : SpanReader {
    override fun read(queryTokens: List<String>, passages: List<Passage>, idx: LibraryIndex): ReaderSpan? {
        val req = queryTokens.distinct()
        if (req.isEmpty()) return null
        val total = req.sumOf { idx.idf(it).coerceAtLeast(0.1) }
        var best: ReaderSpan? = null
        for (p in passages) {
            val text = p.block.text
            for (r in Text.sentences(text)) {
                val toks = Text.tokens(text.substring(r.first, r.last + 1)).toSet()
                val got = req.filter { t -> Synonyms.expand(t).any { it in toks } }
                if (got.isEmpty()) continue
                val cov = got.sumOf { idx.idf(it).coerceAtLeast(0.1) } / total
                if (cov >= minCoverage && (best == null || cov > best.confidence)) {
                    best = ReaderSpan(Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, r.first, r.last + 1, text), cov)
                }
            }
        }
        return best
    }
}
