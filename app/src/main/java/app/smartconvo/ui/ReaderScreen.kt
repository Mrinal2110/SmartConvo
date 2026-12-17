package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.launch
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

/** The page colours the reader can use (Aa → Page): the app's theme, or paper, sepia or night. */
internal class Tone(val bg: androidx.compose.ui.graphics.Color, val text: androidx.compose.ui.graphics.Color, val muted: androidx.compose.ui.graphics.Color)

@Composable
internal fun readerTone(name: String): Tone = when (name) {
    "paper" -> Tone(androidx.compose.ui.graphics.Color(0xFFFBF8F1), androidx.compose.ui.graphics.Color(0xFF2A2418), androidx.compose.ui.graphics.Color(0xFF7D7668))
    "sepia" -> Tone(androidx.compose.ui.graphics.Color(0xFFF3E7CF), androidx.compose.ui.graphics.Color(0xFF4A3826), androidx.compose.ui.graphics.Color(0xFF85705A))
    "night" -> Tone(androidx.compose.ui.graphics.Color(0xFF0F1114), androidx.compose.ui.graphics.Color(0xFFD9D4C7), androidx.compose.ui.graphics.Color(0xFF8C8778))
    else -> Tone(Bg, TextHi, Muted)
}

/**
 * Full-screen reading view built from the document's own text (any format), so nothing is opened
 * outside the app. [focus] is a cited block: the view scrolls to it and marks it, and [highlight] lights
 * the exact cited characters inside it (Spotlight).
 *
 * Read along (ideas from ElevenReader and other listening readers, dore's own code and on-device voices):
 * Listen reads from the top, from where you stopped, or from any passage (long-press → Listen from here);
 * the passage being read is marked, the word being said is lit, and the page follows the voice until you
 * scroll. Also: find in the file, bookmarks, text size, line spacing and page tone, and the place you
 * stopped reading is kept for next time.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(vm: AppViewModel, doc: DocumentRevision, focus: Int?, highlight: IntRange? = null, facts: FactsHook? = null, testing: Boolean = false, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    FullScreen {
        val items = remember(doc.docId, doc.revision) { readItems(doc) }
        val parts = remember(doc.docId, doc.revision, vm.pronunciations) { app.smartconvo.engine.voice.ListenScript.build(doc, vm.pronunciations) }
        val state = rememberLazyListState()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val head = (if (testing) 1 else 0) + (if (facts != null) 1 else 0)
        fun itemOf(ordinal: Int): Int = items.indexOfFirst {
            it is ReadItem.Text && it.block.ordinal == ordinal || it is ReadItem.Table && ordinal in it.ordinals || it is ReadItem.Picture && ordinal in it.ordinals
        }.let { if (it < 0) items.indexOfFirst { i -> i.first >= ordinal } else it }

        // ---- Listen player (created on first use, so opening a file never starts a voice).
        var player by remember { androidx.compose.runtime.mutableStateOf<app.smartconvo.voice.ReadAloud?>(null) }
        var follow by remember { androidx.compose.runtime.mutableStateOf(true) }
        var autoScroll by remember { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { player?.shutdown() } }
        fun listen(fromOrdinal: Int?) {
            if (parts.isEmpty()) return
            val start = fromOrdinal?.let { o -> parts.indexOfFirst { o in it.ordinals }.takeIf { it >= 0 } ?: parts.indexOfFirst { it.ordinal >= o }.takeIf { it >= 0 } }
                ?: vm.listenPlace(doc.docId).coerceIn(0, parts.size - 1)
            val p = player ?: app.smartconvo.voice.ReadAloud(
                context, parts, start, vm.speechRate, vm.voiceLanguage, vm.voiceName,
                onPlace = { vm.saveListenPlace(doc.docId, it) }, onFinished = { vm.track(app.smartconvo.communities.Event.LISTEN_FINISH) },
            ).also { player = it }
            if (p.index != start) p.seek(start)
            follow = true
            p.play()
            vm.track(app.smartconvo.communities.Event.READ_ALONG_START)
        }
        val reading = player?.let { p -> parts.getOrNull(p.index) }
        // Follow the voice: keep the passage being read in view, unless you scrolled away.
        LaunchedEffect(reading?.index, follow) {
            val r = reading ?: return@LaunchedEffect
            if (!follow) return@LaunchedEffect
            val idx = itemOf(r.ordinal)
            if (idx < 0) return@LaunchedEffect
            val target = idx + head
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.none { it.index == target } || visible.lastOrNull()?.index == target) {
                autoScroll = true
                runCatching { state.animateScrollToItem((target - 1).coerceAtLeast(0)) }
                autoScroll = false
            }
        }
        LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress && !autoScroll && player?.playing == true) follow = false }

        // ---- Where you were: a cited passage, else the place you stopped reading last time.
        LaunchedEffect(focus, items) {
            val target = focus ?: vm.readPlace(doc.docId) ?: return@LaunchedEffect
            val idx = itemOf(target)
            if (idx >= 0) state.scrollToItem((idx + head - 1).coerceAtLeast(0))
        }
        LaunchedEffect(state) {
            androidx.compose.runtime.snapshotFlow { state.firstVisibleItemIndex }.collect { i ->
                items.getOrNull((i - head).coerceAtLeast(0))?.let { vm.saveReadPlace(doc.docId, it.first) }
            }
        }

        // ---- Find in the file.
        var finding by remember { androidx.compose.runtime.mutableStateOf(false) }
        var query by remember { androidx.compose.runtime.mutableStateOf("") }
        val q = query.trim()
        val matches = remember(q, items) {
            if (q.length < 2) emptyList() else items.indices.filter { i ->
                when (val it = items[i]) {
                    is ReadItem.Text -> it.block.text.contains(q, ignoreCase = true)
                    is ReadItem.Table -> it.rows.any { r -> r.any { c -> c.contains(q, ignoreCase = true) } }
                    else -> false
                }
            }
        }
        var matchAt by remember(matches) { androidx.compose.runtime.mutableIntStateOf(0) }
        LaunchedEffect(matches, matchAt) { matches.getOrNull(matchAt)?.let { state.animateScrollToItem((it + head - 1).coerceAtLeast(0)) } }

        // ---- Bookmarks, appearance and the passage menu.
        val marks = remember(vm.bookmarkVersion, doc.docId) { vm.bookmarks(doc.docId) }
        var sheet by remember { androidx.compose.runtime.mutableStateOf<String?>(null) } // "look" or "marks"
        var menuFor by remember { androidx.compose.runtime.mutableStateOf<Block?>(null) }
        val tone = readerTone(vm.readerTone)

        Column(Modifier.fillMaxSize().background(tone.bg).statusBarsPadding().navigationBarsPadding()) {
            if (finding) FindBar(query, { query = it }, if (q.length < 2) null else matches.size, matchAt,
                onPrev = { if (matches.isNotEmpty()) matchAt = (matchAt - 1 + matches.size) % matches.size },
                onNext = { if (matches.isNotEmpty()) matchAt = (matchAt + 1) % matches.size },
                onClose = { finding = false; query = "" })
            else Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(kit(app.smartconvo.R.drawable.nk_back), "Close document", tint = tone.text) }
                Column(Modifier.weight(1f)) {
                    // Testing view (kit 05): the page is "What dore read", with the document under it.
                    Text(if (testing) "What dore read" else displayTitle(doc.name), style = Type.title.copy(fontSize = 20.sp, lineHeight = 24.sp), color = tone.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val left = app.smartconvo.engine.voice.ListenScript.minutesLeft(parts, 0, 1f)
                    Text(listOfNotNull(if (testing) displayTitle(doc.name) else formatTag(doc.format), doc.pageCount?.let { partCount(doc.format, it) }, if (parts.isNotEmpty()) app.smartconvo.engine.voice.ListenScript.durationLabel(left) + " listen" else null).joinToString(" · "), fontSize = 12.sp, color = tone.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                KitIconButton(app.smartconvo.R.drawable.nk_search, "Find in this file", tint = tone.text) { finding = true; vm.track(app.smartconvo.communities.Event.FIND_IN_FILE) }
                KitIconButton(app.smartconvo.R.drawable.nk_flag, "Bookmarks", tint = tone.text) { sheet = "marks" }
                Box(
                    Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = "Reading appearance") { sheet = "look" },
                    contentAlignment = Alignment.Center,
                ) { Text("Aa", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = tone.text) }
            }
            // How far through the file you are.
            val progress = if (items.isEmpty()) 0f else ((state.firstVisibleItemIndex - head).coerceAtLeast(0) + 1f) / items.size
            Box(Modifier.fillMaxWidth().height(2.dp).background(Line)) { Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(Pill)) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // A comfortable measure on wide screens: text never runs wider than a book page.
                LazyColumn(state = state, modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp)) {
                    if (testing) item(key = "testing") { TestingHead(doc, items) }
                    if (facts != null) item(key = "facts") { KeyFacts(facts) }
                    itemsIndexed(items, key = { i, it -> "${it.first}-$i" }) { i, item ->
                        when (item) {
                            is ReadItem.Page -> Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(item.label.uppercase(), style = Type.overline, color = tone.muted)
                                Spacer(Modifier.width(12.dp))
                                HorizontalDivider(Modifier.weight(1f), thickness = 0.5.dp, color = Line)
                            }
                            is ReadItem.Text -> {
                                val b = item.block
                                val now = reading != null && b.ordinal in reading.ordinals
                                Passage(
                                    b, marked = b.ordinal == focus, highlight = if (b.ordinal == focus) highlight else null, reading = now, word = if (now) player?.word else null,
                                    find = if (matches.getOrNull(matchAt) == i || i in matches) q else "", bookmarked = b.ordinal in marks,
                                    tone = tone, textSize = vm.readerTextSize, spacing = vm.readerSpacing,
                                    onTap = { if (player != null) listen(b.ordinal) },
                                    onHold = { menuFor = b },
                                )
                            }
                            is ReadItem.Table -> TableView(item.rows, focus != null && focus in item.ordinals || reading != null && reading.ordinals.any { it in item.ordinals })
                            is ReadItem.Picture -> PictureNote(item.kind)
                        }
                    }
                }
                val p = player
                if (p != null) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    if (!follow && p.playing) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "Back to the voice", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = OnPill,
                            modifier = Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(50)).background(Pill).clickable { follow = true }.padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                    ListenBar(p, onSpeed = { vm.updateSpeechRate(it); p.speed(it) }, onSleep = { vm.track(app.smartconvo.communities.Event.SLEEP_TIMER_SET) }, onClose = { p.shutdown(); player = null })
                } else if (parts.isNotEmpty()) Row(
                    Modifier.align(Alignment.BottomEnd).padding(20.dp).clip(RoundedCornerShape(50)).background(Pill)
                        .clickable(onClickLabel = "Listen to this file") { listen(null) }.padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(kit(app.smartconvo.R.drawable.nk_listen), null, Modifier.size(18.dp), tint = OnPill)
                    Spacer(Modifier.width(8.dp))
                    Text(if (vm.listenPlace(doc.docId) > 0) "Resume listening" else "Listen", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = OnPill)
                }
            }
        }

        menuFor?.let { b ->
            androidx.compose.material3.ModalBottomSheet(onDismissRequest = { menuFor = null }, containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
                Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                    Text(b.text, fontSize = 14.sp, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 10.dp))
                    SheetAction(app.smartconvo.R.drawable.nk_listen, "Listen from here") { menuFor = null; listen(b.ordinal) }
                    SheetAction(app.smartconvo.R.drawable.nk_flag, if (b.ordinal in marks) "Remove bookmark" else "Bookmark this passage") { vm.toggleBookmark(doc.docId, b.ordinal); menuFor = null }
                    SheetAction(app.smartconvo.R.drawable.nk_copy, "Copy text") {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText(displayTitle(doc.name), b.text))
                        menuFor = null
                    }
                }
            }
        }
        when (sheet) {
            "look" -> androidx.compose.material3.ModalBottomSheet(onDismissRequest = { sheet = null }, containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
                LookSheet(vm)
            }
            "marks" -> androidx.compose.material3.ModalBottomSheet(onDismissRequest = { sheet = null }, containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE) {
                Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                    Text("Bookmarks", style = Type.title.copy(fontSize = 20.sp))
                    val list = doc.blocks.filter { it.ordinal in marks }
                    if (list.isEmpty()) Text("Long-press a passage and choose Bookmark to keep your place in it.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
                    for (b in list) Column(
                        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Card2)
                            .clickable { sheet = null; val idx = itemOf(b.ordinal); if (idx >= 0) scope.launch { state.animateScrollToItem((idx + head - 1).coerceAtLeast(0)) } }
                            .padding(12.dp),
                    ) {
                        b.locator.page?.let { Text(partLabel(doc.format, it), fontSize = 12.sp, color = Muted) }
                        Text(b.text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetAction(icon: Int, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(kit(icon), null, Modifier.size(20.dp), tint = GoldText)
        Spacer(Modifier.width(14.dp))
        Text(label, fontSize = 16.sp, fontFamily = Serif, fontWeight = FontWeight.SemiBold)
    }
}

/** Find in the file: the words, how many passages have them, and previous / next. */
@Composable
private fun FindBar(query: String, onQuery: (String) -> Unit, count: Int?, at: Int, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.text.BasicTextField(
            query, onQuery, singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = TextHi),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Pill),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onNext() }),
            modifier = Modifier.weight(1f).focusRequester(focus).clip(RoundedCornerShape(50)).background(Card).padding(horizontal = 16.dp, vertical = 12.dp),
            decorationBox = { inner -> Box { if (query.isEmpty()) Text("Find in this file", color = Muted, fontSize = 16.sp); inner() } },
        )
        Text(
            when (count) { null -> ""; 0 -> "None"; else -> "${at + 1} of $count" },
            fontSize = 13.sp, color = Muted, modifier = Modifier.padding(horizontal = 8.dp),
        )
        KitIconButton(app.smartconvo.R.drawable.nk_up, "Previous match", onClick = onPrev)
        KitIconButton(app.smartconvo.R.drawable.nk_down, "Next match", onClick = onNext)
        KitIconButton(app.smartconvo.R.drawable.nk_close, "Close find", onClick = onClose)
    }
}

/** Aa: text size, line spacing and page tone, kept for every file. */
@Composable
private fun LookSheet(vm: AppViewModel) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text("Reading appearance", style = Type.title.copy(fontSize = 20.sp))
        Overline("Text size")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A", fontSize = 14.sp, color = Muted)
            androidx.compose.material3.Slider(
                value = vm.readerTextSize, onValueChange = { vm.updateReaderLook(size = it) }, valueRange = 13f..26f, steps = 12,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Pill, activeTrackColor = Pill, inactiveTrackColor = Card2),
            )
            Text("A", fontSize = 24.sp, color = Muted)
        }
        Overline("Line spacing")
        val spacings = listOf(1.35f to "Compact", 1.6f to "Normal", 1.9f to "Airy")
        KitChips(spacings.map { it.second }, spacings.indexOfFirst { kotlin.math.abs(it.first - vm.readerSpacing) < 0.05f }) { vm.updateReaderLook(spacing = spacings[it].first) }
        Overline("Page")
        val tones = listOf("theme" to "Theme", "paper" to "Paper", "sepia" to "Sepia", "night" to "Night")
        KitChips(tones.map { it.second }, tones.indexOfFirst { it.first == vm.readerTone }) { vm.updateReaderLook(tone = tones[it].first) }
        val t = readerTone(vm.readerTone)
        Text(
            "The tenant will pay the rent on or before the 5th of each month.", fontSize = vm.readerTextSize.sp, lineHeight = (vm.readerTextSize * vm.readerSpacing).sp, color = t.text,
            modifier = Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.bg).padding(16.dp),
        )
    }
}

/** The player under the page: place and time left, speed, previous / play / next, sleep timer, close. */
@Composable
internal fun ListenBar(p: app.smartconvo.voice.ReadAloud, onSpeed: (Float) -> Unit, onSleep: () -> Unit, onClose: (() -> Unit)?) {
    var speedMenu by remember { androidx.compose.runtime.mutableStateOf(false) }
    var sleepMenu by remember { androidx.compose.runtime.mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Card)
            .drawBehind { drawRect(Line, size = androidx.compose.ui.geometry.Size(size.width, 1f)) }.padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        val count = p.parts.size.coerceAtLeast(1)
        val total = app.smartconvo.engine.voice.ListenScript.minutesLeft(p.parts, 0, p.rate)
        val left = app.smartconvo.engine.voice.ListenScript.minutesLeft(p.parts, p.index, p.rate)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Card2)) {
                Box(Modifier.fillMaxWidth(((p.index + 1f) / count).coerceIn(0f, 1f)).height(4.dp).background(Pill))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                (if (total > 0) "${(total - left).coerceAtLeast(0).let { if (it == 0) "0 min" else app.smartconvo.engine.voice.ListenScript.durationLabel(it) }} of ${app.smartconvo.engine.voice.ListenScript.durationLabel(total)}" else app.smartconvo.engine.voice.ListenScript.durationLabel(left)) + when {
                    p.sleepEndOfPage -> " · stops at page end"
                    p.sleepAt != null -> " · sleep on"
                    else -> ""
                },
                fontSize = 12.sp, color = Muted, maxLines = 1,
            )
        }
        if (p.failed) Text("No voice is installed on this phone. Add one in Settings → Answers and voice.", fontSize = 13.sp, color = Danger, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Box {
                Text(
                    app.smartconvo.voice.ReadAloud.speedLabel(p.rate), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextHi,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Card2).clickable(onClickLabel = "Speed") { speedMenu = true }.padding(horizontal = 12.dp, vertical = 9.dp),
                )
                androidx.compose.material3.DropdownMenu(speedMenu, { speedMenu = false }, containerColor = Card) {
                    for (s in app.smartconvo.voice.ReadAloud.SPEEDS) androidx.compose.material3.DropdownMenuItem(
                        text = { Text(app.smartconvo.voice.ReadAloud.speedLabel(s), fontWeight = if (s == p.rate) FontWeight.Bold else FontWeight.Normal) },
                        onClick = { speedMenu = false; onSpeed(s) },
                    )
                }
            }
            KitIconButton(app.smartconvo.R.drawable.nk_prev, "Previous passage") { p.previous() }
            Box(
                Modifier.size(56.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Pill).clickable(onClickLabel = if (p.playing) "Pause" else "Play") { p.toggle() },
                contentAlignment = Alignment.Center,
            ) { Icon(kit(if (p.playing) app.smartconvo.R.drawable.nk_pause else app.smartconvo.R.drawable.nk_play), if (p.playing) "Pause" else "Play", Modifier.size(24.dp), tint = OnPill) }
            KitIconButton(app.smartconvo.R.drawable.nk_next, "Next passage") { p.next() }
            Box {
                KitIconButton(app.smartconvo.R.drawable.nk_clock, "Sleep timer", tint = if (p.sleepAt != null || p.sleepEndOfPage) GoldText else TextHi) { sleepMenu = true }
                androidx.compose.material3.DropdownMenu(sleepMenu, { sleepMenu = false }, containerColor = Card) {
                    for ((m, label) in app.smartconvo.voice.ReadAloud.SLEEP) androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label) },
                        onClick = { sleepMenu = false; if (m < 0) p.sleepAtEndOfPage() else p.sleepIn(m); if (m != 0) onSleep() },
                    )
                }
            }
            if (onClose != null) KitIconButton(app.smartconvo.R.drawable.nk_close, "Close player", onClick = onClose)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Passage(
    b: Block, marked: Boolean, highlight: IntRange? = null, reading: Boolean = false, word: IntRange? = null, find: String = "", bookmarked: Boolean = false,
    tone: Tone? = null, textSize: Float = 16f, spacing: Float = 1.6f, onTap: () -> Unit = {}, onHold: () -> Unit = {},
) {
    val text = tone?.text ?: TextHi
    // The cited passage: a gold rule in the margin and the faintest gold wash, like a reader's pencil mark.
    // The passage being read gets the same mark in the accent colour.
    val rule = when { reading -> Pill; marked -> Gold; else -> null }
    val mod = Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(8.dp))
        .combinedClickable(onClickLabel = "Listen from here", onLongClickLabel = "Passage options", onClick = onTap, onLongClick = onHold).let {
            if (rule != null) it.background(rule.copy(alpha = if (Colors.p.dark || tone?.bg == readerTone("night").bg) 0.14f else 0.09f))
                .drawBehind { drawRect(rule, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
                .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp) else it
        }
    val shown = androidx.compose.ui.text.buildAnnotatedString {
        append(b.text)
        if (find.isNotEmpty()) {
            var at = b.text.indexOf(find, ignoreCase = true)
            while (at >= 0) { addStyle(androidx.compose.ui.text.SpanStyle(background = Gold.copy(alpha = 0.45f)), at, at + find.length); at = b.text.indexOf(find, at + find.length, ignoreCase = true) }
        }
        // Spotlight: the exact words the answer quoted.
        if (highlight != null && highlight.first >= 0 && highlight.last < b.text.length) addStyle(androidx.compose.ui.text.SpanStyle(background = Gold.copy(alpha = 0.40f), fontWeight = FontWeight.SemiBold), highlight.first, highlight.last + 1)
        if (word != null && word.last < b.text.length) addStyle(androidx.compose.ui.text.SpanStyle(background = Pill.copy(alpha = 0.35f), fontWeight = FontWeight.SemiBold), word.first, word.last + 1)
    }
    Box {
        when (b.kind) {
            BlockKind.HEADING -> Text(shown, mod.padding(top = 14.dp), style = Type.title.copy(fontSize = (textSize + 8).sp, lineHeight = ((textSize + 8) * 1.25f).sp), color = text)
            else -> Text(shown, mod, fontSize = textSize.sp, lineHeight = (textSize * spacing).sp, color = text.copy(alpha = 0.92f))
        }
        if (bookmarked) Icon(kit(app.smartconvo.R.drawable.nk_flag), "Bookmarked", Modifier.align(Alignment.TopEnd).padding(top = 6.dp).size(14.dp), tint = GoldText)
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
