package app.smartconvo.communities

import android.Manifest
import androidx.compose.ui.res.vectorResource
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Avatar
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitChips
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTabs
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.LocalDockSpace
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import app.smartconvo.ui.pressable

/** Kit 09: Community, with Following and Discover, the kind chips, popular covers and new from verified. */
@Composable
internal fun CommunityHome(host: CommunitiesHost) {
    if (!Dore.configured) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Community", style = Type.display)
            Text("Community isn't connected in this build.", color = Muted, modifier = Modifier.padding(top = 24.dp))
        }
        return
    }
    val scope = rememberCoroutineScope()
    // Yours (your communities and posts), Following, Discover. Opens on Following.
    var tab by remember { mutableIntStateOf(1) }
    var me by remember { mutableStateOf<Profile?>(null) }
    var kind by remember { mutableIntStateOf(0) }
    var discover by remember { mutableStateOf<Discover?>(null) }
    var feed by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var following by remember { mutableStateOf<List<Community>>(emptyList()) }
    var owned by remember { mutableStateOf<List<Community>>(emptyList()) }
    var unread by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { Links.prune(host.vm.documents.map { it.docId }.toSet()) }
    LaunchedEffect(tab, kind, refresh) {
        error = null
        scope.work({ busy = it }, { error = it }) {
            if (me == null || refresh > 0) me = runCatching { Api.myProfile() }.getOrNull() ?: me
            if (tab == 2) discover = Api.discover(KINDS[kind].first).also { Seen.keepAll(it.popular + it.verifiedNew) }
            else {
                if (tab == 1) feed = Seen.keepAll(Api.feed().first)
                Api.following().let { following = it.first; owned = it.second }
                if (tab == 0) feed = owned.flatMap { c -> runCatching { Seen.keepAll(Api.publications(c.id).first) }.getOrDefault(emptyList()) }
                    .sortedByDescending { it.publishedAt.orEmpty() }
            }
            unread = runCatching { Api.inbox().count { !it.read } }.getOrDefault(unread)
        }
    }
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(pulled && busy, { pulled = true; refresh++ }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp + LocalDockSpace.current)) {
            item {
                // The shared place bar: Search and Profile at the same spot as on dore and My Space; Inbox sits before them.
                app.smartconvo.ui.PlaceTopBar(edge = 20.dp, start = {
                    Text("Community", style = Type.display, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }, extra = {
                    Box {
                        app.smartconvo.ui.PlaceAction(R.drawable.nk_inbox, "Inbox") { host.open("inbox", "") }
                        if (unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(8.dp).clip(CircleShape).background(GoldText))
                    }
                    Spacer(Modifier.width(8.dp))
                })
                // Your profile and the one Post button (to your community; start one first if you have none).
                val name = me?.name ?: CommunitiesEntry.accountName.orEmpty()
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name, 52.dp) { host.open("profile", "") }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifEmpty { "You" }, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(me?.username?.let { "@$it" }, me?.let { "${it.followers} followers · ${it.following} following" }).joinToString(" · "),
                            fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    PillButton("Post", visual = 38.dp) {
                        val mine = owned.ifEmpty { me?.communities.orEmpty() }
                        if (mine.isEmpty()) host.open("create", "") else host.open("publish", mine.first().id)
                    }
                }
                KitTabs(listOf("Yours", "Following", "Discover"), tab) { tab = it }
                ConfirmEmailBanner()
            }
            if (tab == 0) {
                if (busy && owned.isEmpty() && feed.isEmpty()) item { Spinner() }
                if (owned.isNotEmpty()) {
                    item { Overline("Your communities") }
                    items(owned, key = { "y" + it.id }) { c -> CommunityRow(c) { host.open("community", c.id) } }
                }
                if (feed.isNotEmpty()) {
                    item { Overline("Your posts") }
                    items(feed, key = { "yp" + it.id }) { p -> PublicationRow(p, note = "${p.communityName} · ${ago(p.publishedAt)}") { host.open("publication", p.id) } }
                }
                if (!busy && owned.isEmpty() && error == null) item {
                    Status("You haven't started a community yet. Start one to post documents for the people who follow you.")
                }
                item { QuietButton("Start a community", Modifier.padding(top = 16.dp), icon = R.drawable.nk_plus) { host.open("create", "") } }
            } else if (tab == 2) {
                item { KitChips(KINDS.map { it.second }, kind, Modifier.padding(top = 16.dp)) { kind = it } }
                val d = discover
                if (d == null) { if (busy) item { Spinner() } }
                else {
                    if (d.popular.isNotEmpty()) {
                        item { Overline("Popular this week") }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(d.popular, key = { it.id }) { p ->
                                    Cover(p, Modifier.width(146.dp).height(208.dp).pressable(label = "Open ${p.title}") { host.open("publication", p.id) })
                                }
                            }
                        }
                    }
                    if (d.verifiedNew.isNotEmpty()) {
                        item { Overline("New from verified communities") }
                        items(d.verifiedNew, key = { "v" + it.id }) { p ->
                            Column {
                                Row(Modifier.fillMaxWidth().pressable { host.open("community", p.communityId) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Monogram(p.communityName, 40)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(p.communityName, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                            Verified(p.verified)
                                        }
                                        Text("@${p.communityHandle} · ${ago(p.publishedAt)}", fontSize = 14.sp, color = Muted)
                                    }
                                }
                                PublicationRow(p) { host.open("publication", p.id) }
                            }
                        }
                    }
                    if (d.communities.isNotEmpty()) {
                        item { Overline("Communities") }
                        items(d.communities, key = { "c" + it.id }) { c -> CommunityRow(c) { host.open("community", c.id) } }
                    }
                    if (d.popular.isEmpty() && d.verifiedNew.isEmpty() && d.communities.isEmpty() && !busy) item {
                        Status("Nothing here yet. Search for a school, a library or a society, or start your own community.")
                        QuietButton("Start a community", icon = R.drawable.nk_plus) { host.open("create", "") }
                    }
                }
            } else {
                if (busy && feed.isEmpty() && following.isEmpty()) item { Spinner() }

                if (feed.isNotEmpty()) {
                    item { Overline("New for you") }
                    items(feed, key = { "f" + it.id }) { p -> PublicationRow(p, note = "${p.communityName} · ${ago(p.publishedAt)}") { host.open("publication", p.id) } }
                }
                if (following.isNotEmpty()) {
                    item { Overline("Following") }
                    items(following, key = { "g" + it.id }) { c -> CommunityRow(c) { host.open("community", c.id) } }
                }
                if (!busy && feed.isEmpty() && following.isEmpty() && error == null) item {
                    Status("Follow a community to see its new publications here. Discover shows what's popular.")
                }
                item { QuietButton("Start a community", Modifier.padding(top = 16.dp), icon = R.drawable.nk_plus) { host.open("create", "") } }
            }
            item { Status(error, true) }
        }
    }
}

/** Kit 19: an email account can use dore at once; Community unlocks once the address is confirmed. */
@Composable
internal fun ConfirmEmailBanner() {
    if (Dore.verified.value) return
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    KitCard(Modifier.padding(top = 14.dp)) {
        Column {
            Text("Confirm your email to post and discuss", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("We sent a link to ${Dore.email.orEmpty()}. You can read and follow meanwhile.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton("I've confirmed") {
                    scope.work({}, { note = it }) { note = if (Dore.refreshVerified()) null else "Not confirmed yet. Open the link in the email first." }
                }
                QuietButton("Send again") { scope.work({}, { note = it }) { Dore.resendVerification(); note = "Sent. Check your inbox and spam folder." } }
            }
            Status(note)
        }
    }
}

/**
 * Community search, as one part of the app's Search page (ui/SearchScreen): communities by name, and from
 * Community's own search also people and hashtags (the # list's popular ones that match).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CommunitySearchResults(host: CommunitiesHost, query: String, withPeople: Boolean = false) {
    var results by remember { mutableStateOf<List<Community>>(emptyList()) }
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        error = null
        if (query.length < 2) { results = emptyList(); people = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        try {
            results = Api.search(query)
            people = if (withPeople) runCatching { Api.searchPeople(query.removePrefix("@")) }.getOrDefault(emptyList()) else emptyList()
        }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { results = emptyList(); error = "Community search failed. Check your connection." }
    }
    val want = query.trim().lowercase().removePrefix("#").replace(" ", "")
    val tags = if (!withPeople || want.length < 2) emptyList() else app.smartconvo.ui.Keywords.cloud.orEmpty()
        .flatMap { it.second }.filter { (t, _) -> t.replace(" ", "").contains(want) }.distinctBy { it.first }.take(12)
    Column {
        if (results.isNotEmpty()) Overline("Communities")
        results.forEach { c -> CommunityRow(c) { Seen.keep(c); host.open("community", c.id) } }
        if (people.isNotEmpty()) Overline("People")
        people.forEach { x -> PersonRow(x, if (x.youFollow) "Following" else "Follow", primary = !x.youFollow, onOpen = { host.open("person", x.username) }) { host.open("person", x.username) } }
        if (tags.isNotEmpty()) {
            Overline("Hashtags")
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach { (t, n) ->
                    val on = t in host.vm.keywords
                    app.smartconvo.ui.KitChip(app.smartconvo.ui.Keywords.tag(t) + "  $n", on) {
                        host.vm.updateKeywords(if (on) host.vm.keywords - t else (host.vm.keywords + t).distinct())
                    }
                }
            }
        }
        if (query.length >= 2 && results.isEmpty() && people.isEmpty() && tags.isEmpty()) Status(error ?: if (withPeople) "No communities, people or hashtags match." else "No communities match.", error != null)
    }
}

/** Inbox: new private questions for publishers, replies for readers, and the questions you sent. */
@Composable
internal fun InboxPage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var inbox by remember { mutableStateOf<List<Notice>>(emptyList()) }
    var questions by remember { mutableStateOf<List<Note>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { scope.work({ busy = it }, { error = it }) { inbox = Api.inbox(); questions = Api.myQuestions() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
        item { KitTop("Inbox", host.back) }
        if (busy && inbox.isEmpty() && questions.isEmpty()) item { Spinner() }
        val unread = inbox.filterNot { it.read }
        if (unread.isNotEmpty()) item { Overline("New") }
        items(unread, key = { "i" + it.id }) { n ->
            Row(
                Modifier.fillMaxWidth().pressable {
                    scope.work({ busy = it }, { error = it }) {
                        Api.readNotice(n.id)
                        inbox = inbox.filterNot { it.id == n.id }
                        if (n.kind == "new_note") host.open("notes", n.communityId)
                    }
                }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(GoldText))
                Spacer(Modifier.width(12.dp))
                Text((if (n.kind == "new_note") "New question on " else "Reply about ") + n.title, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Hairline()
        }
        item { Overline("Questions you sent") }
        if (!busy && questions.isEmpty()) item { Status("Questions you send privately to publishers, and their replies, show up here.") }
        items(questions, key = { "q" + it.id }) { NoteCard(it) }
        item { Status(error, true) }
    }
}

/** One community: who it is, follow, its publications (pinned first); admins publish and answer questions. */
@Composable
internal fun CommunityPage(host: CommunitiesHost, id: String) {
    val scope = rememberCoroutineScope()
    var c by remember { mutableStateOf(Seen.communities[id]) }
    var pubs by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var drafts by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf<Publication?>(null) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun load() = scope.work({ busy = it }, { error = it }) {
        c = Seen.keep(Api.community(id))
        Api.publications(id).let { pubs = Seen.keepAll(it.first); drafts = Seen.keepAll(it.second) }
    }
    LaunchedEffect(id) { load(); CommunitiesEntry.event(Event.COMMUNITY_OPEN) }
    val cur = c
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
        item {
            KitTop("", host.back) { if (cur != null && !cur.isAdmin) KitIconButton(R.drawable.nk_flag, "Report this community") { reporting = true } }
        }
        if (cur != null) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Monogram(cur.name, 64)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cur.name, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Verified(cur.verified)
                    }
                    Text("@${cur.handle}", color = Muted, fontSize = 15.sp)
                }
            }
            if (cur.description.isNotEmpty()) Text(cur.description, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 12.dp))
            Text("${count(cur.followers, "follower")} · ${count(cur.publications, "publication")}", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cur.isAdmin) {
                    PillButton("Publish", androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.nk_plus), visual = 38.dp) { host.open("publish", cur.id) }
                    QuietButton("Notice", icon = R.drawable.nk_bell) { host.open("publish", cur.id + "|notice") }
                    QuietButton("Questions", icon = R.drawable.nk_inbox) { host.open("notes", cur.id) }
                } else if (cur.following) {
                    QuietButton("Following", icon = R.drawable.nk_check) {
                        scope.work({ busy = it }, { error = it }) { PushTokens.subscribe(Api.unfollow(cur.id), false); load() }
                    }
                } else {
                    PillButton("Follow") {
                        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        scope.work({ busy = it }, { error = it }) {
                            PushTokens.subscribe(Api.follow(cur.id), true); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW); load()
                        }
                    }
                }
            }
            Hairline()
        }
        item { Status(error, true) }
        if (busy && cur == null) item { Spinner() }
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
        if (cur != null && pubs.isEmpty() && !busy) item { Status("No publications yet.") }
        if (pubs.isNotEmpty()) item { Overline("Publications") }
        items(pubs, key = { "p" + it.id }) { p -> PublicationRow(p, note = "${categoryName(p.category)} · ${ago(p.publishedAt)}") { host.open("publication", p.id) } }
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
    if (reporting && cur != null) ReportDialog("community", cur.id) { reporting = false }
}

/** Start a community: name, @handle, what kind it is (Discover's chips) and a line about it. */
@Composable
internal fun CreatePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var kind by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val kinds = listOf("school" to "School", "books" to "Books", "society" to "Society", "coaching" to "Coaching", "other" to "Other")
    val ok = name.trim().length >= 2 && handle.length >= 3 && Dore.verified.value
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        KitTop("New community", host.back) {
            PillButton(if (busy) "Creating" else "Create", enabled = ok && !busy, visual = 38.dp) {
                scope.work({ busy = it }, { error = it }) {
                    val c = Seen.keep(Api.create(handle, name.trim(), about.trim(), kinds[kind].first))
                    PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_CREATE)
                    host.back(); host.open("community", c.id)
                }
            }
        }
        ConfirmEmailBanner()
        Overline("Name")
        KitField(name, { name = it.take(80) }, "Greenfield School")
        Overline("Handle")
        KitField(handle, { handle = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(30) }, "greenfield", prefix = "@")
        Text("3 to 30 letters, digits or _. It can't be changed later.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        Overline("Kind")
        KitChips(kinds.map { it.second }, kind) { kind = it }
        Overline("About (optional)")
        KitField(about, { about = it.take(500) }, "What readers will find here", minLines = 3)
        Status(error, true)
    }
}

