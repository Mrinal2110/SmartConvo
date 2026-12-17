package app.smartconvo.engine.knowledge

/**
 * A small JSON reader for the knowledge packs (objects, arrays, strings, numbers, true/false/null).
 * Returns Map<String, Any?>, List<Any?>, String, Double, Boolean or null. Kept in the engine so the
 * pure-Kotlin module needs no library; packs are small (tens of KB).
 */
object Json {
    fun parse(text: String): Any? = Reader(text).run { val v = value(); skip(); require(i == s.length) { "Extra text at $i" }; v }

    private class Reader(val s: String) {
        var i = 0

        fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            skip()
            require(i < s.length) { "Unexpected end" }
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c.isDigit()) num() else error("Unexpected '$c' at $i")
            }
        }

        private fun word(w: String, v: Any?): Any? { require(s.startsWith(w, i)) { "Bad word at $i" }; i += w.length; return v }

        private fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++; skip()
            if (s[i] == '}') { i++; return out }
            while (true) {
                skip(); val k = str(); skip()
                require(s[i] == ':') { "Expected ':' at $i" }; i++
                out[k] = value(); skip()
                when (s[i]) { ',' -> i++; '}' -> { i++; return out }; else -> error("Expected ',' or '}' at $i") }
            }
        }

        private fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++; skip()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out += value(); skip()
                when (s[i]) { ',' -> i++; ']' -> { i++; return out }; else -> error("Expected ',' or ']' at $i") }
            }
        }

        private fun str(): String {
            require(s[i] == '"') { "Expected string at $i" }
            i++
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i).toDouble()
        }
    }
}
