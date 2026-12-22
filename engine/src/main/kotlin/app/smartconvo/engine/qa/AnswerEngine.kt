package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Passage
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.index.Timeline
import app.smartconvo.engine.index.TimelineEntry
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Prepare
import app.smartconvo.engine.library.Versions
import app.smartconvo.engine.math.Dates
import app.smartconvo.engine.math.Numbers
import app.smartconvo.engine.math.ParsedDate
import app.smartconvo.engine.math.Quantity
import app.smartconvo.engine.math.Spelling
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Deterministic question answering over one library: exact identifier lookup, labeled
 * field matching, document-grounded calculations and an extractive reader for prose.
 * Every value shown comes from an original source span or a recorded calculation.
 *
 * Search is exact + keyword only (0.9.3: no on-device models), with evidence checks on every answer.
 */
class AnswerEngine(
    val library: Library,
    private val today: () -> LocalDate = { LocalDate.now() },
    private val reader: SpanReader = LexicalSentenceReader(),
    /** The person's corrections to document facts (kept and saved by the app). */
    val corrections: app.smartconvo.engine.structure.Corrections = app.smartconvo.engine.structure.Corrections(),
) {

    val state = ConversationState()
    private val tableQuestions = TableQuestions()
    private val structure = app.smartconvo.engine.structure.StructureQuestions()
    private val recovery = Recovery()
    private val followUps = FollowUps()
    private val folderHops = FolderHops()
    /** In a chat with a tag, every file is asked on its own too. */
    private val tag = TagAnswers { id -> AnswerEngine(library, today, reader, corrections).also { it.setScope(setOf(id)) } }
    private val stemCache = java.util.WeakHashMap<LibraryIndex, Set<String>>()

    /** The documents' words as stems, for choosing synonyms they actually use. */
    private fun stems(idx: LibraryIndex): Set<String> = stemCache.getOrPut(idx) { idx.words.keys.map { Text.stem(it) }.toSet() }

    /** Documents that questions are answered from (a folder or one document); null means the whole library. */
    var scope: Set<String>? = null
        private set
    private var scopedIndex: Triple<Long, Set<String>, LibraryIndex>? = null

    /** This conversation as role + typed-part messages (oldest first), for history, voice and the device. */
    @Synchronized fun messages(): List<ChatMessage> = state.turns.flatMap { (q, a) -> ChatMessages.turn(q, a) }

    /** The labelled values of the files in scope. */
    @Synchronized internal fun fieldsInScope(): List<Field> = scopeIndex().fields

    @Synchronized fun newConversation() { state.reset(); tableQuestions.reset(); structure.reset(); tag.reset() }

    /** Limits answers to [docIds] (null = all documents). A different scope starts a new conversation. */
    @Synchronized fun setScope(docIds: Set<String>?) {
        if (docIds == scope) return
        scope = docIds
        state.reset()
        tag.reset()
        tableQuestions.reset()
        structure.reset()
    }

    /**
     * Gets everything ready that a question would otherwise wait for. Call it in the background after an import, when the
     * app opens and when the scope changes; asking before it has finished is safe.
     */
    fun prepare() {
        for (d in library.documents) Prepare.document(d)
        val idx = synchronized(this) { scopeIndex() }
        if (idx.docs.isNotEmpty()) { idx.words; synchronized(this) { stems(idx) } }
    }

    /** The search index for the current scope, rebuilt only when the scope or the library changes. */
    private fun scopeIndex(): LibraryIndex {
        val ids = scope ?: return library.index
        val gen = library.generation
        scopedIndex?.let { (g, s, i) -> if (g == gen && s == ids) return i }
        return LibraryIndex(library.documents.filter { it.docId in ids }).also { scopedIndex = Triple(gen, ids, it) }
    }

    private var typeIndex: Triple<Long, Set<String>, LibraryIndex>? = null

    private fun typeFiltered(q: String, idx: LibraryIndex): LibraryIndex {
        if (idx.docs.size < 2) return idx
        val s = q.lowercase()
        // Questions that join documents (was the bill paid? compare them) need all of them.
        if (Regex("\\b(paid|payment|pay(?:ed)? for|match|linked|related|compare|both|across|other|all (?:the )?documents|versions?|authori[sz]\\w*|insur\\w*|covered|claim|tpa)\\b").containsMatchIn(s)) return idx
        val want = TYPE_WORDS.entries.firstOrNull { (re, _) -> re.containsMatchIn(s) }?.value ?: return idx
        val ids = idx.docs.filter { app.smartconvo.engine.structure.DocMap.type(it) == want }.map { it.docId }.toSet()
        if (ids.isEmpty() || ids.size == idx.docs.size) return idx
        val gen = library.generation
        typeIndex?.let { (g, i, x) -> if (g == gen && i == ids) return x }
        return LibraryIndex(idx.docs.filter { it.docId in ids }).also { typeIndex = Triple(gen, ids, it) }
    }

    /**
     * Asks within [scope]. A source whose revision changed (replaced or deleted) is never widened to the
     * whole library: the reader is asked to choose it again.
     */
    @Synchronized fun ask(question: String, scope: SearchScope): AnswerRecord {
        when (scope) {
            SearchScope.Library -> setScope(null)
            is SearchScope.Source -> {
                if (library.find(scope.docId)?.revision != scope.revision) {
                    state.reset()
                    return AnswerRecord(Outcome.MISSING, SOURCE_CHANGED, SOURCE_CHANGED)
                }
                setScope(setOf(scope.docId))
            }
        }
        return ask(question)
    }

    /** The question as typed (trimmed), before everyday wording is rewritten. */
    private var rawQuestion: String = ""

    /** The earlier question this message completes: a choice ("the controller") or a correction ("I meant the pump"). */
    private var resolvedQuestion: String? = null

    @Synchronized fun ask(question: String): AnswerRecord {
        // Several questions in one message ("What is the BP? What is the pulse?", "What is the weight, height and BMI?"):
        // each is answered on its own and shown as its own point, never merged into one passage.
        splitQuestions(question.trim())?.let { (parts, strict) ->
            val saved = state.snapshot()
            // A part already answered by an earlier part's evidence ("the CO2 level and the normal range") is not repeated.
            val seen = mutableSetOf<Pair<String, Int>>()
            val answers = parts.map { it to ask(it) }.filter { (_, a) ->
                val keys = a.citations.map { it.docId to it.blockOrdinal }
                val repeat = keys.isNotEmpty() && seen.containsAll(keys)
                seen += keys
                !repeat
            }
            val ok = { r: AnswerRecord -> r.outcome == Outcome.ANSWERED || r.outcome == Outcome.CALCULATED }
            val found = answers.count { ok(it.second) }
            // One line that already answers every part ("The normal fee is 1,500 and the Tatkaal fee is 3,500") is shown once.
            val distinct = answers.filter { ok(it.second) }.map { it.second }.distinctBy { it.display.trim() }
            if (found == answers.size && distinct.size == 1) { lastRoute = "multi-part"; return distinct[0] }
            if (found == answers.size || (!strict && found >= 1)) {
                lastRoute = "multi-part"
                val text = answers.joinToString("\n") { (p, a) -> "• " + if (ok(a)) point(p, a.display) else "${p.trimEnd('?')}: not found in your documents." }
                val first = answers.first { ok(it.second) }.second
                return first.copy(display = text, speech = answers.joinToString(" ") { (p, a) -> if (ok(a)) a.speech else "${p.trimEnd('?')}: not found." },
                    citations = answers.flatMap { it.second.citations }.distinct(), calculation = answers.flatMap { it.second.calculation },
                    rawValue = null, field = null, outcome = if (answers.any { it.second.outcome == Outcome.CALCULATED }) Outcome.CALCULATED else Outcome.ANSWERED)
            }
            state.restore(saved)
        }
        // "How do I claim and how long do repairs take?": two questions in one. Each is answered on its own and
        // both are shown; a part that isn't in the documents is named, never filled from the other part.
        TWO_PART.find(question.trim())?.takeIf { m -> !POINTS_BACK.containsMatchIn(m.groupValues[3]) }?.let { m ->
            val first = m.groupValues[1].trim().trimEnd(',') + "?"
            val second = (m.groupValues[2] + " " + m.groupValues[3]).trim()
            val saved = state.snapshot()
            val a = ask(first); val b = ask(second)
            val ok = { r: AnswerRecord -> r.outcome == Outcome.ANSWERED || r.outcome == Outcome.CALCULATED }
            // One line already answers both ("The normal fee is 1,500 and the Tatkaal fee is 3,500"): show it once.
            if (ok(a) && ok(b) && a.display == b.display) return a
            if (ok(a) && ok(b)) {
                val parts = listOf(first to a, second to b).map { (p, r) -> "• " + point(p, r.display) }
                lastRoute = "two-part"
                val text = parts.joinToString("\n")
                return (if (ok(a)) a else b).copy(display = text, speech = text, citations = (a.citations + b.citations).distinct(),
                    calculation = a.calculation + b.calculation, rawValue = null, field = null)
            }
            // Not both found: answer the question as one, as before.
            state.restore(saved)
        }
        if ((scope?.size ?: 0) < 2) return askWhole(question)
        // A chat with a tag: the files read as one, then each file on its own, so that none is left out.
        if (state.libraryGeneration != library.generation) tag.reset()
        val before = state.snapshot()
        val chosen = state.pending != null
        val whole = askWhole(question)
        // "The controller" answers dore's own question back; it is not a new question for every file.
        if (chosen && state.pending == null && resolvedQuestion != null) return whole
        val every = tag.answer(rawQuestion, scopeIndex(), whole, lastRoute) ?: return whole
        state.restore(before)
        state.lastField = null; state.pending = null
        state.turns.removeLastOrNull()
        state.remember(question, every)
        lastRoute = "every-file"
        return every
    }

    /** One question answered from everything in scope, read as one. */
    private fun askWhole(question: String): AnswerRecord {
        val listedLast = lastRoute == "table"
        lastRoute = ""
        // "Quote the bill date" is an instruction: "quote" is not a price, nor the "Quote validity" line.
        val question = question.trim().replace(Regex("(?i)^(please )?quote (?=(me )?(the|this|its|my)\\b)(me )?"), "Give ")
        rawQuestion = question
        resolvedQuestion = null
        lastPlan = app.smartconvo.engine.plan.QuestionPlan.of(rawQuestion)
        if (state.libraryGeneration != library.generation) {
            // Library changed (import, replacement or deletion): earlier evidence may be stale.
            state.reset()
            state.libraryGeneration = library.generation
        }
        // Greetings, thanks, goodbyes, opinions: answered as a person would, without touching follow-up context.
        SmallTalk.reply(question)?.let { lastRoute = "small-talk"; return it }
        // Filter first: "on the résumé", "in the invoice" narrows the search to documents of that type.
        val idx = typeFiltered(question, scopeIndex())
        // Everyday or Hinglish wording becomes the plain question first.
        var q = dropDocumentPlace(Phrases.normalize(AnswerPolish.question(question).trim()), idx)
        // Clear slips in longer words ("refrsh rate") are fixed up front, so a lucky partial match can't win first.
        if (idx.docs.isNotEmpty()) q = Typos.fix(q, idx.words, minLength = 5)
        var listed: AnswerRecord? = null
        var answer = when {
            q.isEmpty() -> Templates.empty()
            idx.docs.isEmpty() && scope != null && library.index.docs.isNotEmpty() -> Templates.emptyScope()
            idx.docs.isEmpty() -> Templates.noDocuments()
            RESET.containsMatchIn(q) -> { state.reset(); Templates.reset() }
            listedLast && idx.docs.isNotEmpty() && tableQuestions.totalOfLast(q)?.also { listed = it } != null -> routed("table", listed!!)
            INCLUDED_FOLLOW.containsMatchIn(q) && includedWithLast(idx) != null -> includedWithLast(idx)!!
            else -> answer(q, idx, forced = null)
        }
        // Nothing found: maybe a typing slip. Try once more with words fixed against the documents' own words.
        if (answer.outcome == Outcome.MISSING && idx.docs.isNotEmpty()) {
            val fixed = LabelAsks.plain(q, idx.fields.flatMap { it.labelTokens }.toSet(), idx.words.keys) ?: Typos.fix(q, idx.words)
            if (fixed != q) {
                val route = lastRoute
                val saved = state.snapshot()
                val again = answer(fixed, idx, forced = null)
                if (again.outcome == Outcome.ANSWERED || again.outcome == Outcome.CALCULATED) { answer = again; q = fixed } else { lastRoute = route; state.restore(saved) }
            }
        }
        // Before giving up (or passing off the wrong kind of value): other words, the right unit, whole exceptions.
        // A calculation that declined on purpose (inputs from another record, conflicting dates) stays declined.
        if (idx.docs.isNotEmpty() && !RESET.containsMatchIn(q) && lastRoute !in CHECKED_ROUTES) {
            val route = lastRoute
            val before = state.snapshot()
            var winning: ConversationState.Snapshot? = null
            var winner: AnswerRecord? = null
            val improved = recovery.improve(q, answer, idx.docs, { stems(idx) }, previous = state.turns.lastOrNull()) { v ->
                state.restore(before)
                answer(v, idx, forced = null).also { r -> winner = r; winning = state.snapshot() }
            }
            if (improved !== answer) {
                // Keep the focus of the try that produced the answer; any other path leaves memory as it was.
                if (improved === winner) state.restore(winning!!) else state.restore(before)
                answer = improved; if (lastRoute != route) lastRoute = "recovered:$lastRoute"
            } else { lastRoute = route; state.restore(before) }
        }
        answer = AnswerPolish.record(flagUnclearScan(answer))
        if (lastRoute == "field-or-prose" || lastRoute.startsWith("recovered")) answer = withAskedNextSentence(q, answer, idx)
        // Every citation must still match its source, and nearby conditions ("only", "unless") are quoted.
        answer = PassageProof.includeConditions(Evidence.check(answer, idx), idx)
        // Type, evidence, math and confidence: a wrong kind of value is blocked, a doubtful one says "check page N".
        answer = AnswerChecks.apply(q, answer, idx)
        // Shape: a money question with no amount, an ID question with no code, becomes "not found".
        // "The controller" answers the question dore asked back, so the kept question is what the answer must fit.
        val kept = resolvedQuestion
        answer = if (kept != null) ShapeGate.check(kept, app.smartconvo.engine.plan.QuestionPlan.of(kept), answer, idx.words)
            else ShapeGate.check(rawQuestion, lastPlan, answer, idx.words, read = q, bridged = lastRoute == "folder-hops")
        // Nothing found in the usual ways: the value printed under the asked words on an everyday paper, whatever its layout.
        if (answer.outcome == Outcome.MISSING && lastRoute !in DECLINES || answer.outcome == Outcome.CONFLICTING || answer.outcome == Outcome.CLARIFICATION && lastRoute in setOf("tenure", "which-entity") ||
            answer.outcome != Outcome.MISSING && lastRoute in LOOSE) {
            // An answer from loose matching stands unless a label says exactly what was asked and gives another value.
            val loose = answer.outcome != Outcome.MISSING && answer.outcome != Outcome.CONFLICTING && lastRoute in LOOSE
            app.smartconvo.engine.structure.Papers.labelledAnswer(rawQuestion.ifEmpty { q }, idx.docs, exact = loose)?.takeIf { f -> !loose || f.rawValue?.let { v -> !answer.display.filter(Char::isLetterOrDigit).contains(v.filter(Char::isLetterOrDigit), true) } ?: true }?.let { found ->
                val checked = ShapeGate.check(rawQuestion, lastPlan, AnswerChecks.apply(q, Evidence.check(found, idx), idx), idx.words, read = q)
                if (checked.outcome == Outcome.ANSWERED) { answer = checked; lastRoute = "paper"; state.pending = null }
            }
        }
        // How long an agreement lasts, its parties, its law: a clause that only shares a word with the question is no answer.
        if (answer.outcome == Outcome.ANSWERED && (lastRoute == "field-or-prose" || lastRoute == "structure" || lastRoute.startsWith("recovered")))
            app.smartconvo.engine.structure.Papers.unstated(rawQuestion.ifEmpty { q }, idx.docs, answer.display)?.let { answer = it }
        if (answer.outcome == Outcome.ANSWERED && (lastRoute == "field-or-prose" || lastRoute == "table" || lastRoute.startsWith("recovered")) && app.smartconvo.engine.structure.Papers.offPoint(rawQuestion.ifEmpty { q }, idx.docs, answer.display))
            answer = Templates.missing(null, null, idx.docs)
        // "What is the date of the invoice?" answered from the goods-receipt mail bundled after it ("Date: 13th January 2026").
        // The invoice reader took it from the bill's own label already.
        // So did the paper reader, when the label it read names the bill.
        val namesBill = lastRoute == "paper" && Regex("(?i)^(date of (the )?(bill|invoice)|(tax )?(bill|invoice|inv)\\.? ?(date|dt))\\b").containsMatchIn(answer.display)
        if (lastRoute != "invoice" && !namesBill) billDateFromOtherPaper(rawQuestion, answer, idx)?.let { answer = it }
        // Never guess between look-alikes: "What is Rao's extension?" with Anil Rao and Kavya Rao on file.
        if (answer.outcome == Outcome.ANSWERED && (lastRoute == "field-or-prose" || lastRoute.startsWith("recovered"))) lookAlikes(q, answer, idx)?.let { answer = it }
        // "How many days until the insurance renews?": the cited date, counted from today. "When does it end?"
        // over "started on 1 October 2026 for 12 months": the start plus the stated length.
        if (answer.outcome == Outcome.ANSWERED) dateMaths(q, answer)?.let { answer = it }
        // Lab: DCI Micro may only turn a doubtful answer into "not sure".
        // "50% of that" may only reuse an amount that was actually answered just before.
        if (answer.outcome != Outcome.ANSWERED && answer.outcome != Outcome.CALCULATED) state.lastField = null
        state.remember(q, answer)
        return answer
    }

    /** One answer as one point; an answer that is itself a list goes under its question, indented. */
    private fun point(question: String, display: String): String {
        val d = display.trim()
        return if (d.startsWith("• ") || '\n' in d) question.trim().trimEnd('?') + ":\n" + d.lines().filter { it.isNotBlank() }.joinToString("\n") { "   ◦ " + it.trim().removePrefix("• ") } else d
    }

    /**
     * Splits a message holding several questions. Returns the parts and whether every part must be found
     * (a list such as "the weight, height and BMI" is split only when each item is found on its own).
     */
    private fun splitQuestions(q: String): Pair<List<String>, Boolean>? {
        val byMark = q.split(Regex("\\?\\s+(?=\\S)")).map { it.trim().trimEnd('?') + "?" }.filter { Text.contentTokens(it).isNotEmpty() }
        if (byMark.size in 2..6) return byMark to false
        val m = LIST_Q.find(q) ?: return null
        // "Engineering and Technology", "Bed and breakfast": when the words on both sides of "and" stand together in an open
        // document, they are one name, not two questions.
        val joined = Regex("(?i)(\\p{L}+)\\s+and\\s+(\\p{L}+)").findAll(m.groupValues[3]).map { it.value.lowercase().replace(Regex("\\s+"), " ") }.toList()
        if (joined.isNotEmpty() && scopeIndex().docs.any { d -> d.blocks.any { b -> val t = b.text.lowercase().replace(Regex("\\s+"), " "); joined.any { it in t } } }) return null
        val items = m.groupValues[3].trim().trimEnd('?').split(Regex("\\s*,\\s*(?:and\\s+)?|\\s+and\\s+")).map { it.trim().removePrefix("the ").trim() }.filter { it.isNotEmpty() }
        if (items.size !in 2..5 || items.any { it.split(' ').size > 4 } || Regex("(?i)\\b(what|how|when|who|which|where)\\b").containsMatchIn(m.groupValues[3])) return null
        // "the CO2 level and the normal range": a part with no subject of its own takes the first part's.
        val subject = items.first().replace(Regex("(?i)\\s+(level|value|count|result)$"), "")
        return items.mapIndexed { i, it -> if (i > 0 && Regex("(?i)^(normal|reference) (range|value)s?$|^units?$|^range$").matches(it)) "$it for $subject" else it }
            .map { "${m.groupValues[1]} ${m.groupValues[2]} the $it?" } to true
    }

    /**
     * "What do you get with it?" right after a price: the words that follow the value in its own sentence
     * ("₹500 with coffee, snack and a garden").
     */
    private fun includedWithLast(idx: LibraryIndex): AnswerRecord? {
        val last = state.turns.lastOrNull()?.second ?: return null
        val value = last.rawValue?.takeIf { it.isNotBlank() } ?: return null
        for (c in last.citations) {
            val text = idx.docById[c.docId]?.blocks?.getOrNull(c.blockOrdinal)?.text ?: continue
            val m = Regex(Regex.escape(value) + "\\s*(?:\\([^)]*\\)\\s*)?[,:–-]?\\s*(?:(?:with|including|incl\\.?|includes|plus)\\s+)?(\\p{L}[^.\\n;₹$]{3,120})").find(text) ?: continue
            val what = m.groupValues[1].trim().trimEnd(',', ' ')
            return Templates.included(value, what, c)
        }
        return null
    }

    /**
     * "How much is a day pass at the café?" in a café's deck: the closing "at the café" names the document's
     * own subject, not a field, so it must not pull in "Café / restaurant" figures. Dropped only when the
     * word is in a document title and the question still has a subject of its own.
     */
    private fun dropDocumentPlace(q: String, idx: LibraryIndex): String {
        val m = DOC_PLACE.find(q) ?: return q
        val word = Text.tokens(m.groupValues[1])
        val titles = idx.docs.flatMap { Text.tokens(DocumentQuestions.title(it)) + Text.tokens(it.name.substringBeforeLast('.')) }.toSet()
        if (word.isEmpty() || !word.all { it in titles }) return q
        val rest = q.removeRange(m.range).trim()
        return if (Text.contentTokens(rest).size >= 2) rest + m.groupValues[2] else q
    }

    /**
     * When an answer rests on an amount, date or ID that the scan reader was not sure of, say so and point
     * to the page, rather than state a possibly misread value as fact.
     */
    private fun flagUnclearScan(a: AnswerRecord): AnswerRecord {
        if (a.outcome != Outcome.ANSWERED && a.outcome != Outcome.CALCULATED) return a
        val cited = a.citations.map { it.docId }.toSet()
        if (cited.isEmpty()) return a
        val unclear = library.documents.filter { it.docId in cited }.flatMap { d ->
            d.notes.warnings.filter { it.startsWith(app.smartconvo.engine.extract.OcrPages.UNCLEAR_NOTE) }
                .flatMap { it.removePrefix(app.smartconvo.engine.extract.OcrPages.UNCLEAR_NOTE).split(", ") }
        }.filter { it.isNotBlank() }
        val hit = unclear.firstOrNull { w -> Regex("(?<![\\w])" + Regex.escape(w.trimEnd('.', ',')) + "(?![\\w])").containsMatchIn(a.display) } ?: return a
        val note = "The scan isn't clear at \u201c${hit.trimEnd('.', ',')}\u201d, so check it with Show in document."
        return a.copy(display = a.display.trimEnd() + "\n" + note, speech = a.speech.trimEnd() + " " + note)
    }

    // ---------------------------------------------------------------- routing

    /**
     * A contact line (email | phone | profile link) is an answer only to a contact question. Read as the best
     * match for "what projects has he done", it is noise: say it isn't there instead.
     */
    private fun notContactLine(q: String, a: AnswerRecord): AnswerRecord {
        if (a.outcome != Outcome.ANSWERED || CONTACT_ASKED.containsMatchIn(q)) return a
        val t = a.display
        if (t.length > 200) return a // a passage that merely includes the contact line
        val contactish = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+").containsMatchIn(t) && (Regex("\\+?\\d[\\d ()-]{7,}\\d").containsMatchIn(t) || Regex("(?i)linkedin|github").containsMatchIn(t))
        return if (contactish) AnswerRecord(Outcome.MISSING, "I couldn't find that in your documents.", "I couldn't find that in your documents.") else a
    }

    /** Test hook: the name of the step that produced the last answer (for the document check report). */
    var lastRoute: String = ""
    /** Step 1 of the question plan (docs/QUESTION-PLAN.md): computed for every question and logged; no answer uses it yet. */
    var lastPlan: app.smartconvo.engine.plan.QuestionPlan.Plan? = null
        private set

    private fun routed(name: String, r: AnswerRecord): AnswerRecord { lastRoute = name; return r }

    /** Lab DC-002: the index of the turn being answered, so labels come from the documents in scope. */
    private var currentIdx: LibraryIndex? = null

    private fun answer(q: String, idx: LibraryIndex, forced: Entity?): AnswerRecord {
        currentIdx = idx
        // 1. A pending clarification can be answered with "the controller", "the second one"…
        if (forced == null) state.pending?.let { p ->
            state.pending = null
            chooseOption(q, p.options)?.let { chosen ->
                state.focus(chosen, null)
                resolvedQuestion = p.question
                return answer(p.question, idx, chosen)
            }
        }
        if (UNSUPPORTED.containsMatchIn(q)) return Templates.unsupported()
        // Questions about the library itself ("how many documents?") come from the app's list, not from document text.
        // "Which city / state is the hospital in?", "PIN code of the lab": the issuer's address under the letterhead.
        // On a bank or wallet statement "address" is the holder's; the bank's own is asked for as the bank's or the branch's.
        if (forced == null && idx.docs.isNotEmpty() && idx.docs.all { app.smartconvo.engine.structure.StatementFields.isStatement(it) })
            app.smartconvo.engine.structure.Holder.place(q, idx.docs)?.let { return routed("holder", it) }
        if (forced == null) app.smartconvo.engine.structure.Places.answer(rawQuestion.ifEmpty { q }, idx.docs)?.let { return routed("places", it) }
        if (forced == null && Regex("(?i)\\bdocuments?\\b.*\\b(provide|submit|required|needed|must|support|pending|asked|missing)|\\bpay (ourselves|myself|from (my|our) pocket)|\\bout of (my |our )?pocket|\\bnot covered|\\bborne by").containsMatchIn(q)) app.smartconvo.engine.structure.Medical.answer(q, idx.docs)?.let { return routed("medical", it) }
        if (forced == null) LibraryQuestions.answer(q, idx.docs)?.let { return routed("library", it) }
        // Questions across a folder's documents: compare, which came first, "the person who approved the order".
        // "What are they?" right after a list question ("what are the amenities?") asks it again.
        if (forced == null && THEY_Q.matches(q.trim())) (state.turns.lastOrNull()?.first ?: state.lastQuestion)?.takeIf { LIST_ASK.containsMatchIn(it) && !THEY_Q.matches(it.trim()) }?.let { return answer(it, idx, null) }
        if (forced == null) folderHops.answer(q, idx.docs) { q2, ds -> answer(q2, if (ds.size == idx.docs.size) idx else LibraryIndex(ds), forced = null) }?.let { return routed("folder-hops", it) }
        if (forced == null) app.smartconvo.engine.calc.Calculator.answer(q)?.let { return routed("calculator", it) }
        // A folder (or several documents) as one family: links, mentions, invoice-to-payment, overview.
        if (forced == null) FolderQuestions.answer(q, idx.docs)?.let { return routed("folder", it) }
        // Product specs: feature ticks, model comparison tables, meanings of short forms.
        // A big table keyed by several columns ("Engineering and Technology, UG, 2022-23"): one exact row beats a spec-sheet reading.
        if (forced == null) app.smartconvo.engine.table.RowLookup.exactRow(rawQuestion.ifEmpty { q }, idx.docs)?.let { return routed("row-lookup", it) }
        if (forced == null) SpecQuestions.answer(q, idx.docs)?.let { return routed("spec", it) }

        // "I asked when?" restates the previous question with a new question word; "there are no dates?" challenges it.
        if (forced == null) META.find(q)?.let { m ->
            val rest = m.groupValues[2].trim()
            val last = state.lastQuestion
            return when {
                Text.contentTokens(rest).isNotEmpty() -> answer(rest, idx, null)
                last != null -> answer("$rest ${stripMeta(last)}".trim(), idx, null)
                else -> Templates.needQuestion()
            }
        }
        if (forced == null && DATES_CHALLENGE.containsMatchIn(q)) {
            val last = state.lastQuestion
            val entries = timelineScope(state.entity, idx)
            if (entries.isNotEmpty()) {
                val again = last?.let { answer("when ${stripMeta(it)}", idx, null) }
                return if (again != null && again.outcome != Outcome.MISSING) again else Templates.timelineList(state.alias, entries.take(MAX_LISTED), entries.size, null)
            }
        }

        // Medical papers (outpatient summary, pre-auth letter, hospital bill): one value per question, by the labels hospitals print.
        if (forced == null) (app.smartconvo.engine.structure.Medical.answer(q, idx.docs) ?: rawQuestion.takeIf { it != q }?.let { app.smartconvo.engine.structure.Medical.answer(it, idx.docs) })?.let { return routed("medical", it) }
        // A sales invoice: number, date, parties, total, credit days and acceptance date, each from its own label. The words as typed
        // decide what is asked, before rewording can turn "how long to pay" into something else.
        val invoice = if (forced == null) app.smartconvo.engine.structure.Invoices.answer(rawQuestion.ifEmpty { q }, idx.docs) else null
        if (invoice != null && invoice.outcome != Outcome.MISSING) return routed("invoice", invoice)
        // Any other everyday paper: its dates, total, sender and labelled values, whatever its layout.
        if (forced == null && Claims.statement(q) == null) app.smartconvo.engine.structure.Papers.answer(rawQuestion.ifEmpty { q }, idx.docs)?.let { return routed("paper", it) }
        if (invoice != null) return routed("invoice", invoice)
        // Whose document it is: the holder's name, address, phone and email from the profile read at import.
        // Both read the words as typed too: everyday rewording ("interest rate" → "how much is the interest?") can hide the concept.
        if (forced == null) (app.smartconvo.engine.structure.Holder.answer(q, idx.docs) ?: rawQuestion.takeIf { it != q }?.let { app.smartconvo.engine.structure.Holder.answer(it, idx.docs) })?.let { return routed("holder", it) }
        // A statement's printed header fields (balances, totals, IFSC, period), by concept rather than by wording.
        if (forced == null) (app.smartconvo.engine.structure.StatementFields.answer(q, idx.docs) ?: rawQuestion.takeIf { it != q }?.let { app.smartconvo.engine.structure.StatementFields.answer(it, idx.docs) })?.let { return routed("statement-field", it) }
        // Tax demand bills read their own "pay by" table (month rows, rebate) before the general table reader.
        if (forced == null) app.smartconvo.engine.structure.TaxBills.answer(q, idx.docs)?.let { return routed("tax-bill", it) }
        // Big data tables (one row per customer, policy, claim): the row named by its key, then the column asked for.
        if (forced == null && Claims.statement(q) == null) app.smartconvo.engine.table.RowLookup.answer(rawQuestion.ifEmpty { q }, idx.docs)?.let { return routed("row-lookup", it) }
        // Tables: statement transactions, a given row or column, invoice items, fee charts.
        if (forced == null && Claims.statement(q) == null && (!EXPLAIN.containsMatchIn(q) || TableQuestions.looksTabular(q))) tableQuestions.answer(q, idx.docs)?.let { return routed("table", it) }
        // Lab slice 2: general tables (lookup, filter, count, sum, average, min, max, top N, group, compare).
        if (forced == null && Claims.statement(q) == null) app.smartconvo.engine.table.TableEngine.answer(q, idx.docs)?.let { return routed("table-engine", it) }
        // 0.9.3: arithmetic and comparisons over values stated in prose (computed, never copied from text).
        if (forced == null && Claims.statement(q) == null) app.smartconvo.engine.plan.PlanExecutor.answer(q, idx.docs)?.let { return routed("plan", it) }

        // "What is the receipt number?", "who is the contact person": the words are a label of the document, letter for letter.
        if (forced == null) namedLabel(rawQuestion.ifEmpty { q }, idx)?.let { return routed("label", it) }
        // Structure: numbered sections, definitions, letter sender/recipient, contacts, limits, lists under a label.
        if (forced == null) structure.answer(q, idx.docs)?.let { a ->
            // An answer about one dated entry (a job) keeps the conversation's place for "before that?" and "there".
            a.citations.firstOrNull()?.let { c -> idx.timeline.firstOrNull { it.citation.docId == c.docId && it.citation.blockOrdinal == c.blockOrdinal } }?.let { state.lastEntry = it }
            return routed("structure", a)
        }

        val qTokens = Text.contentTokens(q)
        val resolution = forced?.let { Resolution(listOf(it), null, false) } ?: resolveEntity(q, qTokens, idx)

        // 2. A correction ("I meant the controller") swaps the subject and repeats the last question.
        if (forced == null && CORRECTION.containsMatchIn(q) && resolution.candidates.size == 1 && state.lastQuestion != null) {
            val e = resolution.candidates.single()
            state.focus(e, resolution.alias)
            resolvedQuestion = state.lastQuestion
            return answer(state.lastQuestion!!, idx, e)
        }
        if (resolution.candidates.size > 1 && askable(resolution.candidates)) {
            state.pending = Pending(q, resolution.candidates)
            return routed("which-entity", Templates.whichEntity(resolution.candidates, describeField(qTokens, resolution)))
        }
        val entity = resolution.candidates.singleOrNull()
        if (entity != null) state.focus(entity, resolution.alias)
        val alias = if (entity != null) state.alias ?: entity.name else null
        val pronoun = PRONOUN.find(q)?.value?.lowercase()
        val subjectWords = entity?.subjects?.flatMap { it.aliases }?.toSet() ?: emptySet()
        val rawFieldTokens = qTokens.filter { it !in subjectWords }
        // A label such as "Weekly holiday" or "Annual leave" owns its period word: it is a lookup, not a calculation.
        val labelOwnsIntent = bestFields(idx, entity, rawFieldTokens).any { (f, _) -> f.labelTokens.any { it in INTENT_WORDS && it in rawFieldTokens } }
        val fieldTokens = if (labelOwnsIntent) rawFieldTokens else rawFieldTokens.filter { it !in INTENT_WORDS }
        val ctx = Ctx(q, idx, entity, alias, pronoun, fieldTokens, resolution.fromContext)

        // "What does that mean?", "Explain the pricing", "Is it true that …?"
        // "Tell me more", "explain it simply", "give an example": built from the last answer's own passage.
        if (forced == null) followUps.answer(q, state.turns.lastOrNull()?.second, idx.docById)?.let { return routed("follow-up", it) }
        if (forced == null && EXPLAIN_LAST.containsMatchIn(q)) state.turns.lastOrNull()?.second?.let { last ->
            return Templates.explainLast(last, last.citations.firstOrNull())
        }
        EXPLAIN.find(q)?.let { m -> explain(ctx, m.groupValues[1])?.let { return routed("explain", it) } }
        val rangeQuestion = CONDITION.containsMatchIn(q) && Numbers.quantities(q).any { it.unit != null }
        // "Was a police report available for policy 342868?": a yes/no question about one row of a data table is a lookup, not a claim to check.
        if (forced == null && Claims.statement(q) != null) app.smartconvo.engine.table.RowLookup.answer(rawQuestion.ifEmpty { q }, idx.docs)?.let { return routed("row-lookup", it) }
        if (!rangeQuestion) Claims.statement(q)?.let { return routed("claim", verify(ctx, it)) }
        if (labelOwnsIntent) return routed("label-intent", fieldOrProse(ctx))

        // 3. Identifiers typed in the question go to exact lookup.
        IDENT.findAll(q).map { it.value }.firstOrNull { isLookupIdentifier(it, idx) }?.let { return routed("exact", exactLookup(it, ctx)) }

        // 3b. "Tell me about Arvind", then dated entries: "where did he work in 2020", "when did he work at Google".
        DocumentQuestions.classify(q)?.let { kind -> documentAnswer(ctx, kind)?.let { return routed("doc-$kind", it) } }
        // "where is the café?" naming the document's own subject is "where is it?".
        WHERE_NAMED.find(q)?.let { m ->
            val asked = Text.contentTokens(m.groupValues[1])
            val named = asked.isNotEmpty() && idx.docs.any { d -> Text.contentTokens(DocumentQuestions.title(d)).let { t -> asked.all { it in t } } }
            if (named) documentAnswer(ctx, DocQuestion.LOCATION)?.let { return routed("doc-LOCATION", it) }
        }
        if (ABOUT.containsMatchIn(q)) summary(ctx)?.let { return routed("summary", it) }
        timeline(ctx)?.let { return routed("timeline", it) }

        // 4. Calculations and conditions.
        if (AGE.containsMatchIn(q)) return routed("age", age(ctx, tenure = false))
        if (TENURE.containsMatchIn(q)) return routed("tenure", age(ctx, tenure = true))
        PERCENT_OF.find(q)?.let { return routed("percent", percentOf(ctx, Numbers.parseNumber(it.groupValues[1]))) }
        PER_PERIOD.find(q)?.let { m ->
            // "Hours per week?" is a lookup when the document states a weekly figure; only a different period is a calculation.
            val target = periodWord(m.value)
            val src = sourceQuantity(ctx)
            if (src != null && src.second.period != null && src.second.period != target) return routed("per-period", perPeriod(ctx, target))
        }
        if (EXPIRY.containsMatchIn(q)) expiry(ctx)?.let { return routed("expiry", it) }
        val qQty = Numbers.quantities(q).firstOrNull { it.unit != null }
        if (qQty != null && CONDITION.containsMatchIn(q)) return routed("range", rangeCheck(ctx, qQty))

        // 5. Labeled field lookup, then the extractive reader for prose.
        return routed("field-or-prose", notContactLine(q, fieldOrProse(ctx)))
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
            // A word that also appears all over other sections ("day" in a pitch deck) doesn't name this subject.
            val hits = s.aliases.filter { a -> !a.contains(' ') && a in qSet && spreadOutside(a, s.key, idx) <= 2 }
            val score = hits.size + if (full) 2 else 0
            if (score > 0) Triple(s, score, if (full) s.name else hits.firstOrNull()) else null
        }
        // "How big was his team?" is about the person in focus, not a "Team" slide in another document.
        val cur0 = state.entity
        if (cur0 != null && PERSONAL.containsMatchIn(q) && scored.none { (s, _, _) -> s.key !in cur0.keys && Text.tokens(s.name).size >= 2 && Text.containsPhrase(q, s.name) }) {
            return Resolution(listOf(cur0), null, true)
        }
        if (scored.isNotEmpty()) {
            val best = scored.maxOf { it.second }
            val top = scored.filter { it.second == best }
            val entities = top.groupBy { Text.normalize(it.first.name).trim() }.map { (_, v) -> Entity(v.first().first.name, v.map { it.first }) }
            // Show the name as the document writes it ("Arvind"), not as typed ("ARVIND", "arvind").
            val aliasRaw = top.first().third?.let { a -> nameCase(top.first().first.name, a) ?: originalCase(q, a) }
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
        if (cur != null && (PRONOUN.containsMatchIn(q) || FOLLOW_UP.containsMatchIn(q))) {
            // "When will it open?" after "explain the pricing": "it" is the café, not the Pricing slide.
            if (!PERSONAL.containsMatchIn(q) && !isMainSubject(cur, idx)) return Resolution(emptyList(), null, false)
            return Resolution(listOf(cur), null, true)
        }
        return Resolution(emptyList(), null, false)
    }

    /** The subject a document is about (its first subject), as opposed to one of its sections. */
    private fun isMainSubject(e: Entity, idx: LibraryIndex): Boolean =
        e.subjects.any { s -> idx.subjects.firstOrNull { it.docId == s.docId }?.key == s.key }

    private fun spreadOutside(token: String, subjectKey: String, idx: LibraryIndex): Int =
        idx.passages.count { p -> p.subjectKey != subjectKey && token in p.tokens }

    /** A reader's span is only used when it points at real text in a searched source (friends beta). */
    private fun validSpan(r: ReaderSpan, idx: LibraryIndex): Boolean =
        Evidence.valid(r.citation, idx) && (r.answer == null || Evidence.valid(r.answer, idx))

    private fun chooseOption(q: String, options: List<Entity>): Entity? {
        // Options with the same name are offered as "1. Ravi · file.txt": that label or its number picks one.
        if (options.map { Text.normalize(it.name).trim() }.distinct().size < options.size) {
            labels(options).indexOfFirst { it.equals(q.trim(), true) }.takeIf { it >= 0 }?.let { return options[it] }
            q.trim().toIntOrNull()?.let { return options.getOrNull(it - 1) }
        }
        ORDINALS.entries.firstOrNull { (w, _) -> Regex("\\b$w\\b", RegexOption.IGNORE_CASE).containsMatchIn(q) }?.let { (_, i) ->
            return options.getOrNull(if (i < 0) options.size - 1 else i)
        }
        val qSet = Text.tokens(q).toSet()
        val hits = options.filter { e -> Text.containsPhrase(q, e.name) || e.subjects.any { s -> s.aliases.any { !it.contains(' ') && it in qSet } } }
        return hits.singleOrNull()
    }

    // ---------------------------------------------------------------- fields

    /** Fields for [entity] (or the whole library) that match the requested tokens, best first. */
    private fun bestFields(idx: LibraryIndex, entity: Entity?, req: List<String>, implied: Set<String> = emptySet()): List<Pair<Field, Double>> {
        if (req.isEmpty() && (implied.isEmpty() || entity == null)) return emptyList()
        val asked = req.flatMap { Synonyms.expand(it) }.toSet()
        val expanded = asked + implied
        val pool = (if (entity != null) idx.fields.filter { it.subjectKey in entity.keys } else idx.fields).filter { realValue(it.value) }
        val scored = pool.mapNotNull { f ->
            val lt = f.labelTokens
            if (lt.isEmpty()) return@mapNotNull null
            val matched = lt.count { it in expanded }
            // Words implied by the question ("when" → date) only help a label that matches something asked,
            // except for a record named in the question ("how many steel brackets" → its Quantity).
            if (matched == 0 || (req.isNotEmpty() && lt.none { it in asked })) return@mapNotNull null
            // A label whose head noun is "date" answers only a question about a date ("salary" is not "Pay Date").
            if (lt.last() == "date" && "date" !in expanded && expanded.none { it in DATE_ASKS }) return@mapNotNull null
            val unmatched = lt.count { it !in expanded && it !in GENERIC_LABEL_WORDS }
            // Words typed as written beat words reached only through a synonym ("refresh rate" over "Price").
            val literal = lt.count { it in req }
            // Generic words left unasked ("name" in "Supervisor's name") don't dilute the match.
            val core = lt.count { it in expanded || it !in GENERIC_LABEL_WORDS }
            val score = matched.toDouble() / core + (if (lt.last() in expanded) 0.5 else 0.0) - 0.6 * unmatched
            // The bonus only breaks ties between labels that already qualify.
            if (score >= 0.75) f to score + 0.1 * literal else null
        }
        if (scored.isEmpty()) return emptyList()
        val best = scored.maxOf { it.second }
        return scored.filter { it.second >= best - 1e-9 }
    }

    /**
     * A value that is only another label or an unfilled placeholder ("Date", "Date Signed", "$e-Doc$",
     * "Signature") is the blank part of a form, not an answer.
     */
    private fun realValue(v: String): Boolean {
        val t = v.replace(app.smartconvo.engine.index.LibraryIndex.PLACEHOLDER, " ").trim().trim(':', '.', ',', ' ')
        if (t.isEmpty() || t.none { it.isLetterOrDigit() }) return false
        return !BLANK_FORM_WORDS.matches(t.lowercase())
    }

    /**
     * A "which one?" question is only worth asking with a few real names to pick from: two to five distinct
     * names with letters in them. A list of 173 row numbers is not a question a person can answer.
     */
    /**
     * "When is the written portion due?" answered with "(b) Written portion: … emailed by 6pm." when the very next
     * sentence, "… will be due the same day by 8:00pm", holds the asked word the answer lacks: show both.
     */
    private fun withAskedNextSentence(q: String, a: AnswerRecord, idx: LibraryIndex): AnswerRecord {
        if (a.outcome != Outcome.ANSWERED || a.citations.size != 1) return a
        val c = a.citations.single()
        val baseMissing = Text.contentTokens(q).filter { it !in INTENT_WORDS }.map(Text::stem).toSet() - Text.contentTokens(a.display).map(Text::stem).toSet()
        val doc = idx.docById[c.docId]
        // A hard-wrapped text file with no full stops, cut mid-sentence ("… a measure of five or" /
        // "six characters to a word"): the next block's first line finishes it.
        val noStops = doc?.format == app.smartconvo.engine.DocFormat.TXT && c.blockText.none { it in ".!?:" } && '\n' in c.blockText.trim()
        // The picked words stop short of the block's end ("… per line was used" / "such as 10 words per line"):
        // without full stops there is no sentence end to stop at, so show the rest of the block.
        val rest = c.blockText.substring(minOf(c.end, c.blockText.length)).trimEnd()
        if (noStops && rest.isNotBlank() && rest.length <= 80) {
            return a.copy(display = a.display.trimEnd() + " " + rest.trim().replace(Regex("\\s+"), " "),
                speech = a.speech.trimEnd() + " " + rest.trim(), citations = listOf(c.copy(end = c.start + c.blockText.substring(c.start).trimEnd().length)))
        }
        if (noStops && c.end >= c.blockText.trimEnd().length) {
            val nb = doc.blocks.getOrNull(c.blockOrdinal + 1)?.takeIf { it.kind == app.smartconvo.engine.BlockKind.LINE } ?: return a
            val line = nb.text.lineSequence().first().trim()
            val joined = a.display.trimEnd() + " " + line
            return a.copy(display = joined, speech = a.speech.trimEnd() + " " + line,
                citations = listOf(c, Citation(c.docId, c.revision, c.docName, nb.ordinal, nb.locator, 0, line.length, nb.text)))
        }
        // "mean" is a stop word for "what does X mean", but in "the mean salary" it is the statistic asked for.
        val statWords = Text.tokens(q).filter { it in AskKinds.STAT }.toSet() - Text.tokens(a.display).toSet()
        val missing = baseMissing + statWords
        if (missing.isEmpty()) return a
        // Nearby words (as 5W1H extraction scores candidates): "What is the mean starting salary?" answered
        // with a sentence that lacks "mean", while "Mean: 24,329" sits right under "The starting salaries … were
        // analyzed": a field whose label holds the missing word and whose surroundings hold the rest answers.
        val askedAll = Text.contentTokens(q).filter { it !in INTENT_WORDS }.map(Text::stem).toSet() + Text.tokens(q).filter { it in AskKinds.STAT }
        if (askedAll.size >= 2) {
            val near = idx.fields.filter { f -> f.citation.docId == c.docId && Text.tokens(f.label).map(Text::stem).let { l -> l.isNotEmpty() && l.any { it in missing } && l.all { it in askedAll } } }
                .filter { f ->
                    val d = idx.docById[f.citation.docId] ?: return@filter false
                    val around = (listOfNotNull(d.blocks.getOrNull(f.citation.blockOrdinal - 1), d.blocks.getOrNull(f.citation.blockOrdinal)).joinToString(" ") { it.text })
                    val have = Text.tokens(around).map(Text::stem).toSet()
                    askedAll.all { it in have }
                }
            if (near.size == 1) return Templates.fact(null, null, near.single())
        }
        val next = Text.sentences(c.blockText).firstOrNull { it.first >= c.end - 1 && it.first > c.start } ?: return a
        val nextText = c.blockText.substring(next.first, next.last + 1).trim()
        // "Why does a ship float?": "This upward push is called buoyancy" is the rest of the reason.
        val explains = Regex("(?i)^\\s*why\\b").containsMatchIn(q) && Regex("^(This|That|These)\\b").containsMatchIn(nextText)
        if (nextText.split(Regex("\\s+")).size > 40 || !explains && Text.contentTokens(nextText).map(Text::stem).none { it in missing }) return a
        val joined = a.display.trimEnd() + " " + nextText
        return a.copy(display = joined, speech = a.speech.trimEnd() + " " + nextText, citations = listOf(c.copy(end = next.last + 1)))
    }

    /** Whether a field value is the kind of answer the question asks for; null when the question names no kind. */
    private fun fitsAsk(q: String, value: String): Boolean? {
        val l = q.lowercase()
        return when {
            AskKinds.ASK_AMOUNT.containsMatchIn(l) -> AskKinds.AMOUNTISH.containsMatchIn(value)
            l.startsWith("when") || l.contains("what time") || l.contains("what date") -> AskKinds.DATEISH.containsMatchIn(value)
            l.startsWith("where") -> AskKinds.PLACEISH.containsMatchIn(value)
            // "What tool / software / library …": a named product ("Apache Spark"), a capitalised word past the first.
            AskKinds.ASK_TOOL.containsMatchIn(l) -> value.trim().split(Regex("\\s+")).drop(1).any { w -> w.firstOrNull()?.isUpperCase() == true && w.any { it.isLowerCase() } }
            else -> null
        }
    }

    private fun askable(options: List<Entity>): Boolean {
        val names = options.map { Text.normalize(it.name).trim() }.distinct()
        return names.size in 2..MAX_CHOICES && names.all { n -> n.count { it.isLetter() } >= 2 }
    }

    /** The one value printed under exactly the label asked for (two words or more); null when none or several differ. */
    private fun namedLabel(q: String, idx: LibraryIndex): AnswerRecord? {
        val asked = LABEL_ASKED.find(q)?.groupValues?.get(1)?.let { Text.normalize(it).trim() }?.takeIf { ' ' in it && it.substringAfterLast(' ') !in setOf("to", "by", "on", "from", "for", "of") } ?: return null
        val f = idx.fields.filter { it.value.length <= 60 && realValue(it.value) && Text.normalize(it.label).trim() == asked }.distinctBy { it.value }.singleOrNull() ?: return null
        state.lastField = f
        state.lastQuestion = q
        return Templates.fact(null, null, f)
    }

    private fun fieldOrProse(c: Ctx): AnswerRecord {
        val matches = bestFields(c.idx, c.entity, c.fieldTokens, impliedLabelWords(c.q))
            // "How much was paid?", "who paid?": "Paid on: 3 June 2026" is neither an amount nor a person.
            .let { m -> if (NOT_A_DATE_ASKED.containsMatchIn(c.q)) m.filter { !BARE_DATE.matches(it.first.value.trim()) } else m }.takeUnless { m -> m.isNotEmpty() && proseSaysMore(c, m.first().first) }
            ?: emptyList()
        if (matches.isNotEmpty()) {
            val bySubject = matches.groupBy { m -> c.idx.subject(m.first.subjectKey)?.let { Text.normalize(it.name).trim() } }
            // Subjects that each live in a different document are not "which one?" but a possible disagreement
            // between documents, handled below by showing every value with its source.
            val oneSubjectPerDoc = bySubject.values.map { g -> g.map { it.first.citation.docId }.toSet() }
                .let { sets -> sets.all { it.size == 1 } && sets.flatten().toSet().size == sets.size }
            if (c.entity == null && bySubject.size > 1 && !oneSubjectPerDoc) {
                // Grouped once: a sheet has a subject per row, and comparing every name with every other took 20 seconds a question.
                val byName = c.idx.subjects.groupBy { Text.normalize(it.name).trim() }
                val entities = bySubject.keys.filterNotNull().map { k -> byName.getValue(k).let { Entity(it.first().name, it) } }
                if (entities.size > 1 && askable(entities)) {
                    state.pending = Pending(c.q, entities)
                    return Templates.whichEntity(entities, matches.first().first.label)
                }
            }
            // Two records with the same name ("Ravi" in two files) are two people until one is chosen.
            sameNameRecords(c, matches.map { it.first })?.let { return it }
            var distinct = matches.distinctBy { it.first.value }
            // "Exam 1 ...... 30%" and "Exam 1: (a) emailed on Friday …" are two different things under one label:
            // the kind of answer asked for (how much / when / where) picks the one that fits.
            if (distinct.size > 1) {
                val fit = distinct.filter { fitsAsk(c.q, it.first.value) == true }
                if (fit.size == 1 && distinct.any { fitsAsk(c.q, it.first.value) == false }) distinct = fit
            }
            // The same label twice in one file ("Data Processing:" under "Our solution" and under "Using Tools"):
            // the one whose words or section heading share more of the question's other words is meant.
            if (distinct.size > 1 && distinct.map { it.first.citation.docId }.toSet().size == 1) {
                val qWords = Text.contentTokens(c.q).toSet() - distinct.flatMap { it.first.labelTokens }.toSet()
                if (qWords.isNotEmpty()) {
                    fun overlap(f: Field) = Text.contentTokens(f.value + " " + (f.citation.locator.heading ?: "")).count { w -> qWords.any { q -> Text.stem(q) == Text.stem(w) } }
                    val scored = distinct.map { it to overlap(it.first) }.sortedByDescending { it.second }
                    if (scored[0].second > 0 && scored[0].second > scored[1].second) distinct = listOf(scored[0].first)
                }
            }
            // One source giving two values for the same thing ("Rent: 18000", "Rent: 21000") is shown, not picked.
            if (distinct.size > 1 && distinct.map { it.first.citation.docId to it.first.subjectKey }.distinct().size == 1) {
                return Templates.conflicting(distinct.map { it.first }).also { state.lastField = null }
            }
            var older: Field? = null
            if (distinct.size > 1) {
                val docs = distinct.map { it.first.citation.docId }.toSet()
                // Versions of one document (2023 and 2025 policy): the newer one answers.
                val newest = if (docs.size > 1) Versions.newest(docs.mapNotNull { c.idx.docById[it] }) else null
                if (newest != null) {
                    older = distinct.first { it.first.citation.docId != newest.docId }.first
                    distinct = distinct.filter { it.first.citation.docId == newest.docId }
                } else if (docs.size > 1) return Templates.conflicting(distinct.map { it.first }).also { state.lastField = null }
            }
            val f = distinct.first().first
            if (c.entity == null) c.idx.subject(f.subjectKey)?.let { s ->
                state.focus(Entity(s.name, c.idx.subjects.filter { Text.normalize(it.name) == Text.normalize(s.name) }), null)
            }
            state.lastField = f
            state.lastQuestion = c.q
            // Name the subject only when the user did; otherwise "The refund window is …".
            val fact = Templates.fact(c.alias, c.pronoun, f)
            return older?.let { Templates.withOlderVersion(fact, it.value, it.citation) } ?: fact
        }
        state.lastQuestion = c.q
        sectionAnswer(c)?.let { return it }
        // Prose: retrieve passages (restricted to the entity when known) and read a span.
        // "When does it open?" where "open" was also a heading word: search with the question's own words.
        val asked = c.fieldTokens.ifEmpty { Text.contentTokens(c.q).filter { it !in INTENT_WORDS } }
        val queryTokens = (asked.flatMap { Synonyms.expand(it) } + asked).distinct()
        // Without a named subject, stay in the document the conversation is about when it has the words asked
        // ("who do I contact for questions?" while talking about the leave policy), else search the library.
        val focusDoc = if (c.entity != null) null else state.turns.lastOrNull()?.second?.citations?.firstOrNull()?.docId
            ?.takeIf { id -> asked.isNotEmpty() && asked.all { t -> c.idx.passages.any { p -> p.doc.docId == id && Synonyms.expand(t).any { it in p.tokens } } } }
        val restrict: (Passage) -> Boolean = when {
            c.entity != null -> { p -> p.subjectKey in c.entity.keys }
            focusDoc != null -> { p -> p.doc.docId == focusDoc }
            else -> { _ -> true }
        }
        val passages = c.idx.search(queryTokens + (c.entity?.subjects?.flatMap { it.aliases }?.filter { !it.contains(' ') } ?: emptyList()), 12, restrict)
        val span = (if (asked.isEmpty()) null else readProse(c, asked, passages, restrict))
            // A price question needs an answer with a price in it, from any reader.
            ?.takeUnless { r -> PRICE_ASKED.containsMatchIn(c.q) && !CURRENCY.containsMatchIn((r.answer ?: r.citation).spanText) }
        if (span != null) {
            state.lastField = null
            crossDocConflict(c, asked, queryTokens, span, restrict)?.let { return it }
            // Lab DC-015: a heading is not an answer; what is under it is.
            span.citation.let { ct -> c.idx.docById[ct.docId]?.let { d -> app.smartconvo.engine.structure.Sections.underHeading(c.q, d, ct.blockOrdinal, ct.start, ct.end) } }?.let { return it }
            return Templates.prose(span, c.q)
        }
        val fieldName = describeField(c.fieldTokens, null)
        val docs = c.entity?.subjects?.map { it.docId }?.distinct()?.mapNotNull { c.idx.docById[it] } ?: c.idx.docs
        return Templates.missing(c.alias, fieldName, docs)
    }

    /**
     * With several documents in scope, another one may give a different figure for the same thing
     * ("24 days" in one policy, "18 days" in another). Then both are shown and none is picked silently.
     * Only figures with the same unit are compared, so unrelated numbers never count as a disagreement.
     */
    private fun crossDocConflict(c: Ctx, asked: List<String>, queryTokens: List<String>, span: ReaderSpan, restrict: (Passage) -> Boolean): AnswerRecord? {
        if (c.idx.docs.size < 2) return null
        fun figures(r: ReaderSpan) = Numbers.quantities((r.answer ?: r.citation).spanText).filter { it.unit != null }
        val mine = figures(span).ifEmpty { return null }
        val elsewhere: (Passage) -> Boolean = { p -> p.doc.docId != span.citation.docId && restrict(p) }
        val passages = c.idx.search(queryTokens, 12, elsewhere).ifEmpty { return null }
        val other = readProse(c, asked, passages, elsewhere) ?: return null
        val differs = figures(other).any { t -> mine.any { it.unit == t.unit } && mine.none { it.unit == t.unit && it.amount.compareTo(t.amount) == 0 } }
        if (!differs) return null
        val docs = listOfNotNull(c.idx.docById[span.citation.docId], c.idx.docById[other.citation.docId])
        val newest = Versions.newest(docs)
        fun said(r: ReaderSpan) = (r.answer ?: r.citation).spanText
        return when (newest?.docId) {
            span.citation.docId -> Templates.withOlderVersion(Templates.prose(span, c.q), said(other), other.citation)
            other.citation.docId -> Templates.withOlderVersion(Templates.prose(other, c.q), said(span), span.citation)
            else -> Templates.conflictingPassages(listOf(span, other))
        }
    }

    private fun isHeading(c: Citation, idx: LibraryIndex): Boolean =
        idx.docById[c.docId]?.blocks?.getOrNull(c.blockOrdinal)?.kind == app.smartconvo.engine.BlockKind.HEADING

    /** "When" asks for a date, "how many" for a quantity: label words a question implies without saying them. */
    private fun impliedLabelWords(q: String): Set<String> = when {
        WHEN_ASKED.containsMatchIn(q) -> setOf("date")
        HOW_MANY.containsMatchIn(q) -> setOf("quantity", "qty", "count")
        else -> emptySet()
    } + (if (MY.containsMatchIn(q)) READER_ROLES else emptySet())

    /**
     * "Can I carry forward unused leave?" matches the field "Annual leave" by one word, but a sentence
     * holds every word asked: that sentence is the answer, not the field.
     */
    private fun proseSaysMore(c: Ctx, f: Field): Boolean {
        val asked = c.fieldTokens.distinct().filter { t -> !t.any(Char::isDigit) }
        val inLabel = asked.count { t -> Synonyms.expand(t).any { it in f.labelTokens } }
        if (asked.size < 2 || inLabel * 3 >= asked.size * 2) return false
        return c.idx.passages.any { p -> p.block.kind != app.smartconvo.engine.BlockKind.HEADING && asked.all { t -> Synonyms.expand(t).any { it in p.tokens } } }
    }

    /**
     * The reader's best span, but among equally good spans prefer one that has the kind of answer asked for:
     * a figure for "how much", a time for "when" ("Open in about 28 weeks" over "₹2 Cr opens the first site").
     */
    private fun readPreferring(q: String, asked: List<String>, passages: List<Passage>, idx: LibraryIndex): ReaderSpan? {
        statedFigure(q, passages)?.let { return it }
        val who = WHO_ASKED.containsMatchIn(q)
        val wants: ((String) -> Boolean)? = when {
            AMOUNT.containsMatchIn(q) -> { s -> FIGURE.containsMatchIn(s) }
            WHEN_ASKED.containsMatchIn(q) -> { s -> TIME_EXPR.containsMatchIn(s) }
            who -> { s -> !FIGURE.containsMatchIn(s) } // a person, not "Founder Program ₹0.7 L"
            else -> null
        }
        if (wants != null) {
            val each = passages.mapNotNull { p -> reader.read(asked, listOf(p), idx)?.takeIf { validSpan(it, idx) } }
            val top = each.maxOfOrNull { it.confidence }
            if (top != null) each.filter { it.confidence >= top - 1e-9 && wants(it.citation.spanText) }
                .minWithOrNull(compareBy({ who && isHeading(it.citation, idx) }, { it.citation.spanText.length }))?.let { return it }
        }
        return reader.read(asked, passages, idx)?.takeIf { validSpan(it, idx) }
            ?: (if (WHEN_ASKED.containsMatchIn(q)) timeLine(asked, idx) else null)
    }

    /**
     * The one sentence that states the figure asked for, by how such figures are written: "interest will be charged at
     * 11.5%" for the interest rate, "a loan of Rs 5,00,000" for the loan amount (not a fee "taken from the loan amount"),
     * "48 monthly instalments" for how many (not "free after 12 instalments"). Null unless exactly one sentence does.
     */
    private fun statedFigure(q: String, passages: List<Passage>): ReaderSpan? {
        fun esc(w: String) = Regex.escape(w.lowercase().removeSuffix("s")) + "s?"
        val shape = RATE_Q.find(q)?.let { m -> Regex("(?i)(?=.*\\b${esc(m.groupValues[1].ifEmpty { m.groupValues[2] })}\\b).*\\d\\s*(?:%|per ?cent)", RegexOption.DOT_MATCHES_ALL) }
            ?: SUM_Q.find(q)?.let { m -> Regex("(?i)\\b${esc(m.groupValues.drop(1).first { it.isNotEmpty() })}\\s+(?:amount\\s+)?of\\s+(?:Rs\\.?|INR|₹|\\$|€|£)\\s*\\d") }
            ?: COUNT_Q.find(q)?.let { m -> Regex("(?i)(?<!\\b(?:after|before|within|every|first|last|than|each)\\s)\\b\\d+\\s+(?:[a-z]+\\s+)?${esc(m.groupValues[1])}\\b") }
            ?: return null
        val hits = passages.distinctBy { it.doc.docId to it.block.ordinal }.flatMap { p -> Text.sentences(p.block.text).filter { r -> shape.containsMatchIn(p.block.text.substring(r.first, r.last + 1)) }.map { p to it } }
        val (p, r) = hits.singleOrNull() ?: return null
        return ReaderSpan(Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, r.first, r.last + 1, p.block.text), 1.0)
    }

    /**
     * "What time do the evening events run?" over a slide that says "By evening, 5 to 10 pm": no sentence
     * holds enough of the words for the reader, but a short line with a clock time and a word of the same
     * family ("evening", "events") is the answer. Only lines that state a time count, the shortest wins.
     */
    private fun timeLine(asked: List<String>, idx: LibraryIndex): ReaderSpan? {
        val stems = asked.filter { it.length >= 5 && it !in INTENT_WORDS }.map { it.take(5) }.distinct()
        if (stems.isEmpty()) return null
        val clock = Regex("\\b\\d{1,2}(?::\\d{2})?\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)", RegexOption.IGNORE_CASE)
        val hits = idx.passages.filter { p -> p.block.text.length <= 160 && clock.containsMatchIn(p.block.text) }
            .map { p -> p to stems.count { s -> p.tokens.any { it.startsWith(s) } } }
            .filter { it.second > 0 }
        val best = hits.maxOfOrNull { it.second } ?: return null
        val p = hits.filter { it.second == best }.minByOrNull { it.first.block.text.length }!!.first
        val doc = p.doc; val b = p.block
        return ReaderSpan(Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, 0, b.text.length, b.text), 0.5)
    }

    /**
     * The answer's sentence holds every word asked, but so do other sentences: two people named Rao, three
     * policies that each "renew". dore shows each one as written, with where it is, and asks which is meant.
     * Only when a different sentence matches exactly as well; a word that picks one ("Kavya", "car") wins outright.
     */
    private val BILL_DATE_Q = Regex("(?i)\\b(date of (the |this |my )?(invoice|bill)|(invoice|bill)(['’]s)? date|(invoice|bill) (was )?dated|when was (this |the |my )?(invoice|bill) (raised|issued|dated|made|generated|prepared|created))\\b")
    private val OTHER_PAPER = Regex("(?i)\\b(receipt|grn|inward|delivery|challan|acceptance|accepted|accptd|rcvd|received|inspection|qc|mail|email|e-mail|eml|reply|re:|note)\\b")
    private fun billDateFromOtherPaper(q: String, a: AnswerRecord, idx: LibraryIndex): AnswerRecord? {
        if (a.outcome != Outcome.ANSWERED || !(BILL_DATE_Q.containsMatchIn(q) || (Regex("(?i)\\b(invoice|bill)\\b").containsMatchIn(q) && Regex("(?i)\\b(when|date|dated|day)\\b").containsMatchIn(q))) || Regex("(?i)\\b(due|receiv|accept|deliver|despatch|dispatch|order|po|pay|paid|payment|ship|shipped|supply|inspect)").containsMatchIn(q)) return null
        val c = a.citations.firstOrNull() ?: return null
        val doc = idx.docById[c.docId] ?: return null
        val own = doc.blocks.getOrNull(c.blockOrdinal)?.text ?: return null
        // The date's own label names the bill ("Bill Date", "Invoice Dt.", "Dated"): it is the bill's date.
        // But "E-Way Bill: … Valid upto: 06-Aug-2026" and "acceptance_date=04-Jun-2026" are other dates on the same paper.
        val otherDate = Regex("(?i)valid|validity|upto|expir|e-?way|accept|receiv|rcvd|deliver|despatch|dispatch|due|order|po date|inspection").containsMatchIn(own)
        if (otherDate) return AnswerRecord(Outcome.MISSING, "I couldn't find the bill's own date in your documents.", "I couldn't find the bill's own date in your documents.", checks = a.checks + app.smartconvo.engine.AnswerCheck("type", false, "blocked: another date on the bill"))
        if (Regex("(?i)\\b((invoice|inv|bill)\\.?\\s*(date|dt)|dated|dt\\.?|date of issue|issued on)\\b").containsMatchIn(own.substringBefore(":", own))) return null
        // Otherwise look at the paper it sits in: the nearest "=== Document N: name ===" heading and the lines just above it.
        val before = (maxOf(0, c.blockOrdinal - 40) until c.blockOrdinal).map { doc.blocks[it].text }
        val heading = before.lastOrNull { it.trimStart().startsWith("===") }
        val near = before.takeLast(3) + own
        val mailHeader = near.any { Regex("(?i)^\\s*(from|to|subject|sent|cc):").containsMatchIn(it) }
        if ((heading != null && OTHER_PAPER.containsMatchIn(heading)) || mailHeader || near.any { OTHER_PAPER.containsMatchIn(it.substringBefore(":", "")) }) {
            val msg = "I couldn't find the bill's own date in your documents."
            return AnswerRecord(Outcome.MISSING, msg, msg, checks = a.checks + app.smartconvo.engine.AnswerCheck("type", false, "blocked: date from another paper"))
        }
        return null
    }

    private fun lookAlikes(q: String, a: AnswerRecord, idx: LibraryIndex): AnswerRecord? {
        val cite = a.citations.singleOrNull() ?: return null
        val asked = Text.contentTokens(q).filter { it !in INTENT_WORDS && it !in LOOK_ALIKE_IGNORE }.map { Text.stem(it) }.distinct()
        if (asked.size < 2) return null
        fun covers(sentence: String): Set<String> { val t = Text.tokens(sentence).map { Text.stem(it) }.toSet(); return asked.filter { it in t }.toSet() }
        val mine = covers(cite.spanText)
        if (mine.size < asked.size) return null
        val others = idx.docs.flatMap { d -> d.blocks.flatMap { b -> Text.sentences(b.text).map { r -> Triple(d, b, b.text.substring(r.first, r.last + 1).trim()) } } }
            .filter { (_, b, sen) -> b.kind != app.smartconvo.engine.BlockKind.HEADING && covers(sen) == mine }
            .distinctBy { it.third }
        if (others.size !in 2..5 || others.none { it.third == cite.spanText.trim() || cite.spanText.contains(it.third) || it.third.contains(cite.spanText.trim()) }) return null
        // A label that says exactly what was asked ("Pass Fee: Rs. 750") or a definition ("X means …") is the answer.
        val label = cite.spanText.substringBefore(':', "").let { l -> Text.contentTokens(l).map { Text.stem(it) }.toSet() }
        if (label.isNotEmpty() && label == asked.toSet()) return null
        if (DEFINITION_Q.containsMatchIn(q) && DEFINES.containsMatchIn(cite.spanText)) return null
        if (CONDITION_Q.containsMatchIn(q)) return null // "when does it not apply" reads conditions, not a directory
        // Look-alikes are parallel lines (a directory, a list of policies): the same shape with different names.
        val shapes = others.map { o -> Text.contentTokens(o.third.replace(Regex("[\\d,.:]+"), " ")).map { Text.stem(it) }.toSet() }
        for (i in shapes.indices) for (j in i + 1 until shapes.size) {
            val inter = shapes[i].intersect(shapes[j]).size.toDouble(); val union = shapes[i].union(shapes[j]).size.toDouble()
            if (union == 0.0 || inter / union < 0.3) return null
        }
        val lines = others.map { (d, b, sen) -> "• $sen (${d.name}${b.locator.page?.let { ", page $it" } ?: ""})" }
        val text = "I found ${others.size} that match. Which one do you mean?\n" + lines.joinToString("\n")
        val cites = others.map { (d, b, sen) -> val i = b.text.indexOf(sen).coerceAtLeast(0); Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, i, i + sen.length, b.text) }
        return AnswerRecord(Outcome.CLARIFICATION, text, text, citations = cites, options = others.map { it.third.take(60) })
    }

    private fun dateMaths(q: String, a: AnswerRecord): AnswerRecord? {
        val c = a.citations.singleOrNull() ?: return null
        val span = c.spanText
        val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)
        HOW_LONG_UNTIL.find(q)?.let { m ->
            val d = app.smartconvo.engine.table.Transactions.parseDate(span) ?: return null
            val now = today()
            if (d.isBefore(now)) {
                val t = "That date has passed: ${d.format(fmt)} (${java.time.temporal.ChronoUnit.DAYS.between(d, now)} days ago)."
                return a.copy(outcome = Outcome.CALCULATED, display = t, speech = t, calculation = listOf("${d.format(fmt)} is before today, ${now.format(fmt)}"))
            }
            val unit = m.groupValues[1].lowercase()
            val n = when { unit.startsWith("month") -> java.time.temporal.ChronoUnit.MONTHS.between(now, d); unit.startsWith("week") -> java.time.temporal.ChronoUnit.WEEKS.between(now, d); else -> java.time.temporal.ChronoUnit.DAYS.between(now, d) }
            val word = unit.trimEnd('s') + if (n == 1L) "" else "s"
            val t = "$n $word, from today (${now.format(fmt)}) to ${d.format(fmt)}."
            return a.copy(outcome = Outcome.CALCULATED, display = t, speech = t, calculation = listOf("${d.format(fmt)} − ${now.format(fmt)} = $n $word"))
        }
        if (END_Q.containsMatchIn(q)) FOR_PERIOD.find(span)?.let { m ->
            val start = app.smartconvo.engine.table.Transactions.parseDate(span.substring(0, m.range.first)) ?: return null
            val n = m.groupValues[1].toLong()
            val end = when { m.groupValues[2].startsWith("month") -> start.plusMonths(n); m.groupValues[2].startsWith("year") -> start.plusYears(n); m.groupValues[2].startsWith("week") -> start.plusWeeks(n); else -> start.plusDays(n) }
            val t = "${end.format(fmt)} (${start.format(fmt)} + $n ${m.groupValues[2]})."
            return a.copy(outcome = Outcome.CALCULATED, display = t, speech = t, calculation = listOf("${start.format(fmt)} + $n ${m.groupValues[2]} = ${end.format(fmt)}"))
        }
        return null
    }

    /** "What are his skills?" → the lines under a SECTION TITLE such as "CORE SKILLS" or "EDUCATION". */
    private fun sectionAnswer(
        c: Ctx,
        asked: List<String> = c.fieldTokens.ifEmpty { Text.contentTokens(c.q).filter { it !in INTENT_WORDS } },
        explain: Boolean = false,
    ): AnswerRecord? {
        if (asked.isEmpty() || asked.size > 3) return null
        val docIds = c.entity?.subjects?.map { it.docId }?.toSet()
        for (doc in c.idx.docs.filter { docIds == null || it.docId in docIds }) {
            val blocks = doc.blocks
            // Only short section names ("Risks", "Pricing", "CORE SKILLS"); a longer slide heading such as
            // "Open in about 28 weeks" is itself an answer sentence, which the reader finds.
            val named = blocks.indices.filter { n -> val b = blocks[n]
                (Text.isSectionTitle(b.text) || (b.kind == app.smartconvo.engine.BlockKind.HEADING && b.text.trim().split(' ').size <= 3)) && Text.tokens(b.text).let { tt ->
                    // Most of what was asked must be in the title: "encash leave" is not the "LEAVE POLICY" section.
                    val specific = asked.filter { it !in GENERIC_SECTION_WORDS }
                    specific.count { t -> Synonyms.expand(t).any { it in tt } } * 2 > specific.size
                }
            }
            // "How long is parental leave?": of "Sick leave" and "Parental leave", the title with more of the question's words.
            val i = named.maxByOrNull { n -> val tt = Text.tokens(blocks[n].text); Text.contentTokens(c.q).count { it in tt } } ?: continue
            // Short headings inside a section (degree lines under EDUCATION, a slide subtitle) belong to it;
            // the section ends at the next SECTION TITLE, a dated entry, or a heading after some body text.
            val body = mutableListOf<app.smartconvo.engine.Block>()
            for (b in blocks.drop(i + 1)) {
                if (Text.isSectionTitle(b.text) || Timeline.isEntryLine(b.text) || body.size >= (if (explain) 12 else 8)) break
                val heading = b.kind == app.smartconvo.engine.BlockKind.HEADING
                if (heading && body.any { it.kind != app.smartconvo.engine.BlockKind.HEADING }) break
                body += b
            }
            if (body.isEmpty()) continue
            state.lastField = null
            val cites = body.map { b -> Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, 0, b.text.length, b.text) }
            return if (explain) Templates.explainSection(blocks[i].text.trim(), cites) else Templates.section(blocks[i].text.trim(), cites)
        }
        return null
    }


    /** The lexical reader over the keyword shortlist. */
    private fun readProse(c: Ctx, asked: List<String>, keyword: List<Pair<Passage, Double>>, restrict: (Passage) -> Boolean): ReaderSpan? =
        readPreferring(c.q, asked, keyword.map { it.first }, c.idx)

    private fun Citation.trimmed(): Citation {
        var a = start; var b = end
        while (a < b && blockText[a].isWhitespace()) a++
        while (b > a && blockText[b - 1].isWhitespace()) b--
        return copy(start = a, end = b)
    }

    /**
     * A readable name for what was asked, used in "I couldn't find …". Only names the library actually uses
     * (field labels, headings) or known synonyms qualify: leftover words such as "asked", "2020" or "anything"
     * must never become a fake field name.
     */
    private fun describeField(tokens: List<String>, r: Resolution?): String? {
        val t = if (r == null) tokens else tokens.filter { tok -> r.candidates.none { e -> e.subjects.any { tok in it.aliases } } }.filter { it !in INTENT_WORDS }
        if (t.isEmpty()) return null
        Synonyms.canonicalFor(t)?.let { return it }
        val idx = currentIdx ?: library.index
        val vocabulary = idx.fields.flatMap { it.labelTokens }.toSet()
        val label = idx.fields.firstOrNull { f -> f.labelTokens.isNotEmpty() && t.all { it in f.labelTokens } }
        return when {
            label != null && t.size <= 3 -> Templates.labelPhrase(label.label)
            t.size <= 2 && t.all { it in vocabulary && !it.any(Char::isDigit) } -> t.joinToString(" ")
            else -> null
        }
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
        return Templates.prose(ReaderSpan(cit.copy(start = sentence.first, end = sentence.last + 1), 1.0), c.q)
    }

    private fun confusableVariants(raw: String): List<String> {
        val swaps = mapOf('O' to '0', '0' to 'O', 'I' to '1', '1' to 'I', 'l' to '1', 'S' to '5', '5' to 'S', 'B' to '8', '8' to 'B')
        return raw.indices.mapNotNull { i -> swaps[raw[i]]?.let { raw.substring(0, i) + it + raw.substring(i + 1) } }
    }

    // ---------------------------------------------------------------- dated entries (résumés, histories)

    /** Dated entries in the documents of [entity] (or the whole library), newest first. */
    private fun timelineScope(entity: Entity?, idx: LibraryIndex): List<TimelineEntry> {
        val docs = entity?.subjects?.map { it.docId }?.toSet()
        val now = YearMonth.from(today())
        // On a résumé only the jobs make the work history: study periods and dated certificates are left out.
        val resumes = idx.docs.associate { d -> d.docId to app.smartconvo.engine.structure.Resume.of(d).takeIf { it.isResume() } }
        return idx.timeline.filter { docs == null || it.citation.docId in docs }
            .filter { e ->
                val r = resumes[e.citation.docId] ?: return@filter true
                if (r.jobs.isNotEmpty()) r.jobs.any { it.block.ordinal == e.citation.blockOrdinal }
                else r.education.none { it.block.ordinal == e.citation.blockOrdinal }
            }
            .sortedWith(compareByDescending<TimelineEntry> { it.endOr(now) }.thenByDescending { it.start })
    }

    private fun timeline(c: Ctx): AnswerRecord? {
        val entries = timelineScope(c.entity, c.idx)
        if (entries.isEmpty()) return null
        val q = c.q
        val now = YearMonth.from(today())
        followEntry(c, entries)?.let { return it }
        val years = YEAR.findAll(q).map { it.value.toInt() }.toList()
        val workish = WORK.containsMatchIn(q)
        val current = CURRENT.containsMatchIn(q)
        val whenQ = WHEN.containsMatchIn(q)
        val howLong = HOW_LONG.containsMatchIn(q)
        val yearTokens = years.map { it.toString() }.toSet()
        val subjectWords = c.entity?.subjects?.flatMap { it.aliases }?.toSet() ?: emptySet()
        val topic = Text.contentTokens(q).filter { it !in TIMELINE_WORDS && it !in yearTokens && it !in subjectWords && it !in INTENT_WORDS }
        if (!workish && years.isEmpty() && !current && !(whenQ && topic.isNotEmpty())) return null
        // A labeled field such as "Designation: Engineer" answers "what is his role" better than a dated entry.
        if (years.isEmpty() && topic.isEmpty() && bestFields(c.idx, c.entity, c.fieldTokens).isNotEmpty()) return null

        val scored = entries.map { e -> e to topic.count { t -> t in e.titleTokens } }
        val bestScore = scored.maxOf { it.second }
        val matched = if (topic.isNotEmpty() && bestScore > 0) scored.filter { it.second == bestScore }.map { it.first } else emptyList()
        state.lastQuestion = q
        state.lastField = null

        if (years.isNotEmpty()) {
            val pool = matched.ifEmpty { entries }
            val y = years.first()
            // "From 2019 to 2023": the entry covering every year asked, when one does.
            val covering = pool.filter { e -> years.all { e.covers(it, now) } }.ifEmpty { pool.filter { it.covers(y, now) } }
            if (covering.isEmpty()) return Templates.noEntryForYear(c.alias, y, entries, now)
            return Templates.timelineForYear(c.alias, y, covering)
        }
        if (topic.isNotEmpty()) {
            if (matched.size == 1) state.lastEntry = matched.single()
            if (matched.isNotEmpty()) {
                return if (howLong) Templates.timelineDuration(c.alias, matched.first(), now) else Templates.timelineDates(c.alias, matched)
            }
            // Asked about an employer/role that no dated entry names: say so instead of quoting an unrelated line.
            if (workish || (whenQ && c.entity != null)) {
                val name = topic.joinToString(" ") { t -> originalCase(q, t) }
                return Templates.noEntryFor(c.alias, name, entries)
            }
            return null
        }
        if (current || (!PAST.containsMatchIn(q) && ROLE.containsMatchIn(q))) {
            val e = entries.firstOrNull { it.ongoing } ?: entries.first()
            state.lastEntry = e
            return Templates.currentEntry(c.alias, e, entries.any { it.ongoing })
        }
        return Templates.timelineList(c.alias, entries.take(MAX_LISTED), entries.size, null)
    }

    /**
     * Follow-ups about the dated entry just discussed: "and before that?" / "after that?" step through the
     * history; "what does that organization do?" reads the line that describes it; "when did he start
     * (there)?" gives its start.
     */
    private fun followEntry(c: Ctx, entries: List<TimelineEntry>): AnswerRecord? {
        val last = state.lastEntry ?: return null
        val i = entries.indexOfFirst { it.title == last.title && it.start == last.start }
        if (i < 0) return null
        val q = c.q
        val step = when {
            BEFORE_THAT.containsMatchIn(q) -> i + 1 // entries are newest first
            AFTER_THAT.containsMatchIn(q) -> i - 1
            else -> null
        }
        if (step != null) {
            val e = entries.getOrNull(step) ?: return Templates.noEarlierEntry(c.alias, step > i)
            state.lastEntry = e
            return Templates.timelineDates(c.alias, listOf(e))
        }
        if (DESCRIBE_ORG.containsMatchIn(q)) {
            val doc = c.idx.docById[last.citation.docId] ?: return null
            val block = doc.blocks.getOrNull(last.citation.blockOrdinal) ?: return null
            val after = block.text.substring(last.citation.end.coerceAtMost(block.text.length)).trimStart(' ', ']', ')', '\n')
            val line = after.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("•") }
                ?: doc.blocks.getOrNull(last.citation.blockOrdinal + 1)?.text?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
                ?: return null
            val sentence = line.split(Regex("(?<=[.!?])\\s")).first().trim().trimEnd('.')
            val org = last.title.substringAfterLast('|').trim().ifEmpty { last.title }
            return Templates.entryDescription(org, sentence, last.citation)
        }
        if (WHEN_START.containsMatchIn(q) && !CURRENT.containsMatchIn(q) && Text.contentTokens(q).none { t -> entries.any { e -> e !== last && t in e.titleTokens } }) {
            return Templates.timelineDates(c.alias, listOf(last))
        }
        return null
    }

    /** Documents a question about "it" / "this" refers to: the entity's, else the last answer's, else the newest import. */
    private fun docsInFocus(c: Ctx): List<DocumentRevision> {
        // "Explain this invoice", "what is the leave policy about?": a document whose name or title the question uses.
        val asked = Text.contentTokens(c.q).filter { it.length > 2 && it !in FILE_WORDS }.toSet()
        c.idx.docs.filter { d -> (Text.tokens(d.name) + Text.tokens(DocumentQuestions.title(d))).any { it in asked } }
            .takeIf { it.size == 1 }?.let { return it }
        c.entity?.let { e -> return e.subjects.map { it.docId }.distinct().mapNotNull { c.idx.docById[it] } }
        state.turns.reversed().firstNotNullOfOrNull { (_, a) -> a.citations.firstOrNull()?.docId?.let { c.idx.docById[it] } }?.let { return listOf(it) }
        return listOfNotNull(c.idx.docs.maxByOrNull { it.importedAtMillis })
    }

    /** "Tell me about Arvind": the document's own summary paragraph plus the current or latest dated entry. */
    private fun summary(c: Ctx): AnswerRecord? {
        val subjectWords = c.entity?.subjects?.flatMap { it.aliases }?.toSet() ?: emptySet()
        val rest = Text.contentTokens(c.q).filter { it !in subjectWords && it !in ABOUT_WORDS }
        if (rest.isNotEmpty()) return null
        if (c.entity == null || c.fromContext) return documentAnswer(c, DocQuestion.OVERVIEW)
        // "Who is the founder" names a section, not the document's subject: let the reader find the sentence.
        if (!isMainSubject(c.entity, c.idx)) return null
        val docs = docsInFocus(c)
        val span = docs.firstNotNullOfOrNull { DocumentQuestions.overviewSpan(it) } ?: return null
        val entries = timelineScope(c.entity, c.idx)
        val latest = entries.firstOrNull { it.ongoing } ?: entries.firstOrNull()
        state.lastQuestion = c.q
        state.lastField = null
        return Templates.summary(c.alias, span, latest)
    }

    private fun documentAnswer(c: Ctx, kind: DocQuestion): AnswerRecord? {
        val doc = docsInFocus(c).firstOrNull() ?: return null
        val title = DocumentQuestions.title(doc)
        state.lastQuestion = c.q
        state.lastField = null
        return when (kind) {
            DocQuestion.OVERVIEW -> {
                // A résumé, bill or statement: the digest built from its records (each fact checked against its source).
                val digest = app.smartconvo.engine.structure.DocMap.digest(doc, corrections, YearMonth.from(today()))
                if (digest.summary != null) {
                    val text = digest.summary + digest.warnings.joinToString("") { " Note: $it" }
                    return AnswerRecord(Outcome.ANSWERED, text, text, citations = digest.citations.ifEmpty { listOfNotNull(doc.blocks.firstOrNull()?.let { b -> Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, 0, b.text.length, b.text) }) })
                }
                // A form-like document (an invoice) has no summary sentence: its labeled fields say what it is.
                val span = DocumentQuestions.overviewSpan(doc)
                    ?: return c.idx.fields.filter { it.citation.docId == doc.docId }.take(6).takeIf { it.isNotEmpty() }?.let { Templates.docFields(title, it) }
                    ?: Templates.docSaysNothing("what it is about", doc)
                val entries = timelineScope(null, c.idx).filter { it.citation.docId == doc.docId }
                val latest = entries.firstOrNull { it.ongoing } ?: entries.firstOrNull()
                val extra = DocumentQuestions.purposeSpan(doc, sentences = 1)?.takeIf { it.spanText != span.spanText }
                Templates.docOverview(title, span, extra, latest)
            }
            DocQuestion.PURPOSE -> DocumentQuestions.purposeSpan(doc)?.let { Templates.docPurpose(title, it) }
                ?: DocumentQuestions.overviewSpan(doc)?.let { Templates.docPurpose(title, it) }
                ?: Templates.docSaysNothing("what it does", doc)
            DocQuestion.AUDIENCE -> DocumentQuestions.audience(doc, c.idx)?.let { (who, cite) -> Templates.docAudience(title, who, cite) }
                ?: Templates.docSaysNothing("who it is for", doc)
            DocQuestion.LOCATION -> DocumentQuestions.location(doc, c.idx)?.let { (place, cite) -> Templates.docLocation(title, place, cite) }
                ?: Templates.docSaysNothing("where it is", doc)
            DocQuestion.FREE -> when (val p = DocumentQuestions.price(doc)) {
                is DocumentQuestions.Price.SaysFree -> Templates.prose(ReaderSpan(p.cite, 1.0), c.q)
                is DocumentQuestions.Price.PricingSection -> Templates.notFree(title, p.cite, section = true)
                is DocumentQuestions.Price.MentionsPrice -> Templates.notFree(title, p.cite, section = false)
                null -> Templates.docSaysNothing("whether it is free", doc)
            }
        }
    }

    /**
     * "Explain the pricing in simple words": the section point by point. "Explain this invoice": the document
     * as a whole. Anything else is answered like a question about the topic.
     */
    private fun explain(c: Ctx, topicText: String): AnswerRecord? {
        val topic = Text.contentTokens(topicText).filter { it !in FILE_WORDS }
        val namesDoc = topic.isNotEmpty() && c.idx.docs.any { d -> (Text.tokens(d.name) + Text.tokens(DocumentQuestions.title(d))).toSet().containsAll(topic) }
        if (topic.isEmpty() || namesDoc) return documentAnswer(c, DocQuestion.OVERVIEW)
        state.lastQuestion = c.q
        return sectionAnswer(c, topic, explain = true) ?: fieldOrProse(c.copy(q = topicText, fieldTokens = topic))
    }

    /** "Is it true that he worked at Google until 2023?" — yes, no, or not mentioned, with the evidence. */
    private fun verify(c: Ctx, statement: String): AnswerRecord {
        state.lastQuestion = c.q
        state.lastField = null
        val subjectWords = c.entity?.subjects?.flatMap { it.aliases }?.toSet() ?: emptySet()
        val entries = timelineScope(c.entity, c.idx)
        if (entries.isNotEmpty() && Claims.WORKED.containsMatchIn(statement)) {
            val topic = Text.contentTokens(statement).filter { it !in TIMELINE_WORDS && it !in subjectWords && it !in INTENT_WORDS && !it.any(Char::isDigit) }
            val scored = entries.map { e -> e to topic.count { it in e.titleTokens } }
            val best = scored.maxOf { it.second }
            if (best == 0) return Templates.notInTimeline(c.alias, topic.joinToString(" ") { originalCase(statement, it) }, entries)
            val e = scored.first { it.second == best }.first
            val y = YEAR.find(statement)?.value?.toInt()
            val holds = when {
                y == null -> !CURRENT.containsMatchIn(statement) || e.ongoing
                UNTIL.containsMatchIn(statement) -> e.end?.year == y
                SINCE.containsMatchIn(statement) -> e.start.year == y
                else -> e.covers(y, YearMonth.from(today()))
            }
            return Templates.timelineVerdict(c.alias, holds, e)
        }
        val topic = Claims.topic(statement, subjectWords)
        val docs = c.entity?.subjects?.map { it.docId }?.toSet()
        val passages = c.idx.search((topic.flatMap { Synonyms.expand(it) } + topic).distinct(), 20) { p -> docs == null || p.doc.docId in docs }
        return Templates.verdict(Claims.check(statement, topic, passages.map { it.first }))
    }

    private fun stripMeta(q: String): String = META.find(q)?.groupValues?.get(2)?.trim() ?: q

    // ---------------------------------------------------------------- calculations

    /**
     * Ranking picks candidates; identity and agreement decide whether they may be used (friends beta).
     * Several subjects → ask which; different values → show the disagreement; inputs from different
     * records → no calculation.
     */
    private fun ambiguity(c: Ctx, fields: List<Field>, calculation: Boolean = false): AnswerRecord? {
        if (fields.size < 2) return null
        val subjects = fields.mapNotNull { c.idx.subject(it.subjectKey) }.distinctBy { it.key }
        if (subjects.size > 1 && fields.all { it.subjectKey != null }) {
            val options = subjects.map { Entity(it.name, listOf(it)) }
            state.pending = Pending(c.q, options)
            return Templates.whichEntity(options, fields.first().label, labels(options))
        }
        val distinct = fields.distinctBy { it.value }
        if (distinct.size > 1) return Templates.conflicting(distinct).also { state.lastField = null }
        if (calculation && fields.any { !it.sameRecord(fields.first()) }) {
            return Templates.needRecord()
        }
        return null
    }

    /** "1. Ravi · staff.txt" when names repeat, else just the names. */
    private fun labels(options: List<Entity>): List<String> = options.mapIndexed { i, e ->
        if (options.count { Text.normalize(it.name).trim() == Text.normalize(e.name).trim() } == 1) e.name
        else "${i + 1}. ${e.name} · ${e.subjects.first().let { s -> library.find(s.docId)?.name ?: s.docId }}"
    }

    /** The named person or product has records in several sources with different values: ask which one. */
    private fun sameNameRecords(c: Ctx, fields: List<Field>): AnswerRecord? {
        val e = c.entity ?: return null
        if (e.subjects.size < 2 || fields.distinctBy { it.value }.size < 2) return null
        val owners = fields.mapNotNull { f -> e.subjects.firstOrNull { it.key == f.subjectKey } }.distinctBy { it.key }
        if (owners.size < 2 || owners.map { it.docId }.distinct().size < 2) return null
        val options = owners.map { Entity(it.name, listOf(it)) }
        state.pending = Pending(c.q, options)
        return Templates.whichEntity(options, fields.first().label, labels(options))
    }

    private fun age(c: Ctx, tenure: Boolean): AnswerRecord {
        if (c.entity == null) return Templates.needSubject(if (tenure) "length of service" else "age")
        val words = if (tenure) Synonyms.expand("joining") + setOf("joining", "join", "joined", "hire", "start") else setOf("birth", "dob", "born", "birthdate")
        val candidates = c.idx.fields.filter { it.subjectKey in c.entity.keys && it.labelTokens.any { t -> t in words } && Dates.find(it.value) != null }
        ambiguity(c, candidates, true)?.let { return it }
        val f = candidates.firstOrNull() ?: return Templates.missing(c.alias, if (tenure) "joining date" else "date of birth", c.entity.subjects.mapNotNull { c.idx.docById[it.docId] }.distinct())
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

    /**
     * The one amount a calculation works on. The last answer's amount is reused only for "that / this / it"
     * with no other field named ("50% of that salary" needs a salary). Several or conflicting amounts,
     * dates, IDs and negative values are not used.
     */
    private fun quantityCalculation(c: Ctx, purpose: String, calculate: (Field, Quantity) -> AnswerRecord): AnswerRecord {
        val fields = bestFields(c.idx, c.entity, c.fieldTokens).map { it.first }
        ambiguity(c, fields, true)?.let { return it }
        val f = fields.firstOrNull() ?: state.lastField?.takeIf {
            REUSE_AMOUNT.containsMatchIn(c.q) && c.fieldTokens.none { t -> t.any(Char::isLetter) && t !in REUSE_WORDS } &&
                (c.entity == null || it.subjectKey in c.entity.keys)
        } ?: return Templates.needOperand(purpose)
        val qty = Numbers.quantities(f.value).singleOrNull() ?: Numbers.firstQuantity(f.value)?.takeIf { Numbers.quantities(f.value).isEmpty() }
        if (qty == null || Dates.find(f.value) != null || f.value.trimStart().startsWith("-") || ID_LABEL.containsMatchIn(f.label)) {
            return Templates.cannotCalculate("I couldn't verify a single amount for ${f.label.lowercase()}.", f)
        }
        val period = Numbers.periodOf(f.value) ?: Numbers.periodOf(f.label)
        return calculate(f, qty.copy(period = period))
    }

    /** The amount a per-period question is about, to tell a lookup from a conversion (no checks, no answer). */
    private fun sourceQuantity(c: Ctx): Pair<Field, Quantity>? {
        val f = bestFields(c.idx, c.entity, c.fieldTokens).firstOrNull()?.first ?: state.lastField ?: return null
        val qty = Numbers.firstQuantity(f.value) ?: return null
        val period = Numbers.periodOf(f.value) ?: Numbers.periodOf(f.label)
        return f to qty.copy(period = period)
    }

    private fun perPeriod(c: Ctx, target: String) = quantityCalculation(c, "the amount to average") { f, qty ->
        val from = qty.period ?: return@quantityCalculation Templates.cannotCalculate(
            "It gives ${f.value} for ${f.label.lowercase()} but doesn't say what period it covers.", f,
        )
        val factor = PERIOD_FACTORS[from to target]
            ?: return@quantityCalculation Templates.cannotCalculate("I can't convert a per-$from amount into a per-$target average without a stated rule.", f)
        val (result, rounded) = if (factor.second) Numbers.divide(qty.amount, factor.first) else qty.amount.multiply(factor.first) to false
        state.lastField = f
        val unitShown = qty.unit
        Templates.perPeriod(c.alias ?: c.idx.subject(f.subjectKey)?.name, f, qty, result, unitShown, target, factor, rounded)
    }

    private fun percentOf(c: Ctx, pct: BigDecimal) = quantityCalculation(c, "the amount to take a percentage of") { f, qty ->
        val result = qty.amount.multiply(pct).divide(BigDecimal(100))
        state.lastField = f
        Templates.percent(pct, f, qty, result)
    }

    /**
     * When something ends. A stated end date wins over arithmetic. A start date is used only from the same
     * record as the term: never another product's receipt or another file (friends beta, fridge/laptop case).
     */
    private fun expiry(c: Ctx): AnswerRecord? {
        val pool = c.idx.fields.filter { c.entity == null || it.subjectKey in c.entity.keys }
        val candidates = bestFields(c.idx, c.entity, c.fieldTokens).map { it.first }
            .ifEmpty { pool.filter { f -> f.labelTokens.any { it in EXPIRY_LABELS } } }
        val stated = pool.filter { field ->
            END_DATE_LABEL.matches(field.label.trim()) && Dates.find(field.value) != null &&
                (field in candidates || candidates.isEmpty() || candidates.all { field.sameRecord(it) })
        }
        if (stated.isNotEmpty()) {
            ambiguity(c, stated)?.let { return it }
            val date = stated.first()
            val record = pool.filter { date.sameRecord(it) }
            if (record.groupBy { Text.normalize(it.label) }.any { it.value.size > 1 }) {
                return Templates.unverifiedRecord()
            }
            return Templates.fact(c.alias, c.pronoun, date)
        }
        val terms = candidates.filter { Dates.find(it.value) == null }
        if (terms.size > 1) ambiguity(c, terms, true)?.let { return it }
        val f = candidates.firstOrNull() ?: return null
        Dates.find(f.value)?.let { return null } // a stated date is a plain fact
        val m = DURATION_FROM.matchEntire(f.value.trim())
        if (m == null) {
            val q = Numbers.firstQuantity(f.value)
            if (q?.unit in setOf("days", "weeks", "months", "years")) return Templates.cannotCalculate(
                "The ${f.label.lowercase()} is ${f.value}, but the documents don't say when it starts, so I can't work out the end date.", f,
            )
            return null
        }
        val amount = m.groupValues[1].toLongOrNull() ?: return Templates.needOperand("the duration")
        val unit = Numbers.normalizeUnit(m.groupValues[2])!!
        val anchorWord = Text.stem(Text.normalize(m.groupValues[3]))
        val anchors = c.idx.fields.filter { a ->
            f.sameRecord(a) && anchorWord in a.labelTokens &&
                a.labelTokens.all { it == anchorWord || it == "date" } && Dates.find(a.value) != null
        }
        ambiguity(c, anchors, true)?.let { return it }
        val unmatched = "${f.label}: ${f.value}. I couldn't verify a matching ${m.groupValues[3].lowercase()} date."
        val anchor = anchors.firstOrNull() ?: return Templates.cannotCalculate(unmatched, f)
        // No subject alone proves nothing: an unnamed card counts only when the source holds just these two lines.
        val doc = c.idx.docById.getValue(f.citation.docId)
        val recordFields = pool.filter { f.sameRecord(it) }
        val repeatedLabels = recordFields.groupBy { Text.normalize(it.label) }.any { it.value.size > 1 }
        val anonymousPair = recordFields.size == 2 && doc.blocks.sumOf { b -> b.text.lines().count { it.isNotBlank() } } == 2
        if (repeatedLabels || (f.subjectKey == null && !anonymousPair)) return Templates.cannotCalculate(unmatched, f)
        val start = when (val d = Dates.find(anchor.value)) {
            is ParsedDate.Exact -> d.date
            is ParsedDate.Ambiguous -> return Templates.ambiguousDate(anchor, d)
            null -> return null
        }
        val end = runCatching { Dates.add(start, amount, unit) }.getOrNull()
            ?: return Templates.cannotCalculate("The duration is outside the supported date range.", f)
        state.lastField = f
        return Templates.expiry(f, anchor, start, end, amount, unit)
    }

    private fun rangeCheck(c: Ctx, qty: Quantity): AnswerRecord {
        val words = c.fieldTokens.filter { !it.all(Char::isDigit) && it.length > 1 && it != qty.unit?.lowercase() }
        val restrict: (Passage) -> Boolean = if (c.entity != null) { p -> p.subjectKey in c.entity.keys } else { _ -> true }
        fun rangesIn(filter: (Passage) -> Boolean) = c.idx.passages.filter(filter).mapNotNull { p ->
            val r = Numbers.ranges(p.block.text).filter { it.unit == qty.unit }
            if (r.isEmpty()) null else p to r
        }
        // "it" may still point at an earlier subject (a person); a limit can live elsewhere in the library.
        val withRanges = rangesIn(restrict).ifEmpty { if (c.fromContext) rangesIn { true } else emptyList() }
        if (withRanges.isEmpty()) return Templates.missing(c.alias, describeField(words, null) ?: "limit in ${qty.unit}", c.idx.docs)
        val expanded = words.flatMap { Synonyms.expand(it) }.toSet()
        val ranked = withRanges.map { (p, r) -> Triple(p, r, p.tokens.count { it in expanded }) }.sortedByDescending { it.third }
        val top = ranked.filter { it.third == ranked.first().third }
        // Every range in the best passages counts: "operating 5–45 °C and storage 1–55 °C" is two answers.
        val ranges = top.flatMap { (p, list, _) -> list.map { p to it } }.distinctBy { (p, r) -> Triple(p.doc.docId, p.block.ordinal, r.raw) }
        val distinct = ranges.distinctBy { it.second.raw }
        if (distinct.size > 1) return Templates.conflictingRanges(distinct.map { (p, r) -> cite(p, r.raw) })
        val (p, range) = ranges.first()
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

    private fun nameCase(name: String, aliasNorm: String): String? =
        Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'’.-]*").findAll(name).map { it.value }.firstOrNull { Text.stem(Text.normalize(it)) == aliasNorm }
            ?.takeIf { w -> !(w.length > 3 && w.all { !it.isLetter() || it.isUpperCase() }) }

    private fun originalCase(q: String, aliasNorm: String): String {
        val m = Regex("\\b" + Regex.escape(aliasNorm) + "\\w*", RegexOption.IGNORE_CASE).find(q) ?: return aliasNorm
        return m.value.replaceFirstChar { it.uppercase() }
    }

    private object AskKinds {
        val ASK_AMOUNT = Regex("\\b(how much|how many|worth|weight(?:age)?|percent(?:age)?|what share|cost|price|fee|amount)\\b")
        val AMOUNTISH = Regex("\\d\\s*%|[₹$€£]\\s*\\d|\\b\\d[\\d,.]*\\s*(?:points?|marks?|rs\\.?|inr|usd|dollars?|rupees?)\\b", RegexOption.IGNORE_CASE)
        val DATEISH = Regex("\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d|\\b\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}\\b|\\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b|\\b\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)\\b", RegexOption.IGNORE_CASE)
        val STAT = setOf("mean", "median", "mode", "average", "variance", "minimum", "maximum")
        val ASK_TOOL = Regex("\\b(?:what|which)\\s+(?:tools?|software|library|libraries|framework|language|platform|technology|app)\\b")
        val PLACEISH = Regex("\\b(?:room|building|hall|floor|road|street|campus|centre|center|office|nagar|city|avenue|block)\\b", RegexOption.IGNORE_CASE)
    }

    companion object {
        private const val SOURCE_CHANGED = "This source changed. Please select it again."
        /** Readers whose "not found" is final. */
        private val LOOSE = setOf("field-or-prose", "table", "structure")
        private val DECLINES = setOf("invoice", "medical", "percent", "per-period", "age", "range")
        private val CHECKED_ROUTES = setOf("invoice", "paper", "expiry", "percent", "per-period", "age", "tenure", "range", "medical")
        private val REUSE_AMOUNT = Regex("\\b(that|this|it)\\b", RegexOption.IGNORE_CASE)
        private val REUSE_WORDS = setOf("that", "this", "it", "amount", "figure", "number", "value")
        private val ID_LABEL = Regex("(?i)\\b(id|serial|code|sku|account|number)\\b")
        private val END_DATE_LABEL = Regex(
            """(?:(?:warranty|guarantee|coverage) )?(?:(?:expiry|expiration|end)(?: date)?|expires|valid until)""",
            RegexOption.IGNORE_CASE,
        )
        /** Most names a "which one?" question offers. */
        const val MAX_CHOICES = 3

        private val BLANK_FORM_WORDS = Regex("(?:date(?: signed)?|signature|sign(?:ed)?(?: here)?|name|initials|n/?a|none|nil|tbd|-+|_+|x|q|e-?doc(?: signer)?(?: - [sd])?)")

        private const val MAX_LISTED = 8
        private val GENERIC_SECTION_WORDS = setOf("core", "key", "main", "other", "personal", "professional")
        private val NUMBER_WORDS = Regex("\\b(one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|twenty|thirty|forty|fifty|hundred|thousand|lakh|crore|million|billion|dozen|half|free)\\b", RegexOption.IGNORE_CASE)
        private val TIME_WORDS = Regex("\\b(noon|midnight|morning|evening|today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|january|february|march|april|may|june|july|august|september|october|november|december|weeks?|months?|years?|days?|hours?)\\b", RegexOption.IGNORE_CASE)
        private val POINTS_BACK = Regex("(?i)\\b(their|his|her|they|them|he|she|those)\\b")
        private val CONDITION_Q = Regex("(?i)\\b(not|never|except|unless|doesn't|don't|isn't|aren't|without)\\b")
        private val DEFINITION_Q = Regex("(?i)^\\s*(what is|what are|what does .+ mean|define)\\b")
        private val DEFINES = Regex("(?i)\\b(means|is defined as|refers to|is called|is the process)\\b")
        private val HOW_LONG_UNTIL = Regex("(?i)^\\s*how many (days|weeks|months)\\b.*\\b(until|till|before|left|to go|remain)")
        private val END_Q = Regex("(?i)\\b(end|ends|expire|expires|finish|over|valid till|valid until)\\b")
        private val FOR_PERIOD = Regex("(?i)\\bfor (\\d{1,3}) (months?|years?|weeks?|days?)\\b")
        private val LOOK_ALIKE_IGNORE = setOf("what", "which", "who", "when", "where", "how", "much", "many", "does", "did", "the", "is", "are", "my", "me", "do")
        private val LIST_Q = Regex("^(?i)(what|how much|when|who)\\s+(is|are|was|were)\\s+(?:the\\s+|his\\s+|her\\s+|my\\s+)?(.+?(?:,|\\band\\b).+?)\\??$")
        private val TWO_PART = Regex("^((?:how|what|when|where|who|which)\\b.+?)\\s+and\\s+(how|what|when|where|who|which)\\b(.+)$", RegexOption.IGNORE_CASE)
        private val WHEN_ASKED = Regex("\\b(when|what time|what date|how soon|which (day|month|year))\\b", RegexOption.IGNORE_CASE)
        private val FIGURE = Regex("(?:₹|\\$|€|£|Rs\\.?|INR)\\s?\\d|\\d")
        private val TIME_EXPR = Regex("\\b\\d+\\s*(?:weeks?|months?|days?|years?|hours?|hrs?|am|pm)\\b|\\b(?:19|20)\\d{2}\\b|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d", RegexOption.IGNORE_CASE)
        private val PRICE_ASKED = Regex("^(?:and |so )?how much (?:is|are|does|do|will)\\b|\\b(price|cost|costs|fee|fees|charge|rent)\\b", RegexOption.IGNORE_CASE)
        private val CURRENCY = Regex("₹|\\$|€|£|\\bRs\\.?|\\bINR\\b")
        private val AMOUNT = Regex("\\b(how much|how many|how big|how large|price|prices|cost|costs|fee|fees|rent|charge|charges|amount|budget|salary|revenue)\\b", RegexOption.IGNORE_CASE)
        private val META = Regex("^(?:no[,.]?\\s+)?(i asked|i was asking|i am asking|i'm asking|my question was|i said|i wanted to know|i want to know)\\b[\\s,:]*(.*?)[?.!]*$", RegexOption.IGNORE_CASE)
        private val TYPE_WORDS = linkedMapOf(
            Regex("\\b(r[eé]sum[eé]s?|cv|biodata)\\b") to app.smartconvo.engine.structure.DocMap.Type.RESUME,
            Regex("\\b(invoices?|bills?|receipts?|quotation)\\b") to app.smartconvo.engine.structure.DocMap.Type.INVOICE,
            Regex("\\b(statements?|passbook)\\b") to app.smartconvo.engine.structure.DocMap.Type.STATEMENT,
            Regex("\\b(letter)\\b") to app.smartconvo.engine.structure.DocMap.Type.LETTER,
        )
        private val CONTACT_ASKED = Regex("(?i)\\b(e-?mail|mail|phone|mobile|number|contact|reach|call|linkedin|github|profile|website|address|details)\\b")
        private val DATES_CHALLENGE = Regex("^(?:but\\s+|so\\s+)?(?:there (?:are|is) no|no|where are the|what about the|are there no|any|without|missing)\\s+(?:the\\s+)?(dates?|years?|timeline)\\b", RegexOption.IGNORE_CASE)
        private val ABOUT = Regex("^(?:(?:can|could|would) you\\s+)?(tell me (?:about|more about|something about|anything about|everything about)|who is|who's|describe|summari[sz]e|give me (?:a |an )?(?:summary|overview|profile) of|(?:a )?(?:summary|overview|profile) of|about)\\b", RegexOption.IGNORE_CASE)
        private val ABOUT_WORDS = setOf("tell", "more", "anything", "something", "everything", "document", "doc", "file", "deck", "pdf", "know", "can", "you", "describe", "summary", "summarize", "summarise", "overview", "profile", "background", "bio", "person", "quick", "short", "brief", "briefly")
        private val YEAR = Regex("(?<![\\p{L}\\p{N}])(19[5-9]\\d|20\\d{2})(?![\\p{L}\\p{N}])")
        private val WORK = Regex("\\b(work\\w*|job\\w*|employ\\w*|compan(y|ies)|organi[sz]ations?|firms?|role|roles|position|designation|career|experience|intern\\w*|doing|occupation|profession)\\b", RegexOption.IGNORE_CASE)
        private val ROLE = Regex("\\b(role|position|designation|job( title)?|title|doing|occupation|profession|working|work|employer|company)\\b", RegexOption.IGNORE_CASE)
        private val PAST = Regex("\\b(did|was|were|worked|previous(ly)?|before|history|all|list|every|past|earlier|former)\\b", RegexOption.IGNORE_CASE)
        private val INCLUDED_FOLLOW = Regex("^(?:and\\s+)?(?:what (?:do|does|would) (?:you|i|we|one|it) get with (?:it|that|this|them)|what(?: is|'s| all)? (?:included|includes|comes with (?:it|that|this))|what does (?:it|that|this) (?:include|come with)|does it include anything)\\b", RegexOption.IGNORE_CASE)
        private val DOC_PLACE = Regex("\\s+(?:at|in) (?:the|this|that|your)\\s+([\\p{L}-]+)\\s*([?.!]*)$", RegexOption.IGNORE_CASE)
        private val BEFORE_THAT = Regex("^(?:and\\s+|what about\\s+|ok(?:ay)?,?\\s+)?(?:before that|before this|prior to that|earlier than that|the one before|previous(?:ly)?|before then)\\b", RegexOption.IGNORE_CASE)
        private val AFTER_THAT = Regex("^(?:and\\s+|what about\\s+|ok(?:ay)?,?\\s+)?(?:after that|after this|after then|the one after|next)\\b", RegexOption.IGNORE_CASE)
        private val DESCRIBE_ORG = Regex("\\bwhat (?:does|did|is) (?:that|the|this) (?:organi[sz]ation|company|firm|employer|place|nonprofit|ngo|startup)(?: do| about)?\\b", RegexOption.IGNORE_CASE)
        private val WHEN_START = Regex("\\bwhen did (?:he|she|they|you|i) (?:start|join|begin)\\b", RegexOption.IGNORE_CASE)
        private val CURRENT = Regex("\\b(now|currently|current|present(ly)?|these days|at the moment|right now|today|latest|most recent|recent)\\b", RegexOption.IGNORE_CASE)
        private val WHEN = Regex("\\b(when|what years?|which years?|how long|dates?|since|period|duration|from when)\\b", RegexOption.IGNORE_CASE)
        private val HOW_LONG = Regex("\\b(how long|how many (years|months)|duration)\\b", RegexOption.IGNORE_CASE)
        private val TIMELINE_WORDS: Set<String> = Text.STOPWORDS + setOf(
            "work", "worked", "working", "works", "job", "jobs", "employ", "employed", "employer", "employment", "company", "companie", "compani",
            "organization", "organisation", "firm", "role", "position", "designation", "title", "career", "experience", "intern", "internship",
            "doing", "occupation", "profession", "now", "currently", "current", "present", "presently", "day", "moment", "right", "today",
            "latest", "recent", "most", "date", "year", "month", "long", "since", "period", "duration", "previou", "previously", "before",
            "history", "all", "list", "every", "past", "earlier", "former", "time", "first", "last", "start", "started", "end", "ended",
            "join", "joined", "leave", "left", "still", "ever", "kind", "type", "sort", "do", "doe", "done", "go", "went", "place",
            // The résumé's own person, named by role: "the candidate's current job title" asks about the holder, not a job called "Candidate".
            "candidate", "applicant", "person", "employee", "resume", "cv",
        )
        private val THEY_Q = Regex("(?i)(?:so )?(?:what|which) (?:are|were) (?:they|those|these|them)\\s*\\??|(?:list|name) (?:them|those|these)(?: all)?\\s*\\??")
        private val LIST_ASK = Regex("(?i)^\\s*(?:what|which)\\b.*\\b[a-z]{3,}(?:ies|s)\\b")
        private val EXPLAIN_LAST = Regex(
            "^(?:(?:so|and|ok(?:ay)?|sorry)[, ]+)?(?:what (?:does|do|did) (?:that|this|it) (?:mean|imply|say)|what do you mean|meaning|" +
                "(?:(?:can|could) you |please )?(?:explain|elaborate(?: on)?|clarify|expand on) (?:that|this|it|more|further)(?: (?:in simple words|simply|please))?|" +
                "tell me more|more details?)\\s*[?.!]*$",
            RegexOption.IGNORE_CASE,
        )
        private val EXPLAIN = Regex(
            "^(?:(?:so|ok(?:ay)?|and|now)[, ]+)?(?:(?:can|could|would) you (?:please )?|please )?(?:explain|describe|walk me through|break down|help me understand|simplify)" +
                "(?: to me)?\\s+(.+?)(?:\\s+(?:in (?:simple|plain|easy|short) (?:words|terms|english|language)|simply|briefly|in detail|for me|to me|please))?\\s*[?.!]*$",
            RegexOption.IGNORE_CASE,
        )
        private val UNTIL = Regex("\\b(until|till|up to|upto|through|to)\\s+(?:\\p{L}+\\s+)?(?:19|20)\\d{2}\\b", RegexOption.IGNORE_CASE)
        private val SINCE = Regex("\\b(since|from|starting|started|joined)\\s+(?:in\\s+)?(?:\\p{L}+\\s+)?(?:19|20)\\d{2}\\b", RegexOption.IGNORE_CASE)
        private val PERSONAL = Regex("\\b(he|she|his|her|him|hers|they|their|them)\\b", RegexOption.IGNORE_CASE)
        private val HOW_MANY = Regex("\\bhow many\\b", RegexOption.IGNORE_CASE)
        private val WHO_ASKED = Regex("^(?:and |so )?who\\b", RegexOption.IGNORE_CASE)
        private val FILE_WORDS = setOf("document", "doc", "file", "pdf", "docx", "txt", "thing", "whole", "simple", "word", "term")
        private val RESET = Regex("^(new conversation|start over|reset( the)? conversation|clear (the )?chat)\\b", RegexOption.IGNORE_CASE)
        // "my job title" on a letter means the reader's own label: "Student's Job Title", "Employee Name".
        private val WHERE_NAMED = Regex("(?i)^where(?:'s| is| are)\\s+(?:the\\s+)?([\\p{L}][\\p{L} &'’-]{1,40}?)\\s*[?.!]*$")
        private val MY = Regex("(?i)\\b(?:my|mine|i am|am i)\\b")
        private val READER_ROLES = setOf("student", "employee", "intern", "candidate", "applicant", "trainee", "recipient", "tenant", "lessee", "customer", "member", "your")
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
        private val RATE_Q = Regex("(?i)\\b([a-z]{4,}) rate\\b|\\brate of ([a-z]{4,})\\b")
        private val SUM_Q = Regex("(?i)\\bwhat(?:'s| is| was) the ([a-z]{4,}) amount\\s*\\??$|\\bamount of (?:the )?([a-z]{4,})\\s*\\??$|\\bhow much ([a-z]{5,}) (?:do|should|must|will|to|is|did)\\b")
        private val COUNT_Q = Regex("(?i)^\\s*how many ([a-z]{4,})\\b")
        private val LABEL_ASKED = Regex("(?i)^\\s*(?:(?:what|who)(?:'s| is| was| are)\\s+)?(?:the\\s+)?([\\p{L}][\\p{L} ]{4,40}?)\\s*[?.]*\\s*$")
        private val NOT_A_DATE_ASKED = Regex("(?i)^\\s*(?:how much|who)\\b")
        private val BARE_DATE = Regex("(?i)\\d{1,2}(?:st|nd|rd|th)?[ ./-](?:\\d{1,2}|[a-z]{3,9})\\.?,?[ ./-]\\d{2,4}|[a-z]{3,9}\\.? \\d{1,2},? \\d{4}")
        private val AGE = Regex("\\b(how old|what age(?!.*\\b(?:can|may|must|should|limit|maximum|minimum|allowed|join|apply|eligible|enter)\\b)|his age|her age|their age|age of|current age|years old)\\b", RegexOption.IGNORE_CASE)
        private val TENURE = Regex("\\b(how long has .* (worked|been (here|with|employed))|years of service|tenure|length of service)\\b", RegexOption.IGNORE_CASE)
        private val PERCENT_OF = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:%|percent)\\s+of\\b", RegexOption.IGNORE_CASE)
        private val PER_PERIOD = Regex("\\b(per (month|week|day|quarter|year)|a (month|week|day)(?!\\s+\\p{L})|(?:monthly|weekly|quarterly|daily)(?!\\s+\\p{L})|each (month|week|day))\\b", RegexOption.IGNORE_CASE)
        private val EXPIRY = Regex("\\b(expir\\w*|valid (until|till)|when does .* (end|run out|lapse)|last (covered )?day|end date|until when)\\b", RegexOption.IGNORE_CASE)
        private val CONDITION = Regex("\\b(can (i|we|you)|is it (ok|okay|safe|allowed|fine)|may i|safe|allowed|within|okay|ok to|permitted|exceed|over the limit|too (hot|cold|heavy|much))\\b", RegexOption.IGNORE_CASE)
        private val DURATION_FROM = Regex("(\\d+)\\s*(?:calendar\\s+)?(days?|weeks?|months?|years?)\\s+(?:after|from|following|since)\\s+(?:the\\s+)?(?:date\\s+of\\s+)?([\\p{L}]+)", RegexOption.IGNORE_CASE)
        private val EXPIRY_LABELS = setOf("warranty", "expiry", "validity", "guarantee", "coverage", "expire")
        private val INTENT_WORDS = setOf("big", "large", "old", "age", "average", "month", "week", "day", "year", "quarter", "monthly", "weekly", "daily", "percent", "expire", "expiry", "until", "when", "long", "use", "other", "one", "mean", "meant", "actually", "work", "worked", "safe", "allowed", "ok", "okay", "within")
        private val DATE_ASKS = setOf("when", "day", "dated", "dob", "birth", "born", "joining", "joined", "join", "due", "expiry", "expire", "until", "start", "end")
        private val GENERIC_LABEL_WORDS = setOf("date", "no", "details", "detail", "name", "total", "amount", "period", "info", "current", "official", "full", "registered", "primary", "annual", "yearly")

        /** (from, to) -> (factor, divide?). Only exact calendar ratios; weeks/days per year are not exact, so those are refused. */
        private val PERIOD_FACTORS: Map<Pair<String, String>, Pair<BigDecimal, Boolean>> = mapOf(
            ("year" to "month") to (BigDecimal(12) to true),
            ("year" to "quarter") to (BigDecimal(4) to true),
            ("month" to "year") to (BigDecimal(12) to false),
            ("month" to "quarter") to (BigDecimal(3) to false),
            ("day" to "week") to (BigDecimal(7) to false),
            ("quarter" to "year") to (BigDecimal(4) to false),
            ("year" to "year") to (BigDecimal.ONE to false),
            ("month" to "month") to (BigDecimal.ONE to false),
        )
    }
}

/**
 * A span chosen by a reader, always inside an original block. [answer] is the exact answer words
 * inside [citation] when the extractive QA model found them.
 */
data class ReaderSpan(val citation: Citation, val confidence: Double, val answer: Citation? = null)

/**
 * The reader selects an answer span from candidate passages or abstains (returns null).
 * V1 ships a lexical sentence reader; a MiniLM/MobileBERT QA reader can implement this interface.
 */
interface SpanReader {
    fun read(queryTokens: List<String>, passages: List<Passage>, idx: LibraryIndex): ReaderSpan?
}

class LexicalSentenceReader(private val minCoverage: Double = 0.5, private val maxWords: Int = 40) : SpanReader {
    /** A run-on "sentence" (a whole slide or page) is cut to about [maxWords] words around the matched words. */
    private fun window(text: String, r: IntRange, got: List<String>): IntRange {
        val words = Regex("\\S+").findAll(text.substring(r.first, r.last + 1)).map { (r.first + it.range.first)..(r.first + it.range.last) }.toList()
        if (words.size <= maxWords) return r
        val hit = words.indexOfFirst { w -> Text.tokens(text.substring(w.first, w.last + 1)).any { t -> got.any { g -> t in Synonyms.expand(g) } } }.coerceAtLeast(0)
        val from = (hit - maxWords / 3).coerceIn(0, words.size - maxWords)
        return words[from].first..words[from + maxWords - 1].last
    }

    override fun read(queryTokens: List<String>, passages: List<Passage>, idx: LibraryIndex): ReaderSpan? {
        val req = queryTokens.distinct()
        if (req.isEmpty()) return null
        val total = req.sumOf { idx.idf(it).coerceAtLeast(0.1) }
        var best: ReaderSpan? = null
        var bestRank: Triple<Int, Int, Int>? = null
        for (p in passages) {
            val text = p.block.text
            val ranges = Text.sentences(text)
            val refs = app.smartconvo.engine.index.Coref.referents(text, ranges)
            for ((ri, r) in ranges.withIndex()) {
                val sentence = text.substring(r.first, r.last + 1)
                if (Text.isSectionTitle(sentence)) continue // a bare "EDUCATION" is not an answer
                // "He approves all purchases": searched as if it said Ravi Menon, shown as written.
                val toks = Text.tokens(sentence).toSet() + refs[ri]
                val got = req.filter { t -> Synonyms.expand(t).any { it in toks } }
                if (got.isEmpty()) continue
                val cov = got.sumOf { idx.idf(it).coerceAtLeast(0.1) } / total
                // Ties go to body text over headings, then to the shorter sentence
                // (slide text often runs table columns together).
                val rank = Triple(0, if (p.block.kind == app.smartconvo.engine.BlockKind.HEADING) 1 else 0, toks.size)
                val better = best == null || cov > best.confidence + 1e-9 || (cov > best.confidence - 1e-9 && compareValuesBy(rank, bestRank!!, { it.first }, { it.second }, { it.third }) < 0)
                if (cov >= minCoverage && better) {
                    val window = window(text, r, got)
                    best = ReaderSpan(Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, window.first, window.last + 1, text), cov)
                    bestRank = rank
                }
            }
        }
        return best
    }
}
