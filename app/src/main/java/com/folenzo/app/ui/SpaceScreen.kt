package com.folenzo.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.graphicsLayer
import com.folenzo.app.R

import androidx.compose.ui.semantics.Role
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.indication
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.folenzo.app.communities.CommunitiesEntry
import com.folenzo.app.engine.DocumentRevision
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One file in the list: a document folenzo reads, a file kept as it is, or one somebody else made that is bookmarked. */
private class Own(val id: String, val at: Long, val doc: DocumentRevision? = null, val item: SpaceItem? = null, val saved: SavedFile? = null)

/** "6 pages", "2 sheets". */
private fun longOf(d: DocumentRevision): String {
    val n = d.pageCount ?: 1
    val sheets = formatTag(d.format).startsWith("X") || formatTag(d.format) == "ODS"
    return "$n " + (if (sheets) "sheet" else "page") + if (n == 1) "" else "s"
}

/** Sheets the Documents tab can slide up. */
private sealed interface DocSheet {
    data class Actions(val doc: DocumentRevision) : DocSheet
}

/**
 * My Space, the person's own locker, by kind: files, articles, and code pins, which stand there as apps on a phone do. What they
 * bookmarked of others is under its own kind, and all of it together under Bookmarks. Search looks everywhere at once. The round + beside the dock adds something, and its tab opens. Tap a row to open it; long-press a
 * file for its options, or to select several.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SpaceScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val nav = LocalNav.current
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmMany by remember { mutableStateOf<Set<String>>(emptySet()) }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    // A bookmarked file stands with the bookmarks also once it was downloaded.
    val saved = CommunitiesEntry.savedFiles().sortedWith(compareBy<SavedFile> { it.leavesAtMillis ?: Long.MAX_VALUE }.thenByDescending { it.savedAtMillis })
    val copies = saved.mapNotNull { it.docId }.toSet()
    // Bookmarks stand under their own kind too. One that goes within a day stands with the newest.
    fun kept(r: SavedFile) = Own("saved:${r.id}", if (r.leavesAtMillis != null) System.currentTimeMillis() else r.savedAtMillis, saved = r)
    val articles = saved.filter { it.article }.map(::kept)
    val (pins, files) = (saved.filter { !it.article }.map(::kept) + vm.documents.filter { it.docId !in copies }.map { Own(it.docId, it.importedAtMillis, doc = it) } + CommunitiesEntry.spaceFiles().map { Own(it.id, it.at, item = it) })
        .sortedByDescending { it.at }.partition { it.item?.pin ?: it.saved?.pin ?: false }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    BackHandler(enabled = searching) { searching = false; query = "" }
    fun fits(r: SavedFile) = r.name.contains(q, true) || r.community.contains(q, true)
    fun fits(o: Own) = o.saved?.let(::fits) ?: o.doc?.let { vm.titleOf(it.docId).contains(q, true) } ?: o.item?.let { it.name.contains(q, true) || it.what.contains(q, true) } ?: false
    val leaving = saved.any { it.leavesAtMillis != null }
    val chosen = SpaceTab.now
    // How many apps stand side by side: four on a phone, more on a tablet, fewer with large letters.
    val across = androidx.compose.ui.platform.LocalConfiguration.current.let { ((it.screenWidthDp - 36) / (84 * it.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 9) }
    val haptics = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize()) {
        CommunitiesEntry.SpaceBehind(Modifier.fillMaxSize())
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp + LocalDockSpace.current)) {
            item {
                // The shared place bar: Search (files only) and Profile at the same spot as on Community.
                // Round 1 (20 Dec): the dock has icons only, so the place's name is the title at the top left.
                PlaceSearchBar("My Space", "Files", 18.dp, searching, query, { query = it.take(60) }, onOpen = { searching = true }, onClose = { searching = false; query = "" })
            }
            if (vm.imports.any { it.ok == false && !it.auto }) item { ImportList(vm) }
            if (CommunitiesEntry.ENABLED && !searching && q.isEmpty()) stickyHeader(key = "tabs") {
                SpaceTabs(mapOf(0 to files.size, 3 to articles.size, 1 to pins.size, 2 to saved.size), chosen, leaving, Modifier.bleed(18.dp)) { SpaceTab.now = it; selected = emptySet(); opened = null }
            }
            // What can be done with one, the same in a list and on the apps' screen.
            fun openSaved(r: SavedFile) = { val copy = r.docId?.let(vm::document); if (copy != null) onOpen(copy.docId) else nav.push(Dest.Extra("saved-file", r.id)) }
            val savedMenu: @Composable (SavedFile, Boolean, () -> Unit) -> Unit = { r, on, close ->
                val copy = r.docId?.let(vm::document)
                if (r.leavesAtMillis != null) RowMenu(on, close, r.name, r.type, null, listOfNotNull(
                    if (copy != null || r.pin) RowAction(R.drawable.nk_file, "Open", openSaved(r)) else null,
                    r.newId?.let { new -> RowAction(R.drawable.nk_file, "Open the new one") { nav.push(Dest.Extra("publication", new)) } },
                    RowAction(R.drawable.nk_save_on, "Remove bookmark") { CommunitiesEntry.unsave(r.id) },
                )) else RowMenu(on, close, r.name, copy?.let { "${r.type}, ${longOf(it)}" } ?: listOf(r.type, r.what.lowercase()).filter { it.isNotEmpty() }.joinToString(), if (r.community.isBlank()) null else "Bookmarked from ${r.community}", listOfNotNull(
                    RowAction(R.drawable.nk_file, "Open", openSaved(r)),
                    if (CommunitiesEntry.canDownload(r.id)) RowAction(R.drawable.nk_download, "Download") { CommunitiesEntry.download(vm, r.id) } else null,
                    RowAction(R.drawable.nk_save_on, "Remove bookmark") { CommunitiesEntry.unsave(r.id) },
                    copy?.let { RowAction(R.drawable.nk_list, "More") { sheet = DocSheet.Actions(it) } },
                ))
            }
            val itemMenu: @Composable (SpaceItem, Boolean, () -> Unit) -> Unit = { f, on, close ->
                val posted = CommunitiesEntry.isPosted(f.id)
                RowMenu(on, close, f.name, "${f.type}, ${f.what.lowercase()}", standing(posted), listOfNotNull(
                    RowAction(R.drawable.nk_file, "Open") { nav.push(Dest.Extra("space-file", f.id)) }, if (f.words) RowAction(R.drawable.nk_rename, "Edit code") { SpaceEdit.start(vm, f.id) } else null,
                    if (posted || !CommunitiesEntry.canPost) null else RowAction(R.drawable.nk_up, "Post it") { nav.push(Dest.Extra("publish", "|space=${f.id}")) },
                ), onHeldDelete = { CommunitiesEntry.deleteSpaceFile(f.id) })
            }
            fun androidx.compose.foundation.lazy.LazyListScope.savedRow(r: SavedFile, first: Boolean, last: Boolean) = item(key = "saved:" + r.id, contentType = "saved") {
                val edge = rowMotion().inCard(first, last)
                val leaves = r.leavesAtMillis
                // Deleted by its maker: the name is left, for a day, and an app works on until then. A copy downloaded before that still opens.
                if (leaves != null) {
                    val what = if (r.newId != null) "Changed" else "Deleted"
                    SpaceRow(r.name, r.type, Mark.LEAVING, if (r.community.isBlank()) what else "$what by ${r.community}", edge, mark = hoursLeft(leaves - System.currentTimeMillis()), onClick = { if (selected.isNotEmpty()) Unit else if (r.docId?.let(vm::document) != null || r.pin) openSaved(r)() else UndoNote.show("Its maker deleted this file.") }) { on, close -> savedMenu(r, on, close) }
                } else SpaceRow(r.name, r.type, Mark.BOOKMARK, r.community, edge, mark = if (r.pin) "Bookmark, code pin" else "Bookmark", onClick = { if (selected.isEmpty()) openSaved(r)() }) { on, close -> savedMenu(r, on, close) }
            }
            fun androidx.compose.foundation.lazy.LazyListScope.row(i: Int, own: Own, first: Boolean, last: Boolean) {
                own.saved?.let { savedRow(it, first, last); return }
                val posted = CommunitiesEntry.isPosted(own.id)
                fun post(key: String) = if (posted || !CommunitiesEntry.canPost) null else RowAction(R.drawable.nk_up, "Post it") { nav.push(Dest.Extra("publish", "|$key=${own.id}")) }
                own.item?.let { f ->
                    item(key = f.id, contentType = "item") {
                        val open = { nav.push(Dest.Extra("space-file", f.id)) }
                        SpaceRow(f.name, f.type, if (posted) Mark.POSTED else Mark.PRIVATE, f.what, rowMotion().riseIn(3 + i.coerceAtMost(8)).inCard(first, last, if (f.id in selected) Tint else Card), selected = if (selected.isEmpty()) null else f.id in selected, onClick = { if (selected.isNotEmpty()) toggle(f.id) else open() }) { on, close -> itemMenu(f, on, close) }
                    }
                }
                val d = own.doc
                if (d != null) item(key = d.docId, contentType = "file") {
                    TimelineEntry(
                        vm, d, expanded = opened == d.docId, selecting = selected.isNotEmpty(), selected = d.docId in selected,
                        onClick = { if (selected.isNotEmpty()) toggle(d.docId) else onOpen(d.docId) },
                        onToggle = { opened = if (opened == d.docId) null else d.docId },
                        menu = { on, close ->
                            RowMenu(on, close, vm.titleOf(d.docId), "${formatTag(d.format)}, ${longOf(d)}", if (CommunitiesEntry.ENABLED) standing(posted) else null, listOfNotNull(
                                RowAction(R.drawable.nk_file, "Open") { onOpen(d.docId) }, if (SpaceEdit.can(d)) RowAction(R.drawable.nk_rename, "Edit text") { SpaceEdit.start(vm, d.docId) } else null, post("doc"),
                                RowAction(R.drawable.nk_list, "More") { sheet = DocSheet.Actions(d) },
                            ), onHeldDelete = { opened = null; vm.deleteWithUndo(d.docId) })
                        },
                        posted = posted,
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                        onDelete = { confirmDelete = d },
                        onRead = { onOpen(d.docId) }, onHeldDelete = { opened = null; vm.deleteWithUndo(d.docId) },
                        modifier = rowMotion().riseIn(3 + i.coerceAtMost(8)), first = first, last = last,
                    )
                }
            }
            if (searching || q.isNotEmpty()) {
                // The tabs step aside: what is found stands under the name of its kind, once.
                val found = listOf("Files" to files, "Articles" to articles, "Code pins" to pins).map { (name, all) -> name to all.filter { q.isEmpty() || fits(it) } }
                for ((name, rows) in found) if (rows.isNotEmpty()) {
                    item(key = "g:$name") { SpaceHead(name, rowMotion().padding(top = 28.dp, bottom = 8.dp)) }
                    rows.forEachIndexed { i, own -> row(i, own, i == 0, i == rows.lastIndex) }
                }
                if (q.isNotEmpty() && found.all { it.second.isEmpty() }) item(key = "nothing") { SpaceNote("Nothing in My Space matches \u201C$q\u201D.", rowMotion().padding(top = 28.dp)) }
            } else {
                if (chosen == 1) {
                    if (pins.isEmpty()) item(key = "none") { SpaceNote("Tap + and choose Add code, or bookmark a code pin. It stands here as an app.", rowMotion().padding(top = 28.dp)) }
                    else {
                        item(key = "order") { AppOrderButton(rowMotion().padding(top = 12.dp)) }
                        val apps = SpaceApps.sorted(pins.mapNotNull { o ->
                            o.item?.let { f -> SpaceApp(f.id, f.name, if (CommunitiesEntry.isPosted(f.id)) "Posted" else "Private", f.at, f.changedAt, open = { nav.push(Dest.Extra("space-file", f.id)) }) { on, close -> itemMenu(f, on, close) } }
                                ?: o.saved?.let { r -> SpaceApp(r.id, r.name, r.leavesAtMillis?.let { hoursLeft(it - System.currentTimeMillis()) } ?: r.community, r.savedAtMillis, 0, r.leavesAtMillis != null, openSaved(r)) { on, close -> savedMenu(r, on, close) } }
                        })
                        apps.chunked(across).forEachIndexed { i, some -> item(key = "apps:$i", contentType = "apps") { AppRow(some, across, Modifier.padding(top = 4.dp)) } }
                    }
                    return@LazyColumn
                }
                if (CommunitiesEntry.ENABLED) item(key = "note") { Text(if (chosen >= 2) "Other people's. A deleted one stays 24 hours." else "Yours are private until you post them.", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, modifier = rowMotion().padding(top = 28.dp, bottom = 10.dp).onPaper()) }
                if (chosen >= 2) {
                    val some = if (chosen == 2) saved else articles.mapNotNull { it.saved }
                    if (some.isEmpty()) item(key = "none") { SpaceNote(if (chosen == 2) "Tap the bookmark on any post and it shows here." else "Bookmark an article and it shows here.", rowMotion()) }
                    some.forEachIndexed { i, r -> savedRow(r, i == 0, i == some.lastIndex) }
                } else {
                    val mine = files
                    val inFolders = vm.shownFolders.flatMap { vm.linkedFiles[it].orEmpty() }.toSet()
                    val rest = mine.filter { it.id !in inFolders }
                    if (mine.isEmpty()) item(key = "none") { SpaceNote("Tap + to add any file. It stays on this phone until you post it.", rowMotion()) }
                    // From 9 on, the list is split into This week, Last week and months.
                    val split = rest.size >= 9
                    rest.forEachIndexed { i, own ->
                        val group = if (split) sayGroup(own.at) else ""
                        if (split && (i == 0 || group != sayGroup(rest[i - 1].at))) item(key = "g:$group") { SpaceHead(group, rowMotion().padding(top = if (i == 0) 8.dp else 28.dp, bottom = 8.dp)) }
                        row(i, own, i == 0 || group != (if (split) sayGroup(rest[i - 1].at) else ""), i == rest.lastIndex || split && group != sayGroup(rest[i + 1].at))
                    }
                    // A linked folder keeps its files together under its own name (round 4). Its code pins stand with the other apps.
                    vm.shownFolders.forEach { tree ->
                        val ids = vm.linkedFiles[tree].orEmpty().toSet()
                        val here = mine.filter { it.id in ids }
                        val bare = here.isEmpty()
                        if (here.isNotEmpty() || bare) item(key = "folder:$tree") { FolderHead(vm.folderLabel(tree), rowMotion().padding(top = 14.dp)) { vm.unwatchFolder(tree) } }
                        if (bare) item(key = "folder0:$tree") { SpaceNote(if (pins.any { it.id in ids }) "Only code. It stands under Code pins." else "Empty. Files show up here as you save them.", rowMotion().padding(vertical = 8.dp)) }
                        here.forEachIndexed { i, own -> row(i, own, i == 0, i == here.lastIndex) }
                    }
                }
            }
        }
        // Selection bar: slides up while files are selected.
        AnimatedVisibility(
            visible = selected.isNotEmpty(), modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        ) {
            SelectionBar(
                count = selected.size,
                onClear = { selected = emptySet() },
                onDelete = { confirmMany = selected },
            )
        }
    }

    sheet?.let { s ->
        Panel(
            onDismissRequest = { sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            contentColor = TextHi, shape = SHEET_SHAPE, grip = false,
        ) {
            Spacer(Modifier.height(18.dp))
            when (s) {
                is DocSheet.Actions -> DocumentActions(
                    vm, s.doc,
                    onRead = { sheet = null; onOpen(s.doc.docId) },
                    onOriginal = if (vm.originals.has(s.doc.docId) && !drawnHere(s.doc.format)) ({ sheet = null; nav.push(Dest.FileView(s.doc.docId)) }) else null,
                    onRemove = { sheet = null; confirmDelete = s.doc },
                    onShare = if (com.folenzo.app.communities.CommunitiesEntry.canPost) ({ sheet = null; nav.push(Dest.Extra("publish", "|doc=${s.doc.docId}")) }) else null,
                    onSelect = { sheet = null; selected = setOf(s.doc.docId) },
                    onDetails = if (s.doc.docId in copies) null else ({ sheet = null; opened = s.doc.docId }),
                )
            }
        }
    }
    confirmDelete?.let { d ->
        AskPanel("Delete ${vm.titleOf(d.docId)}?", "It is removed from ${Brand.name}. Your original file is not affected.", "Delete", onClose = { confirmDelete = null }) {
            vm.delete(d.docId); confirmDelete = null
        }
    }
    if (confirmMany.isNotEmpty()) AskPanel(
        "Delete ${countLabel(confirmMany.size)}?", "They are removed from ${Brand.name}. Your original files are not affected.", "Delete", onClose = { confirmMany = emptySet() },
    ) { confirmMany.forEach { if (vm.document(it) != null) vm.delete(it) else CommunitiesEntry.deleteSpaceFile(it) }; confirmMany = emptySet(); selected = emptySet() }
}

/** "5 hours left": how long a bookmark whose maker deleted the file stays. */
internal fun hoursLeft(left: Long): String { val hours = ((left + 3_599_999) / 3_600_000).coerceAtLeast(1); return if (hours == 1L) "1 hour left" else "$hours hours left" }

/** What a tab says when it has nothing to show. */
@Composable
private fun SpaceNote(text: String, modifier: Modifier = Modifier) = Text(text, color = Muted, fontSize = 14.ds, lineHeight = 20.ds, modifier = modifier.onPaper())

private val SPACE_TABS = listOf(0 to "Files", 3 to "Articles", 1 to "Code pins", 2 to "Bookmarks")

/** The tabs, each with how many it holds. They change by a tap only: a swipe there goes to Home. [leaving]: a bookmark goes within a day. */
@Composable
private fun SpaceTabs(counts: Map<Int, Int>, chosen: Int, leaving: Boolean, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Column(modifier.fillMaxWidth().background(Bg)) {
        // They fit on a phone; with large letters the row can be moved sideways.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SPACE_TABS.forEach { (i, name) ->
                val on = i == chosen
                Column(
                    Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max).pressable(label = name) { onSelect(i) }
                        .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = on; if (i == 2 && leaving) contentDescription = "$name, ${counts[i]}, one is leaving soon" },
                ) {
                    Row(Modifier.height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 14.ds, color = if (on) TextHi else Muted, maxLines = 1)
                        Rolling(counts.getValue(i), TextStyle(fontFamily = Sans, fontSize = 12.ds, fontWeight = FontWeight.Medium, color = Muted), Modifier.padding(start = 4.dp), key = "space:$i", text = { "$it" })
                        if (i == 2 && leaving) Box(Modifier.padding(start = 5.dp).size(6.dp).clip(CircleShape).background(TextHi))
                    }
                    Box(Modifier.height(2.dp).fillMaxWidth().background(if (on) TextHi else Color.Transparent))
                }
            }
        }
        Hairline()
    }
}

/** The page's own color behind loose words, soft at the edges, so they stay readable over a background from the panel. */
private fun Modifier.onPaper() = drawBehind {
    for (k in 3 downTo 0) {
        val out = (2 + k * 4).dp.toPx()
        drawRoundRect(Bg.copy(alpha = 0.34f), androidx.compose.ui.geometry.Offset(-out, -out), androidx.compose.ui.geometry.Size(size.width + 2 * out, size.height + 2 * out), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx() + out))
    }
}

/** A heading over a part of the list. */
@Composable
private fun SpaceHead(text: String, modifier: Modifier = Modifier, count: Int = 0) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).onPaper().semantics { heading() })
        if (count > 0) Rolling(count, androidx.compose.ui.text.TextStyle(fontFamily = Sans, fontSize = 13.ds, color = Muted), Modifier.padding(start = 8.dp), key = "head:$text", text = { "$it" })
    }
}

/** The name of a linked folder over its files, with Unlink behind its three dots. */
@Composable
private fun FolderHead(name: String, modifier: Modifier = Modifier, onUnlink: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.nk_folder), null, Modifier.size(18.dp), tint = TextHi)
        SpaceHead(name, Modifier.weight(1f).padding(start = 8.dp))
        Box {
            MoreButton(R.drawable.nk_more, "Options for the folder $name") { open = true }
            RowMenu(open, { open = false }, name, "Linked. New files come in by themselves.", null, listOf(RowAction(R.drawable.nk_close, "Unlink folder", onUnlink)))
        }
    }
}

/**
 * The bar of My Space and Community: the title, Search and Profile. [hint] says what Search looks through; [edge] is the
 * page's own side space. [dot]: news in Activity, which the profile leads to. Tapping Search unrolls the box from its button,
 * which pushes the title aside; what it finds shows on the same page.
 */
@Composable
internal fun PlaceSearchBar(
    title: String, hint: String, edge: androidx.compose.ui.unit.Dp, open: Boolean, query: String, onQuery: (String) -> Unit, dot: Boolean = false, onOpen: () -> Unit, onClose: () -> Unit,
) {
    val shell = LocalShell.current
    val reduce = LocalReduceMotion.current
    val k by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f, androidx.compose.animation.core.tween(if (reduce) 0 else 340, easing = Motion.Sheet), label = "search")
    val focus = remember { FocusRequester() }
    val keys = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(open) { if (open) runCatching { focus.requestFocus() } else keys.clearFocus() }
    BoxWithConstraints(Modifier.fillMaxWidth().bleed(edge).barLine().padding(horizontal = PLACE_INSET).height(BAR_HEIGHT)) {
        val whole = maxWidth - BAR_BUTTON - BAR_GAP
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).graphicsLayer { alpha = (1f - 2f * k).coerceAtLeast(0f); clip = true }) { if (k < 1f) PlaceTitle(title) }
            Row(
                Modifier.width(BAR_BUTTON + (whole - BAR_BUTTON) * k).height(BAR_BUTTON).searchEdge(k)
                    .then(if (open) Modifier else Modifier.pressable(label = "Search", onClick = onOpen).semantics { contentDescription = "Search"; role = Role.Button }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(BAR_BUTTON), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.nk_search), null, Modifier.size(BAR_GLYPH), tint = TextHi) }
                if (open) {
                    BasicTextField(
                        query, onQuery, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search $title" }, singleLine = true,
                        textStyle = TextStyle(color = TextHi, fontSize = 14.ds, fontFamily = Sans), cursorBrush = SolidColor(TextHi),
                        decorationBox = { field -> Box { if (query.isEmpty()) Text(hint, fontSize = 14.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis); field() } },
                    )
                    KitIconButton(R.drawable.nk_close, "Close search", size = 18, onClick = onClose)
                }
            }
            Spacer(Modifier.width(BAR_GAP))
            Box {
                PlaceAction(R.drawable.nk_person, if (!com.folenzo.app.communities.CommunitiesEntry.ENABLED) "Settings" else if (dot) "Profile, new in your activity" else "Profile") { shell.onProfile() }
                if (dot) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(Bg).padding(2.dp).clip(CircleShape).background(Gold))
            }
        }
    }
}

/**
 * One document: its type, its title, who can see it and how long it is, and three dots for its menu. Tap it to
 * read it, long-press it for everything else. Its details open in place ([FileDetails]) from there.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineEntry(
    vm: AppViewModel, d: DocumentRevision, expanded: Boolean,
    selecting: Boolean, selected: Boolean, posted: Boolean, onClick: () -> Unit, onToggle: () -> Unit, menu: @Composable (open: Boolean, onClose: () -> Unit) -> Unit, onLongClick: () -> Unit,
    onDelete: () -> Unit, onRead: () -> Unit, onHeldDelete: () -> Unit, modifier: Modifier = Modifier, first: Boolean = true, last: Boolean = true,
) {
    val name = vm.titleOf(d.docId)
    // One curve and one time for everything that moves when a card opens or closes, so it reads as one shape growing.
    val reduce = LocalReduceMotion.current
    val ms = if (reduce) 0 else MotionGate.settings.detailsMs
    val grown by androidx.compose.animation.core.animateFloatAsState(if (expanded) 1f else 0f, androidx.compose.animation.core.tween(ms, easing = Motion.Sheet), label = "card")
    Row(modifier.fillMaxWidth()) {
        // Handoff 19 Dec: no date column or timeline line; when a file was added is in its details.
        Column(
            Modifier.weight(1f).inCard(first, last, if (selected) Tint else Card),
        ) {
            // Row swipe (Master, 20 Dec): swipe the row RIGHT to show Delete, so it never clashes with the left
            // swipe that changes screens. On release it springs fully open or fully closed, never half way. Nothing
            // happens until a button is tapped. Delete still asks first.
            val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
            val revealPx = with(androidx.compose.ui.platform.LocalDensity.current) { 84.dp.toPx() }
            // Never below 0: closing stops flat at the edge; opening may bounce a little past the buttons.
            val swipe = remember { androidx.compose.animation.core.Animatable(0f).also { it.updateBounds(lowerBound = 0f) } }
            LaunchedEffect(selecting, expanded) { if (selecting || expanded) swipe.animateTo(0f) }
            fun close(then: () -> Unit) { swipeScope.launch { swipe.animateTo(0f) }; then() }
            Box(Modifier.fillMaxWidth().height((ROW_DP + 14 * grown).dp)) {
            if (swipe.value > 0f) Row(
                Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KitIconButton(R.drawable.nk_trash, "Delete $name", tint = TextHi, size = 20) { close(onDelete) }
            }
            Row(
                Modifier.fillMaxWidth().fillMaxHeight()
                    .offset { androidx.compose.ui.unit.IntOffset(swipe.value.roundToInt(), 0) }
                    .background(if (selected) Tint else Card)
                    // Only a rightward swipe (or closing an open row) is taken here; a leftward swipe is left for the
                    // pages, so swiping left on a row still changes the screen.
                    .pointerInput(selecting, expanded) {
                        if (selecting || expanded) return@pointerInput
                        // Master, 20 Dec: a row must never rest half open. However the touch ends (let go, flicked, or
                        // taken by the pager), it springs fully open or fully closed: a small flick right opens it, a
                        // flick left or a short drag springs it back, like a rubber band.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, down.position)
                            var target = swipe.value
                            var moved = false
                            try {
                                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                                    if (over > 0f || swipe.value > 0f) {
                                        change.consume()
                                        moved = true
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        target = (target + over).coerceIn(0f, revealPx)
                                        swipeScope.launch { swipe.snapTo(target) }
                                    }
                                }
                                if (drag != null) {
                                    moved = true
                                    horizontalDrag(drag.id) { ch ->
                                        tracker.addPosition(ch.uptimeMillis, ch.position)
                                        ch.consume()
                                        target = (target + ch.positionChange().x).coerceIn(0f, revealPx)
                                        swipeScope.launch { swipe.snapTo(target) }
                                    }
                                }
                            } finally {
                                if (moved) {
                                    val v = runCatching { tracker.calculateVelocity().x }.getOrDefault(0f)
                                    val open = when {
                                        v > 350f -> true          // a small flick right opens it
                                        v < -350f -> false        // a flick left closes it
                                        else -> target > revealPx * 0.35f
                                    }
                                    swipeScope.launch {
                                        swipe.animateTo(if (open) revealPx else 0f,
                                            androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 500f), initialVelocity = v)
                                    }
                                }
                            }
                        }
                    }
                    .combinedClickable(onClick = { if (swipe.value > 0f) close {} else onClick() }, onLongClick = onLongClick, onLongClickLabel = "Options", onClickLabel = "Read")
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The file's type grows with the card.
                TypeSquare(formatTag(d.format), size = (40 + 8 * grown).dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 19.ds, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (CommunitiesEntry.ENABLED) MarkLine(if (posted) Mark.POSTED else Mark.PRIVATE, null, listOfNotNull(longOf(d), CommunitiesEntry.sourceOf(d.docId)).joinToString(" · "))
                    else Text("${longOf(d)} · ${sayDay(d.importedAtMillis)}", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, modifier = Modifier.padding(top = 3.dp))
                }
                if (selecting) SelectBox(selected) else {
                var options by remember { mutableStateOf(false) }
                if (grown < 0.5f) Box(Modifier.graphicsLayer { alpha = 1f - 2f * grown }) { MoreButton(R.drawable.nk_more, "Options for $name") { options = true }; menu(options) { options = false } }
                // Opened from More > Details; the arrow closes them.
                else Box(
                    Modifier.testTag("details-" + d.docId).size(40.dp).clip(CircleShape).clickable(onClickLabel = "Close details", onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.nk_down), "Close details", Modifier.size(18.dp).graphicsLayer { rotationZ = 180f * grown }, tint = Muted) }
                }
            }
            }
            vm.backgroundReading[d.docId]?.first?.let { SlimBar(it, "Reading scanned pages", Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp)) }
            // Opening: the card grows, then the facts fade in. Closing: the facts fade first, while the card shrinks.
            AnimatedVisibility(
                expanded,
                enter = expandVertically(androidx.compose.animation.core.tween(ms, easing = Motion.Sheet), expandFrom = Alignment.Top) + fadeIn(androidx.compose.animation.core.tween(ms / 2, ms / 3)),
                exit = shrinkVertically(androidx.compose.animation.core.tween(ms, easing = Motion.Sheet), shrinkTowards = Alignment.Top) + fadeOut(androidx.compose.animation.core.tween(ms / 3)),
            ) { FileDetails(vm, d, onRead = onRead, onDelete = onHeldDelete) }
        }
    }
}

/** Rows that stay slide to their new place after a delete, an undo or a filter; new ones fade in and old ones fade out. */
@Composable
internal fun androidx.compose.foundation.lazy.LazyItemScope.rowMotion(): Modifier = if (LocalReduceMotion.current) Modifier else Modifier.animateItem(
    fadeInSpec = androidx.compose.animation.core.tween(220), placementSpec = androidx.compose.animation.core.tween(320, easing = Motion.Sheet), fadeOutSpec = androidx.compose.animation.core.tween(140),
)

/** My Space row height. */
private const val ROW_DP = 66

/** A place's name at the top left (round 1: the dock shows icons only). */
@Composable
internal fun PlaceTitle(name: String) {
    Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 30.ds, letterSpacing = (-0.46f).ds, color = TextHi, maxLines = 1, modifier = Modifier.semantics { heading() })
}

/** A file's type on a small square, as big as its row needs. */
@Composable
internal fun TypeSquare(type: String, modifier: Modifier = Modifier, size: Dp = 40.dp) = Box(
    modifier.size(size).clip(RoundedCornerShape(6.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(6.dp)),
    contentAlignment = Alignment.Center,
) { Text(type, fontSize = 12.ds, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4f).ds, color = Muted, maxLines = 1, softWrap = false) }

/** The round search button that grows into a text box as [k] goes from 0 to 1. */
@Composable
internal fun Modifier.searchEdge(k: Float): Modifier {
    val shape = RoundedCornerShape((22 - 14 * k).dp)
    return clip(shape).background(androidx.compose.ui.graphics.lerp(Bg, FieldFill, k)).border(1.dp, androidx.compose.ui.graphics.lerp(Line, FieldLine, k), shape)
}

/** The chosen part of a control with two or more sides: raised from its grey track. */
@Composable
internal fun Modifier.chosenPart(): Modifier {
    val shape = RoundedCornerShape(7.dp)
    return if (Colors.p.dark) clip(shape).background(Tint).border(1.dp, Color(0xFF4A4A4A), shape) else shadow(2.dp, shape).background(Bg, shape)
}

// ---------------------------------------------------------------------------------------------- pieces

/** Document count against the limit, and the folder count. */
/** Pill segmented control; the light indicator glides to the chosen segment on a spring. */
@Composable
internal fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(Card2).padding(3.dp)) {
        val w = maxWidth / labels.size
        val x by animateDpAsState(w * selected, if (reduce) snap<Dp>() else spring<Dp>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "segment")
        Box(Modifier.offset(x = x).width(w).fillMaxSize().chosenPart())
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(7.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (i != selected) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontSize = 12.ds, fontWeight = FontWeight.Medium, color = if (i == selected) TextHi else Muted)
                }
            }
        }
    }
}

@Composable
private fun ImportList(vm: AppViewModel) {
    Column(Modifier.padding(top = 12.dp)) {
        // Only problems are listed; a successful import simply appears in the library.
        vm.imports.reversed().filter { it.ok == false }.take(4).forEach { s ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Danger))
                Spacer(Modifier.width(8.dp))
                Text("${s.name}: ${s.state}", fontSize = 12.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            s.detail?.let { Text(it, fontSize = 12.ds, color = Muted, modifier = Modifier.padding(start = 16.dp)) }
        }
    }
}

/** How long a button shows its done tick ("Saved", "Sent") before the next page opens (handoff 19 Dec: every submit shows it worked). */
internal const val DONE_MS = 700L

/**
 * The light primary button used across the app. Submit feedback (handoff 19 Dec): [busy] swaps the label for a spinner,
 * then [done] ("Created", "Saved", "Sent") shows with a tick; the caller opens the next page after [DONE_MS].
 */
@Composable
internal fun PillButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, enabled: Boolean = true, visual: Dp = 44.dp, busy: Boolean = false, done: String? = null, onClick: () -> Unit) {
    // [visual] is the drawn height (38 dp in top bars). The touch area around it is at least 48 dp so thumbs don't miss;
    // the ripple and the press feel stay on the visible pill. A fixed height or width in [modifier] still wins.
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.minimumInteractiveComponentSize()
            .clickable(source, indication = null, enabled = enabled, onClick = onClick)
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center, propagateMinConstraints = true,
    ) {
        Row(
            Modifier.height(visual).pressFeel(source).clip(RoundedCornerShape(8.dp)).background(if (enabled || busy || done != null) Pill else Card2)
                .indication(source, androidx.compose.material3.ripple()).padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            // Busy and done keep the filled look, so the button doesn't flash grey while it works.
            val lit = enabled || busy || done != null
            val ink = if (lit) OnPill else Muted
            when {
                done != null -> {
                    Icon(kit(com.folenzo.app.R.drawable.nk_check), null, Modifier.size(18.dp), tint = OnPill); Spacer(Modifier.width(8.dp))
                    Text(done, color = OnPill, fontWeight = FontWeight.Medium, fontSize = 14.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                busy -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = OnPill, strokeWidth = 2.dp)
                else -> {
                    if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = ink); Spacer(Modifier.width(8.dp)) }
                    // One line always: a long label shortens with an ellipsis instead of breaking the button in two.
                    Text(text, color = ink, fontWeight = FontWeight.Medium, fontSize = 14.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onClear: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = NAV_SPACE - 4.dp + LocalDockSpace.current).fillMaxWidth()
            .soft(RoundedCornerShape(12.dp), high = true).clip(RoundedCornerShape(12.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(12.dp)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClear).semantics { contentDescription = "Clear selection" }, contentAlignment = Alignment.Center) {
            Icon(kit(com.folenzo.app.R.drawable.nk_close), null, tint = TextHi)
        }
        Text("$count selected", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(start = 6.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onDelete).semantics { contentDescription = "Delete the selected files" }, contentAlignment = Alignment.Center) {
            Icon(kit(com.folenzo.app.R.drawable.nk_trash), null, tint = Danger)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, text: String, color: Color = TextHi, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 14.ds, color = color)
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(horizontal = 6.dp).padding(bottom = 8.dp)) {
        Text(title, style = Type.panel, maxLines = 2, overflow = TextOverflow.Ellipsis)
        subtitle?.let { Text(it, fontSize = 12.ds, color = Muted) }
    }
}

@Composable
private fun DocumentActions(vm: AppViewModel, d: DocumentRevision, onRead: () -> Unit, onOriginal: (() -> Unit)?, onRemove: () -> Unit, onSelect: () -> Unit = {}, onShare: (() -> Unit)? = null, onDetails: (() -> Unit)? = null) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(vm.titleOf(d.docId), d.pageCount?.let { partCount(d.format, it) })
        SheetAction(kit(com.folenzo.app.R.drawable.nk_read), "Read", onClick = onRead)
        onOriginal?.let { SheetAction(kit(com.folenzo.app.R.drawable.nk_file), "Open the original", onClick = it) }
        onDetails?.let { SheetAction(kit(com.folenzo.app.R.drawable.nk_info), "Details", onClick = it) }
        SheetAction(kit(com.folenzo.app.R.drawable.nk_check), "Select several", onClick = onSelect)
        onShare?.let { SheetAction(kit(com.folenzo.app.R.drawable.nk_people), "Post", onClick = it) }
        SheetAction(kit(com.folenzo.app.R.drawable.nk_trash), "Delete", Danger, onRemove)
    }
}

/** "12 Mar" this year, "12 Mar 2025" before. */
internal fun shortDate(millis: Long): String {
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val now = java.util.Calendar.getInstance()
    val f = if (then.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)) "d MMM" else "d MMM yyyy"
    return java.text.SimpleDateFormat(f, java.util.Locale.getDefault()).format(java.util.Date(millis))
}
