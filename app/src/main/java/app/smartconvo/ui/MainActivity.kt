package app.smartconvo.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.library.Quota
import app.smartconvo.rephrase.RephraserPack
import app.smartconvo.voice.SpeechInput
import app.smartconvo.voice.Speaker

private val Navy = Color(0xFF1F4E79)

class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Navy, secondary = Color(0xFF2E7D6B))) {
                val mode = vm.mode
                if (mode == null) ModeScreen(vm::chooseMode) else MainScreen(vm, mode)
            }
        }
    }
}

@Composable
fun ModeScreen(onChoose: (Mode) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("SmartConvo", style = MaterialTheme.typography.headlineLarge, color = Navy, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Ask your manuals, policies and records in your own words. Everything stays on this phone.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(32.dp))
        Mode.entries.forEach { m ->
            Button(onClick = { onChoose(m) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(if (m == Mode.MERCHANT) "Use as Merchant" else "Use for Personal documents")
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Each mode keeps its own document library. Shop inventory and sales stay in the host app and are never used to answer document questions.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: AppViewModel, mode: Mode) {
    var tab by rememberSaveable { mutableStateOf(if (vm.documents.isEmpty()) 0 else 1) }
    var source by remember { mutableStateOf<AnswerRecord?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SmartConvo · ${mode.title}") },
                actions = {
                    if (tab == 1) IconButton(onClick = vm::newConversation) { Icon(Icons.Default.Refresh, "New conversation") }
                    IconButton(onClick = vm::switchMode) { Icon(Icons.Default.SwapHoriz, "Switch mode") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Description, null) }, label = { Text("Documents") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Forum, null) }, label = { Text("Ask") })
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (vm.busy) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else if (tab == 0) DocumentsScreen(vm) else AskScreen(vm) { source = it }
        }
    }
    source?.let { a -> ModalBottomSheet(onDismissRequest = { source = null }) { EvidenceSheet(vm, a) } }
}

@Composable
fun DocumentsScreen(vm: AppViewModel) {
    var replaceTarget by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentRevision?>(null) }
    var pasting by remember { mutableStateOf(false) }
    val mimes = arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.import(uris)
    }
    val replacer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replaceTarget
        if (uri != null && target != null) vm.import(listOf(uri), replaceDocId = target)
        replaceTarget = null
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Text("${vm.documents.size} of ${Quota.MAX_DOCUMENTS} documents active", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { (vm.textBytes.toFloat() / Quota.MAX_TEXT_BYTES).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Text(
                "${Library.fmtBytes(vm.textBytes)} of 10 MB extracted text used",
                style = MaterialTheme.typography.bodySmall,
            )
            vm.fts5Available?.let {
                Text(
                    if (it) "SQLite FTS5 available on this phone" else "SQLite FTS5 not available; using built-in keyword index",
                    style = MaterialTheme.typography.labelSmall, color = Color.Gray,
                )
            }
            vm.searchStatus?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Color.Gray) }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picker.launch(mimes) }, modifier = Modifier.weight(1f)) { Text("Import PDF, DOCX or TXT") }
                OutlinedButton(onClick = { pasting = true }) { Text("Paste text") }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Removing a document here does not delete your original file.",
                style = MaterialTheme.typography.labelSmall, color = Color.Gray,
            )
            Spacer(Modifier.height(8.dp))
            RephraserCard(vm)
            Spacer(Modifier.height(8.dp))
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
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${d.format} · ${Library.fmtBytes(d.textBytes)} text · revision ${d.revision}" + (d.pageCount?.let { " · $it pages" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    d.notes.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB26A00)) }
                    Row {
                        TextButton(onClick = { replaceTarget = d.docId; replacer.launch(mimes) }) { Text("Replace") }
                        TextButton(onClick = { confirmDelete = d }) {
                            Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Text(" Remove")
                        }
                    }
                }
            }
        }
        if (vm.documents.isEmpty()) item {
            Text("No documents yet. Import a manual, policy or record to start asking questions.", Modifier.padding(top = 24.dp))
        }
    }
    if (pasting) PasteTextDialog(onDismiss = { pasting = false }) { name, text -> vm.importText(name, text); pasting = false }
    confirmDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove ${d.name}?") },
            text = { Text("Its extracted text, search entries and citations are removed from SmartConvo. The original file stays where it is.") },
            confirmButton = { TextButton(onClick = { vm.delete(d.docId); confirmDelete = null }) { Text("Remove ${d.name}") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep") } },
        )
    }
}

/**
 * Optional friendlier wording. The pack is never downloaded by the app: the person imports a file
 * they got themselves, and the app checks it before use.
 */
@Composable
fun RephraserCard(vm: AppViewModel) {
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importRephraserPack(uri) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Friendlier answers (optional)", fontWeight = FontWeight.SemiBold)
            Text(
                "A small model on this phone rewords answers in a friendly sentence. Facts are checked against your document; if anything differs, you get the exact answer instead.",
                style = MaterialTheme.typography.bodySmall,
            )
            when (val st = vm.rephraseState) {
                is RephraserPack.State.Unsupported -> Text("Not available: ${st.reason}. Answers stay exact.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                RephraserPack.State.NotInstalled -> {
                    Text("Needs the rephraser pack (a one-time file of about 150 MB; get it on Wi-Fi). SmartConvo never downloads it itself.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    OutlinedButton(onClick = { packPicker.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("Import rephraser pack") }
                }
                is RephraserPack.State.Installed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Reword answers", Modifier.weight(1f))
                        Switch(checked = vm.rephraseOn, onCheckedChange = vm::setRephrase)
                    }
                    Text("${st.pack.title}, ${Library.fmtBytes(st.bytes)}. Turns itself off for a question when the phone is low on memory.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    TextButton(onClick = vm::removeRephraserPack) { Text("Remove rephraser") }
                }
            }
            vm.rephraseNote?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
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
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text("Text") },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                )
                Text(
                    "${Library.fmtBytes(text.toByteArray(Charsets.UTF_8).size.toLong())} of text. Saved on this phone as a TXT document.",
                    style = MaterialTheme.typography.labelSmall, color = Color.Gray,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, text) }, enabled = text.isNotBlank()) { Text("Save as document") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AskScreen(vm: AppViewModel, onOpenSource: (AnswerRecord) -> Unit) {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var speakAnswers by rememberSaveable { mutableStateOf(false) }
    val speech = remember { SpeechInput(context) }
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speech.stop(); speaker.shutdown() } }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.chat.size, vm.chat.lastOrNull()?.answer) {
        if (vm.chat.isNotEmpty()) listState.animateScrollToItem(vm.chat.size - 1)
        val last = vm.chat.lastOrNull()?.answer
        if (speakAnswers && last != null) speaker.speak(last.speech)
    }
    fun startListening() {
        listening = true; voiceNote = null
        speech.start(
            onPartial = { input = it },
            onResult = { input = it; voiceNote = "Check the transcript, then send." },
            onError = { voiceNote = it },
            onEnd = { listening = false },
        )
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else voiceNote = "Microphone permission was declined. You can still type questions."
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState) {
            if (vm.chat.isEmpty()) item {
                Column(Modifier.padding(top = 24.dp)) {
                    Text("Ask about your documents", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (vm.documents.isEmpty()) "Import a document first from the Documents tab."
                        else "Try “When was Ravi born?”, “What's his ID?” or “Can I use it at 40 °C?”",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            itemsIndexed(vm.chat) { _, turn -> TurnView(turn, onOpenSource, onSpeak = { speaker.speak(it) }) }
        }
        voiceNote?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = Color(0xFFB26A00)) }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { speakAnswers = !speakAnswers }) {
                Icon(Icons.Default.RecordVoiceOver, if (speakAnswers) "Stop speaking answers" else "Speak answers aloud", tint = if (speakAnswers) Navy else Color.Gray)
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Ask a question") }, singleLine = false, maxLines = 4,
            )
            IconButton(onClick = {
                if (listening) { speech.stop(); listening = false }
                else if (!speech.available) voiceNote = "Speech recognition isn't available on this phone. You can type your question."
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, if (listening) "Stop listening" else "Ask by voice", tint = if (listening) Color.Red else Navy) }
            IconButton(onClick = { vm.ask(input); input = ""; voiceNote = null }, enabled = input.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send question")
            }
        }
    }
}

@Composable
fun TurnView(turn: ChatTurn, onOpenSource: (AnswerRecord) -> Unit, onSpeak: (String) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Card(colors = CardDefaults.cardColors(containerColor = Navy)) {
                Text(turn.question, Modifier.padding(10.dp), color = Color.White)
            }
        }
        Spacer(Modifier.height(4.dp))
        val a = turn.answer
        if (a == null) { LinearProgressIndicator(Modifier.width(80.dp)); return@Column }
        Card(Modifier.fillMaxWidth(0.95f)) {
            Column(Modifier.padding(10.dp)) {
                var exact by remember(a) { mutableStateOf(false) }
                Text(if (exact) a.plainDisplay ?: a.display else a.display)
                if (a.plainDisplay != null) {
                    TextButton(onClick = { exact = !exact }) {
                        Text(if (exact) "Show reworded answer" else "Reworded on this phone · Show exact answer", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (a.isIdentifier && a.rawValue != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.rawValue!!, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { copy(context, a.rawValue!!) }) { Icon(Icons.Default.ContentCopy, "Copy exact value") }
                        IconButton(onClick = { a.spelledValue?.let(onSpeak) }) { Icon(Icons.Default.VolumeUp, "Spell it out") }
                    }
                    a.spelledValue?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Color.Gray) }
                }
                if (a.options.isNotEmpty() && a.outcome == Outcome.CLARIFICATION) {
                    Text("Reply with one of: ${a.options.joinToString(" · ")}", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                }
                if (a.citations.isNotEmpty() || a.calculation.isNotEmpty()) {
                    Row(Modifier.padding(top = 4.dp)) {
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
    cm.setPrimaryClip(ClipData.newPlainText("SmartConvo value", value))
    Toast.makeText(context, "Copied $value", Toast.LENGTH_SHORT).show()
}
