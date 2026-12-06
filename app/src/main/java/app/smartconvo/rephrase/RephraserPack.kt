package app.smartconvo.rephrase

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.util.Log
import app.smartconvo.engine.rephrase.ByteBpeTokenizer
import app.smartconvo.engine.rephrase.Rephraser
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The optional rephraser lives outside the APK, in a "rephraser pack": a zip with model.onnx,
 * vocab.json and merges.txt. The app never downloads it and has no internet permission. The person
 * gets the pack once (in their browser, on Wi-Fi, or from another phone) and imports it like a
 * document; every file must match the SHA-256 pinned below, so only the reviewed model can run.
 */
object RephraserPack {
    /** A pack the app accepts: file name inside the zip -> SHA-256 (from scripts/rephraser.sha256). */
    class Known(val id: String, val title: String, val style: ByteBpeTokenizer.Style, val files: Map<String, String>)

    // Filled from scripts/rephraser.sha256 once the evaluation picks a model; empty means no pack is accepted yet.
    val KNOWN: List<Known> = emptyList()

    /** Phones sold as 4 GB report about 3.5–3.8 GB in total; below this the rephraser stays off. */
    const val MIN_TOTAL_RAM_BYTES = 3_300L * 1024 * 1024
    /** Free memory needed at the moment of a question, on top of twice the model file. */
    private const val HEADROOM_BYTES = 512L * 1024 * 1024
    private const val DIR = "rephraser"

    sealed class State {
        data class Unsupported(val reason: String) : State()
        data object NotInstalled : State()
        data class Installed(val pack: Known, val bytes: Long) : State()
    }

    fun state(context: Context): State {
        unsupportedReason(context)?.let { return State.Unsupported(it) }
        val dir = File(context.noBackupFilesDir, DIR)
        val id = File(dir, "pack.id").takeIf { it.exists() }?.readText()?.trim() ?: return State.NotInstalled
        val pack = KNOWN.firstOrNull { it.id == id } ?: return State.NotInstalled
        if (pack.files.keys.any { !File(dir, it).exists() }) return State.NotInstalled
        return State.Installed(pack, pack.files.keys.sumOf { File(dir, it).length() })
    }

    fun unsupportedReason(context: Context): String? {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return when {
            Build.SUPPORTED_64_BIT_ABIS.isEmpty() -> "Needs a 64-bit phone"
            am.isLowRamDevice -> "This phone is marked as a low-memory device"
            mem.totalMem in 1 until MIN_TOTAL_RAM_BYTES -> "Needs a phone with 4 GB of memory or more"
            else -> null
        }
    }

    /** Checked before every question: a busy phone answers without rewording. */
    fun enoughFreeMemory(context: Context, modelBytes: Long): Boolean {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return !mem.lowMemory && mem.availMem > 2 * modelBytes + HEADROOM_BYTES
    }

    /** Copies a pack the person picked into app storage, checking every file. Returns an error message or null. */
    fun import(context: Context, uri: Uri): String? {
        val dir = File(context.noBackupFilesDir, DIR)
        val tmp = File(context.noBackupFilesDir, "$DIR.part").apply { deleteRecursively(); mkdirs() }
        try {
            if (StatFs(context.noBackupFilesDir.path).availableBytes < 1_200L * 1024 * 1024) return "Not enough free storage. The pack needs up to 1 GB while importing."
            val hashes = HashMap<String, String>()
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered(1 shl 16)).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val name = e.name.substringAfterLast('/')
                        if (e.isDirectory || name !in setOf("model.onnx", "vocab.json", "merges.txt")) continue
                        val md = MessageDigest.getInstance("SHA-256")
                        File(tmp, name).outputStream().use { out ->
                            val buf = ByteArray(1 shl 16)
                            while (true) { val n = zip.read(buf); if (n < 0) break; md.update(buf, 0, n); out.write(buf, 0, n) }
                        }
                        hashes[name] = md.digest().joinToString("") { "%02x".format(it) }
                    }
                }
            } ?: return "The file could not be opened."
            val pack = KNOWN.firstOrNull { k -> k.files.all { (f, sha) -> hashes[f] == sha } }
                ?: return "This isn't a SmartConvo rephraser pack, or it is damaged. Nothing was installed."
            File(tmp, "pack.id").writeText(pack.id)
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) return "Could not install the pack."
            return null
        } catch (e: Exception) {
            Log.w("RephraserPack", "import failed", e)
            return "The pack could not be read (${e.javaClass.simpleName})."
        } finally {
            tmp.deleteRecursively()
        }
    }

    fun remove(context: Context) { File(context.noBackupFilesDir, DIR).deleteRecursively() }

    fun load(context: Context, pack: Known): Rephraser? = try {
        Rephraser.load(File(context.noBackupFilesDir, DIR), pack.style, threads = 4)
    } catch (e: Throwable) {
        Log.w("RephraserPack", "rephraser unavailable", e)
        null
    }
}
