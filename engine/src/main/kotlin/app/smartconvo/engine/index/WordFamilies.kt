package app.smartconvo.engine.index

import java.util.zip.GZIPInputStream

/**
 * Words that mean the same thing ("earnings", "salary", "pay", "remuneration"), from Open English WordNet
 * (CC BY 4.0) plus a short list of everyday business and document words. Used only to ask again in the
 * document's own words when the first try found nothing: never to change a field match or an answer.
 */
object WordFamilies {
    private val byStem: Map<String, List<List<String>>> by lazy {
        val stream = WordFamilies::class.java.getResourceAsStream("/app/smartconvo/engine/word-families.txt.gz") ?: return@lazy emptyMap()
        val out = HashMap<String, MutableList<List<String>>>()
        GZIPInputStream(stream).bufferedReader().useLines { lines ->
            for (line in lines) {
                val g = line.trim().split(' ').filter { it.isNotEmpty() }.map { it.replace('-', ' ') }
                if (g.size < 2) continue
                for (w in g) out.getOrPut(Text.stem(w)) { mutableListOf() } += g
            }
        }
        out
    }

    /** Other words for [word], in the order the source lists them (most common sense first). */
    fun of(word: String): List<String> = byStem[Text.stem(word.lowercase())].orEmpty().flatten().filter { Text.stem(it) != Text.stem(word.lowercase()) }.distinct()
}
