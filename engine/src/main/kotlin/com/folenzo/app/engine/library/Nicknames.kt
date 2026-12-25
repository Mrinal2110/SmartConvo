package com.folenzo.app.engine.library

/**
 * Short names a person gives their own files ("lease", "rent 2026"), kept beside the original file name,
 * which never changes. Used to call a file up while asking: "/lease when is rent due?". One nickname per
 * document, unique in the library (case does not matter). Shared by every folenzo app through the engine.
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
