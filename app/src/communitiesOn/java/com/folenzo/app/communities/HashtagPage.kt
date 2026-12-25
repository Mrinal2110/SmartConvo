package com.folenzo.app.communities

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folenzo.app.R
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.BAR_BUTTON
import com.folenzo.app.ui.BAR_HEIGHT
import com.folenzo.app.ui.BAR_INSET
import com.folenzo.app.ui.Bar
import com.folenzo.app.ui.CircleButton
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.KitField
import com.folenzo.app.ui.KitTabs
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.Type
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.foundHashtags
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/*
 * The hashtag page (round 4, 23 Dec): opens from the # at the top of Home and from Settings. One line for each hashtag,
 * with its posts, how often their files were opened and a small graph of the last seven days. Posts are never shown here.
 */

/** A hashtag's numbers. [week]: new posts on each of the last seven days, today last. */
data class TagNumbers(val posts: Int, val week: List<Int>, val people: Int, val reach: Int)

/** The numbers of every hashtag that has posts, kept while the app runs. They change slowly, so one answer lasts ten minutes. */
internal object HashtagNumbers {
    val all = mutableStateMapOf<String, TagNumbers>()
    /** False until the server answered once: then a hashtag that isn't in [all] has no posts. */
    var known by mutableStateOf(false)
    private var at = 0L

    suspend fun refresh() {
        if (known && System.currentTimeMillis() - at < 10 * 60_000) return
        try { val got = Api.hashtagNumbers(); all.clear(); all.putAll(got); known = true; at = System.currentTimeMillis(); Keywords.posts = got.mapValues { it.value.posts } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { } // without a connection the page still works, without numbers
    }
}

/** 950, 1.2k, 1.3L: the same short numbers as under a post. */
internal fun shortCount(n: Int): String = com.folenzo.app.ui.tiny(n)

/** "1.2k posts · 1.3L reach". A small reach isn't told, and one without posts says so. */
internal fun tagLine(n: TagNumbers?): String =
    if (n == null || n.posts == 0) "No posts yet" else "${shortCount(n.posts)} ${if (n.posts == 1) "post" else "posts"}" + if (n.reach < 10) "" else " · ${shortCount(n.reach)} reach"

private const val YOURS = "Yours"

@Composable
internal fun HashtagPage(vm: AppViewModel, hash: Modifier = Modifier, onSee: ((String) -> Unit)?, onClose: () -> Unit) {
    val picked = vm.keywords
    val still = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { 2 }
    var find by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf(YOURS) }
    var open by remember { mutableStateOf<String?>(null) }
    var made by remember { mutableStateOf<List<String>>(emptyList()) }
    val numbers = HashtagNumbers.all
    LaunchedEffect(Unit) {
        launch { HashtagNumbers.refresh() }
        launch { loadHashtags() }
        launch { runCatching { Api.myHashtags() }.onFailure { if (it is CancellationException) throw it }.getOrNull()?.let { l -> made = l.map { it.first } } }
    }
    val topics = remember(Keywords.cloud, Keywords.hidden) { Keywords.groups }
    fun busiest(l: List<String>) = l.sortedByDescending { numbers[it]?.posts ?: 0 }
    // Taking a hashtag off keeps its line until another category is tapped, so a slip is easy to undo.
    var kept by remember { mutableStateOf(picked) }
    val typed = find.trim().lowercase().removePrefix("#").replace(" ", "")
    val cloud = foundHashtags(find)
    val lines = when {
        typed.isNotEmpty() -> busiest((made + topics.flatMap { it.second } + cloud).distinct().filter { it.replace(" ", "").contains(typed) }).take(60)
        topic == YOURS -> busiest((made + kept).distinct())
        else -> busiest(topics.firstOrNull { it.first == topic }?.second.orEmpty())
    }
    val list = rememberLazyListState()
    LaunchedEffect(topic) { list.scrollToItem(0) }
    fun toggle(t: String) {
        if (t in picked) vm.updateKeywords(picked - t)
        else if (picked.size >= Keywords.MAX) UndoNote.show("You can have up to ${Keywords.MAX} on your Home")
        else { vm.updateKeywords(picked + t); if (t !in kept) kept = kept + t }
    }
    Column(Modifier.fillMaxSize().background(Bar).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(horizontal = BAR_INSET), verticalAlignment = Alignment.CenterVertically) {
            Text("Hashtags", style = Type.title, modifier = Modifier.weight(1f).semantics { heading() })
            CircleButton(R.drawable.nk_hash, "Close the hashtag page", hash, onClick = onClose)
        }
        KitTabs(listOf("Browse", "Activity"), pager.currentPage, Modifier.padding(horizontal = BAR_INSET)) { i -> scope.launch { if (still) pager.scrollToPage(i) else pager.animateScrollToPage(i) } }
        Hairline()
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            if (page == 1) Column(Modifier.fillMaxSize().padding(bottom = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Coming soon", fontSize = 15.ds, fontWeight = FontWeight.Bold, color = TextHi)
                Text("See how people use and respond to each hashtag.", fontSize = 12.ds, lineHeight = 17.ds, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp).padding(horizontal = 60.dp))
            }
            else Column(Modifier.fillMaxSize().imePadding()) {
                KitField(find, { find = it.take(40) }, "Find a hashtag", Modifier.padding(horizontal = BAR_INSET).padding(top = 16.dp))
                if (typed.isEmpty()) LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = BAR_INSET), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(YOURS) + topics.map { it.first }, key = { it }) { name ->
                        val on = name == topic
                        Box(
                            Modifier.height(36.dp).faced(on).pressable(label = name) { kept = vm.keywords; open = null; topic = name }
                                .semantics { role = Role.Tab; selected = on }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center,
                        ) { Text(name, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (on) OnPill else TextHi, maxLines = 1) }
                    }
                }
                LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(start = BAR_INSET, end = 6.dp, top = 6.dp, bottom = 16.dp)) {
                    if (lines.isEmpty()) item(key = "none") {
                        Text(if (typed.isNotEmpty()) "No posts with a hashtag like that yet." else if (topics.isEmpty()) "Hashtags show here as soon as somebody posts with them." else "Nothing here yet. Pick a category and tap + beside a hashtag.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 20.dp, end = 12.dp))
                    }
                    items(lines, key = { it }) { t ->
                        TagRow(t, numbers[t], HashtagNumbers.known, t in picked, open == t, onOpen = { open = if (open == t) null else t }, onSee = onSee?.takeIf { (numbers[t]?.posts ?: 0) > 0 }, onToggle = { toggle(t) })
                    }
                }
            }
        }
        Hairline()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = BAR_INSET, vertical = 11.dp)) {
            com.folenzo.app.ui.Rolling("${picked.size} of ${Keywords.MAX} on your Home", FIGURES.copy(fontSize = 12.ds, color = Muted), Modifier.weight(1f))
            Text("Tap # to close", fontSize = 12.ds, color = Muted)
        }
    }
}

@Composable
private fun TagRow(t: String, n: TagNumbers?, known: Boolean, on: Boolean, open: Boolean, onOpen: () -> Unit, onSee: ((String) -> Unit)?, onToggle: () -> Unit) {
    val name = Keywords.tag(t)
    val edge = Line
    Column(Modifier.fillMaxWidth().drawBehind { drawRect(edge, Offset(0f, size.height - 1.dp.toPx()), Size(size.width - 12.dp.toPx(), 1.dp.toPx())) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 56.dp).pressable(label = if (open) "Close $name" else "More about $name", onClick = onOpen).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (known) com.folenzo.app.ui.Rolling(tagLine(n), FIGURES.copy(fontSize = 12.ds, lineHeight = 16.ds, color = Muted), key = "tagline:$t")
                }
                if (known) WeekGraph(n?.week ?: List(7) { 0 }, Modifier.padding(start = 12.dp))
            }
            Box(
                Modifier.size(48.dp, 56.dp).pressable(label = if (on) "Take $name off your Home" else "Add $name to your Home", onClick = onToggle)
                    .semantics { contentDescription = if (on) "Take $name off your Home" else "Add $name to your Home"; role = Role.Checkbox; selected = on },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(if (on) R.drawable.nk_check else R.drawable.nk_plus), null, Modifier.size(20.dp), tint = TextHi) }
        }
        if (open) Column(Modifier.padding(bottom = 10.dp, end = 12.dp)) {
            val week = n?.week?.sum() ?: 0
            Text(
                if (!known) "The numbers need a connection." else if (n == null || n.posts == 0) "Nobody has posted here yet."
                else "${shortCount(week)} new ${if (week == 1) "post" else "posts"} this week · ${shortCount(n.people)} ${if (n.people == 1) "person" else "people"} posting",
                fontSize = 12.ds, lineHeight = 17.ds, color = Muted,
            )
            if (onSee != null) Box(
                Modifier.padding(top = 6.dp).heightIn(min = 40.dp).faced(false).pressable(label = "See its posts on Home") { onSee(t) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text("See its posts on Home", fontSize = 13.ds, fontWeight = FontWeight.Medium, color = TextHi) }
        }
    }
}

/** New posts on each of the last seven days, today at the right. Flat and pale when there were none. */
@Composable
private fun WeekGraph(week: List<Int>, modifier: Modifier = Modifier) {
    val top = week.maxOrNull() ?: 0
    val line = if (top == 0) Line else TextHi
    val dot = if (top == 0) Muted else TextHi
    Canvas(modifier.size(64.dp, 22.dp).semantics { contentDescription = "New posts in the last seven days: ${week.joinToString(", ")}" }) {
        val u = size.width / 64f
        fun at(i: Int) = Offset((2 + i * 10) * u, (if (top == 0) 19f else 19f - week[i] * 16f / top) * u)
        val path = Path().apply { week.indices.forEach { i -> at(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(path, line, style = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (week.isNotEmpty()) drawCircle(dot, 2.4f * u, at(week.lastIndex))
    }
}

private const val ROLL_MS = 700
private const val TURNS = 2
private val RollEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Whether the hashtag page is out, and how far: Home reads [at] to step aside while it rolls in. */
internal class RollState {
    val at = Animatable(0f)
    var up by mutableStateOf(false)
        private set
    var out by mutableStateOf(false)
        private set

    fun open() { up = true; out = true }
    fun close() { out = false }

    suspend fun follow(still: Boolean) {
        if (still) at.snapTo(if (out) 1f else 0f) else at.animateTo(if (out) 1f else 0f, tween(ROLL_MS, easing = RollEase))
        if (!out) up = false
    }
}

/** The hashtag page rolls in from the left behind its #, which turns like a wheel, and rolls back out. */
@Composable
internal fun HashtagRoll(roll: RollState, vm: AppViewModel, onSee: (String) -> Unit) {
    if (!roll.up) return
    val still = LocalReduceMotion.current
    LaunchedEffect(roll.out, still) { roll.follow(still) }
    com.folenzo.app.ui.Cover {
        com.folenzo.app.ui.BackSwipe(onSwipe = { if (!still) roll.at.snapTo(1f - it * 0.4f) }, onCancel = { roll.at.animateTo(1f, tween(200)) }) { roll.close() }
        val moving = roll.at.value < 1f
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val travel = maxWidth - BAR_INSET * 2 - BAR_BUTTON
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = if (still) 0f else -size.width * (1 - roll.at.value); alpha = if (still) roll.at.value else 1f }.clickable(remember { MutableInteractionSource() }, null, enabled = false) {}) {
                HashtagPage(vm, Modifier.graphicsLayer { alpha = if (roll.at.value < 1f && !still) 0f else 1f }, onSee = { roll.close(); onSee(it) }, onClose = { roll.close() })
            }
            // The wheel touches the page's edge all the way. A tap halfway sends it straight back.
            if (moving && !still) Box(Modifier.statusBarsPadding().height(BAR_HEIGHT).padding(horizontal = BAR_INSET).zIndex(1f), contentAlignment = Alignment.Center) {
                CircleButton(R.drawable.nk_hash, if (roll.out) "Close the hashtag page" else "Open the hashtag page", Modifier.graphicsLayer {
                    translationX = travel.toPx() * roll.at.value
                    rotationZ = 360f * TURNS * roll.at.value
                }) { if (roll.out) roll.close() else roll.open() }
            }
        }
    }
}
