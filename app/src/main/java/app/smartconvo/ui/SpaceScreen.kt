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
import androidx.compose.foundation.combinedClickable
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
    data class NameFolder(val docIds: Set<String>, val folderId: String? = null) : DocSheet
    data class MoveTo(val docIds: Set<String>) : DocSheet
    data class AddTo(val folderId: String) : DocSheet
    data class FolderMenu(val folderId: String, val inside: Boolean) : DocSheet
    /** New folder: pick its documents first, then name it. */
    data object NewFolder : DocSheet
}

    /** All documents first (each shows the stacks it is in), then the stacks. */
private val FILTERS = listOf("Documents", "Stacks")

/**
 * My Space (Nocturne kit 03): a dated Timeline of every file, newest first. The newest is a feature card with
 * separate Chat and Talk actions. Search by title, nickname or stack; #stack chips filter the Timeline (a file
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
    var query by rememberSaveable { mutableStateOf("") }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var oldestFirst by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmFolderDelete by remember { mutableStateOf<Folder?>(null) }
    val stack = stackId?.let { id -> vm.folders.firstOrNull { it.id == id } }
    if (stackId != null && stack == null) stackId = null
    BackHandler(enabled = selected.isNotEmpty() || stack != null || query.isNotEmpty()) {
        when { selected.isNotEmpty() -> selected = emptySet(); query.isNotEmpty() -> query = ""; else -> stackId = null }
    }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    val q = query.trim().lowercase().removePrefix("#").removePrefix("@")
    val docs = vm.documents
        .filter { stack == null || it.docId in stack.docIds }
        .filter { d ->
            q.isEmpty() || vm.titleOf(d.docId).lowercase().contains(q) || vm.nicknames[d.docId]?.lowercase()?.contains(q) == true ||
                vm.stacksOf(d.docId).any { it.name.lowercase().contains(q) }
        }
        .let { l -> if (oldestFirst) l.sortedBy { it.importedAtMillis } else l.sortedByDescending { it.importedAtMillis } }
    val haptics = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 21.dp, end = 21.dp, bottom = 40.dp + LocalDockSpace.current)) {
            item {
                // Glacier 03: "My Space" and the profile button.
                Row(Modifier.fillMaxWidth().height(74.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("My Space", style = Type.display.copy(fontSize = 32.sp, lineHeight = 38.sp), modifier = Modifier.weight(1f).semantics { heading() })
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(Card).clickable { shell.onProfile() }
                            .semantics { contentDescription = "Profile and settings"; role = Role.Button },
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(R.drawable.nk_person), null, Modifier.size(22.dp), tint = TextHi) }
                }
            }
            item { WorkCard(vm) }
            if (vm.imports.any { it.ok == false }) item { ImportList(vm) }
            if (vm.documents.isEmpty()) item { EmptyLibrary { shell.onAdd() } } else {
                item {
                    SearchField(query, { query = it }, oldestFirst) { oldestFirst = !oldestFirst }
                }
                item {
                    // Stacks: tap one to chat across it; long-press for rename and delete. Then "+ New stack".
                    LazyRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.folders, key = { it.id }) { f ->
                            StackChip(f.name, false, icon = R.drawable.nk_stack, onLongClick = { sheet = DocSheet.FolderMenu(f.id, inside = false) }) { onAsk(Scope.InFolder(f.id)) }
                        }
                        item { StackChip("New stack", false, icon = R.drawable.nk_plus, accent = true) { sheet = DocSheet.NewFolder } }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stack?.let { "Timeline · " + it.name } ?: "Timeline", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextHi, modifier = Modifier.weight(1f).semantics { heading() })
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (filtering) Tint else Color.Transparent)
                                .clickable { filtering = !filtering }.semantics { contentDescription = "Filter files"; role = Role.Button; this.selected = filtering },
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(R.drawable.nk_filter), null, Modifier.size(21.dp), tint = if (filtering) Pill else Muted) }
                        Spacer(Modifier.width(14.dp))
                        Box(
                            Modifier.size(39.dp).clip(RoundedCornerShape(14.dp)).background(Pill).pressable(label = "Add a file", onClick = shell.onAdd),
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(R.drawable.nk_plus), null, tint = OnPill, modifier = Modifier.size(24.dp)) }
                    }
                }
                if (filtering) item {
                    // The filter row: all files, or one stack's files.
                    LazyRow(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { StackChip("All files", stack == null) { stackId = null } }
                        items(vm.folders, key = { "f" + it.id }) { f -> StackChip("#" + f.name, f.id == stackId) { stackId = if (f.id == stackId) null else f.id } }
                    }
                }
                if (docs.isEmpty()) item {
                    Text(if (query.isNotEmpty()) "Nothing matches \"$query\"." else "No files in this stack yet.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 28.dp))
                }
                itemsIndexed(docs, key = { _, d -> d.docId }) { i, d ->
                    val prev = docs.getOrNull(i - 1)
                    val showDate = prev == null || dayOf(prev.importedAtMillis) != dayOf(d.importedAtMillis)
                    TimelineEntry(
                        vm, d, first = i == 0, last = i == docs.lastIndex, showDate = showDate, expanded = opened == d.docId,
                        selecting = selected.isNotEmpty(), selected = d.docId in selected,
                        onClick = { if (selected.isNotEmpty()) toggle(d.docId) else opened = if (opened == d.docId) null else d.docId },
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                        onTalk = { nav.push(Dest.Talk(d.docId)) }, onChat = { onOpen(d.docId) },
                        onSource = { ordinal -> if (vm.originals.has(d.docId)) nav.push(Dest.FileView(d.docId)) else nav.push(Dest.WhatDoreRead(d.docId, ordinal)) },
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
                count = selected.size, inFolder = stack != null,
                onClear = { selected = emptySet() },
                onGroup = { sheet = DocSheet.NameFolder(selected) },
                onMove = { sheet = DocSheet.MoveTo(selected) },
                onTakeOut = { stack?.let { vm.removeFromFolder(it.id, selected) }; selected = emptySet() },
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
                DocSheet.NewFolder -> AddDocumentsSheet(vm.documents, vm, title = "New stack: pick files", action = "Next") { ids -> sheet = if (ids.isEmpty()) null else DocSheet.NameFolder(ids) }
                is DocSheet.NameFolder -> NameFolderSheet(
                    title = if (s.folderId == null) "New stack" else "Rename stack",
                    initial = s.folderId?.let { id -> vm.folders.firstOrNull { it.id == id }?.name } ?: vm.suggestFolderName(),
                    action = if (s.folderId == null) "Create stack" else "Save name",
                ) { name ->
                    if (s.folderId == null) vm.createFolder(name, s.docIds) else vm.renameFolder(s.folderId, name)
                    selected = emptySet(); sheet = null
                }
                is DocSheet.MoveTo -> MoveToSheet(
                    vm.folders,
                    onPick = { f -> vm.addToFolder(f.id, s.docIds); selected = emptySet(); sheet = null },
                    onNew = { sheet = DocSheet.NameFolder(s.docIds) },
                )
                is DocSheet.AddTo -> {
                    val folder = vm.folders.firstOrNull { it.id == s.folderId }
                    AddDocumentsSheet(vm.documents.filter { folder == null || it.docId !in folder.docIds }, vm) { ids ->
                        vm.addToFolder(s.folderId, ids); sheet = null
                    }
                }
                is DocSheet.FolderMenu -> {
                    val folder = vm.folders.firstOrNull { it.id == s.folderId }
                    if (folder != null) FolderMenu(
                        folder, s.inside,
                        onView = { sheet = null; selected = emptySet(); stackId = folder.id },
                        onChat = { sheet = null; onAsk(Scope.InFolder(folder.id)) },
                        onRename = { sheet = DocSheet.NameFolder(emptySet(), folder.id) },
                        onDelete = { sheet = null; confirmFolderDelete = folder },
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
    confirmFolderDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmFolderDelete = null }, containerColor = Card,
            title = { Text("Delete stack #${f.name}?") },
            text = { Text("Its chat is deleted. Its files stay in My Space.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.deleteFolder(f.id); confirmFolderDelete = null; stackId = null }) { Text("Delete stack", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmFolderDelete = null }) { Text("Keep", color = TextHi) } },
        )
    }
}

/** Kit search: a rounded field with the search mark, and the sort toggle on the right. */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, oldestFirst: Boolean, onSort: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.nk_search), null, Modifier.size(22.dp), tint = Muted)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search files", color = Muted, fontSize = 16.sp)
            androidx.compose.foundation.text.BasicTextField(
                value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = "Search files" }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = TextHi, fontSize = 16.sp, fontFamily = Sans),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(TextHi),
            )
        }
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onSort)
                .semantics { contentDescription = if (oldestFirst) "Sorted oldest first. Show newest first" else "Sorted newest first. Show oldest first"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_sort), null, Modifier.size(22.dp), tint = if (oldestFirst) GoldText else TextHi) }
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
 * (or its title), its type and a chevron. Tap to open its details in place: title, stack and contents, what dore
 * found (with the page), and Talk and Chat. Tap again to close. Long-press for its options.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineEntry(
    vm: AppViewModel, d: DocumentRevision, first: Boolean, last: Boolean, showDate: Boolean, expanded: Boolean,
    selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onTalk: () -> Unit, onChat: () -> Unit,
    onSource: (Int?) -> Unit, modifier: Modifier = Modifier,
) {
    val title = vm.titleOf(d.docId)
    val name = vm.nicknames[d.docId]?.let { "@$it" } ?: title
    val today = dayOf(d.importedAtMillis) == dayOf(System.currentTimeMillis())
    val date = if (today) "Today" else java.text.SimpleDateFormat("dd MMM", java.util.Locale.getDefault()).format(java.util.Date(d.importedAtMillis))
    val reduce = LocalReduceMotion.current
    Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        // The date column and the line with its dot.
        Box(Modifier.width(50.dp).fillMaxHeight()) {
            if (showDate) Text(date, Modifier.padding(top = 18.dp), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (expanded) Pill else Muted, maxLines = 1)
        }
        Box(Modifier.width(17.dp).fillMaxHeight()) {
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = if (first) 26.dp else 0.dp).width(1.dp)
                    .then(if (last) Modifier.height(26.dp) else Modifier.fillMaxHeight()).background(Line),
            )
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 23.dp).size(if (expanded) 11.dp else 5.dp).clip(CircleShape)
                    .then(if (expanded) Modifier.background(Bg).border(1.dp, Pill, CircleShape).padding(3.dp).clip(CircleShape).background(Pill) else Modifier.background(Muted)),
            )
        }
        Spacer(Modifier.width(5.dp))
        Column(
            Modifier.weight(1f).padding(bottom = if (expanded) 9.dp else 0.dp).clip(RoundedCornerShape(18.dp))
                .background(if (expanded) Card else if (selected) Tint else Color.Transparent)
                .then(if (expanded) Modifier.border(1.dp, Pill.copy(alpha = 0.32f), RoundedCornerShape(18.dp)) else Modifier)
                .animateContentSize(if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntSize>(if (expanded) 220 else 175, easing = Motion.Ui)),
        ) {
            Row(
                Modifier.fillMaxWidth().height(54.dp)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Options", onClickLabel = if (expanded) "Close details" else "Show details")
                    .padding(start = if (expanded) 13.dp else 10.dp, end = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (expanded) Pill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(formatTag(d.format), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = Muted, modifier = Modifier.padding(horizontal = 8.dp))
                if (selecting) Icon(
                    if (selected) kit(app.smartconvo.R.drawable.nk_check) else Icons.Default.RadioButtonUnchecked,
                    if (selected) "Selected" else "Not selected", Modifier.size(20.dp), tint = if (selected) Pill else Muted,
                ) else Icon(painterResource(R.drawable.nk_down), null, Modifier.size(18.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f }, tint = Muted)
            }
            vm.backgroundReading[d.docId]?.first?.let { SlimBar(it, "Reading scanned pages", Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp)) }
            if (expanded) FileDetails(vm, d, title, onTalk, onChat, onSource)
        }
    }
}

/** The opened Timeline row (Glacier "File details"). */
@Composable
private fun FileDetails(vm: AppViewModel, d: DocumentRevision, title: String, onTalk: () -> Unit, onChat: () -> Unit, onSource: (Int?) -> Unit) {
    val facts = remember(d.docId, d.revision, vm.factsVersion) { runCatching { vm.keyFacts(d) }.getOrDefault(emptyList()).take(3) }
    val tables = remember(d.docId, d.revision) { d.blocks.asSequence().mapNotNull { b -> b.locator.table?.let { t -> (b.locator.page ?: 0) to t } }.distinct().count() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line.copy(alpha = 0.5f)))
        Text(title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextHi, modifier = Modifier.padding(top = 12.dp))
        val category = vm.stacksOf(d.docId).firstOrNull()?.name
        if (category != null) FactLine("Category", category)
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
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureButton("Talk", R.drawable.nk_wave, primary = false, Modifier.weight(1f), onTalk)
            FeatureButton("Chat", R.drawable.nk_chat, primary = true, Modifier.weight(1f), onChat)
        }
    }
}

@Composable
private fun FactLine(label: String, value: String, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (last && value.any { it.isDigit() }) Ok else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).widthIn(max = 200.dp))
    }
}

@Composable
private fun Tags(tags: Pair<List<String>, List<String>>) {
    if (tags.first.isEmpty() && tags.second.isEmpty()) return
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.first.forEach { Text(it, color = GoldText, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1) }
        tags.second.take(3).forEach { Text(it, color = Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1) }
    }
}

@Composable
private fun FeatureButton(label: String, icon: Int, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(40.dp).clip(CircleShape).background(if (primary) Pill else Tint).clickable(onClick = onClick).semantics { role = Role.Button },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = if (primary) OnPill else TextHi)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (primary) OnPill else TextHi, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

/** The kit's paper miniature: an ivory page with the first word of the title and a few ruled lines. */
@Composable
private fun PaperMiniature(title: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFF4EFE6)).padding(6.dp).clearAndSetSemantics {}) {
        Text(title.substringBefore(' ').take(12), fontSize = 7.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3B3530), maxLines = 1)
        Spacer(Modifier.height(4.dp))
        repeat(5) { i -> Box(Modifier.padding(vertical = 2.dp).fillMaxWidth(if (i % 2 == 0) 0.9f else 0.65f).height(1.dp).background(Color(0xFF9C948A))) }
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

@Composable
private fun QuietNote(text: String) {
    Text(text, color = Muted, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), textAlign = TextAlign.Center)
}

/** Bright folder card: icon, name and count. Presses in slightly while held. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(f: Folder, accent: Color, modifier: Modifier, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && !LocalReduceMotion.current) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    Column(
        modifier.scale(s).clip(RoundedCornerShape(26.dp)).background(accent)
            .combinedClickable(interactionSource = press, indication = null, onClick = onClick, onLongClick = onLongClick).padding(16.dp),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(OnAccent.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(kit(app.smartconvo.R.drawable.nk_folder), null, tint = OnAccent)
        }
        Spacer(Modifier.height(26.dp))
        Text(f.name, color = OnAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(countLabel(f.docIds.size), color = OnAccent.copy(alpha = 0.65f), fontSize = 13.sp)
    }
}

@Composable
private fun FolderHeader(f: Folder, accent: Color, onBack: () -> Unit, onAsk: () -> Unit, onMenu: () -> Unit, onAdd: () -> Unit) {
    Column(Modifier.padding(top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(kit(app.smartconvo.R.drawable.nk_back), "Back to all documents", onBack)
            Spacer(Modifier.weight(1f))
            RoundIcon(kit(app.smartconvo.R.drawable.nk_plus), "Add documents to this stack", onAdd)
            Spacer(Modifier.width(8.dp))
            RoundIcon(kit(app.smartconvo.R.drawable.nk_more), "Stack options", onMenu)
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.name, style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(countLabel(f.docIds.size), color = Muted, fontSize = 14.sp)
            }
            Spacer(Modifier.width(12.dp))
            // Ask sits beside the name, in the folder's colour.
            Row(
                Modifier.height(44.dp).clip(CircleShape).background(if (f.docIds.isNotEmpty()) accent else Card2)
                    .clickable(enabled = f.docIds.isNotEmpty(), onClick = onAsk)
                    .semantics(mergeDescendants = true) { contentDescription = "Ask in this stack" }
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(kit(app.smartconvo.R.drawable.nk_chat), null, Modifier.size(17.dp), tint = OnAccent)
                Spacer(Modifier.width(8.dp))
                Text("Ask", color = OnAccent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

/** The light primary button used across the app. */
@Composable
internal fun PillButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.height(50.dp).clip(CircleShape).background(if (enabled) Pill else Card2)
            .pressable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = if (enabled) OnPill else Muted); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) OnPill else Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(
    d: DocumentRevision, nickname: String?, folderName: String?, selecting: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, onMore: () -> Unit, onAsk: () -> Unit,
    /** Share of scanned pages read so far while that work continues in the background; null when done. */
    reading: Float? = null,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(20.dp))
            .background(if (selected) Card2 else Card)
            .combinedClickable(onClick = onClick, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() })
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(formatAccent(d.format)), contentAlignment = Alignment.Center) {
            Text(formatTag(d.format), color = OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(displayTitle(d.name), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                // The nickname, as it is typed on the DoRe screen.
            }
            // Tags: the nickname to type after @, and the stacks it is in (#).
            val tags = listOfNotNull(nickname?.let { "@$it" }) + folderName?.split(", ").orEmpty().filter { it.isNotBlank() }.map { "#$it" }
            if (tags.isNotEmpty()) Text(tags.joinToString("  "), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = GoldText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The tile already shows the type, so the line under the name says only size and place,
            // plus a quiet note when some pages had no readable text (scans).
            val meta = listOfNotNull(formatTag(d.format), d.pageCount?.let { partCount(d.format, it) }, shortDate(d.importedAtMillis))
            val unread = if (reading != null) 0 else d.notes.skippedPages.size
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (unread > 0) {
                    if (meta.isNotEmpty()) Spacer(Modifier.width(8.dp))
                    Text(
                        if (unread == 1) "1 page unreadable" else "$unread pages unreadable",
                        Modifier.clip(CircleShape).background(Yellow).padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 11.sp, color = OnAccent, maxLines = 1,
                    )
                }
            }
            if (reading != null) SlimBar(reading, "Reading scanned pages", Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp))
        }
        if (selecting) Icon(
            if (selected) kit(app.smartconvo.R.drawable.nk_check) else Icons.Default.RadioButtonUnchecked,
            if (selected) "Selected" else "Not selected", Modifier.padding(end = 6.dp), tint = if (selected) Pill else Muted,
        )
        // Chat, View and Delete live in this menu (no separate Ask button on the row).
        if (!selecting) Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onMore).semantics { contentDescription = "Options for ${displayTitle(d.name)}" },
            contentAlignment = Alignment.Center,
        ) { Icon(kit(app.smartconvo.R.drawable.nk_more), null, tint = Muted) }
    }
}

@Composable
private fun SelectionBar(count: Int, inFolder: Boolean, onClear: () -> Unit, onGroup: () -> Unit, onMove: () -> Unit, onTakeOut: () -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = NAV_SPACE - 4.dp + LocalDockSpace.current).fillMaxWidth()
            .shadow(16.dp, CircleShape).clip(CircleShape).background(Card2).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClear).semantics { contentDescription = "Clear selection" }, contentAlignment = Alignment.Center) {
            Icon(kit(app.smartconvo.R.drawable.nk_close), null, tint = TextHi)
        }
        Text("$count selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
        if (inFolder) PillButton("Remove", onClick = onTakeOut, modifier = Modifier.height(44.dp))
        else {
            TextButton(onClick = onMove) { Text("Add to stack", color = TextHi) }
            PillButton("New stack", kit(app.smartconvo.R.drawable.nk_folder), Modifier.height(44.dp), onClick = onGroup)
        }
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
        SheetAction(kit(app.smartconvo.R.drawable.nk_tag), vm.nicknames[d.docId]?.let { "Nickname: @$it" } ?: "Give it a nickname", onClick = onNickname)
        SheetAction(kit(app.smartconvo.R.drawable.nk_folder), "Add to a stack", onClick = onStack)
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
            label = { Text("Nickname") }, prefix = { Text("@", color = GoldText) }, singleLine = true, isError = error != null,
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
private fun FolderMenu(f: Folder, inside: Boolean, onView: () -> Unit, onChat: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    // A stack is one family: view its documents, chat across all of them as one, or delete it.
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(f.name, countLabel(f.docIds.size))
        if (!inside) SheetAction(kit(app.smartconvo.R.drawable.nk_folder), "View", onClick = onView)
        SheetAction(kit(app.smartconvo.R.drawable.nk_chat), "Chat", onClick = onChat)
        if (inside) SheetAction(kit(app.smartconvo.R.drawable.nk_rename), "Rename", onClick = onRename)
        SheetAction(kit(app.smartconvo.R.drawable.nk_trash), "Delete", Danger, onDelete)
    }
}

@Composable
private fun NameFolderSheet(title: String, initial: String, action: String, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text(title, style = Type.title)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, label = { Text("Stack name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        )
        Spacer(Modifier.height(16.dp))
        PillButton(action, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { onSave(name) }
    }
}

@Composable
private fun MoveToSheet(folders: List<Folder>, onPick: (Folder) -> Unit, onNew: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("Add to stack")
        SheetAction(kit(app.smartconvo.R.drawable.nk_folder), "New stack", onClick = onNew)
        folders.forEach { f -> SheetAction(kit(app.smartconvo.R.drawable.nk_folder), "${f.name}  ·  ${countLabel(f.docIds.size)}") { onPick(f) } }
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
