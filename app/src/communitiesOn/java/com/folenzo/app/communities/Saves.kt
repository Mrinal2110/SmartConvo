package com.folenzo.app.communities

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.ui.DockFilter
import com.folenzo.app.ui.UndoNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** One bookmarked file of a post. [file] 0 is the post's main file. */
internal data class SavedRow(
    val pid: String, val file: Int, val name: String, val type: String, val community: String, val at: Long,
    /** Its maker removed it: the time this row goes too. */
    val until: Long? = null,
    /** Its maker changed it: the post with the new one. */
    val newId: String? = null,
    val article: Boolean = false,
) {
    val id get() = "$pid|$file"
    fun asSavedFile() = com.folenzo.app.ui.SavedFile(id, name, type, CommunitiesEntry.fromOf(this), at, Links.forFile(pid, file)?.docId,
        type.lowercase().let { if (runsCode(it) || isPicture(it)) kindWords(it, 0) else "" }, until, pin = runsCode(type.lowercase()), newId = newId, article = article)
}

/**
 * The files this person bookmarked, for the whole app: Home, a post's page, Profile > Saved and My Space all read this
 * one list. A tap shows at once, is written on the phone, and is then sent to the cloud from here and not from the page
 * it was made on, so leaving the page can't cancel it. A tap that can't be sent waits on the phone and is tried again,
 * also after the app is closed. What the cloud answers never overwrites a tap that is still waiting.
 *
 * Everything here runs on the main thread. Each account has its own list.
 */
internal object Saves {
    private const val PREFS = "folenzo_saves"
    private const val FIRST_WAIT = 2_000L
    private const val LONGEST_WAIT = 5 * 60_000L
    /** The cloud's answers that trying again won't change. */
    private val FINAL = setOf(400, 403, 404, 410, 422)

    private var ctx: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var account: String? = null

    /** Newest first. */
    var rows by mutableStateOf<List<SavedRow>>(emptyList())
        private set

    /** Taps the cloud doesn't have yet: the file's id, and whether it is now bookmarked. */
    private val waiting = LinkedHashMap<String, Boolean>()
    /** Goes up with every change, so an answer from the cloud that was asked for before it is dropped. */
    private var changes = 0
    private var sending: Job? = null
    private var resting = false

    /** What puts back the downloaded copy of a file whose bookmark was just taken out. It does nothing once the copy is gone. */
    private val copies = HashMap<String, () -> Unit>()

    fun init(context: Context) { ctx = context.applicationContext }

    private fun prefs() = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Switches to an account's own list (null: signed out). */
    fun use(uid: String?) {
        if (uid == account) return
        sending?.cancel(); sending = null; resting = false
        account = uid
        waiting.clear(); copies.clear(); rows = emptyList(); changes++
        val raw = uid?.let { prefs()?.getString(it, null) }
        if (raw != null) runCatching {
            val o = JSONObject(raw)
            val list = o.getJSONArray("rows")
            rows = (0 until list.length()).map { i ->
                val r = list.getJSONObject(i)
                SavedRow(r.getString("p"), r.getInt("f"), r.getString("n"), r.optString("t"), r.optString("c"), r.optLong("a"), r.optLong("u").takeIf { it > 0 }, r.optString("v").ifEmpty { null }, r.optBoolean("w"))
            }
            val w = o.getJSONObject("waiting")
            w.keys().forEach { waiting[it] = w.getBoolean(it) }
        }
        if (uid != null) refresh()
    }

    /** The account was deleted: its list goes from the phone too. */
    fun erase() {
        val uid = account
        use(null)
        if (uid != null) prefs()?.edit()?.remove(uid)?.apply()
    }

    /** What can still be opened. */
    val open get() = rows.filter { it.until == null }

    fun has(pid: String, file: Int): Boolean = rows.any { it.pid == pid && it.file == file }

    fun toggle(p: Publication, f: PostFile) = set(rowOf(p, f), !has(p.id, f.index))

    /** A post's bookmark on Home stands for every file of it. */
    fun hasAll(p: Publication): Boolean = filesOf(p).filter { !it.gone }.let { l -> l.isNotEmpty() && l.all { has(p.id, it.index) } }
    fun toggleAll(p: Publication) { val on = !hasAll(p); filesOf(p).filter { !it.gone && has(p.id, it.index) != on }.forEach { set(rowOf(p, it), on) } }

    /** Takes a file's downloaded copy out of My Space and returns what puts it back (the app's own library does it). */
    var hideCopy: ((docId: String) -> () -> Unit)? = null

    /** Takes a bookmark out without its own message. Returns what puts it back, null when there was none. */
    fun drop(pid: String, file: Int): (() -> Unit)? {
        val row = rows.firstOrNull { it.pid == pid && it.file == file } ?: return null
        set(row, on = false, offerUndo = false)
        return { set(row, on = true, offerUndo = false) }
    }

    private fun leaveCopy(pid: String, file: Int): (() -> Unit)? =
        Links.forFile(pid, file)?.docId?.let { hideCopy?.invoke(it) } ?: SpaceFiles.forFile(pid, file)?.let { SpaceFiles.hide(it.id) }

    /** A download is kept in My Space, so its file is bookmarked too. It says nothing: the download has its own words. */
    fun keepWith(p: Publication, f: PostFile) { if (!has(p.id, f.index)) set(rowOf(p, f), on = true, offerUndo = false) }

    fun remove(id: String) { rows.firstOrNull { it.id == id }?.let { set(it, false) } }

    private fun rowOf(p: Publication, f: PostFile, at: Long = System.currentTimeMillis()) =
        SavedRow(p.id, f.index, f.name, extOf(p.kind, f.mime), p.byline, at, article = p.kind == "text")

    private fun set(row: SavedRow, on: Boolean, offerUndo: Boolean = true) {
        rows = if (on) (rows.filterNot { it.id == row.id } + row).sortedByDescending { it.at } else rows.filterNot { it.id == row.id }
        waiting.remove(row.id) // the latest tap goes to the end of the line
        waiting[row.id] = on
        if (!on) AppData.dropCode(row.id) else keepApp(row)
        changes++
        keep()
        // Without its bookmark the file leaves My Space, so a copy downloaded to this phone goes with it.
        val copyBack = if (!on && offerUndo) leaveCopy(row.pid, row.file) else null
        if (offerUndo) {
            // Bookmarked again at once: the downloaded copy comes back with it.
            if (on) copies.remove(row.id)?.invoke() else if (copyBack != null) copies[row.id] = copyBack
            // On Home the tab bar says it, and another tap on the bookmark takes it back. Elsewhere there is a note with Undo.
            if (DockFilter.onHome) DockFilter.say(on)
            else UndoNote.show(if (on) "Added" else "Removed") { if (!on) copies.remove(row.id)?.invoke(); set(row, !on, offerUndo = false) }
        }
        send()
    }

    private fun keepApp(row: SavedRow) {
        val c = ctx ?: return
        val p = Seen.publications[row.pid]?.takeIf { row.until == null && runsCode(row.type.lowercase()) } ?: return
        scope.launch { try { FileBytes.keep(c, p, row.file) } catch (e: CancellationException) { throw e } catch (_: Exception) {} } // no signal: it is kept when it is opened
    }

    private fun keep() {
        val uid = account ?: return
        val list = JSONArray()
        rows.forEach { list.put(JSONObject().put("p", it.pid).put("f", it.file).put("n", it.name).put("t", it.type).put("c", it.community).put("a", it.at).put("u", it.until ?: 0L).put("v", it.newId.orEmpty()).put("w", it.article)) }
        val w = JSONObject()
        waiting.forEach { (id, on) -> w.put(id, on) }
        prefs()?.edit()?.putString(uid, JSONObject().put("rows", list).put("waiting", w).toString())?.apply()
    }

    /** Sends what is waiting, one tap at a time, resting longer after each failure. */
    private fun send() {
        if (sending?.isActive == true) {
            if (!resting) return
            sending?.cancel()
        }
        resting = false
        sending = scope.launch {
            var rest = FIRST_WAIT
            while (waiting.isNotEmpty()) {
                val (id, on) = waiting.entries.first().toPair()
                val problem = try {
                    Api.save(id.substringBefore('|'), on, id.substringAfter('|').toInt()); null
                } catch (e: CancellationException) { throw e } catch (e: Exception) { e }
                val refused = problem is ApiError && problem.code in FINAL
                if (problem == null || refused) {
                    // A newer tap on the same file while this one was on its way still has to go.
                    if (waiting[id] == on) {
                        waiting.remove(id)
                        if (refused && on) {
                            rows = rows.filterNot { it.id == id }
                            UndoNote.show(problem?.message ?: "This file can't be saved.")
                        }
                    }
                    changes++
                    keep()
                    rest = FIRST_WAIT
                } else {
                    resting = true
                    delay(rest)
                    resting = false
                    rest = (rest * 2).coerceAtMost(LONGEST_WAIT)
                }
            }
        }
    }

    /** The day after a maker removed a file is over: it goes, also on a phone without internet. */
    private fun clear() {
        val over = rows.filter { it.until != null && it.until <= System.currentTimeMillis() }.ifEmpty { return }
        rows = rows - over.toSet()
        over.forEach { AppData.dropCode(it.id) }
        keep()
    }

    /** Asks the cloud for the list (another phone may have changed it) and sends what is still waiting. */
    fun refresh(): Job {
        clear()
        if (waiting.isNotEmpty()) send()
        return scope.launch {
            // A tap made while the cloud was answering makes that answer old: ask again, a few times at most.
            repeat(3) {
                val before = changes
                val uid = account
                val (got, leaving) = try { Api.saves() } catch (e: CancellationException) { throw e } catch (_: Exception) { return@launch }
                if (uid != account) return@launch
                if (before != changes) return@repeat
                val cloud = got.flatMap { s ->
                    Seen.keep(s.publication)
                    filesOf(s.publication).filter { s.files == null || it.index in s.files }.map { rowOf(s.publication, it, s.at) }
                } + leaving.map { SavedRow(it.pid, it.file, it.name, extOf(it.kind, it.mime), it.community, it.at, it.until, it.newId, it.kind == "text") }
                val mine = rows.associateBy { it.id }
                rows = (cloud.filter { waiting[it.id] != false } + waiting.filterValues { it }.keys.mapNotNull { mine[it] })
                    .distinctBy { it.id }.sortedByDescending { it.at }
                val there = rows.map { it.id }.toSet() // also what its maker removed: the app still works until its day is over
                AppData.confirmCode(there, mine.keys - there)
                keep()
                return@launch
            }
        }
    }
}
