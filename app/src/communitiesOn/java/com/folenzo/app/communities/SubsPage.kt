package com.folenzo.app.communities

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folenzo.app.communities.HushText as Text
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.LocalDockSpace
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.Rolling
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable
import com.folenzo.app.ui.sayDay
import kotlinx.coroutines.launch

private val KINDS = listOf("All", "Creators", "Communities", "Yours")

private fun of(kind: Int, all: List<Sub>) = when (kind) {
    1 -> all.filter { it.community == null }
    2 -> all.filter { it.community != null }
    3 -> all.filter { it.mine }
    else -> all
}

/** "5m", "3h", then the day: short enough to stand beside a name. */
internal fun shortWhen(iso: String?, now: Long = System.currentTimeMillis()): String {
    val at = millisOf(iso) ?: return ""
    val minutes = (now - at) / 60_000
    val day = sayDay(at, now)
    return when { minutes < 1 -> "now"; minutes < 60 -> "${minutes}m"; day == "Today" -> "${minutes / 60}h"; else -> day }
}

internal fun millisOf(iso: String?): Long? = iso?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

/** Everyone and everything you subscribe to, each with its newest post, and the communities you run (Master, 24 Dec). */
@Composable
internal fun SubsPage(host: CommunitiesHost, scroll: ScrollState, end: Dp, refresh: Int = 0, onBusy: (Boolean) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    // A post from after the last look is new, for as long as this look lasts.
    val since = remember { You.subsSeen(context) }
    LaunchedEffect(refresh, again, You.subsStale) {
        error = null
        scope.work(onBusy, { error = it }) {
            You.subs = Api.mySubs().also { s -> Seen.keepAll(s.items.mapNotNull { it.last }); s.items.mapNotNull { it.community }.forEach { Seen.keep(it) } }
            You.subsStale = false
            You.sawSubs(context)
        }
    }
    val subs = You.subs
    val all = subs?.items.orEmpty().filter { it.mine || subscribed[it.id] != false }
    Column(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalHushFixed provides true) { Column(Modifier.padding(start = 14.dp, end = end - 8.dp)) {
            Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    KINDS.forEachIndexed { i, l ->
                        val on = i == kind
                        Box(
                            Modifier.height(44.dp).pressable(label = l) { kind = i; scope.launch { scroll.scrollTo(0) } }.semantics { role = Role.Tab; selected = on },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.height(36.dp).faced(on).padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                                val ink = if (on) OnPill else TextHi; val n = of(i, all).size
                                Row {
                                    Text(l, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = ink, maxLines = 1, softWrap = false)
                                    if (subs != null) Rolling(n, FIGURES.copy(fontSize = 13.ds, color = ink.copy(alpha = 0.7f)), Modifier.padding(start = 4.dp), key = "subs:$l")
                                }
                            }
                        }
                    }
                }
                Box(Modifier.height(44.dp).pressable(label = "New community") {
                    if (subs != null && subs.most > 0 && subs.made >= subs.most) UndoNote.show("You can have ${subs.most} communities for now") else host.open("create", "")
                }.semantics { role = Role.Button }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text("+ New", fontSize = 13.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1, softWrap = false)
                }
            }
        } }
        Hairline(Modifier.padding(start = 18.dp, end = end))
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 18.dp, end = end)) {
            Status(error, true)
            if (error != null) com.folenzo.app.ui.QuietButton("Try again") { again++ }
            if (subs == null) { if (error == null) Spinner() }
            else {
                val rows = of(kind, all)
                if (rows.isEmpty()) Text(
                    "Nothing here yet. Subscribe to someone from their post on Home, or find them with search.",
                    fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 18.dp),
                )
                rows.forEach { s -> SubRow(s, since) { s.last?.let { Came.from(it) }; if (s.community != null) host.open("community", s.id) else host.open("person", s.id) } }
            }
            Spacer(Modifier.height(32.dp + LocalDockSpace.current))
        }
    }
}

@Composable
private fun SubRow(s: Sub, since: Long, onOpen: () -> Unit) {
    val p = s.last
    val notice = p?.category == "notice"
    val new = !s.mine && since > 0 && (millisOf(p?.publishedAt) ?: 0) > since
    val at = shortWhen(p?.publishedAt)
    val time = listOfNotNull(if (notice) "Notice" else if (new) "New" else null, at.takeIf { it.isNotEmpty() && !(notice && !new) }).joinToString(" · ")
    Column {
        Row(
            Modifier.fillMaxWidth().pressable(label = "Open ${s.name}", onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.community != null) CommunityMark(s.community) else Face(s.name, null, 40.dp, 20.dp)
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
                Text(
                    if (s.mine) "You own this community" else listOfNotNull(if (s.community != null) "Community" else "Creator", p?.hashtags?.firstOrNull()?.let { Keywords.tag(it) }).joinToString(" · "),
                    fontSize = 12.ds, lineHeight = 17.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        Hairline()
    }
}
