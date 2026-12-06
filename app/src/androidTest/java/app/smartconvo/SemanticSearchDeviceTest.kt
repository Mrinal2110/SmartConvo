package app.smartconvo

import android.content.pm.PackageManager
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.semantic.SemanticIndex
import app.smartconvo.semantic.MeaningSearch
import app.smartconvo.semantic.SqliteVectorStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MiniLM meaning search on a real Android runtime: the model bundled in the APK loads through
 * onnxruntime-android, paraphrased questions find the right passage, vectors persist in their own
 * database, the low-memory policy falls back to keyword search, and the app stays offline.
 */
@RunWith(AndroidJUnit4::class)
class SemanticSearchDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private val manual = """
        P-200 MIXER GRINDER

        Warranty: 2 years from the date of purchase.

        CARE AND CLEANING

        Wipe the body with a soft damp cloth. Do not immerse the motor unit in water.

        RETURNS

        You can return the product within 10 days of delivery if it is unused and in its original packaging.

        REMOTE WORK

        Employees may work from a location outside the office for up to two days a week with their manager's approval.
    """.trimIndent().toByteArray()

    private fun library(): Library {
        val l = Library("device-test", InMemoryStore())
        assertTrue(l.add(Importer.extract("Manual.txt", manual, null)) is CommitResult.Committed)
        return l
    }

    private val loaded by lazy { MeaningSearch.load(ctx, checkMemory = false) }
    private fun embedder() = (loaded as? MeaningSearch.Availability.Ready)?.embedder
        ?: error("MiniLM did not load on this device: $loaded")

    @Test fun paraphrasedQuestionsFindTheRightPassage() {
        val lib = library()
        val sem = SemanticIndex(embedder(), "device-test")
        val t0 = System.nanoTime()
        sem.index(lib.index)
        val indexMs = (System.nanoTime() - t0) / 1e6
        Log.i(TAG, "indexed ${lib.index.passages.size} passages in %.0f ms".format(indexMs))
        val cases = listOf(
            "How long is it covered?" to "2 years",
            "How do I clean it?" to "Wipe the body",
            "Can I send it back if I change my mind?" to "You can return the product",
            "Can I do my job from home?" to "Employees may work from a location",
        )
        for ((q, expected) in cases) {
            val t = System.nanoTime()
            val a = AnswerEngine(lib, semantic = sem).ask(q)
            val ms = (System.nanoTime() - t) / 1e6
            Log.i(TAG, "%-42s %-8s %.0f ms  %s".format(q, a.outcome, ms, a.citations.firstOrNull()?.spanText))
            assertEquals(q, Outcome.ANSWERED, a.outcome)
            assertTrue("$q -> ${a.display}", a.citations.any { it.spanText.contains(expected) })
        }
        val missing = AnswerEngine(lib, semantic = sem).ask("What is the capital of France?")
        assertEquals(Outcome.MISSING, missing.outcome)
    }

    @Test fun keywordOnlyFallbackKeepsTheSameEvidenceChecks() {
        val lib = library()
        val keyword = AnswerEngine(lib)
        // A reworded question keyword search cannot reach: it says so rather than guessing.
        assertEquals(Outcome.MISSING, keyword.ask("Can I do my job from home?").outcome)
        // Exact labeled facts still answer, with the same citation as meaning search gives.
        val a = keyword.ask("What is the warranty?")
        val b = AnswerEngine(lib, semantic = SemanticIndex(embedder(), "device-test")).ask("What is the warranty?")
        assertEquals(a.display, b.display)
        assertEquals(a.citations, b.citations)
    }

    @Test fun lowMemoryPolicy() {
        assertNotNull(MeaningSearch.lowMemoryReason(isLowRamDevice = true, totalRamBytes = 8L shl 30))
        assertNotNull(MeaningSearch.lowMemoryReason(isLowRamDevice = false, totalRamBytes = 1900L shl 20)) // a "2 GB" phone
        assertEquals(null, MeaningSearch.lowMemoryReason(isLowRamDevice = false, totalRamBytes = 2800L shl 20)) // a "3 GB" phone
        assertTrue(MeaningSearch.load(ctx, forceKeywordOnly = true) is MeaningSearch.Availability.KeywordOnly)
    }

    @Test fun vectorsPersistSeparatelyAndAreDroppedOnDelete() {
        ctx.deleteDatabase("vectors.db")
        val store = SqliteVectorStore(ctx)
        val lib = library()
        val emb = embedder()
        SemanticIndex(emb, "device-test", store).index(lib.index)
        assertEquals(lib.index.passages.size, store.load("device-test", emb.modelId).size)
        val docId = lib.documents.single().docId
        lib.delete(docId)
        SemanticIndex(emb, "device-test", store).index(lib.index)
        assertTrue(store.load("device-test", emb.modelId).isEmpty())
    }

    @Test fun appRequestsNoInternetPermission() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        val perms = info.requestedPermissions?.toList() ?: emptyList()
        Log.i(TAG, "requested permissions: $perms")
        assertFalse(perms.contains("android.permission.INTERNET"))
        assertFalse(perms.contains("android.permission.ACCESS_NETWORK_STATE"))
        val providers = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PROVIDERS).providers?.map { it.name } ?: emptyList()
        Log.i(TAG, "providers: $providers")
        assertFalse(providers.any { it.contains("Telemetry") })
    }

    companion object { const val TAG = "SemanticDeviceTest" }
}
