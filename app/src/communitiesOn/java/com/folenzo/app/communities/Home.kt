package com.folenzo.app.communities

import com.folenzo.app.ui.nothingOver
import com.folenzo.app.ui.TAB_COMMUNITY
import com.folenzo.app.ui.DockFilter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.BAR_BUTTON
import com.folenzo.app.ui.BAR_HEIGHT
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.KitIconButton
import com.folenzo.app.ui.LocalDockSpace
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Motion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.PlaceTitle
import com.folenzo.app.ui.QuietButton
import com.folenzo.app.ui.Sans
import com.folenzo.app.ui.Serif
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.pressable

/** What the page leaves free at both sides. */
private val PAGE_END = 18.dp

/**
 * Community (Master, 24 Dec): You, and the Community page. Its place in the bar at the bottom changes between them (Bru, 25 Dec); a
 * swipe sideways belongs to that bar. Discover (new files, communities and people to look through) isn't shown
 * any more: people are found through posts on Home and with search. The cloud still answers /discover for older apps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityHome(host: CommunitiesHost) {
    if (!Folenzo.configured) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Community isn't connected in this build.", color = Muted, modifier = Modifier.padding(top = 24.dp))
        }
        return
    }
    val reduce = LocalReduceMotion.current
    val you = rememberScrollState()
    val subs = rememberScrollState()
    val fade = rememberFade(you)
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun endSearch() { searching = false; query = "" }
    BackHandler(searching) { endSearch() }
    // With search open, a tap on Community in the bar only closes it.
    DisposableEffect(searching) { DockFilter.closeSearch = if (searching) ({ endSearch() }) else null; onDispose { DockFilter.closeSearch = null } }
    // What lives behind the two pages. It moves only while its page is really on the screen.
    val behind = BackLook.now(); val water = remember(behind.you) { Water(behind.you) }; val globe = remember(behind.globe) { Globe(behind.globe) }
    val overYou = remember { Hush() }; val overSubs = remember { Hush() }
    fun awake(at: Int) = You.place == at && DockFilter.place == TAB_COMMUNITY && nothingOver() && !(searching && query.isNotBlank())
    LaunchedEffect(Unit) { Links.prune(host.vm.documents.map { it.docId }.toSet()); loadHashtags() }
    var refresh by remember { mutableIntStateOf(0) }
    var pulled by remember { mutableStateOf(false) }
    val busy: (Boolean) -> Unit = { if (!it) pulled = false }
    val place = You.place
    Column(Modifier.fillMaxSize().background(Bg)) {
        CommunityBar(host, fade, place == 0, searching, query, { query = it.take(60) }, { searching = true }, ::endSearch)
        Box(
            Modifier.fillMaxSize().callsBeam(if (place == 0) water.takeIf { behind.you.on && behind.you.moves && behind.youPic == null } else globe.takeIf { behind.globe.on && behind.globe.moves && behind.globePic == null }, if (place == 0) you else subs, if (place == 0) 36f else 42f) { awake(place) }.pointerInput(searching, query.isBlank()) {
                // A touch on the page puts an empty search box away.
                if (searching && query.isBlank()) awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); endSearch() }
            },
        ) {
            val back by animateFloatAsState(place.toFloat(), tween(if (reduce) 0 else 220), label = "behind")
            if (back < 1f && behind.you.on) YouBehind(behind, water, you, overYou, { awake(0) }, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - back })
            if (back > 0f && behind.globe.on) {
                val here = Modifier.fillMaxSize().graphicsLayer { alpha = back }
                behind.globePic?.let { PictureBehind(it, subs, overSubs, { awake(1) }, here) } ?: GlobeBehind(globe, subs, overSubs, { awake(1) }, here)
            }
            PullToRefreshBox(pulled, { pulled = true; refresh++ }, Modifier.fillMaxSize()) {
                val step = with(LocalDensity.current) { 36.dp.roundToPx() }
                AnimatedContent(
                    place, Modifier.fillMaxSize(), label = "place",
                    transitionSpec = {
                        val way = if (targetState > initialState) 1 else -1 // the Community page stands below You
                        if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                        else (slideInVertically(tween(220)) { step * way } + fadeIn(tween(160))) togetherWith (slideOutVertically(tween(220)) { -step * way } + fadeOut(tween(160)))
                    },
                ) { at ->
                    CompositionLocalProvider(LocalHush provides if (at == 0) overYou.takeIf { behind.you.on } else overSubs.takeIf { behind.globe.on }) {
                        if (at == 0) YouPage(host, fade, PAGE_END, refresh, busy) { awake(0) } else CirclePage(host, subs, PAGE_END, refresh, busy)
                    }
                }
            }
            // What search finds comes over the page once something is typed.
            androidx.compose.animation.AnimatedVisibility(searching && query.isNotBlank(), enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
                Column(Modifier.fillMaxSize().background(Bg).pointerInput(Unit) { awaitEachGesture { awaitFirstDown() } }.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
                    CommunitySearchResults(host, query.trim(), withPeople = true)
                    Spacer(Modifier.height(32.dp + LocalDockSpace.current))
                }
            }
        }
    }
}

/** The bar over Community: its name, search that stretches out of its icon, and settings. The small copy of You fades in over the name. */
@Composable
private fun CommunityBar(host: CommunitiesHost, fade: Fade, onYou: Boolean, open: Boolean, query: String, onQuery: (String) -> Unit, onOpen: () -> Unit, onClose: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val k by animateFloatAsState(if (open) 1f else 0f, tween(if (reduce) 0 else 280, easing = Motion.Sheet), label = "search")
    val here by animateFloatAsState(if (onYou) 1f else 0f, tween(if (reduce) 0 else 180), label = "copy")
    val focus = remember { FocusRequester() }
    val keys = LocalFocusManager.current
    LaunchedEffect(open) { if (open) runCatching { focus.requestFocus() } else keys.clearFocus() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(BAR_HEIGHT)) {
        val shown = Modifier.align(Alignment.CenterStart).padding(start = 18.dp, end = 108.dp)
        // The name of the app in the middle (Bru, 25 Dec), with the same room left and right.
        Box(Modifier.align(Alignment.Center).widthIn(max = maxWidth - 216.dp).graphicsLayer { alpha = (1f - 2f * k).coerceAtLeast(0f) * (1f - here * (1f - fade.title)) }) { com.folenzo.app.ui.BrandTitle(if (onYou) "You" else "Community") }
        if (onYou && !open) SmallCopy(myName(host), rememberPortrait(You.photo), fade, shown)
        if (k < 1f) Box(Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = (1f - 2f * k).coerceAtLeast(0f) }) { KitIconButton(R.drawable.nk_gear, "Settings") { host.openSettings() } }
        val shut = 46.dp; val whole = maxWidth - 18.dp - 8.dp
        Row(
            Modifier.align(Alignment.CenterEnd).padding(end = shut + (8.dp - shut) * k).width(BAR_BUTTON + (whole - BAR_BUTTON) * k).height(BAR_BUTTON).clip(CircleShape).background(lerp(Bg, Card2, k))
                .then(if (open) Modifier else Modifier.pressable(label = "Search", onClick = onOpen).semantics { contentDescription = "Search"; role = Role.Button }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(BAR_BUTTON), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.nk_search), null, Modifier.size(22.dp), tint = TextHi) }
            if (open) {
                BasicTextField(
                    query, onQuery, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search Community" }, singleLine = true,
                    textStyle = TextStyle(color = TextHi, fontSize = 14.ds, fontFamily = Sans), cursorBrush = SolidColor(TextHi),
                    decorationBox = { field -> Box { if (query.isEmpty()) Text("People, communities, hashtags", fontSize = 14.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis); field() } },
                )
                KitIconButton(R.drawable.nk_close, "Close search", onClick = onClose)
            }
        }
        Hairline(Modifier.align(Alignment.BottomCenter))
    }
}

/** Kit 19: an email account can use folenzo at once; Community unlocks once the address is confirmed. */
@Composable
internal fun ConfirmEmailBanner() {
    if (Folenzo.verified.value) return
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    KitCard(Modifier.padding(top = 14.dp)) {
        Column {
            Text("Confirm your email to upload and discuss", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.ds)
            Text("We sent a link to ${Folenzo.email.orEmpty()}. You can read and subscribe meanwhile.", fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton("I've confirmed") {
                    scope.work({}, { note = it }) { note = if (Folenzo.refreshVerified()) null else "Not confirmed yet. Open the link in the email first." }
                }
                QuietButton("Send again") { scope.work({}, { note = it }) { Folenzo.resendVerification(); note = "Sent. Check your inbox and spam folder." } }
            }
            Status(note)
        }
    }
}

/**
 * What Community's search finds, under its bar: communities by name, and from
 * Community's own search also people and hashtags (the # list's popular ones that match).
 */
@Composable
internal fun CommunitySearchResults(host: CommunitiesHost, query: String, withPeople: Boolean = false) {
    var results by remember { mutableStateOf<List<Community>>(emptyList()) }
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ask = rememberNoticeAsk(); val first = rememberSubscribeAsk()
    LaunchedEffect(Unit) { if (withPeople) loadHashtags() }
    LaunchedEffect(query) {
        error = null
        if (query.length < 2) { results = emptyList(); people = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        try {
            results = Api.search(query)
            people = if (withPeople) runCatching { Api.searchPeople(query.removePrefix("@")) }.getOrDefault(emptyList()) else emptyList()
        }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { results = emptyList(); error = "Community search failed. Check your connection." }
    }
    val want = query.trim().lowercase().removePrefix("#").replace(" ", "")
    val same = remember(query) { com.folenzo.app.engine.library.Hashtags.typed(query) } // "tech" is #Technology
    val typed = com.folenzo.app.ui.foundHashtags(if (withPeople) query else "")
    val tags = if (!withPeople || want.length < 2) emptyList() else (com.folenzo.app.ui.Keywords.groups
        .flatMap { it.second }.filter { t -> t == same || t.replace(" ", "").contains(want) } + typed).distinct().sortedByDescending { it == same }.take(12)
    Column {
        if (results.isNotEmpty()) com.folenzo.app.ui.Overline("Communities")
        results.forEach { c ->
            val on = subscribed[c.id] ?: c.following
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { CommunityRow(c) { Seen.keep(c); host.open("community", c.id) } }
                if (!c.isAdmin) SmallButton(if (on) "Subscribed" else "Subscribe", primary = !on) {
                    if (on) scope.work({}, { error = it }) { subscribeCommunity(c, false) }
                    else first(c.name, true) { ask(); scope.work({}, { error = it }) { subscribeCommunity(c, true) } }
                }
            }
        }
        if (people.isNotEmpty()) com.folenzo.app.ui.Overline("People")
        people.forEach { x ->
            val on = subscribed[x.username] ?: x.youFollow
            PersonRow(x, if (x.me) null else if (on) "Subscribed" else "Subscribe", primary = !on, onOpen = { host.open("person", x.username) }) {
                fun go() { scope.work({}, { error = it }) { subscribePerson(x.username, x.name, !on) } }
                if (on) go() else first(x.name, false, ::go)
            }
        }
        if (tags.isNotEmpty()) {
            com.folenzo.app.ui.Overline("Hashtags")
            tags.forEach { t ->  // no use counts for users: those are Console-only (Bru, 19 Dec)
                val on = t in host.vm.keywords
                val tag = com.folenzo.app.ui.Keywords.tag(t)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // Its posts, on Home.
                    Text(tag, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f).then(if (HomeCache.look?.hashtagFilter == false) Modifier else Modifier.pressable(label = "See posts with $tag") {
                        com.folenzo.app.ui.DockFilter.tag = t; host.vm.pendingPlace = com.folenzo.app.ui.TAB_HOME
                    }).padding(vertical = 14.dp))
                    SmallButton(if (on) "Added" else "Add", primary = !on) { follow(host.vm, t, !on) }
                }
            }
        }
        if (query.length >= 2 && results.isEmpty() && people.isEmpty() && tags.isEmpty()) Status(error ?: if (withPeople) "No communities, people or hashtags match." else "No communities match.", error != null)
    }
}
