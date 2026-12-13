package app.smartconvo.engine.knowledge

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bundled pack: every file the manifest lists is present and matches its sha256, and every file loads. */
class KnowledgeTest {
    private fun read(name: String) = javaClass.classLoader!!.getResourceAsStream("knowledge/$name")!!.readBytes()

    @Test fun `manifest hashes match`() {
        val manifest = Json.parse(read("manifest.json").decodeToString()) as Map<*, *>
        val files = (manifest["files"] as List<*>).map { it as Map<*, *> }
        assertTrue(files.size >= 6)
        for (f in files) {
            val hex = MessageDigest.getInstance("SHA-256").digest(read(f["name"] as String)).joinToString("") { "%02x".format(it) }
            assertEquals(f["sha256"], hex, "sha256 of ${f["name"]}")
        }
    }

    @Test fun `pack loads`() {
        val k = Knowledge.bundled
        assertTrue(k.synonyms.isNotEmpty() && k.concepts.isNotEmpty() && k.answerTypes.isNotEmpty())
        assertTrue(k.units.size > 30 && k.formulas.size >= 2)
    }
}
