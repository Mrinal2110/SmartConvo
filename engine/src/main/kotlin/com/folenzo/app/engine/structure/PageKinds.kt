package com.folenzo.app.engine.structure

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocumentRevision

/**
 * Pages that are pictures rather than reading text (a location map, a site plan, a floor plan), and OCR
 * lines that came out garbled. The reading view shows a picture page as one "Map or plan" note instead of
 * dimension soup ("32-9\" 40 Sq.Yds ROAD"), and hides garbled lines. Search still uses every word.
 */
object PageKinds {
    enum class Kind(val word: String) { MAP("map"), PLAN("site or floor plan"), PICTURE("picture") }

    private val cache = java.util.WeakHashMap<DocumentRevision, Map<Int, Kind>>()

    /** Page number → what kind of picture it is, for pages that are mostly not sentences. */
    fun pictures(doc: DocumentRevision): Map<Int, Kind> = synchronized(cache) { cache.getOrPut(doc) { find(doc) } }

    private fun find(doc: DocumentRevision): Map<Int, Kind> {
        val out = mutableMapOf<Int, Kind>()
        for ((page, blocks) in doc.blocks.filter { it.kind != BlockKind.FURNITURE && it.locator.page != null }.groupBy { it.locator.page!! }) {
            kindOf(blocks)?.let { out[page] = it }
        }
        return out
    }

    fun kindOf(blocks: List<Block>): Kind? {
        val tokens = blocks.flatMap { b -> b.text.split(Regex("\\s+")).filter { it.isNotBlank() } }
        if (tokens.size < MIN_TOKENS) return null
        val dims = tokens.count { DIMENSION.containsMatchIn(it) }
        val numbers = tokens.count { NUMBERISH.matches(it) }
        val tiny = tokens.count { t -> t.count { it.isLetter() } in 1..2 && t.lowercase() !in SMALL_WORDS }
        val words = tokens.count { t -> t.count { it.isLetter() } >= 3 }
        val noise = (dims + numbers + tiny).toDouble() / tokens.size
        // Sentences: average run of real words per block. A map label sheet has one or two words per block.
        val sentencey = blocks.count { b -> b.text.split(Regex("\\s+")).count { t -> t.count { it.isLetter() } >= 3 } >= 8 }
        val text = blocks.joinToString(" ") { it.text }
        val plan = dims >= 6 && dims.toDouble() / tokens.size >= 0.12 || PLAN_WORDS.containsMatchIn(text) && noise >= 0.3
        val wordsPerBlock = words.toDouble() / blocks.size.coerceAtLeast(1)
        val map = MAP_WORDS.containsMatchIn(text) && sentencey == 0 && wordsPerBlock <= 3.0 && words >= 6
        return when {
            plan && noise >= 0.35 && sentencey <= 3 -> Kind.PLAN
            map -> Kind.MAP
            noise >= 0.6 && sentencey <= 1 -> Kind.PICTURE
            else -> null
        }
    }

    /**
     * An OCR line that is mostly broken pieces: "LOCAT (No I tt O o Sc Nale]". Real short lines ("Gym",
     * "Page 3", "Plot No. 158") pass. Digits, amounts and IDs never make a line garbled on their own.
     */
    fun garbled(text: String): Boolean {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size < MIN_LINE_TOKENS) return tokens.size == 1 && MIXED_CASE.containsMatchIn(tokens[0]) && tokens[0].length <= 8
        val bad = tokens.count { t ->
            val letters = t.count { it.isLetter() }
            (t.length == 1 && t.lowercase() !in setOf("a", "i", "&")) ||
                (letters in 1..2 && t.lowercase().trim('.', ',', '(', ')', '[', ']') !in SMALL_WORDS && t.none { it.isDigit() }) ||
                MIXED_CASE.containsMatchIn(t) || STRAY.matches(t)
        }
        val unbalanced = text.count { it == '(' || it == '[' } != text.count { it == ')' || it == ']' }
        return bad.toDouble() / tokens.size >= 0.5 || (unbalanced && bad.toDouble() / tokens.size >= 0.35)
    }

    private const val MIN_TOKENS = 20
    private const val MIN_LINE_TOKENS = 3
    private val DIMENSION = Regex("\\d+\\s*['’′]\\s*-?\\s*\\d*\\s*[\"”″]?|\\d+\\s*[\"”″]|\\d+-\\d+[\"”″]|\\bsq\\.?\\s*(?:yds?|ft|m)\\b", RegexOption.IGNORE_CASE)
    private val NUMBERISH = Regex("[\\d.,x×/*:-]+['\"”″’]?")
    private val MIXED_CASE = Regex("[a-z][A-Z]")
    private val STRAY = Regex("[\\[\\](){}|=_~^*\\\\]+|[^\\p{L}\\p{N}]{2,}")
    private val PLAN_WORDS = Regex("(?i)\\b(site plan|layout plan|master plan|floor plan|plot no|sq\\.? ?yds?|sq\\.? ?ft|east facing|west facing|north|road \\d+'|wide road|open space)\\b")
    private val MAP_WORDS = Regex("(?i)\\b(map|location|route|highway|railway station|metro|airport|ring road|orr|km|kms|junction|bus stand)\\b")
    private val SMALL_WORDS = setOf(
        "a", "i", "an", "am", "as", "at", "be", "by", "do", "go", "he", "if", "in", "is", "it", "me", "my", "no", "of", "on", "or", "so", "to", "up", "us", "we",
        "&", "no.", "mr", "ms", "dr", "st", "rd", "nd", "th", "km", "kg", "mm", "cm", "ft", "rs", "id", "pm", "am", "tv", "ac", "uk", "us", "eu", "ok",
    )
}
