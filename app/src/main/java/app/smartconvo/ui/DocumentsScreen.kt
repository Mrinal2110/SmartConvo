package app.smartconvo.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.library.Folder
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Quota
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val MIMES = arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain")

/** Sheets the Documents tab can slide up. */
private sealed interface DocSheet {
    data class Actions(val doc: DocumentRevision) : DocSheet
    data class NameFolder(val docIds: Set<String>, val folderId: String? = null) : DocSheet
    data class MoveTo(val docIds: Set<String>) : DocSheet
    data class AddTo(val folderId: String) : DocSheet
    data class FolderMenu(val folderId: String) : DocSheet
}

/**
 * Documents tab, gallery style: folder cards above the document list. Long-press a document to select
 * several and group them; tap a folder to open it; swipe a document left to remove it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(vm: AppViewModel, onAsk: (Scope) -> Unit) {
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sheet by remember { mutableStateOf<DocSheet?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var confirmFolderDelete by remember { mutableStateOf<Folder?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var replaceTarget by remember { mutableStateOf<String?>(null) }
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
        AnimatedContent(targetState = openFolder?.id, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "folder") { folderId ->
            val folder = vm.folders.firstOrNull { it.id == folderId }
            val docs = if (folder == null) vm.documents else vm.documents.filter { it.docId in folder.docIds }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp)) {
                if (folder == null) {
                    item { LibraryHeader(vm, onImport = { picker.launch(MIMES) }, onPaste = { pasting = true }) }
                    if (vm.imports.isNotEmpty()) item { ImportList(vm) }
                    item { SectionTitle("Folders", if (vm.folders.isEmpty()) null else vm.folders.size.toString()) }
                    if (vm.folders.isEmpty()) item { FolderHint(hasDocs = vm.documents.size >= 2) }
                    else items(vm.folders.chunked(2), key = { row -> row.first().id }) { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { f -> FolderCard(f, Modifier.weight(1f)) { selected = emptySet(); openFolderId = f.id } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    item { SectionTitle("All documents", vm.documents.size.toString()) }
                    if (vm.documents.isEmpty()) item { EmptyLibrary() }
                } else {
                    item {
                        FolderHeader(
                            folder, onBack = { openFolderId = null }, onAsk = { onAsk(Scope.InFolder(folder.id)) },
                            onMenu = { sheet = DocSheet.FolderMenu(folder.id) },
                        )
                    }
                    if (docs.isEmpty()) item {
                        EmptyState(Icons.Default.Folder, "This folder is empty", "Add documents to it, then ask questions across all of them.") {
                            FilledTonalButton(onClick = { sheet = DocSheet.AddTo(folder.id) }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add documents") }
                        }
                    }
                }
                items(docs, key = { it.docId }) { d ->
                    SwipeToAct(
                        label = if (folder == null) "Remove" else "Take out",
                        onSwipe = { if (folder == null) confirmDelete = d else vm.removeFromFolder(folder.id, listOf(d.docId)) },
                    ) {
                        DocumentRow(
                            d, folderName = if (folder == null) vm.folderOf(d.docId)?.name else null,
                            selecting = selected.isNotEmpty(), selected = d.docId in selected,
                            onClick = { if (selected.isNotEmpty()) toggle(d.docId) else sheet = DocSheet.Actions(d) },
                            onLongClick = { toggle(d.docId) },
                        )
                    }
                }
            }
        }
        // Selection bar: slides up from the bottom while documents are selected.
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
        ModalBottomSheet(onDismissRequest = { sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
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
                    detail = if (s.folderId == null) "${countLabel(s.docIds.size)} will go in this folder." else null,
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
    if (pasting) PasteTextDialog(onDismiss = { pasting = false }) { name, text -> vm.importText(name, text); pasting = false }
    confirmDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove ${displayTitle(d.name)}?") },
            text = { Text("Its text and search entries are removed from SmartConvo. Your original file stays where it is.") },
            confirmButton = { TextButton(onClick = { vm.delete(d.docId); confirmDelete = null }) { Text("Remove", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep") } },
        )
    }
    confirmFolderDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmFolderDelete = null },
            title = { Text("Delete folder ${f.name}?") },
            text = { Text("Only the folder goes. Its ${countLabel(f.docIds.size)} stay in your library.") },
            confirmButton = { TextButton(onClick = { vm.deleteFolder(f.id); confirmFolderDelete = null; openFolderId = null }) { Text("Delete folder", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmFolderDelete = null }) { Text("Keep") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------- pieces

@Composable
private fun LibraryHeader(vm: AppViewModel, onImport: () -> Unit, onPaste: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${vm.documents.size} of ${Quota.MAX_DOCUMENTS} documents", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("${Library.fmtBytes(vm.textBytes)} of 10 MB", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (vm.textBytes.toFloat() / Quota.MAX_TEXT_BYTES).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            vm.searchStatus?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onImport, modifier = Modifier.weight(1f)) { Icon(Icons.Default.UploadFile, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Import files") }
                FilledTonalButton(onClick = onPaste) { Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Paste text") }
            }
            Text("PDF, DOCX or TXT. Removing a document here never deletes your original file.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ImportList(vm: AppViewModel) {
    Column(Modifier.padding(top = 12.dp)) {
        vm.imports.reversed().take(4).forEach { s ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(when (s.ok) { true -> Color(0xFF2E7D32); false -> Danger; null -> Muted }))
                Spacer(Modifier.width(8.dp))
                Text("${s.name}: ${s.state}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            s.detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(start = 16.dp)) }
        }
    }
}

@Composable
private fun SectionTitle(text: String, count: String?) {
    Row(Modifier.padding(top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        count?.let { Text("  $it", style = MaterialTheme.typography.titleMedium, color = Muted) }
    }
}

@Composable
private fun FolderHint(hasDocs: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.large, color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CreateNewFolder, null, tint = Indigo)
            Spacer(Modifier.width(12.dp))
            Text(
                if (hasDocs) "Long-press a document, pick a few more, then tap Group to make a folder."
                else "Folders keep related documents together. Import a few documents to start.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }
    }
}

@Composable
private fun FolderCard(f: Folder, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 1.dp, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Folder, null, tint = Indigo)
            }
            Spacer(Modifier.height(14.dp))
            Text(f.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(countLabel(f.docIds.size), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
private fun FolderHeader(f: Folder, onBack: () -> Unit, onAsk: () -> Unit, onMenu: () -> Unit) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to all documents") }
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(countLabel(f.docIds.size), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "Folder options") }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onAsk, enabled = f.docIds.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Forum, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Ask in this folder")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(
    d: DocumentRevision, folderName: String?, selecting: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() }),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selecting) Icon(if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, if (selected) "Selected" else "Not selected", tint = if (selected) Indigo else Muted)
            else Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(if (d.format == DocFormat.PDF) Icons.Default.PictureAsPdf else Icons.Default.Description, null, Modifier.size(20.dp), tint = Indigo)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(displayTitle(d.name), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(d.format.name, d.pageCount?.let { "$it pages" }, Library.fmtBytes(d.textBytes)).joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = Muted)
                if (d.notes.warnings.isNotEmpty()) Text(d.notes.warnings.first(), style = MaterialTheme.typography.labelSmall, color = Color(0xFFB26A00), maxLines = 2)
            }
            folderName?.let {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, null, Modifier.size(12.dp), tint = Indigo)
                        Text(" $it", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(72.dp))
                    }
                }
            }
        }
    }
}

/** Swipe a row left past a third of its width to act; it springs back either way. Light: no extra library. */
@Composable
private fun SwipeToAct(label: String, onSwipe: () -> Unit, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableStateOf(1) }
    Box(Modifier.fillMaxWidth()) {
        if (offset.value < 0f) {
            Box(
                Modifier.matchParentSize().padding(vertical = 4.dp).clip(MaterialTheme.shapes.medium).background(Color(0xFFFDECEC)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(Modifier.padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (label == "Remove") Icons.Default.Delete else Icons.Default.FolderOff, null, tint = Danger)
                    Text(" $label", color = Danger, style = MaterialTheme.typography.labelLarge)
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
                            scope.launch { offset.animateTo(0f) }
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
    Surface(
        shape = RoundedCornerShape(28.dp), color = Ink, shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClear) { Icon(Icons.Default.Close, "Clear selection", tint = Color.White) }
            Text("$count selected", color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (inFolder) TextButton(onClick = onTakeOut) { Text("Take out", color = Color.White) }
            else {
                TextButton(onClick = onMove) { Text("Move", color = Color.White) }
                Button(onClick = onGroup) { Icon(Icons.Default.CreateNewFolder, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Group") }
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, text: String, color: Color = Ink, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (color == Ink) Muted else color)
        Spacer(Modifier.width(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun DocumentActions(
    vm: AppViewModel, d: DocumentRevision, onAsk: () -> Unit, onMove: () -> Unit, onTakeOut: (Folder) -> Unit,
    onReplace: () -> Unit, onSelect: () -> Unit, onRemove: () -> Unit,
) {
    val folder = vm.folderOf(d.docId)
    Column(Modifier.padding(bottom = 24.dp)) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
            Text(displayTitle(d.name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(d.name, folder?.let { "in ${it.name}" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Spacer(Modifier.height(8.dp))
        SheetAction(Icons.Default.Forum, "Ask about this document", onClick = onAsk)
        SheetAction(Icons.Default.Folder, if (folder == null) "Add to a folder" else "Move to another folder", onClick = onMove)
        if (folder != null) SheetAction(Icons.Default.FolderOff, "Take out of ${folder.name}") { onTakeOut(folder) }
        SheetAction(Icons.Default.CheckCircle, "Select more", onClick = onSelect)
        SheetAction(Icons.Default.Refresh, "Replace with a newer file", onClick = onReplace)
        SheetAction(Icons.Default.Delete, "Remove from SmartConvo", Danger, onRemove)
    }
}

@Composable
private fun FolderMenu(f: Folder, onAdd: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Text(f.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Spacer(Modifier.height(8.dp))
        SheetAction(Icons.Default.Add, "Add documents", onClick = onAdd)
        SheetAction(Icons.Default.Edit, "Rename", onClick = onRename)
        SheetAction(Icons.Default.Delete, "Delete folder (keeps documents)", Danger, onDelete)
    }
}

@Composable
private fun NameFolderSheet(title: String, initial: String, action: String, detail: String?, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, label = { Text("Folder name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        )
        Text("Only for you to find it. It doesn't change any answers.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onSave(name) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(action) }
    }
}

@Composable
private fun MoveToSheet(folders: List<Folder>, onPick: (Folder) -> Unit, onNew: () -> Unit) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Text("Add to folder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Spacer(Modifier.height(8.dp))
        SheetAction(Icons.Default.CreateNewFolder, "New folder", Indigo, onNew)
        folders.forEach { f -> SheetAction(Icons.Default.Folder, "${f.name}  ·  ${countLabel(f.docIds.size)}") { onPick(f) } }
    }
}

@Composable
private fun AddDocumentsSheet(candidates: List<DocumentRevision>, vm: AppViewModel, onAdd: (Set<String>) -> Unit) {
    var picked by remember { mutableStateOf(setOf<String>()) }
    Column(Modifier.padding(bottom = 24.dp)) {
        Text("Add documents", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        if (candidates.isEmpty()) Text("Every document is already in this folder.", color = Muted, modifier = Modifier.padding(24.dp))
        candidates.forEach { d ->
            val on = d.docId in picked
            Row(
                Modifier.fillMaxWidth().clickable { picked = if (on) picked - d.docId else picked + d.docId }.padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (on) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null, tint = if (on) Indigo else Muted)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(d.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    vm.folderOf(d.docId)?.let { Text("Moves from ${it.name}", style = MaterialTheme.typography.labelSmall, color = Muted) }
                }
            }
        }
        Button(onClick = { onAdd(picked) }, enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(if (picked.isEmpty()) "Add" else "Add ${countLabel(picked.size)}")
        }
    }
}

@Composable
private fun EmptyLibrary() = EmptyState(Icons.Default.UploadFile, "No documents yet", "Import a manual, policy, bill or résumé to start asking questions.") {}

@Composable
private fun EmptyState(icon: ImageVector, title: String, body: String, action: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Indigo)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Spacer(Modifier.height(8.dp))
        action()
    }
}

/** Paste copied text and keep it as a TXT document, like a file import. */
@Composable
fun PasteTextDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("Pasted text.txt") }
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste text") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Document name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth().height(220.dp))
                Text(
                    "${Library.fmtBytes(text.toByteArray(Charsets.UTF_8).size.toLong())} of text. Saved on this phone as a TXT document.",
                    style = MaterialTheme.typography.labelSmall, color = Muted,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, text) }, enabled = text.isNotBlank()) { Text("Save as document") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
