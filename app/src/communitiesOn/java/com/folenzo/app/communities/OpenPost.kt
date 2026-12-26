package com.folenzo.app.communities

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.folenzo.app.R
import com.folenzo.app.ui.BehindPanel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Danger
import com.folenzo.app.ui.KitIconButton
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.liftedPanel
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.launch

private val Smooth = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private const val GROW_MS = 360
private const val SLIDE_MS = 300

/** Bytes of files opened a moment ago, so going back to one costs no second download. At most [ROOM] in all. */
internal object FileBytes {
    private const val ROOM = 40 shl 20
    private val recent = object : android.util.LruCache<String, ByteArray>(ROOM) { override fun sizeOf(key: String, value: ByteArray) = value.size.coerceAtLeast(1) }

    fun clear() = recent.evictAll()

    /** From this phone when the file was downloaded, else from the cloud. */
    suspend fun of(host: CommunitiesHost, p: Publication, f: PostFile): ByteArray {
        val key = "${p.id}|${f.index}"
        recent.get(key)?.let { return it }
        SpaceFiles.forFile(p.id, f.index)?.let { kept -> SpaceFiles.read(kept.id)?.let { return it } }
        Links.forFile(p.id, f.index)?.let { link ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { host.vm.originals.read(link.docId) }.getOrNull() }?.let { return it }
        }
        return Api.downloadFile(p, f.index).bytes.also { recent.put(key, it); if (runsCode(endingOf(f.mime))) AppData.keepCode(key, it) }
    }

    /** An app was just bookmarked: this phone gets its copy now, so it works without internet and for a day after its maker removes it. */
    suspend fun keep(context: android.content.Context, p: Publication, file: Int) {
        val key = "${p.id}|$file"
        val page = recent.get(key) ?: Api.downloadFile(p, file).bytes.also { recent.put(key, it) }
        AppData.keepCode(key, page)
        supplies(context, p.id, file, page)
    }

    /** What a post's page names, as its maker's phone sent it along. A reader's phone never goes to those sites itself. */
    suspend fun supplies(context: android.content.Context, pid: String, file: Int, page: ByteArray): Supplies =
        Suppliers.kept(context, page) ?: try {
            Api.supplies(pid, file)?.let(Supplies::unpack)?.also { Suppliers.keep(context, page, it) } ?: Supplies.NONE
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { Supplies.NONE }
}

/** Tells the people who run folenzo that a file tried to leave its box. It goes from here, so closing the page can't stop it. */
internal object Alarm {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    fun ring(pid: String?, file: Int, kind: String) { scope.launch { runCatching { Api.blocked(pid, file, kind) } } }
}

/** Whether a post's file is kept on this phone. */
internal fun onPhone(host: CommunitiesHost, p: Publication, f: PostFile): Boolean =
    SpaceFiles.forFile(p.id, f.index) != null || Links.forFile(p.id, f.index)?.let { host.vm.document(it.docId) } != null

/** A post whose main file runs: web pages and programs. */
internal fun isCodePin(p: Publication): Boolean = p.kind != "text" && filesOf(p).let { l -> l.firstOrNull { it.index == p.mainFile } ?: l.firstOrNull() }?.let { runsCode(endingOf(it.mime)) } == true

/** A code pin opened away from Home: from a profile, a community, search or an alert. */
internal object OpenHere {
    var post by mutableStateOf<Publication?>(null)
    var file by mutableIntStateOf(0)
    /** It opens with its comments up: somebody came from a comment. */
    var talk = false

    @Composable
    fun Sheet(host: CommunitiesHost, p: Publication) {
        var reporting by remember { mutableStateOf(false) }
        val code = filesOf(p).firstOrNull { it.index == file }?.let { runsCode(endingOf(it.mime)) } == true
        com.folenzo.app.ui.Cover {
            if (code) CodeCover(host, p, file, onFile = { file = it.index }, onReport = { reporting = true }) { post = null }
            else OpenPost(host, p, file, open = { r, a -> host.open(r, a) }, onReport = { reporting = true }, onCode = { file = it }) { post = null }
        }
        if (reporting) ReportPost(p, onAway = { post = null }) { reporting = false }
    }
}

/** "3 pages, 198 words", "Code pin" or "Picture": what the file is, under its name. */
internal fun whatItIs(kind: String, f: PostFile, open: OpenedFile?): String = when (val e = if (kind == "text") "txt" else endingOf(f.mime)) {
    "py", "js", "html" -> "Code pin"
    else -> if (isPicture(e)) "Picture" else {
        val pages = open?.takeIf { it.done && it.shown != null }?.pageCount ?: f.pages
        val one = if (e == "pptx" || e == "ppsx") "slide" else "page"
        listOfNotNull(pages?.let { if (it == 1) "1 $one" else "$it ${one}s" }, f.words?.let { "${number(it.toLong())} ${if (it == 1) "word" else "words"}" }).joinToString(", ").ifEmpty { homeSize(f.size) }
    }
}

/**
 * An opened post (round 2): the file itself, small and whole, with its bookmark and download beside its name, the post's
 * other files in one row under it, and who made it. A tap on the file fills the screen, and back makes it small again;
 * it is the same view, so nothing starts again. It opens over the whole app, on file [start].
 */
@Composable
internal fun OpenPost(host: CommunitiesHost, post: Publication, start: Int, open: (route: String, arg: String) -> Unit, onReport: (() -> Unit)? = null, onCode: ((Int) -> Unit)? = null, onClose: () -> Unit) {
    val p = Seen.publications[post.id] ?: post // the newest known, so a file deleted here shows as gone at once
    val files = filesOf(p)
    var at by remember(p.id) { mutableIntStateOf(start) }
    val f = files.firstOrNull { it.index == at } ?: files.first()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val context = LocalContext.current
    val measurer = rememberTextMeasurer(0)
    val still = LocalReduceMotion.current
    val up = remember { Animatable(if (still) 1f else 0f) }      // 0: below the screen, 1: open
    val grown = remember { Animatable(0f) }                       // 0: small, 1: the whole screen
    var big by remember { mutableStateOf(false) }
    var pulled by remember { mutableStateOf(0f) }
    var leaving by remember { mutableStateOf(false) }
    var talking by remember { mutableStateOf(OpenHere.talk && p.allowDiscussions) }
    LaunchedEffect(Unit) { OpenHere.talk = false }

    DisposableEffect(Unit) { BehindPanel.open++; onDispose { BehindPanel.open-- } }
    LaunchedEffect(Unit) { up.animateTo(1f, tween(SLIDE_MS, easing = Smooth)) }
    fun close(then: () -> Unit = {}) {
        if (leaving) return
        leaving = true
        then() // the next page comes in while this goes down
        scope.launch { if (!still) up.animateTo(0f, tween(220)); onClose() }
    }
    fun grow(on: Boolean) {
        if (big == on) return
        big = on
        scope.launch { grown.animateTo(if (on) 1f else 0f, tween(if (still) 0 else GROW_MS, easing = Smooth)) }
    }
    com.folenzo.app.ui.BackSwipe(
        onSwipe = { if (!still && !leaving) if (big) grown.snapTo(1f - it * 0.35f) else up.snapTo(1f - it * 0.5f) },
        onCancel = { if (big) grown.animateTo(1f, tween(200)) else up.animateTo(1f, tween(200)) },
    ) { if (big) grow(false) else close() }

    val file = remember(p.id, f.index) {
        OpenedFile("${p.id}|${f.index}", if (p.kind == "text") "txt" else endingOf(f.mime), "${p.id}|${f.index}") { kind -> Alarm.ring(p.id, f.index, kind) }
    }
    LaunchedEffect(file) {
        if (f.gone) return@LaunchedEffect
        file.open(context, measurer, density, { FileBytes.supplies(context, p.id, f.index, it) }) { FileBytes.of(host, p, f) }
        if (file.shown != null) runCatching { Api.view(p.id, f.index) }
    }
    DisposableEffect(file) { onDispose { file.close() } }

    val bars = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = f.name }) {
        val full = maxHeight
        val wide = maxWidth
        var smallPx by remember { mutableIntStateOf(0) }  // the small sheet, as tall as what is in it
        var slotPx by remember { mutableIntStateOf(0) }   // where in it the file sits
        val g = grown.value
        val smallHigh = with(density) { smallPx.toDp() }
        val top = bars + BAR
        val paged = file.pageCount > 1
        val pageLine = if (paged) 34.dp else 0.dp
        val stageHigh = full - top - pageLine - foot
        val sheetHigh = lerp(smallHigh.value, full.value, g).dp
        val corner = RoundedCornerShape(topStart = lerp(14f, 0f, g).dp, topEnd = lerp(14f, 0f, g).dp)

        val veil = com.folenzo.app.ui.VEIL
        Box(Modifier.fillMaxSize().background(veil.copy(alpha = veil.alpha * up.value)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { if (big) grow(false) else close() })
        CompositionLocalProvider(LocalContentColor provides TextHi) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .offset { IntOffset(0, (pulled + (1 - up.value) * smallPx.coerceAtLeast(1)).toInt()) }
                    .alpha(if (smallPx == 0) 0f else 1f)
                    .height(if (smallPx == 0) full else sheetHigh).liftedPanel(up.value * (1 - g)) { 0f }.clip(corner).background(Bg)
                    .clickable(remember { MutableInteractionSource() }, null, enabled = false) {},
            ) {
                // ---- small: the name, the file's place, the other files, the maker
                if (g < 1f) Column(
                    Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged { smallPx = it.height }
                        .alpha((1 - g * 1.6f).coerceIn(0f, 1f)).then(if (big) Modifier.clearAndSetSemantics {} else Modifier).padding(bottom = 18.dp + foot),
                ) {
                    val pull = rememberDraggableState { d -> pulled = (pulled + d).coerceAtLeast(0f) }
                    Column(Modifier.draggable(pull, Orientation.Vertical, enabled = !big, onDragStopped = { v ->
                        if (pulled > with(density) { 90.dp.toPx() } || v > 1_500f) close()
                        else { val from = Animatable(pulled); from.animateTo(0f, tween(200)) { pulled = value } }
                    })) {
                        Box(Modifier.fillMaxWidth().height(34.dp).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { close() }.semantics { contentDescription = "Close"; role = Role.Button }, contentAlignment = Alignment.Center) {
                            com.folenzo.app.ui.Grip()
                        }
                        NameLine(host, p, f, file, alone = files.size == 1, onReport)
                    }
                    Spacer(Modifier.fillMaxWidth().height(SMALL_HIGH).onPlaced { slotPx = it.positionInParent().y.toInt() })
                    if (paged) PageNumber(file, Modifier.padding(top = 4.dp))
                    if (files.size > 1) OtherFiles(host, p, files, f) { i ->
                        // A code pin runs on its own full screen, never in this sheet.
                        if (onCode != null && isCodePin(p) && files.any { it.index == i && runsCode(endingOf(it.mime)) }) onCode(i) else at = i
                    }
                    Downloads.problems["${p.id}|${f.index}"]?.let { Text(it, fontSize = 13.ds, color = Danger, modifier = Modifier.padding(horizontal = 18.dp).padding(top = 8.dp)) }
                    if (onReport != null) About(p) // on Home the post itself says it
                    Maker(p, f, Modifier.padding(horizontal = 18.dp), { talking = true }) { r, a -> close { open(r, a) } }
                }
                // ---- the whole screen: back, the name, download
                if (g > 0f) Row(Modifier.fillMaxWidth().padding(top = bars).height(BAR).alpha(((g - 0.4f) / 0.6f).coerceIn(0f, 1f)).padding(horizontal = com.folenzo.app.ui.BAR_INSET), verticalAlignment = Alignment.CenterVertically) {
                    com.folenzo.app.ui.BackButton({ grow(false) }, fill = Bg)
                    Text(f.name, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = com.folenzo.app.ui.BAR_GAP))
                    if (files.size == 1) DownloadIcon(host, p, f)
                }
                if (g > 0f && paged) PageNumber(file, Modifier.align(Alignment.BottomCenter).padding(bottom = foot + 12.dp).alpha(((g - 0.5f) / 0.5f).coerceIn(0f, 1f)))
                // ---- the file, in one place for both
                val boxed = file.live
                val side = if (boxed) lerp(18f, 0f, g).dp else 0.dp
                val shape = RoundedCornerShape(if (boxed) lerp(14f, 0f, g).dp else 0.dp)
                val y = lerp(with(density) { slotPx.toDp() }.value, top.value, g).dp
                val high = lerp(SMALL_HIGH.value, stageHigh.value, g).dp
                Box(Modifier.offset(y = y).fillMaxWidth().height(high).padding(horizontal = side).clip(shape).then(if (boxed) Modifier.background(Card2).then(if (g < 1f) Modifier.border(1.dp, Line, shape) else Modifier) else Modifier)) {
                    if (f.gone) Box(Modifier.fillMaxSize().padding(horizontal = 34.dp), contentAlignment = Alignment.Center) {
                        Text("The person who posted this file deleted it. The post and its comments stay.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, textAlign = TextAlign.Center)
                    } else {
                        FileStage(file, g, wide, stageHigh, f.name, Modifier.fillMaxSize().then(if (boxed) Modifier else Modifier.padding(vertical = lerp(4f, 0f, g).dp)))
                        // Small, a tap anywhere on it fills the screen; pages can still be slid.
                        if (!big && file.shown != null) {
                            if (boxed) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Full screen") { grow(true) }.clearAndSetSemantics {})
                            com.folenzo.app.ui.CircleButton(R.drawable.nk_full, "Full screen", Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 12.dp), fill = ON_PICTURE, ink = Color.White) { grow(true) }
                        }
                    }
                }
            }
        }
    }
    if (talking) CommentsPanel(p) { talking = false }
    // Pages are tapped through their own view, because a layer over them would stop the sliding.
    file.onTap = if (big) null else ({ grow(true) })
}

private val BAR = com.folenzo.app.ui.BAR_HEIGHT

@Composable
private fun NameLine(host: CommunitiesHost, p: Publication, f: PostFile, open: OpenedFile, alone: Boolean, onReport: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(extOf(p.kind, f.mime), fontSize = 12.ds, fontWeight = FontWeight.Bold, color = TextHi, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Card2).padding(horizontal = 6.dp, vertical = 4.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(f.name, fontSize = 14.ds, lineHeight = 17.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (f.gone) GONE else whatItIs(p.kind, f, open), fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1)
        }
        if (!f.gone) {
            val saved = Saves.has(p.id, f.index)
            KitIconButton(if (saved) R.drawable.nk_save_on else R.drawable.nk_save, (if (saved) "Remove the bookmark on " else "Bookmark ") + f.name, size = 20) { Saves.toggle(p, f) }
            if (alone) DownloadIcon(host, p, f)
        }
        if (onReport != null) PostDots(p, onReport)
    }
}

/** What its maker wrote about it, and its hashtags. */
@Composable
private fun About(p: Publication) {
    if (p.description.isNotBlank()) Text(p.description, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 18.dp).padding(top = 10.dp))
    if (p.hashtags.isNotEmpty()) Text(p.hashtags.joinToString(" ") { com.folenzo.app.ui.Keywords.tag(it) }, fontSize = 12.ds, lineHeight = 18.ds, color = Muted, modifier = Modifier.padding(horizontal = 18.dp).padding(top = 6.dp))
}

/** One file's download: an arrow, a turning ring while it comes, then a tick. Not there when the owner keeps it online. */
@Composable
private fun DownloadIcon(host: CommunitiesHost, p: Publication, f: PostFile) {
    if (!p.allowSaving || f.gone) return
    val running = "${p.id}|${f.index}" in Downloads.running
    val here = onPhone(host, p, f)
    if (running) Box(Modifier.size(48.dp).semantics { contentDescription = "Downloading ${f.name}" }, contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), color = TextHi, strokeWidth = 2.dp) }
    else KitIconButton(if (here) R.drawable.nk_check else R.drawable.nk_download, if (here) "Downloaded" else "Download ${f.name}", size = 20) { if (!here) Downloads.start(host.vm, p, f) }
}

@Composable
private fun PageNumber(file: OpenedFile, modifier: Modifier = Modifier) {
    Text("${file.pager.currentPage + 1} of ${file.pageCount}", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
}

/** Every file of the post in one row, the open one filled, with one button that downloads them all. */
@Composable
private fun OtherFiles(host: CommunitiesHost, p: Publication, files: List<PostFile>, now: PostFile, onPick: (Int) -> Unit) {
    Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val can = files.filter { !it.gone && p.allowSaving }
        if (can.size > 1) {
            val left = can.filterNot { onPhone(host, p, it) }
            val busy = can.any { "${p.id}|${it.index}" in Downloads.running }
            val say = if (left.isEmpty()) "All downloaded" else if (busy) "Downloading" else "Download all"
            Row(
                Modifier.height(44.dp).faced(false).pressable(enabled = left.isNotEmpty() && !busy, label = say) { left.forEach { Downloads.start(host.vm, p, it) } }
                    .semantics { if (left.isEmpty()) disabled() }.padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(14.dp), color = TextHi, strokeWidth = 1.8.dp)
                else Icon(painterResource(if (left.isEmpty()) R.drawable.nk_check else R.drawable.nk_download), null, Modifier.size(16.dp), tint = if (left.isEmpty()) Muted else TextHi)
                Text(say, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (left.isEmpty()) Muted else TextHi, maxLines = 1)
            }
        }
        files.forEach { x ->
            val on = x.index == now.index
            Row(
                Modifier.height(44.dp).faced(on).pressable(label = "Open ${x.name}") { onPick(x.index) }.semantics { selected = on }.padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(extOf(p.kind, x.mime), fontSize = 12.ds, fontWeight = FontWeight.Bold, color = if (on) OnPill.copy(alpha = 0.7f) else Muted)
                Text(x.name, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (on) OnPill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            }
        }
    }
}

/** Who posted it, with Follow; on my own post, that anyone can open it, and Delete. */
@Composable
private fun Maker(p: Publication, f: PostFile, modifier: Modifier, onComments: () -> Unit, open: (String, String) -> Unit) {
    val maker = remember(p.id) { MakerOf(p) }; val first = rememberSubscribeAsk()
    LaunchedEffect(maker) { maker.load() }
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxWidth()) {
        // Read aloud and comments on one passage live on the reading page.
        if (!f.gone && !runsCode(endingOf(f.mime)) && !isPicture(endingOf(f.mime)))
            Text("Read as text", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi,
                modifier = Modifier.padding(top = 6.dp).pressable(label = "Read as text") { open("read", "${p.id}|${f.index}") }.padding(vertical = 10.dp))
        if (p.allowDiscussions) CommentsLine(p, Modifier.padding(top = 6.dp), onComments)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (maker.mine) {
                Text("Posted. Anyone can open it.", fontSize = 13.ds, lineHeight = 18.ds, color = TextHi, modifier = Modifier.weight(1f))
                if (!f.gone) DeleteFile(p, f)
            } else {
                Column(Modifier.weight(1f).pressable(label = "Open ${p.byline}") { if (p.personal && p.communityHandle.isNotBlank()) open("person", p.communityHandle) else if (!p.personal) open("community", p.communityId) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.byline, fontSize = 13.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Verified(p.verified)
                    }
                    Text(maker.about.ifBlank { "Subscribe for new files." }, fontSize = 13.ds, lineHeight = 18.ds, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                maker.following?.let { on ->
                    Box(Modifier.padding(start = 10.dp).height(44.dp).widthIn(min = 76.dp).faced(!on)
                        .pressable(label = if (on) "Unsubscribe from ${p.byline}" else "Subscribe to ${p.byline}") { if (on) scope.launch { maker.toggle() } else first(p.communityName, !p.personal) { scope.launch { maker.toggle() } } }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        Text(if (on) "Subscribed" else "Subscribe", fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (on) TextHi else OnPill)
                    }
                }
            }
        }
        maker.problem?.let { Text(it, fontSize = 13.ds, color = Danger, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** The person or the community behind a post: their own line, and whether I am subscribed to them (null: not known yet). */
internal class MakerOf(val p: Publication) {
    private val key = if (p.personal) p.communityHandle else p.communityId
    var about by mutableStateOf(Seen.communities[p.communityId]?.description.orEmpty())
    private var was by mutableStateOf(Seen.communities[p.communityId]?.following)
    val following get() = subscribed[key] ?: was
    var mine by mutableStateOf(Seen.communities[p.communityId]?.isAdmin == true)
    var problem by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)

    suspend fun load() {
        try {
            if (p.personal) { if (p.communityHandle.isNotBlank()) Api.personPage(p.communityHandle).person.let { about = it.bio; was = it.youFollow; mine = it.me } }
            else Seen.keep(Api.community(p.communityId)).let { about = it.description; was = it.following; mine = it.isAdmin }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { } // the file still opens; Subscribe just isn't offered
    }

    /** Subscribes, or stops. This post is what brought the subscriber. */
    suspend fun toggle() {
        val on = !(following ?: return)
        if (busy) return
        busy = true; problem = null
        Came.from(p)
        try {
            if (p.personal) subscribePerson(p.communityHandle, p.byline, on)
            else subscribeCommunity(Seen.communities[p.communityId] ?: Seen.keep(Api.community(p.communityId)), on)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) { problem = (e as? ApiError)?.message ?: "Can't reach ${com.folenzo.app.ui.Brand.name} right now. Try again."
        } finally { busy = false }
    }
}
