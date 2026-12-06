package app.smartconvo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Outcome
import app.smartconvo.voice.SpeechInput
import app.smartconvo.voice.Speaker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskScreen(vm: AppViewModel, onOpenSource: (AnswerRecord) -> Unit) {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var speakAnswers by rememberSaveable { mutableStateOf(false) }
    var choosingScope by remember { mutableStateOf(false) }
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
        ScreenHeader("Chat", Modifier.padding(horizontal = 20.dp)) {
            RoundIcon(Icons.Default.Refresh, "New conversation", vm::newConversation)
            RoundIcon(Icons.Default.SwapHoriz, "Switch mode", vm::switchMode)
        }
        // The scope chip shows only when asking inside a folder or one document; ✕ goes back to everything.
        if (vm.scope != Scope.All) ScopePill(vm.scopeLabel(), vm.scope, onClear = { vm.chooseScope(Scope.All) }) { choosingScope = true }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), state = listState) {
            if (vm.chat.isEmpty()) item { EmptyChat(vm) }
            itemsIndexed(vm.chat) { _, turn -> TurnView(turn, onOpenSource, onSpeak = { speaker.speak(it) }) }
            item { Spacer(Modifier.height(8.dp)) }
        }
        voiceNote?.let { Text(it, Modifier.padding(horizontal = 24.dp), fontSize = 12.sp, color = Yellow) }
        // Floating input bar: one rounded surface with the speak toggle, the text field, the mic and send.
        // It sits just above the floating navigation.
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = NAV_SPACE - 8.dp)
                .navigationBarsPadding().shadow(12.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Card)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { speakAnswers = !speakAnswers }) {
                Icon(Icons.Default.RecordVoiceOver, if (speakAnswers) "Stop speaking answers" else "Speak answers aloud", tint = if (speakAnswers) Green else Muted)
            }
            TextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Ask anything", color = Muted) }, maxLines = 4,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent, cursorColor = TextHi,
                ),
            )
            IconButton(onClick = {
                if (listening) { speech.stop(); listening = false }
                else if (!speech.available) voiceNote = "Speech recognition isn't available on this phone. You can type your question."
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, if (listening) "Stop listening" else "Ask by voice", tint = if (listening) Danger else Muted) }
            FilledIconButton(
                onClick = { vm.ask(input); input = ""; voiceNote = null }, enabled = input.isNotBlank(),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Pill, contentColor = OnPill, disabledContainerColor = Card2, disabledContentColor = Muted),
            ) { Icon(Icons.AutoMirrored.Filled.Send, "Send question", Modifier.size(20.dp)) }
        }
    }
    if (choosingScope) {
        ModalBottomSheet(
            onDismissRequest = { choosingScope = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, shape = SHEET_SHAPE,
        ) {
            ScopeSheet(vm) { vm.chooseScope(it); choosingScope = false }
        }
    }
}

/** "Office papers ▾" under the title; opens the scope selector sheet. */
@Composable
private fun ScopePill(label: String, scope: Scope, onClear: () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(CircleShape).background(Card).clickable(onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = "Choose what to ask in" }
                .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(scopeAccent(scope)), contentAlignment = Alignment.Center) {
                Icon(scopeIcon(scope), null, Modifier.size(15.dp), tint = OnPill)
            }
            Spacer(Modifier.width(10.dp))
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp), tint = Muted)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(Card).clickable(onClick = onClear)
                .semantics { contentDescription = "Ask in all documents" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Close, null, Modifier.size(16.dp), tint = Muted) }
    }
}

private fun scopeAccent(s: Scope): Color = when (s) {
    Scope.All -> Yellow
    is Scope.InFolder -> Green
    is Scope.OneDocument -> Blue
}

private fun scopeIcon(s: Scope): ImageVector = when (s) {
    Scope.All -> Icons.Default.LibraryBooks
    is Scope.InFolder -> Icons.Default.Folder
    is Scope.OneDocument -> Icons.Default.Description
}

/** The scope selector: all documents, one folder or one document. */
@Composable
fun ScopeSheet(vm: AppViewModel, onChoose: (Scope) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Ask in", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
            }
        }
        item { ScopeRow(Icons.Default.LibraryBooks, "All documents", "${vm.documents.size} documents", vm.scope == Scope.All) { onChoose(Scope.All) } }
        if (vm.folders.isNotEmpty()) {
            item { SheetHeader("Folders") }
            items(vm.folders, key = { "f" + it.id }) { f ->
                val s = Scope.InFolder(f.id)
                ScopeRow(Icons.Default.Folder, f.name, countLabel(f.docIds.size), vm.scope == s) { onChoose(s) }
            }
        }
        if (vm.documents.isNotEmpty()) {
            item { SheetHeader("Documents") }
            items(vm.documents, key = { "d" + it.docId }) { d ->
                val s = Scope.OneDocument(d.docId)
                ScopeRow(Icons.Default.Description, displayTitle(d.name), vm.folderOf(d.docId)?.name ?: d.format.name, vm.scope == s) { onChoose(s) }
            }
        }
    }
}

@Composable
internal fun SheetHeader(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = Muted)
}

@Composable
private fun ScopeRow(icon: ImageVector, title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (selected) Pill else Card2),
            contentAlignment = Alignment.Center,
        ) { Icon(if (selected) Icons.Default.Check else icon, null, Modifier.size(20.dp), tint = if (selected) OnPill else Muted) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
        }
    }
}

internal fun countLabel(n: Int) = if (n == 1) "1 document" else "$n documents"

@Composable
private fun EmptyChat(vm: AppViewModel) {
    Column(Modifier.fillMaxWidth().padding(top = 56.dp, start = 16.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(Modifier.riseIn(0), size = 64.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            if (vm.documents.isEmpty()) "Add a document to begin" else "What would you like to know?",
            fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.riseIn(1),
        )
    }
}

@Composable
fun TurnView(turn: ChatTurn, onOpenSource: (AnswerRecord) -> Unit, onSpeak: (String) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp), color = Pill, modifier = Modifier.widthIn(max = 300.dp)) {
                Text(turn.question, Modifier.padding(horizontal = 16.dp, vertical = 11.dp), color = OnPill, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        val a = turn.answer
        if (a == null) { LinearProgressIndicator(Modifier.width(64.dp).padding(start = 4.dp), color = Pill, trackColor = Card2); return@Column }
        Surface(
            shape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp), color = Card, modifier = Modifier.widthIn(max = 330.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(a.display, fontSize = 15.sp, lineHeight = 22.sp)
                if (a.isIdentifier && a.rawValue != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.rawValue!!, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { copy(context, a.rawValue!!) }) { Icon(Icons.Default.ContentCopy, "Copy exact value", tint = Muted) }
                        IconButton(onClick = { a.spelledValue?.let(onSpeak) }) { Icon(Icons.Default.VolumeUp, "Spell it out", tint = Muted) }
                    }
                }
                if (a.options.isNotEmpty() && a.outcome == Outcome.CLARIFICATION) {
                    Text("Reply with one of: ${a.options.joinToString(" · ")}", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        // The source, small and quiet: tap it for the evidence sheet.
        if (a.citations.isNotEmpty() || a.calculation.isNotEmpty()) {
            Row(
                Modifier.padding(start = 6.dp, top = 4.dp).clip(CircleShape).clickable { onOpenSource(a) }.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Description, null, Modifier.size(12.dp), tint = Muted)
                Spacer(Modifier.width(4.dp))
                Text(sourceHint(a), style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Leave Policy · p. 2 · +1" or "Working shown": a hint, not part of the answer. */
internal fun sourceHint(a: AnswerRecord): String {
    val c: Citation = a.citations.firstOrNull() ?: return "Show working"
    val where = c.locator.page?.let { "p. $it" } ?: c.locator.lineStart?.let { "line $it" }
    val others = a.citations.map { it.docId }.distinct().size - 1
    return listOfNotNull(displayTitle(c.docName), where, if (others > 0) "+$others" else null, if (a.calculation.isNotEmpty()) "working" else null).joinToString(" · ")
}

@Composable
internal fun Divider() = HorizontalDivider(color = Card2)
