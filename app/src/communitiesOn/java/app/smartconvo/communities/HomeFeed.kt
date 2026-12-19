package app.smartconvo.communities

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.smartconvo.R
import app.smartconvo.ui.Bar
import app.smartconvo.ui.BrandMark
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Serif
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.KeywordPicker
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.Line
import app.smartconvo.ui.LocalDockSpace
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.PlaceAction
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/*
 * Home (Bru 18 Dec): his monochrome file feed ("ARCHIVE" prototype, renamed for dore in
 * project files experiments/home-feed/dore-home-feed.html) replaced the 3D deck, which is deleted.
 *
 * Since 19 Dec (Bru) Home shows only uploads that carry one of the reader's hashtags (cloud /posts), not uploads
 * from who they follow (those reach the Following tab and the inbox). With no hashtags picked yet it shows what is
 * popular this week and asks the reader to pick some with #.
 *
 * A plain scroll that stops where the finger leaves it. The top bar (# hashtags, dore., chat, bell) hides after a
 * short scroll down and slides back on a small scroll up; there is no row under it (Bru removed it). The reader's
 * keywords sit at the screen edges like small lights and light up for the posts on screen (or only the top one:
 * Console "lit_by"); they are the only thing on Home that lights up (Bru: monochrome, the tags on posts stay plain).
 * Tapping one filters the feed. The next page loads just before the end ("Loading more").
 * Every part is switched and sized in DoRe Console > App look (cloud config/home).
 */

/** One upload on Home and why it is there ("#Water" or "Popular this week"). [matched]: the reader's hashtags it has. */
private data class HomePost(val p: Publication, val reason: String, val matched: List<String> = emptyList())

/**
 * Home's last posts, kept for the whole time the app runs (like [Seen]) and the newest page also on the phone, so Home
 * shows at once: on app open from the last visit, and instantly when you come back from My Space or Community. The
 * cloud's fresh posts replace them as soon as they arrive.
 */
private object HomeCache {
    var posts: List<HomePost>? = null
    var more: String? = null
    var unread = 0
    var look: HomeLook? = null
    var keywords: List<String> = emptyList()
}

/** The file's extension tag (".PDF"), from the cloud's kind and mime. */
internal fun extOf(p: Publication): String {
    val m = p.mime.orEmpty()
    val e = when {
        p.kind == "text" -> "TXT"
        m == "application/pdf" -> "PDF"
        m.contains("wordprocessingml") -> "DOCX"; m == "application/msword" -> "DOC"
        m.contains("spreadsheetml") -> "XLSX"; m == "application/vnd.ms-excel" -> "XLS"
        m.contains("presentationml") -> "PPTX"; m == "application/vnd.ms-powerpoint" -> "PPT"
        m.contains("rtf") -> "RTF"; m == "text/plain" -> "TXT"
        m == "image/jpeg" -> "JPEG"; m == "image/png" -> "PNG"; m.startsWith("image/") -> "IMAGE"
        else -> p.kind.uppercase().take(5).ifBlank { "FILE" }
    }
    return e
}

private fun homeSize(bytes: Long): String = if (bytes < 1_000_000) "${(bytes / 1024).coerceAtLeast(1)} KB" else "%.1f MB".format(bytes / 1_000_000.0)

/** "notes · 1.2 MB · 14 pages" */
private fun metaLine(p: Publication): String = listOfNotNull(p.category.takeIf { it.isNotBlank() }, homeSize(p.size), p.pages?.let { "$it pages" }).joinToString(" · ")

/** The upload's hashtags: the reader's own first, then the cloud's picks (older uploads: its search words). */
private fun tagsOf(h: HomePost): List<String> = (h.matched + h.p.hashtags.ifEmpty { h.p.keywords }).distinct().take(4)

/** Why an upload is on Home: the first of the reader's hashtags it carries. */
private fun reasonFor(matched: List<String>): String = matched.firstOrNull()?.let { Keywords.tag(it) } ?: "Popular this week"

/** Home's colours: the app's own palette (Bru: one design for the whole app), light or dark with the phone. */
private class FeedInk(val bg: Color, val text: Color, val muted: Color, val elevated: Color, val subtle: Color) {
    val strong = text.copy(alpha = 0.22f)
}

@Composable
private fun appInk(): FeedInk = FeedInk(Card, TextHi, Muted, Card2, Line)

/** File-type colours, as everywhere in the app: PDF red, Word blue, sheets green, slides orange, photos purple. */
/** The LED colours, in order: red, green, blue (Bru 19 Dec). */
private val LED_COLOURS = listOf(Color(0xFFF43F5E), Color(0xFF10B981), Color(0xFF3B82F6))

private fun typeColor(ext: String): Color = when (ext) {
    "PDF" -> Color(0xFFEF4444); "DOCX", "DOC", "RTF" -> Color(0xFF2563EB); "XLSX", "XLS" -> Color(0xFF16A34A)
    "PPTX", "PPT" -> Color(0xFFEA580C); "JPEG", "PNG", "IMAGE" -> Color(0xFF9333EA); else -> Color(0xFF64748B)
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeFeed(host: CommunitiesHost, openChat: () -> Unit) {
    val vm = host.vm
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = remember { context.getSharedPreferences("dore_home", android.content.Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val keywords = vm.keywords
    // Start from what Home showed last (this run, else saved on the phone), never from an empty screen.
    val start = remember {
        HomeCache.posts ?: prefs.getString("feed", null)?.let { raw ->
            val page = Api.postsOf(raw)
            HomeCache.more = page.next
            page.items.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }
        }
    }
    var posts by remember { mutableStateOf(start.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(!start.isNullOrEmpty()) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var unread by remember { mutableIntStateOf(HomeCache.unread) }
    var picking by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(HomeCache.more) }
    var detail by remember { mutableStateOf<HomePost?>(null) }
    // One filter at a time: one of the reader's keywords (an edge keyword or a tag on a post).
    // Tap it again, or ✕ on the banner, to clear it.
    var filter by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(prefs.getStringSet("saved", emptySet()).orEmpty()) }
    var loved by remember { mutableStateOf(prefs.getStringSet("loved", emptySet()).orEmpty()) }
    var look by remember { mutableStateOf(HomeCache.look ?: prefs.getString("look", null)?.let(Api::lookOf) ?: HomeLook()) }
    val ink = appInk()

    // One load on open, on pull and when the hashtags change. Everything is asked at once (look, uploads, inbox and
    // the # list); the first page shows the moment it arrives, then the next pages (Console "pages") join it.
    LaunchedEffect(refresh, keywords) {
        if (!Dore.configured) return@LaunchedEffect
        if (refresh == 0 && keywords == HomeCache.keywords && HomeCache.posts != null) return@LaunchedEffect // fresh this run
        error = null
        scope.work({ busy = it }, { error = it }) {
            coroutineScope {
                val lookJob = async { runCatching { Api.look() }.getOrNull() }
                val first = async { if (keywords.isEmpty()) null else Api.posts(keywords, null, look.pageSize) }
                val popular = async { if (keywords.isNotEmpty()) null else runCatching { Api.discover("all") }.getOrNull() }
                val inbox = async { runCatching { Api.inbox().count { !it.read } }.getOrNull() }
                launch { lookJob.await()?.let { l -> look = l; HomeCache.look = l; Api.lastLookRaw?.let { prefs.edit().putString("look", it).apply() } } }
                launch { inbox.await()?.let { unread = it; HomeCache.unread = it } }
                if (Keywords.cloud == null) launch { loadHashtags() }

                fun show(list: List<HomePost>) {
                    posts = list.distinctBy { it.p.id }.sortedByDescending { it.p.publishedAt.orEmpty() }
                    loaded = true
                    HomeCache.posts = posts; HomeCache.more = more; HomeCache.keywords = keywords
                }

                val page = first.await()
                if (page == null) {
                    // No hashtags yet: what is popular this week, until the reader picks some with #.
                    val d = popular.await()
                    more = null
                    show((d?.popular.orEmpty() + d?.verifiedNew.orEmpty()).map { HomePost(Seen.keep(it), "Popular this week") })
                    prefs.edit().remove("feed").apply()
                    return@coroutineScope
                }
                Api.lastPostsRaw?.let { prefs.edit().putString("feed", it).apply() }
                val got = page.items.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }.toMutableList()
                more = page.next
                show(got)
                for (n in 1 until look.pages) {
                    val c = more ?: break
                    val older = Api.posts(keywords, c, look.pageSize)
                    got += older.items.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }
                    more = older.next
                    show(got)
                }
            }
        }
    }

    fun matches(h: HomePost, f: String): Boolean = tagsOf(h).any { it.equals(f, true) } || h.matched.any { it.equals(f, true) }
    val shown = filter?.let { f -> posts.filter { matches(it, f) } } ?: posts
    val list = rememberLazyListState()
    LaunchedEffect(filter) { list.scrollToItem(0) }

    // The top bar: hides once the feed has scrolled hide_after_dp down, back on a show_again_dp scroll up or near
    // the top (prototype setupCollapsibleHeader). It slides with an even 260 ms ease, never half-way.
    var headHidden by remember { mutableStateOf(false) }
    val hideAfterPx = with(density) { look.hideAfterDp.dp.toPx() }
    val showAgainPx = with(density) { look.showAgainDp.dp.toPx() }
    val nearTopPx = with(density) { 20.dp.toPx() }
    val scrolled by remember { derivedStateOf { if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat() } }
    val headWatch = remember(look.hideHead, hideAfterPx, showAgainPx) {
        object : NestedScrollConnection {
            var up = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!look.hideHead) { headHidden = false; return Offset.Zero }
                val dy = consumed.y // negative = the feed moves up = reading down
                if (dy < 0f) { up = 0f; if (scrolled > hideAfterPx) headHidden = true }
                else if (dy > 0f) { up += dy; if (up > showAgainPx || scrolled <= nearTopPx) headHidden = false }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(scrolled <= nearTopPx) { if (scrolled <= nearTopPx) headHidden = false }
    val barPx = with(density) { 56.dp.roundToPx() } // the top bar's height
    // The prototype's ease-out (cubic-bezier .22,1,.36,1), 320 ms: quick to start, soft to land.
    val barShown by animateFloatAsState(if (headHidden) 0f else 1f, tween(320, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)), label = "bar")
    val statusPx = WindowInsets.statusBars.getTop(density)
    val headBottomPx = statusPx + barPx * barShown

    // Posts mostly (35%) on screen, top first: they light the edge keywords and get the stronger border.
    val onScreen by remember(shown, headBottomPx.toInt()) {
        derivedStateOf {
            val info = list.layoutInfo
            val top = info.viewportStartOffset + (headBottomPx - statusPx).toInt().coerceAtLeast(0)
            val bottom = info.viewportEndOffset
            info.visibleItemsInfo.filter { it.key is String && (it.key as String).startsWith("p:") }.filter { v ->
                val seen = (minOf(v.offset + v.size, bottom) - maxOf(v.offset, top)).coerceAtLeast(0)
                v.size > 0 && seen >= v.size * 0.35f
            }.map { (it.key as String).drop(2) }
        }
    }
    val lit: Set<String> = run {
        val ids = if (look.litBy == "top") onScreen.take(1) else onScreen
        val byId = shown.associateBy { it.p.id }
        val picked = keywords.map { it.lowercase() }.toSet()
        ids.flatMap { id -> byId[id]?.let { h -> (tagsOf(h) + h.matched) }.orEmpty() }.map { it.lowercase() }.filter { it in picked }.toSet()
    }
    // LED colours (Bru 19 Dec, Console led_colours): each lit post that carries your hashtags gets its own colour, at
    // most three at a time. Only its border lights, and its hashtags at the edges light in the same colour, so you can
    // tell which hashtag belongs to which post. A post keeps its colour while it stays on screen.
    val ledSlots = remember { HashMap<String, Int>() }
    val ledOf: Map<String, Color> = remember(onScreen, shown, keywords, look.ledColours, look.litBy) {
        if (!look.ledColours) { ledSlots.clear(); return@remember emptyMap() }
        val byId = shown.associateBy { it.p.id }
        val picked = keywords.map { it.lowercase() }.toSet()
        val carrying = onScreen.filter { id -> byId[id]?.let { h -> (tagsOf(h) + h.matched).any { it.lowercase() in picked } } == true }
        val ids = (if (look.litBy == "top") carrying.take(1) else carrying).take(LED_COLOURS.size)
        ledSlots.keys.retainAll(ids.toSet())
        ids.forEach { id -> if (id !in ledSlots) (LED_COLOURS.indices.firstOrNull { it !in ledSlots.values })?.let { ledSlots[id] = it } }
        ids.mapNotNull { id -> ledSlots[id]?.let { id to LED_COLOURS[it] } }.toMap()
    }
    // Each lit hashtag -> the colours of the lit posts that carry it, top post first.
    val tagColours: Map<String, List<Color>> = remember(ledOf, onScreen) {
        val byId = shown.associateBy { it.p.id }
        val picked = keywords.map { it.lowercase() }.toSet()
        buildMap<String, MutableList<Color>> {
            onScreen.forEach { id ->
                val c = ledOf[id] ?: return@forEach
                byId[id]?.let { h -> (tagsOf(h) + h.matched).map { it.lowercase() }.distinct().filter { it in picked } }.orEmpty()
                    .forEach { getOrPut(it) { mutableListOf() }.add(c) }
            }
        }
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
        scope.work({}, { e -> error = e; loved = if (on) loved - p.id else loved + p.id }) { Api.react(p.id, "post", "loved", on, "Post") }
    }

    // The next page, just before the end (prototype sentinel, 120 px early).
    val nearEnd by remember(shown) { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 1 - look.preload } }
    // A failed page shows "tap to try again" instead of spinning for good; busy is a key so a page wanted during the
    // first load still comes once it ends.
    var failedAt by remember { mutableStateOf<String?>(null) } // the page that failed: not asked again until tapped
    LaunchedEffect(nearEnd, more, busy, failedAt) {
        val cur = more
        if (nearEnd && cur != null && cur != failedAt && !busy && !loadingMore) {
            loadingMore = true
            val got = try { Api.posts(keywords, cur, look.pageSize) }
                catch (e: kotlinx.coroutines.CancellationException) { loadingMore = false; throw e }
                catch (_: Exception) { null }
            loadingMore = false
            if (got == null) failedAt = cur
            if (got != null) {
                more = got.next
                val have = posts.map { it.p.id }.toSet()
                posts = (posts + got.items.filter { it.first.id !in have }.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) })
                    .sortedByDescending { it.p.publishedAt.orEmpty() }
                HomeCache.posts = posts; HomeCache.more = more
            }
        }
    }

    val dockPx = with(density) { (LocalDockSpace.current + 24.dp).toPx() }
    val pullState = rememberPullToRefreshState()
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    Box(Modifier.fillMaxSize().background(Bar)) {
        // Pull distance (Console pull_dp) is the trigger threshold; pull to refresh can be switched off in the Console.
        Box(
            Modifier.fillMaxSize().pullToRefresh(
                isRefreshing = pulled && busy, state = pullState, enabled = look.pullRefresh,
                threshold = look.pullDp.dp, onRefresh = { pulled = true; refresh++ },
            ),
        ) {
            if (look.pullRefresh) PullToRefreshDefaults.Indicator(
                state = pullState, isRefreshing = pulled && busy, maxDistance = look.pullDp.dp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = with(density) { headBottomPx.toDp() }).zIndex(2f),
            )
            LazyColumn(
                Modifier.fillMaxSize().nestedScroll(headWatch),
                state = list,
                contentPadding = PaddingValues(
                    start = look.sideDp.dp, end = look.sideDp.dp,
                    top = with(density) { (statusPx + barPx).toDp() } + 12.dp, bottom = 96.dp + LocalDockSpace.current,
                ),
                verticalArrangement = Arrangement.spacedBy(look.gapDp.dp),
            ) {
                when {
                    !Dore.configured -> item(key = "nc") { EndText("Community isn't connected", "This build has no Community server, so Home has nothing to show.", ink) }
                    // Grey cards in the feed's shape while the first page comes, not a spinner on a blank screen.
                    !loaded && busy -> items(3, key = { "ph$it" }) { PlaceholderCard(look, ink) }
                }
                if (Dore.configured && keywords.isEmpty() && loaded) item(key = "pick") {
                    EndText("Pick your hashtags", "Tap # at the top to choose what Home shows. Until then, here is what's popular this week.", ink, boxed = true) { picking = true }
                }
                items(shown, key = { "p:" + it.p.id }) { h ->
                    FeedCard(
                        h, look, ink, keywords = keywords, saved = h.p.id in saved, loved = h.p.id in loved,
                        inFocus = look.focusBorder && h.p.id in onScreen, led = ledOf[h.p.id],
                        onOpen = { detail = h }, onSource = { host.open("community", h.p.communityId) },
                        onTag = { t -> filter = if (filter == t) null else t },
                        onFile = { host.open("publication", h.p.id) }, onSave = { toggleSave(h.p) }, onLove = { toggleLove(h.p) },
                        onAsk = { host.open("publication", h.p.id) },
                    )
                }
                if (loaded && shown.isEmpty() && filter != null) item(key = "none") {
                    EndText("No files match \"$filter\" yet.", "Tap ✕ above to show all documents.", ink, boxed = true) { filter = null }
                }
                if (more != null && shown.isNotEmpty()) item(key = "more") {
                    if (more == failedAt) EndText("Couldn't load more", "Tap to try again.", ink, boxed = true) { failedAt = null }
                    else LoadingMore(ink, "Loading more documents…")
                }
                else if (shown.isNotEmpty() && look.showEnd) item(key = "end") { EndText("You're all caught up", "Tap # to pick more hashtags and see more uploads.", ink) }
                error?.let { e -> item(key = "err") { Status(e, true) } }
            }
        }

        // The reader's keywords at both edges, lit for the posts on screen (prototype "edge LEDs").
        if (look.keywordChips && keywords.isNotEmpty()) EdgeKeywords(
            keywords, lit, tagColours, look, ink, dots = look.edgeDots,
            topPx = headBottomPx, bottomPx = dockPx, onTap = { k -> filter = if (filter == k) null else k },
        )

        // Filter banner (prototype #activeFilterBanner).
        filter?.let { f ->
            Box(Modifier.fillMaxWidth().zIndex(3f).offset { IntOffset(0, (headBottomPx + with(density) { 8.dp.toPx() }).toInt()) }, contentAlignment = Alignment.TopCenter) {
                Row(
                    Modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(ink.text).pressable(label = "Clear the filter") { filter = null }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Keywords.tag(f), fontSize = 13.sp, fontFamily = Serif, fontWeight = FontWeight.Bold, color = ink.bg)
                    Text("  ✕", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink.bg)
                }
            }
        }

        // The head: the top bar. It slides up out of sight (its bottom edge stays with the shrinking space) and back.
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(4f).background(Bar).statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(with(density) { (barPx * barShown).toDp() }).clipToBounds().graphicsLayer { alpha = 0.3f + 0.7f * barShown }) {
                Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true).height(56.dp).padding(horizontal = 12.dp)) {
                    // # opens the hashtags (Bru, 19 Dec: was +).
                    Box(Modifier.align(Alignment.CenterStart)) { PlaceAction(R.drawable.nk_hash, "Hashtags") { picking = true } }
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
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink.subtle).alpha(barShown))
        }
        // The status bar strip stays solid.
        Box(Modifier.align(Alignment.TopCenter).zIndex(5f).fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Bar))
    }

    detail?.let { h ->
        ModalBottomSheet(
            onDismissRequest = { detail = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            DetailSheet(h, look, saved = h.p.id in saved, onSave = { toggleSave(h.p) }, loved = h.p.id in loved, onLove = { toggleLove(h.p) }, open = { r, id -> detail = null; host.open(r, id) })
        }
    }

    if (picking) ModalBottomSheet(
        onDismissRequest = { picking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { KeywordPicker(vm.keywords, Modifier.padding(horizontal = 20.dp)) { vm.updateKeywords(it) } }
}

/**
 * The reader's keywords at the left and right edges, at uneven heights on purpose (prototype renderEdgeKeywords):
 * up to 14, alternating sides. Lit ones turn solid, glow, grow a little and their dot grows (it no longer pulses:
 * an endless animation kept a cheap phone drawing 60 frames a second while Home sat still). In "dots" mode only
 * lit ones show their word.
 */
@Composable
private fun EdgeKeywords(keywords: List<String>, lit: Set<String>, colours: Map<String, List<Color>>, look: HomeLook, ink: FeedInk, dots: Boolean, topPx: Float, bottomPx: Float, onTap: (String) -> Unit) {
    val density = LocalDensity.current
    val left = listOf(7, 23, 38, 56, 71, 86, 94)
    val right = listOf(13, 30, 47, 62, 79, 91, 96)
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(2f)) {
        val h = constraints.maxHeight.toFloat()
        val span = (h - topPx - bottomPx).coerceAtLeast(1f)
        keywords.take(14).forEachIndexed { i, k ->
            val onLeft = i % 2 == 0
            val n = i / 2
            val pct = (if (onLeft) left else right)[n % 7] / 100f
            val nudge = (if (onLeft) n % 3 else (n + 1) % 3) * 3
            val on = k.lowercase() in lit
            val cs = colours[k.lowercase()].orEmpty()
            val fill = cs.firstOrNull() ?: ink.text   // lit colour: the post's LED, else the theme's
            val onFill = if (cs.isEmpty()) ink.bg else Color.White
            val scale by animateFloatAsState(if (on) look.chipLitScale / 100f else 1f, tween(240), label = "s$k")
            var hPx by remember { mutableIntStateOf(0) }
            val shape = if (onLeft) RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp) else if (dots) CircleShape else RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp)
            Row(
                Modifier.align(if (onLeft) Alignment.TopStart else Alignment.TopEnd)
                    .offset { IntOffset(if (onLeft) nudge.dp.roundToPx() + 4.dp.roundToPx() else -(nudge.dp.roundToPx() + 4.dp.roundToPx()), (topPx + span * pct - hPx / 2f).toInt()) }
                    .onSizeChanged { hPx = it.height }
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (on) 1f else look.chipOpacity / 100f }
                    .then(if (on) Modifier.shadow(10.dp, shape, ambientColor = fill, spotColor = fill) else Modifier)
                    .clip(if (dots) CircleShape else shape).background(if (on) fill else ink.bg)
                    .border(1.dp, if (on) fill else ink.subtle, if (dots) CircleShape else shape)
                    .pressable(label = k) { onTap(k) }
                    .padding(horizontal = if (dots && !on) 4.dp else 8.dp, vertical = if (dots && !on) 6.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dot = @Composable {
                    Box(Modifier.size(5.dp).graphicsLayer { if (on) { scaleX = 1.3f; scaleY = 1.3f } }
                        .clip(CircleShape).background(if (on) onFill else ink.muted))
                    // The same hashtag in a second lit post: a small dot in that post's colour.
                    if (on && cs.size > 1) Box(Modifier.padding(horizontal = 3.dp).size(6.dp).clip(CircleShape).background(cs[1]).border(1.dp, Color.White, CircleShape))
                }
                val word = @Composable {
                    if (!dots || on) Text(k.uppercase(), fontSize = look.chipSp.sp, fontFamily = Serif, fontWeight = FontWeight.SemiBold,
                        color = if (on) onFill else ink.muted, maxLines = 1, modifier = Modifier.padding(horizontal = 4.dp))
                }
                if (onLeft) { dot(); word() } else { word(); dot() }
            }
        }
    }
}

/** A post (prototype .file-card): who and when, the file box, the keyword tags and the actions. Tap = file sheet. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FeedCard(
    h: HomePost, look: HomeLook, ink: FeedInk, keywords: List<String>, saved: Boolean, loved: Boolean, inFocus: Boolean, led: Color?,
    onOpen: () -> Unit, onSource: () -> Unit, onTag: (String) -> Unit, onFile: () -> Unit, onSave: () -> Unit, onLove: () -> Unit, onAsk: () -> Unit,
) {
    val p = h.p
    val shape = RoundedCornerShape(look.cornerDp.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = look.cardMinDp.dp)
            // LED on: only the border lights in the post's colour, with a soft glow; the post itself is never filled.
            .then(if (led != null) Modifier.shadow(12.dp, shape, ambientColor = led, spotColor = led) else Modifier)
            .clip(shape).background(ink.bg)
            .border(if (led != null) 2.dp else 1.dp, led ?: if (inFocus) ink.strong else ink.subtle, shape)
            .combinedClickable(onClick = onOpen, onDoubleClick = if (look.doubleTapSource) onSource else null, onClickLabel = "Open the file")
            .padding(look.cardPadDp.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            if (look.showSource || look.showDate || look.showVerified || look.showPinned) Row(verticalAlignment = Alignment.CenterVertically) {
                if (look.showSource) {
                    Monogram(p.communityName, 24) // the app's community mark, as on Community and post pages
                    Text(p.communityName, fontSize = 13.sp, fontFamily = Serif, fontWeight = FontWeight.Bold, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false))
                }
                // The app's verified mark after the name, the same one Community shows.
                if (look.showVerified) Verified(p.verified)
                Spacer(Modifier.weight(1f))
                if (look.showPinned && p.pinnedUntil != null) Text("Pinned", fontSize = 12.sp, fontFamily = Serif, fontWeight = FontWeight.Bold, color = ink.text, modifier = Modifier.padding(start = 8.dp))
                if (look.showDate) Text(ago(p.publishedAt), fontSize = 12.sp, color = ink.muted, modifier = Modifier.padding(start = 8.dp))
            }
            if (look.showReason) Text("${h.reason}", fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(top = 6.dp))
            // The file box.
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ink.elevated)
                    .border(1.dp, ink.subtle, RoundedCornerShape(14.dp)).padding(look.panelPadDp.dp), // Console panel_pad_dp
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (look.showTypeTag) {
                    // The file-type tag in its colour, white letters (the one place Home uses colour).
                    Column(
                        Modifier.size(width = look.tileDp.dp, height = (look.tileDp * 1.13f).dp).clip(RoundedCornerShape(10.dp)).background(typeColor(extOf(p))),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(painterResource(R.drawable.nk_file), null, Modifier.size(15.dp).alpha(0.9f), tint = Color.White)
                        Text(extOf(p), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(p.title, fontFamily = Serif, fontSize = look.titleSp.sp, lineHeight = (look.titleSp * 1.25f).sp, fontWeight = FontWeight.Bold, color = ink.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (look.showFileSize) Text(metaLine(p), fontSize = 12.sp, color = ink.muted, modifier = Modifier.padding(top = 2.dp))
                    if (look.descLines > 0 && p.description.isNotBlank()) Text(
                        marked(p.description, if (look.markKeywords) keywords else emptyList(), ink.text), fontSize = look.bodySp.sp, lineHeight = (look.bodySp * 1.35f).sp,
                        color = ink.muted, maxLines = look.descLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        // Keyword tags (the reader's own ones filled in) and the actions.
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (look.showCardKeywords) tagsOf(h).forEach { t ->
                    // Plain, never lit: only the edge keywords light up (Bru).
                    Box(
                        Modifier.height(26.dp).clip(RoundedCornerShape(10.dp)).background(ink.elevated).border(1.dp, ink.subtle, RoundedCornerShape(10.dp))
                            .pressable(label = t) { onTag(t) }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(Keywords.tag(t), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ink.muted) }
                }
                if (look.showCharCount) Text("${p.title.length + p.description.length}/300", fontSize = 11.sp, color = ink.muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (look.showFile) CardIcon(R.drawable.nk_down, "Open the file", false, null, ink, onFile)
                if (look.showLoved) CardIcon(R.drawable.nk_heart, if (loved) "Liked" else "Like", loved, if (look.showCounts) p.reactions["loved"] ?: 0 else null, ink, onLove)
                if (look.showAsk) CardIcon(R.drawable.nk_chat, "Ask", false, null, ink, onAsk)
                if (look.showBookmark) CardIcon(R.drawable.nk_save, if (saved) "Bookmarked" else "Bookmark", saved, if (look.showCounts) p.saves else null, ink, onSave)
            }
        }
    }
}

@Composable
private fun CardIcon(icon: Int, label: String, on: Boolean, count: Int?, ink: FeedInk, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).pressable(label = label, onClick = onClick).padding(6.dp).alpha(if (on) 1f else 0.75f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Icon(painterResource(icon), label, Modifier.size(18.dp), tint = ink.text)
            if (on) Box(Modifier.align(Alignment.BottomEnd).size(6.dp).clip(CircleShape).background(ink.text))
        }
        if (count != null) Text("$count", fontSize = 10.sp, color = ink.muted, modifier = Modifier.padding(start = 3.dp))
    }
}

/** A still grey card the size of a post (no shimmer: nothing animates while the phone waits on the network). */
@Composable
private fun PlaceholderCard(look: HomeLook, ink: FeedInk) {
    val shape = RoundedCornerShape(look.cornerDp.dp)
    Column(Modifier.fillMaxWidth().height(look.cardMinDp.dp).clip(shape).background(ink.bg).border(1.dp, ink.subtle, shape).padding(look.cardPadDp.dp)) {
        Box(Modifier.width(120.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(ink.elevated))
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)).background(ink.elevated))
        Box(Modifier.padding(top = 14.dp).width(160.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(ink.elevated))
    }
}

@Composable
private fun LoadingMore(ink: FeedInk, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(22.dp), color = Pill, strokeWidth = 2.5.dp) // the app's spinner (Spinner)
        Text(text, fontSize = 12.sp, color = ink.muted, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun EndText(title: String, body: String, ink: FeedInk, boxed: Boolean = false, onTap: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().then(if (boxed) Modifier.clip(RoundedCornerShape(16.dp)).background(ink.bg).border(1.dp, ink.subtle, RoundedCornerShape(16.dp)) else Modifier)
            .then(if (onTap != null) Modifier.pressable(label = title, onClick = onTap) else Modifier).padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = Muted, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = Serif, textAlign = TextAlign.Center)
        Text(body, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Tap a post (prototype docDetail): the file, its description and keywords, Open file and Bookmark, Ask and who posted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailSheet(h: HomePost, look: HomeLook, saved: Boolean, onSave: () -> Unit, loved: Boolean, onLove: () -> Unit, open: (String, String) -> Unit) {
    val p = h.p
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(extOf(p), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(typeColor(extOf(p))).padding(horizontal = 6.dp, vertical = 2.dp))
            Text(p.communityName + if (p.verified) " · Verified" else "", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 8.dp))
        }
        Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = TextHi, modifier = Modifier.padding(top = 12.dp))
        Text("${p.communityName} · ${homeSize(p.size)}${p.pages?.let { " · $it pages" } ?: ""} · ${ago(p.publishedAt)}", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
        Column(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp)) {
            Text("Description", fontSize = 12.sp, fontFamily = Serif, fontWeight = FontWeight.Bold, color = Muted)
            Text(p.description.ifBlank { "No description." }, fontSize = 15.sp, lineHeight = 21.sp, color = TextHi, modifier = Modifier.padding(top = 4.dp))
        }
        val tags = tagsOf(h)
        if (tags.isNotEmpty()) FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { t -> Text(Keywords.tag(t), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) }
        }
        Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Open file", modifier = Modifier.weight(1f)) { open("publication", p.id) }
            // The sheet always has Bookmark, Ask/Comment and Like: the card keeps only Like (Bru 19 Dec).
            SheetButton(if (saved) "Bookmarked" else "Bookmark", primary = false, modifier = Modifier.weight(1f), onClick = onSave)
        }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetButton("Ask or comment", primary = false, modifier = Modifier.weight(1f)) { open("publication", p.id) }
            SheetButton(if (loved) "Liked" else "Like", primary = false, modifier = Modifier.weight(1f), onClick = onLove)
        }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth()) {
            SheetButton(p.communityName, primary = false, modifier = Modifier.weight(1f)) { open("community", p.communityId) }
        }
    }
}

@Composable
private fun SheetButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (primary) Pill else Card2)
            .border(1.dp, if (primary) Pill else Line, RoundedCornerShape(12.dp)).pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontFamily = Serif, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (primary) OnPill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** The description with the reader's keywords in bold. */
private fun marked(text: String, keywords: List<String>, mark: Color): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    append(text)
    keywords.forEach { k ->
        Regex("\\b" + Regex.escape(k) + "\\b", RegexOption.IGNORE_CASE).findAll(text).forEach { m ->
            addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = mark), m.range.first, m.range.last + 1)
        }
    }
}
