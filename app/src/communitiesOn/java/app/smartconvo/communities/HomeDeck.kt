package app.smartconvo.communities

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Bar
import app.smartconvo.ui.BrandMark
import app.smartconvo.ui.Card
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.KeywordPicker
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.Line
import app.smartconvo.ui.LocalDockSpace
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PlaceAction
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import app.smartconvo.ui.pressable

/** One post on Home and why it is there ("Following" or "Mentions #water"). */
/** [matched]: the reader's keywords this post mentions (they light up at the sides of Home). */
private data class HomePost(val p: Publication, val reason: String, val matched: List<String> = emptyList())

/** The file type a post carries, for the type row and the tag on the card. */
private fun typeOf(p: Publication): String = when {
    p.kind == "text" -> "Text"
    p.mime == "application/pdf" -> "PDF"
    p.mime?.startsWith("image/") == true -> "Photo"
    p.mime == "text/plain" -> "Text"
    p.mime?.contains("word") == true -> "Word"
    else -> "File"
}

private fun deckSize(bytes: Long): String = if (bytes < 1_000_000) "${(bytes / 1024).coerceAtLeast(1)} KB" else "%.1f MB".format(bytes / 1_000_000.0)

/**
 * Home (the centre place): the deck of posts from the people and communities you follow, plus posts that mention
 * your keywords. Newest on top; swiping up sends a card away and the next settles in place. The top bar ("dore."
 * in the middle, # keywords on the left, chat and bell on the right) and its source and file-type rows slide away
 * while you scroll forward and come back when you scroll back.
 *
 * Tap a card to open the post; double-tap to open who posted it; tap the file to open the post too. Each card has
 * Bookmark (the server's save), Loved (a reaction on the whole post) and Ask (dore on that document).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun HomeDeck(host: CommunitiesHost, openChat: () -> Unit) {
    val vm = host.vm
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("dore_home", android.content.Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var posts by remember { mutableStateOf<List<HomePost>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var unread by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf<String?>(null) } // the feed's next page, loaded as you near the end
    var fileSheet by remember { mutableStateOf<Publication?>(null) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var type by remember { mutableStateOf("All") }
    var saved by remember { mutableStateOf(prefs.getStringSet("saved", emptySet()).orEmpty()) }
    var loved by remember { mutableStateOf(prefs.getStringSet("loved", emptySet()).orEmpty()) }
    val keywords = vm.keywords
    // The deck's feel comes from DoRe Console (admins only); the built-in look until it arrives.
    val look by androidx.compose.runtime.produceState(DeckLook()) { if (Dore.configured) value = runCatching { Api.look() }.getOrDefault(DeckLook()) }

    LaunchedEffect(refresh, keywords, look.pageSize, look.pages) {
        if (!Dore.configured) return@LaunchedEffect
        error = null
        scope.work({ busy = it }, { error = it }) {
            // A few pages at once, so Home is full when it opens.
            val pages = mutableListOf<Publication>()
            var cursor: String? = null
            for (n in 0 until look.pages) {
                val (items, next) = Api.feed(cursor, look.pageSize)
                pages += items
                cursor = next ?: break
            }
            more = cursor
            val followed = Seen.keepAll(pages.distinctBy { it.id })
            val ids = followed.map { it.id }.toSet()
            // Posts from outside what you follow come in only when they mention one of your keywords: the cloud
            // searches every post (its title, description and the document's own words). An older cloud without
            // that search falls back to matching titles among Discover's popular and verified posts.
            val searched = if (keywords.isEmpty()) emptyList() else runCatching { Api.posts(keywords) }.getOrNull()
            val byKeyword = if (searched != null) {
                searched.filter { (p, m) -> p.id !in ids && m.isNotEmpty() }.map { (p, m) -> HomePost(Seen.keep(p), "Mentions #${m.first()}", m) }
            } else {
                val disc = runCatching { Api.discover("all") }.getOrNull()
                val more = (disc?.popular.orEmpty() + disc?.verifiedNew.orEmpty()).distinctBy { it.id }.filter { it.id !in ids }
                more.mapNotNull { p -> Keywords.firstMatch(p.title + " " + p.description, keywords)?.let { HomePost(Seen.keep(p), "Mentions #$it", matchedIn(p, keywords)) } }
            }
            posts = (followed.map { HomePost(it, "Following", matchedIn(it, keywords)) } + byKeyword).sortedByDescending { it.p.publishedAt.orEmpty() }
            unread = runCatching { Api.inbox().count { !it.read } }.getOrDefault(unread)
            loaded = true
        }
    }

    val shown = posts.filter { (chosen.isEmpty() || it.p.communityId in chosen) && (type == "All" || typeOf(it.p) == type) }
    val list = rememberLazyListState()
    LaunchedEffect(chosen, type) { list.scrollToItem(0) }
    // The head moves with your finger (Bru, build 102: it used to jump away on the smallest scroll and leave the
    // top card fading in empty space). It slides up by as much as the page scrolls, down again on the way back,
    // and settles fully shown or fully hidden when the scroll stops. The status bar strip always stays.
    var headPx by remember { mutableIntStateOf(0) }
    val headDp = with(LocalDensity.current) { headPx.toDp() }
    val statusPx = WindowInsets.statusBars.getTop(LocalDensity.current)
    var headOffset by remember { mutableFloatStateOf(0f) } // 0 = shown, -(headPx - statusPx) = hidden
    val hideOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val most = (headPx - statusPx).coerceAtLeast(0).toFloat()
                headOffset = if (!look.hideHead) 0f else (headOffset + available.y).coerceIn(-most, 0f)
                return Offset.Zero
            }
        }
    }
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 8 } }
    LaunchedEffect(list.isScrollInProgress, atTop) {
        if (list.isScrollInProgress) return@LaunchedEffect
        val most = (headPx - statusPx).coerceAtLeast(0).toFloat()
        val target = if (atTop || !look.hideHead || headOffset > -most / 2) 0f else -most
        if (headOffset != target) androidx.compose.animation.core.animate(headOffset, target) { v, _ -> headOffset = v }
    }

    fun toggleSave(p: Publication) {
        val on = p.id !in saved
        saved = if (on) saved + p.id else saved - p.id
        prefs.edit().putStringSet("saved", saved).apply()
        scope.work({}, { e -> error = e; saved = if (on) saved - p.id else saved + p.id }) { Api.save(p.id, on) }
    }
    fun toggleLove(p: Publication) {
        val on = p.id !in loved
        loved = if (on) loved + p.id else loved - p.id
        prefs.edit().putStringSet("loved", loved).apply()
        // "post" is the whole post's passage, so Loved counts on the publication like any other reaction.
        scope.work({}, { e -> error = e; loved = if (on) loved - p.id else loved + p.id }) { Api.react(p.id, "post", "loved", on, "Post") }
    }

    val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    // The 3D deck (prototype): the head shows at the start and while going back, hides while going forward.
    val deckMode = look.style != "list"
    val deck = remember { DeckState() }
    // Plain list: tap = focus too (the rest fade and blur); scrolling releases it.
    var listFocus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) listFocus = null }
    // The card at the top of the plain list (lights its keywords, "03/25").
    val listTop by remember(shown) { derivedStateOf {
        val ids = list.layoutInfo.visibleItemsInfo.map { it.key }
        shown.indexOfFirst { h -> h.p.id in ids }.coerceAtLeast(0)
    } }
    LaunchedEffect(chosen, type) { deck.velocity = 0f; deck.index.snapTo(0f) }
    // The head stays until you've moved past the first card (a small scroll no longer hides it, Bru 18 Dec),
    // and slides away and back at an even pace so the deck below doesn't lurch.
    val headWant = if (!look.hideHead || deck.index.value < 1f || deck.dir < 0f) 1f else if (deck.dir > 0f) 0f else 1f
    val headShownF by androidx.compose.animation.core.animateFloatAsState(headWant, androidx.compose.animation.core.tween(260), label = "head")
    val hideable = (headPx - statusPx).coerceAtLeast(0).toFloat()
    val deckTopPx = statusPx + headShownF * hideable + with(LocalDensity.current) { look.topGapDp.dp.toPx() }
    val dockPx = with(LocalDensity.current) { (LocalDockSpace.current + 24.dp).toPx() }
    val deckCount = shown.size + if (look.showEnd && shown.isNotEmpty()) 1 else 0
    Box(Modifier.fillMaxSize()) {
        if (deckMode) {
            if (deckCount > 0) Deck3D(
                deck, deckCount, keyOf = { i -> if (i < shown.size) shown[i].p.id else "end" }, look = look,
                topPx = deckTopPx, bottomPx = dockPx, onPull = if (look.pullRefresh) ({ refresh++ }) else null,
            ) { i ->
                if (i < shown.size) {
                    val h = shown[i]
                    DeckCard(
                        h, saved = h.p.id in saved, loved = h.p.id in loved, keywords = keywords, look = look, ink = inkFor(h.p, look),
                        // Prototype: one tap focuses the card (it comes forward and stays), a second tap releases it.
                        onOpen = { if (look.tapFocus) deck.focused = if (deck.focused == h.p.id) null else h.p.id else host.open("publication", h.p.id) },
                        onSource = { host.open("community", h.p.communityId) },
                        onSave = { toggleSave(h.p) }, onLove = { toggleLove(h.p) },
                        onAsk = { host.open("publication", h.p.id) },
                        focused = deck.focused == h.p.id, onFile = { fileSheet = h.p },
                    )
                } else EndCard("You're all caught up", "Pick more keywords or follow more people to see more documents.", solid = true)
            }
            Column(Modifier.fillMaxWidth().padding(top = with(LocalDensity.current) { deckTopPx.toDp() }).padding(horizontal = 16.dp)) {
                when {
                    !Dore.configured -> EndCard("Community isn't connected", "This build has no Community server, so Home has nothing to show.")
                    !loaded && busy -> Spinner()
                    // A filter that matches nothing (prototype end card); not shown on first open.
                    loaded && shown.isEmpty() && (chosen.isNotEmpty() || type != "All") ->
                        EndCard("No posts match this filter", "Tap ✕ in the row above to clear the filters.", solid = true)
                }
                error?.let { Status(it, true) }
            }
            // Pull to refresh pill and the focus hint (prototype #ptr, #focus-hint).
            val pullGoPx = with(LocalDensity.current) { look.pullDp.dp.toPx() }
            val refreshing = busy && loaded
            if (deck.pull > 4f || refreshing) TopPill(
                when { refreshing -> "Refreshing…"; deck.pull >= pullGoPx -> "Release to refresh"; else -> "Pull to refresh" },
                spinning = refreshing, yPx = deckTopPx + deck.pull - with(LocalDensity.current) { 40.dp.toPx() },
            )
            if (deck.focused != null) TopPill("Focused · Scroll to release · Double-tap for the source", spinning = false,
                yPx = deckTopPx - with(LocalDensity.current) { 6.dp.toPx() })
            // Load the next page as the front card nears the end.
            val front = deck.index.value.roundToInt()
            LaunchedEffect(front >= shown.size - look.preload, more) {
                val cur = more
                if (front >= shown.size - look.preload && cur != null && !busy) {
                    val (items, next) = runCatching { Api.feed(cur, look.pageSize) }.getOrNull() ?: return@LaunchedEffect
                    more = next
                    val have = posts.map { it.p.id }.toSet()
                    posts = (posts + Seen.keepAll(items).filter { it.id !in have }.map { HomePost(it, "Following", matchedIn(it, keywords)) })
                        .sortedByDescending { it.p.publishedAt.orEmpty() }
                }
            }
            if (look.keywordChips) {
                val frontI = deck.index.value.roundToInt().coerceIn(0, (shown.size - 1).coerceAtLeast(0))
                val lit = shown.getOrNull(frontI)?.matched.orEmpty().map { it.lowercase() }.toSet()
                KeywordChips(keywords, lit, topPx = deckTopPx, bottomPx = dockPx, modifier = if (deck.focused != null) Modifier.zIndex(-1f).alpha(0.55f) else Modifier.zIndex(1f), look = look)
            }
        } else androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            busy && loaded, { if (look.pullRefresh) refresh++ }, Modifier.fillMaxSize(), state = pullState,
            // Pull to refresh can be switched off in the Console (App look): then the pull does nothing and shows nothing.
            indicator = { if (look.pullRefresh) androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pullState, isRefreshing = busy && loaded, modifier = Modifier.align(Alignment.TopCenter).padding(top = headDp)) },
        ) {
            LazyColumn(
                Modifier.fillMaxSize().nestedScroll(hideOnScroll),
                state = list,
                flingBehavior = if (!look.snap) androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
                    else if (look.snapMs <= 0) rememberSnapFlingBehavior(list)
                    else androidx.compose.foundation.gestures.snapping.snapFlingBehavior(
                        androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider(list),
                        androidx.compose.animation.rememberSplineBasedDecay(),
                        androidx.compose.animation.core.tween(look.snapMs),
                    ),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = headDp + 8.dp, bottom = 120.dp + LocalDockSpace.current),
                verticalArrangement = Arrangement.spacedBy(look.gapDp.dp),
            ) {
                when {
                    !Dore.configured -> item { EndCard("Community isn't connected", "This build has no Community server, so Home has nothing to show.") }
                    !loaded && busy -> item { Spinner() }
                }
                itemsIndexed(shown, key = { _, it -> it.p.id }) { i, h ->
                    DeckCard(
                        h, saved = h.p.id in saved, loved = h.p.id in loved, keywords = keywords, look = look, ink = inkFor(h.p, look),
                        onOpen = { if (look.tapFocus) listFocus = if (listFocus == h.p.id) null else h.p.id else host.open("publication", h.p.id) },
                        onSource = { host.open("community", h.p.communityId) },
                        onSave = { toggleSave(h.p) }, onLove = { toggleLove(h.p) },
                        onAsk = { host.open("publication", h.p.id) },
                        focused = listFocus == h.p.id, onFile = { fileSheet = h.p },
                        modifier = Modifier
                            .then(if (listFocus != null && listFocus != h.p.id) Modifier.blur(5.dp).alpha(0.16f) else Modifier)
                            .graphicsLayer {
                            // Swiping up sends the top card away: it shrinks and fades only once it reaches the head's
                            // bottom edge (wherever the head is now), lagging a little. Above that it would be hidden anyway.
                            val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == h.p.id }
                            if (info != null && info.size > 0) {
                                val screenTop = info.offset + headPx + 8.dp.toPx()
                                val headBottom = headPx + headOffset
                                val under = headBottom - screenTop
                                if (under > 0f) {
                                    val t = (under / info.size).coerceIn(0f, 1f)
                                    val shrink = look.shrinkPct / 100f
                                    scaleX = 1f - shrink * t; scaleY = 1f - shrink * t
                                    // Fully gone once the next card has slid all the way over it (no ghost in the gaps).
                                    alpha = if (t >= 1f) 0f else 1f - look.fadePct / 100f * t
                                    // lag 100% = pinned under the head while the next card slides over it (a stacked deck).
                                    translationY = under * (look.lagPct / 100f)
                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                                }
                            }
                        },
                    )
                    if (i == shown.lastIndex) Spacer(Modifier.height(4.dp))
                }
                if (loaded && shown.isEmpty() && (chosen.isNotEmpty() || type != "All"))
                    item { EndCard("No posts match this filter", "Tap ✕ in the row above to clear the filters.", solid = true) }
                if (shown.isNotEmpty() && look.showEnd) item { EndCard("You're all caught up", "Pick more keywords or follow more people to see more documents.") }
                error?.let { e -> item { Status(e, true) } }
            }
        }

        if (!deckMode) {
            // Load the next page as the list nears the end (same "Load ahead" setting as the deck).
            val nearEnd = listTop >= shown.size - look.preload - 3
            LaunchedEffect(nearEnd, more) {
                val cur = more
                if (nearEnd && cur != null && !busy) {
                    val (items, next) = runCatching { Api.feed(cur, look.pageSize) }.getOrNull() ?: return@LaunchedEffect
                    more = next
                    val have = posts.map { it.p.id }.toSet()
                    posts = (posts + Seen.keepAll(items).filter { it.id !in have }.map { HomePost(it, "Following", matchedIn(it, keywords)) })
                        .sortedByDescending { it.p.publishedAt.orEmpty() }
                }
            }
            // The reader's keywords at the sides, lit for the card at the top of the list (same as the deck).
            if (look.keywordChips) {
                val lit = shown.getOrNull(listTop)?.matched.orEmpty().map { it.lowercase() }.toSet()
                KeywordChips(keywords, lit, topPx = headPx + headOffset, bottomPx = dockPx,
                    modifier = if (listFocus != null) Modifier.zIndex(-1f).alpha(0.55f) else Modifier.zIndex(1f), look = look)
            }
        }

        // The head: top bar, then the source row and the file-type row.
        Box(Modifier.align(Alignment.TopCenter).zIndex(2f).graphicsLayer { translationY = if (deckMode) -(1f - headShownF) * hideable else headOffset }) {
            Column(Modifier.fillMaxWidth().onSizeChanged { headPx = it.height }.background(Bar).statusBarsPadding().padding(bottom = 8.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
                    Row(Modifier.align(Alignment.CenterStart)) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(Card).pressable(label = "Keywords") { picking = true }
                                .semantics { contentDescription = "Keywords"; role = Role.Button },
                            contentAlignment = Alignment.Center,
                        ) { Text("#", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = TextHi) }
                    }
                    BrandMark(24f, Modifier.align(Alignment.Center))
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                        PlaceAction(R.drawable.nk_chat, "Chat with dore") { openChat() }
                        Spacer(Modifier.width(8.dp))
                        Box {
                            PlaceAction(R.drawable.nk_bell, "Inbox") { host.open("inbox", "") }
                            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).clip(CircleShape).background(GoldText))
                        }
                    }
                }
                // Who posted: tap to show only them (several at once). The cross clears every filter.
                val sources = posts.groupBy { it.p.communityId }.map { (id, l) -> Triple(id, l.first().p.communityName, l.size) }
                    .sortedByDescending { it.first in chosen }
                val filters = chosen.size + if (type != "All") 1 else 0
                if (look.showSources && sources.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 4.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (filters > 0) item { HomeChip("✕ $filters", false, dashed = true) { chosen = emptySet(); type = "All" } }
                    items(sources, key = { it.first }) { (id, name, n) -> HomeChip("$name  $n", id in chosen) { chosen = if (id in chosen) chosen - id else chosen + id } }
                }
                val types = listOf("All") + posts.map { typeOf(it.p) }.distinct().sorted()
                if (look.showTypes && posts.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(types, key = { "t$it" }) { t -> HomeChip(t, t == type, dot = if (t == "All") null else typeColor(t)) { type = t } }
                    if (look.showHud) item {
                        // "03/25": where you are in the deck (prototype HUD); the list shows the total only.
                        val pos = if (deckMode) (deck.index.value.roundToInt() + 1).coerceAtMost(shown.size) else (listTop + 1).coerceAtMost(shown.size)
                        Text("%02d/%02d".format(pos, shown.size), color = Muted, fontSize = 13.sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
        // The status bar strip stays solid while the head slides under it.
        if (look.hideHead) Box(Modifier.align(Alignment.TopCenter).zIndex(3f).fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars).background(Bar))
    }

    fileSheet?.let { fp ->
        ModalBottomSheet(
            onDismissRequest = { fileSheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) { FileSheet(fp, onClose = { fileSheet = null }, open = { r, id -> fileSheet = null; host.open(r, id) }) }
    }

    if (picking) ModalBottomSheet(
        onDismissRequest = { picking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { KeywordPicker(vm.keywords, Modifier.padding(horizontal = 20.dp)) { vm.updateKeywords(it) } }
}

@Composable
private fun HomeChip(label: String, on: Boolean, dashed: Boolean = false, dot: Color? = null, onClick: () -> Unit) {
    Box(
        Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(if (on) Pill else Color.Transparent)
            .border(1.dp, if (on) Pill else if (dashed) Muted else Line, RoundedCornerShape(17.dp))
            .pressable(label = label, onClick = onClick).semantics { role = Role.Button; selected = on }.padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) { Box(Modifier.size(7.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(6.dp)) }
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) OnPill else TextHi, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeckCard(
    h: HomePost, saved: Boolean, loved: Boolean, keywords: List<String>, look: DeckLook = DeckLook(), ink: CardInk = COMMUNITY_INK,
    onOpen: () -> Unit, onSource: () -> Unit, onSave: () -> Unit, onLove: () -> Unit, onAsk: () -> Unit,
    modifier: Modifier = Modifier, focused: Boolean = false, onFile: () -> Unit = onOpen,
) {
    val p = h.p
    val pinned = p.pinnedUntil != null
    val corner = look.cornerDp
    Column(
        modifier.fillMaxWidth().heightIn(min = look.cardMinDp.dp).clip(RoundedCornerShape(corner.dp)).background(ink.bg)
            .border(if (focused) 2.dp else 1.dp, if (focused) ink.accent else ink.line, RoundedCornerShape(corner.dp))
            .combinedClickable(onClick = onOpen, onDoubleClick = if (look.doubleTapSource) onSource else null, onClickLabel = "Open the post").padding(look.cardPadDp.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pinned && look.showPinned) {
                Icon(painterResource(R.drawable.nk_pin), null, Modifier.size(14.dp), tint = ink.accent)
                Text("Pinned", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ink.accent, modifier = Modifier.padding(start = 3.dp, end = 6.dp))
            }
            if (look.showSource) Text(p.communityName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (p.verified && look.showVerified) Box(
                Modifier.padding(start = 4.dp).size(15.dp).clip(CircleShape).background(ink.accent),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.nk_check), null, Modifier.size(10.dp), tint = ink.bg) }
            Spacer(Modifier.weight(1f))
            if (look.showDate) Text(ago(p.publishedAt), fontSize = 12.sp, color = ink.muted)
        }
        Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = look.titleSp.sp, lineHeight = (look.titleSp * 1.24f).sp, color = ink.text, modifier = Modifier.padding(top = 8.dp))
        if (look.showReason) Text("@${p.communityHandle} · ${h.reason}", fontSize = 13.sp, color = ink.muted, modifier = Modifier.padding(top = 4.dp))
        if (p.description.isNotBlank() && look.descLines > 0) Text(
            marked(p.description, if (look.markKeywords) keywords else emptyList(), ink.accent), fontSize = look.bodySp.sp, lineHeight = (look.bodySp * 1.4f).sp, color = ink.text, maxLines = look.descLines, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp),
        )
        if (p.kind != "text" && look.showFile) Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, ink.line, RoundedCornerShape(14.dp))
                .pressable(label = "Open the file", onClick = onFile).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The file-type tag in its colour (prototype .ftag), white letters.
            if (look.showTypeTag) Text(typeOf(p).uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(typeColor(typeOf(p))).padding(horizontal = 5.dp, vertical = 2.dp))
            if (look.showTypeTag) Spacer(Modifier.width(10.dp))
            Text(fileName(p), fontSize = 14.sp, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (look.showFileSize) Text(deckSize(p.size), fontSize = 12.sp, color = ink.muted, modifier = Modifier.padding(start = 8.dp))
        }
        if (look.showBookmark || look.showLoved || look.showAsk) Row(
            Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val loves = (p.reactions["loved"] ?: 0)
            if (look.showCounts) {
                // Prototype: "★ 12  ♥ 34  Ask", the counts right on the buttons.
                if (look.showBookmark) CardAction("★ ${p.saves}", saved, ink, onSave)
                if (look.showLoved) CardAction("♥ $loves", loved, ink, onLove)
            } else {
                if (look.showBookmark) CardAction(if (saved) "★ Saved" else "☆ Bookmark", saved, ink, onSave)
                if (look.showLoved) CardAction((if (loved) "♥ " else "♡ ") + "Loved", loved, ink, onLove)
            }
            if (look.showAsk) CardAction("Ask", false, ink, onAsk)
            if (look.showCharCount) {
                Spacer(Modifier.weight(1f))
                Text("${p.title.length + p.description.length}/300", fontSize = 11.sp, color = ink.muted, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun CardAction(label: String, on: Boolean, ink: CardInk, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (on) ink.pill else Color.Transparent)
            .border(1.dp, if (on) ink.pill else ink.line, RoundedCornerShape(18.dp)).pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) ink.onPill else ink.text, maxLines = 1) }
}

/** The description with the reader's keywords marked. */
private fun marked(text: String, keywords: List<String>, mark: Color): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    append(text)
    keywords.forEach { k ->
        Regex("\\b" + Regex.escape(k) + "\\b", RegexOption.IGNORE_CASE).findAll(text).forEach { m ->
            addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = mark), m.range.first, m.range.last + 1)
        }
    }
}

@Composable
private fun EndCard(title: String, body: String, action: String? = null, solid: Boolean = false, onAction: () -> Unit = {}) {
    // Plain text under the cards, no box, so it reads as part of the page rather than a card of its own (Bru, 0.9.6).
    // In the 3D deck it is the last card, so it gets the card surface (solid) to cover the cards behind it.
    Column(
        Modifier.fillMaxWidth().then(if (solid) Modifier.clip(RoundedCornerShape(22.dp)).background(PERSON_INK.bg) else Modifier)
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = if (solid) PERSON_INK.text else Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(body, color = if (solid) PERSON_INK.muted else Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        if (action != null) Box(
            Modifier.padding(top = 14.dp).height(40.dp).clip(CircleShape).background(Pill).pressable(label = action, onClick = onAction).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) { Text(action, color = OnPill, fontWeight = FontWeight.SemiBold) }
    }
}

/** The reader's keywords this post mentions in its title or description. */
private fun matchedIn(p: Publication, keywords: List<String>): List<String> =
    keywords.filter { k -> Keywords.firstMatch(p.title + " " + p.description, listOf(k)) != null }

/**
 * Card colours from the prototype (whole-app .deck-card): a community's post is a white card and a person's post is
 * a near-black card, in light and dark mode alike, so you can tell them apart at a glance. The cloud has no
 * person posts yet (every post belongs to a community), so today only the end card uses the dark one.
 */
internal class CardInk(val bg: Color, val text: Color, val muted: Color, val line: Color, val pill: Color, val onPill: Color, val accent: Color)
internal val COMMUNITY_INK = CardInk(Color.White, Color(0xFF0A0A0A), Color(0xFF6B7280), Color(0x1A000000), Color(0xFF0A0A0A), Color.White, Color(0xFF005EA8))
internal val PERSON_INK = CardInk(Color(0xFF161616), Color(0xFFFAFAFA), Color(0xFF9CA3AF), Color(0x2EFFFFFF), Color(0xFFFAFAFA), Color(0xFF161616), Color(0xFF78CAFF))

/** File-type colours from the prototype (FT): PDF red, Word blue, sheets green, slides orange, photos purple. */
private fun typeColor(t: String): Color = when (t) {
    "PDF" -> Color(0xFFEF4444); "Word" -> Color(0xFF2563EB); "Sheet", "Excel" -> Color(0xFF16A34A)
    "Slides", "PowerPoint" -> Color(0xFFEA580C); "Photo" -> Color(0xFF9333EA); "Text" -> Color(0xFF64748B)
    else -> Color(0xFF64748B)
}

/** A small rounded label floating over the deck (prototype #ptr and #focus-hint). */
@Composable
private fun TopPill(text: String, spinning: Boolean, yPx: Float) {
    Box(Modifier.fillMaxWidth().zIndex(1.5f).offset { androidx.compose.ui.unit.IntOffset(0, yPx.toInt()) }, contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.clip(CircleShape).background(Card).border(1.dp, Line, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spinning) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(12.dp), color = TextHi, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, fontSize = 11.sp, color = TextHi)
        }
    }
}

/** Tap the file on a card (prototype openFiles): the file, then Open, Ask this file, Open post and the community. */
@Composable
private fun FileSheet(p: Publication, onClose: () -> Unit, open: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text("${p.communityName} · ${ago(p.publishedAt)} · 1 file", fontSize = 12.sp, color = Muted)
        Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = TextHi, modifier = Modifier.padding(top = 2.dp))
        Text("${deckSize(p.size)}${p.pages?.let { " · $it pages" } ?: ""} · ${p.saves} bookmarks", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(typeOf(p).uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(typeColor(typeOf(p))).padding(horizontal = 5.dp, vertical = 2.dp))
            Spacer(Modifier.width(10.dp))
            Text(fileName(p), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            SheetButton("Open", primary = false) { open("publication", p.id) }
        }
        Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetButton("Ask this file", primary = true, modifier = Modifier.weight(1f)) { open("publication", p.id) }
            SheetButton("Open post", primary = false, modifier = Modifier.weight(1f)) { open("publication", p.id) }
        }
        SheetButton(p.communityName, primary = false, modifier = Modifier.padding(top = 10.dp).fillMaxWidth()) { open("community", p.communityId) }
    }
}

@Composable
private fun SheetButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(38.dp).clip(CircleShape).background(if (primary) Pill else Color.Transparent)
            .border(1.dp, if (primary) Pill else Line, CircleShape).pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (primary) OnPill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

private fun hex(s: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(s)) }.getOrDefault(fallback)

/** The card colours for [p], from DoRe Console (App look): the light card, or the dark one where the rule says. */
private fun inkFor(p: Publication, look: DeckLook): CardInk {
    val dark = when (look.darkFor) {
        "all" -> true; "verified" -> p.verified; "unverified" -> !p.verified
        else -> false // "people": a person's own posts (none in the cloud yet); "none"
    }
    return if (dark) {
        val bg = hex(look.darkBg, PERSON_INK.bg); val text = hex(look.darkText, PERSON_INK.text)
        CardInk(bg, text, hex(look.darkMuted, PERSON_INK.muted), text.copy(alpha = 0.18f), text, bg, hex(look.darkAccent, PERSON_INK.accent))
    } else {
        val bg = hex(look.lightBg, COMMUNITY_INK.bg); val text = hex(look.lightText, COMMUNITY_INK.text)
        CardInk(bg, text, hex(look.lightMuted, COMMUNITY_INK.muted), text.copy(alpha = 0.10f), text, bg, hex(look.lightAccent, COMMUNITY_INK.accent))
    }
}
