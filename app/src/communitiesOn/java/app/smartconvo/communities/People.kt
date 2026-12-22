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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.KitChips
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/**
 * People (Bru, 0.9.6): Friends | Followers | Following | Communities. Friends are people who follow each other.
 * Each row opens that person's page; its button follows back, unfollows, unfriends or removes a follower.
 * Communities lists the communities you follow, with Unfollow.
 */
@Composable
internal fun PeoplePage(host: CommunitiesHost, startTab: Int) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(startTab.coerceIn(0, 3)) }
    var people by remember { mutableStateOf<People?>(null) }
    var communities by remember { mutableStateOf<List<Community>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Person>>(emptyList()) }
    LaunchedEffect(reload) {
        scope.work({}, { error = it }) {
            people = Api.myPeople()
            communities = Api.following().first
        }
    }
    fun act(block: suspend () -> Unit) = scope.work({}, { error = it }) { block(); reload++ }

    val p = people
    val labels = listOf(
        "Friends" + (p?.friends?.size?.let { " $it" } ?: ""),
        "Followers" + (p?.followers?.size?.let { " $it" } ?: ""),
        "Following" + (p?.following?.size?.let { " $it" } ?: ""),
        "Communities" + (communities?.size?.let { " $it" } ?: ""),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp + app.smartconvo.ui.LocalDockSpace.current)) {
        item { KitTop("People", host.back) }
        item {
            // Find people by @username.
            androidx.compose.material3.OutlinedTextField(
                query, { query = it; scope.work({}, { error = it }) { found = if (it.isBlank()) emptyList() else Api.searchPeople(it) } },
                Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true, placeholder = { Text("Find people by @username") },
            )
        }
        items(found, key = { "s" + it.username }) { x ->
            PersonRow(x, if (x.youFollow) "Following" else "Follow", primary = !x.youFollow, onOpen = { host.open("person", x.username) }) {
                act { if (x.youFollow) Api.unfollowPerson(x.username) else Api.followPerson(x.username); found = emptyList(); query = "" }
            }
        }
        item { KitChips(labels, tab, Modifier.padding(bottom = 8.dp)) { tab = it } }
        error?.let { e -> item { Status(e, true) } }
        if (p == null) { if (error == null) item { Spinner() }; return@LazyColumn }
        when (tab) {
            0 -> {
                if (p.friends.isEmpty()) item { Status("Friends are people you follow who follow you back.") }
                items(p.friends, key = { "f" + it.username }) { x ->
                    PersonRow(x, "Unfriend", primary = false, onOpen = { host.open("person", x.username) }) { act { Api.unfriend(x.username) } }
                }
            }
            1 -> {
                if (p.followers.isEmpty()) item { Status("No one follows you yet.") }
                items(p.followers, key = { "r" + it.username }) { x ->
                    Column {
                        PersonRow(
                            x, if (x.youFollow) "Following" else "Follow back", primary = !x.youFollow,
                            onOpen = { host.open("person", x.username) },
                        ) { act { if (x.youFollow) Api.unfollowPerson(x.username) else Api.followPerson(x.username) } }
                        Text("Remove", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 56.dp, bottom = 6.dp)
                            .pressable(label = "Remove ${x.name} from your followers") { act { Api.removeFollower(x.username) } })
                    }
                }
            }
            2 -> {
                if (p.following.isEmpty()) item { Status("Follow people to see their communities' new uploads under Community > Following and in your inbox.") }
                items(p.following, key = { "g" + it.username }) { x ->
                    PersonRow(x, "Unfollow", primary = false, onOpen = { host.open("person", x.username) }) { act { Api.unfollowPerson(x.username) } }
                }
            }
            else -> {
                val cs = communities.orEmpty()
                if (cs.isEmpty()) item { Status("You don't follow any communities yet.") }
                items(cs, key = { "c" + it.id }) { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { CommunityRow(c) { host.open("community", c.id) } }
                        SmallButton("Unfollow", primary = false) { act { Api.unfollow(c.id) } }
                    }
                }
            }
        }
    }
}

/** A person's page: name, @username, bio, counts, Follow / Unfollow / Unfriend, their communities and posts. */
@Composable
internal fun PersonPage(host: CommunitiesHost, username: String) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<PersonView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<Photo?>(null) }
    var reporting by remember { mutableStateOf(false) }
    LaunchedEffect(username) { photo = Api.photo(username) }
    LaunchedEffect(username, reload) { scope.work({}, { error = it }) { page = Api.personPage(username).also { Seen.keepAll(it.posts) } } }
    fun act(block: suspend () -> Unit) = scope.work({}, { error = it }) { block(); reload++ }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp + app.smartconvo.ui.LocalDockSpace.current)) {
        item {
            KitTop("@$username", host.back) {
                if (photo != null && page?.person?.me == false) app.smartconvo.ui.KitIconButton(app.smartconvo.R.drawable.nk_flag, "Report this photo") { reporting = true }
            }
        }
        error?.let { e -> item { Status(e, true) } }
        val v = page
        if (v == null) { if (error == null) item { Spinner() }; return@LazyColumn }
        val x = v.person
        item {
            Column(Modifier.padding(top = 8.dp, bottom = 16.dp)) {
                photo?.let { PersonPhoto(it, x.name, Modifier.padding(bottom = 14.dp)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (photo == null) { Initials(x.name, 52); Spacer(Modifier.width(14.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(x.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = TextHi)
                        Text("@${x.username}" + if (x.friend) " · Friend" else if (x.followsYou) " · Follows you" else "", fontSize = 14.sp, color = Muted)
                    }
                }
                if (x.bio.isNotBlank()) Text(x.bio, fontSize = 15.sp, color = TextHi, modifier = Modifier.padding(top = 10.dp))
                if (x.place.isNotBlank()) Text(x.place, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 10.dp)) {
                    Text("${x.followers}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextHi)
                    Text(if (x.followers == 1) " follower" else " followers", fontSize = 14.sp, color = Muted)
                    Spacer(Modifier.width(16.dp))
                    Text("${x.following}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextHi)
                    Text(" following", fontSize = 14.sp, color = Muted)
                }
                if (!x.me) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        x.friend -> {
                            SmallButton("Unfriend", primary = false) { act { Api.unfriend(x.username) } }
                            SmallButton("Unfollow", primary = false) { act { Api.unfollowPerson(x.username) } }
                        }
                        x.youFollow -> SmallButton("Following · Unfollow", primary = false) { act { Api.unfollowPerson(x.username) } }
                        else -> SmallButton(if (x.followsYou) "Follow back" else "Follow", primary = true) { act { Api.followPerson(x.username) } }
                    }
                }
            }
        }
        v.totals?.let { t -> item(key = "totals") { FileNumbers("Shared files", t) } }
        if (v.communities.isNotEmpty()) {
            item { app.smartconvo.ui.Overline("Communities") }
            items(v.communities, key = { "c" + it.id }) { c -> CommunityRow(c) { host.open("community", c.id) } }
        }
        if (v.posts.isNotEmpty()) {
            item { app.smartconvo.ui.Overline("Uploads", Modifier.padding(top = 12.dp)) }
            items(v.posts, key = { "p" + it.id }) { pub -> PublicationRow(pub) { host.open("publication", pub.id) } }
        }
    }
    if (reporting) ReportDialog("photo", username) { reporting = false }
}

@Composable
internal fun PersonRow(x: Person, action: String, primary: Boolean, onOpen: () -> Unit, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).pressable(label = "Open ${x.name}'s page", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Initials(x.name, 42)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(x.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${x.username}" + if (x.friend) " · Friend" else if (x.followsYou) " · Follows you" else "", fontSize = 13.sp, color = Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SmallButton(action, primary, onAction)
    }
}

@Composable
private fun Initials(name: String, sizeDp: Int) {
    Box(Modifier.size(sizeDp.dp).clip(CircleShape).background(Color(0xFF161616)), contentAlignment = Alignment.Center) {
        val letters = initials(name)
        Text(letters, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            fontSize = (sizeDp * when (letters.length) { 1 -> 0.42f; 2 -> 0.36f; else -> 0.3f }).sp)
    }
}

@Composable
internal fun SmallButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(32.dp).clip(CircleShape).background(if (primary) Pill else Color.Transparent)
            .border(1.dp, if (primary) Pill else Line, CircleShape).pressable(label = label, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (primary) OnPill else TextHi, maxLines = 1) }
}
