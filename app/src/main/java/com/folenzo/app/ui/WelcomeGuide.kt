package com.folenzo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private class Slide(val title: String, val body: String, val icon: Int)

// Community is not named here: it stays out of sight until an admin opens it for someone.
private val SLIDES get() = listOf(
    Slide("All your files, easy to read", "PDFs, Word, sheets, slides and books open in one place. Read them, or listen while ${Brand.name} reads them aloud.", com.folenzo.app.R.drawable.nk_read),
    Slide("Your files stay on this phone", "My Space is yours alone. ${Brand.name} reads your files on the phone, with no internet needed. Nothing leaves the phone unless you choose to share it.", com.folenzo.app.R.drawable.nk_stack),
    Slide("Pick what you care about", "Choose the hashtags you like. Posts that carry them come to your Home. They are kept with your account, and only you see them.", com.folenzo.app.R.drawable.nk_hash),
)

/** One welcome slide: round icon, title, body. */
@Composable
private fun SlidePage(s: Slide, iconDp: Int = 96, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(iconDp.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Icon(painterResource(s.icon), null, Modifier.size((iconDp * 0.42f).dp), tint = TextHi)
        }
        Spacer(Modifier.height(if (iconDp >= 96) 32.dp else 16.dp))
        Text(s.title, style = if (iconDp >= 96) Type.title else Type.panel, color = TextHi, textAlign = TextAlign.Center)
        Text(s.body, fontSize = 14.ds, lineHeight = 20.ds, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * The first hashtags, once, right after a new account's details (round 4). [slides] = true (Settings > Welcome guide >
 * Show again) shows three short pages about folenzo first.
 */
@Composable
internal fun WelcomeGuide(vm: AppViewModel, slides: Boolean = true) {
    var told by remember { mutableStateOf(!slides) }
    if (told) { FirstHashtags(vm.keywords, { vm.updateKeywords(it) }) { vm.finishWelcome() }; return }
    val pager = rememberPagerState { SLIDES.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { told = true }) { Text("Skip", color = Muted) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i -> SlidePage(SLIDES[i], modifier = Modifier.fillMaxSize()) }
        Dots(SLIDES.size, pager.currentPage) { scope.launch { pager.animateScrollToPage(it) } }
        PillButton(if (pager.currentPage == SLIDES.lastIndex) "Pick hashtags" else "Next", modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), visual = 44.dp) {
            if (pager.currentPage == SLIDES.lastIndex) told = true else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}

/** Which page of several this is; a dot opens its page. */
@Composable
private fun Dots(pages: Int, now: Int, onOpen: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
    repeat(pages) { i ->
        Box(Modifier.size(24.dp, 44.dp).pressable(label = "Page ${i + 1} of $pages") { onOpen(i) }.semantics { selected = i == now }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(if (i == now) 9.dp else 6.dp).clip(CircleShape).background(if (i == now) Pill else Line))
        }
    }
}

/** How many hashtags of a category show before "Show more", and with each tap on it. */
private const val STEP = 16
private const val WAITING = "No posts yet"

/**
 * "What do you want to see?": every hashtag somebody posted with, the busiest first, and then one page for each category.
 * However many there are, that many show, and Home opens at [Keywords.LEAST] picks. When fewer than that have posts, folenzo's
 * own list fills the page. With no posts at all there is nothing to pick.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FirstHashtags(picked: List<String>, onChange: (List<String>) -> Unit, onDone: () -> Unit) {
    var find by remember { mutableStateOf("") }
    val topics = remember(Keywords.cloud, Keywords.hidden) { Keywords.groups }
    val busy = Keywords.posts
    var asked by remember { mutableStateOf(Keywords.cloud != null) }
    LaunchedEffect(Unit) { Keywords.load?.invoke(); asked = true }
    val waiting = remember(topics) { Keywords.waiting }
    val pages = remember(topics, busy) {
        val every = Keywords.busiest(topics.flatMap { it.second }.distinct())
        // A few fit on one page; the categories come once there are more to look through.
        listOf("With posts now" to every) + topics.takeIf { every.size > STEP }.orEmpty().map { (n, l) -> n to Keywords.busiest(l) }
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val more = remember { mutableStateMapOf<String, Int>() }
    val want = find.trim().lowercase().removePrefix("#").replace(" ", "")
    val cloud = foundHashtags(find)
    val none = topics.isEmpty() // nobody has posted, or no connection: Home shows whatever comes
    val ready = asked && (none || picked.size >= Keywords.LEAST)

    @Composable
    fun Chips(list: List<String>, tail: (@Composable () -> Unit)? = null) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { k ->
            val on = k in picked
            Box(
                Modifier.height(44.dp).faced(on).pressable(label = Keywords.tag(k)) {
                    if (on) onChange(picked - k) else if (picked.size >= Keywords.MAX) UndoNote.show("You can pick up to ${Keywords.MAX}") else onChange(picked + k)
                }.semantics { role = Role.Checkbox; selected = on }.padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(Keywords.tag(k), color = if (on) OnPill else TextHi, fontSize = 14.ds, fontWeight = FontWeight.Medium, maxLines = 1) }
        }
        tail?.invoke()
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Text("What do you want to see?", style = Type.title.copy(fontSize = 22.ds, lineHeight = 27.ds), color = TextHi, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 40.dp))
        Text("Pick at least ${Keywords.LEAST}. Your Home shows posts with these.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp))
        KitField(find, { find = it.take(40) }, "Find a hashtag", Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
        if (want.isNotEmpty()) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            val found = (topics.flatMap { it.second } + waiting + cloud).distinct().filter { it.replace(" ", "").contains(want) }.sortedByDescending { it.replace(" ", "").startsWith(want) }.take(24)
            if (found.isEmpty()) Text("No posts with a hashtag like that yet.", fontSize = 14.ds, color = Muted) else Chips(found)
        } else if (none) Column(Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(if (!asked) "Getting the hashtags" else if (Keywords.cloud == null) "The hashtags need a connection. You can pick them later with # at the top of Home." else "There are no posts yet, so there is nothing to pick. Hashtags show here as soon as somebody posts.", fontSize = 14.ds, lineHeight = 21.ds, color = Muted)
        } else {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
                val (name, list) = pages[i]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, fontSize = 15.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f))
                        list.count { it in picked }.let { if (it > 0) Text("$it picked", fontSize = 12.ds, color = Muted) }
                    }
                    val show = more[name] ?: STEP
                    Chips(list.take(show), tail = if (list.size <= show) null else ({
                        Box(Modifier.height(44.dp).pressable(label = "Show more") { more[name] = show + STEP }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { Text("Show more", fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi) }
                    }))
                    if (i == 0 && waiting.isNotEmpty()) {
                        Text(WAITING, fontSize = 15.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 22.dp))
                        Text("Their posts come to your Home as soon as somebody shares one.", fontSize = 13.ds, lineHeight = 18.ds, color = Muted, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                        Chips(waiting)
                    }
                }
            }
            if (pages.size > 1) Dots(pages.size, pager.currentPage) { scope.launch { pager.animateScrollToPage(it) } }
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (none) "" else if (picked.size < Keywords.LEAST) "${picked.size} of ${Keywords.LEAST}" else "${picked.size} picked", fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.widthIn(min = 80.dp).padding(end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
            PillButton(if (none || picked.size >= Keywords.LEAST) "Open Home" else if (picked.isEmpty()) "Pick at least ${Keywords.LEAST}" else "Pick ${Keywords.LEAST - picked.size} more", modifier = Modifier.weight(1f), visual = 44.dp, enabled = ready, onClick = onDone)
        }
    }
}
