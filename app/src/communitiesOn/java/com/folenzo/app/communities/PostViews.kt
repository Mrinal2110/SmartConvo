package com.folenzo.app.communities

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.folenzo.app.ui.BehindPanel
import com.folenzo.app.ui.Covered
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Which posts were on this phone's screen, so the person who posted can see how many people saw a post (Master, 24 Dec).
 * A post counts once half of it was in sight for a second. The phone keeps them and sends them together: with a Useful, a
 * repost or a bookmark, once an hour, when folenzo closes, and when it opens again for what didn't get through. The server
 * counts each person once and answers nothing.
 */
internal object PostViews {
    private const val PREFS = "folenzo_views"
    const val LOOK_MS = 1_000L
    private const val HOUR_MS = 3_600_000L
    private const val BATCH = 100
    /** Without a connection for a long time the oldest go first. */
    private const val MOST_WAITING = 1_000
    /** The latest posts already sent, so they aren't sent again. The server would count them once anyway. */
    private const val MOST_SENT = 1_500

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prefs: SharedPreferences? = null
    private val waiting = LinkedHashSet<String>()
    private val sent = LinkedHashSet<String>()
    private var timer: Job? = null
    private var sending: Job? = null
    private var open by mutableStateOf(true)

    fun init(app: Application) {
        read(app)
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) { open = true; send() }
                override fun onStop(owner: LifecycleOwner) { open = false; send() }
            })
        }
    }

    /** What an earlier run left on the phone. */
    fun read(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        waiting.clear(); sent.clear()
        p.getString("waiting", null)?.split(' ')?.filterTo(waiting) { it.isNotBlank() }
        p.getString("sent", null)?.split(' ')?.filterTo(sent) { it.isNotBlank() }
    }

    /** Another account, or signed out: nothing of one person is sent for another. */
    fun clear() {
        sending?.cancel(); sending = null
        timer?.cancel(); timer = null
        waiting.clear(); sent.clear()
        prefs?.edit()?.clear()?.apply()
    }

    fun saw(id: String) {
        if (id in sent || !waiting.add(id)) return
        trim(waiting, MOST_WAITING)
        prefs?.edit()?.putString("waiting", waiting.joinToString(" "))?.apply()
        if (timer?.isActive != true) timer = scope.launch { delay(HOUR_MS); timer = null; send() }
    }

    /** Sends what is waiting. What doesn't get through stays for the next time. */
    fun send() {
        scope.launch {
            if (waiting.isEmpty() || sending?.isActive == true) return@launch
            sending = scope.launch {
                while (waiting.isNotEmpty()) {
                    val some = waiting.take(BATCH)
                    try { Api.seen(some) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        // Refused for what is in it: the same would be refused for ever.
                        if ((e as? ApiError)?.code !in setOf(400, 422)) { later(); return@launch }
                    }
                    waiting.removeAll(some.toSet()); sent.addAll(some); trim(sent, MOST_SENT)
                    prefs?.edit()?.putString("waiting", waiting.joinToString(" "))?.putString("sent", sent.joinToString(" "))?.apply()
                }
                timer?.cancel(); timer = null
            }
        }
    }

    private fun later() { timer?.cancel(); timer = scope.launch { delay(HOUR_MS); timer = null; send() } }

    private fun trim(set: LinkedHashSet<String>, most: Int) { val i = set.iterator(); while (set.size > most) { i.next(); i.remove() } }

    /**
     * Watches a list whose posts have the keys "p:" and their ID. [top] and [foot]: how much of the list the bars cover,
     * in pixels. [clear]: nothing of the page itself stands over the posts; panels and opened files are known here.
     */
    @Composable
    fun Watch(list: LazyListState, top: () -> Float, foot: () -> Int, clear: () -> Boolean) {
        val high by rememberUpdatedState(top)
        val low by rememberUpdatedState(foot)
        val free by rememberUpdatedState(clear)
        LaunchedEffect(list) {
            coroutineScope {
                val looks = HashMap<String, Job>()
                snapshotFlow { if (open && BehindPanel.open == 0 && Covered.list.isEmpty() && free()) inSight(list, high(), low()) else emptySet() }
                    .distinctUntilChanged().collect { ids ->
                        looks.keys.filter { it !in ids }.forEach { looks.remove(it)?.cancel() }
                        ids.forEach { id -> if (id !in looks) looks[id] = launch { delay(LOOK_MS); saw(id) } }
                    }
            }
        }
    }

    /** The posts with half of them in sight. One taller than the screen counts when it fills half of it. */
    private fun inSight(list: LazyListState, top: Float, foot: Int): Set<String> {
        val info = list.layoutInfo
        val from = info.viewportStartOffset + top
        val to = (info.viewportEndOffset - foot).toFloat()
        val room = to - from
        return if (room <= 0) emptySet() else info.visibleItemsInfo.mapNotNullTo(HashSet()) { row ->
            val shown = minOf(to, (row.offset + row.size).toFloat()) - maxOf(from, row.offset.toFloat())
            (row.key as? String)?.takeIf { it.startsWith("p:") && row.size > 0 && shown >= minOf(row.size.toFloat(), room) / 2 }?.substring(2)
        }
    }
}
