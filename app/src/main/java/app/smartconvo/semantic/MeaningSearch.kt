package app.smartconvo.semantic

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import app.smartconvo.engine.semantic.MiniLmEmbedder
import java.io.File

/**
 * Decides whether this phone runs MiniLM meaning search and loads it from the APK's assets.
 * Everything is local: the model ships inside the app and nothing is downloaded.
 */
object MeaningSearch {
    sealed class Availability {
        data class Ready(val embedder: MiniLmEmbedder) : Availability()
        /** Exact + keyword search only, with the same evidence checks. */
        data class KeywordOnly(val reason: String) : Availability()
    }

    /**
     * Phones below this total RAM (phones sold as 2 GB or less) use keyword search only. MiniLM int8
     * needs on the order of 100 MB while running; revisit after reference-phone measurements.
     */
    const val MIN_TOTAL_RAM_BYTES = 2L * 1024 * 1024 * 1024

    private const val ASSET_DIR = "minilm"

    fun lowMemoryReason(isLowRamDevice: Boolean, totalRamBytes: Long): String? = when {
        isLowRamDevice -> "This phone is marked as a low-memory device"
        totalRamBytes in 1 until MIN_TOTAL_RAM_BYTES -> "This phone has 2 GB of memory or less"
        else -> null
    }

    /** [checkMemory] = false is for tests that must exercise the model on a small emulator. */
    fun load(context: Context, forceKeywordOnly: Boolean = false, checkMemory: Boolean = true): Availability {
        if (forceKeywordOnly) return Availability.KeywordOnly("Meaning search is turned off")
        if (checkMemory) {
            val am = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            lowMemoryReason(am.isLowRamDevice, mem.totalMem)?.let { return Availability.KeywordOnly(it) }
        }
        return try {
            val names = context.assets.list(ASSET_DIR)?.toSet() ?: emptySet()
            if ("model.onnx" !in names || "vocab.txt" !in names) {
                return Availability.KeywordOnly("The meaning-search model is not included in this build")
            }
            val model = copyModel(context)
            val vocab = context.assets.open("$ASSET_DIR/vocab.txt").bufferedReader(Charsets.UTF_8).readLines()
            Availability.Ready(MiniLmEmbedder.load(model.absolutePath, vocab, threads = 2))
        } catch (e: Throwable) {
            Log.w("MeaningSearch", "MiniLM unavailable, using keyword search", e)
            Availability.KeywordOnly("The meaning-search model could not be loaded")
        }
    }

    /** ONNX Runtime opens the model by path (memory-mapped natively), so copy it out of the APK once. */
    private fun copyModel(context: Context): File {
        val dir = File(context.noBackupFilesDir, ASSET_DIR).apply { mkdirs() }
        val out = File(dir, "model.onnx")
        val size = context.assets.openFd("$ASSET_DIR/model.onnx").use { it.length }
        if (out.length() != size) {
            val tmp = File(dir, "model.onnx.part")
            context.assets.open("$ASSET_DIR/model.onnx").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            if (!tmp.renameTo(out)) error("Could not install the model file")
        }
        return out
    }
}
