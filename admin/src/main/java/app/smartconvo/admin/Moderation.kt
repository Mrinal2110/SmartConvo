package app.smartconvo.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

private val REASONS = listOf("copyright", "impersonation", "spam", "abuse", "privacy", "other")

/** Open reports, grouped by item, oldest first. Reporter identity never reaches this app. */
@Composable
fun ModerationScreen(onCount: (Int) -> Unit) {
    var items by remember { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var acting by remember { mutableStateOf<Pair<JSONObject, String>?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        error = null
        try { items = Api.get("/v1/admin/reports").objs("items").also { onCount(it.size) } } catch (e: ApiError) { error = e.message }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${items?.size ?: "…"} items with open reports", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { reload++ }) { Text("Refresh", color = P.p.text) }
            }
            done?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = P.p.goldText) }
        }
        when {
            error != null -> item { ErrorBox(error!!) { reload++ } }
            items == null -> item { Loading() }
            items!!.isEmpty() -> item { Empty("Nothing to review.") }
            else -> items(items!!, key = { it.optString("id") }) { r -> ReportCard(r) { action -> acting = r to action } }
        }
    }
    acting?.let { (r, action) ->
        ModerateDialog(r, action, onClose = { acting = null }) { msg -> acting = null; done = msg; reload++ }
    }
}

@Composable
private fun ReportCard(r: JSONObject, act: (String) -> Unit) {
    val status = r.str("status") ?: "missing"
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow(if (r.optString("target") == "community") "Community" else (r.str("kind")?.let { label(it) } ?: "Publication"))
            Spacer(Modifier.weight(1f))
            Chip("${r.optInt("count")} report${if (r.optInt("count") == 1) "" else "s"}", strong = true)
        }
        Spacer(Modifier.height(6.dp))
        Text(r.str("title") ?: "(untitled)", style = MaterialTheme.typography.titleMedium, color = P.p.text)
        r.str("community")?.let { Text("in $it", style = MaterialTheme.typography.bodySmall, color = P.p.muted) }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(label(status), danger = status == "removed")
            if (r.optBoolean("auto_hidden")) Chip("Hidden automatically", danger = true)
            if (r.optBoolean("verified")) Chip("Verified")
            r.optJSONObject("reasons")?.let { rs -> for (k in rs.keys()) Chip("${label(k)} ${rs.optInt(k)}") }
            if (r.optInt("owner_strikes") > 0) Chip("Owner strikes ${r.optInt("owner_strikes")}", danger = true)
        }
        val details = r.optJSONArray("details")?.strings().orEmpty()
        if (details.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            for (d in details) Text("“$d”", style = MaterialTheme.typography.bodySmall, color = P.p.muted)
        }
        Spacer(Modifier.height(4.dp))
        Text("First ${whenText(r.str("first_at"))} · last ${whenText(r.str("last_at"))}", style = MaterialTheme.typography.labelSmall, color = P.p.muted)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status == "removed") {
                OutlinedButton(onClick = { act("restore") }) { Text("Restore", color = P.p.text) }
            } else {
                Button(onClick = { act("remove") }, colors = ButtonDefaults.buttonColors(containerColor = P.p.danger, contentColor = P.p.bg)) { Text("Remove") }
            }
            OutlinedButton(onClick = { act("dismiss") }) { Text("Dismiss", color = P.p.text) }
        }
    }
}

@Composable
private fun ModerateDialog(r: JSONObject, action: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(if (action == "dismiss") "not_upheld" else "other") }
    var note by remember { mutableStateOf("") }
    var strike by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val title = r.str("title") ?: "this item"
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(when (action) { "remove" -> "Remove “$title”?"; "restore" -> "Restore “$title”?"; else -> "Dismiss reports on “$title”?" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when (action) {
                    "remove" -> "It's hidden from everyone now and its file is deleted after 30 days. You can restore it until then."
                    "restore" -> "It becomes visible again with its earlier status."
                    else -> "The reports are closed and the item is shown again if it was hidden automatically."
                }, style = MaterialTheme.typography.bodyMedium)
                if (action == "remove") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (code in REASONS) FilterChip(selected = reason == code, onClick = { reason = code }, label = { Text(label(code)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = strike, onCheckedChange = { strike = it })
                        Text("Add a strike to the owner", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(note, { note = it.take(280) }, Modifier.fillMaxWidth(),
                    label = { Text(if (action == "remove" && reason == "other") "Why (required)" else "Note (optional)") }, minLines = 2)
                error?.let { Text(it, color = P.p.danger, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true; error = null
                scope.launch {
                    try {
                        Api.post("/v1/admin/moderation", JSONObject()
                            .put("target", r.optString("target")).put("id", r.optString("id")).put("action", action)
                            .put("strike", strike).put("reason_code", reason).put("note", note.trim()))
                        onDone(when (action) { "remove" -> "Removed “$title”."; "restore" -> "Restored “$title”."; else -> "Dismissed reports on “$title”." })
                    } catch (e: ApiError) { error = e.message; busy = false }
                }
            }) { Text(if (busy) "Working…" else label(action), color = if (action == "remove") P.p.danger else P.p.text) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancel", color = P.p.text) } },
    )
}
