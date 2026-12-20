package app.smartconvo.engine.structure

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.knowledge.Json

/**
 * Medical terms, not layouts. The vocabulary (knowledge/medical.json) names lab tests, dosing codes, section
 * headings and short forms the way Indian hospitals and labs print them. The scanners here find those terms
 * wherever they are printed (a table cell, a dotted line in a text file, a sentence) and read the value that
 * follows them, so a new hospital's layout needs no new code, only words.
 */
object MedicalTerms {
    data class Test(val name: String, val aliases: List<String>, val ask: Regex)
    data class Freq(val code: String, val pattern: Regex, val means: String)
    data class SectionDef(val key: String, val headings: List<String>, val ask: Regex)

    private fun ci(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    @Suppress("UNCHECKED_CAST")
    private val raw: Map<String, Any?> = MedicalTerms::class.java.classLoader!!.getResourceAsStream("knowledge/medical.json")!!
        .bufferedReader(Charsets.UTF_8).use { Json.parse(it.readText()) as Map<String, Any?> }

    @Suppress("UNCHECKED_CAST")
    private fun list(key: String) = (raw[key] as? List<Any?>).orEmpty()
    @Suppress("UNCHECKED_CAST")
    val tests: List<Test> = list("tests").map { t -> (t as Map<String, Any?>).let { Test(it["name"] as String, (it["aliases"] as List<String>), ci(it["ask"] as String)) } }
    @Suppress("UNCHECKED_CAST")
    val freqs: List<Freq> = list("frequencies").map { f -> (f as Map<String, Any?>).let { Freq(it["code"] as String, ci(it["pattern"] as String), it["means"] as String) } }
    @Suppress("UNCHECKED_CAST")
    val sections: List<SectionDef> = list("sections").map { s -> (s as Map<String, Any?>).let { SectionDef(it["key"] as String, it["headings"] as List<String>, ci(it["ask"] as String)) } }
    @Suppress("UNCHECKED_CAST")
    val abbreviations: Map<String, String> = list("abbreviations").associate { p -> (p as List<String>).let { it[0] to it[1] } }
    val forms = ci(raw["forms"] as String)
    val labs = ci(raw["labs"] as String)
    val warnings = ci(raw["warnings"] as String)
    @Suppress("UNCHECKED_CAST")
    val hinglish: Set<String> = (raw["hinglish"] as List<String>).toSet()

    data class Group(val name: String, val ask: Regex, val tests: List<String>)
    @Suppress("UNCHECKED_CAST")
    val groups: List<Group> = list("groups").map { g -> (g as Map<String, Any?>).let { Group(it["name"] as String, ci(it["ask"] as String), it["tests"] as List<String>) } }
    val groupAsk = ci(raw["group_ask"] as String)
    data class Vaccine(val name: String, val aliases: List<String>)
    @Suppress("UNCHECKED_CAST")
    val vaccines: List<Vaccine> = list("vaccines").map { v -> (v as Map<String, Any?>).let { Vaccine(it["name"] as String, it["aliases"] as List<String>) } }
    @Suppress("UNCHECKED_CAST")
    private val radiology = raw["radiology"] as Map<String, Any?>
    val modalities = ci(radiology["modalities"] as String)
    @Suppress("UNCHECKED_CAST")
    val regions: Map<String, String> = radiology["regions"] as Map<String, String>
    val studyDate = Regex(radiology["study_date"] as String)
    @Suppress("UNCHECKED_CAST")
    val kinds: List<kotlin.Pair<String, Regex>> = list("kinds").map { k -> (k as Map<String, Any?>).let { it["kind"] as String to ci(it["anchors"] as String) } }

    /** "Smt.", "Kum.", "Shri", "Mohd.": words printed before Indian names (learned from an Indian names list). */
    @Suppress("UNCHECKED_CAST")
    val namePrefixes: Set<String> = (raw["name_prefixes"] as List<String>).toSet()
    val addressWords = ci(raw["address_words"] as String)

    /** "C/O Shri Suresh Patil, H.No 12": care of a person on an address line, not "complaints of". */
    fun careOf(line: String, after: String): Boolean {
        val next = after.trimStart().split(Regex("[\\s,]+")).firstOrNull()?.lowercase()?.trimEnd('.') ?: return false
        return next in namePrefixes || addressWords.containsMatchIn(line)
    }

    /** "Is my liver ok?", "How is my kidney function?": a body system, asked about as a whole. */
    fun askedGroup(q: String): Group? {
        val s = plain(q)
        if (!groupAsk.containsMatchIn(s)) return null
        return groups.firstOrNull { it.ask.containsMatchIn(s) }
    }

    /** Everyday or Hinglish words dropped before matching a test name ("mera sugar kitna hai" → "sugar"). */
    fun plain(q: String) = q.lowercase().split(Regex("\\s+")).filter { it !in hinglish }.joinToString(" ")

    private fun aliasRe(a: String) = Regex("(?<![A-Za-z0-9])" + Regex.escape(a) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val aliasIndex: List<Pair<Regex, Test>> = tests.flatMap { t -> t.aliases.map { a -> a to t } }.sortedByDescending { it.first.length }.map { aliasRe(it.first) to it.second }

    /** The canonical test a printed name stands for ("HAEMOGLOBIN-H5", "Glucose, Fasting" → the vocabulary's test). */
    fun testOf(printed: String): Test? = aliasIndex.firstOrNull { it.first.containsMatchIn(printed) }?.second

    /** The test a question asks about: the longest match of any test's question pattern. */
    fun askedTest(q: String): Test? {
        val s = plain(q)
        // A test whose own printed name is in the question ("ALT") beats one that only shares a topic word ("liver").
        return tests.mapNotNull { t -> t.ask.findAll(s).maxOfOrNull { it.value.length }?.let { len -> t to len + (if (t.aliases.any { a -> aliasRe(a).containsMatchIn(s) }) 100 else 0) } }.maxByOrNull { it.second }?.first
    }

    // ------------------------------------------------------------------ line stream

    /** Every line of every block, in reading order, with where it sits (for citations). */
    data class Seg(val block: Block, val start: Int, val end: Int) { val text: String get() = block.text.substring(start, end) }

    fun segments(doc: DocumentRevision): List<Seg> = doc.blocks.filter { it.kind != BlockKind.FURNITURE }.flatMap { b ->
        var at = 0
        b.text.split(Regex("\n| / ")).mapNotNull { line ->
            val s = b.text.indexOf(line, at).coerceAtLeast(0); at = s + line.length
            if (line.isBlank()) null else Seg(b, s, s + line.length)
        }
    }

    // ------------------------------------------------------------------ lab results by term

    private val SKIP = "(?:[\\s.:|=¶–)-]|\\([^)\\d]{0,14}\\))*"
    private val VALUE_AFTER = Regex("^$SKIP([<>]?\\d[\\d,]*(?:\\.\\d+)?)(?:\\s*(\\*|H|L)(?![A-Za-z]))?[\\s|¶]*" +
        "([A-Za-zµ%/][A-Za-z0-9%µ/.^]*(?:\\s?/\\s?[A-Za-z.]+)?)?[\\s|¶]*(?:\\(?\\s*([<>]?\\s*\\d[\\d,.]*\\s*[-–]\\s*\\d[\\d,.]*|[<>]\\s*\\d[\\d,.]*)\\s*\\)?)?[\\s|¶]*(H|L|High|Low|\\*)?(?![A-Za-z])")

    /** "Hb ...... 10.2 gm% (12.0 - 15.0) L", "Hemoglobin | 11.1 | g/dL | 12 - 15": a known test name, then its result. */
    fun labs(doc: DocumentRevision, info: (Int?) -> Medical.LabInfo): List<Medical.LabRow> {
        val segs = segments(doc)
        val out = mutableListOf<Medical.LabRow>()
        for ((i, seg) in segs.withIndex()) {
            val line = seg.text
            val taken = mutableListOf<IntRange>()
            for ((re, test) in aliasIndex) for (m in re.findAll(line)) {
                if (taken.any { it.first <= m.range.last && m.range.first <= it.last }) continue
                // A test name inside a sentence ("Urine culture grew …") is not a result row: the value must follow closely.
                val tail = line.substring(m.range.last + 1) + segs.drop(i + 1).take(4).joinToString("") { " ¶ " + it.text }
                val v = VALUE_AFTER.find(tail) ?: continue
                if (v.groupValues[1].isEmpty()) continue
                val unit = v.groupValues[3].takeIf { it.isNotEmpty() && !it.equals("H", true) && !it.equals("L", true) && it.length <= 14 }
                val range = v.groupValues[4].takeIf { it.isNotEmpty() }?.replace("'", "")
                if (unit == null && range == null) continue
                taken += m.range
                val num = v.groupValues[1].replace(",", "").trimStart('<', '>').toDoubleOrNull()
                val bounds = range?.let { Regex("([\\d.]+)\\s*[-–]\\s*[<>]?([\\d.]+)").find(it.replace(",", "")) }
                    ?.let { (if (range.trimStart().startsWith("<")) 0.0 else it.groupValues[1].toDoubleOrNull()) to it.groupValues[2].toDoubleOrNull() }
                val outside = num != null && bounds?.first != null && bounds.second != null && (num < bounds.first!! || num > bounds.second!!)
                val flag = (v.groupValues[2] + v.groupValues[5]).trim()
                val blocks = (listOf(seg.block) + segs.drop(i + 1).take(4).map { it.block }).distinct().take(if (tail.indexOf('¶') in 0 until v.range.last) 5 else 1)
                out += Medical.LabRow(m.value, v.groupValues[1], unit, range, null, flag.isNotEmpty() || outside, doc, blocks, info(seg.block.locator.page),
                    direction = when { flag.startsWith("H", true) -> 1; flag.startsWith("L", true) -> -1; outside && num!! > bounds!!.second!! -> 1; outside -> -1; else -> 0 })
            }
        }
        return out
    }

    // ------------------------------------------------------------------ vitals by term

    data class Vital(val name: String, val ask: Regex, val label: Regex, val value: Regex)
    val vitals = listOf(
        Vital("Blood pressure", ci("\\b(bp|blood pressure)\\b"), ci("\\b(bp|blood pressure)\\b"), Regex("\\d{2,3}\\s*/\\s*\\d{2,3}(\\s*mm\\s?hg)?", RegexOption.IGNORE_CASE)),
        Vital("Pulse", ci("\\b(pulse|heart rate|pr)\\b"), ci("\\b(pulse( rate)?|pr|hr|heart rate)\\b|\\bp(?=\\s*[-:]\\s*\\d)"), Regex("\\d{2,3}\\s*(/\\s*min|bpm|per min)?", RegexOption.IGNORE_CASE)),
        Vital("Temperature", ci("\\b(temp|temperature|fever)\\b"), ci("\\b(temp|temperature)\\b"), Regex("\\d{2,3}(\\.\\d)?\\s*°?\\s*[FC]?\\b", RegexOption.IGNORE_CASE)),
        Vital("SpO2", ci("\\b(spo2|oxygen|saturation)\\b"), ci("\\b(spo2|sp02|o2 sat(uration)?)\\b"), Regex("\\d{2,3}\\s*%(\\s*on\\s*(ra|room air|\\d+\\s*l))?", RegexOption.IGNORE_CASE)),
        Vital("Respiratory rate", ci("\\b(resp\\w* rate|breathing rate|rr)\\b"), ci("\\b(rr|resp(iratory)? rate)\\b"), Regex("\\d{1,2}\\s*(/\\s*min)?", RegexOption.IGNORE_CASE)),
        Vital("Weight", ci("\\b(weight|weigh|wt)\\b"), ci("\\b(wt|weight)\\b"), Regex("\\d{2,3}(\\.\\d)?\\s*kgs?", RegexOption.IGNORE_CASE)),
    )

    fun vital(q: String, docs: List<DocumentRevision>): Pair<Vital, Pair<Seg, MatchResult>>? {
        val v = vitals.firstOrNull { it.ask.containsMatchIn(q) } ?: return null
        for (d in docs) for (seg in segments(d)) for (m in v.label.findAll(seg.text)) {
            val after = seg.text.substring(m.range.last + 1)
            val lead = Regex("^[\\s.:|=-]{0,6}").find(after)!!.value.length
            val vm = v.value.find(after.substring(lead)) ?: continue
            if (vm.range.first != 0) continue
            return v to (seg to vm)
        }
        return null
    }

    // ------------------------------------------------------------------ sections by heading words

    private val ALL_HEADINGS = sections.flatMap { s -> s.headings.map { it to s.key } }.sortedByDescending { it.first.length }
    /** One heading can stand for two sections ("Imp" is the diagnosis on an OPD note and the impression on a scan report). */
    private fun keysOf(h: String) = ALL_HEADINGS.filter { it.first == h }.map { it.second }.distinct()
    private val SHORT_INLINE = setOf("c/o", "k/c/o", "o/e", "imp", "adv", "rx", "h/o", "came with c/o")

    /** "Final Diagnosis" then its paragraph; "Imp: UTI." inside a line; "K/c/o T2DM" mid-sentence. */
    fun sections(doc: DocumentRevision): List<Medical.Section> {
        val segs = segments(doc)
        val out = mutableListOf<Medical.Section>()
        fun headingAt(t: String): Pair<String, String>? = ALL_HEADINGS.firstOrNull { (h, _) ->
            Regex("^\\s*(\\d+[.)]\\s*)?" + Regex.escape(h) + "\\s*(?:[:\\-–]|$)", RegexOption.IGNORE_CASE).containsMatchIn(t)
        }
        for ((i, seg) in segs.withIndex()) {
            val t = seg.text
            headingAt(t)?.takeUnless { (h, _) -> h.equals("c/o", true) && careOf(t, t.substringAfter(t.substring(0, minOf(t.length, t.lowercase().indexOf("c/o") + 3)))) }?.let { (h, key) ->
                val rest = t.replaceFirst(Regex("^\\s*(\\d+[.)]\\s*)?" + Regex.escape(h) + "\\s*[:\\-–]?\\s*", RegexOption.IGNORE_CASE), "")
                if (rest.isNotBlank()) {
                    val cut = cutAtNextHeading(rest)
                    val st = seg.start + t.indexOf(cut).coerceAtLeast(0)
                    for (k in keysOf(h)) out += Medical.Section(k, cut.trim(), doc, seg.block, st, st + cut.trim().length)
                } else if (seg.block.kind != BlockKind.CELL) { // a heading cell is a table's column title, not a section
                    val body = segs.drop(i + 1).takeWhile { headingAt(it.text) == null && !(it.block.kind == BlockKind.HEADING) && !Regex("^\\s*Dr\\.?\\s").containsMatchIn(it.text) }.take(6)
                    if (body.isNotEmpty()) {
                        val text = body.joinToString(" ") { it.text.trim() }
                        for (k in keysOf(h)) out += Medical.Section(k, text, doc, body[0].block, body[0].start, body[0].end, body.drop(1).map { it.block }.distinct().filter { it !== body[0].block })
                    }
                }
            }
            // Short forms written inside a sentence: "came with c/o fever x 3 days", "K/c/o T2DM".
            for (h in SHORT_INLINE) {
                val m = Regex("(?<![A-Za-z/])" + Regex.escape(h) + "(?![A-Za-z/])\\s*[:\\-]?\\s*", RegexOption.IGNORE_CASE).find(t) ?: continue
                if (m.range.first <= 2 && headingAt(t) != null) continue // a heading at the line start was read above; "c/o cough x 2 days" with no colon is read here
                if (h == "c/o" && careOf(t, t.substring(m.range.last + 1))) continue
                val key = ALL_HEADINGS.firstOrNull { it.first == h }?.second ?: continue
                val body = cutAtNextHeading(t.substring(m.range.last + 1)).substringBefore(". ").trimEnd('.').trim()
                if (body.isNotEmpty()) { val st = seg.start + m.range.last + 1; out += Medical.Section(key, body, doc, seg.block, st, st + body.length) }
            }
        }
        return out
    }

    private fun cutAtNextHeading(s: String): String {
        val next = ALL_HEADINGS.mapNotNull { (h, _) -> Regex("(?<=[.;]\\s|^)\\s*" + Regex.escape(h) + "\\s*[:\\-]?\\s", RegexOption.IGNORE_CASE).find(s)?.range?.first?.takeIf { it > 0 } }.minOrNull()
        return if (next != null) s.substring(0, next) else s
    }

    // ------------------------------------------------------------------ medicines by term

    private val DOSE_HINT = Regex("(?i)(?<![\\d-])[0-2½]\\s*-\\s*[0-2½]\\s*-\\s*[0-2½]|\\b(od|bd|tds|tid|qid|hs|sos|stat|once|twice|daily|after food|before food|x\\s*\\d+\\s*days?)\\b")
    private val STRENGTH = Regex("\\b\\d+(\\.\\d+)?\\s*(mg|mcg|g|ml|iu|units?)\\b", RegexOption.IGNORE_CASE)
    private val DURATION = Regex("(?i)\\bx\\s*\\d+\\s*(days?|weeks?|months?)\\b|\\bfor\\s+\\d+\\s*(days?|weeks?|months?)\\b|\\b\\d+\\s*(days?|weeks?|months?)\\b|\\bfor\\s+\\d+\\s*(years?|yrs?)\\b|\\bto continue\\b|\\bcontinue\\b|\\blong ?term\\b|\\blife ?long\\b")

    /** "1) Cap. Doxycycline 100 mg BD x 5 days", or a table row "Tab. Cefixime 200 mg | 1 tab | BD | 7 days". */
    fun drugs(doc: DocumentRevision): List<Medical.Drug> {
        val segs = segments(doc)
        val out = mutableListOf<Medical.Drug>()
        val start = Regex("^\\s*(?:[-•*]\\s*)?(\\d+\\s*[.)]\\s*)?(" + forms.pattern + ")\\s*([A-Z][A-Za-z0-9-]+(\\s+[A-Z0-9][A-Za-z0-9-]*){0,3})", RegexOption.IGNORE_CASE)
        // A line that starts with a known brand needs no "Tab." in front: "2. Pan 40  1-0-0 before breakfast", "- Telma 40 1-0-0".
        val lead = Regex("^\\s*(?:[-•*]\\s*)?(\\d+\\s*[.)]\\s*)?(?:(" + forms.pattern + ")\\s*)?")
        val inRx = segs.indexOfFirst { Regex("(?i)^\\s*(rx|r/x|℞|prescription|medicines|medications?|discharge medications?|treatment advised|treatment|adv|advice|advised)\\b").containsMatchIn(it.text) }
        for ((i, seg) in segs.withIndex()) {
            val l = lead.find(seg.text)!!
            val after = seg.text.substring(l.range.last + 1)
            val brand = if (inRx >= 0 && i > inRx || l.groups[2] != null) MedicineNames.at(after.trim().split(Regex("\\s+"))) else null
            val m = start.find(seg.text)
            // A numbered line in the prescription with a dose but a name the list doesn't know ("4) Shelcal 500  0-1-0 x 30 days").
            val unknown = m == null && brand == null && inRx >= 0 && i > inRx && l.groups[1] != null && Regex("^[A-Z][A-Za-z-]{2,}").containsMatchIn(after) &&
                Regex("(?<![\\d-])[0-2½]\\s*-\\s*[0-2½]\\s*-\\s*[0-2½]|\\b(OD|BD|TDS|TID|QID|HS|SOS)\\b").containsMatchIn(after)
            if (unknown) {
                val cut = Regex("\\s{2,}|(?<![\\d-])[0-2½]\\s*-\\s*[0-2½]\\s*-|\\b(OD|BD|TDS|TID|QID|HS|SOS)\\b").find(after)?.range?.first ?: after.length
                out += Medical.Drug(after.substring(0, cut).trim(), listOf(after.substring(cut).trim()).filter { it.isNotEmpty() }, doc, listOf(seg.block))
                continue
            }
            if (m == null && (brand == null || brand.second < 2 && !DOSE_HINT.containsMatchIn(after))) continue
            val (name, rest) = if (brand != null) {
                // The printed name: as many words as the brand used, plus a strength right after it ("Thyronorm 50 mcg").
                val ws = Regex("\\S+").findAll(after).toList()
                var end = ws[brand.second - 1].range.last
                // "Thyronorm 50 mcg" takes its unit; "Calpol 250  5 ml TDS" already has its number, and 5 ml is the dose.
                STRENGTH.find(after, end + 1)?.takeIf { it.range.first - end <= 2 && !ws[brand.second - 1].value.last().isDigit() }?.let { end = it.range.last }
                    ?: Regex("^\\s?(mg|mcg|iu)\\b", RegexOption.IGNORE_CASE).find(after.substring(end + 1))?.let { end += it.range.last + 1 }
                    ?: ws.getOrNull(brand.second)?.takeIf { !ws[brand.second - 1].value.last().isDigit() && Regex("^\\d+(\\.\\d+)?$").matches(it.value) && !Regex("^\\d-").containsMatchIn(after.substring(it.range.first)) }?.let { end = it.range.last }
                val printed = (l.groups[2]?.value?.let { "$it " } ?: "") + after.substring(0, end + 1).trim()
                printed to after.substring(end + 1).trim()
            } else {
                val mm = m!!
                // The name stops before a dose grid ("Dolo 650 1-0-1").
                val gridAt = Regex("(?<![\\d-])[0-2½]\\s*-\\s*[0-2½]\\s*-\\s*[0-2½]").find(seg.text, mm.groups[2]!!.range.first)?.range?.first ?: Int.MAX_VALUE
                val nameEnd = minOf(STRENGTH.find(seg.text, mm.range.first)?.takeIf { it.range.first - mm.range.last < 4 }?.range?.last ?: mm.range.last, gridAt - 1)
                seg.text.substring(mm.groups[2]!!.range.first, nameEnd + 1).trim() to seg.text.substring(nameEnd + 1).trim()
            }
            val follow = segs.drop(i + 1).take(4).takeWhile { start.find(it.text) == null && it.block.kind == BlockKind.CELL && seg.block.kind == BlockKind.CELL }
            val details = (listOf(rest) + follow.map { it.text.trim() }).filter { it.isNotEmpty() && it != "-" }
            out += Medical.Drug(name, details, doc, (listOf(seg.block) + follow.map { it.block }).distinct())
        }
        return out
    }

    /** "BD" → "twice a day", "SOS" → "only when needed"; durations kept as printed. */
    fun decode(details: List<String>): String {
        val text = details.joinToString(", ")
        val parts = mutableListOf<String>()
        // Indian dose grids: "1-0-1" = morning and night, "0-0-1" = night; the numbers are tablets at each time.
        val grid = Regex("(?<![\\d-])([0-2½](?:/2)?)\\s*-\\s*([0-2½](?:/2)?)\\s*-\\s*([0-2½](?:/2)?)(?:\\s*-\\s*([0-2½]))?(?![\\d-])").find(text)
        if (grid != null) {
            val times = listOf("morning", "afternoon", "night").let { if (grid.groupValues[4].isNotEmpty()) listOf("morning", "afternoon", "evening", "night") else it }
            val g = (1..times.size).map { grid.groupValues[it] }
            val on = times.filterIndexed { i, _ -> g[i] != "0" }
            val count = on.size
            parts += (when (count) { 1 -> "once a day"; 2 -> "twice a day"; 3 -> "three times a day"; 4 -> "four times a day"; else -> "" }) +
                (if (on.isNotEmpty()) ", " + on.joinToString(" and ") { if (it == "night") "at night" else "in the $it" } else "") + " (${grid.value.trim()})"
        }
        for (f in freqs) f.pattern.find(text)?.let { if (grid != null && Regex("\\d-\\d").containsMatchIn(it.value)) return@let; if (parts.none { p -> p.startsWith(f.means) }) parts += "${f.means} (${it.value.trim()})" }
        DURATION.find(text)?.let { parts += if (Regex("(?i)life ?long").containsMatchIn(it.value)) "lifelong, as printed" else if (Regex("(?i)continue|long").containsMatchIn(it.value)) "continue until told otherwise" else "for " + it.value.replace(Regex("(?i)^(x|for)\\s*"), "").trim() }
        val purpose = Regex("(?i)\\bfor\\s+(fever|pain|acidity|vomiting|cough|sleep|constipation|[a-z]+ pain)\\b").find(text)?.value
        if (purpose != null) parts += purpose
        return parts.joinToString(", ")
    }

    // ------------------------------------------------------------------ reference pages

    private val REF_WORDS = Regex("(?i)\\b(normal|reference|range|average|usual|typical|target|desirable|optimal|healthy|ideal|should be|less than|below|above|between|upto|up to)\\b")
    private val REF_NUMBER = Regex("\\d+(\\.\\d+)?\\s*(?:-|–|to)\\s*\\d+(\\.\\d+)?|[<>≤≥]\\s*\\d+(\\.\\d+)?|\\b(less than|below|under|above|over|up ?to)\\s+\\d+(\\.\\d+)?|\\d+(\\.\\d+)?\\s*(%|[a-zµ]+/[a-z]+)?\\s*(or more|or less|or above|or below|and above|and below)", RegexOption.IGNORE_CASE)

    /** "Normal fasting glucose is 70-100 mg/dL": a sentence in a reference page (textbook, guideline, article) that gives a test's usual values. */
    /** Tests named in a text, longest name first: "LDL cholesterol" is LDL, not the "cholesterol" of Total cholesterol. */
    fun mentions(text: String): List<Test> {
        val taken = mutableListOf<kotlin.Pair<IntRange, Test>>()
        for ((re, t) in aliasIndex) for (m in re.findAll(text)) {
            if (taken.any { it.first.first <= m.range.last && m.range.first <= it.first.last }) continue
            taken += m.range to t
        }
        return taken.sortedBy { it.first.first }.map { it.second }.distinct()
    }

    fun referenceLines(test: Test, doc: DocumentRevision): List<Seg> {
        return segments(doc).filter { seg -> mentions(seg.text).firstOrNull() == test && REF_WORDS.containsMatchIn(seg.text) && REF_NUMBER.containsMatchIn(seg.text) && seg.text.length <= 400 }
    }
}
