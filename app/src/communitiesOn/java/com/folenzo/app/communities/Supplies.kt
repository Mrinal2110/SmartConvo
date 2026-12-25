package com.folenzo.app.communities

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/*
 * What a web page names from the internet: libraries, fonts, pictures, sounds. It is fetched once on its maker's phone, in
 * the very version it names, and kept beside the page. The page itself is never changed. Where it runs there is still no
 * internet: the sealed box answers the exact addresses in here from this copy and refuses every other one.
 */

/** One of those files, as its own site gave it. */
internal class Supply(val type: String, val bytes: ByteArray)

/** [held]: by address. [missing]: what the page names and couldn't be had. [live]: what it asks for afresh every time it runs, which can't be brought along. */
internal class Supplies(held: Map<String, Supply>, val missing: List<String> = emptyList(), val live: List<String> = emptyList()) {
    private val held: Map<String, Pair<String, Supply>> = held.entries.associate { sameAs(it.key) to (it.key to it.value) }
    val isEmpty get() = held.isEmpty()
    val addresses: List<String> get() = held.values.map { it.first }

    fun answer(address: String): Supply? = held[sameAs(address)]?.second

    /** What the page's policy has to name. Only whole addresses, never a site. */
    val policy: String by lazy { addresses.mapNotNull(::policyName).distinct().joinToString("") { " $it" } }

    fun pack(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val list = JSONArray()
            held.values.forEachIndexed { i, (address, s) -> list.put(JSONObject().put("address", address).put("type", s.type).put("file", "$i")) }
            fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name).apply { time = 0 }); zip.write(bytes); zip.closeEntry() }
            put(LIST, JSONObject().put("held", list).put("missing", JSONArray(missing)).put("live", JSONArray(live)).toString().toByteArray())
            held.values.forEachIndexed { i, (_, s) -> put("$i", s.bytes) }
        }
        return out.toByteArray()
    }

    companion object {
        val NONE = Supplies(emptyMap())
        const val MOST_FILES = 300
        const val MOST_BYTES = 12 shl 20
        private const val LIST = "list.json"

        /** Null when it is damaged or bigger than folenzo makes them: somebody else's phone made it. */
        fun unpack(zip: ByteArray): Supplies? = runCatching {
            val files = HashMap<String, ByteArray>()
            var room = MOST_BYTES + (1 shl 20)
            ZipInputStream(ByteArrayInputStream(zip)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    require(files.size <= MOST_FILES)
                    val bytes = z.upTo(room)!!
                    room -= bytes.size
                    files[e.name] = bytes
                }
            }
            val o = JSONObject(files.getValue(LIST).decodeToString())
            val list = o.getJSONArray("held")
            Supplies(
                (0 until list.length()).map { list.getJSONObject(it) }.filter { outside(it.getString("address")) && brought(it.getString("type")) }
                    .associate { it.getString("address") to Supply(it.getString("type"), files.getValue(it.getString("file"))) },
                texts(o.optJSONArray("missing")), texts(o.optJSONArray("live")),
            )
        }.getOrNull()
        private fun texts(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getString(it).take(300) }

        /** A plain address on the public internet: https, a site's name (not a number), no sign-in and no other door. */
        fun outside(address: String): Boolean {
            if (address.length > MOST_LONG) return false
            val host = ADDRESS.find(address)?.groupValues?.get(1)?.lowercase() ?: return false
            return host.substringAfterLast('.').any { it.isLetter() } && NOT_PUBLIC.none { host.endsWith(it) }
        }
        private const val MOST_LONG = 2_000
        private val ADDRESS = Regex("^https://((?:[a-z0-9_-]+\\.)+[a-z][a-z0-9-]*)(?::443)?(?:[/?#][^\\s\\\\]*)?$", RegexOption.IGNORE_CASE)
        private val NOT_PUBLIC = listOf(".invalid", ".local", ".localhost", ".internal", ".lan", ".home", ".corp", ".test", ".arpa", ".onion")

        /** Libraries, styles, fonts, pictures, sounds and films. Another site's web page is none of these. */
        fun brought(type: String): Boolean = TYPE.matches(type) && type.lowercase().let { t ->
            t.substringBefore('/') in setOf("image", "font", "audio", "video") || t in KINDS || t.startsWith("application/font") || t.startsWith("application/x-font")
        }
        private val KINDS = setOf("text/javascript", "application/javascript", "application/x-javascript", "text/ecmascript", "application/ecmascript", "text/css", "text/plain",
            "application/json", "application/octet-stream", "binary/octet-stream", "application/vnd.ms-fontobject", "application/wasm")

        val TYPE = Regex("[a-z0-9.+-]+/[a-z0-9.+-]+", RegexOption.IGNORE_CASE)

        /** The same address, whichever way its letters are written: a page writes "a|b" where the browser asks for "a%7Cb". */
        fun sameAs(address: String): String {
            val a = address.substringBefore('#').trim()
            val host = a.substringAfter("://").takeWhile { it != '/' && it != '?' }
            val rest = a.substringAfter("://").drop(host.length).let { if (it.startsWith("/")) it else "/$it" }
            return "https://" + host.lowercase() + runCatching { URLDecoder.decode(rest.replace("+", "%2B"), "UTF-8") }.getOrDefault(rest)
        }

        private fun policyName(address: String): String? {
            val path = address.substringBefore('#').substringBefore('?').let { if (it.count { c -> c == '/' } == 2) "$it/" else it }
            // "https://host/" would allow the whole site; the box still answers only what it holds.
            return path.takeIf { p -> p.all { it.code in 33..126 } }?.replace(";", "%3B")?.replace(",", "%2C")?.replace("'", "%27")
        }
    }
}

/** All of it, or null when there is more than [most]. */
internal fun InputStream.upTo(most: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val part = ByteArray(64 * 1024)
    while (true) {
        val n = read(part)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > most) return null
        out.write(part, 0, n)
    }
}

/** What a site gave for an address. [from]: where it stood in the end, after the site sent us on. */
internal class Fetched(val from: String, val type: String, val bytes: ByteArray)

/**
 * Finds what a page names and has it fetched with [fetch]. It only reads the page's text and runs none of its code, so
 * nothing about the phone or its owner can end up in an address.
 */
internal class Gatherer(private val inTime: () -> Boolean = { true }, private val fetch: suspend (String) -> Fetched?) {
    /** [name]: the address as the page will ask for it. [real]: where it is, when a site sent us on. */
    private class Want(val name: String, val real: String, val kind: Kind)
    private enum class Kind { SCRIPT, MODULE, STYLE, OTHER }

    /** [own]: the page's own files. What they name is brought along too, and what they are is never looked for outside. */
    suspend fun gather(html: String, own: OwnFiles = OwnFiles.NONE): Supplies {
        val page = (html + own.written()).replace(COMMENT, "")
        val held = LinkedHashMap<String, Supply>()
        val missing = LinkedHashSet<String>()
        val seen = HashSet<String>()
        val names = importMap(page)
        var room = Supplies.MOST_BYTES
        var next = named(page, names)
        while (next.isNotEmpty()) {
            val fresh = next.filter { seen.add(Supplies.sameAs(it.name)) }
            val now = fresh.take(Supplies.MOST_FILES - held.size)
            fresh.drop(now.size).forEach { missing += it.name }
            next = emptyList()
            for (some in now.chunked(AT_ONCE)) {
                val got = coroutineScope { some.map { w -> async { w to (if (inTime() && Supplies.outside(w.name) && Supplies.outside(w.real)) fetch(w.real) else null) } }.awaitAll() }
                for ((w, f) in got) {
                    // A site that answers with a web page is saying the file isn't there.
                    if (f == null || f.bytes.size > room || !Supplies.brought(f.type)) { missing += w.name; continue }
                    room -= f.bytes.size
                    held[w.name] = Supply(f.type, f.bytes)
                    // What a file names is found from where it really stands, and asked for from where the page thinks it is.
                    if (w.kind == Kind.STYLE || f.type == "text/css") next = next + inStyle(f.bytes.decodeToString(), w.name, f.from, page)
                    if (w.kind == Kind.MODULE) next = next + inModule(f.bytes.decodeToString(), w.name, f.from, names)
                }
            }
        }
        // Fresh information, a server of the page's own and other sites inside the page can't be brought along.
        val live = LIVE.findAll(page).map { it.groupValues.drop(1).first(String::isNotEmpty) }.filter { !it.startsWith("/") || own.find(it.substringBefore('?')) == null }.distinct().toList()
        return Supplies(held, missing.filter { it !in live }, live)
    }

    private fun want(link: String, base: String, real: String, kind: Kind): Want? {
        val l = link.trim().replace("&amp;", "&")
        if (l.isEmpty() || l.startsWith("data:") || l.startsWith("blob:") || l.startsWith("#") || "\${" in l) return null
        val name = resolve(base, l)?.takeIf { it.startsWith("https://") } ?: return null
        return Want(name, resolve(real, l) ?: return null, kind)
    }
    private fun outside(link: String, kind: Kind) = link.trim().takeIf { it.startsWith("https://") || it.startsWith("//") }?.let { want(it, HERE, HERE, kind) }

    private fun named(page: String, names: Map<String, String>): List<Want> {
        val out = ArrayList<Want>()
        for (m in TAG.findAll(page)) {
            val tag = m.value; val kind = m.groupValues[1].lowercase()
            fun a(n: String) = attribute(tag, n)
            when (kind) {
                "script" -> a("src")?.let { out += listOfNotNull(outside(it, if (a("type").equals("module", true)) Kind.MODULE else Kind.SCRIPT)) }
                "link" -> if (isStyle(tag)) a("href")?.let { out += listOfNotNull(outside(it, Kind.STYLE)) }
                else -> {
                    listOf("src", "poster", "href", "xlink:href").forEach { n -> if (kind == "image" || !n.endsWith("href")) a(n)?.let { out += listOfNotNull(outside(it, Kind.OTHER)) } }
                    a("srcset")?.split(Regex(",\\s+"))?.forEach { out += listOfNotNull(outside(it.trim().substringBefore(' '), Kind.OTHER)) }
                }
            }
        }
        names.values.filter { !it.endsWith("/") }.forEach { n -> outside(n, Kind.MODULE)?.let { out += it } }
        out += inStyle(page, HERE, HERE, page)
        SCRIPT.findAll(page).forEach { out += inModule(it.groupValues[1], HERE, HERE, names) }
        PICTURES.findAll(page).forEach { m -> outside(m.value, Kind.OTHER)?.let { out += it } }
        // A library the page's code loads later by its whole address; and pictures and sounds.
        FILE.findAll(page).forEach { m -> outside(m.value, if (m.groupValues[1].lowercase() in setOf("js", "mjs")) Kind.SCRIPT else Kind.OTHER)?.let { out += it } }
        return out.sortedBy { it.kind == Kind.OTHER } // tools and fonts first, should there be too much
    }

    /** Fonts and pictures. A big family comes in a hundred parts by alphabet; then only the parts with this page's letters. */
    private fun inStyle(css: String, name: String, real: String, page: String): List<Want> {
        val out = ArrayList<Want>()
        IMPORT.findAll(css).forEach { m -> m.groupValues.drop(1).firstOrNull(String::isNotEmpty)?.let { l -> (if (name == HERE) outside(l, Kind.STYLE) else want(l, name, real, Kind.STYLE))?.let { out += it } } }
        fun link(l: String) = if (name == HERE) outside(l, Kind.OTHER) else want(l, name, real, Kind.OTHER)
        val faces = FACE.findAll(css).map { it.value }.toList()
        val parts = faces.map { f -> f to URL.findAll(f).mapNotNull { link(it.groupValues[2]) }.toList() }
        val many = parts.flatMap { p -> p.second.map { it.name } }.distinct().size > MANY_PARTS
        val letters by lazy { lettersOf(page) }
        parts.forEach { (face, wants) ->
            val range = RANGE.find(face)?.groupValues?.get(1)
            // An old font file is only for browsers that can't read the new kind.
            val best = wants.firstOrNull { ".woff2" in it.name }?.let(::listOf) ?: wants
            if (!many || range == null || within(range, letters)) out += best
        }
        URL.findAll(css.replace(FACE, "").replace(IMPORT, "")).forEach { m -> link(m.groupValues[2])?.let { out += it } }
        return out
    }

    private fun inModule(js: String, name: String, real: String, names: Map<String, String>): List<Want> =
        (FROM.findAll(js) + CALLED.findAll(js)).mapNotNull { m ->
            val l = m.groupValues[1]
            when {
                l.startsWith("https://") || l.startsWith("//") -> outside(l, Kind.MODULE)
                l.startsWith("/") || l.startsWith("./") || l.startsWith("../") -> if (name == HERE) null else want(l, name, real, Kind.MODULE)
                else -> (names[l] ?: names.keys.filter { it.endsWith("/") && l.startsWith(it) }.maxByOrNull { it.length }?.let { names.getValue(it) + l.removePrefix(it) })?.let { outside(it, Kind.MODULE) }
            }
        }.toList()

    /** The short names a page gives to its tools: "three" for a long address. */
    private fun importMap(page: String): Map<String, String> = runCatching {
        val o = JSONObject(MAP.find(page)!!.groupValues[1]).getJSONObject("imports")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private fun lettersOf(page: String): Set<Int> = buildSet {
        page.codePoints().forEach { add(it) }
        ESCAPED.findAll(page).forEach { m -> m.groupValues.drop(1).firstOrNull(String::isNotEmpty)?.toIntOrNull(16)?.let(::add) }
    }

    private fun within(range: String, letters: Set<Int>): Boolean = range.split(',').any { r ->
        val (a, b) = r.trim().drop(2).split('-').let { it[0] to it.getOrElse(1) { _ -> it[0] } }
        val from = a.replace('?', '0').toIntOrNull(16) ?: return@any true
        val to = b.replace('?', 'F').toIntOrNull(16) ?: return@any true
        letters.any { it in from..to }
    }

    companion object {
        /** The page has no address of its own, so only whole addresses in it lead anywhere. */
        private const val HERE = "https://here.invalid/"
        private const val AT_ONCE = 6
        private const val MANY_PARTS = 40
        private val COMMENT = Regex("<!--(?!\\[if)[\\s\\S]*?-->")
        private val TAG = Regex("<(script|link|img|source|video|audio|input|image|track)\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*>", RegexOption.IGNORE_CASE)
        private val SCRIPT = Regex("<script\\b[^>]*>([\\s\\S]*?)</script", RegexOption.IGNORE_CASE)
        private val MAP = Regex("<script\\b[^>]*\\bimportmap\\b[^>]*>([\\s\\S]*?)</script", RegexOption.IGNORE_CASE)
        private val FACE = Regex("@font-face\\s*\\{[^}]*\\}", RegexOption.IGNORE_CASE)
        private val RANGE = Regex("unicode-range\\s*:\\s*([^;}]+)", RegexOption.IGNORE_CASE)
        private val URL = Regex("\\burl\\(\\s*(?:&quot;)?([\"']?)([^\"')]+?)\\1(?:&quot;)?\\s*\\)", RegexOption.IGNORE_CASE)
        private val IMPORT = Regex("@import\\s+(?:url\\(\\s*(?:\"([^\"]+)\"|'([^']+)'|([^)\"']+))\\s*\\)|\"([^\"]+)\"|'([^']+)')", RegexOption.IGNORE_CASE)
        private val FROM = Regex("(?:^|[;\\s}*/)])(?:import|export)\\b\\s*(?:[\\w$*{}\\s,]+?\\bfrom\\s*|[\\w$*{}\\s,]*\\}\\s*from\\s*|\\*\\s*from\\s*)?[\"']([^\"'\\n]+)[\"']")
        private val CALLED = Regex("\\bimport\\(\\s*[\"'`]([^\"'`\\n]+)[\"'`]\\s*\\)")
        private val FILE = Regex("https://[^\\s\"'`<>()\\\\]+?\\.(js|mjs|css|png|jpe?g|webp|gif|svg|avif|woff2?|ttf|otf|mp3|ogg|wav|m4a)(?:\\?[^\\s\"'`<>()\\\\]*)?(?=[\"'`])", RegexOption.IGNORE_CASE)
        /** Sites that hand out pictures by addresses without an ending. */
        private val PICTURES = Regex("https://(?:images\\.unsplash\\.com|source\\.unsplash\\.com|picsum\\.photos|i\\.imgur\\.com|placehold\\.co|via\\.placeholder\\.com|images\\.pexels\\.com|cdn\\.pixabay\\.com|upload\\.wikimedia\\.org|randomuser\\.me/api/portraits|ui-avatars\\.com|api\\.dicebear\\.com)/[^\\s\"'`<>()\\\\$]+(?=[\"'`)])", RegexOption.IGNORE_CASE)
        private val LIVE = Regex("(?:\\b(?:fetch|axios(?:\\.\\w+)?|\\$\\.(?:get|post|getJSON|ajax)|new\\s+(?:WebSocket|EventSource))\\(\\s*|\\.open\\(\\s*[\"'](?:GET|POST|PUT)[\"']\\s*,\\s*|<iframe\\b[^>]*?\\bsrc\\s*=\\s*)[\"'`]((?:https?|wss?)://[^\"'`\\s$]+|/api[^\"'`\\s$]*)", RegexOption.IGNORE_CASE)
        private val ESCAPED = Regex("\\\\u([0-9a-f]{4})|\\\\u\\{([0-9a-f]+)\\}|&#x([0-9a-f]+);|\\\\([0-9a-f]{4,6})\\b", RegexOption.IGNORE_CASE)

        fun attribute(tag: String, name: String): String? =
            Regex("(?<![\\w:-])" + Regex.escape(name) + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)

        /** A style sheet, also one that a page loads late by turning it into one. */
        fun isStyle(tag: String): Boolean =
            attribute(tag, "rel").orEmpty().split(' ').any { it.equals("stylesheet", true) } || attribute(tag, "onload").orEmpty().contains("stylesheet")

        /** Library sites write versions as "^18.3.1", which a browser takes as it is. */
        private fun plain(link: String) = link.replace(" ", "%20").replace("|", "%7C").replace("{", "%7B").replace("}", "%7D").replace("[", "%5B").replace("]", "%5D").replace("^", "%5E").replace("<", "%3C").replace(">", "%3E")

        fun resolve(base: String, link: String): String? = runCatching {
            val l = plain(link)
            if (l.startsWith("https://")) l.substringBefore('#').let { if (it.count { c -> c == '/' } == 2 && '?' !in it) "$it/" else it } else if (l.startsWith("?")) base.substringBefore('?') + l
            else URI(plain(base)).resolve(l).toString().substringBefore('#')
        }.getOrNull()
    }
}
