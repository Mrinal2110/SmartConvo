package app.smartconvo.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Box
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.ExtractionNotes
import app.smartconvo.engine.FieldSpan
import app.smartconvo.engine.Origin
import app.smartconvo.engine.doc.DoreDoc
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.FolderReport
import app.smartconvo.engine.library.FolderStore
import app.smartconvo.engine.library.LibraryStore
import app.smartconvo.engine.library.NicknameStore
import app.smartconvo.security.Vault
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local SQLite storage of immutable extracted revisions, folders and chat history.
 *
 * Security rules, enforced here so no screen can get them wrong:
 * - Every row carries its profile (library_id) and every query filters by it. A document, block,
 *   folder or chat of one profile can't be read, replaced or deleted through another.
 * - Text that could identify a person (document text, names, headings, values, folder names,
 *   chat questions and answers) is encrypted with [Vault] before it is written.
 * - The database lives in app-private storage, excluded from backups and device transfer.
 */
class SqliteLibraryStore(context: Context) :
    SQLiteOpenHelper(context, "smartconvo.db", null, 6), LibraryStore, FolderStore, ChatStore, NicknameStore {

    private val vault = Vault.get(context)

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(false)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE documents(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL,
                name TEXT NOT NULL, format TEXT NOT NULL, text_bytes INTEGER NOT NULL,
                imported_at INTEGER NOT NULL, page_count INTEGER,
                skipped_pages TEXT, uncertain_pages TEXT, warnings TEXT, format_version INTEGER,
                PRIMARY KEY(library_id, doc_id))""",
        )
        db.execSQL(
            """CREATE TABLE blocks(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL, ordinal INTEGER NOT NULL,
                kind TEXT NOT NULL, text TEXT NOT NULL,
                page INTEGER, heading TEXT, paragraph INTEGER, tbl INTEGER, row INTEGER, col INTEGER,
                line_start INTEGER, line_end INTEGER,
                box TEXT, fields TEXT, section TEXT, header TEXT, role TEXT,
                level INTEGER, origin TEXT, confidence REAL,
                PRIMARY KEY(library_id, doc_id, revision, ordinal))""",
        )
        createFolders(db)
        createChats(db)
        createNicknames(db)
        createReading(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createFolders(db)
        if (oldVersion < 3) upgradeTo3(db)
        if (oldVersion < 4) upgradeTo4(db)
        if (oldVersion < 5) createNicknames(db)
        if (oldVersion < 6) createReading(db)
    }

    /**
     * Reading and listening (version 6), each row under its profile and file like every other table:
     * where Listen and the reader stopped, bookmarked passages (by block, for the revision they were made
     * on), and the profile's "Say it like this" list. Deleting a file deletes its rows (see [delete]).
     */
    private fun createReading(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS reading_places(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL,
                listen_part INTEGER, read_ordinal INTEGER, updated_at INTEGER NOT NULL,
                PRIMARY KEY(library_id, doc_id))""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS bookmarks(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL, ordinal INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY(library_id, doc_id, revision, ordinal))""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS pronunciations(
                library_id TEXT NOT NULL, word TEXT NOT NULL, say TEXT NOT NULL, created_at INTEGER NOT NULL,
                PRIMARY KEY(library_id, word))""",
        )
    }

    /** Nicknames (version 5): a short name the person gives a file; the file name itself never changes. */
    private fun createNicknames(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS nicknames(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, nickname TEXT NOT NULL,
                PRIMARY KEY(library_id, doc_id))""",
        )
    }

    /**
     * Version 4 (DoRe Document v1): blocks gain heading level, how they were read (typed, OCR, cloud) and
     * the reader's confidence; documents record the format version they were stored in. Older rows keep
     * nulls, and the format view works those parts out from the stored blocks instead.
     */
    private fun upgradeTo4(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE blocks ADD COLUMN level INTEGER")
        db.execSQL("ALTER TABLE blocks ADD COLUMN origin TEXT")
        db.execSQL("ALTER TABLE blocks ADD COLUMN confidence REAL")
        db.execSQL("ALTER TABLE documents ADD COLUMN format_version INTEGER")
    }

    /** Folders (version 2). The report columns stay empty until a folder report exists. */
    private fun createFolders(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS folders(
                library_id TEXT NOT NULL, folder_id TEXT NOT NULL, name TEXT NOT NULL,
                doc_ids TEXT NOT NULL, created_at INTEGER NOT NULL,
                report_text TEXT, report_sources TEXT, report_made_at INTEGER,
                PRIMARY KEY(library_id, folder_id))""",
        )
    }

    /** Chat history (version 3): one row per question, per profile and per place it was asked. */
    private fun createChats(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS chats(
                library_id TEXT NOT NULL, scope_key TEXT NOT NULL, seq INTEGER NOT NULL,
                asked_at INTEGER NOT NULL, question TEXT NOT NULL, answer TEXT,
                PRIMARY KEY(library_id, scope_key, seq))""",
        )
    }

    /**
     * Version 3: blocks gain their profile and layout columns, and existing plain text is encrypted.
     * Runs once, inside SQLite's upgrade transaction, so a failure leaves version 2 untouched.
     */
    private fun upgradeTo3(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE blocks RENAME TO blocks_v2")
        db.execSQL(
            """CREATE TABLE blocks(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL, ordinal INTEGER NOT NULL,
                kind TEXT NOT NULL, text TEXT NOT NULL,
                page INTEGER, heading TEXT, paragraph INTEGER, tbl INTEGER, row INTEGER, col INTEGER,
                line_start INTEGER, line_end INTEGER,
                box TEXT, fields TEXT, section TEXT, header TEXT, role TEXT,
                PRIMARY KEY(library_id, doc_id, revision, ordinal))""",
        )
        db.rawQuery(
            "SELECT d.library_id AS lib, b.* FROM blocks_v2 b JOIN documents d ON d.doc_id = b.doc_id AND d.revision = b.revision", null,
        ).use { c ->
            while (c.moveToNext()) {
                db.insertOrThrow("blocks", null, ContentValues().apply {
                    put("library_id", c.str("lib")); put("doc_id", c.str("doc_id")); put("revision", c.getInt(c.getColumnIndexOrThrow("revision")))
                    put("ordinal", c.getInt(c.getColumnIndexOrThrow("ordinal"))); put("kind", c.str("kind"))
                    put("text", vault.seal(c.str("text"))); put("heading", vault.seal(c.str("heading")))
                    for (col in listOf("page", "paragraph", "tbl", "row", "col", "line_start", "line_end")) c.int(col)?.let { put(col, it) }
                })
            }
        }
        db.execSQL("DROP TABLE blocks_v2") // blocks of no document were orphans; they are dropped with it
        db.rawQuery("SELECT library_id, doc_id, name, warnings FROM documents", null).use { c ->
            while (c.moveToNext()) db.update("documents", ContentValues().apply {
                put("name", vault.seal(c.str("name"))); put("warnings", vault.seal(c.str("warnings")))
            }, "library_id = ? AND doc_id = ?", arrayOf(c.str("library_id"), c.str("doc_id")))
        }
        db.rawQuery("SELECT library_id, folder_id, name, report_text FROM folders", null).use { c ->
            while (c.moveToNext()) db.update("folders", ContentValues().apply {
                put("name", vault.seal(c.str("name"))); put("report_text", vault.seal(c.str("report_text")))
            }, "library_id = ? AND folder_id = ?", arrayOf(c.str("library_id"), c.str("folder_id")))
        }
        createChats(db)
    }

    // ------------------------------------------------------------------ folders

    override fun loadFolders(libraryId: String): List<Folder> {
        val out = mutableListOf<Folder>()
        readableDatabase.rawQuery("SELECT * FROM folders WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) {
                val reportText = vault.open(c.str("report_text"))
                out += Folder(
                    id = c.str("folder_id")!!, name = vault.open(c.str("name"))!!,
                    docIds = c.str("doc_ids")!!.split(',').filter { it.isNotBlank() },
                    createdAtMillis = c.getLong(c.getColumnIndexOrThrow("created_at")),
                    report = reportText?.let {
                        FolderReport(it, c.str("report_sources").orEmpty().split(',').filter { k -> k.isNotBlank() }.toSet(),
                            c.getLong(c.getColumnIndexOrThrow("report_made_at")))
                    },
                )
            }
        }
        return out
    }

    override fun saveFolder(libraryId: String, folder: Folder) {
        // A folder may only hold this profile's documents.
        val own = ownedDocIds(readableDatabase, libraryId)
        writableDatabase.insertWithOnConflict("folders", null, ContentValues().apply {
            put("library_id", libraryId); put("folder_id", folder.id); put("name", vault.seal(folder.name))
            put("doc_ids", folder.docIds.filter { it in own }.joinToString(",")); put("created_at", folder.createdAtMillis)
            folder.report?.let { put("report_text", vault.seal(it.text)); put("report_sources", it.sourceKeys.joinToString(",")); put("report_made_at", it.madeAtMillis) }
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ------------------------------------------------------------------ nicknames (sealed like file names)

    override fun loadNicknames(libraryId: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        readableDatabase.rawQuery("SELECT doc_id, nickname FROM nicknames WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) vault.open(c.str("nickname"))?.let { out[c.str("doc_id")!!] = it }
        }
        return out
    }

    override fun saveNickname(libraryId: String, docId: String, nickname: String?) {
        val db = writableDatabase
        if (nickname == null) db.delete("nicknames", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
        else db.insertWithOnConflict("nicknames", null, ContentValues().apply {
            put("library_id", libraryId); put("doc_id", docId); put("nickname", vault.seal(nickname))
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteFolder(libraryId: String, folderId: String) {
        val db = writableDatabase
        db.delete("folders", "library_id = ? AND folder_id = ?", arrayOf(libraryId, folderId))
        db.delete("chats", "library_id = ? AND scope_key = ?", arrayOf(libraryId, "folder:$folderId"))
    }

    // ------------------------------------------------------------------ documents

    override fun loadAll(libraryId: String): List<DocumentRevision> {
        val db = readableDatabase
        val docs = mutableListOf<DocumentRevision>()
        db.rawQuery("SELECT * FROM documents WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) {
                val docId = c.str("doc_id")!!
                val rev = c.getInt(c.getColumnIndexOrThrow("revision"))
                docs += DocumentRevision(
                    docId = docId, revision = rev,
                    name = vault.open(c.str("name"))!!,
                    format = DocFormat.valueOf(c.str("format")!!),
                    blocks = loadBlocks(db, libraryId, docId, rev),
                    notes = ExtractionNotes(
                        ints(c.str("skipped_pages")), ints(c.str("uncertain_pages")),
                        vault.open(c.str("warnings"))?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
                    ),
                    textBytes = c.getLong(c.getColumnIndexOrThrow("text_bytes")),
                    importedAtMillis = c.getLong(c.getColumnIndexOrThrow("imported_at")),
                    pageCount = c.int("page_count"),
                )
            }
        }
        return docs
    }

    private fun loadBlocks(db: SQLiteDatabase, libraryId: String, docId: String, rev: Int): List<Block> {
        val out = mutableListOf<Block>()
        db.rawQuery(
            "SELECT * FROM blocks WHERE library_id = ? AND doc_id = ? AND revision = ? ORDER BY ordinal",
            arrayOf(libraryId, docId, rev.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out += Block(
                    ordinal = c.getInt(c.getColumnIndexOrThrow("ordinal")),
                    kind = BlockKind.valueOf(c.str("kind")!!),
                    text = vault.open(c.str("text"))!!,
                    locator = SourceLocator(
                        page = c.int("page"), heading = vault.open(c.str("heading")),
                        paragraph = c.int("paragraph"), table = c.int("tbl"), row = c.int("row"), column = c.int("col"),
                        lineStart = c.int("line_start"), lineEnd = c.int("line_end"),
                    ),
                    box = c.str("box")?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }?.let { Box(it[0], it[1], it[2], it[3]) },
                    fields = vault.open(c.str("fields"))?.let(::decodeFields) ?: emptyList(),
                    section = vault.open(c.str("section")),
                    header = vault.open(c.str("header")),
                    role = c.str("role"),
                    level = c.int("level"),
                    origin = c.str("origin")?.let { o -> Origin.entries.firstOrNull { it.name == o } } ?: Origin.TYPED,
                    confidence = c.getColumnIndexOrThrow("confidence").let { i -> if (c.isNull(i)) null else c.getFloat(i) },
                )
            }
        }
        return out
    }

    override fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // A document id that belongs to another profile is never overwritten.
            val owner = ownerOf(db, rev.docId)
            require(owner == null || owner == libraryId) { "Document belongs to another profile" }
            db.delete("blocks", "library_id = ? AND doc_id = ?", arrayOf(libraryId, rev.docId))
            db.delete("documents", "library_id = ? AND doc_id = ?", arrayOf(libraryId, rev.docId))
            db.insertOrThrow("documents", null, ContentValues().apply {
                put("library_id", libraryId); put("doc_id", rev.docId); put("revision", rev.revision)
                put("name", vault.seal(rev.name)); put("format", rev.format.name); put("text_bytes", rev.textBytes)
                put("imported_at", rev.importedAtMillis); rev.pageCount?.let { put("page_count", it) }
                put("skipped_pages", rev.notes.skippedPages.joinToString(","))
                put("uncertain_pages", rev.notes.uncertainOrderPages.joinToString(","))
                put("warnings", vault.seal(rev.notes.warnings.joinToString("\n")))
                put("format_version", DoreDoc.FORMAT_VERSION)
            })
            for (b in rev.blocks) {
                db.insertOrThrow("blocks", null, ContentValues().apply {
                    put("library_id", libraryId); put("doc_id", rev.docId); put("revision", rev.revision); put("ordinal", b.ordinal)
                    put("kind", b.kind.name); put("text", vault.seal(b.text))
                    b.locator.page?.let { put("page", it) }; b.locator.heading?.let { put("heading", vault.seal(it)) }
                    b.locator.paragraph?.let { put("paragraph", it) }; b.locator.table?.let { put("tbl", it) }
                    b.locator.row?.let { put("row", it) }; b.locator.column?.let { put("col", it) }
                    b.locator.lineStart?.let { put("line_start", it) }; b.locator.lineEnd?.let { put("line_end", it) }
                    b.box?.let { put("box", "${it.x0},${it.y0},${it.x1},${it.y1}") }
                    if (b.fields.isNotEmpty()) put("fields", vault.seal(encodeFields(b.fields)))
                    b.section?.let { put("section", vault.seal(it)) }; b.header?.let { put("header", vault.seal(it)) }
                    b.role?.let { put("role", it) }
                    b.level?.let { put("level", it) }
                    if (b.origin != Origin.TYPED) put("origin", b.origin.name)
                    b.confidence?.let { put("confidence", it) }
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun delete(libraryId: String, docId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("blocks", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
            db.delete("documents", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
            db.delete("chats", "library_id = ? AND scope_key = ?", arrayOf(libraryId, "doc:$docId"))
            db.delete("nicknames", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
            db.delete("reading_places", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
            db.delete("bookmarks", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ------------------------------------------------------------------ reading and listening

    /** Where Listen (part index) and the reader (block ordinal) stopped in a file, for its current revision. */
    data class Place(val listenPart: Int?, val readOrdinal: Int?)

    fun loadPlaces(libraryId: String, revisions: Map<String, Int>): Map<String, Place> {
        val out = mutableMapOf<String, Place>()
        readableDatabase.rawQuery("SELECT doc_id, revision, listen_part, read_ordinal FROM reading_places WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) {
                val doc = c.getString(0)
                // A place made on an older revision of the file points at blocks that may have moved: start over.
                if (revisions[doc] != c.getInt(1)) continue
                out[doc] = Place(if (c.isNull(2)) null else c.getInt(2), if (c.isNull(3)) null else c.getInt(3))
            }
        }
        return out
    }

    fun savePlace(libraryId: String, docId: String, revision: Int, place: Place) {
        writableDatabase.insertWithOnConflict("reading_places", null, ContentValues().apply {
            put("library_id", libraryId); put("doc_id", docId); put("revision", revision)
            if (place.listenPart != null) put("listen_part", place.listenPart) else putNull("listen_part")
            if (place.readOrdinal != null) put("read_ordinal", place.readOrdinal) else putNull("read_ordinal")
            put("updated_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Bookmarked block ordinals per file, for each file's current revision only. */
    fun loadBookmarks(libraryId: String, revisions: Map<String, Int>): Map<String, Set<Int>> {
        val out = mutableMapOf<String, MutableSet<Int>>()
        readableDatabase.rawQuery("SELECT doc_id, revision, ordinal FROM bookmarks WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) if (revisions[c.getString(0)] == c.getInt(1)) out.getOrPut(c.getString(0)) { mutableSetOf() } += c.getInt(2)
        }
        return out
    }

    fun setBookmark(libraryId: String, docId: String, revision: Int, ordinal: Int, on: Boolean) {
        val db = writableDatabase
        if (on) db.insertWithOnConflict("bookmarks", null, ContentValues().apply {
            put("library_id", libraryId); put("doc_id", docId); put("revision", revision); put("ordinal", ordinal); put("created_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_IGNORE)
        else db.delete("bookmarks", "library_id = ? AND doc_id = ? AND revision = ? AND ordinal = ?", arrayOf(libraryId, docId, revision.toString(), ordinal.toString()))
    }

    /** The profile's "Say it like this" list (sealed: it can hold names). */
    fun loadPronunciations(libraryId: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        readableDatabase.rawQuery("SELECT word, say FROM pronunciations WHERE library_id = ? ORDER BY created_at", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) { val w = vault.open(c.getString(0)); val s = vault.open(c.getString(1)); if (w != null && s != null) out[w] = s }
        }
        return out
    }

    fun savePronunciations(libraryId: String, list: Map<String, String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("pronunciations", "library_id = ?", arrayOf(libraryId))
            var at = System.currentTimeMillis()
            for ((w, s) in list) db.insert("pronunciations", null, ContentValues().apply {
                put("library_id", libraryId); put("word", vault.seal(w)); put("say", vault.seal(s)); put("created_at", at++)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ------------------------------------------------------------------ chat history

    override fun loadChat(libraryId: String, scopeKey: String): List<StoredTurn> {
        val out = mutableListOf<StoredTurn>()
        readableDatabase.rawQuery(
            "SELECT seq, asked_at, question, answer FROM chats WHERE library_id = ? AND scope_key = ? ORDER BY seq",
            arrayOf(libraryId, scopeKey),
        ).use { c ->
            while (c.moveToNext()) out += StoredTurn(
                c.getLong(0), c.getLong(1), vault.open(c.getString(2))!!, if (c.isNull(3)) null else vault.open(c.getString(3)),
            )
        }
        return out
    }

    override fun saveTurn(libraryId: String, scopeKey: String, turn: StoredTurn) {
        writableDatabase.insertWithOnConflict("chats", null, ContentValues().apply {
            put("library_id", libraryId); put("scope_key", scopeKey); put("seq", turn.seq); put("asked_at", turn.askedAtMillis)
            put("question", vault.seal(turn.question)); turn.answerJson?.let { put("answer", vault.seal(it)) }
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun clearChat(libraryId: String, scopeKey: String) {
        writableDatabase.delete("chats", "library_id = ? AND scope_key = ?", arrayOf(libraryId, scopeKey))
    }

    override fun chatSummaries(libraryId: String): List<ChatSummary> {
        val out = mutableListOf<ChatSummary>()
        readableDatabase.rawQuery(
            """SELECT scope_key, COUNT(*), MAX(asked_at),
                (SELECT question FROM chats c2 WHERE c2.library_id = c.library_id AND c2.scope_key = c.scope_key ORDER BY seq DESC LIMIT 1)
               FROM chats c WHERE library_id = ? GROUP BY scope_key ORDER BY MAX(asked_at) DESC""",
            arrayOf(libraryId),
        ).use { c ->
            while (c.moveToNext()) out += ChatSummary(c.getString(0), c.getInt(1), c.getLong(2), vault.open(c.getString(3)).orEmpty())
        }
        return out
    }

    // ------------------------------------------------------------------ helpers

    private fun ownerOf(db: SQLiteDatabase, docId: String): String? =
        db.rawQuery("SELECT library_id FROM documents WHERE doc_id = ? LIMIT 1", arrayOf(docId)).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun ownedDocIds(db: SQLiteDatabase, libraryId: String): Set<String> =
        db.rawQuery("SELECT doc_id FROM documents WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    private fun encodeFields(fs: List<FieldSpan>): String = JSONArray().apply {
        fs.forEach { f -> put(JSONObject().put("l", f.label).put("s", f.start).put("e", f.end).put("t", f.typed)) }
    }.toString()

    private fun decodeFields(s: String): List<FieldSpan> = runCatching {
        val a = JSONArray(s)
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> FieldSpan(o.getString("l"), o.getInt("s"), o.getInt("e"), o.optBoolean("t")) } }
    }.getOrDefault(emptyList())

    private fun ints(s: String?): List<Int> = s?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
}

private fun Cursor.str(name: String): String? = getColumnIndexOrThrow(name).let { if (isNull(it)) null else getString(it) }
private fun Cursor.int(name: String): Int? = getColumnIndexOrThrow(name).let { if (isNull(it)) null else getInt(it) }
