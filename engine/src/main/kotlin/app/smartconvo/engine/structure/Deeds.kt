package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/** What agreements of any kind settle in sentences: who the parties are, how long it lasts and whose law governs it. */
internal object Deeds {
    fun answer(q: String, doc: app.smartconvo.engine.DocumentRevision): AnswerRecord? {
        if (!PARTIES_Q.containsMatchIn(q) && !LAW_Q.containsMatchIn(q) && !TERM_Q.containsMatchIn(q)) return null
        val p = PaperFacts.of(doc)
        if (!Papers.isDeed(p)) return null
        return when {
            PARTIES_Q.containsMatchIn(q) -> parties(p) ?: missing("I couldn't find the parties' names together in this agreement.")
            LAW_Q.containsMatchIn(q) -> law(p) ?: missing("I couldn't find which law governs this agreement.")
            TERM_Q.containsMatchIn(q) -> term(p) ?: missing("I couldn't find how long this agreement lasts.")
            else -> null
        }
    }

    /** A length of time, as an answer to "how long" must hold. */
    fun tellsLength(text: String) = SPAN.containsMatchIn(text)
    fun asksLength(q: String) = TERM_Q.containsMatchIn(q)

    private fun missing(text: String) = AnswerRecord(app.smartconvo.engine.Outcome.MISSING, text, text)

    /** How long the agreement itself runs, never how long one duty in it lasts. */
    private fun term(p: PaperFacts): AnswerRecord? {
        val blocks = body(p)
        class Hit(val b: app.smartconvo.engine.Block, val sentence: String, val length: String, val score: Int)
        val hits = blocks.flatMapIndexed { i, b ->
            val own = b.text.replace('\n', ' ')
            // A clause may run on into the next block.
            val t = if (own.trimEnd().endsWith('.')) own else own + " " + (blocks.getOrNull(i + 1)?.text ?: "").replace('\n', ' ')
            Text.sentences(t).filter { it.first < own.length }.map { t.substring(it).replace(Regex("\\s+"), " ").trim() }.flatMap { s ->
                SPAN.findAll(s).map { m ->
                    val before = s.substring(0, m.range.first).takeLast(260); val after = s.substring(m.range.last + 1).take(60)
                    var n = 0
                    if (Regex("(?i)\\bterm of (this|the) ([a-z-]+ ){0,3}(agreement|deed|lease|licen[cs]e|tenancy|employment)\\b").containsMatchIn(before)) n += 5
                    if (Regex("(?i)\\b(this|the) ([a-z-]+ ){0,3}(agreement|deed|lease|tenancy|licen[cs]e)\\b.{0,90}\\b(terminate|expire|remain|continue|be effective|be valid|be for|be in force|last)").containsMatchIn(before)) n += 4
                    if (Regex("(?i)\\b(tenancy|lease|licence|agreement|contract) (shall be|is|will be) (granted |made |valid )?for\\b").containsMatchIn(before)) n += 4
                    if (Regex("(?i)\\b(obligations?|provisions?)\\b.{0,120}\\b(terminate|expire|in full force|continue)").containsMatchIn(before)) n += 3
                    if (Regex("(?i)\\bfull force and effect|\\bin effect\\b").containsMatchIn(before)) n += 1
                    if (Regex("(?i)^\\W*(\\d+\\.\\s*)?term\\b").containsMatchIn(s)) n += 2
                    if (Regex("(?i)\\b(surviv\\w*|solicit\\w*|standstill|notice|renew\\w*|notify|hire|employ any)\\b").containsMatchIn(before.takeLast(140))) n -= 4
                    if (Regex("(?i)^.{0,25}\\b(termination|expiration|expiry)\\b|^ (prior|notice)").containsMatchIn(after)) n -= 3
                    Hit(b, s, m.value.trim(), n)
                }.toList()
            }
        }
        val best = hits.maxByOrNull { it.score }?.takeIf { it.score >= 3 } ?: return null
        val s = best.sentence.let { if (it.length > 320) "…" + it.substring((it.indexOf(best.length) - 200).coerceAtLeast(0)).take(300) + "…" else it }
        return answered("${best.length}: \"$s\"", listOf(cite(p.doc, best.b)))
    }

    private fun body(p: PaperFacts) = p.doc.blocks.filter { it.kind != app.smartconvo.engine.BlockKind.FURNITURE }

    /** "… laws of the State of Delaware": the sentence that says which law governs, never one that only mentions law. */
    private fun law(p: PaperFacts): AnswerRecord? {
        val blocks = body(p)
        for ((i, b) in blocks.withIndex()) {
            // A clause may run on into the next block.
            val t = (b.text + " " + (blocks.getOrNull(i + 1)?.text ?: "")).replace('\n', ' ').replace(Regex("\\s+"), " ")
                .replace(Regex("(?i)\\b(laws? of (the )?)United States( of America)? and (the )?(?=State|Commonwealth)"), "$1")
            val said = GOVERNED.findAll(t).filter { it.range.first < b.text.length }.toList()
            // "governed by the laws of X", or "the laws of X shall govern".
            val m = said.firstNotNullOfOrNull { g -> PLACE.find(t, g.range.first)?.takeIf { it.range.first - g.range.last < 160 } }
                ?: PLACE.findAll(t).firstOrNull { x -> x.range.first < b.text.length && Regex("(?i)^.{0,40}\\b(shall|will)? ?(govern|apply|control)").containsMatchIn(t.substring(x.range.last + 1)) } ?: continue
            val place = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim().trimEnd(',', '.', ' ')
            // "… patent laws of the United States" stands beside the clause that names the state.
            if (place.startsWith("United States") && blocks.any { x -> x !== b && GOVERNED.containsMatchIn(x.text.replace('\n', ' ')) }) continue
            return answered("The laws of $place.", listOf(cite(p.doc, b)))
        }
        return null
    }

    /** "between A, a Delaware corporation …, and B": the names at the head of the two sides. */
    private fun parties(p: PaperFacts): AnswerRecord? {
        val blocks = body(p).take(30)
        val text = StringBuilder(); val at = mutableListOf<Pair<Int, app.smartconvo.engine.Block>>()
        for (b in blocks) { at += text.length to b; text.append(b.text.replace('\n', ' ')).append(' ') }
        val t = text.toString()
        var alone: Pair<String, Int>? = null
        for (m in BETWEEN.findAll(t)) {
            val rest = t.substring(m.range.last + 1).take(1600)
            val stop = STOP.find(rest)?.range?.first ?: rest.length
            val span = rest.substring(0, stop)
            val names = NAME.findAll(span).filter { n -> n.range.first == 0 || STARTS.containsMatchIn(span.substring(0, n.range.first)) }.map { it.value.trim().trimEnd(',', ' ') }
                .filter { it.length >= 3 && !NOT_PARTY.containsMatchIn(it) }.distinctBy { it.lowercase() }.take(4).toList()
            if (names.isEmpty()) continue
            if (names.size == 1) { alone = alone ?: (names[0] to m.range.first); continue }
            val b = at.last { it.first <= m.range.first }.second
            return answered("The agreement is between " + names.dropLast(1).joinToString(", ") + " and " + names.last() + ".", listOf(cite(p.doc, b)))
        }
        // A letter agreement: the company it is written to, and the one it calls "the Company".
        val called = Regex("(?=\\b\\d?[A-Z])(" + ORG_NAME + ")[^.;()]{0,140}?\\(\\W*(?:together with[^)]{0,90}?|collectively[^)]{0,40}?)?(?:the|this)?\\s*[\"“”']").findAll(t).map { it.groupValues[1].substringAfterLast("Dear ").trim().trimEnd(',') to it.range.first }.firstOrNull { !NOT_PARTY.containsMatchIn(it.first) }
        val to = blocks.take(14).firstNotNullOfOrNull { b -> b.text.lines().take(8).firstNotNullOfOrNull { l -> Regex("(?:^|(?<=\\s))$ORG_NAME").find(l.trim())?.value?.trim()?.trimEnd(',')?.takeIf { n -> l.trim().length < 90 && !NOT_PARTY.containsMatchIn(n) && (called == null || !called.first.contains(n, true) && !n.contains(called.first, true)) } }?.let { it to b } }
        if (called != null && to != null && LETTER.containsMatchIn(t)) return answered("The agreement is between ${to.first} and ${called.first}.", listOf(cite(p.doc, to.second), cite(p.doc, at.last { it.first <= called.second }.second)))
        val one = alone ?: called ?: return null
        return answered("${one.first} is one party. I couldn't find the other party's name beside it.", listOf(cite(p.doc, at.last { it.first <= one.second }.second)))
    }

    /** "Ms. Tanya D'Souza, D/o …, hereinafter called the TENANT": the name that opens the party's description. */
    fun role(role: String, p: PaperFacts): AnswerRecord? {
        val t = StringBuilder(); val at = mutableListOf<Pair<Int, app.smartconvo.engine.Block>>()
        for (b in body(p).take(40)) { at += t.length to b; t.append(b.text.replace('\n', ' ')).append(' ') }
        val m = Regex("(?i)(?:called|referred to as|known as|termed)\\s*(?:as\\s*)?[\"“']?\\s*(?:the\\s*)?[\"“']?" + Regex.escape(role) + "\\b").find(t) ?: return null
        val head = t.substring(0, m.range.first).takeLast(700)
        val base = m.range.first - head.length
        val open = PARTY_STARTS.findAll(head).lastOrNull() ?: return null
        val n = NAME.find(head, open.range.last + 1)?.takeIf { it.range.first - open.range.last <= 4 } ?: return null
        val b = at.last { it.first <= base + n.range.first }.second
        return answered("${n.value.trim().trimEnd(',')} is the ${role.lowercase()}.", listOf(cite(p.doc, b)))
    }

    private val PARTIES_Q = Regex("(?i)\\b(who|what|which|name)\\b.*\\bparties\\b|\\b(agreement|contract|deed|lease) (is )?(between|with)\\b|\\bbetween whom\\b|^who (is|are) (this|the) (agreement|contract|deed) between\\b")
    private val LAW_Q = Regex("(?i)\\bgoverning law\\b|\\bwhich (state|country|place)('s)? laws?\\b|\\b(whose|which|what) laws? (applies|apply|governs?|is|are)\\b|\\bjurisdiction\\b|\\blaws? (of|that) (which|govern)")
    private val TERM_Q = Regex("(?i)\\bhow long (does|will|is|do) (this|the) ([a-z-]+ )?(agreement|contract|deed|lease|tenancy|nda)\\b|\\b(term|duration|period|length) of (this|the) ([a-z-]+ )?(agreement|contract|deed|lease|tenancy|nda)\\b|^what is the (agreement|contract|lease|tenancy|rental) (term|period|duration)$")
    private val SPAN = Regex("(?i)\\b(?:\\d{1,3}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|eighteen|twenty[- ]?four|thirty[- ]?six)\\s*(?:\\([\\w -]+\\)\\s*)?-?(?:months?|years?)\\b")
    private val LETTER = Regex("(?i)\\b(dear|ladies and gentlemen|gentlemen|attention|attn)\\b")
    private const val ORG_NAME = "\\d?[A-Z][\\w&.'’-]*(?:,?\\s+(?:[A-Z][\\w&.'’-]*|of|&)){0,5}?,?\\s+(?:Inc|LLC|Ltd|Limited|Corp|Corporation|Company|LLP|L\\.P|S\\.A|A/S|Private Limited|Pvt\\.? Ltd)\\b\\.?"
    private val GOVERNED = Regex("(?i)\\b(govern(?:ed|s|ing)?|constru(?:ed|ction)|interpreted|enforced|subject to)\\b(?=.{0,200}\\blaws?\\b)")
    private val PLACE = Regex("\\b[Ll]aws? (?:and [a-z ]{3,30} )?(?:of|in|prevailing in) (?:the )?(?:(?:[Ss]tate|STATE|[Cc]ommonwealth|[Pp]rovince|[Rr]epublic) (?:of|OF) )?((?:[A-Z][A-Za-z.]+)(?:\\s+(?:of\\s+)?[A-Z][A-Za-z.]+){0,2})|\\b((?:New |North |South |West )?[A-Z][a-z]+) law\\b")
    private val BETWEEN = Regex("(?i)\\b(?:by and between|by and among|between|by and amongst|among)\\b[:\\s]*(?:the )?(?=\\W{0,3}[A-Z(])")
    private val STOP = Regex("(?i)\\b(witnesseth|whereas|recitals?|background|now,? therefore|in consideration|in connection with|with respect to|is made|the parties (?:agree|hereto)|for the purpose|each a)\\b|\\d\\.\\s+[A-Z]")
    private const val WORD = "\\d?[A-Z][\\w&.'’/-]*"
    private val NAME = Regex("[a-z]+[A-Z]?\\w*\\.com,?\\s+[Ii]nc\\.?|(?:(?:Mr|Mrs|Ms|Dr|Shri|Smt|Sri|M/s)\\.?\\s+)?$WORD(?:,?\\s+(?:$WORD|&|of|and(?=\\s+[A-Z][a-z]+\\s+(?:Inc|LLC|Ltd|Co)))){0,7}(?:,?\\s+(?:Inc|LLC|L\\.L\\.C|Ltd|L\\.P|Corp|LLP|N\\.A|S\\.A)\\b\\.?)?")
    private val STARTS = Regex("(?i)(?:\\band|\\bAND|;|\\)\\s*,|\\(\\d\\)|\\([a-z]\\))\\s*(?:the |\\(\\d\\)\\s*|\\d[.)]\\s*)?$")
    private val PARTY_STARTS = Regex("\\b(?:between|BETWEEN|Between|and|AND|And|by|BY)\\b[:\\s]*(?:the )?(?=(?:(?:Mr|Mrs|Ms|Dr|Shri|Smt|Sri|M/s)\\.?\\s+)?[A-Z][a-zA-Z.'’]+\\s+[A-Z])|(?=\\b(?:Mr|Mrs|Ms|Dr|Shri|Smt|Sri|M/s)\\.\\s+[A-Z])(?<!(?:[SDWC]/[Oo]\\.? ))(?<!of )")
    private val NOT_PARTY = Regex("(?i)^(the|this|its|a|an|its|each|party|parties|agreement|company|affiliates?|subsidiaries|delaware|california|new york|nevada|texas|state|section|exhibit|collectively|employees?|executive|gentlemen|director|recipient|consultant)\\b.{0,12}$|\\b(agreement|confidential information|exhibit|dated|january|february|march|april|june|july|august|september|october|november|december|undersigned)\\b|\\b(road|street|avenue|suite|floor|hereinafter)\\b")
}
