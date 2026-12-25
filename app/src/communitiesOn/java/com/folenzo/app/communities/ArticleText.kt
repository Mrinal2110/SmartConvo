package com.folenzo.app.communities

/** One part of an article: a heading, or a paragraph. */
internal data class Para(val heading: Boolean, val text: String)

/**
 * An article is plain text: paragraphs with an empty line between them, and "## " in front of a heading. Text pasted from
 * ChatGPT, WhatsApp or a document keeps its headings, and loses the signs that only a computer reads.
 */
internal object ArticleText {
    /** The most letters the cloud takes in one article (rules.py MAX_TEXT_UPDATE). */
    const val MAX = 20_000

    private val HEADING = Regex("^#{1,6}\\s+(.+?)\\s*#*$")
    private val BOLD_LINE = Regex("^(\\*\\*|__|\\*)(?!\\s)([^*]+)\\1:?$")
    private val RULE = Regex("^([-*_=]\\s*){3,}$")
    private val LISTED = Regex("^([#>*\\-•]|\\d+[.)])\\s")

    fun read(raw: String): List<Para> = raw.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n")).flatMap { block ->
        val lines = block.split('\n').map(String::trim).filter(String::isNotEmpty)
        // Lines that an email program cut at the same width belong together.
        val cut = lines.size > 2 && lines.dropLast(1).all { it.length in 50..90 && !LISTED.containsMatchIn(it) }
        (if (cut) listOf(lines.joinToString(" ")) else lines).filterNot(RULE::matches).map { line ->
            val head = HEADING.find(line)?.groupValues?.get(1)
                ?: BOLD_LINE.find(line)?.groupValues?.get(2)?.takeIf { it.length <= 90 && it.last() !in ".,;" }
            if (head != null) Para(true, plain(head)) else Para(false, plain(line.replace(Regex("^[-*]\\s+"), "• ").replace(Regex("^>\\s?"), "")))
        }
    }.filter { it.text.isNotEmpty() }

    /** The words without **bold**, *slanted*, `code` and [words](address) signs. */
    private fun plain(t: String): String = t.replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)"), "$1").replace(Regex("(\\*\\*|__)(.+?)\\1"), "$2")
        .replace(Regex("(^|[\\s(])[*_](\\S(?:.*?\\S)?)[*_](?=$|[\\s).,;:!?])"), "$1$2").replace(Regex("`([^`]+)`"), "$1").replace(Regex("\\s+"), " ").trim()

    fun write(parts: List<Para>): String = parts.joinToString("\n\n") { if (it.heading) "## ${it.text}" else it.text }

    fun words(parts: List<Para>): Int = parts.sumOf { p -> p.text.split(' ').count { it.isNotEmpty() } }
    /** Reading time, at 200 words a minute. */
    fun minutes(words: Int): Int = Math.round(words / 200f).coerceAtLeast(1)

    /** The bar of headings is for a long text with at least two of them. */
    fun hasBar(parts: List<Para>): Boolean = parts.count { it.heading } > 1 && words(parts) >= 150

    /** The first words, for the poster on Home. */
    fun lead(parts: List<Para>): String = parts.firstOrNull { !it.heading }?.text.orEmpty().let { if (it.length <= 240) it else it.take(240).substringBeforeLast(' ') + "…" }
}
