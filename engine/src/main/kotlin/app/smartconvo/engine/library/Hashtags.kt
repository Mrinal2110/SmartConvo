package app.smartconvo.engine.library

import app.smartconvo.engine.index.Text

/**
 * The one shared list of hashtags (resources/hashtags.txt), for posting and for finding. dore suggests a few for a post
 * and the person posting confirms them; nothing outside the list is made up from a file's words. Hashtags are kept
 * folded ("study notes") and shown as #StudyNotes. The cloud has the same list and rules (communities/hashtags.py).
 */
object Hashtags {
    /** A post carries at most this many. */
    const val MAX_ON_POST = 5
    const val SUGGESTED = 3

    private class Tag(val name: String, val words: List<List<String>>)

    private val sections: List<Pair<String, List<Tag>>> by lazy {
        val out = mutableListOf<Pair<String, MutableList<Tag>>>()
        Hashtags::class.java.getResource("/hashtags.txt")!!.readText().lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            if (line.startsWith("[")) out += line.trim('[', ']') to mutableListOf()
            else {
                val name = line.substringBefore(':').trim()
                out.last().second += Tag(name, (listOf(name) + line.substringAfter(':').split(',')).map(::words).distinct())
            }
        }
        out
    }

    /** The list by group, in the order it is shown. */
    val groups: List<Pair<String, List<String>>> by lazy { sections.map { (group, tags) -> group to tags.map { it.name } } }
    val all: List<String> by lazy { groups.flatMap { it.second } }

    /**
     * Up to [limit] hashtags that fit a post, best first. A word in the file's name or the description counts most; a word
     * in the file itself counts once it comes up three times. [extension] ("html", "py") speaks for itself.
     */
    fun suggest(name: String, description: String, text: String = "", extension: String = "", limit: Int = SUGGESTED): List<String> {
        val head = words("$name . $description")
        val body = words(text)
        val byType = when (extension.lowercase()) { "html", "htm" -> setOf("web pages"); "py" -> setOf("python", "code"); else -> emptySet() }
        return sections.flatMap { it.second }.map { t ->
            val inBody = t.words.sumOf { count(body, it) }
            t.name to 3 * t.words.count { count(head, it) > 0 } + (if (inBody >= 8) 2 else if (inBody >= 3) 1 else 0) + (if (t.name in byType) 4 else 0)
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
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
