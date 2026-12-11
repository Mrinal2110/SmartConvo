package app.smartconvo.engine.index

/**
 * Bullets, numbers and tick marks at the start of a line. Symbol fonts (Wingdings, Symbol) often give
 * private-use characters for their bullets; the common ones are mapped here too.
 */
object ListMarkers {
    enum class Kind { BULLET, NUMBER, LETTER, ROMAN, TICKED, CROSSED, EMPTY_BOX }

    data class Marker(val kind: Kind, val token: String, val end: Int)

    private const val BULLETS = "•●○◦▪■◆◇❖‣⁃∙·★☆►▶▸➢➤➔→⇒◘◙✦✧»"
    private const val TICKS = "✓✔☑✅"
    private const val CROSSES = "✗✘☒❌"
    private const val BOXES = "☐□"
    // Wingdings / Symbol private-use bullets and ticks as PDFs extract them.
    private val PRIVATE_BULLETS = setOf('', '', '', '', '', '', '', '', '', '')
    private val PRIVATE_TICKS = setOf('', '')

    private val NUMBERED = Regex("^\\s*(\\(?\\d{1,3}[A-Z]?[.)](?!\\d)|\\(\\d{1,3}[A-Z]?\\))\\s+")
    private val LETTERED = Regex("^\\s*(\\(?[a-z][.)]|\\([a-z]\\))\\s+")
    private val ROMAN = Regex("^\\s*(\\(?(?:i{1,3}|iv|v|vi{1,3}|ix|x)[.)]|\\((?:i{1,3}|iv|v|vi{1,3}|ix|x)\\))\\s+", RegexOption.IGNORE_CASE)
    private val DASH = Regex("^\\s*([-–—*+])\\s+(?=\\p{L})")

    fun of(line: String): Marker? {
        val start = line.indexOfFirst { !it.isWhitespace() }
        if (start < 0) return null
        val c = line[start]
        fun sym(kind: Kind): Marker {
            var e = start + 1
            while (e < line.length && line[e].isWhitespace()) e++
            return Marker(kind, c.toString(), e)
        }
        when {
            c in BULLETS || c in PRIVATE_BULLETS || isEmojiBullet(line, start) -> return sym(Kind.BULLET)
            c in TICKS || c in PRIVATE_TICKS -> return sym(Kind.TICKED)
            c in CROSSES -> return sym(Kind.CROSSED)
            c in BOXES -> return sym(Kind.EMPTY_BOX)
        }
        ROMAN.find(line)?.let { m -> if (m.groupValues[1].trim('(', ')', '.').length <= 4 && !looksLikeWord(line, m)) return Marker(Kind.ROMAN, m.groupValues[1], m.range.last + 1) }
        LETTERED.find(line)?.let { return Marker(Kind.LETTER, it.groupValues[1], it.range.last + 1) }
        NUMBERED.find(line)?.let { return Marker(Kind.NUMBER, it.groupValues[1], it.range.last + 1) }
        DASH.find(line)?.let { return Marker(Kind.BULLET, it.groupValues[1], it.range.last + 1) }
        return null
    }

    /** "I. Introduction" is a roman numeral; "I am" is not. */
    private fun looksLikeWord(line: String, m: MatchResult): Boolean = !m.groupValues[1].any { it == '.' || it == ')' || it == '(' }

    private fun isEmojiBullet(line: String, i: Int): Boolean {
        val cp = line.codePointAt(i)
        return cp in 0x1F446..0x1F449 || cp == 0x1F539 || cp == 0x1F538 || cp == 0x1F4CC || cp == 0x1F449 || cp == 0x2705
    }

    /** The line without its marker (and the offset where the rest starts). */
    fun strip(line: String): Pair<String, Int> {
        val m = of(line) ?: return line to 0
        return line.substring(m.end) to m.end
    }

    /** True for characters that only decorate a list and must never be shown or spoken in an answer. */
    fun isDecoration(c: Char): Boolean = c in BULLETS || c in PRIVATE_BULLETS || c in PRIVATE_TICKS || c in BOXES

    /** Removes bullet symbols from answer text (numbers such as "(b)" are kept: they carry meaning). */
    fun clean(text: String): String = text.lines().joinToString("\n") { l ->
        val m = of(l)
        if (m != null && m.kind in setOf(Kind.BULLET, Kind.TICKED, Kind.CROSSED, Kind.EMPTY_BOX) && m.token.length == 1 && !m.token[0].isLetterOrDigit()) l.substring(m.end) else l
    }.filterNot { it in PRIVATE_BULLETS || it in PRIVATE_TICKS }
}
