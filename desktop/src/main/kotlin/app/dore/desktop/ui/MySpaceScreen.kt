package app.dore.desktop.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dore.desktop.AppState
import app.dore.desktop.Scope
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.library.Library
import java.text.DateFormat
import java.util.Date

/** My Space: the person's own files. Each row: nickname (or title), original file name, and its actions. */
@Composable
fun MySpaceScreen(state: AppState, onAddFiles: () -> Unit, onPaste: () -> Unit, onAsk: () -> Unit) {
    var nicknameFor by remember { mutableStateOf<DocumentRevision?>(null) }
    var stackFor by remember { mutableStateOf<DocumentRevision?>(null) }
    var deleting by remember { mutableStateOf<DocumentRevision?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My Space", style = Type.display, color = P.textHi, modifier = Modifier.weight(1f))
            QuietButton("Paste text", onClick = onPaste)
            Spacer(Modifier.size(8.dp))
            PillButton("Add files", onClick = onAddFiles)
        }
        Text(
            "${state.documents.size} of 20 files · ${Library.fmtBytes(state.documents.sumOf { it.textBytes })} of 10 MB text · stays on this PC, encrypted",
            color = P.muted, style = Type.body, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
        )

        ImportCard(state)

        if (state.documents.isEmpty()) {
            EmptySpace(onAddFiles)
            return@Column
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.widthIn(max = 920.dp)) {
            if (state.folders.isNotEmpty()) {
                item { Overline("Stacks", Modifier.padding(top = 4.dp, bottom = 8.dp)) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                        state.folders.forEach { f ->
                            Chip("${f.name} · ${f.docIds.size}") { state.choose(Scope.InStack(f.id)); onAsk() }
                        }
                    }
                }
            }
            item { Overline("Files", Modifier.padding(bottom = 8.dp)) }
            items(state.documents, key = { it.docId }) { doc ->
                DocRow(
                    state, doc,
                    onAsk = { state.choose(Scope.OneDocument(doc.docId)); onAsk() },
                    onNickname = { nicknameFor = doc },
                    onStack = { stackFor = doc },
                    onDelete = { deleting = doc },
                )
            }
        }
    }

    nicknameFor?.let { doc ->
        TextPrompt(
            title = "Nickname", label = "e.g. payslip, lease, resume", initial = state.nicknames[doc.docId].orEmpty(), confirm = "Save",
            help = "A short name to call this file with @ when you ask dore. The original name \"${doc.name}\" stays as it is. Leave empty to remove.",
            check = { state.nicknameProblem(doc.docId, it) },
            onDismiss = { nicknameFor = null },
        ) { state.setNickname(doc.docId, it.ifBlank { null }); nicknameFor = null }
    }
    stackFor?.let { doc ->
        StackPicker(state, doc) { stackFor = null }
    }
    deleting?.let { doc ->
        TextPromptConfirm(
            "Delete ${state.shownName(doc)}?",
            "The file, its saved chat and its encrypted copy are removed from this PC.",
            "Delete", onDismiss = { deleting = null },
        ) { state.delete(doc.docId); deleting = null }
    }
}

@Composable
private fun DocRow(state: AppState, doc: DocumentRevision, onAsk: () -> Unit, onNickname: () -> Unit, onStack: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val nick = state.nicknames[doc.docId]
    // Right-click gives the same actions as the … button (Windows' context menu instead of Android's long-press).
    ContextMenuArea(items = {
        listOf(
            ContextMenuItem("Ask about this", onAsk), ContextMenuItem(if (nick == null) "Add nickname" else "Change nickname", onNickname),
            ContextMenuItem("Add to stack", onStack), ContextMenuItem("Delete", onDelete),
        )
    }) {
        Row(
            Modifier.fillMaxWidth().hoverClick(onClick = onAsk).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(tint(doc.format)), contentAlignment = Alignment.Center) {
                // The file type on its accent tile, in dark text on both themes.
                Text(badge(doc.format), color = androidx.compose.ui.graphics.Color(0xFF111111), fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.shownName(doc), color = P.textHi, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (nick != null) Text("  @" + nick.replace(Regex("\\s+"), "_"), color = P.goldText, fontFamily = Sans, fontSize = 13.sp, maxLines = 1)
                }
                val stacks = state.folders.filter { doc.docId in it.docIds }.joinToString(", ") { it.name }
                val meta = listOfNotNull(
                    if (nick != null) doc.name else null, doc.format.name, doc.pageCount?.let { "$it pages" },
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.importedAtMillis)), stacks.ifBlank { null },
                ).joinToString(" · ")
                Text(meta, color = P.muted, fontFamily = Sans, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                Box(Modifier.hoverClick { menu = true }.padding(6.dp)) { Icon(Icons.Filled.MoreVert, "More", tint = P.muted) }
                DropdownMenu(menu, { menu = false }, containerColor = P.bg) {
                    DropdownMenuItem({ Text("Ask about this", fontFamily = Sans) }, { menu = false; onAsk() })
                    DropdownMenuItem({ Text(if (nick == null) "Add nickname" else "Change nickname", fontFamily = Sans) }, { menu = false; onNickname() })
                    DropdownMenuItem({ Text("Add to stack", fontFamily = Sans) }, { menu = false; onStack() })
                    DropdownMenuItem({ Text("Delete", color = P.danger, fontFamily = Sans) }, { menu = false; onDelete() })
                }
            }
        }
    }
}

private fun badge(f: DocFormat) = when (f) {
    DocFormat.DOCX -> "DOC"; DocFormat.XLSX -> "XLS"; DocFormat.PPTX -> "PPT"; DocFormat.EPUB -> "EPUB"
    else -> f.name.take(4)
}

@Composable
private fun tint(f: DocFormat) = when (f) {
    DocFormat.PDF -> P.clay
    DocFormat.DOCX, DocFormat.ODT, DocFormat.TXT -> P.mist
    DocFormat.XLSX, DocFormat.ODS -> P.sage
    else -> P.sand
}

@Composable
private fun ImportCard(state: AppState) {
    if (state.imports.isEmpty()) return
    Column(
        Modifier.widthIn(max = 920.dp).fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(16.dp)).background(P.card)
            .border(1.dp, P.line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        state.imports.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, color = P.textHi, fontFamily = Sans, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.state, color = when (s.ok) { true -> P.goldText; false -> P.danger; null -> P.muted }, fontFamily = Sans, fontSize = 13.sp)
            }
            s.detail?.let { Text(it, color = P.muted, fontFamily = Sans, fontSize = 13.sp) }
        }
        if (state.imports.none { it.ok == null }) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { QuietButton("Done") { state.dismissImports() } }
    }
}

@Composable
private fun EmptySpace(onAddFiles: () -> Unit) {
    Column(
        Modifier.widthIn(max = 920.dp).fillMaxWidth().padding(top = 24.dp).clip(RoundedCornerShape(16.dp))
            .border(1.dp, P.line, RoundedCornerShape(16.dp)).padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Drop files here", style = Type.title, color = P.textHi)
        Text("PDF, Word, Excel, PowerPoint, EPUB, OpenDocument or text. They're read on this PC and never uploaded.", color = P.muted, style = Type.body)
        Spacer(Modifier.size(6.dp))
        PillButton("Choose files", onClick = onAddFiles)
    }
}

@Composable
private fun StackPicker(state: AppState, doc: DocumentRevision, onDone: () -> Unit) {
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        TextPrompt("New stack", "Stack name", state.suggestStackName(), "Create", onDismiss = onDone) { name ->
            state.createStack(name, listOf(doc.docId)); onDone()
        }
        return
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDone, containerColor = P.bg,
        title = { Text("Add to stack", style = Type.title, color = P.textHi) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Stacks group files so you can ask them together, or with # in a question.", color = P.muted, style = Type.body)
                state.folders.forEach { f ->
                    val inIt = doc.docId in f.docIds
                    Row(Modifier.fillMaxWidth().hoverClick {
                        if (inIt) state.removeFromStack(f.id, listOf(doc.docId)) else state.addToStack(f.id, listOf(doc.docId)); onDone()
                    }.padding(10.dp)) {
                        Text(f.name, color = P.textHi, fontFamily = Sans, modifier = Modifier.weight(1f))
                        Text(if (inIt) "Remove" else "Add", color = P.goldText, fontFamily = Sans)
                    }
                }
            }
        },
        confirmButton = { PillButton("New stack") { naming = true } },
        dismissButton = { QuietButton("Close", onClick = onDone) },
    )
}

@Composable
fun TextPromptConfirm(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = P.bg,
        title = { Text(title, style = Type.title, color = P.textHi) },
        text = { Text(body, color = P.muted, style = Type.body) },
        confirmButton = { QuietButton(confirm, color = P.danger, onClick = onConfirm) },
        dismissButton = { QuietButton("Cancel", onClick = onDismiss) },
    )
}
