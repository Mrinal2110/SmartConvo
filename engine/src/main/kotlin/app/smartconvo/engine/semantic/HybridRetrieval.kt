package app.smartconvo.engine.semantic

import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.index.Passage
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.qa.ReaderSpan

/** A shortlisted passage with the evidence that put it there. */
data class Candidate(val passage: Passage, val fused: Double, val keywordRank: Int?, val cosine: Double?)

/**
 * Combines keyword (BM25) hits with MiniLM similarity by reciprocal rank fusion, removes
 * overlapping passages and returns a bounded shortlist for the reader, as the handoff's
 * answer path describes.
 */
object HybridRetrieval {
    private const val RRF_K = 60.0

    fun fuse(
        keyword: List<Pair<Passage, Double>>,
        semantic: List<Pair<Passage, Double>>,
        limit: Int,
        minCosine: Double,
    ): List<Candidate> {
        val byKey = LinkedHashMap<String, Candidate>()
        keyword.forEachIndexed { rank, (p, _) ->
            val prev = byKey[p.vectorKey]
            byKey[p.vectorKey] = Candidate(p, (prev?.fused ?: 0.0) + 1.0 / (RRF_K + rank + 1), rank, prev?.cosine)
        }
        semantic.forEachIndexed { rank, (p, cos) ->
            // Weak semantic neighbours do not enter the shortlist on similarity alone.
            if (cos < minCosine && byKey[p.vectorKey] == null) return@forEachIndexed
            val prev = byKey[p.vectorKey]
            byKey[p.vectorKey] = Candidate(p, (prev?.fused ?: 0.0) + 1.0 / (RRF_K + rank + 1), prev?.keywordRank, cos)
        }
        val ranked = byKey.values.sortedByDescending { it.fused }
        // A section heading overlaps the body passages that already carry it as context.
        val bodyHeadings = ranked.mapNotNull { c -> c.passage.heading?.let { c.passage.doc.key to it } }.toSet()
        return ranked.filterNot { c -> c.passage.heading == null && (c.passage.doc.key to c.passage.block.text) in bodyHeadings }
            .take(limit)
    }
}

/**
 * Picks the source sentence that means the same as the question when the lexical reader
 * abstains (the question is worded differently from the document). Evidence checks:
 * the sentence must be inside a shortlisted passage of the resolved subject, its cosine
 * must clear [minSentence], and the best sentence must beat the runner-up from another
 * passage by [minMargin] when the two disagree, otherwise it abstains.
 */
class SemanticSentenceReader(
    private val semantic: SemanticIndex,
    private val minSentence: Double = DEFAULT_MIN_SENTENCE,
    private val minMargin: Double = DEFAULT_MIN_MARGIN,
    private val maxPassages: Int = 5,
) {
    data class Scored(val citation: Citation, val cosine: Double)

    fun score(question: FloatArray, candidates: List<Candidate>): List<Scored> {
        val spans = ArrayList<Citation>()
        val texts = ArrayList<String>()
        for (c in candidates.take(maxPassages)) {
            val p = c.passage
            if (p.block.kind == BlockKind.HEADING) continue // a bare heading is context, not an answer
            for (r in Text.sentences(p.block.text)) {
                val sentence = p.block.text.substring(r.first, r.last + 1)
                spans += Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, r.first, r.last + 1, p.block.text)
                texts += if (p.heading.isNullOrBlank()) sentence else "${p.heading}: $sentence"
            }
        }
        if (texts.isEmpty()) return emptyList()
        val vecs = semantic.embedSentences(texts)
        return spans.indices.map { Scored(spans[it], Vectors.dot(question, vecs[it])) }.sortedByDescending { it.cosine }
    }

    fun read(question: FloatArray, candidates: List<Candidate>): ReaderSpan? {
        val scored = score(question, candidates)
        val best = scored.firstOrNull() ?: return null
        if (best.cosine < minSentence) return null
        val rival = scored.drop(1).firstOrNull { it.citation.blockOrdinal != best.citation.blockOrdinal || it.citation.docId != best.citation.docId }
        if (rival != null && best.cosine - rival.cosine < minMargin) return null
        return ReaderSpan(best.citation, best.cosine)
    }

    companion object {
        /**
         * Calibrated on the paraphrase and unrelated-question sets in ParaphraseSearchTest (int8 model):
         * correct paraphrases scored 0.37–0.59, unrelated questions at most 0.23. Recalibrate on the
         * 700-question benchmark before release.
         */
        const val DEFAULT_MIN_SENTENCE = 0.33
        /**
         * Two different passages this close are a coin toss ("money back" = refund or reimbursement?): abstain.
         * int8 kernels differ by CPU (CI runners, arm64 phones) and move scores by up to ~0.03, so the margin
         * must be about twice that for the decision not to flip between machines. Correct paraphrases in
         * ParaphraseSearchTest lead their runner-up by 0.12 or more.
         */
        const val DEFAULT_MIN_MARGIN = 0.06
        /** Semantic-only neighbours below this similarity don't enter the shortlist. */
        const val DEFAULT_MIN_PASSAGE = 0.20
    }
}
