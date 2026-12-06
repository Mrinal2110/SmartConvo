package app.smartconvo.companion

import java.io.ByteArrayOutputStream

/**
 * Phone side of the companion protocol, free of Android types so it can be unit tested.
 * Feed it what the device sends; it reports finished questions and builds the reply packets.
 *
 * Only the latest turn is ever answered: anything for an older turn (a late answer after
 * the person asked again, or packets that arrive after a reconnect) is dropped.
 */
class PhoneSession(private val maxQuestionSeconds: Int = 15) {
    sealed interface Event {
        /** A whole spoken question, decoded to 16 kHz PCM. */
        data class Question(val turn: Int, val audio: Pcm) : Event
        /** The device abandoned the turn (press too short, link trouble). */
        data class Cancelled(val turn: Int) : Event
        /** The person tapped the device to stop the answer. */
        data class Stopped(val turn: Int) : Event
        data class PlaybackDone(val turn: Int) : Event
    }

    /** The device's current turn, or 0 when none is active. */
    @Volatile var currentTurn = 0; private set
    private var collecting = false
    private var expectedSeq = 0
    private var lostFrames = 0
    private val pcm = ByteArrayOutputStream()
    private val maxBytes get() = maxQuestionSeconds * Protocol.SAMPLE_RATE * 2 + 4096

    @Synchronized
    fun onControl(bytes: ByteArray): Event? {
        val msg = ControlMessage.decode(bytes) ?: return null
        return when (msg.type) {
            Protocol.TALK_START -> {
                currentTurn = msg.turn; collecting = true; expectedSeq = 0; lostFrames = 0; pcm.reset(); null
            }
            Protocol.TALK_END -> {
                if (msg.turn != currentTurn || !collecting) return null
                collecting = false
                Event.Question(msg.turn, Pcm(toShorts(pcm.toByteArray()), Protocol.SAMPLE_RATE)).also { pcm.reset() }
            }
            Protocol.TALK_CANCEL -> {
                if (msg.turn == currentTurn) { collecting = false; pcm.reset() }
                Event.Cancelled(msg.turn)
            }
            Protocol.STOP -> if (msg.turn == currentTurn) Event.Stopped(msg.turn) else null
            Protocol.PLAYBACK_DONE -> if (msg.turn == currentTurn) Event.PlaybackDone(msg.turn) else null
            else -> null
        }
    }

    @Synchronized
    fun onAudio(bytes: ByteArray) {
        val frame = AudioFrame.decode(bytes) ?: return
        if (!collecting || frame.turn != currentTurn) return
        val samples = ImaAdpcm.decodeBlock(frame.block) ?: return
        if (frame.seq != expectedSeq) {
            // A lost frame: keep timing by inserting silence instead of shifting the speech.
            val missing = ((frame.seq - expectedSeq) and 0xffff).coerceAtMost(8)
            lostFrames += missing
            repeat(missing * samples.size) { if (pcm.size() < maxBytes) { pcm.write(0); pcm.write(0) } }
        }
        expectedSeq = (frame.seq + 1) and 0xffff
        if (pcm.size() + samples.size * 2 > maxBytes) return
        for (s in samples) { pcm.write(s.toInt() and 0xff); pcm.write((s.toInt() shr 8) and 0xff) }
    }

    fun isCurrent(turn: Int) = turn != 0 && turn == currentTurn

    /** Forget the active turn, e.g. when the link drops. */
    @Synchronized
    fun reset() { currentTurn = 0; collecting = false; pcm.reset() }

    companion object {
        fun ready() = ControlMessage(Protocol.READY, 0, byteArrayOf(Protocol.VERSION.toByte()))
        fun unpair() = ControlMessage(Protocol.UNPAIR, 0)
        fun thinking(turn: Int, text: String) =
            ControlMessage(Protocol.STATUS, turn, byteArrayOf(Protocol.STATUS_THINKING.toByte()) + TextFit.utf8(text, Protocol.CTRL_MAX_PAYLOAD - 1))
        fun answerText(turn: Int, text: String) = ControlMessage.text(Protocol.ANSWER_TEXT, turn, text)
        fun error(turn: Int, text: String) = ControlMessage.text(Protocol.ERROR, turn, text)

        /** AUDIO_START, the ADPCM frames and AUDIO_END for an answer, sized for the negotiated MTU. */
        fun answerAudio(turn: Int, audio: Pcm, mtu: Int): Triple<ControlMessage, List<AudioFrame>, ControlMessage> {
            val pcm16 = Resampler.to(audio, Protocol.SAMPLE_RATE).samples
            val dataBytes = Protocol.blockDataBytes(mtu)
            val per = ImaAdpcm.samplesFor(dataBytes)
            val enc = ImaAdpcm()
            val frames = ArrayList<AudioFrame>(pcm16.size / per + 1)
            var off = 0; var seq = 0
            while (off < pcm16.size) {
                val n = minOf(per, pcm16.size - off)
                // The last block is shortened to whole bytes so no padding noise is played.
                val bytes = if (n == per) dataBytes else maxOf(0, (n - 1) / 2)
                frames += AudioFrame(turn, seq and 0xffff, enc.encodeBlock(pcm16, off, bytes))
                off += ImaAdpcm.samplesFor(bytes); seq++
            }
            val start = ControlMessage(Protocol.AUDIO_START, turn, u32Bytes(pcm16.size.toLong()) + u16Bytes(Protocol.SAMPLE_RATE))
            val end = ControlMessage(Protocol.AUDIO_END, turn, u16Bytes(frames.size and 0xffff))
            return Triple(start, frames, end)
        }

        private fun toShorts(b: ByteArray) = ShortArray(b.size / 2) { ((b[2 * it].toInt() and 0xff) or (b[2 * it + 1].toInt() shl 8)).toShort() }
    }
}
