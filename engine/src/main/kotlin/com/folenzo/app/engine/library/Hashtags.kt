package com.folenzo.app.engine.library

import com.folenzo.app.engine.index.Text

/**
 * The one shared list of hashtags, for posting and for finding: a short part that is always shown (resources/hashtags.txt),
 * and a longer one to search when posting (hashtags-more.txt). hashtags-dark.txt is switched off ([DARK]). folenzo suggests a few for a post
 * and the person posting takes some out or types their own. When the list has too few, [pick] adds telling words of its name and description. Hashtags are kept
 * folded ("study notes") and shown as #StudyNotes. The cloud has the same list and rules (communities/hashtags.py).
 */
object Hashtags {
    /** A post carries at most this many. */
    const val MAX_ON_POST = 7
    /** The most folenzo picks for a post (Mrinal, 23 Dec). The person keeps them, takes some out, or adds their own. */
    const val PICKED = 7
    const val SUGGESTED = 3
    /**
     * What a post is, not what it is about (Bru, 25 Dec): the cloud puts "code pin" on every post with code in it and "article" on
     * every article, beside the [MAX_ON_POST]. They are followed like any hashtag, and never picked, typed or taken off for a post.
     */
    val KINDS = listOf("code pin", "article")
    /** The dark side: off until the owner decides on a light and dark feed. */
    private const val DARK = false

    /** [words]: its own name first, then the words that suggest it. [broader]: the short-list hashtag it belongs under ("cricket" -> "sports"). */
    private class Tag(val name: String, val words: List<List<String>>, val broader: String? = null)

    private val sections: List<Pair<String, List<Tag>>> by lazy {
        val out = mutableListOf<Pair<String, MutableList<Tag>>>()
        lines("hashtags.txt").forEach { line ->
            if (line.startsWith("[")) out += line.trim('[', ']') to mutableListOf()
            else {
                val name = line.substringBefore(':').trim()
                out.last().second += Tag(name, (listOf(name) + line.substringAfter(':').split(',')).map(::words).distinct(), under(name, null))
            }
        }
        out
    }

    private val more: List<Tag> by lazy {
        val out = mutableListOf<Tag>()
        var group = ""
        (lines("hashtags-more.txt") + if (DARK) lines("hashtags-dark.txt") else emptyList()).forEach { line ->
            if (line.startsWith("[")) group = line.trim('[', ']')
            else line.split(',').map { it.trim() }.forEach { out += Tag(it, listOf(words(it)), under(it, group)) }
        }
        out
    }
    /** The tree (hashtags-parents.txt): the hashtag each one falls under, and each group of the longer list. */
    private val tree: Pair<Map<String, String>, Map<String, String>> by lazy {
        val all = lines("hashtags-parents.txt").flatMap { line -> line.substringAfter(':').split(',').map { it.trim() to line.substringBefore(':').trim() } }
        val (groups, own) = all.partition { it.first.startsWith("[") }
        own.toMap() to groups.associate { it.first.trim('[', ']') to it.second }
    }
    private fun under(tag: String, group: String?): String? = (tree.first[tag] ?: group?.let { tree.second[it] })?.takeIf { it != "none" && it != tag }
    /** The hashtag this one falls under ("cricket" -> "sports"). [added]: see [pick]. */
    fun parent(tag: String, added: Map<String, String> = emptyMap()): String? = parents[tag] ?: added[tag]?.let { tree.second[it] }
    private val parents: Map<String, String> by lazy { (sections.flatMap { it.second } + more).mapNotNull { t -> t.broader?.let { t.name to it } }.toMap() }
    private fun lines(file: String): List<String> =
        Hashtags::class.java.getResource("/$file")!!.readText().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    /** The short list by group, in the order it is shown. */
    val groups: List<Pair<String, List<String>>> by lazy { sections.map { (group, tags) -> group to tags.map { it.name } } }
    /** Every hashtag a post can carry: the short list, then the longer one. */
    val all: List<String> by lazy { groups.flatMap { it.second } + more.map { it.name } }

    /**
     * Up to [limit] hashtags that fit a post, best first. A word in the file's name or the description counts most. The file's
     * own text counts when it keeps coming back to the subject ([about]). [extension] ("html", "py") speaks for itself.
     * On equal terms the short list goes first. A hashtag of the longer list that the name or description says brings
     * the broader one it belongs under.
     */
    fun suggest(name: String, description: String, text: String = "", extension: String = "", limit: Int = SUGGESTED): List<String> {
        val head = words("$name . $description")
        val body = words(text.replace(LINK, " "))
        val at = HashMap<String, MutableList<Int>>()
        body.forEachIndexed { i, w -> at.getOrPut(w) { mutableListOf() } += i }
        val byType = when (extension.lowercase()) { "html", "htm" -> setOf("web pages"); "py" -> setOf("python", "code"); else -> emptySet() }
        val score = LinkedHashMap<String, Double>()
        sections.flatMap { it.second }.filter { it.name !in KINDS }.forEach { t ->
            score[t.name] = 3.0 * t.words.count { count(head, it) > 0 } + about(body, at, t.words) + (if (t.name in byType) 4 else 0)
        }
        more.forEach { t -> score[t.name] = (if (count(head, t.words.first()) > 0) 3.0 else 0.0) + about(body, at, t.words) }
        more.forEach { t -> if (t.broader != null && score.getValue(t.name) >= 3) score[t.broader] = maxOf(score.getValue(t.broader), score.getValue(t.name) - 0.01) }
        return score.entries.filter { it.value > 0 }.sortedByDescending { it.value }.take(limit).map { it.key }
    }

    /**
     * How much a file is about a hashtag, 0 to 2.9: 0 unless its words come up three times and at least once in every
     * [SPREAD] words. One word alone has to come up [ALONE] times, and twice as
     * often, so a passing mention doesn't count. In a very short file ([SHORT]) three times is enough.
     */
    private fun about(body: List<String>, at: Map<String, List<Int>>, cues: List<List<String>>): Double {
        val found = cues.map { cue -> at[cue.first()].orEmpty().count { i -> i + cue.size <= body.size && cue.indices.all { body[i + it] == cue[it] } } }.filter { it > 0 }
        val n = found.sum()
        if (n < 3 || n * SPREAD < body.size || (found.size == 1 && n * (if (n < ALONE) SHORT else ALONE_SPREAD) < body.size)) return 0.0
        return 1 + minOf(1.9, 60.0 * n / body.size)
    }
    private const val SPREAD = 300
    private const val ALONE = 5
    private const val ALONE_SPREAD = 150
    private const val SHORT = 30
    /** The addresses written in a file say nothing about it ("page.html"). */
    private val LINK = Regex("(?i)https?://\\S+|www\\.\\S+|\\S+\\.html?\\b")

    /**
     * A hashtag somebody typed, as it is kept: the list's own spelling when it has one, else their words ("#RaviComics" ->
     * "ravi comics"). Null when it can't be one: it is one to three words in English letters and numbers, up to 24 in all.
     */
    fun typed(raw: String): String? {
        val spaced = raw.trim().trimStart('#').replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")
        words(spaced).let { w -> byWords[w.joinToString(" ")] ?: byWords[w.joinToString("")] }?.let { return it }
        val plain = java.text.Normalizer.normalize(spaced.lowercase(), java.text.Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "")
        val tag = plain.replace(Regex("[\\s_-]+"), " ").trim()
        if (tag.replace(" ", "") in closed) return null
        return tag.takeIf { it.length in 2..24 && Regex("[a-z0-9]+( [a-z0-9]+){0,2}").matches(it) && !it.all { c -> c.isDigit() || c == ' ' } }
    }
    /** The words that are closed for now, run together ("serialkiller"). The cloud refuses them too. */
    private val closed: Set<String> by lazy {
        var deep = false
        Hashtags::class.java.getResource("/hashtags-dark.txt")!!.readText().lines().map { it.trim() }
            .filter { line -> if (line.startsWith("[")) deep = line.startsWith("[deep dark]"); deep && line.isNotEmpty() && line[0] !in "[#" }
            .flatMap { it.split(',') }.map { it.trim() }.flatMap { listOf(it.replace(" ", ""), words(it).joinToString("")) }.toSet()
    }

    /**
     * Up to [PICKED] hashtags for a post being written, only from the list and [added]: the best fit first, each followed by the
     * one it falls under. Fewer when fewer fit. [endings]: its files' endings ("html", "py"), the one that opens first in front, or
     * "article". For code, [text] is [saidInCode]. [added]: the words an admin put in the list since (hashtag to group), from the cloud.
     * The admin panel picks the same way (hashtags.for_new in the cloud); both are checked with testdata/hashtags-examples.txt.
     * One that isn't [offered] (an admin hid it) is passed over and the next one takes its place.
     */
    fun pick(name: String, description: String, text: String, endings: List<String>, offered: (String) -> Boolean = { true }, added: Map<String, String> = emptyMap()): List<String> {
        val out = LinkedHashSet<String>()
        val kind = endings.firstOrNull()?.lowercase().orEmpty()
        val last = KIND[kind]?.takeIf(offered)
        fun add(tag: String, most: Int) { for (t in listOfNotNull(tag, parent(tag, added))) if (out.size < most && offered(t)) out += t }
        if (endings.any { it.lowercase() in CODE }) FOR_CODE.forEach { add(it, PICKED) }
        if (kind == "py") add("python", PICKED)
        for (t in fitting(name, description, text, added, endings.any { it.lowercase() in CODE })) add(t, if (last != null && last !in out) PICKED - 1 else PICKED)
        if (last != null) add(last, PICKED)
        return out.toList()
    }

    /**
     * The hashtags of the list that a post is about, the best fit first. A hashtag counts when its own name comes up often enough
     * for the length of the text, more in a heading, or when several different words that point to it do: one alone is not enough.
     * In a short text its name once is enough when another one of its family is there too. The title and description are hints:
     * they add, and never lead. [code]: the words of hashtags-code.txt count as a hashtag's name too.
     */
    private fun fitting(title: String, description: String, text: String, added: Map<String, String>, code: Boolean): List<String> {
        val body = ArrayList<String>()
        val weight = ArrayList<Int>()
        for ((line, counts) in weighed(text)) words(line).forEach { body += it; weight += counts }
        val at = HashMap<String, MutableList<Int>>()
        body.forEachIndexed { i, w -> at.getOrPut(w) { mutableListOf() } += i }
        val head = words("$title . $description")
        val short = body.size < FEW
        val least = if (short) 2 else maxOf(3, body.size / 1000)
        fun hits(cue: List<String>) = at[cue.first()].orEmpty().filter { i -> i + cue.size <= body.size && cue.indices.all { body[i + it] == cue[it] } }
        class Found(val tag: String, val top: String, val named: Int, val pointed: Int, val different: Int, val first: Int, val hint: Boolean, val titled: Boolean)
        val family = HashMap<String, Int>()
        val found = (signs + added.keys.map { Signs(it, listOf(words(it)), emptyList()) }).mapNotNull { s ->
            val names = if (code) s.names + inCode[s.tag].orEmpty() else s.names
            val named = names.flatMap(::hits).toSet()
            val there = s.points.map { it to hits(it) }.filter { it.second.isNotEmpty() }
            // Words that point to other hashtags as well prove nothing without one that points only here.
            val pointed = if (named.isNotEmpty() || there.any { pointing[it.first] == 1 }) there.map { it.second } else emptyList()
            val titled = names.any { count(head, it) > 0 }
            // A pointing word in the title helps only what the content points to as well, with its name or a second word ("Shop opening" isn't #Chess).
            val hint = titled || (named.isNotEmpty() || pointed.isNotEmpty()) && s.points.any { count(head, it) > 0 }
            if (named.isEmpty() && pointed.isEmpty() && !hint) return@mapNotNull null
            val top = parent(s.tag, added) ?: s.tag
            if (s.tag != top && named.isNotEmpty()) family.merge(top, 1, Int::plus)
            Found(s.tag, top, named.sumOf { weight[it] }, pointed.sumOf { h -> minOf(3, h.sumOf { weight[it] }) }, pointed.size,
                (named + pointed.map { it.first() }).minOrNull() ?: body.size, hint, titled)
        }
        val fits = found.filter { it.named >= least || it.titled || it.hint && (it.named > 0 || it.different > 1) || it.different >= (if (short) 3 else 4) || it.named > 0 && (it.different > 0 || short && (family[it.top] ?: 0) > 1) }
            .map { it to it.named + (if (it.different > 1 || it.named > 0 || it.hint) it.pointed else 0) + (if (it.different > 1) it.different else 0) + (if (it.hint) HINT else 0) }
        val best = fits.maxOfOrNull { it.second } ?: 0
        return fits.filter { (f, n) -> n * 5 >= best || f.titled }.sortedWith(compareBy({ -it.second }, { it.first.first }, { it.first.tag })).map { it.first.tag }
    }

    /**
     * A text's lines, each with how much its words count: three times in a heading (a short line that says something, first of all
     * or before a longer one). What comes back on page after page is read once.
     */
    private fun weighed(text: String): List<Pair<String, Int>> {
        val lines = text.take(MOST_READ).replace(LINK, " ").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        fun key(line: String) = line.replace(Regex("[0-9]+"), "")
        val times = lines.groupingBy(::key).eachCount()
        val seen = HashSet<String>()
        val kept = lines.filter { seen.add(key(it)) || times.getValue(key(it)) < 3 }
        return kept.mapIndexed { i, x ->
            val said = WORD.findAll(Text.normalize(x)).map { it.value }.toList()
            val heading = said.size <= 9 && x.length <= 80 && x.last() !in ".,;:?" && said.any(::saysSomething) && (i == 0 || (kept.getOrNull(i + 1)?.length ?: 0) > x.length)
            x to if (heading) 3 else 1
        }
    }
    private fun saysSomething(w: String) = w.length >= 4 && w.none(Char::isDigit) && w !in PLAIN && singular(w) !in PLAIN

    /** Words of a short text; what the title or description adds. */
    private const val FEW = 400
    private const val HINT = 2
    private const val MOST_READ = 200_000
    /**
     * A hashtag, the words and phrases that mean it, and those that only point to it: hashtags.txt and hashtags-cues.txt
     * ("cricket: wicket, innings"). Everyday words are no sign of a subject.
     */
    private class Signs(val tag: String, val names: List<List<String>>, val points: List<List<String>>)
    private val signs: List<Signs> by lazy {
        fun clean(raw: List<List<String>>, but: List<List<String>> = emptyList()) = raw.distinct().filter { it.isNotEmpty() && it !in but && !(it.size == 1 && it[0] in PLAIN) }
        fun file(name: String) = lines(name).filter { ':' in it }.flatMap { line -> line.substringAfter(':').split(',').map { line.substringBefore(':').trim() to words(it) } }.groupBy({ it.first }, { it.second })
        val same = file("hashtags-same.txt")
        val cues = file("hashtags-cues.txt")
        (sections.flatMap { it.second } + more).distinctBy { it.name }.filter { it.name !in KINDS }.map { t ->
            val names = listOf(words(t.name)) + same[t.name].orEmpty()
            Signs(t.name, clean(names), clean(t.words + cues[t.name].orEmpty(), names))
        }
    }
    /** The words that mean a hashtag in a code pin, by hashtag: hashtags-code.txt. */
    private val inCode: Map<String, List<List<String>>> by lazy {
        lines("hashtags-code.txt").filter { ':' in it }.associate { l -> l.substringBefore(':').trim() to l.substringAfter(':').split(',').map(::words) }
    }
    /** How many hashtags each word points to. */
    private val pointing: Map<List<String>, Int> by lazy { signs.flatMap { it.points }.groupingBy { it }.eachCount() }
    private val CODE = setOf("html", "htm", "js", "mjs", "jsx", "tsx", "ts", "py")
    private val FOR_CODE = listOf("technology", "code")

    /**
     * What a piece of code says to the people who use it: its title, headings, buttons and other words on the page, the
     * sentences in its script and its comments, also in the other scripts and pages it brings along. Not its names, tags,
     * colours or addresses.
     */
    fun saidInCode(code: String, ending: String): String {
        val own = code.lastIndexOf(OWN)
        if (own >= 0) return (listOf(saidInCode(code.substring(0, own), ending)) + ownFiles(code.substring(own + OWN.length)).map { (kind, text) -> saidInCode(text, kind) }).joinToString("\n")
        val raw = code.take(MOST_READ * 2)
        val out = StringBuilder()
        fun script(t: String) {
            COMMENT.findAll(t).forEach { m -> m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.let { out.append(it).append(".\n") } }
            STRING.findAll(t).map { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty().replace(TAG, " ").replace(Regex("\\$\\{[^\\}]*\\}|\\\\."), " ") }
                .filter { s -> SENTENCE.matches(s.trim()) }.forEach { out.append(it).append(".\n") }
            JSX.findAll(t).forEach { out.append(it.groupValues[1]).append('\n') }
        }
        if (ending.lowercase() !in setOf("html", "htm")) script(raw)
        else {
            SCRIPT.findAll(raw).forEach { if (it.groupValues[1].length < MOST_READ && !it.groupValues[1].startsWith("data:")) script(it.groupValues[1]) }
            SHOWN.findAll(raw).forEach { out.append(it.groupValues[1]).append('\n') }
            out.append(raw.replace(SCRIPT, " ").replace(STYLE, " ").replace(BLOCK, "\n").replace(TAG, " ").replace(Regex("&[a-z#0-9]+;"), " "))
        }
        return out.toString()
    }
    /** The scripts and pages a pin brings along, as (what it is, its words). Not libraries: they say nothing about the pin. */
    private fun ownFiles(block: String): List<Pair<String, String>> {
        var room = MOST_READ * 2
        return block.lineSequence().mapNotNull { line ->
            val packed = line.substringAfter(' ', "")
            val path = runCatching { java.net.URLDecoder.decode(line.substringBefore(' '), "UTF-8") }.getOrDefault("").lowercase()
            val kind = when (path.substringAfterLast('.', "")) { "js", "mjs" -> "js"; "html", "htm" -> "html"; else -> null }
            if (kind == null || LIBRARY.containsMatchIn(path) || packed.length / 4 * 3 > room) return@mapNotNull null
            val text = runCatching { java.util.Base64.getDecoder().decode(packed).decodeToString() }.getOrNull() ?: return@mapNotNull null
            room -= text.length
            kind to text
        }.toList()
    }
    /** The other files of a page, in one block at its end (OwnFiles in the app, posted() in the panel). */
    private const val OWN = "\n<script type=\"application/x-folenzo-files\">\n"
    private val LIBRARY = Regex("[.-]min\\.m?js$|(?:^|/)(?:lib|libs|vendor)/")

    private val SCRIPT = Regex("(?is)<script\\b[^>]*>(.*?)</script>")
    private val STYLE = Regex("(?is)<style\\b.*?</style>")
    private val TAG = Regex("(?s)<[^>]*>")
    /** A tag that starts or ends a line of its own on the page. */
    private val BLOCK = Regex("(?i)</?(?:title|h[1-6]|p|div|li|button|br|section|header|footer|nav|tr|td|th|label|option)\\b[^>]*>")
    private val SHOWN = Regex("(?i)\\b(?:alt|title|placeholder|aria-label|content)\\s*=\\s*\"([^\"]{4,200})\"")
    private val COMMENT = Regex("(?s)/\\*(.{4,600}?)\\*/|(?m)(?:^|\\s)//([^\\n]{4,200})|(?m)^\\s*#([^\\n]{4,200})")
    private val STRING = Regex("\"([^\"\\n]{4,300})\"|'([^'\\n]{4,300})'|`([^`]{4,2000})`")
    /** Words as people write them: a capital at the start or a space inside, and nothing that belongs to code. */
    private val SENTENCE = Regex("(?s)(?=[A-Z]|\\S+\\s)[^{}=;<>_#/\\\\]*[A-Za-z]{3}[^{}=;<>_#/\\\\]*")
    private val JSX = Regex(">\\s*([A-Z][A-Za-z ,.!?']{3,120})\\s*</")

    /** The kind of post it is, where it isn't the subject: one place is kept for it, after what fits the content. */
    private val KIND = mapOf("html" to "web pages", "htm" to "web pages", "pptx" to "presentations", "ppsx" to "presentations")
    /** Words that say nothing about what a post is about: everyday words, and those of buttons and code. */
    private val PLAIN: Set<String> by lazy { lines("hashtags-plain.txt").flatMap { it.split(' ') }.toSet() }
    /** Every hashtag by its folded words, and the other words for some of them (hashtags-same.txt): "tech" is "technology". */
    private val byWords: Map<String, String> by lazy {
        val same = lines("hashtags-same.txt").flatMap { line -> line.substringAfter(':').split(',').map { words(it).joinToString(" ") to line.substringBefore(':').trim() } }.toMap()
        val by = same + all.associateBy { words(it).joinToString(" ") }
        by.mapKeys { it.key.replace(" ", "") } + by // "studynotes" is "study notes"
    }

    private val WORD = Regex("[a-z0-9]+")
    private fun words(s: String): List<String> = WORD.findAll(Text.normalize(s)).map { singular(it.value) }.toList()
    private fun singular(w: String) = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is") -> w.dropLast(1)
        else -> w
    }
    private fun count(all: List<String>, want: List<String>): Int =
        if (want.isEmpty()) 0 else (0..all.size - want.size).count { i -> want.indices.all { all[i + it] == want[it] } }
}
