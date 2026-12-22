package app.smartconvo.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import app.smartconvo.R

import androidx.compose.ui.semantics.Role
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.indication
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.Quota
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Sheets the Documents tab can slide up. */
private sealed interface DocSheet {
    data class Actions(val doc: DocumentRevision) : DocSheet
    data class Nickname(val doc: DocumentRevision) : DocSheet
    data class NameFolder(val docIds: Set<String>, val folderId: String? = null, val ask: Boolean = false) : DocSheet
    data class MoveTo(val docIds: Set<String>) : DocSheet
    data class FolderMenu(val folderId: String, val inside: Boolean) : DocSheet
    /** New folder: pick its documents first, then name it. */
    data object NewFolder : DocSheet
}

/**
 * My Space (Nocturne kit 03): a dated Timeline of every file, newest first. Search (top) finds files and chats;
 * the round + beside the dock adds files; #stack chips filter the Timeline (a file
 * can be in several stacks) and show "Ask #stack" to chat across that stack. Tap a file to open its chat;
 * long-press for its options, or to select several and group them.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SpaceScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val shell = LocalShell.current
    val nav = LocalNav.current
    val onAsk: (Scope) -> Unit = { s -> when (s) { is Scope.OneDocument -> onOpen(s.docId); is Scope.InFolder -> nav.push(Dest.StackChat(s.folderId)); else -> { vm.pendingTarget = s; shell.onChat() } } }
    val onRead: (String) -> Unit = { id -> if (vm.originals.has(id)) nav.push(Dest.FileView(id)) else nav.push(Dest.WhatDoreRead(id)) }
    var stackId by rememberSaveable { mutableStateOf<String?>(null) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    // Recent chats (default) or date added (Master, 19 Dec: like WhatsApp, only a chat or a new file moves a file up).
    var byAdded by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmFolderDelete by remember { mutableStateOf<Folder?>(null) }
    var confirmMany by remember { mutableStateOf<Set<String>>(emptySet()) }
    val stack = stackId?.let { id -> vm.folders.firstOrNull { it.id == id } }
    if (stackId != null && stack == null) stackId = null
    BackHandler(enabled = selected.isNotEmpty() || stack != null) {
        when { selected.isNotEmpty() -> selected = emptySet(); else -> stackId = null }
    }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    // Each file's last chat, from the phone's own chat store (refreshed when files or questions change).
    LaunchedEffect(vm.documents.size, vm.chat.size) { vm.loadHistory() }
    val lastChat = remember(vm.history) {
        vm.history.mapNotNull { h -> (scopeOfKey(h.scopeKey) as? Scope.OneDocument)?.let { it.docId to h } }.toMap()
    }
    fun activity(d: DocumentRevision) = maxOf(d.importedAtMillis, lastChat[d.docId]?.lastAtMillis ?: 0L)
    val docs = vm.documents
        .filter { stack == null || it.docId in stack.docIds }
        .let { l -> if (byAdded) l.sortedByDescending { it.importedAtMillis } else l.sortedByDescending { activity(it) } }
    // Tag chats (#Money) sit in the same recent list, by their last question (handoff 19 Dec). Not in "date added" or
    // inside a tag, where only files are listed.
    val tagChats = if (byAdded || stack != null) emptyList() else vm.history.mapNotNull { h ->
        val f = (scopeOfKey(h.scopeKey) as? Scope.InFolder)?.let { s -> vm.folders.firstOrNull { it.id == s.folderId } } ?: return@mapNotNull null
        f to h
    }
    // Files bookmarked in Community sit in the same list, by when they were saved. They carry no tags.
    val saved = if (stack != null) emptyList() else app.smartconvo.communities.CommunitiesEntry.savedFiles(vm.documents.map { it.docId }.toSet())
    val rows: List<Any> = if (tagChats.isEmpty() && saved.isEmpty()) docs
        else (docs.map { it to if (byAdded) it.importedAtMillis else activity(it) } + tagChats.map { it to it.second.lastAtMillis } + saved.map { it to it.savedAtMillis })
            .sortedByDescending { it.second }.map { it.first }
    val haptics = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 21.dp, end = 21.dp, bottom = 40.dp + LocalDockSpace.current)) {
            item {
                // The shared place bar: Search (files and chats only) and Profile at the same spot as on Community.
                // Round 1 (20 Dec): the dock has icons only, so the place's name is the title at the top left.
                PlaceTopBar(edge = 21.dp, searchScope = "space", start = { PlaceTitle("My Space") })
            }
            if (vm.imports.any { it.ok == false }) item { ImportList(vm) }
            if (vm.documents.isEmpty() && saved.isEmpty()) item { EmptyLibrary { shell.onAdd() } } else {
                item {
                    // Tags (round 1, 20 Dec): no "All" chip. Tap a tag to open its chat; long-press for Open the chat,
                    // Files in this tag, Rename and Untag. Then "+ New tag". A file can carry several tags.
                    LazyRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.folders, key = { it.id }) { f ->
                            StackChip("#" + f.name, f.id == stackId, onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress); sheet = DocSheet.FolderMenu(f.id, inside = f.id == stackId)
                            }) { onAsk(Scope.InFolder(f.id)) }
                        }
                        item { StackChip("New tag", false, icon = R.drawable.nk_plus, accent = true) { sheet = DocSheet.NewFolder } }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stack?.let { "#" + it.name } ?: if (byAdded) "Date added" else "Recent chats", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextHi, modifier = Modifier.weight(1f).semantics { heading() })
                        // "Files in this tag" shows only that tag's files; Show all goes back (Back does too).
                        if (stack != null) TextButton(onClick = { stackId = null }) { Text("Show all", color = GoldText, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable { byAdded = !byAdded }
                                .semantics { contentDescription = if (byAdded) "Sorted by date added. Sort by recent chats" else "Sorted by recent chats. Sort by date added"; role = Role.Button },
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(R.drawable.nk_sort), null, Modifier.size(21.dp), tint = if (byAdded) Pill else Muted) }
                    }
                }
                if (docs.isEmpty() && stack != null) item {
                    Column(Modifier.padding(vertical = 28.dp)) {
                        Text("No files with this tag yet.", color = Muted, fontSize = 15.sp)
                        Spacer(Modifier.height(14.dp))
                        PillButton("Add a file", kit(R.drawable.nk_plus), onClick = shell.onAdd)
                    }
                }
                itemsIndexed(rows, key = { _, r -> when (r) { is DocumentRevision -> r.docId; is SavedFile -> "saved:" + r.id; else -> "tag:" + (r as Pair<*, *>).let { (it.first as Folder).id } } }) { i, r ->
                    // A light hairline between rows, the same grey as the lines between Home posts (Master, 20 Dec).
                    if (i > 0 && MotionGate.settings.spaceLines) Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(Line))
                    if (r is SavedFile) {
                        SavedFileRow(r, whenLabel(r.savedAtMillis), Modifier.riseIn(3 + i.coerceAtMost(8)),
                            onRemove = { app.smartconvo.communities.CommunitiesEntry.unsave(r.id) }) { nav.push(Dest.Extra("saved-file", r.id)) }
                        return@itemsIndexed
                    }
                    if (r !is DocumentRevision) {
                        val p = r as Pair<*, *>
                        val f = p.first as Folder
                        val h = p.second as app.smartconvo.data.ChatSummary
                        TagChatRow(vm, f, h, Modifier.riseIn(3 + i.coerceAtMost(8))) { onAsk(Scope.InFolder(f.id)) }
                        return@itemsIndexed
                    }
                    val d = r
                    val showDate = false
                    TimelineEntry(
                        vm, d, lastChat[d.docId], first = i == 0, last = i == rows.lastIndex, showDate = showDate, expanded = opened == d.docId,
                        selecting = selected.isNotEmpty(), selected = d.docId in selected,
                        onClick = { if (selected.isNotEmpty()) toggle(d.docId) else onOpen(d.docId) },
                        onToggle = { opened = if (opened == d.docId) null else d.docId },
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                        onTag = { sheet = DocSheet.MoveTo(setOf(d.docId)) }, onDelete = { confirmDelete = d },
                        onSource = { ordinal -> nav.push(SourceJump.block(vm, d.docId, ordinal)) },
                        modifier = Modifier.riseIn(3 + i.coerceAtMost(8)),
                    )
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
        ModalBottomSheet(
            onDismissRequest = { sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            when (s) {
                is DocSheet.Actions -> DocumentActions(
                    vm, s.doc,
                    onRead = { sheet = null; onRead(s.doc.docId) },
                    onAsk = { sheet = null; onAsk(Scope.OneDocument(s.doc.docId)) },
                    onRemove = { sheet = null; confirmDelete = s.doc },
                    onNickname = { sheet = DocSheet.Nickname(s.doc) },
                    onStack = { sheet = DocSheet.MoveTo(setOf(s.doc.docId)) },
                    onSelect = { sheet = null; selected = setOf(s.doc.docId) },
                )
                is DocSheet.Nickname -> NicknameSheet(displayTitle(s.doc.name), vm.nicknames[s.doc.docId].orEmpty()) { vm.setNickname(s.doc.docId, it).also { e -> if (e == null) sheet = null } }
                DocSheet.NewFolder -> AddDocumentsSheet(vm.documents, vm, title = "New tag: pick files", action = "Next") { ids -> sheet = if (ids.isEmpty()) null else DocSheet.NameFolder(ids) }
                is DocSheet.NameFolder -> NameFolderSheet(
                    title = if (s.folderId == null) "New tag" else "Rename tag",
                    initial = s.folderId?.let { id -> vm.folders.firstOrNull { it.id == id }?.name } ?: vm.suggestFolderName(),
                    action = if (s.ask) "Tag and ask" else if (s.folderId == null) "Add tag" else "Save name",
                ) { name ->
                    when {
                        s.ask -> vm.createFolderThen(name, s.docIds) { id -> onAsk(Scope.InFolder(id)) }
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
                        onView = { sheet = null; selected = emptySet(); stackId = folder.id },
                        onChat = { sheet = null; onAsk(Scope.InFolder(folder.id)) },
                        onRename = { sheet = DocSheet.NameFolder(emptySet(), folder.id) },
                        onUntag = { sheet = null; confirmFolderDelete = folder },
                    )
                }
            }
        }
    }
    confirmDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null }, containerColor = Card,
            title = { Text("Delete ${vm.titleOf(d.docId)}?") },
            text = { Text("It is removed from dore with its chat. Your original file is not affected.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.delete(d.docId); confirmDelete = null }) { Text("Delete", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep", color = TextHi) } },
        )
    }
    if (confirmMany.isNotEmpty()) AlertDialog(
        onDismissRequest = { confirmMany = emptySet() }, containerColor = Card,
        title = { Text("Delete ${countLabel(confirmMany.size)}?") },
        text = { Text("They are removed from dore with their chats. Your original files are not affected.", color = Muted) },
        confirmButton = { TextButton(onClick = { confirmMany.forEach { vm.delete(it) }; confirmMany = emptySet(); selected = emptySet() }) { Text("Delete", color = Danger) } },
        dismissButton = { TextButton(onClick = { confirmMany = emptySet() }) { Text("Keep", color = TextHi) } },
    )
    confirmFolderDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmFolderDelete = null }, containerColor = Card,
            title = { Text("Untag #${f.name}?") },
            text = { Text("The tag and its chat go. Its files stay in My Space.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.deleteFolder(f.id); confirmFolderDelete = null; stackId = null }) { Text("Untag", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmFolderDelete = null }) { Text("Keep", color = TextHi) } },
        )
    }
}

/** Glacier stack chip: an outlined rounded box with the stack icon; the chosen filter on the tint in accent. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StackChip(label: String, on: Boolean, icon: Int? = null, accent: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.height(38.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Tint else Color.Transparent)
            .border(1.dp, if (on) Pill else Line, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { role = Role.Button; selected = on }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (on || accent) Pill else TextHi
        if (icon != null) { Icon(painterResource(icon), null, Modifier.size(18.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(label, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = fg, maxLines = 1)
    }
}

private fun dayOf(millis: Long): Long {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(java.util.Calendar.YEAR) * 1000L + c.get(java.util.Calendar.DAY_OF_YEAR)
}

private fun metaLine(vm: AppViewModel, d: DocumentRevision): String {
    val tables = d.blocks.asSequence().mapNotNull { b -> b.locator.table?.let { t -> (b.locator.page ?: 0) to t } }.distinct().count().takeIf { it > 0 }
    return listOfNotNull(formatTag(d.format), d.pageCount?.let { partCount(d.format, it) }, tables?.let { if (it == 1) "1 table" else "$it tables" })
        .joinToString(" · ")
}

/**
 * One file on the Glacier Timeline: the day on the left (Today in accent), a dot on the line, the file's @nickname
 * (or its title), its type and a chevron. Tap the file to go straight to its chat (Bru, 18 Dec). Tap the chevron to
 * open its details in place (title, tag and contents, what dore found, View source) and again to close them.
 * Long-press for its options.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineEntry(
    vm: AppViewModel, d: DocumentRevision, lastChat: app.smartconvo.data.ChatSummary?, first: Boolean, last: Boolean, showDate: Boolean, expanded: Boolean,
    selecting: Boolean, selected: Boolean, onClick: () -> Unit, onToggle: () -> Unit, onLongClick: () -> Unit,
    onTag: () -> Unit, onDelete: () -> Unit, onSource: (Int?) -> Unit, modifier: Modifier = Modifier,
) {
    val title = vm.titleOf(d.docId)
    val name = vm.nicknames[d.docId]?.let { "/$it" } ?: title
    val reduce = LocalReduceMotion.current
    Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        // Recent chats (handoff 19 Dec): no date column or timeline line; when a file was added is in its details.
        Column(
            Modifier.weight(1f).padding(bottom = if (expanded) 9.dp else 0.dp).clip(RoundedCornerShape(18.dp))
                .background(if (expanded) Card else if (selected) Tint else Color.Transparent)
                .then(if (expanded) Modifier.border(1.dp, Pill.copy(alpha = 0.32f), RoundedCornerShape(18.dp)) else Modifier)
                .animateContentSize(if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntSize>(if (expanded) 220 else 175, easing = Motion.Ui)),
        ) {
            // Row swipe (Master, 20 Dec): swipe the row RIGHT to show Tag and Delete, so it never clashes with the left
            // swipe that changes screens. On release it springs fully open or fully closed, never half way. Nothing
            // happens until a button is tapped. Delete still asks first.
            val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
            val revealPx = with(androidx.compose.ui.platform.LocalDensity.current) { 148.dp.toPx() }
            // Never below 0: closing stops flat at the edge; opening may bounce a little past the buttons.
            val swipe = remember { androidx.compose.animation.core.Animatable(0f).also { it.updateBounds(lowerBound = 0f) } }
            LaunchedEffect(selecting, expanded) { if (selecting || expanded) swipe.animateTo(0f) }
            fun close(then: () -> Unit) { swipeScope.launch { swipe.animateTo(0f) }; then() }
            Box(Modifier.fillMaxWidth().height(ROW_DP.dp)) {
            if (swipe.value > 0f) Row(
                Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SwipeAction("Tag", filled = false) { close(onTag) }
                SwipeAction("Delete", filled = true) { close(onDelete) }
            }
            Row(
                Modifier.fillMaxWidth().height(ROW_DP.dp)
                    .offset { androidx.compose.ui.unit.IntOffset(swipe.value.roundToInt(), 0) }
                    .background(if (expanded) Card else if (selected) Tint else Bg)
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
                    .combinedClickable(onClick = { if (swipe.value > 0f) close {} else onClick() }, onLongClick = onLongClick, onLongClickLabel = "Options", onClickLabel = "Chat")
                    .padding(start = if (expanded) 13.dp else 10.dp, end = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (expanded) Pill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // The last question asked about this file and when, like a chat list; a file never asked shows when it came.
                    val sub = lastChat?.let { "\u201C" + vm.parseMention(it.lastQuestion).third + "\u201D" } ?: app.smartconvo.communities.CommunitiesEntry.sourceOf(d.docId) ?: "Added"
                    val at = whenLabel(lastChat?.lastAtMillis ?: d.importedAtMillis)
                    Text("$sub · $at", fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                Text(formatTag(d.format), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = Muted, modifier = Modifier.padding(horizontal = 8.dp))
                if (selecting) Icon(
                    if (selected) kit(app.smartconvo.R.drawable.nk_check) else Icons.Default.RadioButtonUnchecked,
                    if (selected) "Selected" else "Not selected", Modifier.size(20.dp), tint = if (selected) Pill else Muted,
                ) else Box(
                    Modifier.testTag("details-" + d.docId).size(40.dp).clip(CircleShape).clickable(onClickLabel = if (expanded) "Close details" else "Show details", onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.nk_down), if (expanded) "Close details" else "Show details", Modifier.size(18.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f }, tint = Muted) }
            }
            }
            vm.backgroundReading[d.docId]?.first?.let { SlimBar(it, "Reading scanned pages", Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp)) }
            if (expanded) FileDetails(vm, d, title, onSource)
        }
    }
}

/** My Space row height (round 1 Compact size: 58 dp, was 62). */
private const val ROW_DP = 58

/** A place's name at the top left (round 1: the dock shows icons only). */
@Composable
internal fun PlaceTitle(name: String) {
    Text(name, style = Type.title, color = TextHi, maxLines = 1, modifier = Modifier.semantics { heading() })
}

/** A tag's chat in the recent list: "#Money", its last question and when. Tap opens the tag chat. */
@Composable
private fun TagChatRow(vm: AppViewModel, f: Folder, h: app.smartconvo.data.ChatSummary, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().height(ROW_DP.dp).clip(RoundedCornerShape(18.dp)).pressable(label = "Chat with #" + f.name, onClick = onClick)
            .padding(start = 10.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("#" + f.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("\u201C" + vm.parseMention(h.lastQuestion).third + "\u201D · " + whenLabel(h.lastAtMillis), fontSize = 13.sp, color = Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Text("TAG", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = Muted, modifier = Modifier.padding(horizontal = 8.dp))
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.nk_next), null, Modifier.size(16.dp), tint = Muted) }
    }
}

/** "14:05" today, "Yesterday", else "12 Dec": the time on a recent-chats row. */
private fun whenLabel(millis: Long): String {
    val day = dayOf(millis); val today = dayOf(System.currentTimeMillis())
    return when {
        day == today -> java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(millis))
        day == dayOf(System.currentTimeMillis() - 86_400_000L) -> "Yesterday"
        else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(millis))
    }
}

/** A button behind a swiped row: Tag (outline) or Delete (filled ink). */
@Composable
private fun SwipeAction(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).widthIn(min = 64.dp).clip(CircleShape).background(if (filled) Pill else Card)
            .border(1.dp, if (filled) Pill else Line, CircleShape).pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (filled) OnPill else TextHi, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1) }
}

/** The opened Timeline row (Glacier "File details"). */
@Composable
private fun FileDetails(vm: AppViewModel, d: DocumentRevision, title: String, onSource: (Int?) -> Unit) {
    val facts = remember(d.docId, d.revision, vm.factsVersion) { runCatching { vm.keyFacts(d) }.getOrDefault(emptyList()).take(3) }
    val tables = remember(d.docId, d.revision) { d.blocks.asSequence().mapNotNull { b -> b.locator.table?.let { t -> (b.locator.page ?: 0) to t } }.distinct().count() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line.copy(alpha = 0.5f)))
        Text(title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextHi, modifier = Modifier.padding(top = 12.dp))
        val category = vm.stacksOf(d.docId).firstOrNull()?.name
        if (category != null) FactLine("Category", category)
        FactLine("Added", java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(d.importedAtMillis)))
        FactLine("Contents", listOfNotNull(d.pageCount?.let { partCount(d.format, it) }, tables.takeIf { it > 0 }?.let { if (it == 1) "1 table" else "$it tables" }).joinToString(" · ").ifEmpty { formatTag(d.format) })
        if (facts.isNotEmpty()) {
            Text("Key details", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextHi, modifier = Modifier.padding(top = 12.dp))
            facts.forEachIndexed { i, f -> FactLine(f.label, f.value, last = i == facts.lastIndex) }
        }
        val cite = facts.firstNotNullOfOrNull { it.citation }
        val page = cite?.locator?.page
        Row(
            Modifier.padding(top = 6.dp).height(36.dp).clip(RoundedCornerShape(10.dp)).clickable { onSource(cite?.blockOrdinal) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (page != null) "View source · p. $page" else "View file", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Pill)
            Spacer(Modifier.width(6.dp))
            Icon(painterResource(R.drawable.nk_next), null, Modifier.size(14.dp), tint = Pill)
        }
        // No Chat or Talk buttons here (Bru, 19 Dec): tapping the file opens its chat, and Talk lives inside it.
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun FactLine(label: String, value: String, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (last && value.any { it.isDigit() }) Ok else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).widthIn(max = 200.dp))
    }
}

// ---------------------------------------------------------------------------------------------- pieces

/** Document count against the limit, and the folder count. */
/** Pill segmented control; the light indicator glides to the chosen segment on a spring. */
@Composable
internal fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(Card).padding(4.dp)) {
        val w = maxWidth / labels.size
        val x by animateDpAsState(w * selected, if (reduce) snap<Dp>() else spring<Dp>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "segment")
        Box(Modifier.offset(x = x).width(w).fillMaxSize().clip(CircleShape).background(Pill))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxSize().clip(CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (i != selected) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (i == selected) OnPill else Muted)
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
                Text("${s.name}: ${s.state}", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            s.detail?.let { Text(it, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 16.dp)) }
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
internal fun PillButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, enabled: Boolean = true, visual: Dp = 42.dp, busy: Boolean = false, done: String? = null, onClick: () -> Unit) {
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
            Modifier.height(visual).pressFeel(source).clip(CircleShape).background(if (enabled || busy || done != null) Pill else Card2)
                .indication(source, androidx.compose.material3.ripple()).padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            // Busy and done keep the filled look, so the button doesn't flash grey while it works.
            val lit = enabled || busy || done != null
            val ink = if (lit) OnPill else Muted
            when {
                done != null -> {
                    Icon(kit(app.smartconvo.R.drawable.nk_check), null, Modifier.size(18.dp), tint = OnPill); Spacer(Modifier.width(8.dp))
                    Text(done, color = OnPill, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                busy -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = OnPill, strokeWidth = 2.dp)
                else -> {
                    if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = ink); Spacer(Modifier.width(8.dp)) }
                    // One line always: a long label shortens with an ellipsis instead of breaking the button in two.
                    Text(text, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onClear: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = NAV_SPACE - 4.dp + LocalDockSpace.current).fillMaxWidth()
            .shadow(16.dp, CircleShape).clip(CircleShape).background(Card2).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClear).semantics { contentDescription = "Clear selection" }, contentAlignment = Alignment.Center) {
            Icon(kit(app.smartconvo.R.drawable.nk_close), null, tint = TextHi)
        }
        Text("$count selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onDelete).semantics { contentDescription = "Delete the selected files" }, contentAlignment = Alignment.Center) {
            Icon(kit(app.smartconvo.R.drawable.nk_trash), null, tint = Danger)
        }
        // Round 1 (20 Dec): only Tag and Delete ("Ask together" is gone; a tag's chat opens from the tag).
        PillButton("Tag", kit(app.smartconvo.R.drawable.nk_tag), visual = 44.dp, onClick = onMove)
    }
}

@Composable
private fun SheetAction(icon: ImageVector, text: String, color: Color = TextHi, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (color == TextHi) TextHi else color)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, fontSize = 16.sp, color = color)
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp)) {
        Text(title, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        subtitle?.let { Text(it, fontSize = 13.sp, color = Muted) }
    }
}

@Composable
private fun DocumentActions(vm: AppViewModel, d: DocumentRevision, onRead: () -> Unit, onAsk: () -> Unit, onRemove: () -> Unit, onNickname: () -> Unit, onStack: () -> Unit = {}, onSelect: () -> Unit = {}) {
    // Three things to do with a document: read it, chat with it, delete it. Stacks handle organizing.
    val stacks = vm.stacksOf(d.docId)
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(displayTitle(d.name), listOfNotNull(d.pageCount?.let { partCount(d.format, it) }, stacks.takeIf { it.isNotEmpty() }?.let { st -> "in " + st.joinToString(", ") { it.name } }).joinToString(" · "))
        SheetAction(kit(app.smartconvo.R.drawable.nk_file), "View", onClick = onRead)
        SheetAction(kit(app.smartconvo.R.drawable.nk_chat), "Chat", onClick = onAsk)
        SheetAction(kit(app.smartconvo.R.drawable.nk_tag), vm.nicknames[d.docId]?.let { "Short name: /$it" } ?: "Give it a short name", onClick = onNickname)
        SheetAction(kit(app.smartconvo.R.drawable.nk_tag), "Tag", onClick = onStack)
        SheetAction(kit(app.smartconvo.R.drawable.nk_check), "Select several", onClick = onSelect)
        SheetAction(kit(app.smartconvo.R.drawable.nk_trash), "Delete", Danger, onRemove)
    }
}

/** A short name to call the file up with "@" on the DoRe screen. The file name itself stays as it is. */
@Composable
private fun NicknameSheet(fileTitle: String, initial: String, onSave: (String) -> String?) {
    var name by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text("Nickname", style = Type.title)
        Text("For $fileTitle. Type @ and the nickname on the DoRe screen to ask about this file. The file name stays the same.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(app.smartconvo.engine.library.Nicknames.MAX); error = null },
            label = { Text("Short name") }, prefix = { Text("/", color = GoldText) }, singleLine = true, isError = error != null,
            supportingText = error?.let { e -> { Text(e) } },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        )
        Spacer(Modifier.height(16.dp))
        PillButton(if (name.isBlank() && initial.isNotEmpty()) "Remove nickname" else "Save", modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank() || initial.isNotEmpty()) {
            error = onSave(name)
        }
    }
}

@Composable
private fun FolderMenu(f: Folder, inside: Boolean, onView: () -> Unit, onChat: () -> Unit, onRename: () -> Unit, onUntag: () -> Unit) {
    // Long-press a tag (round 1): open its chat, show its files, rename it, or untag (tag and chat go, files stay).
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("#" + f.name, countLabel(f.docIds.size))
        SheetAction(kit(app.smartconvo.R.drawable.nk_chat), "Open the chat", onClick = onChat)
        if (!inside) SheetAction(kit(app.smartconvo.R.drawable.nk_folder), "Files in this tag", onClick = onView)
        SheetAction(kit(app.smartconvo.R.drawable.nk_rename), "Rename", onClick = onRename)
        SheetAction(kit(app.smartconvo.R.drawable.nk_tag), "Untag", Danger, onUntag)
    }
}

@Composable
private fun NameFolderSheet(title: String, initial: String, action: String, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text(title, style = Type.title)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, label = { Text("Tag name") }, prefix = { Text("#", color = GoldText) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        )
        Spacer(Modifier.height(16.dp))
        PillButton(action, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { onSave(name) }
    }
}

@Composable
private fun MoveToSheet(folders: List<Folder>, onPick: (Folder) -> Unit, onNew: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("Tag")
        SheetAction(kit(app.smartconvo.R.drawable.nk_plus), "New tag", onClick = onNew)
        folders.forEach { f -> SheetAction(kit(app.smartconvo.R.drawable.nk_tag), "#${f.name}  ·  ${countLabel(f.docIds.size)}") { onPick(f) } }
    }
}

@Composable
private fun AddDocumentsSheet(candidates: List<DocumentRevision>, vm: AppViewModel, title: String = "Add documents", action: String = "Add", onAdd: (Set<String>) -> Unit) {
    var picked by remember { mutableStateOf(setOf<String>()) }
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(title)
        if (candidates.isEmpty()) Text("Every document is already in this stack.", color = Muted, modifier = Modifier.padding(12.dp))
        candidates.forEach { d ->
            val on = d.docId in picked
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { picked = if (on) picked - d.docId else picked + d.docId }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (on) kit(app.smartconvo.R.drawable.nk_check) else Icons.Default.RadioButtonUnchecked, null, tint = if (on) Pill else Muted)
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
                Box(Modifier.offset(x = (i * 32).dp).size(46.dp).clip(RoundedCornerShape(15.dp)).background(c))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Nothing here yet", style = Type.title)
        Spacer(Modifier.height(16.dp))
        PillButton("Import files", kit(app.smartconvo.R.drawable.nk_file), onClick = onImport)
    }
}

/** Paste copied text and keep it as a TXT document, like a file import. */
@Composable
fun PasteTextDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("Pasted text.txt") }
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Card, shape = RoundedCornerShape(28.dp),
        title = { Text("Paste text", style = Type.title) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Document name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth().height(220.dp), shape = RoundedCornerShape(16.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, text) }, enabled = text.isNotBlank()) { Text("Save as document", color = if (text.isNotBlank()) TextHi else Muted) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Muted) } },
    )
}

/** "12 Mar" this year, "12 Mar 2025" before. */
internal fun shortDate(millis: Long): String {
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val now = java.util.Calendar.getInstance()
    val f = if (then.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)) "d MMM" else "d MMM yyyy"
    return java.text.SimpleDateFormat(f, java.util.Locale.getDefault()).format(java.util.Date(millis))
}
