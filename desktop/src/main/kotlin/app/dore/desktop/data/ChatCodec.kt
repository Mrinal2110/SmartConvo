package app.dore.desktop.data

// Same format as the Android app (app/src/main/java/app/smartconvo/data), so saved chats mean the same everywhere.

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.SourceLocator
import org.json.JSONArray
import org.json.JSONObject

/** Answers saved in chat history: what was shown, said and cited, so a past chat reopens as it was. */
object ChatCodec {
    fun encode(a: AnswerRecord): String = JSONObject().apply {
        put("o", a.outcome.name); put("d", a.display); put("s", a.speech)
        a.rawValue?.let { put("raw", it) }; a.spelledValue?.let { put("sp", it) }
        if (a.isIdentifier) put("id", true)
        if (a.calculation.isNotEmpty()) put("calc", JSONArray(a.calculation))
        if (a.options.isNotEmpty()) put("opt", JSONArray(a.options))
        if (a.citations.isNotEmpty()) put("c", JSONArray().apply { a.citations.forEach { put(cite(it)) } })
    }.toString()

    fun decode(s: String): AnswerRecord? = runCatching {
        val o = JSONObject(s)
        AnswerRecord(
            outcome = Outcome.valueOf(o.getString("o")), display = o.getString("d"), speech = o.getString("s"),
            rawValue = o.optStringOrNull("raw"), spelledValue = o.optStringOrNull("sp"), isIdentifier = o.optBoolean("id"),
            calculation = o.optJSONArray("calc")?.strings() ?: emptyList(),
            options = o.optJSONArray("opt")?.strings() ?: emptyList(),
            citations = o.optJSONArray("c")?.let { a -> (0 until a.length()).map { cite(a.getJSONObject(it)) } } ?: emptyList(),
        )
    }.getOrNull()

    private fun cite(c: Citation) = JSONObject().apply {
        put("doc", c.docId); put("rev", c.revision); put("name", c.docName); put("b", c.blockOrdinal)
        put("st", c.start); put("en", c.end); put("t", c.blockText)
        c.locator.page?.let { put("p", it) }; c.locator.heading?.let { put("h", it) }; c.locator.paragraph?.let { put("para", it) }
        c.locator.table?.let { put("tb", it) }; c.locator.row?.let { put("r", it) }; c.locator.column?.let { put("col", it) }
        c.locator.lineStart?.let { put("ls", it) }; c.locator.lineEnd?.let { put("le", it) }
    }

    private fun cite(o: JSONObject) = Citation(
        o.getString("doc"), o.getInt("rev"), o.getString("name"), o.getInt("b"),
        SourceLocator(o.optIntOrNull("p"), o.optStringOrNull("h"), o.optIntOrNull("para"), o.optIntOrNull("tb"), o.optIntOrNull("r"), o.optIntOrNull("col"), o.optIntOrNull("ls"), o.optIntOrNull("le")),
        o.getInt("st"), o.getInt("en"), o.getString("t"),
    )

    private fun JSONObject.optStringOrNull(k: String) = if (has(k)) getString(k) else null
    private fun JSONObject.optIntOrNull(k: String) = if (has(k)) getInt(k) else null
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}
