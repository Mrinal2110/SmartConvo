package app.smartconvo.engine.semantic

import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Passage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

/**
 * Persists passage vectors, keyed by [Passage.vectorKey] ("docId@revision#ordinal") and kept
 * apart from the source text. The Android app stores them in their own SQLite database.
 */
interface VectorStore {
    fun load(libraryId: String, modelId: String): Map<String, FloatArray>
    fun put(libraryId: String, modelId: String, vectors: Map<String, FloatArray>)
    /** Drops vectors of revisions that are no longer in the library (deleted or replaced) and of other models. */
    fun retain(libraryId: String, modelId: String, liveRevisionKeys: Set<String>)
}

class InMemoryVectorStore : VectorStore {
    private val data = ConcurrentHashMap<String, MutableMap<String, FloatArray>>()
    override fun load(libraryId: String, modelId: String): Map<String, FloatArray> = data["$libraryId|$modelId"]?.toMap() ?: emptyMap()
    override fun put(libraryId: String, modelId: String, vectors: Map<String, FloatArray>) {
        data.getOrPut("$libraryId|$modelId") { ConcurrentHashMap() }.putAll(vectors)
    }
    override fun retain(libraryId: String, modelId: String, liveRevisionKeys: Set<String>) {
        data.keys.removeIf { it.startsWith("$libraryId|") && it != "$libraryId|$modelId" }
        data["$libraryId|$modelId"]?.keys?.removeIf { it.substringBefore('#') !in liveRevisionKeys }
    }
}

/**
 * MiniLM passage vectors for one library, plus a small cache of sentence vectors for the reader.
 *
 * Indexing embeds only passages that have no stored vector, so an import embeds just the new
 * revision. The app indexes in the background after each library change; a question asked while
 * that runs searches the vectors that are ready and keyword search covers the rest.
 */
class SemanticIndex(
    val embedder: TextEmbedder,
    private val libraryId: String = "default",
    private val store: VectorStore = InMemoryVectorStore(),
) {
    private val vectors = ConcurrentHashMap<String, FloatArray>()
    private val lock = ReentrantLock()
    @Volatile private var loaded = false
    @Volatile private var indexedFor: LibraryIndex? = null
    private val sentenceCache = object : LinkedHashMap<String, FloatArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?) = size > 2048
    }

    /** Passages with a vector / passages in the last library snapshot indexed. */
    @Volatile var progress: Pair<Int, Int> = 0 to 0; private set

    /**
     * Embeds every passage of [idx] that has no vector yet and forgets vectors of removed
     * revisions. Blocks while another thread is indexing. [onProgress] gets (done, total).
     */
    fun index(idx: LibraryIndex, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        lock.lock()
        try { indexLocked(idx, onProgress) } finally { lock.unlock() }
    }

    /** Indexes now unless another thread is already indexing; returns whether [idx] is fully indexed. */
    fun tryIndex(idx: LibraryIndex): Boolean {
        if (indexedFor === idx) return true
        if (!lock.tryLock()) return false
        try { indexLocked(idx) { _, _ -> } } finally { lock.unlock() }
        return true
    }

    private fun indexLocked(idx: LibraryIndex, onProgress: (Int, Int) -> Unit) {
        if (indexedFor === idx) return
        if (!loaded) { vectors.putAll(store.load(libraryId, embedder.modelId)); loaded = true }
        val live = idx.docs.map { it.key }.toSet()
        vectors.keys.removeIf { it.substringBefore('#') !in live }
        store.retain(libraryId, embedder.modelId, live)
        val missing = idx.passages.filter { !vectors.containsKey(it.vectorKey) }.distinctBy { it.vectorKey }
        val total = idx.passages.distinctBy { it.vectorKey }.size
        var done = total - missing.size
        progress = done to total
        onProgress(done, total)
        for (chunk in missing.chunked(32)) {
            val vecs = embedder.embed(chunk.map(::passageText))
            val batch = chunk.indices.associate { chunk[it].vectorKey to vecs[it] }
            vectors.putAll(batch)
            store.put(libraryId, embedder.modelId, batch)
            done += chunk.size
            progress = done to total
            onProgress(done, total)
        }
        indexedFor = idx
    }

    fun embedQuery(text: String): FloatArray = embedder.embed(listOf(text)).single()

    /** Sentence vectors for the reader, cached by text. */
    fun embedSentences(texts: List<String>): List<FloatArray> {
        val missing = synchronized(sentenceCache) { texts.distinct().filter { it !in sentenceCache } }
        if (missing.isNotEmpty()) {
            val vecs = embedder.embed(missing)
            synchronized(sentenceCache) { missing.forEachIndexed { i, t -> sentenceCache[t] = vecs[i] } }
        }
        return synchronized(sentenceCache) { texts.map { sentenceCache[it] ?: embedder.embed(listOf(it)).single() } }
    }

    /** Passages most similar to [query] by cosine, best first. Passages without a vector are skipped. */
    fun search(query: FloatArray, idx: LibraryIndex, limit: Int, filter: (Passage) -> Boolean = { true }): List<Pair<Passage, Double>> =
        idx.passages.asSequence().filter(filter).mapNotNull { p -> vectors[p.vectorKey]?.let { p to Vectors.dot(query, it) } }
            .sortedByDescending { it.second }.take(limit).toList()

    companion object {
        /** Heading + block: the heading gives a short row or paragraph its context. */
        fun passageText(p: Passage): String = if (p.heading.isNullOrBlank()) p.block.text else "${p.heading}\n${p.block.text}"
    }
}
