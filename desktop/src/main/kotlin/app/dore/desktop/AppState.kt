package app.dore.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.dore.desktop.data.ChatCodec
import app.dore.desktop.data.ChatSummary
import app.dore.desktop.data.PdfBoxTextSource
import app.dore.desktop.data.SqliteStore
import app.dore.desktop.data.StoredTurn
import app.dore.desktop.security.Originals
import app.dore.desktop.usage.Usage
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.Limits
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.Folders
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Nicknames
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.AskQueue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where a question is asked. A scope is always a set of documents; names are labels only. */
sealed interface Scope {
    data object All : Scope
    data class InStack(val folderId: String) : Scope
    data class OneDocument(val docId: String) : Scope
}

fun scopeKey(s: Scope): String = when (s) {
    // "library" is the key the Android app saves the main chat under, so the format matches.
    Scope.All -> "library"
    is Scope.InStack -> "folder:${s.folderId}"
    is Scope.OneDocument -> "doc:${s.docId}"
}

fun scopeOfKey(k: String): Scope? = when {
    k == "library" || k == "all" -> Scope.All
    k.startsWith("folder:") -> Scope.InStack(k.removePrefix("folder:"))
    k.startsWith("doc:") -> Scope.OneDocument(k.removePrefix("doc:"))
    else -> null
}

enum class TurnState { THINKING, DONE, FAILED }

data class ChatTurn(
    val question: String,
    val answer: AnswerRecord?,
    val seq: Long,
    val askedAtMillis: Long = System.currentTimeMillis(),
    val state: TurnState = if (answer == null) TurnState.THINKING else TurnState.DONE,
    /** Files picked with @ for this question only. */
    val mentioned: List<String> = emptyList(),
)

data class ImportStatus(val name: String, val state: String, val ok: Boolean?, val detail: String? = null)

/** "Leave-Policy.txt" becomes "Leave Policy": a file name as a person would say it (same rule as Android). */
fun displayTitle(fileName: String): String =
    fileName.substringBeforeLast('.').replace(Regex("\\(\\d+\\)"), " ").replace(Regex("[-_]+"), " ").replace(Regex("\\s+"), " ").trim()
        .ifEmpty { fileName }

/**
 * The My Space library and its chat: the desktop counterpart of the Android AppViewModel. All answering goes
 * through the shared engine (Library, AnswerEngine, AskQueue), so answers match the phone word for word.
 */
class AppState(
    private val store: SqliteStore,
    private val originals: Originals,
    val settings: Settings,
    val usage: Usage,
    private val pdf: PdfTextSource = PdfTextSource { b -> PdfBoxTextSource().read(b) },
    private val main: CoroutineDispatcher = Dispatchers.Main,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + main),
) {
    private val libraryId = "personal"
    private val library = Library(libraryId, store)
    private val folderBook = Folders(libraryId, store)
    private val nicknameBook = Nicknames(libraryId, store)
    private val engine = AnswerEngine(library)
    private val queue = AskQueue(engine)

    var dark by mutableStateOf(settings.dark); private set
    fun updateDark(on: Boolean) { dark = on; settings.dark = on }

    var shareUsage by mutableStateOf(usage.enabled); private set
    fun updateShareUsage(on: Boolean) { usage.setEnabled(on); shareUsage = usage.enabled }

    var documents by mutableStateOf<List<DocumentRevision>>(emptyList()); private set
    var folders by mutableStateOf<List<Folder>>(emptyList()); private set
    var nicknames by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var current by mutableStateOf<Scope>(Scope.All); private set
    val chat = mutableStateListOf<ChatTurn>()
    val imports = mutableStateListOf<ImportStatus>()
    var history by mutableStateOf<List<ChatSummary>>(emptyList()); private set
    val working = mutableStateMapOf<String, Boolean>()

    private var chatGen = 0

    init {
        refresh()
        loadChat()
    }

    // ------------------------------------------------------------------ library

    private fun refresh() {
        documents = library.documents.sortedByDescending { it.importedAtMillis }
        folderBook.sync(documents.map { it.docId }.toSet())
        folders = folderBook.all
        nicknameBook.sync(documents.map { it.docId }.toSet())
        nicknames = nicknameBook.all
        if (!exists(current)) current = Scope.All
    }

    fun title(doc: DocumentRevision): String = displayTitle(doc.name)

    /** The name shown in lists: the nickname when set, else the title. The original file name never changes. */
    fun shownName(doc: DocumentRevision): String = nicknames[doc.docId] ?: title(doc)

    /** Files for @ (by nickname or title) and stacks for # (by name). */
    fun mentionables(): List<Mentionable> =
        documents.map { Mentionable(it.docId, title(it), nicknames[it.docId]) } +
            folders.map { Mentionable("stack:${it.id}", it.name, null, it.docIds.toSet()) }

    /** Why a nickname can't be used, or null when it can. The rules are the engine's (shared with Android). */
    fun nicknameProblem(docId: String, nickname: String): String? {
        val clean = Nicknames.clean(nickname) ?: return null
        if (clean.length > Nicknames.MAX) return "Keep it under ${Nicknames.MAX} characters."
        if (!clean.all { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' || it == '.' }) return "Use letters, numbers, spaces, dots, dashes or underscores."
        return if (nicknames.any { (id, n) -> id != docId && n.equals(clean, ignoreCase = true) }) "Another file already has this nickname." else null
    }

    fun setNickname(docId: String, nickname: String?) {
        scope.launch(io) {
            runCatching { nicknameBook.set(docId, nickname) }
            withContext(main) { refresh() }
        }
    }

    fun importFiles(files: List<File>) = files.forEach { f -> importOne(f.name) { f.readBytesChecked() } }

    fun importText(name: String, text: String) {
        val fileName = name.trim().ifEmpty { "Pasted text" }.let { if (it.lowercase().endsWith(".txt")) it else "$it.txt" }
        importOne(fileName) { text.toByteArray(Charsets.UTF_8) }
    }

    private fun importOne(name: String, read: () -> ByteArray) {
        val pos = imports.size
        imports += ImportStatus(name, "Reading", null)
        scope.launch(io) {
            val status = try {
                val bytes = read()
                val extracted = if (name.lowercase().endsWith(".txt")) TxtExtractor.extract(name, bytes) else Importer.extract(name, bytes, pdf)
                when (val r = library.add(extracted)) {
                    is CommitResult.Committed -> {
                        runCatching { originals.save(r.revision.docId, bytes) }
                        usage.record("import_success")
                        ImportStatus(name, "Added", true, r.revision.notes.warnings.joinToString(" ").ifBlank { null })
                    }
                    is CommitResult.Rejected -> ImportStatus(name, "Not added", false, r.reason)
                }
            } catch (e: ImportException) {
                ImportStatus(name, "Not added", false, e.reason)
            } catch (e: OutOfMemoryError) {
                ImportStatus(name, "Not added", false, "The file is too large to read.")
            } catch (e: Exception) {
                ImportStatus(name, "Not added", false, "Something went wrong while reading the file.")
            }
            withContext(main) {
                if (pos < imports.size) imports[pos] = status
                refresh()
            }
        }
    }

    fun dismissImports() { imports.removeAll { it.ok != null } }

    fun delete(docId: String) {
        scope.launch(io) {
            library.delete(docId)
            originals.delete(docId)
            withContext(main) { refresh(); loadChat() }
        }
    }

    // ------------------------------------------------------------------ stacks

    fun createStack(name: String, docIds: Collection<String>) = editStacks { it.create(name, docIds) }
    fun renameStack(id: String, name: String) = editStacks { it.rename(id, name) }
    fun addToStack(id: String, docIds: Collection<String>) = editStacks { it.add(id, docIds) }
    fun removeFromStack(id: String, docIds: Collection<String>) = editStacks { it.remove(id, docIds) }
    fun deleteStack(id: String) = editStacks { it.delete(id) }
    fun suggestStackName(): String = folderBook.suggestName()

    private fun editStacks(change: (Folders) -> Unit) {
        scope.launch(io) {
            change(folderBook)
            withContext(main) { refresh() }
        }
    }

    // ------------------------------------------------------------------ scope and chat

    private fun exists(s: Scope): Boolean = when (s) {
        Scope.All -> true
        is Scope.InStack -> folders.any { it.id == s.folderId }
        is Scope.OneDocument -> documents.any { it.docId == s.docId }
    }

    private fun idsOf(s: Scope): Set<String>? = when (s) {
        Scope.All -> null
        is Scope.InStack -> folders.firstOrNull { it.id == s.folderId }?.docIds?.toSet()
        is Scope.OneDocument -> setOf(s.docId)
    }

    fun label(s: Scope = current): String = when (s) {
        Scope.All -> "All of My Space"
        is Scope.InStack -> folders.firstOrNull { it.id == s.folderId }?.name ?: "All of My Space"
        is Scope.OneDocument -> documents.firstOrNull { it.docId == s.docId }?.let(::shownName) ?: "All of My Space"
    }

    fun choose(s: Scope) {
        if (s == current) return
        current = s
        engine.newConversation()
        loadChat()
        if (s is Scope.OneDocument) usage.record("reading_open")
    }

    private fun loadChat() {
        val key = scopeKey(current)
        val gen = ++chatGen
        chat.clear()
        scope.launch(io) {
            val turns = runCatching { store.loadChat(libraryId, key) }.getOrDefault(emptyList()).map { t ->
                val a = t.answerJson?.let(ChatCodec::decode)
                ChatTurn(t.question, a, t.seq, t.askedAtMillis, if (a == null) TurnState.FAILED else TurnState.DONE)
            }
            withContext(main) {
                if (gen == chatGen && scopeKey(current) == key) {
                    val fresh = chat.filter { c -> turns.none { it.seq == c.seq } }
                    chat.clear(); chat.addAll((turns + fresh).sortedBy { it.seq })
                }
            }
        }
    }

    fun loadHistory() {
        scope.launch(io) {
            val h = runCatching { store.chatSummaries(libraryId) }.getOrDefault(emptyList()).filter { s -> scopeOfKey(s.scopeKey)?.let(::exists) == true }
            withContext(main) { history = h }
        }
    }

    /** A fresh chat in the same place; saved history stays. */
    fun newChat() { chatGen++; chat.clear(); engine.newConversation() }

    fun clearChat(s: Scope = current) {
        val key = scopeKey(s)
        if (s == current) { chatGen++; chat.clear(); engine.newConversation() }
        history = history.filter { it.scopeKey != key }
        scope.launch(io) { store.clearChat(libraryId, key) }
    }

    /** Asks a question. Files named with @ narrow this one question to them. */
    fun ask(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val resolved = Mentions.resolve(t, mentionables())
        if (resolved.docIds.isNotEmpty() && resolved.question.isBlank()) return
        val seq = maxOf((chat.maxOfOrNull { it.seq } ?: 0L) + 1, System.currentTimeMillis())
        val turn = ChatTurn(t, null, seq, mentioned = resolved.docIds.toList())
        chat += turn
        answer(turn, resolved)
    }

    fun retry(seq: Long) {
        val i = chat.indexOfFirst { it.seq == seq }.takeIf { it >= 0 } ?: return
        val t = chat[i].copy(answer = null, state = TurnState.THINKING)
        chat[i] = t
        answer(t, Mentions.resolve(t.question, mentionables()))
    }

    private fun answer(turn: ChatTurn, resolved: Mentions.Resolved) {
        val key = scopeKey(current)
        val ids = resolved.docIds.takeIf { it.isNotEmpty() } ?: idsOf(current)
        val gen = chatGen
        scope.launch(work) {
            runCatching { store.saveTurn(libraryId, key, StoredTurn(turn.seq, turn.askedAtMillis, turn.question, null)) }
            val a = queue.ask(resolved.question, ids, stillWanted = { gen == chatGen }, sourcesVersion = { library.generation })
            if (gen != chatGen) return@launch
            if (a != null) {
                runCatching { store.saveTurn(libraryId, key, StoredTurn(turn.seq, turn.askedAtMillis, turn.question, ChatCodec.encode(a))) }
                usage.record("question_" + a.outcome.name.lowercase())
            }
            withContext(main) {
                val i = chat.indexOfFirst { it.seq == turn.seq }
                if (i >= 0 && scopeKey(current) == key) chat[i] = turn.copy(answer = a, state = if (a == null) TurnState.FAILED else TurnState.DONE)
            }
        }
    }

    fun sourceOpened() = usage.record("source_open")

    fun document(docId: String): DocumentRevision? = library.find(docId)

    private fun File.readBytesChecked(): ByteArray {
        if (length() > Limits.MAX_FILE_BYTES) throw ImportException("The file is larger than 50 MB and cannot be added.")
        return readBytes()
    }
}
