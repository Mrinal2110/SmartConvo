package app.smartconvo.communities

import android.content.Context
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.security.Originals
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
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
    private const val TOPICS_A_FILE = 5
    private const val PAGES_LOOKED_AT = 400

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("dore_space_totals", Context.MODE_PRIVATE)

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
        .put("w", d.blocks.sumOf { b -> WORD.findAll(b.text).count().toLong() })
        .put("t", d.blocks.mapNotNullTo(HashSet()) { it.locator.table }.size)
        .put("i", if (d.format == DocFormat.PDF || d.format == DocFormat.DOCX) pictures(d, originals) else 0)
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

    private val WORD = Regex("[\\p{L}\\p{N}]+(?:['’.-][\\p{L}\\p{N}]+)*")
    private val STOP = ("about above after again also because been before being below between both could does doing down during each else even every " +
        "from further have having here hers just like made make many more most much must only other ours over please same shall should since some such than that " +
        "their them then there these they this those through under until upon very want were what when where which while whom whose will with within without would your yours page pages").split(' ').toHashSet()

    /** The words a file uses most, at least twice each: its topics. Only how many there are ever leaves this file. */
    internal fun topicsOf(texts: Sequence<String>): List<String> {
        val n = HashMap<String, Int>()
        for (t in texts) for (m in WORD.findAll(t.lowercase())) {
            val w = m.value
            if (w.length >= 4 && w !in STOP && w.none(Char::isDigit)) n[w] = (n[w] ?: 0) + 1
        }
        return n.entries.filter { it.value >= 2 }.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(TOPICS_A_FILE).map { it.key }
    }

    /** How many pictures the original file has; 0 when it wasn't kept or can't be read. */
    private fun pictures(d: DocumentRevision, originals: Originals): Int = try {
        val bytes = originals.read(d.docId)
        when {
            bytes == null -> 0
            d.format == DocFormat.PDF -> PDDocument.load(bytes).use { pdf -> pdf.pages.asSequence().take(PAGES_LOOKED_AT).sumOf { images(it.resources, 0) } }
            else -> java.util.zip.ZipInputStream(bytes.inputStream()).use { zip -> generateSequence { zip.nextEntry }.count { it.name.startsWith("word/media/") } }
        }
    } catch (_: Exception) { 0 } catch (_: OutOfMemoryError) { 0 }

    private fun images(r: PDResources?, depth: Int): Int = if (r == null || depth > 3) 0 else r.xObjectNames.sumOf { name ->
        if (r.isImageXObject(name)) 1 else (runCatching { r.getXObject(name) }.getOrNull() as? PDFormXObject)?.let { images(it.resources, depth + 1) } ?: 0
    }
}
