package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite
import app.smartconvo.engine.table.Money
import java.math.BigDecimal

/**
 * Medical documents (Indian hospital paperwork): outpatient summaries and prescriptions, discharge
 * summaries, lab reports, hospital bills, TPA / insurer pre-authorisation letters and claim forms.
 *
 * The rules for this document type:
 *  1. One question, one value: "What is the BP?" answers "110/76 mmHg" and never the whole vitals row.
 *  2. Every value is quoted from a labelled line ("BP : 110/76 mmHg"), a label cell and the value cell
 *     beside it, or a named section ("CHIEF COMPLAINTS"), and cites that exact span.
 *  3. Everyday words map to the labels hospitals print (BP, SpO2, UHID, TPA, co-pay, pre-auth ...).
 *  4. Several documents of one case are read together: the bill against the authorised amount, the
 *     doctor and hospital from whichever paper names them. Sums are computed, never copied.
 *  5. Never interpret results or give advice: only what the paper says.
 */
object Medical {
    data class Pair(val label: String, val value: String, val doc: DocumentRevision, val block: Block, val start: Int, val end: Int,
                    val weak: Boolean = false, val more: List<Block> = emptyList()) {
        val key = norm(label).let { MedicalTerms.abbreviations[it] ?: it }
        fun citation(): Citation = cite(doc, block, start.coerceIn(0, block.text.length), end.coerceIn(start + 1, block.text.length))
        fun citations(): List<Citation> = listOf(citation()) + more.map { cite(doc, it) }
    }
    /** One lab result row: test, result, unit, reference range; [flagged] when the paper marks it or it is outside the range. */
    data class LabRow(val test: String, val value: String, val unit: String?, val range: String?, val group: String?, val flagged: Boolean, val doc: DocumentRevision, val blocks: List<Block>,
                      val info: LabInfo = LabInfo(null, null, null), val direction: Int = 0) {
        /** The vocabulary's name for the test, whatever this lab printed ("HAEMOGLOBIN-H5", "Hb", "Hgb" → Haemoglobin). */
        val canon: String? by lazy { MedicalTerms.testOf(test)?.name }
    }
    /** Where a result comes from: the day the sample was collected, the sample number and the lab that printed it. */
    data class LabInfo(val collected: String?, val sample: String?, val lab: String?)
    data class Drug(val name: String, val details: List<String>, val doc: DocumentRevision, val blocks: List<Block>)
    /** What kind of medical paper this is; it decides whose word counts first when papers disagree. */
    enum class Kind(val word: String) { DISCHARGE("discharge summary"), LAB("lab report"), BILL("hospital bill"), PREAUTH("authorisation letter"),
        QUERY("insurer query letter"), CONSULT("consultation note"), RADIOLOGY("scan report"), IMMUNIZATION("vaccination record"), CERTIFICATE("medical certificate"),
        WELLNESS("health check-up"), CLAIM_FORM("cashless request form"), ECARD("insurance card"), KYC("KYC form"), OTHER("paper") }
    data class Section(val name: String, val text: String, val doc: DocumentRevision, val block: Block, val start: Int, val end: Int, val more: List<Block> = emptyList())
    data class Read(val doc: DocumentRevision, val pairs: List<Pair>, val sections: List<Section>, val doctors: List<Pair>, val hospitals: List<Pair>, val items: List<Pair> = emptyList(),
                    val kind: Kind = Kind.OTHER, val labs: List<LabRow> = emptyList(), val drugs: List<Drug> = emptyList())

    // ------------------------------------------------------------------ detection

    private val CUES = Regex(
        "(?i)\\b(uhid|patient|hospital|diagnosis|prescription|outpatient|inpatient|ip (no|number)|op number|discharge summary|" +
            "chief complaints?|vitals|mmhg|spo2|tpa|pre-?auth\\w*|cashless|insured|co-?pay|admission|consultation|ward|" +
            "pharmacy|investigations?|reference range|specimen|pathology|radiology|surgeon|anaesthe\\w+|anesthe\\w+|haemoglobin|hemoglobin|" +
            "haematology|hematology|biochemistry|bio\\. ref|reference intervals?|test name|pathologist|mediclaim|claim no|ccn)\\b",
    )

    /** Short forms and insurance words that only medical papers print ("c/o", "K/c/o", "Tab.", "co-payment", "room rent"). */
    private val TERM_CUES = Regex("(?i)(?<![A-Za-z/])(c/o|k/c/o|o/e|h/o|imp:|rx:?|adv:|tab\\.|cap\\.|syp\\.|inj\\.|opd|mbbs|md\\b|doa|dod|bp|pr \\d|afebrile|micturition|claim id|policy no|co-?payment|room rent|query letter|nabl|lab no|referred by|sample collected|biological reference|observed value|hospitali[sz]ation|insurer|consultant visits|particulars|usg|ultrasound|sonograph\\w*|radiolog\\w*|imaging|impression|opinion|echotexture|lesion|date of study|vaccin\\w*|booster|immuni[sz]ation|batch no|next due|nkda)(?![A-Za-z])|(?<![A-Za-z])(?:chief complaint|history of present illness|hpi|review of systems|ros|past medical history|pmh|past surgical history|psh|social history|family history|disposition)\\s*(?::|-\\s|\\n)")

    /** A medical document has several of these cue words, not just one ("medical insurance" in an offer letter). */
    fun isMedical(doc: DocumentRevision): Boolean = synchronized(isCache) {
        isCache.getOrPut(doc) {
            // An act or constitution ("14. Equality before law.—", "Section 4") uses words like admission, ward or consultation
            // in its articles; numbered legal parts mean a law, not a medical paper.
            if (doc.blocks.count { b -> Outline.BARE_ACT.containsMatchIn(b.text) || Regex("(?i)^\\s*(section|article|clause)\\s+\\d").containsMatchIn(b.text) } >= 5) return@getOrPut false
            val text = doc.blocks.take(200).joinToString(" ") { it.text }
            val cues = CUES.findAll(text).map { it.value.lowercase() }.toSet().size + TERM_CUES.findAll(text).map { it.value.lowercase() }.toSet().size
            // Known lab test names printed with a value count too, so a bare lab printout is recognised by its terms.
            // A prescription of brand names ("Allegra 120  0-0-1 x 5 days"): each brand line with a dose counts as a cue.
            val brandLines = if (cues >= 4) 0 else doc.blocks.take(200).flatMap { it.text.split('\n') }.count { l ->
                val w = l.trim().replace(Regex("^(?:[-•*]\\s*)?(\\d+\\s*[.)]\\s*)?(?i:(?:tab|cap|syp|inj)\\.?\\s+)?"), "").split(Regex("\\s+"))
                // The dose first: the brand list is large, and most papers have no dose line at all.
                w.isNotEmpty() && Regex("(?i)(?<![\\d-])[0-2½]\\s*-\\s*[0-2½]\\s*-\\s*[0-2½]|\\b(od|bd|tds|tid|hs|sos)\\b|x\\s*\\d+\\s*days?").containsMatchIn(l) && MedicineNames.isBrandWord(w[0]) }
            if (cues + minOf(brandLines, 3) >= 4) return@getOrPut true
            val tests = if (cues >= 4) 0 else MedicalTerms.tests.count { t -> t.aliases.any { a -> Regex("(?i)(?<![A-Za-z])" + Regex.escape(a) + "(?![A-Za-z])[^\\n]{0,40}\\d").containsMatchIn(text) } }
            cues + minOf(tests, 4) >= 4
        }
    }
    private val isCache = java.util.WeakHashMap<DocumentRevision, Boolean>()

    // ------------------------------------------------------------------ reading

    private val cache = java.util.WeakHashMap<DocumentRevision, Read>()
    fun of(doc: DocumentRevision): Read = synchronized(cache) { cache.getOrPut(doc) { read(doc) } }

    private val LABEL_VALUE = Regex("^\\s*[•*·-]?\\s*([A-Za-z][A-Za-z0-9 ()/&'.#%,-]{1,45}?)\\s*:-?\\s*(\\S.*?)\\s*$")
    private val SAC = Regex("\\(\\s*\\d{4,8}\\s*\\)") // service codes in bill rows: "Room Rent(999311 )"
    private val VALUEISH = Regex("^[:\\s]*([₹`]?\\s*-?[\\d][\\d,./%:-]*\\s*[A-Za-z%/]{0,8}(\\s*[A-Za-z/]{1,6})?)\\s*$")
    private val HEADINGS = listOf(
        "CHIEF COMPLAINTS", "HISTORY OF PRESENT ILLNESS", "PAST HISTORY", "PHYSICAL EXAMINATION", "TESTS / PROCEDURES ADVISED",
        "INVESTIGATIONS ADVISED", "REFERRED TO", "PLAN", "VITALS", "ADMISSION PLAN", "FINAL DIAGNOSIS", "PROVISIONAL DIAGNOSIS", "DIAGNOSIS",
        "MEDICATIONS", "MEDICINES", "PRESCRIPTION", "ADVICE", "ADVICE ON DISCHARGE", "FOLLOW UP", "COURSE IN HOSPITAL", "PROCEDURE DONE",
        "DOCUMENTS TO BE PROVIDED BY THE HOSPITAL IN SUPPORT OF THE CLAIM", "TERMS AND CONDITIONS OF AUTHORIZATION",
    )
    private val HEADING_RE = Regex("(?<![A-Za-z])(" + HEADINGS.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![A-Za-z])")

    private fun read(doc: DocumentRevision): Read {
        val pairs = mutableListOf<Pair>()
        val items = mutableListOf<Pair>()
        val blocks = doc.blocks.filter { it.kind != BlockKind.FURNITURE || LABEL_VALUE.containsMatchIn(it.text) }
        for ((i, b) in blocks.withIndex()) {
            // "Label : value" on each line of a block (layout joins lines with " / " or new lines).
            var offset = 0
            for (line in b.text.split(Regex("\n| / ")).flatMap { splitLabels(it) }) {
                val at = b.text.indexOf(line, offset).coerceAtLeast(0); offset = at + line.length
                LABEL_VALUE.find(line)?.let { m ->
                    val label = m.groupValues[1].trim(); val value = m.groupValues[2].trim()
                    if (value.isNotEmpty() && Text.contentTokens(label).isNotEmpty() && label.count { it == '(' } == label.count { it == ')' } && !label.any { it.isDigit() && label.length < 3 })
                        pairs += Pair(label, value, doc, b, at + m.groups[2]!!.range.first, at + m.groups[2]!!.range.last + 1)
                }
            }
            // A label cell, then its value cell: "• BP" | ": 110/76 mmHg", "Deposit (…)" | "10,000.00".
            if (b.kind == BlockKind.CELL && i + 1 < blocks.size && blocks[i + 1].kind == BlockKind.CELL) {
                val next = blocks[i + 1]
                // "Patient Name" | ": S Kumar", "Insured Card ID number:" | "ABC123": any short text after a colon is the value.
                val nt = next.text.trim()
                val textValue = when {
                    nt.startsWith(":") && VALUEISH.find(nt) == null -> nt.removePrefix(":").trim()
                    b.text.trim().endsWith(":") && !nt.endsWith(":") -> nt
                    else -> null
                }?.takeIf { it.length in 1..80 && !PLACEHOLDER.matches(it) }
                if (textValue != null && b.text.count { it.isLetter() } >= 2) {
                    val st = next.text.indexOf(textValue).coerceAtLeast(0)
                    pairs += Pair(b.text.trim().trimEnd(':').replace(" / ", " "), textValue, doc, next, st, st + textValue.length)
                } else if (VALUEISH.find(nt) == null && !nt.contains(':') && nt.length in 1..60 && b.text.length <= 40 && b.text.none { it.isDigit() } &&
                    b.text.count { it.isLetter() } >= 3 && !b.text.contains(':')) {
                    // A label cell with no colon and a text cell beside it ("Condition on discharge" | "Stable"): kept as weak.
                    pairs += Pair(b.text.trim().replace(" / ", " "), nt, doc, next, next.text.indexOf(nt).coerceAtLeast(0), next.text.indexOf(nt).coerceAtLeast(0) + nt.length, weak = true)
                }
                val label = SAC.replace(b.text.substringBefore(" / ").trim().trimStart('•', '*', '·', '-', ' '), "").substringBefore(" (").trim()
                // A bill row "Pharmacy | 1 | 18,250.00 | 18,250.00": quantity and rate come first, the amount is the last money cell.
                val run = blocks.drop(i + 1).take(4).takeWhile { it.kind == BlockKind.CELL && VALUEISH.find(it.text.trim()) != null && it.text.none(Char::isLetter) }
                val amountCell = if (run.size >= 2 && Regex("^\\d{1,3}$").matches(run.first().text.trim()) && Regex("^[\\d,]+\\.\\d{2}$").matches(run.last().text.trim())) run.last() else next
                val vm = VALUEISH.find(amountCell.text.trim())
                if (vm != null && label.count { it.isLetter() } >= 2 && VALUEISH.find(b.text.trim()) == null && !b.text.trim().endsWith(":")) {
                    val v = vm.groupValues[1].trim()
                    val s = amountCell.text.indexOf(v).coerceAtLeast(0)
                    val p = Pair(label, v, doc, amountCell, s, s + v.length)
                    pairs += p
                    // An item row of a bill: serial number, service (with its SAC code), amount; first page only.
                    if (i > 0 && Regex("^\\d{1,3}$").matches(blocks[i - 1].text.trim()) && SAC.containsMatchIn(b.text) && Money.isMoney(v) && b.locator.page == 1) items += p
                }
            }
        }
        // "Total claimed amount        Rs. 3,42,600": a label, a wide gap, then an amount; no colon at all.
        for (b in blocks) {
            var at = 0
            for (line in b.text.split(Regex("\n| / "))) {
                val st = b.text.indexOf(line, at).coerceAtLeast(0); at = st + line.length
                val m = Regex("^\\s*([A-Za-z][A-Za-z ().,'&-]{2,50}?)\\s{2,}((?:Rs\\.?|INR|₹)\\s*[\\d,]+(?:\\.\\d+)?(?:/-)?)\\s*$").find(line) ?: continue
                pairs += Pair(m.groupValues[1].trim(), m.groupValues[2].trim(), doc, b, st + m.groups[2]!!.range.first, st + m.groups[2]!!.range.last + 1)
            }
        }
        // "Surgery / Procedure Name / CYSTOSCOPY + BIOPSY", "Date / 14-Jul-2026": table header words, then the value.
        for (b in blocks) if (b.kind == BlockKind.PARAGRAPH && !b.text.contains(':')) {
            val segs = b.text.split(Regex(" / |\n")).map { it.trim() }.filter { it.isNotEmpty() }
            if (segs.size > 5) continue
            if (segs.size >= 2 && segs.last().isNotBlank() && segs.dropLast(1).all { it.length <= 30 && it.none(Char::isDigit) }) {
                val v = segs.last(); val st = b.text.lastIndexOf(v)
                pairs += Pair(segs.dropLast(1).joinToString(" "), v, doc, b, st, st + v.length, weak = true)
            }
        }
        // Notes, findings and histories run on over the next lines: those lines belong to the value.
        for ((k, p) in pairs.withIndex()) if (Regex("(?i)(notes?|findings?|history|discussion|remarks?)$").containsMatchIn(p.label.trim())) {
            val at = blocks.indexOf(p.block)
            val more = blocks.drop(at + 1).takeWhile { it.kind == BlockKind.PARAGRAPH }.filter { !Regex("^Date\\b").containsMatchIn(it.text) }.take(4)
            if (more.isNotEmpty()) pairs[k] = p.copy(value = (listOf(p.value) + more.map { it.text }).joinToString(" "), more = more)
        }
        // Sections: a heading block or a heading inside a run-on paragraph, up to the next heading.
        val sections = mutableListOf<Section>()
        for ((i, b) in blocks.withIndex()) {
            val hits = HEADING_RE.findAll(b.text).toList()
            if (hits.size == 1 && hits[0].value.length >= b.text.trim().length - 2) {
                // A heading on its own line: its body is the blocks under it, up to the next heading or capitals line.
                val body = blocks.drop(i + 1).takeWhile { n -> n.kind != BlockKind.HEADING && HEADING_RE.find(n.text)?.let { h -> h.range.first == 0 && h.value.length >= n.text.trim().length - 2 } != true }.take(12)
                    .let { bs -> if (bs.isEmpty()) bs else listOf(bs[0]) + bs.drop(1).takeWhile { HEADING_RE.find(it.text) == null } }
                if (body.isEmpty()) continue
                val firstEnd = HEADING_RE.find(body[0].text)?.range?.first ?: body[0].text.length
                val text = (listOf(body[0].text.substring(0, firstEnd)) + body.drop(1).map { it.text }).joinToString(" ").trim().trimEnd(':', '/', ' ')
                if (text.isNotEmpty()) sections += Section(hits[0].value, text, doc, body[0], 0, body[0].text.substring(0, firstEnd).trimEnd().length.coerceAtLeast(1), body.drop(1))
                continue
            }
            for ((k, h) in hits.withIndex()) {
                val from = h.range.last + 1
                val to = hits.getOrNull(k + 1)?.range?.first ?: b.text.length
                val raw = b.text.substring(from, to)
                val text = raw.trim().trimStart(':', '-', '/', ' ').trimEnd(':', '/', ' ', '•').trim()
                if (text.isNotEmpty()) {
                    val s = b.text.indexOf(text, from)
                    sections += Section(h.value, text, doc, b, s, s + text.length)
                } else if (k == hits.lastIndex) {
                    // "… TESTS / PROCEDURES ADVISED:" at a block's end: its body is the next block.
                    val n = blocks.getOrNull(i + 1)?.takeIf { it.kind != BlockKind.HEADING } ?: continue
                    val stop = HEADING_RE.find(n.text)?.range?.first ?: n.text.length
                    val t = n.text.substring(0, stop).trim().trimEnd(':', '/', ' ')
                    if (t.isNotEmpty()) sections += Section(h.value, t.trimStart('•', ' '), doc, n, 0, n.text.substring(0, stop).trimEnd().length.coerceAtLeast(1))
                }
            }
        }
        // The doctor: a "Doctor Name" label, or a heading line that starts with "Dr.".
        val doctors = pairs.filter { Regex("(?i)^((treating|attending|primary|admitting|chief|operating)\\s+)?(doctor|consultant|physician|surgeon)(\\s+(name|in charge|in-charge))?$|^(doctor|dr\\.?) name$").matches(it.label.trim()) }.toMutableList()
        for (b in blocks) Regex("^Dr\\.?\\s+[A-Z][A-Za-z.]+(\\s+[A-Z][A-Za-z.]+){0,3}").find(b.text.trim())?.takeIf { b.kind == BlockKind.HEADING || b.text.length < 80 }?.let { m ->
            val s = b.text.indexOf(m.value); doctors += Pair("Doctor", m.value.trim(), doc, b, s, s + m.value.trim().length)
        }
        val hospitals = mutableListOf<Pair>()
        for (b in blocks) Regex("(?i)\\b[A-Z][A-Za-z]+\\s+HOSPITALS?\\b(\\s*[-,]?\\s*[A-Z][A-Za-z]+(\\s+[A-Z][A-Za-z]+)?)?").find(b.text)?.let { m ->
            hospitals += Pair("Hospital", m.value.trim(), doc, b, m.range.first, m.range.last + 1)
        }
        // A name heading on its own ("Dr. A B") is the best source; "Dr. A B Outpatient Summary" is cut at the title words.
        val docs2 = doctors.map { d -> d.copy(value = d.value.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").replace(Regex("\\s+(Outpatient|Inpatient|Summary|Prescription|Discharge|Consultation|UROLOGY|MBBS|MD|MS)\\b.*$"), "")) }
            .sortedBy { it.block.text.length }
        // Layout-free readers: known test names, section words and dosage forms wherever they are printed.
        val cellLabs = labRows(doc)
        val termLabs = MedicalTerms.labs(doc) { labInfo(doc, it) }.filter { t -> cellLabs.none { c -> c.canon == t.canon && c.value == t.value } }
        val oldDrugs = drugs(doc)
        val termDrugs = MedicalTerms.drugs(doc).filter { t -> oldDrugs.none { o -> o.name.substringBefore(' ').equals(t.name.substringAfter(' ').substringBefore(' '), true) || o.name.equals(t.name, true) } }
        return Read(doc, pairs, sections + MedicalTerms.sections(doc), docs2, hospitals, items, kindOf(doc), cellLabs + termLabs, oldDrugs + termDrugs)
    }

    /**
     * "Procedure Date:01-Jan-2026-Procedure Name:XYZ …", "Claim Number: 1234567 … Date: 01/01/2026": a second
     * label starts a new pair, but only once the first label's colon has been passed.
     */
    private fun splitLabels(line: String): List<String> {
        val first = line.indexOf(':').takeIf { it > 0 } ?: return listOf(line)
        if (first + 2 >= line.length) return listOf(line)
        val next = Regex("[\\s-]+([A-Z][A-Za-z]+(?: [A-Za-z]+){0,3})\\s?:(?!\\d)").find(line, first + 2) ?: return listOf(line)
        return listOf(line.substring(0, next.range.first)) + splitLabels(line.substring(next.groups[1]!!.range.first))
    }

    private val PLACEHOLDER = Regex("(?i)^[\\s(]*(dd|mm|yy|yyyy|hh)([-/: ]+(dd|mm|yy|yyyy|hh))+[\\s)]*$|^[-–:./\\s]*$")

    fun kindOf(doc: DocumentRevision): Kind {
        val top = doc.blocks.take(40).joinToString(" ") { it.text }.lowercase()
        return when {
            "discharge summary" in top -> Kind.DISCHARGE
            Regex("test name|bio\\. ref|reference interval|biological reference|observed value|diagnostics|laborator|sample collected|lab no").containsMatchIn(top) && !Regex("final bill|bill no").containsMatchIn(top) -> Kind.LAB
            MedicalTerms.kinds.firstOrNull { (k, re) -> k == "RADIOLOGY" && re.findAll(top).map { it.value }.toSet().size >= 2 } != null -> Kind.RADIOLOGY
            MedicalTerms.kinds.firstOrNull { (k, re) -> k == "IMMUNIZATION" && re.findAll(top).map { it.value }.toSet().size >= 2 } != null -> Kind.IMMUNIZATION
            MedicalTerms.kinds.firstOrNull { (k, re) -> k == "CERTIFICATE" && re.containsMatchIn(top) } != null -> Kind.CERTIFICATE
            Regex("deficiency|additional info|query letter|are required to process|kindly (provide|submit|furnish)").containsMatchIn(doc.blocks.joinToString(" ") { it.text }.lowercase()) -> Kind.QUERY
            Regex("authori[sz]ation letter|cashless authori|cashless approval|pleased to approve").containsMatchIn(top) -> Kind.PREAUTH
            Regex("bill of supply|interim bill|final bill|bill no").containsMatchIn(top) -> Kind.BILL
            Regex("outpatient|prescription|op number|\\bopd\\b|\\brx\\b|c/o").containsMatchIn(top) -> Kind.CONSULT
            Regex("request for cashless|cashless hospitali").containsMatchIn(top) -> Kind.CLAIM_FORM
            Regex("know your customer|kyc").containsMatchIn(top) -> Kind.KYC
            MedicalTerms.kinds.firstOrNull { (k, re) -> k == "WELLNESS" && re.containsMatchIn(top) } != null -> Kind.WELLNESS
            Regex("e-?card|insurance tpa|mediclaim policy").containsMatchIn(top) -> Kind.ECARD
            else -> Kind.OTHER
        }
    }

    private val RESULT = Regex("^([<>]?\\s*\\d[\\d,]*(?:\\.\\d+)?)\\s*(\\*|H|L|High|Low)?$")
    private val RANGE = Regex("^[<>]?\\s*'?\\d[\\d,.]*\\s*-\\s*[<>]?\\d[\\d,.]*$|^[<>]\\s*\\d[\\d,.]*$")
    private val UNIT = Regex("^(%|[A-Za-z][A-Za-z/.µ]*(/[A-Za-z.]+)?|fl|fL|Fl)$")
    private val LAB_CODE = Regex("(?i)-(H5|S-core|ROC|core)\\b|,\\s*(serum|plasma|whole blood( edta)?)\\b.*$")

    /** Lab tables: a test name cell, its result, then unit and reference range in either order. */
    private fun labRows(doc: DocumentRevision): List<LabRow> {
        val bs = doc.blocks.filter { it.kind != BlockKind.FURNITURE }
        val out = mutableListOf<LabRow>()
        var group: String? = null
        var i = 0
        while (i < bs.size) {
            val b = bs[i]; val t = b.text.trim()
            if (b.kind != BlockKind.CELL && t == t.uppercase() && t.count { it.isLetter() } > 6) group = t
            val v = bs.getOrNull(i + 1)?.takeIf { it.kind == BlockKind.CELL }?.text?.trim()?.let { RESULT.find(it) }
            if (b.kind == BlockKind.CELL && v != null && t.count { it.isLetter() } >= 2 && !t.contains(':') && RESULT.find(t) == null && !RANGE.matches(t)) {
                var unit: String? = null; var range: String? = null
                val used = mutableListOf(b, bs[i + 1])
                for (n in bs.drop(i + 2).take(3)) {
                    if (n.kind != BlockKind.CELL) break
                    val x = n.text.trim()
                    when {
                        range == null && RANGE.matches(x) -> { range = x.replace("'", ""); used += n }
                        unit == null && UNIT.matches(x) && x.length <= 14 -> { unit = x; used += n }
                        else -> break
                    }
                }
                if (unit != null || range != null) {
                    val name = LAB_CODE.replace(t.substringBefore(" / ").substringBefore("\n"), "").trim().trimEnd(',', '-').trim()
                    val num = v.groupValues[1].replace(",", "").replace(" ", "").trimStart('<', '>').toDoubleOrNull()
                    val bounds = range?.let { Regex("([\\d.]+)\\s*-\\s*[<>]?([\\d.]+)").find(it.replace(",", "")) }?.let { (if (range.trimStart().startsWith("<")) 0.0 else it.groupValues[1].toDoubleOrNull()) to it.groupValues[2].toDoubleOrNull() }
                    val out1 = num != null && bounds?.first != null && bounds.second != null && (num < bounds.first!! || num > bounds.second!!)
                    out += LabRow(name, v.groupValues[1], unit, range, group, v.groupValues[2].isNotEmpty() || out1, doc, used, labInfo(doc, b.locator.page))
                    i += used.size; continue
                }
            }
            i++
        }
        return out
    }

    private fun labInfo(doc: DocumentRevision, page: Int?): LabInfo {
        val bs = doc.blocks.filter { it.locator.page == page }
        val text = bs.joinToString("\n") { it.text }
        val at = bs.indexOfFirst { Regex("(?i)^collected").containsMatchIn(it.text.trim()) }
        val date = Regex("\\b\\d{1,2}[-/ ][A-Za-z]{3}[-/ ]\\d{4}\\b|\\b\\d{1,2}/\\d{1,2}/\\d{4}\\b")
        // The collection date, never the registration or report date: "Sample Drawn On", "Collected", "Collection Date/Time".
        val inLine = Regex("(?i)(collected|collection|drawn|sample date|sample taken)[^\\n]{0,40}?(" + date.pattern + ")").find(text)?.groupValues?.get(2)
        val notOther = text.lines().filterNot { Regex("(?i)register|report(ed)?\\b|print|generated|received").containsMatchIn(it) }.firstNotNullOfOrNull { date.find(it)?.value }
        val collected = inLine ?: (if (at >= 0) bs.drop(at).take(3).firstNotNullOfOrNull { date.find(it.text)?.value } else null) ?: notOther ?: date.find(text)?.value
        val sample = Regex("(?i)\\bSIN\\b[^0-9]{0,20}(\\d{6,})").find(text)?.groupValues?.get(1)
        val client = bs.indexOfFirst { Regex("(?i)^client name|^lab(oratory)? name|^centre|^center").containsMatchIn(it.text.trim()) }.takeIf { it >= 0 }
            ?.let { i -> bs.getOrNull(i + 1)?.text?.trim()?.removePrefix(":")?.trim() }?.takeIf { it.isNotEmpty() }
        val signer = Regex("Dr\\.?\\s+[A-Z][a-z]+(\\s+[A-Z][a-z]+){0,2}(?=[^\\n]{0,60}patholog)", RegexOption.IGNORE_CASE).find(text.replace("\n", " "))?.value
        return LabInfo(collected, sample, client ?: signer?.let { "signed by $it" })
    }

    private val DRUG = Regex("^([A-Z][A-Z0-9.+\\- ]{2,}?(?:\\s(?:TAB|CAP|CV|SYP|SYRUP|INJ|PLUS|D \\d+MG|M \\d+MG)\\b[A-Z0-9 /]*|\\s\\d+\\s?(?:MG|ML)\\b[A-Z0-9 /]*))")
    private val DOSE_INFO = Regex("(?i)hourly|daily|once|twice|thrice|bed ?time|after|before|\\d+\\s*day|oral|tablet|capsule|\\d+\\s*ml")

    /** Discharge or prescription medicines: the drug, then how often, when and for how long. */
    private fun drugs(doc: DocumentRevision): List<Drug> {
        val bs = doc.blocks.filter { it.kind != BlockKind.FURNITURE }
        val start = bs.indexOfFirst { Regex("(?i)^(discharge medication|medications?|medicines|prescription|rx)\\b").containsMatchIn(it.text.trim()) }
        if (start < 0) return emptyList()
        val region = bs.drop(start + 1).takeWhile { !(it.kind == BlockKind.HEADING && Regex("(?i)examination|instructions|advice|follow").containsMatchIn(it.text)) }.take(80)
        val out = mutableListOf<Drug>()
        for ((k, b) in region.withIndex()) {
            if (b.kind != BlockKind.CELL) continue
            val m = DRUG.find(b.text.trim()) ?: continue
            val name = m.value.trim()
            if (Regex("^\\d").containsMatchIn(name)) continue
            val details = region.drop(k + 1).take(5).takeWhile { DRUG.find(it.text.trim()) == null }.filter { DOSE_INFO.containsMatchIn(it.text) }
            val extra = b.text.trim().removePrefix(name).trim().takeIf { DOSE_INFO.containsMatchIn(it) }
            out += Drug(name, listOfNotNull(extra) + details.map { it.text.trim() }, doc, listOf(b) + details)
        }
        return out
    }

    // ------------------------------------------------------------------ concepts

    /** What people ask → the labels and sections Indian hospital papers print for it, best first. */
    private data class Concept(val name: String, val asked: Regex, val labels: List<Regex>, val sections: List<String> = emptyList())

    private fun r(s: String) = Regex("(?i)$s")
    private val CONCEPTS = listOf(
        Concept("Blood pressure", r("\\b(bp|blood pressure)\\b"), listOf(r("^(bp|blood pressure)$"))),
        Concept("Pulse", r("\\b(pulse|heart rate)\\b"), listOf(r("^(pulse( rate)?|heart rate|hr)$"))),
        Concept("Temperature", r("\\b(temp|temperature|fever)\\b"), listOf(r("^temp(erature)?$"))),
        Concept("Respiratory rate", r("\\b(resp(iratory)? rate|breathing rate|rr)\\b"), listOf(r("^(resp(iratory)? rate|rr)$"))),
        Concept("SpO2", r("\\b(spo2|oxygen|saturation|o2)\\b"), listOf(r("^spo2$"))),
        Concept("Height", r("\\bheight|how tall\\b"), listOf(r("^height$"))),
        Concept("Weight", r("\\bweight|how heavy|weigh\\b"), listOf(r("^weight$"))),
        Concept("BMI", r("\\bbmi|body mass\\b"), listOf(r("^bmi$"))),
        Concept("BSA", r("\\bbsa|body surface\\b"), listOf(r("^bsa$"))),
        Concept("Pain score", r("\\bpain\\b"), listOf(r("^pain score"))),
        Concept("Allergy", r("\\ballerg"), listOf(r("^allerg"))),
        Concept("Date of birth", r("\\b(date of birth|dob|born|birth ?date|birthday)\\b"), listOf(r("(^|\\b)(date of birth|dob)\\*?$"))),
        Concept("Sample collected", r("\\b(collected|sample (taken|collected|drawn)|collection|drawn)\\b"), listOf(r("^(sample )?(collected|drawn|collection)( on| date| date ?/ ?time| time)?$"), r("^sample (date|drawn on|collected on)$"))),
        Concept("Scan date", r("\\b(when|date|day)\\b.*\\b(scan|x-?ray|ct|mri|usg|ultrasound|echo|study|imaging|mammogram)\\b"), listOf(MedicalTerms.studyDate)),
        Concept("Specimen", r("\\bspecimen|sample type"), listOf(r("^specimen$"))),
        Concept("Condition on discharge", r("\\bcondition\\b"), listOf(r("^condition on discharge$"))),
        Concept("Findings", r("\\bfindings?|what (was|were) (found|seen)"), listOf(r("^findings$"), r("procedure notes$"))),
        Concept("Insured card ID", r("\\b(insured|insurance|health|e-?)\\s?card\\b|\\bcard (id|number)|member id|phs id"), listOf(r("insured card id"), r("^id$"), r("phs id"))),
        Concept("Anaesthetist", r("\\ban(a)?esthe(tist|siologist)s?\\b"), listOf(r("^an(a)?esthesiologists?$"))),
        Concept("UHID", r("\\buhid|hospital id|mrn|medical record"), listOf(r("^uhid$|^mrn$"))),
        Concept("IP number", r("\\b(ip|inpatient) (no|number)"), listOf(r("^ip (no|number)$"))),
        Concept("Visit ID", r("\\b(op|visit) (no|number|id)"), listOf(r("visit id|op number"))),
        Concept("Provisional diagnosis", r("\\bprovisional diagnosis"), listOf(r("^provisional diagnosis$"))),
        Concept("Diagnosis", r("\\b(diagnos\\w*|condition|disease|illness|suffering|what (is|was) wrong|problem|complaints?)\\b"),
            listOf(r("^(final )?diagnosis$")), listOf("FINAL DIAGNOSIS", "DIAGNOSIS", "CHIEF COMPLAINTS", "PROVISIONAL DIAGNOSIS")),
        Concept("History", r("\\bhistory\\b"), emptyList(), listOf("HISTORY OF PRESENT ILLNESS", "PAST HISTORY")),
        Concept("Examination", r("\\bexamination|on exam"), emptyList(), listOf("PHYSICAL EXAMINATION")),
        Concept("Tests advised", r("\\b(tests?|investigations?) (advised|ordered|recommended|needed)|which tests"), emptyList(), listOf("TESTS / PROCEDURES ADVISED", "INVESTIGATIONS ADVISED")),
        Concept("Referred to", r("\\brefer"), emptyList(), listOf("REFERRED TO")),
        Concept("Treatment so far", r("\\b(treatment|therapy|medicine)s?\\b.*\\b(given|received|had|taken|after)\\b|\\bafter (the )?(surgery|operation|procedure)|\\bpost.?(op|procedure)"),
            emptyList(), listOf("CHIEF COMPLAINTS", "HISTORY OF PRESENT ILLNESS", "COURSE IN HOSPITAL")),
        Concept("Procedure date", r("\\b(when|date|day)\\b.*\\b(procedure|surgery|operation|cystoscopy|turbt)\\b|\\b(procedure|surgery|operation)\\b.*\\b(when|date)\\b"),
            listOf(r("^(planned )?procedure date$"), r("date of (surgery|procedure|operation)"))),
        Concept("Procedure", r("\\b(procedure|surgery|operation|treatment plan|line of treatment)\\b"),
            listOf(r("^(surgery )?procedure name$"), r("name of surgery"), r("^planned procedure$"), r("^proposed line of treatment$")), listOf("PLAN", "PROCEDURE DONE")),
        Concept("Admission date", r("\\b(when|date|day)\\b.*\\b(admit\\w*|admission)\\b|\\b(admit\\w*|admission) (date|on)\\b"), listOf(r("^(admission date|date of admission)$"), r("^expected date of admission$"))),
        Concept("Discharge date", r("\\b(when|date|day)\\b.*\\bdischarg\\w*|\\bdischarge date"), listOf(r("^(date of discharge|discharge date)$"), r("^expected date of discharge$"))),
        Concept("Medicines", r("\\b(medicines?|medications?|tablets?|drugs?|prescribed)\\b"), emptyList(), listOf("MEDICATIONS", "MEDICINES", "PRESCRIPTION")),
        Concept("Advice", r("\\b(advice|advised|instructions?|follow.?up)\\b"), emptyList(), listOf("ADVICE", "ADVICE ON DISCHARGE", "FOLLOW UP")),
        // Insurance and TPA papers.
        Concept("Claim number", r("\\bclaim (no|number|id)s?|\\bccn\\b"), listOf(r("^claim (no|number)$"), r("^ccn$"))),
        Concept("Policy number", r("\\bpolicy (no|number)"), listOf(r("^policy (no|number)$"))),
        Concept("Policy period", r("\\bpolicy (period|valid|validity|start|end)"), listOf(r("^policy period$"))),
        Concept("Authorised amount", r("\\b(authori[sz]\\w*|approved|sanctioned|pre-?auth\\w*)\\b.*\\b(amount|how much|sum)\\b|\\bhow much\\b.*\\b(authori[sz]\\w*|approved|sanctioned)\\b"),
            listOf(r("^total authori[sz]ed amount$"), r("^authori[sz]ed amount$"))),
        Concept("Room category", r("\\broom (category|type|eligib\\w*)|which room|what room"), listOf(r("^room category$"))),
        Concept("Insurance company", r("\\binsur(er|ance company)\\b|which insurance"), listOf(r("^name of insurance company$"), r("^insurer$"))),
        Concept("TPA", r("\\btpa\\b"), listOf(r("^name of tpa$"), r("name of tpa insurance company$"), r("^tpa"))),
        Concept("Relation", r("\\brelation"), listOf(r("^relation with proposer$"))),
        Concept("Proposer", r("\\bproposer\\b|policy ?holder"), listOf(r("^proposer name$"))),
        Concept("Documents required", r("\\bdocuments?\\b.*\\b(provide|submit|required|needed|need|must|support)"), emptyList(), listOf("DOCUMENTS TO BE PROVIDED BY THE HOSPITAL IN SUPPORT OF THE CLAIM")),
        Concept("Length of stay", r("\\b(length of stay|how (many|long).*(days|stay))\\b"), listOf(r("length of stay"))),
        // Hospital bills.
        Concept("Bill number", r("\\bbill (no|number)|invoice (no|number)"), listOf(r("^bill no$"))),
        Concept("Deposit", r("\\b(deposit|advance)\\b"), listOf(r("^deposit"))),
        Concept("Outstanding", r("\\b(outstanding|balance|due|still (owe|to pay)|to pay|remaining)\\b"), listOf(r("^outstanding amount$"), r("^to pay$"), r("^net payable$"), r("^(patient|balance) payable$"), r("^balance (amount )?due$"))),
        Concept("Amount paid", r("\\b(amount )?paid\\b|how much.*\\b(paid|settled)\\b|\\b(insurer|insurance|tpa|company)\\b.*\\b(pay|paid|settle\\w*|reimburs\\w*)\\b|\\bsettle(d|ment) amount"),
            listOf(r("^amount (paid|settled|reimbursed)$"), r("^(settled|settlement|reimbursed|final approved) amount$"))),
        Concept("Total bill", r("\\b(total|bill amount|final bill|hospital bill|how much.*bill|bill.*how much|total cost)\\b"),
            listOf(r("^total payable amount$"), r("^total bill amount$"), r("^gross (amount|total|bill)( amount)?$"), r("^(grand total|bill total|total amount)$"), r("^net payable$"))),
    )

    // ------------------------------------------------------------------ answering

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val med = docs.filter { isMedical(it) }
        if (med.isEmpty()) return null
        val s = q.lowercase().replace('’', '\'')
        // The same file imported twice counts once; papers are read in order of authority (discharge summary first).
        val reads = med.map { of(it) }.distinctBy { r -> r.doc.blocks.joinToString("\n") { it.text }.hashCode() }.sortedBy { it.kind.ordinal }
        val plural = Regex("\\b(numbers|all the|all|both|ids|dates|each)\\b").containsMatchIn(s)
        group(s, reads)?.let { return it }
        scan(s, reads)?.let { return it }
        vaccines(s, reads)?.let { return it }
        labs(s, reads, docs)?.let { return it }
        medicines(s, reads)?.let { return it }
        letters(s, reads)?.let { return it }
        sentenceRule(s, reads)?.let { return it }
        // Rule 4: across a case's papers.
        uncovered(s, reads)?.let { return it }
        compareBill(s, reads)?.let { return it }
        // Co-pay is often a sentence ("20% copay applicable"), while the summary line holds the amount deducted.
        if (Regex("\\bco-?\\s?pay").containsMatchIn(s)) for (r in reads) for (b in r.doc.blocks) {
            val m = Regex("(?i)(\\d+(\\.\\d+)?\\s*%)\\s*co-?\\s?pay(?:ment)?|co-?\\s?pay(?:ment)?\\s*(of\\s*)?(\\d+(\\.\\d+)?\\s*%)").find(b.text) ?: continue
            return one("The co-pay is ${(m.groups[1] ?: m.groups[4])!!.value.replace(" ", "")}.", cite(r.doc, b, m.range.first, m.range.last + 1))
        }
        // Who signed: the pathologist on a lab report, the radiologist on a scan report, by the role words beside the name.
        val role = when { Regex("\\bpatholog").containsMatchIn(s) -> "patholog\\w*|md path\\w*|\\bdcp\\b"; Regex("\\bradiolog|sonolog").containsMatchIn(s) -> "radiolog\\w*|radiodiagnosis|\\bdmrd\\b|\\bmdrd\\b|sonolog\\w*"; else -> null }
        if (role != null) for (r in reads) {
            val bs = r.doc.blocks
            val at = bs.indexOfFirst { Regex("(?i)$role").containsMatchIn(it.text) }.takeIf { it >= 0 } ?: continue
            val name = Regex("Dr\\.?\\s+[A-Z][A-Za-z.]*(\\s+[A-Z][a-z]+){0,3}")
            val near = listOf(bs[at]) + bs.subList(maxOf(0, at - 4), minOf(bs.size, at + 3))
            near.firstNotNullOfOrNull { b -> b.text.split(Regex("\n| / ")).firstOrNull { Regex("(?i)$role").containsMatchIn(it) }?.let { l -> name.find(l)?.let { m -> b to m.value } } }
                ?: near.firstNotNullOfOrNull { b -> name.find(b.text)?.let { b to it.value } }
                    ?.let { (b, v) -> val st = b.text.indexOf(v); return one("The ${if (role.startsWith("patholog")) "pathologist" else "radiologist"} is $v.", cite(r.doc, b, st, st + v.length)) }
        }
        termSection(s, reads)?.let { return it }
        if (MedicalTerms.askedTest(s) == null) MedicalTerms.vital(s, reads.map { it.doc })?.let { (v, hit) ->
            val (seg, m) = hit; val st = seg.start + seg.text.indexOf(m.value).coerceAtLeast(0)
            val d = reads.first { r -> r.doc.blocks.any { it === seg.block } }.doc
            return one("${v.name}: ${m.value.trim()}.", cite(d, seg.block, st, st + m.value.trim().length))
        }
        // Rule 3: a known concept, by its printed labels, then its sections.
        for (c in CONCEPTS) {
            if (!c.asked.containsMatchIn(s)) continue
            val wantsName = s.trimStart().startsWith("who")
            run {
                // Every printed label of the concept, best label first: "Claim Number" and the query letters' "CCN" are one thing.
                val all = c.labels.flatMap { lr -> reads.flatMap { it.pairs }.filter { lr.containsMatchIn(it.key) } }.distinct().filter { true && (!wantsName || it.value.count(Char::isLetter) >= 3) && it.value.any { ch -> ch.isLetterOrDigit() } && !PLACEHOLDER.matches(it.value) }
                if (all.isEmpty()) return@run
                val first = all.first()
                val others = all.filter { valueKey(it.value) != valueKey(first.value) }.distinctBy { valueKey(it.value) }
                if (plural && others.isNotEmpty()) {
                    val pts = (listOf(first) + others).take(5)
                    val text = "${c.name}:\n" + pts.joinToString("\n") { "• ${clean(it.value)} (${of(it.doc).kind.word})" }
                    return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = pts.map { it.citation() })
                }
                // Papers that disagree are named, never silently overruled: the user picks.
                val note = if (others.isEmpty()) "" else " (from the ${of(first.doc).kind.word}). Other papers say: " +
                    others.take(3).joinToString("; ") { "${clean(it.value)} (${of(it.doc).kind.word})" } + "."
                return AnswerRecord(Outcome.ANSWERED, "${c.name}: ${clean(first.value)}$note", "${c.name}: ${clean(first.value)}$note",
                    citations = first.citations() + others.take(3).map { it.citation() }, options = if (others.isEmpty()) emptyList() else (listOf(first) + others.take(3)).map { clean(it.value) })
            }
            for (sec in c.sections) reads.flatMap { it.sections }.firstOrNull { it.name == sec }?.let { x -> return section(c.name, x) }
            if (wantsName) return null
        }
        procedureSentences(s, reads)?.let { return it }
        val beyondDoctor = Text.contentTokens(s).filter { it !in setOf("doctor", "doctors", "consultant", "treating", "surgeon", "physician", "name", "who", "patient", "patients") }
        if (Regex("\\b(doctor|consultant|treating|surgeon|physician)\\b").containsMatchIn(s) && !Regex("\\brefer").containsMatchIn(s) && beyondDoctor.isEmpty())
            reads.flatMap { it.doctors }.firstOrNull()?.let { return one("The doctor is ${it.value}.", it.citation()) }
        if (Regex("\\b(hospital|admitted (at|in|to)|treated (at|in))\\b").containsMatchIn(s) && Regex("\\b(which|what|where|name)\\b").containsMatchIn(s))
            reads.flatMap { it.hospitals }.maxByOrNull { it.value.length }?.let { return one("${titleCase(it.value)}.", it.citation()) }
        // Rule: a count or a "most expensive" question is about the bill's item rows, not one label.
        items(s, reads)?.let { return it }
        if (Regex("\\bhow many\\b").containsMatchIn(s)) return null
        // A printed label that holds all the asked words ("Room Rent", "OT Charges", "Rohini Id").
        val words = Text.contentTokens(s).map(Text::stem).filter { it !in ASK_WORDS }.toSet()
        if (words.isEmpty()) return null
        val hits = reads.flatMap { it.pairs }.filter { !it.weak }.filter { p ->
            val lw = Text.contentTokens(p.label).map(Text::stem).toSet()
            lw.isNotEmpty() && words.all { it in lw } && lw.size <= words.size + 2
        }.distinctBy { it.key + "|" + it.value }
        // The label that is exactly the asked words wins over longer look-alikes ("Room Rent" over "Room Rent(General )").
        val exact = hits.filter { p -> Text.contentTokens(clean(p.label)).map(Text::stem).toSet() == words }
        return when {
            exact.size == 1 -> exact[0].let { one("${clean(it.label)}: ${clean(it.value)}", it.citation()) }
            hits.isEmpty() -> null
            hits.size == 1 -> hits[0].let { one("${clean(it.label)}: ${clean(it.value)}", it.citation()) }
            hits.size <= 6 -> {
                // Rule 1 still holds: each matching line is its own point, never one run-on line.
                val text = hits.joinToString("\n") { "• ${clean(it.label)}: ${clean(it.value)}" }
                AnswerRecord(Outcome.ANSWERED, text, hits.joinToString(". ") { "${clean(it.label)}, ${clean(it.value)}" }, citations = hits.map { it.citation() })
            }
            else -> null
        }
    }

    private val ASK_WORDS = setOf("much", "cost", "amount", "charg", "price", "valu", "number", "patient", "hospit", "bill", "total", "pai").map(Text::stem).toSet()

    /** "How much is not covered?": the hospital's bill minus the insurer's authorised amount, both cited. */
    private fun uncovered(s: String, reads: List<Read>): AnswerRecord? {
        if (!Regex("\\b(not covered|out of (my |our )?pocket|pay (myself|ourselves|from pocket)|difference|shortfall|gap|have to pay|uncovered|beyond insurance)\\b").containsMatchIn(s)) return null
        // The hospital's own "Patient Payable" line already takes the insurer's share and the advance into account.
        val payable = reads.flatMap { it.pairs }.firstOrNull { PAYABLE.containsMatchIn(it.key) && Regex("\\d").containsMatchIn(it.value) }
        val ba = billAndAuth(reads)
        // "The balance of Rs. 29,750 is to be borne by the insured": the paper's own sentence.
        if (payable == null) for (r in reads) for (b in r.doc.blocks) Regex("(?i)[^.\\n/]*?(?:rs\\.?|inr|₹)\\s*[\\d,]+(?:\\.\\d+)?[^.\\n/]*\\b(borne by|payable by|to be paid by|patient share|not payable by (the )?insur)[^.\\n/]*").find(b.text)?.let { m ->
            return one(m.value.trim().replaceFirstChar { it.uppercase() } + ".", cite(r.doc, b, m.range.first, m.range.last + 1))
        }
        if (payable != null) {
            val calc = ba?.let { (bill, auth) -> " The bill is ${bill.first.value} and the insurer approved ${auth.first.value}, so ${Money.format((bill.second - auth.second).abs(), "INR")} is not covered; any advance already paid is taken off." } ?: ""
            val text = "The bill says the patient pays ${payable.value}.$calc"
            return AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(payable.citation()) + (ba?.let { listOf(it.first.first.citation(), it.second.first.citation()) } ?: emptyList()))
        }
        val (bill, auth) = ba ?: return null
        val diff = bill.second - auth.second
        val text = "About ${Money.format(diff.abs(), "INR")} is not covered: the bill is ${bill.first.value} and the insurer authorised ${auth.first.value}" +
            (if (diff.signum() < 0) " (the authorisation is more than the bill)." else ".") +
            " The final amount can change after the insurer validates the final bill."
        return AnswerRecord(Outcome.CALCULATED, text, text, citations = listOf(bill.first.citation(), auth.first.citation()),
            calculation = listOf("${bill.first.value} − ${auth.first.value} = ${Money.format(diff, "INR")}"))
    }

    private fun compareBill(s: String, reads: List<Read>): AnswerRecord? {
        if (!(Regex("\\bbill\\b").containsMatchIn(s) && Regex("\\b(authori[sz]\\w*|approved|sanctioned|insurance|cover)").containsMatchIn(s) &&
                Regex("\\b(more|less|higher|lower|exceed|enough|compare|than|cover)\\b").containsMatchIn(s))) return null
        val (bill, auth) = billAndAuth(reads) ?: return null
        val diff = bill.second - auth.second
        val verdict = when (diff.signum()) { 1 -> "Yes, the bill is more"; -1 -> "No, the bill is less"; else -> "They are the same" }
        val text = "$verdict: the bill is ${bill.first.value} and the authorised amount is ${auth.first.value}, a difference of ${Money.format(diff.abs(), "INR")}."
        return AnswerRecord(Outcome.CALCULATED, text, text, citations = listOf(bill.first.citation(), auth.first.citation()),
            calculation = listOf("${bill.first.value} − ${auth.first.value} = ${Money.format(diff, "INR")}"))
    }

    private val PAYABLE = r("^(patient|balance)\\s+payable$|^payable by (the )?patient$|^amount payable by patient$|^balance (amount )?due$")
    private fun billAndAuth(reads: List<Read>): kotlin.Pair<kotlin.Pair<Pair, BigDecimal>, kotlin.Pair<Pair, BigDecimal>>? {
        fun money(p: Pair) = Regex("[\\d,]+(\\.\\d+)?").find(p.value)?.value?.replace(",", "")?.toBigDecimalOrNull()
        val all = reads.flatMap { it.pairs }
        val bill = listOf(r("^total payable amount$"), r("^net payable$"), r("^total bill amount$"), r("^gross (amount|total|bill)( amount)?$"), r("^(grand )?total( amount| bill)?$")).firstNotNullOfOrNull { re ->
            all.firstOrNull { re.containsMatchIn(it.key) && money(it) != null }
        } ?: return null
        val auth = listOf(r("^total authori[sz]ed amount$"), r("^authori[sz]ed amount$"), r("approved by (the )?(tpa|insurer|insurance)$"), r("^(tpa|insurer) approved( amount)?$"), r("^approved amount$")).firstNotNullOfOrNull { re ->
            all.firstOrNull { re.containsMatchIn(it.key) && money(it) != null && it.doc.docId != bill.doc.docId }
                ?: all.firstOrNull { re.containsMatchIn(it.key) && money(it) != null }
        } ?: return null
        return (bill to money(bill)!!) to (auth to money(auth)!!)
    }

    /** A section; a numbered list inside it ("1. … 2. …") is shown as points. */
    /** "What are the complaints?", "Imp?", "other illness?": the section whose heading words the paper printed, in any layout. */
    /** No "Procedure" label or heading: the sentences that say a procedure was done ("PTCA with stenting to LAD done on 16/05/2026"). */
    private fun procedureSentences(s: String, reads: List<Read>): AnswerRecord? {
        if (!Regex("\\b(procedure|surgery|operation)s?\\b").containsMatchIn(s)) return null
        for (x in reads.flatMap { it.sections }) {
            val done = x.text.split(Regex("(?<=\\.)\\s+")).filter { Regex("(?i)\\b(done|performed|underwent|undergone|carried out)\\b").containsMatchIn(it) && !Regex("(?i)\\b(investigations?|tests?|blood work)\\b").containsMatchIn(it) }
            if (done.isEmpty()) continue
            val text = if (done.size == 1) "Procedure: ${done[0].trim()}" else "Procedures:\n" + done.joinToString("\n") { "• " + it.trim() }
            return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = listOf(cite(x.doc, x.block, x.start, x.end)))
        }
        return null
    }

    private fun termSection(s: String, reads: List<Read>): AnswerRecord? {
        if (MedicalTerms.askedTest(s) != null) return null
        val defs = MedicalTerms.sections.mapNotNull { d -> d.ask.findAll(s).maxOfOrNull { it.value.length }?.let { d to it } }.sortedByDescending { it.second }
        for ((d, _) in defs) {
            val hit = reads.flatMap { it.sections }.firstOrNull { it.name == d.key }
            if (hit != null) return section(d.key, hit)
        }
        return null
    }

    private fun section(name: String, x: Section): AnswerRecord {
        val parts = x.text.split(Regex("(?:^|\\s)(?=\\d{1,2}\\.\\s+[A-Z])")).map { it.trim() }.filter { it.isNotEmpty() }
        // The last item of a numbered list ends at its own full stop; what follows is the next part of the page.
        val items = parts.map { it.replace(Regex("^\\d{1,2}\\.\\s+"), "") }.mapIndexed { i, p -> if (i == parts.lastIndex) p.substringBefore(". ", p).trimEnd('.') + "." else p }
        val text = if (parts.size >= 2) "$name:\n" + items.joinToString("\n") { "• " + it.replace(Regex("^\\d{1,2}\\.\\s+"), "") } else "$name: ${clean(x.text)}"
        return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = listOf(cite(x.doc, x.block, x.start, x.end)) + x.more.map { cite(x.doc, it) })
    }

    /** Bill item rows: a serial number cell, the service, its amount. */
    private fun items(s: String, reads: List<Read>): AnswerRecord? {
        val count = Regex("\\bhow many\\b.*\\b(items?|services?|charges|lines?|heads?)\\b").containsMatchIn(s)
        val most = Regex("\\b(most|highest|biggest|largest|maximum|costliest)\\b|\\bmost expensive\\b").containsMatchIn(s)
        val least = Regex("\\b(least|lowest|smallest|minimum|cheapest)\\b").containsMatchIn(s)
        if (!count && !most && !least) return null
        val rows = reads.flatMap { it.items }
        if (rows.isEmpty()) return null
        fun v(p: Pair) = p.value.replace(",", "").toBigDecimalOrNull() ?: BigDecimal.ZERO
        return when {
            count -> AnswerRecord(Outcome.CALCULATED, "The bill lists ${rows.size} items.", "The bill lists ${rows.size} items.", citations = rows.map { it.citation() }.take(3), calculation = listOf("${rows.size} item rows counted"))
            most -> rows.maxBy { v(it) }.let { one("${clean(it.label)} is the largest item, at ${it.value}.", it.citation()) }
            else -> rows.minBy { v(it) }.let { one("${clean(it.label)} is the smallest item, at ${it.value}.", it.citation()) }
        }
    }

    private fun valueKey(v: String): String {
        val t = clean(v).lowercase()
        // 14-Jul-2026, 14/07/2026 and 14-JUL-2026 are one date.
        Regex("(\\d{1,2})[-/ .]([a-z]{3}|\\d{1,2})[a-z]*[-/ .](\\d{2,4})").find(t)?.let { m ->
            val mon = MONTHS.indexOf(m.groupValues[2].take(3)).let { if (it >= 0) it + 1 else m.groupValues[2].toIntOrNull() ?: 0 }
            return "${m.groupValues[1].toInt()}-$mon-${m.groupValues[3].takeLast(2)}"
        }
        return t.replace(Regex("[^a-z0-9]"), "")
    }
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    // Everyday names → the names labs print.
    private val TESTS = listOf(
        "haemoglobin" to r("\\b(h(a)?emoglobin|hb|hgb)\\b"), "platelet count" to r("\\bplatelets?\\b|\\bplt\\b"),
        "total leucocyte count" to r("\\b(wbc|white (blood )?cells?|tlc|total (leu[ck]ocyte|wbc)|leu[ck]ocytes?)\\b"),
        "rbc count" to r("\\b(rbc|red (blood )?cells?)\\b"), "pcv" to r("\\b(pcv|h(a)?ematocrit|hct)\\b"), "sodium" to r("\\b(sodium|na)\\b"),
        "potassium" to r("\\b(potassium|k)\\b"), "chloride" to r("\\b(chloride|cl)\\b"), "carbon dioxide" to r("\\b(co2|carbon ?dioxide|bicarbonate|tco2)\\b"),
        "neutrophils" to r("\\bneutrophils?\\b"), "lymphocytes" to r("\\blymphocytes?\\b"), "eosinophils" to r("\\beosinophils?\\b"),
        "monocytes" to r("\\bmonocytes?\\b"), "basophils" to r("\\bbasophils?\\b"), "mcv" to r("\\bmcv\\b"), "mchc" to r("\\bmchc\\b"), "mch" to r("\\bmch\\b"),
        "r.d.w" to r("\\brdw|r\\.d\\.w\\b"), "mpv" to r("\\bmpv\\b"), "nlr" to r("\\b(nlr|neutrophil lymphocyte ratio)\\b"),
    )
    private fun normTest(t: String) = t.lowercase().replace("haem", "hem").replace("leuco", "leuko").replace(Regex("[^a-z. ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Rule 1 for lab reports: one test, its result, unit and the printed normal range. Never a judgement beyond the paper's own flag. */
    private fun labs(s: String, reads: List<Read>, all: List<DocumentRevision> = emptyList()): AnswerRecord? {
        val rows = reads.flatMap { it.labs }
        if (rows.isEmpty()) return null
        fun line(r: LabRow) = "${titleCase(r.test)}: ${r.value}${r.unit?.let { " $it" } ?: ""}" + (r.range?.let { " (normal range $it${r.unit?.let { u -> " $u" } ?: ""})" } ?: "") + if (r.flagged) ", marked outside the range" else ""
        fun cites(r: LabRow) = r.blocks.map { cite(r.doc, it) }
        val asked = MedicalTerms.askedTest(s)
        // "Which lab did the test?": the lab's name as printed at the top of the report.
        if (asked == null && Regex("\\b(which|what|name of( the)?) (lab|laboratory|diagnostic)|\\blab name\\b").containsMatchIn(s)) {
            for (d in rows.map { it.doc }.distinct()) for (b in d.blocks.take(25)) for (line in b.text.split(Regex("\n| / "))) {
                if (MedicalTerms.labs.find(line) == null) continue
                // The name is the printed line up to its tagline: "PINECREST DIAGNOSTICS - NABL accredited laboratory".
                val name = line.split(Regex("\\s+[-–|]\\s+|,\\s|\\s{3,}")).first().trim()
                if (name.count(Char::isLetter) < 4 || MedicalTerms.labs.find(name) == null) continue
                val st = b.text.indexOf(name).coerceAtLeast(0)
                return one("${titleCase(name)}.", cite(d, b, st, st + name.length))
            }
        }
        val dir = when { Regex("\\b(high|higher|above|raised|elevated|increased)\\b").containsMatchIn(s) -> 1; Regex("\\b(low|lower|below|decreased|reduced)\\b").containsMatchIn(s) -> -1; else -> 0 }
        if (Regex("\\b(out of range|abnormal|outside|not normal|high|low|flagged|anything wrong)\\b").containsMatchIn(s) && asked == null && TESTS.none { it.second.containsMatchIn(s) }) {
            val bad = rows.filter { it.flagged && (dir == 0 || it.direction == 0 || it.direction == dir) }.distinctBy { (it.canon ?: normTest(it.test)) + it.value }
            if (bad.isEmpty()) return one("No result is marked outside its normal range on the lab papers.", cite(rows[0].doc, rows[0].blocks[0]))
            val text = "Outside the printed normal range:\n" + bad.joinToString("\n") { "• " + line(it) } + "\nThis is what the report shows, not medical advice. Ask the doctor what it means."
            return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = bad.flatMap { cites(it) })
        }
        if (asked != null) {
            val hits = rows.filter { it.canon == asked.name }
            if (hits.isNotEmpty()) return labAnswer(s, hits.sortedBy { it.info.collected?.let { c -> valueKey(c).split('-').let { p -> (p.getOrNull(2) ?: "") + (p.getOrNull(1) ?: "").padStart(2, '0') + (p.getOrNull(0) ?: "").padStart(2, '0') } } ?: "" }, asked.name, all.filter { d -> reads.none { it.doc === d && it.labs.isNotEmpty() } }, asked)
        }
        val want = TESTS.firstOrNull { it.second.containsMatchIn(s) }?.first
            ?: rows.map { it.test }.distinct().firstOrNull { t -> normTest(t).split(' ').filter { it.length > 2 }.let { ws -> ws.isNotEmpty() && ws.all { w -> w in normTest(s) } } }?.let { normTest(it) }
            ?: return null
        val absolute = Regex("\\babsolute\\b").containsMatchIn(s)
        val hits = rows.filter { r -> normTest(r.test).startsWith(normTest(want)) || normTest(r.test).contains(normTest(want)) }
            .sortedBy { r -> if ((r.group?.contains("ABSOLUTE") == true) == absolute) 0 else 1 }
        if (hits.isEmpty()) return null
        return labAnswer(s, hits, null)
    }

    /** "Is my liver ok?": every result of that body system on the papers, plus what a scan report says about the organ. Never a verdict. */
    private fun group(s: String, reads: List<Read>): AnswerRecord? {
        val g = MedicalTerms.askedGroup(s) ?: return null
        val rows = reads.flatMap { it.labs }.filter { it.canon in g.tests }.distinctBy { (it.canon ?: it.test) + it.value + it.info.collected }
        val organ = g.name.lowercase()
        val scanLines = reads.filter { it.kind == Kind.RADIOLOGY }.flatMap { r -> r.sections.filter { it.name == "Impression" || it.name == "Findings" }.map { r to it } }
            .flatMap { (r, x) -> x.text.split(Regex("(?<=\\.)\\s+|\\s(?=\\d\\.\\s)")).filter { Regex("(?i)\\b$organ").containsMatchIn(it) }.map { Triple(r, x, it.trim()) } }.distinctBy { it.third }
        if (rows.isEmpty() && scanLines.isEmpty()) return null
        fun flag(r: LabRow) = when { r.direction > 0 -> ", marked high"; r.direction < 0 -> ", marked low"; r.flagged -> ", marked outside the range"; else -> "" }
        val pts = rows.map { r -> "• ${r.canon}: ${r.value}${r.unit?.let { " $it" } ?: ""}" + (r.range?.let { " (normal range $it)" } ?: "") + flag(r) + (r.info.collected?.let { " [$it]" } ?: "") } +
            scanLines.map { "• ${of(it.first.doc).kind.word.replaceFirstChar { c -> c.uppercase() }}: ${it.third.replace(Regex("^\\d\\.\\s*"), "")}" }
        val text = "${g.name} results on your papers:\n" + pts.joinToString("\n") + "\nThis is what the papers show, not medical advice. Ask the doctor what it means for you."
        return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "),
            citations = rows.flatMap { r -> r.blocks.take(1).map { cite(r.doc, it) } } + scanLines.map { (r, x, _) -> cite(r.doc, x.block, x.start, x.end) })
    }

    /** "Which scan was done?": the study's name as printed (USG, CT, MRI, X-ray…), with short forms spelled out. */
    private fun scan(s: String, reads: List<Read>): AnswerRecord? {
        if (!Regex("\\b(which|what|name of( the)?|type of)\\b.*\\b(scan|imaging|study|x-?ray|test|investigation)\\b").containsMatchIn(s) || Regex("\\b(show|say|found|result|when|date)\\b").containsMatchIn(s)) return null
        for (r in reads.filter { it.kind == Kind.RADIOLOGY }) for (seg in MedicalTerms.segments(r.doc)) {
            val t = seg.text.trim()
            if (t.split(Regex("\\s+")).size > 8 || !MedicalTerms.modalities.containsMatchIn(t) || t.contains(':')) continue
            val spelled = MedicalTerms.regions.entries.filter { (k, _) -> Regex("(?i)\\b" + Regex.escape(k) + "\\b").containsMatchIn(t) }.joinToString("; ") { "${it.key.uppercase()} = ${it.value}" }
            val text = "${of(r.doc).kind.word.replaceFirstChar { it.uppercase() }}: $t" + (if (spelled.isNotEmpty()) " ($spelled)" else "") + "."
            val st = seg.start + seg.text.indexOf(t)
            return one(text, cite(r.doc, seg.block, st, st + t.length))
        }
        return null
    }

    /** Vaccination records: which vaccines, and when each was given, by the vaccine names people and clinics use ("flu" = Influenza). */
    private fun vaccines(s: String, reads: List<Read>): AnswerRecord? {
        val cards = reads.filter { it.kind == Kind.IMMUNIZATION }
        if (cards.isEmpty() || Regex("\\b(next|due|upcoming|pending)\\b").containsMatchIn(s)) return null
        val named = MedicalTerms.vaccines.firstOrNull { v -> v.aliases.any { a -> Regex("(?i)(?<![A-Za-z])" + Regex.escape(a) + "(?![A-Za-z])").containsMatchIn(s) } }
        if (named == null && !Regex("\\b(vaccin\\w*|shots?|jabs?|immuni[sz]\\w*|doses?)\\b").containsMatchIn(s)) return null
        val date = Regex("\\b\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b|\\b\\d{1,2}[- ][A-Za-z]{3}[- ]\\d{2,4}\\b")
        data class Shot(val v: MedicalTerms.Vaccine, val line: String, val date: String?, val seg: MedicalTerms.Seg, val doc: DocumentRevision)
        val shots = cards.flatMap { r -> MedicalTerms.segments(r.doc).mapNotNull { seg ->
            if (Regex("(?i)\\b(next|due)\\b").containsMatchIn(seg.text)) return@mapNotNull null
            val v = MedicalTerms.vaccines.firstOrNull { v -> v.aliases.any { a -> Regex("(?i)^\\s*" + Regex.escape(a) + "(?![A-Za-z])").containsMatchIn(seg.text) } } ?: return@mapNotNull null
            Shot(v, seg.text.trim().replace(Regex("\\s{2,}"), " · "), date.find(seg.text)?.value, seg, r.doc)
        } }
        if (shots.isEmpty()) return null
        val pick = if (named != null) shots.filter { it.v == named } else shots
        if (pick.isEmpty()) return null
        val text = if (named != null && pick.size == 1) "${named.name}: given on ${pick[0].date ?: "a date the card doesn't show"} (printed: ${pick[0].line})."
            else "Vaccines on the record:\n" + pick.joinToString("\n") { "• ${it.line}" }
        return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = pick.map { cite(it.doc, it.seg.block, it.seg.start, it.seg.end) })
    }

    private val ADVICE_Q = Regex("\\b(dangerous|serious|normal|ok(ay)?|fine|worry|worried|safe|bad|good|concern\\w*|should i)\\b")

    private fun labAnswer(s: String, hits: List<LabRow>, name: String?, refs: List<DocumentRevision> = emptyList(), test: MedicalTerms.Test? = null): AnswerRecord {
        // The name as the lab printed it, with the common name beside it when they differ: "Glucose (Fasting blood sugar)".
        fun shown(r: LabRow) = (if (r.test.length <= 5 && r.test == r.test.uppercase()) r.test else titleCase(r.test)).let { p ->
            when { r.canon == null || p.contains(r.canon!!, true) -> p; r.canon!!.contains(p, true) -> r.canon!!; Text.contentTokens(r.canon!!).toSet() == Text.contentTokens(p).toSet() -> p; else -> "$p (${r.canon})" } }
        fun line(r: LabRow) = "${shown(r)}: ${r.value}${r.unit?.let { " $it" } ?: ""}" + (r.range?.let { " (normal range $it${r.unit?.let { u -> " $u" } ?: ""})" } ?: "") +
            when { r.direction > 0 -> ", marked high"; r.direction < 0 -> ", marked low"; r.flagged -> ", marked outside the range"; else -> "" }
        fun cites(r: LabRow) = r.blocks.map { cite(r.doc, it) }
        val first = hits.first()
        val rangeQ = Regex("\\b(normal|reference|range|limit)\\b").containsMatchIn(s)
        val text = if (rangeQ && first.range != null) "The normal range for ${titleCase(first.test).lowercase()} is ${first.range}${first.unit?.let { " $it" } ?: ""} (your result: ${first.value})." else line(first)
        // The same test on another paper: say where each comes from (day, sample, lab), so the reader can compare like with like.
        val others = hits.drop(1).filter { it.doc.docId != first.doc.docId }.distinctBy { it.doc.docId }
            .filter { o -> o.value != first.value || o.range?.replace(" ", "") != first.range?.replace(" ", "") || o.info.collected != first.info.collected }
        val src = describe(first.info)
        val notes = others.take(3).map { o -> compare(first, o) }
        val body = text + (if (src.isNotEmpty()) " [$src]" else "")
        val advice = if (ADVICE_Q.containsMatchIn(s) && !Regex("\\bnormal range\\b").containsMatchIn(s)) "\nThis is what the report shows, not medical advice. Ask the doctor what it means for you." else ""
        // A reference page the user added (textbook, guideline): quote what it says about this test beside the report, never a verdict.
        val refCites = mutableListOf<Citation>()
        val refText = if (test == null) "" else refs.flatMap { d -> MedicalTerms.referenceLines(test, d).map { d to it } }.take(2).joinToString("") { (d, seg) ->
            val sentence = seg.text.split(Regex("(?<=\\.)\\s+")).firstOrNull { t -> MedicalTerms.mentions(t).firstOrNull() == test && Regex("\\d").containsMatchIn(t) } ?: seg.text
            val st = seg.start + seg.text.indexOf(sentence).coerceAtLeast(0)
            refCites += cite(d, seg.block, st, st + sentence.length)
            "\n• Your reference “${d.name}” says: ${sentence.trim()}"
        }
        val refBlock = if (refText.isEmpty()) "" else "\nWhat your report shows, next to your reference:$refText"
        val full = (if (notes.isEmpty()) body else body + "\n" + notes.joinToString("\n") { "• $it" }) + refBlock + (if (refText.isNotEmpty() && advice.isEmpty()) "\nThis compares the two papers only; it is not medical advice." else advice)
        return AnswerRecord(Outcome.ANSWERED, full, full.replace("\n• ", ". ").replace("\n", " "), citations = cites(first) + others.take(3).flatMap { cites(it) } + refCites)
    }

    private fun describe(i: LabInfo) = listOfNotNull(i.collected?.let { "collected $it" }, i.lab, i.sample?.let { "sample $it" }).joinToString(", ")

    private fun sameDay(a: String?, b: String?) = a != null && b != null && valueKey(a) == valueKey(b)

    /** One other report of the same test, compared honestly: same sample, same day, or a different day. */
    private fun compare(first: LabRow, o: LabRow): String {
        val v = "${o.value}${o.unit?.let { " $it" } ?: ""}" + (o.range?.let { ", range $it" } ?: "")
        val where = describe(o.info).ifEmpty { "lab not named on the paper" }
        // Only two named labs can be called different; a signature alone doesn't name the lab.
        fun named(l: String?) = l?.takeIf { !it.startsWith("signed by") }
        val labDiffers = named(first.info.lab) != null && named(o.info.lab) != null && named(first.info.lab) != named(o.info.lab)
        return when {
            first.info.sample != null && first.info.sample == o.info.sample ->
                "Same sample (${o.info.sample}) printed on another report: $v [${o.info.lab ?: "lab not named"}]." +
                    if (o.range?.replace(" ", "") != first.range?.replace(" ", "")) " The two papers print different normal ranges for the same result." else ""
            sameDay(first.info.collected, o.info.collected) ->
                "Another report from the same day: $v [$where]." + if (labDiffers) " It is from a different lab, and each lab sets its own normal range." else ""
            o.info.collected != null && first.info.collected != null -> "On ${o.info.collected}: $v [$where]." + if (labDiffers) " Different lab, so ranges may differ." else ""
            else -> "Another report: $v [$where]."
        }
    }

    /** What a printed medicine contains, by the Indian medicine list ("Dolo 650" → Paracetamol 650mg). */
    private fun brandOf(d: Drug): MedicineNames.Brand? =
        MedicineNames.at(d.name.replace(Regex("^(?i)(" + MedicalTerms.forms.pattern + ")\\s*"), "").trim().split(Regex("\\s+")))?.first

    private fun medicines(s: String, reads: List<Read>): AnswerRecord? {
        val drugs = reads.flatMap { it.drugs }
        if (drugs.isEmpty()) return null
        fun cites(ds: List<Drug>) = ds.flatMap { d -> d.blocks.map { cite(d.doc, it) } }
        val source = "(what it contains is from the Indian medicine list, not printed on the paper)"
        // "Which medicine has pantoprazole?", "Is there any paracetamol?": an ingredient named in the question.
        val withIngredient = drugs.mapNotNull { d -> brandOf(d)?.let { b -> d to b } }.filter { (_, b) -> b.ingredients.any { i -> i.length >= 4 && Regex("\\b" + Regex.escape(i.split(' ').first()) + "\\b").containsMatchIn(s) } }
        if (withIngredient.isNotEmpty() && !drugs.any { d -> d.name.lowercase().split(Regex("[\\s-]+")).any { w -> w.length >= 4 && w !in setOf("tab.", "tablet", "cap.", "capsule") && Regex("\\b" + Regex.escape(w) + "\\b").containsMatchIn(s) } }) {
            val text = withIngredient.joinToString("\n") { (d, b) -> "• ${d.name}: contains ${b.contains}" + if (d.details.isEmpty()) "" else " (${d.details.joinToString(", ")})" }.let { if (withIngredient.size == 1) it.removePrefix("• ") + " $source." else "$it\n$source" }
            return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = cites(withIngredient.map { it.first }))
        }
        if (Regex("\\bhow many\\b.*\\b(medicines?|medications?|tablets?|drugs?)\\b").containsMatchIn(s)) {
            val text = "${drugs.size} medicines:\n" + drugs.joinToString("\n") { "• ${it.name}" }
            return AnswerRecord(Outcome.CALCULATED, text, text.replace("\n• ", ", ").replace(":\n", ": "), citations = cites(drugs), calculation = listOf("${drugs.size} medicines listed"))
        }
        val named = drugs.firstOrNull { d -> d.name.replace(Regex("^(?i)(" + MedicalTerms.forms.pattern + ")\\s*"), "").split(Regex("[\\s-]+")).first().lowercase().let { it.length >= 3 && Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(s) } }
        // "What is Dolo 650?", "What does Telma 40 contain?", "composition of …": what the brand contains.
        if (named != null && Regex("\\bwhat\\s+(is|are)\\b(?!.*\\b(dose|dosage|timing|duration)\\b)|\\bcontain|\\bwhat('s| is)? in\\b|\\bcomposition|\\bsalt\\b|\\bgeneric\\b|\\bingredient").containsMatchIn(s)) {
            brandOf(named)?.let { b ->
                val text = "${named.name} contains ${b.contains} $source." + if (named.details.isEmpty()) "" else " On the paper: ${named.details.joinToString(", ")}."
                return AnswerRecord(Outcome.ANSWERED, text, text, citations = cites(listOf(named)))
            }
        }
        if (named != null) {
            val dur = named.details.firstNotNullOfOrNull { Regex("(?i)\\d+\\s*(day|week|month|year|yr)\\(?s?\\)?|life ?long").find(it)?.value }
            val decoded = MedicalTerms.decode(named.details)
            val text = when {
                Regex("\\bhow long|days|duration|till when|until\\b").containsMatchIn(s) && dur != null -> "${named.name}: for $dur."
                decoded.isNotEmpty() -> "${named.name}: $decoded. Printed as: ${named.details.joinToString(", ")}."
                else -> "${named.name}: ${named.details.joinToString(", ")}."
            }
            return AnswerRecord(Outcome.ANSWERED, text, text, citations = named.blocks.map { cite(named.doc, it) })
        }
        if (!Regex("\\b(medicines?|medications?|tablets?|drugs?|prescri\\w+|pills?|taking)\\b").containsMatchIn(s)) return null
        val text = "Medicines on the ${of(drugs[0].doc).kind.word}:\n" + drugs.joinToString("\n") { "• ${it.name}" + if (it.details.isEmpty()) "" else ": " + it.details.joinToString(", ") }
        return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = drugs.flatMap { d -> d.blocks.map { cite(d.doc, it) } })
    }

    /** Insurer query letters: the numbered list of what is still needed, per letter with its date. */
    private fun letters(s: String, reads: List<Read>): AnswerRecord? {
        val queries = reads.filter { it.kind == Kind.QUERY }
        if (queries.isEmpty()) return null
        if (Regex("\\b(deadline|by when|within|how (soon|long).*(submit|send|reply)|time limit)\\b").containsMatchIn(s)) {
            for (r in queries) for (b in r.doc.blocks) Regex("(?i)within \\d+\\s*(hours|days)[^.]*").find(b.text)?.let { m -> return one("Submit ${m.value.lowercase().trim()}.", cite(r.doc, b, m.range.first, m.range.last + 1)) }
        }
        if (!Regex("\\b(pending|asked|ask(ing)? for|request\\w*|deficien\\w*|need(ed|s)?|want|quer(y|ies)|missing|submit|documents?)\\b").containsMatchIn(s)) return null
        val dayMonth = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?[ /-]*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|\\d{1,2})").find(s)
        val parts = mutableListOf<String>(); val cites = mutableListOf<Citation>()
        for (r in queries) {
            val date = r.pairs.firstOrNull { it.key == "date" }?.value
            if (dayMonth != null && date != null && valueKey("${dayMonth.groupValues[1]}-${dayMonth.groupValues[2]}-2026").substringBeforeLast('-') != valueKey(date).substringBeforeLast('-')) continue
            val bs = r.doc.blocks
            val at = bs.indexOfFirst { Regex("(?i)additional info|remarks\\s*:|(are|is) required|following (documents|papers|details)|kindly (provide|submit|furnish)").containsMatchIn(it.text) }.takeIf { it >= 0 } ?: continue
            val numbered = bs.drop(at).flatMap { b -> Regex("(?m)(?:^|\\s)\\d{1,2}\\s?\\.\\s+([^\\n]+?)(?=\\s\\d{1,2}\\s?\\.\\s|$)").findAll(b.text).map { it.groupValues[1].trim() to b } }
            // "(a) Urine culture report." "b) Progress notes" "i. Case papers": a list marked with letters, one per line.
            val lettered = bs.drop(at).flatMap { b -> b.text.split(Regex("\n| / ")).mapNotNull { l -> Regex("^\\s*\\(?([a-hA-H]|i{1,3}|iv|v|\\d{1,2})[).]\\s+(.+)$").find(l)?.groupValues?.get(2)?.trim()?.let { it to b } } }
            val items = (if (numbered.size >= lettered.size) numbered else lettered)
                .takeWhile { !Regex("(?i)thanking|signatory").containsMatchIn(it.first) }.take(10)
            if (items.isEmpty()) continue
            val claim = r.pairs.firstOrNull { Regex("^(ccn|claim (no|number))$").matches(it.key) }?.value?.substringBefore(' ')
            parts += "Letter of ${date ?: "unknown date"}" + (claim?.let { " (claim $it)" } ?: "") + ":\n" + items.joinToString("\n") { "• " + it.first.trimEnd('.') }
            cites += items.map { cite(r.doc, it.second) }.distinct()
        }
        if (parts.isEmpty()) return null
        val text = "The insurer asked for:\n" + parts.joinToString("\n")
        return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = cites)
    }

    /** Follow-up, diet and warning signs are written as sentences or dash lists, not labels. */
    private fun sentenceRule(s: String, reads: List<Read>): AnswerRecord? {
        val docsInOrder = reads.map { it.doc }
        fun find(re: Regex): AnswerRecord? {
            for (d in docsInOrder) for (b in d.blocks) re.find(b.text)?.let { m -> return one(m.value.trim().replaceFirstChar { it.uppercase() } + if (m.value.trim().endsWith(".")) "" else ".", cite(d, b, m.range.first, m.range.last + 1)) }
            return null
        }
        // Warning signs: a dash list under "In case you have", else a sentence like "Return immediately if fever above 101 F".
        // Checked before the follow-up date, because "come back immediately" is about danger, not the next visit.
        if (Regex("\\b(immediately|emergency|urgent\\w*|danger\\w*|warning|rush|at once|symptoms|when (to|should).*(come|go|return|call))\\b").containsMatchIn(s)) {
            for (d in docsInOrder) {
                val bs = d.blocks
                val at = bs.indexOfFirst { Regex("(?i)in case you have|warning signs|come back if|report immediately").containsMatchIn(it.text) }.takeIf { it >= 0 } ?: continue
                val dash = bs.drop(at + 1).takeWhile { it.text.trim().startsWith("-") }.take(12)
                if (dash.isEmpty()) continue
                val text = "Go to emergency or call the doctor if there is:\n" + dash.joinToString("\n") { "• " + it.text.trim().removePrefix("-").trim().lowercase().replaceFirstChar { c -> c.uppercase() } }
                return AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("\n", " "), citations = listOf(cite(d, bs[at])) + dash.map { cite(d, it) })
            }
            val urgent = Regex("(?i)\\b(immediately|at once|urgently|emergency)\\b")
            for (d in docsInOrder) for (b in d.blocks) for (m in MedicalTerms.warnings.findAll(b.text)) {
                // "IN CASE YOU HAVE" alone is a heading, and "in case of low sugar, give glucose" is first aid, not a reason to go back.
                if (m.value.trim().split(Regex("\\s+")).size < 5 || !Regex("(?i)\\b(return|come back|report|rush|go to|contact)\\b").containsMatchIn(m.value) && !urgent.containsMatchIn(s)) continue
                if (!Regex("(?i)\\b(return|come back|report|rush|go to|contact|hospital|emergency)\\b").containsMatchIn(m.value)) continue
                return one(m.value.trim().replaceFirstChar { it.uppercase() }.trimEnd('.') + ".", cite(d, b, m.range.first, m.range.last + 1))
            }
        }
        return when {
            Regex("\\b(follow.?up|review|come back|next visit|revisit)\\b").containsMatchIn(s) -> find(Regex("(?i)\\b(review|follow.?up|revisit)\\b[^.\\n]{0,15}\\b(after|in|on)\\b[^.\\n]{1,60}"))
            Regex("\\b(diet|food|eat)\\b").containsMatchIn(s) -> find(Regex("(?i)as per dietician\\S* advi[cs]e|\\bdiet\\s*:\\s*[^\\n]+|\\b[a-z]+ diet\\b[^.\\n]*"))
            else -> null
        }
    }

    private fun one(text: String, c: Citation) = AnswerRecord(Outcome.ANSWERED, text, text, citations = listOf(c))
    private fun clean(s: String) = SAC.replace(s, "").replace(Regex("\\((?:[^()]{20,})\\)"), "").replace(Regex("\\s+(Date|Time)\\s*:.*$"), "").replace(Regex("\\s+EXT\\.?\\s*:?\\s*$"), "").replace(Regex("\\s+"), " ").trim().trimEnd(',', ';', '/').trim()
    private fun norm(s: String) = SAC.replace(s, "").replace(Regex("\\bl(?=n[a-z]|ll)"), "i").replace(Regex("^\\s*[A-Za-z]\\s*[.:)]\\s*(?=[A-Za-z]{2})"), "").replace(" / ", " ").lowercase().replace(Regex("[•*·]"), "").replace(Regex("\\s+"), " ").trim().trimEnd(':', '.', ' ')
    private fun titleCase(s: String) = if (s == s.uppercase()) s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } else s
}
