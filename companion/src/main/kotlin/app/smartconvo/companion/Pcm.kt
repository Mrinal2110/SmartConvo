package app.smartconvo.companion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Mono 16-bit PCM at [rate] Hz. */
class Pcm(val samples: ShortArray, val rate: Int) {
    val durationMs: Long get() = samples.size * 1000L / rate
}

object Wav {
    /** Reads a RIFF/WAVE file with 16-bit PCM (any channel count, mixed down to mono). */
    fun read(bytes: ByteArray): Pcm {
        require(bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WAVE") { "not a WAV file" }
        var pos = 12
        var channels = 0; var rate = 0; var bits = 0; var format = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            var size = le32(bytes, pos + 4)
            val body = pos + 8
            if (size < 0 || body + size > bytes.size) size = bytes.size - body // streamed TTS files may leave sizes unset
            when (id) {
                "fmt " -> {
                    format = u16(bytes, body); channels = u16(bytes, body + 2)
                    rate = le32(bytes, body + 4); bits = u16(bytes, body + 14)
                }
                "data" -> {
                    require(format == 1 || format == 0xFFFE) { "WAV is not PCM" }
                    require(bits == 16 && channels >= 1 && rate > 0) { "WAV must be 16-bit PCM" }
                    val frames = size / (2 * channels)
                    val out = ShortArray(frames)
                    for (f in 0 until frames) {
                        var acc = 0
                        for (c in 0 until channels) {
                            val at = body + (f * channels + c) * 2
                            acc += ((bytes[at].toInt() and 0xff) or (bytes[at + 1].toInt() shl 8)).toShort().toInt()
                        }
                        out[f] = (acc / channels).toShort()
                    }
                    return Pcm(out, rate)
                }
            }
            pos = body + size + (size and 1)
        }
        throw IllegalArgumentException("WAV has no data chunk")
    }

    private fun le32(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8) or ((b[at + 2].toInt() and 0xff) shl 16) or (b[at + 3].toInt() shl 24)
}

object Resampler {
    /** Band-limited resampling (windowed sinc, 16 taps a side). Good enough for speech. */
    fun to(pcm: Pcm, rate: Int): Pcm {
        if (pcm.rate == rate) return pcm
        val ratio = rate.toDouble() / pcm.rate
        val cutoff = minOf(1.0, ratio) * 0.95
        val taps = 16
        val outLen = (pcm.samples.size * ratio).toLong().toInt()
        val out = ShortArray(outLen)
        val src = pcm.samples
        for (i in 0 until outLen) {
            val t = i / ratio
            val center = t.toInt()
            var acc = 0.0; var norm = 0.0
            for (k in center - taps + 1..center + taps) {
                if (k < 0 || k >= src.size) continue
                val x = t - k
                val sinc = if (x == 0.0) 1.0 else sin(PI * x * cutoff) / (PI * x * cutoff)
                val w = 0.5 + 0.5 * cos(PI * x / taps)
                val c = sinc * w
                acc += src[k] * c; norm += c
            }
            out[i] = (if (norm != 0.0) acc / norm else 0.0).roundToInt().coerceIn(-32768, 32767).toShort()
        }
        return Pcm(out, rate)
    }
}
