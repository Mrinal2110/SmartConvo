package com.folenzo.app.communities

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.util.Base64

/**
 * The other files of a web page: its styles, scripts, pictures, sounds and data. They travel inside the page's own file,
 * in one block at its end, so a folder of code is one file everywhere: in My Space, on the server and in a bookmark. The
 * sealed box takes the block off again and answers the page's requests for its own files from it.
 */
internal class OwnFiles(files: Map<String, ByteArray>) {
    private val files = files.mapKeys { clean(it.key) }
    private val names = this.files.keys.groupBy { it.substringAfterLast('/') }
    val isEmpty get() = files.isEmpty()
    val paths get() = files.keys

    /** By its place. Files that were picked one by one have no folders, so a name only one file has is enough. */
    fun find(path: String): String? = clean(path).let { p -> p.takeIf { it in files } ?: names[p.substringAfterLast('/')]?.singleOrNull() }

    fun answer(path: String): Supply? = find(path)?.let { Supply(typeOf(it), files.getValue(it)) }

    /** The styles and scripts among them, as a page would hold them, for [Gatherer] to look through. */
    fun written(): String = buildString {
        files.forEach { (p, b) ->
            when (p.substringAfterLast('.')) {
                "css" -> append("\n<style>").append(b.decodeToString()).append("</style>")
                "js", "mjs" -> append("\n<script type=\"module\">").append(b.decodeToString().replace("</script", "<\\/script", true)).append("</script>")
                "html", "htm" -> append('\n').append(b.decodeToString())
            }
        }
    }

    fun into(page: ByteArray): ByteArray {
        if (isEmpty) return page
        val out = ByteArrayOutputStream(page.size + files.values.sumOf { it.size } * 4 / 3 + 1024)
        out.write(page); out.write(START)
        files.forEach { (p, b) -> out.write(java.net.URLEncoder.encode(p, "UTF-8").toByteArray()); out.write(' '.code); out.write(Base64.getEncoder().encode(b)); out.write('\n'.code) }
        out.write(END)
        return out.toByteArray()
    }

    companion object {
        val NONE = OwnFiles(emptyMap())
        const val MOST_FILES = 300
        /** Written out as letters they take a third more, and a file can be 25 MB. */
        const val MOST_BYTES = 18 shl 20
        private val START = "\n<script type=\"application/x-folenzo-files\">\n".toByteArray()
        private val END = "</script>\n".toByteArray()

        private fun clean(path: String): String {
            val out = ArrayList<String>()
            path.replace('\\', '/').split('/').forEach { if (it == "..") out.removeLastOrNull() else if (it.isNotEmpty() && it != ".") out += it }
            return out.joinToString("/").lowercase()
        }

        /** The page without the block, and what was in it. A page without one, or with a damaged one, stays as it is. */
        fun split(made: ByteArray): Pair<ByteArray, OwnFiles> {
            val none = made to NONE
            if (made.size < START.size + END.size || !ends(made, END)) return none
            val at = last(made, START)
            if (at < 0) return none
            return runCatching {
                val files = LinkedHashMap<String, ByteArray>()
                var i = at + START.size
                val end = made.size - END.size
                var room = MOST_BYTES
                while (i < end) {
                    var space = i; while (made[space] != ' '.code.toByte()) space++
                    var line = space; while (made[line] != '\n'.code.toByte()) line++
                    require(line < end && files.size < MOST_FILES && (line - space) / 4 * 3 <= room + 3)
                    val b = Base64.getDecoder().decode(made.copyOfRange(space + 1, line))
                    room -= b.size
                    files[URLDecoder.decode(String(made, i, space - i), "UTF-8")] = b
                    i = line + 1
                }
                made.copyOf(at) to OwnFiles(files)
            }.getOrDefault(none)
        }

        private fun ends(a: ByteArray, b: ByteArray) = b.indices.all { a[a.size - b.size + it] == b[it] }
        private fun last(a: ByteArray, b: ByteArray): Int {
            var i = a.size - b.size
            while (i >= 0) { if (a[i] == b[0] && b.indices.all { a[i + it] == b[it] }) return i; i-- }
            return -1
        }

        fun typeOf(path: String): String = when (path.substringAfterLast('.', "")) {
            "html", "htm" -> "text/html"; "css" -> "text/css"; "js", "mjs", "cjs" -> "text/javascript"; "json", "geojson", "gltf", "webmanifest" -> "application/json"
            "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"; "svg" -> "image/svg+xml"; "avif" -> "image/avif"; "ico" -> "image/x-icon"; "bmp" -> "image/bmp"
            "mp3" -> "audio/mpeg"; "wav" -> "audio/wav"; "ogg", "oga" -> "audio/ogg"; "m4a" -> "audio/mp4"; "mp4", "m4v" -> "video/mp4"; "webm" -> "video/webm"
            "woff2" -> "font/woff2"; "woff" -> "font/woff"; "ttf" -> "font/ttf"; "otf" -> "font/otf"; "wasm" -> "application/wasm"
            "txt", "csv", "tsv", "md", "glsl", "vert", "frag", "xml", "obj", "mtl" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
