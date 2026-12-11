package app.smartconvo.ui

import android.Manifest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.smartconvo.engine.voice.VoiceSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * a scope card on top, a Chat / Speech switch, the conversation, and one input bar where typing
 * and the microphone both work at any time.
 *
 * Stability rules (the chat must never jump):
 * - The list is anchored to the bottom (reverse layout), so a growing answer, the keyboard opening or
 *   the input bar getting taller never moves what you are reading.
 * - It follows new messages only while you are at the bottom; scrolled up, a "latest" button appears.
 * - An answer "prints" inside its final layout (words fade in, nothing reflows when it finishes).
 * - Saved history reopens as plain text; only answers that arrive now play the reveal.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AskScreen(vm: AppViewModel, onOpenSource: (AnswerRecord) -> Unit) {
    val context = LocalContext.current
    val scopeKeyNow = scopeKey(vm.scope)
    var input by rememberSaveable(scopeKeyNow) { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var speakAnswers by rememberSaveable { mutableStateOf(false) }
    var choosingScope by remember { mutableStateOf(false) }
    var showingHistory by remember { mutableStateOf(false) }
    val speech = remember { SpeechInput(context) }
    var speaking by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) { speaking = it } }
    val voice = remember { VoiceSession() }
    var listenAfterSpeech by remember { mutableStateOf(false) }
    // Turns seen unanswered on this screen: only these reveal and are read aloud when the answer comes.
    val live = remember { mutableStateMapOf<Long, Boolean>() }
    DisposableEffect(Unit) { onDispose { speech.stop(); speaker.shutdown() } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val imeVisible = WindowInsets.isImeVisible
    val atLatest by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 48 } }
    val newest = vm.chat.lastOrNull()

    // Remember which turns are being answered now.
    LaunchedEffect(newest?.seq, newest?.state) { newest?.let { if (it.state == TurnState.THINKING) live[it.seq] = true } }
    // A question just sent (by typing or voice) always brings the conversation to the latest message.
    LaunchedEffect(vm.chat.size) { if (newest?.state == TurnState.THINKING) listState.animateScrollToItem(0) }
    // Slow answer in Speech mode: a short "Checking." so silence never feels like a dropped question.
    LaunchedEffect(newest?.seq, newest?.state, speakAnswers) {
        if (speakAnswers && newest?.state == TurnState.THINKING) {
            delay(VoiceSession.CHECKING_AFTER_MS)
            if (vm.chat.lastOrNull()?.state == TurnState.THINKING) speaker.cue(VoiceSession.CHECKING)
        }
    }
    // Read a fresh answer aloud in Speech mode, then keep listening (hands-free).
    LaunchedEffect(newest?.seq, newest?.state) {
        val t = newest ?: return@LaunchedEffect
        if (speakAnswers && t.state == TurnState.DONE && live[t.seq] == true && t.answer != null) {
            live[t.seq] = false
            speaker.speak(voice.speak(t.answer))
            listenAfterSpeech = true
        }
        if (t.state != TurnState.THINKING && live[t.seq] == true && !speakAnswers) live[t.seq] = false
    }

    fun handle(action: VoiceSession.Action) {
        when (action) {
            is VoiceSession.Action.Ask -> { vm.ask(action.question); input = "" }
            is VoiceSession.Action.Say -> { speaker.speak(action.text); listenAfterSpeech = action.thenListen }
            VoiceSession.Action.StopTalking -> { speaker.stop(); listenAfterSpeech = false }
            VoiceSession.Action.EndSession -> { speaker.stop(); listenAfterSpeech = false }
            VoiceSession.Action.GoBack -> { vm.forgetContext(); speaker.speak("Okay, starting fresh."); listenAfterSpeech = true }
        }
    }

    fun startListening() {
        speaker.stop() // never listen to our own voice
        listening = true; voiceNote = null
        speech.start(
            onPartial = { input = it },
            onResult = { text ->
                // Speech mode: commands and questions go straight through. Chat mode: the transcript waits for Send.
                if (speakAnswers) handle(voice.heard(text)) else { input = text; voiceNote = "Check the transcript, then send." }
            },
            onError = { voiceNote = it },
            onEnd = { listening = false },
            onSilence = if (speakAnswers) ({ handle(voice.onSilence()) }) else null,
        )
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else voiceNote = "Microphone permission was declined. You can still type questions."
    }
    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    // Hands-free: after we finish speaking, listen again.
    LaunchedEffect(speaking, listenAfterSpeech) {
        if (!speaking && listenAfterSpeech && speakAnswers && !listening) {
            listenAfterSpeech = false
            delay(250)
            if (speech.available && micAllowed()) startListening()
        }
    }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp)) {
        ScopeCard(vm, compact = imeVisible, onChoose = { choosingScope = true }, onHistory = { vm.loadHistory(); showingHistory = true }, modifier = Modifier.padding(top = 8.dp))
        AnimatedVisibility(!imeVisible, Modifier.align(Alignment.CenterHorizontally)) {
            ModeSwitch(speakAnswers, { on ->
                speakAnswers = on
                if (!on) { speaker.stop(); listenAfterSpeech = false }
                else if (!speaker.ready) voiceNote = "No voice is installed for reading answers. Add one in Settings › Text-to-speech."
                else if (!speaker.offlineVoice) voiceNote = "Your phone's voice needs the internet. Download an offline English voice in Settings › Text-to-speech."
            }, Modifier.padding(top = 14.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vm.chat.isEmpty()) EmptyChat(vm)
            else LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 6.dp), state = listState, reverseLayout = true,
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                // Newest first (the list is drawn from the bottom). A day divider sits above each day's first question.
                val turns = vm.chat.toList()
                for (i in turns.indices.reversed()) {
                    val turn = turns[i]
                    item(key = "t" + turn.seq, contentType = "turn") {
                        TurnView(
                            turn, onOpenSource, onSpeak = { speaker.speak(it) },
                            reveal = live[turn.seq] == true || (live.containsKey(turn.seq) && turn.state == TurnState.DONE && !speakAnswers && live[turn.seq] != false),
                            onRetry = { vm.retry(turn.seq) }, onAskAgain = { vm.ask(turn.question) },
                        )
                    }
                    val prev = turns.getOrNull(i - 1)
                    if (prev == null || dayOf(prev.askedAtMillis) != dayOf(turn.askedAtMillis)) {
                        item(key = "d" + turn.seq, contentType = "day") { DayDivider(turn.askedAtMillis) }
                    }
                }
            }
            // Scrolled up while chatting: one tap back to the latest message.
            androidx.compose.animation.AnimatedVisibility(
                !atLatest && vm.chat.isNotEmpty(), Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                enter = fadeIn(), exit = fadeOut(),
            ) {
                Row(
                    Modifier.clip(CircleShape).background(Card2).clickable { scope.launch { listState.animateScrollToItem(0) } }
                        .semantics { contentDescription = "Jump to latest"; role = Role.Button }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp), tint = TextHi)
                    Spacer(Modifier.width(4.dp))
                    Text("Latest", fontSize = 13.sp, color = TextHi)
                }
            }
        }
        voiceNote?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp, color = Yellow) }
        // One bar for both: type and send, or tap the microphone. It sits just above the floating navigation,
        // or just above the keyboard while typing (the navigation is under the keyboard then).
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = if (imeVisible) 8.dp else NAV_SPACE - 8.dp).navigationBarsPadding()
                .clip(RoundedCornerShape(24.dp)).background(Card).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // While an answer is being read aloud, the small mark becomes a stop button.
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                if (speaking) Box(
                    Modifier.size(28.dp).clip(CircleShape).background(Pill).clickable { speaker.stop(); listenAfterSpeech = false }
                        .semantics { contentDescription = "Stop speaking"; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Stop, null, Modifier.size(15.dp), tint = OnPill) }
                else Box(Modifier.size(18.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Pink, Blue))))
            }
            TextField(
                value = input, onValueChange = { if (speaking) speaker.stop(); input = it }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                placeholder = { Text(if (listening) "Listening…" else "Ask anything", color = Muted) }, maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (input.isNotBlank()) { vm.ask(input); input = ""; voiceNote = null } }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent, cursorColor = TextHi,
                ),
            )
            Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundAction(
                    if (listening) Icons.Default.Stop else Icons.Default.Mic, if (listening) "Stop listening" else "Ask by voice",
                    background = if (listening) Danger else Card2, tint = TextHi,
                ) {
                    if (listening) { speech.stop(); listening = false; listenAfterSpeech = false }
                    else if (!speech.available) voiceNote = "Speech recognition isn't available on this phone. You can type your question."
                    else if (micAllowed()) startListening()
                    else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
                Spacer(Modifier.width(6.dp))
                RoundAction(
                    Icons.AutoMirrored.Filled.Send, "Send question",
                    background = if (input.isNotBlank()) Pill else Card2, tint = if (input.isNotBlank()) OnPill else Muted, enabled = input.isNotBlank(),
                ) { vm.ask(input); input = ""; voiceNote = null }
            }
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
    if (showingHistory) {
        ModalBottomSheet(
            onDismissRequest = { showingHistory = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, shape = SHEET_SHAPE,
        ) {
            HistorySheet(vm, onOpen = { vm.chooseScope(it); showingHistory = false })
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
private fun ScopeCard(vm: AppViewModel, compact: Boolean, onChoose: () -> Unit, onHistory: () -> Unit, modifier: Modifier) {
    val shell = LocalShell.current
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Card).padding(horizontal = 18.dp, vertical = if (compact) 10.dp else 16.dp)) {
        // While typing, the card keeps only the scope line so the conversation keeps its room.
        AnimatedVisibility(!compact) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeviceChip(shell.deviceConnected, shell.onDevice)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallRound(Icons.Default.History, "Chat history", onHistory)
                        SmallRound(Icons.Default.SwapHoriz, "Switch mode", vm::switchMode)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onChoose)
                .semantics(mergeDescendants = true) { contentDescription = "Choose what to ask in" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(scopeAccent(vm.scope)), contentAlignment = Alignment.Center) {
                Icon(scopeIcon(vm.scope), null, Modifier.size(15.dp), tint = OnPill)
            }
            Spacer(Modifier.width(10.dp))
            Text(vm.scopeLabel(), fontSize = if (compact) 18.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ExpandMore, null, Modifier.size(22.dp), tint = Muted)
        }
        if (vm.scope is Scope.OneDocument || vm.scope is Scope.InFolder) {
            Spacer(Modifier.width(8.dp))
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

internal fun formatAccent(f: DocFormat): Color = when (f) {
    DocFormat.PDF -> Pink
    DocFormat.DOCX, DocFormat.ODT, DocFormat.EPUB -> Blue
    DocFormat.XLSX, DocFormat.ODS -> Green
    DocFormat.PPTX, DocFormat.ODP -> Yellow
    DocFormat.TXT -> Muted
}

internal fun formatTag(f: DocFormat): String = when (f) {
    DocFormat.PDF -> "PDF"; DocFormat.DOCX -> "DOC"; DocFormat.TXT -> "TXT"; DocFormat.XLSX -> "XLS"; DocFormat.PPTX -> "PPT"
    DocFormat.ODT -> "ODT"; DocFormat.ODS -> "ODS"; DocFormat.ODP -> "ODP"; DocFormat.EPUB -> "EPUB"
}

/** "12 pages", "3 sheets", "1 slide", "8 chapters". */
internal fun partCount(f: DocFormat, n: Int): String = if (n == 1) "1 ${partWord(f)}" else "$n ${partWord(f)}s"

/** "Page 3", "Slide 3", "Sheet 3", "Chapter 3". */
internal fun partLabel(f: DocFormat, n: Int): String = "${partWord(f).replaceFirstChar { it.uppercase() }} $n"

private fun partWord(f: DocFormat) = when (f) {
    DocFormat.XLSX, DocFormat.ODS -> "sheet"; DocFormat.PPTX, DocFormat.ODP -> "slide"; DocFormat.EPUB -> "chapter"; else -> "page"
}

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
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(
            if (vm.documents.isEmpty()) "Add a document to begin" else "What would you like to know?",
            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.riseIn(0),
        )
    }
}

/**
 * One question and its answer: the question in a bubble on the right with its time, the answer
 * beside a small mark. While answering, three soft dots hold the place (one line tall, so nothing
 * jumps); a failed answer offers Retry. Long-press the answer for Copy, Read aloud and Ask again.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TurnView(
    turn: ChatTurn, onOpenSource: (AnswerRecord) -> Unit, onSpeak: (String) -> Unit,
    reveal: Boolean = false, onRetry: () -> Unit = {}, onAskAgain: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Box(Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(Card2).padding(horizontal = 16.dp, vertical = 11.dp)) {
                Text(turn.question, fontSize = 15.sp, lineHeight = 21.sp)
            }
            Text(timeOf(turn.askedAtMillis), fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 3.dp, end = 6.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row {
            Box(Modifier.padding(top = 1.dp).size(24.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(Pink, Blue))))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val a = turn.answer
                if (turn.state == TurnState.THINKING) ThinkingDots()
                else if (turn.state == TurnState.FAILED || a == null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Couldn't answer this one.", fontSize = 15.sp, lineHeight = 22.sp, color = Muted)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Retry", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OnPill,
                            modifier = Modifier.clip(CircleShape).background(Pill).clickable(onClick = onRetry)
                                .semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                else {
                        Box(
                            Modifier.combinedClickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                                onClick = {}, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                                onLongClickLabel = "Answer actions",
                            ),
                        ) {
                            RevealText(a.display, reveal)
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Card2) {
                                DropdownMenuItem(text = { Text("Copy answer") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { copy(context, a.display); menu = false })
                                DropdownMenuItem(text = { Text("Read aloud") }, leadingIcon = { Icon(Icons.Default.VolumeUp, null) }, onClick = { onSpeak(VoiceSession.spoken(a.spokenText())); menu = false })
                                DropdownMenuItem(text = { Text("Ask again") }, leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { onAskAgain(); menu = false })
                            }
                        }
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
                        // Quiet actions under the answer: the source (tap for evidence) and one-tap copy.
                        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (a.citations.isNotEmpty() || a.calculation.isNotEmpty()) {
                                Row(
                                    Modifier.weight(1f, fill = false).clip(CircleShape).clickable { onOpenSource(a) }.padding(vertical = 6.dp, horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Default.Description, null, Modifier.size(12.dp), tint = Muted)
                                    Spacer(Modifier.width(4.dp))
                                    Text(sourceHint(a), fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(6.dp))
                            }
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).clickable { copy(context, a.display) }
                                    .semantics { contentDescription = "Copy answer"; role = Role.Button },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Default.ContentCopy, null, Modifier.size(13.dp), tint = Muted) }
                        }
                }
            }
        }
    }
}

/** Three soft dots, one text line tall, while the answer is being found. */
@Composable
private fun ThinkingDots() {
    val reduce = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "thinking")
    val phase by t.animateFloat(0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "phase")
    Row(
        Modifier.height(22.dp).semantics { contentDescription = "Finding the answer" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(3) { i ->
            val d = ((phase - i + 3f) % 3f)
            val a = if (reduce) 0.6f else (0.3f + 0.7f * (1f - (d.coerceAtMost(1.5f) / 1.5f)))
            Box(Modifier.size(7.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(TextHi))
        }
    }
}

@Composable
private fun DayDivider(millis: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = Card2)
        Text(dayLabel(millis), fontSize = 11.sp, color = Muted, modifier = Modifier.padding(horizontal = 10.dp))
        HorizontalDivider(Modifier.weight(1f), color = Card2)
    }
}

/** Past chats in this profile: where they were asked, the last question and when. Tap to reopen; clear one. */
@Composable
private fun HistorySheet(vm: AppViewModel, onOpen: (Scope) -> Unit) {
    var confirm by remember { mutableStateOf<Pair<Scope, Int>?>(null) }
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        item {
            Text("Chat history", Modifier.padding(start = 24.dp, bottom = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        if (vm.history.isEmpty()) item {
            Text("No saved chats yet.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp), fontSize = 14.sp, color = Muted)
        }
        items(vm.history, key = { it.scopeKey }) { h ->
            val s = scopeOfKey(h.scopeKey) ?: return@items
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(s) }.padding(start = 24.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(if (s == vm.scope) Pill else Card2), contentAlignment = Alignment.Center) {
                    Icon(scopeIcon(s), null, Modifier.size(20.dp), tint = if (s == vm.scope) OnPill else Muted)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(vm.scopeLabel(s), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(h.lastQuestion, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Text(dayLabel(h.lastAtMillis), fontSize = 11.sp, color = Muted)
                IconButton(onClick = { confirm = s to h.turns }) { Icon(Icons.Default.DeleteOutline, "Clear chat", tint = Muted) }
            }
        }
    }
    confirm?.let { (s, n) ->
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = Card,
            title = { Text("Clear this chat?") },
            text = { Text("This deletes ${if (n == 1) "1 question" else "$n questions"} and answers in ${vm.scopeLabel(s)}. Your documents stay.") },
            confirmButton = { TextButton(onClick = { vm.clearChat(s); confirm = null }) { Text("Clear chat", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Keep") } },
        )
    }
}

private fun dayOf(millis: Long): Long {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(java.util.Calendar.YEAR) * 1000L + c.get(java.util.Calendar.DAY_OF_YEAR)
}

private fun dayLabel(millis: Long): String {
    val today = dayOf(System.currentTimeMillis())
    val yesterday = dayOf(System.currentTimeMillis() - 86_400_000L)
    return when (dayOf(millis)) {
        today -> "Today"
        yesterday -> "Yesterday"
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(millis))
    }
}

private fun timeOf(millis: Long): String = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(millis))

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
 * Answer text that "prints" in: words appear one after another and fade up to full colour, inside
 * the answer's final layout, so lines never reflow and the list never jumps when it finishes.
 * About one second; plain text when motion is off. Screen readers get the whole answer at once.
 */
@Composable
private fun RevealText(text: String, animate: Boolean) {
    val reduce = LocalReduceMotion.current
    val words = remember(text) { Regex("\\S+").findAll(text).map { it.range }.toList() }
    val progress = remember(text) { Animatable(if (animate && !reduce) 0f else words.size + 4f) }
    LaunchedEffect(text, animate) {
        if (animate && !reduce && progress.value < words.size + 4f) {
            val step = (1000L / words.size.coerceAtLeast(1)).coerceIn(16L, 55L)
            progress.animateTo(words.size + 4f, tween(((words.size + 4) * step).toInt(), easing = LinearEasing))
        }
    }
    val done = progress.value >= words.size + 4f
    if (done) { Text(text, fontSize = 15.sp, lineHeight = 22.sp); return }
    val shown = buildAnnotatedString {
        append(text)
        // Words not yet "printed" are transparent; the last few fade in. Spaces and layout stay as final.
        words.forEachIndexed { i, r ->
            val t = ((progress.value - i) / 4f).coerceIn(0f, 1f)
            if (t < 1f) addStyle(SpanStyle(color = TextHi.copy(alpha = t)), r.first, r.last + 1)
        }
    }
    Text(shown, fontSize = 15.sp, lineHeight = 22.sp, color = TextHi, modifier = Modifier.clearAndSetSemantics { this.text = AnnotatedString(text) })
}
