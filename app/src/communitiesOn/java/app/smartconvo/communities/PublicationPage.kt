package app.smartconvo.communities

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.ui.BookSerif
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Tint
import app.smartconvo.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Paragraph-like blocks a reader reads and discusses, in order. Each is a passage "b{ordinal}". */
private fun readable(d: DocumentRevision) = d.blocks.filter {
    it.text.isNotBlank() && it.kind in setOf(BlockKind.PARAGRAPH, BlockKind.HEADING, BlockKind.LINE, BlockKind.FIELD)
}

private fun passageId(ordinal: Int) = "b$ordinal"

/** Opens a publication in memory only: its own small library, never mixed with My Space (beta). */
private suspend fun openInMemory(p: Publication): Pair<DocumentRevision, AnswerEngine> = withContext(Dispatchers.IO) {
    val bytes = Api.download(p)
    val lib = app.smartconvo.engine.library.Library("community", app.smartconvo.engine.library.InMemoryStore())
    val name = if (p.kind == "text") "${p.title.take(80)}.txt" else fileName(p)
    val extracted = app.smartconvo.engine.extract.Importer.extract(
        name, bytes, app.smartconvo.engine.extract.PdfTextSource { b -> app.smartconvo.data.PdfBoxTextSource().read(b) },
    )
    when (val r = lib.add(extracted)) {
        is app.smartconvo.engine.library.CommitResult.Committed -> r.revision to AnswerEngine(lib)
        is app.smartconvo.engine.library.CommitResult.Rejected -> throw app.smartconvo.engine.extract.ImportException(r.reason)
    }
}

/**
 * Kit 11: a publication. Cover, title, who published it, then Read, Ask, Listen and Save; the description and
 * the contents. Read opens the reader (kit 13) where each passage has its discussion and reactions (kit 17).
 * Save keeps a copy in My Space when the publisher allows it; otherwise everything happens in memory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PublicationPage(host: CommunitiesHost, id: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var p by remember { mutableStateOf(Seen.publications[id]) }
    var community by remember { mutableStateOf<Community?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var mem by remember { mutableStateOf<Pair<DocumentRevision, AnswerEngine>?>(null) }
    var reading by remember { mutableStateOf<Int?>(null) }
    var asking by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var privately by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    val listener = remember { Listener(context) }
    DisposableEffect(Unit) { onDispose { listener.shutdown() } }
    LaunchedEffect(id) {
        runCatching { Seen.keep(Api.publication(id)) }.onSuccess { p = it }.onFailure { if (p == null) error = (it as? ApiError)?.message ?: "Couldn't open this upload." }
        p?.let { pub -> runCatching { community = Seen.keep(Api.community(pub.communityId)) } }
        CommunitiesEntry.event(Event.PUBLICATION_OPEN)
    }
    val pub = p
    if (pub == null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) { KitTop("", host.back); if (error == null) Spinner() else Status(error, true) }
        return
    }
    val link = Links.forPublication(pub.id)?.takeIf { it.sha256 == pub.sha256 && host.vm.document(it.docId) != null }

    /** The text, from My Space when saved there, else opened in memory once. */
    fun withDoc(then: (DocumentRevision) -> Unit) {
        link?.let { l -> host.vm.document(l.docId)?.let { then(it); return } }
        mem?.let { then(it.first); return }
        error = null
        scope.work({ busy = it }, { error = if (it.contains("can't do that", true)) "Follow ${pub.communityName} to read it." else it }) {
            try { mem = openInMemory(pub) } catch (e: app.smartconvo.engine.extract.ImportException) { throw ApiError(0, e.message ?: "Couldn't read it.") }
            then(mem!!.first)
        }
    }

    fun save() {
        if (!pub.allowSaving) { error = "${pub.communityName} keeps this online only."; return }
        if (link != null) { removing = true; return }
        scope.work({ busy = it }, { error = if (it.contains("can't do that", true)) "Follow ${pub.communityName} to save it." else it }) {
            Api.save(pub.id, true)
            val bytes = Api.download(pub)
            val done: (String?) -> Unit = { docId ->
                if (docId == null) error = "This upload couldn't be saved on this phone."
                else { Links.save(Link(pub.id, docId, pub.sha256, pub.title, pub.communityName)); p = pub.copy(saves = pub.saves + 1) }
            }
            if (pub.kind == "text") host.vm.importText(pub.title, bytes.decodeToString(), done) else host.vm.importBytes(fileName(pub), bytes, done)
        }
    }

    val start = reading
    if (start != null) {
        BackHandler { reading = null }
        val doc = link?.let { host.vm.document(it.docId) } ?: mem?.first
        if (doc != null) { Reader(pub, doc, start, back = { reading = null }); return }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)) {
        item {
            KitTop("", host.back) {
                Box {
                    KitIconButton(R.drawable.nk_more, "More") { menu = true }
                    DropdownMenu(menu, { menu = false }, containerColor = Card) {
                        DropdownMenuItem({ Text("Open ${pub.communityName}") }, { menu = false; host.open("community", pub.communityId) })
                        DropdownMenuItem({ Text("Ask ${pub.communityName} privately") }, { menu = false; privately = "" })
                        if (community?.isAdmin == true) DropdownMenuItem({ Text("Remove upload", color = Danger) }, {
                            menu = false
                            scope.work({ busy = it }, { error = it }) { Api.withdraw(pub.id); host.back() }
                        })
                        else DropdownMenuItem({ Text("Report") }, { menu = false; reporting = true })
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(pub, Modifier.padding(top = 8.dp).shadow(18.dp, RoundedCornerShape(10.dp)).width(176.dp).height(252.dp), showTitle = !pub.hasCover && pub.category != "book", corner = 10)
                Text(pub.title, style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 22.dp))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val bits = listOfNotNull(pub.communityName, if (pub.verified) "verified" else null, pub.pages?.let { "$it pages" } ?: categoryName(pub.category).lowercase())
                    Text(bits.joinToString(" · "), fontSize = 15.sp, color = Muted, modifier = Modifier.pressable { host.open("community", pub.communityId) })
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile("Read", R.drawable.nk_book, main = true, Modifier.weight(1f), enabled = !busy) { withDoc { reading = 0 } }
                ActionTile("Ask", R.drawable.nk_spark, false, Modifier.weight(1f), enabled = !busy) {
                    if (link != null) host.openChat(link.docId) else withDoc { asking = true }
                }
                ActionTile(if (listener.speaking) "Stop" else "Listen", R.drawable.nk_listen, false, Modifier.weight(1f), enabled = !busy) {
                    if (listener.speaking) listener.stop() else withDoc { d -> listener.play(readable(d).map { it.text }) }
                }
                ActionTile(
                    when { link != null -> "Saved"; pub.allowSaving -> "Save"; else -> "Online" }, R.drawable.nk_save, link != null && false,
                    Modifier.weight(1f), enabled = !busy && pub.allowSaving, on = link != null,
                ) { save() }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp).height(3.dp).clip(CircleShape), color = Pill, trackColor = Card2)
            Status(error, true)
            NowReading(listener)
        }
        if (pub.description.isNotEmpty()) item { Text(pub.description, fontSize = 17.sp, lineHeight = 25.sp, modifier = Modifier.padding(top = 18.dp)) }
        // The hashtags dore picked from this file: what brings it to readers' Home.
        if (pub.hashtags.isNotEmpty()) item { Text(hashtagLine(pub.hashtags), fontSize = 14.sp, lineHeight = 21.sp, color = GoldText, modifier = Modifier.padding(top = 12.dp)) }
        if (pub.contents.isNotEmpty()) {
            item { Overline("Contents", Modifier.padding(top = 8.dp)) }
            itemsIndexed(pub.contents) { i, (t, page) ->
                Row(
                    Modifier.fillMaxWidth().pressable { withDoc { d -> reading = readable(d).indexOfFirst { it.text.trim() == t }.coerceAtLeast(0) } }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1} · $t", fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (page != null) Text("p. $page", fontSize = 14.sp, color = Muted)
                }
                Hairline()
            }
        }
        item {
            val stats = listOfNotNull(
                pub.discussions.takeIf { it > 0 }?.let { count(it, "discussion") }, pub.saves.takeIf { it > 0 }?.let { "$it saved" },
                shortDate(pub.publishedAt).takeIf { it.isNotEmpty() },
            )
            Text(stats.joinToString(" · "), fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 18.dp))
            Text(
                if (pub.allowSaving) "Save keeps a copy in My Space, so reading, listening and questions work offline."
                else "${pub.communityName} keeps this online only: it is read on this phone without being saved.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    if (asking) mem?.let { (doc, engine) ->
        ModalBottomSheet({ asking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
            AskInMemory(pub, doc, engine) { q -> asking = false; privately = q }
        }
    }
    privately?.let { q -> AskPublisherDialog(Link(pub.id, link?.docId.orEmpty(), pub.sha256, pub.title, pub.communityName), q) { privately = null } }
    if (reporting) ReportDialog("publication", pub.id) { reporting = false }
    if (removing && link != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Remove from My Space?") },
        text = { Text("The copy on this phone is deleted. You can save it again later.") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                removing = false
                host.vm.delete(link.docId)
                Links.prune(host.vm.documents.map { it.docId }.toSet() - link.docId)
                scope.work({}, {}) { Api.save(pub.id, false) }
            }) { Text("Remove", color = Danger) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { removing = false }) { Text("Cancel", color = TextHi) } },
    )
}

/** One of the four square actions under the title (kit 11). The main one is amber. */
@Composable
private fun ActionTile(label: String, icon: Int, main: Boolean, modifier: Modifier, enabled: Boolean = true, on: Boolean = false, onClick: () -> Unit) {
    val bg = when { main -> Pill; on -> Tint; else -> Card }
    val fg = when { main -> OnPill; on -> GoldText; enabled -> TextHi; else -> Muted }
    Column(
        modifier.height(74.dp).clip(RoundedCornerShape(18.dp)).background(bg)
            .then(if (main) Modifier else Modifier.border(0.5.dp, Line, RoundedCornerShape(18.dp)))
            .pressable(enabled = enabled, label = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = fg)
        Spacer(Modifier.height(6.dp))
        Text(label, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = fg)
    }
}

/** Ask about a publication that isn't saved: dore answers from the copy in memory; else ask the publisher. */
@Composable
private fun AskInMemory(p: Publication, doc: DocumentRevision, engine: AnswerEngine, sendPrivately: (String) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<app.smartconvo.engine.AnswerRecord?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text("Ask about ${p.title}", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(12.dp))
        KitField(question, { question = it.take(500); answer = null }, "Your question", minLines = 2)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(if (busy) "Checking" else "Ask", enabled = !busy && question.isNotBlank(), visual = 38.dp) {
                busy = true; error = null
                scope.work({ busy = it }, { error = it }) {
                    answer = withContext(Dispatchers.Default) { engine.ask(question.trim()) }
                    CommunitiesEntry.event(answer?.outcome?.let { Event.answer(it) })
                }
            }
            QuietButton("Ask ${p.communityName} privately", enabled = question.isNotBlank()) { sendPrivately(question.trim()) }
        }
        Status(error, true)
        answer?.let { a ->
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(Card2).padding(14.dp)) {
                Text(a.display, fontSize = 17.sp, lineHeight = 24.sp)
                a.citations.take(2).forEach { c -> Text("“${c.spanText}”", fontFamily = BookSerif, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        Text("Answers come only from ${doc.name.substringBeforeLast('.')}.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 12.dp))
    }
}

/**
 * Kit 13 and 17: the reader. Book serif on the page, a small discussion mark beside each passage (amber with a
 * count when people are talking about it), and a slim progress line at the foot. Tapping a passage opens its
 * reactions and discussion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reader(p: Publication, doc: DocumentRevision, start: Int, back: () -> Unit) {
    val blocks = remember(doc) { readable(doc) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceIn(0, (blocks.size - 1).coerceAtLeast(0)))
    var stats by remember { mutableStateOf<Map<String, PassageStats>>(emptyMap()) }
    var open by remember { mutableStateOf<app.smartconvo.engine.Block?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(p.id, reload) { runCatching { stats = Api.passages(p.id) } }
    val at by remember { derivedStateOf { list.firstVisibleItemIndex } }
    val heading = remember(at, blocks) { blocks.take(at + 1).lastOrNull { it.kind == BlockKind.HEADING }?.text }
    val page = blocks.getOrNull(at)?.locator?.page
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = 12.dp)) { KitTop(p.title, back, edge = 12.dp, subtitle = heading ?: p.communityName) }
        Hairline()
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(start = 22.dp, end = 10.dp, top = 16.dp, bottom = 24.dp)) {
            items(blocks, key = { it.ordinal }) { b ->
                val s = stats[passageId(b.ordinal)]
                val talk = (s?.discussions ?: 0)
                Row(Modifier.fillMaxWidth().pressable(label = "Discuss this passage") { open = b }.padding(vertical = 8.dp)) {
                    if (b.kind == BlockKind.HEADING) Text(b.text, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, modifier = Modifier.weight(1f).padding(top = 8.dp))
                    else Text(b.text, fontFamily = BookSerif, fontSize = 19.sp, lineHeight = 29.sp, modifier = Modifier.weight(1f))
                    if (p.allowDiscussions && b.kind != BlockKind.HEADING) Column(Modifier.width(34.dp).padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(16.dp), tint = if (talk > 0) GoldText else Muted.copy(alpha = 0.6f))
                        if (talk > 0) Text("$talk", fontSize = 11.sp, color = GoldText)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val total = doc.pageCount ?: blocks.size
            val now = page ?: (at + 1)
            LinearProgressIndicator(
                progress = { now.toFloat() / total.coerceAtLeast(1) }, modifier = Modifier.weight(1f).height(3.dp).clip(CircleShape),
                color = Pill, trackColor = Card2, drawStopIndicator = {},
            )
            Text("$now / $total", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(start = 14.dp).semantics { contentDescription = "Page $now of $total" })
        }
    }
    open?.let { b ->
        ModalBottomSheet({ open = null; reload++ }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
            PassageSheet(p, b, stats[passageId(b.ordinal)]) { open = null; reload++ }
        }
    }
}

/** Kit 17 reactions and kit 13 discussion for one passage. */
@Composable
private fun PassageSheet(p: Publication, b: app.smartconvo.engine.Block, initial: PassageStats?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val passage = passageId(b.ordinal)
    val label = b.text.trim().take(40) + if (b.text.trim().length > 40) "…" else ""
    var mine by remember { mutableStateOf(initial?.mine ?: emptySet()) }
    var counts by remember { mutableStateOf(mapOf("understood" to (initial?.understood ?: 0), "loved" to (initial?.loved ?: 0), "doubt" to (initial?.doubt ?: 0))) }
    var items by remember { mutableStateOf<List<Discussion>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Discussion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(passage) { if (p.allowDiscussions) scope.work({ busy = it }, { error = it }) { items = Api.discussions(p.id, passage) } }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Discussion", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            if (items.isNotEmpty()) Box(Modifier.padding(start = 10.dp).clip(CircleShape).background(Tint).padding(horizontal = 9.dp, vertical = 2.dp)) {
                Text("${items.size}", color = GoldText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(Modifier.weight(1f))
            KitIconButton(R.drawable.nk_close, "Close", onClick = close)
        }
        Row(Modifier.padding(top = 10.dp).heightIn(min = 20.dp)) {
            Box(Modifier.width(3.dp).height(54.dp).background(GoldText))
            Text(b.text.trim(), fontFamily = BookSerif, fontSize = 17.sp, lineHeight = 24.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Loved only (Bru, 18 Dec: Understood and Doubt are dropped; the cloud keeps their old counts).
            listOf(Triple("loved", "Loved", R.drawable.nk_heart)).forEach { (k, name, icon) ->
                val on = k in mine
                Row(
                    Modifier.height(40.dp).clip(CircleShape).background(if (on) Tint else Card2)
                        .pressable(label = name) {
                            val now = !on
                            mine = if (now) mine + k else mine - k
                            counts = counts + (k to ((counts[k] ?: 0) + if (now) 1 else -1).coerceAtLeast(0))
                            scope.work({}, { error = it; mine = if (now) mine - k else mine + k }) { Api.react(p.id, passage, k, now, label) }
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(icon), null, Modifier.size(17.dp), tint = if (on) GoldText else TextHi)
                    Spacer(Modifier.width(6.dp))
                    Text("$name ${counts[k] ?: 0}", fontSize = 14.sp, color = if (on) GoldText else TextHi, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (!p.allowDiscussions) {
            Status("${p.communityName} turned discussions off for this upload.")
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp).padding(top = 12.dp)) {
            if (busy && items.isEmpty()) item { Spinner() }
            if (!busy && items.isEmpty()) item { Status("No one has talked about this passage yet. Start the discussion.") }
            items(items.filter { it.replyTo == null }, key = { it.id }) { d ->
                DiscussionItem(d, indent = false, onReply = { replyTo = d }, onDelete = {
                    scope.work({}, { error = it }) { Api.deleteDiscussion(d.id); items = items.filterNot { it.id == d.id || it.replyTo == d.id } }
                })
                items.filter { it.replyTo == d.id }.forEach { r ->
                    DiscussionItem(r, indent = true, onReply = { replyTo = d }, onDelete = {
                        scope.work({}, { error = it }) { Api.deleteDiscussion(r.id); items = items.filterNot { it.id == r.id } }
                    })
                }
            }
        }
        Status(error, true)
        replyTo?.let { r ->
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Replying to ${r.name}", fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("Cancel", fontSize = 13.sp, color = GoldText, modifier = Modifier.pressable { replyTo = null }.padding(6.dp))
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            KitField(text, { text = it.take(1000) }, "Add to the discussion", Modifier.weight(1f), enabled = Dore.verified.value)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(if (text.isNotBlank()) Pill else Card2)
                    .pressable(enabled = text.isNotBlank() && !busy, label = "Send") {
                        val body = text.trim()
                        scope.work({ busy = it }, { error = it }) {
                            val d = Api.discuss(p.id, passage, b.text.trim(), label, body, replyTo?.id)
                            items = items + d; text = ""; replyTo = null
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.nk_up), null, Modifier.size(20.dp), tint = if (text.isNotBlank()) OnPill else Muted) }
        }
        if (!Dore.verified.value) Status("Confirm your email to join discussions.")
    }
}

@Composable
private fun DiscussionItem(d: Discussion, indent: Boolean, onReply: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = if (indent) 40.dp else 0.dp, top = 10.dp, bottom = 4.dp)) {
        Monogram(d.name, if (indent) 30 else 34)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (d.publisher) Text(" · publisher", fontSize = 13.sp, color = GoldText)
                Text(" · ${ago(d.createdAt)}", fontSize = 13.sp, color = Muted)
            }
            Text(d.text, fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 2.dp))
            Row {
                if (!indent) Text("Reply", fontSize = 13.sp, color = Muted, modifier = Modifier.pressable(onClick = onReply).padding(vertical = 6.dp, horizontal = 2.dp))
                if (d.mine) Text("Delete", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(start = 12.dp).pressable(onClick = onDelete).padding(vertical = 6.dp, horizontal = 2.dp))
            }
        }
    }
}

