package app.smartconvo.engine.rephrase

import java.text.Normalizer
import java.util.regex.Pattern

/**
 * Byte-level BPE tokenizer for the small chat models the rephraser can run (SmolLM2, Qwen2.5).
 * Text is cut into pieces by the model's split rule, each piece's UTF-8 bytes are written as
 * printable stand-in characters, and adjacent symbols are merged by rank from merges.txt.
 * Checked on CI against the Hugging Face tokenizer (identical ids).
 */
class ByteBpeTokenizer(
    private val vocab: Map<String, Int>,
    merges: List<String>,
    private val style: Style,
    /** Control tokens such as <|im_start|>; matched as whole strings before any splitting. */
    specials: Collection<String>,
) {
    enum class Style { SMOLLM2, QWEN2 }

    private val ranks: Map<Pair<String, String>, Int> = buildMap {
        var rank = 0
        for (line in merges) {
            if (line.isBlank() || line.startsWith("#version")) continue
            val sp = line.indexOf(' ')
            if (sp <= 0) continue
            put(line.substring(0, sp) to line.substring(sp + 1), rank++)
        }
    }
    private val idToToken: Array<String?> = arrayOfNulls<String>((vocab.values.maxOrNull() ?: -1) + 1).also { a -> vocab.forEach { (t, i) -> a[i] = t } }
    private val specialIds: Map<String, Int> = specials.associateWith { vocab[it] ?: error("Unknown control token $it") }
    private val specialSplit: Pattern? = specials.takeIf { it.isNotEmpty() }
        ?.sortedByDescending { it.length }?.joinToString("|") { Pattern.quote(it) }?.let { Pattern.compile(it) }
    private val cache = HashMap<String, IntArray>()

    fun id(token: String): Int = vocab[token] ?: specialIds[token] ?: error("Unknown token $token")

    fun encode(text: String): IntArray {
        val out = ArrayList<Int>()
        var pos = 0
        val m = specialSplit?.matcher(text)
        while (m != null && m.find()) {
            encodeOrdinary(text.substring(pos, m.start()), out)
            out += specialIds.getValue(m.group())
            pos = m.end()
        }
        encodeOrdinary(text.substring(pos), out)
        return out.toIntArray()
    }

    /** Joins the byte stand-ins of the ids and reads them back as UTF-8; control tokens are dropped. */
    fun decode(ids: IntArray): String {
        val bytes = java.io.ByteArrayOutputStream()
        for (id in ids) {
            val tok = idToToken.getOrNull(id) ?: continue
            if (tok in specialIds) continue
            for (ch in tok) bytes.write(CHAR_TO_BYTE[ch] ?: continue)
        }
        return bytes.toString(Charsets.UTF_8)
    }

    private fun encodeOrdinary(text: String, out: MutableList<Int>) {
        if (text.isEmpty()) return
        val src = if (style == Style.QWEN2) Normalizer.normalize(text, Normalizer.Form.NFC) else text
        for (piece in pieces(src)) {
            val ids = cache.getOrPut(piece) { bpe(piece) }
            for (i in ids) out += i
        }
    }

    /** The model's pre-tokenizer: where a merge may never cross. */
    private fun pieces(text: String): List<String> {
        val parts = ArrayList<String>()
        when (style) {
            // SmolLM2: every digit is its own piece first, then the GPT-2 split on the rest.
            Style.SMOLLM2 -> {
                var start = 0
                for (i in text.indices) if (text[i].isDigitChar()) {
                    if (start < i) splitInto(GPT2_SPLIT, text.substring(start, i), parts)
                    parts += text.substring(i, i + 1); start = i + 1
                }
                if (start < text.length) splitInto(GPT2_SPLIT, text.substring(start), parts)
            }
            Style.QWEN2 -> splitInto(QWEN2_SPLIT, text, parts)
        }
        return parts
    }

    private fun Char.isDigitChar() = Character.getType(this) == Character.DECIMAL_DIGIT_NUMBER.toInt()

    private fun splitInto(p: Pattern, text: String, parts: MutableList<String>) {
        val m = p.matcher(text)
        while (m.find()) if (m.end() > m.start()) parts += m.group()
    }

    private fun bpe(piece: String): IntArray {
        var symbols: MutableList<String> = piece.toByteArray(Charsets.UTF_8).map { BYTE_TO_CHAR[it.toInt() and 0xFF].toString() }.toMutableList()
        while (symbols.size > 1) {
            var best = -1; var bestRank = Int.MAX_VALUE
            for (i in 0 until symbols.size - 1) {
                val r = ranks[symbols[i] to symbols[i + 1]] ?: continue
                if (r < bestRank) { bestRank = r; best = i }
            }
            if (best < 0) break
            val a = symbols[best]; val b = symbols[best + 1]
            val merged = ArrayList<String>(symbols.size)
            var i = 0
            while (i < symbols.size) {
                if (i < symbols.size - 1 && symbols[i] == a && symbols[i + 1] == b) { merged += a + b; i += 2 } else { merged += symbols[i]; i++ }
            }
            symbols = merged
        }
        return IntArray(symbols.size) { vocab[symbols[it]] ?: error("Token not in vocabulary: ${symbols[it]}") }
    }

    companion object {
        private const val FLAGS = Pattern.UNICODE_CHARACTER_CLASS
        private val GPT2_SPLIT: Pattern = Pattern.compile(
            "'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+", FLAGS,
        )
        private val QWEN2_SPLIT: Pattern = Pattern.compile(
            "(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}| ?[^\\s\\p{L}\\p{N}]+[\\r\\n]*|\\s*[\\r\\n]+|\\s+(?!\\S)|\\s+", FLAGS,
        )

        /** Byte -> printable character used in the vocabulary (bytes that print as themselves keep their code). */
        val BYTE_TO_CHAR: CharArray = CharArray(256).also { table ->
            var next = 256
            for (b in 0 until 256) {
                val printable = b in '!'.code..'~'.code || b in '¡'.code..'¬'.code || b in '®'.code..'ÿ'.code
                table[b] = if (printable) b.toChar() else (next++).toChar()
            }
        }
        private val CHAR_TO_BYTE: Map<Char, Int> = BYTE_TO_CHAR.withIndex().associate { (b, c) -> c to b }

        val CONTROL = listOf("<|im_start|>", "<|im_end|>", "<|endoftext|>")

        /** vocab.json + merges.txt; Qwen keeps its control tokens in tokenizer.json's added tokens instead. */
        fun load(dir: java.io.File, style: Style): ByteBpeTokenizer {
            val vocab = HashMap(readVocabJson(java.io.File(dir, "vocab.json").readText()))
            if (CONTROL.any { it !in vocab }) {
                val added = java.io.File(dir, "tokenizer.json").takeIf { it.exists() }?.readText()?.let { t ->
                    Regex("\\{\\s*\"id\"\\s*:\\s*(\\d+)\\s*,\\s*\"content\"\\s*:\\s*\"([^\"]+)\"").findAll(t.substringBefore("\"normalizer\""))
                        .associate { it.groupValues[2] to it.groupValues[1].toInt() }
                } ?: emptyMap()
                for (c in CONTROL) added[c]?.let { vocab[c] = it }
            }
            return ByteBpeTokenizer(vocab, java.io.File(dir, "merges.txt").readLines(), style, CONTROL)
        }

        /** Reads a flat JSON object of string keys to integer values (vocab.json). */
        fun readVocabJson(json: String): Map<String, Int> {
            val out = HashMap<String, Int>(1 shl 16)
            var i = json.indexOf('{') + 1
            val sb = StringBuilder()
            while (true) {
                while (i < json.length && json[i] != '"' && json[i] != '}') i++
                if (i >= json.length || json[i] == '}') break
                i++; sb.setLength(0)
                while (json[i] != '"') {
                    val c = json[i++]
                    if (c != '\\') { sb.append(c); continue }
                    when (val e = json[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> { sb.append(json.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                }
                i++
                while (json[i] != ':') i++
                i++
                while (json[i].isWhitespace()) i++
                val s = i
                while (i < json.length && (json[i].isDigit() || json[i] == '-')) i++
                out[sb.toString()] = json.substring(s, i).toInt()
            }
            return out
        }
    }
}
