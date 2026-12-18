package app.smartconvo.engine.knowledge

import java.security.MessageDigest
import java.util.Base64

/**
 * A word pack from the cloud (GET /v1/packs/latest/...): manifest.json, manifest.sig and the files the manifest
 * lists. The cloud only publishes a pack after a person approved its changes and signed it (cloud/smartcloud/packs.py).
 * The phone uses it only when the Ed25519 signature over the exact manifest bytes matches the key built into the app
 * and every file's SHA-256 matches the manifest. Word lists only: no user data in either direction.
 */
object KnowledgePack {
    /** The newest pack format this engine reads. */
    const val FORMAT = 1
    /** File names a pack may carry; anything else in a manifest is refused. */
    val FILES = setOf("synonyms.json", "concepts.json", "answer_types.json", "recovery.json", "recovery_strategies.json",
        "confidence_thresholds.json", "carry_terms.json", "units.json", "formulas.json")

    data class Manifest(val packVersion: Int, val minAppVersion: Int, val files: Map<String, String>)

    /** The manifest, if its bytes parse and [signatureB64] is the cloud's signature of them under [publicKeyB64]. */
    fun manifest(manifestBytes: ByteArray, signatureB64: String, publicKeyB64: String): Manifest? = runCatching {
        val key = Base64.getDecoder().decode(publicKeyB64.trim())
        val sig = Base64.getDecoder().decode(signatureB64.trim())
        if (!Ed25519.verify(key, manifestBytes, sig)) return null
        val m = Json.parse(String(manifestBytes, Charsets.UTF_8)) as Map<*, *>
        val files = (m["files"] as List<*>).filterIsInstance<Map<*, *>>().associate { it["name"] as String to (it["sha256"] as String).lowercase() }
        if (files.keys.any { it !in FILES }) return null
        Manifest((m["pack_version"] as Double).toInt(), ((m["min_app_version"] as? Double) ?: 1.0).toInt(), files)
    }.getOrNull()

    /** The pack's files as text when every listed file is there and matches its hash, else null. */
    fun files(manifest: Manifest, read: (String) -> ByteArray?): Map<String, String>? {
        if (manifest.minAppVersion > FORMAT) return null
        val out = mutableMapOf<String, String>()
        for ((name, sha) in manifest.files) {
            val bytes = read(name) ?: return null
            if (sha256(bytes) != sha) return null
            out[name] = String(bytes, Charsets.UTF_8)
        }
        return out + ("manifest.json" to "{\"pack_version\": ${manifest.packVersion}}")
    }

    fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
