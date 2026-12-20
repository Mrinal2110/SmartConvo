package app.smartconvo.communities

import android.Manifest
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.border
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

/**
 * Kit 09: Community. No title (the dock names the place); Search and your picture (a dot when the inbox has news)
 * at the top. Tabs spread evenly: Discover (opens here), Following, Yours. Uploading and creating a community
 * live on the round + at the bottom right (ui/Nav.kt).
 * Discover: side-scrolling rows: popular uploads, new from verified, one row per kind of community, people.
 * Following: rows of the communities and people you follow, then their new uploads.
 * Yours: a Create a community tile and your communities, then your uploads and unfinished ones.
 */
@Composable
internal fun CommunityHome(host: CommunitiesHost) {
    if (!Dore.configured) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Community isn't connected in this build.", color = Muted, modifier = Modifier.padding(top = 24.dp))
        }
        return
    }
    val scope = rememberCoroutineScope()
    // Discover, Following, Yours. Opens on Discover.
    var tab by remember { mutableIntStateOf(0) }
    var discover by remember { mutableStateOf<Discover?>(null) }
    var feed by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var following by remember { mutableStateOf<List<Community>>(emptyList()) }
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var owned by remember { mutableStateOf<List<Community>>(emptyList()) }
    var mine by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var drafts by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var unread by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { Links.prune(host.vm.documents.map { it.docId }.toSet()); loadHashtags() }
    LaunchedEffect(tab, refresh) {
        error = null
        // The bell's unread count on its own, so the spinner no longer waits for the whole inbox.
        launch { runCatching { Api.inbox().count { !it.read } }.getOrNull()?.let { unread = it } }
        scope.work({ busy = it }, { error = it }) {
            when (tab) {
                0 -> discover = Api.discover("all").also { Seen.keepAll(it.popular + it.verifiedNew) }
                // Each tab asks for everything at once, so it fills as fast as the slowest call, not their sum.
                1 -> kotlinx.coroutines.coroutineScope {
                    val f = async { Api.following().first }
                    val ppl = async { runCatching { Api.myPeople().following }.getOrNull() }
                    val news = async { Api.feed().first }
                    following = f.await(); people = ppl.await() ?: people; feed = Seen.keepAll(news.await())
                }
                else -> kotlinx.coroutines.coroutineScope {
                    owned = Api.following().second
                    val lists = owned.map { c -> async { runCatching { Api.publications(c.id) }.getOrNull() } }.map { it.await() }
                    mine = Seen.keepAll(lists.flatMap { it?.first.orEmpty() }.sortedByDescending { it.publishedAt.orEmpty() })
                    drafts = Seen.keepAll(lists.flatMap { it?.second.orEmpty() })
                }
            }
        }
    }
    // Follow from a card: the same steps as the community page's Follow button.
    fun follow(c: Community) {
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        scope.work({}, { error = it }) {
            PushTokens.subscribe(Api.follow(c.id), true); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW)
            discover = discover?.let { d -> d.copy(communities = d.communities.map { if (it.id == c.id) it.copy(following = true, followers = it.followers + 1) else it }) }
        }
    }
    fun followPerson(x: Person) {
        scope.work({}, { error = it }) {
            val now = Api.followPerson(x.username)
            discover = discover?.let { d -> d.copy(people = d.people.map { if (it.username == x.username) now else it }) }
        }
    }
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(pulled && busy, { pulled = true; refresh++ }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp + LocalDockSpace.current)) {
            item {
                // The shared place bar: Search and Profile at the same spot as on dore and My Space. The inbox lives in
                // the profile now; a dot on the picture says it has news.
                app.smartconvo.ui.PlaceTopBar(edge = 20.dp, searchScope = "community", profileDot = unread > 0, start = { app.smartconvo.ui.PlaceTitle("Community") })
                KitTabs(listOf("Discover", "Following", "Yours"), tab, Modifier.padding(top = 4.dp), even = true) { tab = it }
                ConfirmEmailBanner()
            }
            when (tab) {
                0 -> {
                    val d = discover
                    if (d == null) { if (busy) item { Spinner() } }
                    else {
                        if (d.popular.isNotEmpty()) item { CoverRow("Popular uploads this week", d.popular, host) }
                        if (d.verifiedNew.isNotEmpty()) item { CoverRow("New from verified communities", d.verifiedNew, host) }
                        val byKind = d.communities.groupBy { it.kind }
                        KIND_ROWS.forEach { (k, label) ->
                            val list = byKind[k].orEmpty()
                            if (list.isNotEmpty()) item(key = "k$k") { CommunityCardRow(label, list, host, ::follow) }
                        }
                        if (d.people.isNotEmpty()) item { PeopleRow("People", d.people, host, ::followPerson) }
                        if (d.popular.isEmpty() && d.verifiedNew.isEmpty() && d.communities.isEmpty() && d.people.isEmpty() && !busy) item {
                            Status("Nothing here yet. Search for a school, a library or a society, or start your own community with the + below.")
                        }
                    }
                }
                1 -> {
                    if (busy && feed.isEmpty() && following.isEmpty() && people.isEmpty()) item { Spinner() }
                    // Plain rows, one after another (Bru: no big boxes). Communities have a square mark, people a round one.
                    if (following.isNotEmpty()) {
                        item { Overline("Communities you follow") }
                        items(following, key = { "g" + it.id }) { c ->
                            FollowedCommunityRow(c, onOpen = { host.open("community", c.id) }) {
                                scope.work({}, { error = it }) { PushTokens.subscribe(Api.unfollow(c.id), false); following = following.filter { it.id != c.id } }
                            }
                        }
                    }
                    if (people.isNotEmpty()) {
                        item { Overline("People you follow") }
                        items(people, key = { "u" + it.username }) { x ->
                            PersonRow(x, "Unfollow", primary = false, onOpen = { host.open("person", x.username) }) {
                                scope.work({}, { error = it }) { Api.unfollowPerson(x.username); people = people.filter { it.username != x.username } }
                            }
                        }
                    }
                    if (feed.isNotEmpty()) {
                        item { Overline("New uploads from who you follow") }
                        items(feed, key = { "f" + it.id }) { p -> PublicationRow(p, note = "${p.communityName} · ${ago(p.publishedAt)}") { host.open("publication", p.id) } }
                    }
                    if (!busy && feed.isEmpty() && following.isEmpty() && people.isEmpty() && error == null) item {
                        Status("Follow a community or a person to see their new uploads here. Discover shows what's popular.")
                    }
                }
                else -> {
                    item { YoursRow(owned, host) }
                    if (busy && owned.isEmpty() && mine.isEmpty()) item { Spinner() }
                    if (drafts.isNotEmpty()) {
                        item { Overline("Unfinished uploads") }
                        items(drafts, key = { "d" + it.id }) { p -> PublicationRow(p, note = "${p.communityName} · tap to finish") { host.open("publish", "${p.communityId}|draft=${p.id}") } }
                    }
                    if (mine.isNotEmpty()) {
                        item { Overline("Your uploads") }
                        items(mine, key = { "y" + it.id }) { p -> PublicationRow(p, note = "${p.communityName} · ${ago(p.publishedAt)}") { host.open("publication", p.id) } }
                    }
                    if (!busy && owned.isEmpty() && error == null) item {
                        Status("You haven't started a community yet. Start one to upload files for the people who follow you.")
                    }
                }
            }
            item { Status(error, true) }
        }
    }
}

/**
 * A community you follow, as a plain row: a square mark (people get a round one, so the two never look alike), the
 * name with its verified tick, followers and uploads, and Unfollow.
 */
@Composable
private fun FollowedCommunityRow(c: Community, onOpen: () -> Unit, onUnfollow: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).pressable(label = "Open ${c.name}", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            PageMark(c.name, 42)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Verified(c.verified)
                }
                Text(count(c.followers, "follower") + " · " + count(c.publications, "upload"), fontSize = 13.sp, color = Muted, maxLines = 1)
            }
        }
        SmallButton("Unfollow", primary = false, onClick = onUnfollow)
    }
}

/** A community's mark: its initials (up to 3, round 1) on a rounded square, so a community (a page) never looks like a person (round). */
@Composable
internal fun PageMark(name: String, size: Int) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape((size / 4).dp)
    Box(Modifier.size(size.dp).clip(shape).background(app.smartconvo.ui.Tint).border(0.5.dp, app.smartconvo.ui.Line, shape), contentAlignment = Alignment.Center) {
        val letters = initials(name)
        Text(letters, fontFamily = app.smartconvo.ui.BookSerif, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            fontSize = (size * when (letters.length) { 1 -> 0.42f; 2 -> 0.36f; else -> 0.3f }).sp, color = GoldText)
    }
}

/** Discover's rows of communities, one per kind, in this order (the cloud sends up to 12 of each). */
private val KIND_ROWS = listOf("school" to "Schools", "books" to "Books", "society" to "Societies", "coaching" to "Coaching", "other" to "More communities")

@Composable
private fun CoverRow(title: String, list: List<Publication>, host: CommunitiesHost) {
    Column {
        Overline(title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { p ->
                Column(Modifier.width(132.dp).pressable(label = "Open ${p.title}") { host.open("publication", p.id) }) {
                    Cover(p, Modifier.width(132.dp).height(186.dp))
                    Text(p.communityName, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** A side-scrolling row of community cards; [onFollow] null hides the Follow button (Following tab). */
@Composable
private fun CommunityCardRow(title: String, list: List<Community>, host: CommunitiesHost, onFollow: ((Community) -> Unit)?) {
    Column {
        Overline(title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { c ->
                RowCard(label = "Open ${c.name}", onClick = { host.open("community", c.id) }) {
                    PageMark(c.name, 48)
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
                        Verified(c.verified)
                    }
                    Text(count(c.followers, "follower"), fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.weight(1f))
                    if (onFollow != null) {
                        if (c.following) Text("Following", fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        else PillButton("Follow", modifier = Modifier.padding(top = 8.dp), visual = 32.dp) { onFollow(c) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeopleRow(title: String, list: List<Person>, host: CommunitiesHost, onFollow: ((Person) -> Unit)?) {
    Column {
        Overline(title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.username }) { x ->
                RowCard(label = "Open ${x.name}'s page", onClick = { host.open("person", x.username) }) {
                    Avatar(x.name, 48.dp) { host.open("person", x.username) }
                    Text(x.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    Text(count(x.followers, "follower"), fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.weight(1f))
                    if (onFollow != null) {
                        if (x.youFollow) Text("Following", fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        else PillButton(if (x.followsYou) "Follow back" else "Follow", modifier = Modifier.padding(top = 8.dp), visual = 32.dp) { onFollow(x) }
                    }
                }
            }
        }
    }
}

/** Yours: the Create a community tile first, then your communities. */
@Composable
private fun YoursRow(owned: List<Community>, host: CommunitiesHost) {
    Column {
        Overline("Your communities")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "new") {
                RowCard(label = "Create a community", accent = true, onClick = { host.open("create", "") }) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(app.smartconvo.ui.Tint), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.nk_plus), null, Modifier.size(22.dp), tint = GoldText)
                    }
                    Text("Create a community", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                }
            }
            items(owned, key = { it.id }) { c ->
                RowCard(label = "Open ${c.name}", onClick = { host.open("community", c.id) }) {
                    PageMark(c.name, 48)
                    Text(c.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                    Text(count(c.followers, "follower") + " · " + count(c.publications, "upload"), fontSize = 12.sp, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

/** One card in a side-scrolling row: 140 dp wide, centred content. */
@Composable
private fun RowCard(label: String, accent: Boolean = false, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val line = app.smartconvo.ui.Line
    Column(
        Modifier.width(140.dp).height(196.dp).clip(shape).background(app.smartconvo.ui.Card)
            .border(if (accent) 1.dp else 0.5.dp, if (accent) GoldText else line, shape)
            .pressable(label = label, onClick = onClick).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Kit 19: an email account can use dore at once; Community unlocks once the address is confirmed. */
@Composable
internal fun ConfirmEmailBanner() {
    if (Dore.verified.value) return
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    KitCard(Modifier.padding(top = 14.dp)) {
        Column {
            Text("Confirm your email to upload and discuss", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp)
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
    LaunchedEffect(Unit) { if (withPeople) loadHashtags() }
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
                tags.forEach { (t, _) ->  // no use counts for users: those are Console-only (Bru, 19 Dec)
                    val on = t in host.vm.keywords
                    app.smartconvo.ui.KitChip(app.smartconvo.ui.Keywords.tag(t), on) {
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
    // The community and its uploads are asked at once: one wait on a slow network, not two in a row.
    fun load() = scope.work({ busy = it }, { error = it }) {
        kotlinx.coroutines.coroutineScope {
            val list = async { Api.publications(id) }
            c = Seen.keep(Api.community(id))
            list.await().let { pubs = Seen.keepAll(it.first); drafts = Seen.keepAll(it.second) }
        }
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
                }
            }
            if (cur.description.isNotEmpty()) Text(cur.description, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 12.dp))
            Text("${count(cur.followers, "follower")} · ${count(cur.publications, "upload")}", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cur.isAdmin) {
                    PillButton("Upload", androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.nk_plus), visual = 38.dp) { host.open("publish", cur.id) }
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
        if (cur != null && pubs.isEmpty() && !busy) item { Status("No uploads yet.") }
        if (pubs.isNotEmpty()) item { Overline("Uploads") }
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

/** Start a community: just a name (no @handle), what kind it is (Discover's rows) and a line about it. */
@Composable
internal fun CreatePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var kind by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var created by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val kinds = listOf("school" to "School", "books" to "Books", "society" to "Society", "coaching" to "Coaching", "other" to "Other")
    val ok = name.trim().length >= 2 && Dore.verified.value
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        KitTop("New community", host.back) {
            PillButton("Create", enabled = ok && !busy, visual = 38.dp, busy = busy, done = created) {
                scope.work({ busy = it }, { error = it }) {
                    val c = Seen.keep(Api.create("", name.trim(), about.trim(), kinds[kind].first))
                    PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_CREATE)
                    created = "Created"; kotlinx.coroutines.delay(app.smartconvo.ui.DONE_MS)
                    host.back(); host.open("community", c.id)
                }
            }
        }
        ConfirmEmailBanner()
        Overline("Name")
        KitField(name, { name = it.take(80) }, "Greenfield School")
        Overline("Kind")
        KitChips(kinds.map { it.second }, kind) { kind = it }
        Overline("About (optional)")
        KitField(about, { about = it.take(500) }, "What readers will find here", minLines = 3)
        Status(error, true)
    }
}

