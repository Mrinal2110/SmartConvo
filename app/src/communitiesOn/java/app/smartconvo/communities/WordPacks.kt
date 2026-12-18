package app.smartconvo.communities

import android.app.Application
import android.content.Context
import app.smartconvo.BuildConfig
import app.smartconvo.engine.knowledge.Knowledge
import app.smartconvo.engine.knowledge.KnowledgePack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Word packs: the synonyms and answer rules the cloud learned and a person approved, signed by the cloud.
 *
 * At start, a pack downloaded earlier is checked again (signature and hashes) and handed to the engine before its
 * first question; anything wrong and the bundled words stay. Then, at most once a day, the app asks the cloud for
 * a newer pack; a new one is used from the next start. Only word lists come down; nothing about the person goes up.
 */
internal object WordPacks {
    private const val PREFS = "dore_packs"
    private const val CHECKED = "checked_at"
    private const val DAY_MS = 24 * 3600 * 1000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(app: Application) {
        val key = BuildConfig.PACK_PUBLIC_KEY
        if (key.isEmpty() || BuildConfig.DORE_API_URL.isEmpty()) return
        val dir = File(app.filesDir, "word-pack")
        runCatching { load(dir, key) }.getOrNull()?.let { Knowledge.useDownloaded(it) }
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong(CHECKED, 0) < DAY_MS) return
        scope.launch {
            runCatching { update(app, dir, key) }
            prefs.edit().putLong(CHECKED, System.currentTimeMillis()).apply()
        }
    }

    private fun load(dir: File, key: String): Map<String, String>? {
        val manifest = File(dir, "manifest.json").takeIf { it.isFile }?.readBytes() ?: return null
        val sig = File(dir, "manifest.sig").takeIf { it.isFile }?.readText() ?: return null
        val m = KnowledgePack.manifest(manifest, sig, key) ?: return null
        return KnowledgePack.files(m) { name -> File(dir, name).takeIf { it.isFile }?.readBytes() }
    }

    private fun update(app: Application, dir: File, key: String) {
        val base = BuildConfig.DORE_API_URL.trimEnd('/') + "/v1/packs/latest/"
        val manifest = get(base + "manifest.json") ?: return
        val sig = get(base + "manifest.sig")?.decodeToString() ?: return
        val m = KnowledgePack.manifest(manifest, sig, key) ?: return
        val have = File(dir, "manifest.json").takeIf { it.isFile }?.readBytes()
            ?.let { KnowledgePack.manifest(it, File(dir, "manifest.sig").readText(), key) }
        if (have != null && have.packVersion >= m.packVersion) return
        val files = m.files.keys.associateWith { get(base + it) ?: return }
        KnowledgePack.files(m) { files[it] } ?: return
        // Write next to the old pack, then swap, so a half-written pack is never used.
        val tmp = File(app.filesDir, "word-pack.new").apply { deleteRecursively(); mkdirs() }
        files.forEach { (name, bytes) -> File(tmp, name).writeBytes(bytes) }
        File(tmp, "manifest.json").writeBytes(manifest)
        File(tmp, "manifest.sig").writeText(sig)
        dir.deleteRecursively()
        tmp.renameTo(dir)
    }

    private fun get(url: String): ByteArray? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (conn.responseCode != 200) null else conn.inputStream.use { it.readBytes() }.takeIf { it.size < 8 * 1024 * 1024 }
        } finally { conn.disconnect() }
    }
}
