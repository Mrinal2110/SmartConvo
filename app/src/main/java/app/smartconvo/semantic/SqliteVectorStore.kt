package app.smartconvo.semantic

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.smartconvo.engine.semantic.VectorStore
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * MiniLM passage vectors in their own database (vectors.db), separate from the documents and
 * their text. App-private and excluded from backups like the rest of the app's data.
 */
class SqliteVectorStore(context: Context) : SQLiteOpenHelper(context, "vectors.db", null, 1), VectorStore {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE passage_vectors(
                library_id TEXT NOT NULL, model_id TEXT NOT NULL, revision_key TEXT NOT NULL,
                passage_key TEXT NOT NULL, vector BLOB NOT NULL,
                PRIMARY KEY(library_id, model_id, passage_key))""",
        )
        db.execSQL("CREATE INDEX passage_vectors_rev ON passage_vectors(library_id, revision_key)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun load(libraryId: String, modelId: String): Map<String, FloatArray> {
        val out = HashMap<String, FloatArray>()
        readableDatabase.rawQuery(
            "SELECT passage_key, vector FROM passage_vectors WHERE library_id = ? AND model_id = ?", arrayOf(libraryId, modelId),
        ).use { c -> while (c.moveToNext()) out[c.getString(0)] = decode(c.getBlob(1)) }
        return out
    }

    override fun put(libraryId: String, modelId: String, vectors: Map<String, FloatArray>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((key, v) in vectors) {
                db.insertWithOnConflict("passage_vectors", null, ContentValues().apply {
                    put("library_id", libraryId); put("model_id", modelId)
                    put("revision_key", key.substringBefore('#')); put("passage_key", key); put("vector", encode(v))
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun retain(libraryId: String, modelId: String, liveRevisionKeys: Set<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("passage_vectors", "library_id = ? AND model_id != ?", arrayOf(libraryId, modelId))
            val stale = mutableListOf<String>()
            db.rawQuery("SELECT DISTINCT revision_key FROM passage_vectors WHERE library_id = ?", arrayOf(libraryId)).use { c ->
                while (c.moveToNext()) c.getString(0).takeIf { it !in liveRevisionKeys }?.let(stale::add)
            }
            for (r in stale) db.delete("passage_vectors", "library_id = ? AND revision_key = ?", arrayOf(libraryId, r))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun encode(v: FloatArray): ByteArray =
        ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(v) }.array()

    private fun decode(b: ByteArray): FloatArray =
        FloatArray(b.size / 4).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
}
