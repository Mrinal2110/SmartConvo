package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered

/**
 * The document profile: whose document it is, read once from the top of the first page, the way an ATS reads
 * the contact header of a CV. Statements, letters, certificates and forms open with the holder's name, address,
 * phone and email, often beside the issuer's own address in a second column. Each value keeps its source span.
 *
 * Labelled values ("Name:", "Address:", "Mobile:") win. Otherwise: the name is the first short, digit-free line
 * at the top; the address is the address-like lines after it, joined back together across the issuer's lines
 * that a two-column header puts between them; the phone is a mobile number that no label calls an account,
 * customer or card number.
 */
object Holder {
    data class Value(val text: String, val cites: List<Citation>, val labelled: Boolean)

    data class Profile(
        val name: Value?,
        val address: Value?,
        val phone: Value?,
        val email: Value?,
    ) {
        val isEmpty get() = name == null && address == null && phone == null && email == null
    }

    enum class Ask { NAME, ADDRESS, CITY, PIN, PHONE, EMAIL }

    /** A line of a block with its character range, so a value can cite exactly what it came from. */
    private data class Line(val block: Block, val start: Int, val end: Int, val issuerBlock: Boolean = false) {
        val text: String get() = block.text.substring(start, end)
    }

    private val cache = object : LinkedHashMap<String, Profile>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Profile>?) = size > 64
    }

    fun of(doc: DocumentRevision): Profile = synchronized(cache) { cache.getOrPut(doc.key) { read(doc) } }

    /** Which profile field a question asks for, or null when it isn't a question about the holder. */
    fun ask(q: String): Ask? {
        val s = q.lowercase().replace('’', '\'')
        if (OTHER_PARTY.containsMatchIn(s)) return null
        // "Priya's email", "HR's phone", "whose ID is EMP-00281": about someone or something named, not the holder.
        if (POSSESSIVE.containsMatchIn(q) || Regex("\\b[A-Za-z]*\\d[\\w-]*\\d[\\w-]*\\b").containsMatchIn(q)) return null
        if (Regex("(?<!^)(?<![.?!]\\s)\\b[A-Z][a-z]{2,}").findAll(q.trim()).any { it.value.lowercase() !in QUESTION_WORDS }) return null
        return when {
            EMAIL_Q.containsMatchIn(s) -> Ask.EMAIL
            PHONE_Q.containsMatchIn(s) -> Ask.PHONE
            PIN_Q.containsMatchIn(s) -> Ask.PIN
            CITY_Q.containsMatchIn(s) -> Ask.CITY
            ADDRESS_Q.containsMatchIn(s) -> Ask.ADDRESS
            NAME_Q.containsMatchIn(s) -> Ask.NAME
            else -> null
        }
    }

    /** The holder's address, city or PIN only. */
    fun place(q: String, docs: List<DocumentRevision>): AnswerRecord? =
        if (ask(q) in setOf(Ask.ADDRESS, Ask.CITY, Ask.PIN)) answer(q, docs) else null

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val ask = ask(q) ?: return null
        // Bills have their own parties (billed to, shipped to, seller); résumés their own contact reader.
        val candidates = docs.filter { !Parties.isBill(it) && !Resume.of(it).isResume() }.filter { holderDocument(of(it)) }
        if (candidates.isEmpty()) return null
        // "Where does she live?" is about the holder only when one document in view has one.
        if (THIRD_PERSON.containsMatchIn(q.lowercase()) && (candidates.size != 1 || docs.size != 1)) return null
        // A contact detail across several documents belongs to whoever the question names; only "my" means the holder.
        if ((ask == Ask.PHONE || ask == Ask.EMAIL) && docs.size > 1 && !Regex("(?i)\\b(my|holder|registered|customer)\\b").containsMatchIn(q)) return null
        val found = candidates.mapNotNull { d -> pick(of(d), ask)?.let { d to it } }
        if (found.isEmpty()) return null
        val distinct = found.distinctBy { normal(it.second.text) }
        if (distinct.size == 1) {
            val (d, v) = distinct.single()
            val text = when (ask) {
                Ask.NAME -> if (WHOSE.containsMatchIn(q.lowercase())) "It's ${v.text}'s ${kindOf(d)}." else "${v.text}."
                else -> "${v.text}."
            }
            return answered(text, v.cites)
        }
        // Several documents, different values: say which is which.
        val lines = distinct.take(StructureQuestions.MAX_LIST).map { (d, v) -> "${d.name.substringBeforeLast('.')}: ${v.text}" }
        return answered(lines.joinToString("\n"), distinct.take(StructureQuestions.MAX_LIST).flatMap { it.second.cites })
    }

    /** A document that opens with a person: a name at the top, then their address or contact line. */
    private fun holderDocument(p: Profile): Boolean = p.name != null && (p.name.labelled || p.address != null || p.phone != null || p.email != null)

    private fun pick(p: Profile, ask: Ask) = when (ask) {
        Ask.NAME -> p.name
        Ask.ADDRESS -> p.address
        Ask.CITY -> p.address?.let { cityOf(it) }
        Ask.PIN -> p.address?.let { a -> PIN.find(a.text)?.let { Value(it.value, a.cites, a.labelled) } }
        Ask.PHONE -> p.phone
        Ask.EMAIL -> p.email
    }

    /** The city in a joined address: the part before the state or PIN, or a known city name. */
    private fun cityOf(a: Value): Value? {
        val parts = a.text.split(", ").map { it.trim() }
        val known = parts.firstOrNull { CITY_NAMES.containsMatchIn(it) && it.split(' ').size <= 3 }
        val beforeState = parts.indexOfFirst { STATE_NAMES.containsMatchIn(it) }.takeIf { it > 0 }?.let { parts[it - 1] }
        val city = known ?: beforeState ?: return null
        return Value(city.replace(Regex("(?i)\\s+(north|south|east|west|urban|rural)$"), ""), a.cites, a.labelled)
    }

    private fun kindOf(d: DocumentRevision): String {
        val head = d.blocks.take(30).joinToString(" ") { it.text }.lowercase() + " " + d.name.lowercase()
        return KINDS.firstOrNull { (re, _) -> re.containsMatchIn(head) }?.second ?: "document"
    }

    private fun normal(s: String) = s.lowercase().replace(Regex("[^a-z0-9@]"), "")

    // ------------------------------------------------------------------ reading

    private fun read(doc: DocumentRevision): Profile {
        val firstPage = doc.blocks.firstOrNull()?.locator?.page
        val top = doc.blocks.asSequence()
            .filter { it.kind != BlockKind.FURNITURE && it.kind != BlockKind.CELL }
            .filter { firstPage == null || it.locator.page == firstPage || it.locator.page == null }
            .take(TOP_BLOCKS).toList()
        // A block with any issuer line ("… branch …", "GSTIN") is the issuer's address, every line of it.
        val issuerBlocks = top.filter { b -> b.text.lines().any { ISSUER.containsMatchIn(it) } }.map { it.ordinal }.toSet()
        // Several people listed one after another (a staff list) is not one person's document.
        if (top.count { it.kind == BlockKind.HEADING && looksLikeName(it.text.lines().first()) } >= 2) return Profile(null, null, null, null)
        val lines = top.flatMap { linesOf(it) }.filter { it.text.isNotBlank() }.map { if (it.block.ordinal in issuerBlocks && !ISSUER.containsMatchIn(it.text)) it.copy(issuerBlock = true) else it }
        val accountish = accountNumbers(doc)

        val labelledName = labelled(doc, lines, NAME_LABEL)
        val labelledAddress = labelled(doc, lines, ADDRESS_LABEL, joinFollowing = true)
        val labelledPhone = labelled(doc, lines, PHONE_LABEL)?.takeIf { PHONE.containsMatchIn(it.text) }
        val labelledEmail = labelled(doc, lines, EMAIL_LABEL)?.takeIf { '@' in it.text }

        val name = labelledName ?: positionalName(doc, lines)
        val address = labelledAddress ?: positionalAddress(doc, lines, name)
        val phone = labelledPhone?.let { v -> PHONE.find(v.text)?.let { Value(clean(it.value), v.cites, true) } } ?: positionalPhone(doc, lines, accountish)
        val email = labelledEmail?.let { v -> EMAIL.find(v.text)?.let { Value(it.value, v.cites, true) } } ?: positionalEmail(doc, lines)
        return Profile(name, address, phone, email)
    }

    private fun linesOf(b: Block): List<Line> {
        val out = mutableListOf<Line>()
        var i = 0
        for (raw in b.text.split('\n')) {
            val lead = raw.length - raw.trimStart().length
            val trail = raw.length - raw.trimEnd().length
            if (raw.isNotBlank()) out += Line(b, i + lead, i + raw.length - trail)
            i += raw.length + 1
        }
        return out
    }

    /** "Name: Joshi Meena", or a "Customer Name" line with the value on the next line. */
    private fun labelled(doc: DocumentRevision, lines: List<Line>, label: Regex, joinFollowing: Boolean = false): Value? {
        for ((i, l) in lines.withIndex()) {
            val m = label.find(l.text) ?: continue
            if (m.range.first > 2) continue
            val restStart = l.start + m.range.last + 1
            val restText = l.block.text.substring(restStart, l.end)
            val lead = restText.length - restText.trimStart(' ', ':', '-', '–', '\t').length
            val vStart = restStart + lead
            if (vStart < l.end) {
                val parts = mutableListOf(Line(l.block, vStart, l.end))
                if (joinFollowing) parts += lines.drop(i + 1).takeWhile { n -> ADDRESSY.containsMatchIn(n.text) && !anyLabel(n.text) && !issuer(n.text) }.take(4)
                return value(doc, parts, true)
            }
            val next = lines.getOrNull(i + 1)?.takeIf { !anyLabel(it.text) } ?: continue
            val parts = mutableListOf(next)
            if (joinFollowing) parts += lines.drop(i + 2).takeWhile { n -> ADDRESSY.containsMatchIn(n.text) && !anyLabel(n.text) && !issuer(n.text) }.take(4)
            return value(doc, parts, true)
        }
        return null
    }

    private fun positionalName(doc: DocumentRevision, lines: List<Line>): Value? {
        val l = lines.take(NAME_LINES).firstOrNull { looksLikeName(it.text) } ?: return null
        return Value(titled(strip(l.text)), listOf(citeLine(doc, l)), false)
    }

    fun looksLikeName(raw: String): Boolean {
        val t = strip(raw)
        val words = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size !in 2..5 || t.length > 48) return false
        if (t.any { it.isDigit() || it in ":@/|#,;" }) return false
        if (!words.all { w -> w.first().isLetter() && w.all { it.isLetter() || it == '.' || it == '\'' || it == '-' } }) return false
        return !NOT_NAME.containsMatchIn(t.lowercase())
    }

    /**
     * Address lines after the name, skipping the issuer's lines that a two-column header puts in between
     * ("PPBL Noida branch … GSTIN"), and stopping at the phone or email line or the first label.
     */
    private fun positionalAddress(doc: DocumentRevision, lines: List<Line>, name: Value?): Value? {
        val startAt = name?.cites?.firstOrNull()?.let { c -> lines.indexOfFirst { it.block.ordinal == c.blockOrdinal && it.start == c.start } + 1 } ?: 0
        val parts = mutableListOf<Line>()
        var skipped = 0
        for (l in lines.drop(startAt.coerceAtLeast(0)).take(ADDRESS_WINDOW)) {
            val t = l.text
            if (issuer(t) || l.issuerBlock) { skipped++; continue }
            if (EMAIL.containsMatchIn(t) || (PHONE.containsMatchIn(t) && !ADDRESS_WORDS.containsMatchIn(t))) { if (parts.isNotEmpty()) break else continue }
            if (anyLabel(t)) { if (parts.isNotEmpty()) break else continue }
            if (ADDRESSY.containsMatchIn(t)) parts += l else if (parts.isNotEmpty()) break
        }
        if (parts.isEmpty()) return null
        return value(doc, parts, false)
    }

    private fun positionalPhone(doc: DocumentRevision, lines: List<Line>, accountish: Set<String>): Value? {
        for (l in lines) {
            if (anyLabel(l.text) && !PHONE_LABEL.containsMatchIn(l.text)) continue
            for (m in PHONE.findAll(l.text)) {
                val digits = m.value.filter(Char::isDigit)
                if (digits in accountish) continue
                if (Regex("\\d").containsMatchIn(l.text.substring(0, m.range.first).takeLast(1))) continue
                val s = l.start + m.range.first
                return Value(clean(m.value), listOf(cite(doc, l.block, s, s + m.value.length)), false)
            }
        }
        return null
    }

    private fun positionalEmail(doc: DocumentRevision, lines: List<Line>): Value? {
        for (l in lines) {
            if (issuer(l.text)) continue
            val m = EMAIL.find(l.text) ?: continue
            if (Regex("(?i)^(care|support|help|info|customer|service|noreply|no-reply)").containsMatchIn(m.value)) continue
            val s = l.start + m.range.first
            return Value(m.value, listOf(cite(doc, l.block, s, s + m.value.length)), false)
        }
        return null
    }

    /** Numbers a label calls an account, customer, card or reference number anywhere in the document. */
    private fun accountNumbers(doc: DocumentRevision): Set<String> =
        doc.blocks.flatMap { b -> ACCOUNT_LABEL.findAll(b.text).map { it.groupValues[1].filter(Char::isDigit) } }.filter { it.length >= 6 }.toSet()

    private fun value(doc: DocumentRevision, parts: List<Line>, labelled: Boolean): Value {
        // A line that ends without a comma runs on into the next ("…, MAGADI" / "ROAD, BANGALORE").
        val joined = StringBuilder()
        for (p in parts) {
            val t = strip(p.text)
            if (joined.isNotEmpty()) joined.append(if (joined.endsWith(",")) " " else " ")
            joined.append(t)
        }
        val text = joined.toString().split(Regex("\\s*,\\s*")).map { it.trim() }.filter { it.isNotBlank() }
            .joinToString(", ") { titled(it) }
        val cites = parts.groupBy { it.block.ordinal }.values.map { ls -> citeLine(doc, ls.first(), ls.last()) }
        return Value(text, cites, labelled)
    }

    private fun citeLine(doc: DocumentRevision, a: Line, b: Line = a) = cite(doc, a.block, a.start, b.end)

    private fun cite(doc: DocumentRevision, b: Block, s: Int, e: Int) = StructureQuestions.cite(doc, b, s, e)

    /** "AGRAHARA DASARAHALLI" reads as "Agrahara Dasarahalli"; codes with digits ("NO-502") and short forms stay. */
    fun titled(t: String): String {
        val letters = t.filter(Char::isLetter)
        if (letters.isEmpty() || letters.any(Char::isLowerCase)) return t
        return t.split(' ').joinToString(" ") { w ->
            if (w.any(Char::isDigit) || w.count(Char::isLetter) <= 1 || w in KEEP_CAPS) w
            else w.lowercase().split('-').joinToString("-") { it.replaceFirstChar(Char::titlecase) }
        }
    }
    private val KEEP_CAPS = setOf("PO", "PS", "NH", "SH", "HSR", "BTM", "JP", "MG", "HAL", "ITPL", "DLF", "IT", "USA", "UK", "UAE")

    private fun strip(t: String) = t.trim().trimStart('#', '*', '-', '•', ' ').trim()
    private fun clean(phone: String) = phone.trim().trim(',', '.')
    private fun issuer(t: String) = ISSUER.containsMatchIn(t)
    private fun anyLabel(t: String) = ANY_LABEL.containsMatchIn(t.trim())

    private const val TOP_BLOCKS = 14
    private const val NAME_LINES = 6
    private const val ADDRESS_WINDOW = 10

    private val NAME_LABEL = Regex("(?i)^(?:account\\s*holder(?:'s)?(?:\\s*name)?|holder(?:'s)?\\s*name|customer\\s*name|name\\s+of\\s+(?:the\\s+)?(?:account\\s*holder|customer|applicant|candidate|student|employee|tenant|insured|policy\\s*holder)|account\\s*name|applicant(?:'s)?\\s*name|student(?:'s)?\\s*name|employee\\s*name|policy\\s*holder(?:'s)?\\s*name|insured(?:'s)?\\s*name|full\\s*name|name)\\b(?:\\s*[:\\-–]|\\s*$)")
    private val ADDRESS_LABEL = Regex("(?i)^(?:(?:customer|communication|correspondence|residential|permanent|present|current|mailing|registered|home|postal)\\s+)?address(?:\\s+for\\s+communication)?\\b(?:\\s*[:\\-–]|\\s*$)")
    private val PHONE_LABEL = Regex("(?i)^(?:registered\\s+)?(?:mobile|mob|phone|ph|tel|telephone|contact)(?:\\s*(?:no|number|#))?\\.?(?:\\s*[:\\-–]|\\s*$)")
    private val EMAIL_LABEL = Regex("(?i)^(?:registered\\s+)?e-?mail(?:\\s*(?:id|address))?\\b(?:\\s*[:\\-–]|\\s*$)")
    private val ANY_LABEL = Regex("^[A-Za-z][A-Za-z ./()'-]{1,40}:\\s*")
    private val ACCOUNT_LABEL = Regex("(?i)(?:account|a/c|acct|customer\\s*id|cust\\s*id|card|ckyc|cif|crn|reference|ref|policy|folio|loan)[\\w .]{0,14}?[:\\-#]\\s*([X\\d][X\\d -]{5,24})")

    private val ISSUER = Regex("(?i)\\b(gstin|cin\\b|branch|bank\\s+(?:ltd|limited)|payments?\\s+bank\\s+ltd|registered\\s+office|regd\\.?\\s+office|head\\s+office|corporate\\s+office|toll[\\s-]?free|customer\\s+care|helpline|www\\.|https?://|ifsc|micr)")
    private val ADDRESS_WORDS = Regex("(?i)\\b(flat|house|h\\.?no|door|plot|block|floor|tower|wing|apartment|apt|road|rd|street|st|lane|marg|nagar|colony|sector|phase|layout|park|cross|main|village|post|taluk|tehsil|mandal|district|dist|city|state|near|opp|behind|beside|pin(?:code)?|india)\\b")
    private val ADDRESSY = Regex("(?i)\\b(flat|house|h\\.?no|door|plot|block|floor|tower|wing|apartment|apt|road|rd|street|lane|marg|nagar|colony|sector|phase|layout|park|cross|village|taluk|tehsil|mandal|district|dist|near|opp|india|bangalore|bengaluru|hyderabad|chennai|mumbai|delhi|pune|kolkata|noida|gurgaon|gurugram|karnataka|telangana|maharashtra|tamil\\s+nadu|andhra|kerala|gujarat|uttar\\s+pradesh)\\b|\\b\\d{6}\\b|\\bno[-.:\\s]*\\d")
    private val PHONE = Regex("(?<![\\d])(?:\\+91[\\s-]?|0)?[6-9]\\d{4}[\\s-]?\\d{5}(?![\\d])|(?<![\\d])\\+\\d{1,3}[\\s-]?\\(?\\d{2,4}\\)?[\\s-]?\\d{3,4}[\\s-]?\\d{3,4}(?![\\d])")
    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+")
    private val NOT_NAME = Regex("\\b(statement|account|bank|invoice|bill|receipt|certificate|report|summary|page|branch|limited|ltd|pvt|private|payments?|services?|india|homes|projects?|developers?|builders?|constructions?|realty|estates?|infra|ventures|properties|llp|enterprises|associates|solutions|technologies|group|foundation|trust|school|college|hospital|clinic|layout|approved|amenities|brochure|plots?|villas?|apartments?|details|customer|period|date|balance|tax|policy|card|form|application|letter|dear|sir|madam|subject|ref|to whom)\\b")

    private val OTHER_PARTY = Regex("\\b(bank'?s|branch|issuer|issued by|office|company'?s|seller|vendor|supplier|ship(?:ped|ping)?|deliver|bill(?:ed)? to|sender|landlord|employer|school'?s|college'?s|hospital'?s|nominee)\\b")
    private val THIRD_PERSON = Regex("\\b(he|his|him|she|her|they|their|them)\\b")
    private val POSSESSIVE = Regex("\\b[A-Za-z]{2,}'s\\b(?<!\\b(?:it|what|who|that|where|there|here|let|he|she|else|one)'s)")
    private val QUESTION_WORDS = setOf("what", "whats", "whose", "who", "where", "which", "is", "the", "my", "and", "any", "email", "phone", "address", "name", "mobile", "contact", "account", "statement", "document", "file", "holder", "customer", "registered", "i")
    private val WHOSE = Regex("\\bwhose\\b|\\bbelongs?\\b|\\bwho (?:owns|is (?:it|this) (?:for|of))\\b")
    private val NAME_Q = Regex("^name\\??$|\\bkis(?:ka|ki|ke)\\b|\\bmy statement or\\b|\\bname on the account\\b|\\bwhose\\b|\\b(?:account\\s*)?holder(?:'s)?(?:\\s*name)?\\b|\\bcustomer name\\b|\\bname on (?:it|this|the)\\b|\\bmy name\\b|\\bwhat(?:'s| is) the name\\b|\\bwho (?:owns|does (?:it|this) belong to|is (?:it|this)(?: \\w+)? (?:for|of|about))\\b|\\bwho(?:'s| is) the (?:account ?holder|customer|holder)\\b|\\bbelongs? to\\b|\\bin whose name\\b")
    private val ADDRESS_Q = Regex("(?<!e-?mail |mail )\\baddress\\b|\\bwhere (?:do|does) (?:\\w+ ){1,3}(?:live|stay|reside)\\b|\\bwhere (?:am i|is (?:he|she)) (?:living|staying)\\b|\\b(?:my|his|her) (?:home|house|residence)\\b|\\bresidential\\b|\\bpin ?code\\b")
    private val PHONE_Q = Regex("\\b(?:phone|mobile|mob|cell|contact|telephone)(?: ?(?:no|number|num|#))?\\b|\\bregistered number\\b|\\bnumber to call\\b")
    private val EMAIL_Q = Regex("\\be-?mail\\b|\\bmail (?:id|address)\\b")
    private val PIN_Q = Regex("\\bpin ?code\\b|\\bpostal code\\b|\\bpost code\\b|^zip(?: code)?\\??$|\\bzip code\\b|^pin\\??$")
    private val CITY_Q = Regex("\\bwhich city\\b|^city\\??$|\\bwhat city\\b|\\bwhich town\\b")
    private val PIN = Regex("(?<!\\d)\\d{6}(?!\\d)")
    private val STATE_NAMES = Regex("(?i)\\b(karnataka|telangana|maharashtra|tamil nadu|andhra pradesh|kerala|gujarat|uttar pradesh|delhi|west bengal|rajasthan|madhya pradesh|bihar|odisha|punjab|haryana|goa|assam)\\b")
    private val CITY_NAMES = Regex("(?i)\\b(bangalore|bengaluru|hyderabad|secunderabad|chennai|mumbai|delhi|new delhi|pune|kolkata|noida|gurgaon|gurugram|ahmedabad|jaipur|lucknow|kochi|coimbatore|visakhapatnam|vijayawada|mysore|mysuru|indore|bhopal|nagpur|surat|chandigarh)\\b")

    private val KINDS = listOf(
        Regex("statement") to "statement",
        Regex("passbook") to "passbook",
        Regex("certificate") to "certificate",
        Regex("policy") to "policy",
        Regex("payslip|salary slip|pay slip") to "payslip",
        Regex("report card|marks? (?:card|memo|sheet)|transcript") to "marks card",
        Regex("letter") to "letter",
        Regex("application|form") to "form",
    )
}
