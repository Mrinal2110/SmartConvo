package app.smartconvo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Quota
import app.smartconvo.engine.qa.SearchScope

internal val Pine = Color(0xFF155947)

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Pine, secondary = Color(0xFF2E7D6B),
                background = Paper, surface = Paper, onSurface = Ink, onBackground = Ink,
                surfaceVariant = Mist, onSurfaceVariant = Ink, surfaceContainerHighest = Mist,
            )) {
                val mode = vm.mode
                if (mode != null) androidx.compose.runtime.key(mode) { MainScreen(vm, mode) }
            }
        }
    }
}

@Composable
fun DocumentsScreen(vm: AppViewModel, onRead: (DocumentRevision) -> Unit) {
    var replaceTarget by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    val mimes = arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.import(uris)
    }
    val replacer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replaceTarget
        if (uri != null && target != null) vm.import(listOf(uri), replaceDocId = target)
        replaceTarget = null
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Text("My Space", style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
            Spacer(Modifier.height(6.dp))
            Text("${vm.mode?.title} · Only on this device", color = Pine)
            Spacer(Modifier.height(18.dp))
            Button(onClick = { picker.launch(mimes) }) {
                Icon(Icons.Default.Add, null)
                Text("Add reading", Modifier.padding(start = 6.dp))
            }
            Text("PDF, DOCX or TXT", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        }
        if (vm.imports.isNotEmpty()) {
            item { Text("Recent imports", style = MaterialTheme.typography.titleSmall) }
            items(vm.imports.reversed()) { s ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text("${s.name}: ${s.state}", color = when (s.ok) { true -> Color(0xFF2E7D32); false -> Color(0xFFC62828); null -> Color.Unspecified })
                    s.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        }
        items(vm.documents, key = { it.docId }) { d ->
            Card(onClick = { onRead(d) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(d.name, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif)
                    Text(
                        "${d.format} · ${Library.fmtBytes(d.textBytes)} text · revision ${d.revision}" + (d.pageCount?.let { " · $it pages" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    d.notes.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB26A00)) }
                    Row {
                        TextButton(onClick = { onRead(d) }) { Text("Read") }
                        TextButton(onClick = { replaceTarget = d.docId; replacer.launch(mimes) }) { Text("Replace") }
                        TextButton(onClick = { confirmDelete = d }) {
                            Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Text(" Remove")
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            if (vm.documents.isEmpty()) {
                Text("Add something you’d like to read or ask about.")
            } else {
                Text("${vm.documents.size} of ${Quota.MAX_DOCUMENTS} readings · ${Library.fmtBytes(vm.textBytes)} of 10 MB", style = MaterialTheme.typography.bodySmall)
                Text("Removing a reading keeps your original file.", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    confirmDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove ${d.name}?") },
            text = { Text("Its extracted text, search entries and citations are removed from DoRe. The original file stays where it is.") },
            confirmButton = { TextButton(onClick = { vm.delete(d.docId); confirmDelete = null }) { Text("Remove ${d.name}") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep") } },
        )
    }
}

@Composable
fun AskScreen(vm: AppViewModel, onSpace: () -> Unit, onRead: (DocumentRevision) -> Unit, onOpenSource: (AnswerRecord) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.chat.size, vm.chat.lastOrNull()?.answer) {
        if (vm.chat.isNotEmpty()) listState.animateScrollToItem(vm.chat.size - 1)
    }

    val session = vm.session
    val selected = session.scope
    var choosing by remember { mutableStateOf(false) }
    fun label(d: DocumentRevision): String {
        if (vm.documents.count { it.name == d.name } == 1) return d.name
        return "${d.name} · ${vm.documents.indexOf(d) + 1}"
    }
    fun submit(text: String) {
        if (session.submit(text)) input = ""
        else if (vm.documents.isNotEmpty()) choosing = true
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("Search in") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Changing the source starts a new conversation. Your draft stays here.")
                vm.documents.forEach { d ->
                    TextButton(onClick = {
                        session.select(SearchScope.Source(d.docId, d.revision))
                        choosing = false
                    }, modifier = Modifier.fillMaxWidth()) { Text(label(d)) }
                }
                HorizontalDivider()
                TextButton(onClick = {
                    session.select(SearchScope.Library)
                    choosing = false
                }, modifier = Modifier.fillMaxWidth()) { Text("Entire library") }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
    )
    Column(Modifier.fillMaxSize()) {
        if (vm.documents.isNotEmpty()) {
            val target = when (selected) {
                null -> "Choose a source"
                SearchScope.Library -> "Entire library"
                is SearchScope.Source -> vm.documents.find { it.docId == selected.docId }?.let(::label) ?: "Choose a source"
            }
            TextButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Search in · $target ▾", maxLines = 2)
            }
        }
        LazyColumn(Modifier.weight(1f), state = listState) {
            if (vm.chat.isEmpty()) item {
                Welcome(vm, onSpace, onRead)
            }
            items(vm.chat, key = { it.id }) { turn ->
                TurnView(turn, onOpenSource, if (turn.id == vm.chat.lastOrNull()?.id) {
                    { choice -> session.submit(choice) }
                } else null)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Ask DoRe" },
                shape = RoundedCornerShape(28.dp), maxLines = 4,
                placeholder = { Text("Ask DoRe…") },
                leadingIcon = { IconButton(onClick = onSpace) { Icon(Icons.Default.Add, "Open My Space") } },
                trailingIcon = {
                    IconButton(
                        onClick = { if (vm.documents.isEmpty()) onSpace() else submit(input) },
                        enabled = input.isNotBlank() || vm.documents.isEmpty(),
                    ) {
                        Icon(Icons.Default.ArrowUpward, if (vm.documents.isEmpty()) "Choose a reading" else "Send question")
                    }
                },
            )
        }
    }
}

@Composable
fun TurnView(turn: ChatTurn, onOpenSource: (AnswerRecord) -> Unit, onChoice: ((String) -> Unit)?) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Card(colors = CardDefaults.cardColors(containerColor = Pine)) {
                Text(turn.question, Modifier.padding(10.dp), color = Color.White)
            }
        }
        Spacer(Modifier.height(4.dp))
        val a = turn.answer
        if (a == null) { LinearProgressIndicator(Modifier.width(80.dp)); return@Column }
        Card(Modifier.fillMaxWidth(0.95f)) {
            Column(Modifier.padding(10.dp)) {
                Text(a.display, style = MaterialTheme.typography.bodyLarge)
                if (a.isIdentifier && a.rawValue != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.rawValue!!, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { copy(context, a.rawValue!!) }) { Icon(Icons.Default.ContentCopy, "Copy exact value") }
                    }
                }
                if (a.options.isNotEmpty() && a.outcome == Outcome.CLARIFICATION) {
                    if (onChoice != null && a.citations.isEmpty()) {
                        a.options.forEach { option ->
                            SuggestionChip(onClick = { onChoice(option) }, label = { Text(option) })
                        }
                    } else Text(a.options.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
                if (a.citations.isNotEmpty() || a.calculation.isNotEmpty()) {
                    Column(Modifier.padding(top = 4.dp)) {
                        a.citations.take(2).forEach { c ->
                            AssistChip(onClick = { onOpenSource(a) }, label = { Text(c.label(), maxLines = 1) }, modifier = Modifier.padding(end = 4.dp))
                        }
                    }
                    if (a.calculation.isNotEmpty()) TextButton(onClick = { onOpenSource(a) }) { Text("Show working") }
                }
            }
        }
    }
}

@Composable
fun EvidenceSheet(vm: AppViewModel, a: AnswerRecord) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Evidence", style = MaterialTheme.typography.titleMedium)
        a.citations.forEach { c -> SourcePassage(vm, c) }
        if (a.calculation.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Calculation", style = MaterialTheme.typography.titleSmall)
            a.calculation.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
        if (a.isIdentifier && a.rawValue != null) {
            OutlinedButton(onClick = { copy(context, a.rawValue!!) }, modifier = Modifier.padding(top = 8.dp)) { Text("Copy ${a.rawValue}") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SourcePassage(vm: AppViewModel, c: Citation) {
    // Revalidate: a citation whose revision was replaced or deleted is shown as stale.
    val current = vm.blockText(c.docId, c.revision, c.blockOrdinal)
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(c.label(), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        if (current == null) {
            Text("This source was replaced or removed. Ask again to use the current documents.", color = Color(0xFFC62828))
        } else {
            val text = buildAnnotatedString {
                append(current.substring(0, c.start))
                withStyle(SpanStyle(background = Color(0xFFFFF59D), fontWeight = FontWeight.Bold)) { append(current.substring(c.start, c.end)) }
                append(current.substring(c.end))
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5))) { Text(text, Modifier.padding(10.dp)) }
        }
    }
}

private fun copy(context: Context, value: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("DoRe value", value))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
