package app.smartconvo.engine.library

import app.smartconvo.engine.DocumentRevision
import java.util.UUID

/**
 * A summary made for a whole folder (for example by a later, opt-in cloud step). Nothing makes
 * one yet; the slot exists so it can be attached without a storage change. [sourceKeys] are the
 * document revisions ("docId@revision") it was made from.
 */
data class FolderReport(val text: String, val sourceKeys: Set<String>, val madeAtMillis: Long)

/**
 * A user-made group of documents, shown to people as a "Stack" (the code keeps the older name Folder).
 * The name is only a label for browsing: no answer, search or suggestion may depend on it. A document
 * can be in several stacks (a stack is a light grouping, never a move), and removing a stack never
 * removes its documents.
 */
data class Folder(
    val id: String,
    val name: String,
    val docIds: List<String>,
    val createdAtMillis: Long,
    val report: FolderReport? = null,
) {
    /** True when a report exists but its documents have since changed (added, removed or replaced). */
    fun reportNeedsUpdate(live: List<DocumentRevision>): Boolean {
        val r = report ?: return false
        return r.sourceKeys != live.filter { it.docId in docIds }.map { it.key }.toSet()
    }
}

/** Persists folders per library. The Android app keeps them in the same SQLite database as documents. */
interface FolderStore {
    fun loadFolders(libraryId: String): List<Folder>
    fun saveFolder(libraryId: String, folder: Folder)
    fun deleteFolder(libraryId: String, folderId: String)
}

class InMemoryFolderStore : FolderStore {
    private val data = mutableMapOf<String, MutableMap<String, Folder>>()
    override fun loadFolders(libraryId: String) = data[libraryId]?.values?.toList() ?: emptyList()
    override fun saveFolder(libraryId: String, folder: Folder) { data.getOrPut(libraryId) { linkedMapOf() }[folder.id] = folder }
    override fun deleteFolder(libraryId: String, folderId: String) { data[libraryId]?.remove(folderId) }
}

/** The folders of one library. Every change is written through to [store]. */
class Folders(
    private val libraryId: String,
    private val store: FolderStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val folders = linkedMapOf<String, Folder>()

    init {
        store.loadFolders(libraryId).sortedBy { it.createdAtMillis }.forEach { folders[it.id] = it }
    }

    val all: List<Folder> get() = synchronized(lock) { folders.values.toList() }

    fun find(id: String): Folder? = synchronized(lock) { folders[id] }

    fun folderOf(docId: String): Folder? = synchronized(lock) { folders.values.firstOrNull { docId in it.docIds } }

    /** Every stack the document is in, oldest first. */
    fun stacksOf(docId: String): List<Folder> = synchronized(lock) { folders.values.filter { docId in it.docIds } }

    /** "New stack", or "New stack 2" when that name is taken. The user can rename it. */
    fun suggestName(): String = synchronized(lock) {
        val taken = folders.values.map { it.name.trim().lowercase() }.toSet()
        generateSequence(1) { it + 1 }.map { if (it == 1) "New stack" else "New stack $it" }.first { it.lowercase() !in taken }
    }

    /** Makes a stack holding [docIds]; they stay in any other stack too. */
    fun create(name: String, docIds: Collection<String>): Folder = synchronized(lock) {
        val folder = Folder(UUID.randomUUID().toString(), cleanName(name) ?: suggestName(), emptyList(), clock())
        folders[folder.id] = folder
        store.saveFolder(libraryId, folder)
        addLocked(folder.id, docIds)
        folders.getValue(folder.id)
    }

    fun rename(id: String, name: String): Boolean = synchronized(lock) {
        val f = folders[id] ?: return false
        val clean = cleanName(name) ?: return false
        put(f.copy(name = clean))
        true
    }

    fun add(id: String, docIds: Collection<String>): Boolean = synchronized(lock) { addLocked(id, docIds) }

    fun remove(id: String, docIds: Collection<String>): Boolean = synchronized(lock) {
        val f = folders[id] ?: return false
        put(f.copy(docIds = f.docIds - docIds.toSet()))
        true
    }

    /** Deletes the folder only; its documents stay in the library, outside any folder. */
    fun delete(id: String): Boolean = synchronized(lock) {
        if (folders.remove(id) == null) return false
        store.deleteFolder(libraryId, id)
        true
    }

    /** Attaches a folder report. Not called by the app yet (no cloud step exists). */
    fun attachReport(id: String, report: FolderReport): Boolean = synchronized(lock) {
        val f = folders[id] ?: return false
        put(f.copy(report = report))
        true
    }

    /** Forgets documents that are no longer in the library. Call after a library change. */
    fun sync(liveDocIds: Set<String>) = synchronized(lock) {
        for (f in folders.values.toList()) if (f.docIds.any { it !in liveDocIds }) put(f.copy(docIds = f.docIds.filter { it in liveDocIds }))
    }

    private fun addLocked(id: String, docIds: Collection<String>): Boolean {
        val target = folders[id] ?: return false
        val adding = docIds.toSet()
        put(target.copy(docIds = target.docIds + adding.filter { it !in target.docIds }))
        return true
    }

    private fun put(f: Folder) {
        store.saveFolder(libraryId, f)
        folders[f.id] = f
    }

    private fun cleanName(name: String): String? = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).ifEmpty { null }

    companion object {
        const val MAX_NAME = 40
    }
}
