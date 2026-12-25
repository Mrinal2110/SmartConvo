package com.folenzo.app.communities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.folenzo.app.communities.HushText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.Card
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CircleButton
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.Headline
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.Rolling
import com.folenzo.app.ui.RowsCard
import com.folenzo.app.ui.edged
import com.folenzo.app.ui.chosenPart
import androidx.compose.ui.graphics.Color
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.launch

/** How far a page's photo and name have left: 0 at the top, 1 once they are gone and a small copy stands in the bar. */
internal class Fade(val scroll: ScrollState) {
    var high by mutableIntStateOf(0)
    var spare = 0
    val q: Float get() {
        val end = high - spare
        return if (end <= 0 || scroll.maxValue == Int.MAX_VALUE || scroll.maxValue < end) 0f else (scroll.value / end.toFloat()).coerceIn(0f, 1f)
    }
    val small: Float get() = ((q - 0.7f) / 0.3f).coerceAtLeast(0f)
    val title: Float get() = 1f - ((q - 0.35f) / 0.35f).coerceIn(0f, 1f)
}

@Composable
internal fun rememberFade(scroll: ScrollState): Fade {
    val spare = with(LocalDensity.current) { 24.dp.roundToPx() }
    return remember(scroll) { Fade(scroll) }.also { it.spare = spare }
}

/** A person's photo, or their first letters. */
@Composable
internal fun Face(name: String, picture: ImageBitmap?, size: Dp, corner: Dp, modifier: Modifier = Modifier, strong: Boolean = false) {
    Box(modifier.size(size).clip(RoundedCornerShape(corner)).background(if (strong) MarkInk else MarkPaper), contentAlignment = Alignment.Center) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(initials(name, 2), fontSize = if (size > 60.dp) 22.ds else if (size > 40.dp) 15.ds else 12.ds, fontWeight = FontWeight.Bold, color = if (strong) MarkPaper else MarkInk, maxLines = 1, softWrap = false)
    }
}

/** The photo and the name at the top of You and of anyone's page. Both fade and shrink as they scroll away. */
@Composable
internal fun PersonHead(name: String, line: String, picture: ImageBitmap?, fade: Fade, onPhoto: (() -> Unit)? = null, menu: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}, onNew: (() -> Unit)? = null, title: (@Composable (Modifier) -> Unit)? = null, under: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().onSizeChanged { fade.high = it.height }) {
        val leaving = Modifier.graphicsLayer {
            val q = fade.q
            alpha = (1f - q * 1.15f).coerceAtLeast(0f); scaleX = 1f - q * 0.35f; scaleY = scaleX; transformOrigin = TransformOrigin(0f, 1f)
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(leaving) {
                Face(name, picture, 80.dp, 14.dp, strong = true, modifier = if (onPhoto == null) Modifier.clearAndSetSemantics { contentDescription = "Photo of $name" }
                    else Modifier.clip(RoundedCornerShape(14.dp)).pressable(label = "Change your photo", onClick = onPhoto).semantics { contentDescription = "Change your photo"; role = Role.Button })
                menu()
            }
            Box(leaving.weight(1f)) {
                Column {
                    val room = if (onNew == null) 0.dp else 52.dp
                    title?.invoke(Modifier.padding(end = room)) ?: Text(name, fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 27.ds, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = room).semantics { heading() })
                    Text(line, fontSize = 12.ds, lineHeight = 17.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = room))
                    under?.invoke()
                }
                if (onNew != null) CircleButton(R.drawable.nk_plus, "New post", Modifier.align(Alignment.TopEnd), onClick = onNew)
            }
        }
    }
}

/** The small copy in the bar. A tap goes back up. */
@Composable
internal fun SmallCopy(name: String, picture: ImageBitmap?, fade: Fade, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    val up by remember(fade) { derivedStateOf { fade.small > 0.6f } }
    val shown by remember(fade) { derivedStateOf { fade.small > 0f } }
    if (!shown) return
    Row(
        modifier.height(44.dp).graphicsLayer { alpha = fade.small; translationY = (1f - fade.small) * 12.dp.toPx() }
            .then(if (up) Modifier.pressable(label = "Back to the top") { scope.launch { if (reduce) fade.scroll.scrollTo(0) else fade.scroll.animateScrollTo(0) } } else Modifier.clearAndSetSemantics {}),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Face(name, picture, 34.dp, 10.dp)
        Text(name, fontSize = 15.ds, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two choices side by side: Self view and Public view. */
@Composable
internal fun TwoWays(labels: List<String>, at: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(Card2).padding(3.dp).selectableGroup()) {
        labels.forEachIndexed { i, l ->
            val on = i == at
            Box(
                Modifier.height(38.dp).then(if (on) Modifier.chosenPart() else Modifier).pressable(label = l) { onPick(i) }.semantics { role = Role.Tab; selected = on }.padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(l, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (on) TextHi else Muted, maxLines = 1, softWrap = false) }
        }
    }
}

/** Numbers side by side with a line between them. */
@Composable
internal fun SplitNumbers(name: String, cells: List<Triple<Int, String, (() -> Unit)?>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().edged().padding(vertical = 8.dp).height(IntrinsicSize.Min)) {
        cells.forEachIndexed { i, (n, label, open) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).then(if (open != null) Modifier.pressable(label = label, onClick = open).semantics { role = Role.Button } else Modifier).padding(horizontal = 2.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Rolling(n, FIGURES.copy(fontSize = 22.ds, lineHeight = 26.ds, fontWeight = FontWeight.Bold, color = TextHi), Modifier.hush(), key = "$name:${label.removeSuffix("s")}", up = true, text = ::shortNumber)
                Text(label, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A heading inside You and people's pages, with a quiet word at its right. */
@Composable
internal fun PartHead(text: String, note: String? = null, top: Dp = 22.dp) {
    Row(Modifier.fillMaxWidth().padding(top = top, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f).semantics { heading() })
        if (note != null) Text(note, fontSize = 12.ds, color = Muted)
    }
}

/** "Code pin", "Article" or "PDF, 3 pages": what a post is. */
internal fun whatPosted(p: Publication): String {
    if (p.kind == "text") return "Article"
    if (isCodePin(p)) return "Code pin"
    val files = filesOf(p)
    if (files.size > 1) return "${files.size} files"
    val f = files.first()
    val e = extOf(p.kind, f.mime)
    return f.pages?.takeIf { f.mime?.startsWith("image/") != true }?.let { "$e, ${count(it, "page")}" } ?: e
}

internal fun openPost(host: CommunitiesHost, p: Publication) { Seen.keep(p); host.open("publication", p.id) }

/** The big black button of these pages; quiet once it is done. */
@Composable
internal fun WideButton(label: String, quiet: Boolean = false, high: Dp = 44.dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().heightIn(min = high).faced(!quiet).pressable(label = label, onClick = onClick).semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = if (quiet) TextHi else OnPill) }
}

/** What others see of a person: a line about them, three numbers, Subscribe, what they post about, and their work. */
@Composable
internal fun PersonBody(host: CommunitiesHost, v: PersonView, scroll: ScrollState, own: Boolean) {
    val x = v.person
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val on = subscribed[x.username] ?: x.youFollow
    // Counted by the cloud before this button was touched.
    val people = x.followers + (if (on == x.youFollow) 0 else if (on) 1 else -1)
    val work = v.work ?: Work(v.posts.size, 0, emptyList())
    if (x.bio.isNotBlank()) Text(x.bio, fontSize = 15.ds, lineHeight = 21.ds, color = TextHi, modifier = Modifier.padding(top = 14.dp))
    SplitNumbers("person:${x.username}", listOfNotNull(
        if (people >= PUBLIC_FROM) Triple(people, "subscribers", null) else null,
        Triple(work.posts, if (work.posts == 1) "post" else "posts", null),
        Triple(work.useful, "found useful", null),
    ), Modifier.padding(top = 14.dp, bottom = 12.dp))
    WideButton(if (on && !own) "Subscribed" else "Subscribe", quiet = on && !own) {
        if (own) com.folenzo.app.ui.UndoNote.show("This is how others see your page")
        else scope.work({}, { problem = it }) { problem = null; subscribePerson(x.username, x.name, !on) }
    }
    Status(problem, true)

    var about by remember(x.username) { mutableStateOf<String?>(null) }
    if (work.hashtags.isNotEmpty()) {
        PartHead("Posts about")
        work.hashtags.forEach { (tag, n) ->
            val picked = about == tag
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).pressable(label = if (picked) "Show everything" else "Show only this") { about = if (picked) null else tag }.semantics { role = Role.Button; selected = picked },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(Keywords.tag(tag), fontSize = 14.ds, fontWeight = if (picked) FontWeight.Bold else FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(104.dp))
                val ink = TextHi
                Canvas(Modifier.weight(1f).height(17.dp).alpha(if (picked) 1f else 0.45f)) { // one line, one post
                    val w = 2.5.dp.toPx(); val step = 7.5.dp.toPx()
                    repeat(minOf(n, (size.width / step).toInt())) { drawRoundRect(ink, Offset(it * step, 0f), Size(w, size.height), CornerRadius(w / 2)) }
                }
                Text(count(n, "post"), fontSize = 12.ds, color = Muted)
            }
            Hairline()
        }
    }

    // Everything they posted, a page at a time as the end comes near; or only what is under the picked hashtag.
    val all = remember(x.username) { mutableStateListOf<Publication>().apply { addAll(v.posts) } }
    var next by remember(x.username) { mutableStateOf<String?>("") } // "": nothing asked yet
    val under = remember(x.username) { androidx.compose.runtime.mutableStateMapOf<String, List<Publication>>() }
    var asking by remember { mutableStateOf(false) }
    val more by rememberUpdatedState(suspend {
        val before = next
        if (before != null && about == null) try {
            asking = true
            val (posts, then) = Api.postsOfPerson(x.username, before = before.ifEmpty { null })
            Seen.keepAll(posts)
            if (before.isEmpty()) all.clear()
            all.addAll(posts.filter { p -> all.none { it.id == p.id } })
            next = then
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { next = null } finally { asking = false }
    })
    LaunchedEffect(x.username) {
        more()
        snapshotFlow { scroll.maxValue - scroll.value < 900 }.collect { if (it) more() }
    }
    // The page grew: the end may still be near.
    LaunchedEffect(all.size) { if (all.isNotEmpty() && scroll.maxValue - scroll.value < 900 && !asking && next?.isNotEmpty() == true) more() }
    LaunchedEffect(about) {
        val tag = about ?: return@LaunchedEffect
        if (tag !in under) try { under[tag] = Seen.keepAll(Api.postsOfPerson(x.username, about = tag).first) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
    }
    val shown = (about?.let { t -> under[t] ?: all.filter { t in it.hashtags } } ?: all).filter { it.id !in PostActs.deleted }
    PartHead("Work", about?.let { Keywords.tag(it) } ?: count(work.posts, "post"))
    if (shown.isEmpty()) { if (asking) Spinner() else Text("No posts yet.", fontSize = 14.ds, color = Muted) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shown.chunked(2).forEach { two ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                two.forEach { p -> WorkCard(p, about, Modifier.weight(1f)) { Came.from(p, about); openPost(host, p) } }
                if (two.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
    if (v.communities.isNotEmpty()) {
        PartHead(if (v.communities.size == 1) "Runs a community" else "Runs communities")
        RowsCard(fill = Color.Transparent) { v.communities.forEachIndexed { i, c -> if (i > 0) Hairline(); CommunityRow(c, note = c.description.ifEmpty { null }) { Seen.keep(c); host.open("community", c.id) } } }
    }
}

/** One post on the shelf: what it is, its name and hashtag, and a small mark of its kind. */
@Composable
private fun WorkCard(p: Publication, about: String?, modifier: Modifier, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val code = isCodePin(p)
    Column(
        modifier.height(148.dp).clip(shape).background(if (code) Card2 else Card).border(1.dp, Line, shape)
            .pressable(label = "Open ${p.title}", onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Text(whatPosted(p), fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.title, fontFamily = Headline, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 19.ds, color = TextHi, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((about ?: p.hashtags.firstOrNull())?.let { Keywords.tag(it) }.orEmpty(), fontSize = 12.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            // How many found it useful, once somebody did.
            val n = p.useful
            if (n > 0) Row(Modifier.padding(end = 8.dp).semantics { contentDescription = "$n found it useful" }, verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.nk_bulb), null, Modifier.size(14.dp), tint = Muted)
                Rolling(n, FIGURES.copy(fontSize = 12.ds, color = Muted), Modifier.padding(start = 3.dp), key = "work:${p.id}")
            }
            KindMark(if (code) 0 else if (p.kind == "text") 1 else 2)
        }
    }
}

/** Code, lines of writing, or pages. */
@Composable
private fun KindMark(kind: Int) {
    val ink = Muted
    Canvas(Modifier.size(30.dp)) {
        val u = size.width / 30
        val pen = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val at = Path()
        when (kind) {
            0 -> { at.moveTo(9 * u, 9 * u); at.lineTo(3 * u, 15 * u); at.lineTo(9 * u, 21 * u); at.moveTo(21 * u, 9 * u); at.lineTo(27 * u, 15 * u); at.lineTo(21 * u, 21 * u); at.moveTo(17 * u, 7 * u); at.lineTo(13 * u, 23 * u) }
            1 -> listOf(27f, 27f, 27f, 17f).forEachIndexed { i, to -> at.moveTo(4 * u, (8 + 5 * i) * u); at.lineTo(to * u, (8 + 5 * i) * u) }
            else -> {
                at.moveTo(9 * u, 8 * u); at.lineTo(5 * u, 8 * u); at.lineTo(5 * u, 26 * u); at.lineTo(19 * u, 26 * u); at.lineTo(19 * u, 23 * u)
                at.moveTo(10 * u, 4 * u); at.lineTo(20 * u, 4 * u); at.lineTo(25 * u, 9 * u); at.lineTo(25 * u, 22 * u); at.lineTo(10 * u, 22 * u); at.close()
                at.moveTo(14 * u, 12 * u); at.lineTo(21 * u, 12 * u); at.moveTo(14 * u, 17 * u); at.lineTo(21 * u, 17 * u)
            }
        }
        drawPath(at, ink, style = pen)
    }
}

/** One line that leads somewhere: icon, label, a word at the right. */
@Composable
internal fun LeadRow(icon: Int, label: String, note: String? = null, last: Boolean = false, onClick: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable(label = label, onClick = onClick).semantics { role = Role.Button }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = TextHi)
            Text(label, fontSize = 14.ds, color = TextHi, modifier = Modifier.weight(1f))
            if (note != null) Text(note, fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
        }
        if (!last) Hairline()
    }
}
