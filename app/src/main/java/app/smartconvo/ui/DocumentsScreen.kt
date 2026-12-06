package app.smartconvo.ui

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
    data class NameFolder(val docIds: Set<String>, val folderId: String? = null) : DocSheet
    data class MoveTo(val docIds: Set<String>) : DocSheet
    data class AddTo(val folderId: String) : DocSheet
    data class FolderMenu(val folderId: String) : DocSheet
}

private val FILTERS = listOf("All", "Folders", "Documents")

/**
 * Documents tab: a counts card, search, a segmented filter, a colourful folder grid and the recent
 * documents. Long-press a document to select several and group them; tap a folder to open it;
 * swipe a document left to remove it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(vm: AppViewModel, onAsk: (Scope) -> Unit) {
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmFolderDelete by remember { mutableStateOf<Folder?>(null) }
    var replaceTarget by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val reduce = LocalReduceMotion.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.import(uris) }
    val replacer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replaceTarget
        if (uri != null && target != null) vm.import(listOf(uri), replaceDocId = target)
        replaceTarget = null
    }
    val openFolder = openFolderId?.let { id -> vm.folders.firstOrNull { it.id == id } }
    if (openFolderId != null && openFolder == null) openFolderId = null
    BackHandler(enabled = selected.isNotEmpty() || openFolder != null) {
        if (selected.isNotEmpty()) selected = emptySet() else openFolderId = null
    }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }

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
            val q = query.trim()
            fun matches(name: String) = q.isEmpty() || name.contains(q, ignoreCase = true)
            val docs = (if (folder == null) vm.documents else vm.documents.filter { it.docId in folder.docIds })
                .sortedByDescending { it.importedAtMillis }
                .filter { folder != null || matches(displayTitle(it.name)) }
            val folders = vm.folders.filter { matches(it.name) }
            val showFolders = folder == null && filter != 2
            val showDocs = folder != null || filter != 1
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = NAV_SPACE + 40.dp)) {
                if (folder == null) {
                    item {
                        ScreenHeader("Library", Modifier.riseIn(0)) {
                            if (vm.documents.isNotEmpty()) RoundIcon(Icons.Default.Search, "Search") { searching = true }
                            RoundIcon(Icons.Default.SwapHoriz, "Switch mode", vm::switchMode)
                        }
                    }
                    item { CountsCard(vm, Modifier.padding(top = 16.dp).riseIn(1)) }
                    if (vm.imports.any { it.ok != true }) item { ImportList(vm) }
                    if (vm.documents.isNotEmpty()) {
                        item {
                            // Search stays a header icon until tapped; then the bar slides open, focused.
                            AnimatedVisibility(
                                visible = searching,
                                enter = if (reduce) fadeIn(snap()) else expandVertically(tween(320, easing = Smooth)) + fadeIn(tween(220)),
                                exit = if (reduce) fadeOut(snap()) else shrinkVertically(tween(260, easing = Smooth)) + fadeOut(tween(160)),
                            ) {
                                SearchField(query, { query = it }, onClose = { query = ""; searching = false }, Modifier.padding(top = 16.dp))
                            }
                        }
                        item { Segmented(FILTERS, filter, { filter = it }, Modifier.padding(top = 16.dp).riseIn(2)) }
                    }
                    if (showFolders && folders.isNotEmpty()) {
                        item { SectionTitle("Folders") }
                        itemsIndexed(folders.chunked(2), key = { _, row -> "f" + row.first().id }) { r, row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).riseIn(4 + r), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEachIndexed { i, f ->
                                    val accent = Accents[vm.folders.indexOf(f).coerceAtLeast(0) % Accents.size]
                                    FolderCard(f, accent, Modifier.weight(1f)) { selected = emptySet(); openFolderId = f.id }
                                    if (row.size == 1 && i == 0) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (showDocs && vm.documents.isNotEmpty()) item { SectionTitle("Recent") }
                    if (vm.documents.isEmpty()) item { EmptyLibrary { picker.launch(MIMES) } }
                    else if (q.isNotEmpty() && docs.isEmpty() && (folders.isEmpty() || !showFolders)) {
                        item { Text("Nothing matches “$q”.", color = Muted, modifier = Modifier.padding(vertical = 24.dp)) }
                    }
                } else {
                    item {
                        FolderHeader(
                            folder, Accents[vm.folders.indexOf(folder).coerceAtLeast(0) % Accents.size],
                            onBack = { openFolderId = null }, onAsk = { onAsk(Scope.InFolder(folder.id)) },
                            onMenu = { sheet = DocSheet.FolderMenu(folder.id) },
                        )
                    }
                    if (docs.isEmpty()) item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("This folder is empty", color = Muted)
                            Spacer(Modifier.height(14.dp))
                            PillButton("Add documents", Icons.Default.Add) { sheet = DocSheet.AddTo(folder.id) }
                        }
                    }
                }
                if (showDocs) itemsIndexed(docs, key = { _, d -> d.docId }) { i, d ->
                    SwipeToAct(
                        label = if (folder == null) "Remove" else "Take out",
                        onSwipe = { if (folder == null) confirmDelete = d else vm.removeFromFolder(folder.id, listOf(d.docId)) },
                        modifier = Modifier.riseIn(5 + i),
                    ) {
                        DocumentRow(
                            d, folderName = if (folder == null) vm.folderOf(d.docId)?.name else null,
                            selecting = selected.isNotEmpty(), selected = d.docId in selected,
                            onClick = { if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                            onLongClick = { toggle(d.docId) },
                            onMore = { sheet = DocSheet.Actions(d) },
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
            containerColor = Card, shape = SHEET_SHAPE,
        ) {
            when (s) {
                is DocSheet.Actions -> DocumentActions(
                    vm, s.doc,
                    onAsk = { sheet = null; onAsk(Scope.OneDocument(s.doc.docId)) },
                    onMove = { sheet = DocSheet.MoveTo(setOf(s.doc.docId)) },
                    onTakeOut = { f -> vm.removeFromFolder(f.id, listOf(s.doc.docId)); sheet = null },
                    onReplace = { sheet = null; replaceTarget = s.doc.docId; replacer.launch(MIMES) },
                    onSelect = { sheet = null; selected = setOf(s.doc.docId) },
                    onRemove = { sheet = null; confirmDelete = s.doc },
                )
                is DocSheet.NameFolder -> NameFolderSheet(
                    title = if (s.folderId == null) "New folder" else "Rename folder",
                    initial = s.folderId?.let { id -> vm.folders.firstOrNull { it.id == id }?.name } ?: vm.suggestFolderName(),
                    action = if (s.folderId == null) "Create folder" else "Save name",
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
                        folder,
                        onAdd = { sheet = DocSheet.AddTo(folder.id) },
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
            title = { Text("Remove ${displayTitle(d.name)}?") },
            text = { Text("Your original file is not affected.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.delete(d.docId); confirmDelete = null }) { Text("Remove", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep", color = TextHi) } },
        )
    }
    confirmFolderDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmFolderDelete = null }, containerColor = Card,
            title = { Text("Delete folder ${f.name}?") },
            text = { Text("Its documents stay in your library.", color = Muted) },
            confirmButton = { TextButton(onClick = { vm.deleteFolder(f.id); confirmFolderDelete = null; openFolderId = null }) { Text("Delete folder", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmFolderDelete = null }) { Text("Keep", color = TextHi) } },
        )
    }
}

// ---------------------------------------------------------------------------------------------- pieces

private fun accentOf(f: DocFormat) = when (f) { DocFormat.PDF -> Pink; DocFormat.DOCX -> Blue; DocFormat.TXT -> Green }
private fun tagOf(f: DocFormat) = when (f) { DocFormat.PDF -> "PDF"; DocFormat.DOCX -> "DOC"; DocFormat.TXT -> "TXT" }

/** Document and folder counts, with a bar split by file type that grows in on first show. */
@Composable
private fun CountsCard(vm: AppViewModel, modifier: Modifier) {
    val n = vm.documents.size
    val byFormat = DocFormat.entries.map { f -> f to vm.documents.count { it.format == f } }.filter { it.second > 0 }
    val reduce = LocalReduceMotion.current
    val grow = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) grow.animateTo(1f, tween(800, delayMillis = 200, easing = Smooth)) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(18.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$n", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(if (n == 1) " document" else " documents", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 5.dp))
            Spacer(Modifier.weight(1f))
            val m = vm.folders.size
            Text(if (m == 1) "1 folder" else "$m folders", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 5.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Card2)
                .graphicsLayer { scaleX = grow.value; transformOrigin = TransformOrigin(0f, 0.5f) },
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            byFormat.forEach { (f, c) -> Box(Modifier.weight(c.toFloat()).fillMaxSize().clip(CircleShape).background(accentOf(f))) }
            val free = (Quota.MAX_DOCUMENTS - n).coerceAtLeast(0)
            if (free > 0) Spacer(Modifier.weight(free.toFloat()))
        }
        if (byFormat.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                byFormat.forEach { (f, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(accentOf(f)))
                        Text("  ${tagOf(f)} $c", fontSize = 12.sp, color = Muted)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("${Quota.MAX_DOCUMENTS} max", fontSize = 12.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(Card).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = Muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search", color = Muted, fontSize = 15.sp)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = TextHi, fontSize = 15.sp), cursorBrush = SolidColor(TextHi),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search documents" },
            )
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClose).semantics { contentDescription = "Close search" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Close, null, Modifier.size(18.dp), tint = Muted) }
    }
}

/** Pill segmented control; the light indicator glides to the chosen segment on a spring. */
@Composable
private fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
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
        vm.imports.reversed().filter { it.ok != true }.take(4).forEach { s ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.ok == false) Danger else Muted))
                Spacer(Modifier.width(8.dp))
                Text("${s.name}: ${s.state}", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            s.detail?.let { Text(it, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 16.dp)) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
}

/** Bright folder card: icon, name and count. Presses in slightly while held. */
@Composable
private fun FolderCard(f: Folder, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && !LocalReduceMotion.current) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    Column(
        modifier.scale(s).clip(RoundedCornerShape(26.dp)).background(accent)
            .clickable(interactionSource = press, indication = null, onClick = onClick).padding(16.dp),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(OnPill.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Folder, null, tint = OnPill)
        }
        Spacer(Modifier.height(26.dp))
        Text(f.name, color = OnPill, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(countLabel(f.docIds.size), color = OnPill.copy(alpha = 0.65f), fontSize = 13.sp)
    }
}

@Composable
private fun FolderHeader(f: Folder, accent: Color, onBack: () -> Unit, onAsk: () -> Unit, onMenu: () -> Unit) {
    Column(Modifier.padding(top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back to all documents", onBack)
            Spacer(Modifier.weight(1f))
            RoundIcon(Icons.Default.MoreHoriz, "Folder options", onMenu)
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Folder, null, tint = OnPill)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(countLabel(f.docIds.size), color = Muted, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        PillButton("Ask in this folder", Icons.Default.ChatBubble, Modifier.fillMaxWidth(), enabled = f.docIds.isNotEmpty(), onClick = onAsk)
    }
}

/** The light primary button used across the app. */
@Composable
internal fun PillButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.height(50.dp).clip(CircleShape).background(if (enabled) Pill else Card2)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = if (enabled) OnPill else Muted); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) OnPill else Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(
    d: DocumentRevision, folderName: String?, selecting: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, onMore: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(20.dp))
            .background(if (selected) Card2 else Card)
            .combinedClickable(onClick = onClick, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() })
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(accentOf(d.format)), contentAlignment = Alignment.Center) {
            Text(tagOf(d.format), color = OnPill, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(displayTitle(d.name), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(tagOf(d.format), d.pageCount?.let { if (it == 1) "1 page" else "$it pages" }, folderName)
            Text(meta.joinToString(" · "), fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selecting) Icon(
            if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            if (selected) "Selected" else "Not selected", Modifier.padding(end = 6.dp), tint = if (selected) Pill else Muted,
        )
        else Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onMore).semantics { contentDescription = "More" },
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
                    Icon(if (label == "Remove") Icons.Default.Delete else Icons.Default.FolderOff, null, tint = Danger)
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
        if (inFolder) PillButton("Take out", onClick = onTakeOut, modifier = Modifier.height(44.dp))
        else {
            TextButton(onClick = onMove) { Text("Move", color = TextHi) }
            PillButton("Group", Icons.Default.CreateNewFolder, Modifier.height(44.dp), onClick = onGroup)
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
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        subtitle?.let { Text(it, fontSize = 13.sp, color = Muted) }
    }
}

@Composable
private fun DocumentActions(
    vm: AppViewModel, d: DocumentRevision, onAsk: () -> Unit, onMove: () -> Unit, onTakeOut: (Folder) -> Unit,
    onReplace: () -> Unit, onSelect: () -> Unit, onRemove: () -> Unit,
) {
    val folder = vm.folderOf(d.docId)
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(displayTitle(d.name), listOfNotNull(d.name, folder?.let { "in ${it.name}" }).joinToString(" · "))
        SheetAction(Icons.Default.ChatBubble, "Ask about this document", onClick = onAsk)
        SheetAction(Icons.Default.Folder, if (folder == null) "Add to a folder" else "Move to another folder", onClick = onMove)
        if (folder != null) SheetAction(Icons.Default.FolderOff, "Take out of ${folder.name}") { onTakeOut(folder) }
        SheetAction(Icons.Default.CheckCircle, "Select more", onClick = onSelect)
        SheetAction(Icons.Default.Refresh, "Replace with a newer file", onClick = onReplace)
        SheetAction(Icons.Default.Delete, "Remove from SmartConvo", Danger, onRemove)
    }
}

@Composable
private fun FolderMenu(f: Folder, onAdd: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle(f.name)
        SheetAction(Icons.Default.Add, "Add documents", onClick = onAdd)
        SheetAction(Icons.Default.Edit, "Rename", onClick = onRename)
        SheetAction(Icons.Default.Delete, "Delete folder", Danger, onDelete)
    }
}

@Composable
private fun NameFolderSheet(title: String, initial: String, action: String, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, label = { Text("Folder name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        )
        Spacer(Modifier.height(16.dp))
        PillButton(action, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { onSave(name) }
    }
}

@Composable
private fun MoveToSheet(folders: List<Folder>, onPick: (Folder) -> Unit, onNew: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("Add to folder")
        SheetAction(Icons.Default.CreateNewFolder, "New folder", onClick = onNew)
        folders.forEach { f -> SheetAction(Icons.Default.Folder, "${f.name}  ·  ${countLabel(f.docIds.size)}") { onPick(f) } }
    }
}

@Composable
private fun AddDocumentsSheet(candidates: List<DocumentRevision>, vm: AppViewModel, onAdd: (Set<String>) -> Unit) {
    var picked by remember { mutableStateOf(setOf<String>()) }
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        SheetTitle("Add documents")
        if (candidates.isEmpty()) Text("Every document is already in this folder.", color = Muted, modifier = Modifier.padding(12.dp))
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
                    vm.folderOf(d.docId)?.let { Text("Moves from ${it.name}", fontSize = 12.sp, color = Muted) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PillButton(if (picked.isEmpty()) "Add" else "Add ${countLabel(picked.size)}", modifier = Modifier.fillMaxWidth(), enabled = picked.isNotEmpty()) { onAdd(picked) }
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
        Text("No documents yet", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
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
        title = { Text("Paste text", fontWeight = FontWeight.Bold) },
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
