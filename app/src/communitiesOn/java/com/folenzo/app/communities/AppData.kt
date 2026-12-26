package com.folenzo.app.communities

import android.content.Context
import com.folenzo.app.security.Vault
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What a running page has saved, while it runs. [start] is what it had saved before, or null. Used on the main thread.
 * The text is the page's own and is never read here: only the page it came from gets it back.
 */
internal class AppMemory(val id: String, private val account: String, val start: String?) {
    /** Asks the running page for what it saved last, then calls back. Set by the page's box for as long as it is there. */
    var ask: ((then: () -> Unit) -> Unit)? = null
    /** Told once when the page must start again, because the same file was used somewhere else since. */
    var onOutdated: (() -> Unit)? = null

    /** Whether anything is kept for this file now. A bookmark made while the page runs counts from then on. */
    val on get() = AppData.account == account && AppData.keeps(id)
    /** The same file was opened again after this one, or somebody else signed in. Its answer is too old to be kept. */
    val outdated get() = AppData.account != account || on && AppData.newest[id] !== this

    fun keep(text: String) { if (on && !outdated) AppData.write(id, text) }
}

/**
 * What people type into the pages and code they keep in My Space. It stays on this phone, encrypted, and is never sent
 * anywhere. Each account has its own, and each file sees only its own. Used on the main thread.
 */
internal object AppData {
    private const val FOLDER = "app_data"
    private const val CODE = "#code"
    private const val CONFIRMED_FOR = 7 * 24 * 3_600_000L
    private const val ANSWER_BY = 1_000L
    private var ctx: Context? = null
    var account: String? = null
        private set
    /** The last opened page of each file. Only that one may save. */
    internal val newest = HashMap<String, AppMemory>()
    /** One thing at a time, so a file is never read before what was just saved is written. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun init(context: Context) { ctx = context.applicationContext }

    /** Switches to an account's own data (null: signed out). */
    fun use(uid: String?) { if (uid != account) { account = uid; newest.clear() } }

    /** Only what is in My Space remembers: a bookmarked file ("post|file"), or one of the person's own. */
    fun keeps(id: String): Boolean =
        if ('|' in id) Saves.has(id.substringBefore('|'), id.substringAfter('|').toIntOrNull() ?: -1) else SpaceFiles.find(id) != null

    /** What [id] saved before, for a page about to start. A page of the same file that still runs hands over its last words first. */
    suspend fun open(id: String): AppMemory? {
        val uid = account ?: return null
        newest[id]?.ask?.let { ask -> val done = CompletableDeferred<Unit>(); ask { done.complete(Unit) }; withTimeoutOrNull(ANSWER_BY) { done.await() } }
        val saved = read(uid, id)?.decodeToString()
        return AppMemory(id, uid, saved).also { if (uid == account) newest[id] = it }
    }

    internal fun write(id: String, text: String) = put(id, text.toByteArray())

    /**
     * The app itself, so it opens in My Space without internet too, and for a day after its maker removed it. Only what is
     * bookmarked is kept, and whoever posts an app agrees to that (the terms). A copy the cloud hasn't confirmed for [CONFIRMED_FOR] doesn't open: it may have been taken down since.
     */
    fun keepCode(id: String, code: ByteArray) { if (keeps(id)) put(id + CODE, code) }
    suspend fun code(id: String): ByteArray? = account?.let { uid ->
        val at = withContext(disk) { file(uid, id + CODE)?.lastModified() ?: 0 }
        if (System.currentTimeMillis() - at > CONFIRMED_FOR) null else read(uid, id + CODE)
    }
    /** The cloud just sent the list of bookmarks: what is on it may stay, and the copy of anything else goes. */
    fun confirmCode(there: Collection<String>, gone: Collection<String>) {
        val uid = account ?: return
        gone.forEach(::dropCode)
        scope.launch(disk) { there.forEach { id -> file(uid, id + CODE)?.takeIf { it.isFile }?.setLastModified(System.currentTimeMillis()) } }
    }
    /** The bookmark is gone, or the app is: the copy goes, and what the person typed stays. */
    fun dropCode(id: String) { val file = account?.let { file(it, id + CODE) } ?: return; scope.launch(disk) { file.delete() } }

    private suspend fun read(uid: String, id: String): ByteArray? {
        val file = file(uid, id) ?: return null
        return withContext(disk) { runCatching { file.takeIf { it.isFile }?.let { Vault.get(ctx!!).openBytes(it.readBytes()) } }.getOrNull() }
    }

    private fun put(id: String, bytes: ByteArray) {
        val file = account?.let { file(it, id) } ?: return
        scope.launch(disk) {
            runCatching {
                file.parentFile?.mkdirs()
                // Written beside the old one first, so a phone that stops halfway still has the old one.
                val fresh = File(file.path + ".tmp")
                fresh.writeBytes(Vault.get(ctx!!).sealBytes(bytes))
                check(fresh.renameTo(file))
            }
        }
    }

    /** The person's own file was deleted: what was typed in it goes too. */
    fun delete(id: String) { val file = account?.let { file(it, id) } ?: return; newest.remove(id); scope.launch(disk) { file.delete() } }

    /** The account was deleted: its data goes from the phone too. */
    fun erase() {
        val folder = account?.let(::folder)
        use(null)
        if (folder != null) scope.launch(disk) { folder.deleteRecursively() }
    }

    private fun folder(uid: String) = ctx?.let { File(File(it.filesDir, FOLDER), named(uid)) }
    private fun file(uid: String, id: String) = folder(uid)?.let { File(it, named(id)) }
    private fun named(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(40)
}
