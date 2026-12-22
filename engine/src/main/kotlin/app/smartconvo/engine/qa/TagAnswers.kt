package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.index.WordFamilies
import app.smartconvo.engine.library.Versions
import app.smartconvo.engine.math.Numbers
import app.smartconvo.engine.structure.Agreements
import app.smartconvo.engine.table.Money
import java.math.BigDecimal

/**
 * Chat with a tag: no file is left out silently. A question is put to every file that has its words, each file on its
 * own, so one agreement's rent can't hide the other's. When several answer, the reply has a line for each, and the
 * citations hold the file, page and line each came from. A question that names one file ("the rent in Indiranagar") gets
 * only that file. Comparisons ("which rent is higher", "the difference in deposit", "compare these files") are worked
 * out from the same per-file answers.
 *
 * [engineFor] makes an engine that answers from one file only. They are kept for the chat, so a follow-up is
 * understood by each file's engine as it would be in a chat with that file.
 */
internal class TagAnswers(private val engineFor: (docId: String) -> AnswerEngine) {
    private val engines = HashMap<String, AnswerEngine>()
    private val nameWords = HashMap<String, Set<String>>()

    /** The one file the last question was about, for "and the deposit?" after "the rent in Indiranagar". */
    private var focus: String? = null
    private var lastBase: String? = null

    fun reset() { engines.clear(); nameWords.clear(); focus = null; lastBase = null }

    private enum class Op { NONE, EACH, DIFFERENCE, SUM, MOST, LEAST }
    private data class Asked(val base: String, val op: Op, val topic: String?)
    private data class Said(val doc: DocumentRevision, val answer: AnswerRecord, val covered: Int)

    /** The answer from all the files, or null to keep [whole], the answer from the tag read as one. */
    fun answer(question: String, idx: LibraryIndex, whole: AnswerRecord, route: String): AnswerRecord? {
        val docs = idx.docs
        if (docs.size < 2) return null
        val q = question.trim()
        if (COMPARE_FILES.containsMatchIn(q)) { focus = null; return compareFiles(docs) }
        // "What about the other one?" after a question on one of two files.
        if (OTHER_FILE.containsMatchIn(q) && focus != null && docs.size == 2) {
            val other = docs.first { it.docId != focus }
            val own = q.replace(OTHER_FILE, "").replace(LEAD_IN, "").trim(' ', '?', '.')
            val again = if (Text.contentTokens(own).any { it !in ABOUT_FILES }) own.replace(Regex("(?i)\\s+(?:in|of|for|from|at)$"), "") + "?" else lastBase ?: return null
            return ask(other, again).takeIf(::ok)?.also { focus = other.docId; lastBase = again }?.let { named(other, it) }
        }
        if (route in WHOLE_ROUTES || whole.outcome == Outcome.UNSUPPORTED) return null
        val asked = parse(q, docs)
        // dore asked which price to compare: that is the answer until the person says.
        if (route == "folder-hops" && whole.outcome == Outcome.CLARIFICATION) return null
        // "Which agreement has the lower deposit?" already weighed the files against each other.
        val weighed = route == "folder-hops" && ok(whole) && citesAll(whole, docs.map { it.docId })
        if (weighed && COST_MORE.containsMatchIn(q)) { focus = null; return null }
        if (weighed && asked.op != Op.MOST && asked.op != Op.LEAST) { focus = null; return null }

        var words = Text.contentTokens(asked.base).filter { it !in ABOUT_FILES }.distinct()
        // "How long is the agreement?": nothing but the files' own kind to go by.
        if (docs.none { d -> words.any { has(idx, d, it) } }) words = Text.contentTokens(asked.base).distinct()
        if (words.isEmpty()) return null

        // "Does it come with a landline?": no file has the word that matters, only "come" or "with".
        if (YES_NO.containsMatchIn(q) && words.any { it !in LIGHT } && words.filter { it !in LIGHT }.all { w -> docs.none { d -> has(idx, d, w) } }) {
            focus = null
            if (whole.outcome != Outcome.ANSWERED || route in OWN_RULES) return null
            val t = "I couldn't find ${words.last { it !in LIGHT }} in these files."
            return AnswerRecord(Outcome.MISSING, t, t)
        }

        // A file named in the question.
        val picked = named(q, docs)
        if (picked.size == 1 || (picked.isEmpty() && focus != null && FOLLOW_UP.containsMatchIn(q))) {
            val doc = picked.singleOrNull() ?: docs.firstOrNull { it.docId == focus } ?: return null
            // The file is chosen, so its name is dropped: "the total of the March invoice" is not about a date in March.
            val bare = withoutNames(asked.base, doc)
            val a = ask(doc, bare)
            val found = if (ok(a) || bare == asked.base) a else ask(doc, asked.base)
            focus = doc.docId; lastBase = bare
            if (ok(found)) return found
            return if (ok(whole) && whole.citations.any { it.docId != doc.docId }) found else null
        }
        focus = null
        lastBase = asked.base
        val from = picked.ifEmpty { docs }

        // Only files that hold a word of the question (or a synonym) can answer it.
        val likely = from.map { d -> d to words.count { w -> has(idx, d, w) } }.filter { it.second > 0 }.sortedByDescending { it.second }
        val read = likely.take(MAX_FILES).map { it.first }.toSet()
        val said = from.filter { it in read }.mapNotNull { d ->
            val a = ask(d, asked.base).takeIf(::ok) ?: return@mapNotNull null
            Said(d, a, covered(words, a).let { n -> if (engines[d.docId]?.lastRoute == "paper") maxOf(n, (words.size + 1) / 2) else n })
        }
        // An answer that touches far less of the question than another file's is about something else.
        val top = said.maxOfOrNull { it.covered } ?: 0
        val good = said.filter { it.covered >= maxOf(top - 1, (words.size + 1) / 2, 1) }
        if (good.isEmpty()) return null
        if (good.size == 1 && asked.op == Op.NONE) {
            // One file has it. Another that speaks of the same thing in other words is shown by its own line, never passed over.
            closest(words, good[0], from)?.let { near ->
                val a = good[0].answer
                val lines = listOf(line(title(good[0].doc), a.display)) + near.map { (d, c) -> "• ${title(d)}, closest line: ${c.spanText.replace(Regex("\\s+"), " ").trim()}" }
                return a.copy(display = lines.joinToString("\n"), speech = lines.joinToString(" ") { it.removePrefix("• ") }, citations = a.citations.take(1) + near.map { it.second } + a.citations.drop(1))
            }
            // Keep the tag's own answer when it found it there too.
            return if (ok(whole) && whole.citations.any { it.docId == good[0].doc.docId }) null
                else if (ok(whole) && covered(words, whole) >= good[0].covered) null else good[0].answer
        }
        if (asked.op == Op.NONE && ok(whole)) {
            if (citesAll(whole, good.map { it.doc.docId })) return null
            if (Versions.newest(good.map { it.doc }) != null) return null
        }
        if (weighed && headline(asked, good) == null) return null
        return together(asked, good, from, likely.size - read.size)
    }

    // ------------------------------------------------------------------ the question

    private fun parse(q: String, docs: List<DocumentRevision>): Asked {
        val s = q.trim().trimEnd('?', '.', ' ')
        // "The total for both together", "how much did I pay in total for both".
        TOGETHER.find(s)?.let { m -> val t = s.removeRange(m.range).trim(); if (TOTAL.containsMatchIn(t)) sumTopic(t)?.let { return Asked("What is the $it?", Op.SUM, it) } }
        // "Which repair cost more?": what each file comes to.
        COST_MORE.find(s)?.takeIf { docs.all { "total" in labels(it) } }?.let { m -> return Asked("What is the total?", if (m.groupValues[1].lowercase() in LEAST) Op.LEAST else Op.MOST, "total") }
        LabelAsks.plain(s, docs.flatMap(::labels).toSet(), docs.flatMap(::wordsOf).toSet())?.let { return Asked(it, Op.NONE, null) }
        DIFFERENCE.find(s)?.let { m -> topic(m.groupValues[1])?.let { return Asked("What is the $it?", Op.DIFFERENCE, it) } }
        COMPARE.find(s)?.let { m -> topic(m.groupValues[1])?.let { return Asked("What is the $it?", Op.EACH, it) } }
        // "Which invoice is higher?": bills are weighed by what they come to.
        WHICH.find(s)?.takeIf { m -> BILL.containsMatchIn(m.groupValues[1]) && topic(m.groupValues[4]) == null }
            ?.let { m -> return Asked("What is the total?", if (m.groupValues[3].lowercase() in LEAST) Op.LEAST else Op.MOST, "total") }
        MEASURED.find(s)?.let { m ->
            val adj = m.groupValues[1].lowercase()
            if (adj.startsWith("light")) return Asked("What is the weight?", Op.LEAST, "weight")
            if (adj.startsWith("heav")) return Asked("What is the weight?", Op.MOST, "weight")
            // "Faster" is the speed where the files give one; a delivery time is weighed by the folder's own comparison.
            if (docs.all { "speed" in wordsOf(it) }) return Asked("What is the speed?", if (adj.startsWith("fast")) Op.MOST else Op.LEAST, "speed")
        }
        WHICH.find(s)?.let { m ->
            val after = topic(m.groupValues[4])
            val before = topic(m.groupValues[1])?.takeIf { t -> Text.contentTokens(t).any { it !in ABOUT_FILES } }
            (after ?: before)?.let { t -> return Asked("What is the $t?", if (m.groupValues[3].lowercase() in LEAST) Op.LEAST else Op.MOST, t) }
        }
        val base = s.replace(EACH, "").trim()
        return if (base != s && Text.contentTokens(base).isNotEmpty()) Asked("$base?", Op.EACH, null) else Asked(q, Op.NONE, null)
    }

    /** What to add up: "the total deposit" is the deposit of each file, "the total" is each file's total. */
    private fun sumTopic(t: String): String? {
        val named = SUM_OF.find(t)?.groupValues?.get(1) ?: return "total".takeIf { SUM_ALL.containsMatchIn(t) }
        return topic(named)
    }

    /** The words of a file's printed labels ("Security deposit"). */
    private fun labels(d: DocumentRevision): Set<String> = engines.getOrPut(d.docId) { engineFor(d.docId) }.fieldsInScope().flatMap { it.labelTokens }.toSet()

    private fun topic(raw: String): String? = raw.replace(EACH, "").trim().removePrefix("the ").trim()
        .takeIf { t -> Text.contentTokens(t).any { it !in ABOUT_FILES } }

    /** Files that a word of the question names: a word of the file's name, or a proper name only that file holds. */
    private fun named(q: String, docs: List<DocumentRevision>): List<DocumentRevision> {
        val tokens = Text.contentTokens(q).filter { it.length >= 3 && it !in ABOUT_FILES }.distinct()
        var left: Set<String>? = null
        for (t in tokens) {
            val hit = docs.filter { t in namesOf(it) }
            if (hit.isEmpty() || hit.size == docs.size) continue
            if (docs.any { d -> d !in hit && t in wordsOf(d) }) continue
            val ids = hit.map { it.docId }.toSet()
            left = left?.intersect(ids)?.ifEmpty { return emptyList() } ?: ids
        }
        return docs.filter { left != null && it.docId in left }
    }

    /** Words of the file's name, and words the file only ever writes with a capital that are not everyday words. */
    private fun namesOf(d: DocumentRevision): Set<String> = nameWords.getOrPut(d.key) {
        val upper = HashSet<String>(); val lower = HashSet<String>()
        for (b in d.blocks) for (m in WORD.findAll(b.text)) (if (m.value[0].isUpperCase()) upper else lower) += m.value.lowercase()
        // "Birch" and "March" name a file; "rent" in "Rent-Indiranagar.pdf", which the file also writes in small letters, is what it's about.
        val common = lower.map(Text::stem).toSet()
        val out = Text.contentTokens(d.name.substringBeforeLast('.').replace(Regex("[_-]"), " "))
            .filter { it !in Text.STOPWORDS && !Synonyms.isFieldWord(it) && it !in ABOUT_FILES && it !in common }.toMutableSet()
        for (w in upper) if (w !in lower) { val t = Text.stem(w); if (!everyday(t)) out += t }
        out
    }

    private val lexicon = HashMap<String, Set<String>>()
    private fun wordsOf(d: DocumentRevision): Set<String> = lexicon.getOrPut(d.key) {
        val out = HashSet<String>()
        for (b in d.blocks) for (m in WORD.findAll(b.text)) out += Text.stem(m.value.lowercase())
        out
    }

    private fun everyday(t: String) = t in Text.STOPWORDS || Synonyms.isFieldWord(t) || WordFamilies.of(t).isNotEmpty() || t in ABOUT_FILES

    /** "the rent for the Whitefield flat" → "the rent": the file is chosen already, so its name would only mislead. */
    private fun withoutNames(q: String, doc: DocumentRevision): String {
        val names = namesOf(doc)
        val s = q.trim().trimEnd('?', '.', ' ')
        for (p in PREPOSITION.findAll(s)) {
            val rest = s.substring(p.range.last + 1)
            val capital = WORD.findAll(rest).filter { it.value[0].isUpperCase() }.flatMap { Text.contentTokens(it.value) }.toSet()
            val tail = Text.contentTokens(rest).filter { it !in capital || it in names }
            // Only the name and what it is ("the Aundh Plaza shop"); "parking in Whitefield" keeps "parking".
            if (tail.any { it in names } && tail.all { it in names || it in ABOUT_FILES || it in PLACE_KINDS }) return s.substring(0, p.range.first).trim() + "?"
        }
        return q
    }

    // ------------------------------------------------------------------ one file

    private fun ask(d: DocumentRevision, q: String): AnswerRecord {
        val engine = engines.getOrPut(d.docId) { engineFor(d.docId) }
        val a = engine.ask(q)
        if (ok(a)) return a
        // "How long is the quote valid?", put to one file: the quote is the file itself.
        val self = q.replace(THIS_FILE, "it")
        return if (self == q) a else engine.ask(self).takeIf(::ok) ?: a
    }

    private fun ok(a: AnswerRecord) = (a.outcome == Outcome.ANSWERED || a.outcome == Outcome.CALCULATED) && a.citations.isNotEmpty()

    private fun citesAll(a: AnswerRecord, ids: List<String>): Boolean = a.citations.map { it.docId }.toSet().containsAll(ids)

    private fun has(idx: LibraryIndex, d: DocumentRevision, word: String): Boolean {
        val any = Synonyms.expand(word) + WordFamilies.of(word).map(Text::stem)
        return wordsOf(d).let { ws -> any.any { it in ws } }
    }

    /** How many of the asked [words] the answer or the lines it came from hold. */
    private fun covered(words: List<String>, a: AnswerRecord): Int {
        val t = Text.tokens(a.display + " " + a.citations.joinToString(" ") { it.blockText.take(2000) + " " + (it.locator.heading ?: "") }).toSet()
        return words.count { w -> (Synonyms.expand(w) + WordFamilies.of(w).map(Text::stem)).any { it in t } }
    }

    /** The one line of each other file that holds the telling word of the question which the answer turned on ("caterer"). */
    private fun closest(words: List<String>, said: Said, from: List<DocumentRevision>): List<Pair<DocumentRevision, Citation>>? {
        val c0 = said.answer.citations.first()
        val inAnswer = Text.contentTokens(c0.spanText).toSet()
        val key = words.filter { it.length >= 6 && it in inAnswer && !Synonyms.isFieldWord(it) }.maxByOrNull { it.length } ?: return null
        return from.filter { it.docId != said.doc.docId }.mapNotNull { d ->
            val hits = d.blocks.filter { it.kind != BlockKind.HEADING && it.kind != BlockKind.FURNITURE && it.kind != BlockKind.CELL }
                .flatMap { b -> Text.sentences(b.text).filter { r -> key in Text.contentTokens(b.text.substring(r.first, r.last + 1)) }.map { b to it } }
            hits.singleOrNull()?.let { (b, r) -> d to Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, r.first, r.last + 1, b.text) }
        }.takeIf { it.isNotEmpty() && it.size <= 3 }
    }

    // ------------------------------------------------------------------ the reply

    private fun title(d: DocumentRevision) = Templates.friendlyName(d.name).trim('“', '”')

    private fun named(d: DocumentRevision, a: AnswerRecord) = a.copy(display = "${title(d)}: ${a.display}", speech = "${title(d)}: ${a.speech}")

    private fun together(asked: Asked, said: List<Said>, from: List<DocumentRevision>, unread: Int): AnswerRecord {
        // A sum that leaves a file out would be a wrong total.
        val head = if (asked.op == Op.SUM && said.size < from.size) null else headline(asked, said)
        val same = said.size > 1 && said.map { Text.normalize(it.answer.display).trim() }.distinct().size == 1
        val lines = if (same) listOf("${if (said.size == 2) "Both files" else "All ${said.size} files"} say the same: ${said[0].answer.display}")
            else said.map { s -> line(title(s.doc), s.answer.display) }
        val silent = from.filter { d -> said.none { it.doc.docId == d.docId } }
        val rest = buildList {
            if (silent.isNotEmpty()) add("I couldn't find it in " + (if (silent.size <= 3) joinAnd(silent.map { title(it) }) else "${silent.size - unread} other files") + ".")
            if (unread > 0) add("I read the $MAX_FILES files closest to your question. $unread more mention it.")
        }
        val text = (listOfNotNull(head?.first) + lines + rest).joinToString("\n")
        val speech = (listOfNotNull(head?.first) + (if (same) lines else said.map { "${title(it.doc)}: ${it.answer.speech}" }) + rest).joinToString(" ")
        return AnswerRecord(
            if (head?.second != null || said.any { it.answer.outcome == Outcome.CALCULATED }) Outcome.CALCULATED else Outcome.ANSWERED, text, speech,
            // The first source of every file comes first, so a list cut short still shows each file.
            citations = (said.map { it.answer.citations.first() } + said.flatMap { it.answer.citations.drop(1) }).distinct(),
            calculation = listOfNotNull(head?.second) + said.flatMap { it.answer.calculation },
            confidence = if (said.any { it.answer.confidence == app.smartconvo.engine.Confidence.UNSURE }) app.smartconvo.engine.Confidence.UNSURE else app.smartconvo.engine.Confidence.SURE,
        )
    }

    private fun line(name: String, text: String): String {
        val t = text.trim()
        return if ('\n' in t) "• $name:\n" + t.lines().filter { it.isNotBlank() }.joinToString("\n") { "   ◦ " + it.trim().removePrefix("• ") } else "• $name: $t"
    }

    private data class Figure(val value: BigDecimal, val unit: String, val money: Boolean) {
        fun show(v: BigDecimal = value): String = if (money) Money.format(v, unit).removeSuffix(".00") else "${Numbers.plain(v)}${if (unit == "%") "%" else " $unit"}"
    }

    /** The one figure an answer states: its amount of money, else its one quantity with a unit. */
    private fun figure(a: AnswerRecord): Figure? {
        val t = a.display
        val cash = CASH.findAll(t).mapNotNull { m -> Money.parse(m.value)?.let { it.currency to it.value } }.distinct().toList()
        if (cash.isNotEmpty()) return cash.singleOrNull()?.let { (c, v) -> c?.let { Figure(v, it, true) } }
        val q = Numbers.quantities(numerals(t)).filter { it.unit != null }.distinctBy { it.amount to it.unit }
        return q.singleOrNull()?.let { Figure(it.amount, it.unit!!, false) }
    }

    /** "two months' notice" counts as "2 months' notice". */
    private fun numerals(t: String) = NUMBER_WORD.replace(t) { m -> NUMBER_WORDS.indexOf(m.groupValues[1].lowercase()).let { (it + 1).toString() } + m.groupValues[2] }

    /** The line that settles a comparison, with its working. Null when the figures can't be set side by side. */
    private fun headline(asked: Asked, said: List<Said>): Pair<String, String?>? {
        if (asked.op != Op.DIFFERENCE && asked.op != Op.SUM && asked.op != Op.MOST && asked.op != Op.LEAST) return null
        val figures = said.map { it to (figure(it.answer) ?: return null) }
        if (figures.size < 2 || figures.map { it.second.unit to it.second.money }.distinct().size != 1) return null
        if (asked.op == Op.SUM) {
            if (!figures[0].second.money) return null
            val sum = figures.fold(BigDecimal.ZERO) { a, f -> a + f.second.value }
            val unit = figures[0].second
            return "Together that's ${unit.show(sum)}." to figures.joinToString(" + ") { it.second.show() } + " = ${unit.show(sum)}"
        }
        val sorted = figures.sortedByDescending { it.second.value }
        val (hi, lo) = sorted.first() to sorted.last()
        if (hi.second.value.compareTo(lo.second.value) == 0) return "They're the same." to null
        if (asked.op == Op.DIFFERENCE) {
            val gap = hi.second.value - lo.second.value
            return "The difference in ${asked.topic} is ${hi.second.show(gap)}. ${title(hi.first.doc)} is higher." to
                "${hi.second.show()} − ${lo.second.show()} = ${hi.second.show(gap)}"
        }
        val best = if (asked.op == Op.MOST) hi else lo
        val tied = figures.filter { it.second.value.compareTo(best.second.value) == 0 }
        val who = joinAnd(tied.map { title(it.first.doc) })
        return "$who ${if (tied.size == 1) "has" else "have"} the ${if (asked.op == Op.MOST) "highest" else "lowest"} ${asked.topic}: ${best.second.show()}.".let {
            if (figures.size == 2) it.replace("highest", "higher").replace("lowest", "lower") else it
        } to null
    }

    // ------------------------------------------------------------------ whole files side by side

    private data class Point(val label: String, val value: String, val cite: Citation)

    /** "Compare these files": what both state under the same name, the differences first. */
    private fun compareFiles(docs: List<DocumentRevision>): AnswerRecord {
        val points = docs.associateWith { points(it) }
        val shared = points.values.flatMap { it.keys }.groupingBy { it }.eachCount().filter { it.value >= 2 }.keys
        val order = points.values.flatMap { it.keys }.distinct().filter { it in shared }
        val differ = mutableListOf<String>(); val same = mutableListOf<String>(); val cites = mutableListOf<Citation>()
        for (k in order) {
            val row = docs.mapNotNull { d -> points.getValue(d)[k]?.let { d to it } }
            val values = row.map { Text.normalize(it.second.value).filter(Char::isLetterOrDigit) }.distinct()
            if (values.size == 1 && row.size == docs.size) { same += "${row[0].second.label} (${row[0].second.value})"; cites += row.map { it.second.cite }; continue }
            if (values.size == 1) continue
            if (differ.size >= MAX_ROWS) continue
            differ += "• ${row[0].second.label}: " + joinAnd(row.map { (d, p) -> "${p.value} in ${title(d)}" })
            cites += row.map { it.second.cite }
        }
        if (differ.isEmpty() && same.isEmpty()) {
            val t = "I can't line these files up as a whole, because they don't name the same things. Ask about one thing, such as a date or an amount, and I'll check every file."
            return AnswerRecord(Outcome.CLARIFICATION, t, t)
        }
        val text = buildList {
            if (differ.isNotEmpty()) { add("Here's where they differ:"); addAll(differ) } else add("I found no differences in what these files both state.")
            if (same.isNotEmpty()) add("The same in ${if (docs.size == 2) "both" else "all ${docs.size}"}: ${joinAnd(same.take(MAX_ROWS))}.")
        }.joinToString("\n")
        return AnswerRecord(Outcome.ANSWERED, text, text.replace("• ", ""), citations = cites.distinct())
    }

    /** The named points of a file: a rent agreement's terms, else its "Label: value" lines. A label used twice is left out. */
    private fun points(d: DocumentRevision): Map<String, Point> {
        val out = LinkedHashMap<String, Point>()
        Agreements.of(d).prose.forEach { (t, c) -> out[t.name] = Point(t.label, c.value, Citation(d.docId, d.revision, d.name, c.block.ordinal, c.block.locator, c.range.first, c.range.last + 1, c.block.text)) }
        // A two-column table is a list of labels and values ("Speed | 200 Mbps"); a wider one holds rows of items.
        val pairs = d.blocks.filter { it.kind == BlockKind.CELL }.groupBy { it.locator.table }.filterValues { cs -> cs.all { (it.locator.column ?: 0) < 2 } }.keys
        for ((_, row) in d.blocks.filter { it.kind == BlockKind.CELL && it.locator.table in pairs && it.role != "HEADER" }.groupBy { it.locator.table to it.locator.row }) {
            val (a, b) = row.takeIf { it.size == 2 } ?: continue
            if (a.text.any(Char::isLetter) && a.text.length <= 40 && b.text.length <= 60) out.putIfAbsent(Text.contentTokens(a.text).sorted().joinToString(" "), Point(a.text.trim(), b.text.trim(), Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, 0, b.text.length, b.text)))
        }
        val fields = engines.getOrPut(d.docId) { engineFor(d.docId) }.fieldsInScope()
            .filter { !it.label.trim().last().isDigit() && it.labelTokens.isNotEmpty() && it.value.isNotBlank() && it.value.length <= 60 && '\n' !in it.value && it.citation.locator.row.let { r -> r == null || d.blocks[it.citation.blockOrdinal].kind != BlockKind.CELL } }
        for ((k, fs) in fields.groupBy { it.labelTokens.sorted().joinToString(" ") }) {
            val f = fs.distinctBy { it.value }.singleOrNull() ?: continue
            out.putIfAbsent(k, Point(f.label.trim(), f.value.trim(), f.citation))
        }
        return out
    }

    private fun joinAnd(xs: List<String>) = when (xs.size) { 0 -> ""; 1 -> xs[0]; else -> xs.dropLast(1).joinToString(", ") + " and " + xs.last() }

    companion object {
        /** Files read one by one for a question; a bigger tag reads the ones that hold most of its words, and says so. */
        const val MAX_FILES = 20
        private const val MAX_ROWS = 8

        /** Steps that already speak for the whole tag, or that are not about the files. */
        private val WHOLE_ROUTES = setOf("small-talk", "library", "calculator", "folder", "follow-up", "multi-part", "two-part")
        /** Words that point at the files themselves, not at something in them. */
        private val ABOUT_FILES = setOf("file", "document", "doc", "pdf", "paper", "agreement", "contract", "offer", "letter", "one", "both", "each", "all", "every", "compare", "comparison", "difference", "different", "two", "these", "tag", "folder", "other")

        private const val KIND = "(?:files?|documents?|docs?|pdfs?|papers?|agreements?|contracts?|letters?|offers?|invoices?|bills?|quotes?|quotations?|policies|reports?|statements?|payslips?|leases?|resumes?|ones?|them|two)"
        private const val KINDS = "(?:files|documents|docs|pdfs|papers|agreements|contracts|letters|offers|invoices|bills|quotes|quotations|policies|reports|statements|payslips|leases|resumes|ones)"
        private val EACH = Regex("(?i)\\s+(?:in|of|from|across|between|for|on|under)\\s+(?:each|both|all|every|either|(?:these|the|those)\\s+(?:two|three|both|$KINDS))\\b(?:\\s+(?:of|the|these|those|them|two|three|$KIND))*\\s*$|\\s+(?:in|of|from|for)\\s+(?:them|each)\\s*$")
        private val COMPARE_FILES = Regex("(?i)^\\s*(?:can you |could you |please )*(?:compare|contrast)(?:\\s+(?:both|all|the|these|those|this|my|two|three|of|$KIND|with|and|each|other|together))*\\s*[?.!]*$|\\b(?:difference|differences|different)\\s+(?:between|in|about)\\s+(?:(?:both|all|the|these|those|my|two|three|of)\\s+)*$KIND\\s*[?.!]*$|^\\s*how (?:are|do) (?:(?:both|all|the|these|those|my|two)\\s+)*(?:$KIND\\s+)?differ(?:ent)?\\s*[?.!]*$|^\\s*what(?:'s| is) (?:the )?differen(?:t|ce)\\s*[?.!]*$")
        private val COMPARE = Regex("(?i)^(?:can you |could you |please )*compare\\s+(.+)$")
        private val DIFFERENCE = Regex("(?i)\\bdifference\\s+(?:in|between|of)\\s+(.+)$")
        private val WHICH = Regex("(?i)^(?:and )?which\\s+((?:\\w+\\s+)?\\w+?)\\s+(?:(has|have|is|are|gives?|offers?|pays?|charges?|asks?)\\s+)(?:for\\s+)?(?:the\\s+|a\\s+)?(higher|highest|lower|lowest|more|most|less|least|bigger|biggest|larger|largest|smaller|smallest|longer|longest|shorter|shortest|cheaper|cheapest|costlier)\\b\\s*(.*)$")
        private val MEASURED = Regex("(?i)^(?:and )?which\\b.{0,30}\\b(lighter|lightest|heavier|heaviest|faster|fastest|slower|slowest)$")
        private val LEAST = setOf("lower", "lowest", "less", "least", "smaller", "smallest", "shorter", "shortest", "cheaper", "cheapest")
        private val OTHER_FILE = Regex("(?i)\\b(?:the )?other (?:one|file|document|agreement|offer|contract)\\b")
        private val THIS_FILE = Regex("(?i)\\b(?:the|this|my|each)\\s+(?:file|document|agreement|contract|letter|offer|invoice|bill|quote|quotation|policy|report|statement|payslip|lease)\\b(?!\\s+(?:number|no|date|amount|total|value|id)\\b)")
        private val LEAD_IN = Regex("(?i)^(?:and |so |ok |now )*(?:what about|how about|and|what's|what is)?\\s*")
        private val FOLLOW_UP = Regex("(?i)^(?:and|what about|how about|also)\\b|\\b(?:it|its|he|she|his|her|their|they|this|that)\\b")
        private val PREPOSITION = Regex("(?i)\\s+(?:in|at|for|of|from|on|with|by)\\s+")
        private val PLACE_KINDS = listOf("flat", "house", "home", "shop", "office", "apartment", "property", "place", "unit", "room", "invoice", "bill", "quote", "quotation", "handbook", "manual", "policy", "lease", "report", "statement", "job", "company").map(Text::stem).toSet()
        private val TOGETHER = Regex("(?i)\\s+(?:for|of|in|across|from)\\s+(?:the\\s+)?(?:both|all|two|three)(?:\\s+(?:of\\s+)?(?:the|them|these|those))*(?:\\s+\\w+)?(?:\\s+(?:together|combined|put together|added up))?$|\\s+(?:together|combined|put together|added up)$")
        private val TOTAL = Regex("(?i)\\b(?:total|sum|altogether|how much)\\b")
        private val SUM_OF = Regex("(?i)^(?:what(?:'s| is| was) )?(?:the )?(?:total|sum of(?: the)?|combined) ([a-z]{3,}(?: [a-z]{3,})?)$")
        private val SUM_ALL = Regex("(?i)^(?:what(?:'s| is| was) )?(?:the )?(?:total|sum)$|^how much (?:did|do|will|must|should) (?:i|we) (?:pay|spend|owe)(?: in total| altogether)?$|^how much (?:is|was) (?:it|the total)$")
        private val COST_MORE = Regex("(?i)^(?:and )?which(?: \\w+){0,2} (?:costs?|came to|comes to|was|is) (?:me |us )?(more|most|less|least)(?: expensive)?$")
        private val LIGHT = listOf("come", "get", "have", "give", "take", "make", "need", "want", "include", "included", "bring", "keep", "use", "there", "offer", "provide", "allow", "allowed").map(Text::stem).toSet()
        /** Steps that read a value by a rule of their own, whatever words the question used. */
        private val OWN_RULES = setOf("medical", "invoice", "holder", "statement-field", "tax-bill", "label", "table", "table-engine", "folder-hops", "plan")
        private val YES_NO = Regex("(?i)^(?:does|do|did|is|are|can|has|have|will)\\b")
        private val BILL = Regex("(?i)^(?:invoice|bill|quote|quotation|receipt|estimate)$")
        private val WORD = Regex("\\p{L}[\\p{L}\\p{M}]{2,}")
        private val CASH = Regex("(?i)(?:Rs\\.?|INR|₹|\\$|€|£)\\s*\\d+(?:,\\d+)*(?:\\.\\d{1,2})?")
        private val NUMBER_WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
        private val NUMBER_WORD = Regex("(?i)\\b(${NUMBER_WORDS.joinToString("|")})\\b(\\s+(?:day|week|month|year|hour))")
    }
}
