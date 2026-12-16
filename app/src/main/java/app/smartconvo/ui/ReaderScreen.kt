package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision

/** What the reader shows, in order: a page marker, a heading or passage, or a whole table. */
private sealed interface ReadItem {
    val first: Int // ordinal of the first block, for jumping to a cited passage
    data class Page(val label: String, override val first: Int) : ReadItem
    /** A map or plan page: its labels stay searchable, but reading them as text is noise. */
    data class Picture(val kind: app.smartconvo.engine.structure.PageKinds.Kind, val ordinals: Set<Int>, override val first: Int) : ReadItem
    data class Text(val block: Block) : ReadItem { override val first get() = block.ordinal }
    data class Table(val rows: List<List<String>>, val ordinals: Set<Int>, override val first: Int) : ReadItem
}

/** Groups a document's blocks for reading: page markers, running text, and table cells rebuilt into rows. */
private fun readItems(doc: DocumentRevision): List<ReadItem> {
    val out = mutableListOf<ReadItem>()
    var page: Int? = null
    var i = 0
    val blocks = doc.blocks
    val showPages = (doc.pageCount ?: 0) > 1
    val pictures = app.smartconvo.engine.structure.PageKinds.pictures(doc)
    while (i < blocks.size) {
        val b = blocks[i]
        if (b.kind == BlockKind.FURNITURE) { i++; continue }
        val p = b.locator.page
        if (showPages && p != null && p != page) { out += ReadItem.Page(partLabel(doc.format, p), b.ordinal); page = p }
        val kind = p?.let { pictures[it] }
        if (kind != null) {
            val onPage = mutableSetOf<Int>()
            while (i < blocks.size && blocks[i].locator.page == p) { onPage += blocks[i].ordinal; i++ }
            out += ReadItem.Picture(kind, onPage, b.ordinal)
            continue
        }
        // Garbled OCR pieces ("LOCAT (No I tt O o Sc Nale]") are left out of reading; search still has them.
        if (b.kind != BlockKind.CELL && app.smartconvo.engine.structure.PageKinds.garbled(b.text)) { i++; continue }
        if (b.kind == BlockKind.CELL && b.locator.table != null) {
            val table = b.locator.table
            val cells = mutableListOf<Block>()
            while (i < blocks.size && blocks[i].kind == BlockKind.CELL && blocks[i].locator.table == table) { cells += blocks[i]; i++ }
            val nRows = (cells.maxOf { it.locator.row ?: 0 }) + 1
            val nCols = (cells.maxOf { it.locator.column ?: 0 }) + 1
            val grid = List(nRows) { MutableList(nCols) { "" } }
            for (c in cells) grid[c.locator.row ?: 0][c.locator.column ?: 0] = if (app.smartconvo.engine.structure.PageKinds.garbled(c.text)) "" else c.text
            out += ReadItem.Table(grid.filter { r -> r.any { it.isNotBlank() } }, cells.map { it.ordinal }.toSet(), cells.first().ordinal)
            continue
        }
        out += ReadItem.Text(b)
        i++
    }
    return out
}

/**
 * Full-screen reading view built from the document's own text (any format), so nothing is opened
 * outside the app. [focus] is a cited block: the view scrolls to it and marks it.
 */
@Composable
fun ReaderScreen(doc: DocumentRevision, focus: Int?, facts: FactsHook? = null, testing: Boolean = false, onClose: () -> Unit) {
    FullScreen {
        val items = remember(doc.docId, doc.revision) { readItems(doc) }
        val state = rememberLazyListState()
        LaunchedEffect(focus, items) {
            if (focus == null) return@LaunchedEffect
            val idx = items.indexOfFirst { it is ReadItem.Text && it.block.ordinal == focus || it is ReadItem.Table && focus in it.ordinals || it is ReadItem.Picture && focus in it.ordinals }
            if (idx >= 0) state.scrollToItem((idx - 1).coerceAtLeast(0))
        }
        Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(kit(app.smartconvo.R.drawable.nk_back), "Close document", tint = TextHi) }
                Column(Modifier.weight(1f)) {
                    // Testing view (kit 05): the page is "What dore read", with the document under it.
                    Text(if (testing) "What dore read" else displayTitle(doc.name), style = Type.title.copy(fontSize = 22.sp, lineHeight = 26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(if (testing) displayTitle(doc.name) else formatTag(doc.format), doc.pageCount?.let { partCount(doc.format, it) }).joinToString(" · "), fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // A comfortable measure on wide screens: text never runs wider than a book page.
            LazyColumn(state = state, modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)) {
                if (testing) item(key = "testing") { TestingHead(doc, items) }
                if (facts != null) item(key = "facts") { KeyFacts(facts) }
                itemsIndexed(items, key = { i, it -> "${it.first}-$i" }) { _, item ->
                    when (item) {
                        is ReadItem.Page -> Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.label.uppercase(), style = Type.overline, color = Muted)
                            Spacer(Modifier.width(12.dp))
                            HorizontalDivider(Modifier.weight(1f), thickness = 0.5.dp, color = Line)
                        }
                        is ReadItem.Text -> Passage(item.block, item.block.ordinal == focus)
                        is ReadItem.Table -> TableView(item.rows, focus != null && focus in item.ordinals)
                        is ReadItem.Picture -> PictureNote(item.kind)
                    }
                }
            }
        }
    }
}

@Composable
private fun Passage(b: Block, marked: Boolean) {
    // The cited passage: a gold rule in the margin and the faintest gold wash, like a reader's pencil mark.
    val mod = Modifier.fillMaxWidth().padding(vertical = 5.dp).let {
        if (marked) it.clip(RoundedCornerShape(8.dp)).background(Gold.copy(alpha = if (Colors.p.dark) 0.12f else 0.08f))
            .drawBehind { drawRect(Gold, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp) else it
    }
    when (b.kind) {
        BlockKind.HEADING -> Text(b.text, mod.padding(top = 14.dp), style = Type.title.copy(fontSize = 24.sp, lineHeight = 30.sp), color = TextHi)
        else -> Text(b.text, mod, fontSize = 16.sp, lineHeight = 26.sp, color = TextHi.copy(alpha = 0.92f))
    }
}

/** One quiet card in place of a map or plan page's scattered labels. */
@Composable
private fun PictureNote(kind: app.smartconvo.engine.structure.PageKinds.Kind) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(16.dp)) {
        Text(kind.word.replaceFirstChar { it.uppercase() } + " page", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
        Text("This page is a picture. Its labels are kept for search, so you can still ask about it in chat.", fontSize = 13.sp, color = Muted, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun TableView(rows: List<List<String>>, marked: Boolean) {
    if (rows.isEmpty()) return
    val cols = rows.maxOf { it.size }
    val bg = if (marked) Gold.copy(alpha = if (Colors.p.dark) 0.14f else 0.12f) else Card
    // Narrow tables (up to three columns) reflow to the screen width and wrap their text, like a reader's
    // reflow mode (idea from KOReader, own code); wider tables keep sideways scrolling.
    if (cols <= REFLOW_COLUMNS) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(bg).padding(vertical = 6.dp)) {
            rows.forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    for (c in 0 until cols) {
                        Text(
                            row.getOrElse(c) { "" }, Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 6.dp),
                            fontSize = 13.sp, fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (r == 0) TextHi else TextHi.copy(alpha = 0.85f),
                        )
                    }
                }
                if (r == 0 && rows.size > 1) HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp, color = Line)
            }
        }
        return
    }
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(bg).horizontalScroll(rememberScrollState()),
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            rows.forEachIndexed { r, row ->
                Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    for (c in 0 until cols) {
                        Text(
                            row.getOrElse(c) { "" }, Modifier.widthIn(min = 72.dp, max = 220.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                            fontSize = 13.sp, fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (r == 0) TextHi else TextHi.copy(alpha = 0.85f),
                        )
                    }
                }
                if (r == 0 && rows.size > 1) HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp, color = Line)
            }
        }
    }
}


/** What the reading view needs to show and fix key facts; the view model provides it. */
class FactsHook(
    val version: Int,
    val facts: () -> List<app.smartconvo.engine.structure.DocMap.Fact>,
    val history: (String) -> List<String>,
    val correct: (String, String) -> Unit,
    val undo: (String) -> Unit,
)

/** Kit 05: the testing banner and what was read, as counts. */
@Composable
private fun TestingHead(doc: DocumentRevision, items: List<ReadItem>) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Gold.copy(alpha = if (Colors.p.dark) 0.12f else 0.10f)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Gold))
        Spacer(Modifier.width(10.dp))
        Text("Testing view · turn off in Settings", fontSize = 13.sp, color = TextHi)
    }
    val pages = (doc.pageCount ?: doc.blocks.mapNotNull { it.locator.page }.distinct().size).coerceAtLeast(if (doc.blocks.isEmpty()) 0 else 1)
    val fields = doc.blocks.count { it.kind == BlockKind.FIELD }
    val tables = items.count { it is ReadItem.Table }
    val scanned = (doc.blocks.filter { it.origin != app.smartconvo.engine.Origin.TYPED }.mapNotNull { it.locator.page } + doc.notes.skippedPages).distinct().size
    val stats = listOf("$pages ${if (pages == 1) "page" else "pages"} read", "$fields fields", "$tables ${if (tables == 1) "table" else "tables"}", "$scanned scanned")
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        for (t in stats) Text(t, Modifier.clip(RoundedCornerShape(50)).background(Card).padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 12.sp, color = TextHi)
    }
}

/**
 * Key facts read from the document (each checked against its source). Tap one to fix it if the reading is
 * wrong; the document's own value and every earlier fix are kept, so "Undo" steps back.
 */
@Composable
private fun KeyFacts(h: FactsHook) {
    val facts = remember(h.version) { h.facts() }
    if (facts.isEmpty()) return
    var editing by remember { androidx.compose.runtime.mutableStateOf<app.smartconvo.engine.structure.DocMap.Fact?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Overline("Key details")
        for (f in facts) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .clickable(onClickLabel = "Fix this fact") { editing = f }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(f.label, fontSize = 14.sp, color = Muted, modifier = Modifier.width(96.dp))
            Text(f.value, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (f.corrected) Text("edited", fontSize = 11.sp, color = Muted)
            else if (!f.verified) Text("check", fontSize = 11.sp, color = Muted)
        }
    }
    editing?.let { f ->
        var text by remember(f) { androidx.compose.runtime.mutableStateOf(f.value) }
        val earlier = h.history(f.label)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Fix ${f.label.lowercase()}") },
            text = {
                androidx.compose.material3.OutlinedTextField(value = text, onValueChange = { text = it.take(120) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { h.correct(f.label, text); editing = null }) { Text("Save") } },
            dismissButton = {
                Row {
                    if (earlier.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { h.undo(f.label); editing = null }) { Text("Undo last fix") }
                    androidx.compose.material3.TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            },
            containerColor = Card,
        )
    }
}

private const val REFLOW_COLUMNS = 3
