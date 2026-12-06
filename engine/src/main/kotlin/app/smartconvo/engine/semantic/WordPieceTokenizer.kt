package app.smartconvo.engine.semantic

import java.text.Normalizer

/**
 * BERT uncased tokenizer (BasicTokenizer + WordPiece) as used by all-MiniLM-L6-v2:
 * clean text, split CJK characters, lowercase, strip accents, split on punctuation,
 * then greedy longest-match WordPiece with "##" continuations.
 *
 * Token ids are checked against the Hugging Face `tokenizers` reference output in
 * MiniLmReferenceTest. Tokens are only used for embeddings: displayed values never
 * come from here (they always come from the original source span).
 */
class WordPieceTokenizer(vocab: List<String>, private val maxCharsPerWord: Int = 100) {
    private val ids: Map<String, Int> = HashMap<String, Int>(vocab.size * 2).apply {
        vocab.forEachIndexed { i, t -> putIfAbsent(t, i) }
    }
    val clsId = id("[CLS]")
    val sepId = id("[SEP]")
    val padId = id("[PAD]")
    val unkId = id("[UNK]")

    private fun id(t: String) = ids[t] ?: error("Vocabulary has no $t token")

    /** Ids for `[CLS] text [SEP]`, truncated so the result has at most [maxLength] ids. */
    fun encode(text: String, maxLength: Int): IntArray {
        val pieces = ArrayList<Int>()
        for (word in basicTokens(text)) {
            wordPiece(word, pieces)
            if (pieces.size >= maxLength - 2) break
        }
        val n = minOf(pieces.size, maxLength - 2)
        val out = IntArray(n + 2)
        out[0] = clsId
        for (i in 0 until n) out[i + 1] = pieces[i]
        out[n + 1] = sepId
        return out
    }

    /** A WordPiece id with the original-text range of the word it came from. */
    data class Piece(val id: Int, val start: Int, val end: Int)

    /**
     * WordPiece ids with character offsets into [text], for extractive question answering: an answer
     * between two pieces maps back to an exact range of the original text (word granularity).
     * Splits words exactly like [basicTokens].
     */
    fun piecesWithOffsets(text: String): List<Piece> {
        val out = ArrayList<Piece>()
        val word = StringBuilder()
        var wordStart = -1
        fun flush(end: Int) {
            if (word.isEmpty()) return
            val ids = ArrayList<Int>()
            wordPiece(stripAccents(word.toString().lowercase()), ids)
            for (id in ids) out += Piece(id, wordStart, end)
            word.clear(); wordStart = -1
        }
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            when {
                cp == 0 || cp == 0xFFFD || isControl(cp) -> flush(i)
                isWhitespace(cp) -> flush(i)
                isCjk(cp) || isPunctuation(cp) -> {
                    flush(i)
                    val ids = ArrayList<Int>()
                    wordPiece(stripAccents(String(Character.toChars(cp)).lowercase()), ids)
                    for (id in ids) out += Piece(id, i, i + n)
                }
                else -> { if (wordStart < 0) wordStart = i; word.appendCodePoint(cp) }
            }
            i += n
        }
        flush(text.length)
        return out
    }

    /** Readable tokens, for tests and debugging. */
    fun tokenize(text: String): List<String> {
        val inv = ids.entries.associate { (k, v) -> v to k }
        val pieces = ArrayList<Int>()
        for (word in basicTokens(text)) wordPiece(word, pieces)
        return pieces.map { inv[it] ?: "[UNK]" }
    }

    internal fun basicTokens(text: String): List<String> {
        val cleaned = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == 0 || cp == 0xFFFD || isControl(cp)) continue
            if (isWhitespace(cp)) cleaned.append(' ')
            else if (isCjk(cp)) cleaned.append(' ').appendCodePoint(cp).append(' ')
            else cleaned.appendCodePoint(cp)
        }
        val out = ArrayList<String>()
        for (raw in cleaned.split(' ')) {
            if (raw.isEmpty()) continue
            val lowered = stripAccents(raw.lowercase())
            val sb = StringBuilder()
            var j = 0
            while (j < lowered.length) {
                val cp = lowered.codePointAt(j)
                j += Character.charCount(cp)
                if (isPunctuation(cp)) {
                    if (sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
                    out += String(Character.toChars(cp))
                } else if (isWhitespace(cp)) {
                    if (sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
                } else sb.appendCodePoint(cp)
            }
            if (sb.isNotEmpty()) out += sb.toString()
        }
        return out
    }

    private fun wordPiece(word: String, out: MutableList<Int>) {
        if (word.codePointCount(0, word.length) > maxCharsPerWord) { out += unkId; return }
        val start0 = out.size
        var start = 0
        while (start < word.length) {
            var end = word.length
            var found = -1
            while (start < end) {
                val sub = (if (start > 0) "##" else "") + word.substring(start, end)
                val id = ids[sub]
                if (id != null) { found = id; break }
                end--
                // Never cut a surrogate pair in half.
                if (end > start && Character.isLowSurrogate(word[end])) end--
            }
            if (found < 0) {
                while (out.size > start0) out.removeAt(out.size - 1)
                out += unkId
                return
            }
            out += found
            start = end
        }
    }

    private fun stripAccents(s: String): String {
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        val sb = StringBuilder(nfd.length)
        var i = 0
        while (i < nfd.length) {
            val cp = nfd.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    companion object {
        fun isWhitespace(cp: Int) = cp == ' '.code || cp == '\t'.code || cp == '\n'.code || cp == '\r'.code ||
            Character.getType(cp) == Character.SPACE_SEPARATOR.toInt()

        fun isControl(cp: Int): Boolean {
            if (cp == '\t'.code || cp == '\n'.code || cp == '\r'.code) return false
            val t = Character.getType(cp)
            return t == Character.CONTROL.toInt() || t == Character.FORMAT.toInt() ||
                t == Character.PRIVATE_USE.toInt() || t == Character.SURROGATE.toInt() || t == Character.UNASSIGNED.toInt()
        }

        fun isPunctuation(cp: Int): Boolean {
            if (cp in 33..47 || cp in 58..64 || cp in 91..96 || cp in 123..126) return true
            return when (Character.getType(cp)) {
                Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
                Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
                Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
                Character.OTHER_PUNCTUATION.toInt() -> true
                else -> false
            }
        }

        fun isCjk(cp: Int) = cp in 0x4E00..0x9FFF || cp in 0x3400..0x4DBF || cp in 0x20000..0x2A6DF ||
            cp in 0x2A700..0x2B73F || cp in 0x2B740..0x2B81F || cp in 0x2B820..0x2CEAF ||
            cp in 0xF900..0xFAFF || cp in 0x2F800..0x2FA1F
    }
}
