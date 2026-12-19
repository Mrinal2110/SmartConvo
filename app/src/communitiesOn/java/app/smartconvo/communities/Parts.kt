package app.smartconvo.communities

import android.Manifest
import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import app.smartconvo.ui.pressable
import app.smartconvo.ui.Blue
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Muted
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.RoundIcon
import app.smartconvo.ui.Segmented
import app.smartconvo.ui.TextHi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

// ------------------------------------------------------------------ app start: sign in

/** A build made without its Firebase ids: sign-in can't work, and the app never opens without it. */
@Composable
internal fun SignInMissingScreen() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        app.smartconvo.ui.Wordmark(56f)
        Text(
            "This copy of DoRe was built without sign-in, so it can't open. Install the latest DoRe build.",
            fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp),
        )
    }
}


@Composable
internal fun Status(text: String?, error: Boolean = false) {
    if (text != null) Text(text, fontSize = 13.sp, color = if (error) Danger else Muted, modifier = Modifier.padding(vertical = 8.dp))
}

/** Runs a server call, showing a spinner flag and a plain message on failure. */
internal fun CoroutineScope.work(busy: (Boolean) -> Unit, fail: (String) -> Unit, block: suspend () -> Unit) = launch {
    busy(true)
    try { block() } catch (e: ApiError) { fail(e.message ?: "Something went wrong") } catch (e: Exception) {
        fail("Can't reach DoRe right now. Check your connection.")
    } finally { busy(false) }
}

internal fun shortDate(iso: String?): String = iso?.take(10)?.let {
    runCatching {
        val d = java.time.LocalDate.parse(it)
        d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
    }.getOrDefault(it)
} ?: ""

@Composable
internal fun NoteCard(n: Note, replyBox: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp)) {
        if (n.publicationTitle.isNotEmpty()) Text(n.publicationTitle, fontSize = 12.sp, color = Muted)
        Text(n.question, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
        if (n.reply != null) {
            Text(n.reply, fontSize = 15.sp, color = TextHi, modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Card2).padding(10.dp))
        } else if (replyBox == null) {
            Text("Waiting for the publisher", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
        replyBox?.invoke()
    }
}

internal fun fileName(p: Publication): String {
    val ext = when (p.mime) {
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; else -> "bin"
    }
    return p.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80) + "." + ext
}

/** The paragraph being read aloud, with the word being spoken highlighted (karaoke style). */
@Composable
internal fun NowReading(listener: Listener) {
    if (!listener.speaking) return
    val text = listener.paragraphs.getOrNull(listener.paragraph) ?: return
    val w = listener.word?.takeIf { it.first >= 0 && it.last < text.length }
    val shown = androidx.compose.ui.text.buildAnnotatedString {
        if (w == null) append(text) else {
            append(text.substring(0, w.first))
            withStyle(androidx.compose.ui.text.SpanStyle(background = app.smartconvo.ui.Gold.copy(alpha = 0.22f), color = TextHi)) { append(text.substring(w.first, w.last + 1)) }
            append(text.substring(w.last + 1))
        }
    }
    Text(
        shown, fontSize = 18.sp, lineHeight = 27.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp),
    )
}

/** Reads a publication aloud, paragraph after paragraph, highlighting each word as it is spoken. */
internal class Listener(context: Context) : TextToSpeech.OnInitListener {
    // Same speed and reading voice as the rest of dore (Settings → Answers and voice).
    private val settings = context.applicationContext.getSharedPreferences("settings", 0)
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    var speaking by mutableStateOf(false); private set
    var paragraphs by mutableStateOf<List<String>>(emptyList()); private set
    var paragraph by mutableStateOf(-1); private set
    var word by mutableStateOf<IntRange?>(null); private set

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS && tts.setLanguage(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE
        if (!ready) return
        val chosen = settings.getString("voice_name", null)
        runCatching { tts.voices.orEmpty().let { all -> all.firstOrNull { it.name == chosen && it.locale.language == "en" } ?: all.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }.maxByOrNull { it.quality } } }
            .getOrNull()?.let { tts.voice = it }
        tts.setSpeechRate(settings.getFloat("speech_rate", 1.0f))
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { paragraph = id?.removePrefix("p")?.toIntOrNull() ?: -1; word = null }
            override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                id?.removePrefix("p")?.toIntOrNull()?.let { paragraph = it }
                word = start until end
            }
            override fun onDone(id: String?) { if (id == "p${paragraphs.lastIndex}") { speaking = false; word = null } }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { speaking = false }
            override fun onStop(id: String?, interrupted: Boolean) { speaking = false }
        })
    }

    fun play(text: List<String>) {
        val parts = text.map { it.take(TextToSpeech.getMaxSpeechInputLength() - 1) }.filter { it.isNotBlank() }
        if (!ready || parts.isEmpty()) return
        tts.stop()
        paragraphs = parts
        paragraph = 0; word = null
        parts.forEachIndexed { i, t -> tts.speak(t, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "p$i") }
        speaking = true
    }

    fun stop() { tts.stop(); speaking = false; word = null }
    fun shutdown() { tts.stop(); tts.shutdown() }
}

// ------------------------------------------------------------------ publisher's private questions

@Composable
internal fun NotesPage(c: Community, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var notes by remember { mutableStateOf<List<Note>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() = scope.work({ busy = it }, { error = it }) { notes = Api.notes(c.id, if (tab == 0) "pending" else "replied") }
    LaunchedEffect(tab) { load() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item { app.smartconvo.ui.KitTop("Questions", back) }
        item {
            Text("Readers' questions that your uploads didn't answer. Only you and your admins see them, without the reader's name. Your reply goes only to that reader.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 10.dp))
        }
        item { Segmented(listOf("Waiting", "Replied"), tab, { tab = it }, Modifier.padding(bottom = 10.dp)) }
        item { Status(error, true) }
        if (!busy && notes.isEmpty()) item { Status(if (tab == 0) "No questions waiting." else "No replies yet.") }
        items(notes, key = { it.id }) { n ->
            if (n.status == "pending") NoteCard(n) {
                var reply by remember { mutableStateOf("") }
                var sent by remember { mutableStateOf<String?>(null) }
                OutlinedTextField(reply, { reply = it.take(2000) }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = { Text("Private reply") }, minLines = 2)
                if (n.relevance == "asker_confirmed") Text("The reader said this is about the upload.", fontSize = 12.sp, color = Muted)
                Row(Modifier.padding(top = 6.dp)) {
                    PillButton("Send reply", enabled = !busy && reply.isNotBlank(), busy = busy && sent == null && reply.isNotBlank(), done = sent) {
                        scope.work({ busy = it }, { error = it }) {
                            Api.reply(n.id, reply.trim()); CommunitiesEntry.event(Event.NOTE_REPLIED)
                            sent = "Sent"; kotlinx.coroutines.delay(app.smartconvo.ui.DONE_MS); load()
                        }
                    }
                }
            } else NoteCard(n)
        }
    }
}

// ------------------------------------------------------------------ dialogs

/** Sends one question privately to the publisher. The server may answer it from the publication instead. */
@Composable
internal fun AskPublisherDialog(link: Link, question: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val requestId = remember { UUID.randomUUID().toString() }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needConfirm by remember { mutableStateOf(false) }
    fun send(confirmed: Boolean) = scope.launch {
        busy = true; error = null
        try {
            Api.askPublisher(link.publicationId, question, link.sha256, confirmed, requestId)
            CommunitiesEntry.event(Event.NOTE_SENT)
            result = "Sent. ${link.communityName} will reply privately; you'll find it under Community > Inbox."
        } catch (e: ApiError) {
            val code = e.detail?.optString("code")
            when {
                code == "answer_found" -> result = "It's in the upload: " + e.detail.optString("answer")
                code == "confirm_relevance" -> needConfirm = true
                e.code == 409 -> error = "This upload has changed. Open it again from Community."
                else -> error = e.message
            }
        } catch (e: Exception) {
            error = "Can't reach DoRe right now. Check your connection."
        } finally { busy = false }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (needConfirm) "Is this about \"${link.title}\"?" else "Ask ${link.communityName}") },
        text = {
            Column {
                Text("\"$question\"", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                when {
                    result != null -> Text(result!!)
                    needConfirm -> Text("Your question doesn't seem to match this upload. Send it anyway only if it's about it.")
                    else -> Text("Only the publisher sees this question. Your name and contact details are not shared, and phone numbers or emails in it are removed.", fontSize = 13.sp, color = Muted)
                }
                Status(error, true)
            }
        },
        confirmButton = {
            if (result != null) TextButton(onClick = close) { Text("Close") }
            else TextButton(enabled = !busy, onClick = { send(needConfirm) }) { Text(if (needConfirm) "Yes, send" else "Send privately") }
        },
        dismissButton = { if (result == null) TextButton(onClick = close) { Text("Cancel") } },
    )
}

private val REASONS = listOf(
    "copyright" to "Copied without permission", "impersonation" to "Pretends to be someone else", "spam" to "Spam or scam",
    "abuse" to "Abusive or hateful", "privacy" to "Shares private information", "other" to "Something else",
)

@Composable
internal fun ReportDialog(target: String, id: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (sent) "Thanks for reporting" else "Report") },
        text = {
            if (sent) Text("Our moderators will look at it.")
            else Column {
                REASONS.forEach { (key, label) ->
                    Row(Modifier.fillMaxWidth().clickable { reason = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(reason == key, { reason = key }); Text(label)
                    }
                }
                Status(error, true)
            }
        },
        confirmButton = {
            if (sent) TextButton(onClick = close) { Text("Close") }
            else TextButton(enabled = reason != null, onClick = {
                scope.launch {
                    try { Api.report(target, id, reason!!); sent = true } catch (e: Exception) { error = e.message ?: "Try again" }
                }
            }) { Text("Report", color = Danger) }
        },
        dismissButton = { if (!sent) TextButton(onClick = close) { Text("Cancel") } },
    )
}

