package app.smartconvo.admin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiError(val code: Int, override val message: String) : Exception(message)

/** The DoRe Console API (/v1/admin/...). Every call carries the staff ID token and, when available, App Check. */
object Api {
    suspend fun get(path: String): JSONObject = call("GET", path, null)
    suspend fun post(path: String, body: JSONObject): JSONObject = call("POST", path, body)

    fun q(v: String): String = URLEncoder.encode(v, "UTF-8")

    private suspend fun call(method: String, path: String, body: JSONObject?): JSONObject = withContext(Dispatchers.IO) {
        val token = Session.idToken()
        val appCheck = Session.appCheckToken()
        val c = try {
            URL(BuildConfig.ADMIN_API_URL + path).openConnection() as HttpURLConnection
        } catch (e: IOException) { throw ApiError(0, "The admin server address is not valid.") }
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.useCaches = false
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            if (appCheck != null) c.setRequestProperty("X-Firebase-AppCheck", appCheck)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(text).opt("detail") }.getOrNull()
                val msg = when (detail) {
                    is String -> detail.replaceFirstChar { it.uppercase() }
                    null -> if (code == 404) "The admin server isn't answering this request (is dore-admin-api deployed?)." else "Server error ($code)."
                    else -> "The server didn't accept that. Check the form and try again."
                }
                if (code == 401) Session.ended(if (msg.contains("reauth")) "Sign in again to do that." else msg)
                throw ApiError(code, msg)
            }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } catch (e: IOException) {
            throw ApiError(0, "Can't reach the DoRe admin server. Check the connection and try again.")
        } finally {
            c.disconnect()
        }
    }
}

/* Small JSON helpers: the API leaves out or nulls fields freely. */
fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotEmpty() }
fun JSONObject.num(k: String): Double? = if (isNull(k) || !has(k)) null else optDouble(k).takeIf { !it.isNaN() }
fun JSONObject.objs(k: String): List<JSONObject> = optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
fun JSONArray.strings(): List<String> = (0 until length()).map { optString(it) }
