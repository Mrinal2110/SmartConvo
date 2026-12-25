package com.folenzo.app.communities

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.Danger
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ app start: sign in

/** A build made without its Firebase ids: sign-in can't work, and the app never opens without it. */
@Composable
internal fun SignInMissingScreen() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        com.folenzo.app.ui.BrandMark(40f)
        Text(
            "This copy of ${com.folenzo.app.ui.Brand.name} was built without sign-in, so it can't open. Install the latest ${com.folenzo.app.ui.Brand.name} build.",
            fontSize = 15.ds, modifier = Modifier.padding(top = 10.dp),
        )
    }
}


@Composable
internal fun Status(text: String?, error: Boolean = false) {
    if (text != null) Text(text, fontSize = 12.ds, color = if (error) Danger else Muted, modifier = Modifier.padding(vertical = 8.dp))
}

/** Runs a server call, showing a spinner flag and a plain message on failure. */
internal fun CoroutineScope.work(busy: (Boolean) -> Unit, fail: (String) -> Unit, block: suspend () -> Unit) = launch {
    busy(true)
    try { block() } catch (e: ApiError) { fail(e.message ?: "Something went wrong") } catch (e: Exception) {
        fail("Can't reach ${com.folenzo.app.ui.Brand.name} right now. Check your connection.")
    } finally { busy(false) }
}

internal fun shortDate(iso: String?): String = iso?.take(10)?.let {
    runCatching {
        val d = java.time.LocalDate.parse(it)
        d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
    }.getOrDefault(it)
} ?: ""

internal fun fileName(p: Publication): String {
    val ext = when (p.mime) {
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/jpeg" -> "jpg"; "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; PPTX -> "pptx"; PPSX -> "ppsx"; else -> "bin"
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
            withStyle(androidx.compose.ui.text.SpanStyle(background = com.folenzo.app.ui.Gold.copy(alpha = 0.22f), color = TextHi)) { append(text.substring(w.first, w.last + 1)) }
            append(text.substring(w.last + 1))
        }
    }
    Text(
        shown, fontSize = 15.ds, lineHeight = 22.ds,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(14.dp)).background(Card2).padding(14.dp),
    )
}

/** Reads a publication aloud, paragraph after paragraph, highlighting each word as it is spoken. */
internal class Listener(context: Context) : TextToSpeech.OnInitListener {
    // Same speed and reading voice as the rest of folenzo (Settings → Voice).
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

// ------------------------------------------------------------------ dialogs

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

