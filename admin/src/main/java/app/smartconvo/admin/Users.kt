package app.smartconvo.admin

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Admins only. Search is by exact email or account id; emails are masked unless revealed in the web console. */
@Composable
fun UsersScreen() {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<JSONObject>?>(null) }
    var next by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(applied, reload) {
        error = null; rows = null
        try {
            val j = Api.get("/v1/admin/users" + if (applied.length >= 3) "?q=${Api.q(applied)}" else "")
            rows = j.objs("items"); next = j.str("next")
        } catch (e: ApiError) { error = e.message }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(query, { query = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Exact email or account id") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { applied = query }))
            Row {
                TextButton(onClick = { applied = query }, enabled = query.length >= 3) { Text("Search", color = P.p.text) }
                if (applied.isNotEmpty()) TextButton(onClick = { query = ""; applied = "" }) { Text("Show newest", color = P.p.text) }
            }
        }
        when {
            error != null -> item { ErrorBox(error!!) { reload++ } }
            rows == null -> item { Loading() }
            rows!!.isEmpty() -> item { Empty(if (applied.isEmpty()) "No accounts yet." else "No account matches exactly.") }
            else -> {
                items(rows!!, key = { it.optString("uid") }) { u -> UserRow(u) { open = u.optString("uid") } }
                next?.let { cursor ->
                    item {
                        TextButton(onClick = {
                            scope.launch {
                                try {
                                    val j = Api.get("/v1/admin/users?cursor=${Api.q(cursor)}")
                                    rows = rows.orEmpty() + j.objs("items"); next = j.str("next")
                                } catch (e: ApiError) { error = e.message }
                            }
                        }) { Text("Load more", color = P.p.text) }
                    }
                }
            }
        }
    }
    open?.let { uid -> UserDialog(uid, onClose = { open = null }, onChanged = { reload++ }) }
}

@Composable
private fun UserRow(u: JSONObject, click: () -> Unit) {
    Panel(Modifier.clickable(onClick = click)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(u.str("email_masked") ?: u.optString("uid").take(10), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            u.str("role")?.let { Chip(label(it), strong = true) }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (u.optBoolean("disabled")) Chip("Disabled", danger = true)
            if (u.optInt("strikes") > 0) Chip("Strikes ${u.optInt("strikes")}", danger = true)
            u.optJSONArray("providers")?.strings()?.forEach { Chip(if (it == "google.com") "Google" else label(it)) }
            u.optJSONObject("usage")?.keys()?.forEach { Chip(if (it == "ios") "iOS" else label(it)) }
        }
        Spacer(Modifier.height(4.dp))
        Text("Joined ${whenText(u.str("created_at"))} · last sign-in ${whenText(u.str("last_sign_in"))}",
            style = MaterialTheme.typography.labelSmall, color = P.p.muted)
    }
}

@Composable
private fun UserDialog(uid: String, onClose: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var u by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(uid, reload) {
        try { u = Api.get("/v1/admin/users/${Api.q(uid)}") } catch (e: ApiError) { error = e.message }
    }
    fun act(path: String) {
        busy = true; error = null
        scope.launch {
            try { Api.post("/v1/admin/users/${Api.q(uid)}/$path", JSONObject().put("reason", reason.trim())); reload++; onChanged() }
            catch (e: ApiError) { error = e.message }
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(u?.str("email_masked") ?: "Account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val d = u
                if (d == null && error == null) Loading()
                if (d != null) {
                    Line2("Account id", uid.take(12) + "…")
                    Line2("Status", if (d.optBoolean("disabled")) "Disabled" else "Active")
                    Line2("Strikes", d.optInt("strikes").toString())
                    Line2("Publications", d.optInt("publications").toString())
                    val cs = d.objs("communities")
                    if (cs.isNotEmpty()) Line2("Communities", cs.joinToString { "@" + it.optString("handle") })
                    d.optJSONObject("usage")?.let { us ->
                        for (p in us.keys()) us.optJSONObject(p)?.let { Line2(if (p == "ios") "iOS" else label(p), (it.str("app_version") ?: "—") + " · " + whenText(it.str("last_seen"))) }
                    }
                    OutlinedTextField(reason, { reason = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Reason (kept in the audit log)") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (d.optBoolean("disabled")) OutlinedButton(enabled = !busy, onClick = { act("enable") }) { Text("Enable", color = P.p.text) }
                        else OutlinedButton(enabled = !busy && d.str("role") == null, onClick = { act("disable") }) { Text("Disable", color = P.p.danger) }
                        if (d.optInt("strikes") > 0) OutlinedButton(enabled = !busy, onClick = { act("strikes/reset") }) { Text("Reset strikes", color = P.p.text) }
                    }
                    Text("Erasing an account and staff changes stay in the web console, which asks for a fresh sign-in.",
                        style = MaterialTheme.typography.bodySmall, color = P.p.muted)
                }
                error?.let { Text(it, color = P.p.danger, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close", color = P.p.text) } },
    )
}
