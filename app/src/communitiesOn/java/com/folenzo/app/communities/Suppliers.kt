package com.folenzo.app.communities

import android.content.Context
import androidx.webkit.WebViewCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Fetches what a page names ([Gatherer]) and keeps it on this phone, by the page's own fingerprint. Only for a page its
 * owner is looking at or posting: a reader's phone never contacts the sites a page names, it gets the post's copy.
 */
internal object Suppliers {
    private const val ROOM = 80L shl 20
    private const val WAIT = 25_000L
    private val one = Mutex()
    /** Stands in for the internet in tests. */
    @Volatile var fake: (suspend (String) -> Fetched?)? = null

    private fun folder(context: Context) = File(context.filesDir, "supplies").apply { mkdirs() }

    fun erase(context: Context) { folder(context).deleteRecursively() }

    /** What is already on this phone for this page. */
    suspend fun kept(context: Context, page: ByteArray): Supplies? = withContext(Dispatchers.IO) {
        val f = File(folder(context), Api.sha256(page))
        if (!f.exists()) null else Supplies.unpack(f.readBytes())?.also { f.setLastModified(System.currentTimeMillis()) }
    }

    suspend fun keep(context: Context, page: ByteArray, s: Supplies) = withContext(Dispatchers.IO) {
        runCatching {
            val dir = folder(context)
            val half = File.createTempFile("half", null, dir)
            half.writeBytes(s.pack())
            half.renameTo(File(dir, Api.sha256(page)))
            // The ones not opened for longest go first.
            var used = 0L
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { used += it.length(); if (used > ROOM) it.delete() }
        }
        Unit
    }

    /** For the maker's own page: everything it names, fetched now unless it is here already. Never fails; what is missing is listed. */
    suspend fun gather(context: Context, page: ByteArray): Supplies = one.withLock {
        kept(context, page)?.takeIf { it.missing.isEmpty() }?.let { return it }
        val agent = agent(context)
        val until = android.os.SystemClock.elapsedRealtime() + WAIT
        withContext(Dispatchers.IO) {
            val (words, own) = OwnFiles.split(page)
            // Time is up: what is there already still counts, and the rest is listed as missing.
            Gatherer({ android.os.SystemClock.elapsedRealtime() < until }) { a -> fake?.let { it(a) } ?: if (fake == null) fetch(a, agent) else null }.gather(words.decodeToString(), own)
        }.also { if (!it.isEmpty) keep(context, page, it) }
    }

    /** Sites hand out the newest kind of font only to a browser they know. The phone's model stays out of it. */
    private fun agent(context: Context): String {
        val v = runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName?.substringBefore('.') }.getOrNull() ?: "140"
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$v.0.0.0 Mobile Safari/537.36"
    }

    /** One file over https, from a public address, without cookies or anything about the person. */
    internal fun fetch(address: String, agent: String): Fetched? = runCatching {
        var at = address
        repeat(6) {
            val url = URL(at)
            // Also after a site sends us on: never anywhere but to a public site.
            if (!Supplies.outside(at) || url.protocol != "https" || url.userInfo != null || (url.port != -1 && url.port != 443) || !public(url.host)) return null
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 8_000
                conn.readTimeout = 10_000
                conn.setRequestProperty("User-Agent", agent)
                conn.setRequestProperty("Accept", "*/*")
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) { at = Gatherer.resolve(at, conn.getHeaderField("Location") ?: return null) ?: return null; return@repeat }
                if (code != 200) return null
                val bytes = conn.inputStream.use { it.upTo(Supplies.MOST_BYTES) } ?: return null
                return Fetched(at, (conn.contentType ?: "application/octet-stream").substringBefore(';').trim().lowercase(), bytes)
            } finally { conn.disconnect() }
        }
        null
    }.getOrNull()

    /** Not this phone, and not the router or a printer at home. */
    internal fun public(host: String): Boolean = '.' in host && InetAddress.getAllByName(host).let { all ->
        all.isNotEmpty() && all.none { a ->
            a.isLoopbackAddress || a.isAnyLocalAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress ||
                (a is Inet6Address && (a.address[0].toInt() and 0xFE) == 0xFC) ||
                (a.address.size == 4 && (a.address[0].toInt() and 0xFF) == 100 && (a.address[1].toInt() and 0xC0) == 64)
        }
    }
}
