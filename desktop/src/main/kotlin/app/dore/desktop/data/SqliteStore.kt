package app.dore.desktop.data

import app.dore.desktop.security.Vault
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Box
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.ExtractionNotes
import app.smartconvo.engine.FieldSpan
import app.smartconvo.engine.Origin
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.doc.DoreDoc
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.FolderReport
import app.smartconvo.engine.library.FolderStore
import app.smartconvo.engine.library.LibraryStore
import app.smartconvo.engine.library.NicknameStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types

/**
 * Local SQLite storage of extracted revisions, Stacks (folders) and chat history, with the same tables and
 * the same security rules as the Android app's SqliteLibraryStore:
 * - every row carries its profile (library_id) and every query filters by it;
 * - text that could identify a person is encrypted with [Vault] before it is written;
 * - the database lives in the user's local app data folder, not roamed to other PCs.
 */
class SqliteStore(file: File, private val vault: Vault) : LibraryStore, FolderStore, ChatStore, NicknameStore, AutoCloseable {

    private val conn: Connection = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").apply {
        createStatement().use { s ->
            s.execute("PRAGMA journal_mode=WAL")
            s.execute("PRAGMA foreign_keys=OFF")
        }
    }
    private val lock = Any()

    init { migrate() }

    override fun close() = synchronized(lock) { conn.close() }

    private fun migrate() = synchronized(lock) {
        val version = conn.createStatement().use { s -> s.executeQuery("PRAGMA user_version").use { it.next(); it.getInt(1) } }
        if (version >= SCHEMA) return@synchronized
        tx {
            conn.createStatement().use { s ->
                s.execute(
                    """CREATE TABLE IF NOT EXISTS documents(
                        library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL,
                        name TEXT NOT NULL, format TEXT NOT NULL, text_bytes INTEGER NOT NULL,
                        imported_at INTEGER NOT NULL, page_count INTEGER,
                        skipped_pages TEXT, uncertain_pages TEXT, warnings TEXT, format_version INTEGER,
                        PRIMARY KEY(library_id, doc_id))""",
                )
                s.execute(
                    """CREATE TABLE IF NOT EXISTS blocks(
                        library_id TEXT NOT NULL, doc_id TEXT NOT NULL, revision INTEGER NOT NULL, ordinal INTEGER NOT NULL,
                        kind TEXT NOT NULL, text TEXT NOT NULL,
                        page INTEGER, heading TEXT, paragraph INTEGER, tbl INTEGER, row INTEGER, col INTEGER,
                        line_start INTEGER, line_end INTEGER,
                        box TEXT, fields TEXT, section TEXT, header TEXT, role TEXT,
                        level INTEGER, origin TEXT, confidence REAL,
                        PRIMARY KEY(library_id, doc_id, revision, ordinal))""",
                )
                s.execute(
                    """CREATE TABLE IF NOT EXISTS folders(
                        library_id TEXT NOT NULL, folder_id TEXT NOT NULL, name TEXT NOT NULL,
                        doc_ids TEXT NOT NULL, created_at INTEGER NOT NULL,
                        report_text TEXT, report_sources TEXT, report_made_at INTEGER,
                        PRIMARY KEY(library_id, folder_id))""",
                )
                s.execute(
                    """CREATE TABLE IF NOT EXISTS chats(
                        library_id TEXT NOT NULL, scope_key TEXT NOT NULL, seq INTEGER NOT NULL,
                        asked_at INTEGER NOT NULL, question TEXT NOT NULL, answer TEXT,
                        PRIMARY KEY(library_id, scope_key, seq))""",
                )
                // Nicknames live apart from revisions, so a re-imported file keeps its nickname. Original names stay as they are.
                s.execute(
                    """CREATE TABLE IF NOT EXISTS nicknames(
                        library_id TEXT NOT NULL, doc_id TEXT NOT NULL, nickname TEXT NOT NULL,
                        PRIMARY KEY(library_id, doc_id))""",
                )
                s.execute("PRAGMA user_version = $SCHEMA")
            }
        }
    }

    // ------------------------------------------------------------------ folders

    override fun loadFolders(libraryId: String): List<Folder> = synchronized(lock) {
        query("SELECT * FROM folders WHERE library_id = ?", libraryId) { r ->
            val reportText = vault.open(r.str("report_text"))
            Folder(
                id = r.str("folder_id")!!, name = vault.open(r.str("name"))!!,
                docIds = r.str("doc_ids")!!.split(',').filter { it.isNotBlank() },
                createdAtMillis = r.getLong("created_at"),
                report = reportText?.let {
                    FolderReport(it, r.str("report_sources").orEmpty().split(',').filter { k -> k.isNotBlank() }.toSet(), r.getLong("report_made_at"))
                },
            )
        }
    }

    override fun saveFolder(libraryId: String, folder: Folder) = synchronized(lock) {
        // A folder may only hold this profile's documents.
        val own = ownedDocIds(libraryId)
        conn.prepareStatement(
            """INSERT OR REPLACE INTO folders(library_id, folder_id, name, doc_ids, created_at, report_text, report_sources, report_made_at)
               VALUES(?,?,?,?,?,?,?,?)""",
        ).use { p ->
            p.bind(
                libraryId, folder.id, vault.seal(folder.name), folder.docIds.filter { it in own }.joinToString(","), folder.createdAtMillis,
                folder.report?.let { vault.seal(it.text) }, folder.report?.sourceKeys?.joinToString(","), folder.report?.madeAtMillis,
            )
            p.executeUpdate()
        }
        Unit
    }

    override fun deleteFolder(libraryId: String, folderId: String) = synchronized(lock) {
        tx {
            update("DELETE FROM folders WHERE library_id = ? AND folder_id = ?", libraryId, folderId)
            update("DELETE FROM chats WHERE library_id = ? AND scope_key = ?", libraryId, "folder:$folderId")
        }
    }

    // ------------------------------------------------------------------ documents

    override fun loadAll(libraryId: String): List<DocumentRevision> = synchronized(lock) {
        val rows = query("SELECT * FROM documents WHERE library_id = ?", libraryId) { r ->
            DocRow(
                docId = r.str("doc_id")!!, revision = r.getInt("revision"), name = vault.open(r.str("name"))!!,
                format = DocFormat.valueOf(r.str("format")!!),
                notes = ExtractionNotes(
                    ints(r.str("skipped_pages")), ints(r.str("uncertain_pages")),
                    vault.open(r.str("warnings"))?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
                ),
                textBytes = r.getLong("text_bytes"), importedAt = r.getLong("imported_at"), pageCount = r.int("page_count"),
            )
        }
        rows.map { d ->
            DocumentRevision(
                docId = d.docId, revision = d.revision, name = d.name, format = d.format,
                blocks = loadBlocks(libraryId, d.docId, d.revision), notes = d.notes,
                textBytes = d.textBytes, importedAtMillis = d.importedAt, pageCount = d.pageCount,
            )
        }
    }

    private class DocRow(
        val docId: String, val revision: Int, val name: String, val format: DocFormat, val notes: ExtractionNotes,
        val textBytes: Long, val importedAt: Long, val pageCount: Int?,
    )

    private fun loadBlocks(libraryId: String, docId: String, rev: Int): List<Block> =
        query("SELECT * FROM blocks WHERE library_id = ? AND doc_id = ? AND revision = ? ORDER BY ordinal", libraryId, docId, rev) { r ->
            Block(
                ordinal = r.getInt("ordinal"),
                kind = BlockKind.valueOf(r.str("kind")!!),
                text = vault.open(r.str("text"))!!,
                locator = SourceLocator(
                    page = r.int("page"), heading = vault.open(r.str("heading")),
                    paragraph = r.int("paragraph"), table = r.int("tbl"), row = r.int("row"), column = r.int("col"),
                    lineStart = r.int("line_start"), lineEnd = r.int("line_end"),
                ),
                box = r.str("box")?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }?.let { Box(it[0], it[1], it[2], it[3]) },
                fields = vault.open(r.str("fields"))?.let(::decodeFields) ?: emptyList(),
                section = vault.open(r.str("section")),
                header = vault.open(r.str("header")),
                role = r.str("role"),
                level = r.int("level"),
                origin = r.str("origin")?.let { o -> Origin.entries.firstOrNull { it.name == o } } ?: Origin.TYPED,
                confidence = r.getFloat("confidence").takeUnless { r.wasNull() },
            )
        }

    override fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?) = synchronized(lock) {
        tx {
            // A document id that belongs to another profile is never overwritten.
            val owner = query("SELECT library_id FROM documents WHERE doc_id = ? LIMIT 1", rev.docId) { it.getString(1) }.firstOrNull()
            require(owner == null || owner == libraryId) { "Document belongs to another profile" }
            update("DELETE FROM blocks WHERE library_id = ? AND doc_id = ?", libraryId, rev.docId)
            update("DELETE FROM documents WHERE library_id = ? AND doc_id = ?", libraryId, rev.docId)
            update(
                """INSERT INTO documents(library_id, doc_id, revision, name, format, text_bytes, imported_at, page_count,
                   skipped_pages, uncertain_pages, warnings, format_version) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)""",
                libraryId, rev.docId, rev.revision, vault.seal(rev.name), rev.format.name, rev.textBytes, rev.importedAtMillis, rev.pageCount,
                rev.notes.skippedPages.joinToString(","), rev.notes.uncertainOrderPages.joinToString(","),
                vault.seal(rev.notes.warnings.joinToString("\n")), DoreDoc.FORMAT_VERSION,
            )
            conn.prepareStatement(
                """INSERT INTO blocks(library_id, doc_id, revision, ordinal, kind, text, page, heading, paragraph, tbl, row, col,
                   line_start, line_end, box, fields, section, header, role, level, origin, confidence)
                   VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
            ).use { p ->
                for (b in rev.blocks) {
                    val l = b.locator
                    p.bind(
                        libraryId, rev.docId, rev.revision, b.ordinal, b.kind.name, vault.seal(b.text),
                        l.page, l.heading?.let(vault::seal), l.paragraph, l.table, l.row, l.column, l.lineStart, l.lineEnd,
                        b.box?.let { "${it.x0},${it.y0},${it.x1},${it.y1}" },
                        b.fields.takeIf { it.isNotEmpty() }?.let { vault.seal(encodeFields(it)) },
                        b.section?.let(vault::seal), b.header?.let(vault::seal), b.role, b.level,
                        b.origin.takeIf { it != Origin.TYPED }?.name, b.confidence,
                    )
                    p.addBatch()
                }
                p.executeBatch()
            }
        }
    }

    override fun delete(libraryId: String, docId: String) = synchronized(lock) {
        tx {
            update("DELETE FROM blocks WHERE library_id = ? AND doc_id = ?", libraryId, docId)
            update("DELETE FROM documents WHERE library_id = ? AND doc_id = ?", libraryId, docId)
            update("DELETE FROM chats WHERE library_id = ? AND scope_key = ?", libraryId, "doc:$docId")
            update("DELETE FROM nicknames WHERE library_id = ? AND doc_id = ?", libraryId, docId)
        }
    }

    // ------------------------------------------------------------------ nicknames

    /** Document id to nickname, for this profile (the engine's Nicknames applies the rules). Encrypted like names. */
    override fun loadNicknames(libraryId: String): Map<String, String> = synchronized(lock) {
        query("SELECT doc_id, nickname FROM nicknames WHERE library_id = ?", libraryId) { r -> r.getString(1) to vault.open(r.getString(2))!! }.toMap()
    }

    /** Sets or, with a blank [nickname], clears a document's nickname. Only this profile's documents can have one. */
    override fun saveNickname(libraryId: String, docId: String, nickname: String?) = synchronized(lock) {
        val clean = nickname?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) { update("DELETE FROM nicknames WHERE library_id = ? AND doc_id = ?", libraryId, docId); return@synchronized }
        require(docId in ownedDocIds(libraryId)) { "Document belongs to another profile" }
        update("INSERT OR REPLACE INTO nicknames(library_id, doc_id, nickname) VALUES(?,?,?)", libraryId, docId, vault.seal(clean))
        Unit
    }

    // ------------------------------------------------------------------ chat history

    override fun loadChat(libraryId: String, scopeKey: String): List<StoredTurn> = synchronized(lock) {
        query("SELECT seq, asked_at, question, answer FROM chats WHERE library_id = ? AND scope_key = ? ORDER BY seq", libraryId, scopeKey) { r ->
            StoredTurn(r.getLong(1), r.getLong(2), vault.open(r.getString(3))!!, r.getString(4)?.let(vault::open))
        }
    }

    override fun saveTurn(libraryId: String, scopeKey: String, turn: StoredTurn) = synchronized(lock) {
        update(
            "INSERT OR REPLACE INTO chats(library_id, scope_key, seq, asked_at, question, answer) VALUES(?,?,?,?,?,?)",
            libraryId, scopeKey, turn.seq, turn.askedAtMillis, vault.seal(turn.question), turn.answerJson?.let(vault::seal),
        )
        Unit
    }

    override fun clearChat(libraryId: String, scopeKey: String) = synchronized(lock) {
        update("DELETE FROM chats WHERE library_id = ? AND scope_key = ?", libraryId, scopeKey)
        Unit
    }

    override fun chatSummaries(libraryId: String): List<ChatSummary> = synchronized(lock) {
        query(
            """SELECT scope_key, COUNT(*), MAX(asked_at),
                (SELECT question FROM chats c2 WHERE c2.library_id = c.library_id AND c2.scope_key = c.scope_key ORDER BY seq DESC LIMIT 1)
               FROM chats c WHERE library_id = ? GROUP BY scope_key ORDER BY MAX(asked_at) DESC""",
            libraryId,
        ) { r -> ChatSummary(r.getString(1), r.getInt(2), r.getLong(3), vault.open(r.getString(4)).orEmpty()) }
    }

    // ------------------------------------------------------------------ helpers

    private fun ownedDocIds(libraryId: String): Set<String> =
        query("SELECT doc_id FROM documents WHERE library_id = ?", libraryId) { it.getString(1) }.toSet()

    private inline fun tx(block: () -> Unit) {
        val auto = conn.autoCommit
        conn.autoCommit = false
        try { block(); conn.commit() } catch (e: Throwable) { conn.rollback(); throw e } finally { conn.autoCommit = auto }
    }

    private fun update(sql: String, vararg args: Any?): Int = conn.prepareStatement(sql).use { p -> p.bind(*args); p.executeUpdate() }

    private fun <T> query(sql: String, vararg args: Any?, row: (ResultSet) -> T): List<T> =
        conn.prepareStatement(sql).use { p ->
            p.bind(*args)
            p.executeQuery().use { r -> buildList { while (r.next()) add(row(r)) } }
        }

    private fun PreparedStatement.bind(vararg args: Any?) {
        args.forEachIndexed { i, a ->
            val n = i + 1
            when (a) {
                null -> setNull(n, Types.NULL)
                is String -> setString(n, a)
                is Int -> setInt(n, a)
                is Long -> setLong(n, a)
                is Float -> setFloat(n, a)
                is Double -> setDouble(n, a)
                else -> error("Unsupported SQL value ${a::class}")
            }
        }
    }

    private fun encodeFields(fs: List<FieldSpan>): String = JSONArray().apply {
        fs.forEach { f -> put(JSONObject().put("l", f.label).put("s", f.start).put("e", f.end).put("t", f.typed)) }
    }.toString()

    private fun decodeFields(s: String): List<FieldSpan> = runCatching {
        val a = JSONArray(s)
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> FieldSpan(o.getString("l"), o.getInt("s"), o.getInt("e"), o.optBoolean("t")) } }
    }.getOrDefault(emptyList())

    private fun ints(s: String?): List<Int> = s?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()

    private companion object {
        /** The Android app's version 4 tables (DoRe Document v1) plus nicknames. */
        const val SCHEMA = 5
    }
}

private fun ResultSet.str(name: String): String? = getString(name)
private fun ResultSet.int(name: String): Int? = getInt(name).takeUnless { wasNull() }
