package app.smartconvo.engine.library

/**
 * Short names a person gives their own files ("lease", "rent 2026"), kept beside the original file name,
 * which never changes. Used to call a file up while asking: "/lease when is rent due?". One nickname per
 * document, unique in the library (case does not matter). Shared by every DoRe app through the engine.
 */
interface NicknameStore {
    fun loadNicknames(libraryId: String): Map<String, String>
    /** [nickname] null removes it. */
    fun saveNickname(libraryId: String, docId: String, nickname: String?)
}

class InMemoryNicknameStore : NicknameStore {
    private val data = mutableMapOf<String, MutableMap<String, String>>()
    override fun loadNicknames(libraryId: String): Map<String, String> = data[libraryId]?.toMap() ?: emptyMap()
    override fun saveNickname(libraryId: String, docId: String, nickname: String?) {
        val m = data.getOrPut(libraryId) { linkedMapOf() }
        if (nickname == null) m.remove(docId) else m[docId] = nickname
    }
}

class Nicknames(private val libraryId: String, private val store: NicknameStore) {
    sealed class Result {
        data class Saved(val nickname: String?) : Result()
        /** Another document already has it. */
        data class Taken(val docId: String) : Result()
        data class Invalid(val reason: String) : Result()
    }

    private val lock = Any()
    private val names = linkedMapOf<String, String>().apply { putAll(store.loadNicknames(libraryId)) }

    fun of(docId: String): String? = synchronized(lock) { names[docId] }
    val all: Map<String, String> get() = synchronized(lock) { names.toMap() }

    /** Sets or (blank) clears the nickname of [docId]. */
    fun set(docId: String, nickname: String?): Result = synchronized(lock) {
        val clean = clean(nickname)
        if (clean == null) {
            names.remove(docId)
            store.saveNickname(libraryId, docId, null)
            return Result.Saved(null)
        }
        if (clean.length > MAX) return Result.Invalid("Keep it under $MAX characters.")
        if (!clean.all { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' || it == '.' }) {
            return Result.Invalid("Use letters, numbers, spaces, dots, dashes or underscores.")
        }
        names.entries.firstOrNull { it.key != docId && it.value.equals(clean, ignoreCase = true) }?.let { return Result.Taken(it.key) }
        names[docId] = clean
        store.saveNickname(libraryId, docId, clean)
        Result.Saved(clean)
    }

    /** Drops nicknames of documents that no longer exist. */
    fun sync(liveDocIds: Set<String>) = synchronized(lock) {
        names.keys.filter { it !in liveDocIds }.forEach { names.remove(it); store.saveNickname(libraryId, it, null) }
    }

    companion object {
        const val MAX = 32
        fun clean(s: String?): String? = s?.trim()?.trimStart('/', '@', '#')?.trim()?.replace(Regex("\\s+"), " ")?.ifEmpty { null }
    }
}

/**
 * "/" (a file, by short name or name) and "#" (a tag; "@" is for people) while typing a question. Pure text logic, so every
 * app shows the same suggestions in the same order.
 */
object Mentions {
    /** The "/lea" or "#tax" being typed just before the cursor, if any. */
    data class Token(val sigil: Char, val query: String, val start: Int, val end: Int)

    /** Something that can be mentioned: [names] are matched (nickname first, then the file name). */
    data class Candidate(val id: String, val label: String, val detail: String?, val names: List<String>)

    fun active(text: String, cursor: Int = text.length): Token? {
        val end = cursor.coerceIn(0, text.length)
        var i = end - 1
        while (i >= 0 && !text[i].isWhitespace() && text[i] != '/' && text[i] != '#') i--
        if (i < 0 || (text[i] != '/' && text[i] != '#')) return null
        if (i > 0 && !text[i - 1].isWhitespace()) return null // "and/or", a date or "C#", not a mention
        return Token(text[i], text.substring(i + 1, end), i, end)
    }

    /** Best matches first: exact, then starts-with, then a word starting with it, then contains. */
    fun suggest(query: String, candidates: List<Candidate>, limit: Int = 6): List<Candidate> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return candidates.take(limit)
        fun score(c: Candidate): Int? = c.names.mapIndexedNotNull { idx, raw ->
            val n = raw.lowercase()
            val base = when {
                n == q -> 0
                n.startsWith(q) -> 1
                n.split(' ', '_', '-', '.').any { it.startsWith(q) } -> 2
                n.contains(q) -> 3
                else -> null
            }
            base?.let { it * 2 + minOf(idx, 1) } // the nickname wins over the file name at the same level
        }.minOrNull()
        return candidates.mapNotNull { c -> score(c)?.let { c to it } }.sortedBy { it.second }.take(limit).map { it.first }
    }

    /** The question with the mention token taken out (the scope chip carries it instead). */
    fun remove(text: String, token: Token): String =
        (text.substring(0, token.start) + text.substring(token.end).trimStart()).let { if (token.start == 0) it.trimStart() else it }
}
