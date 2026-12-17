package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord

/**
 * The last step before an answer is shown or spoken: documents bring their own clutter (invisible
 * characters, "|" separators, bullet and sub-bullet markers, stray brackets, page furniture), and none of
 * it belongs in a reply. Digits, IDs, amounts, emails, links, currency and units are never changed: only
 * characters around them. A list the engine itself lays out ("\n• item") keeps its line markers.
 */
object AnswerPolish {
    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u2060-\\u2064\\uFEFF\\u00AD]")
    private val PRIVATE_USE = Regex("[\\uE000-\\uF8FF]")
    private val LIGATURES = mapOf("ﬁ" to "fi", "ﬂ" to "fl", "ﬀ" to "ff", "ﬃ" to "ffi", "ﬄ" to "ffl")
    private val PIPE = Regex("\\s*[|¦]\\s*")
    private val MID_BULLET = Regex("(?<=\\S)\\s*[•●▪■◦➢➤►▶]\\s*")
    private val LEAD_BULLET = Regex("^[•●▪■◦➢➤►▶]\\s*")
    private val SUB_BULLET = Regex("(?<=[\\p{L}\\p{N}:;,.)])\\s+o\\s+(?=[A-Z0-9(])")
    private val EMPTY_BRACKETS = Regex("[\\[(]\\s*[\\])]")
    private val PAGE = Regex("(?i)\\s*\\bpage \\d{1,4} of \\d{1,4}\\b\\s*$")
    private val SPACE_BEFORE = Regex("\\s+([,.;:!?])(?=\\s|$)")
    private val REPEAT = Regex("([,;:])\\s*\\1+")
    private val ODD_ENDS = Regex("[,;:]\\s*([.!?])$|([.!?])[,;:]$")
    private val DOTS = Regex("…\\.+|\\.{4,}")
    private val MULTI = Regex("[ \\t]{2,}")

    fun record(a: AnswerRecord): AnswerRecord {
        val d = text(a.display)
        val s = text(a.speech)
        return if (d == a.display && s == a.speech) a else a.copy(display = d, speech = s)
    }

    /** A typed or spoken question: invisible and private-use characters only. */
    fun question(s: String): String = PRIVATE_USE.replace(INVISIBLE.replace(s, ""), "").replace('\u00a0', ' ')

    private val RULE_LINE = Regex("^[\\s|:+=_-]*[-=_]{3,}[\\s|:+=_-]*$")
    private val RULE = Regex("(?<![\\w])[-=_]{3,}(?![\\w])")

    fun text(s: String): String {
        if (s.isEmpty()) return s
        var t = INVISIBLE.replace(s, "")
        t = PRIVATE_USE.replace(t, "")
        for ((k, v) in LIGATURES) t = t.replace(k, v)
        t = t.replace(' ', ' ')
        // Table rules ("|------|---|") carry no meaning: drop those lines and any rule left inside a line.
        return t.lines().filterNot { RULE_LINE.matches(it) }.joinToString("\n") { line(RULE.replace(it, " ")) }.trim()
    }

    private fun line(l0: String): String {
        val listItem = l0.trimStart().startsWith("• ")
        var l = if (listItem) l0.trimStart().removePrefix("• ") else LEAD_BULLET.replace(l0.trimStart(), "")
        l = PIPE.replace(l, ", ")
        l = MID_BULLET.replace(l, "; ")
        l = SUB_BULLET.replace(l, ", ")
        l = EMPTY_BRACKETS.replace(l, " ")
        l = squareBrackets(l)
        l = PAGE.replace(l, "")
        l = MULTI.replace(l, " ")
        l = SPACE_BEFORE.replace(l, "$1")
        l = REPEAT.replace(l, "$1")
        l = l.replace(":;", ":").replace(";:", ":").replace(", ,", ",").replace(":,", ":").replace(";,", ";")
        l = DOTS.replace(l, "…")
        l = ODD_ENDS.replace(l) { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
        l = l.trim().trimStart(',', ';', ':', ' ').trim()
        return if (listItem) "• $l" else l
    }

    /** Square brackets without a partner ("Present]", "[Aug 2023") are dropped; matched pairs stay. */
    private fun squareBrackets(l: String): String {
        if ('[' !in l && ']' !in l) return l
        val drop = mutableSetOf<Int>()
        val open = ArrayDeque<Int>()
        for ((i, c) in l.withIndex()) when (c) {
            '[' -> open.addLast(i)
            ']' -> if (open.isEmpty()) drop += i else open.removeLast()
        }
        drop += open
        if (drop.isEmpty()) return l
        return l.filterIndexed { i, _ -> i !in drop }
    }
}
