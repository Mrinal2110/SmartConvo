package com.folenzo.app.engine.slides

/** One XML element. Names have no prefix ("p:sp" is "sp"); attributes keep theirs, because "id" and "r:id" differ. */
internal class Node(val name: String, private val attrs: Map<String, String>) {
    val children = ArrayList<Node>(4)
    var text = ""
        internal set

    operator fun get(attr: String): String? = attrs[attr]
    fun num(attr: String): Float? = attrs[attr]?.removeSuffix("%")?.toFloatOrNull()
    fun on(attr: String): Boolean? = attrs[attr]?.let { it == "1" || it == "true" }
    fun child(name: String): Node? = children.firstOrNull { it.name == name }
    fun all(name: String): List<Node> = children.filter { it.name == name }
    /** Child of child of child. */
    fun at(vararg path: String): Node? = path.fold(this as Node?) { n, p -> n?.child(p) }
    fun find(name: String): Node? { for (c in children) { if (c.name == name) return c; c.find(name)?.let { return it } }; return null }
}

/** Reads the XML inside a slide file into [Node]s. No DTD is read and no entity is expanded beyond the five plain ones. */
internal object SlideXml {
    private val WORDY = setOf("t", "v", "f", "tableStyleId", "formatCode")
    private const val DEEPEST = 200
    private const val MOST = 600_000

    fun read(xml: String): Node? {
        val open = ArrayList<Node>()
        var root: Node? = null
        var i = 0
        var made = 0
        while (i < xml.length) {
            if (xml[i] != '<') {
                val end = xml.indexOf('<', i).let { if (it < 0) xml.length else it }
                open.lastOrNull()?.let { if (it.name in WORDY) it.text += plain(xml, i, end) }
                i = end
                continue
            }
            if (xml.startsWith("<!--", i)) { i = after(xml, "-->", i); continue }
            if (xml.startsWith("<![CDATA[", i)) {
                val end = xml.indexOf("]]>", i).let { if (it < 0) xml.length else it }
                open.lastOrNull()?.let { it.text += xml.substring(i + 9, end.coerceAtLeast(i + 9).coerceAtMost(xml.length)) }
                i = end + 3
                continue
            }
            if (xml.startsWith("<?", i) || xml.startsWith("<!", i)) { i = after(xml, ">", i); continue }
            if (xml.startsWith("</", i)) { if (open.isNotEmpty()) open.removeAt(open.size - 1); i = after(xml, ">", i); continue }
            var p = i + 1
            while (p < xml.length && xml[p] != '>' && xml[p] != '/' && !xml[p].isWhitespace()) p++
            val name = xml.substring(i + 1, p).substringAfter(':')
            var attrs: HashMap<String, String>? = null
            var single = false
            while (p < xml.length && xml[p] != '>') {
                val c = xml[p]
                if (c == '/') { single = true; p++; continue }
                if (c.isWhitespace()) { p++; continue }
                val eq = xml.indexOf('=', p)
                if (eq < 0) return root
                var q = eq + 1
                while (q < xml.length && xml[q].isWhitespace()) q++
                if (q >= xml.length || (xml[q] != '"' && xml[q] != '\'')) return root
                val end = xml.indexOf(xml[q], q + 1)
                if (end < 0) return root
                attrs = (attrs ?: HashMap()).also { it[xml.substring(p, eq).trim()] = plain(xml, q + 1, end) }
                p = end + 1
            }
            val node = Node(name, attrs ?: emptyMap())
            if (++made > MOST || open.size > DEEPEST) return root
            if (open.isEmpty()) { if (root == null) root = node } else open.last().children += node
            if (!single) open += node
            i = p + 1
        }
        return root
    }

    private fun after(xml: String, end: String, from: Int) = xml.indexOf(end, from).let { if (it < 0) xml.length else it + end.length }

    private fun plain(xml: String, from: Int, to: Int): String {
        val s = xml.substring(from, to)
        if ('&' !in s) return s
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val end = if (s[i] == '&') s.indexOf(';', i) else -1
            if (end < 0) { out.append(s[i++]); continue }
            val e = s.substring(i + 1, end)
            when {
                e == "amp" -> out.append('&'); e == "lt" -> out.append('<'); e == "gt" -> out.append('>')
                e == "quot" -> out.append('"'); e == "apos" -> out.append('\'')
                e.startsWith("#") -> (if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.takeIf { Character.isValidCodePoint(it) }?.let { out.appendCodePoint(it) }
            }
            i = end + 1
        }
        return out.toString()
    }
}
