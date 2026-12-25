package com.folenzo.app.communities

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.KitField
import com.folenzo.app.ui.MoreButton
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Panel
import com.folenzo.app.ui.PanelTitle
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.pressable

/** Settings > Blocked people (Bru, 25 Dec: only here, by typing a name or a username). It works both ways, and nobody is told. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlockedPanel(onCount: (Int) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var blocked by remember { mutableStateOf<List<Pair<String, String>>?>(null) } // username to name
    var found by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun show(all: List<Pair<String, String>>) { blocked = all; onCount(all.size) }
    LaunchedEffect(Unit) { scope.work({}, { error = it }) { show(Api.blocked()) } }
    LaunchedEffect(q) {
        found = null
        if (q.trim().trimStart('@').length < 2) return@LaunchedEffect
        kotlinx.coroutines.delay(300)
        try { found = Api.findToBlock(q.trim()); error = null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = (e as? ApiError)?.message ?: "Couldn't search. Check your connection." }
    }
    fun block(who: Pair<String, String>, on: Boolean) = scope.work({ busy = it }, { error = it }) {
        show(Api.block(who.first, on)); error = null; q = ""
        PostActs.blocked(who.first, on)
    }

    Panel(onDismissRequest = onClose, grip = false) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).imePadding().navigationBarsPadding()) {
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelTitle("Blocked people", Modifier.weight(1f))
                MoreButton(R.drawable.nk_close, "Close", onClick = onClose)
            }
            Text("You don't see each other's posts, comments or page. They are not told.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(horizontal = 18.dp).padding(top = 2.dp, bottom = 12.dp))
            KitField(q, { q = it.take(40) }, "Name or @username", Modifier.padding(horizontal = 18.dp))
            Status(error, true)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                val searching = q.trim().trimStart('@').length >= 2
                val rows = if (searching) found else blocked
                if (rows != null && rows.isEmpty()) item(key = "none") {
                    Text(if (searching) "Nobody has this name. Try their @username." else "You haven't blocked anybody.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(vertical = 14.dp))
                }
                items(rows.orEmpty(), key = { it.first }) { who ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(who.second, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@${who.first}", fontSize = 12.ds, lineHeight = 17.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val word = if (searching) "Block" else "Unblock"
                        Text(word, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.pressable(enabled = !busy, label = "$word ${who.second}") { block(who, searching) }.padding(horizontal = 8.dp, vertical = 14.dp))
                    }
                    Hairline()
                }
            }
        }
    }
}
