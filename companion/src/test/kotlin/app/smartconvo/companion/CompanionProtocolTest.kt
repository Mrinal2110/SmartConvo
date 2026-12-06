package app.smartconvo.companion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompanionProtocolTest {
    /** Same integer-only signal as firmware/esp32-companion/test/adpcm_golden.c. */
    private fun signal(n: Int): ShortArray {
        var lcg = 12345L
        var tri = 0; var dir = 1
        return ShortArray(n) { i ->
            lcg = (lcg * 1103515245L + 12345L) and 0xffffffffL
            val noise = ((lcg ushr 16) and 0x7ff).toInt() - 1024
            tri += dir * 600
            if (tri > 20000 || tri < -20000) dir = -dir
            val v = tri + noise + (if ((i / 400) % 2 != 0) 8000 else -8000)
            v.coerceIn(-32768, 32767).toShort()
        }
    }

    @Test
    fun adpcmMatchesFirmwareBitForBit() {
        val golden = javaClass.getResource("/adpcm_golden.txt")!!.readText().lines().filter { it.isNotBlank() }
        val blocks = golden.filterNot { it.startsWith("sum") }
        val sums = golden.filter { it.startsWith("sum") }.map { it.removePrefix("sum ").toLong() }
        val per = ImaAdpcm.samplesFor(236)
        val pcm = signal(per * blocks.size)
        val enc = ImaAdpcm()
        blocks.forEachIndexed { b, hex ->
            val block = enc.encodeBlock(pcm, b * per, 236)
            assertEquals(hex, block.joinToString("") { "%02x".format(it) }, "block $b")
            val dec = ImaAdpcm.decodeBlock(block)!!
            assertEquals(sums[b], dec.sumOf { it.toLong() }, "decoded sum $b")
        }
    }

    @Test
    fun adpcmRoundTripIsClose() {
        val tone = ShortArray(4000) { (sin(2 * PI * 440 * it / 16000.0) * 12000).toInt().toShort() }
        val enc = ImaAdpcm()
        val per = ImaAdpcm.samplesFor(100)
        var err = 0L; var n = 0
        var off = 0
        while (off + per <= tone.size) {
            val dec = ImaAdpcm.decodeBlock(enc.encodeBlock(tone, off, 100))!!
            for (i in dec.indices) { err += abs(dec[i] - tone[off + i]); n++ }
            off += per
        }
        assertTrue(err / n < 300, "mean error ${err / n}")
    }

    @Test
    fun questionIsCollectedAndStaleTurnsAreIgnored() {
        val s = PhoneSession()
        val per = ImaAdpcm.samplesFor(236)
        val pcm = signal(per * 3)
        val enc = ImaAdpcm()
        assertNull(s.onControl(ControlMessage(Protocol.TALK_START, 7, byteArrayOf(1, 0x80.toByte(), 0x3e)).encode()))
        for (i in 0 until 3) s.onAudio(AudioFrame(7, i, enc.encodeBlock(pcm, i * per, 236)).encode())
        s.onAudio(AudioFrame(6, 3, enc.encodeBlock(pcm, 0, 236)).encode()) // old turn: dropped
        assertNull(s.onControl(ControlMessage(Protocol.TALK_END, 6).encode()))
        val q = assertIs<PhoneSession.Event.Question>(s.onControl(ControlMessage(Protocol.TALK_END, 7, u16Bytes(3) + u16Bytes(90)).encode()))
        assertEquals(per * 3, q.audio.samples.size)
        assertTrue(s.isCurrent(7))
        // A newer press makes turn 7 stale, so its answer must not be sent.
        s.onControl(ControlMessage(Protocol.TALK_START, 8).encode())
        assertTrue(!s.isCurrent(7))
    }

    @Test
    fun lostFramesBecomeSilenceNotShift() {
        val s = PhoneSession()
        val enc = ImaAdpcm()
        val pcm = signal(2000)
        s.onControl(ControlMessage(Protocol.TALK_START, 1).encode())
        s.onAudio(AudioFrame(1, 0, enc.encodeBlock(pcm, 0, 50)).encode())
        s.onAudio(AudioFrame(1, 2, enc.encodeBlock(pcm, 0, 50)).encode())
        val q = assertIs<PhoneSession.Event.Question>(s.onControl(ControlMessage(Protocol.TALK_END, 1).encode()))
        assertEquals(ImaAdpcm.samplesFor(50) * 3, q.audio.samples.size)
    }

    @Test
    fun answerAudioFitsMtuAndKeepsAllSamples() {
        val audio = Pcm(ShortArray(24000) { (sin(it / 10.0) * 8000).toInt().toShort() }, 24000)
        val (start, frames, end) = PhoneSession.answerAudio(5, audio, 247)
        frames.forEach { assertTrue(it.encode().size <= 247 - 3) }
        val total = frames.sumOf { ImaAdpcm.decodeBlock(it.block)!!.size }
        val announced = (start.payload[0].toInt() and 0xff) or ((start.payload[1].toInt() and 0xff) shl 8) or ((start.payload[2].toInt() and 0xff) shl 16)
        assertTrue(abs(total - announced) <= 1, "total $total announced $announced")
        assertEquals(16000, announced, "one second at 16 kHz")
        assertEquals(frames.size, u16(end.payload, 0))
        assertEquals(frames.indices.toList(), frames.map { it.seq })
    }

    @Test
    fun textIsCutOnWordsWithinBytes() {
        val long = "The warranty for the Ravi blender model RB-200 covers the motor for five years and other parts for two years from purchase. ".repeat(4)
        val b = TextFit.utf8(long, 240)
        assertTrue(b.size <= 240)
        val s = b.toString(Charsets.UTF_8)
        assertTrue(s.endsWith("..."))
        assertTrue(!s.contains("  "))
        val hindi = "वारंटी पाँच साल की है ".repeat(30)
        val h = TextFit.utf8(hindi, 240)
        assertTrue(h.size <= 240)
        assertTrue(!h.toString(Charsets.UTF_8).contains('�'), "no broken characters")
        assertEquals("short", TextFit.utf8("  short ", 240).toString(Charsets.UTF_8))
    }

    @Test
    fun wavIsReadAndResampled() {
        val rate = 22050
        val n = rate / 2
        val data = ByteArray(n * 4)
        for (i in 0 until n) {
            val v = (sin(2 * PI * 300 * i / rate) * 10000).toInt()
            for (c in 0..1) { data[4 * i + 2 * c] = (v and 0xff).toByte(); data[4 * i + 2 * c + 1] = (v shr 8).toByte() }
        }
        fun le(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
        val fmt = byteArrayOf(1, 0, 2, 0) + le(rate) + le(rate * 4) + byteArrayOf(4, 0, 16, 0)
        val wav = "RIFF".toByteArray() + le(36 + data.size) + "WAVE".toByteArray() + "fmt ".toByteArray() + le(16) + fmt + "data".toByteArray() + le(data.size) + data
        val pcm = Wav.read(wav)
        assertEquals(rate, pcm.rate); assertEquals(n, pcm.samples.size)
        val r = Resampler.to(pcm, 16000)
        assertEquals(8000, r.samples.size)
        val peak = r.samples.maxOf { abs(it.toInt()) }
        assertTrue(peak in 9000..10500, "peak $peak")
    }

    @Test
    fun controlMessagesRoundTrip() {
        val m = PhoneSession.thinking(300, "You: what is the warranty?")
        val d = ControlMessage.decode(m.encode())!!
        assertEquals(Protocol.STATUS, d.type); assertEquals(300, d.turn)
        assertEquals(Protocol.STATUS_THINKING, d.payload[0].toInt())
        assertEquals(UuidCheck.SERVICE, Protocol.SERVICE.toString())
    }

    private object UuidCheck { const val SERVICE = "2b1e0001-dec7-4409-b184-cf86134507f5" }
}
