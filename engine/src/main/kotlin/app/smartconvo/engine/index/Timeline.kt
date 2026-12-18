package app.smartconvo.engine.index

import app.smartconvo.engine.Block
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import java.time.YearMonth

/**
 * A dated entry such as a résumé job line "Senior Analyst | Google [Aug 2019 – Mar 2023]".
 * [end] is null when the entry is ongoing ("Present", "Current", "Now").
 */
data class TimelineEntry(
    val title: String,
    val rangeText: String,
    val start: YearMonth,
    val end: YearMonth?,
    /** Span covering the title and the date range, in the original block. */
    val citation: Citation,
) {
    val ongoing: Boolean get() = end == null
    val titleTokens: List<String> by lazy { Text.tokens(title) }

    fun endOr(today: YearMonth): YearMonth = end ?: today
    fun covers(year: Int, today: YearMonth): Boolean = start.year <= year && year <= endOr(today).year
}

/** Finds dated entries (jobs, roles, projects, study periods) in extracted blocks. */
object Timeline {
    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val POINT = "(?:$MON\\.?,?\\s+)?((?:19|20)\\d{2}|['’]\\d{2})"
    private const val NUMERIC_POINT = "(0?[1-9]|1[0-2])[/.](\\d{4})"
    private const val OPEN = "(present|current|now|today|till date|to date|date|ongoing)"

    /** "Jul 2025 – Present", "2015-2016", "Aug 2019 to Mar 2023", "03/2019 – 05/2021", "Apr '16 - Dec '19", "Since Jan 2020". */
    val RANGE = Regex(
        "(?<![\\p{L}\\p{N}/])(?:(?:$POINT|$NUMERIC_POINT)\\s*(?:-|–|—|to|until|till)\\s*(?:$POINT|$NUMERIC_POINT|$OPEN)|since\\s+$POINT)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private val MONTHS = mapOf("jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6, "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12)
    /** Separators trimmed around titles; closing brackets stay so "(USA)" keeps its parenthesis. */
    private const val TRIM = " \t[({|,;:–—-•·\u200b\u200c\u200d\u00a0\ufeff"
    private val CONNECTORS = setOf("&", "|", "of", "and", "at", "the", "for", "in", "-", "–", "—", "/", "@", ",")
    private const val MAX_TITLE_WORDS = 14

    /** True when a line holds a dated entry, so extractors keep it as its own block. */
    fun isEntryLine(line: String): Boolean {
        val m = RANGE.find(line) ?: return false
        val before = line.substring(0, m.range.first).trim(*TRIM.toCharArray())
        return before.split(WS).count { it.isNotBlank() } <= MAX_TITLE_WORDS
    }

    fun extract(docs: List<DocumentRevision>): List<TimelineEntry> = docs.flatMap { doc ->
        doc.blocks.flatMapIndexed { bi, b -> entriesIn(doc, b, doc.blocks.getOrNull(bi - 1)) }
    }

    private fun entriesIn(doc: DocumentRevision, b: Block, previous: Block?): List<TimelineEntry> {
        val text = b.text
        val out = mutableListOf<TimelineEntry>()
        var floor = 0
        for (m in RANGE.findAll(text)) {
            val (start, end) = parse(m) ?: continue
            if (end != null && end.isBefore(start)) continue
            val rangeText = pretty(m)
            val titleRange = titleBefore(text, maxOf(floor, text.lastIndexOf('\n', m.range.first - 1) + 1), m.range.first)
            val citation = when {
                titleRange != null -> Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, titleRange.first, m.range.last + 1, text)
                else -> {
                    // Date on its own line: the title is on the line before (same block) or in the previous short block.
                    val after = titleAfter(text, m.range.last + 1)
                    if (after != null) Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, m.range.first, after.last + 1, text)
                    else null
                }
            }
            val title = when {
                citation != null && titleRange != null -> text.substring(titleRange.first, titleRange.last + 1)
                citation != null -> titleAfter(text, m.range.last + 1)!!.let { text.substring(it.first, it.last + 1) }
                else -> null
            }
            if (citation != null && title != null) {
                out += TimelineEntry(clean(title), rangeText, start, end, citation)
            } else {
                val prevLine = previousLine(text, m.range.first) ?: previous?.text?.takeIf { it.length < 120 }?.let { t ->
                    // A short block above the dates is the whole title, even when it wraps ("Acme Pvt. Ltd, / Hyderabad — Associate").
                    t.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ").takeIf { it.split(WS).size <= MAX_TITLE_WORDS } ?: t.lines().last()
                }
                if (prevLine != null && prevLine.split(WS).count { it.isNotBlank() } in 1..MAX_TITLE_WORDS) {
                    val cit = Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, m.range.first, m.range.last + 1, text)
                    out += TimelineEntry(clean(prevLine), rangeText, start, end, cit)
                }
            }
            floor = m.range.last + 1
        }
        return out
    }

    /** The title before a range on the same line, or the title-case run before it in run-on text. */
    private fun titleBefore(text: String, lineStart: Int, rangeStart: Int): IntRange? {
        var e = rangeStart
        while (e > lineStart && text[e - 1] in TRIM) e--
        var s = lineStart
        while (s < e && (text[s] in TRIM || (text[s] == 'o' && s + 1 < e && text[s + 1].isWhitespace() && s == lineStart))) s++
        if (s >= e) return null
        if (text.substring(s, e).count { it.isLetter() } < 2) return null
        val words = wordSpans(text, s, e)
        if (words.isEmpty()) return null
        if (words.size <= MAX_TITLE_WORDS && !text.substring(s, e).contains(". ")) return s until e
        // Run-on text (several PDF lines joined): keep the trailing Title Case run, e.g.
        // "… a lesson carried into every role since E-Commerce Development Intern".
        var i = words.size - 1
        while (i >= 0 && isTitleWord(text.substring(words[i].first, words[i].last + 1))) i--
        var first = i + 1
        // Skip connectors and SECTION HEADINGS at the start of the run.
        while (first < words.size) {
            val w = text.substring(words[first].first, words[first].last + 1)
            val letters = w.filter { it.isLetter() }
            if (w in CONNECTORS || (letters.length >= 3 && letters.all { it.isUpperCase() } && first < words.size - 1)) first++ else break
        }
        if (first >= words.size || words.size - first > MAX_TITLE_WORDS) return null
        return words[first].first until e
    }

    private fun titleAfter(text: String, from: Int): IntRange? {
        val lineEnd = text.indexOf('\n', from).let { if (it < 0) text.length else it }
        var s = from
        while (s < lineEnd && (text[s] in TRIM || text[s] in "])}")) s++
        var e = lineEnd
        while (e > s && text[e - 1] in TRIM) e--
        if (s >= e) return null
        val n = wordSpans(text, s, e).size
        if (text.substring(s, e).count { it.isLetter() } < 2) return null
        return if (n in 1..MAX_TITLE_WORDS) s until e else null
    }

    private fun previousLine(text: String, rangeStart: Int): String? {
        val lineStart = text.lastIndexOf('\n', rangeStart - 1)
        if (lineStart <= 0) return null
        val prevStart = text.lastIndexOf('\n', lineStart - 1) + 1
        return text.substring(prevStart, lineStart).trim(*TRIM.toCharArray()).ifEmpty { null }
    }

    private fun isTitleWord(w: String): Boolean {
        if (w in CONNECTORS) return true
        val c = w.firstOrNull { it.isLetterOrDigit() } ?: return w.all { it in "&|/()-–—" }
        return c.isUpperCase() || c.isDigit()
    }

    private fun wordSpans(text: String, s: Int, e: Int): List<IntRange> =
        Regex("\\S+").findAll(text.substring(s, e)).map { (s + it.range.first)..(s + it.range.last) }.toList()

    private fun clean(t: String) = t.replace(Regex("\\s+"), " ").trim(*TRIM.toCharArray())

    internal fun parse(m: MatchResult): Pair<YearMonth, YearMonth?>? {
        val g = m.groupValues
        // Groups: 1 mon, 2 year | 3 num month, 4 year || 5 mon, 6 year | 7 num month, 8 year | 9 open || since: 10 mon, 11 year
        if (g[11].isNotEmpty()) return YearMonth.of(year(g[11]), month(g[10]) ?: 1) to null
        val start = when {
            g[2].isNotEmpty() -> YearMonth.of(year(g[2]), month(g[1]) ?: 1)
            g[4].isNotEmpty() -> YearMonth.of(g[4].toInt(), g[3].toInt())
            else -> return null
        }
        val end = when {
            g[6].isNotEmpty() -> YearMonth.of(year(g[6]), month(g[5]) ?: 12)
            g[8].isNotEmpty() -> YearMonth.of(g[8].toInt(), g[7].toInt())
            g[9].isNotEmpty() -> null
            else -> return null
        }
        return start to end
    }

    /** "2019", "'19" (a two-digit year is this century unless that would be in the future). */
    private fun year(s: String): Int {
        if (s.length == 4) return s.toInt()
        val n = s.takeLast(2).toInt()
        return if (2000 + n <= YearMonth.now().year + 1) 2000 + n else 1900 + n
    }

    /**
     * The range written the same way whatever the document did: "03/2021 to 06/2025" → "Mar 2021 – Jun 2025",
     * "(2017-2019)" → "2017 – 2019", "Apr '16 - Dec '19" → "Apr 2016 – Dec 2019", "Since Jan 2020" → "Jan 2020 – Present".
     */
    fun pretty(m: MatchResult): String {
        val g = m.groupValues
        fun point(mon: String, y: String, numMon: String, numYear: String): String = when {
            y.isNotEmpty() -> listOfNotNull(month(mon)?.let { NAMES[it - 1] }, year(y).toString()).joinToString(" ")
            else -> "${NAMES[numMon.toInt() - 1]} $numYear"
        }
        if (g[11].isNotEmpty()) return point(g[10], g[11], "", "") + " – Present"
        val start = point(g[1], g[2], g[3], g[4])
        val end = if (g[9].isNotEmpty()) g[9].replaceFirstChar { it.uppercase() } else point(g[5], g[6], g[7], g[8])
        return "$start – $end"
    }

    private val NAMES = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private fun month(s: String): Int? = if (s.isEmpty()) null else MONTHS[s.lowercase().take(3)]

    private val WS = Regex("\\s+")
}
