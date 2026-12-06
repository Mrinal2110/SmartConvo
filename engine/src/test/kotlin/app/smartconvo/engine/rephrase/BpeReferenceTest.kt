package app.smartconvo.engine.rephrase

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Kotlin tokenizer must give the Hugging Face ids (scripts/rephraser_reference.py writes them). */
class BpeReferenceTest {
    private val name = System.getProperty("smartconvo.rephraser.name").orEmpty()
    private val dir = File(System.getProperty("smartconvo.rephraser.dir").orEmpty())

    @Test fun `same ids as the Hugging Face tokenizer`() {
        val ref = File(dir, "tokenizer_reference.tsv")
        assumeTrue(name.isNotEmpty() && ref.exists(), "no reference encodings")
        val style = if (name.startsWith("qwen")) ByteBpeTokenizer.Style.QWEN2 else ByteBpeTokenizer.Style.SMOLLM2
        val tok = ByteBpeTokenizer(
            ByteBpeTokenizer.readVocabJson(File(dir, "vocab.json").readText()), File(dir, "merges.txt").readLines(),
            style, listOf("<|im_start|>", "<|im_end|>", "<|endoftext|>"),
        )
        for (line in ref.readLines().filter { it.isNotBlank() }) {
            val (escaped, ids) = line.split('\t')
            val text = unescape(escaped)
            val want = ids.split(' ').filter { it.isNotEmpty() }.map { it.toInt() }
            assertEquals(want, tok.encode(text).toList(), "ids for: $text")
            assertEquals(text, tok.decode(want.toIntArray()).let { if ("<|" in text) text else it }, "round trip")
        }
        println("TOKENIZER $name: ${ref.readLines().size} samples identical to Hugging Face")
    }

    /** Python's unicode_escape: \n, \t, \\, \xNN, \uNNNN, \UNNNNNNNN. */
    private fun unescape(s: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\') { sb.append(c); continue }
            when (val e = s[i++]) {
                'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); '\\' -> sb.append('\\')
                'x' -> { sb.append(s.substring(i, i + 2).toInt(16).toChar()); i += 2 }
                'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                'U' -> { sb.appendCodePoint(s.substring(i, i + 8).toInt(16)); i += 8 }
                else -> sb.append('\\').append(e)
            }
        }
        return sb.toString()
    }
}
