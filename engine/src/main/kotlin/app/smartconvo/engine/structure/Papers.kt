package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.PaperFacts.DateAt
import app.smartconvo.engine.structure.PaperFacts.Labelled
import app.smartconvo.engine.structure.PaperFacts.Near
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Questions about one everyday paper of any kind: its dates, the amount to pay, who it is from and for, and any value printed beside its
 * own label. What is asked and what a label says are both reduced to the same few ideas ("pay by", "last date" and "due" are one), so a
 * paper needs no reader of its own. When two values fit equally well, or a word of the question fits nothing, there is no answer here.
 */
object Papers {
    fun answer(question: String, docs: List<DocumentRevision>): AnswerRecord? {
        val doc = docs.singleOrNull() ?: return null
        // A sheet is a table of records, not one paper.
        if (doc.format in setOf(DocFormat.XLSX, DocFormat.XLS, DocFormat.ODS)) return null
        if (doc.blocks.isEmpty() || doc.blocks.size > MAX_BLOCKS) return null
        val q = question.trim().trimEnd('?', '.', ' ').replace('’', '\'')
        if (q.isNotEmpty() && !Regex("(?i)^(is|are|was|were|did|do|does|can|could|should|has|have|will)\\b").containsMatchIn(q)) Deeds.answer(q, doc)?.takeIf { it.outcome != Outcome.MISSING }?.let { return it }
        if (q.isEmpty() || NOT_HERE.containsMatchIn(q) || ONE_RECORD.containsMatchIn(q) || Resume.of(doc).isResume()) return null
        val p = PaperFacts.of(doc)
        return when {
            TIME_Q.containsMatchIn(q) -> time(q, p)
            HOW_MUCH.containsMatchIn(q) && Regex("(?i)\\bdue date\\b|\\blate\\b").containsMatchIn(q) -> byDueDate(q, p) ?: total(q, p)
            DATE_Q.containsMatchIn(q) -> date(q, p)
            WHERE_Q.containsMatchIn(q) -> null
            SPENT_Q.containsMatchIn(q) -> spentAt(q, p) ?: total(q, p)
            MARKS_Q.containsMatchIn(q) -> marks(q, p)
            SENT_Q.containsMatchIn(q) -> person(q, p) ?: issuer(q, p)
            else -> issuer(q, p) ?: person(q, p) ?: total(q, p)
        }
    }

    /** The second chance, after every other reader: any value by its printed label, an amount named in a sentence, or a place. */
    fun labelledAnswer(question: String, docs: List<DocumentRevision>, exact: Boolean = false): AnswerRecord? {
        val doc = docs.singleOrNull() ?: return null
        val q = question.trim().trimEnd('?', '.', ' ').replace('’', '\'')
        if (q.isEmpty() || !fits(q, doc)) return null
        val p = PaperFacts.of(doc)
        return if (WHERE_Q.containsMatchIn(q)) where(q, p) else if (DATE_Q.containsMatchIn(q) && !HOW_MUCH.containsMatchIn(q) || TIME_Q.containsMatchIn(q)) null else if (exact) named(q, p) ?: labelled(q, p, exact = true) else named(q, p) ?: putIn(q, p) ?: labelled(q, p) ?: stated(q, p)
    }

    /** "I couldn't find …" for a question about an agreement's terms that no clause answers. */
    fun unstated(question: String, docs: List<DocumentRevision>, given: String): AnswerRecord? =
        if (Deeds.asksLength(question) && Deeds.tellsLength(given)) null else docs.singleOrNull()?.takeIf { it.blocks.size <= MAX_BLOCKS }?.let { Deeds.answer(question.trim().trimEnd('?', '.', ' '), it) }?.takeIf { it.outcome == Outcome.MISSING }

    /** A clause that shares words with the question but holds no person for "who", no day for "by when", no cause for "why". */
    fun offPoint(question: String, docs: List<DocumentRevision>, given: String): Boolean {
        val doc = docs.singleOrNull() ?: return false
        val q = question.trim().trimEnd('?', '.', ' ').replace('’', '\'')
        if (!fits(q, doc)) return false
        val value = Regex("(?i)^the [a-z .]{2,40}? (?:is|are|was):? (.+)$").find(given.trim())?.groupValues?.get(1)
        // "Closing balance" is never the opening one.
        for ((a, b) in OPPOSITES) for ((x, y) in listOf(a to b, b to a)) if (Regex("(?i)\\b$x\\b").containsMatchIn(q) && !Regex("(?i)\\b$y\\b").containsMatchIn(q) && Regex("(?i)\\b$y\\b").containsMatchIn(given) && !Regex("(?i)\\b$x\\b").containsMatchIn(given)) return true
        // "When was it issued?" is not answered by "valid up to 31/03/2027".
        if (Regex("(?i)^when (was|were|did)\\b.*\\b(issued?|made|signed|dated|printed)$").containsMatchIn(q) && Regex("(?i)\\b(valid|expir\\w*) (up ?to|till|until|on)\\b").containsMatchIn(given)) return true
        // "What is the hostel fee?" on a paper that speaks of the hostel, answered by a sentence about another fee.
        Regex("(?i)^(?:what (?:is|was)|how much (?:is|was)) the ([a-z]{4,}) (?:fees?|charges?|deposit|penalty|fine)$").find(q)?.groupValues?.get(1)?.let { w ->
            val t = Text.stem(w.lowercase())
            if (inPaper(t, PaperFacts.of(doc)) && Text.tokens(given).none { alike(it, t) }) return true
        }
        val figure = value != null && value.count(Char::isLetter) <= 3
        return when {
            Regex("(?i)^(who|whom|why)\\b").containsMatchIn(q) -> figure
            Regex("(?i)^(by when|when (was|were|did|is|will))\\b").containsMatchIn(q) -> given.none(Char::isDigit) && !WHEN_WORD.containsMatchIn(given)
            else -> HOW_PAID_Q.containsMatchIn(q) && !METHOD.containsMatchIn(given)
        }
    }

    private fun fits(q: String, doc: DocumentRevision) = doc.format !in setOf(DocFormat.XLSX, DocFormat.XLS, DocFormat.ODS) && doc.blocks.size in 1..MAX_BLOCKS &&
        !NOT_HERE.containsMatchIn(q) && !ONE_RECORD.containsMatchIn(q) && !Resume.of(doc).isResume()

    // ---------------------------------------------------------------- ideas

    /** What a date (or time) is for, in the question's words and in the paper's. Phrases first: "last date" is not "last". */
    private val IDEAS: List<Pair<String, Regex>> = listOf(
        "born" to "date of birth|birth ?date|d\\.?\\s?o\\.?\\s?b\\b\\.?|born|birthday",
        "join" to "employed (?:with (?:us|the company) )?(?:from|since)|(?:working|worked) (?:with us )?(?:from|since)|date of joining|d\\.?\\s?o\\.?\\s?j\\b\\.?|joining date|joining|joined|join",
        "issue" to "date of issue|issue date|dt\\.?|d\\.?\\s?o\\.?\\s?i\\b\\.?|issued on|issued?|dated|generated|printed|raised|prepared|drawn up|made out",
        "by" to "by when(?!.*\\bpa(?:y|id)\\b)|by (?:what|which) date",
        "redeem" to "redeem\\w*|redemption", "file" to "filed|filing",
        "due" to "by when(?=.*\\bpa(?:y|id)\\b)|due date|date due|due on|due by|last date(?! of (?:birth|purchase))(?: (?:to|for|of) (?:pay|payment|paying))?|pay(?:able|ment)?(?: it| this| the bill)? (?:by|before|on or before|within)|(?:pay|settle|clear)\\b(?=.*\\bby\\b)|deadline|due|overdue",
        "start" to "with effect from|w\\.?\\s?e\\.?\\s?f\\b\\.?|effective(?: from| as of| date)?|valid from|commenc\\w*|start(?:s|ed|ing)?|beg[iu]ns?|beginning|inception|in force from",
        "end" to "valid(?:ity)? ?(?:till|until|up ?to|thru|through|to)|validity|valid|expir\\w*|matur\\w*|ends?|ending|lapses?|run out|runs out|renew\\w*|till|until",
        "report" to "reporting|report at|reach the (?:centre|center|venue)",
        "arrive" to "arriv\\w*|dropping|drop|reach(?:es)?|lands?|landing",
        "travel" to "date of journey|journey|travel\\w*|depart\\w*|leaves?|leaving|fly|flying|flights?|boards?|boarding",
        "book" to "book(?:ed|ing)|reserved",
        "paid" to "paid|payment received|payment date|received|credited|deposited|deposit made",
        "buy" to "purchased?|bought|buy|shopp?(?:ed|ing)?|visit(?:ed)?|transaction",
        "sign" to "signed|executed|entered into|made (?:and|this|on|as|at)|made|written|drawn",
        "sanction" to "sanctioned|sanction|approved|approval",
        "apply" to "applied|apply|application",
        "admit" to "admitted|admission", "discharge" to "discharged?",
        "register" to "register|registered|registration|regn", "deliver" to "deliver\\w*|ready|dispatch\\w*|despatch\\w*|shipped",
        "order" to "ordered|order", "declare" to "declared?|results?|announced|come out",
        "hold" to "held|scheduled|take place|takes place",
        "exam" to "exam\\w*",
        "check-in" to "check[- ]?in", "check-out" to "check[- ]?out", "previous" to "previous|prev|last|earlier", "next" to "next|again|coming|forthcoming", "avail" to "availed|taken|took|borrowed|disbursed|disbursal", "close" to "closed|closure|repaid|cleared", "pick" to "pick(?:ed)?[- ]?up",
        "present" to "present|current", "read" to "reading|read", "print" to "print(?:ed|ing)?",
    ).map { (k, v) -> k to Regex("(?i)(?<![\\w])(?:$v)(?![\\w])") }

    private class Said(val ideas: Set<String>, val words: Set<String>)

    private fun said(text: String): Said {
        var t = text.lowercase().replace('’', '\'')
        val ideas = LinkedHashSet<String>()
        for ((k, re) in IDEAS) if (re.containsMatchIn(t)) { ideas += k; t = re.replace(t, " ") }
        return Said(ideas, Text.contentTokens(t).filter { it !in FILLER && it.length > 1 && !it.all(Char::isDigit) }.toSet())
    }

    /** The word for the paper itself ("bill date", "date of the notice"): it says which paper, not which date. */
    private fun papersIn(words: Set<String>) = words.filter { it in PAPER_WORDS }.toSet()

    private fun alike(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))) || b in Synonyms.expand(a)

    // ---------------------------------------------------------------- dates

    /** Words for what the paper as a whole is ("the PUC", "the birth"): in its title, or the initials of it. */
    private fun about(w: String, p: PaperFacts) = p.lines.take(40).any { l -> (l.block.kind == BlockKind.HEADING || l.index < 3 || SUBJECT.containsMatchIn(l.text)) && (':' !in l.text || SUBJECT.containsMatchIn(l.text)) && l.text.length < 100 &&
        (Text.contentTokens(l.text).any { alike(it, w) } || l.text.replace(SUBJECT, "").split(Regex("[^A-Za-z]+")).filter { it.isNotEmpty() }.joinToString("") { it.take(1) }.lowercase().contains(w) && w.length >= 3) }

    /** "How much if I pay late?": bills print one sum up to the due date and another after it. */
    private fun byDueDate(q: String, p: PaperFacts): AnswerRecord? {
        val late = Regex("(?i)\\b(after|late|miss)\\b").containsMatchIn(q)
        if (Regex("(?i)\\blate (payment |pay )?(fee|charge|fine)").containsMatchIn(q)) return null
        val hit = p.pairs.filter { f -> Regex("(?i)\\b(amount|payable|pay|bill|total)\\b").containsMatchIn(f.label) && MONEY.find(f.value)?.range?.first?.let { it <= 6 } == true &&
            Regex(if (late) "(?i)\\bafter (the )?due\\b|\\blate\\b" else "(?i)\\b(by|before|within|till|upto|up to|on or before) (the )?due\\b").containsMatchIn(f.label) }
        return hit.firstOrNull()?.takeIf { f -> hit.all { norm(it.value) == norm(f.value) } }?.let { pair(it, p) }
    }

    private fun date(q0: String, p: PaperFacts): AnswerRecord? {
        if (p.dates.isEmpty()) return null
        // "From when is it valid?" asks for the start, "until when is it paid for?" for the end.
        val q = if (Regex("(?i)\\b(from|since) when\\b").containsMatchIn(q0)) q0.replace(Regex("(?i)\\b(valid|appl(y|ies|icable))\\b"), "valid from") else if (Regex("(?i)\\b(until|till|upto) when\\b|\\btill what date\\b").containsMatchIn(q0)) q0.replace(Regex("(?i)\\bpaid( for)?\\b"), " ") else q0
        val asked = said(q)
        val papers = papersIn(asked.words)
        val rest = (asked.words - papers).toMutableSet()
        var ideas = asked.ideas.toMutableSet()
        // "By when should the tax be paid?" asks for the last day, not the day it was paid.
        if ("due" in ideas) ideas -= "paid"
        if (PERIOD_Q.containsMatchIn(q)) return period(q, p)
        // Each side signed on its own day.
        if ("sign" in ideas && p.lines.any { SIGNED_ON.containsMatchIn(it.text) }) return null
        val receipt = p.lines.take(40).any { RECEIPT.containsMatchIn(it.text) }
        // On a receipt the day it was bought, paid and printed are one, unless another date is printed for it.
        val own = ideas - setOf("previous", "present")
        val ownDate = (rest.isEmpty() || own.isNotEmpty() && rest.all { about(it, p) }) && (own.isEmpty() || own.all { it in WRITTEN } || (receipt && own.all { it in WRITTEN || it == "buy" || it == "paid" })) && "previous" !in ideas
        val best = if (ownDate && own.none { it == "paid" || it == "sanction" }) null else named(q, ideas, rest, papers, p)
        // "When can he donate again?" beside "Next eligible date": the one date still to come of its kind.
        val again = if ("next" in ideas && Regex("(?i)\\bagain\\b").containsMatchIn(q)) p.dates.filter { d -> !d.line.listed && "next" in said(d.label).ideas }.singleOrNull() else null
        val at = best ?: again ?: (if (own.all { it in WEAK || it == "arrive" }) invited(rest, p) else null) ?: when {
            ownDate || (own == setOf("start") && rest.isEmpty() && isDeed(p)) || (own == setOf("paid") && rest.all { it in THINGS } && receipt) || (own == setOf("sanction") && rest.all { it in THINGS } && p.lines.any { Regex("(?i)\\bsanction(ed)?\\b").containsMatchIn(it.text) }) -> paperDate(papers, p, buying = "buy" in own || "paid" in own)
            else -> null
        } ?: if ("end" in own && rest.all { r -> !inPaper(r, p) || r in PAPER_WORDS || r in THINGS || p.lines.any { l -> sentenceOf(l).let { s -> RUNS_FROM.containsMatchIn(s) && s.contains(r.take(5), true) } } }) return endFromTerm(p, rest) else return null
        return say(at, ideas, p)
    }

    private fun say(d: DateAt, ideas: Set<String>, p: PaperFacts): AnswerRecord {
        // "31st day of January, 2027" is said as a date.
        if (Regex("(?i)\\bday of\\b").containsMatchIn(d.text)) {
            val said = d.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH))
            return answered("$said: \"${d.sentence.trim().take(300)}\"", listOf(cite(p.doc, d.line.block)))
        }
        val c = cite(p.doc, d.line.block, d.from, d.from + d.text.length)
        val name = d.label.takeIf { it.isNotBlank() && d.near != null && it.split(' ').size <= 5 && d.line.block.kind != BlockKind.PARAGRAPH || d.near == Near.LEFT || d.near == Near.ABOVE }?.takeIf { it.isNotBlank() }
        val text = if (name != null) "$name: ${d.text}" else if (d.label.isNotBlank() && d.sentence.trim().length <= d.label.length + d.text.length + 5) "${d.label}: ${d.text}" else if (d.sentence.length in d.text.length + 12..220 && !d.line.listed && d.sentence.count(Char::isLetter) > 20) "${d.text}: \"${d.sentence.trim()}\"" else "${d.text}."
        return answered(text, listOf(if (name == null && d.sentence.length > d.text.length + 12) cite(p.doc, d.line.block) else c)).copy(rawValue = d.text)
    }

    /** The date whose label or sentence says what was asked, when one stands out. */
    private fun named(q: String, ideas: Set<String>, rest: Set<String>, papers: Set<String>, p: PaperFacts): DateAt? {
        class Fit(val d: DateAt, val score: Double)
        // "Next refill can be booked after 04-12-2026" is no answer to "when was it booked".
        val dates = p.dates.filterNot { PAST_Q.containsMatchIn(q) && Regex("(?i)\\b(can|will|shall|should|must|to) be\\b").containsMatchIn(it.lead + " " + it.label) }
        val fits = dates.filter { !it.line.listed || rest.isNotEmpty() }.mapNotNull { d ->
            val label = said(d.label + " " + d.lead.let { if (d.near == Near.LEFT || d.near == Near.ABOVE) "" else it })
            val around = said(d.sentence)
            val have = label.ideas.toMutableSet()
            leadIdea(d)?.let { have += it }
            if ("by" in ideas && ("due" in have || "end" in have)) have += "by"
            // "Loan Date", "Policy Date": the day the thing named began.
            if (d.near != null && rest.isNotEmpty() && ideas.isNotEmpty() && ideas.all { it in BEGAN || it in WEAK } && label.ideas.isEmpty() && Regex("(?i)^\\W*[a-z]+ date$").matches(d.label.trim()) && label.words.isNotEmpty() && label.words.all { l -> rest.any { alike(l, it) } }) have += ideas
            if (d.rangeEnd) { have -= "start"; have -= "join"; have += "end" } else if ("start" !in have && opensRange(d, p)) { have += "start"; have -= "end" }
            var score = 0.0
            // "your application dated 21.08.2026 … a loan is sanctioned": the date belongs to the application.
            // "a rebate is allowed if the full amount is paid by 31/07": the last day for the rebate.
            val lastDay = "end" in ideas && "due" in have && "end" !in have && rest.any { w -> label.words.any { alike(it, w) } }
            if (!lastDay && ideas.isNotEmpty() && (have - WEAK - ideas).isNotEmpty() && ideas.none { it in have || it in WEAK }) return@mapNotNull null
            // "5% off if paid by 31/07": a date with a condition is not the one that holds for everybody.
            if (Regex("(?i)\\b(if|rebate|discount)\\b").containsMatchIn(d.sentence.take(d.sentence.indexOf(d.text).coerceAtLeast(0))) && rest.none { w -> said(d.sentence).words.any { alike(it, w) } }) score -= 1.6
            for (i in ideas) score += when {
                i == "end" && "due" in have && "end" !in have && rest.isNotEmpty() && rest.any { w -> around.words.any { alike(it, w) } } -> 1.6
                i in have -> 3.0
                // "Annual Examination Date Sheet" over a list of subjects and dates.
                d.line.listed && rest.isNotEmpty() && i == "exam" && p.lines.take(12).any { l -> l.block.locator.table == null && i in said(l.text).ideas } -> 1.0
                i in around.ideas && (i in WEAK || !d.line.listed && otherDates(d, p) == 0) -> if (i in WEAK) .5 else 1.6
                i in WEAK || i == "buy" && d.line.listed -> -.4
                else -> return@mapNotNull null
            }
            for (w in rest) score += when {
                label.words.any { alike(it, w) } -> 1.5
                around.words.any { alike(it, w) } -> if (d.line.listed) 1.5 else 1.0
                // "When was the car registered?" on a paper that never says "car": it names what the paper is about.
                !inPaper(w, p) && w in NAMED_THINGS && !about(w, p) -> return@mapNotNull null
                !inPaper(w, p) && ideas.any { it !in WEAK } -> if (about(w, p) || w in THINGS || w in PAPER_WORDS) 0.0 else return@mapNotNull null
                w in THINGS || about(w, p) -> -.2
                // "When did Aarav pay?" on Aarav's own receipt. Any other word the paper uses elsewhere means some other date was asked for.
                // "When was the cylinder delivered?" beside a plain "Delivery Date": the word belongs to no other date and picks no record.
                ideas.any { it !in WEAK } && ideas.all { it in label.ideas || it in WEAK } && label.words.isEmpty() && !elsewhere(w, d, dates, p) -> -.3
                ideas.any { it !in WEAK } && p.pairs.any { f -> HOLDER_LABEL.matches(f.label.trim()) && Text.contentTokens(f.value).any { alike(it, w) } } -> -.2
                else -> return@mapNotNull null
            }
            if (papers.isNotEmpty() && label.words.any { it in papers }) score += .4
            // "Date" beats "Cheque date" when nobody said cheque; another purpose altogether is another date.
            // The words right before a date in a sentence belong to it; they are no label of some other date.
            val prose = d.near == Near.INLINE && d.line.block.kind == BlockKind.PARAGRAPH && d.label.split(' ').size > 5
            if (!lastDay && !(prose && ideas.isEmpty())) score -= .35 * label.words.count { l -> l !in PAPER_WORDS && l !in THINGS && l.none(Char::isDigit) && rest.none { alike(it, l) } }.coerceAtMost(3)
            if (!lastDay) score -= (if (ideas.isEmpty()) .3 else .8) * (have - ideas - WEAK).count { !("due" in have && "by" in ideas && it == "due") && !("due" in ideas && it == "paid") && !(it == "sign" || it == "hold" || it == "report") }.coerceAtMost(2)
            if ("previous" in have && "previous" !in ideas) score -= 1.5
            if ("next" in have && "next" !in ideas) score -= 1.5
            if ("previous" in ideas && "previous" !in have) score -= .8
            Fit(d, score)
        }.filter { it.score >= .9 }.sortedByDescending { it.score }
        val top = fits.firstOrNull() ?: return null
        val rivals = fits.filter { it.score > top.score - .3 && it.d.date != top.d.date }
        return top.d.takeIf { rivals.isEmpty() }
    }

    /** A word that goes with another date, or names one of several records ("Asset: Fridge", "Asset: Laptop"). */
    private fun elsewhere(w: String, d: DateAt, dates: List<DateAt>, p: PaperFacts) =
        dates.any { o -> o.date != d.date && (said(o.label).words + said(o.sentence).words).any { alike(it, w) } } ||
            p.pairs.filter { f -> Text.contentTokens(f.value).any { alike(it, w) } }.any { f -> f.value.length < 60 && app.smartconvo.engine.math.DateFinder.all(f.value).isEmpty() && p.pairs.any { it.label == f.label && it.value != f.value } }

    /** "on Friday, 12th February 2027" on a line of its own closes a sentence begun above it: "… on the wedding of their daughter". */
    private fun invited(rest: Set<String>, p: PaperFacts): DateAt? {
        if (rest.isEmpty()) return null
        return p.dates.filter { d -> !d.line.listed && Regex("(?i)^\\W*on\\b").containsMatchIn(d.line.text) && (d.line.text.trim().length < d.text.length + 22 || Regex("(?i)^,?\\s*at\\b").containsMatchIn(d.line.text.substringAfter(d.text)) && d.line.text.length < 110) }.singleOrNull()?.takeIf { d ->
            val before = p.lines.take(d.line.index).takeLast(10).takeLastWhile { !it.text.trim().endsWith(".") || HONORIFIC.containsMatchIn(it.text.trim()) }
            rest.all { w -> before.any { l -> said(l.text).words.any { alike(it, w) } } || about(w, p) }
        }
    }

    private fun otherDates(d: DateAt, p: PaperFacts) = p.dates.count { it !== d && it.line.block === d.line.block && it.sentence == d.sentence && it.date != d.date }

    /** The date that opens a "from … to …". */
    private fun opensRange(d: DateAt, p: PaperFacts) = p.dates.any { it.rangeEnd && it.line === d.line && it.from > d.from } || Regex("(?i)\\bfrom( the)?$|\\bfrom [\\d:]+( hrs)?( of)?$").containsMatchIn(d.lead)

    /** "… must clear them by 20/10/2026", "valid till 25th August": the word right before the date says what it is for. */
    private fun leadIdea(d: DateAt): String? = when {
        Regex("(?i)\\b(on or before|before|by|not later than|latest by)( the)?$").containsMatchIn(d.lead) -> "due"
        Regex("(?i)\\b(till|until|upto|up to)( the)?$").containsMatchIn(d.lead) -> "end"
        Regex("(?i)\\b(from|commencing|starting|w\\.?e\\.?f\\.?|with effect from)( the| on)?$").containsMatchIn(d.lead) -> "start"
        Regex("(?i)\\b(dated|dt\\.?|on this( the)?|this)$").containsMatchIn(d.lead) -> "issue"
        else -> null
    }

    /** The paper's own date: by its name ("Bill Date"), a plain "Date" or "Dated", the opening of a deed, or the only date there is. */
    private fun paperDate(papers: Set<String>, p: PaperFacts, buying: Boolean): DateAt? {
        val free = p.dates.filter { !it.line.listed }
        val of = free.associateWith { said(it.label) }
        fun plain(s: Said) = s.words.isEmpty() && s.ideas.all { it in WRITTEN }
        val byName = free.filter { d -> of.getValue(d).let { s -> d.near != null && s.words.isNotEmpty() && s.words.all { it in PAPER_WORDS } && s.ideas.all { it in WRITTEN } && !d.rangeEnd } && d.label.split(' ').size <= 5 }
        byName.filter { d -> papers.isNotEmpty() && of.getValue(d).words.any { it in papers } }.let { one(it)?.let { d -> return d } }
        val plainly = free.filter { d -> d.near != null && d.label.isNotBlank() && plain(of.getValue(d)) && !d.rangeEnd && PLAIN_LABEL.containsMatchIn(d.label) }
        val opening = p.lines.size.let { n -> free.filter { d -> d.line.index < maxOf(25, n / 6) && OPENING.containsMatchIn(d.lead + " ") && !d.rangeEnd && !NOT_OPENING.containsMatchIn(d.sentence.take(d.sentence.indexOf(d.text).coerceAtLeast(0)).takeLast(60)) } }
        if (isDeed(p)) opening.firstOrNull()?.let { return it }
        plainly.firstOrNull()?.takeIf { f -> f.line.index < maxOf(30, p.lines.size / 2) || one(plainly) != null }?.let { return it }
        if (papers.isEmpty() || byName.size == 1) one(byName.filter { d -> of.getValue(d).words.none { it == "order" } })?.let { return it }
        opening.firstOrNull()?.let { return it }
        val bare = free.filter { d -> !d.rangeEnd && (d.near == null || of.getValue(d).let { s -> s.ideas.all { it in WRITTEN || it == "buy" } && (d.timed || d.near != Near.INLINE || s.words.isEmpty()) }) && leadIdea(d) !in setOf("due", "end", "start") }
        // A till prints the time beside the date of the sale.
        one(bare.filter { it.timed })?.let { return it }
        one(bare)?.let { return it }
        bare.firstOrNull { it.line.index < 15 && it.near == null && it.line.text.trim().length < it.text.length + 22 }?.let { return it }
        // A letter's date stands above "Dear Sir" or the subject, whatever is printed beside it.
        p.lines.firstOrNull { GREETING.containsMatchIn(it.text) }?.let { g -> one(p.dates.filter { d -> d.line.index < g.index && !d.rangeEnd && said(d.label).ideas.all { it in WRITTEN || it == "register" } && leadIdea(d) !in setOf("due", "end", "start") }) }?.let { return it }
        // The only date on the paper, when its label doesn't say it is some other date.
        return one(p.dates)?.takeIf { d -> val s = said(d.label + " " + d.lead); !d.line.listed && s.ideas.none { it in OTHER_DATE } && leadIdea(d) !in setOf("due", "end") }
    }

    private fun one(ds: List<DateAt>): DateAt? = ds.firstOrNull()?.takeIf { f -> ds.all { it.date == f.date } }

    private fun period(q: String, p: PaperFacts): AnswerRecord? {
        RANGE_VALUE.let { re -> p.pairs.firstOrNull { PERIOD_LABEL.containsMatchIn(it.label) && (re.containsMatchIn(it.value) || app.smartconvo.engine.math.DateFinder.all(it.value).size == 2) } }
            ?.let { return pair(it, p) }
        val end = p.dates.filter { it.rangeEnd && !it.line.listed }.let { one(it) } ?: return null
        return answered(end.line.text.trim(), listOf(cite(p.doc, end.line.block)))
    }

    /** "… for a period of 11 (eleven) months commencing from 01.07.2026": the end is worked out, and the working is shown. */
    private fun endFromTerm(p: PaperFacts, rest: Set<String> = emptySet()): AnswerRecord? {
        // "valid for 90 days from the date of issue", "warranty: 1 year … from the date of purchase"
        val runs = p.lines.mapNotNull { l -> val s = sentenceOf(l); RUNS_FROM.find(s)?.let { Triple(l, s, it) } }.distinctBy { it.second }
        runs.singleOrNull()?.let { (l, _, m) ->
            val from = if (m.groupValues[1].startsWith("purchase", true)) one(p.dates.filter { "buy" in said(it.label).ideas }) ?: paperDate(emptySet(), p, buying = true) else paperDate(emptySet(), p, buying = false)
            // "1 year on the product and 10 years on the compressor": the length that goes with the word asked about.
            val parts = m.value.split(Regex("(?i)\\band\\b|,|;")).filter { LENGTH.containsMatchIn(it) }
            val len = (if (parts.size < 2) m.value else parts.singleOrNull { part -> rest.any { part.contains(it.take(5), true) && parts.count { o -> o.contains(it.take(5), true) } == 1 } })?.let { LENGTH.find(it) }
            if (from != null && len != null) return lasting(from, len, l, p)
        }
        val hits = p.dates.filter { !it.rangeEnd && (leadIdea(it) == "start" || "start" in said(it.sentence).ideas) }.mapNotNull { d -> LENGTH.find(d.sentence)?.let { d to it } }
        val (d, m) = hits.firstOrNull()?.takeIf { hits.all { h -> h.first.date == it.first.date } } ?: return null
        return lasting(d, m, d.line, p)
    }

    private fun lasting(d: DateAt, m: MatchResult, term: PaperFacts.Line, p: PaperFacts): AnswerRecord? {
        val n = m.groupValues[1].toLongOrNull() ?: NUMBERS.indexOf(m.groupValues[1].lowercase()).takeIf { it >= 0 }?.toLong() ?: return null
        val unit = m.groupValues[2].lowercase()
        val after = when { unit.startsWith("y") -> d.date.plusYears(n); unit.startsWith("m") -> d.date.plusMonths(n); unit.startsWith("w") -> d.date.plusWeeks(n); else -> d.date.plusDays(n) }
        val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)
        val end = after.minusDays(1).format(fmt)
        val text = "$end: $n ${unit.trimEnd('s')}${if (n == 1L) "" else "s"} from ${d.date.format(fmt)}."
        return AnswerRecord(Outcome.CALCULATED, text, text, citations = listOf(cite(p.doc, term.block), cite(p.doc, d.line.block)).distinct(), calculation = listOf("${d.date.format(fmt)} + $n ${unit.trimEnd('s')}s, less a day = $end"))
    }

    private fun time(q: String, p: PaperFacts): AnswerRecord? {
        val asked = said(q.replace(Regex("(?i)what time|at what|timings?"), " "))
        val rest = asked.words - papersIn(asked.words)
        class At(val line: PaperFacts.Line, val text: String, val from: Int, val score: Double)
        val hits = p.lines.flatMap { l ->
            CLOCK.findAll(l.text).map { m ->
                val near = l.text.substring(0, m.range.first).split(Regex("\\s{3,}|\\|")).last()
                val own = p.pairs.filter { it.line === l && it.near != Near.INLINE }
                val side = own.firstOrNull { l.start + m.range.first in it.from until it.from + it.value.length }?.label?.takeIf { own.size > 1 } ?: if (near.any(Char::isLetter)) near else own.firstOrNull()?.label.orEmpty()
                val s = said(side + " " + if (l.block.kind == BlockKind.CELL) "" else sentenceOf(l))
                val label = said(side + if ("start" in asked.ideas && Regex("(?i)\\bfrom\\W*$").containsMatchIn(l.text.substring(0, m.range.first))) " starts" else "")
                val hitsI = asked.ideas.count { it in label.ideas } * 2.0 + asked.ideas.count { it !in label.ideas && it in s.ideas }
                val hitsW = rest.count { w -> s.words.any { alike(it, w) } }
                val lost = asked.ideas.count { it !in s.ideas && it !in WEAK } + rest.count { w -> s.words.none { alike(it, w) } && inPaper(w, p) && w !in THINGS }
                // A time under or beside its own label is surer than one in a sentence.
                At(l, m.value, l.start + m.range.first, (if ((own.isNotEmpty() || l.block.kind == BlockKind.FIELD) && hitsI >= 2) .5 else .0) + hitsI + hitsW - 1.5 * lost)
            }.toList()
        }.filter { it.score >= 1 }.sortedByDescending { it.score }
        // The only time on a paper about just that: "Appointment Date: 08/01/2027   Slot: 11:15 AM".
        val top = hits.firstOrNull() ?: p.lines.flatMap { l -> CLOCK.findAll(l.text).map { l to it }.toList() }.singleOrNull()
            ?.takeIf { asked.words.isNotEmpty() && asked.words.all { about(it, p) } && asked.ideas.isEmpty() }?.let { (l, m) -> At(l, m.value, l.start + m.range.first, 1.0) } ?: return null
        val same = hits.filter { it.score == top.score }
        if (same.any { it.line !== top.line && it.text != top.text }) return null
        val line = top.line.text.trim()
        val label = p.pairs.firstOrNull { it.line === top.line && it.near != Near.INLINE }?.label
        return answered(if (label != null && line.length < 30) "$label: $line" else if (line.length <= 160) line else "${top.text}.", listOf(cite(p.doc, top.line.block)))
    }

    private fun sentenceOf(l: PaperFacts.Line) = (l.block.text.takeIf { it.length < 400 } ?: l.text).replace('\n', ' ')

    // ---------------------------------------------------------------- amounts

    /** What the paper comes to: "How much do I have to pay?", "What is the total fare?". */
    private fun total(q: String, p: PaperFacts): AnswerRecord? {
        if (!TOTAL_Q.containsMatchIn(q) || NOT_TOTAL_Q.containsMatchIn(q)) return null
        val asked = if (Regex("(?i)\\b(in total|altogether|in all)$").containsMatchIn(q)) emptySet() else Text.contentTokens(q).filter { it !in TOTAL_WORDS && it !in PAPER_WORDS && it !in FILLER }.toSet()
        class Sum(val f: Labelled, val money: String, val rank: Int)
        val sums = p.pairs.filter { !it.line.listed || TOTALISH.containsMatchIn(it.label) }.mapNotNull { f ->
            val m = MONEY.find(f.value)?.takeIf { it.range.first <= 6 } ?: return@mapNotNull null
            val label = f.label.lowercase().replace(Regex("[*:]"), " ").replace(Regex("\\s+"), " ").trim()
            if (NOT_TOTAL.containsMatchIn(label) && !INCLUSIVE.containsMatchIn(label)) return@mapNotNull null
            val base = TOTALS.indexOfFirst { it.containsMatchIn(label) }.takeIf { it >= 0 } ?: return@mapNotNull null
            // "What is the total premium?": the label must say premium when some total does.
            val own = Text.contentTokens(label).toSet()
            val named = asked.count { a -> own.any { alike(it, a) } }
            if (Regex("[.,]\\d{2}\\b|\\d,\\d{3}|(?i:rs|rm|inr|₹|\\$)").find(f.value) == null && f.near != Near.LEFT) return@mapNotNull null
            Sum(f, m.value.trim(), base * 2 - named * 6)
        }.toMutableList()
        if (sums.isEmpty()) return null
        if (sums.any { (amount(it.money) ?: 0.0) != 0.0 }) sums.removeAll { amount(it.money) == 0.0 }
        if (asked.any { a -> sums.none { s -> Text.contentTokens(s.f.label).any { alike(it, a) } } && a !in THINGS }) return null
        val top = sums.minOf { it.rank }
        val best = sums.filter { it.rank == top }
        val pick = best.first().takeIf { f -> best.all { amount(it.money) == amount(f.money) } }
            // The same words twice (a page total, then the bill's): the larger covers the smaller. Past two values nothing is certain.
            ?: best.takeIf { b -> b.map { amount(it.money) }.distinct().size == 2 }?.maxByOrNull { amount(it.money) ?: 0.0 } ?: return null
        settled(pick.f, amount(pick.money), p)?.let { (f, m) -> return answered("${f.label}: $m", listOf(cite(p.doc, f.line.block))).copy(rawValue = m) }
        return answered("${pick.f.label}: ${pick.money}", listOf(cite(p.doc, pick.f.line.block))).copy(rawValue = pick.money)
    }

    /**
     * "Total 31.47, rounding -0.02, total 31.45": the sum after the printed rounding is what was paid, when the paper prints it. The same
     * holds for the cash handed over less the change.
     */
    private fun settled(f: Labelled, total: Double?, p: PaperFacts): Pair<Labelled, String>? {
        if (total == null) return null
        val named = p.pairs.mapNotNull { x -> MONEY.find(x.value)?.takeIf { it.range.first <= 6 }?.let { Triple(x, it.value.trim(), amount(it.value) ?: return@mapNotNull null) } }
        val adjust = named.filter { ROUNDING.containsMatchIn(it.first.label) && it.third > 0 && it.third < 1 }.map { it.third }.toSet()
        val given = named.filter { TENDERED.containsMatchIn(it.first.label) }.map { it.third }.toSet()
        val back = named.filter { CHANGE.containsMatchIn(it.first.label) }.map { it.third }.toSet()
        fun near(a: Double, b: Double) = kotlin.math.abs(a - b) < .004
        val paid = given.flatMap { g -> back.map { g - it } }
        // The adjusted sum must itself be printed, and be the rounder of the two.
        fun rounder(v: Double) = Math.round(v * 100) % 5 == 0L && Math.round(total * 100) % 5 != 0L || Math.round(v * 100) % 100 == 0L && Math.round(total * 100) % 100 != 0L
        val hit = named.filter { x -> !near(x.third, total) && kotlin.math.abs(x.third - total) < 1 && rounder(x.third) && (adjust.any { near(kotlin.math.abs(x.third - total), it) } || paid.any { near(it, x.third) && kotlin.math.abs(x.third - total) < .06 }) }
        val v = hit.map { it.third }.distinct().singleOrNull() ?: return null
        return hit.first { it.third == v }.let { it.first to it.second }
    }

    private fun amount(s: String) = Regex("\\d[\\d,]*(?:\\.\\d+)?").find(s)?.value?.replace(",", "")?.toDoubleOrNull()

    // ---------------------------------------------------------------- any labelled value

    /** "What is the PNR number?", "How many units were used?": the value printed under exactly what was asked. */
    private fun labelled(q: String, p: PaperFacts, exact: Boolean = false): AnswerRecord? {
        val m = ASKS.find(q) ?: return null
        val phrase = q.substring(m.range.last + 1)
        if (Regex("(?i)\\b(and|or|if|when|per(?! (night|month|day|week|year|person|head))|than|more|less|between|average|highest|lowest|most|least|each|every|all)\\b").containsMatchIn(phrase)) return null
        val all = ideaWords(phrase)
        val wantsNumber = NUMBER_Q.containsMatchIn(q); val wantsMoney = Regex("(?i)^how much|\\b(amount|price|cost|fee|fees|charges?|premium|salary|pay|rent|fare)\\b").containsMatchIn(q)
        val asked = all.filter { it !in PAPER_WORDS || all.size == 1 || wantsNumber }.toSet()
        if (asked.isEmpty() || asked.size > 5 || !wantsNumber && asked.all { it in TOTAL_WORDS }) return null
        class Fit(val f: Labelled, val score: Double)
        val fits = p.pairs.filter { !it.line.listed && it.value.length <= 160 && it.value.any(Char::isLetterOrDigit) }.mapNotNull { f ->
            val inner = BRACKETED.find(f.label)?.groupValues?.get(1)?.lowercase()
            if (inner != null && asked.size == 1 && asked.first() == inner) return@mapNotNull Fit(f, 2.0 - f.near.ordinal * .1)
            // A date is not a number, an amount or a name: "Bill Date" never answers "bill number".
            if (DATE_LABEL.containsMatchIn(f.label) || app.smartconvo.engine.math.DateFinder.all(f.value).any { it.range.count() >= f.value.trim().length - 6 }) return@mapNotNull null
            val own = ideaWords(f.label)
            if (own.isEmpty() || f.label.split(' ').size > 6) return@mapNotNull null
            val missing = asked.filter { a -> own.none { same(it, a) } && !initials(a, f.label) }
            val extra = own.filter { o -> asked.none { same(it, o) } && all.none { same(it, o) } }
            // Words of the question that only say what paper it is ("the car number") may be left over; anything else may not.
            if (missing.any { it !in THINGS } || missing.size >= asked.size) return@mapNotNull null
            if (extra.size > 1 || extra.any { it in TURNS }) return@mapNotNull null
            if (HOW_MUCH.containsMatchIn(q) && !wantsNumber && MONEY.find(f.value)?.takeIf { it.range.first <= 6 } == null) return@mapNotNull null
            if (wantsNumber && f.value.none(Char::isDigit) || wantsMoney && !wantsNumber && f.value.none(Char::isDigit)) return@mapNotNull null
            if (wantsMoney && !wantsNumber && Regex("^\\W*\\d{9,}|^[A-Z]{2,}[-/]?\\d").containsMatchIn(f.value)) return@mapNotNull null
            if (wantsMoney && !wantsNumber && Regex("(?i)\\b(no|number|code|id)\\b\\W*$").containsMatchIn(f.label)) return@mapNotNull null
            if (LIST_ITEM.containsMatchIn(f.value)) return@mapNotNull null
            if (f.value.none(Char::isDigit) && LABEL_TAIL.containsMatchIn(f.value.trim())) return@mapNotNull null
            if (PaperFacts.labelish(f.value) && f.value.trim().endsWith(":")) return@mapNotNull null
            Fit(f, 2.0 - missing.count { it != "amount" } * .5 - extra.count { it !in PLAIN_EXTRA } * .6 - (if (Regex("(?i)\\btotal\\b").containsMatchIn(f.label) && !Regex("(?i)\\btotal\\b").containsMatchIn(q)) .4 else .0) - f.near.ordinal * .1)
        }.sortedByDescending { it.score }
        val top = fits.firstOrNull() ?: return null
        if (fits.any { it.score > top.score - .05 && norm(it.f.value) != norm(top.f.value) }) return null
        if (HOW_MUCH.containsMatchIn(q) && inItems(top.f, p)) return null
        // Overruling another reader takes the asked words themselves as the label, with one value beside or under it.
        if (exact && (top.score < 1.75 || inItems(top.f, p))) return null
        return pair(top.f, p)
    }

    /** "Cordless drill | 1 | 3,450.00": in a row with several figures the one beside the name is not known to be the one asked for. */
    private fun inItems(f: Labelled, p: PaperFacts): Boolean {
        val c = f.line.block.locator
        if (c.table == null || f.near == Near.INLINE) return false
        return p.lines.count { val o = it.block.locator; it.page == f.line.page && o.table == c.table && o.row == c.row && it !== f.line && it.block !== f.line.block && PaperFacts.VALUE_ONLY.matches(it.text.trim()) && norm(it.text) != norm(f.value) } > 0
    }

    /** "How was it paid?" and "Why was it returned?": the one value printed as the mode of payment, or as the reason. */
    private fun named(q: String, p: PaperFacts): AnswerRecord? {
        val want = if (HOW_PAID_Q.containsMatchIn(q)) PAID_BY else if (WHY_Q.containsMatchIn(q)) REASON else return null
        val hits = p.pairs.filter { f -> !f.line.listed && want.matches(f.label.trim()) && f.value.count(Char::isLetter) >= 2 && f.value.length < 120 }
        return hits.firstOrNull()?.takeIf { f -> hits.all { norm(it.value) == norm(f.value) } }?.let { pair(it, p) }
    }

    /** "How much was invested?", "how much was deposited?": the sum the paper calls the principal, or plainly the amount. */
    private fun putIn(q: String, p: PaperFacts): AnswerRecord? {
        if (!PUT_IN_Q.containsMatchIn(q)) return null
        val hits = p.pairs.filter { f -> !f.line.listed && PRINCIPAL.matches(f.label.trim()) && MONEY.find(f.value)?.range?.first?.let { it <= 6 } == true }
        return hits.firstOrNull()?.takeIf { f -> hits.all { amount(it.value) == amount(f.value) } }?.let { pair(it, p) }
    }

    /** "How many marks in mathematics?": the subject's row, under the title that says it is the mark obtained. */
    private fun marks(q: String, p: PaperFacts): AnswerRecord? {
        val subject = Text.contentTokens(MARKS_Q.find(q)!!.groupValues[1]).filter { it !in FILLER }
        if (subject.isEmpty()) return null
        val cells = p.lines.filter { it.block.locator.table != null }
        val row = cells.filter { c -> val own = Text.contentTokens(c.text); own.size <= subject.size + 1 && subject.all { w -> own.any { same(it, w) } } }.singleOrNull() ?: return null
        val at = row.block.locator
        val head = cells.filter { val o = it.block.locator; it.page == row.page && o.table == at.table && (o.row ?: 0) < (at.row ?: 0) && OBTAINED.containsMatchIn(it.text) && !Regex("(?i)\\bmax").containsMatchIn(it.text) }.singleOrNull() ?: return null
        val cell = cells.singleOrNull { val o = it.block.locator; it.page == row.page && o.table == at.table && o.row == at.row && o.column == head.block.locator.column }?.takeIf { it.text.any(Char::isDigit) } ?: return null
        return answered("${row.text.trim()}: ${cell.text.trim()} (${head.text.trim()}).", listOf(cite(p.doc, row.block), cite(p.doc, cell.block))).copy(rawValue = cell.text.trim())
    }

    /** An amount named only in a sentence: "Your annual cost to company will be Rs. 14,40,000". */
    private fun stated(q: String, p: PaperFacts): AnswerRecord? {
        val m = ASKS.find(q) ?: return null
        if (!Regex("(?i)^how much|\\b(amount|price|cost|fee|fees|charges?|premium|salary|rent|fare|ctc|package|deposit)\\b").containsMatchIn(q) || TOTAL_Q.containsMatchIn(q)) return null
        val asked = ideaWords(q.substring(m.range.last + 1)).filter { it !in PAPER_WORDS && it != Text.stem("amount") }.toSet()
        if (asked.isEmpty() || asked.size > 4) return null
        val hits = p.doc.blocks.filter { it.kind != BlockKind.CELL && it.text.length > 30 }.flatMap { b ->
            val t = b.text.replace('\n', ' ')
            CURRENCY.findAll(t).filter { c ->
                val lead = t.substring(0, c.range.first).split(Regex("[.;]\\s|,\\s")).last().trim().split(Regex("\\s+")).takeLast(8).joinToString(" ")
                val own = ideaWords(lead)
                asked.all { a -> own.any { same(it, a) } } && LINK.containsMatchIn(lead) && own.none { it in TURNS }
            }.map { b to it }.toList()
        }
        val (b, c) = hits.firstOrNull()?.takeIf { h -> hits.all { amount(it.second.value) == amount(h.second.value) } } ?: return null
        return answered("${c.value.trim()}: \"${b.text.replace('\n', ' ').let { t -> app.smartconvo.engine.index.Text.sentences(t).firstOrNull { c.range.first in it }?.let { t.substring(it) } ?: t }.trim()}\"", listOf(cite(p.doc, b, c.range.first, c.range.last + 1))).copy(rawValue = c.value.trim())
    }

    /** "How much did I spend at Big Bazaar?": the rows that name the place, when each holds one amount. */
    private fun spentAt(q: String, p: PaperFacts): AnswerRecord? {
        val who = Text.contentTokens(SPENT_Q.find(q)!!.groupValues[1]).filter { it !in FILLER }
        if (who.isEmpty()) return null
        val rows = p.lines.filter { it.block.locator.table != null && it.listed }.groupBy { listOf(it.page, it.block.locator.table, it.block.locator.row) }.values
            .filter { r -> val own = r.flatMap { Text.contentTokens(it.text) }; who.all { w -> own.any { same(it, w) } } }
        val sums = rows.map { r -> r.filter { app.smartconvo.engine.math.DateFinder.all(it.text).isEmpty() && PaperFacts.VALUE_ONLY.matches(it.text.trim()) }.singleOrNull() ?: return null }
        if (sums.size != 1 || Regex("(?i)\\bcr\\b").containsMatchIn(sums[0].text)) return null
        return answered("${sums[0].text.trim()}: ${rows[0].joinToString(" ") { it.text.trim() }}.", rows[0].map { cite(p.doc, it.block) }.distinct()).copy(rawValue = null)
    }

    /** "Where is the exam centre?", "Where will the meeting be held?": a labelled place, or the sentence that says where. */
    private fun where(q: String, p: PaperFacts): AnswerRecord? {
        val asked = ideaWords(q.replace(WHERE_Q, " ").replace(Regex("(?i)\\bborn\\b"), "birth"))
        val held = Regex("(?i)\\b(happen(ed)?|occur(red)?|took place|wedding|marriage|offence|accident|interview|exam|held|take place|organi[sz]ed|conducted|camp|meeting|event|function|ceremony|venue)\\b").containsMatchIn(q)
        val at = p.pairs.filter { f -> !f.line.listed && f.value.count(Char::isLetter) >= 4 && f.value.length <= 100 && ideaWords(f.label).let { l -> l.isNotEmpty() && (l - PLACE_TOKENS).let { w -> w.all { o -> asked.any { same(it, o) } } && (w.isNotEmpty() || l.all { it in asked }) } && PLACE_LABEL.containsMatchIn(f.label) || held && Regex("(?i)^(venue|place|location)$").matches(f.label.trim()) } }
        at.firstOrNull()?.takeIf { f -> at.all { norm(it.value) == norm(f.value) || it.near.ordinal > f.near.ordinal } }?.let { return pair(it, p) }
        if (!held) return null
        // An invitation gives the place on a line of its own: "at Raj Mahal Gardens, Civil Lines, Jabalpur".
        p.lines.filter { INVITED_AT.containsMatchIn(it.text.trim()) && it.text.length < 120 }.singleOrNull()?.takeIf { l -> p.lines.take(l.index).takeLast(12).any { x -> Text.contentTokens(x.text).any { w -> asked.any { same(it, w) } } } }?.let { return answered("${INVITED_AT.find(it.text.trim())!!.groupValues[1]}.", listOf(cite(p.doc, it.block))) }
        val said = p.dates.filter { Regex("(?i)\\b(held|take place|takes place|scheduled)\\b.*\\b(at|in)\\b(?!\\s*\\d)").containsMatchIn(it.sentence) }.map { it.sentence.trim() to it }.distinctBy { it.first }
        val (s, d) = said.firstOrNull()?.takeIf { said.size == 1 || "previous" !in said(it.first).ideas } ?: return null
        return answered(s, listOf(cite(p.doc, d.line.block)))
    }

    private fun pair(f: Labelled, p: PaperFacts): AnswerRecord {
        val v = f.value.trim().trimEnd(',', ';', ':')
        return answered("${f.label}: $v", listOf(cite(p.doc, f.line.block))).copy(field = null, rawValue = v)
    }

    private fun norm(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
    private fun same(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 5 && (a.startsWith(b) || b.startsWith(a)))
    private fun initials(a: String, label: String) = a.length in 2..5 && label.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() && it.lowercase() !in setOf("of", "the", "and", "s") }.let { it.size == a.length && it.joinToString("") { w -> w.take(1) }.lowercase() == a }

    /** Content words, with the names one thing goes by brought together: "designation", "position" and "job title". */
    private fun ideaWords(s: String): Set<String> {
        var t = " " + s.lowercase().replace('’', '\'').replace(Regex("'s\\b"), "") + " "
        for ((re, to) in ONE_NAME) t = re.replace(t, " $to ")
        return Text.tokens(t).filter { it !in FILLER && it !in LABEL_FILLER && it.length > 1 && it !in Text.STOPWORDS || it == "number" }.toSet().let { if (it.size > 1) it - "number" else it }
    }

    private fun inPaper(w: String, p: PaperFacts) = p.lines.any { l -> l.text.contains(w.take(5), true) && Text.tokens(l.text).any { alike(it, w) } }
    private fun inPaperLabel(w: String, p: PaperFacts) = p.pairs.any { f -> ideaWords(f.label).any { same(it, w) } }

    // ---------------------------------------------------------------- who

    private fun issuer(q: String, p: PaperFacts): AnswerRecord? {
        if (!ISSUER_Q.containsMatchIn(q)) return null
        val top = p.lines.filter { it.page == p.lines.first().page }.take(14)
        // A name and its address may share one line: what matters is the part up to "Sdn Bhd" or "Pvt Ltd".
        fun nameIn(t: String) = ENDS_NAME.find(t)?.let { t.substring(0, it.range.last + 1) } ?: t
        val named = top.filter { l -> val t = nameIn(l.text); ORG.containsMatchIn(t) && !NOT_ORG.containsMatchIn(t) && !HEADINGS.containsMatchIn(t) && ':' !in t && t.count(Char::isLetter) >= 4 }
        val first = top.firstOrNull { l -> val t = l.text.trim(); t.count(Char::isLetter) >= 4 && t.count(Char::isLetter) > t.count(Char::isDigit) * 2 && !NOT_ORG.containsMatchIn(t) && !HEADINGS.containsMatchIn(t) && ':' !in t && !TITLES.matches(PaperFacts.tidy(t)) }
        val hit = named.firstOrNull()?.takeIf { n -> first == null || n.index <= first.index + 4 } ?: first ?: return null
        // A long name breaks over two or three lines: the business words end it.
        val parts = mutableListOf(hit)
        if (first != null && first !== hit && first.index == hit.index - 1 && !ENDS_NAME.containsMatchIn(first.text) && BROKEN.containsMatchIn(hit.text.trim())) parts.add(0, first)
        while (parts.size < 3 && !ENDS_NAME.containsMatchIn(parts.last().text)) {
            val next = p.lines.getOrNull(parts.last().index + 1) ?: break
            if (ENDS_NAME.containsMatchIn(next.text) && !NOT_ORG.containsMatchIn(next.text) && next.text.length < 45 && ':' !in next.text || BROKEN.containsMatchIn(next.text.trim())) parts += next else break
        }
        var name = parts.joinToString(" ") { it.text.trim() }.replace(Regex("\\s+"), " ")
        ENDS_NAME.find(name)?.let { m -> name = name.substring(0, m.range.last + 1) + Regex("^\\s*\\([^)]*[A-Za-z][^)]*\\)").find(name.substring(m.range.last + 1))?.value?.takeIf { it.none(Char::isDigit) }.orEmpty() }
        name = name.replace(Regex("\\s*\\((?=[^)]*\\d)[^)]*\\)?\\s*$"), "").split(Regex("\\s{3,}|\\t|\\|")).first().trim().trim(',', '-', '*', ' ')
        return answered("$name.", parts.map { cite(p.doc, it.block) }.distinct())
    }

    private fun person(q: String, p: PaperFacts): AnswerRecord? {
        SIGNED_Q.find(q)?.let { return signer(p) }
        // "Contact: Shri Mangal Uikey, 70001 22984"
        if (Regex("(?i)^(who is the contact( person)?|who (should|do|can) (i|we) contact|what is the name of the contact person)$").containsMatchIn(q)) p.pairs.filter { Regex("(?i)(contact|contact person|contact name|for (queries|details),? contact)").matches(it.label.trim()) }
            .mapNotNull { f -> f.value.split(Regex("[,(]|\\s(?=[+\\d])")).first().trim().takeIf(::isPerson)?.let { f to it } }.let { cs -> cs.firstOrNull()?.takeIf { c -> cs.all { it.second == c.second } }?.let { (f, n) -> return answered("$n.", listOf(cite(p.doc, f.line.block))) } }
        // "Who took the loan?" is the borrower, "who booked it?" the customer.
        Regex("(?i)^who (?:has )?(?:took|taken|borrowed|availed)\\b.*\\bloan$").find(q)?.let { return person("who is the borrower", p) }
        // "From: Meera Handicrafts" on a parcel or a money slip.
        if (SENT_Q.containsMatchIn(q)) p.pairs.filter { f -> SENDER.matches(f.label.trim()) && f.value.count(Char::isLetter) >= 4 && !SENDER.matches(f.value.trim()) && !f.value.trim().equals("to", true) && app.smartconvo.engine.math.DateFinder.all(f.value).isEmpty() }
            .let { fs -> fs.firstOrNull()?.takeIf { f -> fs.all { norm(it.value) == norm(f.value) } }?.let { return pair(it, p) } }
        ROLE_Q.find(q)?.let { m ->
            val many = PLURAL_Q.containsMatchIn(q)
            val role = m.groupValues[1].lowercase().let { if (many) it.removeSuffix("s") else it }
            if (many) roster(p)?.let { return it }
            // The name printed over its title: "Joaquim Fernandes / Hon. Secretary".
            if (TITLE_ROLE.containsMatchIn(role)) p.lines.filter { Regex("(?i)^(?:(?:the|hon\\.?|honorary|general|joint|chief|senior)\\s+)*" + Regex.escape(role) + "\\b").containsMatchIn(it.text.trim()) && it.text.length < 60 }
                .firstNotNullOfOrNull { t -> p.lines.getOrNull(t.index - 1)?.takeIf { isPerson(it.text) } }?.let { return answered("${it.text.trim()}.", listOf(cite(p.doc, it.block))) }
            Deeds.role(role, p)?.let { return it }
            if (role == "doctor") p.pairs.filter { f -> DOCTOR_LABEL.matches(f.label.trim()) && isPerson(f.value) }.let { ds -> ds.firstOrNull()?.takeIf { f -> ds.all { norm(it.value) == norm(f.value) } }?.let { return pair(it, p) } }
            val label = p.pairs.filter { f -> !f.line.listed && isPerson(f.value) && ideaWords(f.label).let { l -> l == setOf(Text.stem(role)) || l == setOf(Text.stem(role), "name") } }.sortedBy { if (it.near == Near.INLINE) 0 else if (it.near == Near.LEFT) 1 else 2 }
            label.firstOrNull()?.takeIf { f -> label.all { norm(it.value) == norm(f.value) || it.near != f.near } }?.let { f ->
                val name = f.label.let { l -> if (l.length > 4 && l == l.uppercase()) l.lowercase().replaceFirstChar(Char::uppercase) else l }
                return pair(f, p).let { a -> a.copy(display = "$name: ${a.rawValue}.", speech = "$name: ${a.rawValue}.") }
            }
            // "my client Mr. Ajit Deshpande, …"
            Regex("\\b(?:[Mm]y|[Oo]ur|[Yy]our|[Tt]he|[Tt]he said) " + Regex.escape(role) + ",? ((?:Mr|Mrs|Ms|Miss|Smt|Shri|Sri|Dr|Kum)\\.? [A-Z][\\w.]*(?: [A-Z][\\w.]*){0,3})").let { re ->
                val hits = p.doc.blocks.mapNotNull { b -> re.find(b.text.replace('\n', ' '))?.let { b to it.groupValues[1].trimEnd('.') } }
                hits.firstOrNull()?.takeIf { h -> hits.all { it.second == h.second } }?.let { (b, n) -> return answered("$n.", listOf(cite(p.doc, b))) }
            }
            if (role !in HOLDERS) return null
        }
        if (ROLE_Q.find(q) == null && !WHOSE_Q.containsMatchIn(q)) return null
        val holder = p.pairs.filter { f -> !f.line.listed && isPerson(f.value) && HOLDER_LABEL.matches(f.label.trim()) }
        holder.firstOrNull()?.takeIf { f -> holder.all { norm(it.value) == norm(f.value) || it.near.ordinal > f.near.ordinal } || Regex("(?i)^name\\b|\\bname$").containsMatchIn(f.label) }?.let { return pair(it, p) }
        // A letter or bill addressed at the top: "Mr. Farhan Qureshi" over the address.
        val at = p.lines.take(20).firstOrNull { HONORIFIC.containsMatchIn(it.text.trim()) && isPerson(it.text) } ?: return null
        return answered("${at.text.trim().trimEnd(',')}.", listOf(cite(p.doc, at.block)))
    }

    /** "Who are the passengers?": the names under one another in a "Name" column. */
    private fun roster(p: PaperFacts): AnswerRecord? {
        val head = p.lines.firstOrNull { it.block.locator.table != null && Regex("(?i)^\\W*(s\\.? ?no\\.?|sr\\.?|sl\\.?|no\\.?)?\\W*(passenger |member |full )?names?$").matches(it.text.trim()) } ?: return null
        val c = head.block.locator
        val names = p.lines.filter { val o = it.block.locator; it.page == head.page && o.table == c.table && o.column == c.column && (o.row ?: 0) > (c.row ?: 0) }.groupBy { it.block.locator.row }.values
            .map { it.first() }.map { it to it.text.trim().replace(Regex("^\\d{1,2}[.)]?\\s+"), "") }.takeWhile { isPerson(it.second) }
        if (names.size < 2) return null
        return answered(names.joinToString(", ") { it.second } + ".", names.map { cite(p.doc, it.first.block) })
    }

    private fun signer(p: PaperFacts): AnswerRecord? {
        val from = p.lines.lastOrNull { l0 -> p.lines.drop(l0.index + 1).take(4).any { isPerson(it.text) && !ORG.containsMatchIn(it.text) } && l0.let { it ->
            Regex("(?i)^(for|yours\\b.*|sd/?-?.*|regards.*|sincerely.*|authori[sz]ed signatory.*|by order.*)\\b").containsMatchIn(it.text.trim()) && it.text.length < 70 && it.index > p.lines.size / 2 } } ?: SIGNED_OFF.findAll(p.doc.blocks.takeLast(4).joinToString("\n") { it.text.replace('\n', ' ') }).lastOrNull()?.let { m -> val b = p.doc.blocks.last { m.groupValues[1] in it.text.replace('\n', ' ') }; return answered("${m.groupValues[1]}.", listOf(cite(p.doc, b))) } ?: return p.lines.takeLast(5).zipWithNext().lastOrNull { (n, t) -> isPerson(n.text) && !ORG.containsMatchIn(n.text) && TITLE_ROLE.containsMatchIn(t.text) && t.text.length < 60 }?.let { (n, t) -> answered("${n.text.trim()}, ${t.text.trim()}.", listOf(n, t).map { cite(p.doc, it.block) }.distinct()) }
        val name = p.lines.drop(from.index + 1).take(4).firstOrNull { isPerson(it.text) && !ORG.containsMatchIn(it.text) } ?: return null
        val title = p.lines.getOrNull(name.index + 1)?.takeIf { TITLE_ROLE.containsMatchIn(it.text) && it.text.length < 60 }
        return answered(name.text.trim() + (title?.let { ", ${it.text.trim()}" } ?: "") + ".", listOfNotNull(name, title).map { cite(p.doc, it.block) }.distinct())
    }

    internal fun isPerson(s: String): Boolean {
        val t = s.trim().trimEnd(',', '.')
        val words = t.replace(HONORIFIC, "").trim().split(Regex("\\s+"))
        return words.size in 1..6 && t.none(Char::isDigit) && ':' !in t && words.all { w -> w.first().isUpperCase() || w in setOf("and", "&", "of", "bin", "de") || w.startsWith("(") } && t.count(Char::isLetter) >= 3 && !NOT_PERSON.containsMatchIn(t) && !LABEL_TAIL.containsMatchIn(t)
    }

    internal fun isDeed(p: PaperFacts) = p.lines.take(25).any { DEED.containsMatchIn(it.text) }

    // ---------------------------------------------------------------- words

    private val WHERE_Q = Regex("(?i)^where (is|are|was|were|will|do|does|did|should|must)\\b(?! this (bill|receipt|invoice) from)")
    private val PLACE_LABEL = Regex("(?i)\\b(centre|center|venue|place|point|location|address|branch|office|hall|shop|store|hotel|terminal|gate|platform)\\b")
    private val SPENT_Q = Regex("(?i)^how much (?:did|have|was|money) .*?\\b(?:spend|spent|paid|pay)\\b (?:at|on|to) (.+)$")
    private val PLURAL_Q = Regex("(?i)^who are\\b|\\bnames of\\b")
    private val HOW_MUCH = Regex("(?i)^how much")
    private val BRACKETED = Regex("\\(([A-Za-z]{2,6})\\)")
    private val DATE_LABEL = Regex("(?i)\\b(date|dated|dt|day|dob|doj|doi)\\b")
    private val CURRENCY = Regex("(?i)(?:\\b(?:rs|inr|rm|usd)\\.?|₹|\\$)\\s*\\d[\\d,]*(?:\\.\\d{1,2})?")
    private val LINK = Regex("(?i)\\b(is|are|was|be|of|to|at|for)\\W*$")
    private val ROUNDING = Regex("(?i)\\bround")
    private val TENDERED = Regex("(?i)^\\W*(cash|credit|visa|master(card)?|tender(ed)?|paid|payment|amount tendered|paid amount|cash tendered|card)\\b(?!.*round)")
    private val CHANGE = Regex("(?i)^\\W*change\\b")
    private val HEADINGS = Regex("(?i)\\b(qty|quantity|description|descr?iption|u\\.?price|unit price)\\b|^\\W*(table|center|centre|counter|company no|tel|tq|thank)\\b[^A-Za-z]*(\\d|for\\b)|adjustment note")
    /** Words a label adds without changing what it names: "Maturity Value" is what comes at maturity. */
    private val PLAIN_EXTRA = stems("value amount amt rate price cost charge charges").toSet()
    private val LIST_ITEM = Regex("^\\W*(1|a|i)[.)]\\s|^[•▪●]")
    /** A numbered section, or one record picked by its code ("policy HP7012"): the readers for acts and tables find those. */
    private val ONE_RECORD = Regex("(?i)\\b(section|clause|article|rule|schedule|chapter|para(graph)?)\\s+\\(?\\d|\\b(?=[\\w/().-]*\\d{3})(?=[\\w/().-]*[A-Z/])(?!\\d{1,2}/\\d)[\\w/().-]{5,}")
    /** Things a paper must speak of before a question about them is taken: a registration card says nothing of insurance. */
    private val NAMED_THINGS = stems("insurance policy loan train flight bus emi licence rent")
    /** What a printed label ends with: "Seating Capacity" beside "Colour" is the next label, not the colour. */
    private val LABEL_TAIL = Regex("(?i)\\b(no|number|name|date|type|class|capacity|colou?r|status|period|amount|rate|qty|quantity|value|id|code|category|validity|address|price|total|reading|charges|details|for|of|to|by)[.:]?$")
    private val PLACE_TOKENS = stems("place point location venue address").toSet()
    private val DOCTOR_LABEL = Regex("(?i)(ref(erred)?\\.? ?(by|dr)\\.?|consult(ant|ing doctor)|treating doctor|(name of (the )?)?(dr|doctor)\\.?( name)?|prescribed by|presc\\.? by)")
    /** "For Nimbus Softworks Pvt Ltd Rajat Malhotra Senior Manager" run together in one paragraph. */
    private val SIGNED_OFF = Regex("(?:\\b[Ff]or [A-Z][^.\\n]{3,60}?(?:Ltd|Limited|LLP|Bank|Society|School|College)\\.?|[Ss]incerely,?|[Ff]aithfully,?|[Rr]egards,?)\\s+((?:(?:Mr|Mrs|Ms|Dr)\\.? )?[A-Z][a-z.]*(?: [A-Z][a-z.]*){1,2}?),? (?=(?:Senior|Junior|Asst|Assistant|Deputy|General|Chief|Head|Manager|Director|Principal|Secretary|Partner|HR|Branch|Officer|President|Registrar|Authori[sz]ed)\\b)")
    private val SIGNED_ON = Regex("(?i)\\b(date signed|signed on\\s*[:\\d]|signing date|signature date|date of signature)\\b")
    private val SUBJECT = Regex("(?i)^\\W*(sub(ject)?|re|reg)\\b\\.?\\s*[:-]\\s*")
    private val RUNS_FROM = Regex("(?i)\\b(?:valid(?:ity)?|warranty|guarantee|guaranteed)\\b[^.]{0,30}?\\b\\d{1,3}\\s*(?:\\([\\w -]+\\)\\s*)?(?:days?|weeks?|months?|years?)\\b[^.]{0,70}?\\bfrom (?:the )?date of (issue|this \\w+|purchase|invoice|bill)")
    private val PAST_Q = Regex("(?i)^\\W*(when|on (what|which) (date|day)) (was|were|did|had)\\b")
    private val SENT_Q = Regex("(?i)^who (?:has )?sent (?:it|this|the (?:parcel|package|courier|consignment|shipment|money))$|^who is the sender$")
    private val SENDER = Regex("(?i)(from|sender|consignor|shipper|sent by|sender'?s? name|remitter)( name)?")
    private val PUT_IN_Q = Regex("(?i)^how much (?:money |amount )?(?:was|is|has been|did (?:i|we|he|she)) (?:deposit(?:ed)?|invest(?:ed)?)$|^what (?:is|was) the (?:amount (?:deposited|invested)|(?:deposit|investment|invested|principal) amount)$")
    private val PRINCIPAL = Regex("(?i)(principal|deposit(ed)?|amount|principal amount|deposit(ed)? amount|amount (deposited|invested)|invest(ed|ment)( amount)?)\\W*(\\(?(rs|inr|₹)\\.?\\)?)?\\W*")
    private val MARKS_Q = Regex("(?i)^(?:how many|what(?: are| is| were)?(?: the| my| his| her)?) (?:marks?|score) .*?\\b(?:in|for) (.+)$")
    private val OBTAINED = Regex("(?i)\\b(obtained|obtd|scored?|secured|marks)\\b")
    private val BEGAN = setOf("avail", "start", "issue", "sign", "print", "hold", "buy")
    private val GREETING = Regex("(?i)^\\W*(dear\\b|sub(ject)?\\s*[:.-]|respected\\b|sir\\b|madam\\b|re\\s*:)")
    private val HOW_PAID_Q = Regex("(?i)^how (?:was|did|is|has) (?:it|this|the \\w+|i|we|he|she|they)(?: been)? (?:paid|pay)(?: for| it)?$|^what (?:is|was) the (?:mode of payment|payment (?:mode|method))$")
    private val PAID_BY = Regex("(?i)(mode|payment (mode|method|type|by|via)|mode of payment|paid (by|via|through|using)|pay mode|method)")
    private val WHY_Q = Regex("(?i)^why (?:was|is|were|has|did)\\b")
    private val REASON = Regex("(?i)(reason|cause|reasons?( for| of)?( \\w+){0,2}|remarks?|return reason)")
    private val INVITED_AT = Regex("^(?:on\\b.{8,50}?\\d{4},? )?(?:at|At|AT|Venue)\\W+([A-Z][A-Za-z]+ .*[A-Za-z])")
    private val WHEN_WORD = Regex("(?i)\\b(jan|feb|mar|apr|may|june?|july?|aug|sep|oct|nov|dec)[a-z]*\\b|\\b(mon|tues|wednes|thurs|fri|satur|sun)days?\\b|\\b(one|two|three|four|five|six|seven|eight|nine|ten|twelve|fifteen|thirty|sixty|ninety|first|second|third|last|annual(ly)?|month(ly|s)?|week(ly|s)?|dai?ly|days?|years?|yearly|quarter(ly)?|hours?|immediate(ly)?|now|today|tomorrow|noon|midnight|morning|evening|afternoon|once|when|after|before|upon|until|till|during)\\b")
    private val OPPOSITES = listOf("opening" to "closing", "minimum" to "maximum", "previous" to "current", "debit" to "credit", "gross" to "net", "sender" to "receiver")
    private val METHOD = Regex("(?i)\\b(cash|upi|card|cheque|check|neft|rtgs|imps|transfer|online|net ?banking|wallet|draft|dd|visa|master ?card|rupay|gpay|google pay|phonepe|paytm|paypal|ach|wire|debit|credit|bank|instal+ments?|emi)\\b")
    private const val MAX_BLOCKS = 1500
    private val NOT_HERE = Regex("(?i)\\b(how many (days|weeks|months|years|dates|times|transactions)|how (old|often|long)|compare|difference|summar\\w*|explain|average|list all|what does .* mean|what happens)\\b|^(is|are|was|were|did|do|does|can|could|should|has|have|will) ")
    private val TIME_Q = Regex("(?i)\\b(what time|at what time|timings?|reporting time)\\b")
    private val DATE_Q = Regex("(?i)^\\W*when\\b|\\bwhen (is|was|are|were|did|does|do|will|should|must|can)\\b|\\b(what|which) (date|day|month)\\b|\\bdates?\\b|\\bby when\\b|\\b(from|until|till|since) when\\b|\\bdeadline\\b|\\bexpiry\\b|\\bbirthday\\b|\\b(what|which) period\\b|\\b(policy|bill|billing|statement|insurance|coverage) period\\b")
    private val PERIOD_Q = Regex("(?i)\\bperiod\\b(?!.*\\b(start|end|begin|expire)\\w*)")
    private val PERIOD_LABEL = Regex("(?i)\\bperiod\\b|\\bvalidity\\b|\\bduration\\b")
    private val RANGE_VALUE = Regex("(?i)\\d.*\\s(-|–|to)\\s.*\\d{4}")
    private val RECEIPT = Regex("(?i)\\b(receipt|cash (bill|memo|sale)|tax invoice|invoice|cashier|bill|advice|challan)\\b")
    private val DEED = Regex("(?i)\\b(agreement|deed|contract|memorandum of understanding|lease|undertaking)\\b")
    private val OPENING = Regex("(?i)\\b(dated|dt\\.?|(made|entered|executed|effective|signed)\\b.{0,60}|this( the)?|as of( the)?)\\s*(as of |on |the )*$")
    private val NOT_OPENING = Regex("(?i)\\b(original|prior|previous|earlier|that certain|application|letter|cheque|order|your)\\b[^.]*$")
    private val PLAIN_LABEL = Regex("(?i)^(the )?(date|dated|dt|date ?/ ?time|date (and|&) time|date of issue|issue date|issued( on)?|doi)\\b|\\b(date|dated|dt\\.?|issued on|issue date)$")
    private val LENGTH = Regex("(?i)\\b(\\d{1,3}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\\s*(?:\\([\\w -]+\\)\\s*)?(days?|weeks?|months?|years?)\\b")
    private val NUMBERS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    private val CLOCK = Regex("(?i)(?<![\\d:.,])\\d{1,2}(?:[:.]\\d{2}(?::\\d{2})?\\s*(?:a\\.?m\\b\\.?|p\\.?m\\b\\.?|hrs|hours|noon)|:\\d{2}(?!\\d)|\\s*(?:a\\.?m\\b|p\\.?m\\b|noon))")

    private val WRITTEN = setOf("issue", "sign", "print")
    /** Ideas that only narrow another one. */
    private val WEAK = setOf("by", "previous", "present", "next", "hold", "issue", "read")
    private val OTHER_DATE = setOf("due", "end", "born", "join", "apply", "next", "previous", "travel", "arrive", "deliver", "order")
    private fun stems(s: String) = s.split(' ').map { Text.stem(it) }.toSet()
    private val PAPER_WORDS = stems("bill bills invoice receipt letter statement agreement contract document paper notice ticket slip certificate licence license card policy report form voucher memo lease deed offer order circular payslip challan quotation estimate tax cash this") + setOf("inv", "doc", "document")
    /** What papers are about: the question may name it though the paper doesn't. */
    private val THINGS = stems("cheque car bike vehicle scooter payment money house flat home loan insurance policy train flight bus trip customer person he she him employee student candidate fee fees premium salary fd deposit account phone mobile connection meter electricity water gas school shop store rent tenancy item goods paid pay sum total amount licence card ticket offer company bank test emi new room service vehicle cover coverage plan parcel package courier shipment consignment")
    private val FILLER = stems("date dates day days month year when what which time by on of last was were has been does do did will should must can i my me we our us they he she his her it its the a an be get got please tell show give happen happens on or before go come going printed mentioned exactly") + setOf("no", "rs")
    private val LABEL_FILLER = stems("details detail total rs inr rm of the is are used use was were many much there sanctioned approved offered deducted charged")

    private val TOTAL_Q = Regex("(?i)^(what|how much|tell me|give me|the )?.*\\b(total|grand total|amount (due|payable|to (be )?pa(y|id))|net payable|bill amount|how much (is|was|were|do|did|should|must|have|to|does|will)\\b.*\\b(i|we|owe|due|pay|paid|bill|receipt|invoice|cost|spend|spent|purchase|total|payable|come|came|ticket)|how much (is|was) (paid$|it|this|the (bill|receipt|invoice|ticket)))\\b")
    private val NOT_TOTAL_Q = Regex("(?i)\\b(sub ?-?total|(?<!total )(?<!total property )tax|gst|vat|discount|rounding|change|quantity|qty|items?|units?|per|each|before|after|minimum|late|late fee|interest|balance|previous|saving|deductions?|earnings|gross|net pay|salary|deposited|deposit|rent|emi|at|on|for (?!this|the (bill|ticket|purchase)|me|us)|in (?!total|all))\\b")
    private val TOTAL_WORDS = stems("total grand amount amt due payable owe pay paid paying much have had how bill net spend spent cost sum altogether final come came purchase whole full need needed")
    private val TOTALS = listOf(
        Regex("^(total|net) (demand|tax (payable|due))$"),
        Regex("rounded? ?total|total rounded|total \\(?(after|with) round|total amount after round|nett? total(?! excl)|round d total"),
        Regex("^(total )?net (amount )?payable|\\b(amount|amt) payable|total payable|payable amount|(amt|amount) paid incl|total (amount |amt )?due\\b|^amount due|balance due|to pay\\b|bill amount|invoice (total|amount)|bill total|total (bill|invoice)"),
        Regex("grand total|final total|\\btotal\\b.*\\b(incl\\w*|inc)\\b.*"),
        Regex("^net (amt|amount|total)$"),
        Regex("^total( ?(amount|amt|price|fare|premium|fees?|paid|cost|charges|value|sum|sales?))?( ?\\(?(rm|rs\\.?|inr|₹|\\$|myr)\\)?)?$"),
        Regex("^total\\b"),
        Regex("^(net )?(amount|amt) paid$|^fees? paid$"))
    private val TOTALISH = Regex("(?i)total|payable|amount due")
    private val NOT_TOTAL = Regex("sub ?-?total|qty|quantit|items?\\b|\\bcount|pcs|\\btax|gst|vat|disc|saving|round(ing)? ?adj|earning|deduction|deposit|excl|before|minimum|previous|supplies|points|units?\\b|s/tax|service|change|tender|cash\\b|without|days?\\b")
    private val INCLUSIVE = Regex("incl(?!uded in)|inc\\b|with gst|after|nett?\\b|payable|rounded total|total rounded")
    private val MONEY = Regex("(?i)(?:(?:rm|rs\\.?|inr|usd|₹|\\$|€|£)\\s*)?\\d[\\d,]*(?:\\.\\d{1,2})?(?![\\d%])(?:\\s*/-)?")

    private val ASKS = Regex("(?i)^(?:(?:what|which)(?:'s| is| are| was| were)?|how (?:much|many)(?: is| are| was| were)?|tell me|give me|show me|find)\\s*(?:the |his |her |my |their |its )?")
    private val NUMBER_Q = Regex("(?i)\\b(number|no\\.?|id|code|pnr|pan|uan|ifsc|how many|percentage|rate)\\b")
    /** A word that makes a label another thing altogether: "Total Deductions" is not "Deductions of tax". */
    private val TURNS = stems("previous minimum maximum available late first second mother father nominee agent spouse branch net gross sub max min opening closing taxable next")
    private val ONE_NAME = listOf(
        "contents?|inside|contains?" to "contents", "kilomet(?:re|er)s?|kms?|odometer" to "km",
        "veh(?:icle)?\\.? no\\.?|vehicle registration|registration no\\.?|registration number|regn\\.? no\\.?|(?:car|vehicle|bike) (?:number|no\\.?)|reg\\.? no\\.?" to "registration number",
        "designation|position|job title|job role|post held" to "designation", "tenure|loan term|loan period|repayment period" to "tenure",
        "rate of interest|interest rate|roi|rate % ?(?:p\\.?a\\.?)?" to "interest rate", "d\\.?l\\.? no\\.?|licen[cs]e (?:number|no\\.?)" to "licencenumber",
        "cost to company|ctc|annual package" to "salary", "consumed|consumption" to "", "a/c|acct" to "account", "\\b(?:no|nos|num|nr)\\b\\.?|#" to "number", "test centre|exam(?:ination)? centre|centre of exam" to "exam centre", "provident fund" to "pf",
        "net salary|take[- ]home(?: pay| salary)?|net pay" to "netpay", "gross salary|gross pay|gross earnings?" to "grosspay",
        "minimum (?:amount )?(?:due|payment)|min\\.? (?:amt\\.?|amount) due" to "minimum due",
    ).map { (a, b) -> Regex("(?i)(?<!\\w)(?:$a)(?!\\w)") to b }

    private const val PLACE = "shop|store|company|school|college|bank|hospital|firm|organi[sz]ation|hotel|restaurant|clinic|university|employer|society|insurer|institute|business|merchant|outlet"
    private val ISSUER_Q = Regex("(?i)^(which|what) (?:$PLACE)\\b(?!.*\\b(number|address|phone|city|branch|account)\\b).*\\b(from|issued?|sent|gave|is this|made|offer\\w*|wrote|printed|for)\\b|^who (issued|sent|gave|made)\\b(?!.*\\bpaid\\b)|\\bname of (the |this )?(?:$PLACE)$|^what is the (?:$PLACE)('s)?( name)?$|^(which|what) (?:$PLACE)( is (this|it))?$|^where is this (bill|receipt|invoice) from$|\\bwho is (this|the) (\\w+ )?from$")
    internal val ORG = Regex("(?i)\\b(sdn\\.?\\s*bhd|sbn bhd|s/b|bhd|pvt\\.?|private limited|ltd\\.?|limited|llp|inc\\.?|corp(oration)?|co\\.|company|bank|school|college|university|vidyalaya|hospital|clinic|society|enterprises?|trading|traders|stores?|mart|market|supermarket|restaurant|restoran|hotel|agency|agencies|industries|services|department|board|corporation|council|ministry|authority|institute|pharmacy|hardware|stationery|bakery|cafe|kitchen|foods?|house|centre|center|perniagaan|kedai|pasaraya|petrol\\w*|station|shop)(?!\\w)")
    private val ENDS_NAME = Regex("(?i)\\b(sdn\\.?\\s*bhd\\.?|sbn bhd|s/b|bhd\\.?|(?:pvt|private)\\.?\\s*(?:ltd|limited)\\.?|ltd\\.?|limited|llp|inc\\.?)(?!\\w)")
    private val BROKEN = Regex("(?i)^(sdn\\.?\\s*bhd|bhd|(?:pvt|private)\\.?\\s*(?:ltd|limited)|limited|ltd)\\b")
    private val NOT_ORG = Regex("(?i)\\b(jalan|jln|lot|taman|road|street|nagar|floor|tel|fax|phone|gst|reg|email|www|http|invoice (no|date|number)|bill (no|to|date)|receipt (no|date)|cashier|date|to:|customer|branch|account (no|number)|address|statement (date|of)|welcome|thank|copy|original|duplicate|computer generated)\\b|@|^\\W*(to|dear|sub|subject|ref)\\b")
    private val TITLES = Regex("(?i)^(tax |cash |simplified |retail |final |provisional |postpaid |prepaid |electricity |water |gas |telephone |credit card |fee |money |payment |official |sales? )*(invoice|bill|receipt|statement|memo|voucher|agreement|certificate|notice|ticket|admit card|payslip|salary slip|letter|quotation|slip|copy|table|cash|sales|reservation slip.*)$|^(rental|lease|sale|service) (agreement|deed)$")

    private val SIGNED_Q = Regex("(?i)^who (has )?(signed|wrote)\\b|\\bsigned by whom\\b")
    private val ROLE_Q = Regex("(?i)^(?:who(?:'s| is| are| was)|what is) (?:the )?(?:name of (?:the )?)?(?:licen[cs]e |policy |account |card |passport |certificate )?(?:service |branch |sales )?((?:hon\\.? |general )?[a-z]+?)(?:'s)?(?: name)?(?: here| on (?:this|the) \\w+| of (?:this|the) \\w+)?$")
    private val WHOSE_Q = Regex("(?i)^whose\\b|\\bwho (does|is) (this|it|the \\w+) (belong to|for|addressed to|to|issued to|in the name of)\\b|\\bin whose name\\b|\\bissued to whom\\b")
    private val HOLDERS = setOf("customer", "holder", "consumer", "employee", "student", "candidate", "insured", "borrower", "subscriber", "member", "applicant", "recipient", "passenger", "addressee", "depositor", "cardholder", "owner", "patient", "policyholder", "child", "baby", "guest")
    private val HOLDER_LABEL = Regex("(?i)(customer|consumer|employee|emp\\.?|student|candidate|subscriber|member|account holder|policy ?holder|card ?holder|applicant|passenger|borrower|patient|insured|holder)?('s)?\\s*(full )?name|name of (the )?(customer|consumer|employee|student|candidate|insured|holder|applicant|account holder|depositor|policy ?holder)|insured|depositor|account holder|policy ?holder|customer|consumer|issued to|life assured|proposer|passenger|guest|patient|owner|(bill(ed)?|sold|issued) to|name of (the )?(owner|passenger|patient|child|guest)|owner name")
    private val HONORIFIC = Regex("(?i)^(mr|mrs|ms|miss|dr|shri|sri|smt|kum|m/s|prof)\\b\\.?\\s*")
    internal val TITLE_ROLE = Regex("(?i)\\b(secretary|manager|director|president|chairman|chairperson|treasurer|principal|registrar|officer|head|partner|proprietor|ceo|cfo|cto|hr|warden|signatory|commissioner|collector|engineer|superintendent)\\b")
    private val NOT_PERSON = Regex("(?i)\\b(road|street|nagar|floor|no|number|date|amount|total|bill|invoice|address|details|signature|statement|account|policy|mobile|phone|email|page|the|for|name|declared|value|agent|class|age|gender|receipt|tariff|current|status|premium|section|department)\\b|[/@#%₹$]")
}
