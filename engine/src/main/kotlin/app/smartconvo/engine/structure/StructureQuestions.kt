package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text

/**
 * Questions answered from a document's structure rather than from one sentence: numbered sections and
 * clauses, definitions, who a letter is from and to, contact details, limits ("maximum", "at least") and
 * lists under a label ("my duties"). Each handler returns null when it is not sure, so the general
 * reader still gets its turn.
 */
class StructureQuestions {
    /** The part the conversation is in, for "next section" and short follow-ups. */
    private var current: Pair<Outline, Part>? = null

    private val resumes = ResumeQuestions()

    fun reset() { current = null; resumes.reset() }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (docs.isEmpty()) return null
        // "What is the title of Article 32?" names a part, not the document.
        if (SECTION_REF.containsMatchIn(q)) sectionRef(q, docs)?.let { return it }
        return WhatIf.answer(q, docs)
            ?: docName(q, docs)
            ?: resumes.answer(q, docs)
            ?: TaxBills.answer(q, docs)
            ?: Agreements.answer(q, docs)
            ?: Parties.answer(q, docs)
            ?: InlineIds.answer(q, docs)
            // Phone numbers and emails before the section readers: "Contact details?" is the numbers under a
            // "Contact for further details:" heading, not the heading itself.
            ?: Contacts.answer(q, docs)
            ?: sectionRef(q, docs)
            ?: nextSection(q)
            ?: whichSection(q, docs)
            ?: listSections(q, docs)
            ?: definition(q, docs)
            ?: Letters.answer(q, docs)
            ?: Limits.answer(q, docs)
            ?: Sections.answer(q, docs)
            ?: Lists.answer(q, docs)
            ?: Rules.answer(q, docs)
    }

    // ------------------------------------------------------------------ sections

    private fun sectionRef(q0: String, docs: List<DocumentRevision>): AnswerRecord? {
        // "clause (2) of Article 32", "sub-clause (a) of clause (1) of article 19" → "Article 32(2)", "article 19(1)(a)".
        var q = q0
        while (true) {
            val c = Regex("(?i)\\b(?:sub-?)?clause\\s*\\(\\s*([0-9a-z]{1,4})\\s*\\)\\s+(?:of|in|under)\\s+((?:(?:sub-?)?clause\\s*\\(\\s*[0-9a-z]{1,4}\\s*\\)\\s+(?:of|in|under)\\s+)*)(the\\s+)?($KIND)\\s*(\\d{1,3}[A-Z]?)((?:\\s*\\(\\s*[0-9a-z]{1,4}\\s*\\))*)").find(q) ?: break
            val inner = Regex("(?i)clause\\s*\\(\\s*([0-9a-z]{1,4})\\s*\\)").findAll(c.groupValues[2]).map { "(${it.groupValues[1]})" }.toList().reversed().joinToString("")
            q = q.replaceRange(c.range, "${c.groupValues[4]} ${c.groupValues[5]}${c.groupValues[6]}$inner(${c.groupValues[1]})")
        }
        val m = SECTION_REF.find(q) ?: return null
        val number = m.groupValues[2].uppercase()
        val path = CLAUSE_PATH.findAll(m.groupValues[3]).map { it.groupValues[1] }.toList()
        val hits = docs.mapNotNull { d -> Outline.of(d).let { o -> o.byNumber(number)?.let { o to it } } }
        val (outline, part) = hits.firstOrNull() ?: return if (docs.any { Outline.of(it).parts.count { p -> p.number != null } >= 3 })
            missing("I couldn't find ${m.groupValues[1].lowercase().let { if (it.startsWith("art") && it != "article") "Article" else it.replaceFirstChar { c -> c.uppercase() } }} $number in your documents.") else null
        current = outline to part
        val word = outline.numberWord.ifEmpty { m.groupValues[1].lowercase().replaceFirstChar { it.uppercase() } }
        // "What does Article 15(2) provide protection for in the private sector?": the line of the part that the rest of the question is about.
        if (part.body.firstOrNull() == part.titleBlock && !ABOUT_ONLY.containsMatchIn(q)) outline.clauseLines(part, path)?.let { ls -> focus(q.removeRange(m.range), ls) }?.let { (line, i) ->
            val ls = outline.clauseLines(part, path)!!
            // The clause the line sits in: "(2)" for a "(b)" line under it.
            val top = if (path.isEmpty()) (i downTo 0).firstNotNullOfOrNull { k -> Regex("^\\((\\d{1,2}[A-Z]?)\\)").find(ls[k].second)?.groupValues?.get(1) }?.let { "($it)" } ?: "" else ""
            val text = window(q.removeRange(m.range), line.second)
            return answered("$word $number${path.joinToString("") { "($it)" }}$top: $text", listOf(cite(outline.doc, line.first)))
        }
        if (path.isNotEmpty()) {
            outline.clauseLines(part, path)?.takeIf { part.body.firstOrNull() == part.titleBlock }?.let { ls ->
                val text = window(q.removeRange(m.range), ls.joinToString(" ") { ListMarkers.clean(it.second).trim() })
                return answered("$word $number${path.joinToString("") { "($it)" }}: $text", ls.map { it.first }.distinct().map { cite(outline.doc, it) })
            }
            val clause = outline.clause(part, path) ?: return missing("$word $number doesn't have a clause ${path.joinToString("") { "($it)" }}.")
            val text = clause.joinToString(" ") { ListMarkers.clean(it.text.replace(Outline.BARE_ACT, "")).trim() }.let(::short)
            return answered("$word $number${path.joinToString("") { "($it)" }}: $text", clause.map { cite(outline.doc, it) })
        }
        val aboutOnly = ABOUT_ONLY.containsMatchIn(q)
        val body = outline.bodyBlocks(part)
        val head = "$word $number" + if (part.title.isNotBlank()) ", ${part.title}" else ""
        if (aboutOnly || body.isEmpty()) return answered("$head${pageNote(part)}.", listOf(cite(outline.doc, outline.doc.blocks[part.titleBlock])))
        // A short summary: the first rule of the part (its first sentence or sub-section), and how many more there are.
        val first = body.first { it.text.any(Char::isLetter) }
        val subs = body.count { b -> ListMarkers.of(b.text)?.kind == ListMarkers.Kind.NUMBER }
        val more = if (subs > 1) " It has $subs sub-sections." else ""
        val firstText = ListMarkers.clean(first.text.replace(Outline.BARE_ACT, "")).trim()
        val shown = if (part.body.firstOrNull() == part.titleBlock) window(q.removeRange(m.range), firstText) else short(firstText)
        return answered("$head: $shown$more", listOf(cite(outline.doc, first)))
    }

    private val FOCUS_STOP = setOf("article", "section", "clause", "sub", "constitution", "india", "indian", "act", "say", "says", "state", "states", "stated",
        "provide", "provides", "provision", "mention", "mentioned", "regarding", "according", "guarantee", "guaranteed", "grant", "grants", "concern",
        "concerning", "relate", "relates", "related", "describe", "stipulate", "stipulated", "one", "possible", "what", "does", "power", "law", "laws")

    /** A long line cut around the words asked about ("… a substantial question of law as to the interpretation …"), not just its start. */
    private fun window(q: String, line: String): String {
        if (line.length <= 260) return short(line)
        val want = Text.contentTokens(q).map(Text::stem).filter { it !in FOCUS_STOP && !it.all(Char::isDigit) }.toSet()
        val parts = line.split(Regex("(?<=[;:—,])\\s+")).filter { it.isNotBlank() }
        val scores = parts.map { p -> Text.contentTokens(p).map(Text::stem).toSet().count { it in want } }
        val best = scores.indices.maxByOrNull { scores[it] } ?: return short(line)
        if (best == 0 || scores[best] == 0) return short(line)
        val from = maxOf(0, best - 1)
        val piece = parts.subList(from, minOf(parts.size, best + 2)).joinToString(" ")
        return "…" + short(piece)
    }

    /** The line whose words best cover the question's own words, when it covers clearly more than the part's first line. */
    private fun focus(q: String, lines: List<Pair<app.smartconvo.engine.Block, String>>): Pair<Pair<app.smartconvo.engine.Block, String>, Int>? {
        val want = Text.contentTokens(q).map(Text::stem).filter { it !in FOCUS_STOP && !it.all(Char::isDigit) }.toSet()
        if (want.size < 2 || lines.size < 2) return null
        val scores = lines.map { (_, l) -> Text.contentTokens(l).map(Text::stem).toSet().count { it in want } }
        val best = scores.indices.maxByOrNull { scores[it] } ?: return null
        if (scores[best] < 2 || scores[best] <= scores[0]) return null
        return lines[best] to best
    }

    private fun nextSection(q: String): AnswerRecord? {
        if (!NEXT.containsMatchIn(q) && !PREVIOUS.containsMatchIn(q)) return null
        val (o, p) = current ?: return null
        val i = o.parts.indexOf(p) + if (NEXT.containsMatchIn(q)) 1 else -1
        val n = o.parts.getOrNull(i) ?: return answered(if (i < 0) "That was the first part." else "That was the last part.", emptyList())
        current = o to n
        val first = o.bodyBlocks(n).firstOrNull { it.text.any(Char::isLetter) }
        val head = n.label(o.numberWord) + if (n.number != null && n.title.isNotBlank()) ", ${n.title}" else ""
        return answered(if (first != null) "$head: ${short(ListMarkers.clean(first.text).trim())}" else "$head.", listOfNotNull(first?.let { cite(o.doc, it) }))
    }

    private fun whichSection(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val m = WHICH_SECTION.find(q) ?: return null
        val asked = Text.contentTokens(m.groupValues[2]).filter { it !in SECTION_STOP }
        if (asked.isEmpty()) return null
        val expanded = asked.flatMap { Synonyms.expand(it) + it }.toSet()
        var best: Triple<Outline, Part, Double>? = null
        for (d in docs) {
            val o = Outline.of(d)
            for (p in o.parts) {
                val tt = Outline.titleTokens(p)
                val inTitle = asked.count { t -> Synonyms.expand(t).plus(t).any { it in tt } }
                val bodyTokens = o.bodyBlocks(p).flatMap { Text.tokens(it.text) }
                val inBody = asked.count { t -> Synonyms.expand(t).plus(t).any { it in bodyTokens } }
                // The asked words written as one phrase in the part's text ("the right to move the Supreme Court") outweigh scattered title words.
                val phrase = m.groupValues[2].lowercase().trim().trimEnd('?', '.').removePrefix("the ").replace(Regex("\\s+"), " ")
                val inPhrase = asked.size >= 3 && o.bodyBlocks(p).any { b -> b.text.lowercase().replace(Regex("\\s+"), " ").contains(phrase) }
                val score = inTitle * 3.0 + inBody + (if (expanded.any { it in tt }) 0.5 else 0.0) + (if (inPhrase) asked.size * 3.0 else 0.0)
                if (score > (best?.third ?: 0.0)) best = Triple(o, p, score)
            }
        }
        val (o, p, score) = best ?: return null
        if (score < 2.0) return null
        current = o to p
        val title = if (p.number != null && p.title.isNotBlank()) "${p.label(o.numberWord)}, ${p.title}" else p.label(o.numberWord)
        return answered("$title${pageNote(p)}.", listOf(cite(o.doc, o.doc.blocks[p.titleBlock])))
    }

    private fun listSections(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (!LIST_SECTIONS.containsMatchIn(q)) return null
        val o = docs.map { Outline.of(it) }.maxByOrNull { it.parts.size }?.takeIf { it.parts.size >= 2 } ?: return null
        val shown = o.parts.filter { it.level == 1 }.take(MAX_LIST)
        val lines = shown.map { p -> if (p.number != null) "${p.number}. ${p.title}".trim() else p.title }
        val rest = o.parts.count { it.level == 1 } - shown.size
        val text = "There are ${o.parts.count { it.level == 1 }} parts:\n" + lines.joinToString("\n") { "• $it" } + if (rest > 0) "\n+ $rest more" else ""
        return answered(text, shown.map { cite(o.doc, o.doc.blocks[it.titleBlock]) }, speech = "There are ${o.parts.count { it.level == 1 }} parts, starting with ${lines.take(3).joinToString(", ")}.")
    }

    private fun docName(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (docs.size != 1) return null
        val d = docs.single()
        // Position counts (as in news "5W1H" extraction): what a document is, is said at its top.
        val top = d.blocks.take(6)
        if (COURSE_Q.containsMatchIn(q)) {
            val i = top.indexOfFirst { COURSE_CODE.containsMatchIn(it.text) }.takeIf { it >= 0 } ?: return null
            val b = top[i]
            val code = b.text.lines().first().replace(Regex("\\s+"), " ").trim()
            // "MAP 5196" with its name on the next line ("MATHEMATICS FOR DATA SCIENCES").
            val name = top.getOrNull(i + 1)?.text?.trim()?.takeIf { n -> code.split(' ').size <= 3 && n.length <= 80 && n.any(Char::isLetter) && n == n.uppercase() }
            val cites = listOfNotNull(cite(d, b), name?.let { cite(d, top[i + 1]) })
            return answered("The course is $code${name?.let { ", " + it.replace(Regex("\\s+"), " ") } ?: ""}.", cites)
        }
        if (TITLE_Q.containsMatchIn(q)) {
            for (b in top) {
                val m = TITLE_FIELD.find(b.text) ?: continue
                return answered("${m.groupValues[2].trim().trimEnd('.')}.", listOf(cite(d, b)))
            }
        }
        if (!DOC_NAME.containsMatchIn(q) && !TITLE_Q.containsMatchIn(q)) return null
        val title = app.smartconvo.engine.qa.DocumentQuestions.title(d)
        val b = d.blocks.firstOrNull { it.text.trim() == title } ?: d.blocks.firstOrNull() ?: return null
        return answered("$title.", listOf(cite(d, b)))
    }

    // ------------------------------------------------------------------ definitions

    private fun definition(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val neg = NOT_A.find(q)
        val m = neg ?: DEFINE.find(q) ?: return null
        val term = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()?.trim('"', '“', '”', '?', '.') ?: return null
        val defs = Definitions.of(docs)
        val key = Text.tokens(term).joinToString(" ")
        val d = defs.firstOrNull { it.key == key } ?: defs.firstOrNull { Text.tokens(it.term).lastOrNull() == key } ?: return null
        val text = d.block.text.substring(d.meaningStart).trim()
        if (neg != null) {
            val ex = EXCLUSION.findAll(text).map { it.groupValues[1].trim().trimEnd(',', ';', ')', ']') }.filter { it.length > 3 }.toList()
            if (ex.isEmpty()) return answered("The definition of \"${d.term}\" doesn't list who is left out.", listOf(cite(d.doc, d.block)))
            return answered("Not counted as ${article(d.term)} \"${d.term}\": ${ex.joinToString("; ") { short(it, 160) }}.", listOf(cite(d.doc, d.block)))
        }
        return answered("\"${d.term}\" means ${short(text.removePrefix("means").trim().trimEnd(';', ','), 260)}", listOf(cite(d.doc, d.block)))
    }

    private fun article(term: String) = if ((term.firstOrNull()?.lowercaseChar() ?: 'x') in "aeiou") "an" else "a"

    // ------------------------------------------------------------------ shared

    private fun pageNote(p: Part): String = p.pages?.let { r -> if (r.first == r.last) " (p. ${r.first})" else " (pp. ${r.first}–${r.last})" } ?: ""

    companion object {
        const val MAX_LIST = 5

        fun cite(doc: DocumentRevision, b: Block, start: Int = 0, end: Int = b.text.length) =
            Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, start, end, b.text)

        fun answered(text: String, cites: List<Citation>, speech: String = text) =
            AnswerRecord(Outcome.ANSWERED, text, ListMarkers.clean(speech).replace('\n', ' '), citations = cites)

        fun missing(text: String) = AnswerRecord(Outcome.MISSING, text, text)

        /** A clause cut at a sentence end near [max] characters, so answers stay short. */
        fun short(s: String, max: Int = 220): String {
            val t = s.replace(Regex("\\[\\d+]\\s*"), "").replace("[***]", "").replace(Regex("\\s+"), " ").trim()
            if (t.length <= max) return t
            val cut = t.lastIndexOf(". ", max).takeIf { it > max / 2 } ?: t.lastIndexOf(", ", max).takeIf { it > max / 2 } ?: t.lastIndexOf(' ', max)
            return t.substring(0, cut.coerceAtLeast(1)).trimEnd(',', ';') + "…"
        }

        private const val KIND = "section|sec\\.?|article|art\\.?|clause|chapter|schedule|rule|regulation"
        val SECTION_REF = Regex("(?i)\\b($KIND)\\s*(\\d{1,3}[A-Z]?|[IVXLC]{1,5})\\b((?:\\s*\\(\\s*[0-9a-z]{1,4}\\s*\\))*)")
        private val CLAUSE_PATH = Regex("\\(\\s*([0-9a-zA-Z]{1,4})\\s*\\)")
        private val ABOUT_ONLY = Regex("(?i)\\b(about|title|called|name of|heading)\\b")
        private val NEXT = Regex("(?i)^\\s*(?:and\\s+)?(?:the\\s+)?next(?:\\s+(?:one|section|clause|part|article|chapter))?\\s*\\??\\s*$")
        private val PREVIOUS = Regex("(?i)^\\s*(?:the\\s+)?(?:previous|last|prior)(?:\\s+(?:one|section|clause|part|article|chapter))\\s*\\??\\s*$")
        private val WHICH_SECTION = Regex("(?i)\\b(?:which|what)\\s+(section|clause|article|part|chapter|schedule|rule)s?\\b(?:\\s+(?:of [^?]+?))?\\s+(?:covers?|is about|deals? with|talks? about|says?|mentions?|has|is on|is for|explains?|describes?|gives?|lets?|allows?|protects?|provides?|grants?|guarantees?|empowers?|abolish(?:es)?|prohibits?|forbids?|is|are)\\s+(?:the\\s+|about\\s+)?(.+?)\\??$")
        private val LIST_SECTIONS = Regex("(?i)\\b(?:list|show|what are)\\b.*\\b(?:all\\s+)?(?:the\\s+)?(sections|clauses|chapters|articles|parts|contents)\\b|\\btable of contents\\b|\\bwhat (?:sections|clauses|chapters) (?:are there|does it have)\\b")
        private val SECTION_STOP = setOf("section", "clause", "article", "part", "chapter", "act", "document", "rule")
        private val DEFINE = Regex(
            "(?i)^\\s*(?:please\\s+)?(?:define|definition of|meaning of|what(?:'s| is| are)? (?:the )?(?:meaning|definition) of)\\s+(?:the (?:word|term)\\s+)?(.+?)\\s*\\??$" +
                "|^\\s*what does (?:the (?:word|term)\\s+)?[\"“]?(.+?)[\"”]? mean\\s*\\??$" +
                "|^\\s*who (?:is|are) (?:an?|the) (.+?) (?:under|in|as per|according to) (?:this|the) (?:act|agreement|lease|contract|policy|document|law)\\s*\\??$",
        )
        private val TITLE_Q = Regex("(?i)\\bwhat(?:'s| is) the (?:(?:project|paper|thesis|report|essay|proposal|book|document|assignment)\\s+)?(?:title|topic)\\b|\\bwhat(?:'s| is) (?:this|the) (?:project|paper|proposal|thesis) (?:called|about)\\b")
        private val TITLE_FIELD = Regex("(?im)^\\s*((?:project|paper|thesis|report|essay|research)?\\s*(?:title|topic|proposal|subject))\\s*[:：-]\\s*(\\S.{3,150})$")
        private val COURSE_Q = Regex("(?i)\\b(?:what|which) (?:course|class|subject|module)\\b.*\\b(?:this|it)\\b|\\bcourse (?:name|code|title)\\b")
        private val COURSE_CODE = Regex("\\b[A-Z]{2,4}\\s?\\d{3,4}[A-Z]?\\b")
        private val DOC_NAME = Regex("(?i)\\bwhat(?:'s| is) the (?:name|title) of (?:this|the) (?:act|document|doc|file|policy|agreement|contract|book|report|law|letter|deck|brochure)\\b|\\bwhat (?:act|document|policy|law) is (?:this|it)\\b")
        private val NOT_A = Regex("(?i)^\\s*who (?:is|are) not (?:an?|the)\\s+(.+?)\\s*\\??$|\\bwho (?:is|are) (?:excluded|left out) from (?:being )?(?:an?|the)\\s+(.+?)\\s*\\??$")
        private val EXCLUSION = Regex("(?i)(?:other than|does not include|do not include|excluding|except|but not)\\s+([^;]{3,200}?)(?=[;)\\]]|\\s+(?:employed|and whether|whether)|$)")
    }
}
