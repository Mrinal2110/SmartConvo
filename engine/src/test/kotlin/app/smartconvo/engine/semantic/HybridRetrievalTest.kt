package app.smartconvo.engine.semantic

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Retrieval plumbing with a deterministic stand-in embedder (no model needed): fusion,
 * incremental indexing, vector invalidation on delete/replace, and the keyword-only fallback.
 */
class HybridRetrievalTest {
    /** Maps words to shared "meaning" dimensions so paraphrases land close together. */
    class ConceptEmbedder : TextEmbedder {
        override val modelId = "concept-test"
        override val dimension = 64
        var embedded = 0
        private val concepts = mapOf(
            "home" to 1, "remote" to 1, "remotely" to 1, "outside" to 1,
            "clean" to 2, "wipe" to 2, "cleaning" to 2, "wash" to 2,
            "back" to 3, "return" to 3, "refund" to 3,
        )
        override fun embed(texts: List<String>): List<FloatArray> = texts.map { t ->
            embedded++
            val v = FloatArray(dimension)
            for (w in t.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 }) {
                val c = concepts[w]
                if (c != null) v[c] += 3f else v[8 + Math.floorMod(w.hashCode(), dimension - 8)] += 0.2f
            }
            Vectors.normalize(v)
        }
    }

    private val today = LocalDate.of(2026, 12, 5)
    private val policy = (
        "REMOTE WORK\n\nEmployees may work remotely for up to two days a week with their manager's approval.\n\n" +
            "OFFICE CARE\n\nPlease wipe your desk at the end of each day.\n"
        ).toByteArray()

    private fun lib(vararg docs: Pair<String, ByteArray>): Library {
        val l = Library("personal", InMemoryStore())
        for ((n, b) in docs) assertIs<CommitResult.Committed>(l.add(Importer.extract(n, b, null)))
        return l
    }

    @Test fun `meaning search answers a reworded question that keyword search misses`() {
        val l = lib("Policy.txt" to policy)
        val keywordOnly = AnswerEngine(l, { today })
        assertEquals(Outcome.MISSING, keywordOnly.ask("Can I do my job from home?").outcome)

        val hybrid = AnswerEngine(l, { today }, semantic = SemanticIndex(ConceptEmbedder()))
        val a = hybrid.ask("Can I do my job from home?")
        assertEquals(Outcome.ANSWERED, a.outcome, a.display)
        assertTrue(a.citations.single().spanText.startsWith("Employees may work remotely"), a.display)
    }

    @Test fun `keyword answers are unchanged when meaning search is on`() {
        val l = lib("Policy.txt" to policy)
        val q = "How many days a week can employees work remotely?"
        val plain = AnswerEngine(l, { today }).ask(q)
        val hybrid = AnswerEngine(l, { today }, semantic = SemanticIndex(ConceptEmbedder())).ask(q)
        assertEquals(plain.display, hybrid.display)
        assertEquals(plain.citations, hybrid.citations)
    }

    @Test fun `unrelated questions still say missing`() {
        val l = lib("Policy.txt" to policy)
        val e = AnswerEngine(l, { today }, semantic = SemanticIndex(ConceptEmbedder()))
        assertEquals(Outcome.MISSING, e.ask("What is the capital of France?").outcome)
    }

    @Test fun `import embeds only the new revision and delete drops its vectors`() {
        val emb = ConceptEmbedder()
        val store = InMemoryVectorStore()
        val l = lib("Policy.txt" to policy)
        val sem = SemanticIndex(emb, "personal", store)
        sem.index(l.index)
        val first = emb.embedded
        assertEquals(l.index.passages.size, first)

        val other = Importer.extract("Returns.txt", "RETURNS\n\nYou can return unused items within 10 days.\n".toByteArray(), null)
        val added = (l.add(other) as CommitResult.Committed).revision
        sem.index(l.index)
        assertEquals(l.index.passages.count { it.doc.docId == added.docId }, emb.embedded - first)

        l.delete(added.docId)
        sem.index(l.index)
        assertTrue(store.load("personal", emb.modelId).keys.none { it.startsWith(added.docId) })
        assertEquals(l.index.passages.size, store.load("personal", emb.modelId).size)
    }

    @Test fun `replacement re-embeds the new revision and forgets the old one`() {
        val emb = ConceptEmbedder()
        val store = InMemoryVectorStore()
        val l = lib("Policy.txt" to policy)
        val sem = SemanticIndex(emb, "personal", store)
        sem.index(l.index)
        val docId = l.documents.single().docId
        l.replace(docId, Importer.extract("Policy.txt", "REMOTE WORK\n\nRemote work is not permitted.\n".toByteArray(), null))
        sem.index(l.index)
        val keys = store.load("personal", emb.modelId).keys
        assertTrue(keys.all { it.startsWith("$docId@2#") }, keys.toString())
    }

    @Test fun `stored vectors are reused after restart`() {
        val store = InMemoryVectorStore()
        val l = lib("Policy.txt" to policy)
        SemanticIndex(ConceptEmbedder(), "personal", store).index(l.index)
        val again = ConceptEmbedder()
        SemanticIndex(again, "personal", store).index(l.index)
        assertEquals(0, again.embedded)
    }

    @Test fun `fusion removes a heading that overlaps its body passage`() {
        val l = lib("Policy.txt" to policy)
        val ps = l.index.passages
        val heading = ps.first { it.heading == null && it.block.text == "REMOTE WORK" }
        val body = ps.first { it.heading == "REMOTE WORK" }
        val fused = HybridRetrieval.fuse(listOf(heading to 2.0, body to 1.0), listOf(body to 0.8, heading to 0.7), 8, 0.25)
        assertEquals(listOf(body), fused.map { it.passage })
    }
}
