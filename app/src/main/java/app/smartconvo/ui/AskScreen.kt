package app.smartconvo.ui

import app.smartconvo.engine.library.Mentions
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.foundation.indication
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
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
 * a flat header (history, where you are asking, settings), the conversation, and one message box where
 * typing and the microphone both work at any time. Work in progress shows as a progress card under the header.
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
fun AskScreen(
    vm: AppViewModel, docId: String?, onOpenSource: (AnswerRecord) -> Unit, active: Boolean = true,
    /** A stack's chat (Glacier "Stack chat"): asks across the stack; [focusDoc] is the reference chosen in its strip. */
    stackId: String? = null, focusDoc: String? = null,
    /** Inside a file or stack place, which draws the header and the Talk | Chat tabs itself. */
    embedded: Boolean = false,
    /** The dore chat opened as a page from Home's chat button: shows a back arrow. */
    onBack: (() -> Unit)? = null,
) {
    val home = docId == null && stackId == null
    val context = LocalContext.current
    val nav = LocalNav.current
    // Home asks the whole library; a document's chat asks only that file. Set once this screen is the one shown
    // (not while a back gesture is only previewing it).
    LaunchedEffect(docId, stackId, active) { if (active) vm.chooseScope(stackId?.let { Scope.InFolder(it) } ?: docId?.let { Scope.OneDocument(it) } ?: Scope.All) }
    val scopeKeyNow = scopeKey(vm.scope)
    // Home: the file or stack picked with @ or # for the next question, shown as a chip in the bar.
    var target by remember { mutableStateOf<Scope?>(null) }
    LaunchedEffect(vm.pendingTarget, active) { if (home && active) vm.pendingTarget?.let { target = it; vm.pendingTarget = null } }
    var checking by remember { mutableStateOf<ChatTurn?>(null) }
    var reporting by remember { mutableStateOf<ChatTurn?>(null) }
    // Text typed before an @ or # pick moves with it to the newly chosen file or stack.
    var carry by remember { mutableStateOf("") }
    var input by rememberSaveable(scopeKeyNow) { mutableStateOf(carry.also { carry = "" }) }
    var listening by remember { mutableStateOf(false) }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    // No mode switch: asking by voice starts a hands-free spoken conversation (answers read aloud, then it
    // listens again); typing switches back to text replies.
    var speakAnswers by rememberSaveable { mutableStateOf(false) }
    var showingHistory by remember { mutableStateOf(false) }
    val speech = remember { SpeechInput(context) }
    var speaking by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) { speaking = it } }
    val voice = remember { VoiceSession() }
    var listenAfterSpeech by remember { mutableStateOf(false) }
    // Turns asked during this visit: only these light the page, reveal and are read aloud when the answer comes.
    val live = remember { mutableStateMapOf<Long, Boolean>() }
    val openedAt = remember { System.currentTimeMillis() } // a turn's seq is the time it was asked
    DisposableEffect(Unit) { onDispose { speech.stop(); speaker.shutdown() } }
    // Chat answers read aloud use the same speed, language and voice as Talk (Settings → Answers and voice).
    LaunchedEffect(vm.speechRate) { speaker.rate = vm.speechRate }
    LaunchedEffect(vm.pronunciations) { speaker.say = vm.pronunciations }
    LaunchedEffect(vm.voiceLanguage, vm.voiceName) { kotlinx.coroutines.delay(400); speaker.language(vm.voiceLanguage); speaker.useVoice(vm.voiceName) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val imeVisible = WindowInsets.isImeVisible
    val atLatest by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 48 } }
    val newest = vm.chat.lastOrNull()

    // Remember which turns belong to this visit. A quick answer can be done before this screen ever draws it
    // thinking, so a turn asked since the screen opened counts too.
    LaunchedEffect(newest?.seq, newest?.state) {
        newest?.let { if (it.state == TurnState.THINKING || (it.seq >= openedAt && it.seq !in live)) live[it.seq] = true }
    }
    // A question just sent (by typing or voice) always brings the conversation to the latest message.
    // The list otherwise stays on the message it was showing, so a quick answer would arrive out of sight.
    LaunchedEffect(vm.chat.size) { if (newest != null && (newest.state == TurnState.THINKING || newest.seq >= openedAt)) listState.animateScrollToItem(0) }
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
            onEnd = { listening = false; micLevel = 0f },
            onSilence = if (speakAnswers) ({ handle(voice.onSilence()) }) else null,
            onLevel = { micLevel = it },
            language = vm.voiceLanguage,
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

    // Back from DoRe leaves the app, like any home tab; My Space and Community come back here first.
    // Home with nothing asked yet: the panorama (kit screen 01) fills the top, the greeting sits where it fades.
    val panorama = home && vm.chat.isEmpty() && !imeVisible
    // The scene follows the phone's clock: checked each minute, so morning turns to afternoon while Home is open.
    val hour by androidx.compose.runtime.produceState(Hour.now()) { while (true) { kotlinx.coroutines.delay(60_000); value = Hour.now() } }
    Box(Modifier.fillMaxSize()) {
    if (panorama) Scene(hour, Modifier.fillMaxWidth().fillMaxHeight(0.6f), active = active)
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(horizontal = 12.dp)) {
        if (home) HomeHeader(vm, onHistory = { vm.loadHistory(); showingHistory = true }, overScene = panorama, onBack = onBack)
        else if (!embedded && docId != null) { DocHeader(vm, docId); if (TALK_ENABLED) ChatTalkSwitch { nav.push(Dest.Talk(docId)) } }
        // Spotlight: the answer whose source is lit behind the chat; the latest until another is tapped.
        var spotSeq by remember(docId) { mutableStateOf<Long?>(null) }
        // A single file's chat reads like a messenger. Spotlight only where it can draw the page (a kept PDF); other
        // files never try and show page, paragraph and line under each answer instead.
        val single = docId != null && stackId == null && !home
        val canSpot = single && remember(docId, vm.documents) { spotlightPossible(vm, docId!!) }
        val spotOn = canSpot && vm.spotlight
        // The page is sized once from the tallest the chat area has been (keyboard closed), so it never resizes.
        var stagePx by remember(docId) { mutableIntStateOf(0) }
        val doneTurns = vm.chat.filter { it.state == TurnState.DONE && it.answer != null }
        val shown = doneTurns.firstOrNull { it.seq == spotSeq } ?: doneTurns.lastOrNull { live.containsKey(it.seq) } // opening a chat again is a new visit: the page stays blurred until the next answer
        val lit = spotOn && remember(shown?.seq, shown?.answer, vm.documents) { spotlightLit(vm, docId!!, shown?.answer) }
        val density = LocalDensity.current
        // Messages fade out completely before they reach the lit passage, and come back as you scroll down.
        val fadeTarget = if (!lit || stagePx == 0) 0f else stagePx * (if (imeVisible) KEYBOARD_Y else RESTING_Y) + with(density) { (SPOT_HALF_BAND + 10.dp).toPx() }
        val fadeA by animateFloatAsState(fadeTarget, tween(300), label = "fade")
        val fadeB = fadeA + with(density) { 70.dp.toPx() }
        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { if (it.height > stagePx) stagePx = it.height }) {
            // Kept loaded whenever the file can have one, so turning Spotlight back on shows the page at once.
            if (canSpot) SpotlightBackdrop(
                vm, docId!!, shown?.answer, keyboard = imeVisible, stageHeightPx = stagePx, visible = spotOn,
                modifier = Modifier.align(Alignment.TopCenter).wrapContentHeight(Alignment.Top, unbounded = true),
            )
            if (vm.chat.isEmpty()) { if (home) Greeting(vm, hour) else ChatIntro(vm, docId, stackId) { q -> vm.ask(q, focusDoc?.let { Scope.OneDocument(it) }) } }
            else LazyColumn(
                Modifier.fillMaxSize().then(
                    if (fadeA > 0f) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                        drawContent()
                        val h = size.height
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent, (fadeA / h).coerceIn(0f, 1f) to Color.Transparent,
                                ((fadeA + fadeB) / 2f / h).coerceIn(0f, 1f) to Color.Black.copy(alpha = 0.35f), (fadeB / h).coerceIn(0f, 1f) to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    } else Modifier,
                ).padding(horizontal = 6.dp), state = listState, reverseLayout = true,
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
                            onRetry = { live[turn.seq] = true; vm.retry(turn.seq) }, onAskAgain = { vm.ask(turn.question, turn.target) },
                            onSpot = if (spotOn) ({ spotSeq = turn.seq; vm.track(app.smartconvo.communities.Event.SPOTLIGHT_ANSWER) }) else null,
                            onShowPage = { a -> SourceJump.open(vm, nav, context, a) },
                            onCheck = { checking = turn }, onReport = { reporting = turn },
                            footer = { a -> app.smartconvo.communities.CommunitiesEntry.AnswerFooter(vm, turn.question, a) },
                            bubble = single, lit = lit && turn.seq == shown?.seq, overPage = spotOn,
                            showSource = !single || !spotOn || vm.showWherePref, whereOnly = single, folded = stackId != null,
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
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Bar).border(1.dp, Line, CircleShape)
                        .clickable { scope.launch { listState.animateScrollToItem(0) } }
                        .semantics { contentDescription = "Jump to latest"; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) { Icon(kit(app.smartconvo.R.drawable.nk_down), null, Modifier.size(18.dp), tint = TextHi) }
            }
        }
        voiceNote?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp, color = Muted) }
        // The message box: one rounded box with the text on top and the actions under it ("+" to add documents
        // on the left; the microphone and one round dark send button on the right, which stops the voice while
        // an answer is being read aloud).
        val shell = LocalShell.current
        val sendHaptics = LocalHapticFeedback.current
        fun send() { if (input.isNotBlank()) { sendHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.ask(input, target ?: focusDoc?.let { Scope.OneDocument(it) }); input = ""; target = null; voiceNote = null } }
        // Home only: @ (a file, by nickname or name) or # (a stack) just typed shows suggestions above the bar.
        // Inside a document's chat there is nothing to pick: it already asks that file.
        val token = remember(input, home) { if (home) Mentions.active(input) else null }
        val suggestions = remember(token, vm.documents, vm.folders, vm.nicknames) { token?.let { vm.mentionSuggestions(it) }.orEmpty() }
        fun pickedTarget(t: Scope) { target = t }
        fun pick(target: Scope) {
            val t = token ?: return
            sendHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            input = Mentions.remove(input, t)
            pickedTarget(target)
        }
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = if (imeVisible) 8.dp else (if (embedded) 14.dp else NAV_SPACE - 8.dp) + (if (home) LocalDockSpace.current else 0.dp)).navigationBarsPadding()) {
            if (token != null) MentionList(token.sigil, suggestions, type = { t -> (t as? Scope.OneDocument)?.let { d -> vm.document(d.docId)?.format?.let(::formatTag) } ?: (t as? Scope.InFolder)?.let { "STACK" } }, onPick = ::pick)
            target?.let { t -> if (token == null) ScopeChip(vm.mentionLabel(t) ?: "", t is Scope.InFolder) { target = null } }
            val askHint = stackId?.let { id -> val n = vm.folders.firstOrNull { it.id == id }?.docIds?.size ?: 0; if (n == 2) "Ask both files" else if (n > 2) "Ask all $n files" else null } ?: "Ask this file"
            // The message bar: one slim row, like any chat app: add, the text, voice, send.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp))
                    .padding(start = 6.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (home) RoundAction(ImageVector.vectorResource(app.smartconvo.R.drawable.nk_plus), "Add a file", background = Color.Transparent, tint = Muted, size = 48.dp) { shell.onAdd() }
                else Spacer(Modifier.width(12.dp))
                // Tapping dore in the dock while already on dore puts the cursor here (kit Dock).
                val composer = remember { androidx.compose.ui.focus.FocusRequester() }
                val focusTick = LocalComposerFocus.current.intValue
                LaunchedEffect(focusTick) { if (focusTick > 0 && home && active) runCatching { composer.requestFocus() } }
                TextField(
                    value = input, onValueChange = { if (speaking) speaker.stop(); if (speakAnswers) { speakAnswers = false; listenAfterSpeech = false }; input = it },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).focusRequester(composer),
                    placeholder = { Text(if (listening) "Listening…" else if (!home) askHint else "Ask dore, or type / for a file", color = Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent, cursorColor = TextHi,
                    ),
                )
                if (listening) { MicWave(micLevel); Spacer(Modifier.width(4.dp)) }
                // Home: the file icon opens the document picker (it types "/").
                if (home && input.isBlank() && !listening) RoundAction(
                    ImageVector.vectorResource(app.smartconvo.R.drawable.nk_file), "Choose a document", background = Color.Transparent, tint = Muted, size = 44.dp,
                ) { input = "/"; runCatching { composer.requestFocus() } }
                // Mic: dictation, on Home and in a file's or stack's chat. What you say is typed into the box; you check
                // it, then send. While listening it turns into a red stop button.
                if (input.isBlank() || listening) RoundAction(
                    if (listening) Icons.Default.Stop else ImageVector.vectorResource(app.smartconvo.R.drawable.nk_mic), if (listening) "Stop dictating" else "Dictate: type by voice",
                    background = if (listening) Danger else Color.Transparent, tint = if (listening) Color.White else TextHi, size = 48.dp,
                ) {
                    if (listening) { speech.stop(); listening = false; listenAfterSpeech = false }
                    else if (!speech.available) voiceNote = "Speech recognition isn't available on this phone. You can type your question."
                    else { speakAnswers = false; if (micAllowed()) startListening() else micPermission.launch(Manifest.permission.RECORD_AUDIO) }
                }
                // Typing turns the right end into Send. Talk to dore is hidden for now (TALK_ENABLED): Chat is the one screen.
                if (input.isNotBlank() || (!home && !listening)) RoundAction(ImageVector.vectorResource(app.smartconvo.R.drawable.nk_up), "Send question", background = Pill, tint = OnPill, size = 48.dp, enabled = input.isNotBlank()) { send() }
                else if (TALK_ENABLED && !listening) { Spacer(Modifier.width(4.dp)); TalkPill(vm, onTalk = { nav.push(Dest.Talk(null)) }) }
            }
        }
    }
    }
    checking?.let { t -> AnswerCheckSheet(vm, t, onClose = { checking = null }) }
    reporting?.let { t -> AnswerCheckSheet(vm, t, onClose = { reporting = null }, reportOnly = true) }
    if (showingHistory) {
        Panel(
            onDismissRequest = { showingHistory = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            HistorySheet(vm, onOpen = { s ->
                showingHistory = false
                when (s) {
                    is Scope.OneDocument -> nav.push(Dest.DocChat(s.docId))
                    // A stack opens as its own page (with back to Home), not in place of Home's chat.
                    is Scope.InFolder -> nav.push(Dest.StackChat(s.folderId))
                    else -> vm.chooseScope(s)
                }
            }, onNew = { vm.newChat(); input = ""; showingHistory = false })
        }
    }
}

/** Files (@) or stacks (#) matching what is typed after the sign; a tap asks in that one. */
@Composable
private fun MentionList(sigil: Char, items: List<Pair<Scope, app.smartconvo.engine.library.Mentions.Candidate>>, type: (Scope) -> String?, onPick: (Scope) -> Unit) {
    // Glacier 02: a raised card over the page, one row per file (file icon, name, type) or stack.
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp)
            .shadow(16.dp, RoundedCornerShape(22.dp), ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
            .clip(RoundedCornerShape(22.dp)).background(Card).padding(vertical = 10.dp),
    ) {
        if (items.isEmpty()) Text(
            if (sigil == '/') "No file matches. Give files a short name in My Space." else "No tag matches.",
            fontSize = 13.sp, color = Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
        items.forEach { (target, c) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable(label = c.label) { onPick(target) }.padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(kit(if (target is Scope.InFolder) app.smartconvo.R.drawable.nk_stack else app.smartconvo.R.drawable.nk_file), null, Modifier.size(20.dp), tint = Pill)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text((if (sigil == '/') "/" else "#") + c.label, fontFamily = Serif, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    c.detail?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                type(target)?.let { Text(it, fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp)) }
            }
        }
    }
}

/** What the question is about (a file or a stack); the cross goes back to all documents. */
@Composable
private fun ScopeChip(label: String, stack: Boolean, onClear: () -> Unit) {
    // The whole chip clears it, inside a touch area at least 48 dp tall (the cross alone was 28 dp, easy to miss).
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.padding(start = 4.dp).minimumInteractiveComponentSize().clickable(source, indication = null, onClick = onClear)
            .semantics(mergeDescendants = true) { contentDescription = "Ask all documents"; role = Role.Button },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.clip(CircleShape).border(0.5.dp, Line, CircleShape).background(Bar)
                .indication(source, androidx.compose.material3.ripple())
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text((if (stack) "#" else "/") + label, color = GoldText, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp))
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { Icon(kit(app.smartconvo.R.drawable.nk_close), null, Modifier.size(14.dp), tint = Muted) }
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, description: String, background: Color, tint: Color, enabled: Boolean = true, size: Dp = 48.dp, outlined: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(background).then(if (outlined) Modifier.border(1.dp, Line, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(22.dp), tint = tint) }
}

internal fun formatTag(f: DocFormat): String = when (f) {
    DocFormat.PDF -> "PDF"; DocFormat.DOCX -> "DOC"; DocFormat.TXT -> "TXT"; DocFormat.XLSX -> "XLS"; DocFormat.PPTX -> "PPT"
    DocFormat.ODT -> "ODT"; DocFormat.ODS -> "ODS"; DocFormat.ODP -> "ODP"; DocFormat.EPUB -> "EPUB"
    DocFormat.RTF -> "RTF"; DocFormat.DOC -> "DOC"; DocFormat.XLS -> "XLS"; DocFormat.PPT -> "PPT"
}

/** "12 pages", "3 sheets", "1 slide", "8 chapters". */
internal fun partCount(f: DocFormat, n: Int): String = if (n == 1) "1 ${partWord(f)}" else "$n ${partWord(f)}s"

/** "Page 3", "Slide 3", "Sheet 3", "Chapter 3". */
internal fun partLabel(f: DocFormat, n: Int): String = "${partWord(f).replaceFirstChar { it.uppercase() }} $n"

private fun partWord(f: DocFormat) = when (f) {
    DocFormat.XLSX, DocFormat.XLS, DocFormat.ODS -> "sheet"; DocFormat.PPTX, DocFormat.PPT, DocFormat.ODP -> "slide"; DocFormat.EPUB -> "chapter"; else -> "page"
}

@Composable
private fun scopeIcon(s: Scope): ImageVector = when (s) {
    Scope.All, Scope.Loose -> kit(app.smartconvo.R.drawable.nk_book)
    is Scope.InFolder -> kit(app.smartconvo.R.drawable.nk_folder)
    is Scope.OneDocument -> kit(app.smartconvo.R.drawable.nk_file)
}

internal fun countLabel(n: Int) = if (n == 1) "1 file" else "$n files"

/**
 * One question and its answer: the question in a soft grey bubble on the right with its time, the answer
 * as plain full-width text. While answering, three soft dots hold the place (one line tall, so nothing
 * jumps); a failed answer offers Retry. Long-press the answer for Copy, Read aloud and Ask again.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TurnView(
    turn: ChatTurn, onOpenSource: (AnswerRecord) -> Unit, onSpeak: (String) -> Unit,
    reveal: Boolean = false, onRetry: () -> Unit = {}, onAskAgain: () -> Unit = {},
    onShowPage: (AnswerRecord) -> Unit = {}, onCheck: () -> Unit = {}, onReport: () -> Unit = {},
    footer: @Composable (AnswerRecord) -> Unit = {},
    /** Spotlight: tapping the answer lights its source behind the chat (single-file chat only). */
    onSpot: (() -> Unit)? = null,
    /** A single file's chat: the answer in a bubble, like a messenger. */
    bubble: Boolean = false,
    /** This answer's passage is the one lit behind the chat: a gold edge and a quiet line say so. */
    lit: Boolean = false,
    /** The bubble sits over the Spotlight page: slightly see-through so the page reads as one surface. */
    overPage: Boolean = false,
    /** Where it came from, under the answer (Chat view setting). */
    showSource: Boolean = true,
    /** In a single file's chat the file name is the title already: show only page, paragraph and lines. */
    whereOnly: Boolean = false,
    /** A tag's chat: one line ("2 files") that folds open to each file, where in it, and the words. */
    folded: Boolean = false,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Column(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp)).background(Card2).padding(horizontal = 16.dp, vertical = 12.dp)) {
                // Home: the file it was asked in ("@bank"), as a small gold tag over the question.
                turn.mention?.let { m -> Text((if (turn.target is Scope.InFolder) "#" else "/") + m, fontSize = 12.sp, color = GoldText, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 2.dp)) }
                Text(turn.question, fontSize = MotionGate.chat.textSp.sp, lineHeight = (MotionGate.chat.textSp * 1.45f).sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(horizontal = 4.dp)) {
            val bubbleShape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp)
            val gold = Gold
            Column(
                if (bubble && turn.state == TurnState.DONE && turn.answer != null) Modifier.weight(1f, fill = false).widthIn(max = 340.dp).clip(bubbleShape)
                    .background(if (overPage) Card.copy(alpha = 0.92f) else Card).border(1.dp, Line, bubbleShape)
                    .drawBehind { if (lit) drawRect(gold, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
                    .padding(start = 14.dp, end = 13.dp, top = 10.dp, bottom = 10.dp)
                else Modifier.weight(1f),
            ) {
                val a = turn.answer
                if (turn.state == TurnState.THINKING) ThinkingDots()
                else if (turn.state == TurnState.FAILED || a == null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Couldn't answer this one.", fontSize = 15.sp, lineHeight = 22.sp, color = Muted)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Retry", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OnPill,
                            modifier = Modifier.clip(CircleShape).background(Pill).pressable(onClick = onRetry)
                                .semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                else {
                        // Kit: a small amber "dore" over each answer.
                        if (!bubble) BrandMark(19f, Modifier.padding(bottom = 6.dp))
                        Box(
                            Modifier.combinedClickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                                onClick = { onSpot?.invoke() }, onClickLabel = if (onSpot != null) "Show its source behind the chat" else null,
                                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                                onLongClickLabel = "Answer actions",
                            ),
                        ) {
                            RevealText(keepTogether(a.display), reveal)
                            // Long-press: Copy, Read aloud, Show page, then "Did I make a mistake?" and Report.
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Card2) {
                                // Kit 21: kit icons in amber, the two checks under a hairline.
                                @Composable fun icon(id: Int, tint: Color = GoldText) = Icon(ImageVector.vectorResource(id), null, Modifier.size(20.dp), tint = tint)
                                DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { icon(app.smartconvo.R.drawable.nk_copy) }, onClick = { copy(context, a.display); menu = false })
                                if (a.isIdentifier && a.rawValue != null) {
                                    DropdownMenuItem(text = { Text("Copy ${a.rawValue}") }, leadingIcon = { icon(app.smartconvo.R.drawable.nk_copy) }, onClick = { copy(context, a.rawValue!!); menu = false })
                                    a.spelledValue?.let { sp -> DropdownMenuItem(text = { Text("Spell it out") }, leadingIcon = { icon(app.smartconvo.R.drawable.nk_speaker) }, onClick = { onSpeak(sp); menu = false }) }
                                }
                                DropdownMenuItem(text = { Text("Read aloud") }, leadingIcon = { icon(app.smartconvo.R.drawable.nk_wave) }, onClick = { onSpeak(VoiceSession.spoken(app.smartconvo.engine.qa.ChatMessages.answer(a).spoken)); menu = false })
                                a.citations.firstOrNull()?.let { c ->
                                    DropdownMenuItem(text = { Text(c.locator.page?.let { "Show page $it" } ?: "Show in document") }, leadingIcon = { icon(app.smartconvo.R.drawable.nk_file) }, onClick = { onShowPage(a); menu = false })
                                }
                                DropdownMenuItem(text = { Text("Share") }, leadingIcon = { icon(app.smartconvo.R.drawable.nk_forward) }, onClick = { share(context, a.display); menu = false })
                                HorizontalDivider(color = Line)
                                DropdownMenuItem(
                                    text = { Column { Text("Did I make a mistake?"); Text("dore checks again and shows what it found", fontSize = 12.sp, color = Muted) } },
                                    leadingIcon = { icon(app.smartconvo.R.drawable.nk_help) }, onClick = { onCheck(); menu = false },
                                )
                                DropdownMenuItem(
                                    text = { Column { Text("Report this answer", color = Danger); Text("Sends the question and answer for review", fontSize = 12.sp, color = Muted) } },
                                    leadingIcon = { icon(app.smartconvo.R.drawable.nk_flag, Danger) }, onClick = { onReport(); menu = false },
                                )
                            }
                        }
                        if (lit) Text("Lit on the page behind", fontSize = 12.sp, color = GoldText, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        if (a.confidence == app.smartconvo.engine.Confidence.UNSURE) {
                            val page = a.citations.firstOrNull()?.locator?.page
                            Text(
                                "Not sure · " + (page?.let { "check page $it" } ?: "check the source"), fontSize = 12.sp, color = GoldText,
                                modifier = Modifier.padding(top = 10.dp).clip(CircleShape).background(GoldText.copy(alpha = 0.12f))
                                    .border(0.5.dp, GoldText.copy(alpha = 0.5f), CircleShape).pressable(label = "Show the page") { onShowPage(a) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        if (a.options.isNotEmpty() && a.outcome == Outcome.CLARIFICATION) {
                            Text("Reply with one of: ${a.options.joinToString(" · ")}", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                        }
                        // Under the answer only the source hint (tap for the evidence). Copy, Share, Read aloud and Ask
                        // again live in the long-press menu, so the chat stays clean.
                        // The source as one quiet capsule: a hairline, a small page mark and the source in gold words.
                        // Kit: the source as a card under the answer: where it is, and the words it came from on the warm tint.
                        if (showSource && folded && a.citations.isNotEmpty()) FoldedSources(a, onOpenSource)
                        else if (showSource && whereOnly && a.citations.isNotEmpty()) Row(
                            Modifier.padding(top = 10.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, Line, RoundedCornerShape(9.dp))
                                .pressable(label = "Show the source") { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenSource(a) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(app.smartconvo.R.drawable.nk_file), null, Modifier.size(14.dp), tint = Muted)
                            Spacer(Modifier.width(6.dp))
                            Text(whereOf(a), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        else if (showSource && (a.citations.isNotEmpty() || a.calculation.isNotEmpty())) Column(
                            Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card)
                                .border(1.dp, Line, RoundedCornerShape(18.dp))
                                .pressable(label = "Show the source") { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenSource(a) }
                                .padding(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(app.smartconvo.R.drawable.nk_file), null, Modifier.size(18.dp), tint = Muted)
                                Spacer(Modifier.width(8.dp))
                                Text(sourceHint(a), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(painterResource(app.smartconvo.R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
                            }
                            a.citations.firstOrNull()?.spanText?.takeIf { it.isNotBlank() && it.length <= 160 }?.let { span ->
                                Text(
                                    span, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldText, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Tint).padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                        footer(a)
                }
            }
        }
    }
}

/** The sources of an answer from several files, folded into one line (Bru, 22 Dec). A row opens its place in the file. */
@Composable
private fun FoldedSources(a: AnswerRecord, onOpenSource: (AnswerRecord) -> Unit) {
    var open by remember(a) { mutableStateOf(false) }
    val reduce = LocalReduceMotion.current
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(if (reduce) 0 else 300, easing = Motion.Sheet), label = "fold")
    val files = a.citations.map { it.docId }.distinct().size
    Column(Modifier.padding(top = 4.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).pressable(label = if (open) "Hide where this came from" else "Show where this came from") { open = !open }.heightIn(min = 44.dp).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (files == 1) displayTitle(a.citations.first().docName) else "$files files", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Muted, modifier = Modifier.weight(1f, fill = false))
            Icon(painterResource(app.smartconvo.R.drawable.nk_down), null, Modifier.padding(start = 5.dp).size(15.dp).graphicsLayer { rotationZ = turn }, tint = Muted)
        }
        androidx.compose.animation.AnimatedVisibility(
            open,
            enter = androidx.compose.animation.expandVertically(tween(if (reduce) 0 else 300, easing = Motion.Sheet), expandFrom = Alignment.Top) + fadeIn(tween(if (reduce) 0 else 180, 80)),
            exit = androidx.compose.animation.shrinkVertically(tween(if (reduce) 0 else 220, easing = Motion.Sheet), shrinkTowards = Alignment.Top) + fadeOut(tween(if (reduce) 0 else 90)),
        ) {
            Column {
                a.citations.distinctBy { it.docId to it.blockOrdinal }.forEach { c ->
                    HorizontalDivider(color = Line)
                    Column(Modifier.fillMaxWidth().pressable(label = "Open ${displayTitle(c.docName)}") { onOpenSource(a.copy(citations = listOf(c) + (a.citations - c))) }.padding(vertical = 8.dp)) {
                        Text(displayTitle(c.docName), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                        c.locator.describe().takeIf { it.isNotBlank() }?.let { Text(it.split(", ").joinToString(" · ").replaceFirstChar { x -> x.uppercase() }, fontSize = 13.sp, color = Muted) }
                        c.spanText.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, lineHeight = 18.sp, color = TextHi, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(4.dp)).background(Gold.copy(alpha = 0.22f)).padding(horizontal = 4.dp, vertical = 1.dp)) }
                    }
                }
            }
        }
    }
}

/** Hands the answer text to the phone's share sheet (WhatsApp, mail, notes…). Only the text, never the file. */
private fun share(context: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
    context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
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

/** The side menu: New chat, then past chats in this profile (one per place: where, last question, when). Tap to reopen; clear one. */
@Composable
private fun HistorySheet(vm: AppViewModel, onOpen: (Scope) -> Unit, onNew: () -> Unit) {
    var confirm by remember { mutableStateOf<Pair<Scope, Int>?>(null) }
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        item {
            Text("Chats", Modifier.padding(start = 24.dp, bottom = 8.dp), style = Type.title)
        }
        item {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onNew).semantics(mergeDescendants = true) { role = Role.Button }
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Pill), contentAlignment = Alignment.Center) {
                    Icon(kit(app.smartconvo.R.drawable.nk_plus), null, Modifier.size(20.dp), tint = OnPill)
                }
                Spacer(Modifier.width(14.dp))
                Text("New chat", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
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
                IconButton(onClick = { confirm = s to h.turns }) { Icon(kit(app.smartconvo.R.drawable.nk_trash), "Clear chat", tint = Muted) }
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

internal fun dayLabel(millis: Long): String {
    val today = dayOf(System.currentTimeMillis())
    val yesterday = dayOf(System.currentTimeMillis() - 86_400_000L)
    return when (dayOf(millis)) {
        today -> "Today"
        yesterday -> "Yesterday"
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(millis))
    }
}

/** "Leave Policy · p. 2 · +1" or "Show calculation": a hint, not part of the answer. */
/** Where in the file an answer came from, without the file's name: "Page 2 · paragraph 4 · lines 7–8". */
internal fun whereOf(a: AnswerRecord): String {
    val c = a.citations.firstOrNull() ?: return sourceHint(a)
    return c.locator.describe().split(", ").filter { it.isNotBlank() }.joinToString(" · ").replaceFirstChar { it.uppercase() }.ifBlank { "Show the source" }
}

internal fun sourceHint(a: AnswerRecord): String =
    app.smartconvo.engine.qa.ChatMessages.answer(a) { displayTitle(it) }.sourceHint ?: "Show calculation"

/**
 * Answer text that types in like a typewriter: letters appear one after another, inside the answer's
 * final layout, so lines never reflow and the list never jumps when it finishes.
 * At most 1.8 s; plain text when motion is off. Screen readers get the whole answer at once.
 */
@Composable
internal fun RevealText(text: String, animate: Boolean) {
    val reduce = LocalReduceMotion.current
    val size = MotionGate.chat.textSp.sp
    val end = text.length.toFloat()
    // Decided once per answer: whether this answer plays the reveal. The caller's flag may flip to false a moment
    // after the answer arrives; that must never stop the reveal half-way (it used to leave the words invisible).
    val m = MotionGate.settings
    val play = remember(text) { animate && !reduce && m.typeOn }
    val progress = remember(text) { Animatable(if (play) 0f else end) }
    var finished by remember(text) { mutableStateOf(!play) }
    LaunchedEffect(text) {
        try {
            if (play) {
                // Typewriter at a steady pace (Console: letters a second, default 45); long answers speed up so it never
                // takes longer than the Console's longest time (default 1.8 s; this is the action people repeat most).
                val perLetter = 1000f / m.typeLps.coerceAtLeast(1)
                progress.animateTo(end, tween((text.length * perLetter).toInt().coerceIn(150, m.typeMaxMs.coerceAtLeast(150)), easing = LinearEasing))
            }
        } finally {
            finished = true // cancelled or done: from here on the whole answer is drawn normally
        }
    }
    val done = finished || progress.value >= end
    if (done) { Text(text, fontSize = size, lineHeight = size * 1.5f, modifier = Modifier.testTag("answer-shown")); return }
    val shown = buildAnnotatedString {
        append(text)
        // Letters not yet typed are transparent, so spaces and line breaks stay exactly as final.
        val typed = progress.value.toInt().coerceIn(0, text.length)
        if (typed < text.length) addStyle(SpanStyle(color = Color.Transparent), typed, text.length)
    }
    Text(shown, fontSize = size, lineHeight = size * 1.5f, color = TextHi, modifier = Modifier.testTag("answer-revealing").clearAndSetSemantics { this.text = AnnotatedString(text) })
}

/** Five thin bars that follow the microphone's loudness while listening (static bars when motion is reduced). */
@Composable
private fun MicWave(level: Float) {
    val reduce = LocalReduceMotion.current
    val shown by animateFloatAsState(if (reduce) 0.5f else level, tween(if (reduce) 0 else 90), label = "mic-level")
    val shape = listOf(0.45f, 0.8f, 1f, 0.7f, 0.5f)
    Row(
        Modifier.height(24.dp).semantics { contentDescription = "Listening" },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        shape.forEach { k -> Box(Modifier.width(3.dp).height((4f + 20f * shown * k).dp).clip(RoundedCornerShape(2.dp)).background(TextHi)) }
    }
}

/** A number stays on the same line as its unit ("45 °C", "24 days", "Rs 4,925"), so nothing wraps to an orphan "°C.". */
internal fun keepTogether(s: String): String = s
    .replace(Regex("(\\d) (?=(?:°|%|[a-zA-Z]{1,5}\\b))"), "$1\u00a0")
    .replace(Regex("\\b(Rs\\.?|INR|USD|\\$|₹) (?=\\d)"), "$1\u00a0")

/** Kit 06: Chat | Talk to dore under a file's header. Chat is where you are; Talk opens the voice screen. */
@Composable
internal fun ChatTalkSwitch(onTalk: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).height(56.dp).clip(RoundedCornerShape(22.dp)).background(Card)
            .border(1.dp, Line, RoundedCornerShape(22.dp)).padding(5.dp),
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Tint).border(1.dp, GoldText.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                .semantics { role = Role.Tab; selected = true },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(painterResource(app.smartconvo.R.drawable.nk_chat), null, Modifier.size(19.dp), tint = GoldText)
            Spacer(Modifier.width(8.dp))
            Text("Chat", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GoldText)
        }
        Row(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).clickable(onClick = onTalk).semantics { role = Role.Tab; selected = false },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(painterResource(app.smartconvo.R.drawable.nk_wave), null, Modifier.size(19.dp), tint = Muted)
            Spacer(Modifier.width(8.dp))
            Text("Talk to dore", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Muted)
        }
    }
}
