package com.folenzo.app.communities

import android.content.Context
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.security.Originals
import com.folenzo.app.ui.CountFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Counts about files, never what is in them. [types]: how many of each kind (pdf, word, sheet, ...). */
data class Totals(val files: Int = 0, val pages: Int = 0, val words: Long = 0, val pictures: Int = 0, val tables: Int = 0, val topics: Int = 0, val types: Map<String, Int> = emptyMap()) {
    operator fun plus(o: Totals) = Totals(files + o.files, pages + o.pages, words + o.words, pictures + o.pictures, tables + o.tables, topics + o.topics,
        (types.keys + o.types.keys).sorted().associateWith { (types[it] ?: 0) + (o.types[it] ?: 0) })
    /** At the same pace as a file's own reading time. */
    val minutes: Long get() = (words + WORDS_A_MINUTE - 1) / WORDS_A_MINUTE
}

/**
 * My Space in numbers for the profile. Everything is counted on the phone; only the totals are sent (Bru, 22 Dec:
 * "Send only the totals"), and only when they changed. What is kept here per file is its counts and its topics as number
 * codes, so no word of a file is written outside the encrypted library.
 */
internal object SpaceTotals {
    private val one = Mutex()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("folenzo_space_totals", Context.MODE_PRIVATE)

    /** Counts what is new and sends the totals when they changed. Safe to call often. Returns this phone's totals. */
    suspend fun update(context: Context, uid: String, documents: List<DocumentRevision>, originals: Originals): Totals = one.withLock {
        withContext(Dispatchers.Default) {
            val p = prefs(context)
            val known = runCatching { JSONObject(p.getString("files_$uid", "{}")!!) }.getOrDefault(JSONObject())
            val now = JSONObject()
            for (d in documents) {
                ensureActive()
                now.put(d.key, known.optJSONObject(d.key) ?: facts(d, originals))
            }
            if (now.toString() != known.toString()) p.edit().putString("files_$uid", now.toString()).apply()
            val t = sum(now)
            // An empty library that never had anything has nothing to say.
            if (t.toString() != p.getString("sent_$uid", Totals().toString())) runCatching {
                val device = p.getString("device_$uid", null) ?: java.util.UUID.randomUUID().toString().replace("-", "").take(16).also { p.edit().putString("device_$uid", it).apply() }
                Api.sendSpace(device, t)
                p.edit().putString("sent_$uid", t.toString()).apply()
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            t
        }
    }

    private fun sum(all: JSONObject): Totals {
        val topics = HashSet<Int>()
        var t = Totals()
        for (k in all.keys()) {
            val o = all.getJSONObject(k)
            t += Totals(1, o.optInt("p"), o.optLong("w"), o.optInt("i"), o.optInt("t"), types = mapOf(o.optString("f", "other") to 1))
            o.optJSONArray("k")?.let { a -> for (i in 0 until a.length()) topics += a.getInt(i) }
        }
        return t.copy(topics = topics.size)
    }

    private fun facts(d: DocumentRevision, originals: Originals): JSONObject = JSONObject()
        .put("p", d.pageCount ?: 0)
        .put("f", typeOf(d.format))
        .put("w", d.blocks.sumOf { b -> CountFile.words(b.text).toLong() })
        .put("t", CountFile.tables(d))
        .put("i", CountFile.pictures(d, originals))
        .put("k", JSONArray(topicsOf(d.blocks.asSequence().map { it.text }).map(String::hashCode)))

    /** The same names the server uses for community files. */
    private fun typeOf(f: DocFormat) = when (f) {
        DocFormat.PDF -> "pdf"
        DocFormat.DOCX, DocFormat.DOC, DocFormat.ODT, DocFormat.RTF -> "word"
        DocFormat.XLSX, DocFormat.XLS, DocFormat.ODS -> "sheet"
        DocFormat.PPTX, DocFormat.PPT, DocFormat.ODP -> "slides"
        DocFormat.EPUB -> "book"
        DocFormat.TXT -> "text"
    }

    /** The words a file uses most, at least twice each: its topics. Only how many there are ever leaves this file. */
    internal fun topicsOf(texts: Sequence<String>): List<String> = CountFile.topics(texts).map { it.first }
}
