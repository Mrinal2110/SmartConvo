package com.folenzo.app.ui

import org.json.JSONObject

/*
 * A linked folder (round 4, 23 Dec): the person picks a folder on the phone once, and what is saved in it shows up in My
 * Space by itself: documents, pictures, web pages and code. Nothing is posted by it. This file decides what in a folder
 * belongs together; AppViewModel.scanFolders does the looking and the keeping.
 */

/** One file found in a linked folder. [path] is its place under that folder and [stamp] changes when the file does. */
internal class FolderFile(val id: String, val path: String, val stamp: String) {
    val name get() = path.substringAfterLast('/')
    val dir get() = path.substringBeforeLast('/', "")
    val ending get() = name.substringAfterLast('.', "").lowercase()
}

/** What becomes one row in My Space: a file by itself, or a web page ([main]) with the files it uses. */
internal class FolderPiece(val main: FolderFile, val parts: List<FolderFile> = listOf(main)) {
    val together get() = parts.size > 1
    val stamp: String get() = if (!together) main.stamp else parts.map { it.path + "@" + it.stamp }.sorted().joinToString("\n").hashCode().toString() + "/" + parts.size
}

internal object LinkedFolder {
    /**
     * Hidden for now (Master, 24 Dec: "park it, let users upload for now"): no Link folder in the app, and folders linked
     * before bring in nothing new. What came in from them stays. True brings all of it back.
     */
    var ON = false

    const val MOST_FILES = 2_000
    const val MOST_NEW = 200
    const val DEEPEST = 8

    /** What the library reads; the rest is kept as it is. */
    val DOCUMENTS = setOf("pdf", "docx", "txt", "xlsx", "xlsm", "pptx", "ppsx", "odt", "ods", "odp", "epub", "rtf", "doc", "xls", "ppt", "csv", "tsv", "md")
    private val PAGES = setOf("html", "htm")
    private val WRITTEN = PAGES + setOf("css", "js", "mjs", "json")
    /** Files that are only part of a program: alone they show nothing, so they aren't rows of their own. */
    private val PARTS = setOf("css", "map", "ts", "tsx", "jsx", "scss", "less", "lock", "wasm")
    private val UNFINISHED = setOf("crdownload", "part", "partial", "tmp", "download", "opdownload")
    private val JUNK = Regex("(?:^|/)(?:node_modules|__macosx|__pycache__|\\.[^/]+|thumbs\\.db|desktop\\.ini)(?:/|$)", RegexOption.IGNORE_CASE)
    private val FINISHED = listOf("dist", "build", "out")

    /** Hidden files, what tools leave behind, and downloads that are still running. */
    fun skipped(path: String): Boolean = JUNK.containsMatchIn(path) || path.substringAfterLast('.', "").lowercase() in UNFINISHED

    private fun isIndex(f: FolderFile) = f.name.equals("index.html", true) || f.name.equals("index.htm", true)

    /**
     * Sorts a folder's files into pieces. A folder inside it with an index page is one piece with everything in it. Any
     * other web page takes the files it names, wherever they are below it. [read] gives the words of a page, style or script.
     */
    fun pieces(files: List<FolderFile>, read: (FolderFile) -> String?): List<FolderPiece> {
        val out = ArrayList<FolderPiece>()
        fun below(dir: String, l: List<FolderFile>) = if (dir.isEmpty()) l else l.filter { it.path.startsWith("$dir/") }
        fun sort(dir: String, all: List<FolderFile>) {
            var here = all
            if (here.any { it.dir == dir && it.name == "package.json" }) {
                // An unfinished project shows nothing until it is built; then its finished page is the piece.
                val done = FINISHED.map { if (dir.isEmpty()) it else "$dir/$it" }.firstOrNull { d -> here.any { it.dir == d && isIndex(it) } } ?: return
                val built = below(done, here)
                out += FolderPiece(built.first { it.dir == done && isIndex(it) }, built)
                return
            }
            val index = here.firstOrNull { it.dir == dir && isIndex(it) }
            if (index != null && dir.isNotEmpty()) { out += FolderPiece(index, here); return }
            val used = HashSet<FolderFile>()
            here.filter { it.dir == dir && it.ending in PAGES }.forEach { page ->
                val mine = linkedSetOf(page)
                val toRead = ArrayDeque(listOf(page))
                val others = here.filter { it.ending !in PAGES && it.ending !in DOCUMENTS }
                while (toRead.isNotEmpty()) {
                    val words = read(toRead.removeFirst()) ?: continue
                    others.filter { it !in mine && it.name in words }.forEach { mine += it; if (it.ending in WRITTEN) toRead += it }
                }
                out += FolderPiece(page, mine.toList()); used += mine
            }
            here = here.filter { it !in used }
            here.filter { it.dir == dir && it.ending !in PARTS }.forEach { out += FolderPiece(it) }
            val prefix = if (dir.isEmpty()) "" else "$dir/"
            here.filter { it.dir != dir }.groupBy { prefix + it.path.removePrefix(prefix).substringBefore('/') }.forEach { (d, l) -> sort(d, l) }
        }
        sort("", files.filterNot { skipped(it.path) })
        return out
    }
}

/** What is known of a linked folder: for each piece, when it was last looked at and which file of My Space it is ("" when none). */
internal class LinkedMemory(var seen: String = "", val items: LinkedHashMap<String, Pair<String, String>> = LinkedHashMap()) {
    fun json(): JSONObject = JSONObject().put("seen", seen).put("items", JSONObject().also { o -> items.forEach { (k, v) -> o.put(k, v.first + "\n" + v.second) } })

    companion object {
        fun of(o: JSONObject): LinkedMemory = LinkedMemory(o.optString("seen")).also { m ->
            val l = o.optJSONObject("items") ?: return@also
            l.keys().forEach { k -> val v = l.getString(k); m.items[k] = v.substringBefore('\n') to v.substringAfter('\n', "") }
        }
    }
}
