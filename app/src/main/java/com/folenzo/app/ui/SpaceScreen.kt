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
import com.folenzo.app.communities.CommunitiesEntry
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.engine.library.Folder
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One of the person's own files in the list: a document folenzo reads, or a file kept as it is. */
private class Own(val id: String, val at: Long, val doc: DocumentRevision? = null, val item: SpaceItem? = null)

/** "6 pages", "2 sheets". */
private fun longOf(d: DocumentRevision): String {
    val n = d.pageCount ?: 1
    val sheets = formatTag(d.format).startsWith("X") || formatTag(d.format) == "ODS"
    return "$n " + (if (sheets) "sheet" else "page") + if (n == 1) "" else "s"
}

/** Sheets the Documents tab can slide up. */
private sealed interface DocSheet {
    data class Actions(val doc: DocumentRevision) : DocSheet
    data class Nickname(val doc: DocumentRevision) : DocSheet
    data class Rename(val doc: DocumentRevision) : DocSheet
    data class NameFolder(val docIds: Set<String>, val folderId: String? = null) : DocSheet
    data class MoveTo(val docIds: Set<String>) : DocSheet
    data class FolderMenu(val folderId: String, val inside: Boolean) : DocSheet
    /** New folder: pick its documents first, then name it. */
    data object NewFolder : DocSheet
}

/**
 * My Space: every file, newest first. Search (top) finds files by name, short name or tag; the round + beside the dock
 * adds files; tapping a #tag shows only its files (a file can carry several tags). Tap a file to read it; long-press
 * for its options, or to select several and tag them.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SpaceScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val shell = LocalShell.current
    val nav = LocalNav.current
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmFolderDelete by remember { mutableStateOf<Folder?>(null) }
    var confirmMany by remember { mutableStateOf<Set<String>>(emptySet()) }
    val stack = vm.openTag?.let { id -> vm.folders.firstOrNull { it.id == id } }
    BackHandler(enabled = selected.isNotEmpty() || stack != null) {
        when { selected.isNotEmpty() -> selected = emptySet(); else -> vm.openTag = null }
    }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    // Files bookmarked in Community stand under the person's own, newest first, also once they were downloaded. Under a tag,
    // every file that carries it is in the one list.
    val saved = if (stack != null) emptyList() else CommunitiesEntry.savedFiles().sortedByDescending { it.savedAtMillis }
    val copies = saved.mapNotNull { it.docId }.toSet()
    val docs = vm.documents.filter { if (stack == null) it.docId !in copies else it.docId in stack.docIds }
    val items = if (stack != null) emptyList() else CommunitiesEntry.spaceFiles()
    // Search unrolls in the bar and looks through file names, short names and tags as someone types.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    BackHandler(enabled = searching) { searching = false; query = "" }
    fun fits(d: DocumentRevision) = vm.titleOf(d.docId).contains(q, true) || vm.nicknames[d.docId]?.contains(q, true) == true || vm.stacksOf(d.docId).any { it.name.contains(q.removePrefix("#"), true) }
    val found = (docs.filter { q.isEmpty() || fits(it) }.map { Own(it.docId, it.importedAtMillis, doc = it) } +
        items.filter { q.isEmpty() || it.name.contains(q, true) || it.what.contains(q, true) }.map { Own(it.id, it.at, item = it) }).sortedByDescending { it.at }
    val savedFound = if (q.isEmpty()) saved else saved.filter { it.name.contains(q, true) || it.community.contains(q, true) }
    // From 9 files on, the list is split into This week, Last week and months.
    val inFolders = if (stack == null && q.isEmpty()) vm.shownFolders.flatMap { vm.linkedFiles[it].orEmpty() }.toSet() else emptySet()
    val rest = found.filter { it.id !in inFolders }
    val split = rest.size >= 9
    val haptics = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp + LocalDockSpace.current)) {
            item {
                // The shared place bar: Search (files only) and Profile at the same spot as on Community.
                // Round 1 (20 Dec): the dock has icons only, so the place's name is the title at the top left.
                PlaceSearchBar("My Space", "Files", 18.dp, searching, query, { query = it.take(60) }, onOpen = { searching = true }, onClose = { searching = false; query = "" })
            }
            if (vm.imports.any { it.ok == false && !it.auto }) item { ImportList(vm) }
            if (vm.documents.isEmpty() && saved.isEmpty() && items.isEmpty() && vm.shownFolders.isEmpty()) item { EmptyLibrary { shell.onAdd() } } else {
                // Tags are blocks in one row that swipes sideways; with no tags the row isn't there. Tap one to see only its
                // files, tap it again for all of them; long-press for Rename and Untag. New tags are made from a file (Add tag).
                if (vm.folders.isNotEmpty() && q.isEmpty()) item(key = "tags") {
                    LazyRow(rowMotion().fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.folders, key = { it.id }) { f ->
                            TagBlock(f, f.id == vm.openTag, onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress); sheet = DocSheet.FolderMenu(f.id, inside = f.id == vm.openTag)
                            }) { vm.openTag = if (f.id == vm.openTag) null else f.id }
                        }
                    }
                }
                fun androidx.compose.foundation.lazy.LazyListScope.row(i: Int, own: Own, first: Boolean, last: Boolean) {
                    val posted = CommunitiesEntry.isPosted(own.id)
                    fun post(key: String) = if (posted || !CommunitiesEntry.canPost) null else RowAction(R.drawable.nk_up, "Post it") { nav.push(Dest.Extra("publish", "|$key=${own.id}")) }
                    own.item?.let { f ->
                        item(key = f.id, contentType = "item") {
                            val open = { nav.push(Dest.Extra("space-file", f.id)) }
                            SpaceRow(f.name, f.type, "${f.what} · ${if (posted) "Posted" else "Only you"}", bookmark = false, rowMotion().riseIn(3 + i.coerceAtMost(8)).inCard(first, last), onClick = open) { on, close ->
                                RowMenu(on, close, f.name, "${f.type}, ${f.what.lowercase()}", standing(posted), listOfNotNull(
                                    RowAction(R.drawable.nk_file, "Open", open), RowAction(R.drawable.nk_rename, "Edit") { SpaceEdit.start(vm, f.id) }, post("space"),
                                ), onHeldDelete = { CommunitiesEntry.deleteSpaceFile(f.id) })
                            }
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
                                    RowAction(R.drawable.nk_file, "Open") { onOpen(d.docId) }, RowAction(R.drawable.nk_rename, "Edit") { SpaceEdit.start(vm, d.docId) }, post("doc"),
                                    RowAction(R.drawable.nk_list, "More") { sheet = DocSheet.Actions(d) },
                                ), onHeldDelete = { opened = null; vm.deleteWithUndo(d.docId) })
                            },
                            posted = posted,
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                            onTag = { sheet = DocSheet.MoveTo(setOf(d.docId)) }, onDelete = { confirmDelete = d },
                            onRead = { onOpen(d.docId) }, onHeldDelete = { opened = null; vm.deleteWithUndo(d.docId) },
                            modifier = rowMotion().riseIn(3 + i.coerceAtMost(8)), first = first, last = last,
                        )
                    }
                }
                // A linked folder keeps its files together under its own name (round 4). Searching looks through everything at once.
                if (stack == null && q.isEmpty()) vm.shownFolders.forEach { tree ->
                    val ids = vm.linkedFiles[tree].orEmpty().toSet()
                    val here = found.filter { it.id in ids }
                    item(key = "folder:$tree") { FolderHead(vm.folderLabel(tree), rowMotion().padding(top = 14.dp)) { vm.unwatchFolder(tree) } }
                    if (here.isEmpty()) item(key = "folder0:$tree") { Text("Empty. Files show up here as you save them.", color = Muted, fontSize = 14.ds, modifier = rowMotion().padding(vertical = 8.dp)) }
                    here.forEachIndexed { i, own -> row(i, own, i == 0, i == here.lastIndex) }
                }
                item(key = "head") {
                    Row(rowMotion().fillMaxWidth().padding(top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val head = when { stack != null -> "#" + stack.name; q.isNotEmpty() -> "Files"; split -> sayGroup(rest.first().at); else -> "Your files" }
                        SpaceHead(head, Modifier.weight(1f), count = if (split) 0 else rest.size)
                        // A tag shows only its own files; Show all goes back (Back does too).
                        if (stack != null) TextButton(onClick = { vm.openTag = null }) { Text("Show all", color = GoldText, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    }
                }
                if (docs.isEmpty() && stack != null) item {
                    Column(Modifier.padding(vertical = 28.dp)) {
                        Text("No files with this tag yet.", color = Muted, fontSize = 14.ds)
                        Spacer(Modifier.height(14.dp))
                        PillButton("Add a file", kit(R.drawable.nk_plus), onClick = shell.onAdd)
                    }
                }
                if (q.isNotEmpty() && found.isEmpty() && savedFound.isEmpty()) item(key = "nothing") {
                    Text("Nothing here matches \u201C$q\u201D.", color = Muted, fontSize = 14.ds, modifier = rowMotion().padding(vertical = 14.dp))
                }
                if (q.isEmpty() && rest.isEmpty() && stack == null) item(key = "none") {
                    Text("Tap + to add any file. Only you can see it until you post it.", color = Muted, fontSize = 14.ds, lineHeight = 20.ds, modifier = rowMotion().padding(vertical = 10.dp))
                }
                rest.forEachIndexed { i, own ->
                    val group = if (split) sayGroup(own.at) else ""
                    if (split && i > 0 && group != sayGroup(rest[i - 1].at)) item(key = "g:$group") { SpaceHead(group, rowMotion().padding(top = 28.dp, bottom = 8.dp)) }
                    row(i, own, i == 0 || group != (if (split) sayGroup(rest[i - 1].at) else ""), i == rest.lastIndex || split && group != sayGroup(rest[i + 1].at))
                }
                if (savedFound.isNotEmpty()) {
                    item(key = "saved") { SpaceHead("Bookmarked", rowMotion().padding(top = 28.dp, bottom = 8.dp), count = savedFound.size) }
                    itemsIndexed(savedFound, key = { _, r -> "saved:" + r.id }, contentType = { _, _ -> "saved" }) { at, r ->
                        val edge = rowMotion().inCard(at == 0, at == savedFound.lastIndex)
                        val copy = r.docId?.let(vm::document)
                        val open = { if (copy != null) onOpen(copy.docId) else nav.push(Dest.Extra("saved-file", r.id)) }
                        // Removed by its maker: only the name is left, for a day. A copy downloaded before that still opens.
                        val leaves = r.leavesAtMillis
                        if (leaves != null) {
                            SpaceRow(r.name, r.type, goneIn(r.community, leaves - System.currentTimeMillis()), bookmark = false, edge, leaving = true, onClick = { if (copy != null) onOpen(copy.docId) else UndoNote.show("Its maker removed this file.") }) { on, close ->
                                RowMenu(on, close, r.name, r.type, null, listOfNotNull(
                                    copy?.let { RowAction(R.drawable.nk_file, "Open") { onOpen(it.docId) } },
                                    RowAction(R.drawable.nk_save_on, "Remove bookmark") { CommunitiesEntry.unsave(r.id) },
                                ))
                            }
                        } else SpaceRow(r.name, r.type, listOf("Bookmarked", r.community).filter { it.isNotBlank() }.joinToString(" · "), bookmark = true, edge, onClick = open) { on, close ->
                            RowMenu(on, close, r.name, copy?.let { "${r.type}, ${longOf(it)}" } ?: listOf(r.type, r.what.lowercase()).filter { it.isNotEmpty() }.joinToString(), if (r.community.isBlank()) null else "Bookmarked from ${r.community}", listOfNotNull(
                                RowAction(R.drawable.nk_file, "Open", open),
                                if (CommunitiesEntry.canDownload(r.id)) RowAction(R.drawable.nk_download, "Download") { CommunitiesEntry.download(vm, r.id) } else null,
                                RowAction(R.drawable.nk_save_on, "Remove bookmark") { CommunitiesEntry.unsave(r.id) },
                                copy?.let { RowAction(R.drawable.nk_list, "More") { sheet = DocSheet.Actions(it) } },
                            ))
                        }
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
                onMove = { sheet = DocSheet.MoveTo(selected) },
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
                    onNickname = { sheet = DocSheet.Nickname(s.doc) },
                    onRename = { sheet = DocSheet.Rename(s.doc) },
                    onShare = if (com.folenzo.app.communities.CommunitiesEntry.canPost) ({ sheet = null; nav.push(Dest.Extra("publish", "|doc=${s.doc.docId}")) }) else null,
                    onStack = { sheet = DocSheet.MoveTo(setOf(s.doc.docId)) },
                    onSelect = { sheet = null; selected = setOf(s.doc.docId) },
                    onDetails = if (s.doc.docId in copies) null else ({ sheet = null; opened = s.doc.docId }),
                )
                is DocSheet.Rename -> RenameSheet(vm.titleOf(s.doc.docId)) { vm.rename(s.doc.docId, it); sheet = null }
                is DocSheet.Nickname -> NicknameSheet(displayTitle(s.doc.name), vm.nicknames[s.doc.docId].orEmpty()) { vm.setNickname(s.doc.docId, it).also { e -> if (e == null) sheet = null } }
                DocSheet.NewFolder -> AddDocumentsSheet(vm.documents, vm, title = "New tag: pick files", action = "Next") { ids -> sheet = if (ids.isEmpty()) null else DocSheet.NameFolder(ids) }
                is DocSheet.NameFolder -> NameFolderSheet(
                    title = if (s.folderId == null) "New tag" else "Rename tag",
                    initial = s.folderId?.let { id -> vm.folders.firstOrNull { it.id == id }?.name } ?: vm.suggestFolderName(),
                    action = if (s.folderId == null) "Add tag" else "Save name",
                ) { name ->
                    when {
                        s.folderId == null -> vm.createFolder(name, s.docIds)
                        else -> vm.renameFolder(s.folderId, name)
                    }
                    selected = emptySet(); sheet = null
                }
                is DocSheet.MoveTo -> MoveToSheet(
                    vm.folders,
                    onPick = { f -> vm.addToFolder(f.id, s.docIds); selected = emptySet(); sheet = null },
                    onNew = { sheet = DocSheet.NameFolder(s.docIds) },
                )
                is DocSheet.FolderMenu -> {
                    val folder = vm.folders.firstOrNull { it.id == s.folderId }
                    if (folder != null) FolderMenu(
                        folder, s.inside,
                        onView = { sheet = null; selected = emptySet(); vm.openTag = folder.id },
                        onRename = { sheet = DocSheet.NameFolder(emptySet(), folder.id) },
                        onUntag = { sheet = null; confirmFolderDelete = folder },
                    )
                }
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
    ) { confirmMany.forEach { vm.delete(it) }; confirmMany = emptySet(); selected = emptySet() }
    confirmFolderDelete?.let { f ->
        AskPanel("Untag #${f.name}?", "The tag goes. Its files stay in My Space.", "Untag", onClose = { confirmFolderDelete = null }) {
            vm.deleteFolder(f.id); confirmFolderDelete = null; vm.openTag = null
        }
    }
}

/** A tag as a block: its name and how many files carry it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagBlock(f: Folder, on: Boolean, onLongClick: () -> Unit, onClick: () -> Unit) {
    Column(
        Modifier.widthIn(min = 112.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Card2 else Card).border(1.dp, if (on) TextHi else Line, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onClickLabel = if (on) "Show all files" else "Show files with this tag", onLongClickLabel = "Options")
            .semantics { role = Role.Button; selected = on }.padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text("#" + f.name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, color = TextHi, maxLines = 1)
        Text(countLabel(f.docIds.size), fontSize = 12.ds, color = Muted, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}

/** "Removed by Dev Menon. Gone in 5 hours". */
internal fun goneIn(maker: String, left: Long): String {
    val hours = ((left + 3_599_999) / 3_600_000).coerceAtLeast(1)
    return (if (maker.isBlank()) "Removed" else "Removed by $maker") + if (hours == 1L) ". Gone in 1 hour" else ". Gone in $hours hours"
}

/** A heading over a part of the list. */
@Composable
private fun SpaceHead(text: String, modifier: Modifier = Modifier, count: Int = 0) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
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
 * One document: its type, its short name or title, how long it is and who can see it, and three dots for its menu. Tap it to
 * read it, long-press it for everything else. Its details open in place ([FileDetails]) from there.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineEntry(
    vm: AppViewModel, d: DocumentRevision, expanded: Boolean,
    selecting: Boolean, selected: Boolean, posted: Boolean, onClick: () -> Unit, onToggle: () -> Unit, menu: @Composable (open: Boolean, onClose: () -> Unit) -> Unit, onLongClick: () -> Unit,
    onTag: () -> Unit, onDelete: () -> Unit, onRead: () -> Unit, onHeldDelete: () -> Unit, modifier: Modifier = Modifier, first: Boolean = true, last: Boolean = true,
) {
    val title = vm.titleOf(d.docId)
    val name = vm.nicknames[d.docId]?.let { "/$it" } ?: title
    // One curve and one time for everything that moves when a card opens or closes, so it reads as one shape growing.
    val reduce = LocalReduceMotion.current
    val ms = if (reduce) 0 else MotionGate.settings.detailsMs
    val grown by androidx.compose.animation.core.animateFloatAsState(if (expanded) 1f else 0f, androidx.compose.animation.core.tween(ms, easing = Motion.Sheet), label = "card")
    Row(modifier.fillMaxWidth()) {
        // Handoff 19 Dec: no date column or timeline line; when a file was added is in its details.
        Column(
            Modifier.weight(1f).inCard(first, last, if (selected) Tint else Card),
        ) {
            // Row swipe (Master, 20 Dec): swipe the row RIGHT to show Tag and Delete, so it never clashes with the left
            // swipe that changes screens. On release it springs fully open or fully closed, never half way. Nothing
            // happens until a button is tapped. Delete still asks first.
            val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
            val revealPx = with(androidx.compose.ui.platform.LocalDensity.current) { 156.dp.toPx() }
            // Never below 0: closing stops flat at the edge; opening may bounce a little past the buttons.
            val swipe = remember { androidx.compose.animation.core.Animatable(0f).also { it.updateBounds(lowerBound = 0f) } }
            LaunchedEffect(selecting, expanded) { if (selecting || expanded) swipe.animateTo(0f) }
            fun close(then: () -> Unit) { swipeScope.launch { swipe.animateTo(0f) }; then() }
            Box(Modifier.fillMaxWidth().height((ROW_DP + 14 * grown).dp)) {
            if (swipe.value > 0f) Row(
                Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SwipeAction("Tag", filled = false) { close(onTag) }
                SwipeAction("Delete", filled = true) { close(onDelete) }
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
                    val last = if (CommunitiesEntry.ENABLED) CommunitiesEntry.sourceOf(d.docId) ?: if (posted) "Posted" else "Only you" else sayDay(d.importedAtMillis)
                    Text("${longOf(d)} · $last", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, modifier = Modifier.padding(top = 3.dp))
                }
                if (selecting) Icon(
                    if (selected) kit(com.folenzo.app.R.drawable.nk_check) else Icons.Default.RadioButtonUnchecked,
                    if (selected) "Selected" else "Not selected", Modifier.size(20.dp), tint = if (selected) Pill else Muted,
                ) else {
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
            ) { FileDetails(vm, d, onRead = onRead, onTag = onTag, onDelete = onHeldDelete) }
        }
    }
}

/** Rows that stay slide to their new place after a delete, an undo or a filter; new ones fade in and old ones fade out. */
@Composable
internal fun androidx.compose.foundation.lazy.LazyItemScope.rowMotion(): Modifier = if (LocalReduceMotion.current) Modifier else Modifier.animateItem(
    fadeInSpec = androidx.compose.animation.core.tween(220), placementSpec = androidx.compose.animation.core.tween(320, easing = Motion.Sheet), fadeOutSpec = androidx.compose.animation.core.tween(140),
)

/** My Space row height. */
private const val ROW_DP = 62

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

/** A button behind a swiped row: Tag (outline) or Delete (filled ink). */
@Composable
private fun SwipeAction(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).widthIn(min = 64.dp).clip(RoundedCornerShape(8.dp)).background(if (filled) Pill else quietFill())
            .border(1.dp, if (filled) Pill else Line, RoundedCornerShape(8.dp)).pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (filled) OnPill else TextHi, fontWeight = FontWeight.Medium, fontSize = 13.ds, maxLines = 1) }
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
private fun SelectionBar(count: Int, onClear: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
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
        // Round 1 (20 Dec): only Tag and Delete.
        PillButton("Tag", kit(com.folenzo.app.R.drawable.nk_tag), visual = 40.dp, onClick = onMove)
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
private fun DocumentActions(vm: AppViewModel, d: DocumentRevision, onRead: () -> Unit, onOriginal: (() -> Unit)?, onRemove: () -> Unit, onNickname: () -> Unit, onStack: () -> Unit = {}, onSelect: () -> Unit = {}, onRename: () -> Unit = {}, onShare: (() -> Unit)? = null, onDetails: (() -> Unit)? = null) {
    // What to do with a file: read it, name it, tag it, post it, delete it.
    val stacks = vm.stacksOf(d.docId)
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(displayTitle(d.name), listOfNotNull(d.pageCount?.let { partCount(d.format, it) }, stacks.takeIf { it.isNotEmpty() }?.let { st -> "in " + st.joinToString(", ") { it.name } }).joinToString(" · "))
        SheetAction(kit(com.folenzo.app.R.drawable.nk_read), "Read", onClick = onRead)
        onOriginal?.let { SheetAction(kit(com.folenzo.app.R.drawable.nk_file), "Open the original", onClick = it) }
        onDetails?.let { SheetAction(kit(com.folenzo.app.R.drawable.nk_info), "Details", onClick = it) }
        SheetAction(kit(com.folenzo.app.R.drawable.nk_rename), "Rename", onClick = onRename)
        SheetAction(kit(com.folenzo.app.R.drawable.nk_tag), vm.nicknames[d.docId]?.let { "Short name: /$it" } ?: "Give it a short name", onClick = onNickname)
        SheetAction(kit(com.folenzo.app.R.drawable.nk_tag), "Tag", onClick = onStack)
        SheetAction(kit(com.folenzo.app.R.drawable.nk_check), "Select several", onClick = onSelect)
        onShare?.let { SheetAction(kit(com.folenzo.app.R.drawable.nk_people), "Post", onClick = it) }
        SheetAction(kit(com.folenzo.app.R.drawable.nk_trash), "Delete", Danger, onRemove)
    }
}

/** The name folenzo shows. The file itself stays as it is. */
@Composable
private fun RenameSheet(initial: String, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text("Rename", style = Type.panel)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(value = name, onValueChange = { name = it.take(80) }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp))
        Spacer(Modifier.height(16.dp))
        PillButton("Save", modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { onSave(name.trim()) }
    }
}

/** A short name shown in My Space and found by Search. The file name itself stays as it is. */
@Composable
private fun NicknameSheet(fileTitle: String, initial: String, onSave: (String) -> String?) {
    var name by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text("Nickname", style = Type.panel)
        Text("For $fileTitle. My Space shows it instead of the file name, and Search finds it. The file itself stays the same.", fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(com.folenzo.app.engine.library.Nicknames.MAX); error = null },
            label = { Text("Short name") }, prefix = { Text("/", color = GoldText) }, singleLine = true, isError = error != null,
            supportingText = error?.let { e -> { Text(e) } },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp),
        )
        Spacer(Modifier.height(16.dp))
        PillButton(if (name.isBlank() && initial.isNotEmpty()) "Remove nickname" else "Save", modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank() || initial.isNotEmpty()) {
            error = onSave(name)
        }
    }
}

@Composable
private fun FolderMenu(f: Folder, inside: Boolean, onView: () -> Unit, onRename: () -> Unit, onUntag: () -> Unit) {
    // Long-press a tag (round 1): show its files, rename it, or untag (the tag goes, files stay).
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("#" + f.name, countLabel(f.docIds.size))
        if (!inside) SheetAction(kit(com.folenzo.app.R.drawable.nk_folder), "Files in this tag", onClick = onView)
        SheetAction(kit(com.folenzo.app.R.drawable.nk_rename), "Rename", onClick = onRename)
        SheetAction(kit(com.folenzo.app.R.drawable.nk_tag), "Untag", Danger, onUntag)
    }
}

@Composable
private fun NameFolderSheet(title: String, initial: String, action: String, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text(title, style = Type.panel)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, label = { Text("Tag name") }, prefix = { Text("#", color = GoldText) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp),
        )
        Spacer(Modifier.height(16.dp))
        PillButton(action, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { onSave(name) }
    }
}

@Composable
private fun MoveToSheet(folders: List<Folder>, onPick: (Folder) -> Unit, onNew: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("Tag")
        SheetAction(kit(com.folenzo.app.R.drawable.nk_plus), "New tag", onClick = onNew)
        folders.forEach { f -> SheetAction(kit(com.folenzo.app.R.drawable.nk_tag), "#${f.name}  ·  ${countLabel(f.docIds.size)}") { onPick(f) } }
    }
}

@Composable
private fun AddDocumentsSheet(candidates: List<DocumentRevision>, vm: AppViewModel, title: String = "Add documents", action: String = "Add", onAdd: (Set<String>) -> Unit) {
    var picked by remember { mutableStateOf(setOf<String>()) }
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(title)
        if (candidates.isEmpty()) Text("Every file already has this tag.", color = Muted, modifier = Modifier.padding(12.dp))
        candidates.forEach { d ->
            val on = d.docId in picked
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { picked = if (on) picked - d.docId else picked + d.docId }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (on) kit(com.folenzo.app.R.drawable.nk_check) else Icons.Default.RadioButtonUnchecked, null, tint = if (on) Pill else Muted)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(d.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PillButton(if (picked.isEmpty()) action else "$action · ${countLabel(picked.size)}", modifier = Modifier.fillMaxWidth(), enabled = picked.isNotEmpty()) { onAdd(picked) }
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(110.dp, 46.dp)) {
            listOf(Yellow, Green, Blue).forEachIndexed { i, c ->
                Box(Modifier.offset(x = (i * 32).dp).size(46.dp).clip(RoundedCornerShape(10.dp)).background(c))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Nothing here yet", style = Type.panel)
        Spacer(Modifier.height(16.dp))
        PillButton("Import files", kit(com.folenzo.app.R.drawable.nk_file), onClick = onImport)
    }
}

/** "12 Mar" this year, "12 Mar 2025" before. */
internal fun shortDate(millis: Long): String {
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val now = java.util.Calendar.getInstance()
    val f = if (then.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)) "d MMM" else "d MMM yyyy"
    return java.text.SimpleDateFormat(f, java.util.Locale.getDefault()).format(java.util.Date(millis))
}
