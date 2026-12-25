package com.folenzo.app.security

import android.content.Context
import java.io.File

/**
 * The original file of each document, kept so View can show it as it was (not our extracted text).
 *
 * Stored encrypted in the app's private files (same vault key as the text), one file per document,
 * replaced when a new version is imported and deleted with the document. Opening one for a viewer
 * writes a short-lived plain copy into the private cache ([viewCopy]); those copies are removed the
 * next time a viewer opens and when the app starts ([clearViewCopies]).
 */
class Originals(context: Context) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "originals").apply { mkdirs() }
    private val viewDir = File(app.cacheDir, VIEW_DIR)

    private fun file(docId: String) = File(dir, safe(docId) + ".bin")

    fun has(docId: String): Boolean = file(docId).isFile

    fun save(docId: String, bytes: ByteArray) {
        val tmp = File(dir, safe(docId) + ".tmp")
        tmp.writeBytes(Vault.get(app).sealBytes(bytes))
        if (!tmp.renameTo(file(docId))) { file(docId).delete(); tmp.renameTo(file(docId)) }
    }

    fun read(docId: String): ByteArray? = file(docId).takeIf { it.isFile }?.let { Vault.get(app).openBytes(it.readBytes()) }

    fun delete(docId: String) { file(docId).delete() }

    /** A plain copy in the private cache, for PdfRenderer (needs a seekable file) or another app's read-only view. */
    fun viewCopy(docId: String, name: String): File? {
        val bytes = read(docId) ?: return null
        clearViewCopies()
        viewDir.mkdirs()
        return File(viewDir, safeName(name)).apply { writeBytes(bytes) }
    }

    fun clearViewCopies() { viewDir.listFiles()?.forEach { it.delete() } }

    companion object {
        /** Folder under the cache dir that the FileProvider shares (see res/xml/view_paths.xml). */
        const val VIEW_DIR = "view"
        private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]"), "_")
        private fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").take(120).ifBlank { "document" }
    }
}
