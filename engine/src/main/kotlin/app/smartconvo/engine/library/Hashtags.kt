package app.smartconvo.engine.library

import app.smartconvo.engine.index.Text

/**
 * The one shared list of hashtags, for posting and for finding: a short part that is always shown (resources/hashtags.txt),
 * and a longer one to search when posting (hashtags-more.txt). hashtags-dark.txt is switched off ([DARK]). dore suggests a few for a post
 * and the person posting takes some out or types their own. [pick] adds the words its content keeps coming back to. Hashtags are kept
 * folded ("study notes") and shown as #StudyNotes. The cloud has the same list and rules (communities/hashtags.py).
 */
object Hashtags {
    /** A post carries at most this many: room for what dore picked and plenty of the person's own. */
    const val MAX_ON_POST = 30
    /** The most dore picks for a post (Mrinal, 23 Dec). The person keeps them, takes some out, or adds their own. */
    const val PICKED = 8
    const val SUGGESTED = 3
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
                out.last().second += Tag(name, (listOf(name) + line.substringAfter(':').split(',')).map(::words).distinct())
            }
        }
        out
    }

    private val more: List<Tag> by lazy {
        val out = mutableListOf<Tag>()
        var group = ""
        (lines("hashtags-more.txt") + if (DARK) lines("hashtags-dark.txt") else emptyList()).forEach { line ->
            if (line.startsWith("[")) group = line.trim('[', ']')
            else line.split(',').map { it.trim() }.forEach { out += Tag(it, listOf(words(it)), BROADER[group]) }
        }
        out
    }
    /** Groups of the longer list whose hashtags all belong under one of the short list. The other groups are too mixed. */
    private val BROADER = mapOf(
        "Art and drawing" to "art", "Science" to "science", "Maths" to "maths", "Languages" to "languages", "Business and work" to "business",
        "Money" to "money", "Health and wellbeing" to "health", "Food" to "recipes", "Sports and games" to "sports",
    )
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
        sections.flatMap { it.second }.forEach { t ->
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
        main(spaced).takeIf { it in listed }?.let { return it }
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
     * Up to [PICKED] hashtags for a post being written, the same in the app and in the admin panel (hashtags.for_new in the cloud;
     * both are checked with testdata/hashtags-examples.txt). The content leads: the list's hashtags that fit [text], then the words
     * it keeps coming back to; then what the title and description add. [text] of a code pin is [sayings].
     * [endings]: its files' endings ("html", "py"), the one that opens first in front.
     * One that isn't [offered] (an admin hid it) is passed over and the next one takes its place.
     */
    fun pick(title: String, description: String, text: String, endings: List<String>, offered: (String) -> Boolean = { true }): List<String> {
        val out = LinkedHashSet<String>()
        val inside = HashSet<String>()
        fun add(raw: String) {
            if (out.size == PICKED) return
            val t = typed(raw)?.takeIf { offered(it) && it !in out } ?: return
            // A word already inside a hashtag ("pitch" beside #PitchDecks) adds nothing.
            if (t !in listed && words(raw).any { it in inside }) return
            out += t
            inside += words(t)
        }
        fun fits(name: String, about: String) = suggest(name, about, text, limit = Int.MAX_VALUE).filter(offered).take(PICKED).forEach(::add)
        val first = endings.firstOrNull()?.lowercase().orEmpty()
        if (first in CODE) CODE_PIN.forEach(::add)
        if (first == "py") add("python")
        val telling = telling(text)
        fits("", "")
        telling.take(4).forEach(::add)
        fits(title, description)
        telling.drop(4).forEach(::add)
        WORD.findAll(Text.normalize("$title $description")).map { it.value }.distinct().filter(::saysSomething).take(OWN_WORDS).forEach(::add)
        endings.forEach { KINDS[it.lowercase()]?.let(::add) }
        return out.toList()
    }
    private const val OWN_WORDS = 3
    /** Every code pin starts with these (Master, 23 Dec). */
    private val CODE_PIN = listOf("technology", "code")
    private val CODE = setOf("html", "htm", "py", "js", "css")

    /** The words a text keeps coming back to, the most used first: twice in a short one, more often in a long one. */
    private fun telling(text: String): List<String> {
        val all = WORD.findAll(Text.normalize(text.replace(LINK, " "))).map { it.value }.toList()
        val n = HashMap<String, Int>()
        val seen = HashMap<String, String>()
        all.filter(::saysSomething).forEach { w -> val s = singular(w); n[s] = (n[s] ?: 0) + 1; seen.putIfAbsent(s, w) }
        val least = if (all.size < 400) 2 else maxOf(3, all.size / 1000)
        return n.entries.filter { it.value >= least }.sortedWith(compareBy({ -it.value }, { it.key })).map { seen.getValue(it.key) }
    }
    private fun saysSomething(w: String) = singular(w).let { s -> s.length >= 4 && w.none(Char::isDigit) && w !in plain && s !in plain }
    /** Words that say nothing about what a post is about. */
    private val plain: Set<String> by lazy { lines("hashtags-plain.txt").flatMap { it.split(' ') }.toSet() }

    /**
     * What a piece of code says to people, as the cloud reads it (rules.code_text): the words its page shows, its comments, and the
     * sentences in its strings. Names of variables, tags, addresses and settings are left out.
     */
    fun sayings(code: String, ending: String): String {
        val page = ending.lowercase() in setOf("html", "htm")
        var source = code.take(CODE_SIZE)
        val out = mutableListOf<String>()
        if (page) {
            out += plainText(source.replace(SILENT, " ").replace(TAG, "\n"))
            source = SCRIPT.findAll(source).joinToString("\n") { it.groupValues[1] }
        }
        for (m in SAID.findAll(source)) {
            val said = m.value.replace(NOT_WORDS, " ").trim { it in "/*#\"'`<> \t\n" }
            // A string without a capital, a space or a mark is a setting ("click", "div.card"), not something said.
            if (m.value[0] in "\"'`" && !SENTENCE.containsMatchIn(said) || SETTING.containsMatchIn(said)) continue
            out += said
        }
        return out.filter { it.isNotBlank() }.joinToString("\n\n")
    }
    private const val CODE_SIZE = 300_000
    private fun plainText(s: String) = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        .replace(Regex("&#?\\w{1,10};"), " ")
    private val SILENT = Regex("(?is)<!--.*?-->|<(script|style|template|noscript|svg)\\b[^>]*>.*?</\\1[^>]*>")
    private val TAG = Regex("<[^>]*>")
    private val SCRIPT = Regex("(?is)<script\\b(?![^>]{0,300}\\bapplication/)[^>]{0,1000}>(.*?)</script")
    private val SAID = Regex("(?s)//[^\\n]{0,400}|/\\*.{0,2000}?\\*/|#[ \\t][^\\n]{0,400}|\"\"\".{0,2000}?\"\"\"|\"(?:[^\"\\\\\\n]|\\\\.){0,400}\"|'(?:[^'\\\\\\n]|\\\\.){0,400}'|`[^`]{0,2000}`|(?<=>)[^<>{}\\n;]{2,400}(?=<)")
    private val NOT_WORDS = Regex("<[^>]{0,300}>|\\$\\{[^}]{0,200}\\}|https?:\\S+")
    private val SENTENCE = Regex("[A-Za-z]{2,}[ ,.!?]+[A-Za-z]{2,}|^[A-Z][a-z]{2,}$")
    private val SETTING = Regex("[{};=]|rgba?\\(|\\dpx")

    /** What is true of any file with this ending. It only fills up what is left. A document's ending says nothing about it. */
    private val KINDS = mapOf(
        "html" to "web pages", "htm" to "web pages", "jpg" to "pictures", "jpeg" to "pictures", "png" to "pictures", "webp" to "pictures", "gif" to "pictures",
        "json" to "data", "csv" to "data", "xlsx" to "spreadsheets", "pptx" to "presentations", "ppsx" to "presentations",
    )

    private val listed: Set<String> by lazy { all.toSet() }
    /** Every hashtag of the list by its letters alone, however it is spaced, and by the words that mean it (hashtags-same.txt). */
    private val byLetters: Map<String, String> by lazy {
        lines("hashtags-same.txt").flatMap { line -> line.substringAfter(':').split(',').map { words(it).joinToString("") to line.substringBefore(':').trim() } }.toMap() +
            all.associateBy { words(it).joinToString("") }
    }
    /** The hashtag a word stands for: "tech" is "technology", "studynotes" is "study notes". Any other stays as it is. */
    fun main(tag: String): String = byLetters[words(tag).joinToString("")] ?: byLetters[words(tag.filterNot { it.isWhitespace() }).joinToString("")] ?: tag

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
