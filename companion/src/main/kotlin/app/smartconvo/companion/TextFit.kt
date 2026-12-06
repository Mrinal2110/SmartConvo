package app.smartconvo.companion

object TextFit {
    /**
     * UTF-8 bytes of [text] cut to at most [maxBytes], on a word boundary when one is near,
     * never inside a character, with an ellipsis when something was cut.
     */
    fun utf8(text: String, maxBytes: Int): ByteArray {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        val all = clean.toByteArray(Charsets.UTF_8)
        if (all.size <= maxBytes) return all
        val ellipsis = "…".toByteArray(Charsets.UTF_8)
        val budget = maxBytes - ellipsis.size
        val sb = StringBuilder()
        var used = 0
        var i = 0
        while (i < clean.length) {
            val cp = clean.codePointAt(i)
            val n = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
            if (used + n > budget) break
            sb.appendCodePoint(cp); used += n; i += Character.charCount(cp)
        }
        var cut = sb.toString()
        val space = cut.lastIndexOf(' ')
        if (space >= cut.length * 2 / 3) cut = cut.substring(0, space)
        return (cut.trimEnd(' ', ',', ';', ':') + "…").toByteArray(Charsets.UTF_8)
    }
}
