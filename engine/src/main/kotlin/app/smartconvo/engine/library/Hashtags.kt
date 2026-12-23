package app.smartconvo.engine.library

import app.smartconvo.engine.index.Text

/**
 * The one shared list of hashtags, for posting and for finding: a short part that is always shown (resources/hashtags.txt),
 * and a longer one to search when posting (hashtags-more.txt). hashtags-dark.txt is switched off ([DARK]). dore suggests a few for a post
 * and the person posting takes some out or types their own. When the list has too few, [pick] adds telling words of its name and description. Hashtags are kept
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
        byWords[words(spaced).joinToString(" ")]?.let { return it }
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
     * Up to [PICKED] hashtags for a post, best first: the list's that fit it, then the telling words of its name and description,
     * then what its kind of file is. Fewer when fewer fit: one that fits any file (#Sharing) connects nothing.
     * [endings]: its files' endings ("html", "py"), the one that opens first in front.
     * One that isn't [offered] (an admin hid it) is passed over and the next one takes its place.
     */
    fun pick(name: String, description: String, text: String, endings: List<String>, offered: (String) -> Boolean = { true }): List<String> {
        val out = LinkedHashSet<String>()
        val seen = HashSet<String>()
        fun add(raw: String) { if (out.size < PICKED) typed(raw)?.takeIf(offered)?.let { t -> if (seen.add(words(t).joinToString(" "))) out += t } }
        suggest(name, description, text, endings.firstOrNull().orEmpty(), PICKED).forEach(::add)
        // A word already inside a hashtag ("pitch" beside #PitchDecks) adds nothing.
        val inside = out.flatMap { words(it) }.toSet()
        WORD.findAll(Text.normalize("$name $description")).map { it.value }.filter { it.length >= 4 && it !in PLAIN && !it.any(Char::isDigit) && singular(it) !in inside }
            .take(OWN_WORDS).forEach(::add)
        endings.forEach { KINDS[it.lowercase()].orEmpty().forEach(::add) }
        return out.toList()
    }
    private const val OWN_WORDS = 3

    /** What is true of any file with this ending. A document's ending says nothing about it. */
    private val KINDS = mapOf(
        "py" to listOf("python", "code"), "html" to listOf("web pages"), "htm" to listOf("web pages"), "css" to listOf("web pages"), "js" to listOf("code"),
        "jpg" to listOf("pictures"), "jpeg" to listOf("pictures"), "png" to listOf("pictures"), "webp" to listOf("pictures"), "gif" to listOf("pictures"),
        "json" to listOf("data"), "csv" to listOf("data"), "xlsx" to listOf("spreadsheets"), "pptx" to listOf("presentations"),
    )
    /** Words that say nothing about what a file is about. */
    private val PLAIN = """about above after again against almost along already also although always among another anything around asked
        away back because been before began behind being below best better between both came cannot come comes could does doing done down
        during each either else enough even ever every everything file files find first found from full gave getting give given goes
        going gone good great have having here hers himself however into itself just keep kept knew know known large last later least left less
        like little long look looked made make makes making many maybe mean might more most much must myself name near need needs never
        next nothing often once only onto open opened other others ourselves over page pages part people perhaps please quite rather really
        right said same says section should show shows since small some someone something sometimes soon still such sure take taken takes
        tell than that their theirs them themselves then there these they thing things think this those though thought through time times
        together told took toward tried turn turned under until upon used using very want wanted wants well went were what whatever when where
        whether which while whole whom whose will with within without work would write year years your yours yourself untitled document
        download final copy draft scan image picture chapter figure table
        screenshot photo unit index main test early late report slide deck first second third three four five six seven eight nine""".split(Regex("\\s+")).toSet()
    private val byWords: Map<String, String> by lazy { all.associateBy { words(it).joinToString(" ") } }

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
