package app.smartconvo.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.ExtractionNotes
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.FolderReport
import app.smartconvo.engine.library.FolderStore
import app.smartconvo.engine.library.LibraryStore

/**
 * Local SQLite storage of immutable extracted revisions. A revision and the removal of the
 * revision it replaces are written in one transaction, so a failed replacement leaves the
 * previous revision intact. The database lives in app-private storage, excluded from backups.
 */
class SqliteLibraryStore(context: Context) :
    SQLiteOpenHelper(context, "smartconvo.db", null, 2), LibraryStore, FolderStore {

    /** Whether the packaged SQLite build supports FTS5 (verified at runtime, as the handoff asks). */
    val fts5Available: Boolean by lazy {
        try {
            writableDatabase.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS temp.fts5_probe USING fts5(x)")
            writableDatabase.execSQL("DROP TABLE IF EXISTS temp.fts5_probe")
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE documents(
                library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL,
                name TEXT NOT NULL, format TEXT NOT NULL, text_bytes INTEGER NOT NULL,
                imported_at INTEGER NOT NULL, page_count INTEGER,
                skipped_pages TEXT, uncertain_pages TEXT, warnings TEXT,
                PRIMARY KEY(library_id, doc_id))""",
        )
        db.execSQL(
            """CREATE TABLE blocks(
                doc_id TEXT NOT NULL, revision INTEGER NOT NULL, ordinal INTEGER NOT NULL,
                kind TEXT NOT NULL, text TEXT NOT NULL,
                page INTEGER, heading TEXT, paragraph INTEGER, tbl INTEGER, row INTEGER, col INTEGER,
                line_start INTEGER, line_end INTEGER,
                PRIMARY KEY(doc_id, revision, ordinal))""",
        )
        createFolders(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createFolders(db)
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

    override fun loadFolders(libraryId: String): List<Folder> {
        val out = mutableListOf<Folder>()
        readableDatabase.rawQuery("SELECT * FROM folders WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            fun str(name: String): String? = c.getColumnIndexOrThrow(name).let { if (c.isNull(it)) null else c.getString(it) }
            while (c.moveToNext()) {
                val reportText = str("report_text")
                out += Folder(
                    id = str("folder_id")!!, name = str("name")!!,
                    docIds = str("doc_ids")!!.split(',').filter { it.isNotBlank() },
                    createdAtMillis = c.getLong(c.getColumnIndexOrThrow("created_at")),
                    report = reportText?.let {
                        FolderReport(it, str("report_sources").orEmpty().split(',').filter { k -> k.isNotBlank() }.toSet(),
                            c.getLong(c.getColumnIndexOrThrow("report_made_at")))
                    },
                )
            }
        }
        return out
    }

    override fun saveFolder(libraryId: String, folder: Folder) {
        writableDatabase.insertWithOnConflict("folders", null, ContentValues().apply {
            put("library_id", libraryId); put("folder_id", folder.id); put("name", folder.name)
            put("doc_ids", folder.docIds.joinToString(",")); put("created_at", folder.createdAtMillis)
            folder.report?.let { put("report_text", it.text); put("report_sources", it.sourceKeys.joinToString(",")); put("report_made_at", it.madeAtMillis) }
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteFolder(libraryId: String, folderId: String) {
        writableDatabase.delete("folders", "library_id = ? AND folder_id = ?", arrayOf(libraryId, folderId))
    }

    override fun loadAll(libraryId: String): List<DocumentRevision> {
        val db = readableDatabase
        val docs = mutableListOf<DocumentRevision>()
        db.rawQuery("SELECT * FROM documents WHERE library_id = ?", arrayOf(libraryId)).use { c ->
            while (c.moveToNext()) {
                val docId = c.getString(c.getColumnIndexOrThrow("doc_id"))
                val rev = c.getInt(c.getColumnIndexOrThrow("revision"))
                docs += DocumentRevision(
                    docId = docId, revision = rev,
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    format = DocFormat.valueOf(c.getString(c.getColumnIndexOrThrow("format"))),
                    blocks = loadBlocks(db, docId, rev),
                    notes = ExtractionNotes(
                        ints(c.getString(c.getColumnIndexOrThrow("skipped_pages"))),
                        ints(c.getString(c.getColumnIndexOrThrow("uncertain_pages"))),
                        c.getString(c.getColumnIndexOrThrow("warnings"))?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
                    ),
                    textBytes = c.getLong(c.getColumnIndexOrThrow("text_bytes")),
                    importedAtMillis = c.getLong(c.getColumnIndexOrThrow("imported_at")),
                    pageCount = c.getColumnIndexOrThrow("page_count").let { if (c.isNull(it)) null else c.getInt(it) },
                )
            }
        }
        return docs
    }

    private fun loadBlocks(db: SQLiteDatabase, docId: String, rev: Int): List<Block> {
        val out = mutableListOf<Block>()
        db.rawQuery("SELECT * FROM blocks WHERE doc_id = ? AND revision = ? ORDER BY ordinal", arrayOf(docId, rev.toString())).use { c ->
            fun int(name: String): Int? = c.getColumnIndexOrThrow(name).let { if (c.isNull(it)) null else c.getInt(it) }
            while (c.moveToNext()) {
                out += Block(
                    ordinal = c.getInt(c.getColumnIndexOrThrow("ordinal")),
                    kind = BlockKind.valueOf(c.getString(c.getColumnIndexOrThrow("kind"))),
                    text = c.getString(c.getColumnIndexOrThrow("text")),
                    locator = SourceLocator(
                        page = int("page"), heading = c.getString(c.getColumnIndexOrThrow("heading")),
                        paragraph = int("paragraph"), table = int("tbl"), row = int("row"), column = int("col"),
                        lineStart = int("line_start"), lineEnd = int("line_end"),
                    ),
                )
            }
        }
        return out
    }

    override fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("blocks", "doc_id = ?", arrayOf(rev.docId))
            db.delete("documents", "library_id = ? AND doc_id = ?", arrayOf(libraryId, rev.docId))
            db.insertOrThrow("documents", null, ContentValues().apply {
                put("library_id", libraryId); put("doc_id", rev.docId); put("revision", rev.revision)
                put("name", rev.name); put("format", rev.format.name); put("text_bytes", rev.textBytes)
                put("imported_at", rev.importedAtMillis); rev.pageCount?.let { put("page_count", it) }
                put("skipped_pages", rev.notes.skippedPages.joinToString(","))
                put("uncertain_pages", rev.notes.uncertainOrderPages.joinToString(","))
                put("warnings", rev.notes.warnings.joinToString("\n"))
            })
            for (b in rev.blocks) {
                db.insertOrThrow("blocks", null, ContentValues().apply {
                    put("doc_id", rev.docId); put("revision", rev.revision); put("ordinal", b.ordinal)
                    put("kind", b.kind.name); put("text", b.text)
                    b.locator.page?.let { put("page", it) }; b.locator.heading?.let { put("heading", it) }
                    b.locator.paragraph?.let { put("paragraph", it) }; b.locator.table?.let { put("tbl", it) }
                    b.locator.row?.let { put("row", it) }; b.locator.column?.let { put("col", it) }
                    b.locator.lineStart?.let { put("line_start", it) }; b.locator.lineEnd?.let { put("line_end", it) }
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
            db.delete("blocks", "doc_id = ?", arrayOf(docId))
            db.delete("documents", "library_id = ? AND doc_id = ?", arrayOf(libraryId, docId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun ints(s: String?): List<Int> = s?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
}
