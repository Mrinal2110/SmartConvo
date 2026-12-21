package app.smartconvo.engine.qa

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.index.Timeline

/** Questions about a document as a whole: what it is about, who it is for, what it does, where, and whether it is free. */
enum class DocQuestion { OVERVIEW, AUDIENCE, PURPOSE, LOCATION, FREE }

/**
 * Finds whole-document answers by reading the document's own structure (title, summary paragraph,
 * section headings such as "The solution" or "Pricing"). Every answer is a quoted source span.
 */
object DocumentQuestions {
    private val SELF = "(?:it|this|that|they|(?:the|this|that|my) (?:document|doc|file|deck|pdf|report|place|product|business|company|project|idea|venue|app|invoice|bill|policy|contract|agreement|letter|manual|form|receipt|statement|quote|quotation|proposal|resume|cv))"

    private val OVERVIEW = Regex(
        "^(?:(?:so|ok(?:ay)?|hey|and)[, ]+)?(?:" +
            "what(?:'?s| is| are)? $SELF(?: all)? about|what(?:'?s| is) (?:the |this |that )?[\\p{L}’'&. -]{2,40} (?:all )?about|what(?:'?s| is) $SELF|what(?:'?s| is) (?:in|inside) $SELF|" +
            "what (?:do|did|can) you know(?: about $SELF)?|what (?:does|do) $SELF (?:say|cover|contain|talk about)|" +
            "(?:can|could|would) you (?:please )?(?:tell me|give me|share)\\b.*\\b(?:about|summary|overview|gist)\\b.*|" +
            "tell me (?:something|anything|everything|more)?\\s*about $SELF|" +
            "(?:give me )?(?:a |an |the )?(?:summary|overview|gist|brief|tl;?dr)(?: of $SELF)?|summari[sz]e(?: $SELF)?|explain $SELF|describe $SELF" +
            ")\\s*[?.!]*$",
        RegexOption.IGNORE_CASE,
    )
    private val AUDIENCE = Regex(
        "^(?:(?:so|and)[, ]+)?(?:who(?:'?s| is| are)? $SELF (?:for|aimed at|meant for|targeting)|who (?:is|are) (?:the )?(?:target|audience|customers?|users?)|" +
            "(?:what is the |who is the )?target (?:audience|customers?|users?|market)|who (?:can|should|would) use $SELF|for whom is $SELF)\\s*[?.!]*$",
        RegexOption.IGNORE_CASE,
    )
    private val PURPOSE = Regex(
        "^(?:(?:so|and)[, ]+)?(?:what(?: does)? $SELF (?:does?|do|offers?|provides?|sells?)|what (?:do|does) (?:they|you|we) (?:do|offer|sell)|" +
            "how does $SELF work|what (?:is|are) (?:the |their |its )?(?:solution|product|service|services|offering)s?)\\s*[?.!]*$",
        RegexOption.IGNORE_CASE,
    )
    private val LOCATION = Regex(
        "^(?:(?:so|and)[, ]+)?(?:where(?: is)? $SELF(?: is)?(?: located| based)?|where(?:'?s| is| are) (?:the )?(?:location|venue|site|place|office|address)|" +
            "(?:what(?:'?s| is) (?:the |its )?)?(?:location|address)(?: of $SELF)?|which (?:city|area|place|location))\\s*[?.!]*$",
        RegexOption.IGNORE_CASE,
    )
    private val FREE = Regex(
        "\\b(?:is $SELF free|free of (?:charge|cost)|for free|(?:does|will) $SELF cost (?:anything|money)|is there (?:a|any) (?:fee|charge|cost))\\b|^\\s*(?:so\\s+|and\\s+)?do (?:i|we|you) (?:have to |need to )?pay\\s*(?:anything|for (?:it|this|that))?\\s*\\??\\s*$",
        RegexOption.IGNORE_CASE,
    )

    fun classify(q: String): DocQuestion? = when {
        FREE.containsMatchIn(q) -> DocQuestion.FREE
        AUDIENCE.containsMatchIn(q.trim()) -> DocQuestion.AUDIENCE
        PURPOSE.containsMatchIn(q.trim()) -> DocQuestion.PURPOSE
        LOCATION.containsMatchIn(q.trim()) -> DocQuestion.LOCATION
        OVERVIEW.containsMatchIn(q.trim()) -> DocQuestion.OVERVIEW
        else -> null
    }

    // ---------------------------------------------------------------- structure


    private fun isHeading(b: Block) = b.kind == BlockKind.HEADING || Text.isSectionTitle(b.text)

    /** The document's name as it calls itself: the heading that best matches the file name, else the first heading. */
    fun title(doc: DocumentRevision): String {
        val fileTokens = Text.contentTokens(doc.name.substringBeforeLast('.')).toSet()
        val heads = doc.blocks.take(12).filter { it.kind == BlockKind.HEADING && it.text.any(Char::isLetter) }.map { it.text.trim().trimStart('#', ' ') }
        return heads.maxByOrNull { h -> Text.contentTokens(h).count { it in fileTokens } }
            ?.takeIf { h -> Text.contentTokens(h).any { it in fileTokens } }
            ?: heads.firstOrNull()
            ?: doc.name.substringBeforeLast('.')
    }

    /** Body blocks of the first section whose heading matches [heading]. */
    private fun section(doc: DocumentRevision, heading: Regex): List<Block>? {
        val i = doc.blocks.indexOfFirst { isHeading(it) && heading.containsMatchIn(it.text) }
        if (i < 0) return null
        // Slides put a subtitle heading under the title ("The solution" / "One garden. Work by day…"): skip up to two.
        val rest = doc.blocks.drop(i + 1)
        val skip = rest.take(2).takeWhile { it.kind == BlockKind.HEADING && !Text.isSectionTitle(it.text) }.size
        return rest.drop(skip).takeWhile { !isHeading(it) }.ifEmpty { null }
    }

    private fun sentences(doc: DocumentRevision, b: Block, from: Int, minWords: Int, maxWords: Int = 60, take: Int = 2): Citation? {
        val tail = b.text.substring(from)
        val picked = Text.sentences(tail).filter { r -> tail.substring(r.first, r.last + 1).split(Regex("\\s+")).size in minWords..maxWords }.take(take)
        if (picked.isEmpty()) return null
        return Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, from + picked.first().first, from + picked.last().last + 1, b.text)
    }

    private fun whole(doc: DocumentRevision, b: Block, max: Int = 320): Citation {
        var end = b.text.length
        if (end > max) end = b.text.lastIndexOf(' ', max).takeIf { it > 0 } ?: max
        return Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, 0, end, b.text)
    }

    // ---------------------------------------------------------------- answers

    private val SUMMARY_HEAD = Regex("^\\s*(professional |career |executive )?(summary|profile|about( me| us)?|objective|overview|introduction)\\s*:?\\s*$", RegexOption.IGNORE_CASE)
    private val SUMMARY_INLINE = Regex("\\b(PROFESSIONAL SUMMARY|CAREER SUMMARY|EXECUTIVE SUMMARY|SUMMARY|PROFESSIONAL PROFILE|PROFILE|ABOUT ME|ABOUT US|CAREER OBJECTIVE|OBJECTIVE|OVERVIEW)\\b:?")
    private val PURPOSE_HEAD = Regex("\\b(solution|our product|the product|product|services?|offering|what we do|how it works|our approach|the concept|concept|the idea|platform)\\b", RegexOption.IGNORE_CASE)
    private val AUDIENCE_HEAD = Regex("\\b(audience|target|customers?|users?|who it'?s for|who we serve|for whom|members|clients)\\b", RegexOption.IGNORE_CASE)
    private val PRICE_HEAD = Regex("\\b(pricing|prices?|fees?|plans?|tariffs?|rates|rate card|membership)\\b", RegexOption.IGNORE_CASE)

    /** One or two sentences that say what the document is: its summary section, else its first real paragraph. */
    fun overviewSpan(doc: DocumentRevision): Citation? {
        for ((i, b) in doc.blocks.withIndex()) {
            if (SUMMARY_HEAD.matches(b.text)) {
                doc.blocks.drop(i + 1).take(2).firstNotNullOfOrNull { sentences(doc, it, 0, 6) }?.let { return it }
            }
            SUMMARY_INLINE.find(b.text)?.let { m -> sentences(doc, b, m.range.last + 1, 6)?.let { return it } }
        }
        return doc.blocks.asSequence()
            .filter { !isHeading(it) && it.text.split(' ').size >= 10 && !Timeline.RANGE.containsMatchIn(it.text) && '@' !in it.text }
            .firstNotNullOfOrNull { sentences(doc, it, 0, 6) }
    }

    /** "What it does": the first sentences under a heading such as "The solution" or "What we do". */
    fun purposeSpan(doc: DocumentRevision, sentences: Int = 2): Citation? =
        section(doc, PURPOSE_HEAD)?.firstNotNullOfOrNull { sentences(doc, it, 0, 8, take = sentences) }

    /** Who it is for: a "Bill to" style field, an audience section, else the "… for X" end of the document's tagline. */
    fun audience(doc: DocumentRevision, idx: LibraryIndex): Pair<String?, Citation>? {
        idx.fields.firstOrNull { f -> f.citation.docId == doc.docId && Text.normalize(f.label).trim() in AUDIENCE_LABELS }
            ?.let { return it.value to it.citation }
        section(doc, AUDIENCE_HEAD)?.firstNotNullOfOrNull { sentences(doc, it, 0, 4) }?.let { return null to it }
        val span = overviewSpan(doc) ?: return null
        val text = span.spanText
        val m = Regex("\\bfor ([^.;:!?]{3,60}?)[.!]?\\s*$", RegexOption.IGNORE_CASE).find(Text.sentences(text).first().let { text.substring(it.first, it.last + 1) })
            ?: return null
        val who = m.groupValues[1].trim().trimEnd(',', '.')
        if (who.split(' ').size > 7) return null
        return who to span
    }

    /** Where: a stated address or location line, else the place the document keeps naming ("in Hyderabad"). */
    fun location(doc: DocumentRevision, idx: LibraryIndex): Pair<String?, Citation>? {
        // A site, venue or location beats an office address ("Location?" on a property brochure is the site).
        idx.fields.filter { f -> f.citation.docId == doc.docId && f.labelTokens.any { it in LOCATION_LABELS } && !f.value.trimStart().startsWith("\"") }
            .minByOrNull { f -> when { f.labelTokens.any { it in PLACE_FIRST } -> 0; "office" in f.labelTokens -> 2; else -> 1 } }
            ?.let { return null to it.citation }
        for (b in doc.blocks) {
            val m = Regex("\\b(located (?:in|at)|situated (?:in|at)|address(?:ed)? (?:is|at))\\s+([^.;\\n]{3,80})", RegexOption.IGNORE_CASE).find(b.text) ?: continue
            return m.groupValues[2].trim() to Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, m.range.first, m.range.last + 1, b.text)
        }
        val all = doc.blocks.joinToString("\n") { it.text }
        val candidates = PLACE_AFTER.findAll(all).map { it.groupValues[1] }.filter { it.lowercase() !in NOT_PLACES }.toSet()
        val best = candidates.maxByOrNull { p -> Regex("\\b${Regex.escape(p)}\\b").findAll(all).count() } ?: return null
        val b = doc.blocks.first { Regex("\\b${Regex.escape(best)}\\b").containsMatchIn(it.text) }
        val at = Regex("\\b${Regex.escape(best)}\\b").find(b.text)!!.range
        val sentence = Text.sentences(b.text).firstOrNull { at.first in it } ?: (0 until b.text.length)
        return best to Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, sentence.first, sentence.last + 1, b.text)
    }

    sealed interface Price {
        data class SaysFree(val cite: Citation) : Price
        data class PricingSection(val cite: Citation) : Price
        data class MentionsPrice(val cite: Citation) : Price
    }

    fun price(doc: DocumentRevision): Price? {
        for (b in doc.blocks) {
            val r = Regex("\\b(free|complimentary|no charge|at no cost)\\b", RegexOption.IGNORE_CASE).find(b.text) ?: continue
            val s = Text.sentences(b.text).firstOrNull { r.range.first in it } ?: continue
            return Price.SaysFree(Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, s.first, s.last + 1, b.text))
        }
        section(doc, PRICE_HEAD)?.firstOrNull { b -> CURRENCY.containsMatchIn(b.text) }?.let { return Price.PricingSection(whole(doc, it)) }
        for (b in doc.blocks) {
            val m = CURRENCY.find(b.text) ?: continue
            val s = Text.sentences(b.text).firstOrNull { m.range.first in it } ?: continue
            return Price.MentionsPrice(Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, s.first, s.last + 1, b.text))
        }
        return null
    }

    private val CURRENCY = Regex("(?:₹|\\$|€|£|Rs\\.?\\s?|INR\\s?|USD\\s?)\\s?\\d|\\d[\\d,.]*\\s?(?:rupees|dollars|euros)\\b", RegexOption.IGNORE_CASE)
    private val AUDIENCE_LABELS = setOf("bill to", "billed to", "customer", "client", "buyer", "recipient", "issued to", "prepared for", "audience", "target audience")
    private val LOCATION_LABELS = setOf("address", "location", "venue", "city", "based", "located", "office", "site")
    private val PLACE_FIRST = setOf("site", "location", "venue", "located")
    private val PLACE_AFTER = Regex("\\b(?:in|at|near|based in|from)\\s+(\\p{Lu}[\\p{L}]{2,}(?:\\s+City)?)(?![\\p{L}])")
    private val NOT_PLACES = setOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "the", "this", "our", "an", "my", "his", "her",
        "weeks", "week", "year", "phase",
    )
}
