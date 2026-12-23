package app.smartconvo.engine.library

import app.smartconvo.engine.index.Text

/**
 * The one shared list of hashtags, for posting and for finding: a short part that is always shown (resources/hashtags.txt),
 * and a longer one to search when posting (hashtags-more.txt). hashtags-dark.txt is switched off ([DARK]). dore suggests a few for a post
 * and the person posting takes some out or types their own. When the list has too few, [pick] fills up with the file's own words. Hashtags are kept
 * folded ("study notes") and shown as #StudyNotes. The cloud has the same list and rules (communities/hashtags.py).
 */
object Hashtags {
    /** A post carries at most this many: room for what dore picked and plenty of the person's own. */
    const val MAX_ON_POST = 30
    /** How many dore picks for every post (Mrinal, 23 Dec). The person keeps them, takes some out, or adds their own. */
    const val PICKED = 8
    const val SUGGESTED = 3
    /** The dark side: off until the owner decides on a light and dark feed. */
    private const val DARK = false

    private class Tag(val name: String, val words: List<List<String>>)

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
        (lines("hashtags-more.txt") + if (DARK) lines("hashtags-dark.txt") else emptyList()).filter { !it.startsWith("[") }
            .flatMap { it.split(',') }.map { it.trim() }.map { Tag(it, listOf(words(it))) }
    }
    private fun lines(file: String): List<String> =
        Hashtags::class.java.getResource("/$file")!!.readText().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    /** The short list by group, in the order it is shown. */
    val groups: List<Pair<String, List<String>>> by lazy { sections.map { (group, tags) -> group to tags.map { it.name } } }
    /** Every hashtag a post can carry: the short list, then the longer one. */
    val all: List<String> by lazy { groups.flatMap { it.second } + more.map { it.name } }

    /**
     * Up to [limit] hashtags that fit a post, best first. A word in the file's name or the description counts most; a word
     * in the file itself counts once it comes up three times. [extension] ("html", "py") speaks for itself.
     * A hashtag of the longer list has to be said in the name or description; on equal terms the short list goes first.
     */
    fun suggest(name: String, description: String, text: String = "", extension: String = "", limit: Int = SUGGESTED): List<String> {
        val head = words("$name . $description")
        val body = words(text)
        val byType = when (extension.lowercase()) { "html", "htm" -> setOf("web pages"); "py" -> setOf("python", "code"); else -> emptySet() }
        val short = sections.flatMap { it.second }.map { t ->
            val inBody = t.words.sumOf { count(body, it) }
            t.name to 3 * t.words.count { count(head, it) > 0 } + (if (inBody >= 8) 2 else if (inBody >= 3) 1 else 0) + (if (t.name in byType) 4 else 0)
        }
        val long = more.map { t -> t.name to if (count(head, t.words.first()) > 0) 3 else 0 }
        return (short + long).filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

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
     * Always [PICKED] hashtags for a post, best first: the list's that fit it, then the words its name, description and file
     * use most, then what its kind of file is. [endings]: its files' endings ("html", "py"), the one that opens first in front.
     * One that isn't [offered] (an admin hid it) is passed over and the next one takes its place.
     */
    fun pick(name: String, description: String, text: String, endings: List<String>, offered: (String) -> Boolean = { true }): List<String> {
        val out = LinkedHashSet<String>()
        val seen = HashSet<String>()
        fun add(raw: String) { if (out.size < PICKED) typed(raw)?.takeIf(offered)?.let { t -> if (seen.add(words(t).joinToString(" "))) out += t } }
        suggest(name, description, text, endings.firstOrNull().orEmpty(), PICKED - 1).forEach(::add)
        fun telling(s: String, least: Int) = WORD.findAll(Text.normalize(s)).map { it.value }.filter { it.length >= least && it !in PLAIN && !it.any(Char::isDigit) }.toList()
        // Said in the name or description, then used at least twice in the file, the most used first.
        val said = telling("$name $description", 4)
        val used = telling(text, 5).groupBy(::singular).filter { it.value.size > 1 }.entries.sortedByDescending { it.value.size }
            .map { (_, all) -> all.groupingBy { it }.eachCount().maxBy { it.value }.key }
        (said.take(4) + used).forEach { if (out.size < PICKED - 1) add(it) }
        endings.map(::kindOf).distinct().forEach { k -> KINDS.getValue(k).forEach(::add) }
        KINDS.getValue("other").forEach(::add)
        return out.toList()
    }

    private fun kindOf(ending: String) = when (ending.lowercase()) {
        "py" -> "python"; "html", "htm", "css", "js" -> "web"; "jpg", "jpeg", "png", "webp", "gif" -> "picture"
        "pdf", "docx", "doc", "txt", "md" -> "writing"; "json", "csv", "xlsx" -> "data"; else -> "other"
    }
    /** What can be said of any file of a kind. */
    private val KINDS = mapOf(
        "python" to listOf("python", "code", "mini tools", "programming", "scripts", "learning to code", "small projects", "made by me"),
        "web" to listOf("web pages", "code", "mini tools", "html", "interactive", "websites", "small projects", "made by me"),
        "picture" to listOf("pictures", "art", "creative", "gallery", "visual", "made by me", "colour", "images"),
        "writing" to listOf("reading", "writing", "documents", "notes", "ideas", "learning", "to read", "sharing"),
        "data" to listOf("data", "code", "numbers", "tables", "lists", "projects", "information", "sharing"),
        "other" to listOf("files", "sharing", "projects", "made by me", "ideas", "resources", "useful", "new"),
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
        download final copy draft scan image picture chapter figure table""".split(Regex("\\s+")).toSet()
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
