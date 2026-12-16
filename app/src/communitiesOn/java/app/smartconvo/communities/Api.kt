package app.smartconvo.communities

import app.smartconvo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

data class Community(
    val id: String, val handle: String, val name: String, val description: String, val verified: Boolean,
    val followers: Int, val publications: Int, val following: Boolean = false, val muted: Boolean = false,
    val role: String = "reader",
) {
    val isAdmin get() = role == "owner" || role == "admin"
}

data class Publication(
    val id: String, val communityId: String, val communityHandle: String, val communityName: String,
    val verified: Boolean, val title: String, val kind: String, val mime: String?, val size: Long,
    val sha256: String, val status: String, val publishedAt: String?,
    /** The publisher lets readers keep a copy in their own library. Otherwise it is read in memory only. */
    val allowSaving: Boolean = false,
)

/** An inbox item: a new private question for a publisher, or a reply for the reader who asked. */
data class Notice(val id: String, val title: String, val communityId: String, val kind: String, val read: Boolean)

data class Note(
    val id: String, val publicationId: String, val publicationTitle: String, val communityId: String,
    val question: String, val status: String, val reply: String?, val createdAt: String?, val relevance: String?,
)

/** A refusal from the server, with its message (and the structured detail when there is one). */
class ApiError(val code: Int, message: String, val detail: JSONObject? = null) : Exception(message)

/**
 * The Communities API on Cloud Run. Every call carries the Firebase sign-in token and an App Check token;
 * the server decides what this account may do. Nothing here talks to Firestore or Storage directly,
 * except the short signed links the server hands out.
 */
object Api {
    private val base get() = BuildConfig.DORE_API_URL.trimEnd('/') + "/v1/c"

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        // A stuck Google Play services call must not hang the screen (beta).
        val token = withTimeoutOrNull(45_000L) { Dore.idToken() }
            ?: throw ApiError(0, "Sign-in timed out. Check Google Play services and pull down to refresh.")
        val check = Dore.appCheckToken()
        val conn = https(base + path)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 75_000 // Cloud Run cold starts
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (check != null) conn.setRequestProperty("X-Firebase-AppCheck", check)
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code < 400) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (code >= 400) {
                val json = runCatching { JSONObject(text) }.getOrNull()
                val detail = json?.opt("detail")
                val message = when (detail) {
                    is String -> detail
                    is JSONObject -> detail.optString("message", detail.optString("code"))
                    else -> friendly(code)
                }
                throw ApiError(code, message.replaceFirstChar { it.uppercase() }, detail as? JSONObject)
            }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun friendly(code: Int) = when (code) {
        401 -> "Sign in again"
        403 -> "You can't do that here"
        404 -> "Not found"
        429 -> "Daily limit reached, try again tomorrow"
        else -> "Something went wrong, try again"
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------------------------------------------------------------- parsing

    private fun community(o: JSONObject) = Community(
        o.getString("id"), o.getString("handle"), o.getString("name"), o.str("description").orEmpty(),
        o.optBoolean("verified"), o.optInt("followers"), o.optInt("publications"), o.optBoolean("following"),
        o.optBoolean("muted"), o.optString("role", "reader"),
    )

    private fun publication(o: JSONObject) = Publication(
        o.getString("id"), o.getString("community_id"), o.str("community_handle").orEmpty(), o.str("community_name").orEmpty(),
        o.optBoolean("verified"), o.getString("title"), o.getString("kind"), o.str("mime"),
        o.optLong("size"), o.str("sha256").orEmpty(), o.str("status").orEmpty(), o.str("published_at"),
        o.optBoolean("allow_saving"),
    )

    private fun note(o: JSONObject) = Note(
        o.getString("id"), o.getString("publication_id"), o.str("publication_title").orEmpty(), o.getString("community_id"),
        o.getString("question"), o.getString("status"), o.str("reply"),
        o.str("created_at"), o.str("relevance"),
    )

    private inline fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

    // ---------------------------------------------------------------- endpoints

    suspend fun search(q: String) = call("GET", "/search?q=${enc(q)}").optJSONArray("results").map(::community)
    suspend fun community(id: String) = community(call("GET", "/communities/$id"))
    suspend fun byHandle(handle: String) = community(call("GET", "/handles/${enc(handle.removePrefix("@"))}"))

    suspend fun create(handle: String, name: String, description: String): Community {
        val body = JSONObject().put("handle", handle).put("name", name).put("description", description)
            .put("request_id", UUID.randomUUID().toString())
        return community(call("POST", "/communities", body).getJSONObject("community")).copy(role = "owner")
    }

    /** Returns the push topic; the caller subscribes or unsubscribes the phone. */
    suspend fun follow(id: String, muted: Boolean = false): String =
        call("PUT", "/communities/$id/follow", JSONObject().put("muted", muted)).getString("topic")

    suspend fun unfollow(id: String): String = call("DELETE", "/communities/$id/follow").getString("topic")

    suspend fun following(): Pair<List<Community>, List<Community>> {
        val o = call("GET", "/me/following")
        return o.optJSONArray("following").map(::community) to o.optJSONArray("owned").map { community(it).copy(role = "owner") }
    }

    suspend fun feed(before: String? = null): Pair<List<Publication>, String?> {
        val o = call("GET", "/feed" + (before?.let { "?before=${enc(it)}" } ?: ""))
        return o.optJSONArray("items").map(::publication) to o.str("next_before")
    }

    suspend fun publications(communityId: String): Pair<List<Publication>, List<Publication>> {
        val o = call("GET", "/communities/$communityId/publications")
        return o.optJSONArray("items").map(::publication) to o.optJSONArray("drafts").map(::publication)
    }

    suspend fun publication(id: String) = publication(call("GET", "/publications/$id").getJSONObject("publication"))

    /** Draft + signed upload (file) or direct text, then publish. Returns the published item. */
    suspend fun publishFile(communityId: String, title: String, mime: String, bytes: ByteArray, allowSaving: Boolean = false): Publication {
        val sha = sha256(bytes)
        val body = JSONObject().put("title", title).put("kind", "file").put("mime", mime).put("size", bytes.size)
            .put("sha256", sha).put("rights_confirmed", true).put("allow_saving", allowSaving).put("request_id", UUID.randomUUID().toString())
        val draft = call("POST", "/communities/$communityId/publications", body)
        val pub = publication(draft.getJSONObject("publication"))
        val upload = draft.optJSONObject("upload")
        try {
            try {
                // No signed link (the server couldn't sign one): send the file through the API instead.
                if (upload == null) throw UploadRefused(0, "no_signed_url", "server sent no upload link")
                put(upload.getString("url"), upload.getJSONObject("headers"), bytes)
            } catch (e: UploadRefused) {
                // Storage refused the signed link: say why in the server log, then send the file through the API.
                runCatching { call("POST", "/publications/${pub.id}/upload-error", JSONObject().put("status", e.status).put("code", e.code).put("message", e.detail.take(300))) }
                if (bytes.size > API_UPLOAD_LIMIT) throw ApiError(e.status, "Upload failed (${e.code.ifEmpty { "storage ${e.status}" }}). Try a smaller file.")
                putThroughApi("/publications/${pub.id}/content", mime, bytes)
            }
            return publication(call("POST", "/publications/${pub.id}/publish").getJSONObject("publication"))
        } catch (e: Exception) {
            // Never leave a half-made draft behind.
            runCatching { withdraw(pub.id) }
            throw e
        }
    }

    suspend fun publishText(communityId: String, title: String, text: String, allowSaving: Boolean = false): Publication {
        val body = JSONObject().put("title", title).put("kind", "text").put("text", text)
            .put("rights_confirmed", true).put("allow_saving", allowSaving).put("request_id", UUID.randomUUID().toString())
        val pub = publication(call("POST", "/communities/$communityId/publications", body).getJSONObject("publication"))
        return publication(call("POST", "/publications/${pub.id}/publish").getJSONObject("publication"))
    }

    /** Answer reports for the admin Answer review page: question, answer, the kind of value and the checks. */
    suspend fun reportAnswers(reports: org.json.JSONArray) { call("POST", "/answer-reports", JSONObject().put("reports", reports)) }

    /** Deletes this account's data on the server (DPDP: erasure on request). */
    suspend fun deleteMe() { call("DELETE", "/me") }

    /** The name and @username from the setup page; 409 when the username is taken. */
    suspend fun setProfile(name: String, username: String): JSONObject =
        call("PUT", "/me/profile", JSONObject().put("name", name).put("username", username))

    suspend fun withdraw(publicationId: String) { call("DELETE", "/publications/$publicationId") }

    /** The publication's bytes (file) or text, checked against the SHA-256 the server recorded. */
    suspend fun download(p: Publication): ByteArray {
        val o = call("GET", "/publications/${p.id}/download")
        val bytes = if (o.getString("kind") == "text") o.getString("text").toByteArray() else get(o.getString("url"))
        // The file must match both the version listed and the version the server hands out.
        if (p.sha256 != o.getString("sha256") || sha256(bytes) != o.getString("sha256")) throw ApiError(0, "The download was damaged, try again")
        return bytes
    }

    suspend fun askPublisher(publicationId: String, question: String, sha: String, confirmed: Boolean, requestId: String): Note {
        val body = JSONObject().put("question", question).put("content_sha256", sha).put("confirmed", confirmed)
            .put("request_id", requestId)
        val n = call("POST", "/publications/$publicationId/notes", body).getJSONObject("note")
        return Note(n.getString("id"), publicationId, "", "", n.getString("question"), n.getString("status"), null, null, null)
    }

    suspend fun notes(communityId: String, status: String) =
        call("GET", "/communities/$communityId/notes?status=$status").optJSONArray("notes").map(::note)

    suspend fun reply(noteId: String, text: String) = note(call("POST", "/notes/$noteId/reply", JSONObject().put("text", text)).getJSONObject("note"))
    suspend fun myQuestions() = call("GET", "/me/questions").optJSONArray("questions").map(::note)

    suspend fun inbox() = call("GET", "/me/inbox").optJSONArray("items").map {
        Notice(it.getString("id"), it.str("title").orEmpty(), it.getString("community_id"), it.getString("kind"), it.optBoolean("read"))
    }

    suspend fun readNotice(id: String) { call("POST", "/me/inbox/${enc(id)}/read") }

    suspend fun report(target: String, id: String, reason: String) {
        call("POST", "/reports", JSONObject().put("target", target).put("id", id).put("reason", reason))
    }

    suspend fun registerPushToken(token: String) { call("POST", "/me/push-token", JSONObject().put("token", token)) }
    suspend fun unregisterPushToken(token: String) { call("DELETE", "/me/push-token", JSONObject().put("token", token)) }
    /** Opt-in usage events (design/analytics.json); the caller only sends after the person turned sharing on. */
    suspend fun usage(body: JSONObject) { call("POST", "/me/usage", body) }

    // ---------------------------------------------------------------- signed links

    /** HTTPS only, and no redirects: a link is used exactly as the server gave it (beta). */
    private fun https(url: String): HttpURLConnection {
        val u = URL(url)
        require(u.protocol == "https") { "Only secure links are used" }
        return (u.openConnection() as HttpURLConnection).also { it.instanceFollowRedirects = false }
    }

    /** Storage refused a signed upload; [code] is its XML error code. */
    class UploadRefused(val status: Int, val code: String, val detail: String) : Exception("upload refused: $status $code")

    /** The file through the API itself (fallback; Cloud Run takes requests up to 32 MB). */
    private suspend fun putThroughApi(path: String, mime: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val token = withTimeoutOrNull(45_000L) { Dore.idToken() } ?: throw ApiError(0, "Sign-in timed out, try again")
        val check = Dore.appCheckToken()
        val conn = https(base + path)
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (check != null) conn.setRequestProperty("X-Firebase-AppCheck", check)
            conn.setRequestProperty("Content-Type", mime)
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            if (conn.responseCode >= 300) throw ApiError(conn.responseCode, "Upload failed, try again")
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun put(url: String, headers: JSONObject, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val conn = https(url)
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            headers.keys().forEach { conn.setRequestProperty(it, headers.getString(it)) }
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code >= 300) {
                // Storage answers in XML: <Error><Code>SignatureDoesNotMatch</Code><Message>…</Message></Error>.
                val body = runCatching { conn.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
                val gcsCode = Regex("<Code>([^<]+)</Code>").find(body)?.groupValues?.get(1).orEmpty()
                val msg = Regex("<Message>([^<]+)</Message>").find(body)?.groupValues?.get(1).orEmpty()
                android.util.Log.w("dore.upload", "signed upload refused: $code $gcsCode $msg")
                throw UploadRefused(code, gcsCode, msg)
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun get(url: String): ByteArray = withContext(Dispatchers.IO) {
        val conn = https(url)
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            if (conn.responseCode >= 300) throw ApiError(conn.responseCode, "Download failed, try again")
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n
                    if (total > 26 * 1024 * 1024) throw ApiError(0, "The file is too large")
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    /** Files above this go only through the signed link: the API itself takes requests up to 32 MB. */
    private const val API_UPLOAD_LIMIT = 30 * 1024 * 1024

    /** A string field, or null when it is missing or JSON null (optString turns null into the word "null"). */
    fun JSONObject.str(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).ifEmpty { null }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
