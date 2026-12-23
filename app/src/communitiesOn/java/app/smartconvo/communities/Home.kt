package app.smartconvo.communities

import android.Manifest
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.KitTabs
import app.smartconvo.ui.LocalDockSpace
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/** A full-width line of the page; only the communities on Discover stand in two columns. */
private fun LazyStaggeredGridScope.line(key: Any? = null, content: @Composable () -> Unit) = item(key = key, span = StaggeredGridItemSpan.FullLine) { content() }

/**
 * Community (design of 22 Dec). Discover: the newest files of verified communities, then every community with its photo
 * in two columns, then people. Following: the people and the communities you follow (their posts come on Home). Yours:
 * the communities you made, New post and New community. The title and the tabs scroll with the page as one piece.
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
    val context = androidx.compose.ui.platform.LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var discover by remember { mutableStateOf<Discover?>(null) }
    // What dore put here is for everybody, also for someone the rest of Community is closed to.
    var fresh by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var older by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Publication?>(null) }
    val closed = app.smartconvo.ui.PlanGate.communityLocked
    var following by remember { mutableStateOf<List<Community>?>(null) }
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var owned by remember { mutableStateOf<List<Community>?>(null) }
    var drafts by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var made by remember { mutableStateOf<Pair<Int, Int>?>(null) } // communities made, and the most allowed
    var unread by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { Links.prune(host.vm.documents.map { it.docId }.toSet()); loadHashtags() }
    LaunchedEffect(tab, refresh) {
        error = null
        // The unread count on its own, so the spinner doesn't wait for the whole inbox.
        launch { runCatching { Api.inbox().unread }.getOrNull()?.let { unread = it } }
        scope.work({ busy = it }, { error = it }) {
            when (tab) {
                0 -> kotlinx.coroutines.coroutineScope {
                    val ours = async { Api.fromDore() }
                    if (!closed) discover = Api.discover("all").also { Seen.keepAll(it.verifiedNew) }
                    ours.await().let { (l, next) -> fresh = Seen.keepAll(l); older = next }
                }
                // Each tab asks for everything at once, so it fills as fast as the slowest call, not their sum.
                1 -> kotlinx.coroutines.coroutineScope {
                    val f = async { Api.following().first }
                    val ppl = async { runCatching { Api.myPeople().following }.getOrNull() }
                    following = f.await(); people = ppl.await() ?: people
                }
                else -> kotlinx.coroutines.coroutineScope {
                    val mine = Api.following().second
                    owned = mine
                    launch { runCatching { Api.communityCount() }.getOrNull()?.let { made = it } }
                    drafts = Seen.keepAll(mine.map { c -> async { runCatching { Api.publications(c.id).second }.getOrNull() } }.flatMap { it.await().orEmpty() })
                }
            }
        }
    }
    // Follow, and stop following: the same steps as the community page's button.
    fun follow(c: Community) {
        val on = !c.following
        if (on && Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        scope.work({}, { error = it }) {
            if (on) { PushTokens.subscribe(Api.follow(c.id), true); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW) }
            else PushTokens.subscribe(Api.unfollow(c.id), false)
            fun turned(x: Community) = if (x.id == c.id) x.copy(following = on, followers = (x.followers + if (on) 1 else -1).coerceAtLeast(0)) else x
            discover = discover?.let { d -> d.copy(communities = d.communities.map(::turned)) }
            following = following?.map(::turned)
        }
    }
    fun followPerson(x: Person) {
        scope.work({}, { error = it }) {
            val now = if (x.youFollow) { Api.unfollowPerson(x.username); x.copy(youFollow = false) } else Api.followPerson(x.username)
            discover = discover?.let { d -> d.copy(people = d.people.map { if (it.username == x.username) now else it }) }
            people = people.map { if (it.username == x.username) now else it }
        }
    }
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(pulled && busy, { pulled = true; refresh++ }, Modifier.fillMaxSize()) {
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp + LocalDockSpace.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            line("top") {
                // A dot on the profile button says Activity has news.
                Column {
                    app.smartconvo.ui.PlaceTopBar(edge = 20.dp, searchScope = "community", profileDot = unread > 0, start = { app.smartconvo.ui.PlaceTitle("Community") })
                    if (!closed) KitTabs(listOf("Discover", "Following", "Yours"), tab, Modifier.padding(top = 4.dp)) { tab = it }
                    ConfirmEmailBanner()
                }
            }
            when (tab) {
                0 -> {
                    val d = discover
                    val news = fresh.filter { it.id !in PostActs.deleted }
                    if (news.isNotEmpty()) {
                        line { Overline("New") }
                        news.forEach { p -> line("n" + p.id) { NewRow(p) { opened = p } } }
                        older?.let { from -> line("older") {
                            Text("Show more", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.pressable(label = "Show more posts", enabled = !busy) {
                                scope.work({ busy = it }, { error = it }) { Api.fromDore(from).let { (l, next) -> fresh = (fresh + Seen.keepAll(l)).distinctBy { it.id }; older = next } }
                            }.padding(vertical = 13.dp))
                        } }
                    }
                    if (closed) {
                        if (busy && news.isEmpty()) line { Spinner() }
                        else if (!busy) line { Text("Communities are open to invited people for now.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 24.dp)) }
                    }
                    else if (d == null) { if (busy) line { Spinner() } }
                    else {
                        val files = d.verifiedNew.filter { v -> news.none { it.id == v.id } }.flatMap { p -> filesOf(p).map { p to it } }.take(6)
                        if (files.isNotEmpty()) {
                            line { Overline("Verified") }
                            files.forEach { (p, f) ->
                                line("v${p.id}|${f.index}") { FileLine(p, f, listOfNotNull(p.byline, f.pages?.let { count(it, "page") }).joinToString(" · ")) { host.open("publication", p.id) } }
                            }
                        }
                        if (d.communities.isNotEmpty()) {
                            line { Overline("Communities") }
                            items(d.communities.distinctBy { it.id }, key = { "c" + it.id }) { c -> CommunityTile(c, onOpen = { host.open("community", c.id) }) { follow(c) } }
                        }
                        if (d.people.isNotEmpty()) {
                            line { Overline("People") }
                            d.people.forEach { x -> line("p" + x.username) { PersonRow(x, followWord(x), primary = !x.youFollow, onOpen = { host.open("person", x.username) }) { followPerson(x) } } }
                        }
                        if (files.isEmpty() && news.isEmpty() && d.communities.isEmpty() && d.people.isEmpty() && !busy) line {
                            Status("Nothing here yet. Search for a school, a library or a society, or start your own community.")
                        }
                    }
                }
                1 -> {
                    val list = following
                    if (list == null) { if (busy) line { Spinner() } }
                    else {
                        line { Overline("People") }
                        if (people.isEmpty()) line { Quiet("You don't follow anyone yet.") }
                        people.forEach { x -> line("u" + x.username) { PersonRow(x, followWord(x), primary = !x.youFollow, onOpen = { host.open("person", x.username) }) { followPerson(x) } } }
                        line { Overline("Communities") }
                        if (list.isEmpty()) line { Quiet("No communities yet.") }
                        list.forEach { c -> line("g" + c.id) { FollowRow(c, onOpen = { host.open("community", c.id) }) { follow(c) } } }
                    }
                }
                else -> {
                    val mine = owned
                    if (mine == null) { if (busy) line { Spinner() } }
                    else {
                        line {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Overline("Yours", Modifier.weight(1f))
                                made?.let { Text("${it.first} of ${it.second}", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 28.dp, bottom = 8.dp)) }
                            }
                        }
                        if (mine.isEmpty()) line { Quiet("You haven't made a community yet.") }
                        mine.forEach { c -> line("y" + c.id) { FollowRow(c, onOpen = { host.open("community", c.id) }, onFollow = null) } }
                        line {
                            val full = made?.let { it.first >= it.second } == true
                            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (mine.isNotEmpty()) SheetButton("New post", primary = true, modifier = Modifier.weight(1f)) { host.open("publish", "|here") }
                                SheetButton("New community", primary = mine.isEmpty(), modifier = Modifier.weight(1f)) {
                                    if (full) android.widget.Toast.makeText(context, "You can have ${made?.second} communities for now", android.widget.Toast.LENGTH_SHORT).show()
                                    else host.open("create", "")
                                }
                            }
                        }
                        if (drafts.isNotEmpty()) {
                            line { Overline("Not finished") }
                            drafts.forEach { p -> line("d" + p.id) { PublicationRow(p, note = "${p.byline} · tap to finish") { host.open("publish", "${p.communityId}|draft=${p.id}") } } }
                        }
                    }
                }
            }
            line("error") { Status(error, true) }
        }
    }
    opened?.let { p -> app.smartconvo.ui.Cover {
        if (p.kind == "text") ArticleView(p, over = true, open = { a, b -> host.open(a, b) }) { opened = null }
        else OpenPost(host, p, p.mainFile, open = { a, b -> host.open(a, b) }) { opened = null }
    } }
}

/** A post in Discover: its small picture, what it says, and whose it is. */
@Composable
private fun NewRow(p: Publication, onOpen: () -> Unit) {
    val f = filesOf(p).let { l -> l.firstOrNull { it.index == p.mainFile } ?: l.first() }
    Row(Modifier.fillMaxWidth().pressable(label = "Open ${p.title}", onClick = onOpen).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniPicture(p, f, 44.dp, 58.dp)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(if (p.kind == "text") p.title else p.description.ifBlank { p.title }, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.byline, fontSize = 13.sp, color = Muted, maxLines = 1)
                Verified(p.verified)
                Text(" · " + (if (p.kind == "text") "${minutesOf(p)} min read" else extOf(p.kind, f.mime)) + " · " + ago(p.publishedAt), fontSize = 13.sp, color = Muted, maxLines = 1)
            }
        }
    }
}

private fun followWord(x: Person) = if (x.youFollow) "Following" else if (x.followsYou) "Follow back" else "Follow"

@Composable
private fun Quiet(text: String) = Text(text, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(vertical = 4.dp))

/** A community on Discover: its card, all of them one size, with Follow on it. */
@Composable
private fun CommunityTile(c: Community, onOpen: () -> Unit, onFollow: () -> Unit) {
    CommunityCard(c.card, c.name, c.verified, 148.dp, Modifier.padding(bottom = 12.dp), line = count(c.followers, "follower"), onOpen = onOpen) { paper, ink ->
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
        if (!c.isAdmin) Box(
            Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp).height(32.dp).clip(shape)
                .then(if (c.following) Modifier.border(1.5.dp, ink.copy(alpha = 0.45f), shape) else Modifier.background(ink))
                .pressable(label = (if (c.following) "Stop following " else "Follow ") + c.name, onClick = onFollow).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text(if (c.following) "Following" else "Follow", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (c.following) ink else paper) }
    }
}

/** A community in a list: its letter, name and followers, and Follow at the right unless it is yours. */
@Composable
private fun FollowRow(c: Community, onOpen: () -> Unit, onFollow: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { CommunityRow(c, onClick = onOpen) }
        if (onFollow != null) SmallButton(if (c.following) "Following" else "Follow", primary = !c.following, onClick = onFollow)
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
    val typed = app.smartconvo.ui.foundHashtags(if (withPeople) query else "")
    val tags = if (!withPeople || want.length < 2) emptyList() else (app.smartconvo.ui.Keywords.groups
        .flatMap { it.second }.filter { t -> t.replace(" ", "").contains(want) } + typed).distinct().take(12)
    Column {
        if (results.isNotEmpty()) Overline("Communities")
        results.forEach { c -> CommunityRow(c) { Seen.keep(c); host.open("community", c.id) } }
        if (people.isNotEmpty()) Overline("People")
        people.forEach { x -> PersonRow(x, if (x.youFollow) "Following" else "Follow", primary = !x.youFollow, onOpen = { host.open("person", x.username) }) { host.open("person", x.username) } }
        if (tags.isNotEmpty()) {
            Overline("Hashtags")
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach { t ->  // no use counts for users: those are Console-only (Bru, 19 Dec)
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
