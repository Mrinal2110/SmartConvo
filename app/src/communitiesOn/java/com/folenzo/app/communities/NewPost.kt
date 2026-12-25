package com.folenzo.app.communities

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.engine.library.Hashtags
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.FieldFill
import com.folenzo.app.ui.FieldLine
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.KitIconButton
import com.folenzo.app.ui.KitMenu
import com.folenzo.app.ui.KitTop
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.Settle
import com.folenzo.app.ui.TAB_HOME
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.bleed
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * New post (round 2, 23 Dec): files, a description, one button that reads them on the phone, then the hashtags found in them and the
 * same button posts. Nothing is sent before that. It goes on the person's own page; no community is needed. [arg] is a community's id to post there
 * instead, optionally followed by "|doc=<id>" or "|space=<id>" for a My Space file, "|tag=<hashtag>", or "|draft=<id>" to
 * finish an upload that stopped. "|you" is the + beside the name on You: Files, Article and
 * Code pin stand on top there, as that + has no menu. Notices, text updates and My Space files whose original isn't kept still use the older
 * [PublishPage]. The post itself is kept in [NewPost], so leaving this page loses nothing.
 */
@Composable
internal fun NewPostPage(host: CommunitiesHost, arg: String) {
    val parts = arg.split('|')
    fun given(key: String) = parts.firstOrNull { it.startsWith("$key=") }?.removePrefix("$key=")
    val fromDraft = given("draft")?.let { Seen.publications[it] }
    var older by remember { mutableStateOf("notice" in parts || fromDraft?.kind == "text") }
    if (older) { PublishPage(host, arg); return }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val still = LocalReduceMotion.current
    var reading by remember { mutableStateOf(false) }
    var pinning by remember { mutableStateOf(false) }
    var explained by rememberSaveable { mutableStateOf(false) }
    var taken by rememberSaveable { mutableStateOf(false) } // what [arg] brought is in; coming back doesn't add it again
    var mine by remember { mutableStateOf<List<Community>>(emptyList()) } // the ones they post for
    val post = NewPost
    val busy = post.step == PostStep.READING || post.step == PostStep.READ
    val scroll = rememberScrollState()

    LaunchedEffect(arg) {
        if (taken) return@LaunchedEffect
        taken = true
        post.into(parts.first().ifBlank { null })
        given("tag")?.let(post::startWith)
        fromDraft?.let { d -> if (post.description.isBlank()) post.description = d.description; Api.drop(d.id); Seen.publications.remove(d.id) }
        given("space")?.let { fromSpace(it) }?.let(post::add)
        given("doc")?.let { host.vm.document(it) }?.let { d -> pickedFromSpace(host.vm, d)?.let(post::add) ?: run { older = true } }
    }
    val askNotices = rememberNoticeAsk() // who posts hears about the comments
    LaunchedEffect(Unit) {
        mine = try { Api.following().second } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }
    LaunchedEffect(post.step) {
        // The hashtags come in under the description: bring them into view.
        if (post.step == PostStep.READY) { delay(60); if (still) scroll.scrollTo(scroll.maxValue) else scroll.animateScrollTo(scroll.maxValue) }
    }
    if (pinning) CodeSheet(onClose = { pinning = false }, title = "New code pin", onKeep = null, onPost = { m ->
        pinning = false
        scope.work({}, { UndoNote.show(it) }) { post.add(looked("${m.name}.${m.ending}", mimeOf("x.${m.ending}"), m.bytes)) }
    })
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val room = Api.MAX_FILES - post.items.size
        if (uris.size > room) UndoNote.show("A post holds up to ${Api.MAX_FILES} files")
        scope.work({ reading = it }, { UndoNote.show(it) }) {
            for (uri in uris.take(room)) try { post.add(anyFileFrom(context, uri)) } catch (e: ApiError) { UndoNote.show(e.message.orEmpty()) }
            post.join()
        }
    }

    StillPage() // under the page, where it can't be seen
    Column(Modifier.fillMaxSize().background(Bg).navigationBarsPadding().imePadding().padding(horizontal = 18.dp)) {
        KitTop("New post", { host.back() }, subtitle = post.community?.takeIf { mine.isEmpty() }?.let { Seen.communities[it]?.name }, edge = 18.dp)
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            if ("you" in parts) Kinds(busy, onArticle = { host.open("article", post.community.orEmpty()) }) { pinning = true }
            ConfirmEmailBanner()
            if (fromDraft != null && post.items.isEmpty()) Text("Choose the files again to finish this post.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(top = 8.dp))
            if (mine.isNotEmpty()) PostAs(host, mine, post.community) { if (!busy) post.into(it) }
            Row(Modifier.padding(top = 10.dp, bottom = 6.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Label("Files")
                Box(Modifier.semantics { stateDescription = if (explained) "Open" else "Closed" }) { KitIconButton(R.drawable.nk_info, "Which files can I add?", tint = if (explained) TextHi else Muted, size = 18) { explained = !explained } }
            }
            AnimatedVisibility(explained, enter = if (still) EnterTransition.None else expandVertically(tween(200, easing = Settle)), exit = if (still) ExitTransition.None else shrinkVertically(tween(200, easing = Settle))) { WhatFits() }
            FilesRow(host, busy, reading, onPick = { picker.launch(arrayOf("*/*")) })
            Label("Description", Modifier.padding(top = 20.dp, bottom = 8.dp))
            Words(post.description, { post.description = it.take(600) }, asks(post.lead?.file?.ending))
            if (post.askRights) Box(Modifier.padding(top = 14.dp)) { Promise(post.rights) { post.rights = it } }
            if (post.step == PostStep.READY) TagsSection(post.tags, still, "files", post.kinds, post::cutTag, post::addTag)
            else Text("Nothing leaves your phone until you tap Post.", fontSize = 13.ds, lineHeight = 18.ds, color = Muted, modifier = Modifier.padding(top = 16.dp))
            Box(Modifier.height(18.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GoButton(still, enabled = Folenzo.verified.value) {
                focus.clearFocus()
                when {
                    post.step == PostStep.READY -> post.post(host.vm).let { missing ->
                        if (missing == null) { if (PushTokens.enable()) askNotices(); UndoNote.clear(); host.vm.pendingPlace = TAB_HOME } else if (missing.isNotEmpty()) UndoNote.show(missing)
                    }
                    post.items.isEmpty() -> UndoNote.show("Add a file first")
                    else -> { UndoNote.clear(); post.read(host.vm.getApplication()) }
                }
            }
            if (post.step == PostStep.READING) Box(
                Modifier.height(44.dp).faced(false).pressable(label = "Cancel") { post.reset() }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center,
            ) { Text("Cancel", fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi) }
        }
    }
}

/** What to post: files stay here, an article has its own page, and a code pin opens the code box. */
@Composable
private fun Kinds(busy: Boolean, onArticle: () -> Unit, onPin: () -> Unit) = Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf("Files" to {}, "Article" to onArticle, "Code pin" to onPin).forEachIndexed { i, (name, go) ->
        val on = i == 0
        Box(
            Modifier.height(44.dp).faced(on).then(if (on || busy) Modifier else Modifier.pressable(label = name, onClick = go))
                .semantics(mergeDescendants = true) { role = Role.Tab; selected = on }.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text(name, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = if (on) OnPill else TextHi, maxLines = 1) }
    }
}

/** A picture, web page or code file kept in My Space, for a post. */
private suspend fun fromSpace(id: String): Picked? {
    val f = SpaceFiles.find(id) ?: return null
    return SpaceFiles.read(id)?.let { looked(nameWithExt(f.name, f.mime), f.mime, it, id) }
}

/** "term_2-timetable.pdf" is shown as "term 2-timetable", as the cloud does it. */
internal fun titleOf(name: String): String = name.substringBeforeLast('.').ifBlank { name }.replace('_', ' ').trim().take(140).let { if (it.length < 2) "File $it".trim() else it }

/** What the empty description asks, by the file that opens first. */
private fun asks(ending: String?): String = when {
    ending == null -> "What is it, in a line or two?"
    ending == "py" -> "What does this code do?"
    runsCode(ending) || ending == "css" -> "What does it do, and how do people use it?"
    isPicture(ending) -> "What is it, and how did you make it?"
    ending in setOf("xlsx", "xls", "csv") -> "What does this sheet work out?"
    else -> "What is it about, and who is it for?"
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi)

@Composable
private fun WhatFits() = Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
    listOf(
        "Documents" to "PDF, Word, text", "Art and comics" to "JPG, PNG, WebP, GIF", "Web pages" to "HTML, with its CSS and JavaScript",
        "Code" to "Python, JSON", "Other files" to "We look at these before they go up", "Limit" to "${Api.MAX_FILES} files, 25 MB each",
    ).forEach { (what, which) ->
        Row(Modifier.semantics(mergeDescendants = true) {}) {
            Text(what, Modifier.width(112.dp), fontSize = 13.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            Text(which, Modifier.weight(1f), fontSize = 12.ds, lineHeight = 17.ds, color = Muted)
        }
    }
}

private val THUMB_W = 118.dp
private val THUMB_H = 157.dp

@Composable
private fun FilesRow(host: CommunitiesHost, busy: Boolean, reading: Boolean, onPick: () -> Unit) {
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var coding by remember { mutableStateOf(false) }
    val post = NewPost
    val add: @Composable () -> Unit = { AddMenu(host, menu, { menu = false }, onPick) { coding = true } }
    if (coding) CodeSheet(onClose = { coding = false }, onKeep = null, onPost = { m ->
        coding = false
        scope.work({}, { UndoNote.show(it) }) { post.add(looked("${m.name}.${m.ending}", mimeOf("x.${m.ending}"), m.bytes)) }
    })
    if (post.items.isEmpty()) {
        val edge = TextHi.copy(alpha = 0.28f)
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(14.dp))
                .drawBehind { val w = 1.dp.toPx(); drawRoundRect(edge, cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))) }
                .pressable(label = "Add your files", enabled = !reading) { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.nk_plus), null, Modifier.size(26.dp), tint = TextHi)
                Text(if (reading) "Reading your files" else "Add your files", fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            }
            add()
        }
        return
    }
    val context = LocalContext.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    Row(Modifier.fillMaxWidth().bleed(18.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        post.items.forEach { item ->
            androidx.compose.runtime.key(item) {
                LaunchedEffect(item) { item.open.open(context, measurer, density, { Suppliers.gather(context, it) }) { item.file.bytes } }
                val main = post.several && post.lead === item
                val edge = TextHi
                val shape = RoundedCornerShape(10.dp)
                Box(Modifier.width(THUMB_W)) {
                    Column {
                        Box(
                            // The frame of the main file sits outside the picture, so nothing in the row moves.
                            Modifier.then(if (main) Modifier.drawBehind { val w = 2.dp.toPx(); drawRoundRect(edge, androidx.compose.ui.geometry.Offset(-w, -w), androidx.compose.ui.geometry.Size(size.width + 2 * w, size.height + 2 * w), CornerRadius(12.dp.toPx())) } else Modifier)
                                .size(THUMB_W, THUMB_H).clip(shape).background(Card2).border(1.dp, Line, shape),
                        ) {
                            FileThumb(item.open, THUMB_W, THUMB_H, item.name, item.file.ending.uppercase())
                            // Over the picture, so a web page in it never takes the tap.
                            Box(Modifier.fillMaxSize().then(if (post.several && !busy) Modifier.pressable(label = "Open this first") { post.opensFirst(item) } else Modifier)
                                .semantics { contentDescription = item.name + if (post.several) ", tap to open this first" else ""; selected = main; if (post.several) role = Role.Button })
                            if (main) Row(
                                Modifier.align(Alignment.BottomStart).padding(7.dp).clip(RoundedCornerShape(6.dp)).background(Pill).padding(start = 6.dp, end = 9.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) { Icon(painterResource(R.drawable.nk_check), null, Modifier.size(13.dp), tint = OnPill); Text("Main", fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = OnPill) }
                        }
                        Text(item.name, fontSize = 12.ds, lineHeight = 16.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                    }
                    if (!busy) Box(
                        Modifier.align(Alignment.TopEnd).offset(7.dp, (-3).dp).size(44.dp).clip(CircleShape).pressable(label = "Take out ${item.name}") { post.remove(item) }.semantics { contentDescription = "Take out ${item.name}"; role = Role.Button },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xB8141619)), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.nk_close), null, Modifier.size(12.dp), tint = Color.White) } }
                }
            }
        }
        if (post.items.size < Api.MAX_FILES && !busy) Box(
            Modifier.size(64.dp, THUMB_H).clip(RoundedCornerShape(10.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(10.dp)).pressable(label = "Add more files", enabled = !reading) { menu = true }
                .semantics { contentDescription = if (reading) "Reading your files" else "Add more files"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_plus), null, Modifier.size(24.dp), tint = Muted); add() }
    }
    stillMissing(post.items)?.let { Text(it, fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) }
}

/** What code in the post asks for that it won't have in folenzo, so its maker knows before posting. */
internal fun stillMissing(items: List<PostItem>): String? = items.firstNotNullOfOrNull { (it.open.shown as? Shown.Live)?.let { s -> wontWork(s.supplies) } }

/** From the phone, or one of the person's own My Space files that isn't posted yet: the six newest. */
@Composable
private fun AddMenu(host: CommunitiesHost, open: Boolean, onClose: () -> Unit, onPick: () -> Unit, onCode: () -> Unit) {
    val scope = rememberCoroutineScope()
    val vm = host.vm
    val here = NewPost.items.mapNotNull { it.file.spaceId }.toSet()
    val mine = if (!open) emptyList() else (vm.documents.filter { Links.byDoc[it.docId] == null }.map { Triple(it.docId, vm.titleOf(it.docId), it.importedAtMillis) } +
        SpaceFiles.rows.filter { it.from == null }.map { Triple(it.id, it.name, it.at) }).filter { it.first !in here && it.first !in Posted.of }.sortedByDescending { it.third }.take(6)
    KitMenu(open, onClose, modifier = Modifier.widthIn(min = 210.dp, max = 290.dp)) {
        @Composable fun row(text: String, icon: Int, go: () -> Unit) = DropdownMenuItem(
            { Text(text, fontSize = 14.ds, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            { onClose(); go() }, leadingIcon = { Icon(painterResource(icon), null, Modifier.size(18.dp), tint = Muted) },
        )
        row("From this phone", R.drawable.nk_up, onPick)
        row("Your code", R.drawable.nk_paste, onCode)
        mine.forEach { (id, name, _) -> row(name, R.drawable.nk_stack) {
            scope.work({}, { UndoNote.show(it) }) {
                val f = vm.document(id)?.let { pickedFromSpace(vm, it) } ?: fromSpace(id)
                if (f != null) NewPost.add(f) else UndoNote.show("Only its text is kept here, so choose the file from your phone")
            }
        } }
    }
}

@Composable
private fun Words(value: String, onChange: (String) -> Unit, hint: String) {
    var on by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val style = TextStyle(fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, fontFamily = com.folenzo.app.ui.Serif)
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().onFocusChanged { on = it.isFocused }.semantics { contentDescription = "Description" }, textStyle = style, minLines = 3, cursorBrush = SolidColor(TextHi),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { field ->
            Box(Modifier.clip(shape).background(FieldFill).border(1.dp, if (on) TextHi else FieldLine, shape).padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (value.isEmpty()) Text(hint, style = style, color = Muted)
                field()
            }
        },
    )
}

/** The hashtags of a post, found in its [where] ("files" or "text"). [kinds]: what the post is, which stands on it by itself and can't be taken out. [onAdd] says false for what can't be a hashtag. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagsSection(tags: List<String>, still: Boolean, where: String, kinds: List<String>, onCut: (String) -> Unit, onAdd: (String) -> Boolean) {
    val full = tags.size >= Hashtags.MAX_ON_POST
    var typed by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(top = 22.dp)) {
        Rise(0, still) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Label("Hashtags") }
                Text("${tags.size}/${Hashtags.MAX_ON_POST}", fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = if (full) TextHi else Muted, modifier = Modifier.semantics { contentDescription = "${tags.size} of ${Hashtags.MAX_ON_POST} hashtags" })
            }
        }
        Rise(1, still) {
            Text(
                if (full) "Take one out to add your own." else if (tags.isEmpty()) "Add at least one topic, so people can find it." else "Found in your $where. Take out any, or add your own.",
                fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 2.dp, bottom = 11.dp),
            )
        }
        kinds.forEach { k -> Rise(1, still) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(Card2).heightIn(min = 40.dp).padding(horizontal = 13.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(Keywords.tag(k), fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1)
                Text("Added by ${com.folenzo.app.ui.Brand.name} on every ${if (k == "article") "article" else "code pin"}", fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.weight(1f))
            }
        } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEachIndexed { i, t ->
                androidx.compose.runtime.key(t) {
                    Rise(i + 2, still) {
                        Row(
                            Modifier.height(44.dp).faced(false).pressable(label = "Take out ${Keywords.tag(t)}") { onCut(t) }.padding(start = 13.dp, end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(Keywords.tag(t), fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1)
                            Icon(painterResource(R.drawable.nk_close), null, Modifier.size(14.dp), tint = Muted)
                        }
                    }
                }
            }
            if (!full) TagField({ typed }, { typed = it }, onAdd)
        }
        // While typing, the whole list is there to choose from, also hashtags nobody has posted with.
        val found = if (full) emptyList() else (Keywords.listed(typed) + com.folenzo.app.ui.foundHashtags(typed)).distinct().filter { it !in tags }.take(8)
        if (found.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            found.forEach { t ->
                Box(Modifier.height(44.dp).border(1.dp, Line, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).pressable(label = "Add ${Keywords.tag(t)}") { typed = ""; onAdd(t) }.padding(horizontal = 13.dp), contentAlignment = Alignment.Center) {
                    Text(Keywords.tag(t), fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun TagField(now: () -> String, onType: (String) -> Unit, onAdd: (String) -> Boolean) {
    var on by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val style = TextStyle(fontSize = 14.ds, color = TextHi, fontFamily = com.folenzo.app.ui.Serif)
    fun put() {
        // Read here, not when drawn: Done can come right after the last letter.
        if (now().isBlank()) return
        val kind = Hashtags.typed(now())?.takeIf { it in Hashtags.KINDS }
        if (kind != null) { onType(""); UndoNote.show("${Keywords.tag(kind)} comes by itself on every $kind") }
        else if (onAdd(now())) onType("") else UndoNote.show("One to three words in English letters and numbers")
    }
    BasicTextField(
        now(), { onType(it.replace("\n", "").take(24)) },
        Modifier.width(176.dp).onFocusChanged { on = it.isFocused }.semantics { contentDescription = "Add your own hashtag" },
        textStyle = style, singleLine = true, cursorBrush = SolidColor(TextHi),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false), keyboardActions = KeyboardActions(onDone = { put() }),
        decorationBox = { field ->
            Row(Modifier.height(44.dp).border(if (on) 2.dp else 1.dp, if (on) TextHi else Line, shape).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("#", style = style, color = Muted)
                Box(Modifier.padding(start = 2.dp)) { if (now().isEmpty()) Text("Add your own", style = style, color = Muted, maxLines = 1); field() }
            }
        },
    )
}

/** Comes up softly, each a little after the one before. */
@Composable
private fun Rise(at: Int, still: Boolean, content: @Composable () -> Unit) {
    val up = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (up.value < 1f) { delay(at.coerceAtMost(9) * 35L); up.animateTo(1f, tween(200, easing = Settle)) } }
    Box(Modifier.graphicsLayer { alpha = up.value; translationY = (1 - up.value) * 8.dp.toPx() }) { content() }
}

/** The one button at the bottom. Its own fill is the progress. */
@Composable
private fun RowScope.GoButton(still: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val post = NewPost
    val reading = post.step == PostStep.READING
    val says = when (post.step) { PostStep.READING -> post.says; PostStep.READ -> "Ready"; PostStep.READY -> "Post"; PostStep.FILES -> "Next" }
    val fill by animateFloatAsState(post.progress, if (still || post.progress == 0f) snap() else tween(150, easing = LinearEasing), label = "read")
    @Composable fun face(on: Color) = Row(Modifier.fillMaxSize(), Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (post.step == PostStep.READ) Icon(painterResource(R.drawable.nk_check), null, Modifier.size(19.dp), tint = on)
        Text(says, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = on, maxLines = 1, style = androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
    }
    Box(
        Modifier.weight(1f).height(44.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.clip(RoundedCornerShape(8.dp)).background(if (reading) TextHi.copy(alpha = 0.13f).compositeOver(Bg) else Pill)
            .then(if (reading || post.step == PostStep.READ || !enabled) Modifier else Modifier.pressable(label = says, onClick = onClick))
            .semantics(mergeDescendants = true) { role = Role.Button; liveRegion = LiveRegionMode.Polite },
    ) {
        face(if (reading) TextHi else OnPill)
        if (reading) Box(Modifier.fillMaxSize().clearAndSetSemantics {}.drawWithContent { clipRect(right = size.width * fill) { this@drawWithContent.drawContent() } }.background(Pill)) { face(OnPill) }
    }
}

/** Home's slim line while a post is on its way: what it is, and a thin line under it that fills as its files go up. */
@Composable
internal fun PostingLine(left: Posting.Left, still: Boolean, onAgain: () -> Unit) {
    val fill = remember(left) { Animatable(0f) }
    LaunchedEffect(left, Posting.state) {
        when {
            Posting.state == Posting.State.DONE -> if (still) fill.snapTo(1f) else fill.animateTo(1f, tween(200))
            still -> fill.snapTo(0.5f)
            Posting.state == Posting.State.GOING -> snapshotFlow { Posting.progress }.collectLatest { up ->
                fill.animateTo((0.08f + 0.72f * up).coerceAtLeast(fill.value), tween(if (up < 1f) 400 else 900, easing = Settle))
                if (up >= 1f) fill.animateTo(0.97f, tween(12_000, easing = LinearEasing)) // up; the server is reading them
            }
        }
    }
    val failed = Posting.state == Posting.State.FAILED
    val ink = TextHi
    val rest = Line
    Row(
        Modifier.fillMaxWidth().then(if (failed) Modifier.pressable(label = "Open it again", onClick = onAgain) else Modifier)
            .drawBehind { val h = 2.dp.toPx(); val y = size.height - h
                drawRect(rest, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h))
                if (!failed) drawRect(ink, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width * fill.value, h)) }
            .heightIn(min = 58.dp).padding(horizontal = 32.dp, vertical = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        com.folenzo.app.ui.TypeSquare(left.type)
        Column(Modifier.weight(1f)) {
            Text(if (failed) "Couldn't post" else if (Posting.state == Posting.State.DONE) "Posted" else "Posting", fontSize = 14.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            Text(if (failed) "${Posting.problem.trimEnd('.')}. Tap to open it again." else left.description, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = if (failed) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
        if (Posting.state == Posting.State.DONE) Icon(painterResource(R.drawable.nk_check), null, Modifier.size(22.dp), tint = TextHi)
    }
}
