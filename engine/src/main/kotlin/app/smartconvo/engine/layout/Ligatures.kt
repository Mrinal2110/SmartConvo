package app.smartconvo.engine.layout

import java.util.zip.GZIPInputStream

/**
 * Puts back letters a PDF font drew as one ligature glyph without a character code. Word's print-to-PDF
 * fonts often do this for "ti": "Participate" arrives as "Par" + gap + "cipate". Two words separated by a
 * gap of about one ligature width, with no space character between them in a line that does use space
 * characters, are joined when one of the usual ligatures makes a dictionary word.
 */
object Ligatures {
    private val CANDIDATES = listOf("ti", "fi", "ff", "fl", "ft", "tt", "ffi", "ffl", "")

    private val words: Set<String> by lazy {
        val stream = Ligatures::class.java.getResourceAsStream("/app/smartconvo/engine/ligature-words.txt.gz") ?: return@lazy emptySet()
        GZIPInputStream(stream).bufferedReader().useLines { it.toHashSet() }
    }

    /** Ligature characters written as their own code points (U+FB00–FB06) become plain letters. */
    fun plain(s: String): String {
        if (s.none { it in 'ﬀ'..'ﬆ' }) return s
        return s.replace("ﬀ", "ff").replace("ﬁ", "fi").replace("ﬂ", "fl")
            .replace("ﬃ", "ffi").replace("ﬄ", "ffl").replace("ﬅ", "st").replace("ﬆ", "st")
    }

    fun repair(line: List<Word>, explicitSpaces: Boolean): List<Word> {
        if (!explicitSpaces || line.size < 2) return line
        val out = mutableListOf<Word>()
        for (w in line) {
            val prev = out.lastOrNull()
            val joined = if (prev != null && w.gapOnly && w.font == prev.font) join(prev, w) else null
            if (joined != null) out[out.size - 1] = joined else out += w
        }
        return out
    }

    private fun join(a: Word, b: Word): Word? {
        val gap = b.x0 - a.x1
        if (gap < 0.2f * a.size || gap > 0.9f * a.size) return null
        val left = a.text.takeLastWhile { it.isLetter() }
        val right = b.text.takeWhile { it.isLetter() }
        if (left.isEmpty() || right.isEmpty() || left.length + right.length < 3) return null
        val fill = CANDIDATES.firstOrNull { lig -> lig.isNotEmpty() && (left + lig + right).lowercase() in words } ?: return null
        return a.copy(text = a.text + fill + b.text, x1 = b.x1)
    }
}
