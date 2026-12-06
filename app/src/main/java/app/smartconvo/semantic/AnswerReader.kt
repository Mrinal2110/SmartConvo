package app.smartconvo.semantic

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import app.smartconvo.engine.semantic.MobileBertReader
import java.io.File

/**
 * Loads the MobileBERT answer reader from the APK's assets when the phone can afford it.
 * It picks the exact answer words inside the passages MiniLM and keyword search found;
 * nothing is generated and nothing is downloaded.
 */
object AnswerReader {
    /**
     * MobileBERT int8 is a 27 MB memory-mapped file plus roughly 60–100 MB of working memory while it
     * runs. Phones sold as 3 GB or more run it; smaller phones keep the sentence readers.
     */
    const val MIN_TOTAL_RAM_BYTES = 2_700L * 1024 * 1024

    private const val ASSET_DIR = "mobilebert"

    fun load(context: Context, checkMemory: Boolean = true): MobileBertReader? {
        if (checkMemory) {
            val am = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            if (am.isLowRamDevice || mem.totalMem in 1 until MIN_TOTAL_RAM_BYTES) return null
        }
        return try {
            val names = context.assets.list(ASSET_DIR)?.toSet() ?: emptySet()
            if ("model.onnx" !in names || "vocab.txt" !in names) return null
            val model = copyOut(context)
            val vocab = context.assets.open("$ASSET_DIR/vocab.txt").bufferedReader(Charsets.UTF_8).readLines()
            MobileBertReader.load(model.absolutePath, vocab, threads = 2)
        } catch (e: Throwable) {
            Log.w("AnswerReader", "MobileBERT unavailable, using sentence readers", e)
            null
        }
    }

    /** ONNX Runtime opens the model by path (memory-mapped natively), so copy it out of the APK once. */
    private fun copyOut(context: Context): File {
        val dir = File(context.noBackupFilesDir, ASSET_DIR).apply { mkdirs() }
        val out = File(dir, "model.onnx")
        val size = context.assets.openFd("$ASSET_DIR/model.onnx").use { it.length }
        if (out.length() != size) {
            val tmp = File(dir, "model.onnx.part")
            context.assets.open("$ASSET_DIR/model.onnx").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            if (!tmp.renameTo(out)) error("Could not install the answer reader")
        }
        return out
    }
}
