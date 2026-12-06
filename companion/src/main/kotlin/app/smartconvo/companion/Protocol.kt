package app.smartconvo.companion

import java.util.UUID

/** SmartConvo companion protocol v1. See docs/companion-protocol.md and firmware main/proto.h. */
object Protocol {
    const val VERSION = 1
    const val SAMPLE_RATE = 16_000
    const val CODEC_IMA_ADPCM = 1
    const val CTRL_HEADER = 3
    const val CTRL_MAX_PAYLOAD = 240
    const val AUDIO_HEADER = 4
    /** The phone asks for this MTU; audio blocks are sized from what is negotiated. */
    const val PREFERRED_MTU = 247
    /** Phones that cannot reach this MTU are refused: audio would need too many packets. */
    const val MIN_MTU = 100

    private fun uuid(short: Int) = UUID.fromString("2b1e%04x-dec7-4409-b184-cf86134507f5".format(short))
    val SERVICE: UUID = uuid(0x0001)
    val CONTROL: UUID = uuid(0x0002)
    val AUDIO_UP: UUID = uuid(0x0003)
    val AUDIO_DOWN: UUID = uuid(0x0004)
    val INFO: UUID = uuid(0x0005)
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Device -> phone
    const val TALK_START = 0x01
    const val TALK_END = 0x02
    const val TALK_CANCEL = 0x03
    const val PLAYBACK_DONE = 0x04
    const val STOP = 0x05

    // Phone -> device
    const val READY = 0x80
    const val STATUS = 0x81
    const val ANSWER_TEXT = 0x82
    const val AUDIO_START = 0x83
    const val AUDIO_END = 0x84
    const val ERROR = 0x85
    const val UNPAIR = 0x86

    const val STATUS_THINKING = 1

    /** ADPCM data bytes per audio frame for an ATT MTU (3 bytes ATT header, 4 frame header, 4 block header). */
    fun blockDataBytes(mtu: Int): Int = (mtu - 3 - AUDIO_HEADER - ImaAdpcm.HEADER).coerceIn(1, 236)
}

data class ControlMessage(val type: Int, val turn: Int, val payload: ByteArray = ByteArray(0)) {
    fun encode(): ByteArray {
        require(payload.size <= Protocol.CTRL_MAX_PAYLOAD) { "control payload too large" }
        return byteArrayOf(type.toByte(), (turn and 0xff).toByte(), ((turn shr 8) and 0xff).toByte()) + payload
    }

    val text: String get() = payload.toString(Charsets.UTF_8)

    override fun equals(other: Any?) = other is ControlMessage && other.type == type && other.turn == turn && other.payload.contentEquals(payload)
    override fun hashCode() = (type * 31 + turn) * 31 + payload.contentHashCode()

    companion object {
        fun decode(bytes: ByteArray): ControlMessage? {
            if (bytes.size < Protocol.CTRL_HEADER) return null
            return ControlMessage(bytes[0].toInt() and 0xff, u16(bytes, 1), bytes.copyOfRange(Protocol.CTRL_HEADER, bytes.size))
        }

        fun text(type: Int, turn: Int, text: String) = ControlMessage(type, turn, TextFit.utf8(text, Protocol.CTRL_MAX_PAYLOAD))
    }
}

data class AudioFrame(val turn: Int, val seq: Int, val block: ByteArray) {
    fun encode(): ByteArray = ByteArray(Protocol.AUDIO_HEADER + block.size).also {
        putU16(it, 0, turn); putU16(it, 2, seq); block.copyInto(it, Protocol.AUDIO_HEADER)
    }

    override fun equals(other: Any?) = other is AudioFrame && other.turn == turn && other.seq == seq && other.block.contentEquals(block)
    override fun hashCode() = (turn * 31 + seq) * 31 + block.contentHashCode()

    companion object {
        fun decode(bytes: ByteArray): AudioFrame? {
            if (bytes.size < Protocol.AUDIO_HEADER + ImaAdpcm.HEADER) return null
            return AudioFrame(u16(bytes, 0), u16(bytes, 2), bytes.copyOfRange(Protocol.AUDIO_HEADER, bytes.size))
        }
    }
}

internal fun u16(b: ByteArray, at: Int) = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)
internal fun putU16(b: ByteArray, at: Int, v: Int) { b[at] = (v and 0xff).toByte(); b[at + 1] = ((v shr 8) and 0xff).toByte() }
internal fun u16Bytes(v: Int) = ByteArray(2).also { putU16(it, 0, v) }
internal fun u32Bytes(v: Long) = byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte(), ((v shr 16) and 0xff).toByte(), ((v shr 24) and 0xff).toByte())
