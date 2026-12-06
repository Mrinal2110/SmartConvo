package app.smartconvo.companion

/**
 * IMA ADPCM with self-contained blocks, bit-exact with firmware/esp32-companion/main/adpcm.c.
 * Block: [first sample i16 LE][step index u8][0] + packed 4-bit codes, low nibble first.
 */
class ImaAdpcm {
    private var index = 0

    /** Encodes 1 + 2*dataBytes samples starting at [offset]. Missing samples are treated as silence. */
    fun encodeBlock(pcm: ShortArray, offset: Int, dataBytes: Int): ByteArray {
        val out = ByteArray(HEADER + dataBytes)
        fun at(i: Int): Int = if (offset + i < pcm.size) pcm[offset + i].toInt() else 0
        val first = at(0)
        var predictor = first
        index = index.coerceIn(0, 88)
        out[0] = (first and 0xff).toByte()
        out[1] = ((first shr 8) and 0xff).toByte()
        out[2] = index.toByte()
        out[3] = 0
        fun enc(sample: Int): Int {
            var step = STEP[index]
            var diff = sample - predictor
            var code = 0
            if (diff < 0) { code = 8; diff = -diff }
            var delta = step shr 3
            if (diff >= step) { code = code or 4; diff -= step; delta += step }
            step = step shr 1
            if (diff >= step) { code = code or 2; diff -= step; delta += step }
            step = step shr 1
            if (diff >= step) { code = code or 1; delta += step }
            predictor = (if (code and 8 != 0) predictor - delta else predictor + delta).coerceIn(-32768, 32767)
            index = (index + INDEX_ADJ[code]).coerceIn(0, 88)
            return code
        }
        for (i in 0 until dataBytes) {
            val lo = enc(at(1 + 2 * i))
            val hi = enc(at(2 + 2 * i))
            out[HEADER + i] = (lo or (hi shl 4)).toByte()
        }
        return out
    }

    companion object {
        const val HEADER = 4

        fun samplesFor(dataBytes: Int) = 1 + 2 * dataBytes

        /** Decodes one block, or returns null when it is malformed. */
        fun decodeBlock(block: ByteArray, offset: Int = 0, length: Int = block.size - offset): ShortArray? {
            if (length < HEADER) return null
            val idx0 = block[offset + 2].toInt() and 0xff
            if (idx0 > 88) return null
            val dataBytes = length - HEADER
            val out = ShortArray(samplesFor(dataBytes))
            var predictor = ((block[offset].toInt() and 0xff) or (block[offset + 1].toInt() shl 8)).toShort().toInt()
            var index = idx0
            out[0] = predictor.toShort()
            fun dec(code: Int): Short {
                val step = STEP[index]
                var delta = step shr 3
                if (code and 4 != 0) delta += step
                if (code and 2 != 0) delta += step shr 1
                if (code and 1 != 0) delta += step shr 2
                predictor = (if (code and 8 != 0) predictor - delta else predictor + delta).coerceIn(-32768, 32767)
                index = (index + INDEX_ADJ[code]).coerceIn(0, 88)
                return predictor.toShort()
            }
            for (i in 0 until dataBytes) {
                val b = block[offset + HEADER + i].toInt() and 0xff
                out[1 + 2 * i] = dec(b and 0x0f)
                out[2 + 2 * i] = dec(b shr 4)
            }
            return out
        }

        private val STEP = intArrayOf(
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
            50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230,
            253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
            1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327,
            3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442,
            11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794,
            32767,
        )
        private val INDEX_ADJ = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)
    }
}
