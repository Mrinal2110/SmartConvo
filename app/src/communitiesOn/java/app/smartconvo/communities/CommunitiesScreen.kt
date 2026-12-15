package app.smartconvo.communities

import android.Manifest
import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import app.smartconvo.ui.pressable
import app.smartconvo.ui.Blue
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Muted
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.RoundIcon
import app.smartconvo.ui.Segmented
import app.smartconvo.ui.TextHi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private sealed interface Page {
    data object Home : Page
    data class OneCommunity(val id: String) : Page
    data class OnePublication(val p: Publication) : Page
    data object Create : Page
    data class Publish(val c: Community) : Page
    data class Notes(val c: Community) : Page
}

@Composable
internal fun CommunitiesScreen(host: CommunitiesHost) {
    if (!Dore.configured) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Header("Community", host.back)
            Text("Community isn't connected in this build yet.", color = Muted, modifier = Modifier.padding(top = 24.dp))
        }
        return
    }
    val stack = remember { mutableStateListOf<Page>(Page.Home) }
    fun go(p: Page) { stack += p }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else host.back() }
    BackHandler { back() }
    LaunchedEffect(Unit) { runCatching { Dore.ensureSignedIn() }; Links.prune(host.vm.documents.map { it.docId }.toSet()) }
    Box(Modifier.fillMaxSize()) {
        when (val p = stack.last()) {
            Page.Home -> HomePage(::go, ::back)
            is Page.OneCommunity -> CommunityPage(p.id, ::go, ::back)
            is Page.OnePublication -> PublicationPage(host, p.p, ::back)
            Page.Create -> CreatePage(::back) { stack.removeAt(stack.lastIndex); go(Page.OneCommunity(it.id)) }
            is Page.Publish -> PublishPage(p.c, ::back)
            is Page.Notes -> NotesPage(p.c, ::back)
        }
    }
}

// ------------------------------------------------------------------ app start: sign in

/** First launch: Google sign-in for everyone (user decision). Documents still stay on the phone. */
@Composable
internal fun SignInScreen(done: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        Text("DoRe", style = app.smartconvo.ui.Type.display.copy(fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = (-1.2).sp))
        Text(
            "Ask your documents anything, and follow your school, coaching centre or society.",
            fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            "Your own documents stay private on this phone. Signing in is needed once, with an internet connection.",
            fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(32.dp))
        PillButton("Continue with Google", modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            scope.work({ busy = it }, { error = it }) {
                Dore.ensureSignedIn()
                Dore.signInWithGoogle(context)
                if (!Dore.isGuest) done() else error = "Google sign-in didn't finish. Try again."
            }
        }
        if (busy) CircularProgressIndicator(Modifier.padding(top = 16.dp).size(22.dp), strokeWidth = 2.dp)
        Status(error, true)
    }
}

/** A build made without its Firebase ids: sign-in can't work, and the app never opens without it. */
@Composable
internal fun SignInMissingScreen() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        Text("DoRe", style = app.smartconvo.ui.Type.display.copy(fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = (-1.2).sp))
        Text(
            "This copy of DoRe was built without sign-in, so it can't open. Install the latest DoRe build.",
            fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

// ------------------------------------------------------------------ shared bits

@Composable
private fun Header(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(12.dp))
        Text(title, style = app.smartconvo.ui.Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun Badge(verified: Boolean) {
    if (verified) Icon(Icons.Default.Verified, null, Modifier.size(16.dp).semantics { contentDescription = "Verified publisher" }, tint = app.smartconvo.ui.Gold)
}

@Composable
private fun Status(text: String?, error: Boolean = false) {
    if (text != null) Text(text, fontSize = 13.sp, color = if (error) Danger else Muted, modifier = Modifier.padding(vertical = 8.dp))
}

/** Runs a server call, showing a spinner flag and a plain message on failure. */
private fun CoroutineScope.work(busy: (Boolean) -> Unit, fail: (String) -> Unit, block: suspend () -> Unit) = launch {
    busy(true)
    try { block() } catch (e: ApiError) { fail(e.message ?: "Something went wrong") } catch (e: Exception) {
        fail("Can't reach DoRe right now. Check your connection.")
    } finally { busy(false) }
}

@Composable
private fun CommunityRow(c: Community, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(app.smartconvo.ui.Bar)
            .border(0.5.dp, app.smartconvo.ui.Line, RoundedCornerShape(16.dp)).pressable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A monogram in serif, like a bookplate.
        Box(Modifier.size(40.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Text(c.name.take(1).uppercase(), style = app.smartconvo.ui.Type.title.copy(fontSize = 20.sp, lineHeight = 22.sp), color = TextHi)
        }
        Spacer(Modifier.width(12.dp))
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
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(app.smartconvo.ui.Bar)
            .border(0.5.dp, app.smartconvo.ui.Line, RoundedCornerShape(16.dp)).pressable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Card2), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Description, null, Modifier.size(20.dp), tint = TextHi)
        }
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
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(0) }
    var results by remember { mutableStateOf<List<Community>>(emptyList()) }
    var feed by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var following by remember { mutableStateOf<List<Community>>(emptyList()) }
    var owned by remember { mutableStateOf<List<Community>>(emptyList()) }
    var questions by remember { mutableStateOf<List<Note>>(emptyList()) }
    var inbox by remember { mutableStateOf<List<Notice>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(query, refresh) {
        searchError = null
        if (query.trim().length < 2) { results = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        try { results = Api.search(query.trim()) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { results = emptyList(); searchError = "Search failed. Check your connection." }
    }
    LaunchedEffect(tab, refresh) {
        error = null
        scope.work({ busy = it }, { error = it }) {
            when (tab) {
                0 -> feed = Api.feed().first
                1 -> Api.following().let { following = it.first; owned = it.second }
                // Inbox: new questions for publishers and replies for readers, then the questions you sent.
                else -> { inbox = Api.inbox(); questions = Api.myQuestions() }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item {
            Header("Community", back) {
                RoundIcon(Icons.Default.Refresh, "Refresh") { refresh++ }
                RoundIcon(Icons.Default.Add, "Create community") { go(Page.Create) }
            }
        }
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
                    val unread = inbox.filterNot { it.read }
                    items(unread, key = { "i" + it.id }) { notice ->
                        TextButton(onClick = {
                            scope.work({ busy = it }, { error = it }) {
                                val community = if (notice.kind == "new_note") Api.community(notice.communityId) else null
                                Api.readNotice(notice.id)
                                inbox = inbox.filterNot { it.id == notice.id }
                                if (community != null) go(Page.Notes(community))
                            }
                        }) { Text((if (notice.kind == "new_note") "New question · " else "Reply received · ") + notice.title) }
                    }
                    if (questions.isNotEmpty()) item { Text("My questions", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp)) }
                    if (!busy && questions.isEmpty() && unread.isEmpty() && error == null) item { Status("Questions you send to publishers, and their replies, show up here.") }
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
    var c by remember { mutableStateOf<Community?>(null) }
    var pubs by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var drafts by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf<Publication?>(null) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun load() = scope.work({ busy = it }, { error = it }) {
        c = Api.community(id)
        Api.publications(id).let { pubs = it.first; drafts = it.second }
    }
    LaunchedEffect(id) { load(); CommunitiesEntry.event(Event.COMMUNITY_OPEN) }
    val cur = c
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item { Header(cur?.name ?: "", back) { if (cur != null && !cur.isAdmin) RoundIcon(Icons.Default.Flag, "Report") { reporting = true } } }
        if (cur != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("@${cur.handle}", color = Muted); Spacer(Modifier.width(4.dp)); Badge(cur.verified)
                    if (cur.verified) Text(" Verified", fontSize = 13.sp, color = Blue)
                }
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
                            if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                            scope.work({ busy = it }, { error = it }) { PushTokens.subscribe(Api.follow(cur.id), true); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW); load() }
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
            text = { Text("This removes the publication from feeds and stops new downloads and questions. Replies already sent and copies readers saved can remain.") },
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

// ------------------------------------------------------------------ one publication: Read, Listen, Ask

@Composable
private fun PublicationPage(host: CommunitiesHost, p: Publication, back: () -> Unit) {
    // Saved into My Space only when the publisher allows it; otherwise read in memory.
    if (!p.allowSaving) { MemoryPublicationPage(p, back); return }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf(false) }
    val listener = remember { Listener(context) }
    DisposableEffect(Unit) { onDispose { listener.shutdown() } }

    /** The publication as a document in this phone's library (downloaded once, read offline after that). */
    fun withDocument(then: (String) -> Unit) {
        val have = Links.forPublication(p.id)
        if (have != null && have.sha256 == p.sha256 && host.vm.document(have.docId) != null) { then(have.docId); return }
        scope.work({ busy = it }, { error = it }) {
            val bytes = Api.download(p)
            val done: (String?) -> Unit = { docId ->
                if (docId == null) error = "This publication couldn't be opened on this phone."
                else { Links.save(Link(p.id, docId, p.sha256, p.title, p.communityName)); then(docId) }
            }
            if (p.kind == "text") host.vm.importText(p.title, bytes.decodeToString(), done)
            else host.vm.importBytes(fileName(p), bytes, done)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Header("", back) { RoundIcon(Icons.Default.Flag, "Report") { reporting = true } }
        Text(p.title, style = app.smartconvo.ui.Type.title)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.communityName, color = Muted); Spacer(Modifier.width(4.dp)); Badge(p.verified)
            Text(" · ${shortDate(p.publishedAt)}", color = Muted)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Read", Icons.Default.Description, enabled = !busy) { withDocument { host.openDocument(it) } }
            PillButton(if (listener.speaking) "Stop" else "Listen", Icons.Default.VolumeUp, enabled = !busy) {
                if (listener.speaking) listener.stop()
                else withDocument { id -> listener.play(host.vm.document(id)?.blocks?.map { it.text }.orEmpty()) }
            }
        }
        NowReading(listener)
        Spacer(Modifier.height(10.dp))
        PillButton("Ask about it", Icons.Default.ChatBubbleOutline, enabled = !busy) { withDocument { host.openChat(it) } }
        if (busy) Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
            Text("Getting it ready on your phone", color = Muted)
        }
        Status(error, true)
        Text(
            "${p.communityName} lets you keep this publication: once opened it is saved on this phone like your own documents, so reading, listening and questions work offline. " +
                "If the answer isn't in it, you can send your question privately to ${p.communityName}.",
            fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 20.dp),
        )
    }
    if (reporting) ReportDialog("publication", p.id) { reporting = false }
}

private fun fileName(p: Publication): String {
    val ext = when (p.mime) {
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; else -> "bin"
    }
    return p.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80) + "." + ext
}

/** The paragraph being read aloud, with the word being spoken highlighted (karaoke style). */
@Composable
private fun NowReading(listener: Listener) {
    if (!listener.speaking) return
    val text = listener.paragraphs.getOrNull(listener.paragraph) ?: return
    val w = listener.word?.takeIf { it.first >= 0 && it.last < text.length }
    val shown = androidx.compose.ui.text.buildAnnotatedString {
        if (w == null) append(text) else {
            append(text.substring(0, w.first))
            withStyle(androidx.compose.ui.text.SpanStyle(background = app.smartconvo.ui.Gold.copy(alpha = 0.22f), color = TextHi)) { append(text.substring(w.first, w.last + 1)) }
            append(text.substring(w.last + 1))
        }
    }
    Text(
        shown, fontSize = 18.sp, lineHeight = 27.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp),
    )
}

/**
 * A publication whose publisher didn't allow saving: read, heard and asked about in memory only, in its own
 * small library, so it never mixes with My Space and is gone when the page closes (beta).
 */
@Composable
private fun MemoryPublicationPage(p: Publication, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listener = remember { Listener(context) }
    DisposableEffect(Unit) { onDispose { listener.shutdown() } }
    var doc by remember { mutableStateOf<app.smartconvo.engine.DocumentRevision?>(null) }
    var engine by remember { mutableStateOf<app.smartconvo.engine.qa.AnswerEngine?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var reading by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<app.smartconvo.engine.AnswerRecord?>(null) }
    var asking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    LaunchedEffect(retry) {
        error = null
        try {
            val opened = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val bytes = Api.download(p)
                val lib = app.smartconvo.engine.library.Library("community", app.smartconvo.engine.library.InMemoryStore())
                val name = if (p.kind == "text") "${p.title.take(80)}.txt" else fileName(p)
                val extracted = app.smartconvo.engine.extract.Importer.extract(
                    name, bytes, app.smartconvo.engine.extract.PdfTextSource { b -> app.smartconvo.data.PdfBoxTextSource().read(b) },
                )
                when (val r = lib.add(extracted)) {
                    is app.smartconvo.engine.library.CommitResult.Committed -> r.revision to app.smartconvo.engine.qa.AnswerEngine(lib)
                    is app.smartconvo.engine.library.CommitResult.Rejected -> throw app.smartconvo.engine.extract.ImportException(r.reason)
                }
            }
            doc = opened.first; engine = opened.second
            CommunitiesEntry.event(Event.PUBLICATION_OPEN)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: app.smartconvo.engine.extract.ImportException) { error = e.message }
        catch (e: ApiError) { error = if (e.code == 403) "Follow this community to read it." else e.message }
        catch (_: Exception) { error = "Couldn't open this publication." }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item {
            Header("", back) { RoundIcon(Icons.Default.Flag, "Report") { reporting = true } }
            Text(p.title, style = app.smartconvo.ui.Type.title)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.communityName, color = Muted); Spacer(Modifier.width(4.dp)); Badge(p.verified)
                Text(" · ${shortDate(p.publishedAt)}", color = Muted)
            }
        }
        val d = doc
        val e = engine
        if (d == null || e == null) {
            item {
                if (error == null) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else { Status(error, true); TextButton(onClick = { retry++ }) { Text("Try again") } }
            }
        } else {
            item {
                Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (reading) "Hide" else "Read", Icons.Default.Description) { reading = !reading }
                    PillButton(if (listener.speaking) "Stop" else "Listen", Icons.Default.VolumeUp) {
                        if (listener.speaking) listener.stop() else listener.play(d.blocks.map { it.text })
                    }
                }
                NowReading(listener)
                OutlinedTextField(
                    question, { question = it.take(500); answer = null }, Modifier.fillMaxWidth().padding(top = 16.dp),
                    enabled = !asking, label = { Text("Ask about it") },
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (asking) "Checking…" else "Ask", Icons.Default.ChatBubbleOutline, enabled = !asking && question.isNotBlank()) {
                        asking = true
                        scope.launch {
                            answer = try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { e.ask(question.trim()) } }
                            catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (_: Exception) { null }
                            if (answer == null) error = "Couldn't check this question." else CommunitiesEntry.event(answer?.outcome?.let { Event.answer(it) })
                            asking = false
                        }
                    }
                    TextButton(enabled = question.isNotBlank() && !asking, onClick = { sending = true }) { Text("Ask the publisher privately") }
                }
                answer?.let { a ->
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp)) {
                        Text(a.display, fontSize = 16.sp)
                        a.citations.forEach { c -> Text("“${c.spanText}”", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp)) }
                    }
                }
                Text(
                    "${p.communityName} keeps this publication online only, so it isn't saved on your phone.",
                    fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                )
            }
            if (reading) items(d.blocks) { b -> Text(b.text, fontSize = 17.sp, lineHeight = 26.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        }
    }
    if (sending) AskPublisherDialog(Link(p.id, "", p.sha256, p.title, p.communityName), question.trim()) { sending = false }
    if (reporting) ReportDialog("publication", p.id) { reporting = false }
}

/**
 * Reads a publication aloud, paragraph after paragraph, with an offline voice when the phone has one.
 * [paragraph] and [word] follow the voice, so the screen can highlight each word as it is spoken.
 */
private class Listener(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    var speaking by mutableStateOf(false); private set
    var paragraphs by mutableStateOf<List<String>>(emptyList()); private set
    var paragraph by mutableStateOf(-1); private set
    var word by mutableStateOf<IntRange?>(null); private set

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS && tts.setLanguage(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE
        if (!ready) return
        runCatching { tts.voices.orEmpty().filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }.maxByOrNull { it.quality } }
            .getOrNull()?.let { tts.voice = it }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { paragraph = id?.removePrefix("p")?.toIntOrNull() ?: -1; word = null }
            override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                id?.removePrefix("p")?.toIntOrNull()?.let { paragraph = it }
                word = start until end
            }
            override fun onDone(id: String?) { if (id == "p${paragraphs.lastIndex}") { speaking = false; word = null } }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { speaking = false }
            override fun onStop(id: String?, interrupted: Boolean) { speaking = false }
        })
    }

    fun play(text: List<String>) {
        val parts = text.map { it.take(TextToSpeech.getMaxSpeechInputLength() - 1) }.filter { it.isNotBlank() }
        if (!ready || parts.isEmpty()) return
        tts.stop()
        paragraphs = parts
        paragraph = 0; word = null
        parts.forEachIndexed { i, t -> tts.speak(t, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "p$i") }
        speaking = true
    }

    fun stop() { tts.stop(); speaking = false; word = null }
    fun shutdown() { tts.stop(); tts.shutdown() }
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
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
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
                scope.work({ busy = it }, { error = it }) { created(Api.create(handle, name.trim(), about.trim())); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_CREATE) }
            }
        }
        Status(error, true)
    }
}

// ------------------------------------------------------------------ publish

private val PUBLISH_MIMES = arrayOf(
    "application/pdf", "text/plain", "image/jpeg", "image/png",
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
    var allowSaving by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val cr = context.contentResolver
        val mime = cr.getType(uri) ?: "application/octet-stream"
        if (mime !in PUBLISH_MIMES) { error = "Choose a PDF, Word file, text file or photo."; return@rememberLauncherForActivityResult }
        val bytes = runCatching { cr.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        when {
            bytes == null -> error = "That file couldn't be opened."
            bytes.size > 25 * 1024 * 1024 -> error = "Files up to 25 MB."
            else -> {
                val name = cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                    if (cur.moveToFirst()) cur.getString(0) else null
                } ?: "file"
                file = Triple(name, mime, bytes); error = null
                if (title.isBlank()) title = name.substringBeforeLast('.').take(140)
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Header("Publish to ${c.name}", back)
        if (done) {
            Text("Published. Everyone following ${c.name} gets it in their feed.", modifier = Modifier.padding(vertical = 16.dp))
            PillButton("Done", onClick = back)
            return@Column
        }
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
        // The publisher decides whether readers may keep a copy (offline, in their own library). Off by default.
        Row(Modifier.padding(top = 4.dp).clickable { allowSaving = !allowSaving }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(allowSaving, { allowSaving = it })
            Text("Let readers save a copy on their phone for offline use.", fontSize = 14.sp)
        }
        Spacer(Modifier.height(12.dp))
        PillButton("Publish", enabled = !busy && rights && title.trim().length >= 2 && (file != null || text.isNotBlank())) {
            scope.work({ busy = it }, { error = it }) {
                val f = file
                if (f != null) Api.publishFile(c.id, title.trim(), f.second, f.third, allowSaving) else Api.publishText(c.id, title.trim(), text.trim(), allowSaving)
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
            result = "Sent. ${link.communityName} will reply privately; you'll find it under Community > Inbox."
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
                    else -> Text("Only the publisher sees this question. Your name and contact details are not shared, and phone numbers or emails in it are removed.", fontSize = 13.sp, color = Muted)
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
private fun ReportDialog(target: String, id: String, close: () -> Unit) {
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

// ------------------------------------------------------------------ profile

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileSheet(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close, containerColor = Card, contentColor = TextHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val name = Dore.displayName.orEmpty().ifEmpty { Dore.email.orEmpty() }
                Box(Modifier.size(52.dp).clip(CircleShape).background(Blue), contentAlignment = Alignment.Center) {
                    Text(name.take(1).uppercase().ifEmpty { "?" }, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = app.smartconvo.ui.OnAccent)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(Dore.displayName ?: "Your account", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Dore.email?.let { Text(it, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            Text("Signed in with Google", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 14.dp))
            // Opt-in beta analytics: counts and answer outcomes only, never text, questions, file names or messages.
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(Card2)
                    .clickable { CommunitiesEntry.shareUsage(!CommunitiesEntry.analytics) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Share usage stats", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Helps test the beta: counts and answer outcomes only. No document text, questions or file names.", fontSize = 12.sp, color = Muted)
                }
                androidx.compose.material3.Switch(checked = CommunitiesEntry.analytics, onCheckedChange = { CommunitiesEntry.shareUsage(it) })
            }
            Text(
                "Your documents and chats stay on this phone. Your account is used only for Communities: who you follow, questions you send to publishers, and their replies.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp),
            )
            if (app.smartconvo.BuildConfig.DEBUG) {
                // Test builds: the code to add once under App Check > Manage debug tokens.
                var code by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) { code = runCatching { Dore.debugCode(context) }.getOrNull() }
                code?.let { c ->
                    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                    Text("Test device code", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(c)) }) { Text("Copy") }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            if (!confirm) {
                PillButton("Sign out", modifier = Modifier.fillMaxWidth(), enabled = !busy) { confirm = true }
            } else {
                Text("Sign out of ${Dore.email ?: "this account"}? Notifications from your communities stop on this phone.", fontSize = 14.sp)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { confirm = false }, enabled = !busy) { Text("Cancel") }
                    TextButton(enabled = !busy, onClick = {
                        scope.work({ busy = it }, { error = it }) { Dore.signOut(context); close() }
                    }) { Text("Sign out", color = Danger) }
                }
            }
            Status(error, true)
        }
    }
}
