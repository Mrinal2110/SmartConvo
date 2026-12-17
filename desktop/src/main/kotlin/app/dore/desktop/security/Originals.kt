package app.dore.desktop.security

import java.io.File

/** Encrypted copies of imported files, so the original can be shown later. Deleted with the document. */
class Originals(private val dir: File, private val vault: Vault) {
    init { dir.mkdirs() }

    private fun file(docId: String) = File(dir, safe(docId) + ".bin")

    fun has(docId: String): Boolean = file(docId).isFile

    fun save(docId: String, bytes: ByteArray) {
        val tmp = File(dir, safe(docId) + ".tmp")
        tmp.writeBytes(vault.sealBytes(bytes))
        if (!tmp.renameTo(file(docId))) { file(docId).delete(); tmp.renameTo(file(docId)) }
    }

    fun read(docId: String): ByteArray? = file(docId).takeIf { it.isFile }?.let { vault.openBytes(it.readBytes()) }

    fun delete(docId: String) { file(docId).delete() }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]"), "_")
}
