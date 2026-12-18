package app.smartconvo.engine.knowledge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The fixture in resources/pack was signed by the cloud's own code (packs.write_signed) with a test-only key. */
class KnowledgePackTest {
    private val testKey = "A6EHv/POEL4dcN0Y50vAmWfk1jCbpQ1fHdyGZBJVMbg="
    private fun res(name: String) = javaClass.getResourceAsStream("/pack/$name")?.readBytes()

    @Test fun `ed25519 matches the cloud's signatures`() {
        val msg = "{\"pack_version\": 2}\n".toByteArray()
        val sig = java.util.Base64.getDecoder().decode("H4ihFonTI38O5TGeaxMNKFHbWISMgIub4BEetQc4/LJC3FpkgX8clHPXnSn3fcgJoHkoMsq2BDXbw3Vj+JDTBA==")
        val key = java.util.Base64.getDecoder().decode(testKey)
        assertTrue(Ed25519.verify(key, msg, sig))
        assertFalse(Ed25519.verify(key, "{\"pack_version\": 3}\n".toByteArray(), sig))
        assertFalse(Ed25519.verify(key, msg, sig.copyOf().also { it[5] = (it[5] + 1).toByte() }))
    }

    @Test fun `a signed pack loads, with bundled files for what it leaves out`() {
        val m = assertNotNull(KnowledgePack.manifest(res("manifest.json")!!, String(res("manifest.sig")!!), testKey))
        assertEquals(7, m.packVersion)
        val files = assertNotNull(KnowledgePack.files(m, ::res))
        val bundled = Knowledge.bundled
        val k = Knowledge.load { name -> files[name] ?: Knowledge::class.java.classLoader!!.getResourceAsStream("knowledge/$name")?.bufferedReader()?.readText() }
        assertEquals(7, k.packVersion)
        assertTrue(k.synonyms.any { it.name == "test pack" })
        assertEquals(bundled.units.size, k.units.size)
    }

    @Test fun `tampered packs are refused`() {
        val sig = String(res("manifest.sig")!!)
        assertNull(KnowledgePack.manifest(res("manifest.json")!!, sig, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))
        val bent = res("manifest.json")!!.copyOf().also { it[it.size - 3] = '9'.code.toByte() }
        assertNull(KnowledgePack.manifest(bent, sig, testKey))
        val m = KnowledgePack.manifest(res("manifest.json")!!, sig, testKey)!!
        assertNull(KnowledgePack.files(m) { name -> res(name)?.let { it + ' '.code.toByte() } })
        assertNull(KnowledgePack.files(m) { null })
    }
}
