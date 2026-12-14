package app.smartconvo.communities

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONObject

/** A publication opened on this phone: which library document holds it, and which version it was. */
data class Link(val publicationId: String, val docId: String, val sha256: String, val title: String, val communityName: String)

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
            val l = Link(o.getString("p"), o.getString("d"), o.getString("s"), o.optString("t"), o.optString("c"))
            byDoc[l.docId] = l
        }
    }

    fun forPublication(pid: String): Link? = byDoc.values.firstOrNull { it.publicationId == pid }

    fun save(l: Link) {
        byDoc.values.filter { it.publicationId == l.publicationId }.forEach { byDoc.remove(it.docId) }
        byDoc[l.docId] = l
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(l.publicationId, JSONObject().put("p", l.publicationId).put("d", l.docId).put("s", l.sha256)
                .put("t", l.title).put("c", l.communityName).toString()).apply()
    }

    /** Forget links whose document was deleted from the library. */
    fun prune(existing: Set<String>) {
        val gone = byDoc.values.filter { it.docId !in existing }
        if (gone.isEmpty()) return
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        gone.forEach { byDoc.remove(it.docId); e.remove(it.publicationId) }
        e.apply()
    }
}
