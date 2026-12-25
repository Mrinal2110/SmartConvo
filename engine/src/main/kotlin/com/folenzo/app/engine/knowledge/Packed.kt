package com.folenzo.app.engine.knowledge

import java.io.InputStream
import java.security.MessageDigest
import java.util.Random
import java.util.zip.GZIPInputStream

/**
 * The engine's own lists (word families, places, tables and so on). The build packs each one from `resources/knowledge/`
 * under a name and in a form that says nothing about it (see `engine/build.gradle.kts`, which must match this file). It
 * keeps the lists from being copied straight out of the app; it is not a secret, since the app itself can read them.
 */
internal object Packed {
    /** The list called [name] ("places.json", "medicines.tsv.gz"), as it was before packing; null when there is none. */
    fun open(name: String): InputStream? {
        val hash = MessageDigest.getInstance("SHA-256").digest(name.toByteArray())
        val path = "d/" + hash.take(6).joinToString("") { "%02x".format(it) }
        val bytes = Packed::class.java.classLoader!!.getResourceAsStream(path)?.use { it.readBytes() } ?: return null
        val key = ByteArray(bytes.size).also { Random(hash.drop(6).take(8).fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }).nextBytes(it) }
        for (i in bytes.indices) bytes[i] = (bytes[i].toInt() xor key[i].toInt()).toByte()
        return bytes.inputStream().let { if (name.endsWith(".gz")) it else GZIPInputStream(it) }
    }
}
