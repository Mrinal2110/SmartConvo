package app.smartconvo.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * On-device speech recognition. Prefers the offline recognizer (Android 13+ exposes an
 * on-device recognizer; older versions honor EXTRA_PREFER_OFFLINE when a pack is installed).
 * In Chat mode the transcript is returned for editing; in Speech (hands-free) mode the screen
 * passes it through the voice session, which asks it straight away or runs a voice command.
 */
class SpeechInput(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(onPartial: (String) -> Unit, onResult: (String) -> Unit, onError: (String) -> Unit, onEnd: () -> Unit, onSilence: (() -> Unit)? = null, onLevel: (Float) -> Unit = {}, language: String = "en-IN") {
        stop()
        val r = if (android.os.Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            // Loudness for the small waveform: the recognizer reports roughly -2..10 dB.
            override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = onLevel(0f)
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
            }
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onResult)
                onEnd()
            }
            override fun onError(error: Int) {
                // Hands-free mode handles silence itself (re-prompt once, then stop).
                if (onSilence != null && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                    onEnd(); onSilence(); return
                }
                onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that. Try again or type your question."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                            "Offline speech recognition isn't installed for this language. Install the offline speech pack in system settings, or type your question."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed for voice questions."
                        else -> "Voice input is unavailable right now. You can type your question."
                    },
                )
                onEnd()
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        r.startListening(intent)
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }
}

/**
 * Speaks answers with an installed Android voice, preferring one that works without the network.
 * [onSpeaking] reports when speech starts and stops, so the screen can offer a stop button.
 */
class Speaker(context: Context, private val onSpeaking: (Boolean) -> Unit = {}) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    @Volatile var ready = false; private set
    /** False until checked, or when the only English voice needs the internet. */
    @Volatile var offlineVoice = false; private set

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS && tts.setLanguage(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE
        if (!ready) return
        val offline = runCatching {
            tts.voices.orEmpty().filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }.maxByOrNull { it.quality }
        }.getOrNull()
        if (offline != null) tts.voice = offline
        tts.setSpeechRate(rate)
        offlineVoice = offline != null || tts.voice?.isNetworkConnectionRequired == false
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = onSpeaking(true)
            override fun onDone(utteranceId: String?) { onSpeaking(false); utteranceId?.let { id -> onUtteranceDone?.invoke(id) } }
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = onSpeaking(false)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = onSpeaking(false)
        })
    }

    /** Voice speed from Settings (1.0 is normal); kept until the voice is ready. */
    @Volatile var rate = 1.0f
        set(v) { field = v; if (ready) tts.setSpeechRate(v) }

    /** Called on the main thread's caller side when an utterance finishes by itself (not when stopped). */
    @Volatile var onUtteranceDone: ((String) -> Unit)? = null

    /** Speaks [text] under [id], so [onUtteranceDone] can tell which one ended (Listen reads one passage at a time). */
    fun speak(text: String, id: String) {
        if (ready) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    /** The phone's installed voice languages (for the voice language setting). */
    fun languages(): List<Locale> = runCatching { tts.availableLanguages.orEmpty().sortedBy { it.displayName } }.getOrDefault(emptyList())

    /** Sets the voice language; false when that language isn't installed on the phone. */
    fun language(tag: String): Boolean {
        if (!ready) return false
        val r = tts.setLanguage(Locale.forLanguageTag(tag))
        return r >= TextToSpeech.LANG_AVAILABLE
    }

    /** Uses the installed voice chosen in Settings (by its system name); false when it isn't on the phone. */
    fun useVoice(name: String?): Boolean {
        if (!ready || name == null) return false
        val v = runCatching { tts.voices.orEmpty().firstOrNull { it.name == name } }.getOrNull() ?: return false
        return runCatching { tts.voice = v; true }.getOrDefault(false)
    }

    /** The person's "Say it like this" list, applied to everything this speaker says. */
    @Volatile var say: Map<String, String> = emptyMap()

    fun speak(text: String) {
        if (ready) tts.speak(app.smartconvo.engine.voice.ListenScript.pronounce(text, say), TextToSpeech.QUEUE_FLUSH, null, "answer")
    }

    /** A short cue ("Checking.") that the answer will replace as soon as it is ready. */
    fun cue(text: String) {
        if (ready) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cue")
    }

    fun stop() { if (ready) tts.stop(); onSpeaking(false) }
    fun shutdown() = tts.shutdown()
}
