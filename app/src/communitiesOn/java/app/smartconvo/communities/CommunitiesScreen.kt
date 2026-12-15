package app.smartconvo.communities

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID


private val Blue = Pine
private val TextHi = Ink
private val Card = Mist
private val Card2 = Paper
private val Muted = Color(0xFF455E56)
private val Danger = Color(0xFFA63226)

@Composable
private fun PillButton(label: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp).padding(end = 3.dp))
        Text(label)
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, action: () -> Unit) {
    IconButton(onClick = action) { Icon(icon, label) }
}

@Composable
private fun Segmented(labels: List<String>, active: Int, select: (Int) -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, title ->
            TextButton(onClick = { select(i) }, modifier = Modifier.weight(1f).background(
                if (active == i) Mist else Paper, CircleShape)) { Text(title) }
        }
    }
}

private sealed interface Page {
    data object Home : Page
    data class OneCommunity(val id: String) : Page
    data class OnePublication(val p: Publication) : Page
    data object Create : Page
    data class Publish(val c: Community) : Page
    data class Notes(val c: Community) : Page
}

@Composable
internal fun CommunitiesScreen(exit: () -> Unit) {
    val stack = remember { mutableStateListOf<Page>(Page.Home) }
    fun go(p: Page) { stack += p }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else exit() }
    BackHandler { back() }
    LaunchedEffect(Unit) { CommunitiesEntry.event(Event.COMMUNITY_OPEN) }
    Box(Modifier.fillMaxSize()) {
        when (val p = stack.last()) {
            Page.Home -> HomePage(::go, ::back)
            is Page.OneCommunity -> CommunityPage(p.id, ::go, ::back)
            is Page.OnePublication -> PublicationPage(p.p, ::back)
            Page.Create -> CreatePage(::back) { stack.removeAt(stack.lastIndex); go(Page.OneCommunity(it.id)) }
            is Page.Publish -> PublishPage(p.c, ::back)
            is Page.Notes -> NotesPage(p.c, ::back)
        }
    }
}

// ------------------------------------------------------------------ shared bits

@Composable
private fun Header(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun Badge(verified: Boolean) {
    if (verified) Icon(Icons.Default.Verified, null, Modifier.size(16.dp).semantics { contentDescription = "Verified publisher" }, tint = Blue)
}

@Composable
private fun Status(text: String?, error: Boolean = false) {
    if (text != null) Text(text, fontSize = 13.sp, color = if (error) Danger else Muted, modifier = Modifier.padding(vertical = 8.dp))
}

/** Runs a server call, showing a spinner flag and a plain message on failure. */
private fun CoroutineScope.work(busy: (Boolean) -> Unit, fail: (String) -> Unit, block: suspend () -> Unit) = launch {
    busy(true)
    try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: ApiError) { fail(e.message ?: "Something went wrong") } catch (e: Exception) {
        fail("Can't reach DoRe right now. Check your connection.")
    } finally { busy(false) }
}

@Composable
private fun CommunityRow(c: Community, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Card).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(4.dp)); Badge(c.verified)
            }
            Text("@${c.handle} · ${c.followers} following", fontSize = 13.sp, color = Muted)
        }
    }
}

@Composable
private fun PublicationRow(p: Publication, showCommunity: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Card).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Description, null, Modifier.size(22.dp), tint = Muted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showCommunity) { Text(p.communityName, fontSize = 13.sp, color = Muted); Spacer(Modifier.width(3.dp)); Badge(p.verified); Text(" · ", color = Muted) }
                Text(shortDate(p.publishedAt), fontSize = 13.sp, color = Muted)
            }
        }
    }
}

private fun shortDate(iso: String?): String = iso?.take(10)?.let {
    runCatching {
        val d = java.time.LocalDate.parse(it)
        d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
    }.getOrDefault(it)
} ?: ""

// ------------------------------------------------------------------ home: search, feed, following, my questions

@Composable
private fun HomePage(go: (Page) -> Unit, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(if (CommunitiesEntry.showInbox) 2 else 0) }
    LaunchedEffect(Unit) { CommunitiesEntry.showInbox = false }
    var results by remember { mutableStateOf<List<Community>>(emptyList()) }
    var feed by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var following by remember { mutableStateOf<List<Community>>(emptyList()) }
    var owned by remember { mutableStateOf<List<Community>>(emptyList()) }
    var questions by remember { mutableStateOf<List<Note>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var inbox by remember { mutableStateOf<List<Notice>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(query, refresh) {
        searchError = null
        results = emptyList()
        if (query.trim().length < 2) { results = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        try { results = Api.search(query.trim()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { searchError = "Search failed. Check your connection." }
    }
    LaunchedEffect(tab, refresh) {
        error = null
        work({ busy = it }, { error = it }) {
            when (tab) {
                0 -> feed = Api.feed().first
                1 -> Api.following().let { following = it.first; owned = it.second }
                else -> { questions = Api.myQuestions(); inbox = Api.inbox() }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item {
            Row {
                if (Dore.isGuest) TextButton(enabled = !busy, onClick = {
                    scope.work({ busy = it }, { error = it }) { Dore.signInWithGoogle(context) }
                }) { Text("Sign in with Google") }
                TextButton(onClick = { refresh++ }) { Text("Refresh") }
            }
        }
        item { Header("Communities", back) { RoundIcon(Icons.Default.Add, "Create community") { go(Page.Create) } } }
        item {
            OutlinedTextField(
                query, { query = it.take(60) }, Modifier.fillMaxWidth().padding(bottom = 10.dp), singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text("Search by name or @handle") },
                shape = CircleShape,
            )
        }
        if (query.trim().length >= 2) {
            if (results.isEmpty()) item { Status(searchError ?: "No communities found") }
            items(results, key = { "r" + it.id }) { c -> CommunityRow(c) { go(Page.OneCommunity(c.id)) } }
        } else {
            item { Segmented(listOf("Feed", "Following", "Inbox"), tab, { tab = it }, Modifier.padding(bottom = 10.dp)) }
            if (busy) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            item { Status(error, true) }
            when (tab) {
                0 -> {
                    if (!busy && feed.isEmpty() && error == null) item { Status("Follow a community to see its new publications here.") }
                    items(feed, key = { "f" + it.id }) { p -> PublicationRow(p, true) { go(Page.OnePublication(p)) } }
                }
                1 -> {
                    if (owned.isNotEmpty()) item { Text("Yours", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp)) }
                    items(owned, key = { "o" + it.id }) { c -> CommunityRow(c) { go(Page.OneCommunity(c.id)) } }
                    if (following.isNotEmpty()) item { Text("Following", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp)) }
                    items(following, key = { "g" + it.id }) { c -> CommunityRow(c) { go(Page.OneCommunity(c.id)) } }
                    if (!busy && owned.isEmpty() && following.isEmpty() && error == null) item { Status("Search above to find a school, society or coaching centre.") }
                }
                else -> {
                    items(inbox.filterNot { it.read }, key = { "i" + it.id }) { notice ->
                        TextButton(onClick = {
                            scope.work({ busy = it }, { error = it }) {
                                val community = if (notice.kind == "new_note") Api.community(notice.communityId) else null
                                Api.readNotice(notice.id)
                                inbox = inbox.filterNot { it.id == notice.id }
                                if (community != null) go(Page.Notes(community))
                            }
                        }) { Text((if (notice.kind == "new_note") "Open question · " else "Mark reply read · ") + notice.title) }
                    }
                    item { Text("My questions", fontWeight = FontWeight.Bold) }
                    if (!busy && questions.isEmpty() && error == null) item { Status("Questions you send to publishers show up here with their replies.") }
                    items(questions, key = { "q" + it.id }) { n -> NoteCard(n) }
                }
            }
        }
    }
}

@Composable
private fun NoteCard(n: Note, replyBox: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp)) {
        if (n.publicationTitle.isNotEmpty()) Text(n.publicationTitle, fontSize = 12.sp, color = Muted)
        Text(n.question, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
        if (n.reply != null) {
            Text(n.reply, fontSize = 15.sp, color = TextHi, modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Card2).padding(10.dp))
        } else if (replyBox == null) {
            Text("Waiting for the publisher", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
        replyBox?.invoke()
    }
}

// ------------------------------------------------------------------ one community

@Composable
private fun CommunityPage(id: String, go: (Page) -> Unit, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var c by remember { mutableStateOf<Community?>(null) }
    var pubs by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var drafts by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf<Publication?>(null) }
    var topic by remember { mutableStateOf<String?>(null) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) topic?.let { PushTokens.enable(it) }
    }

    fun load() = scope.work({ busy = it }, { error = it }) {
        error = null
        c = Api.community(id)
        Api.publications(id).let { pubs = it.first; drafts = it.second }
    }
    LaunchedEffect(id) { load() }
    val cur = c
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item { Header(cur?.name ?: "", back) { if (cur != null && !cur.isAdmin) RoundIcon(Icons.Default.Flag, "Report") { reporting = true } } }
        if (cur != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("@${cur.handle}", color = Muted); Spacer(Modifier.width(4.dp)); Badge(cur.verified)
                    if (cur.verified) Text(" Verified", fontSize = 13.sp, color = Blue)
                }
                TextButton(onClick = {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, "Find ${cur.name} in DoRe Communities by searching @${cur.handle}")
                    }
                    context.startActivity(android.content.Intent.createChooser(share, "Share community"))
                }) { Text("Share @${cur.handle}") }
                if (cur.description.isNotEmpty()) Text(cur.description, modifier = Modifier.padding(top = 6.dp))
                Text("${cur.followers} following · ${cur.publications} publications", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (cur.isAdmin) {
                        PillButton("Publish", Icons.Default.Add) { go(Page.Publish(cur)) }
                        PillButton("Questions", Icons.Default.Inbox) { go(Page.Notes(cur)) }
                    } else if (cur.following) {
                        PillButton("Following") {
                            scope.work({ busy = it }, { error = it }) { PushTokens.subscribe(Api.unfollow(cur.id), false); load() }
                        }
                    } else {
                        PillButton("Follow", Icons.Default.Add) {
                            scope.work({ busy = it }, { error = it }) {
                                topic = Api.follow(cur.id)
                                CommunitiesEntry.event(Event.COMMUNITY_FOLLOW)
                                if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else topic?.let { PushTokens.enable(it) }
                                load()
                             }
                        }
                    }
                }
            }
        }
        item { Status(error, true) }
        if (busy && cur == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        if (drafts.isNotEmpty()) {
            item { Text("Not published yet", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp)) }
            items(drafts, key = { "d" + it.id }) { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PublicationRow(p, false) {} }
                    TextButton(onClick = { withdrawing = p }) { Text("Discard") }
                }
            }
        }
        if (cur != null && pubs.isEmpty() && !busy) item { Status("No publications yet.") }
        items(pubs, key = { "p" + it.id }) { p ->
            PublicationRow(p, false) { go(Page.OnePublication(p)) }
            if (cur?.isAdmin == true) TextButton(onClick = { withdrawing = p }) { Text("Withdraw…") }
        }
    }
    withdrawing?.let { post ->
        AlertDialog(
            onDismissRequest = { withdrawing = null },
            title = { Text("Remove “${post.title}”?") },
            text = { Text("This removes the publication from feeds and stops new downloads and questions. Existing replies and downloaded copies can remain.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    withdrawing = null
                    scope.work({ busy = it }, { error = it }) { Api.withdraw(post.id); load() }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { withdrawing = null }) { Text("Cancel") } },
        )
    }
    if (reporting && cur != null) ReportDialog("community", cur.id) { reporting = false }
}

internal fun fileName(p: Publication): String {
    val ext = when (p.mime) {
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; else -> "bin"
    }
    return p.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80) + "." + ext
}

// ------------------------------------------------------------------ create a community

@Composable
private fun CreatePage(back: () -> Unit, created: (Community) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var handle by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var guest by remember { mutableStateOf(Dore.isGuest) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Header("New community", back)
        if (guest) {
            Text("To start a community, sign in with your Google account. Readers never see your email.", color = Muted, modifier = Modifier.padding(vertical = 12.dp))
            PillButton("Sign in with Google", enabled = !busy) {
                scope.work({ busy = it }, { error = it }) { Dore.signInWithGoogle(context); guest = Dore.isGuest }
            }
        } else {
            OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                handle, { handle = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(30) }, Modifier.fillMaxWidth(),
                label = { Text("Handle") }, prefix = { Text("@") }, singleLine = true,
                supportingText = { Text("3 to 30 letters, digits or _. It can't be changed or reused.") },
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(about, { about = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("About (optional)") }, minLines = 2)
            Spacer(Modifier.height(16.dp))
            PillButton("Create", enabled = !busy && name.trim().length >= 2 && handle.length >= 3) {
                scope.work({ busy = it }, { error = it }) { created(Api.create(handle, name.trim(), about.trim())); CommunitiesEntry.event(Event.COMMUNITY_CREATE) }
            }
        }
        Status(error, true)
    }
}

// ------------------------------------------------------------------ publish

private val PUBLISH_MIMES = arrayOf(
    "application/pdf", "text/plain",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
)

@Composable
private fun PublishPage(c: Community, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var file by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) } // name, mime, bytes
    var rights by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        file = null
        scope.work({ busy = it }, { error = it }) {
            val selected = withContext(Dispatchers.IO) {
                val cr = context.contentResolver
                val mime = cr.getType(uri)?.takeIf { it in PUBLISH_MIMES }
                    ?: throw ApiError(0, "Choose a PDF, Word file or text file.")
                val bytes = cr.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (out.size() + n > 25 * 1024 * 1024) throw ApiError(0, "Files up to 25 MB.")
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                } ?: throw ApiError(0, "Cannot open this file.")
                val name = cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: "file"
                Triple(name, mime, bytes)
            }
            file = selected
            error = null
            if (title.isBlank()) title = selected.first.substringBeforeLast('.').take(140)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Header("Publish to ${c.name}", back)
        if (done) {
            Text("Published. Everyone following ${c.name} gets it in their feed.", modifier = Modifier.padding(vertical = 16.dp))
            PillButton("Done", onClick = back)
            return@Column
        }
        Text("This publication will be available to everyone who follows this public community.")
        OutlinedTextField(title, { title = it.take(140) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillButton(if (file == null) "Choose file" else "Change file", Icons.Default.Description) { picker.launch(PUBLISH_MIMES) }
            Spacer(Modifier.width(10.dp))
            file?.let { Text(it.first, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (file == null) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(text, { text = it.take(20_000) }, Modifier.fillMaxWidth(), label = { Text("Or write a short update") }, minLines = 4)
        }
        Row(Modifier.padding(top = 12.dp).clickable { rights = !rights }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(rights, { rights = it })
            Text("I own this or have the right to share it.", fontSize = 14.sp)
        }
        Spacer(Modifier.height(12.dp))
        PillButton("Publish", enabled = !busy && rights && title.trim().length >= 2 && (file != null || text.isNotBlank())) {
            scope.work({ busy = it }, { error = it }) {
                val f = file
                if (f != null) Api.publishFile(c.id, title.trim(), f.second, f.third) else Api.publishText(c.id, title.trim(), text.trim())
                CommunitiesEntry.event(Event.PUBLICATION_PUBLISH)
                done = true
            }
        }
        if (busy) Status("Uploading and checking the file")
        Status(error, true)
    }
}

// ------------------------------------------------------------------ publisher's private questions

@Composable
private fun NotesPage(c: Community, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var notes by remember { mutableStateOf<List<Note>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() = scope.work({ busy = it }, { error = it }) { notes = Api.notes(c.id, if (tab == 0) "pending" else "replied") }
    LaunchedEffect(tab) { load() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item { Header("Questions", back) }
        item {
            Text("Readers' questions that your publications didn't answer. Only you and your admins see them, without the reader's name. Your reply goes only to that reader.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 10.dp))
        }
        item { Segmented(listOf("Waiting", "Replied"), tab, { tab = it }, Modifier.padding(bottom = 10.dp)) }
        item { Status(error, true) }
        if (!busy && notes.isEmpty()) item { Status(if (tab == 0) "No questions waiting." else "No replies yet.") }
        items(notes, key = { it.id }) { n ->
            if (n.status == "pending") NoteCard(n) {
                var reply by remember { mutableStateOf("") }
                OutlinedTextField(reply, { reply = it.take(2000) }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = { Text("Private reply") }, minLines = 2)
                if (n.relevance == "asker_confirmed") Text("The reader said this is about the publication.", fontSize = 12.sp, color = Muted)
                Row(Modifier.padding(top = 6.dp)) {
                    PillButton("Send reply", enabled = !busy && reply.isNotBlank()) {
                        scope.work({ busy = it }, { error = it }) { Api.reply(n.id, reply.trim()); CommunitiesEntry.event(Event.NOTE_REPLIED); load() }
                    }
                }
            } else NoteCard(n)
        }
    }
}

// ------------------------------------------------------------------ dialogs

/** Sends one question privately to the publisher. The server may answer it from the publication instead. */
@Composable
internal fun AskPublisherDialog(link: Link, question: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val requestId = remember { UUID.randomUUID().toString() }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needConfirm by remember { mutableStateOf(false) }
    fun send(confirmed: Boolean) = scope.launch {
        busy = true; error = null
        try {
            Api.askPublisher(link.publicationId, question, link.sha256, confirmed, requestId)
            CommunitiesEntry.event(Event.NOTE_SENT)
            result = "Sent. ${link.communityName} can reply privately. Check your Inbox."
        } catch (e: ApiError) {
            val code = e.detail?.optString("code")
            when {
                code == "answer_found" -> result = "It's in the publication: " + e.detail.optString("answer")
                code == "confirm_relevance" -> needConfirm = true
                e.code == 409 -> error = "This publication has changed. Open it again from Communities."
                else -> error = e.message
            }
        } catch (e: Exception) {
            error = "Can't reach DoRe right now. Check your connection."
        } finally { busy = false }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (needConfirm) "Is this about \"${link.title}\"?" else "Ask ${link.communityName}") },
        text = {
            Column {
                Text("\"$question\"", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                when {
                    result != null -> Text(result!!)
                    needConfirm -> Text("Your question doesn't seem to match this publication. Send it anyway only if it's about it.")
                    else -> Text("DoRe will check this question against the publication and may send it to the publisher and their admins. Leave out private details.", fontSize = 13.sp, color = Muted)
                }
                Status(error, true)
            }
        },
        confirmButton = {
            if (result != null) TextButton(onClick = close) { Text("Close") }
            else TextButton(enabled = !busy, onClick = { send(needConfirm) }) { Text(if (needConfirm) "Yes, send" else "Send privately") }
        },
        dismissButton = { if (result == null) TextButton(onClick = close) { Text("Cancel") } },
    )
}

private val REASONS = listOf(
    "copyright" to "Copied without permission", "impersonation" to "Pretends to be someone else", "spam" to "Spam or scam",
    "abuse" to "Abusive or hateful", "privacy" to "Shares private information", "other" to "Something else",
)

@Composable
internal fun ReportDialog(target: String, id: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (sent) "Thanks for reporting" else "Report") },
        text = {
            if (sent) Text("Our moderators will look at it.")
            else Column {
                REASONS.forEach { (key, label) ->
                    Row(Modifier.fillMaxWidth().clickable { reason = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(reason == key, { reason = key }); Text(label)
                    }
                }
                Status(error, true)
            }
        },
        confirmButton = {
            if (sent) TextButton(onClick = close) { Text("Close") }
            else TextButton(enabled = reason != null, onClick = {
                scope.launch {
                    try { Api.report(target, id, reason!!); sent = true } catch (e: Exception) { error = e.message ?: "Try again" }
                }
            }) { Text("Report", color = Danger) }
        },
        dismissButton = { if (!sent) TextButton(onClick = close) { Text("Cancel") } },
    )
}
