package app.smartconvo.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.smartconvo.data.PdfBoxTextSource
import app.smartconvo.data.SqliteLibraryStore
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.Limits
import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.Folders
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.SemanticIndex
import app.smartconvo.semantic.AnswerReader
import app.smartconvo.semantic.MeaningSearch
import app.smartconvo.semantic.SqliteVectorStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class Mode(val libraryId: String, val title: String) {
    MERCHANT("merchant", "Merchant"),
    PERSONAL("personal", "Personal"),
}

/** What the Ask screen answers from. Folder names are labels only; a scope is always a set of documents. */
sealed interface Scope {
    data object All : Scope
    /** The Library: documents that are not in any folder. */
    data object Loose : Scope
    data class InFolder(val folderId: String) : Scope
    data class OneDocument(val docId: String) : Scope
}

data class ChatTurn(val question: String, val answer: AnswerRecord?)

data class ImportStatus(val name: String, val state: String, val ok: Boolean?, val detail: String? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SqliteLibraryStore(app)
    private val pdf = PdfBoxTextSource()
    private val prefs = app.getSharedPreferences("settings", 0)

    var mode by mutableStateOf<Mode?>(prefs.getString("mode", null)?.let { runCatching { Mode.valueOf(it) }.getOrNull() })
        private set
    var documents by mutableStateOf<List<DocumentRevision>>(emptyList()); private set
    var textBytes by mutableStateOf(0L); private set
    var busy by mutableStateOf(false); private set
    /** Voice device link. Not connected until the device integration is wired in; no Bluetooth code yet. */
    var deviceConnected by mutableStateOf(false); private set
    var fts5Available by mutableStateOf<Boolean?>(null); private set
    /** How questions are searched on this phone, e.g. "keyword + meaning (MiniLM)". */
    var searchStatus by mutableStateOf<String?>(null); private set
    val imports = mutableStateListOf<ImportStatus>()
    var folders by mutableStateOf<List<Folder>>(emptyList()); private set
    var scope by mutableStateOf<Scope>(Scope.Loose); private set
    val chat = mutableStateListOf<ChatTurn>()

    private var library: Library? = null
    private var folderBook: Folders? = null
    private var engine: AnswerEngine? = null
    private var semantic: SemanticIndex? = null
    private val vectorStore by lazy { SqliteVectorStore(app) }
    private val meaning by lazy { MeaningSearch.load(app) }
    /** MobileBERT answer reader, only with meaning search on (it reads the passages MiniLM finds). */
    private val answerReader by lazy { if (meaning is MeaningSearch.Availability.Ready) AnswerReader.load(app) else null }

    init {
        mode?.let { open(it) }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = store.fts5Available
            withContext(Dispatchers.Main) { fts5Available = ok }
        }
    }

    fun chooseMode(m: Mode) {
        prefs.edit().putString("mode", m.name).apply()
        mode = m
        open(m)
    }

    fun switchMode() {
        prefs.edit().remove("mode").apply()
        mode = null
        library = null; engine = null; folderBook = null
        folders = emptyList(); scope = Scope.Loose
        chat.clear(); imports.clear()
    }

    private fun open(m: Mode) {
        busy = true
        chat.clear(); imports.clear()
        viewModelScope.launch(Dispatchers.IO) {
            val lib = Library(m.libraryId, store)
            val book = Folders(m.libraryId, store)
            val sem = (meaning as? MeaningSearch.Availability.Ready)?.let { SemanticIndex(it.embedder, m.libraryId, vectorStore) }
            val eng = AnswerEngine(lib, semantic = sem, qa = sem?.let { answerReader })
            withContext(Dispatchers.Main) {
                library = lib; engine = eng; semantic = sem; folderBook = book; scope = Scope.Loose
                refresh(); busy = false
                indexMeanings()
            }
        }
    }

    /** Embeds new passages in the background after the library changes; keyword search works meanwhile. */
    private fun indexMeanings() {
        val lib = library ?: return
        val sem = semantic
        if (sem == null) {
            searchStatus = "Keyword search only. " + ((meaning as? MeaningSearch.Availability.KeywordOnly)?.reason ?: "")
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val status = try {
                sem.index(lib.index) { done, total ->
                    if (done < total) viewModelScope.launch(Dispatchers.Main) { searchStatus = "Preparing meaning search: $done of $total passages" }
                }
                "Keyword + meaning search (MiniLM" + (if (answerReader != null) " + MobileBERT answers" else "") + ", on this phone)"
            } catch (e: Throwable) {
                // Out of memory or a model error: fall back to exact + keyword search with the same checks.
                withContext(Dispatchers.Main) { semantic = null; engine = AnswerEngine(lib); applyScope() }
                "Keyword search only. Meaning search stopped (${e.javaClass.simpleName})"
            }
            withContext(Dispatchers.Main) { searchStatus = status }
        }
    }

    private fun refresh() {
        val lib = library ?: return
        documents = lib.documents
        textBytes = lib.textBytes
        folderBook?.let { book ->
            book.sync(documents.map { it.docId }.toSet())
            folders = book.all
        }
        applyScope()
    }

    // ------------------------------------------------------------------ folders and scope

    /** The documents the current scope covers, or null for all. A removed folder or document falls back to all. */
    private fun scopeDocIds(): Set<String>? = when (val s = scope) {
        Scope.All -> null
        Scope.Loose -> documents.map { it.docId }.filter { id -> folders.none { id in it.docIds } }.toSet()
        is Scope.InFolder -> folders.firstOrNull { it.id == s.folderId }?.docIds?.toSet()
        is Scope.OneDocument -> setOf(s.docId).takeIf { documents.any { d -> d.docId == s.docId } }
    }

    private fun applyScope() {
        val ids = scopeDocIds()
        if (ids == null && scope != Scope.All) scope = Scope.Loose
        val eng = engine ?: return
        viewModelScope.launch(Dispatchers.Default) { eng.setScope(ids) }
    }

    fun chooseScope(s: Scope) {
        if (s == scope) return
        scope = s
        chat.clear()
        applyScope()
    }

    /** "All documents", the folder's name or the document's name, for the scope selector. */
    /** Documents the current scope covers, newest first. */
    fun scopeDocuments(): List<DocumentRevision> {
        val ids = scopeDocIds()
        return documents.filter { ids == null || it.docId in ids }.sortedByDescending { it.importedAtMillis }
    }

    fun scopeLabel(s: Scope = scope): String = when (s) {
        Scope.All -> "All documents"
        Scope.Loose -> "Library"
        is Scope.InFolder -> folders.firstOrNull { it.id == s.folderId }?.name ?: "All documents"
        is Scope.OneDocument -> documents.firstOrNull { it.docId == s.docId }?.name?.let(::displayTitle) ?: "All documents"
    }

    fun folderOf(docId: String): Folder? = folders.firstOrNull { docId in it.docIds }

    fun suggestFolderName(): String = folderBook?.suggestName() ?: "New folder"

    private fun editFolders(change: (Folders) -> Unit) {
        val book = folderBook ?: return
        viewModelScope.launch(Dispatchers.IO) {
            change(book)
            withContext(Dispatchers.Main) { refresh() }
        }
    }

    fun createFolder(name: String, docIds: Collection<String>) = editFolders { it.create(name, docIds) }
    fun renameFolder(id: String, name: String) = editFolders { it.rename(id, name) }
    fun addToFolder(id: String, docIds: Collection<String>) = editFolders { it.add(id, docIds) }
    fun removeFromFolder(id: String, docIds: Collection<String>) = editFolders { it.remove(id, docIds) }
    fun deleteFolder(id: String) = editFolders { it.delete(id) }

    fun import(uris: List<Uri>, replaceDocId: String? = null) {
        val lib = library ?: return
        val resolver = getApplication<Application>().contentResolver
        for (uri in uris) {
            val name = displayName(uri)
            val pos = imports.size
            imports += ImportStatus(name, "Extracting…", null)
            viewModelScope.launch(Dispatchers.IO) {
                val status = try {
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            total += n
                            if (total > Limits.MAX_FILE_BYTES) throw ImportException("The file is larger than 50 MB and cannot be imported.")
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    } ?: throw ImportException("The file could not be opened.")
                    val extracted = Importer.extract(name, bytes, pdf)
                    when (val r = if (replaceDocId != null) lib.replace(replaceDocId, extracted) else lib.add(extracted)) {
                        is CommitResult.Committed -> ImportStatus(
                            name, if (replaceDocId != null) "Replaced (revision ${r.revision.revision})" else "Imported", true,
                            r.revision.notes.warnings.joinToString(" ").ifBlank { null },
                        )
                        is CommitResult.Rejected -> ImportStatus(name, "Not imported", false, r.reason)
                    }
                } catch (e: ImportException) {
                    ImportStatus(name, "Not imported", false, e.reason)
                } catch (e: OutOfMemoryError) {
                    ImportStatus(name, "Not imported", false, "The file is too large to process on this phone.")
                } catch (e: Exception) {
                    ImportStatus(name, "Not imported", false, "Unexpected error while reading the file.")
                }
                withContext(Dispatchers.Main) {
                    if (pos < imports.size) imports[pos] = status
                    refresh()
                    indexMeanings()
                }
            }
        }
    }

    /** Saves pasted text as a TXT document in the active library, with the same checks as a file import. */
    fun importText(name: String, text: String) {
        val lib = library ?: return
        val fileName = name.trim().ifEmpty { "Pasted text" }.let { if (it.lowercase().endsWith(".txt")) it else "$it.txt" }
        val pos = imports.size
        imports += ImportStatus(fileName, "Saving…", null)
        viewModelScope.launch(Dispatchers.IO) {
            val status = try {
                when (val r = lib.add(TxtExtractor.extract(fileName, text.toByteArray(Charsets.UTF_8)))) {
                    is CommitResult.Committed -> ImportStatus(fileName, "Imported", true)
                    is CommitResult.Rejected -> ImportStatus(fileName, "Not imported", false, r.reason)
                }
            } catch (e: ImportException) {
                ImportStatus(fileName, "Not imported", false, e.reason)
            }
            withContext(Dispatchers.Main) {
                if (pos < imports.size) imports[pos] = status
                refresh()
                indexMeanings()
            }
        }
    }

    fun delete(docId: String) {
        val lib = library ?: return
        viewModelScope.launch(Dispatchers.IO) {
            lib.delete(docId)
            withContext(Dispatchers.Main) {
                refresh()
                // Deleting evidence invalidates citations in the visible conversation too.
                chat.clear()
                indexMeanings() // also drops the deleted document's vectors
            }
        }
    }

    fun ask(question: String) {
        val eng = engine ?: return
        if (question.isBlank()) return
        val pos = chat.size
        chat += ChatTurn(question.trim(), null)
        val ids = scopeDocIds() // read on the main thread with the scope the user sees
        viewModelScope.launch(Dispatchers.Default) {
            eng.setScope(ids)
            val a = eng.ask(question)
            withContext(Dispatchers.Main) { if (pos < chat.size) chat[pos] = ChatTurn(question.trim(), a) }
        }
    }

    fun newConversation() {
        engine?.newConversation()
        chat.clear()
    }

    fun blockText(docId: String, revision: Int, ordinal: Int): String? =
        library?.find(docId)?.takeIf { it.revision == revision }?.blocks?.getOrNull(ordinal)?.text

    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "document"
        }
        return uri.lastPathSegment ?: "document"
    }
}

/** "Leave-Policy.txt" → "Leave Policy": a file name as a person would say it. */
fun displayTitle(fileName: String): String =
    fileName.substringBeforeLast('.').replace(Regex("\\(\\d+\\)"), " ").replace(Regex("[-_]+"), " ").replace(Regex("\\s+"), " ").trim()
        .ifEmpty { fileName }
