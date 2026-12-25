package com.folenzo.app.communities

import com.folenzo.app.ui.ds
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.KitField
import com.folenzo.app.ui.KitTop
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Overline
import com.folenzo.app.ui.PillButton
import com.folenzo.app.ui.Serif
import com.folenzo.app.ui.TextHi

/** A heading on a profile: the same space above each one. */
@Composable
internal fun Head(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 14.ds, color = TextHi, modifier = Modifier.padding(top = 28.dp, bottom = 8.dp))
}

private val TYPE_NAMES = listOf("pdf" to "PDF", "word" to "Word", "sheet" to "Sheets", "slides" to "Slides", "book" to "Books", "text" to "Text", "picture" to "Pictures", "other" to "Other")

private fun kindsOf(t: Totals): List<Pair<String, Int>> = TYPE_NAMES.mapNotNull { (k, label) -> t.types[k]?.takeIf { it > 0 }?.let { label to it } }.sortedByDescending { it.second }

private fun one(n: Long, word: String) = if (n == 1L) word else word + "s"

/** Counts only, zeros too (Bru, 22 Dec): never a file's name or anything in it. */
private fun totalCells(t: Totals): List<Pair<String, String>> = listOf(
    number(t.files.toLong()) to one(t.files.toLong(), "file"), number(t.pages.toLong()) to one(t.pages.toLong(), "page"), number(t.words) to one(t.words, "word"),
    number(t.pictures.toLong()) to one(t.pictures.toLong(), "picture"), number(t.tables.toLong()) to one(t.tables.toLong(), "table"), number(t.topics.toLong()) to one(t.topics.toLong(), "topic"),
)

/** Everything so far, where it is, and what kinds of file. */
@Composable
internal fun TotalsSoFar(t: MyTotals) {
    val all = t.space + t.community
    Column {
        Head("So far")
        Grid(totalCells(all) + listOf(readingTime(all.minutes) to "to read it all", number(t.questions.toLong()) to (if (t.questions == 1) "question asked" else "questions asked"),
            number(t.saved.toLong()) to (if (t.saved == 1) "file saved" else "files saved")))
        Head("Where they are")
        WhereTheyAre(t.space, t.community)
        val kinds = kindsOf(all)
        if (kinds.isNotEmpty()) { Head("Kinds of file"); KindBars(kinds, all.files) }
    }
}

private fun readingTime(minutes: Long): String = if (minutes < 90) "$minutes min" else "${number((minutes + 30) / 60)} hours"

/** The Indian way on every phone: 84, 1,325, 1,24,424. */
internal fun number(n: Long): String {
    val s = kotlin.math.abs(n).toString()
    if (s.length <= 3) return n.toString()
    return (if (n < 0) "-" else "") + s.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + s.takeLast(3)
}

/** Numbers three to a row, each over its label. */
@Composable
private fun Grid(rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        rows.chunked(3).forEach { three ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                three.forEach { (n, label) ->
                    Column(Modifier.weight(1f)) {
                        Text(n, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, color = TextHi)
                        Text(label, fontSize = 12.ds, lineHeight = 16.ds, color = Muted)
                    }
                }
            }
        }
    }
}

/** Name, @username (checked as you type) and bio. */
@Composable
internal fun EditProfile(host: CommunitiesHost, me: Profile?, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(me?.name ?: host.vm.displayName) }
    var username by remember { mutableStateOf(me?.username.orEmpty()) }
    var bio by remember { mutableStateOf(me?.bio.orEmpty()) }
    var place by remember { mutableStateOf(me?.place.orEmpty()) }
    var check by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(username) {
        check = null
        if (username.length < 3 || username == me?.username) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        check = runCatching { Api.usernameAvailable(username) }.getOrNull()
    }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text("Edit profile", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds)
        Overline("Name")
        KitField(name, { name = it.take(60) }, "Your name")
        Overline("Username")
        KitField(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(30) }, "username", prefix = "@",
            trailing = { check?.let { (ok, why) -> Text(if (ok) "✓ available" else (why ?: "taken"), fontSize = 12.ds, color = if (ok) com.folenzo.app.ui.Ok else com.folenzo.app.ui.Danger) } })
        Overline("Bio")
        KitField(bio, { bio = it.take(160) }, "One line about you", minLines = 2)
        Overline("Place")
        KitField(place, { place = it.take(40) }, "Where you are")
        Status(error, true)
        PillButton("Save", modifier = Modifier.fillMaxWidth().padding(top = 14.dp), busy = busy, done = saved, enabled = !busy && name.isNotBlank() && username.length >= 3 && check?.first != false) {
            scope.work({ busy = it }, { error = it }) {
                Api.setProfile(name.trim(), username)
                Api.editBio(bio.trim(), place = place.trim())
                host.vm.updateDisplayName(name.trim())
                saved = "Saved"; kotlinx.coroutines.delay(com.folenzo.app.ui.DONE_MS)
                done()
            }
        }
    }
}

/** Profile > Saved: the files you bookmarked, newest first (the same ones My Space lists). */
@Composable
internal fun SavedPage(host: CommunitiesHost) {
    LaunchedEffect(Unit) { Saves.refresh() }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        KitTop("Saved", host.back) {
            val n = Saves.open.size
            if (n > 0) com.folenzo.app.ui.Rolling(n, FIGURES.copy(fontSize = 14.ds, color = Muted), key = "head:saved")
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + com.folenzo.app.ui.LocalDockSpace.current)) {
            if (Saves.open.isEmpty()) item { Status("Files you bookmark on Home or in a community show up here and in My Space.") }
            items(Saves.open, key = { it.id }) { r ->
                com.folenzo.app.ui.SavedFileRow(r.asSavedFile(), ago(java.time.Instant.ofEpochMilli(r.at).toString()), onRemove = { Saves.remove(r.id) }) { host.open("saved-file", r.id) }
            }
        }
    }
}
