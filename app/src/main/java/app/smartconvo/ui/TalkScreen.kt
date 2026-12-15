package app.smartconvo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.smartconvo.engine.voice.VoiceSession
import app.smartconvo.voice.Speaker
import app.smartconvo.voice.SpeechInput
import kotlinx.coroutines.delay

/**
 * Talk to dore: a full-screen spoken conversation. It listens, asks, reads the answer aloud and listens again,
 * hands-free, until you end it or stay quiet twice. Captions show what was heard and what dore said. Inside a
 * document's chat it asks that file; from home, the whole library. Everything is recognised and spoken on the phone
 * when an offline voice is installed.
 */
@Composable
fun TalkScreen(vm: AppViewModel, docId: String?, onEnd: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { SpeechInput(context) }
    var speaking by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) { speaking = it } }
    val voice = remember { VoiceSession() }
    var listening by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var said by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var level by remember { mutableFloatStateOf(0f) }
    var listenNext by remember { mutableStateOf(true) }
    var waitingFor by remember { mutableStateOf<Long?>(null) }
    var ended by remember { mutableStateOf(false) }
    LaunchedEffect(vm.speechRate) { speaker.rate = vm.speechRate }
    DisposableEffect(Unit) { onDispose { speech.stop(); speaker.stop(); speaker.shutdown() } }
    fun end() { if (!ended) { ended = true; speech.stop(); speaker.stop(); onEnd() } }
    BackHandler { end() }

    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun handle(action: VoiceSession.Action) {
        when (action) {
            is VoiceSession.Action.Ask -> {
                heard = action.question; said = ""
                vm.ask(action.question)
                waitingFor = vm.chat.lastOrNull()?.seq
            }
            is VoiceSession.Action.Say -> { said = action.text; speaker.speak(action.text); listenNext = action.thenListen }
            VoiceSession.Action.StopTalking -> { speaker.stop(); listenNext = true }
            VoiceSession.Action.EndSession -> end()
            VoiceSession.Action.GoBack -> { vm.forgetContext(); said = "Okay, starting fresh."; speaker.speak(said); listenNext = true }
        }
    }

    fun listen() {
        if (muted || ended) return
        if (!speech.available) { note = "Speech recognition isn't available on this phone."; return }
        speaker.stop() // never listen to our own voice
        listening = true; note = null; heard = ""
        speech.start(
            onPartial = { heard = it },
            onResult = { handle(voice.heard(it)) },
            onError = { note = it },
            onEnd = { listening = false; level = 0f },
            onSilence = { handle(voice.onSilence()) },
            onLevel = { level = it },
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else note = "Microphone permission is needed to talk to dore. You can still type in the chat."
    }
    LaunchedEffect(Unit) { if (micAllowed()) listen() else permission.launch(Manifest.permission.RECORD_AUDIO) }

    // A slow answer gets a short "Checking." so silence never feels like a dropped question.
    val newest = vm.chat.lastOrNull()
    LaunchedEffect(waitingFor, newest?.state) {
        if (waitingFor != null && newest != null && newest.seq == waitingFor && newest.state == TurnState.THINKING) {
            delay(VoiceSession.CHECKING_AFTER_MS)
            if (vm.chat.lastOrNull()?.state == TurnState.THINKING) speaker.cue(VoiceSession.CHECKING)
        }
    }
    // The answer arrives: say it, then listen again.
    LaunchedEffect(newest?.seq, newest?.state) {
        val t = newest ?: return@LaunchedEffect
        if (t.seq != waitingFor || t.state == TurnState.THINKING) return@LaunchedEffect
        waitingFor = null
        val text = t.answer?.let { voice.speak(it) } ?: "Sorry, I couldn't answer that. Try asking another way."
        said = text; speaker.speak(text); listenNext = true
    }
    // After dore finishes speaking, listen again.
    LaunchedEffect(speaking, listenNext, muted) {
        if (!speaking && listenNext && !listening && !muted && waitingFor == null) {
            listenNext = false
            delay(250)
            if (micAllowed()) listen()
        }
    }

    val pulse by animateFloatAsState(
        when { speaking -> 1.12f; listening -> 1f + level * 0.25f; else -> 0.94f }, spring(stiffness = 300f), label = "orb",
    )
    FullScreen {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    docId?.let { vm.titleOf(it) } ?: "All your files", fontSize = 15.sp, color = Muted, maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(180.dp).scale(pulse).clip(CircleShape).background(if (speaking) Gold else if (listening) Pill else Card2),
                    contentAlignment = Alignment.Center,
                ) { Wordmark(40f) }
            }
            val status = when {
                muted -> "Muted. Tap the microphone to talk."
                waitingFor != null -> "Checking your file…"
                speaking -> "dore"
                listening -> "Listening…"
                else -> ""
            }
            Text(status, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            // Captions: what was heard, then what dore said.
            Column(Modifier.fillMaxWidth().height(150.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (heard.isNotBlank()) Text("“$heard”", fontSize = 17.sp, color = TextHi, textAlign = TextAlign.Center, maxLines = 2)
                if (said.isNotBlank()) Text(said, fontSize = 18.sp, fontFamily = Serif, fontWeight = FontWeight.SemiBold, color = TextHi, textAlign = TextAlign.Center, maxLines = 4, modifier = Modifier.padding(top = 10.dp))
                note?.let { Text(it, fontSize = 13.sp, color = Danger, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp)) }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                TalkButton(if (muted) Icons.Default.MicOff else Icons.Default.Mic, if (muted) "Unmute" else "Mute", if (muted) Card2 else Card, TextHi) {
                    muted = !muted
                    if (muted) { speech.stop(); listening = false } else { speaker.stop(); listen() }
                }
                TalkButton(Icons.Default.Close, "End", Danger, Color.White) { end() }
            }
        }
    }
}

@Composable
private fun TalkButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, bg: Color, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(bg).clickable(onClick = onClick)
                .semantics { contentDescription = label; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(28.dp), tint = tint) }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 13.sp, color = Muted)
        Spacer(Modifier.width(1.dp))
    }
}
