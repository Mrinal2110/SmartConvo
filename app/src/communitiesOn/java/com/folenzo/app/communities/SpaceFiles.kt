package com.folenzo.app.communities

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.security.Originals
import com.folenzo.app.ui.UNDO_MS
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A file kept in My Space as it is. [from] is the post's file it was downloaded from ("post|file"), null for the person's own. */
internal data class SpaceFile(val id: String, val name: String, val mime: String, val size: Long, val at: Long, val from: String? = null, val changed: Int = 0, val changedAt: Long = 0)

/**
 * The My Space files that aren't documents folenzo reads: pictures, web pages and code, and downloads of any kind it couldn't
 * read. They are kept encrypted like every original ([Originals]); this is the list of them. Each account has its own.
 * Used on the main thread.
 */
internal object SpaceFiles {
    private const val PREFS = "folenzo_space_files"
    private var ctx: Context? = null
    private var account: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Newest first. */
    var rows by mutableStateOf<List<SpaceFile>>(emptyList())
        private set

    fun init(context: Context) { ctx = context.applicationContext }

    private fun prefs() = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun store() = ctx?.let { Originals(it) }

    /** Switches to an account's own files (null: signed out). */
    fun use(uid: String?) {
        if (uid == account) return
        account = uid
        val raw = uid?.let { prefs()?.getString(it, null) }
        rows = if (raw == null) emptyList() else runCatching {
            val list = JSONArray(raw)
            (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                SpaceFile(o.getString("i"), o.getString("n"), o.getString("m"), o.optLong("s"), o.optLong("a"), o.optString("f").ifEmpty { null }, changedAt = o.optLong("c"))
            }
        }.getOrDefault(emptyList())
    }

    /** The account was deleted: its files go from the phone too. */
    fun erase() {
        val uid = account
        val gone = rows
        use(null)
        if (uid != null) prefs()?.edit()?.remove(uid)?.apply()
        store()?.let { s -> gone.forEach { s.delete(it.id) } }
    }

    fun find(id: String) = rows.firstOrNull { it.id == id }
    fun forFile(pid: String, file: Int) = rows.firstOrNull { it.from == "$pid|$file" }

    suspend fun read(id: String): ByteArray? = withContext(Dispatchers.IO) { runCatching { store()?.read(id) }.getOrNull() }

    suspend fun add(name: String, mime: String, bytes: ByteArray, from: String? = null): SpaceFile {
        val f = SpaceFile("sf" + UUID.randomUUID().toString().replace("-", ""), name, mime, bytes.size.toLong(), System.currentTimeMillis(), from)
        withContext(Dispatchers.IO) { requireNotNull(store()).save(f.id, bytes) }
        rows = listOf(f) + rows.filterNot { from != null && it.from == from }
        keep()
        return f
    }

    /** A new name, and new contents when [bytes] are given. */
    suspend fun change(id: String, name: String, bytes: ByteArray? = null) {
        if (bytes != null) withContext(Dispatchers.IO) { requireNotNull(store()).save(id, bytes) }
        rows = rows.map { if (it.id == id) it.copy(name = name, size = bytes?.size?.toLong() ?: it.size, changed = it.changed + if (bytes == null) 0 else 1, changedAt = System.currentTimeMillis()) else it }
        keep()
    }

    /** Takes a file out at once and deletes it a little later. Returns what puts it back, which works until then. */
    fun hide(id: String): () -> Unit {
        val row = find(id) ?: return {}
        val owner = account
        rows = rows - row
        val job = scope.launch { delay(UNDO_MS + 1_500); keep(); store()?.let { s -> withContext(Dispatchers.IO) { s.delete(id) } }; if (account == owner) AppData.delete(id) }
        return { if (job.isActive && account == owner) { job.cancel(); rows = (rows + row).sortedByDescending { it.at } } }
    }

    private fun keep() {
        val uid = account ?: return
        val list = JSONArray()
        rows.forEach { list.put(JSONObject().put("i", it.id).put("n", it.name).put("m", it.mime).put("s", it.size).put("a", it.at).put("f", it.from.orEmpty()).put("c", it.changedAt)) }
        prefs()?.edit()?.putString(uid, list.toString())?.apply()
    }
}
