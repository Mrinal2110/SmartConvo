package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.knowledge.Json
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Where a paper comes from: the address printed under the letterhead of a hospital, clinic, lab or company, and the
 * city, state and PIN code in it. Indian cities and their states come from knowledge/places.json, so "Kurnool - 518002"
 * is known to be in Andhra Pradesh even when the paper does not print the state. Read by words, not by layout.
 */
object Places {
    private val raw: Map<String, Any?> by lazy {
        @Suppress("UNCHECKED_CAST")
        Places::class.java.classLoader!!.getResourceAsStream("knowledge/places.json")?.bufferedReader(Charsets.UTF_8)?.use { Json.parse(it.readText()) as Map<String, Any?> }.orEmpty()
    }
    @Suppress("UNCHECKED_CAST") private val cities: Map<String, String> by lazy { (raw["cities"] as? Map<String, String>).orEmpty() + (raw["alias_states"] as? Map<String, String>).orEmpty() }
    @Suppress("UNCHECKED_CAST") private val districts: Map<String, String> by lazy { (raw["districts"] as? Map<String, String>).orEmpty() }
    @Suppress("UNCHECKED_CAST") private val aliases: Map<String, String> by lazy { (raw["aliases"] as? Map<String, String>).orEmpty() }
    @Suppress("UNCHECKED_CAST") private val states: List<String> by lazy { (raw["states"] as? List<String>).orEmpty() }

    /** Longest names first, so "Navi Mumbai" wins over "Mumbai". */
    private val cityNames: List<String> by lazy { (cities.keys + aliases.keys).distinct().sortedByDescending { it.length } }

    private val PIN = Regex("(?<![\\d-])([1-9]\\d{2})\\s?(\\d{3})(?![\\d-])")
    private val ADDRESS_WORD = Regex("(?i)\\b(road|rd\\.?|street|st\\.|lane|nagar|colony|sector|plot|d\\.?\\s?no|h\\.?\\s?no|door no|shop|floor|building|bldg|complex|cross|main|layout|hills|phase|block|near|opp\\.?|behind|marg|chowk|bazar|bazaar|pet|peth|puram|halli|wadi|ganj|pura|vihar|enclave)\\b")

    private val ASK = Regex("(?i)\\b(which|what)\\s+(city|town|state|place)\\b|\\bin which (city|town|state)\\b|\\bpin\\s?-?code\\b|\\bpincode\\b|\\bpostal code\\b|\\baddress\\b|\\bwhere\\b.*\\b(located|situated|based)\\b|\\bwhere is (the|this|that|my)\\s+\\w+\\s*\\??$")
    /** The person's own address is read elsewhere (holder, care-of); this reader is for the place that issued the paper. */
    private val PERSON = Regex("(?i)\\b(patient|my|his|her|their|insured|customer|employee|candidate|tenant|applicant)'?s?\\s+(home\\s+)?(address|city|state|pin)|\\b(live|lives|living|stay|stays|reside)\\b")

    data class Address(val doc: DocumentRevision, val blocks: List<Block>, val text: String, val city: String?, val state: String?, val stateFrom: String?, val pin: String?)

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (!ASK.containsMatchIn(q) || PERSON.containsMatchIn(q)) return null
        val a = docs.firstNotNullOfOrNull { of(it) } ?: return null
        val ql = q.lowercase()
        val cites = a.blocks.map { cite(a.doc, it) }
        return when {
            Regex("\\bpin|postal").containsMatchIn(ql) -> a.pin?.let { AnswerRecord(Outcome.ANSWERED, "PIN code: $it.", "PIN code: $it.", citations = cites) }
            Regex("\\bstate\\b").containsMatchIn(ql) -> a.state?.let { s ->
                val text = when (a.stateFrom) {
                    null -> "$s (from the address: ${a.text})."
                    else -> "$s. The paper doesn't print the state; ${a.stateFrom} is in $s by the list of Indian cities (address: ${a.text})."
                }
                AnswerRecord(Outcome.ANSWERED, text, text, citations = cites)
            }
            Regex("\\b(city|town)\\b").containsMatchIn(ql) -> a.city?.let { AnswerRecord(Outcome.ANSWERED, "$it (address: ${a.text}).", "$it.", citations = cites) }
            else -> AnswerRecord(Outcome.ANSWERED, "Address: ${a.text}.", "Address: ${a.text}.", citations = cites)
        }
    }

    /** The issuer's address: among the first lines of the paper, the line with a PIN code or a known city, plus the street line just above it. */
    fun of(doc: DocumentRevision): Address? {
        val top = doc.blocks.filter { it.kind != BlockKind.FURNITURE }.take(8)
        val lines = top.flatMap { b -> b.text.split('\n').map { b to it.trim() } }.filter { it.second.isNotEmpty() }.take(10)
        val idx = lines.indexOfFirst { (_, l) -> !Regex("(?i)\\b(ph|phone|tel|mob|mobile|fax|gstin|cin|email|e-mail)\\b").containsMatchIn(l.substringBefore(PIN.find(l)?.value ?: "\u0000")) &&
            (PIN.containsMatchIn(l) && (ADDRESS_WORD.containsMatchIn(l) || cityIn(l) != null || Regex("[A-Za-z]{3,}\\s*[-,]?\\s*[1-9]\\d{2}\\s?\\d{3}").containsMatchIn(l)) ||
                cityIn(l) != null && ADDRESS_WORD.containsMatchIn(l)) }
        if (idx < 0) return null
        val (block, line) = lines[idx]
        // "Road No. 2, Banjara Hills," on the line above belongs to the same address.
        val above = lines.getOrNull(idx - 1)?.takeIf { (_, l) -> ADDRESS_WORD.containsMatchIn(l) && !PIN.containsMatchIn(l) && l.length <= 80 }
        val text = listOfNotNull(above?.second, line).joinToString(", ").replace(Regex("\\s*,\\s*,"), ",").trim().trimEnd(',', '.')
        val pin = PIN.find(line)?.let { it.groupValues[1] + it.groupValues[2] }
        val named = states.firstOrNull { s -> Regex("(?i)\\b" + Regex.escape(s) + "\\b").containsMatchIn(text) }
        var city = cityIn(text)
        if (city == null && pin != null) {
            // A town the list doesn't hold: the words written just before the PIN ("Vashi, Navi Mumbai 400703").
            city = Regex("([A-Z][A-Za-z.]+(?:\\s+[A-Z][A-Za-z.]+)?)\\s*[-,]?\\s*$").find(line.substringBefore(PIN.find(line)!!.value).trimEnd(' ', '-', ','))?.groupValues?.get(1)?.takeIf { it !in states }
        }
        val canon = city?.let { aliases[it] ?: it }
        val listed = canon?.let { cities[it] } ?: districtIn(text)?.let { districts[it] }
        val state = named ?: listed
        return Address(doc, listOfNotNull(above?.first, block).distinct(), text, city, state, if (named == null && listed != null) (city ?: districtIn(text)) else null, pin)
    }

    private fun cityIn(s: String): String? = cityNames.firstOrNull { c -> Regex("(?<![A-Za-z])" + Regex.escape(c) + "(?![A-Za-z])").containsMatchIn(s) }
    private fun districtIn(s: String): String? = districts.keys.sortedByDescending { it.length }.firstOrNull { d -> Regex("(?<![A-Za-z])" + Regex.escape(d) + "(?![A-Za-z])").containsMatchIn(s) }
}
