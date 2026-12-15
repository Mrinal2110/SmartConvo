package app.smartconvo.ui

import app.smartconvo.communities.CommunitiesEntry
import app.smartconvo.communities.Event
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
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.Limits
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class Mode(val libraryId: String, val title: String) {
    MERCHANT("merchant", "Merchant"),
    PERSONAL("personal", "Personal"),
}

data class ImportStatus(val name: String, val state: String, val ok: Boolean?, val detail: String? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SqliteLibraryStore(app)
    private val pdf = PdfBoxTextSource()
    private val prefs = app.getSharedPreferences("settings", 0)

    var mode by mutableStateOf<Mode?>(prefs.getString("mode", null)?.let { runCatching { Mode.valueOf(it) }.getOrNull() } ?: Mode.PERSONAL)
        private set
    var documents by mutableStateOf<List<DocumentRevision>>(emptyList()); private set
    var textBytes by mutableStateOf(0L); private set
    var busy by mutableStateOf(false); private set
    var fts5Available by mutableStateOf<Boolean?>(null); private set
    val imports = mutableStateListOf<ImportStatus>()
    val session = AskSession(viewModelScope)
    val chat get() = session.chat

    private var library: Library? = null
    private var opening = 0L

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
        opening++
        library = null
        documents = emptyList()
        session.update(null)
        imports.clear()
    }

    private fun open(m: Mode) {
        busy = true
        val request = ++opening
        imports.clear()
        viewModelScope.launch(Dispatchers.IO) {
            val lib = Library(m.libraryId, store)
            withContext(Dispatchers.Main) {
                if (opening != request) return@withContext
                library = lib
                refresh(); busy = false
            }
        }
    }

    private fun refresh() {
        val lib = library ?: return
        session.update(lib)
        documents = lib.index.docs
        textBytes = documents.sumOf { it.textBytes }
    }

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
                        ).also { CommunitiesEntry.event(Event.IMPORT_SUCCESS) }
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
                    if (library !== lib) return@withContext
                    if (pos < imports.size) imports[pos] = status
                    refresh()
                }
            }
        }
    }

    fun delete(docId: String) {
        val lib = library ?: return
        viewModelScope.launch(Dispatchers.IO) {
            lib.delete(docId)
            withContext(Dispatchers.Main) {
                if (library === lib) refresh()
            }
        }
    }

    fun newConversation() = session.reset()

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
