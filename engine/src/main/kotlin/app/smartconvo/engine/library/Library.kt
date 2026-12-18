package app.smartconvo.engine.library

import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.index.LibraryIndex
import java.util.UUID

object Quota {
    /** No cap on how many files (Bru, 18 Dec): files stay on the phone. Only the text allowance below applies. */
    const val MAX_DOCUMENTS = Int.MAX_VALUE
    /** 10 MB counted as 10,000,000 UTF-8 bytes of extracted text (proposed convention). */
    const val MAX_TEXT_BYTES = 10_000_000L
}

sealed class CommitResult {
    data class Committed(val revision: DocumentRevision) : CommitResult()
    data class Rejected(val reason: String) : CommitResult()
}

/** Persists committed revisions. The Android app supplies a SQLite implementation. */
interface LibraryStore {
    fun loadAll(libraryId: String): List<DocumentRevision>
    /** Atomically writes [rev] and, when non-null, removes [replacedKey]. */
    fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?)
    fun delete(libraryId: String, docId: String)
}

class InMemoryStore : LibraryStore {
    private val data = mutableMapOf<String, MutableMap<String, DocumentRevision>>()
    override fun loadAll(libraryId: String) = data[libraryId]?.values?.toList() ?: emptyList()
    override fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?) {
        data.getOrPut(libraryId) { mutableMapOf() }[rev.docId] = rev
    }
    override fun delete(libraryId: String, docId: String) { data[libraryId]?.remove(docId) }
}

/**
 * One user's explicit, active document library. Every commit is checked against both
 * quota limits under a lock, so simultaneous imports cannot exceed them. A failed
 * replacement leaves the previous revision searchable.
 */
class Library(
    val id: String,
    private val store: LibraryStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val docs = linkedMapOf<String, DocumentRevision>()
    @Volatile var index: LibraryIndex = LibraryIndex(emptyList()); private set
    /** Incremented on every change so conversation state can be invalidated. */
    @Volatile var generation: Long = 0; private set

    init {
        store.loadAll(id).sortedBy { it.importedAtMillis }.forEach { docs[it.docId] = it }
        rebuild()
    }

    val documents: List<DocumentRevision> get() = synchronized(lock) { docs.values.toList() }
    val textBytes: Long get() = synchronized(lock) { docs.values.sumOf { it.textBytes } }

    fun add(doc: ExtractedDocument): CommitResult = commit(doc, null)

    fun replace(docId: String, doc: ExtractedDocument): CommitResult = commit(doc, docId)

    private fun commit(doc: ExtractedDocument, replacing: String?): CommitResult = synchronized(lock) {
        val previous = replacing?.let { docs[it] ?: return CommitResult.Rejected("The document to replace no longer exists.") }
        val countAfter = docs.size + (if (previous == null) 1 else 0)
        if (countAfter > Quota.MAX_DOCUMENTS)
            return CommitResult.Rejected("The library already has ${Quota.MAX_DOCUMENTS} active documents. Remove one before importing another.")
        val bytesAfter = docs.values.sumOf { it.textBytes } - (previous?.textBytes ?: 0) + doc.textBytes
        if (bytesAfter > Quota.MAX_TEXT_BYTES) {
            val free = Quota.MAX_TEXT_BYTES - (docs.values.sumOf { it.textBytes } - (previous?.textBytes ?: 0))
            return CommitResult.Rejected(
                "This document has ${fmtBytes(doc.textBytes)} of text but only ${fmtBytes(free.coerceAtLeast(0))} of the 10 MB text allowance is free."
            )
        }
        val rev = DocumentRevision(
            docId = previous?.docId ?: UUID.randomUUID().toString(),
            revision = (previous?.revision ?: 0) + 1,
            name = doc.name, format = doc.format, blocks = doc.blocks, notes = doc.notes,
            textBytes = doc.textBytes, importedAtMillis = clock(), pageCount = doc.pageCount,
        )
        try {
            store.commit(id, rev, previous?.key)
        } catch (e: Exception) {
            return CommitResult.Rejected("Saving the document failed (${e.message ?: "storage error"}). The previous version is unchanged.")
        }
        docs[rev.docId] = rev
        rebuild()
        CommitResult.Committed(rev)
    }

    fun delete(docId: String): Boolean = synchronized(lock) {
        if (!docs.containsKey(docId)) return false
        store.delete(id, docId)
        docs.remove(docId)
        rebuild()
        true
    }

    fun find(docId: String): DocumentRevision? = synchronized(lock) { docs[docId] }

    private fun rebuild() {
        index = LibraryIndex(docs.values.toList())
        generation++
    }

    companion object {
        fun fmtBytes(b: Long): String = when {
            b >= 1_000_000 -> String.format("%.1f MB", b / 1_000_000.0)
            b >= 1_000 -> String.format("%.1f KB", b / 1_000.0)
            else -> "$b bytes"
        }
    }
}
