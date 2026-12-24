package app.smartconvo.communities

import app.smartconvo.ui.ds
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTabs
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import app.smartconvo.ui.pressable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What a community's page last showed, so going back to it finds the same tab at the same place at once. */
private class PageData {
    var posts: List<Publication>? = null
    var drafts: List<Publication> = emptyList()
    var stats: CommunityStats? = null
}

private val pages = object : LinkedHashMap<String, PageData>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, PageData>) = size > 12
}

/**
 * One community: its card, name and numbers, follow, then its files, pinned first. The people who run it change the card
 * with the pencil on it.
 */
@Composable
internal fun CommunityPage(host: CommunitiesHost, id: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val kept = remember(id) { pages.getOrPut(id) { PageData() } }
    var c by remember { mutableStateOf(Seen.communities[id]) }
    var pubs by remember { mutableStateOf(kept.posts) }
    var drafts by remember { mutableStateOf(kept.drafts) }
    var stats by remember { mutableStateOf(kept.stats) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var carding by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf<Publication?>(null) }
    val list = rememberLazyListState()
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Everything is asked at once: one wait on a slow network, not several in a row. The numbers may fail on their own.
    fun load() = scope.work({ busy = it }, { error = it }) {
        coroutineScope {
            val posts = async { Api.publications(id) }
            launch { runCatching { Api.stats(id) }.onSuccess { stats = it; kept.stats = it } }
            c = Seen.keep(Api.community(id))
            posts.await().let { pubs = Seen.keepAll(it.first); drafts = Seen.keepAll(it.second); kept.posts = it.first; kept.drafts = it.second }
        }
    }
    LaunchedEffect(id) { load(); CommunitiesEntry.event(Event.COMMUNITY_OPEN) }
    val cur = c
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
        item(key = "top") {
            KitTop("", host.back) {
                if (cur != null) Box {
                    app.smartconvo.ui.CircleButton(R.drawable.nk_more, "More") { menu = true }
                    DropdownMenu(menu, { menu = false }, containerColor = Card) {
                        if (cur.isAdmin) {
                            DropdownMenuItem({ Text("Post a notice") }, { menu = false; host.open("publish", cur.id + "|notice") })
                            DropdownMenuItem({ Text("Private questions") }, { menu = false; host.open("notes", cur.id) })
                        } else DropdownMenuItem({ Text("Report") }, { menu = false; reporting = true })
                    }
                }
            }
        }
        if (cur != null) item(key = "head") {
            Header(cur) { carding = true }
            Numbers(stats ?: CommunityStats(cur.publications, cur.followers, -1, -1))
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    cur.isAdmin -> PillButton("New post", modifier = Modifier.weight(1f), visual = 46.dp) { host.open("publish", cur.id) }
                    // Also when its posts come through the person who owns it: stopping here leaves that person followed.
                    cur.following || cur.throughPerson -> QuietButton("Following", Modifier.weight(1f)) {
                        scope.work({ busy = it }, { error = it }) { PushTokens.subscribe(Api.unfollow(cur.id), false); load() }
                    }
                    else -> PillButton("Follow", modifier = Modifier.weight(1f), visual = 46.dp) {
                        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        scope.work({ busy = it }, { error = it }) {
                            PushTokens.subscribe(Api.follow(cur.id), true); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW); load()
                        }
                    }
                }
            }
            Overline("Files")
        }
        if (error != null) item(key = "error") { Status(error, true) }
        if (busy && cur == null) item(key = "wait") { Spinner() }
        if (cur != null) {
            if (drafts.isNotEmpty()) {
                item { Overline("Didn't finish uploading") }
                items(drafts, key = { "d" + it.id }) { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Tap to finish it: the publish page opens with its details filled in.
                        Box(Modifier.weight(1f)) { PublicationRow(p, note = "Tap to finish") { host.open("publish", "${p.communityId}|draft=${p.id}") } }
                        TextButton(onClick = { withdrawing = p }) { Text("Discard", color = Danger) }
                    }
                }
            }
            val posts = pubs
            if (posts == null) { if (busy) item { Spinner() } }
            else if (posts.isEmpty()) item { Status("No files yet.") }
            // Every file on its own line; a tap opens its post.
            items(posts.orEmpty().flatMap { p -> filesOf(p).map { p to it } }, key = { (p, f) -> "p${p.id}|${f.index}" }) { (p, f) ->
                val note = listOfNotNull(if (p.pinnedUntil != null) "Pinned" else null, f.pages?.let { count(it, "page") }, if (f.comments > 0) count(f.comments, "comment") else "No comments")
                FileLine(p, f, note.joinToString(" · ")) { host.open("publication", p.id) }
            }
        }
    }
    withdrawing?.let { post ->
        AlertDialog(
            onDismissRequest = { withdrawing = null },
            title = { Text("Remove “${post.title}”?") },
            text = { Text("It leaves feeds and can't be opened again. Copies readers saved can remain.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { withdrawing = null; scope.work({ busy = it }, { error = it }) { Api.withdraw(post.id); load() } }) { Text("Remove", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { withdrawing = null }) { Text("Cancel", color = TextHi) } },
        )
    }
    if (carding && cur != null) CardSheet(cur) { look ->
        carding = false
        if (look != cur.card) {
            c = Seen.keep(cur.copy(card = look))
            scope.work({}, { error = it; c = Seen.keep(cur) }) { Api.setCard(id, look) }
        }
    }
    if (reporting && cur != null) ReportDialog("community", cur.id) { reporting = false }
}

/** The file a passage id points into: "b4" is in the main file, "f2-b4" in the second extra one. */
internal fun fileOfPassage(passage: String): Int = Regex("^f([1-9])-").find(passage)?.groupValues?.get(1)?.toInt() ?: 0

/** The card with the name on it, then what the community is about and who made it. */
@Composable
private fun Header(c: Community, onCard: () -> Unit) {
    CommunityCard(c.card, c.name, c.verified, 150.dp, big = true) { paper, ink ->
        if (c.isAdmin) app.smartconvo.ui.CircleButton(R.drawable.nk_rename, "Change the card", Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp), fill = ink, ink = paper, onClick = onCard)
    }
    Text(listOfNotNull("@${c.handle}", c.owner?.let { "by @$it" }).joinToString(" "), fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 12.dp))
    if (c.description.isNotEmpty()) Text(c.description, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, modifier = Modifier.padding(top = 6.dp))
}

/** The drawing on a card that is already there, kept when the panel closes. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CardSheet(c: Community, onClose: (CardLook) -> Unit) {
    var look by remember { mutableStateOf(c.card) }
    app.smartconvo.ui.Panel(
        onDismissRequest = { onClose(look) }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = app.smartconvo.ui.SHEET_SHAPE,
    ) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 28.dp)) {
            Text("Change the card", style = Type.panel, modifier = Modifier.padding(bottom = 12.dp))
            CommunityCard(look, c.name, c.verified, 104.dp, big = true)
            CardPicker(look) { look = it }
            Box(Modifier.padding(top = 20.dp)) { PillButton("Done", modifier = Modifier.fillMaxWidth(), visual = 48.dp) { onClose(look) } }
        }
    }
}

/** Files, followers and useful. A number the cloud didn't give (-1) is left out. */
@Composable
private fun Numbers(s: CommunityStats) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf((if (s.documents == 1) "file" else "files") to s.documents, (if (s.followers == 1) "follower" else "followers") to s.followers, "useful" to s.useful).filter { it.second >= 0 }.forEach { (label, n) ->
            Column(Modifier.weight(1f)) {
                Text("%,d".format(n), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, color = TextHi)
                Text(label, fontSize = 12.ds, color = Muted)
            }
        }
    }
}

/** A doubt or a question with its answer; whoever may answer gets a box under it. */
@Composable
internal fun Asked(
    name: String, at: String?, text: String, answer: String?, canAnswer: Boolean, about: String? = null, onAbout: () -> Unit = {},
    onDelete: (() -> Unit)? = null, send: suspend (String) -> Unit,
) {
    var answering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        if (!about.isNullOrBlank()) Text(about, fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.pressable(label = "Read $about", onClick = onAbout).padding(bottom = 4.dp))
        Text(text, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$name · ${ago(at)}", fontSize = 12.ds, color = Muted, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
            if (canAnswer && !answering) Text("Answer", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.pressable(label = "Answer") { answering = true }.padding(12.dp))
            if (onDelete != null) Text("Delete", fontSize = 12.ds, color = Muted, modifier = Modifier.pressable(label = "Delete", onClick = onDelete).padding(12.dp))
        }
        if (answer != null) Text(answer, fontSize = 14.ds, lineHeight = 21.ds, color = TextHi,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(Card2).padding(12.dp))
        else if (answering) Composer("Your answer", "Send") { send(it); answering = false }
        else if (!canAnswer) Text("Waiting for an answer", fontSize = 12.ds, color = Muted)
        Hairline(Modifier.padding(top = 14.dp))
    }
}

/** A box and its button. What was typed stays when sending fails. */
@Composable
private fun Composer(hint: String, action: String, send: suspend (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        KitField(text, { text = it.take(600) }, hint, minLines = 2)
        Status(error, true)
        Box(Modifier.padding(top = 8.dp)) {
            PillButton(action, enabled = !busy && text.trim().length >= 3, visual = 38.dp, busy = busy) {
                error = null
                scope.work({ busy = it }, { error = it }) { send(text.trim()); text = "" }
            }
        }
    }
}
