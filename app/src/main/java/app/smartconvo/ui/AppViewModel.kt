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
import app.smartconvo.data.ChatCodec
import app.smartconvo.data.ChatSummary
import app.smartconvo.data.PdfBoxTextSource
import app.smartconvo.ocr.PageOcr
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.data.StoredTurn
import app.smartconvo.data.SqliteLibraryStore
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.TxtExtractor
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.Folders
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Mentions
import app.smartconvo.engine.library.Nicknames
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.ChatMessage
import app.smartconvo.engine.qa.ChatMessages
import app.smartconvo.engine.structure.Corrections
import app.smartconvo.engine.structure.DocMap
import app.smartconvo.security.Originals
import app.smartconvo.security.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** The library the app opens. One for now (the Merchant side was removed); kept as a type so profiles can return. */
enum class Mode(val libraryId: String, val title: String) {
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

enum class TurnState { THINKING, DONE, FAILED }

/** One question and its answer. [seq] orders turns in the saved history; [askedAtMillis] drives day dividers. */
data class ChatTurn(
    val question: String,
    val answer: AnswerRecord?,
    val seq: Long = 0,
    val askedAtMillis: Long = System.currentTimeMillis(),
    val state: TurnState = if (answer == null) TurnState.THINKING else TurnState.DONE,
    /** Home only: the file or stack picked with @ or # for this one question ("@bank"), shown on the bubble. */
    val mention: String? = null,
    val target: Scope? = null,
) {
    /** The turn as role + typed-part messages: what the history, the voice and the device read. */
    val messages: List<ChatMessage> get() = ChatMessages.turn(question, answer)
}

/** The key a scope's chat history is saved under (per profile). Folder names never appear in it. */
fun scopeKey(s: Scope): String = when (s) {
    Scope.All -> "all"
    Scope.Loose -> "library"
    is Scope.InFolder -> "folder:${s.folderId}"
    is Scope.OneDocument -> "doc:${s.docId}"
}

fun scopeOfKey(k: String): Scope? = when {
    k == "all" -> Scope.All
    k == "library" -> Scope.Loose
    k.startsWith("folder:") -> Scope.InFolder(k.removePrefix("folder:"))
    k.startsWith("doc:") -> Scope.OneDocument(k.removePrefix("doc:"))
    else -> null
}

/** Shown when an image file is shared or picked: photos come in through Camera, which keeps the full-size page. */
internal const val PHOTO_NOT_TAKEN = "Photos aren't imported as files. To read a paper page, use Camera in dore. Scans inside PDFs are read as usual."

/**
 * One file being added. [stage] walks through [ImportStage]; [step] is how far the current stage is (0..1) and
 * [stepNote] what it is doing ("page 3 of 8"). [ok] is null while working, then true (added) or false (not added).
 */
data class ImportStatus(
    val name: String, val state: String, val ok: Boolean?, val detail: String? = null,
    val stage: ImportStage = ImportStage.UPLOAD, val step: Float = 0f, val stepNote: String? = null,
    val scanned: Boolean = false,
    /** Started by dore itself (a followed folder's rescan), not by the person: no upload drawer for it. */
    val auto: Boolean = false,
)

/** The named steps shown on the progress card. SCAN only appears for pages that need OCR. */
enum class ImportStage(val title: String, val working: String) {
    UPLOAD("Upload", "Uploading"),
    READ("Read pages", "Reading the pages"),
    SCAN("Scan text", "Scanning the text"),
    INDEX("Index", "Indexing for answers"),
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SqliteLibraryStore(app)
    private val pageOcr = PageOcr(app)
    /** Encrypted copies of the imported files, for View. */
    val originals = Originals(app).also { it.clearViewCopies() }
    // Typed text first; pages that are scans are then read on the phone by OCR.
    private val prefs = app.getSharedPreferences("settings", 0)

    /** Light by default whatever the phone's setting; dark only when chosen in Settings. */
    /** Theme: "system" (follow the phone), "light" or "dark". Earlier builds kept a dark on/off switch. */
    var theme by mutableStateOf(prefs.getString("theme", null) ?: if (prefs.contains("dark")) (if (prefs.getBoolean("dark", false)) "dark" else "light") else "system"); private set
    fun updateTheme(t: String) { theme = t; prefs.edit().putString("theme", t).apply(); ThemeAtLaunch.apply(getApplication(), t) }

    /** Settings: read answers aloud, sources under answers, the testing view, text size. */
    var readAloud by mutableStateOf(prefs.getBoolean("read_aloud", false)); private set
    fun updateReadAloud(on: Boolean) { readAloud = on; prefs.edit().putBoolean("read_aloud", on).apply() }
    var showSources by mutableStateOf(prefs.getBoolean("show_sources", true)); private set
    fun updateShowSources(on: Boolean) { showSources = on; prefs.edit().putBoolean("show_sources", on).apply() }
    var showWhatDoreRead by mutableStateOf(prefs.getBoolean("show_what_dore_read", false)); private set
    fun updateShowWhatDoreRead(on: Boolean) { showWhatDoreRead = on; prefs.edit().putBoolean("show_what_dore_read", on).apply() }
    /** Spotlight: the cited page of a PDF behind its chat, with the source lit. On unless turned off in Settings. */
    var spotlight by mutableStateOf(prefs.getBoolean("spotlight", true)); private set
    fun updateSpotlight(on: Boolean) { spotlight = on; prefs.edit().putBoolean("spotlight", on).apply() }
    /** Chat view: where an answer came from (page, paragraph, lines) under each answer in a single file's chat.
     *  Off by default while Spotlight shows the page; always on while Spotlight is off, so a source is never hidden. */
    var showWherePref by mutableStateOf(prefs.getBoolean("show_where", false)); private set
    val showWhere: Boolean get() = !spotlight || showWherePref
    fun updateShowWhere(on: Boolean) { showWherePref = on; prefs.edit().putBoolean("show_where", on).apply() }

    /** Home keywords, saved on this phone and sent only to search posts (see Keywords). Empty until the person picks some. */
    var keywords by mutableStateOf(prefs.getString("keywords", "").orEmpty().split('\n').filter { it.isNotBlank() }); private set
    fun updateKeywords(list: List<String>) { keywords = list.take(Keywords.MAX); prefs.edit().putString("keywords", keywords.joinToString("\n")).apply() }
    /** The welcome guide has been seen on this phone (new accounts and first sign-in here see it once). */
    var welcomed by mutableStateOf(prefs.getBoolean("welcomed", false)); private set
    fun finishWelcome() { welcomed = true; welcomeReplay = false; prefs.edit().putBoolean("welcomed", true).apply() }
    /** Settings > Welcome guide: shows it again now (not saved, so it isn't forced on the next start). */
    var welcomeReplay by mutableStateOf(false); private set
    fun replayWelcome() { welcomeReplay = true; welcomed = false }
    var speechRate by mutableStateOf(prefs.getFloat("speech_rate", 1.0f)); private set
    fun updateSpeechRate(r: Float) { speechRate = r; prefs.edit().putFloat("speech_rate", r).apply() }
    /** dore's voice language (speaking and listening), e.g. "en-IN", "hi-IN", "te-IN". The app's own text follows the phone. */
    var voiceLanguage by mutableStateOf(prefs.getString("voice_language", "en-IN") ?: "en-IN"); private set
    fun updateVoiceLanguage(tag: String) { voiceLanguage = tag; prefs.edit().putString("voice_language", tag).apply() }
    var textScale by mutableStateOf(prefs.getFloat("text_scale", 1.0f)); private set
    fun updateTextScale(r: Float) { textScale = r; prefs.edit().putFloat("text_scale", r).apply() }

    // ---- Reading and listening (read along, resume, bookmarks, appearance, voice, pronunciations).
    private val reading = app.getSharedPreferences("reading", 0) // appearance only; reading data is in the database
    /** An installed voice chosen in Settings (its system name), or null for dore's pick (the best offline voice). */
    var voiceName by mutableStateOf(prefs.getString("voice_name", null)); private set
    fun updateVoiceName(name: String?) { voiceName = name; prefs.edit().putString("voice_name", name).apply(); track(app.smartconvo.communities.Event.VOICE_CHOSEN) }
    /** Reader text size in sp, line spacing (1.3..1.9) and page tone ("theme", "paper", "sepia", "night"). */
    var readerTextSize by mutableStateOf(reading.getFloat("text_size", 16f)); private set
    var readerSpacing by mutableStateOf(reading.getFloat("spacing", 1.6f)); private set
    var readerTone by mutableStateOf(reading.getString("tone", "theme") ?: "theme"); private set
    fun updateReaderLook(size: Float = readerTextSize, spacing: Float = readerSpacing, tone: String = readerTone) {
        readerTextSize = size; readerSpacing = spacing; readerTone = tone
        reading.edit().putFloat("text_size", size).putFloat("spacing", spacing).putString("tone", tone).apply()
    }
    /**
     * Reading data lives in the library database under the profile and the file (SqliteLibraryStore v6):
     * where Listen and the reader stopped, bookmarks, and the profile's "Say it like this" list. Loaded with
     * the library (refresh), written straight through, and deleted with the file or the account.
     */
    private var places by mutableStateOf<Map<String, SqliteLibraryStore.Place>>(emptyMap())
    private var marks by mutableStateOf<Map<String, Set<Int>>>(emptyMap())
    /** "Say it like this": whole words the voice should say differently ("GST" → "G S T"). */
    var pronunciations by mutableStateOf<Map<String, String>>(emptyMap()); private set
    private fun loadReading() {
        val libId = libraryId
        val revisions = documents.associate { it.docId to it.revision }
        viewModelScope.launch(Dispatchers.IO) {
            val p = runCatching { store.loadPlaces(libId, revisions) }.getOrDefault(emptyMap())
            val m = runCatching { store.loadBookmarks(libId, revisions) }.getOrDefault(emptyMap())
            val say = runCatching { store.loadPronunciations(libId) }.getOrDefault(emptyMap())
            withContext(Dispatchers.Main) { if (libId == libraryId) { places = p; marks = m; pronunciations = say } }
        }
    }
    private fun revisionOf(docId: String): Int? = documents.firstOrNull { it.docId == docId }?.revision
    private fun writePlace(docId: String, change: (SqliteLibraryStore.Place) -> SqliteLibraryStore.Place) {
        val rev = revisionOf(docId) ?: return
        val now = change(places[docId] ?: SqliteLibraryStore.Place(null, null))
        if (now == places[docId]) return
        places = places + (docId to now)
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) { runCatching { store.savePlace(libId, docId, rev, now) } }
    }
    fun updatePronunciations(p: Map<String, String>) {
        val clean = p.mapKeys { it.key.trim() }.mapValues { it.value.trim() }.filter { it.key.isNotEmpty() && it.value.isNotEmpty() }
        pronunciations = clean
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) { runCatching { store.savePronunciations(libId, clean) } }
        track(app.smartconvo.communities.Event.PRONUNCIATIONS_SAVED)
    }
    /** Where Listen stopped in a file (part index) and where reading stopped (block ordinal). */
    fun listenPlace(docId: String): Int = places[docId]?.listenPart ?: 0
    fun saveListenPlace(docId: String, part: Int) = writePlace(docId) { it.copy(listenPart = part) }
    fun readPlace(docId: String): Int? = places[docId]?.readOrdinal
    fun saveReadPlace(docId: String, ordinal: Int) = writePlace(docId) { it.copy(readOrdinal = ordinal) }
    /** Bookmarked passages of a file, by block ordinal. */
    val bookmarkVersion: Int get() = marks.hashCode()
    fun bookmarks(docId: String): Set<Int> = marks[docId].orEmpty()
    fun toggleBookmark(docId: String, ordinal: Int) {
        val rev = revisionOf(docId) ?: return
        val on = ordinal !in bookmarks(docId)
        marks = marks + (docId to (if (on) bookmarks(docId) + ordinal else bookmarks(docId) - ordinal))
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) { runCatching { store.setBookmark(libId, docId, rev, ordinal, on) } }
        if (on) track(app.smartconvo.communities.Event.BOOKMARK_ADD)
    }
    /** An opt-in usage event (fixed name only; see design/analytics.json). */
    fun track(e: app.smartconvo.communities.Event) = app.smartconvo.communities.CommunitiesEntry.event(e)

    /** The name the greeting uses (from the profile, or the Google account), set at setup. */
    /**
     * Where files are kept, chosen on the setup page (DPDP: no default, nothing preselected). "phone" or "cloud";
     * null until chosen. Cloud backup is not switched on in 0.9.0: choosing it is remembered and nothing is uploaded.
     */
    var keepFiles by mutableStateOf(prefs.getString(if ((prefs.getString("library_id", "personal") ?: "personal") == "personal") "keep_files" else "keep_files_" + prefs.getString("library_id", ""), null)); private set
    fun updateKeepFiles(where: String) { keepFiles = where; prefs.edit().putString(key("keep_files"), where).apply() }
    /** A file or stack picked outside dore (a stack's Ask in My Space): dore shows it as the chip for the next question. */
    var pendingTarget by mutableStateOf<Scope?>(null)
    var displayName by mutableStateOf(prefs.getString(if ((prefs.getString("library_id", "personal") ?: "personal") == "personal") "display_name" else "display_name_" + prefs.getString("library_id", ""), "") ?: ""); private set
    fun updateDisplayName(n: String) { displayName = n.trim(); prefs.edit().putString(key("display_name"), displayName).apply() }

    var mode by mutableStateOf<Mode?>(Mode.PERSONAL)
        private set
    var documents by mutableStateOf<List<DocumentRevision>>(emptyList()); private set
    var textBytes by mutableStateOf(0L); private set
    var busy by mutableStateOf(false); private set
    /** Voice device link. Not connected until the device integration is wired in; no Bluetooth code yet. */
    val imports = mutableStateListOf<ImportStatus>()
    /** Where the files being added now start in [imports]; the progress card counts only these. */
    var batchStart by mutableStateOf(0); private set
    var folders by mutableStateOf<List<Folder>>(emptyList()); private set
    /** Nicknames by document id (the file names themselves never change). */
    var nicknames by mutableStateOf<Map<String, String>>(emptyMap()); private set
    private var nicknameBook: Nicknames? = null
    var scope by mutableStateOf<Scope>(Scope.Loose); private set
    val chat = mutableStateListOf<ChatTurn>()
    /** Past conversations in this profile, newest first (filled when the history sheet opens). */
    var history by mutableStateOf<List<ChatSummary>>(emptyList()); private set

    private var library: Library? = null
    /** The person's own fixes to key facts, sealed on the phone; every earlier value is kept for undo. */
    private val corrections = Corrections().also { c ->
        runCatching { Vault.get(app).open(prefs.getString("corrections", null)) }.getOrNull()?.let(c::load)
    }
    /** Bumped when a fact is corrected, so screens showing facts read them again. */
    var factsVersion by mutableStateOf(0); private set

    fun keyFacts(doc: DocumentRevision): List<DocMap.Fact> =
        DocMap.digest(doc, corrections).facts.filter { it.citation != null || it.corrected }

    fun factHistory(doc: DocumentRevision, label: String): List<String> = corrections.history(doc.docId, label)

    fun correctFact(doc: DocumentRevision, label: String, value: String) {
        if (value.isBlank()) return
        corrections.correct(doc.docId, label, value); saveCorrections()
    }

    fun undoFact(doc: DocumentRevision, label: String) { corrections.undo(doc.docId, label); saveCorrections() }

    private fun saveCorrections() {
        val sealed = Vault.get(getApplication()).seal(corrections.save())
        prefs.edit().putString("corrections", sealed).apply()
        factsVersion++
    }
    private var folderBook: Folders? = null
    private var engine: AnswerEngine? = null

    /**
     * Whose My Space is open. Files, chats, stacks and nicknames are kept per account, so a second account on the
     * same phone never sees the first one's. The first account to sign in keeps the library that was here before
     * accounts ("personal"); the offline build always uses it.
     */
    var libraryId by mutableStateOf(prefs.getString("library_id", "personal") ?: "personal"); private set
    /** Per-account settings: the first library keeps the old keys, so nothing is lost on upgrade. */
    private fun key(k: String) = if (libraryId == "personal") k else "${k}_$libraryId"

    /** Set when the files on this phone couldn't be opened; Home shows it with a Retry button instead of loading forever. */
    var loadError by mutableStateOf<String?>(null); private set

    // Must come after every state that open() touches (loadError above): Kotlin sets properties in file order, and a
    // property declared below this block is still null while it runs, which crashed the app at start (0.9.8 smoke test).
    init {
        mode?.let { open(it) }
    }

    /** Called when the signed-in account changes (null: signed out). Reopens My Space for that account. */
    fun useAccount(uid: String?) {
        if (uid == null) {
            library = null; engine = null; documents = emptyList(); chat.clear(); history = emptyList()
            return
        }
        val owner = prefs.getString("personal_owner", null) ?: uid.also { prefs.edit().putString("personal_owner", it).apply() }
        val id = if (owner == uid) "personal" else "u_" + uid.filter(Char::isLetterOrDigit).take(28)
        if (id == libraryId && (library != null || busy)) return
        libraryId = id
        prefs.edit().putString("library_id", id).apply()
        keepFiles = prefs.getString(key("keep_files"), null)
        displayName = prefs.getString(key("display_name"), "") ?: ""
        watchedFolders = prefs.getStringSet(key("watched_folders"), emptySet()).orEmpty().toList()
        seenFiles.clear(); seenFiles.addAll(prefs.getStringSet(key("seen_files"), emptySet()).orEmpty())
        open(Mode.PERSONAL)
    }

    /** Delete account: this account's files, originals, chats, stacks and settings on the phone go too. */
    fun wipeThisAccount() {
        val lib = library
        val ids = documents.map { it.docId }
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) {
            ids.forEach { id -> runCatching { lib?.delete(id) }; runCatching { originals.delete(id) } }
            runCatching { store.chatSummaries(libId) }.getOrDefault(emptyList()).forEach { store.clearChat(libId, it.scopeKey) }
            runCatching { folderBook?.all?.forEach { folderBook?.delete(it.id) } }
            runCatching { store.savePronunciations(libId, emptyMap()) }
            watchedFolders.forEach { runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(android.net.Uri.parse(it), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            prefs.edit().apply { listOf("keep_files", "display_name", "watched_folders", "seen_files").forEach { remove(key(it)) } }.apply()
            if (libId == "personal") prefs.edit().remove("personal_owner").apply()
            withContext(Dispatchers.Main) { useAccount(null) }
        }
    }

    /** Tries opening this phone's files again after [loadError]. */
    fun retryOpen() { if (!busy) open(Mode.PERSONAL) }

    private fun open(m: Mode) {
        busy = true; loadError = null
        chat.clear(); imports.clear(); batchStart = 0
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val lib = Library(libId, store)
                val book = Folders(libId, store)
                val names = Nicknames(libId, store)
                runCatching { removeOldModelFiles() }
                val eng = AnswerEngine(lib, corrections = corrections)
                withContext(Dispatchers.Main) {
                    library = lib; engine = eng; folderBook = book; nicknameBook = names; scope = Scope.Loose
                    refresh(); busy = false
                    loadChat()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Without this the launch mark stayed on screen forever with no way out.
                android.util.Log.e("dore", "Opening the library failed", e)
                withContext(Dispatchers.Main) {
                    loadError = "dore couldn't open your files on this phone. Your files are still here."
                    busy = false
                }
            }
        }
    }

    /**
     * 0.9.3 has no on-device models. Phones updated from 0.9.2 still hold the copied MiniLM/MobileBERT files and
     * the passage vectors (tens of MB); remove them once. Documents and chats are not touched.
     */
    private fun removeOldModelFiles() {
        val app = getApplication<Application>()
        listOf("minilm", "mobilebert").forEach { runCatching { java.io.File(app.noBackupFilesDir, it).deleteRecursively() } }
        runCatching { app.deleteDatabase("vectors.db") }
    }

    private fun refresh() {
        val lib = library ?: return
        documents = lib.documents
        textBytes = lib.textBytes
        folderBook?.let { book ->
            book.sync(documents.map { it.docId }.toSet())
            folders = book.all
        }
        nicknameBook?.let { book ->
            book.sync(documents.map { it.docId }.toSet())
            nicknames = book.all
        }
        applyScope()
        loadReading()
    }

    // ------------------------------------------------------------------ folders and scope

    /** The documents the current scope covers, or null for all. A removed folder or document falls back to all. */
    private fun scopeDocIds(): Set<String>? = when (val s = scope) {
        Scope.All -> null
        // The Library asks every document: with Stacks a document can sit in several stacks, so "outside" means nothing.
        Scope.Loose -> null
        is Scope.InFolder -> folders.firstOrNull { it.id == s.folderId }?.docIds?.toSet()
        is Scope.OneDocument -> setOf(s.docId).takeIf { documents.any { d -> d.docId == s.docId } }
    }

    private fun applyScope() {
        val ids = scopeDocIds()
        if (ids == null && scope != Scope.All && scope != Scope.Loose) scope = Scope.Loose
        val eng = engine ?: return
        // Files are read and tagged now, in the background, so the first question finds the work done.
        viewModelScope.launch(Dispatchers.Default) {
            eng.setScope(ids)
            runCatching { eng.prepare() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; android.util.Log.w("dore", "Preparing files failed; the first question will do it", it) }
        }
    }

    /** Sets (blank clears) a file's nickname. Returns a message for the person when it can't be saved. */
    fun setNickname(docId: String, nickname: String): String? {
        val book = nicknameBook ?: return "Your files are still opening. Try again in a moment."
        val result = book.set(docId, nickname)
        nicknames = book.all
        return when (result) {
            is Nicknames.Result.Saved -> null
            is Nicknames.Result.Invalid -> result.reason
            is Nicknames.Result.Taken -> "\"${Nicknames.clean(nickname)}\" is already the nickname of " +
                (documents.firstOrNull { it.docId == result.docId }?.name?.let(::displayTitle) ?: "another file") + "."
        }
    }

    /** What "/" (files, by short name or name) or "#" (stacks) can call up while typing a question. */
    fun mentionSuggestions(token: Mentions.Token): List<Pair<Scope, Mentions.Candidate>> {
        val scopes = mutableMapOf<String, Scope>()
        val candidates = if (token.sigil == '/') documents.map { d ->
            val nick = nicknames[d.docId]
            val title = displayTitle(d.name)
            scopes[d.docId] = Scope.OneDocument(d.docId)
            Mentions.Candidate(d.docId, nick ?: title, if (nick != null) title else null, listOfNotNull(nick, title, d.name))
        } else folders.map { f ->
            scopes[f.id] = Scope.InFolder(f.id)
            Mentions.Candidate(f.id, f.name, "${f.docIds.size} files", listOf(f.name))
        }
        return Mentions.suggest(token.query, candidates).map { scopes.getValue(it.id) to it }
    }

    /** "@bank" for a file (its nickname, else its title), the stack's name for a stack. */
    fun mentionLabel(s: Scope): String? = when (s) {
        is Scope.OneDocument -> nicknames[s.docId] ?: documents.firstOrNull { it.docId == s.docId }?.let { displayTitle(it.name) }
        is Scope.InFolder -> folders.firstOrNull { it.id == s.folderId }?.name
        else -> null
    }

    private fun idsOf(s: Scope): Set<String>? = when (s) {
        Scope.All, Scope.Loose -> null
        is Scope.InFolder -> folders.firstOrNull { it.id == s.folderId }?.docIds?.toSet()
        is Scope.OneDocument -> setOf(s.docId)
    }

    /** A saved home question "@bank what's my balance": the file it was asked in, its label, the question. */
    internal fun parseMention(stored: String): Triple<Scope?, String?, String> {
        val m = Regex("^([/@#])(\\S+(?: \\S+){0,5}?) (.+)$").find(stored) ?: return Triple(null, null, stored)
        val (sigil, label, rest) = m.destructured
        val target = if (sigil == "/" || sigil == "@") documents.firstOrNull { (nicknames[it.docId] ?: displayTitle(it.name)) == label }?.let { Scope.OneDocument(it.docId) }
            else folders.firstOrNull { it.name == label }?.let { Scope.InFolder(it.id) }
        return if (target == null) Triple(null, null, stored) else Triple(target, label, rest)
    }

    fun chooseScope(s: Scope) {
        if (s == scope) return
        scope = s
        engine?.newConversation()
        applyScope()
        loadChat()
    }

    // ------------------------------------------------------------------ chat history

    /** Shows the saved chat for the current scope. A question cut off by closing the app shows as failed, with Retry. */
    /** Bumped whenever the visible chat is replaced or cleared, so a slow load never brings back old turns. */
    private var chatGen = 0

    /** A question found by My Space search: the chat it is in and the question as asked. */
    data class ChatHit(val scope: Scope, val question: String, val atMillis: Long)

    /**
     * My Space search over this profile's saved chats: every question asked (not only the last), newest first, with
     * the chat it belongs to. Read from the phone's own chat store; nothing leaves the phone.
     */
    suspend fun searchChats(query: String, limit: Int = 30): List<ChatHit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val lib = libraryId
        val places = history
        return withContext(Dispatchers.IO) {
            places.flatMap { h ->
                val s = scopeOfKey(h.scopeKey) ?: return@flatMap emptyList()
                val inPlace = scopeLabel(s).lowercase().contains(q)
                runCatching { store.loadChat(lib, h.scopeKey) }.getOrDefault(emptyList())
                    .filter { inPlace || it.question.lowercase().contains(q) }
                    .map { ChatHit(s, parseMention(it.question).third, it.askedAtMillis) }
            }.sortedByDescending { it.atMillis }.take(limit)
        }
    }

    private fun loadChat() {
        val lib = libraryId
        val key = scopeKey(scope)
        val gen = ++chatGen
        chat.clear()
        viewModelScope.launch(Dispatchers.IO) {
            val turns = runCatching { store.loadChat(lib, key) }.getOrDefault(emptyList()).map { t ->
                val a = t.answerJson?.let(ChatCodec::decode)
                val (target, label, question) = parseMention(t.question)
                ChatTurn(question, a, t.seq, t.askedAtMillis, if (a == null) TurnState.FAILED else TurnState.DONE, mention = label, target = target)
            }
            withContext(Dispatchers.Main) {
                if (gen == chatGen && scopeKey(scope) == key && libraryId == lib) {
                    // Questions asked while the history was loading stay, after the saved ones.
                    val fresh = chat.filter { c -> turns.none { it.seq == c.seq } }
                    chat.clear(); chat.addAll((turns + fresh).sortedBy { it.seq })
                }
            }
        }
    }

    fun loadHistory() {
        val lib = libraryId
        viewModelScope.launch(Dispatchers.IO) {
            val h = runCatching { store.chatSummaries(lib) }.getOrDefault(emptyList())
                .filter { s -> scopeOfKey(s.scopeKey)?.let { exists(it) } == true }
            withContext(Dispatchers.Main) { history = h }
        }
    }

    private fun exists(s: Scope): Boolean = when (s) {
        Scope.All, Scope.Loose -> true
        is Scope.InFolder -> folders.any { it.id == s.folderId }
        is Scope.OneDocument -> documents.any { it.docId == s.docId }
    }

    /** Deletes the saved chat of [s] (the current scope by default). */
    fun clearChat(s: Scope = scope) {
        val lib = libraryId
        val key = scopeKey(s)
        if (s == scope) { chatGen++; chat.clear(); engine?.newConversation() }
        history = history.filter { it.scopeKey != key }
        viewModelScope.launch(Dispatchers.IO) { store.clearChat(lib, key) }
    }

    /** Deletes every saved chat in this profile; the documents stay. */
    fun clearAllChats() {
        val lib = libraryId
        chatGen++; chat.clear(); engine?.newConversation()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { store.chatSummaries(lib) }.getOrDefault(emptyList()).forEach { store.clearChat(lib, it.scopeKey) }
            withContext(Dispatchers.Main) { history = emptyList() }
        }
    }

    /** "All documents", the folder's name or the document's name, for the scope selector. */
    /** Documents the current scope covers, newest first. */

    fun scopeLabel(s: Scope = scope): String = when (s) {
        Scope.All -> "All documents"
        Scope.Loose -> "Library"
        is Scope.InFolder -> folders.firstOrNull { it.id == s.folderId }?.name ?: "All documents"
        is Scope.OneDocument -> nicknames[s.docId] ?: documents.firstOrNull { it.docId == s.docId }?.name?.let(::displayTitle) ?: "All documents"
    }

    /** Every stack the document is in (a document can be in several). */
    fun stacksOf(docId: String): List<Folder> = folders.filter { docId in it.docIds }

    fun suggestFolderName(): String = folderBook?.suggestName() ?: "New tag"

    private fun editFolders(change: (Folders) -> Unit) {
        val book = folderBook ?: return
        viewModelScope.launch(Dispatchers.IO) {
            change(book)
            withContext(Dispatchers.Main) { refresh() }
        }
    }

    fun createFolder(name: String, docIds: Collection<String>) = editFolders { it.create(name, docIds) }
    /** Makes a tag of [docIds] and, once saved, hands its id back (My Space "Ask together"). */
    fun createFolderThen(name: String, docIds: Collection<String>, then: (String) -> Unit) {
        val book = folderBook ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val f = book.create(name, docIds)
            withContext(Dispatchers.Main) { refresh(); then(f.id) }
        }
    }
    fun renameFolder(id: String, name: String) = editFolders { it.rename(id, name) }
    fun addToFolder(id: String, docIds: Collection<String>) = editFolders { it.add(id, docIds) }
    fun removeFromFolder(id: String, docIds: Collection<String>) = editFolders { it.remove(id, docIds) }
    fun deleteFolder(id: String) = editFolders { it.delete(id) }

    /** A place to open when the app is brought up from outside (Share or Open with: My Space). */
    var pendingPlace by mutableStateOf<Int?>(null)

    /**
     * Files shared or opened from another app. Image files are not taken (Bru, 18 Dec): a page is scanned with
     * Camera in dore, which keeps the full-size photo; scans inside PDFs are still read.
     */
    fun importShared(uris: List<Uri>) {
        val resolver = getApplication<Application>().contentResolver
        val (photos, files) = uris.partition { resolver.getType(it)?.startsWith("image/") == true }
        if (files.isNotEmpty()) import(files)
        photos.forEach { uri ->
            imports += ImportStatus(displayName(uri), "Not imported", false, PHOTO_NOT_TAKEN)
            app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.IMPORT_FAILED, mapOf("format" to "other", "reason" to "unsupported"))
        }
    }

    // ------------------------------------------------------------------ folders dore keeps up with

    /** Folders the person picked (Downloads, Documents, WhatsApp Documents…): dore imports new files from them. */
    var watchedFolders by mutableStateOf(prefs.getStringSet(key("watched_folders"), emptySet()).orEmpty().toList()); private set
    private val seenFiles: MutableSet<String> = prefs.getStringSet(key("seen_files"), emptySet()).orEmpty().toMutableSet()

    /** Adds a folder picked with the system folder picker and imports the files in it that dore can read. */
    fun watchFolder(tree: Uri) {
        val resolver = getApplication<Application>().contentResolver
        runCatching { resolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        watchedFolders = (watchedFolders + tree.toString()).distinct()
        prefs.edit().putStringSet(key("watched_folders"), watchedFolders.toSet()).apply()
        scanFolders()
    }

    /** Stops following a folder and gives its access back. Files already imported stay. */
    fun unwatchFolder(tree: String) {
        runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(tree), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        watchedFolders = watchedFolders - tree
        prefs.edit().putStringSet(key("watched_folders"), watchedFolders.toSet()).apply()
    }

    fun folderLabel(tree: String): String =
        Uri.decode(tree).substringAfterLast(':').substringAfterLast('/').ifEmpty { "Folder" }

    /** Looks through the followed folders (two levels deep) for readable files not seen before, and imports them. */
    fun scanFolders() {
        if (watchedFolders.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch(Dispatchers.IO) {
            val found = mutableListOf<Uri>()
            fun walk(tree: Uri, docId: String, depth: Int) {
                val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
                runCatching {
                    resolver.query(children, arrayOf(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    ), null, null, null)?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0); val mime = c.getString(1).orEmpty()
                            if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) { if (depth < 2) walk(tree, id, depth + 1); continue }
                            if (mime !in MIMES) continue
                            val key = id + "@" + c.getLong(2)
                            if (seenFiles.add(key)) found += android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        }
                    }
                }
            }
            for (t in watchedFolders) runCatching {
                val tree = Uri.parse(t)
                walk(tree, android.provider.DocumentsContract.getTreeDocumentId(tree), 0)
            }
            prefs.edit().putStringSet(key("seen_files"), seenFiles.toSet()).apply()
            if (found.isNotEmpty()) withContext(Dispatchers.Main) { import(found.take(50), auto = true) }
        }
    }

    fun import(uris: List<Uri>, replaceDocId: String? = null, auto: Boolean = false) {
        val resolver = getApplication<Application>().contentResolver
        for (uri in uris) importOne(displayName(uri), { fileSize(uri) }, { resolver.openInputStream(uri) }, replaceDocId, null, auto)
    }

    /** Imports a file that arrived as bytes (a community publication). [onDone] gets the new document id, or null. */
    fun importBytes(name: String, bytes: ByteArray, onDone: (String?) -> Unit) =
        importOne(name, { bytes.size.toLong() }, { bytes.inputStream() }, null, onDone)

    private fun importOne(name: String, sizeOf: () -> Long, open: () -> java.io.InputStream?, replaceDocId: String?, onDone: ((String?) -> Unit)?, auto: Boolean = false) {
        val lib = library ?: run { onDone?.invoke(null); return }
        if (imports.none { it.ok == null }) batchStart = imports.size
        run {
            val pos = imports.size
            imports += ImportStatus(name, "Uploading", null, auto = auto)
            // Progress for the card: posted to the main thread, never moving backwards past a finished file.
            fun stage(s: ImportStage, step: Float = 0f, note: String? = null) {
                viewModelScope.launch(Dispatchers.Main) {
                    val cur = imports.getOrNull(pos) ?: return@launch
                    if (cur.ok == null) imports[pos] = cur.copy(state = s.working, stage = s, step = step.coerceIn(0f, 1f), stepNote = note, scanned = cur.scanned || s == ImportStage.SCAN)
                }
            }
            viewModelScope.launch(Dispatchers.IO) {
                var newDocId: String? = null
                var facts: Map<String, String> = emptyMap()
                val status = try {
                    val size = sizeOf()
                    val bytes = open()?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        var shown = 0f
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            total += n
                            out.write(buf, 0, n)
                            if (size > 0) { val f = total.toFloat() / size; if (f - shown >= 0.1f) { shown = f; stage(ImportStage.UPLOAD, f) } }
                        }
                        out.toByteArray()
                    } ?: throw ImportException("The file could not be opened.")
                    stage(ImportStage.READ)
                    // Quick first pass: typed text only, so the document can be asked about in seconds. Scanned pages
                    // are read afterwards in the background and the document is updated in place.
                    val plain = runCatching { Importer.extract(name, bytes, PdfTextSource { b -> PdfBoxTextSource().read(b) }) }.getOrNull()
                    val scanLater = plain != null && plain.notes.skippedPages.isNotEmpty() && replaceDocId == null
                    val extracted = plain ?: run {
                        // Nothing typed to start from (a scan): read it now, page by page.
                        val source = PdfTextSource { b ->
                            val text = PdfBoxTextSource().read(b)
                            pageOcr.fill(b, text) { done, total -> stage(ImportStage.SCAN, done.toFloat() / total) }
                        }
                        Importer.extract(name, bytes, source)
                    }
                    stage(ImportStage.INDEX)
                    when (val r = if (replaceDocId != null) lib.replace(replaceDocId, extracted) else lib.add(extracted)) {
                        is CommitResult.Committed -> {
                            newDocId = r.revision.docId
                            facts = app.smartconvo.engine.extract.FileFacts.imported(r.revision)
                            // Keep the file itself (encrypted) so View shows the original; a failure here only costs that.
                            runCatching { originals.save(r.revision.docId, bytes) }
                            if (scanLater) readScansLater(r.revision.docId, name, bytes)
                            ImportStatus(
                                name, if (replaceDocId != null) "Replaced (revision ${r.revision.revision})" else "Imported", true,
                                (r.revision.notes.warnings + listOfNotNull(
                                    if (plain == null && pageOcr.hindiNotReady) "Some pages may be in Hindi, and Hindi reading is still downloading through Google Play services. Import the file again in a few minutes." else null,
                                )).joinToString(" ").ifBlank { null },
                            )
                        }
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
                    if (pos < imports.size) imports[pos] = status.copy(auto = auto)
                    refresh()
                    // With usage stats on: the kind of file and how it read, or why it failed. Never the name or text.
                    if (newDocId != null) app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.IMPORT_SUCCESS, facts)
                    else if (status.ok == false) app.smartconvo.communities.CommunitiesEntry.event(
                        app.smartconvo.communities.Event.IMPORT_FAILED, app.smartconvo.engine.extract.FileFacts.failed(name, status.detail.orEmpty()))
                    onDone?.invoke(newDocId)
                }
            }
        }
    }

    /** Documents whose scanned pages are still being read in the background: id → share done (0..1) and page note. */
    val backgroundReading = androidx.compose.runtime.mutableStateMapOf<String, Pair<Float, String>>()

    /**
     * The heavy part of an import, after the document is already usable: reads the scanned pages on the phone
     * (no server) and updates the document in place. A slim bar on the document's row shows it is still going.
     */
    private fun readScansLater(docId: String, name: String, bytes: ByteArray) {
        val lib = library ?: return
        viewModelScope.launch(Dispatchers.Main) { backgroundReading[docId] = 0f to "" }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val source = PdfTextSource { b ->
                    val text = PdfBoxTextSource().read(b)
                    pageOcr.fill(b, text) { done, total ->
                        viewModelScope.launch(Dispatchers.Main) { backgroundReading[docId] = done.toFloat() / total.coerceAtLeast(1) to "page ${done + 1} of $total" }
                    }
                }
                val full = Importer.extract(name, bytes, source)
                lib.replace(docId, full)
            } catch (e: Exception) {
                // The typed text stays usable; the scanned pages are reported as unreadable on the row.
            } catch (e: OutOfMemoryError) {
            }
            withContext(Dispatchers.Main) {
                backgroundReading.remove(docId)
                refresh()
            }
        }
    }

    private fun fileSize(uri: Uri): Long = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    /** Saves pasted text as a TXT document in the active library, with the same checks as a file import. */
    fun importText(name: String, text: String, onDone: ((String?) -> Unit)? = null) {
        val lib = library ?: run { onDone?.invoke(null); return }
        val fileName = name.trim().ifEmpty { "Pasted text" }.let { if (it.lowercase().endsWith(".txt")) it else "$it.txt" }
        if (imports.none { it.ok == null }) batchStart = imports.size
        val pos = imports.size
        imports += ImportStatus(fileName, "Indexing for answers", null, stage = ImportStage.INDEX)
        viewModelScope.launch(Dispatchers.IO) {
            var newDocId: String? = null
            var facts: Map<String, String> = emptyMap()
            val status = try {
                when (val r = lib.add(TxtExtractor.extract(fileName, text.toByteArray(Charsets.UTF_8)))) {
                    is CommitResult.Committed -> { newDocId = r.revision.docId; facts = app.smartconvo.engine.extract.FileFacts.imported(r.revision, pasted = true); ImportStatus(fileName, "Imported", true) }
                    is CommitResult.Rejected -> ImportStatus(fileName, "Not imported", false, r.reason)
                }
            } catch (e: ImportException) {
                ImportStatus(fileName, "Not imported", false, e.reason)
            }
            withContext(Dispatchers.Main) {
                if (pos < imports.size) imports[pos] = status
                refresh()
                if (newDocId != null) app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.IMPORT_SUCCESS, facts)
                onDone?.invoke(newDocId)
            }
        }
    }

    // ------------------------------------------------------------------ names, photos, checks, reports

    /** A file's own title, or the name it was given in its chat menu (Rename). The file itself is not renamed. */
    var titles by mutableStateOf(runCatching { org.json.JSONObject(prefs.getString("titles", "{}") ?: "{}") }.getOrDefault(org.json.JSONObject()).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }); private set
    fun titleOf(docId: String): String = titles[docId] ?: documents.firstOrNull { it.docId == docId }?.let { displayTitle(it.name) } ?: "File"
    fun rename(docId: String, title: String) {
        val t = title.trim()
        titles = if (t.isEmpty()) titles - docId else titles + (docId to t.take(80))
        prefs.edit().putString("titles", org.json.JSONObject(titles).toString()).apply()
    }

    // ------------------------------------------------------------------ camera scans

    /** Google's document scanner hands back one PDF of every page it scanned: imported like any scanned PDF. */
    fun importScannedPdf(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val name = "Scan " + java.text.SimpleDateFormat("d MMM yyyy, HH.mm", java.util.Locale.getDefault()).format(java.util.Date()) + ".pdf"
        importOne(name, { -1L }, { resolver.openInputStream(uri) }, null, null)
    }

    // Fallback when the scanner can't run: the phone's camera app, one full-size page at a time.

    /** Pages taken so far in this camera scan: full-size photos from the phone's own camera app, in the app's cache. */
    val scanPages = androidx.compose.runtime.mutableStateListOf<java.io.File>()

    /** A new file for the camera app to write the next page into, shared with it through the app's file provider. */
    fun nextScanPage(): Pair<java.io.File, Uri> {
        val app = getApplication<Application>()
        val dir = java.io.File(app.cacheDir, "scan").apply { mkdirs() }
        val file = java.io.File(dir, "page-${System.currentTimeMillis()}.jpg")
        return file to androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".view", file)
    }

    /** The camera app saved the page (or not: an empty file is dropped). */
    fun addScanPage(file: java.io.File, saved: Boolean) {
        // Android may have closed dore while the camera was open: pick up the pages taken in the last half hour.
        if (scanPages.isEmpty()) file.parentFile?.listFiles { f -> f != file && f.length() > 0 }?.sortedBy { it.name }?.forEach { f ->
            if (System.currentTimeMillis() - f.lastModified() < 30 * 60_000L) scanPages += f else f.delete()
        }
        if (saved && file.length() > 0) scanPages += file else file.delete()
    }

    fun cancelScan() { scanPages.forEach { it.delete() }; scanPages.clear() }

    /**
     * Camera scan done: every page, turned upright as the camera recorded it and kept large enough for small print,
     * becomes one page of a PDF, so it is read (OCR and clean-up on the phone) like any scanned PDF.
     */
    fun finishScan() {
        val pages = scanPages.toList()
        scanPages.clear()
        if (pages.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val pdf = android.graphics.pdf.PdfDocument()
            try {
                for ((i, f) in pages.withIndex()) {
                    val bmp = app.smartconvo.ocr.ScanPhoto.decode(f) ?: continue
                    val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(bmp.width, bmp.height, i + 1).create())
                    page.canvas.drawBitmap(bmp, 0f, 0f, null)
                    pdf.finishPage(page)
                    bmp.recycle()
                }
                val out = java.io.ByteArrayOutputStream()
                pdf.writeTo(out)
                val name = "Scan " + java.text.SimpleDateFormat("d MMM yyyy, HH.mm", java.util.Locale.getDefault()).format(java.util.Date()) + ".pdf"
                withContext(Dispatchers.Main) { importBytes(name, out.toByteArray()) {} }
            } catch (e: OutOfMemoryError) {
                withContext(Dispatchers.Main) { imports += ImportStatus("Scan", "Not imported", false, "The photos are too large to process on this phone. Try fewer pages at a time.") }
            } finally {
                pdf.close()
                pages.forEach { it.delete() }
            }
        }
    }

    /**
     * Settings > Accuracy check: every question in a questions file is asked on its own against the documents
     * already on this phone (scans read by the phone's OCR) and scored right, not sure or wrong. Nothing leaves the phone.
     */
    suspend fun accuracyCheck(questionsFile: String, onProgress: (Int, Int) -> Unit): app.smartconvo.engine.eval.AccuracyCheck.Report? =
        withContext(Dispatchers.Default) {
            val lib = library ?: return@withContext null
            val (questions, skipped) = app.smartconvo.engine.eval.AccuracyCheck.parse(questionsFile)
            app.smartconvo.engine.eval.AccuracyCheck.run(lib, questions, skipped, onProgress = onProgress)
        }

    /**
     * "Did I make a mistake?": the same question asked again from scratch (no earlier chat to lean on) in the
     * same file(s), with the four checks. Returns the fresh answer.
     */
    suspend fun recheck(turn: ChatTurn): AnswerRecord? = withContext(Dispatchers.Default) {
        val lib = library ?: return@withContext null
        val ids = turn.target?.let { idsOf(it) } ?: scopeDocIds()
        runCatching { AnswerEngine(lib).also { it.setScope(ids) }.ask(turn.question) }.getOrNull()
    }

    /**
     * Report: the question, the answer, the kind of value asked for and the four check results, never document
     * text. Queued on the phone and sent with the account when Communities is on (the admin Answer review page).
     */
    fun reportAnswer(turn: ChatTurn, reason: String) {
        val a = turn.answer ?: return
        val report = org.json.JSONObject()
            .put("question", turn.question.take(300))
            .put("answer", a.display.take(300))
            .put("outcome", a.outcome.name)
            .put("confidence", a.confidence.name)
            .put("expected", app.smartconvo.engine.qa.AnswerChecks.expect(turn.question)?.name ?: "")
            .put("reason", reason)
            .put("checks", org.json.JSONArray(a.checks.map { c -> org.json.JSONObject().put("name", c.name).put("passed", c.passed ?: org.json.JSONObject.NULL).put("note", c.note.take(120)) }))
            .put("app_version", app.smartconvo.BuildConfig.VERSION_NAME)
            .put("at", System.currentTimeMillis())
        app.smartconvo.communities.CommunitiesEntry.reportAnswer(report)
    }

    fun delete(docId: String) {
        val lib = library ?: return
        viewModelScope.launch(Dispatchers.IO) {
            lib.delete(docId)
            originals.delete(docId)
            withContext(Dispatchers.Main) {
                refresh()
                // The document's own chat is deleted with it; other chats keep their text but lose the source link.
                loadChat()
            }
        }
    }

    /**
     * The single entry point for questions: typed, spoken on the phone, or (later) from a voice device.
     * The turn is saved before it is answered, so nothing is lost if the app closes meanwhile.
     */
    /** Every answer as a message, for an output other than the screen (read aloud, later the voice device). */
    val replies = kotlinx.coroutines.flow.MutableSharedFlow<ChatMessage>(extraBufferCapacity = 8)

    fun ask(question: String, target: Scope? = null) {
        val q = question.trim()
        if (q.isEmpty()) return
        // Time-based and increasing: unique even if a question is sent while saved history is still loading.
        val seq = maxOf((chat.maxOfOrNull { it.seq } ?: 0L) + 1, System.currentTimeMillis())
        val turn = ChatTurn(q, null, seq, mention = target?.let { mentionLabel(it) }, target = target)
        chat += turn
        answerTurn(turn)
    }

    /** Asks a failed question again in place. */
    fun retry(seq: Long) {
        val i = chat.indexOfFirst { it.seq == seq }.takeIf { it >= 0 } ?: return
        val t = chat[i].copy(answer = null, state = TurnState.THINKING)
        chat[i] = t
        answerTurn(t)
    }

    /** Not found while scanned pages are still being read: say so, so the person knows to ask again shortly. */
    private fun stillReading(a: AnswerRecord, ids: Set<String>?): AnswerRecord {
        if (a.outcome != Outcome.MISSING) return a
        val busy = backgroundReading.entries.firstOrNull { ids == null || it.key in ids } ?: return a
        val doc = documents.firstOrNull { it.docId == busy.key } ?: return a
        val where = busy.value.second.ifEmpty { null }?.let { " (now on $it)" } ?: ""
        val text = a.display + " I'm still reading the scanned pages of ${displayTitle(doc.name)}$where, so ask again in a moment."
        return a.copy(display = text, speech = text)
    }

    private fun answerTurn(turn: ChatTurn) {
        val eng = engine
        if (eng == null) { replace(turn.copy(state = TurnState.FAILED)); return }
        val lib = libraryId
        val key = scopeKey(scope)
        val ids = turn.target?.let { idsOf(it) } ?: scopeDocIds() // read on the main thread with the scope the user sees
        val gen = chatGen
        viewModelScope.launch(Dispatchers.Default) {
            val stored = turn.mention?.let { m -> "${if (turn.target is Scope.InFolder) "#" else "/"}$m ${turn.question}" } ?: turn.question
            runCatching { store.saveTurn(lib, key, StoredTurn(turn.seq, turn.askedAtMillis, stored, null)) }
            // One question at a time, in the order asked: a follow-up always sees the answer before it (beta).
            // The order and the sources-changed check live in the engine (AskQueue), shared with other platforms.
            val asked = queueFor(eng).askWithRoute(turn.question, ids, stillWanted = { gen == chatGen }, sourcesVersion = { library?.generation })
            val a0 = asked?.first
            val route = asked?.second.orEmpty()
            if (gen != chatGen) return@launch // the chat was cleared or replaced meanwhile
            val a = a0?.let { stillReading(it, ids) }
            if (a != null) runCatching { store.saveTurn(lib, key, StoredTurn(turn.seq, turn.askedAtMillis, stored, ChatCodec.encode(a))) }
            if (a != null) replies.tryEmit(ChatMessages.answer(a))
            // With "Share anonymous usage stats" on: which engine step answered and how sure, in fixed words (the
            // cloud's learning loop). Never the question, the answer or the file's text.
            if (a != null) app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.answer(a.outcome),
                app.smartconvo.engine.eval.AnswerFacts.of(a, route))
            withContext(Dispatchers.Main) {
                if (scopeKey(scope) == key) replace(turn.copy(answer = a, state = if (a == null) TurnState.FAILED else TurnState.DONE))
            }
        }
    }

    private var askQueue: app.smartconvo.engine.qa.AskQueue? = null
    @Synchronized private fun queueFor(eng: AnswerEngine) =
        askQueue?.takeIf { it.engine === eng } ?: app.smartconvo.engine.qa.AskQueue(eng).also { askQueue = it }

    private fun replace(t: ChatTurn) {
        val i = chat.indexOfFirst { it.seq == t.seq }
        if (i >= 0) chat[i] = t
    }

    /** Clears this place's chat and its context (also used by the emulator tours between scenes). */
    fun newConversation() = clearChat()

    /** "Go back" / "never mind": the next question starts without the previous one's context. History stays. */
    fun forgetContext() { engine?.newConversation() }

    /** A fresh chat in the same place: clears the screen and the follow-up context; saved history stays in Chats. */
    fun newChat() { chatGen++; chat.clear(); engine?.newConversation() }

    fun document(docId: String): DocumentRevision? = library?.find(docId)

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
