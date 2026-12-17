package app.smartconvo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.smartconvo.R
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.voice.VoiceSession
import app.smartconvo.voice.Speaker
import app.smartconvo.voice.SpeechInput
import kotlinx.coroutines.delay

/** Where the voice is (kit 06: ready, listening, thinking, speaking, your turn). */
internal enum class Voice(val label: String) { READY("Ready to talk"), LISTENING("Listening"), THINKING("Checking the file"), SPEAKING("Speaking"), YOUR_TURN("Your turn") }

/**
 * Talk to dore (kit 06) and Listen (kit 06 Read aloud) on one screen. Talk is a spoken conversation about the file
 * (or every file, from home): it listens, answers aloud with the source under the answer, then listens again until
 * you end it. Listen reads the file aloud passage by passage, with the page shown and a scrubber. Chat goes back to
 * the typed conversation; both share the same transcript.
 */
@Composable
fun TalkScreen(vm: AppViewModel, docId: String?, onEnd: () -> Unit, stackId: String? = null, embedded: Boolean = false) {
    val context = LocalContext.current
    val nav = LocalNav.current
    val doc = docId?.let { vm.document(it) }
    var listenMode by rememberSaveable { mutableStateOf(false) }
    val speech = remember { SpeechInput(context) }
    var speaking by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) { speaking = it } }
    val session = remember { VoiceSession() }
    var state by remember { mutableStateOf(Voice.READY) }
    var heard by remember { mutableStateOf("") }
    var level by remember { mutableFloatStateOf(0f) }
    var note by remember { mutableStateOf<String?>(null) }
    var listenNext by remember { mutableStateOf(false) }
    var waitingFor by remember { mutableStateOf<Long?>(null) }
    var shownSeq by remember { mutableStateOf<Long?>(null) }
    var ended by remember { mutableStateOf(false) }
    LaunchedEffect(vm.speechRate) { speaker.rate = vm.speechRate }
    LaunchedEffect(vm.voiceLanguage) { delay(400); speaker.language(vm.voiceLanguage) }
    DisposableEffect(Unit) { onDispose { speech.stop(); speaker.stop(); speaker.shutdown() } }
    fun end() { if (!ended) { ended = true; speech.stop(); speaker.stop(); onEnd() } }
    BackHandler { end() }
    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun ask(question: String) {
        heard = question
        vm.ask(question)
        waitingFor = vm.chat.lastOrNull()?.seq
        shownSeq = waitingFor
        state = Voice.THINKING
    }
    fun handle(action: VoiceSession.Action) {
        when (action) {
            is VoiceSession.Action.Ask -> ask(action.question)
            is VoiceSession.Action.Say -> { speaker.speak(action.text); listenNext = action.thenListen; state = Voice.SPEAKING }
            VoiceSession.Action.StopTalking -> { speaker.stop(); state = Voice.YOUR_TURN }
            VoiceSession.Action.EndSession -> end()
            VoiceSession.Action.GoBack -> { vm.forgetContext(); speaker.speak("Okay, starting fresh."); listenNext = true; state = Voice.SPEAKING }
        }
    }
    fun listen() {
        if (ended || listenMode) return
        if (!speech.available) { note = "Speech recognition isn't available on this phone. Use the keyboard to type."; return }
        speaker.stop()
        state = Voice.LISTENING; note = null
        speech.start(
            onPartial = { heard = it },
            onResult = { handle(session.heard(it)) },
            onError = { note = it; state = Voice.YOUR_TURN },
            onEnd = { level = 0f; if (state == Voice.LISTENING) state = Voice.YOUR_TURN },
            onSilence = { handle(session.onSilence()) },
            onLevel = { level = it },
            language = vm.voiceLanguage,
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else note = "Microphone permission is needed to talk. You can still type, or use Listen."
    }
    fun startTalking() { if (micAllowed()) listen() else permission.launch(Manifest.permission.RECORD_AUDIO) }

    // Answers: a short "Checking." when slow, then the answer aloud, then listen again.
    val newest = vm.chat.lastOrNull()
    LaunchedEffect(waitingFor, newest?.state) {
        if (waitingFor != null && newest != null && newest.seq == waitingFor && newest.state == TurnState.THINKING) {
            delay(VoiceSession.CHECKING_AFTER_MS)
            if (vm.chat.lastOrNull()?.state == TurnState.THINKING) speaker.cue(VoiceSession.CHECKING)
        }
    }
    LaunchedEffect(newest?.seq, newest?.state) {
        val t = newest ?: return@LaunchedEffect
        if (t.seq != waitingFor || t.state == TurnState.THINKING) return@LaunchedEffect
        waitingFor = null
        val text = t.answer?.let { session.speak(it) } ?: "Sorry, I couldn't answer that. Try asking another way."
        speaker.speak(text); listenNext = true; state = Voice.SPEAKING
    }
    LaunchedEffect(speaking, listenNext) {
        if (!speaking && state == Voice.SPEAKING && !listenMode) {
            delay(300)
            if (speaking || state != Voice.SPEAKING) return@LaunchedEffect
            state = Voice.YOUR_TURN
            if (listenNext) { listenNext = false; delay(250); if (micAllowed()) listen() }
        }
    }

    // ------------------------------------------------------------------ Listen: read the file aloud
    val passages = remember(doc) { doc?.blocks.orEmpty().filter { it.kind != BlockKind.FURNITURE && it.text.isNotBlank() } }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(speaker) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        speaker.onUtteranceDone = { id -> if (id.startsWith("p")) main.post { index = (id.removePrefix("p").toIntOrNull() ?: index) + 1 } }
        onDispose { speaker.onUtteranceDone = null }
    }
    LaunchedEffect(playing, index, listenMode) {
        if (!listenMode || !playing) return@LaunchedEffect
        if (index >= passages.size) { playing = false; index = 0; return@LaunchedEffect }
        speaker.speak(passages[index].text, "p$index")
    }
    LaunchedEffect(listenMode) {
        if (listenMode) { speech.stop(); speaker.stop(); state = Voice.READY } else { playing = false; speaker.stop() }
    }

    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().then(if (embedded) Modifier.navigationBarsPadding() else Modifier.statusBarsPadding().navigationBarsPadding()).padding(horizontal = 21.dp)) {
            // Header (kit 06): back, the file's tile, its name and place. Inside a file or stack place the place draws it.
            if (!embedded) Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable { end() }.semantics { contentDescription = "Back"; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.nk_back), null, Modifier.size(22.dp), tint = TextHi) }
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Tint), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.nk_file), null, Modifier.size(22.dp), tint = GoldText)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(docId?.let { vm.titleOf(it) } ?: "All your files", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull("My Space", docId?.let { vm.nicknames[it] }?.let { "@$it" }).joinToString(" · "), fontSize = 14.sp, color = Muted, maxLines = 1)
                }
            }
            if (!listenMode) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(28.dp))
                    FaceWordmark(state, level)
                    StatusLine(state, level)
                    Spacer(Modifier.height(18.dp))
                    val turn = shownSeq?.let { s -> vm.chat.firstOrNull { it.seq == s } }
                    if (turn == null) Suggestions(vm, docId, stackId) { ask(it) } else Exchange(vm, turn, heard)
                    note?.let { Text(it, fontSize = 13.sp, color = Danger, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp)) }
                    // Read the file aloud, from the top or where you left off.
                    if (passages.isNotEmpty()) Row(
                        Modifier.padding(top = 14.dp).clip(CircleShape).clickable { listenMode = true }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.nk_listen), null, Modifier.size(18.dp), tint = Pill)
                        Spacer(Modifier.width(8.dp))
                        Text("Listen to this file", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Pill)
                    }
                }
                if (state == Voice.SPEAKING) Text(
                    "Tap to interrupt", color = Muted, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp),
                )
                // Glacier: one large round microphone; End and the keyboard live only in the full-screen Talk.
                Row(Modifier.fillMaxWidth().padding(bottom = 18.dp, top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    if (!embedded) RoundControl(R.drawable.nk_keyboard, "Type instead", Card, TextHi, 56.dp) { end() }
                    val (icon, label) = when (state) {
                        Voice.SPEAKING -> R.drawable.nk_pause to "Interrupt"
                        Voice.LISTENING -> R.drawable.nk_mute to "Stop listening"
                        else -> R.drawable.nk_mic to "Talk"
                    }
                    RoundControl(icon, label, Pill, OnPill, 72.dp) {
                        when (state) {
                            Voice.SPEAKING -> { speaker.stop(); listenNext = false; startTalking() }
                            Voice.LISTENING -> { speech.stop(); state = Voice.YOUR_TURN }
                            else -> startTalking()
                        }
                    }
                    if (!embedded) RoundControl(R.drawable.nk_end, "End", Color(0xFFB43E38), Color.White, 56.dp) { end() }
                }
            } else if (doc != null) {
                Row(
                    Modifier.padding(top = 8.dp).clip(CircleShape).clickable { listenMode = false }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.nk_back), null, Modifier.size(16.dp), tint = Pill)
                    Spacer(Modifier.width(6.dp))
                    Text("Back to Talk", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Pill)
                }
                ListenPane(
                    vm, doc, passages, index, playing,
                    onSeek = { speaker.stop(); index = it },
                    onPlay = { playing = !playing; if (!playing) speaker.stop() },
                    onOpen = {
                        val p = passages.getOrNull(index)
                        if (vm.originals.has(doc.docId)) nav.push(Dest.FileView(doc.docId)) else nav.push(Dest.WhatDoreRead(doc.docId, p?.ordinal))
                    },
                )
            }
        }
    }
    if (embedded) body() else FullScreen { body() }
}

/** "dore" with the o as a face (kit): it smiles when ready, opens its mouth with the voice, looks up while listening. */
@Composable
internal fun FaceWordmark(state: Voice, level: Float, size: Float = 64f) {
    // Glacier Talk: the "dore." logo large on a soft accent glow; it breathes with the voice.
    val reduce = LocalReduceMotion.current
    val talk = if (state == Voice.SPEAKING && !reduce) {
        val t = rememberInfiniteTransition(label = "breath")
        val m by t.animateFloat(0f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "m"); m
    } else 0f
    val pulse by animateFloatAsState(if (state == Voice.LISTENING) level else talk * 0.5f, spring(stiffness = 400f), label = "pulse")
    Box(Modifier.clearAndSetSemantics { contentDescription = "dore, " + state.label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size((size * 4.2f).dp, (size * 2.6f).dp).background(Brush.radialGradient(listOf(Pill.copy(alpha = 0.10f + 0.08f * pulse), Color.Transparent))))
        BrandMark(size * 1.3f, Modifier.graphicsLayer { val k = 1f + 0.03f * pulse; scaleX = k; scaleY = k })
    }
}

@Composable
private fun StatusLine(state: Voice, level: Float) {
    val reduce = LocalReduceMotion.current
    val phase = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "meter")
        val p by t.animateFloat(0f, 6.28f, infiniteRepeatable(tween(900)), label = "p"); p
    }
    val gold = GoldText
    Row(Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = state.label }, verticalAlignment = Alignment.CenterVertically) {
        val bars = state == Voice.SPEAKING || state == Voice.LISTENING
        Canvas(Modifier.size(width = 104.dp, height = 24.dp)) {
            val n = 10; val gap = this.size.width / n
            for (i in 0 until n) {
                val x = gap * i + gap / 2
                if (bars) {
                    val amp = if (state == Voice.LISTENING) level else 0.6f
                    val h = this.size.height * (0.25f + 0.75f * amp * ((kotlin.math.sin(phase + i * 0.9f) + 1f) / 2f))
                    drawLine(gold, Offset(x, (this.size.height - h) / 2), Offset(x, (this.size.height + h) / 2), strokeWidth = 4f, cap = StrokeCap.Round)
                } else drawCircle(gold, 2.6f, Offset(x, this.size.height / 2))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(state.label, color = GoldText, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

/** What kind of paper a file is, from its name and first lines: picks starter questions dore answers well. */
private enum class Paper { STATEMENT, INVOICE, PAYSLIP, OTHER }

private fun paperOf(doc: DocumentRevision): Paper {
    val text = doc.name + " " + doc.blocks.take(20).joinToString(" ") { it.text }
    return when {
        Regex("(?i)payslip|pay slip|salary slip|net pay").containsMatchIn(text) -> Paper.PAYSLIP
        Regex("(?i)statement|passbook|opening balance|closing balance").containsMatchIn(text) -> Paper.STATEMENT
        Regex("(?i)invoice|bill no|grand total|amount due").containsMatchIn(text) -> Paper.INVOICE
        else -> Paper.OTHER
    }
}

/**
 * Before the first question: a heading and up to three questions to start with (kit 06). Every question here was
 * checked against sample files (engine ChipProbe): it gets the right answer when the file has that kind of paper.
 * Questions that came back empty or wrong (key dates, amounts mentioned, why a balance dropped) are not offered.
 */
@Composable
internal fun Suggestions(vm: AppViewModel, docId: String?, stackId: String? = null, onAsk: (String) -> Unit) {
    val doc = docId?.let { vm.document(it) }
    val paper = doc?.let(::paperOf)
    val kind = when { stackId != null -> "this stack"; doc == null -> "your files"; paper == Paper.STATEMENT -> "your statement"; else -> "this file" }
    val questions = remember(docId, stackId, vm.documents) {
        when {
            stackId != null -> listOf("Which files are in this stack?", "Summarize these files")
            paper == Paper.STATEMENT -> listOf("What is this about?", "What was the opening balance?", "What was the closing balance?")
            paper == Paper.INVOICE -> listOf("Who is it from?", "What is the total?", "When is it due?")
            paper == Paper.PAYSLIP -> listOf("What is the net pay?", "Who is it for?", "What is this about?")
            doc != null -> listOf("What is this about?")
            else -> {
                // Home: one question per kind of paper in My Space, so each one has something to answer from.
                val have = vm.documents.map(::paperOf).toSet()
                buildList {
                    if (Paper.STATEMENT in have) add("What was my closing balance?")
                    if (Paper.PAYSLIP in have) add("What's my net pay?")
                    if (Paper.INVOICE in have) add("What's the total on my invoice?")
                    add("Which files mention rent?")
                }.take(3)
            }
        }
    }
    Text("Ask about $kind", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, textAlign = TextAlign.Center, color = TextHi)
    Text("Answers link back to the file in My Space.", fontSize = 15.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
    questions.forEach { q ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 5.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(Card)
                .border(1.dp, Line, RoundedCornerShape(16.dp)).clickable { onAsk(q) }.semantics { role = Role.Button }.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(q, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextHi, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.nk_up), null, Modifier.size(20.dp), tint = Pill)
        }
    }
}

private val AMOUNT = Regex("(₹|Rs\\.?\\s?)[0-9][0-9,]*(\\.[0-9]+)?")

/** The latest question and answer: your words in a bubble, the answer large with amounts in amber, then the source. */
@Composable
private fun Exchange(vm: AppViewModel, turn: ChatTurn, heard: String) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(
                turn.question.ifBlank { heard }, fontSize = 16.sp,
                modifier = Modifier.clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp)).background(Card2).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        val a = turn.answer
        if (a == null) Text("…", fontSize = 22.sp, color = Muted)
        else {
            val text = a.display
            Text(
                buildAnnotatedString {
                    var last = 0
                    AMOUNT.findAll(text).forEach { m ->
                        append(text.substring(last, m.range.first))
                        withStyle(SpanStyle(color = GoldText)) { append(m.value) }
                        last = m.range.last + 1
                    }
                    append(text.substring(last))
                },
                fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            a.citations.firstOrNull()?.let { c ->
                Row(
                    Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, Line, RoundedCornerShape(18.dp))
                        .clickable { if (vm.originals.has(c.docId)) nav.push(Dest.FileView(c.docId)) else nav.push(Dest.WhatDoreRead(c.docId, c.blockOrdinal)) }
                        .semantics { role = Role.Button }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.nk_file), null, Modifier.size(18.dp), tint = Muted)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.locator.describe().replaceFirstChar { it.uppercase() }.ifEmpty { vm.titleOf(c.docId) }, fontSize = 14.sp, color = Muted, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            c.spanText, fontSize = 15.sp, color = GoldText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).background(Tint).padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
                }
            }
        }
    }
}

/** Listen (kit 06 Read aloud): the passage being read on its page, the line large below, a scrubber and controls. */
@Composable
private fun ColumnScope.ListenPane(
    vm: AppViewModel, doc: DocumentRevision, passages: List<Block>, index: Int, playing: Boolean,
    onSeek: (Int) -> Unit, onPlay: () -> Unit, onOpen: () -> Unit,
) {
    val p = passages.getOrNull(index.coerceIn(0, (passages.size - 1).coerceAtLeast(0)))
    Spacer(Modifier.height(16.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).border(1.dp, Line, RoundedCornerShape(19.dp))) {
        Row(Modifier.fillMaxWidth().background(Card).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.nk_file), null, Modifier.size(18.dp), tint = GoldText)
            Spacer(Modifier.width(10.dp))
            Text(vm.titleOf(doc.docId), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            p?.locator?.page?.let { pg -> Text("Page $pg" + (doc.pageCount?.let { " of $it" } ?: ""), fontSize = 13.sp, color = Muted) }
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onOpen).semantics { contentDescription = "Open the file at this passage"; role = Role.Button }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.nk_expand), null, Modifier.size(18.dp), tint = TextHi)
            }
        }
        // The page: the passages around the one being read, the current one marked like the kit.
        Column(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFFFBF8F1)).padding(16.dp), verticalArrangement = Arrangement.Center) {
            for (k in (index - 1)..(index + 1)) {
                val b = passages.getOrNull(k) ?: continue
                val now = k == index
                Text(
                    b.text, maxLines = if (now) 4 else 2, overflow = TextOverflow.Ellipsis,
                    fontSize = if (now) 17.sp else 14.sp, fontWeight = if (now) FontWeight.Bold else FontWeight.Normal,
                    color = if (now) Color(0xFF2A2418) else Color(0xFF8A847A),
                    modifier = Modifier.padding(vertical = 4.dp).then(
                        if (now) Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFF2E9CB)).border(2.dp, Color(0xFFB07F1E), RoundedCornerShape(12.dp)).padding(12.dp) else Modifier,
                    ),
                )
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    FaceWordmark(if (playing) Voice.SPEAKING else Voice.READY, 0f, size = 34f)
    Text(
        p?.text.orEmpty(), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp, maxLines = 5, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${index + 1}", fontSize = 13.sp, color = Muted)
        Slider(
            value = index.toFloat().coerceAtMost((passages.size - 1).coerceAtLeast(1).toFloat()), onValueChange = { onSeek(it.toInt()) },
            valueRange = 0f..(passages.size - 1).coerceAtLeast(1).toFloat(),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            colors = SliderDefaults.colors(thumbColor = Pill, activeTrackColor = Pill, inactiveTrackColor = Card2),
        )
        Text("${passages.size}", fontSize = 13.sp, color = Muted)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        RoundControl(R.drawable.nk_prev, "Previous passage", Card, TextHi, 56.dp) { onSeek((index - 1).coerceAtLeast(0)) }
        RoundControl(if (playing) R.drawable.nk_pause else R.drawable.nk_play, if (playing) "Pause" else "Read aloud", Pill, OnPill, 72.dp, onPlay)
        RoundControl(R.drawable.nk_forward, "Next passage", Card, TextHi, 56.dp) { onSeek((index + 1).coerceAtMost(passages.size - 1)) }
    }
}

@Composable
private fun RoundControl(icon: Int, label: String, bg: Color, tint: Color, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(bg).then(if (bg == Card) Modifier.border(1.dp, Line, CircleShape) else Modifier).clickable(onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, Modifier.size(size * 0.4f), tint = tint) }
}
