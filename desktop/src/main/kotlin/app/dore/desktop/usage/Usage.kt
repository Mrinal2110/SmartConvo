package app.dore.desktop.usage

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

/** The shared analytics contract (design/analytics.json): the only event names any platform may send. */
object UsageContract {
    val events: Set<String> by lazy {
        val text = UsageContract::class.java.getResourceAsStream("/design/analytics.json")?.use { it.readBytes().decodeToString() }
            ?: error("design/analytics.json missing from the app")
        val a = JSONObject(text).getJSONArray("events")
        (0 until a.length()).map { a.getJSONObject(it).getString("name") }.toSet()
    }
    const val PLATFORM = "windows"
    const val MAX_BATCH = 50
    const val MAX_QUEUED = 200
}

/** Where the person's choice and the install id are kept between runs. */
interface UsagePrefs {
    var enabled: Boolean
    var install: String?
}

/**
 * Opt-in usage stats, off by default. Nothing is queued or sent until the person turns "Share usage stats" on.
 * Only fixed event names from the shared contract leave the PC, with a time and nothing else: no document
 * text, questions, answers or file names. Events go to dore-api (POST /v1/c/me/usage), which stores them and
 * forwards Windows events to Google Analytics, so the secret stays on the server.
 */
class Usage(
    private val prefs: UsagePrefs,
    private val apiUrl: String,
    private val appVersion: String,
    private val idToken: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val post: (url: String, token: String, body: String) -> Int = ::httpPost,
) {
    private val queue = ArrayDeque<Pair<String, Long>>()
    private var lastSent = 0L

    val enabled: Boolean get() = prefs.enabled

    fun setEnabled(on: Boolean) = synchronized(this) {
        if (on == prefs.enabled) return@synchronized
        prefs.enabled = on
        if (on) {
            if (prefs.install == null) prefs.install = UUID.randomUUID().toString()
            record("beta_opt_in")
        } else {
            // Opting out drops anything waiting and forgets the install id.
            queue.clear()
            prefs.install = null
        }
    }

    /** Queues one event. Unknown names are refused, so a typo can never send something outside the contract. */
    fun record(name: String) = synchronized(this) {
        require(name in UsageContract.events) { "Not in design/analytics.json: $name" }
        if (!prefs.enabled) return@synchronized
        queue.addLast(name to clock() / 1000)
        while (queue.size > UsageContract.MAX_QUEUED) queue.removeFirst()
    }

    val queued: Int get() = synchronized(this) { queue.size }

    /** Sends queued events (at most every 30 seconds unless [force]). Kept for the next try when offline. */
    fun flush(force: Boolean = false) {
        val batch: List<Pair<String, Long>>
        val install: String
        synchronized(this) {
            if (!prefs.enabled || queue.isEmpty() || apiUrl.isBlank()) return
            if (!force && clock() - lastSent < 30_000) return
            install = prefs.install ?: return
            batch = queue.take(UsageContract.MAX_BATCH)
            lastSent = clock()
        }
        val token = runCatching { idToken() }.getOrNull() ?: return
        val body = JSONObject()
            .put("install", install).put("platform", UsageContract.PLATFORM).put("app_version", appVersion.take(20))
            .put("events", JSONArray().apply { batch.forEach { (n, at) -> put(JSONObject().put("name", n).put("at", at)) } })
            .toString()
        val status = runCatching { post(apiUrl.trimEnd('/') + "/v1/c/me/usage", token, body) }.getOrDefault(-1)
        synchronized(this) {
            // Sent, or refused as malformed (422): either way these events are done. Anything else waits.
            if (status in 200..299 || status == 422) repeat(batch.size) { if (queue.isNotEmpty()) queue.removeFirst() }
        }
    }

    companion object {
        private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build() }
        fun httpPost(url: String, token: String, body: String): Int =
            client.send(
                HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer $token").header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.discarding(),
            ).statusCode()
    }
}
