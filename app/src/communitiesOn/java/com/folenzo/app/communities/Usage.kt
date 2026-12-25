package com.folenzo.app.communities

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.folenzo.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Sends opt-in usage events to folenzo's own server (POST /v1/c/me/usage, design/analytics.json), next to
 * Firebase Analytics, so Android, iOS and Windows land in one database the same way. Events wait in a
 * small queue and go together every 30 seconds or when the app leaves the screen. Nothing is queued or
 * sent while sharing is off, and turning it off drops the queue and makes a new install id.
 */
internal object Usage {
    private const val PREFS = "folenzo_beta"
    private const val INSTALL = "usage_install"
    private const val MAX_QUEUE = 200
    private const val BATCH = 50
    private const val WAIT_MS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = ArrayDeque<Triple<String, Long, Map<String, String>>>()
    private val sending = Mutex()
    private var timer: Job? = null
    private var app: Application? = null

    fun init(context: Application) {
        app = context
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) { flushSoon(0) }
            })
        }
    }

    fun add(name: String, props: Map<String, String> = emptyMap()) {
        synchronized(queue) {
            queue.addLast(Triple(name, System.currentTimeMillis() / 1000, props))
            while (queue.size > MAX_QUEUE) queue.removeFirst()
        }
        flushSoon(WAIT_MS)
    }

    /** Sharing turned off: forget what is queued and the install id. */
    fun reset() {
        synchronized(queue) { queue.clear() }
        timer?.cancel()
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.remove(INSTALL)?.apply()
    }

    private fun flushSoon(wait: Long) {
        synchronized(this) {
            if (wait > 0 && timer?.isActive == true) return
            timer?.cancel()
            timer = scope.launch { delay(wait); flush() }
        }
    }

    private suspend fun flush() = sending.withLock {
        while (true) {
            val batch = synchronized(queue) { queue.take(BATCH) }
            if (batch.isEmpty() || !CommunitiesEntry.analytics) return@withLock
            val body = JSONObject()
                .put("install", installId() ?: return@withLock)
                .put("platform", "android")
                .put("app_version", BuildConfig.VERSION_NAME.take(20))
                .put("events", JSONArray().apply {
                    batch.forEach { (n, at, props) ->
                        put(JSONObject().put("name", n).put("at", at).apply { if (props.isNotEmpty()) put("props", JSONObject(props)) })
                    }
                })
            val sent = runCatching { Api.usage(body) }
            if (sent.isFailure) {
                // 4xx other than a limit means the batch itself is wrong: drop it rather than retry forever.
                val code = (sent.exceptionOrNull() as? ApiError)?.code ?: 0
                if (code !in 400..499 || code == 401 || code == 429) return@withLock
            }
            synchronized(queue) { repeat(minOf(batch.size, queue.size)) { queue.removeFirst() } }
        }
    }

    private fun installId(): String? {
        val prefs = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return null
        return prefs.getString(INSTALL, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(INSTALL, it).apply() }
    }
}
