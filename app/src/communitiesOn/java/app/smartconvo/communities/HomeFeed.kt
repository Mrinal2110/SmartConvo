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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
 * new from everyone and asks the reader to pick some with #.
 *
 * A plain scroll that stops where the finger leaves it. The top bar (# hashtags, dore., chat, bell) hides after a
 * short scroll down and slides back on a small scroll up; there is no row under it (Bru removed it). The reader's
 * keywords sit at the screen edges like small lights and light up for the posts on screen (or only the top one:
 * Console "lit_by"); they are the only thing on Home that lights up (Bru: monochrome, the tags on posts stay plain).
 * Tapping one filters the feed. The next page loads just before the end ("Loading more").
 * Every part is switched and sized in DoRe Console > App look (cloud config/home).
 */

/** One upload on Home and why it is there ("#Water" or "Popular this week"). [matched]: the reader's hashtags it has. */
internal data class HomePost(val p: Publication, val reason: String, val matched: List<String> = emptyList())

/**
 * Home's last posts, kept for the whole time the app runs (like [Seen]) and the newest page also on the phone, so Home
 * shows at once: on app open from the last visit, and instantly when you come back from My Space or Community. The
 * cloud's fresh posts replace them as soon as they arrive.
 */
internal object HomeCache {
    var posts: List<HomePost>? = null
    var more: String? = null
    var unread = 0
    var hasActivity = false // whether the bell shows at all
    var look: HomeLook? = null
    var keywords: List<String> = emptyList()
    /** The posts end because the rest waits for the person's details. */
    var locked = false
    /** "Open your feed" came up by itself at the end of the free posts, once each time dore runs. */
    var asked = false

    fun prefs(context: android.content.Context): android.content.SharedPreferences =
        context.getSharedPreferences("dore_home", android.content.Context.MODE_PRIVATE)

    /**
     * Home belongs to one account: what another one left on this phone is removed (Bru, 22 Dec). Returns whether this
     * account's last answer about what is open for them is known here.
     */
    fun use(context: android.content.Context, uid: String?): Boolean {
        val p = prefs(context)
        if (uid == null || p.getString("uid", null) != uid) {
            clear(context)
            if (uid != null) p.edit().putString("uid", uid).apply()
        }
        look = look ?: p.getString("look", null)?.let(Api::lookOf)
        look?.let(::apply)
        PlanGate.load = Api::details
        PlanGate.send = Api::saveDetails
        return look != null
    }

    fun clear(context: android.content.Context) {
        posts = null; more = null; unread = 0; hasActivity = false; look = null; keywords = emptyList(); locked = false; asked = false
        prefs(context).edit().clear().apply()
        DockFilter.tag = null
        app.smartconvo.ui.InkGate.settings = null
        PlanGate.reset()
        Seen.clear()
    }

    /** Asks the server what is open and how Home looks, and keeps the answer for the next time dore opens. */
    suspend fun refreshLook(context: android.content.Context): HomeLook? {
        val l = runCatching { Api.look() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() ?: return null
        look = l
        Api.lastLookRaw?.let { prefs(context).edit().putString("look", it).apply() }
        apply(l)
        return l
    }

    private fun apply(l: HomeLook) {
        app.smartconvo.ui.MotionGate.settings = l.motion; app.smartconvo.ui.MotionGate.chat = l.chat
        val p = l.plan
        PlanGate.gate = p.gate; PlanGate.details = p.details; PlanGate.community = p.community; PlanGate.previewPosts = p.previewPosts
    }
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
internal fun fileMeta(f: PostFile): String = listOfNotNull(homeSize(f.size), f.pages?.let { if (it == 1) "1 page" else "$it pages" }).joinToString(" · ")

/** A file name with its extension, for adding a downloaded file to My Space. */
internal fun nameWithExt(name: String, mime: String?): String {
    val ext = when (mime) {
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; else -> "bin"
    }
    val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80).ifEmpty { "File" }
    return if (clean.lowercase().endsWith(".$ext")) clean else "$clean.$ext"
}

internal fun homeSize(bytes: Long): String = if (bytes < 1_000_000) "${(bytes / 1024).coerceAtLeast(1)} KB" else "%.1f MB".format(bytes / 1_000_000.0)

/** "notes · 1.2 MB · 14 pages" */
private fun metaLine(p: Publication): String = listOfNotNull(p.category.takeIf { it.isNotBlank() }, homeSize(p.size), p.pages?.let { "$it pages" }).joinToString(" · ")

/** The upload's hashtags: the reader's own first, then the cloud's picks (older uploads: its search words). */
private fun tagsOf(h: HomePost): List<String> = (h.matched + h.p.hashtags.ifEmpty { h.p.keywords }).distinct().take(4)

/** Why an upload is on Home: the first of the reader's hashtags it carries. */
private fun reasonFor(matched: List<String>): String = matched.firstOrNull()?.let { Keywords.tag(it) } ?: "New"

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
    val prefs = remember { HomeCache.prefs(context) }
    val scope = rememberCoroutineScope()
    val keywords = vm.keywords
    // Start from what Home showed last (this run, else saved on the phone), never from an empty screen.
    val start = remember {
        HomeCache.posts ?: prefs.getString("feed", null)?.let { raw ->
            val page = Api.postsOf(raw)
            HomeCache.more = page.next; HomeCache.locked = page.locked
            page.items.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }
        }?.takeIf { !PlanGate.homeLocked || it.size <= PlanGate.previewPosts } // saved while Home was open: not for a locked one
    }
    var posts by remember { mutableStateOf(start.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(!start.isNullOrEmpty()) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var unread by remember { mutableIntStateOf(HomeCache.unread) }
    var hasActivity by remember { mutableStateOf(HomeCache.hasActivity) }
    var picking by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(HomeCache.more) }
    var detail by remember { mutableStateOf<HomePost?>(null) }
    var detailFile by remember { mutableIntStateOf(0) } // the file its sheet opens on
    // One filter at a time: one of the reader's keywords (an edge keyword or a tag on a post). Round 1: it shows in
    // the dock's centre pill as "#Tag ×"; tap the pill, the × at the top or the same tag again to clear it.
    var filter by DockFilter::tag
    // The bulb (Useful) and Repost (round 1): which ones I gave, and the cloud's latest counts ("useful:<id>").
    var useful by remember { mutableStateOf(prefs.getStringSet("useful", emptySet()).orEmpty()) }
    var reposted by remember { mutableStateOf(prefs.getStringSet("reposted", emptySet()).orEmpty()) }
    val counts = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
    var look by remember { mutableStateOf(HomeCache.look ?: prefs.getString("look", null)?.let(Api::lookOf) ?: HomeLook()) }
    // Home before the details (Bru, 22 Dec): pick hashtags, look at the first posts, then "Open your feed".
    val homeLocked = PlanGate.homeLocked
    var ended by remember { mutableStateOf(HomeCache.locked) }
    LaunchedEffect(look.ink) { app.smartconvo.ui.InkGate.settings = look.ink }
    // Before the details the posts are only to look at: opening one, a file, Useful, Repost and Save ask for them.
    fun gated(go: () -> Unit) = PlanGate.gated(go)
    val ink = appInk()

    // One load on open, on pull and when the hashtags change. Everything is asked at once (look, uploads, inbox and
    // the # list); the first page shows the moment it arrives, then the next pages (Console "pages") join it.
    LaunchedEffect(refresh, keywords, homeLocked) {
        if (!Dore.configured) return@LaunchedEffect
        if (homeLocked && keywords.isEmpty()) { // the free posts are counted, so they start after the hashtags are picked
            posts = emptyList(); more = null; ended = false; loaded = true
            HomeCache.refreshLook(context)?.let { look = it }
            if (Keywords.cloud == null) loadHashtags()
            return@LaunchedEffect
        }
        if (refresh == 0 && keywords == HomeCache.keywords && HomeCache.posts != null && !(HomeCache.locked && !homeLocked)) return@LaunchedEffect // fresh this run
        error = null
        scope.work({ busy = it }, { error = it }) {
            coroutineScope {
                val lookJob = async { HomeCache.refreshLook(context) }
                // With no hashtags picked: every post, newest first. An older cloud refuses that, and then it is what's popular.
                val first = async {
                    try { Api.posts(keywords, null, look.pageSize) } catch (e: ApiError) { if (keywords.isEmpty() && e.code == 422) null else throw e }
                }
                val inbox = async { runCatching { Api.inbox() }.getOrNull() }
                launch { lookJob.await()?.let { look = it } }
                launch { inbox.await()?.let { unread = it.unread; HomeCache.unread = it.unread; hasActivity = it.show; HomeCache.hasActivity = it.show } }
                if (Keywords.cloud == null) launch { loadHashtags() }
                Saves.refresh()
                // What I marked, so a new phone lights the right icons (an older cloud has no /me/marks: keep the phone's).
                launch {
                    runCatching { Api.marks() }.getOrNull()?.let { m ->
                        useful = m.useful; reposted = m.repost
                        prefs.edit().putStringSet("useful", m.useful).putStringSet("reposted", m.repost).apply()
                    }
                }

                fun show(list: List<HomePost>) {
                    posts = list.distinctBy { it.p.id }.sortedByDescending { it.p.publishedAt.orEmpty() }
                    loaded = true
                    HomeCache.posts = posts; HomeCache.more = more; HomeCache.keywords = keywords; HomeCache.locked = ended
                }

                val page = first.await()
                if (page == null) {
                    val d = runCatching { Api.discover("all") }.getOrNull()
                    more = null; ended = false
                    show((d?.popular.orEmpty() + d?.verifiedNew.orEmpty()).map { HomePost(Seen.keep(it), "Popular this week") })
                    prefs.edit().remove("feed").apply()
                    return@coroutineScope
                }
                Api.lastPostsRaw?.let { prefs.edit().putString("feed", it).apply() }
                val got = page.items.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }.toMutableList()
                // Pulled down with posts on screen: only what is newer goes in above them, so nothing jumps and the older
                // pages stay. Posts taken down since then leave. A whole new page (a long time away) starts over instead.
                val here = posts
                val oldest = got.lastOrNull()?.p?.publishedAt
                if (refresh > 0 && keywords == HomeCache.keywords && !page.locked && oldest != null && here.any { h -> got.any { it.p.id == h.p.id } }) {
                    show(got + here.filter { (it.p.publishedAt ?: "") < oldest })
                    return@coroutineScope
                }
                more = page.next; ended = page.locked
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
    // A hashtag changes the posts in steps: the old ones fade out, grey shapes hold the page, the new ones fade in over
    // them. [applied] is the filter the page shows, so there are never two lists on it, however fast someone taps.
    var applied by remember { mutableStateOf(filter) }
    val shown = remember(posts, applied) { applied?.let { f -> posts.filter { matches(it, f) } } ?: posts }
    val list = rememberLazyListState()
    val postsShow = remember { androidx.compose.animation.core.Animatable(1f) }
    val still = app.smartconvo.ui.LocalReduceMotion.current
    LaunchedEffect(filter) {
        if (applied == filter && postsShow.value == 1f) return@LaunchedEffect
        if (!still) postsShow.animateTo(0f, tween(150))
        applied = filter
        list.scrollToItem(0)
        if (still) postsShow.snapTo(1f) else { kotlinx.coroutines.delay(190); postsShow.animateTo(1f, tween(260)) }
    }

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
            if (postsShow.value < 1f) Column(
                Modifier.fillMaxSize().clipToBounds().graphicsLayer { alpha = 1f - postsShow.value }
                    .padding(horizontal = look.sideDp.coerceAtLeast(EDGE_GUTTER_DP).dp).padding(top = with(density) { (statusPx + barPx).toDp() } + 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (look.postBox == "lines") 0.dp else look.gapDp.dp),
            ) { repeat(4) { PlaceholderCard(look, ink) } }
            LazyColumn(
                // The posts follow the finger and slide back when the new ones are in (Bru, 22 Dec: make it smooth).
                Modifier.fillMaxSize().graphicsLayer { translationY = pullState.distanceFraction.coerceIn(0f, 1.3f) * look.pullDp.dp.toPx(); alpha = postsShow.value }.nestedScroll(headWatch),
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
                    EndText("Pick your hashtags", if (homeLocked) "Home shows the newest posts for the ones you choose."
                        else if (posts.isEmpty()) "Tap # at the top to choose what Home shows. There are no posts yet."
                        else "Tap # at the top to choose what Home shows. Until then, here is every post, newest first.", ink, boxed = true) { picking = true }
                }
                items(shown, key = { "p:" + it.p.id }) { h ->
                    FeedCard(
                        h, look, ink, keywords = keywords,
                        marks = CardMarks(h.p.id in useful, countOf(h.p, "useful"), h.p.id in reposted, countOf(h.p, "repost")),
                        inFocus = look.focusBorder && h.p.id in onScreen, lit = h.p.id in (if (look.litBy == "top") onScreen.take(1) else onScreen),
                        onOpen = { gated { detail = h; detailFile = 0 } }, onSource = if (PlanGate.communityLocked && !homeLocked) null else ({ gated { host.open("community", h.p.communityId) } }),
                        onTag = { t -> filter = if (filter == t) null else t },
                        onFile = { f -> gated { detail = h; detailFile = f.index } }, onSave = { f -> gated { Saves.toggle(h.p, f) } },
                        onUseful = { gated { toggleMark(h.p, "useful") } }, onRepost = { gated { toggleMark(h.p, "repost") } },
                    )
                }
                if (loaded && shown.isEmpty() && applied != null) item(key = "none") {
                    EndText("No files match \"$applied\" yet.", "Tap the tag in the dock to show all documents.", ink, boxed = true) { filter = null }
                }
                // Hashtags are picked and nothing carries them yet: say so, never a blank page.
                if (loaded && !busy && keywords.isNotEmpty() && posts.isEmpty() && applied == null && error == null && !(homeLocked && ended)) item(key = "empty") {
                    EndText("No posts yet", "New posts with your hashtags show here. Tap # to pick more.", ink) { picking = true }
                }
                if (more != null && shown.isNotEmpty()) item(key = "more") {
                    if (more == failedAt) EndText("Couldn't load more", "Tap to try again.", ink, boxed = true) { failedAt = null }
                    else LoadingMore(ink, "Loading more documents…")
                }
                else if (homeLocked && ended) item(key = "open") {
                    // The end of the free posts: the panel comes up by itself once, and this stays to bring it back.
                    LaunchedEffect(Unit) { if (shown.isNotEmpty() && !HomeCache.asked) { HomeCache.asked = true; PlanGate.ask = true } }
                    EndText("Open your feed", if (shown.isEmpty()) "You have seen your free posts. Give a few details to see the ones for these hashtags."
                        else "Give a few details to see the rest.", ink, boxed = true) { PlanGate.ask = true }
                }
                else if (shown.isNotEmpty() && look.showEnd) item(key = "end") { EndText("You're all caught up", "Tap # to pick more hashtags and see more uploads.", ink) }
                error?.let { e -> item(key = "err") { Status(e, true) } }
            }
        }

        // The reader's keywords at both edges, lit for the posts on screen (prototype "edge LEDs").
        // They fade out while a panel is up, so they never stand beside it.
        if (look.keywordChips && keywords.isNotEmpty()) androidx.compose.animation.AnimatedVisibility(
            app.smartconvo.ui.BehindPanel.open == 0, Modifier.zIndex(2f), enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
        ) { EdgeKeywords(
            // The one that is the filter shows in the dock instead, and comes back here when it is cleared.
            keywords.filterNot { it.equals(filter, true) }, lit, look, ink, dots = look.edgeDots,
            topPx = headBottomPx, bottomPx = dockPx, onTap = { k -> filter = if (filter == k) null else k },
        ) }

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
                        // Not everybody has an Activity (Bru, 22 Dec): people who post, and people who asked something.
                        if (hasActivity) Box {
                            PlaceAction(R.drawable.nk_bell, "Activity") { host.open("activity", "") }
                            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).clip(CircleShape).background(app.smartconvo.ui.Gold))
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
        app.smartconvo.ui.Panel(
            onDismissRequest = { detail = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            DetailSheet(
                h, detailFile, look, host, ink,
                marks = CardMarks(h.p.id in useful, countOf(h.p, "useful"), h.p.id in reposted, countOf(h.p, "repost")),
                onUseful = { toggleMark(h.p, "useful") }, onRepost = { toggleMark(h.p, "repost") },
                open = { r, id -> detail = null; host.open(r, id) },
            )
        }
    }

    if (picking) app.smartconvo.ui.Panel(
        onDismissRequest = { picking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { KeywordPicker(vm.keywords, Modifier.padding(horizontal = 20.dp), onDone = { vm.updateKeywords(it); picking = false }) }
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

/** What the reader gave a post: the bulb (Useful) and Repost with their counts. */
private data class CardMarks(val useful: Boolean, val usefulCount: Int, val reposted: Boolean, val repostCount: Int)

/**
 * A post (round 1, Master 20 Dec): boxless. A bigger author row (initials, name, then time and hashtags under it),
 * the title and description, then one row per file (type tag, name, size) with dotted lines between them (a post
 * carries up to 5 files), then the bulb (Useful) and Repost with their counts. Each file has its own bookmark (Bru,
 * 21 Dec: files are saved, never posts). Tap a file for its details, or the post for all of them.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FeedCard(
    h: HomePost, look: HomeLook, ink: FeedInk, keywords: List<String>, marks: CardMarks, inFocus: Boolean, lit: Boolean,
    onOpen: () -> Unit, onSource: (() -> Unit)?, onTag: (String) -> Unit, onFile: (PostFile) -> Unit, onSave: (PostFile) -> Unit,
    onUseful: () -> Unit, onRepost: () -> Unit,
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
        // Who posted it on the left, when on the right (Bru, 22 Dec). No small pictures.
        if (look.showSource || look.showDate || look.showVerified || look.showPinned) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).then(if (onSource == null) Modifier else Modifier.pressable(label = "Open ${p.communityName}", onClick = onSource)).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                if (look.showSource) Text(p.communityName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink.text, modifier = Modifier.weight(1f, fill = false))
                if (look.showVerified) Verified(p.verified)
            }
            if (look.showPinned && p.pinnedUntil != null) Text("Pinned", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ink.text, modifier = Modifier.padding(start = 10.dp))
            if (look.showDate) Text(ago(p.publishedAt), fontSize = 12.5.sp, color = ink.muted, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
        }
        if (look.showReason) Text(h.reason, fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(top = 6.dp))
        // The headline (22 Dec design): what the person wrote about the post, or its name when they wrote nothing. The
        // files' own names are under it, so nothing is said twice.
        Text(if (p.description.isBlank() || look.descLines == 0) androidx.compose.ui.text.AnnotatedString(p.title) else marked(p.description, if (look.markKeywords) keywords else emptyList(), ink.text),
            fontFamily = app.smartconvo.ui.Headline, fontSize = look.headlineSp.sp, lineHeight = (look.headlineSp * 1.12f).sp, fontWeight = FontWeight.Bold, color = ink.text,
            maxLines = look.descLines.coerceAtLeast(4), overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        // The files: no grey box (round 1). A dotted line between the post's text and its first file and between files
        // (Master, 20 Dec: it didn't show before), in a grey dark enough to see; the solid light line stays between posts.
        Column(Modifier.padding(top = 8.dp)) {
            val files = filesOf(p)
            val f = files.first()
            // Several files show as one big number (Bru, 22 Dec): a tap opens them all from the bottom, and the post
            // never changes size. One file shows its name, type, pages and a bookmark.
            if (files.size > 1) Row(
                Modifier.fillMaxWidth().pressable(label = "Open ${files.size} files") { onFile(f) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${files.size}", fontFamily = app.smartconvo.ui.Headline, fontWeight = FontWeight.Bold, fontSize = 46.sp, lineHeight = 46.sp, color = ink.text)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("files", fontFamily = app.smartconvo.ui.Headline, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp, color = ink.text)
                    Text(if (files.size == 2) "${files[0].name}, ${files[1].name}" else "${f.name} and ${files.size - 1} more", fontSize = 13.sp, lineHeight = 17.sp, color = ink.muted, modifier = Modifier.padding(top = 2.dp))
                }
                Icon(painterResource(R.drawable.nk_next), null, Modifier.size(20.dp), tint = ink.muted)
            }
            else Box(Modifier.pressable(label = "Details of ${f.name}") { onFile(f) }) {
                FileRow(p.kind, f, look, ink, named = f.name.trim() != p.title.trim() || (p.description.isNotBlank() && look.descLines > 0)) {
                    if (look.showBookmark && !f.gone) FxAction(Fx.SAVE, Saves.has(p.id, f.index), null, look, ink, p.id, what = f.name) { onSave(f) }
                }
            }
        }
        // The one line left on a post: between its files and its buttons.
        if (look.fileDots) DottedLine(ink.strong)
        // No hashtag chips on the post (Master, 20 Dec); the post sheet shows them.
        if (look.showCharCount) Text("${p.title.length + p.description.length}/300", fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(top = 8.dp))
        // Only Useful and Repost (Master, 20 Dec): the heart (it did the same as Useful), the comment icon and
        // the down arrow are gone, whatever Console's old show_loved / show_ask / show_file say. They sit
        // together at the left; the bookmark is on each file.
        Row(Modifier.padding(top = 4.dp).fillMaxWidth().offset(x = (-7).dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (look.showUseful) FxAction(Fx.USEFUL, marks.useful, if (look.showCounts) marks.usefulCount else null, look, ink, p.id, onClick = onUseful)
            if (look.showRepost) FxAction(Fx.REPOST, marks.reposted, if (look.showCounts) marks.repostCount else null, look, ink, p.id, onClick = onRepost)
        }
    }
}

/** One file of a post: its name, then its type, pages and comments. */
@Composable
private fun FileRow(kind: String, f: PostFile, look: HomeLook, ink: FeedInk, named: Boolean = true, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            // The headline is the file's name when nothing was written about it: then it isn't said twice.
            if (named) Text(f.name, fontFamily = app.smartconvo.ui.Headline, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 20.sp, color = ink.text)
            val facts = if (f.gone) GONE else listOfNotNull(if (look.showTypeTag) extOf(kind, f.mime) else null, f.pages?.let { if (it == 1) "1 page" else "$it pages" }, if (f.comments > 0) count(f.comments, "comment") else null).joinToString(" · ")
            if (f.gone || look.showFileSize) Text(facts, fontSize = 13.sp, color = ink.muted, modifier = Modifier.padding(top = 2.dp))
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
private fun FxAction(kind: Fx, on: Boolean, count: Int?, look: HomeLook, ink: FeedInk, seedKey: String, what: String = "", onClick: () -> Unit) {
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
    val tint = if (look.fxTint == "colour") runCatching { Color(android.graphics.Color.parseColor(look.fxHex)) }.getOrDefault(ink.text) else if (kind == Fx.USEFUL) app.smartconvo.ui.Lit else ink.text
    val ring = if (kind == Fx.REPOST && look.fxTint != "colour") ink.muted else tint
    val label = when (kind) {
        Fx.USEFUL -> if (on) "Useful, tap to take back" else "Useful"
        Fx.REPOST -> if (on) "Reposted, tap to take back" else "Repost"
        Fx.SAVE -> (if (on) "Remove the bookmark on" else "Bookmark") + " $what"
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
                tint = if (kind == Fx.USEFUL && on && look.fxTint != "colour") app.smartconvo.ui.Lit else ink.text,
            )
        }
        if (count != null) Text("$count", fontSize = 11.sp, color = ink.muted, modifier = Modifier.padding(start = 4.dp))
    }
}

/** Boxes: rounded box with a border. Lines: full width, no box and no fill, one hairline under the post (ink when lit). */
private fun postFrame(look: HomeLook, shape: RoundedCornerShape, bg: Color, edge: Color, line: Color): Modifier =
    if (look.postBox == "boxes") Modifier.clip(shape).background(bg).border(1.dp, edge, shape)
    else Modifier // no line between posts (Bru, 22 Dec): space parts them, and the one line left is above the buttons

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
 * The post sheet: the author row (tap opens the community), the description and hashtags, the post's files with the
 * details of the one picked ([PostFiles]: Read, Save, and Download when the owner allows it), then the bulb and Repost.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailSheet(
    h: HomePost, start: Int, look: HomeLook, host: CommunitiesHost, ink: FeedInk, marks: CardMarks,
    onUseful: () -> Unit, onRepost: () -> Unit, open: (String, String) -> Unit,
) {
    val p = h.p
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(Modifier.fillMaxWidth().pressable(label = "Open ${p.communityName}") { open("community", p.communityId) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.communityName, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    Verified(p.verified)
                }
                Text(ago(p.publishedAt), fontSize = 12.sp, color = Muted)
            }
        }
        if (p.description.isNotBlank()) Text(p.description, fontSize = 15.sp, lineHeight = 21.sp, color = TextHi, modifier = Modifier.padding(top = 12.dp))
        val tags = tagsOf(h)
        if (tags.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { t -> Text(Keywords.tag(t), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) }
        }
        PostFiles(host, p, Modifier.padding(top = 16.dp), start) { file -> open("read", "${p.id}|$file") }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().offset(x = (-7).dp), verticalAlignment = Alignment.CenterVertically) {
            FxAction(Fx.USEFUL, marks.useful, if (look.showCounts) marks.usefulCount else null, look, ink, p.id, onClick = onUseful)
            FxAction(Fx.REPOST, marks.reposted, if (look.showCounts) marks.repostCount else null, look, ink, p.id, onClick = onRepost)
        }
    }
}

@Composable
internal fun SheetButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
