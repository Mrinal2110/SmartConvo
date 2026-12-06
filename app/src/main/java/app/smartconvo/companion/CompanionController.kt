package app.smartconvo.companion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the phone needs from the answer engine for one spoken question. */
data class CompanionAnswer(val display: String, val speech: String)

enum class LinkState { NOT_PAIRED, SEARCHING, PAIRING, CONNECTING, CONNECTED, DISCONNECTED }

data class CompanionUi(
    val state: LinkState = LinkState.NOT_PAIRED,
    val deviceName: String? = null,
    val message: String? = null,
    val found: List<FoundCompanion> = emptyList(),
    /** True after a live link dropped: the Ask screen offers the phone's microphone. */
    val lostLink: Boolean = false,
    val firmware: String? = null,
)

/**
 * Glue between the companion over BLE and the phone's brain: it receives a spoken question,
 * transcribes it, asks the answer engine, then sends the short text and spoken answer back.
 * Everything runs on the phone, offline; the companion is only microphone, speaker and screen.
 */
class CompanionController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val ask: suspend (String) -> CompanionAnswer?,
) {
    private val prefs = context.getSharedPreferences("companion", 0)
    private val session = PhoneSession()
    private val transcriber = DeviceTranscriber(context)
    private val voice = AnswerVoice(context)
    private val link = CompanionLink(context, ::onControl, session::onAudio, ::onLinkLost)
    private val _ui = MutableStateFlow(CompanionUi())
    val ui: StateFlow<CompanionUi> = _ui.asStateFlow()

    private var connectJob: Job? = null
    private var scanJob: Job? = null
    private var turnJob: Job? = null

    private var savedAddress: String?
        get() = prefs.getString("address", null)
        set(v) { prefs.edit().apply { if (v == null) remove("address") else putString("address", v) }.apply() }
    private var savedName: String?
        get() = prefs.getString("name", null)
        set(v) { prefs.edit().apply { if (v == null) remove("name") else putString("name", v) }.apply() }

    val transcriptionSupported get() = transcriber.supported

    init {
        if (savedAddress != null) _ui.value = CompanionUi(LinkState.DISCONNECTED, savedName)
    }

    /** Permissions to request before any Bluetooth call. RECORD_AUDIO is needed by the speech recognizer. */
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.RECORD_AUDIO)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.RECORD_AUDIO)

    fun hasPermissions() = requiredPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    fun explainPermissions() = note("SmartConvo needs Bluetooth to reach the companion and microphone access for its speech recognizer. Nothing is recorded or sent anywhere.")

    private fun bluetoothReady(): Boolean {
        if (!hasPermissions()) { note("Allow Bluetooth and microphone access to use the companion."); return false }
        if (!link.bluetoothOn) { note("Turn on Bluetooth to use the companion."); return false }
        return true
    }

    /** Called when the app opens: quietly reconnect to the paired companion. */
    fun start() {
        if (savedAddress != null && hasPermissions() && link.bluetoothOn && connectJob?.isActive != true) connect(auto = true)
    }

    fun search() {
        if (!bluetoothReady()) return
        scanJob?.cancel()
        _ui.update { it.copy(state = LinkState.SEARCHING, found = emptyList(), message = "Looking for companions. On the device, tap the screen to allow pairing.") }
        scanJob = scope.launch {
            runCatching {
                withTimeoutOrNull(20_000) {
                    link.scan().collect { f -> _ui.update { u -> u.copy(found = (u.found.filter { it.address != f.address } + f).sortedByDescending { it.rssi }) } }
                }
            }.onFailure { note(it.message) }
            _ui.update { u ->
                if (u.state != LinkState.SEARCHING) u
                else u.copy(state = if (savedAddress != null) LinkState.DISCONNECTED else LinkState.NOT_PAIRED,
                    message = if (u.found.isEmpty()) "No companion found. Make sure it is on and nearby." else u.message)
            }
        }
    }

    fun pair(device: FoundCompanion) {
        if (!bluetoothReady()) return
        scanJob?.cancel()
        connectJob?.cancel()
        _ui.update { it.copy(state = LinkState.PAIRING, deviceName = device.name, message = "Type the 6-digit code shown on the companion when Android asks for it.") }
        connectJob = scope.launch {
            val ok = runCatching { link.bond(device.address) }.getOrDefault(false)
            if (!ok) {
                _ui.update { it.copy(state = if (savedAddress != null) LinkState.DISCONNECTED else LinkState.NOT_PAIRED, message = "Pairing did not finish. Check the code and try again.") }
                return@launch
            }
            savedAddress?.takeIf { it != device.address }?.let { link.removeBond(it) }
            savedAddress = device.address
            savedName = device.name
            connectNow(device.address, auto = false)
        }
    }

    fun connect(auto: Boolean = false) {
        val address = savedAddress ?: return
        if (!bluetoothReady()) return
        connectJob?.cancel()
        connectJob = scope.launch { connectNow(address, auto) }
    }

    private suspend fun connectNow(address: String, auto: Boolean) {
        var attempt = 0
        while (scope.isActive) {
            _ui.update { it.copy(state = LinkState.CONNECTING, message = if (attempt == 0 && !auto) null else "Waiting for the companion to come in range. It connects by itself.") }
            val result = runCatching {
                val info = link.connect(address, autoConnect = auto || attempt > 0)
                link.sendControl(PhoneSession.ready().encode())
                info
            }
            result.onSuccess { info ->
                val fw = if (info.size > 2) info.copyOfRange(2, info.size).toString(Charsets.UTF_8) else null
                _ui.update { it.copy(state = LinkState.CONNECTED, message = null, lostLink = false, firmware = fw, deviceName = savedName) }
                return
            }
            link.close()
            val msg = result.exceptionOrNull()?.message
            if (msg?.contains("not paired") == true) {
                _ui.update { it.copy(state = LinkState.DISCONNECTED, message = msg) }
                return
            }
            attempt++
            _ui.update { it.copy(state = LinkState.DISCONNECTED, message = msg) }
            delay(if (attempt < 3) 2_000L else 10_000L)
        }
    }

    /** Forget the companion on both sides. */
    fun forget() {
        val address = savedAddress
        connectJob?.cancel(); turnJob?.cancel()
        scope.launch {
            runCatching { link.sendControl(PhoneSession.unpair().encode()) }
            link.close()
            val removed = address?.let { link.removeBond(it) } ?: true
            savedAddress = null; savedName = null
            session.reset()
            _ui.value = CompanionUi(
                LinkState.NOT_PAIRED,
                message = if (removed) "Companion forgotten." else "Companion forgotten in SmartConvo. Also remove it in Android Bluetooth settings.",
            )
        }
    }

    fun dismissLostLink() = _ui.update { it.copy(lostLink = false) }

    fun close() {
        connectJob?.cancel(); scanJob?.cancel(); turnJob?.cancel()
        link.close()
        voice.shutdown()
    }

    private fun note(message: String?) = _ui.update { it.copy(message = message) }

    private fun onLinkLost() {
        session.reset()
        // A drop while still setting up is retried by connectNow itself.
        if (_ui.value.state != LinkState.CONNECTED) return
        turnJob?.cancel()
        _ui.update { it.copy(state = LinkState.DISCONNECTED, lostLink = true, message = "Companion disconnected. You can keep asking with the phone.") }
        // Keep trying in the background; the device advertises again as soon as it can.
        connect(auto = true)
    }

    private fun onControl(bytes: ByteArray) {
        when (val e = session.onControl(bytes)) {
            is PhoneSession.Event.Question -> { turnJob?.cancel(); turnJob = scope.launch(Dispatchers.Default) { answer(e.turn, e.audio) } }
            is PhoneSession.Event.Cancelled, is PhoneSession.Event.Stopped -> turnJob?.cancel()
            is PhoneSession.Event.PlaybackDone, null -> Unit
        }
    }

    private suspend fun send(m: ControlMessage) = link.sendControl(m.encode())

    private suspend fun answer(turn: Int, audio: Pcm) {
        try {
            val heard = when (val r = transcriber.transcribe(audio)) {
                is DeviceTranscriber.Result.Text -> r.text
                is DeviceTranscriber.Result.Failed -> { if (session.isCurrent(turn)) send(PhoneSession.error(turn, r.message)); return }
            }
            if (!session.isCurrent(turn)) return
            send(PhoneSession.thinking(turn, "You: $heard"))
            val a = ask(heard)
            if (!session.isCurrent(turn)) return
            if (a == null) { send(PhoneSession.error(turn, "Open SmartConvo on the phone and choose Merchant or Personal first.")); return }
            send(PhoneSession.answerText(turn, DeviceText.clean(a.display)))
            val spoken = voice.synthesize(a.speech) ?: return // text only: no offline voice installed
            if (!session.isCurrent(turn)) return
            val (start, frames, end) = PhoneSession.answerAudio(turn, spoken, link.mtu)
            send(start)
            for (f in frames) {
                if (!session.isCurrent(turn)) return
                link.sendAudio(f.encode())
            }
            send(end)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // A link error here is reported through the disconnect path; nothing else to do.
        }
    }
}

/** The companion's font covers Latin text; map common typography to plain characters. */
object DeviceText {
    fun clean(s: String): String = s
        .replace('‘', '\'').replace('’', '\'')
        .replace('“', '"').replace('”', '"')
        .replace('–', '-').replace('—', '-')
        .replace("…", "...").replace("₹", "Rs ")
        .replace(' ', ' ').replace('×', 'x')
}
