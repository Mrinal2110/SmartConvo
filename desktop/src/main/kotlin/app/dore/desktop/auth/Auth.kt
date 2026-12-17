package app.dore.desktop.auth

import app.dore.desktop.security.Vault
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Sign-in settings baked into the build (Gradle properties). None of them is a secret in the OAuth sense. */
data class AuthConfig(
    /** OAuth client of type "Desktop app" in the DoRe GCP project. */
    val googleClientId: String,
    /** Google issues desktop clients a "secret" that is not confidential; the token endpoint still asks for it. */
    val googleClientSecret: String,
    /** The Firebase Web API key (the same public key the Android app carries in google-services.json). */
    val firebaseApiKey: String,
) {
    val complete: Boolean get() = googleClientId.isNotBlank() && firebaseApiKey.isNotBlank()

    companion object {
        fun fromSystem() = AuthConfig(
            System.getProperty("dore.googleClientId").orEmpty(),
            System.getProperty("dore.googleClientSecret").orEmpty(),
            System.getProperty("dore.firebaseApiKey").orEmpty(),
        )
    }
}

/** The signed-in person: a Firebase account, the same one the Android app uses for the same Google account. */
data class Session(
    val uid: String,
    val email: String,
    val displayName: String,
    val idToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
) {
    fun toJson(): String = JSONObject()
        .put("uid", uid).put("email", email).put("name", displayName)
        .put("id", idToken).put("refresh", refreshToken).put("exp", expiresAtMillis).toString()

    companion object {
        fun fromJson(s: String): Session? = runCatching {
            val o = JSONObject(s)
            Session(o.getString("uid"), o.optString("email"), o.optString("name"), o.getString("id"), o.getString("refresh"), o.getLong("exp"))
        }.getOrNull()
    }
}

class SignInException(message: String) : Exception(message)

/**
 * Google sign-in for a desktop app (RFC 8252): the system browser opens Google's sign-in page, Google sends the
 * result back to a one-time listener on 127.0.0.1, and PKCE ties that result to this attempt. The Google ID
 * token is then exchanged for a Firebase session through Firebase Auth's REST API, so the server sees the same
 * Firebase ID token it gets from the phone. The session is kept sealed in the vault.
 */
class Auth(
    private val config: AuthConfig,
    private val vault: Vault,
    private val file: File,
    private val openBrowser: (URI) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()
    private val random = SecureRandom()

    @Volatile var session: Session? = runCatching { file.takeIf { it.isFile }?.readText()?.let(vault::open)?.let(Session::fromJson) }.getOrNull()
        private set

    /** Runs the whole browser sign-in. Blocks until the person finishes in the browser or [timeoutSeconds] pass. */
    fun signIn(timeoutSeconds: Long = 300): Session {
        if (!config.complete) throw SignInException("Sign-in isn't set up in this build.")
        val verifier = token(64)
        val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val state = token(24)
        val result = CompletableFuture<Map<String, String>>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { ex ->
            val params = parseQuery(ex.requestURI.rawQuery.orEmpty())
            val ok = params["state"] == state && params["code"] != null
            val page = if (ok) DONE_PAGE else FAILED_PAGE
            val bytes = page.toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
            if (params["state"] == state) result.complete(params)
        }
        server.start()
        try {
            val redirect = "http://127.0.0.1:${server.address.port}"
            val url = "https://accounts.google.com/o/oauth2/v2/auth?" + form(
                "client_id" to config.googleClientId, "redirect_uri" to redirect, "response_type" to "code",
                "scope" to "openid email profile", "code_challenge" to challenge, "code_challenge_method" to "S256",
                "state" to state, "prompt" to "select_account",
            )
            openBrowser(URI(url))
            val params = try { result.get(timeoutSeconds, TimeUnit.SECONDS) } catch (e: Exception) {
                throw SignInException("Sign-in timed out. Try again.")
            }
            params["error"]?.let { throw SignInException(if (it == "access_denied") "Sign-in was cancelled." else "Google sign-in failed ($it).") }
            val code = params["code"] ?: throw SignInException("Google didn't return a sign-in code.")
            val google = postForm(
                "https://oauth2.googleapis.com/token",
                "client_id" to config.googleClientId, "client_secret" to config.googleClientSecret, "code" to code,
                "code_verifier" to verifier, "redirect_uri" to redirect, "grant_type" to "authorization_code",
            )
            val googleIdToken = google.optString("id_token").ifBlank { throw SignInException("Google didn't return an ID token.") }
            val fb = postJson(
                "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${enc(config.firebaseApiKey)}",
                JSONObject()
                    .put("postBody", "id_token=${enc(googleIdToken)}&providerId=google.com")
                    .put("requestUri", "http://localhost").put("returnSecureToken", true).put("returnIdpCredential", true),
            )
            val s = Session(
                uid = fb.getString("localId"), email = fb.optString("email"),
                displayName = fb.optString("displayName").ifBlank { fb.optString("fullName") },
                idToken = fb.getString("idToken"), refreshToken = fb.getString("refreshToken"),
                expiresAtMillis = clock() + fb.optString("expiresIn", "3600").toLong() * 1000,
            )
            save(s)
            return s
        } finally {
            server.stop(0)
        }
    }

    /** A Firebase ID token valid for at least five more minutes, refreshing it when needed; null when signed out. */
    @Synchronized fun idToken(): String? {
        val s = session ?: return null
        if (s.expiresAtMillis - clock() > 5 * 60_000) return s.idToken
        val r = postForm(
            "https://securetoken.googleapis.com/v1/token?key=${enc(config.firebaseApiKey)}",
            "grant_type" to "refresh_token", "refresh_token" to s.refreshToken,
        )
        val fresh = s.copy(
            idToken = r.getString("id_token"), refreshToken = r.optString("refresh_token", s.refreshToken),
            expiresAtMillis = clock() + r.optString("expires_in", "3600").toLong() * 1000,
        )
        save(fresh)
        return fresh.idToken
    }

    fun signOut() {
        session = null
        file.delete()
    }

    private fun save(s: Session) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(vault.seal(s.toJson())!!)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        session = s
    }

    private fun postForm(url: String, vararg fields: Pair<String, String>): JSONObject =
        send(HttpRequest.newBuilder(URI(url)).header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(*fields))))

    private fun postJson(url: String, body: JSONObject): JSONObject =
        send(HttpRequest.newBuilder(URI(url)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString())))

    private fun send(b: HttpRequest.Builder): JSONObject {
        val res = try { http.send(b.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString()) } catch (e: Exception) {
            throw SignInException("Couldn't reach Google. Check the internet connection and try again.")
        }
        val json = runCatching { JSONObject(res.body()) }.getOrElse { JSONObject() }
        if (res.statusCode() !in 200..299) {
            val reason = json.optJSONObject("error")?.optString("message") ?: json.optString("error_description").ifBlank { json.optString("error") }
            throw SignInException("Sign-in failed (${res.statusCode()}${if (reason.isNullOrBlank()) "" else ": $reason"}).")
        }
        return json
    }

    private fun token(bytes: Int) = b64url(ByteArray(bytes).also { random.nextBytes(it) })

    companion object {
        internal fun b64url(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)
        internal fun form(vararg f: Pair<String, String>) = f.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        internal fun parseQuery(q: String): Map<String, String> = q.split('&').filter { '=' in it }.associate {
            val (k, v) = it.split('=', limit = 2)
            URLDecoder.decode(k, Charsets.UTF_8) to URLDecoder.decode(v, Charsets.UTF_8)
        }

        private const val DONE_PAGE = """<!doctype html><html><head><meta charset="utf-8"><title>DoRe</title></head>
<body style="font-family:Segoe UI,sans-serif;background:#FAF8F3;color:#1C1A17;display:flex;align-items:center;justify-content:center;height:90vh">
<div style="text-align:center"><h2 style="font-weight:500">You're signed in to DoRe.</h2><p>You can close this tab and go back to the app.</p></div></body></html>"""
        private const val FAILED_PAGE = """<!doctype html><html><head><meta charset="utf-8"><title>DoRe</title></head>
<body style="font-family:Segoe UI,sans-serif;background:#FAF8F3;color:#1C1A17;display:flex;align-items:center;justify-content:center;height:90vh">
<div style="text-align:center"><h2 style="font-weight:500">Sign-in didn't finish.</h2><p>Go back to DoRe and try again.</p></div></body></html>"""
    }
}
