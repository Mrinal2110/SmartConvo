package app.smartconvo.admin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONObject

private val EVENT_NAMES = mapOf(
    "question_answered" to "Answered", "question_calculated" to "Calculated", "question_not_found" to "Not found",
    "question_unclear" to "Unclear", "import_success" to "Document added", "reading_open" to "Reading opened",
    "beta_opt_in" to "Joined usage stats", "note_sent" to "Note sent", "note_replied" to "Note replied",
)

private fun eventName(k: String) = EVENT_NAMES[k] ?: label(k)

@Composable
fun OverviewScreen() {
    var days by remember { mutableIntStateOf(30) }
    var platform by remember { mutableStateOf("all") }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(days, platform, reload) {
        error = null
        data = null
        try { data = Api.get("/v1/admin/overview?days=$days&platform=$platform") } catch (e: ApiError) { error = e.message }
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in listOf(7, 30, 90)) Pick("$d days", days == d) { days = d }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in listOf("all", "android", "ios", "windows")) Pick(if (p == "ios") "iOS" else label(p), platform == p) { platform = p }
            }
        }
        val d = data
        when {
            error != null -> item { ErrorBox(error!!) { reload++ } }
            d == null -> item { Loading() }
            else -> {
                val h = d.optJSONObject("headline") ?: JSONObject()
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Stat("Active people a day", count(h.num("active_avg")), change(h.num("active_avg"), h.num("active_avg_prev")), Modifier.weight(1f))
                        Stat("Events", count(h.num("events")), change(h.num("events"), h.num("events_prev")), Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Stat("Questions", count(h.num("questions")), change(h.num("questions"), h.num("questions_prev")), Modifier.weight(1f))
                        Stat("Answered", pct(h.num("found_rate")), change(h.num("found_rate"), h.num("found_rate_prev")), Modifier.weight(1f))
                    }
                }
                item {
                    Panel {
                        Eyebrow("Active people per day")
                        Spacer(Modifier.height(8.dp))
                        ActiveChart(d.objs("series"))
                    }
                }
                item {
                    Panel {
                        Eyebrow("Question outcomes")
                        Spacer(Modifier.height(8.dp))
                        Ranked(d.objs("outcomes").map { Triple(eventName(it.optString("name")), it.optDouble("share", 0.0), "${pct(it.num("share"))} · ${count(it.num("count"))}") })
                    }
                }
                item {
                    Panel {
                        Eyebrow("Platforms")
                        for (p in d.objs("platforms")) {
                            Line2(if (p.optString("platform") == "ios") "iOS" else label(p.optString("platform")),
                                "${count(p.num("active_avg"))} a day · ${count(p.num("events"))} events")
                        }
                    }
                }
                val events = d.objs("events")
                if (events.isNotEmpty()) item {
                    Panel {
                        Eyebrow("Events")
                        val top = events.maxOf { it.optDouble("count", 0.0) }.coerceAtLeast(1.0)
                        Spacer(Modifier.height(8.dp))
                        Ranked(events.take(10).map { Triple(eventName(it.optString("name")), it.optDouble("count", 0.0) / top, count(it.num("count"))) })
                    }
                }
                val community = d.optJSONObject("community")
                if (community != null) item {
                    Panel {
                        Eyebrow("Community")
                        for (k in community.keys().asSequence().sorted()) {
                            val v = community.num(k)
                            Line2(if (k == "reply_rate") "Reply rate" else eventName(k), if (k == "reply_rate") pct(v) else count(v))
                        }
                    }
                }
                val versions = d.objs("versions")
                if (versions.isNotEmpty()) item {
                    Panel {
                        Eyebrow("App versions on ${dayText(d.str("versions_day"))}")
                        for (v in versions) Line2(v.optString("version"), "${count(v.num("people"))} people")
                    }
                }
                item {
                    Text("Counts only. Groups under ${d.optInt("small", 5)} people show as <5.",
                        style = MaterialTheme.typography.bodySmall, color = P.p.muted)
                }
            }
        }
    }
}

@Composable
private fun Pick(text: String, on: Boolean, click: () -> Unit) {
    FilterChip(selected = on, onClick = click, label = { Text(text) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = P.p.text, selectedLabelColor = P.p.bg))
}

@Composable
private fun Stat(title: String, value: String, delta: String?, modifier: Modifier) {
    Panel(modifier) {
        Eyebrow(title)
        Text(value, style = MaterialTheme.typography.headlineMedium, color = P.p.text)
        Text(delta ?: " ", style = MaterialTheme.typography.bodySmall, color = P.p.muted)
    }
}

@Composable
fun Line2(left: String, right: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(left, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = P.p.text)
        Text(right, style = MaterialTheme.typography.bodyMedium, color = P.p.muted)
    }
}

/** Labelled bars, one ink colour (values are a share of the largest, 0..1). */
@Composable
private fun Ranked(rows: List<Triple<String, Double, String>>) {
    for ((name, share, note) in rows) {
        Column(Modifier.padding(vertical = 5.dp)) {
            Row {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = P.p.text)
                Text(note, style = MaterialTheme.typography.bodySmall, color = P.p.muted)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).background(P.p.card2, RoundedCornerShape(3.dp))) {
                Box(Modifier.fillMaxWidth(share.coerceIn(0.0, 1.0).toFloat()).height(6.dp).background(P.p.text, RoundedCornerShape(3.dp)))
            }
        }
    }
}

/** One series, 2dp ink line; touch and drag to read a day. */
@Composable
private fun ActiveChart(series: List<JSONObject>) {
    val pts = series.map { it.optString("day") to it.num("active") }
    val known = pts.mapNotNull { it.second?.takeIf { v -> v >= 0 } }
    if (known.isEmpty()) { Empty("No daily numbers yet. The rollup runs each night."); return }
    val max = known.max().coerceAtLeast(1.0)
    var sel by remember(series) { mutableIntStateOf(pts.lastIndex) }
    val (day, v) = pts[sel.coerceIn(0, pts.lastIndex)]
    Text("${dayText(day)}: ${count(v)}", style = MaterialTheme.typography.titleMedium, color = P.p.text)
    Spacer(Modifier.height(8.dp))
    val ink = P.p.text; val grid = P.p.line; val mark = P.p.gold
    fun pick(x: Float, w: Float) { sel = ((x / w) * (pts.size - 1) + 0.5f).toInt().coerceIn(0, pts.lastIndex) }
    Canvas(
        Modifier.fillMaxWidth().height(140.dp)
            .semantics { contentDescription = "Active people per day, highest ${count(max)}, latest ${count(known.last())}" }
            .pointerInput(pts) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
            .pointerInput(pts) { detectDragGestures { c, _ -> pick(c.position.x, size.width.toFloat()) } },
    ) {
        val w = size.width; val h = size.height
        for (i in 0..2) drawLine(grid, Offset(0f, h * i / 2f), Offset(w, h * i / 2f), 1f)
        fun at(i: Int, value: Double) = Offset(if (pts.size == 1) w / 2 else w * i / (pts.size - 1), h - (value / max).toFloat() * (h - 6f) - 3f)
        val path = Path()
        var open = false
        pts.forEachIndexed { i, (_, value) ->
            if (value == null || value < 0) { open = false; return@forEachIndexed }
            val o = at(i, value)
            if (open) path.lineTo(o.x, o.y) else path.moveTo(o.x, o.y)
            open = true
        }
        drawPath(path, ink, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val x = if (pts.size == 1) w / 2 else w * sel / (pts.size - 1)
        drawLine(grid, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
        v?.takeIf { it >= 0 }?.let { drawCircle(mark, 4.dp.toPx(), at(sel, it)); drawCircle(ink, 2.dp.toPx(), at(sel, it)) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(dayText(pts.first().first), style = MaterialTheme.typography.labelSmall, color = P.p.muted)
        Spacer(Modifier.weight(1f))
        Text("max ${count(max)}", style = MaterialTheme.typography.labelSmall, color = P.p.muted)
        Spacer(Modifier.weight(1f))
        Text(dayText(pts.last().first), style = MaterialTheme.typography.labelSmall, color = P.p.muted)
    }
    Spacer(Modifier.width(0.dp))
}
