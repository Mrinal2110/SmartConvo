package app.smartconvo.communities

import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.PlanGate
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/**
 * Your profile (Bru, 22 Dec): one page, no tabs. The photo or a plain block, who you are, people, then everything so far
 * as counts only, your communities, this week and what waits for an answer. The strip at the bottom holds Post files.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfilePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<Profile?>(null) }
    var draftList by remember { mutableStateOf<List<Publication>>(emptyList()) }
    val drafts = draftList.size
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var week by remember { mutableStateOf<MyWeek?>(null) }
    var posts by remember { mutableStateOf<List<Publication>>(emptyList()) }
    var unread by remember { mutableIntStateOf(0) }
    var allPosts by remember { mutableStateOf(false) }
    var hasActivity by remember { mutableStateOf(HomeCache.hasActivity) }
    var totals by remember { mutableStateOf<MyTotals?>(null) }
    var photo by remember { mutableStateOf<Photo?>(null) }
    var photoBusy by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) { photo = Api.photo(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.work({ photoBusy = it }, { error = it }) {
            error = null
            Api.putPhoto(uprightJpeg(context, uri) ?: throw ApiError(0, "That picture couldn't be used."))
            photo = Api.photo(null)
        }
    }
    LaunchedEffect(refresh) { runCatching { Api.inbox() }.onSuccess { unread = it.unread; hasActivity = it.show; HomeCache.hasActivity = it.show } }
    LaunchedEffect(refresh, host.vm.documents) {
        Dore.uid?.let { SpaceTotals.update(context, it, host.vm.documents, host.vm.originals) } // the newest My Space counts first
        runCatching { Api.myTotals() }.onSuccess { totals = it }
    }
    LaunchedEffect(refresh) {
        scope.work({}, { error = it }) {
            kotlinx.coroutines.coroutineScope {
                val me = Api.myProfile(); profile = me
                launch { runCatching { Api.myPosts() }.onSuccess { l -> posts = Seen.keepAll(l) } }
                if (me.communities.isNotEmpty()) {
                    launch { runCatching { Api.myWeek() }.onSuccess { week = it } }
                }
                val d = me.communities.take(3).map { c -> async { runCatching { Seen.keepAll(Api.publications(c.id).second) }.getOrDefault(emptyList()) } }
                draftList = d.flatMap { it.await() }
            }
        }
    }
    val me = profile
    val name = me?.name ?: host.vm.displayName.ifEmpty { Dore.displayName.orEmpty() }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val portrait = rememberPortrait(photo)
    var photoMenu by remember { mutableStateOf(false) }
    fun choosePhoto() = pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    val open = !PlanGate.communityLocked // Community is not mentioned to someone who can't open it
    val canPost = open && me?.communities?.isNotEmpty() == true
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ProfileBar(name.ifEmpty { "You" }, list, photo != null, host.back) {
                app.smartconvo.ui.CircleButton(R.drawable.nk_gear, "Settings") { host.openSettings() }
            }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 40.dp + (if (canPost) 88.dp else 0.dp) + app.smartconvo.ui.LocalDockSpace.current)) {
                item(key = "top") {
                    Column {
                        ProfileTop(name.ifEmpty { "You" }, me?.username, portrait, photo != null, list, pencil = {
                            // No photo until the person adds one; it is up to them (Bru, 22 Dec). With one: choose another, or take it away.
                            Box(
                                Modifier.size(app.smartconvo.ui.BAR_BUTTON).clip(androidx.compose.foundation.shape.CircleShape).background(if (photo == null) app.smartconvo.ui.Pill else ON_PICTURE)
                                    .pressable(label = if (photo == null) "Add photo" else "Change photo", enabled = me != null && !photoBusy) { if (photo == null) choosePhoto() else photoMenu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (photoBusy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = app.smartconvo.ui.OnPill, strokeWidth = 2.dp)
                                else Icon(painterResource(R.drawable.nk_rename), null, Modifier.size(20.dp), tint = if (photo == null) app.smartconvo.ui.OnPill else androidx.compose.ui.graphics.Color.White)
                                androidx.compose.material3.DropdownMenu(photoMenu, { photoMenu = false }, containerColor = Card, shape = RoundedCornerShape(18.dp)) {
                                    androidx.compose.material3.DropdownMenuItem({ Text("Choose photo") }, { photoMenu = false; choosePhoto() })
                                    androidx.compose.material3.DropdownMenuItem({ Text("Remove photo") }, { photoMenu = false; scope.work({ photoBusy = it }, { error = it }) { Api.dropPhoto(); photo = Api.photo(null) } })
                                }
                            }
                        })
                        ProfileLines(me?.bio.orEmpty(), me?.place.orEmpty(), me?.since)
                        if (me != null) Text("Edit profile", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 2.dp).pressable(label = "Edit profile") { editing = true }.padding(vertical = 14.dp))
                        ConfirmEmailBanner()
                        if (me == null && error == null) Spinner()
                        Status(error, true)
                        if (me != null) ThreeNumbers(listOf(
                            Triple(number(me.peopleFollowers.toLong()), if (me.peopleFollowers == 1) "follower" else "followers") { host.open("people", "1") },
                            Triple(number(me.peopleFollowing.toLong()), "people\nyou follow") { host.open("people", "2") },
                            Triple(number((totals?.communitiesFollowing ?: me.following).toLong()), "communities\nyou follow", null),
                        ), Modifier.padding(top = 8.dp))
                    }
                }
                if (me != null) {
                    item(key = "posts") {
                        Column {
                            Head("Your posts")
                            app.smartconvo.ui.QuietButton("Write an article", Modifier.fillMaxWidth()) { PlanGate.gated { host.open("article", "") } }
                        }
                    }
                    items(posts.filter { it.status != "draft" && it.id !in PostActs.deleted }.take(if (allPosts) 30 else 5), key = { "o" + it.id }) { p ->
                        PublicationRow(p, note = when (p.status) { "waiting" -> "We look at this before it goes up"; "private" -> "Only you see this"; "hidden", "removed" -> "Taken down"; else -> null }) { host.open("publication", p.id) }
                    }
                    if (!allPosts && posts.size > 5) item(key = "moreposts") {
                        Text("Show more", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.pressable(label = "Show more of your posts") { allPosts = true }.padding(vertical = 13.dp))
                    }
                }
                totals?.let { t ->
                    val all = t.space + t.community
                    item(key = "sofar") {
                        Column {
                            Head("So far")
                            Text("Only you can see these numbers.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 12.dp))
                            Grid(totalCells(all) + listOf(readingTime(all.minutes) to "to read it all", number(t.questions.toLong()) to (if (t.questions == 1) "question asked" else "questions asked"),
                                number(t.saved.toLong()) to (if (t.saved == 1) "file saved" else "files saved")))
                            Head("Where they are")
                            WhereTheyAre(t.space, t.community)
                            val kinds = kindsOf(all)
                            if (kinds.isNotEmpty()) { Head("Kinds of file"); KindBars(kinds, all.files) }
                        }
                    }
                }
                if (me != null && open) {
                    item(key = "com") { Head("Communities") }
                    if (me.communities.isEmpty()) item(key = "nocom") { Text("You don't run any communities yet.", fontSize = 14.sp, color = Muted) }
                    items(me.communities, key = { "c" + it.id }) { c -> CommunityRow(c) { host.open("community", c.id) } }
                }
                if (drafts > 0) item(key = "drafts") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(18.dp)).background(Card)
                            // One unfinished upload: finish it straight away. Several: their community lists them, tap one.
                            .pressable(label = "Finish the upload") {
                                val one = draftList.singleOrNull()
                                if (one != null) host.open("publish", "${one.communityId}|draft=${one.id}")
                                else draftList.firstOrNull()?.let { host.open("community", it.communityId) }
                            }.padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (drafts == 1) "1 unfinished upload" else "$drafts unfinished uploads", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextHi, modifier = Modifier.weight(1f))
                        Text("Finish", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi)
                    }
                }
                week?.let { w -> item(key = "week") { ThisWeek(w) { host.open("publication", it) } } }
                if (me != null) item(key = "more") {
                    Column(Modifier.padding(top = 22.dp)) {
                        if (hasActivity) MenuRow(R.drawable.nk_bell, "Activity", if (unread > 0) "$unread new" else null) { host.open("activity", "") }
                        MenuRow(R.drawable.nk_save, "Saved") { host.open("saved", "") }
                    }
                }
            }
        }
        if (canPost) (me?.postsLeft).let { left ->
            ProfileStrip(left?.let { if (it == 1) "1 post\nleft today" else "$it posts\nleft today" } ?: "Post to your\ncommunities", "Post files", Modifier.align(Alignment.BottomCenter), enabled = left != 0) { host.open("publish", "|here") }
        }
    }
    if (editing) app.smartconvo.ui.Panel({ editing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
        EditProfile(host, me) { editing = false; refresh++ }
    }
}

/** A heading on a profile: the same space above each one. */
@Composable
internal fun Head(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi, modifier = Modifier.padding(top = 28.dp, bottom = 8.dp))
}

private val TYPE_NAMES = listOf("pdf" to "PDF", "word" to "Word", "sheet" to "Sheets", "slides" to "Slides", "book" to "Books", "text" to "Text", "picture" to "Pictures", "other" to "Other")

private fun kindsOf(t: Totals): List<Pair<String, Int>> = TYPE_NAMES.mapNotNull { (k, label) -> t.types[k]?.takeIf { it > 0 }?.let { label to it } }.sortedByDescending { it.second }

private fun one(n: Long, word: String) = if (n == 1L) word else word + "s"

/** Counts only, zeros too (Bru, 22 Dec): never a file's name or anything in it. */
private fun totalCells(t: Totals): List<Pair<String, String>> = listOf(
    number(t.files.toLong()) to one(t.files.toLong(), "file"), number(t.pages.toLong()) to one(t.pages.toLong(), "page"), number(t.words) to one(t.words, "word"),
    number(t.pictures.toLong()) to one(t.pictures.toLong(), "picture"), number(t.tables.toLong()) to one(t.tables.toLong(), "table"), number(t.topics.toLong()) to one(t.topics.toLong(), "topic"),
)

/** What someone shared in communities, on their page as others see it. Never anything from their My Space. */
@Composable
internal fun SharedSoFar(t: Totals) {
    Column {
        Head("Shared so far")
        Grid(totalCells(t))
        val kinds = kindsOf(t)
        if (kinds.isNotEmpty()) { Head("Kinds of file"); KindBars(kinds, t.files) }
    }
}

private fun readingTime(minutes: Long): String = if (minutes < 90) "$minutes min" else "${number((minutes + 30) / 60)} hours"

internal fun number(n: Long): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale("en", "IN")).format(n)

/** Numbers three to a row, each over its label. */
@Composable
private fun Grid(rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        rows.chunked(3).forEach { three ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                three.forEach { (n, label) ->
                    Column(Modifier.weight(1f)) {
                        Text(n, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = TextHi)
                        Text(label, fontSize = 13.sp, lineHeight = 17.sp, color = Muted)
                    }
                }
            }
        }
    }
}

/** Your own numbers this week, and the files people found most useful. Only the owner of the profile sees it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ThisWeek(w: MyWeek, open: (String) -> Unit) {
    Column {
        Head("This week")
        Text("Only you can see this.", fontSize = 14.sp, color = Muted)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), maxItemsInEachRow = 2, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf("new followers" to w.followers, "joined your communities" to w.joined, "found useful" to w.useful, "saved" to w.saves, "doubts" to w.doubts).forEach { (label, n) ->
                Column(Modifier.weight(1f)) {
                    Text("${n.first}", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = TextHi)
                    Text(label, fontSize = 14.sp, color = TextHi)
                    Text("${n.second} last week", fontSize = 13.sp, color = Muted)
                }
            }
            Spacer(Modifier.weight(1f)) // five numbers: the last one keeps its half
        }
        if (w.top.isNotEmpty()) {
            Head("Most useful")
            w.top.forEach { (id, title, n) ->
                Row(Modifier.fillMaxWidth().pressable { open(id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 15.sp, color = TextHi, modifier = Modifier.weight(1f))
                    Text("$n", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextHi, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

/** Name, @username (checked as you type) and bio. */
@Composable
private fun EditProfile(host: CommunitiesHost, me: Profile?, done: () -> Unit) {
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
        Text("Edit profile", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Overline("Name")
        KitField(name, { name = it.take(60) }, "Your name")
        Overline("Username")
        KitField(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(30) }, "username", prefix = "@",
            trailing = { check?.let { (ok, why) -> Text(if (ok) "✓ available" else (why ?: "taken"), fontSize = 13.sp, color = if (ok) app.smartconvo.ui.Ok else app.smartconvo.ui.Danger) } })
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
                saved = "Saved"; kotlinx.coroutines.delay(app.smartconvo.ui.DONE_MS)
                done()
            }
        }
    }
}

/** One line of the profile's list: icon, label, and a note or count on the right. */
@Composable
private fun MenuRow(icon: Int, label: String, note: String? = null, strong: Boolean = true, onClick: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().pressable(label = label, onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = TextHi)
            Spacer(Modifier.width(14.dp))
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextHi, modifier = Modifier.weight(1f))
            if (note != null) Text(note, fontSize = 13.sp, fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal, color = if (strong) GoldText else Muted)
            Icon(painterResource(R.drawable.nk_next), null, Modifier.padding(start = 6.dp).size(16.dp), tint = Muted)
        }
        Hairline()
    }
}

/** Profile > Saved: the files you bookmarked, newest first (the same ones My Space lists). */
@Composable
internal fun SavedPage(host: CommunitiesHost) {
    LaunchedEffect(Unit) { Saves.refresh() }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        KitTop("Saved", host.back)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + app.smartconvo.ui.LocalDockSpace.current)) {
            if (Saves.open.isEmpty()) item { Status("Files you bookmark on Home or in a community show up here and in My Space.") }
            items(Saves.open, key = { it.id }) { r ->
                app.smartconvo.ui.SavedFileRow(r.asSavedFile(), ago(java.time.Instant.ofEpochMilli(r.at).toString()), onRemove = { Saves.remove(r.id) }) { host.open("saved-file", r.id) }
            }
        }
    }
}
