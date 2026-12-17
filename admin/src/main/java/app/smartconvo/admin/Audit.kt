package app.smartconvo.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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

/** Every staff action, newest first. Moderators see their own entries only (the server decides). */
@Composable
fun AuditScreen(admin: Boolean) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JSONObject>?>(null) }
    var next by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try { val j = Api.get("/v1/admin/audit"); rows = j.objs("items"); next = j.str("next") } catch (e: ApiError) { error = e.message }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (admin) "All staff actions" else "Your actions", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { reload++ }) { Text("Refresh", color = P.p.text) }
            }
        }
        when {
            error != null -> item { ErrorBox(error!!) { reload++ } }
            rows == null -> item { Loading() }
            rows!!.isEmpty() -> item { Empty("No actions recorded yet.") }
            else -> {
                items(rows!!, key = { it.optString("id") }) { a ->
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label(a.optString("action")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Chip(a.str("via")?.let { label(it) } ?: "—")
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("${label(a.optString("target_kind"))} ${a.optString("target_id").take(14)}", style = MaterialTheme.typography.bodySmall, color = P.p.muted)
                        a.str("reason")?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = P.p.text) }
                        Text("${whenText(a.str("at"))} · ${a.str("role")?.let { label(it) } ?: ""} ${a.str("actor") ?: ""}",
                            style = MaterialTheme.typography.labelSmall, color = P.p.muted)
                    }
                }
                next?.let { cursor ->
                    item {
                        TextButton(onClick = {
                            scope.launch {
                                try { val j = Api.get("/v1/admin/audit?cursor=${Api.q(cursor)}"); rows = rows.orEmpty() + j.objs("items"); next = j.str("next") }
                                catch (e: ApiError) { error = e.message }
                            }
                        }) { Text("Load more", color = P.p.text) }
                    }
                }
            }
        }
    }
}
