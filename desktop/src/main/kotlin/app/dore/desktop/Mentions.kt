package app.dore.desktop

import app.smartconvo.engine.library.Mentions as Engine

/** Something @ or # can name: a file (by nickname or title) or, with #, a stack of files. */
data class Mentionable(val docId: String, val title: String, val nickname: String?, val stackDocIds: Set<String>? = null)

/**
 * "@" in the message box picks a file by nickname or title, and "#" picks a stack, so one question can be
 * asked of them without changing the place being asked. Same rules as the Android app.
 */
object Mentions {
    data class Typing(val mark: Char, val query: String)

    /** The @ or # word being typed just before the caret (the engine's rule, shared with Android and iOS). */
    fun typing(text: String, cursor: Int = text.length): Typing? = Engine.active(text, cursor)?.let { Typing(it.sigil, it.query) }

    /** Best matches first, ranked by the engine (nickname before title at the same level). */
    fun suggest(query: String, docs: List<Mentionable>, limit: Int = 6): List<Mentionable> {
        val byId = docs.associateBy { it.docId }
        val candidates = docs.map { Engine.Candidate(it.docId, it.nickname ?: it.title, it.title, listOfNotNull(it.nickname, it.title)) }
        return Engine.suggest(query, candidates, limit).mapNotNull { byId[it.id] }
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
