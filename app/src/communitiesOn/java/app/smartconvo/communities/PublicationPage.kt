package app.smartconvo.communities

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import app.smartconvo.ui.ds
import app.smartconvo.R
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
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
import app.smartconvo.ui.SHEET_SHAPE
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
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
internal fun pieces(d: DocumentRevision): List<Piece> = pieces(d.blocks)

internal fun pieces(blocks: List<app.smartconvo.engine.Block>): List<Piece> {
    val out = mutableListOf<Piece>()
    var i = 0
    while (i < blocks.size) {
        val b = blocks[i]
        if (b.kind == BlockKind.CELL && b.locator.table != null) {
            val cells = blocks.drop(i).takeWhile { it.kind == BlockKind.CELL && it.locator.table == b.locator.table && it.locator.page == b.locator.page }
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
    val line = if (app.smartconvo.ui.Colors.p.dark) app.smartconvo.ui.Line else app.smartconvo.ui.Muted
    val widths = remember(t) { t.rows[0].indices.map { c -> (t.rows.maxOf { it[c].length }.coerceIn(4, 24) * 8 + 24).dp } }
    Column(
        Modifier.padding(vertical = 10.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()).border(1.dp, line),
    ) {
        t.rows.forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.width(widths.fold(0.dp) { a, b -> a + b }).height(1.dp).background(line))
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                row.forEachIndexed { c, cell ->
                    if (c > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(line))
                    Text(cell, fontFamily = BookSerif, fontSize = 13.ds, lineHeight = 18.ds, fontWeight = if (i < t.head) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.width(widths[c]).padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }
    }
}

/**
 * A passage's id in the cloud: "b4" in the post's main file, "f2-b4" in its second extra file. "b0" is taken by the comments
 * on the whole post, so the main file's very first passage is "p0-b0".
 */
internal fun passageId(file: Int, ordinal: Int) = if (file != 0) "f$file-b$ordinal" else if (ordinal == 0) "p0-b0" else "b$ordinal"

/** Opens one file of a publication in memory only: its own small library, never mixed with My Space (beta). */
internal suspend fun openInMemory(p: Publication, file: Int = 0): DocumentRevision = withContext(Dispatchers.IO) {
    val got = if (file == 0) null else Api.downloadFile(p, file)
    val bytes = got?.bytes ?: Api.download(p)
    val lib = app.smartconvo.engine.library.Library("community", app.smartconvo.engine.library.InMemoryStore())
    val name = if (got != null) nameWithExt(got.name, got.mime) else if (p.kind == "text") "${p.title.take(80)}.txt" else fileName(p)
    val extracted = app.smartconvo.engine.extract.Importer.extract(
        name, bytes, app.smartconvo.engine.extract.PdfTextSource { b -> app.smartconvo.data.PdfBoxTextSource().read(b) },
    )
    when (val r = lib.add(extracted)) {
        is app.smartconvo.engine.library.CommitResult.Committed -> r.revision
        is app.smartconvo.engine.library.CommitResult.Rejected -> throw app.smartconvo.engine.extract.ImportException(r.reason)
    }
}

/**
 * Kit 11: a publication. Cover, title, who published it, then its files ([PostFiles]: Read, Save, and Download when the
 * publisher allows it), the description and the contents. Reading opens the reader (kit 13), where each passage has its
 * discussion and reactions (kit 17).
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
    var mem by remember { mutableStateOf<DocumentRevision?>(null) }
    var reading by remember { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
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
    if (isCodePin(pub)) { LaunchedEffect(pub.id) { host.back(); CommunitiesEntry.opensHere("publication", pub.id) }; return }
    if (pub.kind == "text") { ArticleView(pub, open = host.open, onClose = host.back); return }
    val link = Links.forFile(pub.id, 0)?.takeIf { it.sha256 == pub.sha256 && host.vm.document(it.docId) != null }

    /** The text, from My Space when saved there, else opened in memory once. */
    fun withDoc(then: (DocumentRevision) -> Unit) {
        link?.let { l -> host.vm.document(l.docId)?.let { then(it); return } }
        mem?.let { then(it); return }
        error = null
        scope.work({ busy = it }, { error = if (it.contains("can't do that", true)) "Subscribe to ${pub.byline} to read it." else it }) {
            try { mem = openInMemory(pub) } catch (e: app.smartconvo.engine.extract.ImportException) { throw ApiError(0, e.message ?: "Couldn't read it.") }
            then(mem!!)
        }
    }

    val start = reading
    val doc = link?.let { host.vm.document(it.docId) } ?: mem
    var from by remember { mutableStateOf(0) }
    if (start != null) from = start // stays while the reader slides away
    val page = rememberLazyListState()
    app.smartconvo.ui.Steps(if (start != null && doc != null) 1 else 0, onBack = { reading = null }) { step ->
    if (step == 1) { if (doc != null) Reader(pub, 0, doc, from, back = { reading = null }, onPerson = { host.open("person", it) }) }
    else LazyColumn(Modifier.fillMaxSize(), state = page, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)) {
        item {
            KitTop("", host.back) {
                Box {
                    app.smartconvo.ui.CircleButton(R.drawable.nk_more, "More") { menu = true }
                    DropdownMenu(menu, { menu = false }, containerColor = Card) {
                        DropdownMenuItem({ Text("Open ${pub.byline}") }, { menu = false; host.open("community", pub.communityId) })
                        DropdownMenuItem({ Text(if (listener.speaking) "Stop listening" else "Listen") }, {
                            menu = false
                            if (listener.speaking) listener.stop() else withDoc { d -> listener.play(readable(d).map { it.text }) }
                        })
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
                Text(pub.title, style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 26.ds), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 22.dp))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val bits = listOfNotNull(pub.byline, pub.pages?.let { "$it pages" } ?: categoryName(pub.category).lowercase())
                    Text(bits.joinToString(" · "), fontSize = 14.ds, color = Muted, modifier = Modifier.pressable { host.open("community", pub.communityId) })
                }
            }
        }
        item {
            PostFiles(host, pub, Modifier.padding(top = 20.dp)) { file -> host.open("read", "${pub.id}|$file") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp).height(3.dp).clip(CircleShape), color = Pill, trackColor = Card2)
            Status(error, true)
            NowReading(listener)
        }
        if (pub.description.isNotEmpty()) item { Text(pub.description, fontSize = 15.ds, lineHeight = 22.ds, modifier = Modifier.padding(top = 18.dp)) }
        // The hashtags dore picked from this file: what brings it to readers' Home.
        if (pub.hashtags.isNotEmpty()) item { Text(hashtagLine(pub.hashtags), fontSize = 13.ds, lineHeight = 20.ds, color = GoldText, modifier = Modifier.padding(top = 12.dp)) }
        if (pub.contents.isNotEmpty()) {
            item { Overline("Contents", Modifier.padding(top = 8.dp)) }
            itemsIndexed(pub.contents) { i, (t, page) ->
                Row(
                    Modifier.fillMaxWidth().pressable { withDoc { d -> reading = readable(d).indexOfFirst { it.text.trim() == t }.coerceAtLeast(0) } }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1} · $t", fontSize = 14.ds, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (page != null) Text("p. $page", fontSize = 12.ds, color = Muted)
                }
                Hairline()
            }
        }
        item {
            val stats = listOfNotNull(
                pub.discussions.takeIf { it > 0 }?.let { count(it, "discussion") }, pub.saves.takeIf { it > 0 }?.let { "$it saved" },
                shortDate(pub.publishedAt).takeIf { it.isNotEmpty() },
            )
            Text(stats.joinToString(" · "), fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 18.dp))
            Text(
                if (pub.allowSaving) "Save puts the file in My Space without downloading it. Download keeps a copy on this phone, so it also works offline."
                else "${pub.byline} keeps this online only, so it can be read and saved but not downloaded.",
                fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    }
    if (reporting) ReportDialog("publication", pub.id) { reporting = false }
}

/**
 * The reader: the page's own type in a book serif, and a small mark with a number beside a paragraph people commented on. A
 * tap on any paragraph opens its comments, which go on as a chain. A thin line under the bar shows how far through you are.
 */
@Composable
internal fun Reader(p: Publication, file: Int, doc: DocumentRevision, start: Int, back: () -> Unit, passage: String? = null, onPerson: ((String) -> Unit)? = null) {
    val blocks = remember(doc) { readable(doc) }
    val asked = remember(doc) { blocks.indexOfFirst { passageId(file, it.ordinal) == passage } }
    val shown = remember(doc) { pieces(doc) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = blocks.getOrNull(if (asked >= 0) asked else start)?.let { b -> shown.indexOfFirst { it.key == b.ordinal } }?.coerceAtLeast(0) ?: 0)
    val talks = remember(p.id) { mutableStateMapOf<String, Int>() }
    var open by remember { mutableStateOf(blocks.getOrNull(asked)) }
    // A line of Activity about the whole post opens the post's own comments.
    var talking by remember { mutableStateOf(passage == WHOLE_POST && p.allowDiscussions) }
    LaunchedEffect(p.id) { runCatching { talks.putAll(Api.passages(p.id)) } }
    val at by remember { derivedStateOf { list.firstVisibleItemIndex } }
    val ordinal = shown.getOrNull(at)?.key ?: 0
    val heading = remember(ordinal, blocks) { blocks.lastOrNull { it.ordinal <= ordinal && it.kind == BlockKind.HEADING }?.text }
    val page = remember(ordinal, doc) { doc.blocks.firstOrNull { it.ordinal == ordinal }?.locator?.page }
    val paper = app.smartconvo.ui.ReaderPaper; val words = app.smartconvo.ui.ReaderText
    // Said once, under the first heading or over the first paragraph.
    val tipAt = if (!p.allowDiscussions) -1 else shown.indexOfFirst { it is Piece.Passage }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = 12.dp)) { KitTop(filesOf(p).getOrNull(file)?.name ?: p.title, back, edge = 12.dp, subtitle = (page ?: if (doc.pageCount == null) null else 1)?.let { "Page $it of ${doc.pageCount ?: it} \u00B7 ${p.byline}" } ?: heading ?: p.byline) }
        val total = doc.pageCount ?: shown.size
        val now = page ?: (at + 1)
        Box(Modifier.fillMaxWidth().height(2.dp).semantics { contentDescription = "Page $now of $total" }) {
            Box(Modifier.fillMaxWidth((now.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)).height(2.dp).background(TextHi))
        }
        LazyColumn(Modifier.weight(1f).background(paper), state = list, contentPadding = PaddingValues(start = 22.dp, end = 6.dp, top = 28.dp, bottom = 40.dp)) {
            itemsIndexed(shown, key = { _, it -> it.key }) { i, piece ->
                if (piece is Piece.Table) { Box(Modifier.padding(start = 6.dp, end = 22.dp)) { TableView(piece) }; return@itemsIndexed }
                val b = (piece as Piece.Passage).block
                val title = b.kind == BlockKind.HEADING
                Column {
                    if (i == tipAt && !title) ParagraphTip(Modifier.padding(start = 6.dp, bottom = 10.dp))
                    Box(
                        Modifier.fillMaxWidth().padding(bottom = 7.dp).clip(RoundedCornerShape(6.dp))
                            .then(if (p.allowDiscussions) Modifier.pressable(label = "Comments on this paragraph") { open = b } else Modifier),
                    ) {
                        val inside = Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp, end = 30.dp, bottom = 6.dp)
                        if (title) Text(b.text, fontFamily = BookSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.ds, lineHeight = 29.ds, color = words, modifier = inside)
                        else Text(b.text, fontFamily = BookSerif, fontSize = 15.ds, lineHeight = 25.ds, color = words, modifier = inside)
                        ParagraphMark(talks[passageId(file, b.ordinal)] ?: 0, Modifier.align(Alignment.BottomEnd).padding(bottom = 6.dp, end = 4.dp))
                    }
                    if (i == tipAt && title) ParagraphTip(Modifier.padding(start = 6.dp, top = 2.dp, bottom = 10.dp))
                }
            }
        }
    }
    open?.let { b ->
        val id = passageId(file, b.ordinal)
        ParagraphTalk(p, id, b.text.trim(), onCount = { talks[id] = it }, onPerson = onPerson?.let { go -> { who -> open = null; go(who) } }) { open = null }
    }
    if (talking) CommentsPanel(p) { talking = false }
}
