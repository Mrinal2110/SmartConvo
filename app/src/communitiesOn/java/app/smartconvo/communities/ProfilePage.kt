package app.smartconvo.communities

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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.BookSerif
import app.smartconvo.ui.Card
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.Hour
import app.smartconvo.ui.KitChips
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.Scene
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/**
 * Kit 07: the profile. The panorama with Edit profile, Publish, Activity and Settings over it; the name in an
 * italic book serif, @username, bio and counts; then the Shelf (what you published), discussions on it, and
 * your communities. The avatar anywhere in the app opens this page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfilePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<Profile?>(null) }
    var activity by remember { mutableStateOf<Activity?>(null) }
    var drafts by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        scope.work({}, { error = it }) {
            val me = Api.myProfile(); profile = me
            activity = runCatching { Api.activity() }.getOrNull()
            drafts = me.communities.take(3).sumOf { c -> runCatching { Api.publications(c.id).second.size }.getOrDefault(0) }
        }
    }
    val me = profile
    val name = me?.name ?: host.vm.displayName.ifEmpty { Dore.displayName.orEmpty() }
    val shelf = activity?.shelf.orEmpty()
    val talks = shelf.sumOf { it.publication.discussions }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                Scene(Hour.now(), Modifier.fillMaxSize())
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    KitIconButton(R.drawable.nk_back, "Back", tint = Color.White, onClick = host.back)
                    Text("Edit profile", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.pressable { editing = true }.padding(8.dp))
                    Text("+ Publish", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.pressable { host.open("publish", "") }.padding(8.dp))
                    Spacer(Modifier.weight(1f))
                    RoundOverArt(R.drawable.nk_bell, "Activity") { host.open("activity", "") }
                    Spacer(Modifier.width(8.dp))
                    RoundOverArt(R.drawable.nk_gear, "Settings") { host.openSettings() }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            name.ifEmpty { "You" }, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            style = TextStyle(fontFamily = BookSerif, fontStyle = FontStyle.Italic, fontSize = 40.sp, lineHeight = 44.sp),
                        )
                        val ring = GoldText
                        Box(
                            Modifier.size(64.dp).drawBehind {
                                drawCircle(ring, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
                            }.padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) { Text(name.take(1).uppercase().ifEmpty { "D" }, color = TextHi, style = TextStyle(fontFamily = BookSerif, fontStyle = FontStyle.Italic, fontSize = 28.sp)) }
                    }
                    me?.username?.let { Text("@$it", color = GoldText, fontSize = 15.sp) }
                    if (!me?.bio.isNullOrEmpty()) Text(me!!.bio, fontFamily = BookSerif, fontSize = 17.sp, color = TextHi, modifier = Modifier.padding(top = 6.dp))
                    if (me != null) Text("${count(me.followers, "follower")}  ·  ${me.following} following", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextHi, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 22.dp)) {
                ConfirmEmailBanner()
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.Bottom) {
                    Text("Shelf", style = TextStyle(fontFamily = BookSerif, fontSize = 32.sp))
                    Text(" %02d".format(shelf.size), color = GoldText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    Text("Discussions ", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                    Text("%02d".format(talks), color = GoldText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp).pressable { host.open("activity", "") })
                }
                Hairline(Modifier.padding(top = 10.dp))
                if (drafts > 0) {
                    Row(Modifier.fillMaxWidth().pressable { me?.communities?.firstOrNull()?.let { host.open("community", it.id) } }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.nk_rename), null, Modifier.size(18.dp), tint = Muted)
                        Text(if (drafts == 1) "  1 unfinished publication" else "  $drafts unfinished publications", fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text("Continue", color = GoldText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Hairline()
                }
                if (me == null && error == null) Spinner()
                Status(error, true)
                if (me != null && shelf.isEmpty()) Status("Publications you put out in your communities line up here.")
            }
        }
        itemsIndexed(shelf, key = { _, s -> s.publication.id }) { i, s ->
            val p = s.publication
            Column(Modifier.padding(horizontal = 22.dp)) {
                Row(Modifier.fillMaxWidth().pressable { host.open("publication", p.id) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(p, Modifier.width(76.dp).height(100.dp), corner = 8)
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text("%02d   /   %s".format(i + 1, categoryName(p.category).uppercase()), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldText, letterSpacing = 1.sp)
                        Text(p.title, style = TextStyle(fontFamily = BookSerif, fontSize = 22.sp, lineHeight = 27.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    Icon(painterResource(R.drawable.nk_back), null, Modifier.size(18.dp).graphicsLayer { rotationZ = 180f }, tint = Muted)
                }
                Hairline()
            }
        }
        item {
            Column(Modifier.padding(horizontal = 22.dp)) {
                Overline("Your communities")
                me?.communities?.forEach { c -> CommunityRow(c) { host.open("community", c.id) } }
                QuietButton("Start a community", Modifier.padding(top = 8.dp), icon = R.drawable.nk_plus) { host.open("create", "") }
            }
        }
    }
    if (editing) ModalBottomSheet({ editing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
        EditProfile(host, me) { editing = false; refresh++ }
    }
}

@Composable
private fun RoundOverArt(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).border(0.5.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .pressable(label = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, Modifier.size(21.dp), tint = Color.White) }
}

/** Name, @username (checked as you type) and bio. */
@Composable
private fun EditProfile(host: CommunitiesHost, me: Profile?, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(me?.name ?: host.vm.displayName) }
    var username by remember { mutableStateOf(me?.username.orEmpty()) }
    var bio by remember { mutableStateOf(me?.bio.orEmpty()) }
    var check by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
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
        Status(error, true)
        PillButton(if (busy) "Saving" else "Save", modifier = Modifier.fillMaxWidth().padding(top = 14.dp), enabled = !busy && name.isNotBlank() && username.length >= 3 && check?.first != false) {
            scope.work({ busy = it }, { error = it }) {
                Api.setProfile(name.trim(), username)
                Api.editBio(bio.trim())
                host.vm.updateDisplayName(name.trim())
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
            if (act.shelf.isEmpty() && act.replies.isEmpty()) item { Status("When readers discuss or react to what you published, it shows here.") }
            items(act.shelf, key = { "s" + it.publication.id }) { s ->
                val p = s.publication
                ActivityCard(p, "Your ${categoryName(p.category).lowercase()}", buildList {
                    if (s.busiestDiscussions > 0) add(R.drawable.nk_chat to "${count(s.busiestDiscussions, "discussion")} on “${s.busiestLabel.orEmpty()}”")
                    if (s.busiestDoubts > 0) add(R.drawable.nk_help to "${count(s.busiestDoubts, "doubt")} there. Readers may need a note.")
                    val r = p.reactions
                    if ((r["understood"] ?: 0) + (r["loved"] ?: 0) > 0) add(R.drawable.nk_lamp to "${r["understood"] ?: 0} understood · ${r["loved"] ?: 0} loved")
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
            if (act.fromCommunities.isEmpty()) item { Status("New publications from the communities you follow show here.") }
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

