package com.folenzo.app.communities

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.folenzo.app.ui.UNDO_MS
import com.folenzo.app.ui.UndoNote
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What still has to go from the server. It is written down on the phone the moment the person taps Delete, and crossed off
 * only when the server has done it, so closing folenzo or being offline never loses it: it goes when Undo is over, or
 * [RemovalJob] sends it with folenzo closed, or it goes the next time folenzo is open. A post on its way out is written down here
 * too: when folenzo stops halfway, what had gone up is taken down again. Each account has its own list.
 */
internal object Removals {
    enum class Kind { POST, COMMENT,
        /** Sent, but not posted yet. It goes only when it is still unposted. */
        GOING }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private var ctx: Context? = null
    private var account: String? = null
    /** Posts going out right now, by this run of the app. */
    private val here: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** What the page does when the server says no. */
    private val refused = ConcurrentHashMap<String, (String) -> Unit>()

    fun init(context: Context) { ctx = context.applicationContext }

    private fun prefs(of: String? = account) = of?.let { ctx?.getSharedPreferences("folenzo_removals_$it", Context.MODE_PRIVATE) }
    // commit, not apply: folenzo may be closed the next moment.
    private fun put(id: String, kind: Kind, due: Long) { prefs()?.edit()?.putString(id, "$kind|$due")?.commit(); if (account != null) RemovalJob.plan(ctx, again = true) }
    private fun cross(id: String, of: String? = account) { prefs(of)?.edit()?.remove(id)?.commit(); refused.remove(id) }
    private fun all(of: String? = account): Map<String, Pair<Kind, Long>> = prefs(of)?.all.orEmpty().mapNotNull { (id, v) ->
        val (kind, due) = v.toString().split('|').takeIf { it.size == 2 } ?: return@mapNotNull null
        (Kind.entries.firstOrNull { it.name == kind } ?: return@mapNotNull null).let { id to (it to (due.toLongOrNull() ?: 0L)) }
    }.toMap()

    /** Opens the list of [uid]. Its deleted posts stay out of sight, and what is still waiting goes now. */
    fun use(uid: String?) {
        if (uid != account) { account = uid; refused.clear() }
        val waiting = all()
        waiting.filterValues { it.first == Kind.POST }.keys.forEach { if (it !in PostActs.deleted) PostActs.deleted += it }
        if (waiting.isEmpty()) return
        RemovalJob.plan(ctx)
        scope.launch { if (!sendAll()) { delay(UNDO_MS); sendAll() } }
    }

    /** Deletes [id] when Undo is over. [back]: Undo was tapped, or the server refused. */
    fun start(kind: Kind, id: String, text: String, back: () -> Unit) {
        put(id, kind, System.currentTimeMillis() + UNDO_MS)
        refused[id] = { back(); UndoNote.show(it) }
        val job: Job = scope.launch {
            delay(UNDO_MS)
            if (!send(id, kind)) UndoNote.show("Can't reach ${com.folenzo.app.ui.Brand.name} right now. It will be deleted as soon as you're connected.")
        }
        UndoNote.show(text) { job.cancel(); cross(id); back() }
    }

    /** Files are going up for this post; until [posted] nobody else sees it. */
    fun going(id: String) { here += id; put(id, Kind.GOING, 0) }
    fun posted(id: String) { here -= id; cross(id) }

    /** Takes down a post that didn't go out, also when its page was left. Tried again later when it doesn't work now. */
    suspend fun drop(id: String) = withContext(NonCancellable) {
        here -= id
        put(id, Kind.POST, 0)
        send(id, Kind.POST)
        Unit
    }

    /** Sends everything whose time has come; [now]: also what could still be undone. True when nothing is left to send. */
    suspend fun sendAll(now: Boolean = false): Boolean {
        val time = System.currentTimeMillis()
        all().forEach { (id, v) ->
            val (kind, due) = v
            // A due time further off than Undo lasts means the phone's clock was changed.
            if (id !in here && (now || due <= time || due - time > UNDO_MS)) send(id, kind)
        }
        return all().isEmpty()
    }

    /** True when it is gone, or the server refused for good. */
    private suspend fun send(id: String, kind: Kind): Boolean = lock.withLock {
        val who = account
        // Another account's sign-in would get "not found", which must not cross it off.
        if (Api.fake == null && (who == null || Folenzo.uid != who)) return false
        if (who != null && all(who)[id]?.first != kind) return true // undone, or sent meanwhile
        try {
            when (kind) {
                Kind.POST -> Api.withdraw(id)
                Kind.COMMENT -> Api.deleteDiscussion(id)
                Kind.GOING -> if (Api.publication(id).status == "draft") Api.withdraw(id)
            }
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            val code = (e as? ApiError)?.code ?: 0
            if (code !in 400..499 || code in setOf(401, 408, 429)) return false // no connection, or the server is busy
            if (code != 404) { // 404: it is gone already
                val say = refused[id]
                cross(id, who)
                if (kind == Kind.POST) PostActs.deleted -= id
                say?.invoke(e.message ?: "Couldn't delete it. Try again")
                return true
            }
        }
        cross(id, who)
        true
    }

    /** The account is gone, with everything on it. */
    fun erase() { prefs()?.edit()?.clear()?.commit(); here.clear(); refused.clear() }
}

/** Android runs this with folenzo closed, once the phone has a connection, for what [Removals] still has to send. */
class RemovalJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        // The app's own start has opened the list of who is signed in.
        job = scope.launch {
            val done = try { Removals.sendAll() } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { job?.cancel(); return true }

    companion object {
        internal const val ID = 7301

        /** [again]: in place of the one already planned. Without it that one stays, as it may be running now. */
        fun plan(context: Context?, again: Boolean = false) {
            val c = context ?: return
            runCatching {
                val jobs = c.getSystemService(JobScheduler::class.java)
                if (again || jobs.getPendingJob(ID) == null) jobs.schedule(
                    JobInfo.Builder(ID, ComponentName(c, RemovalJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setMinimumLatency(UNDO_MS + 1_000).setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build(),
                )
            }
        }
    }
}
