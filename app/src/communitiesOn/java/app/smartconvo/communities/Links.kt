package app.smartconvo.communities

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONObject

/**
 * A post's file kept on this phone: which library document holds it, and which version of the post it was. [file] 0 is
 * the main file. [sha256] is always the post's own, which is what the cloud checks a question against.
 */
data class Link(val publicationId: String, val docId: String, val sha256: String, val title: String, val communityName: String, val file: Int = 0) {
    /** Where it is kept: the post's id for the main file, as before files had their own link. */
    val key get() = if (file == 0) publicationId else "$publicationId|$file"
}

/**
 * Publication -> local document, kept in app-private preferences (ids and titles only; the text lives in
 * the encrypted library like any document). Lets Ask offer "Ask the publisher" for that document only.
 */
object Links {
    private const val PREFS = "dore_communities_links"
    private lateinit var ctx: Context
    val byDoc = mutableStateMapOf<String, Link>()

    fun init(context: Context) {
        ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        for ((_, v) in prefs.all) {
            val o = runCatching { JSONObject(v as String) }.getOrNull() ?: continue
            val l = Link(o.getString("p"), o.getString("d"), o.getString("s"), o.optString("t"), o.optString("c"), o.optInt("f"))
            byDoc[l.docId] = l
        }
    }

    fun forFile(pid: String, file: Int): Link? = byDoc.values.firstOrNull { it.publicationId == pid && it.file == file }

    fun save(l: Link) {
        byDoc.values.filter { it.key == l.key }.forEach { byDoc.remove(it.docId) }
        byDoc[l.docId] = l
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(l.key, JSONObject().put("p", l.publicationId).put("d", l.docId).put("s", l.sha256)
                .put("t", l.title).put("c", l.communityName).put("f", l.file).toString()).apply()
    }

    /** Forget links whose document was deleted from the library. */
    fun prune(existing: Set<String>) {
        val gone = byDoc.values.filter { it.docId !in existing }
        if (gone.isEmpty()) return
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        gone.forEach { byDoc.remove(it.docId); e.remove(it.key) }
        e.apply()
    }
}
