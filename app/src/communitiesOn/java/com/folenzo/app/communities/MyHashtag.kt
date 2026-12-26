package com.folenzo.app.communities

import com.folenzo.app.ui.edged
import com.folenzo.app.ui.Rolling
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.KitChips
import com.folenzo.app.ui.KitTop
import com.folenzo.app.ui.LocalDockSpace
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.pressable

/** Your own posts under one hashtag, each with its numbers. Opened from a block on You. */
@Composable
internal fun MyHashtagPage(host: CommunitiesHost, tag: String) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) } // null: the first one; "": none
    LaunchedEffect(tag, again) { error = null; scope.work({}, { error = it }) { You.under[tag] = Api.myPostNumbers(tag).also { p -> Seen.keepAll(p.items.map { it.first }) } } }
    val page = You.under[tag]
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        item {
            KitTop(Keywords.tag(tag), host.back, subtitle = page?.let { if (it.items.isEmpty()) "Only you see these numbers" else "Your ${count(it.items.size, "post")}. Only you see these numbers" }, edge = 18.dp)
            Status(error, true)
            if (error != null) com.folenzo.app.ui.QuietButton("Try again") { again++ }
        }
        if (page == null) { if (error == null) item { Spinner() }; return@LazyColumn }
        val seen = page.updatedAt != null // before anybody's views were counted there is nothing to show for it
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp).edged().padding(horizontal = 14.dp, vertical = 12.dp)) {
                listOfNotNull(if (seen) page.seen to "seen" else null, page.opened to "opened", page.subscribers to "subscribed").forEach { (n, l) ->
                    Column(Modifier.weight(1f)) {
                        Rolling(n, FIGURES.copy(fontSize = 22.ds, lineHeight = 26.ds, fontWeight = FontWeight.Bold, color = TextHi), key = "tag:$tag:$l", up = true, text = ::shortNumber)
                        Text(l, fontSize = 12.ds, color = Muted)
                    }
                }
            }
            if (seen) Text("Updated ${agoIn(page.updatedAt)}", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            if (page.items.isEmpty()) Text("None of your posts has this hashtag now.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(vertical = 16.dp))
            if (page.items.size > 1) KitChips(listOf(if (seen) "Most seen" else "Most opened", "Most useful", "Newest"), order, Modifier.padding(top = if (seen) 0.dp else 16.dp)) { order = it; open = null }
        }
        val rows = when (order) {
            1 -> page.items.sortedByDescending { it.second.useful }
            2 -> page.items.sortedByDescending { it.first.publishedAt.orEmpty() }
            else -> page.items.sortedByDescending { if (seen) it.second.seen else it.second.opened }
        }
        val shown = open ?: rows.firstOrNull()?.first?.id
        items(rows, key = { it.first.id }) { (p, n) ->
            OnePost(p, n, seen, shown == p.id, onToggle = { open = if (shown == p.id) "" else p.id }) { openPost(host, p) }
        }
        item {
            Text(
                "Seen: people who had the post on their screen, even if they did nothing. Opened: people who went into it. Each person counts once for each post, and you are not counted. New numbers come in about once an hour, or sooner when someone marks the post useful or reposts it.",
                fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 16.dp, bottom = 32.dp + LocalDockSpace.current),
            )
        }
    }
}

@Composable
private fun OnePost(p: Publication, n: PostNumbers, seen: Boolean, open: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val ms = if (LocalReduceMotion.current) 0 else 200
    val turn by animateFloatAsState(if (open) 90f else 0f, tween(ms), label = "arrow")
    Column(Modifier.fillMaxWidth().animateContentSize(tween(ms))) {
        Column(Modifier.fillMaxWidth().pressable(label = if (open) "Close its numbers" else "Show its numbers", onClick = onToggle).semantics { role = Role.Button; stateDescription = if (open) "Open" else "Closed" }.padding(top = 16.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(p.title, fontSize = 15.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                    Text("${whatPosted(p)} · ${agoIn(p.publishedAt)}", fontSize = 12.ds, lineHeight = 16.ds, color = Muted)
                }
                Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp).rotate(turn), tint = Muted)
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                listOfNotNull(if (seen) "Seen" to n.seen else null, "Opened" to n.opened, "Useful" to n.useful, "Subscribed" to n.subscribers).forEach { (l, v) ->
                    Column(Modifier.weight(1f)) {
                        Rolling(v, FIGURES.copy(fontSize = 15.ds, lineHeight = 20.ds, fontWeight = FontWeight.Bold, color = TextHi), key = "post:${p.id}:$l", text = ::shortNumber)
                        Text(l, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1)
                    }
                }
            }
        }
        if (open) Column(Modifier.padding(top = 2.dp, bottom = 18.dp)) {
            if (seen && n.days.isNotEmpty()) {
                Text("People who saw it, day by day", fontSize = 12.ds, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                Days(n.days)
            }
            val strong = SpanStyle(fontWeight = FontWeight.SemiBold)
            Column(Modifier.padding(vertical = 14.dp)) {
                fun line(part: Int, whole: Int, rest: String) = in100(part, whole)?.let { buildAnnotatedString { withStyle(strong) { append("$it in 100") }; append(" $rest") } }
                listOfNotNull(
                    if (seen) line(n.opened, n.seen, "who saw it opened it") else null,
                    line(n.subscribers, n.opened, "who opened it subscribed to you"),
                    buildAnnotatedString {
                        withStyle(strong) { append(number(n.comments.toLong())) }; append(if (n.comments == 1) " comment, " else " comments, ")
                        withStyle(strong) { append(number(n.bookmarks.toLong())) }; append(if (n.bookmarks == 1) " bookmark" else " bookmarks")
                    },
                    if (isCodePin(p)) buildAnnotatedString { withStyle(strong) { append(number(n.used.toLong())) }; append(" used it from My Space in the last 7 days") } else null,
                ).forEach { Text(it, fontSize = 14.ds, lineHeight = 22.ds, color = TextHi) }
            }
            WideButton("Open the post", quiet = true, high = 44.dp, onClick = onOpen)
        }
        Hairline()
    }
}

/** Fourteen days, today last and black. */
@Composable
private fun Days(days: List<Int>) {
    val ink = TextHi; val quiet = Muted
    val top = maxOf(days.max(), 1)
    Canvas(Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = "People who saw it on each of the last ${days.size} days, today last: ${days.joinToString(", ")}" }) {
        val step = size.width / days.size; val w = 6.dp.toPx()
        days.forEachIndexed { i, n ->
            val h = maxOf(3.dp.toPx(), 50.dp.toPx() * n / top)
            drawRoundRect(if (i == days.lastIndex) ink else quiet, Offset(step * i + (step - w) / 2, 54.dp.toPx() - h), Size(w, h), CornerRadius(w / 2))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("${days.size} days ago", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, modifier = Modifier.weight(1f))
        Text("Today", fontSize = 12.ds, lineHeight = 16.ds, color = Muted)
    }
}
