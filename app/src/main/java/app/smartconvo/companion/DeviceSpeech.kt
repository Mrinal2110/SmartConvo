package app.smartconvo.companion

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.coroutines.resume

/**
 * Turns companion audio into text with the phone's own speech recognizer.
 *
 * Android 13 added RecognizerIntent.EXTRA_AUDIO_SOURCE, which lets an app hand the
 * recognizer audio it already has instead of the phone microphone. The on-device
 * recognizer is preferred so nothing leaves the phone.
 */
class DeviceTranscriber(private val context: Context) {
    sealed interface Result {
        data class Text(val text: String) : Result
        data class Failed(val message: String) : Result
    }

    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isRecognitionAvailable(context)

    suspend fun transcribe(audio: Pcm): Result {
        if (Build.VERSION.SDK_INT < 33) return Result.Failed("This phone needs Android 13 or newer to understand the companion. Ask on the phone instead.")
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return Result.Failed("Speech recognition isn't available on this phone.")
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(25_000) { recognize(audio) } ?: Result.Failed("Speech recognition took too long. Try again.")
        }
    }

    private suspend fun recognize(audio: Pcm): Result = suspendCancellableCoroutine { cont ->
        val recognizer = if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        val (read, write) = ParcelFileDescriptor.createPipe()
        fun finish(r: Result) {
            if (!cont.isActive) return
            runCatching { recognizer.destroy() }
            runCatching { read.close() }
            cont.resume(r)
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                finish(if (text.isNullOrEmpty()) Result.Failed("I didn't catch that. Hold the button and try again.") else Result.Text(text))
            }
            override fun onError(error: Int) {
                finish(
                    Result.Failed(
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that. Hold the button and try again."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                                "Offline speech recognition isn't installed on the phone. Install the offline speech pack, or ask on the phone."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "SmartConvo needs microphone permission on the phone to understand the companion."
                            else -> "Speech recognition failed on the phone. Try again."
                        },
                    ),
                )
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.ENGLISH.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, audio.rate)
        }
        recognizer.startListening(intent)
        // Feed the question, then a second of silence so the recognizer sees the end of speech.
        thread(name = "companion-pcm") {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                    out.write(toBytes(audio.samples))
                    out.write(ByteArray(audio.rate * 2))
                }
            }
        }
        cont.invokeOnCancellation { runCatching { recognizer.destroy() }; runCatching { read.close() } }
    }

    private fun toBytes(s: ShortArray) = ByteArray(s.size * 2).also { b ->
        for (i in s.indices) { b[2 * i] = (s[i].toInt() and 0xff).toByte(); b[2 * i + 1] = (s[i].toInt() shr 8).toByte() }
    }
}

/** Speaks answers into PCM with the phone's installed TTS voice, for playback on the companion. */
class AnswerVoice(context: Context) : TextToSpeech.OnInitListener {
    private val cacheDir = context.cacheDir
    private val ready = CompletableDeferred<Boolean>()
    private val waiting = HashMap<String, CompletableDeferred<Boolean>>()
    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        val ok = status == TextToSpeech.SUCCESS && tts.setLanguage(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE
        if (ok) tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit
            override fun onDone(utteranceId: String) { synchronized(waiting) { waiting.remove(utteranceId) }?.complete(true) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) { synchronized(waiting) { waiting.remove(utteranceId) }?.complete(false) }
            override fun onError(utteranceId: String, errorCode: Int) { synchronized(waiting) { waiting.remove(utteranceId) }?.complete(false) }
        })
        ready.complete(ok)
    }

    /** Returns the spoken answer, or null when no offline voice is available. The file is deleted at once. */
    suspend fun synthesize(text: String): Pcm? {
        if (withTimeoutOrNull(5_000) { ready.await() } != true) return null
        val id = "c" + System.nanoTime()
        val file = File(cacheDir, "$id.wav")
        val done = CompletableDeferred<Boolean>()
        synchronized(waiting) { waiting[id] = done }
        try {
            val queued = tts.synthesizeToFile(text, Bundle(), file, id) == TextToSpeech.SUCCESS
            if (!queued || withTimeoutOrNull(20_000) { done.await() } != true) return null
            return withContext(Dispatchers.IO) { runCatching { Wav.read(file.readBytes()) }.getOrNull() }
        } finally {
            synchronized(waiting) { waiting.remove(id) }
            file.delete()
        }
    }

    fun shutdown() = tts.shutdown()

}
