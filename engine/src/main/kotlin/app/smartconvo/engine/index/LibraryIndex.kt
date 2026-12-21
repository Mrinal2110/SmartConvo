package app.smartconvo.engine.index

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.extract.FieldPatterns
import kotlin.math.ln

/** A named record or section that answers can be about: a person, product, policy section… */
data class Subject(
    val key: String,
    val name: String,
    val docId: String,
    val aliases: Set<String>,
)

/** A labeled value found in a document, with the exact source span of the value. */
data class Field(
    val subjectKey: String?,
    val label: String,
    val labelTokens: List<String>,
    val citation: Citation,
) {
    val value: String get() = citation.spanText
}

/** A retrievable passage: one block plus its section heading for context. */
data class Passage(
    val doc: DocumentRevision,
    val block: Block,
    val subjectKey: String?,
    val tokens: List<String>,
    /** Section heading the block sits under (null for the heading passage itself). */
    val heading: String? = null,
) {
    /** Stable id of this passage's source text; MiniLM vectors are stored under it, apart from the text. */
    val vectorKey: String get() = "${doc.key}#${block.ordinal}"
}

/** Immutable search structures over one library snapshot (exact fields, subjects and BM25). */
class LibraryIndex(val docs: List<DocumentRevision>) {
    val subjects = mutableListOf<Subject>()
    val fields = mutableListOf<Field>()
    val passages = mutableListOf<Passage>()
    private val df = HashMap<String, Int>()
    /**
     * One copy of each word for all passages: a long book has millions of words but only tens of thousands of
     * different ones, and a separate copy of every word took about 11 bytes of memory per byte of text.
     */
    private val wordPool = HashMap<String, String>()
    private fun shared(tokens: List<String>): List<String> = tokens.map { t -> wordPool.getOrPut(t) { t } }

    private var avgLen = 1.0
    val docById: Map<String, DocumentRevision> = docs.associateBy { it.docId }

    /** Every word in the documents (lower case) with how often it occurs, for typo correction. */
    val words: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        val re = Regex("\\p{L}+")
        for (d in docs) for (b in d.blocks) for (w in re.findAll(b.text)) { val k = w.value.lowercase(); m[k] = (m[k] ?: 0) + 1 }
        m
    }

    /** Dated entries (résumé jobs, project periods), in document order. */
    val timeline: List<TimelineEntry> by lazy { Timeline.extract(docs) }

    init {
        for (doc in docs) indexDoc(doc)
        passages.forEach { p -> p.tokens.toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
        avgLen = if (passages.isEmpty()) 1.0 else passages.sumOf { it.tokens.size }.toDouble() / passages.size
        wordPool.clear()
    }

    /** Subjects by key, the first one winning. [subjects] only grows, so only the new ones are added: a sheet has one per row. */
    private val subjectsByKey = HashMap<String, Subject>()
    private var subjectsKeyed = 0
    @Synchronized
    fun subject(key: String?): Subject? {
        if (key == null) return null
        while (subjectsKeyed < subjects.size) subjects[subjectsKeyed++].let { subjectsByKey.putIfAbsent(it.key, it) }
        return subjectsByKey[key]
    }

    private fun indexDoc(doc: DocumentRevision) {
        // 1. Split into sections at headings.
        val sections = mutableListOf<Pair<Block?, MutableList<Block>>>()
        var current: Pair<Block?, MutableList<Block>> = null to mutableListOf()
        sections += current
        for (b in doc.blocks) {
            if (b.kind == BlockKind.HEADING) { current = b to mutableListOf(); sections += current; continue }
            // A second "Name:" / "Product:" line without a heading starts a new record (friends beta):
            // "Product: Fridge … Product: Laptop" on one page is two products, not one.
            if (b.kind != BlockKind.CELL && namesRecord(b.text) && current.second.any { it.kind != BlockKind.CELL && namesRecord(it.text) }) {
                current = null to mutableListOf(); sections += current
            }
            current.second += b
        }
        // 2. Tables by (heading, table) for header-style tables whose rows are records.
        var carried: String? = null
        for ((si, section) in sections.withIndex()) {
            val (heading, blocks) = section
            val sectionFields = mutableListOf<Triple<String, Block, IntRange>>()
            for (b in blocks.filter { it.kind != BlockKind.CELL }) {
                var offset = 0
                for (line in b.text.split('\n')) {
                    // "• Job Title: Engineer" is a field too: the bullet is decoration.
                    val (rest, shift) = ListMarkers.strip(line)
                    val m = FieldPatterns.LABEL_VALUE.find(rest) ?: FieldPatterns.ID_NO_COLON.find(rest)
                    if (m != null) {
                        val v = m.groups[2]!!.range
                        val valueEnd = trimValueEnd(rest, v.first, v.last + 1)
                        sectionFields += Triple(m.groupValues[1].trim(), b, (offset + shift + v.first) until (offset + shift + valueEnd))
                    } else LEADER.find(rest)?.let { lm ->
                        // "Exam 1 ...............30% ➔ take-home exam": a dotted leader joins a label to its value;
                        // an arrow starts a note about it.
                        val v = lm.groups[2]!!.range
                        val arrow = rest.substring(v.first, v.last + 1).indexOfFirst { it in "➔→⇒➜" }
                        val end = if (arrow > 0) v.first + arrow else v.last + 1
                        val valueEnd = trimValueEnd(rest, v.first, end)
                        if (valueEnd > v.first) sectionFields += Triple(lm.groupValues[1].trim(), b, (offset + shift + v.first) until (offset + shift + valueEnd))
                    }
                    offset += line.length + 1
                }
            }
            val nameField = sectionFields.firstOrNull { (label, _, _) -> Text.normalize(label) in NAME_LABELS }
            // A generic section heading ("EDUCATION", "Core Skills") is not a new subject: it still belongs to
            // the person or product the document is about, so "his education" keeps the conversation on them.
            val genericSection = nameField == null && heading != null && isGenericSection(heading.text)
            val subjectName = when {
                nameField != null -> nameField.second.text.substring(nameField.third.first, nameField.third.last + 1)
                heading != null && !genericSection -> heading.text.trimStart('#', ' ')
                else -> null
            }
            val subjectKey = subjectName?.let { "${doc.docId}#$si" } ?: carried.takeIf { genericSection }
            if (subjectName != null) subjects += Subject(subjectKey!!, subjectName, doc.docId, aliasesFor(subjectName))
            if (subjectKey != null) carried = subjectKey
            for ((label, b, r) in sectionFields) {
                // "Site Address:" whose line ran on into a disclaimer (a brochure's text flow): the address is the
                // address-looking paragraph right after it, not the words glued to the label.
                val moved = if (PLACE_LABEL.containsMatchIn(label) && !addressLike(b.text.substring(r.first, r.last + 1))) addressAfter(doc, b) else null
                fields += Field(subjectKey, label, Text.contentTokens(label.replace(Regex("#|\\bNo\\.?(?=\\s|$)"), " number")), moved ?: cite(doc, b, r.first, r.last + 1))
            }
            // "Contact for further details:" alone, with the details in the next short paragraph.
            for (b in blocks.filter { it.kind != BlockKind.CELL }) {
                val m = LABEL_ONLY.matchEntire(b.text.trim()) ?: continue
                val next = doc.blocks.getOrNull(b.ordinal + 1)?.takeIf { it.kind != BlockKind.HEADING && it.text.split(WS).size <= 25 } ?: continue
                val label = m.groupValues[1].trim()
                val value = if (PLACE_LABEL.containsMatchIn(label) && !addressLike(next.text)) addressAfter(doc, b) ?: continue else cite(doc, next, 0, next.text.length)
                fields += Field(subjectKey, label, Text.contentTokens(label), value)
            }
            indexTables(doc, blocks.filter { it.kind == BlockKind.CELL }, subjectKey)
            for (b in blocks) {
                passages += Passage(doc, b, subjectKey, shared(Text.tokens((heading?.text ?: "") + " " + b.text)), heading?.text)
            }
            if (heading != null) passages += Passage(doc, heading, subjectKey, shared(Text.tokens(heading.text)))
        }
    }

    private fun namesRecord(text: String): Boolean {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return false
        val label = FieldPatterns.LABEL_VALUE.find(ListMarkers.strip(first).first)?.groupValues?.get(1) ?: return false
        return Text.normalize(label.trim()) in NAME_LABELS
    }

    private fun indexTables(doc: DocumentRevision, cells: List<Block>, sectionSubject: String?) {
        for ((_, tcells) in cells.groupBy { it.locator.table }) {
            val rows = tcells.groupBy { it.locator.row!! }.toSortedMap()
            val width = tcells.maxOf { it.locator.column!! } + 1
            if (width == 2) {
                // Label | value pairs about the section subject.
                for ((_, r) in rows) {
                    val label = r.firstOrNull { it.locator.column == 0 } ?: continue
                    val value = r.firstOrNull { it.locator.column == 1 } ?: continue
                    fields += Field(sectionSubject, label.text.trimEnd(':', ' '), Text.contentTokens(label.text), cite(doc, value, 0, value.text.length))
                }
            } else if (width >= 3 && rows.size >= 2) {
                // Header row + one record per row; first column names the record.
                val header = rows.values.first().associate { it.locator.column!! to it.text }
                for ((ri, r) in rows) {
                    if (ri == rows.firstKey()) continue
                    // A row is named by its first cell, unless that cell is only a number ("1", "(2)"): then by
                    // the first cell with words in it, so "Signer: Ana Ruiz" rows are about Ana, not about "1".
                    val first = r.firstOrNull { it.locator.column == 0 } ?: continue
                    val key = if (namesSomething(first.text)) first
                        else r.sortedBy { it.locator.column }.firstOrNull { namesSomething(it.text) } ?: continue
                    val subjectKey = "${doc.docId}#t${key.locator.table}r$ri"
                    subjects += Subject(subjectKey, key.text, doc.docId, aliasesFor(key.text))
                    for (c in r) {
                        val label = header[c.locator.column!!] ?: continue
                        fields += Field(subjectKey, label, Text.contentTokens(label), cite(doc, c, 0, c.text.length))
                    }
                }
            }
        }
    }

    /** True when a cell can name a record: at least two letters, and not a form placeholder like "$H - S$". */
    private fun namesSomething(text: String): Boolean =
        text.count { it.isLetter() } >= 2 && !PLACEHOLDER.containsMatchIn(text)

    private fun trimValueEnd(line: String, start: Int, end: Int): Int {
        var e = end
        while (e > start && line[e - 1].isWhitespace()) e--
        if (e - 1 > start && line[e - 1] == '.') e--
        while (e > start && line[e - 1].isWhitespace()) e--
        return e
    }

    /** The first address-looking paragraph within the two after [b], unless another label starts first. */
    private fun addressAfter(doc: DocumentRevision, b: Block): Citation? {
        for (n in doc.blocks.drop(b.ordinal + 1).take(2)) {
            val first = n.text.lineSequence().firstOrNull { it.isNotBlank() } ?: continue
            if (FieldPatterns.LABEL_VALUE.find(first) != null) return null
            if (addressLike(n.text)) return cite(doc, n, 0, n.text.length)
        }
        return null
    }

    private fun addressLike(t: String): Boolean {
        val s = t.trim()
        return s.isNotEmpty() && s.split(WS).size <= 30 && !s.startsWith("\"") && !s.startsWith("“") && ADDRESSISH.containsMatchIn(s)
    }

    private fun cite(doc: DocumentRevision, b: Block, start: Int, end: Int) =
        Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, start, end, b.text)

    /** BM25 over passages, optionally restricted to subjects or documents. */
    fun search(query: Collection<String>, limit: Int = 12, filter: (Passage) -> Boolean = { true }): List<Pair<Passage, Double>> {
        if (query.isEmpty() || passages.isEmpty()) return emptyList()
        val n = passages.size.toDouble()
        val k1 = 1.2; val b = 0.75
        val q = query.toSet()
        return passages.asSequence().filter(filter).mapNotNull { p ->
            var s = 0.0
            val len = p.tokens.size.toDouble()
            for (t in q) {
                val tf = p.tokens.count { it == t }
                if (tf == 0) continue
                val d = df[t] ?: 0
                val idf = ln(1 + (n - d + 0.5) / (d + 0.5))
                s += idf * tf * (k1 + 1) / (tf + k1 * (1 - b + b * len / avgLen))
            }
            if (s > 0) p to s else null
        }.sortedByDescending { it.second }.take(limit).toList()
    }

    fun idf(t: String): Double {
        val n = passages.size.toDouble().coerceAtLeast(1.0)
        val d = df[t] ?: 0
        return ln(1 + (n - d + 0.5) / (d + 0.5))
    }

    /** Exact occurrences of an identifier string, case-sensitive and character-exact. */
    fun exactOccurrences(raw: String): List<Citation> = docs.flatMap { doc ->
        doc.blocks.flatMap { b ->
            generateSequence(b.text.indexOf(raw)) { i -> b.text.indexOf(raw, i + 1).takeIf { it >= 0 } }
                .takeWhile { it >= 0 }
                .filter { i -> boundary(b.text, i - 1) && boundary(b.text, i + raw.length) }
                .map { i -> cite(doc, b, i, i + raw.length) }.toList()
        }
    }

    /** Near matches that differ only by case or dash style; shown as candidates, never silently used. */
    fun nearOccurrences(raw: String): List<Citation> {
        val key = Text.normalize(raw)
        return docs.flatMap { doc ->
            doc.blocks.flatMap { b ->
                val norm = Text.normalize(b.text)
                generateSequence(norm.indexOf(key)) { i -> norm.indexOf(key, i + 1).takeIf { it >= 0 } }
                    .takeWhile { it >= 0 }
                    .filter { i -> norm.length == b.text.length && boundary(b.text, i - 1) && boundary(b.text, i + raw.length) }
                    .map { i -> cite(doc, b, i, i + raw.length) }
                    .filter { it.spanText != raw }.toList()
            }
        }
    }

    private fun boundary(s: String, i: Int) = i < 0 || i >= s.length || !(s[i].isLetterOrDigit())

    companion object {
        private val PLACE_LABEL = Regex("(?i)\\b(address|location|venue|site)\\b")
        private val LABEL_ONLY = Regex("^([\\p{L}][\\p{L}\\p{N} ./()&'’-]{2,48}?)\\s*[:：]$")
        private val WS = Regex("\\s+")
        /** "Label ........ value" (a table of contents or grading list): dots or an ellipsis between label and value. */
        private val LEADER = Regex("^\\s*([\\p{L}][\\p{L}\\p{N} ()&'’/-]{0,40}?)\\s*(?:\\.{3,}|…)[.…\\s]*([^\\s.…].*)$")
        private val ADDRESSISH = Regex("(?i)\\b(road|rd|street|lane|marg|nagar|colony|plot|layout|sector|block|flat|floor|tower|village|mandal|district|taluk|near|opp|cross|main|avenue|hills|city|hyderabad|bengaluru|bangalore|chennai|mumbai|delhi|pune|kolkata|telangana|karnataka|maharashtra)\\b|\\b\\d{6}\\b")
        /** E-sign and mail-merge placeholders left in a filled form: "$H - S$", "$e-Doc Signer - D$", "{{name}}". */
        val PLACEHOLDER = Regex("\\$[^$\\n]{1,40}\\$|\\{\\{[^}]{1,40}\\}\\}")

        val NAME_LABELS = setOf("name", "full name", "employee name", "customer name", "product", "product name", "item", "model", "device")

        private val NON_ALIAS = Text.STOPWORDS + setOf("policy", "section", "manual", "chapter", "part", "general", "overview", "introduction", "details", "information", "record", "notes", "appendix", "table", "summary", "terms", "conditions")

        private val SECTION_WORDS = setOf(
            "education", "experience", "professional", "work", "employment", "history", "skill", "core", "technical", "key",
            "summary", "profile", "objective", "career", "project", "side", "certification", "award", "achievement",
            "language", "reference", "contact", "interest", "hobby", "publication", "volunteer", "training", "course",
            "qualification", "academic", "personal", "competency", "strength", "accomplishment", "highlight", "about", "me", "and", "&",
        )

        fun isGenericSection(heading: String): Boolean {
            val t = Text.tokens(heading.trimStart('#', ' '))
            return t.isNotEmpty() && t.size <= 4 && t.all { it in SECTION_WORDS }
        }

        fun aliasesFor(name: String): Set<String> {
            val toks = Text.tokens(name).filter { it.length >= 2 && it !in NON_ALIAS && !Synonyms.isFieldWord(it) }
            // A tagline heading ("Priced for regulars, not one-time visitors") is not a name: its single words
            // ("time") must not pull questions into that section.
            if (Text.contentTokens(name).size > 4) return setOf(Text.normalize(name).trim())
            return (toks + Text.normalize(name).trim()).toSet()
        }
    }
}
