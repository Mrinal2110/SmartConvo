package com.folenzo.app.engine.extract

/**
 * Reads the "compound file" container that old Office files (.doc, .xls, .ppt, Office 97-2003) are stored
 * in: a small file system of named streams inside one file ([MS-CFB]). Written for this app, no library.
 * It only reads streams into memory; nothing is executed (macros live in their own streams and are never
 * opened) and nothing is written to disk.
 *
 * Safety: every sector chain is bounded by the number of sectors in the file and stops on a loop, stream
 * sizes are capped, and anything out of range is treated as a damaged file.
 */
class OleFile private constructor(private val data: ByteArray) {
    private val sectorSize: Int
    private val miniSectorSize: Int
    private val miniCutoff: Long
    private val fat: IntArray
    private val miniFat: IntArray
    private val entries: List<Entry>
    private val miniStream: ByteArray

    private class Entry(val name: String, val type: Int, val left: Int, val right: Int, val child: Int, val start: Int, val size: Long)

    init {
        if (!isOle(data) || data.size < 512) throw damaged()
        val major = u16(0x1A)
        val shift = u16(0x1E)
        if (shift !in 7..16) throw damaged()
        sectorSize = 1 shl shift
        miniSectorSize = 1 shl u16(0x20).coerceIn(4, 12)
        miniCutoff = u32(0x38).toLong().takeIf { it > 0 } ?: 4096L
        val sectorCount = ((data.size - sectorSize).coerceAtLeast(0) / sectorSize) + 1

        // DIFAT: the first 109 FAT sector numbers sit in the header, the rest in a chain of DIFAT sectors.
        val fatSectors = ArrayList<Int>()
        for (i in 0 until 109) { val s = i32(0x4C + i * 4); if (s >= 0) fatSectors += s }
        var difat = i32(0x44); var guard = 0
        while (difat >= 0 && guard++ < sectorCount) {
            val off = offsetOf(difat)
            val per = sectorSize / 4 - 1
            for (i in 0 until per) { val s = i32(off + i * 4); if (s >= 0) fatSectors += s }
            difat = i32(off + per * 4)
        }
        val fatInts = IntArray(fatSectors.size * (sectorSize / 4))
        var k = 0
        for (s in fatSectors) { val off = offsetOf(s); for (i in 0 until sectorSize / 4) fatInts[k++] = i32(off + i * 4) }
        fat = fatInts

        val dirBytes = chain(i32(0x30), Long.MAX_VALUE)
        val list = ArrayList<Entry>()
        var p = 0
        while (p + 128 <= dirBytes.size && list.size < MAX_ENTRIES) {
            val nameLen = (dirBytes[p + 64].toInt() and 0xFF) or ((dirBytes[p + 65].toInt() and 0xFF) shl 8)
            val name = if (nameLen in 2..64) String(dirBytes, p, nameLen - 2, Charsets.UTF_16LE) else ""
            val size = if (major == 3) le32(dirBytes, p + 120).toLong() and 0xFFFFFFFFL else le64(dirBytes, p + 120)
            list += Entry(name, dirBytes[p + 66].toInt(), le32(dirBytes, p + 68), le32(dirBytes, p + 72), le32(dirBytes, p + 76), le32(dirBytes, p + 116), size)
            p += 128
        }
        entries = list
        val root = entries.firstOrNull { it.type == 5 } ?: throw damaged()
        miniFat = chain(i32(0x3C), Long.MAX_VALUE).let { b -> IntArray(b.size / 4) { le32(b, it * 4) } }
        miniStream = if (root.start >= 0 && root.size > 0) chain(root.start, root.size) else ByteArray(0)
    }

    /** Names of the streams and folders directly inside the file (not inside embedded objects). */
    fun topLevel(): Set<String> = children(0).map { it.name }.toSet()

    /** A stream directly inside the file, by name (case-insensitive), or null. */
    fun stream(name: String): ByteArray? {
        val e = children(0).firstOrNull { it.type == 2 && it.name.equals(name, ignoreCase = true) } ?: return null
        if (e.size > MAX_STREAM) throw ImportException("This file is too large to process safely.")
        return if (e.size < miniCutoff) miniChain(e.start, e.size) else chain(e.start, e.size)
    }

    private fun children(index: Int): List<Entry> {
        val root = entries.getOrNull(index) ?: return emptyList()
        val out = ArrayList<Entry>(); val seen = HashSet<Int>(); val stack = ArrayDeque<Int>()
        if (root.child >= 0) stack.addLast(root.child)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (i < 0 || i >= entries.size || !seen.add(i)) continue
            val e = entries[i]; out += e
            if (e.left >= 0) stack.addLast(e.left)
            if (e.right >= 0) stack.addLast(e.right)
        }
        return out
    }

    private fun chain(start: Int, size: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var s = start; var guard = 0
        val limit = fat.size
        while (s >= 0 && out.size() < size) {
            if (s >= limit || guard++ > limit) throw damaged()
            val off = offsetOf(s)
            val n = minOf(sectorSize.toLong(), size - out.size()).toInt().coerceAtMost(data.size - off)
            if (n <= 0) break
            out.write(data, off, n)
            s = fat[s]
        }
        return out.toByteArray()
    }

    private fun miniChain(start: Int, size: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var s = start; var guard = 0
        while (s >= 0 && out.size() < size) {
            if (s >= miniFat.size || guard++ > miniFat.size) throw damaged()
            val off = s * miniSectorSize
            if (off >= miniStream.size) throw damaged()
            val n = minOf(miniSectorSize.toLong(), size - out.size()).toInt().coerceAtMost(miniStream.size - off)
            out.write(miniStream, off, n)
            s = miniFat[s]
        }
        return out.toByteArray()
    }

    private fun offsetOf(sector: Int): Int {
        val off = (sector.toLong() + 1) * sectorSize
        if (sector < 0 || off >= data.size) throw damaged()
        return off.toInt()
    }

    private fun u16(o: Int) = (data[o].toInt() and 0xFF) or ((data[o + 1].toInt() and 0xFF) shl 8)
    private fun u32(o: Int) = le32(data, o)
    private fun i32(o: Int) = if (o + 4 <= data.size) le32(data, o) else -1

    companion object {
        private const val MAX_ENTRIES = 50_000
        private const val MAX_STREAM = 60L * 1024 * 1024

        fun isOle(bytes: ByteArray): Boolean = bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() && bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte() &&
            bytes[4] == 0xA1.toByte() && bytes[5] == 0xB1.toByte() && bytes[6] == 0x1A.toByte() && bytes[7] == 0xE1.toByte()

        fun open(bytes: ByteArray): OleFile = try { OleFile(bytes) } catch (e: ImportException) { throw e } catch (e: Exception) { throw damaged() }

        internal fun damaged() = ImportException("This file is damaged and cannot be opened.")

        internal fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        internal fun le32(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
        internal fun le64(b: ByteArray, o: Int) = (le32(b, o).toLong() and 0xFFFFFFFFL) or (le32(b, o + 4).toLong() shl 32)
    }
}
