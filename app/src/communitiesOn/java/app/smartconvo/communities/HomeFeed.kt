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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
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
import app.smartconvo.ui.DockFilter
import app.smartconvo.ui.PlanGate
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
internal fun extOf(p: Publication): String = extOf(p.kind, p.mime)

/** The extension tag for a kind and mime (a post's extra files have only a mime). */
internal fun extOf(kind: String, mime: String?): String {
    val m = mime.orEmpty()
    val e = when {
        kind == "text" -> "TXT"
        m == "application/pdf" -> "PDF"
        m.contains("wordprocessingml") -> "DOCX"; m == "application/msword" -> "DOC"
        m.contains("spreadsheetml") -> "XLSX"; m == "application/vnd.ms-excel" -> "XLS"
        m.contains("presentationml") -> "PPTX"; m == "application/vnd.ms-powerpoint" -> "PPT"
        m.contains("rtf") -> "RTF"; m == "text/plain" -> "TXT"
        m == "image/jpeg" -> "JPEG"; m == "image/png" -> "PNG"; m.startsWith("image/") -> "IMAGE"
        else -> kind.uppercase().take(5).ifBlank { "FILE" }
    }
    return e
}

/** A post's files, main file first; an older cloud (no list) or a text update is one file. */
internal fun filesOf(p: Publication): List<PostFile> = p.files.ifEmpty { listOf(PostFile(0, p.title, p.mime, p.size, p.pages)) }

/** "1.2 MB · 14 pages" for one file. */
private fun fileMeta(f: PostFile): String = listOfNotNull(homeSize(f.size), f.pages?.let { if (it == 1) "1 page" else "$it pages" }).joinToString(" · ")

/** A file name with its extension, for adding a downloaded file to My Space. */
private fun nameWithExt(name: String, mime: String?): String {
    val ext = when (mime) {
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; else -> "bin"
    }
    val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80).ifEmpty { "File" }
    return if (clean.lowercase().endsWith(".$ext")) clean else "$clean.$ext"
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

/** File-type tag: one neutral grey for every type (handoff 19 Dec: no colours anywhere; the type is in the letters). */
@Suppress("UNUSED_PARAMETER")
private fun typeColor(ext: String): Color = Color(0xFF52525B)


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
    // One filter at a time: one of the reader's keywords (an edge keyword or a tag on a post). Round 1: it shows in
    // the dock's centre pill as "#Tag ×"; tap the pill, the × at the top or the same tag again to clear it.
    var filter by DockFilter::tag
    var saved by remember { mutableStateOf(prefs.getStringSet("saved", emptySet()).orEmpty()) }
    // The bulb (Useful) and Repost (round 1): which ones I gave, and the cloud's latest counts ("useful:<id>").
    var useful by remember { mutableStateOf(prefs.getStringSet("useful", emptySet()).orEmpty()) }
    var reposted by remember { mutableStateOf(prefs.getStringSet("reposted", emptySet()).orEmpty()) }
    val counts = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
    var look by remember { mutableStateOf(HomeCache.look ?: prefs.getString("look", null)?.let(Api::lookOf) ?: HomeLook()) }
    LaunchedEffect(look.premiumGate, look.signedUp) {
        PlanGate.gate = look.premiumGate
        if (look.signedUp) PlanGate.signedUp = true
        PlanGate.signUp = { n, m, c -> Api.premiumSignUp(n, m, c) }
    }
    LaunchedEffect(look.ink) { app.smartconvo.ui.InkGate.settings = look.ink }
    LaunchedEffect(look.motion) { app.smartconvo.ui.MotionGate.settings = look.motion }
    // Gate on and not signed up with dore (Master, 20 Dec): the feed shows and scrolls, hashtags still filter it,
    // but opening a post, a file or a community, and Useful, Repost and Save, ask for the dore sign-up instead.
    fun gated(go: () -> Unit) { if (PlanGate.locked) PlanGate.ask = true else go() }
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
                // What I marked, so a new phone lights the right icons (an older cloud has no /me/marks: keep the phone's).
                launch {
                    runCatching { Api.marks() }.getOrNull()?.let { m ->
                        useful = m.useful; reposted = m.repost; saved = m.saved
                        prefs.edit().putStringSet("useful", m.useful).putStringSet("reposted", m.repost).putStringSet("saved", m.saved).apply()
                    }
                }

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
    // LED colours (Console led_colours) are not drawn in the handoff build: no colours anywhere (19 Dec). A lit post
    // gets a thin ink border instead and its hashtags at the edges turn solid ink.

    fun toggleSave(p: Publication) {
        val on = p.id !in saved
        saved = if (on) saved + p.id else saved - p.id
        prefs.edit().putStringSet("saved", saved).apply()
        scope.work({}, { e -> error = e; saved = if (on) saved - p.id else saved + p.id }) { Api.save(p.id, on) }
    }
    fun countOf(p: Publication, kind: String): Int = counts["$kind:${p.id}"] ?: if (kind == "useful") p.useful else p.reposts
    fun toggleMark(p: Publication, kind: String) {
        val before = if (kind == "useful") useful else reposted
        val on = p.id !in before
        val key = "$kind:${p.id}"
        val base = countOf(p, kind)
        fun keep(s: Set<String>) {
            if (kind == "useful") useful = s else reposted = s
            prefs.edit().putStringSet(if (kind == "useful") "useful" else "reposted", s).apply()
        }
        keep(if (on) before + p.id else before - p.id)
        counts[key] = (base + if (on) 1 else -1).coerceAtLeast(0)
        scope.work({}, { e -> error = e; keep(before); counts[key] = base }) { counts[key] = Api.mark(p.id, kind, on) }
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
                    // The edge hashtags live in this gutter, so it is never narrower than they are (they don't cover posts).
                    start = look.sideDp.coerceAtLeast(EDGE_GUTTER_DP).dp, end = look.sideDp.coerceAtLeast(EDGE_GUTTER_DP).dp,
                    top = with(density) { (statusPx + barPx).toDp() } + 12.dp, bottom = 96.dp + LocalDockSpace.current,
                ),
                verticalArrangement = Arrangement.spacedBy(if (look.postBox == "lines") 0.dp else look.gapDp.dp),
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
                        h, look, ink, keywords = keywords,
                        marks = CardMarks(h.p.id in useful, countOf(h.p, "useful"), h.p.id in reposted, countOf(h.p, "repost"), h.p.id in saved),
                        inFocus = look.focusBorder && h.p.id in onScreen, lit = h.p.id in (if (look.litBy == "top") onScreen.take(1) else onScreen),
                        onOpen = { gated { detail = h } }, onSource = { gated { host.open("community", h.p.communityId) } },
                        onTag = { t -> filter = if (filter == t) null else t },
                        onFile = { gated { host.open("publication", h.p.id) } }, onSave = { gated { toggleSave(h.p) } },
                        onUseful = { gated { toggleMark(h.p, "useful") } }, onRepost = { gated { toggleMark(h.p, "repost") } },
                        onAsk = { gated { host.open("publication", h.p.id) } },
                    )
                }
                if (loaded && shown.isEmpty() && filter != null) item(key = "none") {
                    EndText("No files match \"$filter\" yet.", "Tap the tag in the dock to show all documents.", ink, boxed = true) { filter = null }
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
            keywords, lit, look, ink, dots = look.edgeDots,
            topPx = headBottomPx, bottomPx = dockPx, onTap = { k -> filter = if (filter == k) null else k },
        )

        // The head: the top bar. It slides up out of sight (its bottom edge stays with the shrinking space) and back.
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(4f).background(Bar).statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(with(density) { (barPx * barShown).toDp() }).clipToBounds().graphicsLayer { alpha = 0.3f + 0.7f * barShown }) {
                Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true).height(56.dp).padding(horizontal = 12.dp)) {
                    // # opens the hashtags (Bru, 19 Dec: was +). Round 1: while a filter is on, # turns into × and clears it.
                    Box(Modifier.align(Alignment.CenterStart)) {
                        if (filter != null) PlaceAction(R.drawable.nk_close, "Clear the filter") { filter = null }
                        else PlaceAction(R.drawable.nk_hash, "Hashtags") { picking = true }
                    }
                    BrandMark(24f, Modifier.align(Alignment.Center))
                    // Chat with dore (all files at once) is taken out in the handoff experiment (Master, 19 Dec): top bar is # · dore. · bell.
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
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
            DetailSheet(
                h, look, host, ink,
                marks = CardMarks(h.p.id in useful, countOf(h.p, "useful"), h.p.id in reposted, countOf(h.p, "repost"), h.p.id in saved),
                onSave = { toggleSave(h.p) }, onUseful = { toggleMark(h.p, "useful") }, onRepost = { toggleMark(h.p, "repost") },
                open = { r, id -> detail = null; host.open(r, id) },
            )
        }
    }

    if (picking) ModalBottomSheet(
        onDismissRequest = { picking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { KeywordPicker(vm.keywords, Modifier.padding(horizontal = 20.dp)) { vm.updateKeywords(it) } }
}

/** Width of the side gutter the edge hashtags sit in; Home's posts never start inside it. */
private const val EDGE_GUTTER_DP = 30

/** Lays a child on its side (text reading up on the left edge, down on the right) and swaps its width and height. */
private fun Modifier.sideways(left: Boolean): Modifier = layout { m, c ->
    val p = m.measure(androidx.compose.ui.unit.Constraints(maxWidth = c.maxHeight, maxHeight = c.maxWidth))
    layout(p.height, p.width) {
        p.placeWithLayer(-(p.width - p.height) / 2, (p.width - p.height) / 2) { rotationZ = if (left) -90f else 90f }
    }
}

/**
 * The reader's hashtags at the left and right edges (handoff 19 Dec): all of them (up to [Keywords.MAX], 21), spread
 * over the whole height from under the top bar to above the dock, alternating sides at uneven heights so no two face
 * each other. No dot, no colour, no glow. They stay in the side gutter so they never cover a post (Master, 19 Dec):
 * an unlit hashtag is a short faint tab; a lit one turns solid ink (white in dark) and shows its word sideways along
 * the edge. In "dots" mode it is the same. Nothing animates forever (PR 52: an endless pulse kept cheap phones
 * drawing 60 frames a second); only the lit scale eases once.
 */
@Composable
private fun EdgeKeywords(keywords: List<String>, lit: Set<String>, look: HomeLook, ink: FeedInk, @Suppress("UNUSED_PARAMETER") dots: Boolean, topPx: Float, bottomPx: Float, onTap: (String) -> Unit) {
    val shownKeywords = keywords.take(Keywords.MAX)
    val count = shownKeywords.size
    // Small fixed offsets (in slots) so the spacing looks uneven but never lets a left and right hashtag line up.
    val jitter = listOf(0.00f, 0.18f, -0.12f, 0.08f, -0.20f, 0.14f, -0.06f)
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(2f)) {
        val h = constraints.maxHeight.toFloat()
        val span = (h - topPx - bottomPx).coerceAtLeast(1f)
        shownKeywords.forEachIndexed { i, k ->
            val onLeft = i % 2 == 0
            // One slot per hashtag down the screen; sides alternate, so left and right interleave.
            val pct = ((i + 0.5f + jitter[i % jitter.size]) / count).coerceIn(0.02f, 0.98f)
            val on = k.lowercase() in lit
            val scale by animateFloatAsState(if (on) look.chipLitScale / 100f else 1f, tween(240), label = "s$k")
            var hPx by remember { mutableIntStateOf(0) }
            val shape = if (onLeft) RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp) else RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
            Box(
                Modifier.align(if (onLeft) Alignment.TopStart else Alignment.TopEnd)
                    .offset { IntOffset(0, (topPx + span * pct - hPx / 2f).toInt()) }
                    .onSizeChanged { hPx = it.height }
                    // A thumb-sized touch area in the gutter, around the small visible tab.
                    .width(EDGE_GUTTER_DP.dp).pressable(label = k) { onTap(k) },
                contentAlignment = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (on) Box(
                    // Grows from its edge, so a lit tab stays flush to the screen edge (round 1 item 14).
                    Modifier.graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (onLeft) 0f else 1f, 0.5f) }
                        .shadow(3.dp, shape).clip(shape).background(ink.text)
                        .sideways(onLeft).padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(k.uppercase(), fontSize = look.chipSp.sp, fontFamily = Serif, fontWeight = FontWeight.SemiBold, color = ink.bg, maxLines = 1)
                } else Box(
                    Modifier.padding(vertical = 10.dp).size(width = 5.dp, height = 22.dp)
                        .graphicsLayer { alpha = look.chipOpacity / 100f }.clip(shape).background(ink.muted),
                )
            }
        }
    }
}

/** What the reader gave a post: the bulb (Useful) and Repost with their counts, and the bookmark. */
private data class CardMarks(val useful: Boolean, val usefulCount: Int, val reposted: Boolean, val repostCount: Int, val saved: Boolean)

/**
 * A post (round 1, Master 20 Dec): boxless. A bigger author row (initials, name, then time and hashtags under it),
 * the title and description, then one row per file (type tag, name, size) with dotted lines between them (a post
 * carries up to 5 files), then the bulb (Useful) and Repost with their counts and the bookmark icon at the right.
 * Tap = the post sheet.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FeedCard(
    h: HomePost, look: HomeLook, ink: FeedInk, keywords: List<String>, marks: CardMarks, inFocus: Boolean, lit: Boolean,
    onOpen: () -> Unit, onSource: () -> Unit, onTag: (String) -> Unit, onFile: () -> Unit, onSave: () -> Unit,
    onUseful: () -> Unit, onRepost: () -> Unit, onAsk: () -> Unit,
) {
    val p = h.p
    val shape = RoundedCornerShape(look.cornerDp.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = look.cardMinDp.dp)
            // The lit post (it lights edge hashtags): a thin ink border, no glow, no colour (handoff 19 Dec).
            // Console post_box "lines": no box, a line under each post; the lit post's line is ink.
            // Lines mode (Master, 20 Dec): every line between posts is the same light grey; the dark lit line is gone.
            .then(postFrame(look, shape, ink.bg, if (look.postBox == "lines") ink.subtle else when { lit && inFocus -> ink.text; inFocus -> ink.strong; else -> ink.subtle }, ink.subtle))
            // Double tap does nothing (Master, 19 Dec): no hidden gesture, so the Console double_tap_source switch is not read here.
            .combinedClickable(onClick = onOpen, onClickLabel = "Open the post")
            .padding(look.cardPadDp.dp),
    ) {
        if (look.showSource || look.showDate || look.showVerified || look.showPinned) Row(verticalAlignment = Alignment.CenterVertically) {
            if (look.showSource) Box(Modifier.pressable(label = "Open ${p.communityName}", onClick = onSource)) { Monogram(p.communityName, 30) }
            Column(Modifier.padding(start = if (look.showSource) 10.dp else 0.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (look.showSource) Text(p.communityName, fontSize = 15.sp, fontFamily = Serif, fontWeight = FontWeight.Bold, color = ink.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    // The app's verified mark after the name, the same one Community shows.
                    if (look.showVerified) Verified(p.verified)
                }
                // No hashtags on the post (Master, 20 Dec): they show only in the post sheet.
                // When it was posted, then the community's username (Master, 20 Dec).
                val under = listOfNotNull(if (look.showDate) ago(p.publishedAt) else null, p.communityHandle.takeIf { it.isNotBlank() }?.let { "@$it" })
                if (under.isNotEmpty()) Text(under.joinToString(" · "), fontSize = 11.sp, letterSpacing = 0.2.sp, color = ink.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (look.showPinned && p.pinnedUntil != null) Text("Pinned", fontSize = 12.sp, fontFamily = Serif, fontWeight = FontWeight.Bold, color = ink.text, modifier = Modifier.padding(start = 8.dp))
        }
        if (look.showReason) Text(h.reason, fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(top = 6.dp))
        Text(p.title, fontFamily = Serif, fontSize = look.titleSp.sp, lineHeight = (look.titleSp * 1.25f).sp, fontWeight = FontWeight.Bold, color = ink.text,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (look.descLines > 0 && p.description.isNotBlank()) Text(
            marked(p.description, if (look.markKeywords) keywords else emptyList(), ink.text), fontSize = look.bodySp.sp, lineHeight = (look.bodySp * 1.35f).sp,
            color = ink.muted, maxLines = look.descLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
        )
        // The files: no grey box (round 1). A dotted line between the post's text and its first file and between files
        // (Master, 20 Dec: it didn't show before), in a grey dark enough to see; the solid light line stays between posts.
        Column(Modifier.padding(top = 8.dp)) {
            filesOf(p).forEach { f ->
                if (look.fileDots) DottedLine(ink.strong)
                FileRow(p.kind, f, look, ink)
            }
        }
        // No hashtag chips on the post (Master, 20 Dec); the post sheet shows them.
        if (look.showCharCount) Text("${p.title.length + p.description.length}/300", fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(top = 8.dp))
        // Only Useful, Repost and Bookmark (Master, 20 Dec): the heart (it did the same as Useful), the comment icon and
        // the down arrow are gone, whatever Console's old show_loved / show_ask / show_file say. Useful and Repost sit
        // together at the left, Bookmark at the right.
        Row(Modifier.padding(top = 4.dp).fillMaxWidth().offset(x = (-7).dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (look.showUseful) FxAction(Fx.USEFUL, marks.useful, if (look.showCounts) marks.usefulCount else null, look, ink, p.id, onUseful)
            if (look.showRepost) FxAction(Fx.REPOST, marks.reposted, if (look.showCounts) marks.repostCount else null, look, ink, p.id, onRepost)
            Spacer(Modifier.weight(1f))
            if (look.showBookmark) FxAction(Fx.SAVE, marks.saved, null, look, ink, p.id, onSave)
        }
    }
}

/** One file of a post: its type tag, name and size. */
@Composable
private fun FileRow(kind: String, f: PostFile, look: HomeLook, ink: FeedInk, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (look.showTypeTag) {
            val ext = extOf(kind, f.mime)
            Box(Modifier.size(width = 40.dp, height = 22.dp).clip(RoundedCornerShape(6.dp)).background(typeColor(ext)), contentAlignment = Alignment.Center) {
                Text(ext, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(f.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (look.showFileSize) Text(fileMeta(f), fontSize = 11.sp, color = ink.muted, maxLines = 1)
        }
        trailing()
    }
}

/** A dotted 1.5 dp line between the files of one post (round 1 item 15). */
@Composable
private fun DottedLine(color: Color) {
    Box(Modifier.fillMaxWidth().height(2.dp).drawBehind {
        val w = 1.5.dp.toPx()
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = w,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())))
    })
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

/** The post actions with their animations (Master's files): the bulb's rising embers, Repost's ratchet and rings. */
private enum class Fx { USEFUL, REPOST, SAVE }

/**
 * A post action that plays its animation once when turned on (never on screen entry, never in a loop). DoRe Console
 * sets whether it plays (fx_on), the embers (fx_particles), the speed (fx_speed) and the colour (fx_tint, fx_hex).
 * The phone's "remove animations" setting turns it off. Nothing is clipped, so the embers rise above the button.
 */
@Composable
private fun FxAction(kind: Fx, on: Boolean, count: Int?, look: HomeLook, ink: FeedInk, seedKey: String, onClick: () -> Unit) {
    val reduce = app.smartconvo.ui.LocalReduceMotion.current
    val play = look.fxOn && !reduce
    val t = remember { androidx.compose.animation.core.Animatable(1f) } // 1 = at rest
    var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on && !was && play) {
            t.snapTo(0f)
            t.animateTo(1f, tween((600 * 100 / look.fxSpeed.coerceIn(50, 200)), easing = androidx.compose.animation.core.LinearEasing))
        }
        was = on
    }
    val tint = if (look.fxTint == "colour") runCatching { Color(android.graphics.Color.parseColor(look.fxHex)) }.getOrDefault(ink.text) else ink.text
    val ring = if (kind == Fx.REPOST && look.fxTint != "colour") ink.muted else tint
    val label = when (kind) {
        Fx.USEFUL -> if (on) "Useful, tap to take back" else "Useful"
        Fx.REPOST -> if (on) "Reposted, tap to take back" else "Repost"
        Fx.SAVE -> if (on) "Bookmarked" else "Bookmark"
    }
    val icon = when (kind) {
        Fx.USEFUL -> if (on) R.drawable.nk_bulb_on else R.drawable.nk_bulb
        Fx.REPOST -> R.drawable.nk_repost
        Fx.SAVE -> if (on) R.drawable.nk_save_on else R.drawable.nk_save
    }
    val particles = look.fxParticles
    val seed = seedKey.hashCode()
    Row(
        Modifier.pressable(label = label, onClick = onClick).padding(horizontal = 7.dp, vertical = 6.dp)
            .semantics { this.contentDescription = label; this.role = Role.Button },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(18.dp).drawBehind {
                val k = t.value
                if (k >= 1f) return@drawBehind
                val c = Offset(size.width / 2, size.height / 2)
                when (kind) {
                    Fx.USEFUL -> {
                        // Flare: a ring that grows from the bulb and fades (first 90% of the time).
                        val fk = (k / 0.9f).coerceAtMost(1f)
                        val r0 = size.minDimension / 2
                        drawCircle(tint.copy(alpha = 0.85f * (1f - fk)), r0 * (0.45f + 1.27f * fk), c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                        // Embers: rise from the top of the bulb, drift sideways, grow then shrink and fade.
                        val rnd = java.util.Random(seed.toLong())
                        repeat(particles) { i ->
                            val delay = i / 14f * 0.3f
                            val e = ((k - delay) / (1f - delay)).coerceIn(0f, 1f)
                            val sx = (rnd.nextFloat() - 0.5f) * 18.dp.toPx()
                            val s2 = sx + (rnd.nextFloat() - 0.5f) * 16.dp.toPx()
                            val dy = -(44.dp.toPx() * (0.68f + rnd.nextFloat() * 0.45f))
                            val sz = 1.75.dp.toPx() * (0.75f + rnd.nextFloat() * 0.55f)
                            if (e <= 0f || e >= 1f) return@repeat
                            val a = if (e < 0.3f) e / 0.3f else 1f - (e - 0.3f) / 0.7f
                            val grow = if (e < 0.3f) 0.4f + 0.6f * e / 0.3f else 1f - 0.7f * (e - 0.3f) / 0.7f
                            val rise = 1f - (1f - e) * (1f - e)
                            drawCircle(tint.copy(alpha = a.coerceIn(0f, 1f)), sz * grow, Offset(c.x + sx + (s2 - sx) * e, size.height * 0.34f + dy * rise))
                        }
                    }
                    Fx.REPOST -> {
                        // A ring of ticks that turns and fades, and two rings that pop out one after the other.
                        val tickA = when { k < 0.3f -> k / 0.3f * 0.95f; k < 0.75f -> 1f; else -> 1f - (k - 0.75f) / 0.25f }
                        val turn = 110f * k
                        val rIn = 15.dp.toPx() * (0.76f + 0.56f * k); val rOut = rIn + 3.dp.toPx()
                        for (j in 0 until 12) {
                            val ang = Math.toRadians((j * 30f + turn).toDouble())
                            val cs = kotlin.math.cos(ang).toFloat(); val sn = kotlin.math.sin(ang).toFloat()
                            drawLine(ring.copy(alpha = tickA.coerceIn(0f, 1f)), Offset(c.x + cs * rIn, c.y + sn * rIn), Offset(c.x + cs * rOut, c.y + sn * rOut),
                                strokeWidth = 1.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                        listOf(0.24f, 0.76f).forEach { d ->
                            val e = ((k - d * 0.55f) / 0.45f).coerceIn(0f, 1f)
                            if (e > 0f && e < 1f) drawCircle(ring.copy(alpha = 0.9f * (1f - e)), (size.minDimension / 2 - 2.dp.toPx()) * (0.6f + 1.3f * e), c,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                        }
                    }
                    Fx.SAVE -> Unit
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val k = t.value
            Icon(
                painterResource(icon), null,
                Modifier.size(18.dp).graphicsLayer {
                    when (kind) {
                        // A quick swell and settle.
                        Fx.USEFUL -> { val s = 1f + 0.2f * kotlin.math.sin(Math.PI * k).toFloat() * (1f - 0.4f * k); scaleX = s; scaleY = s }
                        // The ratchet: half a turn with a small overshoot.
                        Fx.REPOST -> if (k < 1f) {
                            val c1 = 1.70158f; val x = k - 1f
                            rotationZ = 180f * (1f + (c1 + 1f) * x * x * x + c1 * x * x)
                        }
                        // The bookmark drops in.
                        Fx.SAVE -> { translationY = -3.dp.toPx() * (1f - k); val s = 0.8f + 0.2f * k; scaleX = s; scaleY = s }
                    }
                    alpha = if (on) 1f else 0.75f
                },
                tint = ink.text,
            )
        }
        if (count != null) Text("$count", fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(start = 4.dp))
    }
}

/** Boxes: rounded box with a border. Lines: full width, no box and no fill, one hairline under the post (ink when lit). */
private fun postFrame(look: HomeLook, shape: RoundedCornerShape, bg: Color, edge: Color, line: Color): Modifier =
    if (look.postBox == "boxes") Modifier.clip(shape).background(bg).border(1.dp, edge, shape)
    else Modifier.drawBehind { // no fill: the page shows through (Master 19 Dec: pure lines)
        val w = if (edge != line) 1.5.dp.toPx() else 1.dp.toPx()
        drawLine(edge, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), strokeWidth = w)
    }

/** A still grey card the size of a post (no shimmer: nothing animates while the phone waits on the network). */
@Composable
private fun PlaceholderCard(look: HomeLook, ink: FeedInk) {
    val shape = RoundedCornerShape(look.cornerDp.dp)
    Column(Modifier.fillMaxWidth().height(look.cardMinDp.coerceAtLeast(150).dp).then(postFrame(look, shape, ink.bg, ink.subtle, ink.subtle)).padding(look.cardPadDp.dp)) {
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

/**
 * The post sheet (round 1, Master's upgrade file): the author row (tap opens the community), title, description and
 * hashtags, then the files with checkboxes and Select all, then the bulb, Repost, Ask and the bookmark icon. The
 * button reads Download (n), or Download all (n) when every file is picked, and a bar fills while it downloads.
 * Downloaded files go into My Space on this phone, only when the publisher allows keeping a copy (as before).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailSheet(
    h: HomePost, look: HomeLook, host: CommunitiesHost, ink: FeedInk, marks: CardMarks,
    onSave: () -> Unit, onUseful: () -> Unit, onRepost: () -> Unit, open: (String, String) -> Unit,
) {
    val p = h.p
    val files = filesOf(p)
    val scope = rememberCoroutineScope()
    var picked by remember(p.id) { mutableStateOf(files.map { it.index }.toSet()) }
    var got by remember(p.id) { mutableIntStateOf(0) }          // files downloaded so far in this run
    var running by remember(p.id) { mutableStateOf(false) }
    var done by remember(p.id) { mutableStateOf(false) }
    var problem by remember(p.id) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(Modifier.fillMaxWidth().pressable(label = "Open ${p.communityName}") { open("community", p.communityId) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Monogram(p.communityName, 34)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.communityName, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    Verified(p.verified)
                }
                Text(ago(p.publishedAt), fontSize = 12.sp, color = Muted)
            }
        }
        Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = TextHi, modifier = Modifier.padding(top = 12.dp))
        if (p.description.isNotBlank()) Text(p.description, fontSize = 15.sp, lineHeight = 21.sp, color = TextHi, modifier = Modifier.padding(top = 6.dp))
        val tags = tagsOf(h)
        if (tags.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { t -> Text(Keywords.tag(t), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) }
        }
        // The files, each with a checkbox; Select all / Clear.
        Row(Modifier.padding(top = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (files.size == 1) "File" else "${files.size} files", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f))
            if (files.size > 1) {
                val all = picked.size == files.size
                Text(if (all) "Clear" else "Select all", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextHi,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable(enabled = !running) { picked = if (all) emptySet() else files.map { it.index }.toSet(); done = false }.padding(6.dp))
            }
        }
        files.forEachIndexed { i, f ->
            if (i > 0 && look.fileDots) DottedLine(ink.strong)
            val on = f.index in picked
            Box(Modifier.pressable(enabled = !running, label = if (on) "Don't download ${f.name}" else "Download ${f.name}") {
                picked = if (on) picked - f.index else picked + f.index; done = false
            }) {
                FileRow(p.kind, f, look, ink) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (on) TextHi else Color.Transparent)
                            .border(1.5.dp, if (on) TextHi else Muted, RoundedCornerShape(6.dp))
                            .semantics { role = Role.Checkbox; contentDescription = if (on) "Picked" else "Not picked" },
                        contentAlignment = Alignment.Center,
                    ) { if (on) Icon(painterResource(R.drawable.nk_check), null, Modifier.size(14.dp), tint = Card) }
                }
            }
        }
        // Bulb, Repost, Ask, and the bookmark at the right.
        Row(Modifier.padding(top = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FxAction(Fx.USEFUL, marks.useful, if (look.showCounts) marks.usefulCount else null, look, ink, p.id, onUseful)
            FxAction(Fx.REPOST, marks.reposted, if (look.showCounts) marks.repostCount else null, look, ink, p.id, onRepost)
            Row(Modifier.clip(RoundedCornerShape(8.dp)).pressable(label = "Ask or comment") { open("publication", p.id) }.padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(18.dp), tint = TextHi)
                Text("Ask", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(start = 5.dp))
            }
            Spacer(Modifier.weight(1f))
            FxAction(Fx.SAVE, marks.saved, null, look, ink, p.id, onSave)
        }
        val k = picked.size
        if (running || done) androidx.compose.material3.LinearProgressIndicator(
            progress = { if (k == 0) 1f else got / k.toFloat() },
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth().height(3.dp).clip(CircleShape), color = Pill, trackColor = Card2,
        )
        problem?.let { Text(it, fontSize = 13.sp, color = app.smartconvo.ui.Danger, modifier = Modifier.padding(top = 8.dp)) }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetButton("Open file", primary = false, modifier = Modifier.weight(1f)) { open("publication", p.id) }
            if (!p.allowSaving) SheetButton("Online only", primary = false, modifier = Modifier.weight(1f)) {
                problem = "${p.communityName} keeps this online only, so it can't be added to My Space."
            } else SheetButton(
                when {
                    done -> "In My Space ✓"
                    running -> "Downloading ${got + 1} of $k"
                    k == 0 -> "Select files"
                    k == files.size && k > 1 -> "Download all ($k)"
                    else -> "Download ($k)"
                },
                primary = true, modifier = Modifier.weight(1f),
            ) {
                if (running || done || k == 0) return@SheetButton
                running = true; got = 0; problem = null
                val want = files.filter { it.index in picked }
                scope.launch {
                    try {
                        for (f in want) {
                            if (p.kind == "text") host.vm.importText(p.title, Api.download(p).decodeToString()) { }
                            else {
                                val file = Api.downloadFile(p, f.index)
                                host.vm.importBytes(nameWithExt(file.name, file.mime), file.bytes) { docId ->
                                    // The main file is linked to the post, as Save on the post page does.
                                    if (docId != null && f.index == 0) Links.save(Link(p.id, docId, p.sha256, p.title, p.communityName))
                                }
                            }
                            got++
                        }
                        done = true
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e
                    } catch (e: ApiError) { problem = e.message ?: "The download failed. Try again."
                    } catch (_: Exception) { problem = "Can't reach DoRe right now. Check your connection and try again."
                    } finally { running = false }
                }
            }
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
