package com.folenzo.app.communities

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.folenzo.app.communities.HushText as Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.BAR_HEIGHT
import com.folenzo.app.ui.BAR_INSET
import com.folenzo.app.ui.BackButton
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.KitMenu
import com.folenzo.app.ui.LocalDockSpace
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.SHEET_SHAPE
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.Rolling
import com.folenzo.app.ui.RowsCard
import com.folenzo.app.ui.Card2
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import com.folenzo.app.ui.pressable
import com.folenzo.app.ui.faced
import androidx.compose.foundation.layout.size

/** You for somebody Community isn't open for: the same page on its own, from My Space's profile button. */
@Composable
internal fun YouAlone(host: CommunitiesHost) {
    val scroll = rememberScrollState()
    val fade = rememberFade(scroll)
    Column(Modifier.fillMaxSize().background(Bg)) {
        Box(Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(horizontal = BAR_INSET)) {
            Box(Modifier.align(Alignment.CenterStart).offset(x = (-10).dp)) { BackButton(host.back) }
            SmallCopy(myName(host), rememberPortrait(You.photo), fade, Modifier.align(Alignment.CenterStart).padding(start = 56.dp, end = 56.dp))
            com.folenzo.app.ui.BarButton(R.drawable.nk_gear, "Settings", Modifier.align(Alignment.CenterEnd)) { host.openSettings() }
        }
        val look = BackLook.now(); val behind = look.you; val water = remember(behind) { Water(behind) }; val words = remember { Hush() }; fun awake() = com.folenzo.app.ui.nothingOver()
        Box(Modifier.fillMaxSize().callsBeam(water.takeIf { behind.on && behind.moves && look.youPic == null }, scroll, 36f, ::awake)) {
            if (behind.on) YouBehind(look, water, scroll, words, ::awake, Modifier.fillMaxSize())
            androidx.compose.runtime.CompositionLocalProvider(LocalHush provides words.takeIf { behind.on }) { YouPage(host, fade, end = BAR_INSET, awake = ::awake) }
        }
    }
}

/** Behind a person's own profile: Bru's icons, or what an admin uploaded in their place. */
@Composable
internal fun YouBehind(look: BackLook, water: Water, scroll: androidx.compose.foundation.ScrollState, hush: Hush, awake: () -> Boolean, modifier: Modifier) =
    look.youPic?.let { PictureBehind(it, scroll, hush, awake, modifier) } ?: WaterBehind(water, scroll, hush, awake, modifier)

internal fun myName(host: CommunitiesHost): String = You.profile?.name ?: host.vm.displayName.ifEmpty { Folenzo.displayName.orEmpty() }.ifEmpty { "You" }

/**
 * You (Master, 24 Dec): who came, through which hashtag, and what to do next. Only the person sees it. [end] is what the page
 * leaves free at the right.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YouPage(host: CommunitiesHost, fade: Fade, end: Dp, refresh: Int = 0, onBusy: (Boolean) -> Unit = {}, awake: () -> Boolean = { true }) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(0) }
    LaunchedEffect(refresh, again) { error = null; scope.work({ busy = it; onBusy(it) }, { error = it }) { You.load() } }
    val me = You.profile
    val name = myName(host)

    var photoBusy by remember { mutableStateOf(false) }
    var photoMenu by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var placing by remember { mutableStateOf<android.graphics.Bitmap?>(null) } // chosen, being placed in its frame
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.work({ photoBusy = it }, { error = it }) {
            error = null; photoError = null
            placing = uprightPicture(context, uri) ?: throw ApiError(0, "That picture couldn't be used.")
        }
    }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    placing?.let { chosen ->
        com.folenzo.app.ui.Cover {
            PhotoFrame(chosen, photoBusy, photoError, onSave = { cut ->
                scope.work({ photoBusy = it }, { photoError = it }) {
                    photoError = null
                    Api.putPhoto(jpegOf(cut) ?: throw ApiError(0, "That picture couldn't be used."))
                    placing = null
                    You.photo = Api.photo(null)
                }
            }) { placing = null }
        }
    }
    var editing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(fade.scroll).padding(start = 18.dp, end = end)) {
        // The own name types the @username in its place, so the line under it says only the place, if they show one. Without a username, or with the phone's movement off, it stays as it was.
        val typed = me?.username?.takeIf { it.isNotBlank() && !com.folenzo.app.ui.LocalReduceMotion.current }
        val holds = HomeCache.look?.nameHoldS ?: HomeLook().nameHoldS
        PersonHead(
            name, listOfNotNull(if (typed == null) me?.username?.let { "@$it" } else null, me?.place?.ifBlank { null }).joinToString(" · "), rememberPortrait(You.photo), fade,
            // No photo until the person adds one; it is up to them. With one: choose another, or take it away.
            onPhoto = { if (me != null && !photoBusy) { if (You.photo == null) choose() else photoMenu = true } },
            menu = {
                if (photoBusy) CircularProgressIndicator(Modifier.align(Alignment.Center), color = OnPill, strokeWidth = 2.dp)
                KitMenu(photoMenu, { photoMenu = false }) {
                    DropdownMenuItem({ Text("Choose photo", fontSize = 14.ds) }, { photoMenu = false; choose() })
                    DropdownMenuItem({ Text("Remove photo", fontSize = 14.ds) }, { photoMenu = false; scope.work({ photoBusy = it }, { error = it }) { Api.dropPhoto(); You.photo = Api.photo(null) } })
                }
            },
            title = if (typed == null) null else ({ m -> NameLine(name, "@$typed", holds, { awake() && fade.q < 0.8f }, m) }),
        ) {
            if (me != null) Row(
                Modifier.padding(top = 8.dp).height(40.dp).faced(true).pressable(label = "New post") { PlanGate.gated { host.open("publish", "|you") } }.semantics(mergeDescendants = true) { role = Role.Button }.padding(start = 12.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.nk_plus), null, Modifier.size(18.dp), tint = OnPill)
                Text("Post", fontSize = 14.ds, fontWeight = FontWeight.Medium, color = OnPill)
            }
        }
        ConfirmEmailBanner()
        // What was started and not posted. It is only here, on the phone.
        val article = NewArticle.title.isNotBlank() || NewArticle.body.text.isNotBlank()
        val open = (if (NewPost.items.isNotEmpty()) 1 else 0) + (if (article) 1 else 0)
        if (open > 0 && me != null) Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp).frosted().pressable(label = "Finish it") { PlanGate.gated { if (NewPost.items.isNotEmpty()) host.open("publish", "${NewPost.community.orEmpty()}|you") else host.open("article", NewArticle.community.orEmpty()) } }
                .semantics(mergeDescendants = true) { role = Role.Button }.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$open unfinished ${if (open == 1) "post" else "posts"}, only on this phone", fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f))
            Text("Finish", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(start = 10.dp))
        }
        Status(error, true)
        if (error != null) com.folenzo.app.ui.QuietButton("Try again") { again++ }
        when {
            me == null -> if (error == null) Spinner()
            else -> SelfView(host, me) { editing = true }
        }
        Spacer(Modifier.height(32.dp + LocalDockSpace.current))
    }
    if (editing) com.folenzo.app.ui.Panel({ editing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), contentColor = TextHi, shape = SHEET_SHAPE) {
        EditProfile(host, me) { editing = false; again++ }
    }
}

@Composable
private fun SelfView(host: CommunitiesHost, me: Profile, onEdit: () -> Unit) {
    val context = LocalContext.current
    val n = You.numbers
    if (n == null) { Spinner(); return }
    val live = You.mine.filter { it.status != "draft" && it.id !in PostActs.deleted }
    Column(Modifier.fillMaxWidth().frosted().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text("Only you see how they came", fontSize = 12.ds, lineHeight = 16.ds, color = Muted)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Rolling(n.subscribers, FIGURES.copy(fontSize = 22.ds, lineHeight = 28.ds, fontWeight = FontWeight.Bold, color = TextHi), Modifier.alignByBaseline().hush(), key = "you:subscribers", up = true, text = ::shortNumber)
            Text(if (n.subscribers == 1) "subscriber" else "subscribers", fontSize = 12.ds, color = Muted, modifier = Modifier.alignByBaseline())
            if (n.week > 0) Rolling(n.week, FIGURES.copy(fontSize = 12.ds, lineHeight = 16.ds, fontWeight = FontWeight.Medium, color = TextHi), Modifier.alignByBaseline().clip(CircleShape).background(Card2).padding(horizontal = 8.dp, vertical = 3.dp), key = "you:week", before = "+", after = " this week", text = ::shortNumber)
        }
    }

    val made = me.communities.size
    val mine = host.vm.keywords.size
    SplitNumbers("you:all", listOf(
        Triple(live.size, if (live.size == 1) "post" else "posts", null), Triple(made, if (made == 1) "community" else "communities", null), Triple(mine, if (mine == 1) "hashtag" else "hashtags", null),
    ), Modifier.padding(top = 12.dp))

    if (live.isEmpty() && n.hashtags.isEmpty()) {
        Text("Nobody yet. Post your first file, article or code pin. This page then shows which hashtag brings people to you.", fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, modifier = Modifier.padding(vertical = 16.dp))
        Drafts(host)
        Followed(host)
        Communities(host, me)
        Spacer(Modifier.height(14.dp))
        RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) {
            LeadRow(R.drawable.nk_rename, "Edit profile", onClick = onEdit)
            if (You.unread > 0 || HomeCache.hasActivity) LeadRow(R.drawable.nk_bell, "Activity", You.unread.takeIf { it > 0 }?.let { "$it new" }) { host.open("activity", "") }
            LeadRow(R.drawable.nk_save, "Saved", last = true) { host.open("saved", "") }
        }
        return
    }

    if (n.hashtags.isNotEmpty()) {
        val at = n.hashtags.indexOfFirst { it.tag == You.tag }.coerceAtLeast(0)
        val can = counted(n)
        var circle by remember { mutableStateOf(You.circle(context)) }
        var compared by remember { mutableStateOf(You.compared(context)) }
        fun pick(i: Int) { n.hashtags.getOrNull(i)?.let { You.tag = it.tag } }
        Circle(n.hashtags, at, can, circle, { circle = it; You.keepCircle(context, it) }) { by -> pick(at + by) }
        Blocks(n.hashtags, at, can, compared, { compared = it; You.keepCompared(context, it) }, left = 18.dp, onPick = ::pick) { i -> pick(i); host.open("my-hashtag", n.hashtags[i].tag) }
        Why(n, at)
    }
    SplitNumbers("you", listOf(
        Triple(You.usefulThisWeek ?: 0, "useful this week", null),
        Triple(You.posts?.items?.sumOf { it.second.comments } ?: live.sumOf { it.discussions }, "comments", { host.open("activity", "") }),
        Triple(You.drafts.size, if (You.drafts.size == 1) "draft" else "drafts", { PlanGate.gated { You.drafts.firstOrNull()?.let { openDraft(host, it) } ?: host.open("publish", "|you") } }),
    ), Modifier.padding(top = 12.dp))
    Drafts(host)

    // What each post brought, the most first. One that is being checked or was taken down says so.
    val brought = You.posts?.items?.associate { it.first.id to it.second.subscribers }.orEmpty()
    var every by remember { mutableStateOf(false) }
    val rows = live.sortedWith(compareByDescending<Publication> { it.status == "waiting" }.thenByDescending { brought[it.id] ?: 0 })
    PartHead("Your posts", "Subscribers each one brought", top = 24.dp)
    val shown = rows.take(if (every) 200 else 7)
    if (shown.isNotEmpty()) RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) { shown.forEachIndexed { at, p ->
        if (at > 0) Hairline()
        val note = when (p.status) { "waiting" -> "We look at this before it goes up"; "private" -> "Only you see this"; "hidden", "removed" -> "Taken down"; else -> null }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).pressable(label = "Open ${p.title}") { openPost(host, p) }.semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(p.title, fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(note ?: listOfNotNull(whatPosted(p), p.hashtags.firstOrNull()?.let { Keywords.tag(it) }).joinToString(" · "), fontSize = 12.ds, lineHeight = 17.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (note == null) Rolling((brought[p.id] ?: 0).let { if (it > 0) "+${shortNumber(it)}" else "0" }, FIGURES.copy(fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = TextHi), key = "brought:${p.id}")
        }
    } }
    if (!every && rows.size > 7) Text("Show more", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.pressable(label = "Show more of your posts") { every = true }.padding(vertical = 13.dp))
    Followed(host)
    Communities(host, me)
    Spacer(Modifier.height(18.dp))
    RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) {
        LeadRow(R.drawable.nk_rename, "Edit profile", onClick = onEdit)
        LeadRow(R.drawable.nk_bell, "Activity", You.unread.takeIf { it > 0 }?.let { "$it new" }) { host.open("activity", "") }
        LeadRow(R.drawable.nk_save, "Saved", last = true) { host.open("saved", "") }
    }
}

/** Which post did it, how many who open subscribe, and one thing to do. */
@Composable
private fun Why(n: MyNumbers, at: Int) {
    val h = n.hashtags[at]
    val tag = Keywords.tag(h.tag)
    LaunchedEffect(h.tag, n) {
        kotlinx.coroutines.delay(250) // still sliding past it
        if (h.tag !in You.under) try { You.under[h.tag] = Api.myPostNumbers(h.tag) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
    }
    val best = You.under[h.tag]?.items?.maxByOrNull { it.second.subscribers }?.takeIf { it.second.subscribers > 0 }?.first
    Column(Modifier.fillMaxWidth().frosted().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(
            if (best != null) "${best.title} brought the most people." else if (h.subscribers == 0) "Nobody has subscribed through $tag yet." else "$tag brought ${shortNumber(h.subscribers)} ${if (h.subscribers == 1) "person" else "people"}.",
            fontSize = 14.ds, lineHeight = 20.ds, color = TextHi,
        )
        in100(h.subscribers, h.opened)?.let { Text("$it in 100 who open $tag posts subscribe.", fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 2.dp)) }
    }
    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth().frosted().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text("What to do next", fontSize = 12.ds, lineHeight = 17.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
        Text(nextStep(n.hashtags, at, n.hashtags.sumOf { it.subscribers }), fontSize = 14.ds, lineHeight = 20.ds, color = TextHi)
    }
}

private fun openDraft(host: CommunitiesHost, p: Publication) = host.open("publish", "${p.communityId}|draft=${p.id}")

/** Uploads that stopped halfway. */
@Composable
private fun Drafts(host: CommunitiesHost) {
    if (You.drafts.isEmpty()) return
    PartHead("Not finished")
    RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) { You.drafts.take(10).forEachIndexed { i, p ->
        if (i > 0) Hairline()
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable(label = "Finish the upload") { openDraft(host, p) }.semantics { role = Role.Button }, verticalAlignment = Alignment.CenterVertically) {
            Text(p.title, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text("Finish", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
        }
    } }
}

/** The hashtags on the person's Home, the ones they post in most first, with how many of their posts carry each. To look at only: they change on the hashtag page. */
@Composable
private fun Followed(host: CommunitiesHost) {
    val all = host.vm.keywords
    if (all.isEmpty()) return
    val mine = You.mine.filter { it.status == "ready" && it.id !in PostActs.deleted }.flatMap { p -> p.hashtags.map { it.lowercase() }.distinct() }.groupingBy { it }.eachCount()
    PartHead("Hashtags you follow")
    RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) { all.sortedByDescending { mine[it] ?: 0 }.forEach { t ->
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(Keywords.tag(t), fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            mine[t]?.let { Text("${count(it, "post")} from you", fontSize = 13.ds, color = Muted) }
        }
    } }
}

@Composable
private fun Communities(host: CommunitiesHost, me: Profile) {
    if (me.communities.isEmpty()) return
    PartHead(if (me.communities.size == 1) "Runs a community" else "Runs communities")
    RowsCard(Modifier.frosted(edge = false), fill = Color.Transparent) { me.communities.forEachIndexed { i, c -> if (i > 0) Hairline(); CommunityRow(c) { Seen.keep(c); host.open("community", c.id) } } }
}

/** Somebody else's page. */
@Composable
internal fun PersonPage(host: CommunitiesHost, username: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var page by remember { mutableStateOf<PersonView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableStateOf(0) }
    var photo by remember { mutableStateOf<Photo?>(null) }
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(username) { photo = Api.photo(username) }
    LaunchedEffect(username, again) { error = null; scope.work({}, { error = it }) { page = Api.personPage(username).also { Seen.keepAll(it.posts); subscribed.remove(username) } } }
    val fade = rememberFade(rememberScrollState())
    val picture = rememberPortrait(photo)
    val x = page?.person
    Column(Modifier.fillMaxSize().background(Bg)) {
        Box(Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(horizontal = BAR_INSET)) {
            Box(Modifier.align(Alignment.CenterStart).offset(x = (-10).dp)) { BackButton(host.back) }
            if (x != null) SmallCopy(x.name, picture, fade, Modifier.align(Alignment.CenterStart).padding(start = 56.dp, end = 56.dp))
            Box(Modifier.align(Alignment.CenterEnd)) {
                com.folenzo.app.ui.BarButton(R.drawable.nk_more, "More") { menu = true }
                KitMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Share this page", fontSize = 14.ds) }, { menu = false; sharePerson(context, username) })
                    if (x?.me == false) DropdownMenuItem({ Text("Report person", fontSize = 14.ds) }, { menu = false; reporting = "person" })
                    if (photo != null && x?.me == false) DropdownMenuItem({ Text("Report photo", fontSize = 14.ds) }, { menu = false; reporting = "photo" })
                }
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(fade.scroll).padding(horizontal = 18.dp)) {
            val v = page
            if (v == null || x == null) {
                Status(error, true)
                if (error == null) Spinner() else com.folenzo.app.ui.QuietButton("Try again") { again++ }
                return@Column
            }
            PersonHead(x.name, listOfNotNull("@${x.username}", x.place.ifBlank { null }).joinToString(" · "), picture, fade)
            PersonBody(host, v, fade.scroll, own = x.me)
            Spacer(Modifier.height(32.dp + LocalDockSpace.current))
        }
    }
    reporting?.let { what -> ReportSheet(what, username, "@$username", onAway = host.back) { reporting = null } }
}
