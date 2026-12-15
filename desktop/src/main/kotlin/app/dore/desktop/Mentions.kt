package app.dore.desktop

/** Something @ or # can name: a file (by nickname or title) or, with #, a stack of files. */
data class Mentionable(val docId: String, val title: String, val nickname: String?, val stackDocIds: Set<String>? = null)

/**
 * "@" in the message box picks a file by nickname or title, and "#" picks a stack, so one question can be
 * asked of them without changing the place being asked. Same rules as the Android app.
 */
object Mentions {
    data class Typing(val mark: Char, val query: String)

    /** The @ or # word being typed at the end of [text], or null when the caret isn't in one. */
    fun typing(text: String): Typing? {
        val at = text.indexOfLast { it == '@' || it == '#' }
        if (at < 0 || (at > 0 && !text[at - 1].isWhitespace())) return null
        val tail = text.substring(at + 1)
        return Typing(text[at], tail).takeIf { '\n' !in tail && tail.length <= 40 && !tail.endsWith("  ") }
    }

    /** Files whose nickname or title starts with (then contains) [query], best first. */
    fun suggest(query: String, docs: List<Mentionable>, limit: Int = 6): List<Mentionable> {
        val q = norm(query)
        fun keys(d: Mentionable) = listOfNotNull(d.nickname, d.title).map(::norm)
        val starts = docs.filter { d -> keys(d).any { it.startsWith(q) || it.split(' ').any { w -> w.startsWith(q) } } }
        val contains = docs.filter { d -> d !in starts && keys(d).any { q in it } }
        return (starts + contains).take(limit)
    }

    /** Replaces the mention being typed with the chosen handle and a space. */
    fun complete(text: String, chosen: Mentionable): String {
        val at = text.indexOfLast { it == '@' || it == '#' }
        return text.substring(0, at) + text[at] + handle(chosen) + " "
    }

    /** How a file is written after @: its nickname, else its title, with spaces kept out. */
    fun handle(d: Mentionable): String = (d.nickname?.takeIf { it.isNotBlank() } ?: d.title).trim().replace(Regex("\\s+"), "_")

    data class Resolved(val question: String, val docIds: Set<String>)

    /** Finds the files named with @ in a sent message. The question keeps its words, without the @ handles. */
    fun resolve(text: String, docs: List<Mentionable>): Resolved {
        val ids = linkedSetOf<String>()
        // Longest handles first, so "@pay_slip_2024" wins over "@pay".
        fun handles(list: List<Mentionable>) =
            list.flatMap { d -> listOfNotNull(d.nickname, d.title).map { norm(it).replace(' ', '_') to d } }.sortedByDescending { it.first.length }
        val files = handles(docs.filter { it.stackDocIds == null })
        val stacks = handles(docs.filter { it.stackDocIds != null })
        var rest = text
        // The handle stops at spaces and at trailing punctuation, so "@lease?" keeps its question mark.
        Regex("(^|\\s)([@#])([^\\s@#]*[^\\s@#.,?!:;])").findAll(text).forEach { m ->
            val word = norm(m.groupValues[3]).replace(' ', '_')
            val pool = if (m.groupValues[2] == "#") stacks else files
            val hit = pool.firstOrNull { (h, _) -> h == word } ?: pool.firstOrNull { (h, _) -> h.startsWith(word) && word.length >= 3 }
            if (hit != null) {
                ids += hit.second.stackDocIds ?: setOf(hit.second.docId)
                rest = rest.replace(m.groupValues[2] + m.groupValues[3], " ")
            }
        }
        return Resolved(rest.replace(Regex("\\s+"), " ").trim(), ids)
    }

    private fun norm(s: String) = s.lowercase().replace('_', ' ').replace(Regex("\\s+"), " ").trim()
}
