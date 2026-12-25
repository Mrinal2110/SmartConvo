package com.folenzo.app.communities

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.folenzo.app.R
import com.folenzo.app.communities.HushText as Text
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.RowsCard
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.LocalDockSpace
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.pressable
import com.folenzo.app.ui.edged
import com.folenzo.app.ui.sayDay

/** "5m", "3h", then the day: short enough to stand beside a name. */
internal fun shortWhen(iso: String?, now: Long = System.currentTimeMillis()): String {
    val at = millisOf(iso) ?: return ""
    val minutes = (now - at) / 60_000
    val day = sayDay(at, now)
    return when { minutes < 1 -> "now"; minutes < 60 -> "${minutes}m"; day == "Today" -> "${minutes / 60}h"; else -> day }
}

internal fun millisOf(iso: String?): Long? = iso?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

/**
 * The Community page (Bru, 25 Dec), below You: who came, people who post about the same, what is new from who you subscribe to, and
 * the communities you run. The globe behind it shows through its frames.
 */
@Composable
internal fun CirclePage(host: CommunitiesHost, scroll: ScrollState, end: Dp, refresh: Int = 0, onBusy: (Boolean) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    // A post from after the last look is new, for as long as this look lasts.
    val since = remember { You.subsSeen(context) }
    // People stay where they are after Subscribe, until the page is read again.
    LaunchedEffect(refresh, again) {
        error = null
        scope.work(onBusy, { error = it }) { You.circle = Api.myCircle().also { c -> Seen.keepAll(c.people.map { it.post }) } }
    }
    LaunchedEffect(refresh, again, You.subsStale) {
        scope.work({}, { error = it }) {
            You.subs = Api.mySubs().also { s -> Seen.keepAll(s.items.mapNotNull { it.last }); s.items.mapNotNull { it.community }.forEach { Seen.keep(it) } }
            You.subsStale = false
            You.sawSubs(context)
        }
    }
    val photo = rememberPortrait(You.photo)
    LaunchedEffect(Unit) { if (You.photo == null) runCatching { Api.photo(null) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()?.let { You.photo = it } }
    val circle = You.circle; val subs = You.subs
    val open: (Sub) -> Unit = { s -> s.last?.let { Came.from(it) }; if (s.community != null) host.open("community", s.id) else host.open("person", s.id) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 18.dp, end = end)) {
        Status(error, true)
        if (error != null) com.folenzo.app.ui.QuietButton("Try again") { again++ }
        if (circle == null && subs == null) { if (error == null) Spinner() }
        if (circle != null) {
            PartHead("New for you", top = 14.dp)
            if (circle.news.isEmpty()) Quiet("Nobody new this week.")
            else Glass { circle.news.forEach { n -> NewsRow(n, myName(host), photo) { if (n.username != null) host.open("person", n.username) else n.communityId?.let { host.open("community", it) } } } }
            PartHead("Your kind of people")
            Quiet(if (circle.people.isEmpty()) "Post under a few hashtags. People who post in the same ones show up here." else "They post in the same hashtags as you.")
            if (circle.people.isNotEmpty()) Glass { circle.people.forEach { AlikeRow(host, it) { e -> error = e } } }
        }
        if (subs != null) {
            val others = subs.items.filter { !it.mine && subscribed[it.id] != false }
            PartHead("From who you follow")
            if (others.isEmpty()) Quiet("Subscribe to someone from their post on Home.") else Glass { others.forEach { s -> SubRow(s, since) { open(s) } } }
            val mine = subs.items.filter { it.mine && it.community != null }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your communities", fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f).semantics { heading() })
                Box(Modifier.height(44.dp).pressable(label = "New community") {
                    if (subs.most > 0 && subs.made >= subs.most) UndoNote.show("You can have ${subs.most} communities for now") else host.open("create", "")
                }.semantics { role = Role.Button }.padding(start = 14.dp), contentAlignment = Alignment.CenterEnd) {
                    Text("+ New", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, softWrap = false)
                }
            }
            if (mine.isEmpty()) Quiet("A school, a club or a building can have one. Its posts carry its name.") else Glass { mine.forEach { s -> MineRow(s.community!!) { open(s) } } }
        }
        Spacer(Modifier.height(32.dp + LocalDockSpace.current))
    }
}

@Composable
private fun Quiet(text: String) = Text(text, fontSize = 13.ds, lineHeight = 18.ds, color = Muted, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun Glass(rows: @Composable () -> Unit) = RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) { rows() }

private val DOT = 32.dp

/** Who came, drawn as a line from them to me, through the community they came by. Many are a number in a dark circle. */
@Composable
private fun NewsRow(n: News, me: String, photo: androidx.compose.ui.graphics.ImageBitmap?, onOpen: () -> Unit) {
    val one = n.count == 1
    val who = if (!one) "${shortCount(n.count)} people" else n.name ?: "Someone"
    val what = if (n.community == null) " subscribed to you" else " joined you through "
    val at = when (n.on) { "today" -> ago(n.at); "yesterday" -> "Yesterday"; else -> "This week" }
    val opens = n.username != null || n.communityId != null
    Row(
        Modifier.fillMaxWidth().then(if (opens) Modifier.pressable(label = "Open ${n.name?.takeIf { n.username != null } ?: n.community}", onClick = onOpen) else Modifier)
            .semantics(mergeDescendants = true) { if (opens) role = Role.Button }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val line = Muted.copy(alpha = 0.55f)
        Row(Modifier.width(116.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            @Composable fun Wire() = Box(Modifier.weight(1f).height(1.5.dp).background(line))
            if (one) Face(n.name ?: "?", null, DOT, 16.dp)
            else Box(Modifier.size(DOT).clip(CircleShape).background(Pill), contentAlignment = Alignment.Center) { Text(shortCount(n.count), style = FIGURES.copy(fontSize = 12.ds, fontWeight = FontWeight.Bold, color = OnPill), maxLines = 1) }
            Wire()
            if (n.community != null) { Box(Modifier.size(DOT).clip(RoundedCornerShape(8.dp)).background(MarkPaper), contentAlignment = Alignment.Center) { Text(initials(n.community, 1), fontSize = 12.ds, fontWeight = FontWeight.Bold, color = MarkInk) }; Wire() }
            Face(me, photo, DOT, 16.dp)
        }
        Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(buildAnnotatedString {
                val bold = SpanStyle(fontWeight = FontWeight.SemiBold)
                withStyle(bold) { append(who) }; append(what); n.community?.let { withStyle(bold) { append(it) } }
            }, Modifier.hush(), fontSize = 14.ds, lineHeight = 19.ds, color = TextHi)
            Text(at, fontSize = 12.ds, lineHeight = 17.ds, color = Muted)
        }
    }
}

/** Somebody who posts under the same hashtags, with their newest post there. */
@Composable
private fun AlikeRow(host: CommunitiesHost, x: Alike, onError: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    val first = rememberSubscribeAsk()
    val on = subscribed[x.username] == true
    val p = x.post
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f).pressable(label = "Open ${x.name}") { host.open("person", x.username) }.semantics(mergeDescendants = true) { role = Role.Button }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PostFace(p)
                Column(Modifier.weight(1f)) {
                    Text(x.name, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Also posts in ${x.hashtags.joinToString(", ") { Keywords.tag(it) }}", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            SmallButton(if (on) "Subscribed" else "Subscribe", primary = !on) {
                fun go() { Came.from(p, x.hashtags.firstOrNull()); scope.work({}, onError) { subscribePerson(x.username, x.name, !on) } }
                if (on) go() else first(x.name, false, ::go)
            }
        }
        Row(
            Modifier.padding(top = 10.dp).fillMaxWidth().edged().pressable(label = "Open ${p.title}") { Came.from(p, x.hashtags.firstOrNull()); openPost(host, p) }.semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(p.title, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(whatPosted(p), x.hashtags.firstOrNull { it in p.hashtags }?.let { Keywords.tag(it) }).joinToString(" · "), fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.material3.Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
        }
    }
}

@Composable
private fun MineRow(c: Community, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().pressable(label = "Open ${c.name}", onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    CommunityMark(c, 40)
    Column(Modifier.weight(1f)) {
        Text(c.name, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(count(c.followers, "subscriber"), fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, maxLines = 1)
    }
}

@Composable
private fun SubRow(s: Sub, since: Long, onOpen: () -> Unit) {
    val p = s.last
    val notice = p?.category == "notice"
    val new = !s.mine && since > 0 && (millisOf(p?.publishedAt) ?: 0) > since
    val at = shortWhen(p?.publishedAt)
    val time = listOfNotNull(if (notice) "Notice" else if (new) "New" else null, at.takeIf { it.isNotEmpty() && !(notice && !new) }).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().pressable(label = "Open ${s.name}", onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
            if (s.community != null) CommunityMark(s.community, 40) else Face(s.name, null, 40.dp, 20.dp)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.name, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).alignByBaseline())
                    Text(time, fontSize = 12.ds, lineHeight = 16.ds, fontWeight = if (new || notice) FontWeight.Medium else FontWeight.Normal, color = if (new || notice) OnPill else Muted, maxLines = 1,
                        modifier = Modifier.alignByBaseline().then(if (new || notice) Modifier.clip(CircleShape).background(Pill).padding(horizontal = 8.dp, vertical = 1.dp) else Modifier))
                }
                Text(
                    if (p == null) "No posts yet" else if (notice) p.title else "${p.title} · ${whatPosted(p).let { if (it == "Code pin" || it == "Article") it.lowercase() else it }}",
                    fontSize = 14.ds, lineHeight = 20.ds, color = if (p == null) Muted else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
    }
}
