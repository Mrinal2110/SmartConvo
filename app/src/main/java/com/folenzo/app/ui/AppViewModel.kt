package com.folenzo.app.ui

import com.folenzo.app.engine.library.Hashtags as HomeTags
import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.folenzo.app.data.PdfBoxTextSource
import com.folenzo.app.ocr.PageOcr
import com.folenzo.app.engine.extract.PdfTextSource
import com.folenzo.app.data.SqliteLibraryStore
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.engine.extract.ImportException
import com.folenzo.app.engine.extract.Importer
import com.folenzo.app.engine.extract.TxtExtractor
import com.folenzo.app.engine.library.CommitResult
import com.folenzo.app.engine.library.Folder
import com.folenzo.app.engine.library.Folders
import com.folenzo.app.engine.library.Library
import com.folenzo.app.engine.library.Nicknames
import com.folenzo.app.security.Originals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** The library the app opens. One for now (the Merchant side was removed); kept as a type so profiles can return. */
enum class Mode(val libraryId: String, val title: String) {
    PERSONAL("personal", "Personal"),
}

/** Shown when an image file is shared or picked: folenzo reads documents, not photos (22 Dec: no Camera and no photo uploads in this release). */
internal val PHOTO_NOT_TAKEN get() = "${Brand.name} doesn't take photos yet. Choose a document instead. Scans inside PDFs are read as usual."

/**
 * One file being added. [stage] walks through [ImportStage]; [step] is how far the current stage is (0..1) and
 * [stepNote] what it is doing ("page 3 of 8"). [ok] is null while working, then true (added) or false (not added).
 */
data class ImportStatus(
    val name: String, val state: String, val ok: Boolean?, val detail: String? = null,
    val stage: ImportStage = ImportStage.UPLOAD, val step: Float = 0f, val stepNote: String? = null,
    val scanned: Boolean = false,
    /** Started by folenzo itself (a followed folder's rescan), not by the person: no upload drawer for it. */
    val auto: Boolean = false,
)

/** The named steps shown on the progress card. SCAN only appears for pages that need OCR. */
enum class ImportStage(val title: String, val working: String) {
    UPLOAD("Upload", "Uploading"),
    READ("Read pages", "Reading the pages"),
    SCAN("Scan text", "Scanning the text"),
    INDEX("Save", "Saving to My Space"),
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

    /** Settings: the testing view (what folenzo read) and the text size. */
    var showWhatWasRead by mutableStateOf(prefs.getBoolean("show_what_was_read", false)); private set
    fun updateShowWhatWasRead(on: Boolean) { showWhatWasRead = on; prefs.edit().putBoolean("show_what_was_read", on).apply() }
    /** Home keywords, saved on this phone and sent only to search posts (see Keywords). Empty until the person picks some. */
    var keywords by mutableStateOf(prefs.getString("keywords", "").orEmpty().split('\n').filter { it.isNotBlank() }.map { HomeTags.typed(it) ?: it }.distinct()); private set // an older "tech" is #Technology
    fun updateKeywords(list: List<String>) { keywords = list.take(Keywords.MAX); prefs.edit().putString("keywords", keywords.joinToString("\n")).apply() }
    /** The welcome guide has been seen on this phone (new accounts and first sign-in here see it once). */
    var welcomed by mutableStateOf(prefs.getBoolean("welcomed", false)); private set
    fun finishWelcome() { welcomed = true; welcomeReplay = false; prefs.edit().putBoolean("welcomed", true).apply() }
    /** Settings > Welcome guide: shows it again now (not saved, so it isn't forced on the next start). */
    var welcomeReplay by mutableStateOf(false); private set
    fun replayWelcome() { welcomeReplay = true; welcomed = false }
    /** Settings > Read aloud: a file in My Space starts reading itself when it opens. */
    var readAloud by mutableStateOf(prefs.getBoolean("read_aloud", false)); private set
    fun updateReadAloud(on: Boolean) { readAloud = on; prefs.edit().putBoolean("read_aloud", on).apply() }
    var speechRate by mutableStateOf(prefs.getFloat("speech_rate", 1.0f)); private set
    fun updateSpeechRate(r: Float) { speechRate = r; prefs.edit().putFloat("speech_rate", r).apply() }
    /** folenzo's voice language (speaking and listening), e.g. "en-IN", "hi-IN", "te-IN". The app's own text follows the phone. */
    var voiceLanguage by mutableStateOf(prefs.getString("voice_language", "en-IN") ?: "en-IN"); private set
    fun updateVoiceLanguage(tag: String) { voiceLanguage = tag; prefs.edit().putString("voice_language", tag).apply() }
    var textScale by mutableStateOf(prefs.getFloat("text_scale", 1.0f)); private set
    fun updateTextScale(r: Float) { textScale = r; prefs.edit().putFloat("text_scale", r).apply() }

    // ---- Reading and listening (read along, resume, bookmarks, appearance, voice, pronunciations).
    private val reading = app.getSharedPreferences("reading", 0) // appearance only; reading data is in the database
    /** An installed voice chosen in Settings (its system name), or null for folenzo's pick (the best offline voice). */
    var voiceName by mutableStateOf(prefs.getString("voice_name", null)); private set
    fun updateVoiceName(name: String?) { voiceName = name; prefs.edit().putString("voice_name", name).apply(); track(com.folenzo.app.communities.Event.VOICE_CHOSEN) }
    /** Reader text size in sp, line spacing (1.3..1.9) and page tone ("theme", "paper", "sepia", "night"). */
    var readerTextSize by mutableStateOf(reading.getFloat("text_size", 15f)); private set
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
        track(com.folenzo.app.communities.Event.PRONUNCIATIONS_SAVED)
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
        if (on) track(com.folenzo.app.communities.Event.BOOKMARK_ADD)
    }
    /** An opt-in usage event (fixed name only; see design/analytics.json). */
    fun track(e: com.folenzo.app.communities.Event) = com.folenzo.app.communities.CommunitiesEntry.event(e)

    /** The name the greeting uses (from the profile, or the Google account), set at setup. */
    /**
     * Where files are kept, chosen on the setup page (DPDP: no default, nothing preselected). "phone" or "cloud";
     * null until chosen. Cloud backup is not switched on in 0.9.0: choosing it is remembered and nothing is uploaded.
     */
    var keepFiles by mutableStateOf(prefs.getString(if ((prefs.getString("library_id", "personal") ?: "personal") == "personal") "keep_files" else "keep_files_" + prefs.getString("library_id", ""), null)); private set
    fun updateKeepFiles(where: String) { keepFiles = where; prefs.edit().putString(key("keep_files"), where).apply() }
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
    /** The tag whose files My Space is showing, or null for every file. Search and the tag list set it. */
    var openTag by mutableStateOf<String?>(null)
    /** Questions saved by earlier versions, which answered questions about files. Settings offers to delete them. */
    var oldChats by mutableStateOf(false); private set

    private var library: Library? = null
    private var folderBook: Folders? = null

    /**
     * Whose My Space is open. Files, tags and nicknames are kept per account, so a second account on the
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
            library = null; documents = emptyList(); openTag = null; oldChats = false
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
        linked.clear(); linked.putAll(loadLinked())
        linkedFiles = linked.mapValues { (_, m) -> m.items.values.map { it.second }.filter { it.isNotEmpty() } }
        open(Mode.PERSONAL)
    }

    /** Delete account: this account's files, originals, tags, old chats and settings on the phone go too. */
    fun wipeThisAccount() {
        val lib = library
        val ids = documents.map { it.docId }
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) {
            ids.forEach { id -> runCatching { lib?.delete(id) }; runCatching { originals.delete(id) } }
            runCatching { store.deleteChats(libId) }
            runCatching { folderBook?.all?.forEach { folderBook?.delete(it.id) } }
            runCatching { store.savePronunciations(libId, emptyMap()) }
            watchedFolders.forEach { runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(android.net.Uri.parse(it), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            prefs.edit().apply { listOf("keep_files", "display_name", "watched_folders", "seen_files", "linked").forEach { remove(key(it)) } }.apply()
            if (libId == "personal") prefs.edit().remove("personal_owner").apply()
            withContext(Dispatchers.Main) { useAccount(null) }
        }
    }

    /** Tries opening this phone's files again after [loadError]. */
    fun retryOpen() { if (!busy) open(Mode.PERSONAL) }

    private fun open(m: Mode) {
        busy = true; loadError = null
        openTag = null; imports.clear(); batchStart = 0
        val libId = libraryId
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val lib = Library(libId, store)
                val book = Folders(libId, store)
                val names = Nicknames(libId, store)
                runCatching { removeOldModelFiles() }
                val chats = runCatching { store.hasChats(libId) }.getOrDefault(false)
                withContext(Dispatchers.Main) {
                    library = lib; folderBook = book; nicknameBook = names; oldChats = chats
                    refresh(); busy = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Without this the launch mark stayed on screen forever with no way out.
                android.util.Log.e("folenzo", "Opening the library failed", e)
                withContext(Dispatchers.Main) {
                    loadError = "${Brand.name} couldn't open your files on this phone. Your files are still here."
                    busy = false
                }
            }
        }
    }

    /**
     * 0.9.3 has no on-device models. Phones updated from 0.9.2 still hold the copied MiniLM/MobileBERT files and
     * the passage vectors (tens of MB); remove them once. Documents are not touched.
     */
    private fun removeOldModelFiles() {
        val app = getApplication<Application>()
        listOf("minilm", "mobilebert").forEach { runCatching { java.io.File(app.noBackupFilesDir, it).deleteRecursively() } }
        runCatching { app.deleteDatabase("vectors.db") }
    }

    /** Files taken out of My Space whose Undo is still up: hidden now, deleted when it is gone (or never, after an Undo). */
    private val leaving = mutableSetOf<String>()

    private fun refresh() {
        val lib = library ?: return
        documents = lib.documents.filter { it.docId !in leaving }
        textBytes = lib.textBytes
        folderBook?.let { book ->
            book.sync(lib.documents.map { it.docId }.toSet())
            folders = book.all
        }
        nicknameBook?.let { book ->
            book.sync(lib.documents.map { it.docId }.toSet())
            nicknames = book.all
        }
        if (folders.none { it.id == openTag }) openTag = null
        loadReading()
    }

    // ------------------------------------------------------------------ nicknames and tags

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

    /** Deletes the questions and answers earlier versions saved in this account; the files stay. */
    fun deleteOldChats() {
        val lib = libraryId
        oldChats = false
        viewModelScope.launch(Dispatchers.IO) { runCatching { store.deleteChats(lib) } }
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
    fun renameFolder(id: String, name: String) = editFolders { it.rename(id, name) }
    fun addToFolder(id: String, docIds: Collection<String>) = editFolders { it.add(id, docIds) }
    fun deleteFolder(id: String) = editFolders { it.delete(id) }

    /** A place to open when the app is brought up from outside (Share or Open with: My Space). */
    var pendingPlace by mutableStateOf<Int?>(null)

    /**
     * Files shared or opened from another app. Image files are not taken (Bru, 18 Dec); scans inside PDFs are still read.
     */
    fun importShared(uris: List<Uri>) {
        val resolver = getApplication<Application>().contentResolver
        // With Community built in, pictures, web pages and code are kept as they are; the rest goes to the library.
        val (photos, files) = com.folenzo.app.communities.CommunitiesEntry.keepAnyFile(uris).partition { resolver.getType(it)?.startsWith("image/") == true }
        if (files.isNotEmpty()) import(files)
        photos.forEach { uri ->
            imports += ImportStatus(displayName(uri), "Not imported", false, PHOTO_NOT_TAKEN)
            com.folenzo.app.communities.CommunitiesEntry.event(com.folenzo.app.communities.Event.IMPORT_FAILED, mapOf("format" to "other", "reason" to "unsupported"))
        }
    }

    // ------------------------------------------------------------------ folders folenzo keeps up with

    /** Folders the person picked (Downloads, Documents, WhatsApp Documents…): folenzo imports new files from them. */
    var watchedFolders by mutableStateOf(prefs.getStringSet(key("watched_folders"), emptySet()).orEmpty().toList()); private set
    /** The ones My Space shows. */
    internal val shownFolders: List<String> get() = if (LinkedFolder.ON) watchedFolders else emptyList()
    private val seenFiles: MutableSet<String> = prefs.getStringSet(key("seen_files"), emptySet()).orEmpty().toMutableSet()

    /** Links a folder picked on the phone's own screen and brings in what is in it. */
    fun watchFolder(tree: Uri) {
        val resolver = getApplication<Application>().contentResolver
        runCatching { resolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        watchedFolders = (watchedFolders + tree.toString()).distinct()
        prefs.edit().putStringSet(key("watched_folders"), watchedFolders.toSet()).apply()
        scanFolders()
    }

    /** Stops following a folder, with Undo. Files already in My Space stay. */
    fun unwatchFolder(tree: String) {
        val was = linked[tree]
        watchedFolders = watchedFolders - tree
        linked.remove(tree)
        keepFolders()
        UndoNote.show("Unlinked. The files stay here") {
            watchedFolders = watchedFolders + tree
            if (was != null) linked[tree] = was
            keepFolders()
        }
        // The phone's permission is given back once Undo is over.
        viewModelScope.launch {
            kotlinx.coroutines.delay(UNDO_MS + 1_000)
            if (tree !in watchedFolders) runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(tree), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    private fun keepFolders() {
        prefs.edit().putStringSet(key("watched_folders"), watchedFolders.toSet())
            .putString(key("linked"), org.json.JSONObject().also { o -> linked.forEach { (t, m) -> o.put(t, m.json()) } }.toString()).apply()
        linkedFiles = linked.mapValues { (_, m) -> m.items.values.map { it.second }.filter { it.isNotEmpty() } }
    }

    fun folderLabel(tree: String): String =
        Uri.decode(tree).substringAfterLast(':').substringAfterLast('/').ifEmpty { "Folder" }

    /** What is known of each linked folder, and which files of My Space came from it (for its section there). */
    private val linked = loadLinked()
    internal var linkedFiles by mutableStateOf(linked.mapValues { (_, m) -> m.items.values.map { it.second }.filter { it.isNotEmpty() } }); private set
    private var looking = false

    private fun loadLinked(): LinkedHashMap<String, LinkedMemory> = LinkedHashMap<String, LinkedMemory>().also { m ->
        runCatching { val o = org.json.JSONObject(prefs.getString(key("linked"), "{}") ?: "{}"); o.keys().forEach { m[it] = LinkedMemory.of(o.getJSONObject(it)) } }
    }

    /**
     * Looks through the linked folders and brings in what is new or changed: whenever folenzo comes on screen, and every
     * minute while it stays there. A changed file changes its own row. One the person deleted in folenzo stays deleted.
     */
    fun scanFolders() {
        if (!LinkedFolder.ON || watchedFolders.isEmpty() || looking || library == null) return
        looking = true
        val account = libraryId
        viewModelScope.launch {
            try { for (t in watchedFolders) if (libraryId == account) lookIn(t, account) } finally { looking = false }
        }
    }

    private suspend fun lookIn(tree: String, account: String) {
        val root = Uri.parse(tree)
        val memory = linked.getOrPut(tree) { LinkedMemory() }
        val files = withContext(Dispatchers.IO) { runCatching { filesIn(root) }.getOrNull() } ?: return // unplugged, or its access was taken back
        val seen = files.map { it.path + "@" + it.stamp }.sorted().joinToString("\n").hashCode().toString() + "/" + files.size
        if (seen == memory.seen) return
        val resolver = getApplication<Application>().contentResolver
        fun at(f: FolderFile) = android.provider.DocumentsContract.buildDocumentUriUsingTree(root, f.id)
        val pieces = withContext(Dispatchers.IO) {
            LinkedFolder.pieces(files) { f -> runCatching { resolver.openInputStream(at(f))?.use { String(it.readNBytesUpTo(2 shl 20)) } }.getOrNull() }
        }
        var brought = 0
        var all = true
        for (p in pieces.sortedByDescending { it.main.stamp.substringBefore('/').toLongOrNull() ?: 0 }) {
            if (libraryId != account || tree !in watchedFolders) return
            val old = memory.items[p.main.id]
            if (old?.first == p.stamp) continue
            val local = old?.second.orEmpty()
            // Followed before linked folders existed: it is in My Space already.
            if (old == null && p.main.id + "@" + p.main.stamp.substringBefore('/') in seenFiles) { memory.items[p.main.id] = p.stamp to ""; continue }
            if (local.isNotEmpty() && document(local) == null && com.folenzo.app.communities.CommunitiesEntry.spaceFiles().none { it.id == local }) { memory.items[p.main.id] = p.stamp to local; continue }
            if (brought >= LinkedFolder.MOST_NEW) { all = false; break }
            brought++
            val now = when {
                p.main.ending in LinkedFolder.DOCUMENTS -> kotlinx.coroutines.suspendCancellableCoroutine<String?> { c ->
                    importOne(p.main.name, { fileSize(at(p.main)) }, { resolver.openInputStream(at(p.main)) }, local.ifEmpty { null }, { id -> if (c.isActive) c.resumeWith(Result.success(id)) }, auto = true)
                }
                else -> com.folenzo.app.communities.CommunitiesEntry.keepLinked(p.parts.map { it.path to at(it) }, p.main.path, local.ifEmpty { null })
            }
            // A part that had come in by itself before its page did now belongs to the page.
            if (p.together) p.parts.filter { it !== p.main }.forEach { part -> memory.items.remove(part.id)?.second?.takeIf { it.isNotEmpty() }?.let(com.folenzo.app.communities.CommunitiesEntry::dropLinked) }
            memory.items[p.main.id] = p.stamp to (now ?: local)
            keepFolders()
        }
        if (all) memory.seen = seen
        keepFolders()
    }

    private fun java.io.InputStream.readNBytesUpTo(most: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < most) { val n = read(buf, 0, minOf(buf.size, most - out.size())); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    private fun filesIn(tree: Uri): List<FolderFile> {
        val out = ArrayList<FolderFile>()
        val resolver = getApplication<Application>().contentResolver
        val doc = android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID
        fun walk(id: String, at: String, depth: Int) {
            val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            val inside = ArrayList<Pair<String, String>>()
            val cursor = resolver.query(children, arrayOf(
                doc, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED, android.provider.DocumentsContract.Document.COLUMN_SIZE,
            ), null, null, null) ?: if (depth == 0) error("no answer") else return
            cursor.use { c ->
                while (c.moveToNext()) {
                    val path = at + c.getString(1).orEmpty()
                    if (LinkedFolder.skipped(path)) continue
                    if (c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) inside += c.getString(0) to "$path/"
                    else if (out.size < LinkedFolder.MOST_FILES) out += FolderFile(c.getString(0), path, "${c.getLong(3)}/${c.getLong(4)}")
                }
            }
            if (depth < LinkedFolder.DEEPEST) inside.forEach { (kid, path) -> walk(kid, path, depth + 1) }
        }
        walk(android.provider.DocumentsContract.getTreeDocumentId(tree), "", 0)
        return out
    }

    fun import(uris: List<Uri>, replaceDocId: String? = null, auto: Boolean = false) {
        val resolver = getApplication<Application>().contentResolver
        for (uri in uris) importOne(displayName(uri), { fileSize(uri) }, { resolver.openInputStream(uri) }, replaceDocId, null, auto)
    }

    /** Imports a file that arrived as bytes (a community publication). [onDone] gets the new document id, or null. */
    /** [quiet]: no drawer comes down for it, because the page it was asked for on shows how it goes. */
    fun importBytes(name: String, bytes: ByteArray, quiet: Boolean = false, onDone: (String?) -> Unit) =
        importOne(name, { bytes.size.toLong() }, { bytes.inputStream() }, null, onDone, auto = quiet)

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
                    // Quick first pass: typed text only, so the document can be read in seconds. Scanned pages
                    // are read afterwards in the background and the document is updated in place.
                    val plain = runCatching { Importer.extract(name, bytes, PdfTextSource { b -> PdfBoxTextSource().read(b) }) }.getOrNull()
                    val scanLater = plain != null && (plain.notes.skippedPages.isNotEmpty() || plain.notes.picturePages.isNotEmpty())
                    val extracted = plain ?: run {
                        // Nothing typed to start from (a scan): read it now, page by page.
                        val source = PdfTextSource { b ->
                            val text = PdfBoxTextSource().read(b)
                            pageOcr.fill(b, text) { done, total -> stage(ImportStage.SCAN, done.toFloat() / total) }
                        }
                        pageOcr.withImages({ done, total -> stage(ImportStage.SCAN, done.toFloat() / total.coerceAtLeast(1)) }) { images -> Importer.extract(name, bytes, source, images) }
                    }
                    stage(ImportStage.INDEX)
                    when (val r = if (replaceDocId != null) lib.replace(replaceDocId, extracted) else lib.add(extracted)) {
                        is CommitResult.Committed -> {
                            newDocId = r.revision.docId
                            facts = com.folenzo.app.engine.extract.FileFacts.imported(r.revision)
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
                    if (newDocId != null) com.folenzo.app.communities.CommunitiesEntry.event(com.folenzo.app.communities.Event.IMPORT_SUCCESS, facts)
                    else if (status.ok == false) com.folenzo.app.communities.CommunitiesEntry.event(
                        com.folenzo.app.communities.Event.IMPORT_FAILED, com.folenzo.app.engine.extract.FileFacts.failed(name, status.detail.orEmpty()))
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
                // The pictures inside a Word or PowerPoint file are read the same way.
                val full = pageOcr.withImages({ done, total ->
                    viewModelScope.launch(Dispatchers.Main) { backgroundReading[docId] = done.toFloat() / total.coerceAtLeast(1) to "picture ${done + 1} of $total" }
                }) { images -> Importer.extract(name, bytes, source, images) }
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
        imports += ImportStatus(fileName, ImportStage.INDEX.working, null, stage = ImportStage.INDEX)
        viewModelScope.launch(Dispatchers.IO) {
            var newDocId: String? = null
            var facts: Map<String, String> = emptyMap()
            val status = try {
                when (val r = lib.add(TxtExtractor.extract(fileName, text.toByteArray(Charsets.UTF_8)))) {
                    is CommitResult.Committed -> { newDocId = r.revision.docId; facts = com.folenzo.app.engine.extract.FileFacts.imported(r.revision, pasted = true); ImportStatus(fileName, "Imported", true) }
                    is CommitResult.Rejected -> ImportStatus(fileName, "Not imported", false, r.reason)
                }
            } catch (e: ImportException) {
                ImportStatus(fileName, "Not imported", false, e.reason)
            }
            withContext(Dispatchers.Main) {
                if (pos < imports.size) imports[pos] = status
                refresh()
                if (newDocId != null) com.folenzo.app.communities.CommunitiesEntry.event(com.folenzo.app.communities.Event.IMPORT_SUCCESS, facts)
                onDone?.invoke(newDocId)
            }
        }
    }

    /** New words for a text file of the person's own. It stays the same file, with its tags and its place in the list of posts. */
    fun replaceText(docId: String, text: String) {
        val lib = library ?: return
        val name = document(docId)?.name ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val problem = try {
                when (val r = lib.replace(docId, TxtExtractor.extract(name, bytes))) {
                    is CommitResult.Committed -> { runCatching { originals.save(docId, bytes) }; null }
                    is CommitResult.Rejected -> r.reason
                }
            } catch (e: ImportException) { e.reason }
            withContext(Dispatchers.Main) { refresh(); UndoNote.show(problem ?: "Saved") }
        }
    }

    // ------------------------------------------------------------------ names and deleting

    /** A file's own title, or the name it was given in its chat menu (Rename). The file itself is not renamed. */
    var titles by mutableStateOf(runCatching { org.json.JSONObject(prefs.getString("titles", "{}") ?: "{}") }.getOrDefault(org.json.JSONObject()).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }); private set
    fun titleOf(docId: String): String = titles[docId] ?: documents.firstOrNull { it.docId == docId }?.let { displayTitle(it.name) } ?: "File"
    fun rename(docId: String, title: String) {
        val t = title.trim()
        titles = if (t.isEmpty()) titles - docId else titles + (docId to t.take(80))
        prefs.edit().putString("titles", org.json.JSONObject(titles).toString()).apply()
    }

    /**
     * Takes a file out of My Space at once and deletes it a little later. Returns what puts it back, which works until
     * then. Closing the app in between keeps the file: nothing is lost by accident.
     */
    fun hide(docId: String): () -> Unit {
        leaving += docId
        refresh()
        val job = viewModelScope.launch { kotlinx.coroutines.delay(UNDO_MS + 1_500); erase(docId); leaving -= docId }
        return { if (job.isActive) { job.cancel(); leaving -= docId; refresh() } }
    }

    /** Hold to delete. A file that came from a post leaves its bookmark too, or it would come straight back as one. */
    fun deleteWithUndo(docId: String) {
        val name = titleOf(docId)
        val rebookmark = com.folenzo.app.communities.CommunitiesEntry.dropBookmark(docId)
        val back = hide(docId)
        UndoNote.show("Deleted $name") { back(); rebookmark?.invoke() }
    }

    fun delete(docId: String) {
        com.folenzo.app.communities.CommunitiesEntry.dropBookmark(docId)
        erase(docId)
    }

    private fun erase(docId: String) {
        val lib = library ?: return
        viewModelScope.launch(Dispatchers.IO) {
            lib.delete(docId)
            originals.delete(docId)
            withContext(Dispatchers.Main) { refresh() }
        }
    }

    fun document(docId: String): DocumentRevision? = library?.find(docId)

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
