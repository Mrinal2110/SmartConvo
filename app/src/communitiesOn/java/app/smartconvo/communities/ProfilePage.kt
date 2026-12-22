package app.smartconvo.communities

import kotlinx.coroutines.async
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitChips
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable
import app.smartconvo.ui.bleed

/**
 * Kit 07: the profile. Name, @username, bio and counts; Edit profile; then one list of Inbox, Activity, Saved and
 * Settings (Instagram style); then Uploads (what you uploaded), discussions on them, and your communities. The avatar anywhere in the app opens this page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfilePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<Profile?>(null) }
    var activity by remember { mutableStateOf<Activity?>(null) }
    var draftList by remember { mutableStateOf<List<Publication>>(emptyList()) }
    val drafts = draftList.size
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var unread by remember { mutableIntStateOf(0) }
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
    LaunchedEffect(refresh) { unread = runCatching { Api.inbox().count { !it.read } }.getOrDefault(unread) }
    LaunchedEffect(refresh) {
        scope.work({}, { error = it }) {
            kotlinx.coroutines.coroutineScope {
                val act = async { runCatching { Api.activity() }.getOrNull() }
                val me = Api.myProfile(); profile = me
                val d = me.communities.take(3).map { c -> async { runCatching { Seen.keepAll(Api.publications(c.id).second) }.getOrDefault(emptyList()) } }
                activity = act.await()
                draftList = d.flatMap { it.await() }
            }
        }
    }
    val me = profile
    val name = me?.name ?: host.vm.displayName.ifEmpty { Dore.displayName.orEmpty() }
    val shelf = activity?.shelf.orEmpty()
    val talks = shelf.sumOf { it.publication.discussions }
    val lineColor = app.smartconvo.ui.Line
    var tab by remember { mutableIntStateOf(0) }
    // Morning Glacier 07: a plain page. Back and "Profile"; who you are; Edit profile; Inbox, Activity, Saved and
    // Settings; then Uploads | Discussions.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 40.dp + app.smartconvo.ui.LocalDockSpace.current)) {
        item {
            Row(
                Modifier.fillMaxWidth().bleed(22.dp).padding(horizontal = app.smartconvo.ui.BAR_INSET).padding(top = 8.dp, bottom = 8.dp)
                    .height(app.smartconvo.ui.BAR_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                app.smartconvo.ui.BackButton(host.back)
                Spacer(Modifier.width(4.dp))
                Text("Profile", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = TextHi)
                Spacer(Modifier.weight(1f))
            }
        }
        item {
            Column(Modifier.padding(top = 13.dp)) {
                photo?.let { PersonPhoto(it, name) }
                // No photo until the person adds one; it is up to them (Bru, 22 Dec).
                if (me != null) Row(Modifier.padding(bottom = 12.dp)) {
                    Text(if (photoBusy) "Changing photo" else if (photo == null) "Add photo" else "Change photo", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi,
                        modifier = Modifier.pressable(enabled = !photoBusy) {
                            pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }.padding(vertical = 14.dp))
                    if (photo != null) Text("Remove photo", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(start = 20.dp).pressable(enabled = !photoBusy) {
                        scope.work({ photoBusy = it }, { error = it }) { Api.dropPhoto(); photo = Api.photo(null) }
                    }.padding(vertical = 14.dp))
                }
                Text(name.ifEmpty { "You" }, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 30.sp, letterSpacing = (-0.6).sp, color = TextHi)
                me?.username?.let { Text("@$it", color = Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                if (!me?.bio.isNullOrEmpty()) Text(me!!.bio, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                if (!me?.place.isNullOrEmpty()) Text(me!!.place, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                // People (0.9.6): tap a count to see followers, following and friends.
                if (me != null) Row(Modifier.padding(top = 6.dp)) {
                    Row(Modifier.pressable(label = "Your followers") { host.open("people", "1") }) {
                        Text("${me.peopleFollowers}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi)
                        Text(if (me.peopleFollowers == 1) " follower" else " followers", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Muted)
                    }
                    Spacer(Modifier.width(18.dp))
                    Row(Modifier.pressable(label = "People you follow") { host.open("people", "2") }) {
                        Text("${me.peopleFollowing}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi)
                        Text(" following", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Muted)
                    }
                    Spacer(Modifier.width(18.dp))
                    Row(Modifier.pressable(label = "Friends") { host.open("people", "0") }) {
                        Text("Friends ›", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = app.smartconvo.ui.GoldText)
                    }
                }
                val today = listOfNotNull(me?.useful?.let { "Found useful $it times".takeIf { _ -> it != 1 } ?: "Found useful once" },
                    me?.postsLeft?.let { if (it == 1) "1 post left today" else "$it posts left today" })
                if (today.isNotEmpty()) Text(today.joinToString(" · "), fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
                ConfirmEmailBanner()
                Row(Modifier.fillMaxWidth().padding(top = 21.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp)).background(Card).border(1.dp, app.smartconvo.ui.Line, RoundedCornerShape(14.dp))
                            .pressable(label = "Edit profile") { editing = true },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.nk_rename), null, Modifier.size(15.dp), tint = TextHi)
                        Spacer(Modifier.width(8.dp))
                        Text("Edit profile", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextHi)
                    }
                }
                // Instagram style: the extras live in one list here (Inbox moved from Community's top bar).
                Column(Modifier.padding(bottom = 18.dp)) {
                    MenuRow(R.drawable.nk_inbox, "Inbox", if (unread > 0) "$unread new" else null) { host.open("inbox", "") }
                    MenuRow(R.drawable.nk_bell, "Activity") { host.open("activity", "") }
                    MenuRow(R.drawable.nk_save, "Saved", "your bookmarks", strong = false) { host.open("saved", "") }
                    MenuRow(R.drawable.nk_gear, "Settings") { host.openSettings() }
                }
                // Uploads | Discussions, with their counts; the chosen one underlined in the accent.
                Row(Modifier.fillMaxWidth().drawBehind { drawLine(lineColor, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }) {
                    listOf("Uploads" to shelf.size, "Discussions" to talks).forEachIndexed { i, (label, n) ->
                        val on = tab == i
                        Column(Modifier.padding(end = 24.dp).pressable { tab = i }) {
                            Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (on) GoldText else Muted)
                                Text("  $n", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (on) GoldText else Muted)
                            }
                            Box(Modifier.width(if (i == 0) 66.dp else 102.dp).height(2.dp).background(if (on) GoldText else Color.Transparent))
                        }
                    }
                }
                if (drafts > 0) Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(14.dp)).background(app.smartconvo.ui.Tint)
                        // One unfinished upload: finish it straight away. Several: their community lists them, tap one.
                        .pressable {
                            val one = draftList.singleOrNull()
                            if (one != null) host.open("publish", "${one.communityId}|draft=${one.id}")
                            else draftList.firstOrNull()?.let { host.open("community", it.communityId) }
                        }.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.nk_rename), null, Modifier.size(15.dp), tint = TextHi)
                    Text(if (drafts == 1) "  1 unfinished upload" else "  $drafts unfinished uploads", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi, modifier = Modifier.weight(1f))
                    Text("Finish", color = GoldText, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Icon(painterResource(R.drawable.nk_next), null, Modifier.padding(start = 4.dp).size(16.dp), tint = GoldText)
                }
                if (me == null && error == null) Spinner()
                Status(error, true)
                if (me != null && shelf.isEmpty()) Status("Files you upload to your communities line up here.")
            }
        }
        val rows = if (tab == 0) shelf else shelf.filter { it.publication.discussions > 0 }
        itemsIndexed(rows, key = { _, s -> s.publication.id }) { _, s ->
            val p = s.publication
            Column {
                Row(Modifier.fillMaxWidth().pressable { host.open("publication", p.id) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(p, Modifier.width(34.dp).height(44.dp), corner = 6)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (tab == 0) categoryName(p.category) else count(p.discussions, "discussion"), fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 2.dp))
                    }
                    Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
                }
                Hairline()
            }
        }
        item {
            Column(Modifier.padding(top = 18.dp)) {
                Overline("Your communities")
                me?.communities?.forEach { c -> CommunityRow(c) { host.open("community", c.id) } }
                if (me != null && me.communities.isEmpty()) Status("Start one from Community: the round + at the bottom right.")
            }
        }
    }
    if (editing) ModalBottomSheet({ editing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
        EditProfile(host, me) { editing = false; refresh++ }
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

/** Kit 14: Activity. What is happening on your shelf, replies to you, and what's new from your communities. */
@Composable
internal fun ActivityPage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var a by remember { mutableStateOf<Activity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { scope.work({}, { error = it }) { a = Api.activity().also { Seen.keepAll(it.fromCommunities + it.shelf.map { s -> s.publication }) } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { KitTop("Activity", host.back) }
        item { KitChips(listOf("On my shelf", "From my communities"), tab) { tab = it } }
        val act = a
        if (act == null) item { if (error == null) Spinner() else Status(error, true) }
        else if (tab == 0) {
            if (act.shelf.isEmpty() && act.replies.isEmpty()) item { Status("When readers discuss or react to what you uploaded, it shows here.") }
            items(act.shelf, key = { "s" + it.publication.id }) { s ->
                val p = s.publication
                ActivityCard(p, "Your ${categoryName(p.category).lowercase()}", buildList {
                    if (s.busiestDiscussions > 0) add(R.drawable.nk_chat to "${count(s.busiestDiscussions, "discussion")} on “${s.busiestLabel.orEmpty()}”")
                    if (s.busiestDoubts > 0) add(R.drawable.nk_help to "${count(s.busiestDoubts, "doubt")} there. Readers may need a note.")
                    val r = p.reactions
                    if ((r["loved"] ?: 0) > 0) add(R.drawable.nk_heart to "${r["loved"] ?: 0} loved")
                    if (p.saves > 0) add(R.drawable.nk_save to "${p.saves} saved it for offline")
                }, "Open it") { host.open("publication", p.id) }
            }
            if (act.replies.isNotEmpty()) item { Overline("Replies to you") }
            items(act.replies, key = { "r" + it.id }) { d ->
                KitCard {
                    Column(Modifier.pressable { d.publicationId?.let { host.open("publication", it) } }) {
                        Text("${d.name} replied", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(d.text, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("Open the reply ›", color = GoldText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        } else {
            if (act.fromCommunities.isEmpty()) item { Status("New uploads from the communities you follow show here.") }
            items(act.fromCommunities, key = { "c" + it.id }) { p ->
                ActivityCard(p, "${p.communityName} · ${ago(p.publishedAt)}", listOf(R.drawable.nk_bell to "New publication from a community you follow"), "Read it") { host.open("publication", p.id) }
            }
        }
    }
}

@Composable
private fun ActivityCard(p: Publication, sub: String, lines: List<Pair<Int, String>>, action: String, open: () -> Unit) {
    KitCard {
        Row(Modifier.pressable(onClick = open)) {
            Cover(p, Modifier.width(70.dp).height(100.dp), corner = 8)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(sub, fontSize = 13.sp, color = Muted)
                lines.forEach { (icon, text) ->
                    Row(Modifier.padding(top = 8.dp)) {
                        Icon(painterResource(icon), null, Modifier.size(16.dp).padding(top = 2.dp), tint = Muted)
                        Text(text, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Text("$action ›", color = GoldText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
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
            if (Saves.rows.isEmpty()) item { Status("Files you bookmark on Home or in a community show up here and in My Space.") }
            items(Saves.rows, key = { it.id }) { r ->
                app.smartconvo.ui.SavedFileRow(r.asSavedFile(), ago(java.time.Instant.ofEpochMilli(r.at).toString()), onRemove = { Saves.remove(r.id) }) { host.open("saved-file", r.id) }
            }
        }
    }
}
