package com.folenzo.app.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.engine.voice.ListenScript
import java.util.Locale

/**
 * folenzo's read-aloud player: reads a [ListenScript] part by part with the phone's own voice, reports the
 * word being said (for the moving highlight), and keeps speed, a sleep timer and the place you stopped.
 * Shared by the reader (read along) and Listen (in Talk). No audio leaves the phone.
 */
class ReadAloud(
    context: Context,
    val parts: List<ListenScript.Part>,
    start: Int,
    rate: Float,
    private val language: String,
    private val voiceName: String?,
    /** Called with the part index whenever the place changes, so it can be saved for next time. */
    private val onPlace: (Int) -> Unit,
    /** Called once when reading reaches the end of the file. */
    private val onFinished: () -> Unit = {},
) : TextToSpeech.OnInitListener {
    private val main = Handler(Looper.getMainLooper())
    private val tts = TextToSpeech(context.applicationContext, this)

    var ready by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var index by mutableIntStateOf(start.coerceIn(0, (parts.size - 1).coerceAtLeast(0))); private set
    var playing by mutableStateOf(false); private set
    /** The word being said, as a range of the current part's shown text. */
    var word by mutableStateOf<IntRange?>(null); private set
    var rate by mutableFloatStateOf(rate); private set
    /** When the sleep timer stops playback (uptime millis), or null. */
    var sleepAt by mutableStateOf<Long?>(null); private set
    /** Stop when the current page ends (the sleep timer's "end of page"). */
    var sleepEndOfPage by mutableStateOf(false); private set

    // Each start bumps the generation, so callbacks from an utterance that was cut off are ignored.
    private var generation = 0
    private var chunkStarts = IntArray(0)
    private var chunkCount = 0

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) { main.post { failed = true }; return }
        runCatching { tts.setLanguage(Locale.forLanguageTag(language)) }
        val voices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
        val chosen = voices.firstOrNull { it.name == voiceName }
            ?: voices.filter { it.locale.toLanguageTag() == language && !it.isNetworkConnectionRequired }.maxByOrNull { it.quality }
            ?: voices.filter { it.locale.language == Locale.forLanguageTag(language).language && !it.isNetworkConnectionRequired }.maxByOrNull { it.quality }
        if (chosen != null) runCatching { tts.voice = chosen }
        tts.setSpeechRate(rate)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val (gen, part, chunk) = parse(utteranceId) ?: return
                main.post {
                    if (gen != generation || part != index) return@post
                    val offset = chunkStarts.getOrElse(chunk) { 0 } + start
                    word = parts.getOrNull(part)?.let { ListenScript.wordAt(it, offset) }
                }
            }
            override fun onDone(utteranceId: String?) {
                val (gen, part, chunk) = parse(utteranceId) ?: return
                main.post { if (gen == generation && part == index && chunk == chunkCount - 1) finished() }
            }
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) { main.post { if (parse(utteranceId)?.first == generation) { playing = false; word = null } } }
        })
        main.post { ready = true; if (playing) speakCurrent() }
    }

    private fun parse(id: String?): Triple<Int, Int, Int>? {
        val p = id?.split('_') ?: return null
        if (p.size != 4 || p[0] != "r") return null
        return Triple(p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3].toIntOrNull() ?: return null)
    }

    private fun speakCurrent() {
        val part = parts.getOrNull(index) ?: return
        generation++
        word = null
        val pieces = ListenScript.chunks(part.spoken, minOf(1200, TextToSpeech.getMaxSpeechInputLength() - 1))
        chunkCount = pieces.size
        chunkStarts = IntArray(pieces.size)
        var at = 0
        pieces.forEachIndexed { k, s ->
            val found = part.spoken.indexOf(s, at).takeIf { it >= 0 } ?: at
            chunkStarts[k] = found
            at = found + s.length
            tts.speak(s, if (k == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "r_${generation}_${index}_$k")
        }
    }

    private fun finished() {
        val next = index + 1
        if (next >= parts.size) { playing = false; word = null; sleepEndOfPage = false; onPlace(0); onFinished(); return }
        val pageEnds = parts[next].page != parts[index].page
        index = next; onPlace(next)
        val now = android.os.SystemClock.uptimeMillis()
        if ((sleepEndOfPage && pageEnds) || (sleepAt?.let { now >= it } == true)) { stopForSleep(); return }
        if (playing && ready) speakCurrent()
    }

    private val sleepTick = Runnable { if (playing) stopForSleep() }
    private fun stopForSleep() { pause(); sleepAt = null; sleepEndOfPage = false }

    fun play() {
        if (parts.isEmpty()) return
        if (index >= parts.size) index = 0
        playing = true
        if (ready) speakCurrent()
    }

    fun pause() {
        playing = false
        generation++
        if (ready) tts.stop()
    }

    fun toggle() = if (playing) pause() else play()

    /** Moves to part [i]; keeps playing if it was playing. */
    fun seek(i: Int) {
        if (parts.isEmpty()) return
        index = i.coerceIn(0, parts.size - 1); word = null; onPlace(index)
        if (playing) { if (ready) speakCurrent() } else generation++
    }

    fun next() = seek(index + 1)
    fun previous() = seek(index - 1)

    /** Speed for this player; the current part restarts at the new pace. */
    fun speed(r: Float) {
        rate = r
        if (ready) { tts.setSpeechRate(r); if (playing) speakCurrent() }
    }

    /** Stops after [minutes] (0 turns the timer off). */
    fun sleepIn(minutes: Int) {
        main.removeCallbacks(sleepTick)
        sleepEndOfPage = false
        sleepAt = if (minutes <= 0) null else android.os.SystemClock.uptimeMillis() + minutes * 60_000L
        sleepAt?.let { main.postAtTime(sleepTick, it) }
    }

    fun sleepAtEndOfPage() { main.removeCallbacks(sleepTick); sleepAt = null; sleepEndOfPage = true }

    fun shutdown() {
        main.removeCallbacks(sleepTick)
        playing = false
        runCatching { tts.stop(); tts.shutdown() }
    }

    companion object {
        val SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val SLEEP = listOf(0 to "Off", 5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hour", -1 to "End of page")
        fun speedLabel(r: Float) = (if (r % 1f == 0f) "%.0f".format(r) else "%.2f".format(r).trimEnd('0')) + "×"
    }
}
