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
     * Up to [PICKED] hashtags for a post, best first. What is in it leads (Mrinal, 23 Dec): the list's that its [text] is about,
     * then the words it keeps coming back to. Its [name] and [description] have a few places at the end, then its kind of file.
     * Code always gets [FOR_CODE]. Fewer when fewer fit: one that fits any file (#Sharing) connects nothing.
     * [endings]: its files' endings ("html", "py"), the one that opens first in front. For code, [text] is [saidInCode].
     * One that isn't [offered] (an admin hid it) is passed over and the next one takes its place.
     */
    fun pick(title: String, description: String, text: String, endings: List<String>, offered: (String) -> Boolean = { true }): List<String> {
        val out = LinkedHashSet<String>()
        val seen = HashSet<String>()
        fun add(raw: String) { if (out.size < PICKED) typed(raw)?.takeIf(offered)?.let { t -> if (seen.add(words(t).joinToString(" "))) out += t } }
        fun fresh(raw: String): Boolean { val inside = out.flatMap { words(it) }.toSet(); return words(raw).none { it in inside } } // "pitch" beside #PitchDecks adds nothing
        if (endings.any { it.lowercase() in CODE }) FOR_CODE.forEach(::add)
        val head = suggest(name, description, "", endings.firstOrNull().orEmpty(), PICKED)
        val own = WORD.findAll(Text.normalize("$name $description")).map { it.value }.filter { it.length >= 4 && it !in PLAIN && !it.any(Char::isDigit) }.toList()
        val told = telling(text)
        suggest("", "", text, "", FROM_LIST).forEach(::add)
        val places = PICKED - minOf(FROM_HEAD, (head + own).distinct().size)
        for (t in told.often) if (out.size < places && fresh(t)) add(t)
        head.forEach(::add)
        own.filter(::fresh).take(OWN_WORDS).forEach { if (fresh(it)) add(it) }
        for (t in told.often) if (fresh(t)) add(t)
        for (t in told.once) if (out.size < ENOUGH && fresh(t)) add(t)
        endings.forEach { KINDS[it.lowercase()].orEmpty().forEach(::add) }
        return out.toList()
    }
    private const val FROM_LIST = 3
    private const val FROM_HEAD = 2
    /** Words said only once fill up to this many. */
    private const val ENOUGH = 5
    private val CODE = setOf("html", "htm", "js", "mjs", "jsx", "tsx", "ts", "py")
    private val FOR_CODE = listOf("technology", "code")

    /** [often]: the words and pairs of words a text keeps using, most used first. [once]: the others that say something. */
    private class Told(val often: List<String>, val once: List<String>)

    private fun telling(text: String): Told {
        // Words on two sides of a full stop don't belong together: "" keeps them apart.
        val said = text.take(MOST_READ).replace(LINK, " ").split(APART).flatMap { part -> WORD.findAll(Text.normalize(part)).map { it.value } + "" }
        fun tells(w: String) = w.length in 4..18 && w !in PLAIN && singular(w) !in PLAIN && w !in SMALL && w.none(Char::isDigit)
        val count = LinkedHashMap<String, Int>()
        val spelled = HashMap<String, HashMap<String, Int>>() // the way it is written most: "stories" or "story"
        val pairs = LinkedHashMap<String, Int>()
        said.forEachIndexed { i, w ->
            if (!tells(w)) return@forEachIndexed
            val k = singular(w)
            count.merge(k, 1, Int::plus); spelled.getOrPut(k) { HashMap() }.merge(w, 1, Int::plus)
            val next = said.getOrNull(i + 1)
            if (next != null && next != w && tells(next) && w.length + next.length < 24) pairs.merge("$w $next", 1, Int::plus)
        }
        fun word(k: String) = spelled.getValue(k).maxBy { it.value }.key
        // A word has to come up more often in a long text, so a passing one doesn't count.
        val least = when { said.size < 400 -> 2; said.size < 3_000 -> 3; else -> 5 }
        val together = pairs.filter { (p, n) -> n >= least && p.split(' ').all { n * 2 >= count.getValue(singular(it)) } }
        val inPairs = together.keys.flatMap { it.split(' ') }.map(::singular).toSet()
        val often = (together.toList() + count.filter { (k, n) -> n >= least && k !in inPairs }.map { word(it.key) to it.value }).sortedByDescending { it.second }.map { it.first }
        return Told(often.take(PICKED * 2), if (said.size < 400) count.filter { it.value < least && it.key.length > 4 }.keys.map(::word) else emptyList())
    }
    private val APART = Regex("[.!?;:,|()\\[\\]\\n\"]+")
    private const val MOST_READ = 200_000

    /**
     * What a piece of code says to the people who use it: its title, headings, buttons and other words on the page, the
     * sentences in its script and its comments. Not its names, tags, colours or addresses.
     */
    fun saidInCode(code: String, ending: String): String {
        val raw = code.take(MOST_READ * 2)
        val out = StringBuilder()
        fun script(t: String) {
            COMMENT.findAll(t).forEach { m -> m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.let { out.append(it).append(" . ") } }
            STRING.findAll(t).map { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty().replace(TAG, " ").replace(Regex("\\$\\{[^\\}]*\\}|\\\\."), " ") }
                .filter { s -> SENTENCE.matches(s.trim()) }.forEach { out.append(it).append(" . ") }
            JSX.findAll(t).forEach { out.append(it.groupValues[1]).append(" . ") }
        }
        if (ending.lowercase() !in setOf("html", "htm")) script(raw)
        else {
            SCRIPT.findAll(raw).forEach { if (it.groupValues[1].length < MOST_READ && !it.groupValues[1].startsWith("data:")) script(it.groupValues[1]) }
            SHOWN.findAll(raw).forEach { out.append(it.groupValues[1]).append(" . ") }
            out.append(raw.replace(SCRIPT, " ").replace(STYLE, " ").replace(TAG, " ").replace(Regex("&[a-z#0-9]+;"), " "))
        }
        return out.toString()
    }
    private val SCRIPT = Regex("(?is)<script\\b[^>]*>(.*?)</script>")
    private val STYLE = Regex("(?is)<style\\b.*?</style>")
    private val TAG = Regex("(?s)<[^>]*>")
    private val SHOWN = Regex("(?i)\\b(?:alt|title|placeholder|aria-label|content)\\s*=\\s*\"([^\"]{4,200})\"")
    private val COMMENT = Regex("(?s)/\\*(.{4,600}?)\\*/|(?m)(?:^|\\s)//([^\\n]{4,200})|(?m)^\\s*#([^\\n]{4,200})")
    private val STRING = Regex("\"([^\"\\n]{4,300})\"|'([^'\\n]{4,300})'|`([^`]{4,2000})`")
    /** Words as people write them: a capital at the start or a space inside, and nothing that belongs to code. */
    private val SENTENCE = Regex("(?s)(?=[A-Z]|\\S+\\s)[^{}=;<>_#/\\\\]*[A-Za-z]{3}[^{}=;<>_#/\\\\]*")
    private val JSX = Regex(">\\s*([A-Z][A-Za-z ,.!?']{3,120})\\s*</")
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
    /** Every hashtag by its folded words, and the other words for some of them (hashtags-same.txt): "tech" is "technology". */
    /** The words of buttons, code and everyday talk: they come up in any file. */
    private val SMALL = """able across actually added adding address agree allow allowed always amount answer appear apply area available bold bottom browser button
        buttons cancel case center change changed changes check choose class clear click clicked close closed color colors colour column complete contains content continue
        copied correct count create created current data date dates days default delete details different display does doesn don drag drop each easy edit empty enter error
        errors especially exactly example export failed false field fields fill fixed flex follow following font form free function generated goal grid group happen hello help
        helps hide hidden high higher hold home hour hours important include included includes including info input inside instead item items itself label language layout learn less let level line lines
        link links list lists load loaded loading lower main mark message method middle minute minutes mode month more move moved moving none normal note null number numbers object often okay online
        option options order output pass past people person place play please point points possible press pressed previous product provide question random range ready reason refresh remove
        reset result results return round rows run running save saved screen script scroll search second seconds select selected send sent serif server service setting settings
        several shape share short should side simple single size smooth solid sorry sort source space special speed square stack stand stands start started state status step steps stop string strong style submit success
        support sure swipe switch system talk task text thank thanks today toggle tomorrow total touch true type types understand undefined update updated user users value values version
        view visible wait walk warning watch ways week weeks welcome width window word words working works world wrong yes yesterday yellow green blue black white orange purple pink grey gray transparent""".split(Regex("\\s+")).toSet()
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
