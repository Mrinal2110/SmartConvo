package app.smartconvo.engine.library

import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import java.math.BigDecimal

/**
 * How documents in one folder connect: the same people, companies, references, accounts, contacts and
 * amounts appearing in more than one of them, and document-level relations (an addendum to an agreement,
 * a newer version of a policy). Built on demand from the documents' own text, so it is always current and
 * nothing is stored. Every link keeps where it was seen, so answers can cite each document.
 */
object FolderLinks {
    enum class Kind(val label: String) {
        PERSON("person"), COMPANY("company"), REFERENCE("reference"), ACCOUNT("account"),
        EMAIL("email"), PHONE("phone"), AMOUNT("amount"),
    }

    /** One place a value was seen. */
    data class Seen(val doc: DocumentRevision, val citation: Citation)

    /** A value found in two or more documents. */
    data class Link(val kind: Kind, val value: String, val seen: List<Seen>) {
        val docs: List<DocumentRevision> get() = seen.map { it.doc }.distinctBy { it.docId }
    }

    /** "Addendum" amends "Lease agreement"; "Leave Policy 2025" replaces "Leave Policy 2023". */
    data class Relation(val from: DocumentRevision, val to: DocumentRevision, val verb: String)

    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val PHONE = Regex("(?<![\\w])(?:\\+91[\\s-]?)?[6-9]\\d{4}[\\s-]?\\d{5}(?![\\w])")
    // An ID: letters and digits together, often with - or /, e.g. INV-2026-104, PO/88/21, EMP-00281.
    private val REFERENCE = Regex("(?<![\\w/-])(?=[A-Za-z0-9/-]*\\d)(?=[A-Za-z0-9/-]*[A-Za-z])[A-Za-z][A-Za-z0-9]*(?:[-/][A-Za-z0-9]+)+(?![\\w/-])|(?<![\\w])(?:[A-Z]{2,5}\\d{3,})(?![\\w])")
    private val ACCOUNT = Regex("(?i)(?:a/c|account|acct)\\s*(?:no\\.?|number|#)?\\s*[:.-]?\\s*([Xx*]*\\d[\\dXx* -]{5,20}\\d)")
    private val AMOUNT = Regex("(?:₹|Rs\\.?|INR)\\s*(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d{3,}(?:\\.\\d{1,2})?)")
    private val DEAR = Regex("(?:^|\\n)\\s*Dear\\s+(?:(?:Mr|Mrs|Ms|Dr|Shri|Smt)\\.?\\s+)?((?!(?:Sir|Madam|Customer|Team|All|Parents?|Residents?|Hiring|Applicant|Candidate|Friends?)\\b)[A-Z][a-z]+(?:\\s[A-Z][a-z]+){1,2})\\s*,")
    /** "Ms. Tara Bose" and "Tara Bose" are one person. */
    private val TITLE_BEFORE_NAME = Regex("^(?i:(?:mr|mrs|ms|dr|shri|smt|sri)\\b\\.?\\s*)")
    private val COMPANY = Regex("\\b((?:[A-Z][\\w&.'-]*\\s){0,3}[A-Z][\\w&.'-]*)\\s+(Pvt\\.?\\s*Ltd\\.?|Private Limited|Limited|Ltd\\.?|LLP|Inc\\.?|Traders|Enterprises|Corporation|Industries|Associates|Solutions)\\b")
    private val PERSON_LABEL = Regex("(?i)\\b(?:name|tenant|landlord|lessee|lessor|employee|customer|client|candidate|bill(?:ed)? to|paid to|payee|payer|received from|issued to|student|applicant|owner|signed by)\\s*[:\\-]\\s*((?:Mr|Mrs|Ms|Dr|Shri|Smt)?\\.?\\s*[A-Z][a-z]+(?:\\s[A-Z][a-z]+){1,3})")
    private val HONORIFIC = Regex("\\b(?:Mr|Mrs|Ms|Dr|Shri|Smt)\\.?\\s+([A-Z][a-z]+(?:\\s[A-Z][a-z]+){1,2})")
    private val NOT_REFERENCE = Regex("(?i)^(?:covid-19|a4|mp3|mp4|h1|p\\d|page-?\\d+|\\d+-[a-z]+|wi-fi|e-mail|t-shirt)$")

    /** Every value of every kind in one document, with its first place. */
    fun values(doc: DocumentRevision): Map<Pair<Kind, String>, Pair<String, Citation>> {
        val out = LinkedHashMap<Pair<Kind, String>, Pair<String, Citation>>()
        for (b in doc.blocks) {
            if (b.kind == BlockKind.FURNITURE) continue
            val t = b.text
            fun add(kind: Kind, shown: String, key: String, start: Int, end: Int) {
                val k = kind to key
                if (key.isBlank() || k in out) return
                out[k] = shown to Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, start, end, t)
            }
            EMAIL.findAll(t).forEach { add(Kind.EMAIL, it.value, it.value.lowercase(), it.range.first, it.range.last + 1) }
            PHONE.findAll(t).forEach { m -> val d = m.value.filter(Char::isDigit).takeLast(10); add(Kind.PHONE, m.value.trim(), d, m.range.first, m.range.last + 1) }
            ACCOUNT.findAll(t).forEach { m -> val g = m.groups[1]!!; val d = g.value.filter(Char::isDigit); if (d.length >= 4) add(Kind.ACCOUNT, g.value.trim(), d.takeLast(4), g.range.first, g.range.last + 1) }
            REFERENCE.findAll(t).forEach { m ->
                val v = m.value
                if (NOT_REFERENCE.matches(v) || v.count(Char::isDigit) < 2 || DATE_LIKE.matches(v) || EMAIL.containsMatchIn(v)) return@forEach
                add(Kind.REFERENCE, v, v.uppercase().filter(Char::isLetterOrDigit), m.range.first, m.range.last + 1)
            }
            AMOUNT.findAll(t).forEach { m ->
                val v = BigDecimal(m.groupValues[1].replace(",", "")).stripTrailingZeros()
                if (v >= BigDecimal(100)) add(Kind.AMOUNT, m.value.trim(), v.toPlainString(), m.range.first, m.range.last + 1)
            }
            COMPANY.findAll(t).forEach { m -> add(Kind.COMPANY, m.value.trim(), m.value.lowercase().replace(Regex("[^a-z]"), "").replace(Regex("(pvtltd|privatelimited|limited|ltd)$"), ""), m.range.first, m.range.last + 1) }
            PERSON_LABEL.findAll(t).forEach { m -> val g = m.groups[1]!!; val n = g.value.replace(Regex("^(?:Mr|Mrs|Ms|Dr|Shri|Smt)\\.?\\s*"), ""); add(Kind.PERSON, n, n.lowercase(), g.range.first, g.range.last + 1) }
            HONORIFIC.findAll(t).forEach { m -> val g = m.groups[1]!!; add(Kind.PERSON, g.value, g.value.lowercase(), g.range.first, g.range.last + 1) }
        }
        // Names the document map read from records: the person on a résumé, the parties on a bill.
        fun record(kind: Kind, name: String, b: app.smartconvo.engine.Block) {
            val k = kind to name.lowercase().replace(Regex("[^a-z ]"), "").trim()
            if (k.second.length < 3 || k in out) return
            val at = b.text.indexOf(name.substringBefore(',')).coerceAtLeast(0)
            out[k] = name to Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, at, (at + name.substringBefore(',').length).coerceAtMost(b.text.length), b.text)
        }
        val agreement = app.smartconvo.engine.structure.Agreements.of(doc).prose
        for (t in listOf(app.smartconvo.engine.structure.Agreements.Topic.OWNER, app.smartconvo.engine.structure.Agreements.Topic.TENANT)) agreement[t]?.let { record(Kind.PERSON, it.value.replace(TITLE_BEFORE_NAME, ""), it.block) }
        // "Dear Gopal Reddy,": who a letter is written to.
        for (b in doc.blocks.take(20)) DEAR.find(b.text)?.let { record(Kind.PERSON, it.groupValues[1], b) }
        val resume = app.smartconvo.engine.structure.Resume.of(doc)
        if (resume.isResume()) resume.name?.let { n -> resume.nameBlock?.let { record(Kind.PERSON, n, it) } }
        if (app.smartconvo.engine.structure.Parties.isBill(doc)) for (p in app.smartconvo.engine.structure.Parties.of(doc)) {
            val first = p.name.substringBefore(',').trim()
            record(if (COMPANY.containsMatchIn(first) || Regex("(?i)\\b(studio|llp|inc|ltd|traders|store|services)\\b").containsMatchIn(first)) Kind.COMPANY else Kind.PERSON, first, p.block)
        }
        return out
    }

    private val DATE_LIKE = Regex("\\d{1,4}[-/]\\d{1,2}[-/]\\d{1,4}|\\d{1,2}[-/][A-Za-z]{3,9}[-/]\\d{2,4}")

    /** Values that appear in two or more of [docs], most useful kinds first. Amounts only when not too common. */
    fun links(docs: List<DocumentRevision>): List<Link> {
        if (docs.size < 2) return emptyList()
        val byKey = LinkedHashMap<Pair<Kind, String>, MutableList<Pair<String, Seen>>>()
        val all = docs.associateWith { values(it) }
        for ((d, vs) in all) for ((k, v) in vs) byKey.getOrPut(k) { mutableListOf() } += v.first to Seen(d, v.second)
        // A person or company named in one document's records is also linked where another document only mentions it.
        for ((k, seen) in byKey.entries.toList()) {
            if (k.first != Kind.PERSON && k.first != Kind.COMPANY) continue
            val name = seen.first().first.substringBefore(',').trim()
            if (name.split(' ').size < 2) continue
            val re = Regex("\\b${Regex.escape(name)}\\b", RegexOption.IGNORE_CASE)
            for (d in docs) {
                if (seen.any { it.second.doc.docId == d.docId }) continue
                for (b in d.blocks) {
                    if (b.kind == BlockKind.FURNITURE) continue
                    val m = re.find(b.text) ?: continue
                    seen += name to Seen(d, Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, m.range.first, m.range.last + 1, b.text)); break
                }
            }
        }
        return byKey.filter { (_, seen) -> seen.map { it.second.doc.docId }.distinct().size >= 2 }
            .map { (k, seen) -> Link(k.first, seen.first().first, seen.map { it.second }) }
            .sortedWith(compareBy({ it.kind.ordinal }, { -it.docs.size }))
    }

    private val AMENDS = Regex("(?i)\\b(addendum|amendment|supplement(?:ary)?|annexure|schedule|corrigendum|renewal)\\b")

    /** Document-level relations: amendments to an agreement, newer versions of the same document. */
    fun relations(docs: List<DocumentRevision>): List<Relation> {
        val out = mutableListOf<Relation>()
        for (a in docs) for (b in docs) {
            if (a.docId == b.docId) continue
            if (Versions.newer(a, b)?.docId == a.docId) out += Relation(a, b, "is a newer version of")
            val aTitle = a.name + " " + (a.blocks.firstOrNull()?.text?.take(80) ?: "")
            val bTitle = b.name + " " + (b.blocks.firstOrNull()?.text?.take(80) ?: "")
            if (AMENDS.containsMatchIn(aTitle) && !AMENDS.containsMatchIn(bTitle)) {
                // An addendum names or shares a reference/party with the main document.
                val shared = values(a).keys.intersect(values(b).keys).any { it.first != Kind.AMOUNT }
                val names = b.name.substringBeforeLast('.').lowercase().split(Regex("[^a-z]+")).filter { it.length > 3 }
                if (shared || names.any { it in a.blocks.joinToString(" ") { bl -> bl.text }.lowercase() }) out += Relation(a, b, "adds to")
            }
        }
        return out
    }

    /** Documents that mention [phrase] (case and spacing ignored), with the first place in each. */
    fun mentions(docs: List<DocumentRevision>, phrase: String): List<Seen> {
        val needle = phrase.trim().lowercase().replace(Regex("\\s+"), " ")
        if (needle.length < 3) return emptyList()
        val out = mutableListOf<Seen>()
        for (d in docs) for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE) continue
            val i = b.text.lowercase().replace(Regex("\\s+"), " ").indexOf(needle)
            if (i >= 0 && b.text.length == b.text.replace(Regex("\\s+"), " ").length) {
                out += Seen(d, Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, i, i + needle.length, b.text)); break
            } else if (i >= 0) {
                out += Seen(d, Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, 0, b.text.length, b.text)); break
            }
        }
        return out
    }
}
