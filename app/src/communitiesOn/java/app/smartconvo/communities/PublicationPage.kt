package app.smartconvo.communities

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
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

/** Paragraph-like blocks a reader reads and discusses, in order. Each is a passage ([passageId]). */
private fun readable(d: DocumentRevision) = d.blocks.filter { it.text.isNotBlank() && it.kind in READ_KINDS }

/** What the reader shows in the file's own order: a passage, or a whole table where it stands. */
internal sealed interface Piece {
    val key: Int
    data class Passage(val block: app.smartconvo.engine.Block) : Piece { override val key get() = block.ordinal }
    /** [rows] hold every column, empty where the file has nothing. [head]: how many of the first rows are headings. */
    data class Table(override val key: Int, val rows: List<List<String>>, val head: Int) : Piece
}

/** The file as it was laid out: passages and tables in order. Empty rows and columns are left out. */
internal fun pieces(d: DocumentRevision): List<Piece> {
    val out = mutableListOf<Piece>()
    var i = 0
    while (i < d.blocks.size) {
        val b = d.blocks[i]
        if (b.kind == BlockKind.CELL && b.locator.table != null) {
            val cells = d.blocks.drop(i).takeWhile { it.kind == BlockKind.CELL && it.locator.table == b.locator.table && it.locator.page == b.locator.page }
            val filled = cells.filter { it.text.isNotBlank() }
            val cols = filled.mapNotNull { it.locator.column }.distinct().sorted()
            val rows = filled.groupBy { it.locator.row ?: 0 }.toSortedMap()
            if (rows.isNotEmpty() && cols.isNotEmpty()) out += Piece.Table(
                b.ordinal, rows.values.map { row -> cols.map { c -> row.filter { it.locator.column == c }.joinToString(" ") { it.text.trim() } } },
                rows.values.takeWhile { row -> row.any { it.role == "HEADER" } }.size,
            )
            i += cells.size
            continue
        }
        if (b.text.isNotBlank() && b.kind in READ_KINDS) out += Piece.Passage(b)
        i++
    }
    return out
}

private val READ_KINDS = setOf(BlockKind.PARAGRAPH, BlockKind.HEADING, BlockKind.LINE, BlockKind.FIELD)

/** A table as wide as its columns need; wider than the page, it slides sideways by itself. */
@Composable
private fun TableView(t: Piece.Table) {
    val line = app.smartconvo.ui.Line
    val widths = remember(t) { t.rows[0].indices.map { c -> (t.rows.maxOf { it[c].length }.coerceIn(4, 24) * 8 + 24).dp } }
    Column(
        Modifier.padding(vertical = 10.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()).clip(RoundedCornerShape(12.dp)).border(1.dp, line, RoundedCornerShape(12.dp)),
    ) {
        t.rows.forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.width(widths.fold(0.dp) { a, b -> a + b }).height(1.dp).background(line))
            Row(Modifier.background(if (i < t.head) Card2 else Color.Transparent)) {
                row.forEachIndexed { c, cell ->
                    Text(cell, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = if (i < t.head) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.width(widths[c]).padding(horizontal = 12.dp, vertical = 9.dp))
                }
            }
        }
    }
}

/** A passage's id in the cloud: "b4" in the post's main file, "f2-b4" in its second extra file. */
private fun passageId(file: Int, ordinal: Int) = if (file == 0) "b$ordinal" else "f$file-b$ordinal"

/** Opens one file of a publication in memory only: its own small library, never mixed with My Space (beta). */
internal suspend fun openInMemory(p: Publication, file: Int = 0): Pair<DocumentRevision, AnswerEngine> = withContext(Dispatchers.IO) {
    val got = if (file == 0) null else Api.downloadFile(p, file)
    val bytes = got?.bytes ?: Api.download(p)
    val lib = app.smartconvo.engine.library.Library("community", app.smartconvo.engine.library.InMemoryStore())
    val name = if (got != null) nameWithExt(got.name, got.mime) else if (p.kind == "text") "${p.title.take(80)}.txt" else fileName(p)
    val extracted = app.smartconvo.engine.extract.Importer.extract(
        name, bytes, app.smartconvo.engine.extract.PdfTextSource { b -> app.smartconvo.data.PdfBoxTextSource().read(b) },
    )
    when (val r = lib.add(extracted)) {
        is app.smartconvo.engine.library.CommitResult.Committed -> r.revision to AnswerEngine(lib)
        is app.smartconvo.engine.library.CommitResult.Rejected -> throw app.smartconvo.engine.extract.ImportException(r.reason)
    }
}

/**
 * Kit 11: a publication. Cover, title, who published it, then its files ([PostFiles]: Read, Save, and Download when the
 * publisher allows it), the description and the contents. Reading opens the reader (kit 13), where each passage has its
 * discussion and reactions (kit 17). Asking dore happens only in My Space.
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
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var privately by remember { mutableStateOf<String?>(null) }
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
    val link = Links.forFile(pub.id, 0)?.takeIf { it.sha256 == pub.sha256 && host.vm.document(it.docId) != null }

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

    val start = reading
    if (start != null) {
        BackHandler { reading = null }
        val doc = link?.let { host.vm.document(it.docId) } ?: mem?.first
        if (doc != null) { Reader(pub, 0, doc, start, back = { reading = null }); return }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)) {
        item {
            KitTop("", host.back) {
                Box {
                    KitIconButton(R.drawable.nk_more, "More") { menu = true }
                    DropdownMenu(menu, { menu = false }, containerColor = Card) {
                        DropdownMenuItem({ Text("Open ${pub.communityName}") }, { menu = false; host.open("community", pub.communityId) })
                        DropdownMenuItem({ Text(if (listener.speaking) "Stop listening" else "Listen") }, {
                            menu = false
                            if (listener.speaking) listener.stop() else withDoc { d -> listener.play(readable(d).map { it.text }) }
                        })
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
            PostFiles(host, pub, Modifier.padding(top = 20.dp)) { file -> host.open("read", "${pub.id}|$file") }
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
                if (pub.allowSaving) "Save puts the file in My Space without downloading it. Download keeps a copy on this phone, so it also works offline."
                else "${pub.communityName} keeps this online only, so it can be read and saved but not downloaded.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    privately?.let { q -> AskPublisherDialog(Link(pub.id, link?.docId.orEmpty(), pub.sha256, pub.title, pub.communityName), q) { privately = null } }
    if (reporting) ReportDialog("publication", pub.id) { reporting = false }
}

/** Ask about a publication that isn't saved: dore answers from the copy in memory; else ask the publisher. */
@Composable
internal fun AskInMemory(p: Publication, doc: DocumentRevision, engine: AnswerEngine, sendPrivately: (String) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<app.smartconvo.engine.AnswerRecord?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text("Ask about ${doc.name.substringBeforeLast('.')}", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(12.dp))
        KitField(question, { question = it.take(500); answer = null }, "Your question", minLines = 2)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Ask", enabled = !busy && question.isNotBlank(), visual = 38.dp, busy = busy) {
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
internal fun Reader(p: Publication, file: Int, doc: DocumentRevision, start: Int, back: () -> Unit, passage: String? = null) {
    val blocks = remember(doc) { readable(doc) }
    val asked = remember(doc) { blocks.indexOfFirst { passageId(file, it.ordinal) == passage } }
    val shown = remember(doc) { pieces(doc) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = blocks.getOrNull(if (asked >= 0) asked else start)?.let { b -> shown.indexOfFirst { it.key == b.ordinal } }?.coerceAtLeast(0) ?: 0)
    var stats by remember { mutableStateOf<Map<String, PassageStats>>(emptyMap()) }
    var open by remember { mutableStateOf(blocks.getOrNull(asked)) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(p.id, reload) { runCatching { stats = Api.passages(p.id) } }
    val at by remember { derivedStateOf { list.firstVisibleItemIndex } }
    val ordinal = shown.getOrNull(at)?.key ?: 0
    val heading = remember(ordinal, blocks) { blocks.lastOrNull { it.ordinal <= ordinal && it.kind == BlockKind.HEADING }?.text }
    val page = remember(ordinal, doc) { doc.blocks.firstOrNull { it.ordinal == ordinal }?.locator?.page }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = 12.dp)) { KitTop(filesOf(p).getOrNull(file)?.name ?: p.title, back, edge = 12.dp, subtitle = heading ?: p.communityName) }
        Hairline()
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(start = 22.dp, end = 10.dp, top = 16.dp, bottom = 24.dp)) {
            items(shown, key = { it.key }) { piece ->
                if (piece is Piece.Table) { TableView(piece); return@items }
                val b = (piece as Piece.Passage).block
                val s = stats[passageId(file, b.ordinal)]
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
            val total = doc.pageCount ?: shown.size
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
            PassageSheet(p, passageId(file, b.ordinal), b, stats[passageId(file, b.ordinal)]) { open = null; reload++ }
        }
    }
}

/** Kit 17 reactions and kit 13 discussion for one passage. */
@Composable
private fun PassageSheet(p: Publication, passage: String, b: app.smartconvo.engine.Block, initial: PassageStats?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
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
        // As tall as its comments, up to under half the screen; after that only the comments scroll (Bru, 22 Dec).
        val most = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.42f).dp
        LazyColumn(Modifier.fillMaxWidth().animateContentSize().heightIn(max = most).padding(top = 12.dp)) {
            if (busy && items.isEmpty()) item { Spinner() }
            if (!busy && items.isEmpty()) item { Status("No comments yet.") }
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

