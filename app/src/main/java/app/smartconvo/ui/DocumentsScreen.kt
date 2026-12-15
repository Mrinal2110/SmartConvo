package app.smartconvo.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Groups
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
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
 * Documents tab: a counts card, search, a segmented filter, a colourful folder grid and the recent
 * documents. Long-press a document to select several and group them; tap a folder to open it;
 * swipe a document left to remove it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(vm: AppViewModel, onAsk: (Scope) -> Unit, onRead: (String) -> Unit = {}) {
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmFolderDelete by remember { mutableStateOf<Folder?>(null) }
    // Folders and loose documents are kept apart: one tab each.
    var filter by rememberSaveable { mutableIntStateOf(if (vm.folders.isEmpty()) 0 else 1) }
    val reduce = LocalReduceMotion.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.import(uris) }
    val openFolder = openFolderId?.let { id -> vm.folders.firstOrNull { it.id == id } }
    if (openFolderId != null && openFolder == null) openFolderId = null
    BackHandler(enabled = selected.isNotEmpty() || openFolder != null) {
        if (selected.isNotEmpty()) selected = emptySet() else openFolderId = null
    }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    // Chat follows where you are: inside a stack it asks only that stack; in the Library, every document.
    // Opening or closing a stack points the chat at it. Coming back to My Space (the bottom bar) changes
    // nothing: the place chosen on the dore screen, by @, # or the header, stays.
    var pointedAt by rememberSaveable { mutableStateOf(openFolderId) }
    LaunchedEffect(openFolder?.id) {
        val id = openFolder?.id
        if (id != pointedAt) { pointedAt = id; vm.chooseScope(id?.let { Scope.InFolder(it) } ?: Scope.Loose) }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = openFolder?.id,
            transitionSpec = {
                // Opening a folder slides in from the right; going back slides the other way.
                val dir = if (targetState != null) 1 else -1
                if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                else (slideInHorizontally(tween(420, easing = Smooth)) { dir * it / 5 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(420, easing = Smooth)) { -dir * it / 5 } + fadeOut(tween(180)))
            },
            label = "folder",
        ) { folderId ->
            val folder = vm.folders.firstOrNull { it.id == folderId }
            // The Documents tab lists every document; a stack lists its own (a document can be in several stacks).
            val docs = (if (folder == null) vm.documents else vm.documents.filter { it.docId in folder.docIds })
                .sortedByDescending { it.importedAtMillis }
            val folders = vm.folders
            val showFolders = folder == null && filter == 1
            val showDocs = folder != null || filter == 0
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = NAV_SPACE + 40.dp)) {
                if (folder == null) {
                    item {
                        ScreenHeader("My Space", Modifier.riseIn(0)) {
                            app.smartconvo.communities.CommunitiesEntry.AccountButton()
                            RoundIcon(Icons.Default.Add, "Add documents", LocalShell.current.onAdd)
                            RoundIcon(Icons.Default.ChatBubbleOutline, "Ask", LocalShell.current.onChat)
                        }
                    }
                    item { WorkCard(vm, Modifier.padding(top = 4.dp)) }
                    if (vm.imports.any { it.ok == false }) item { ImportList(vm) }
                    if (vm.documents.isNotEmpty()) {
                        item { Segmented(FILTERS, filter, { filter = it }, Modifier.padding(top = 16.dp).riseIn(2)) }
                    }
                    if (showFolders && vm.documents.isNotEmpty()) item {
                        // Stacks are made here: pick the documents that belong together, then name the stack.
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp)) { PillButton("New stack", Icons.Default.CreateNewFolder) { sheet = DocSheet.NewFolder } }
                    }
                    if (showFolders && folders.isNotEmpty()) {
                        item { Spacer(Modifier.height(10.dp)) }
                        itemsIndexed(folders.chunked(2), key = { _, row -> "f" + row.first().id }) { r, row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).riseIn(4 + r), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEachIndexed { i, f ->
                                    val accent = Accents[vm.folders.indexOf(f).coerceAtLeast(0) % Accents.size]
                                    FolderCard(f, accent, Modifier.weight(1f), onLongClick = { sheet = DocSheet.FolderMenu(f.id, inside = false) }) { selected = emptySet(); openFolderId = f.id }
                                    if (row.size == 1 && i == 0) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (showDocs && docs.isNotEmpty()) item { Spacer(Modifier.height(10.dp)) }
                    if (vm.documents.isEmpty()) item { EmptyLibrary { picker.launch(MIMES) } }
                } else {
                    item {
                        FolderHeader(
                            folder, Accents[vm.folders.indexOf(folder).coerceAtLeast(0) % Accents.size],
                            onBack = { openFolderId = null }, onAsk = { onAsk(Scope.InFolder(folder.id)) },
                            onMenu = { sheet = DocSheet.FolderMenu(folder.id, inside = true) }, onAdd = { sheet = DocSheet.AddTo(folder.id) },
                        )
                    }
                    if (docs.isEmpty()) item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("This stack is empty", color = Muted)
                            Spacer(Modifier.height(14.dp))
                            PillButton("Add documents", Icons.Default.Add) { sheet = DocSheet.AddTo(folder.id) }
                        }
                    }
                }
                if (showDocs) itemsIndexed(docs, key = { _, d -> d.docId }) { i, d ->
                    SwipeToAct(
                        label = if (folder == null) "Delete" else "Remove",
                        onSwipe = { if (folder == null) confirmDelete = d else vm.removeFromFolder(folder.id, listOf(d.docId)) },
                        modifier = Modifier.riseIn(5 + i),
                    ) {
                        DocumentRow(
                            d, nickname = vm.nicknames[d.docId], folderName = if (folder == null) vm.stacksOf(d.docId).joinToString(", ") { it.name }.ifEmpty { null } else null,
                            selecting = selected.isNotEmpty(), selected = d.docId in selected,
                            onClick = { if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                            onLongClick = { toggle(d.docId) },
                            onMore = { sheet = DocSheet.Actions(d) },
                            onAsk = { onAsk(Scope.OneDocument(d.docId)) },
                            reading = vm.backgroundReading[d.docId]?.first,
                        )
                    }
                }
            }
        }
        // Selection bar: slides up above the navigation while documents are selected.
        AnimatedVisibility(
            visible = selected.isNotEmpty(), modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        ) {
            SelectionBar(
                count = selected.size, inFolder = openFolder != null,
                onClear = { selected = emptySet() },
                onGroup = { sheet = DocSheet.NameFolder(selected) },
                onMove = { sheet = DocSheet.MoveTo(selected) },
                onTakeOut = { openFolder?.let { vm.removeFromFolder(it.id, selected) }; selected = emptySet() },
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
                )
                is DocSheet.Nickname -> NicknameSheet(displayTitle(s.doc.name), vm.nicknames[s.doc.docId].orEmpty()) { vm.setNickname(s.doc.docId, it).also { e -> if (e == null) sheet = null } }
                DocSheet.NewFolder -> AddDocumentsSheet(vm.documents, vm, title = "New stack: pick documents", action = "Next") { ids -> sheet = if (ids.isEmpty()) null else DocSheet.NameFolder(ids) }
                is DocSheet.NameFolder -> NameFolderSheet(
                    title = if (s.folderId == null) "New stack" else "Rename stack",
                    initial = s.folderId?.let { id -> vm.folders.firstOrNull { it.id == id }?.name } ?: vm.suggestFolderName(),
                    action = if (s.folderId == null) "Create stack" else "Save name",
                ) { name ->
                    if (s.folderId == null) { vm.createFolder(name, s.docIds); filter = 1 } else vm.renameFolder(s.folderId, name)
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
                        onView = { sheet = null; selected = emptySet(); openFolderId = folder.id },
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
            title = { Text("Delete ${displayTitle(d.name)}?") },
            text = { Text("It is removed from DoRe with its chat. Your original file is not affected.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.delete(d.docId); confirmDelete = null }) { Text("Delete", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep", color = TextHi) } },
        )
    }
    confirmFolderDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmFolderDelete = null }, containerColor = Card,
            title = { Text("Delete stack ${f.name}?") },
            text = { Text("Its chat is deleted. Its documents stay in your library.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.deleteFolder(f.id); confirmFolderDelete = null; openFolderId = null }) { Text("Delete stack", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmFolderDelete = null }) { Text("Keep", color = TextHi) } },
        )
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
            Icon(Icons.Default.Folder, null, tint = OnAccent)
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
            RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back to all documents", onBack)
            Spacer(Modifier.weight(1f))
            RoundIcon(Icons.Default.Add, "Add documents to this stack", onAdd)
            Spacer(Modifier.width(8.dp))
            RoundIcon(Icons.Default.MoreHoriz, "Stack options", onMenu)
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
                Icon(Icons.Default.ChatBubble, null, Modifier.size(17.dp), tint = OnAccent)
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
                if (nickname != null) Text("  @$nickname", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = GoldText, maxLines = 1)
            }
            // The tile already shows the type, so the line under the name says only size and place,
            // plus a quiet note when some pages had no readable text (scans).
            val meta = listOfNotNull(d.pageCount?.let { partCount(d.format, it) }, folderName)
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
            if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            if (selected) "Selected" else "Not selected", Modifier.padding(end = 6.dp), tint = if (selected) Pill else Muted,
        )
        // Chat, View and Delete live in this menu (no separate Ask button on the row).
        if (!selecting) Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onMore).semantics { contentDescription = "Options for ${displayTitle(d.name)}" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.MoreHoriz, null, tint = Muted) }
    }
}

/** Swipe a row left past a third of its width to act; it springs back either way. Light: no extra library. */
@Composable
private fun SwipeToAct(label: String, onSwipe: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }
    Box(modifier.fillMaxWidth()) {
        if (offset.value < 0f) {
            Box(
                Modifier.matchParentSize().padding(vertical = 4.dp).clip(RoundedCornerShape(20.dp)).background(Danger.copy(alpha = 0.18f)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(Modifier.padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (label == "Delete") Icons.Default.Delete else Icons.Default.FolderOff, null, tint = Danger)
                    Text(" $label", color = Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Box(
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    width = size.width
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val acted = offset.value < -width / 3f
                            scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.7f)) }
                            if (acted) onSwipe()
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { _, drag -> scope.launch { offset.snapTo((offset.value + drag).coerceIn(-width * 0.6f, 0f)) } }
                },
        ) { content() }
    }
}

@Composable
private fun SelectionBar(count: Int, inFolder: Boolean, onClear: () -> Unit, onGroup: () -> Unit, onMove: () -> Unit, onTakeOut: () -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = NAV_SPACE - 4.dp).fillMaxWidth()
            .shadow(16.dp, CircleShape).clip(CircleShape).background(Card2).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClear).semantics { contentDescription = "Clear selection" }, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, null, tint = TextHi)
        }
        Text("$count selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
        if (inFolder) PillButton("Remove", onClick = onTakeOut, modifier = Modifier.height(44.dp))
        else {
            TextButton(onClick = onMove) { Text("Add to stack", color = TextHi) }
            PillButton("New stack", Icons.Default.CreateNewFolder, Modifier.height(44.dp), onClick = onGroup)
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
private fun DocumentActions(vm: AppViewModel, d: DocumentRevision, onRead: () -> Unit, onAsk: () -> Unit, onRemove: () -> Unit, onNickname: () -> Unit) {
    // Three things to do with a document: read it, chat with it, delete it. Stacks handle organizing.
    val stacks = vm.stacksOf(d.docId)
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(displayTitle(d.name), listOfNotNull(d.pageCount?.let { partCount(d.format, it) }, stacks.takeIf { it.isNotEmpty() }?.let { st -> "in " + st.joinToString(", ") { it.name } }).joinToString(" · "))
        SheetAction(Icons.Default.Description, "View", onClick = onRead)
        SheetAction(Icons.Default.ChatBubble, "Chat", onClick = onAsk)
        SheetAction(Icons.Default.AlternateEmail, vm.nicknames[d.docId]?.let { "Nickname: @$it" } ?: "Give it a nickname", onClick = onNickname)
        SheetAction(Icons.Default.Delete, "Delete", Danger, onRemove)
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
        if (!inside) SheetAction(Icons.Default.Folder, "View", onClick = onView)
        SheetAction(Icons.Default.ChatBubble, "Chat", onClick = onChat)
        if (inside) SheetAction(Icons.Default.Edit, "Rename", onClick = onRename)
        SheetAction(Icons.Default.Delete, "Delete", Danger, onDelete)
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
        SheetAction(Icons.Default.CreateNewFolder, "New stack", onClick = onNew)
        folders.forEach { f -> SheetAction(Icons.Default.Folder, "${f.name}  ·  ${countLabel(f.docIds.size)}") { onPick(f) } }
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
                Icon(if (on) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null, tint = if (on) Pill else Muted)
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
        PillButton("Import files", Icons.Default.UploadFile, onClick = onImport)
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
