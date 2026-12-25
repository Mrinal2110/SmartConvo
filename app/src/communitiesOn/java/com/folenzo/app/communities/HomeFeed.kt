package com.folenzo.app.communities

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folenzo.app.R
import com.folenzo.app.ui.Bar
import com.folenzo.app.ui.Card
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.CountBadge
import com.folenzo.app.ui.DockFilter
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalDockSpace
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.PlaceAction
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.Serif
import com.folenzo.app.ui.Settle
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.edged
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Home (Bru 18 Dec): his monochrome file feed ("ARCHIVE" prototype, renamed for folenzo in
 * project files experiments/home-feed/folenzo-home-feed.html) replaced the 3D deck, which is deleted.
 *
 * Since 19 Dec (Bru) Home shows only uploads that carry one of the reader's hashtags (cloud /posts), not uploads
 * from who they follow (those reach the Following tab and the inbox). With no hashtags picked yet it shows what is
 * new from everyone and asks the reader to pick some with #.
 *
 * A plain scroll that stops where the finger leaves it. The top bar (# hashtags, folenzo., bell) hides after a
 * short scroll down and slides back on a small scroll up. Each post has its own hashtags beside it (PostTags.kt), and a
 * line parts it from the next. The next page loads just before the end ("Loading more").
 * Every part is switched and sized in admin panel > App look (cloud config/home).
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
    /** My own @username, so my posts are known as mine. */
    var username: String? = null
    var hasActivity = false // whether the bell shows at all
    var look: HomeLook? = null
    var keywords: List<String> = emptyList()
    /** None of their hashtags has a post yet, so Home shows every post. */
    var every = false
    /** The posts end because the rest waits for the person's details. */
    var locked = false
    /** "Open your feed" came up by itself at the end of the free posts, once each time folenzo runs. */
    var asked = false

    fun prefs(context: android.content.Context): android.content.SharedPreferences =
        context.getSharedPreferences("folenzo_home", android.content.Context.MODE_PRIVATE)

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
        username = p.getString("me", null)
        look = look ?: p.getString("look", null)?.let(Api::lookOf)
        look?.let(::apply)
        PlanGate.load = Api::details
        PlanGate.send = Api::saveDetails
        return look != null
    }

    fun clear(context: android.content.Context) {
        posts = null; more = null; unread = 0; hasActivity = false; look = null; username = null; keywords = emptyList(); every = false; locked = false; asked = false
        prefs(context).edit().clear().apply()
        PostViews.clear()
        DockFilter.tag = null
        PlanGate.reset()
        PostActs.forget()
        Seen.clear()
        You.clear()
    }

    /** Asks the server what is open and how Home looks, and keeps the answer for the next time folenzo opens. */
    suspend fun refreshLook(context: android.content.Context): HomeLook? {
        val l = runCatching { Api.look() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() ?: return null
        look = l
        Api.lastLookRaw?.let { prefs(context).edit().putString("look", it).apply() }
        apply(l)
        BackFiles.prepare(context, l.back, com.folenzo.app.ui.Colors.p.dark)
        return l
    }

    private fun apply(l: HomeLook) {
        com.folenzo.app.ui.MotionGate.settings = l.motion
        val p = l.plan
        PlanGate.gate = p.gate; PlanGate.details = p.details; PlanGate.previewPosts = p.previewPosts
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
        m == "image/jpeg" -> "JPEG"; m == "image/png" -> "PNG"; m == "image/webp" -> "WEBP"; m == "image/gif" -> "GIF"; m == "text/html" -> "HTML"; m == "text/x-python" -> "PY"; m.endsWith("/javascript") -> "JS"; m == "text/css" -> "CSS"; m == "text/markdown" -> "MD"; m == "application/json" -> "JSON"; m.startsWith("image/") -> "IMAGE"
        else -> kind.uppercase().take(5).ifBlank { "FILE" }
    }
    return e
}

/** A post's files, main file first; an older cloud (no list) or a text update is one file. */
internal fun filesOf(p: Publication): List<PostFile> = p.files.ifEmpty { listOf(PostFile(0, p.title, p.mime, p.size, p.pages)) }

/** PowerPoint files, to edit and to show. */
internal const val PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
internal const val PPSX = "application/vnd.openxmlformats-officedocument.presentationml.slideshow"

/** The ending a file of this type has, as the cloud's own list (rules.MIME) has it. */
internal fun endingOf(mime: String?): String = when (mime) {
    "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; "image/gif" -> "gif"
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
    PPTX -> "pptx"; PPSX -> "ppsx"
    "text/html" -> "html"; "text/x-python" -> "py"; "text/javascript", "application/javascript" -> "js"; "text/css" -> "css"
    "application/json" -> "json"; "text/markdown" -> "md"; else -> "bin"
}

/** A file name with its extension, for adding a downloaded file to My Space. */
internal fun nameWithExt(name: String, mime: String?): String {
    val ext = endingOf(mime)
    val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80).ifEmpty { "File" }
    return if (clean.lowercase().endsWith(".$ext")) clean else "$clean.$ext"
}

internal fun homeSize(bytes: Long): String = if (bytes < 1_000_000) "${(bytes / 1024).coerceAtLeast(1)} KB" else "%.1f MB".format(bytes / 1_000_000.0)

/** The post's own hashtags, the reader's among them first (older uploads: the first of its search words). */
private fun tagsOf(h: HomePost): List<String> = (h.matched + h.p.hashtags.ifEmpty { h.p.keywords.take(4) }).distinct()

/** Why an upload is on Home: the first of the reader's hashtags it carries. */
private fun reasonFor(matched: List<String>): String = matched.firstOrNull()?.let { Keywords.tag(it) } ?: "New"

/** Home's colours: the app's own palette (Bru: one design for the whole app), light or dark with the phone. */
private class FeedInk(val bg: Color, val text: Color, val muted: Color, val elevated: Color, val subtle: Color) {
    val strong = text.copy(alpha = 0.22f)
}

@Composable
private fun appInk(): FeedInk = FeedInk(Card, TextHi, Muted, Card2, Line)


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeFeed(host: CommunitiesHost) {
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
    val roll = remember { RollState() } // the hashtag page
    var more by remember { mutableStateOf(HomeCache.more) }
    var detail by remember { mutableStateOf<HomePost?>(null) }
    var detailFile by remember { mutableIntStateOf(0) } // the file its sheet opens on
    var sharing by remember { mutableStateOf<Publication?>(null) }
    var talking by remember { mutableStateOf<Publication?>(null) }   // its comments are open
    var reporting by remember { mutableStateOf<Publication?>(null) }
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
    // Nobody posted with their hashtags yet: Home shows every post and says so, never a blank page (Mrinal, 23 Dec).
    var every by remember { mutableStateOf(HomeCache.every) }
    // Before the details the posts are only to look at: opening one, a file, Useful, Repost and Save ask for them.
    fun gated(go: () -> Unit) = PlanGate.gated(go)
    val ink = appInk()

    // One load on open, on pull and when the hashtags change. Everything is asked at once (look, uploads, inbox and
    // the # list); the first page shows the moment it arrives, then the next pages (Console "pages") join it.
    LaunchedEffect(refresh, keywords, homeLocked) {
        if (!Folenzo.configured) return@LaunchedEffect
        if (homeLocked && keywords.isEmpty()) { // the free posts are counted, so they start after the hashtags are picked
            posts = emptyList(); more = null; ended = false; loaded = true
            HomeCache.refreshLook(context)?.let { look = it }
            loadHashtags()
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
                launch { loadHashtags() }
                Saves.refresh()
                if (HomeCache.username == null) launch {
                    runCatching { Api.myProfile() }.getOrNull()?.username?.let { HomeCache.username = it; prefs.edit().putString("me", it).apply() }
                }
                // What I marked, so a new phone lights the right icons (an older cloud has no /me/marks: keep the phone's).
                launch {
                    runCatching { Api.marks() }.getOrNull()?.let { m ->
                        useful = m.useful; reposted = m.repost
                        prefs.edit().putStringSet("useful", m.useful).putStringSet("reposted", m.repost).apply()
                    }
                }

                fun show(list: List<HomePost>) {
                    PostActs.fresh()
                    posts = list.distinctBy { it.p.id }.sortedByDescending { it.p.publishedAt.orEmpty() }
                    loaded = true
                    HomeCache.posts = posts; HomeCache.more = more; HomeCache.keywords = keywords; HomeCache.locked = ended; HomeCache.every = every
                }

                var page = first.await()
                every = page != null && page.items.isEmpty() && !page.locked && keywords.isNotEmpty()
                if (every) page = Api.posts(emptyList(), null, look.pageSize)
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
                    val older = Api.posts(if (every) emptyList() else keywords, c, look.pageSize)
                    got += older.items.map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }
                    more = older.next
                    show(got)
                }
            }
        }
    }

    fun matches(h: HomePost, f: String): Boolean = tagsOf(h).any { it.equals(f, true) } || h.matched.any { it.equals(f, true) }
    // A hashtag's posts from the cloud join the ones Home already has, so older ones and ones outside the person's own
    // hashtags show too. Not while Home is locked: its free posts are counted.
    var ofTag by remember { mutableStateOf<List<HomePost>>(emptyList()) }
    var looking by remember { mutableStateOf(false) }
    LaunchedEffect(filter, homeLocked) {
        ofTag = emptyList(); looking = false
        val f = filter ?: return@LaunchedEffect
        if (homeLocked || !Folenzo.configured) return@LaunchedEffect
        looking = true
        val got = try { Api.posts(listOf(f), null, 60) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null } // no connection: the ones Home has still show
        ofTag = got?.items.orEmpty().map { (p, m) -> HomePost(Seen.keep(p), reasonFor(m), m) }
        looking = false
    }
    val list = rememberLazyListState()
    // The one code pin that runs on Home (CodeCard).
    val scene = rememberCoroutineScope()
    val stage = remember { CodeStage(scene, list) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(0)
    stage.density = density
    stage.load = { r -> r.load(context, measurer, density, host); if (r.file.shown != null) scene.launch { runCatching { Api.view(r.p.id, r.f.index) } } }
    androidx.compose.runtime.DisposableEffect(stage) { onDispose { stage.clear() } }
    // The first box takes the phone almost a second, so its parts are read before anybody taps.
    val pins = posts.any { isCodePin(it.p) }
    if (pins) LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) } } }
    // Somebody's page, opened from its link.
    LaunchedEffect(Arrived.person, homeLocked) {
        val who = Arrived.person ?: return@LaunchedEffect
        if (homeLocked) { gated {}; return@LaunchedEffect }
        Arrived.person = null
        host.open("person", who)
    }
    // An alert about a comment opens the post at that comment.
    LaunchedEffect(Arrived.comment, homeLocked) {
        val (at, notice) = Arrived.comment ?: return@LaunchedEffect
        if (homeLocked) { gated {}; return@LaunchedEffect }
        androidx.compose.runtime.snapshotFlow { host.vm.pendingPlace }.first { it == null } // the page before this one has gone
        Arrived.comment = null
        host.open("read", at)
        if (notice != null) runCatching { Api.readNotice(notice) }
    }
    // The post somebody's link opened stands first until Home is opened again.
    var linked by remember { mutableStateOf<HomePost?>(null) }
    LaunchedEffect(Arrived.post, homeLocked) {
        val id = Arrived.post ?: return@LaunchedEffect
        if (homeLocked) { gated {}; return@LaunchedEffect } // it opens once the details are given
        try { linked = HomePost(Seen.keep(Api.publication(id)), "From a link"); filter = null; list.scrollToItem(0) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { com.folenzo.app.ui.UndoNote.show(if (e is ApiError && e.code in 403..404) "This post isn't here any more" else "Couldn't open the post. Try the link again") }
        Arrived.post = null
    }
    val still = com.folenzo.app.ui.LocalReduceMotion.current
    // After the last post of the person's own hashtags: new ones from other hashtags, a page at a time.
    var others by remember { mutableStateOf<List<HomePost>>(emptyList()) }
    var othersNext by remember { mutableStateOf<String?>(null) }
    fun postsFor(f: String?): List<HomePost> = (
        if (f == null) listOfNotNull(linked) + posts.filter { it.p.id != linked?.p?.id } else ((posts + others).filter { matches(it, f) } + ofTag).distinctBy { it.p.id }.sortedByDescending { it.p.publishedAt.orEmpty() }
        ).filter { it.p.id !in PostActs.deleted }
    // A hashtag changes the posts without leaving the page (round 4): it feels like scrolling on. The posts out of sight
    // change first, then the page glides on to the first one that has the hashtag. When the post being read has it, that
    // one stays where it is and the others close up around it. Taking the hashtag off keeps the post being read.
    // [applied] is the hashtag the page shows; [heldPost] is the post whose hashtag was tapped; [bridge] is what the page
    // holds while it glides.
    var applied by remember { mutableStateOf(filter) }
    var heldPost by remember { mutableStateOf<String?>(null) }
    var bridge by remember { mutableStateOf<List<HomePost>?>(null) }
    // Where Home stood when one hashtag was opened: closing it goes back there.
    var leftAt by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var onScreen by remember { mutableStateOf<List<HomePost>>(emptyList()) }
    val before = if (Folenzo.configured && loaded && (keywords.isEmpty() || (every && filter == null && posts.isNotEmpty()))) 1 else 0 // the "Pick your hashtags" row, or the one that says theirs have no posts
    if (applied != filter && bridge == null) {
        val next = postsFor(filter)
        val keys = next.map { "p:" + it.p.id }
        val seen = list.layoutInfo.visibleItemsInfo
        val room = with(density) { 90.dp.toPx() }
        val stay = heldPost?.takeIf { it in keys && seen.any { r -> r.key == it } }
            ?: seen.firstOrNull { r -> r.key in keys && r.offset + r.size > room }?.key
        val lastSeen = seen.lastOrNull { r -> onScreen.any { "p:" + it.p.id == r.key } }?.key
        val back = leftAt?.takeIf { filter == null }?.let { (k, off) -> keys.indexOf(k).takeIf { it >= 0 }?.to(off) }
        if (filter == null) leftAt = null
        if (back != null) { list.requestScrollToItem(before + back.first, back.second); applied = filter }
        else if (stay == null && lastSeen != null && next.isNotEmpty() && !still) {
            val top = onScreen.take(onScreen.indexOfFirst { "p:" + it.p.id == lastSeen } + 1)
            bridge = top + next.filter { n -> top.none { it.p.id == n.p.id } }
        } else {
            if (stay != null) list.requestScrollToItem(before + keys.indexOf(stay), -seen.first { it.key == stay }.offset) else list.requestScrollToItem(0)
            applied = filter
        }
        heldPost = null
    }
    LaunchedEffect(bridge) {
        val all = bridge ?: return@LaunchedEffect
        val first = postsFor(filter).firstOrNull()?.p?.id
        val to = all.indexOfFirst { it.p.id == first }
        try { if (to >= 0) list.glideTo(before + to) }
        finally {
            list.requestScrollToItem(before)
            applied = filter; bridge = null
        }
    }
    val shown = bridge ?: remember(posts, ofTag, applied, linked, PostActs.deleted.size) { postsFor(applied) }
    val extra = remember(shown, others, applied, bridge, PostActs.deleted.size) {
        if (applied != null || bridge != null) emptyList() else { val have = shown.mapTo(HashSet()) { it.p.id }; others.filter { it.p.id !in have && it.p.id !in PostActs.deleted } }
    }
    val onPage = remember(shown, extra) { shown + extra }
    androidx.compose.runtime.SideEffect { onScreen = onPage }
    LaunchedEffect(onPage) { stage.onHome(onPage.mapTo(HashSet()) { it.p.id }) }
    // Home's own icon in the bar: to the newest post, and with the next tap back to the one being read.
    var readAt by remember { mutableStateOf<Pair<Any, Int>?>(null) }
    LaunchedEffect(DockFilter.homeTaps) {
        if (DockFilter.homeTaps == 0) return@LaunchedEffect
        val far = list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > with(density) { 80.dp.toPx() }
        val from = readAt
        if (far) {
            readAt = list.layoutInfo.visibleItemsInfo.firstOrNull()?.key?.let { it to list.firstVisibleItemScrollOffset }
            if (still) list.scrollToItem(0) else list.glideTo(0)
        } else if (from != null) {
            readAt = null
            val i = onScreen.indexOfFirst { "p:" + it.p.id == from.first }
            val at = before + i + if (i >= shown.size) 1 else 0 // past the line where the other hashtags begin
            if (i >= 0) { if (still) list.scrollToItem(at, from.second) else list.glideTo(at, from.second) }
        }
    }
    var headHidden by remember { mutableStateOf(false) }
    // A post on its way out: Home goes to its top, where the slim line is. Then the post takes the line's place.
    LaunchedEffect(Posting.now) { if (Posting.now != null && Posting.state == Posting.State.GOING) { filter = null; headHidden = false; list.scrollToItem(0) } }
    LaunchedEffect(Posting.made) {
        val p = Posting.made ?: return@LaunchedEffect
        if (posts.none { it.p.id == p.id }) posts = listOf(HomePost(p, "New")) + posts
    }

    // The top bar: hides once the feed has scrolled hide_after_dp down, back on a show_again_dp scroll up or near
    // the top (prototype setupCollapsibleHeader). It slides with an even 260 ms ease, never half-way.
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
    val barPx = with(density) { com.folenzo.app.ui.BAR_HEIGHT.roundToPx() } // the top bar's height
    // The prototype's ease-out (cubic-bezier .22,1,.36,1), 320 ms: quick to start, soft to land.
    val barShown by animateFloatAsState(if (headHidden) 0f else 1f, tween(320, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)), label = "bar")
    val statusPx = WindowInsets.statusBars.getTop(density)
    val headBottomPx = statusPx + barPx * barShown
    val footPx = WindowInsets.navigationBars.getBottom(density)
    androidx.compose.runtime.SideEffect { stage.top = statusPx; stage.foot = footPx; stage.headLow = headBottomPx; stage.still = still }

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
            val got = try { Api.posts(if (every) emptyList() else keywords, cur, look.pageSize) }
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

    // The person's own hashtags have ended: ask for every post, and keep the ones Home doesn't have yet.
    val canGoOn = loaded && applied == null && more == null && !every && !homeLocked && keywords.isNotEmpty() && shown.isNotEmpty() && Folenzo.configured
    var othersOf by remember { mutableStateOf<Pair<List<String>, Int>?>(null) } // what [others] was asked for
    LaunchedEffect(nearEnd, canGoOn, keywords, refresh, others.size, busy) {
        if (!nearEnd || !canGoOn || busy) return@LaunchedEffect
        val fresh = othersOf != keywords to refresh
        if (!fresh && othersNext == null) return@LaunchedEffect
        var at = if (fresh) null else othersNext
        val got = if (fresh) ArrayList() else ArrayList(others)
        val had = got.size
        // Most of a page can be posts Home has already, so it looks a few pages further before it rests.
        for (n in 0 until 4) {
            val page = try { Api.posts(emptyList(), at, look.pageSize) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { return@LaunchedEffect }
            val have = (posts + got).mapTo(HashSet()) { it.p.id }
            got += page.items.filter { it.first.id !in have }.map { (p, _) -> HomePost(Seen.keep(p), "New") }
            at = page.next
            if (at == null || got.size - had >= 6) break
        }
        othersOf = keywords to refresh; othersNext = at; others = got
    }

    // The hashtags on the posts (PostTags.kt), and the card a tap on one opens (HashtagCard.kt). Off in the panel ("keyword_chips"): they don't show.
    val motion = remember(list, density) { TagMotion(list, density) }
    LaunchedEffect(motion, still) { motion.run(still) }
    val about = remember { AboutTag() }
    if (!DockFilter.front || roll.up || stage.full) androidx.compose.runtime.SideEffect { about.close() }
    // Switched off in the panel: a Home that shows one hashtag goes back to all of them.
    if (!look.hashtagFilter) androidx.compose.runtime.SideEffect { about.close(); filter = null }
    val moves = remember { HomeMoves() }
    androidx.compose.runtime.SideEffect { motion.top = headBottomPx; motion.foot = footPx + with(density) { 84.dp.toPx() } }
    PostViews.Watch(list, top = { headBottomPx }, foot = { footPx }) { DockFilter.front && !stage.full && !roll.up }
    LaunchedEffect(stage.full) { DockFilter.covered = stage.full }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { DockFilter.covered = false } }
    val postTags = remember(onPage) { onPage.associate { h -> "p:" + h.p.id to tagsOf(h) } }
    val tagsNow by rememberUpdatedState(postTags)
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val icons = remember(look.iconsOn, look.iconSet) { if (look.iconsOn) iconPool(look.iconSet) else emptyList() }
    if (!still) LaunchedEffect(moves, look.iconsEveryMs, icons, life) {
        life.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            moves.run(
                list, look.iconsEveryMs.toLong(), icons,
                tags = { if (!look.keywordChips || filter != null) emptyList() else list.layoutInfo.visibleItemsInfo.mapNotNull { v -> val k = v.key as? String; val t = tagsNow[k]; if (k != null && t != null && t.size > 1 && motion.spot(k).out > 0.7f) k to minOf(t.size, ON_LINE) else null } },
                top = { headBottomPx }, end = { list.layoutInfo.viewportSize.height - footPx - with(density) { 84.dp.toPx() } },
            ) { !DockFilter.front || !com.folenzo.app.ui.nothingOver() || stage.now?.on == true || stage.busy || about.tag != null || roll.up || detail != null || sharing != null || talking != null || reporting != null }
        }
    }
    val onePost: @Composable androidx.compose.foundation.lazy.LazyItemScope.(HomePost) -> Unit = { h ->
        val key = "p:" + h.p.id
        val tags = if (look.keywordChips) postTags[key].orEmpty() else emptyList()
        val run = stage.of(h.p.id)
        // The open card stands over the sides and over the posts below it. On the full screen only it can be reached.
        val over by remember(run) { derivedStateOf { run != null && (run.on || run.high.isRunning) } }
        val seen by remember(h.p.id) { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == "p:" + h.p.id } } }
        val marks = CardMarks(h.p.id in useful, countOf(h.p, "useful"), h.p.id in reposted, countOf(h.p, "repost"))
        // The hashtag that brought this post here goes along, so a subscriber counts for it.
        fun led() = Came.from(h.p, applied ?: h.matched.firstOrNull())
        val acts = PostTaps(
            onUseful = { gated { toggleMark(h.p, "useful") } }, onRepost = { gated { toggleMark(h.p, "repost") } }, onSave = { gated { Saves.toggleAll(h.p) } },
            onShare = { gated { sharing = h.p } }, onComments = { gated { talking = h.p } },
        )
        val code = if (isCodePin(h.p) && filesOf(h.p).none { it.gone }) filesOf(h.p).let { l -> l.firstOrNull { it.index == h.p.mainFile } ?: l.first() } else null
        FeedRow(
            (if (still || stage.busy) Modifier else Modifier.animateItem(tween(200, 100, Settle), tween(300, easing = Settle), tween(150, easing = Settle)))
                .zIndex(if (over) 1f else 0f).then(if (stage.full && run == null) Modifier.clearAndSetSemantics {} else Modifier), over = over,
            line = look.postBox == "lines", spot = if (tags.isEmpty()) null else motion.spot(key),
        ) { FeedCard(
            h, look, ink, keywords = keywords, moves = moves,
            marks = marks, acts = acts,
            tags = if (tags.isEmpty()) null else ({ PostTags(tags, motion.spot(key), away = applied != null, moves, key, if (look.hashtagFilter) ({ tag -> about.open(tag, key) }) else null) }),
            // Something written is a page of its own; a file opens in place.
            onOpen = { gated { led(); if (code != null) stage.tap(h.p, code) else if (h.p.kind == "text") { Seen.keep(h.p); host.open("publication", h.p.id) } else { detail = h; detailFile = h.p.mainFile } } }, onSource = if (h.p.personal) ({ gated { led(); host.open("person", h.p.communityHandle) } }) else ({ gated { led(); host.open("community", h.p.communityId) } }),
            onFile = { f -> gated { led(); if (h.p.kind == "text") { Seen.keep(h.p); host.open("publication", h.p.id) } else { detail = h; detailFile = f.index } } }, onReport = { gated { reporting = h.p } },
            code = if (code == null) null else ({
                CodeCard(stage, h.p, code, awake = seen && DockFilter.front, onTap = { gated { stage.tap(h.p, code) } }) { r ->
                    CodeFoot(h.p, r.f, false, { route, arg -> host.open(route, arg) }, { x -> if (runsCode(endingOf(x.mime))) stage.change(x) else { detail = h; detailFile = x.index } }) { PostActions(h.p, look, ink, marks, acts) }
                }
            }),
        ) }
    }
    val pullState = rememberPullToRefreshState()
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    HashtagRoll(roll, vm, if (look.hashtagFilter) ({ tag -> filter = tag; headHidden = false }) else null)
    androidx.activity.compose.BackHandler(DockFilter.front && stage.now?.on == true) { if (stage.full) stage.back() else stage.shut() }
    androidx.activity.compose.BackHandler(DockFilter.front && about.tag != null) { about.close() }
    Box(Modifier.fillMaxSize().closes(about).onSizeChanged { stage.sized(it.width, it.height) }.background(Bar).graphicsLayer {
        // Home steps aside, gets a little smaller and dims while the hashtag page rolls in.
        val k = roll.at.value
        if (k > 0f && !still) { translationX = size.width * 0.28f * k; val sc = 1 - 0.04f * k; scaleX = sc; scaleY = sc; alpha = 1 - 0.55f * k }
    }) {
        // Pull distance (Console pull_dp) is the trigger threshold; pull to refresh can be switched off in the Console.
        Box(
            Modifier.fillMaxSize().pullToRefresh(
                isRefreshing = pulled && busy, state = pullState, enabled = look.pullRefresh && !stage.full,
                threshold = look.pullDp.dp, onRefresh = { pulled = true; refresh++ },
            ),
        ) {
            if (look.pullRefresh) PullToRefreshDefaults.Indicator(
                state = pullState, isRefreshing = pulled && busy, maxDistance = look.pullDp.dp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = with(density) { headBottomPx.toDp() }).zIndex(2f),
            )
            LazyColumn(
                // The posts follow the finger and slide back when the new ones are in (Bru, 22 Dec: make it smooth).
                Modifier.fillMaxSize().graphicsLayer { translationY = pullState.distanceFraction.coerceIn(0f, 1.3f) * look.pullDp.dp.toPx() }.nestedScroll(headWatch),
                state = list, userScrollEnabled = !stage.full,
                contentPadding = PaddingValues(
                    top = with(density) { (statusPx + barPx).toDp() }, bottom = 96.dp + LocalDockSpace.current,
                ),
                verticalArrangement = Arrangement.spacedBy(if (look.postBox == "lines") 0.dp else look.gapDp.dp),
            ) {
                when {
                    !Folenzo.configured -> item(key = "nc") { FeedRow { EndText("Community isn't connected", "This build has no Community server, so Home has nothing to show.", ink) } }
                    // Grey cards in the feed's shape while the first page comes, not a spinner on a blank screen.
                    !loaded && busy -> items(3, key = { "ph$it" }) { FeedRow { PlaceholderCard(look, ink) } }
                }
                if (Folenzo.configured && keywords.isEmpty() && loaded) item(key = "pick") { FeedRow {
                    EndText("Pick your hashtags", if (homeLocked) "Home shows the newest posts for the ones you choose."
                        else if (posts.isEmpty()) "Tap # at the top to choose what Home shows. There are no posts yet."
                        else "Tap # at the top to choose what Home shows. Until then, here is every post, newest first.", ink, boxed = true) { roll.open() }
                } }
                if (every && loaded && applied == null && posts.isNotEmpty()) item(key = "every") { FeedRow {
                    EndText("No posts for your hashtags yet", "They come first as soon as somebody posts. Until then, here is every post.", ink, boxed = true) { roll.open() }
                } }
                Posting.now?.let { left -> item(key = "posting") { PostingLine(left, still) { Posting.back(); host.open("publish", "") } } }
                items(shown, key = { h -> "p:" + h.p.id }) { h -> onePost(h) }
                if (loaded && shown.isEmpty() && applied != null && !looking) item(key = "none") { FeedRow {
                    EndText("Nothing in ${Keywords.tag(applied.orEmpty())} yet", "Tap it in the bar to show every post.", ink, boxed = true) { filter = null }
                } }
                // Hashtags are picked and nothing carries them yet: say so, never a blank page.
                if (loaded && !busy && Posting.now == null && keywords.isNotEmpty() && posts.isEmpty() && applied == null && error == null && !(homeLocked && ended)) item(key = "empty") { FeedRow {
                    EndText("No posts yet", "New posts show here as soon as somebody posts.", ink) { roll.open() }
                } }
                if (more != null && shown.isNotEmpty()) item(key = "more") { FeedRow {
                    if (more == failedAt) EndText("Couldn't load more", "Tap to try again.", ink, boxed = true) { failedAt = null }
                    else LoadingMore(ink, "Loading more documents…")
                } }
                else if (homeLocked && ended) item(key = "open") { FeedRow {
                    // The end of the free posts: the panel comes up by itself once, and this stays to bring it back.
                    LaunchedEffect(Unit) { if (shown.isNotEmpty() && !HomeCache.asked) { HomeCache.asked = true; PlanGate.ask = true } }
                    EndText("Open your feed", if (shown.isEmpty()) "You have seen your free posts. Give a few details to see the ones for these hashtags."
                        else "Give a few details to see the rest.", ink, boxed = true) { PlanGate.ask = true }
                } }
                else if (shown.isNotEmpty() && (look.showEnd || extra.isNotEmpty())) item(key = "end") { FeedRow { Column {
                    Text(applied?.let { "That's all in ${Keywords.tag(it)}" } ?: "You're all caught up", Modifier.fillMaxWidth().padding(top = 22.dp, bottom = if (extra.isEmpty()) 4.dp else 22.dp), color = ink.muted, fontSize = 12.ds, textAlign = TextAlign.Center)
                    if (extra.isNotEmpty()) Column(Modifier.padding(bottom = 14.dp)) {
                        Text("From other hashtags", fontSize = 15.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = ink.text, modifier = Modifier.semantics { heading() })
                        Text("New posts outside the ${keywords.size} you follow", fontSize = 13.ds, lineHeight = 18.ds, color = ink.muted, modifier = Modifier.padding(top = 2.dp))
                    }
                } } }
                items(extra, key = { h -> "p:" + h.p.id }) { h -> onePost(h) }
                if (extra.isNotEmpty() && othersNext != null) item(key = "more-others") { FeedRow { LoadingMore(ink, "Loading more posts…") } }
                error?.let { e -> item(key = "err") { FeedRow { Status(e, true) } } }
            }
        }

        // The head: the top bar. It slides up out of sight (its bottom edge stays with the shrinking space) and back.
        // It leaves upwards while a code pin takes the whole screen.
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(4f).graphicsLayer { translationY = -stage.grown * size.height }.background(Bar).statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(with(density) { (barPx * barShown).toDp() }).clipToBounds().graphicsLayer { alpha = 0.3f + 0.7f * barShown }) {
                Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true).height(com.folenzo.app.ui.BAR_HEIGHT).padding(horizontal = com.folenzo.app.ui.PLACE_INSET)) {
                    // # opens the hashtag page. An open hashtag is closed in the bar below, the one place for it.
                    Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = if (roll.up && !still) 0f else 1f }) {
                        PlaceAction(R.drawable.nk_hash, "Hashtags", fill = Pill, ink = OnPill) { roll.open() }
                    }
                    com.folenzo.app.ui.BrandTitle(null, Modifier.align(Alignment.Center))
                    // The top bar is #, the name, the bell.
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                        // Not everybody has an Activity (Bru, 22 Dec): people who post, and people who asked something.
                        if (hasActivity) Box {
                            PlaceAction(R.drawable.nk_bell, "Activity") { host.open("activity", "") }
                            if (unread > 0) CountBadge(unread, Modifier.align(Alignment.TopEnd).offset(4.dp, (-3).dp))
                        }
                    }
                }
            }
        }
        HashtagCard(about, vm, Modifier.align(Alignment.BottomCenter).zIndex(3f)) { tag, post ->
            if (filter == null) leftAt = list.layoutInfo.visibleItemsInfo.firstOrNull()?.let { v -> (v.key as? String)?.let { it to list.firstVisibleItemScrollOffset } }
            heldPost = post; filter = tag
        }
        // The status bar strip stays solid.
        Box(Modifier.align(Alignment.TopCenter).zIndex(5f).fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Bar))
    }

    detail?.let { h ->
        com.folenzo.app.ui.Cover {
            OpenPost(host, h.p, detailFile, open = { r, id -> host.open(r, id) }, onCode = { i -> filesOf(h.p).firstOrNull { it.index == i }?.let(stage::change); detail = null }) { detail = null }
        }
    }

    sharing?.let { p -> SharePanel(p) { sharing = null } }
    talking?.let { p -> CommentsPanel(p) { talking = null } }
    reporting?.let { p -> ReportPost(p) { reporting = null } }
}

/** Glides to a post in about the same time however far it is: from far away it starts a few posts before it. */
private suspend fun androidx.compose.foundation.lazy.LazyListState.glideTo(index: Int, offset: Int = 0) {
    val near = 3
    if (index < firstVisibleItemIndex - near) scrollToItem(index + near) else if (index > firstVisibleItemIndex + near + layoutInfo.visibleItemsInfo.size) scrollToItem(index - near)
    // The heights on the way aren't known before they are drawn, so it goes in one measured move when the post is in sight.
    val seen = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (seen == null) animateScrollToItem(index, offset)
    else animateScrollBy((seen.offset + offset).toFloat(), tween(620, easing = GlideEase))
    if (firstVisibleItemIndex != index || firstVisibleItemScrollOffset != offset) animateScrollToItem(index, offset)
}

private val GlideEase = androidx.compose.animation.core.CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/** One row of Home, with a line under it when [line]. [spot]: where its hashtags stand. */
@Composable
private fun FeedRow(modifier: Modifier = Modifier, line: Boolean = false, over: Boolean = false, spot: TagMotion.Spot? = null, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().then(if (spot != null) Modifier.tagRow(spot) else Modifier)) {
        Box(Modifier.zIndex(if (over) 1f else 0f).fillMaxWidth().padding(horizontal = SIDE)) { content() }
        if (line) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(Line))
    }
}

/** What the reader gave a post: the bulb (Useful) and Repost with their counts. */
private data class CardMarks(val useful: Boolean, val usefulCount: Int, val reposted: Boolean, val repostCount: Int)

/**
 * What the buttons under a post do.
 */
private class PostTaps(val onUseful: () -> Unit, val onRepost: () -> Unit, val onSave: () -> Unit, val onShare: () -> Unit, val onComments: () -> Unit)

/**
 * A post (round 1, Master 20 Dec): boxless. A bigger author row (initials, name, then time and hashtags under it),
 * the title and description, then one row per file (type tag, name, size) with dotted lines between them (a post
 * carries up to 5 files), then the bulb (Useful) and Repost with their counts. Each file has its own bookmark (Bru,
 * 21 Dec: files are saved, never posts). Tap a file for its details, or the post for all of them.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FeedCard(
    h: HomePost, look: HomeLook, ink: FeedInk, keywords: List<String>, moves: HomeMoves, marks: CardMarks, acts: PostTaps,
    onOpen: () -> Unit, onSource: (() -> Unit)?, onFile: (PostFile) -> Unit, onReport: () -> Unit,
    /** Its first hashtags, at the top right. */
    tags: (@Composable () -> Unit)? = null,
    /** A code pin's own place in the post, instead of the file's row. */
    code: (@Composable () -> Unit)? = null,
) {
    val p = h.p
    val shape = RoundedCornerShape(look.cornerDp.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = look.cardMinDp.dp)
            .then(postFrame(look, shape, ink))
            // Double tap does nothing (Master, 19 Dec): no hidden gesture, so the Console double_tap_source switch is not read here.
            .combinedClickable(onClick = onOpen, onClickLabel = "Open the post")
            // Without a box the row already leaves the space beside it.
            .padding(horizontal = if (look.postBox == "boxes") look.cardPadDp.dp else 0.dp, vertical = 0.dp)
            // The buttons under a post bring their own room, so there is less below them.
            .padding(top = (look.cardPadDp - 2).dp, bottom = (look.cardPadDp - 10).coerceAtLeast(0).dp),
    ) {
        // Who posted it: their face and their full name. Its hashtags are beside the three dots.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).then(if (onSource == null) Modifier else Modifier.pressable(label = "Open ${p.communityName}", onClick = onSource)), verticalAlignment = Alignment.CenterVertically) {
                if (look.showSource) PostFace(p)
                Column(Modifier.padding(start = if (look.showSource) 10.dp else 0.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (look.showSource) Text(p.communityName, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (look.showVerified) Verified(p.verified)
                    }
                    // A person's face is round and a community's is square, and a community says so.
                    if (look.showSource && !p.personal) Text("Community", fontSize = 12.ds, lineHeight = 15.ds, color = ink.muted)
                    else p.place?.let { Text(it, fontSize = 12.ds, lineHeight = 15.ds, color = ink.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            if (tags != null) Box(Modifier.padding(start = 10.dp)) { tags() }
            PostDots(p, onReport)
        }
        if (look.showReason) Text(h.reason, fontSize = 12.ds, color = ink.muted, modifier = Modifier.padding(top = 6.dp))
        if (p.kind == "text") ArticlePoster(p, Modifier.padding(top = 12.dp).fillMaxWidth(), onOpen) // something written shows as a poster
        else {
        // The headline (22 Dec design): what the person wrote about the post, or its name when they wrote nothing. The
        // files' own names are under it, so nothing is said twice.
        val says = if (p.description.isBlank() || look.descLines == 0) androidx.compose.ui.text.AnnotatedString(p.title) else marked(p.description, if (look.markKeywords) keywords else emptyList(), ink.text)
        val style = androidx.compose.ui.text.TextStyle(fontFamily = com.folenzo.app.ui.Headline, fontSize = 15.ds, lineHeight = 21.ds, fontWeight = FontWeight.SemiBold, color = ink.text)
        // Only a code pin has small icons in what is said about it.
        if (code != null) IconText(says, p.id, moves, look, style, look.descLines.coerceAtLeast(4), Modifier.padding(top = 8.dp))
        else Text(says, style = style, maxLines = look.descLines.coerceAtLeast(4), overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (code != null) Box(Modifier.zIndex(1f).padding(top = 8.dp)) { code() } // open, it stands over the row under it
        else Column(Modifier.padding(top = 12.dp)) {
            val files = filesOf(p)
            val f = files.firstOrNull { it.index == p.mainFile } ?: files.first()
            // Several files stand one behind the other, three at most, beside their number (Bru, 25 Dec): a tap opens them all
            // from the bottom, and the post never changes size. One file shows its name, type and pages.
            if (files.size > 1) Row(
                Modifier.fillMaxWidth().edged(10.dp).pressable(label = "Open ${files.size} files") { onFile(f) }.semantics(mergeDescendants = true) { contentDescription = "${files.size} files" }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                val behind = files.filter { it.index != f.index }
                Stack(p, f, minOf(behind.size, 2))
                com.folenzo.app.ui.Rolling(files.size, FIGURES.copy(fontSize = 22.ds, lineHeight = 26.ds, fontWeight = FontWeight.Bold, color = ink.text), Modifier.padding(start = 12.dp), key = "files:${p.id}")
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(f.name, fontFamily = com.folenzo.app.ui.Headline, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 18.ds, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(behind.joinToString(", ") { it.name }, fontSize = 12.ds, lineHeight = 16.ds, color = ink.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                FileArrow(ink)
            }
            else Box(Modifier.edged(10.dp).pressable(label = "Details of ${f.name}") { onFile(f) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                FileRow(p.kind, f, look, ink, lead = { MiniPicture(p, f) }, named = f.name.trim() != p.title.trim() || (p.description.isNotBlank() && look.descLines > 0)) { FileArrow(ink) }
            }
        }
        }
        // No hashtag chips on the post (Master, 20 Dec); the post sheet shows them.
        if (look.showCharCount) Text("${p.title.length + p.description.length}/300", fontSize = 12.ds, color = ink.muted, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PostActions(p, look, ink, marks, acts, Modifier.weight(1f))
            if (look.showDate) Text(ago(p.publishedAt) + if (look.showPinned && p.pinnedUntil != null) " · Pinned" else "", fontSize = 12.ds, color = ink.muted, maxLines = 1, softWrap = false)
        }
    }
}

/** Useful, comments, Repost, Share, then the bookmark: small, and none of them in a circle (round 4). */
@Composable
private fun PostActions(p: Publication, look: HomeLook, ink: FeedInk, marks: CardMarks, acts: PostTaps, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().offset(x = (-9).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (look.showUseful) FxAction(Fx.USEFUL, marks.useful, if (look.showCounts) marks.usefulCount else null, look, ink, p.id, onClick = acts.onUseful)
        if (p.allowDiscussions) FxAction(Fx.TALK, false, PostActs.commentsOn(p).takeIf { look.showCounts }, look, ink, p.id, onClick = acts.onComments)
        if (look.showRepost) FxAction(Fx.REPOST, marks.reposted, if (look.showCounts) marks.repostCount else null, look, ink, p.id, onClick = acts.onRepost)
        FxAction(Fx.SHARE, false, null, look, ink, p.id, onClick = acts.onShare)
        if (look.showBookmark && filesOf(p).any { !it.gone }) FxAction(Fx.SAVE, Saves.hasAll(p), savesOn(p, look), look, ink, p.id, what = p.title, onClick = acts.onSave)
    }
}

/** How often a post was bookmarked. Only the person who posted it is told (Bru, 25 Dec). */
internal fun savesOn(p: Publication, look: HomeLook): Int? = p.saves.takeIf { look.showCounts && mine(p) }

/** Under a code pin opened away from Home, where the post's counts aren't known: comments, Share and the bookmark. */
@Composable
internal fun AwayActions(p: Publication, onComments: () -> Unit, onShare: () -> Unit) {
    val look = HomeCache.look ?: HomeLook()
    val ink = appInk()
    if (p.allowDiscussions) FxAction(Fx.TALK, false, PostActs.commentsOn(p).takeIf { look.showCounts }, look, ink, p.id, onClick = onComments)
    FxAction(Fx.SHARE, false, null, look, ink, p.id, onClick = onShare)
    if (filesOf(p).any { !it.gone }) FxAction(Fx.SAVE, Saves.hasAll(p), savesOn(p, look), look, ink, p.id, what = p.title, onClick = { Saves.toggleAll(p) })
}

/** The post's files as blocks: the main one in front, with [behind] empty ones showing a little above it and to its right. */
@Composable
private fun Stack(p: Publication, f: PostFile, behind: Int) {
    val far = 5.dp
    val shape = RoundedCornerShape(6.dp)
    val edge = TextHi.copy(alpha = 0.26f)
    Box(Modifier.size(40.dp + far * behind).clearAndSetSemantics {}) {
        for (i in behind downTo 1) Box(Modifier.align(Alignment.BottomStart).offset(far * i, -far * i).size(40.dp).clip(shape).background(Card2).border(1.dp, edge, shape))
        Box(Modifier.align(Alignment.BottomStart).clip(shape).background(Card)) { MiniPicture(p, f); Box(Modifier.size(40.dp).border(1.dp, edge, shape)) }
    }
}

/** A small still picture of the post's main file. It was made when the post went up; an older post shows its type. */
@Composable
internal fun MiniPicture(p: Publication, f: PostFile, wide: androidx.compose.ui.unit.Dp = 40.dp, high: androidx.compose.ui.unit.Dp = 40.dp, over: Color? = null) {
    val density = LocalDensity.current
    var picture by remember(p.id) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    if (p.hasCover) LaunchedEffect(p.id) { picture = runCatching { Seen.cover(p.id, with(density) { wide.roundToPx() }, with(density) { high.roundToPx() }) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() }
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.size(wide, high).clip(shape).background(over?.let { Color.White.copy(alpha = 0.35f) } ?: Card2).border(1.dp, Line, shape), contentAlignment = Alignment.Center) {
        val pic = picture
        if (pic != null) androidx.compose.foundation.Image(pic, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Text(extOf(p.kind, f.mime), fontSize = 12.ds, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4f).ds, color = over ?: Muted, maxLines = 1, softWrap = false)
    }
}

/** The line under a file's name: "DOCX, 3 pages · No comments", "Code pin" or "PNG, picture". */
internal fun factsOf(kind: String, f: PostFile, type: Boolean = true): String {
    val m = f.mime.orEmpty()
    if (runsCode(endingOf(f.mime))) return "Code pin"
    val rest = when {
        m.startsWith("image/") && (f.pages ?: 1) < 2 -> "picture"
        else -> listOfNotNull(f.pages?.let { if (it == 1) "1 page" else "$it pages" }, if (f.comments == 0) "No comments" else count(f.comments, "comment")).joinToString(" · ")
    }
    return if (type) "${extOf(kind, f.mime)}, $rest" else rest.replaceFirstChar { it.uppercase() }
}

/** A file's row leads on, one file or many. */
@Composable
private fun FileArrow(ink: FeedInk) = Icon(painterResource(R.drawable.nk_next), null, Modifier.size(20.dp), tint = ink.muted)

/** One file of a post: its name, then its type, pages and comments. */
@Composable
private fun FileRow(kind: String, f: PostFile, look: HomeLook, ink: FeedInk, named: Boolean = true, lead: @Composable () -> Unit = {}, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        lead()
        Column(Modifier.weight(1f)) {
            // The headline is the file's name when nothing was written about it: then it isn't said twice.
            if (named) Text(f.name, fontFamily = com.folenzo.app.ui.Headline, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 18.ds, color = ink.text)
            val facts = if (f.gone) GONE else factsOf(kind, f, look.showTypeTag)
            if (f.gone || look.showFileSize) Text(facts, fontSize = 12.ds, lineHeight = 16.ds, color = ink.muted, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

/** The post actions with their animations (Master's files): the bulb's rising embers, Repost's ratchet and rings. */
private enum class Fx { USEFUL, TALK, REPOST, SAVE, SHARE }

/**
 * A post action that plays its animation once when turned on (never on screen entry, never in a loop). admin panel
 * sets whether it plays (fx_on), the embers (fx_particles), the speed (fx_speed) and the colour (fx_tint, fx_hex).
 * The phone's "remove animations" setting turns it off. Nothing is clipped, so the embers rise above the button.
 */
@Composable
private fun FxAction(kind: Fx, on: Boolean, count: Int?, look: HomeLook, ink: FeedInk, seedKey: String, what: String = "", onClick: () -> Unit) {
    val reduce = com.folenzo.app.ui.LocalReduceMotion.current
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
    val tint = if (look.fxTint == "colour") runCatching { Color(android.graphics.Color.parseColor(look.fxHex)) }.getOrDefault(ink.text) else if (kind == Fx.USEFUL) com.folenzo.app.ui.Lit else ink.text
    val ring = if (kind == Fx.REPOST && look.fxTint != "colour") ink.muted else tint
    val label = when (kind) {
        Fx.USEFUL -> if (on) "Useful, tap to take back" else "Useful"
        Fx.REPOST -> if (on) "Reposted, tap to take back" else "Repost"
        Fx.SAVE -> (if (on) "Remove the bookmark on" else "Bookmark") + " $what"
        Fx.SHARE -> "Share"
        Fx.TALK -> "Comments"
    }
    val icon = when (kind) {
        Fx.USEFUL -> if (on) R.drawable.nk_bulb_on else R.drawable.nk_bulb
        Fx.REPOST -> R.drawable.nk_repost
        Fx.SAVE -> if (on) R.drawable.nk_save_on else R.drawable.nk_save
        Fx.SHARE -> R.drawable.nk_share
        Fx.TALK -> R.drawable.nk_chat
    }
    val particles = look.fxParticles
    val seed = seedKey.hashCode()
    Row(
        Modifier.height(42.dp).pressable(label = label, onClick = onClick).padding(horizontal = 9.dp)
            .semantics { this.contentDescription = label; this.role = Role.Button },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(20.dp).drawBehind {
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
                    Fx.SAVE, Fx.SHARE, Fx.TALK -> Unit
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val k = t.value
            Icon(
                painterResource(icon), null,
                Modifier.size(20.dp).graphicsLayer {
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
                        Fx.SHARE, Fx.TALK -> Unit
                    }
                    alpha = if (on) 1f else 0.75f
                },
                tint = if (kind == Fx.USEFUL && on && look.fxTint != "colour") com.folenzo.app.ui.Lit else ink.text,
            )
        }
        if (count != null) com.folenzo.app.ui.Rolling(count, FIGURES.copy(fontSize = 13.ds, color = ink.muted), Modifier.padding(start = 3.dp), key = "$kind:$seedKey")
    }
}

/** Console post_box: "boxes" puts each post in a rounded box; "lines" leaves it plain, with a line between posts ([FeedRow]). */
private fun postFrame(look: HomeLook, shape: RoundedCornerShape, ink: FeedInk): Modifier =
    if (look.postBox == "boxes") Modifier.background(ink.bg, shape).border(1.dp, ink.subtle, shape) else Modifier

/** A still grey card the size of a post (no shimmer: nothing animates while the phone waits on the network). */
@Composable
private fun PlaceholderCard(look: HomeLook, ink: FeedInk) {
    val shape = RoundedCornerShape(look.cornerDp.dp)
    Column(Modifier.fillMaxWidth().height(look.cardMinDp.coerceAtLeast(150).dp).then(postFrame(look, shape, ink)).padding(look.cardPadDp.dp)) {
        Box(Modifier.width(120.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(ink.elevated))
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)).background(ink.elevated))
        Box(Modifier.padding(top = 14.dp).width(160.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(ink.elevated))
    }
}

@Composable
private fun LoadingMore(ink: FeedInk, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(22.dp), color = Pill, strokeWidth = 2.5.dp) // the app's spinner (Spinner)
        Text(text, fontSize = 12.ds, color = ink.muted, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun EndText(title: String, body: String, ink: FeedInk, boxed: Boolean = false, onTap: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().then(if (boxed) Modifier.edged(fill = Card) else Modifier)
            .then(if (onTap != null) Modifier.pressable(label = title, onClick = onTap) else Modifier).padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = Muted, fontWeight = FontWeight.Bold, fontSize = 15.ds, fontFamily = Serif, textAlign = TextAlign.Center)
        Text(body, color = Muted, fontSize = 13.ds, lineHeight = 19.ds, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun SheetButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).faced(primary).pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontFamily = Serif, fontSize = 14.ds, fontWeight = FontWeight.Bold, color = if (primary) OnPill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
