package app.smartconvo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.voice.SpeechInput
import app.smartconvo.voice.Speaker

/**
 * The Ask screen. One layout for every scope (the Library, a folder or one document):
 * a scope card on top, a Chat / Speech switch, the conversation, the documents in scope,
 * and one input bar where typing and the microphone both work at any time.
 */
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
    var speaking by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) { speaking = it } }
    // Answers that already played their reveal; older turns show plainly when scrolled back.
    val revealed = remember { mutableSetOf<Int>() }
    DisposableEffect(Unit) { onDispose { speech.stop(); speaker.shutdown() } }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.chat.size, vm.chat.lastOrNull()?.answer) {
        if (vm.chat.isNotEmpty()) listState.animateScrollToItem(vm.chat.size - 1)
        val last = vm.chat.lastOrNull()?.answer
        // Spoken replies start as the answer appears: the same short sentence, IDs letter by letter.
        if (speakAnswers && last != null) speaker.speak(last.spokenText())
    }
    fun startListening() {
        speaker.stop() // never listen to our own voice
        listening = true; voiceNote = null
        speech.start(
            onPartial = { input = it },
            onResult = { text ->
                // In Speech mode a spoken question is asked straight away; in Chat mode it waits for Send.
                if (speakAnswers && text.isNotBlank()) { vm.ask(text); input = "" } else { input = text; voiceNote = "Check the transcript, then send." }
            },
            onError = { voiceNote = it },
            onEnd = { listening = false },
        )
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else voiceNote = "Microphone permission was declined. You can still type questions."
    }
    val inScope = vm.scopeDocuments()

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp)) {
        ScopeCard(vm, inScope, onChoose = { choosingScope = true }, modifier = Modifier.padding(top = 8.dp))
        ModeSwitch(speakAnswers, { on ->
            speakAnswers = on
            if (!on) speaker.stop()
            else if (!speaker.ready) voiceNote = "No voice is installed for reading answers. Add one in Settings › Text-to-speech."
            else if (!speaker.offlineVoice) voiceNote = "Your phone's voice needs the internet. Download an offline English voice in Settings › Text-to-speech."
        }, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 6.dp), state = listState, contentPadding = PaddingValues(vertical = 12.dp)) {
            if (vm.chat.isEmpty()) item { EmptyChat(vm) }
            itemsIndexed(vm.chat) { i, turn ->
                val reveal = i == vm.chat.lastIndex && i !in revealed && turn.answer != null
                TurnView(turn, onOpenSource, onSpeak = { speaker.speak(it) }, reveal = reveal, onRevealed = { revealed += i })
            }
        }
        if (inScope.size > 1) DocumentStrip(inScope) { d -> vm.chooseScope(Scope.OneDocument(d.docId)) }
        voiceNote?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp, color = Yellow) }
        // One bar for both: type and send, or tap the microphone. It sits just above the floating navigation.
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = NAV_SPACE - 8.dp).navigationBarsPadding()
                .clip(RoundedCornerShape(22.dp)).background(Card).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // While an answer is being read aloud, the small mark becomes a stop button.
            if (speaking) Box(
                Modifier.size(28.dp).clip(CircleShape).background(Pill).clickable { speaker.stop() }
                    .semantics { contentDescription = "Stop speaking"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Stop, null, Modifier.size(15.dp), tint = OnPill) }
            else Box(Modifier.size(18.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Pink, Blue))))
            TextField(
                value = input, onValueChange = { if (speaking) speaker.stop(); input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text(if (listening) "Listening…" else "Ask anything", color = Muted) }, maxLines = 4,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent, cursorColor = TextHi,
                ),
            )
            RoundAction(
                if (listening) Icons.Default.Stop else Icons.Default.Mic, if (listening) "Stop listening" else "Ask by voice",
                background = if (listening) Danger else Card2, tint = TextHi,
            ) {
                if (listening) { speech.stop(); listening = false }
                else if (!speech.available) voiceNote = "Speech recognition isn't available on this phone. You can type your question."
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
            Spacer(Modifier.width(6.dp))
            RoundAction(
                Icons.AutoMirrored.Filled.Send, "Send question",
                background = if (input.isNotBlank()) Pill else Card2, tint = if (input.isNotBlank()) OnPill else Muted, enabled = input.isNotBlank(),
            ) { vm.ask(input); input = ""; voiceNote = null }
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

@Composable
private fun RoundAction(icon: ImageVector, description: String, background: Color, tint: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(background).clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(19.dp), tint = tint) }
}

/**
 * What the chat is asking in: the device status and header buttons, then the scope name (tap to
 * change it), how many documents it covers with their small thumbnails.
 */
@Composable
private fun ScopeCard(vm: AppViewModel, docs: List<DocumentRevision>, onChoose: () -> Unit, modifier: Modifier) {
    val shell = LocalShell.current
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Card).padding(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeviceChip(shell.deviceConnected, shell.onDevice)
            Spacer(Modifier.weight(1f))
            Text("Chat", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Muted)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallRound(Icons.Default.Refresh, "New conversation", vm::newConversation)
                SmallRound(Icons.Default.SwapHoriz, "Switch mode", vm::switchMode)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onChoose)
                .semantics(mergeDescendants = true) { contentDescription = "Choose what to ask in" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(scopeAccent(vm.scope)), contentAlignment = Alignment.Center) {
                Icon(scopeIcon(vm.scope), null, Modifier.size(15.dp), tint = OnPill)
            }
            Spacer(Modifier.width(10.dp))
            Text(vm.scopeLabel(), fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ExpandMore, null, Modifier.size(22.dp), tint = Muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(scopeLine(vm.scope, docs.size), fontSize = 14.sp, color = Muted)
            Spacer(Modifier.width(10.dp))
            // Overlapping thumbnails of the documents in scope.
            Box(Modifier.height(22.dp).width(22.dp + 16.dp * (docs.take(4).size - 1).coerceAtLeast(0))) {
                docs.take(4).forEachIndexed { i, d ->
                    Box(Modifier.offset(x = 16.dp * i).size(22.dp).clip(CircleShape).background(Card).padding(2.dp).clip(CircleShape).background(formatAccent(d.format)))
                }
            }
            if (vm.scope is Scope.OneDocument || vm.scope is Scope.InFolder) {
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(Card2).clickable { vm.chooseScope(Scope.Loose) }
                        .semantics { contentDescription = "Back to library" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Close, null, Modifier.size(15.dp), tint = Muted) }
            }
        }
    }
}

@Composable
private fun SmallRound(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Card2).clickable(onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(17.dp), tint = TextHi) }
}

private fun scopeLine(s: Scope, n: Int): String = when (s) {
    Scope.Loose -> if (n == 0) "No documents outside folders" else "${countLabel(n)} outside folders"
    Scope.All -> "Every document · ${countLabel(n)}"
    is Scope.InFolder -> "Folder · ${countLabel(n)}"
    is Scope.OneDocument -> "One document"
}

internal fun formatAccent(f: DocFormat): Color = when (f) { DocFormat.PDF -> Pink; DocFormat.DOCX -> Blue; DocFormat.TXT -> Green }
internal fun formatTag(f: DocFormat): String = when (f) { DocFormat.PDF -> "PDF"; DocFormat.DOCX -> "DOC"; DocFormat.TXT -> "TXT" }

/** Chat / Speech: Speech reads every answer aloud and asks spoken questions straight away. */
@Composable
private fun ModeSwitch(speech: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    val x by animateDpAsState(if (speech) 48.dp else 0.dp, if (reduce) snap<Dp>() else spring<Dp>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow), label = "mode")
    Box(modifier.clip(CircleShape).background(Card).padding(4.dp)) {
        Box(Modifier.offset(x = x).size(44.dp, 32.dp).clip(CircleShape).background(Pill))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Triple(false, Icons.Default.ChatBubble, "Chat replies"), Triple(true, Icons.Default.VolumeUp, "Spoken replies")).forEach { (value, icon, label) ->
                val on = value == speech
                Box(
                    Modifier.size(44.dp, 32.dp).clip(CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (!on) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onChange(value) }
                        }
                        .semantics { contentDescription = label; role = Role.Tab },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, Modifier.size(17.dp), tint = if (on) OnPill else Muted) }
            }
        }
    }
}

/** The documents in scope, side by side; tap one to ask only about it. */
@Composable
private fun DocumentStrip(docs: List<DocumentRevision>, onPick: (DocumentRevision) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
        items(docs, key = { it.docId }) { d ->
            Row(
                Modifier.width(170.dp).height(52.dp).clip(RoundedCornerShape(16.dp)).background(Card).clickable { onPick(d) }
                    .semantics(mergeDescendants = true) { contentDescription = "Ask only ${displayTitle(d.name)}" }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(formatAccent(d.format)), contentAlignment = Alignment.Center) {
                    Text(formatTag(d.format), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = OnPill)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(d.name), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatTag(d.format) + (d.pageCount?.let { " · $it p." } ?: ""), fontSize = 11.sp, color = Muted, maxLines = 1)
                }
            }
        }
    }
}

private fun scopeAccent(s: Scope): Color = when (s) {
    Scope.All, Scope.Loose -> Yellow
    is Scope.InFolder -> Green
    is Scope.OneDocument -> Blue
}

private fun scopeIcon(s: Scope): ImageVector = when (s) {
    Scope.All, Scope.Loose -> Icons.Default.LibraryBooks
    is Scope.InFolder -> Icons.Default.Folder
    is Scope.OneDocument -> Icons.Default.Description
}

/** The scope selector: the Library, every document, one folder or one document. */
@Composable
fun ScopeSheet(vm: AppViewModel, onChoose: (Scope) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Ask in", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
            }
        }
        item {
            val loose = vm.documents.count { vm.folderOf(it.docId) == null }
            ScopeRow(Icons.Default.LibraryBooks, "Library", "${countLabel(loose)} outside folders", vm.scope == Scope.Loose) { onChoose(Scope.Loose) }
        }
        item { ScopeRow(Icons.Default.LibraryBooks, "All documents", countLabel(vm.documents.size), vm.scope == Scope.All) { onChoose(Scope.All) } }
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
            Text(title, fontSize = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 13.sp, color = Muted, maxLines = 1)
        }
    }
}

internal fun countLabel(n: Int) = if (n == 1) "1 document" else "$n documents"

@Composable
private fun EmptyChat(vm: AppViewModel) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (vm.documents.isEmpty()) "Add a document to begin" else "What would you like to know?",
            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.riseIn(0),
        )
    }
}

/** One question and its answer: the question in a bubble on the right, the answer beside a small mark. */
@Composable
fun TurnView(turn: ChatTurn, onOpenSource: (AnswerRecord) -> Unit, onSpeak: (String) -> Unit, reveal: Boolean = false, onRevealed: () -> Unit = {}) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(Card2).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(turn.question, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row {
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(Pink, Blue))))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val a = turn.answer
                if (a == null) { LinearProgressIndicator(Modifier.width(64.dp).padding(top = 10.dp), color = Pill, trackColor = Card2); return@Column }
                RevealText(a.display, reveal, onRevealed)
                if (a.isIdentifier && a.rawValue != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.rawValue!!, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { copy(context, a.rawValue!!) }) { Icon(Icons.Default.ContentCopy, "Copy exact value", tint = Muted) }
                        IconButton(onClick = { a.spelledValue?.let(onSpeak) }) { Icon(Icons.Default.VolumeUp, "Spell it out", tint = Muted) }
                    }
                }
                if (a.options.isNotEmpty() && a.outcome == Outcome.CLARIFICATION) {
                    Text("Reply with one of: ${a.options.joinToString(" · ")}", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                }
                // The source, small and quiet: tap it for the evidence sheet.
                if (a.citations.isNotEmpty() || a.calculation.isNotEmpty()) {
                    Row(
                        Modifier.padding(top = 6.dp).clip(CircleShape).clickable { onOpenSource(a) }.padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Description, null, Modifier.size(12.dp), tint = Muted)
                        Spacer(Modifier.width(4.dp))
                        Text(sourceHint(a), fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** "Leave Policy · p. 2 · +1" or "Show working": a hint, not part of the answer. */
internal fun sourceHint(a: AnswerRecord): String {
    val c: Citation = a.citations.firstOrNull() ?: return "Show working"
    val where = c.locator.page?.let { "p. $it" } ?: c.locator.lineStart?.let { "line $it" }
    val others = a.citations.map { it.docId }.distinct().size - 1
    return listOfNotNull(displayTitle(c.docName), where, if (others > 0) "+$others" else null, if (a.calculation.isNotEmpty()) "working" else null).joinToString(" · ")
}

@Composable
internal fun Divider() = HorizontalDivider(color = Card2)

/**
 * Answer text that "prints" in: words arrive one after another, each popping in a little larger
 * or smaller and settling to normal size. Words with digits (IDs, numbers, dates, amounts) only
 * fade in, never resized. About one to one and a half seconds; plain text when motion is off.
 * The finished text is ordinary, selectable-size text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RevealText(text: String, animate: Boolean, onDone: () -> Unit) {
    val reduce = LocalReduceMotion.current
    var playing by remember(text) { mutableStateOf(animate && !reduce) }
    if (!playing) {
        Text(text, fontSize = 15.sp, lineHeight = 22.sp)
        return
    }
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    val step = (1100L / words.size.coerceAtLeast(1)).coerceIn(18L, 60L)
    val progress = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        progress.animateTo(words.size + 6f, tween(((words.size + 6) * step).toInt(), easing = LinearEasing))
        playing = false
        onDone()
    }
    // Each word gets its own fixed starting size so the line looks playful, not random each frame.
    val starts = remember(text) { words.mapIndexed { i, w -> if (w.any(Char::isDigit)) 1f else listOf(1.35f, 0.75f, 1.2f, 0.85f, 1.45f, 0.7f)[i % 6] } }
    FlowRow(
        Modifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        words.forEachIndexed { i, w ->
            val t = ((progress.value - i) / 6f).coerceIn(0f, 1f) // 0 = not yet, 1 = settled
            val eased = 1f - (1f - t) * (1f - t)
            Text(
                w, fontSize = 15.sp, lineHeight = 22.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = if (t == 0f) 0f else 0.25f + 0.75f * eased
                    val sc = starts[i] + (1f - starts[i]) * eased
                    scaleX = sc; scaleY = sc
                },
            )
        }
    }
}

