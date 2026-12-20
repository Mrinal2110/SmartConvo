package app.smartconvo.engine.structure

import java.util.zip.GZIPInputStream

/**
 * Indian medicine brand names and what they contain ("Dolo 650" = Paracetamol 650mg, "Glycomet-GP 1" = Glimepiride 1mg +
 * Metformin 500mg), from knowledge/medicines.tsv.gz (Indian Medicine Dataset, MIT; see medicines-NOTICE.txt).
 * Names are matched without spaces, hyphens or units, so "Glycomet GP 1", "Thyronorm 50 mcg" and "PAN 40" are found
 * however a prescription prints them. Loaded only when a medical paper asks for it.
 */
object MedicineNames {
    data class Brand(val name: String, val contains: String) {
        /** "Glimepiride 1mg + Metformin 500mg" → [glimepiride, metformin]. */
        val ingredients: List<String> get() = contains.split('+').map { it.trim().replace(Regex("\\s*\\d.*$"), "").lowercase() }.filter { it.isNotEmpty() }
    }

    private val byKey: Map<String, Brand> by lazy {
        val out = HashMap<String, Brand>(300_000)
        MedicineNames::class.java.classLoader!!.getResourceAsStream("knowledge/medicines.tsv.gz")?.let { GZIPInputStream(it) }?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            for (l in lines) {
                if (l.startsWith("#")) continue
                val tab = l.indexOf('\t'); if (tab <= 0) continue
                val b = Brand(l.substring(0, tab), l.substring(tab + 1))
                out.putIfAbsent(key(b.name), b)
            }
        }
        out
    }

    /** All strengths of one brand word ("thyronorm" → every Thyronorm), for a name printed without its strength. */
    private val byFirst: Map<String, List<Brand>> by lazy { byKey.values.groupBy { firstKey(it.name) } }

    private fun key(s: String) = s.lowercase().replace(Regex("(\\d)\\s*(mg|mcg|ml|gm|g|iu)\\b"), "$1").replace(Regex("\\b(mg|mcg|ml|gm|iu)\\b"), "").replace(Regex("[^a-z0-9./]"), "")
    private fun firstKey(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).firstOrNull { it.isNotEmpty() }.orEmpty()

    /** Is this word the first word of a known brand ("Dolo", "Telma")? Short or common words never count. */
    fun isBrandWord(w: String): Boolean = w.length >= 3 && w.lowercase() !in COMMON && byFirst.containsKey(w.lowercase())

    /**
     * The brand at the start of [words] (a prescription line split on spaces), longest match first:
     * returns the brand and how many words it used. A bare brand word ("Thyronorm") matches only when all its
     * strengths share the same ingredients, so the answer can name them without a strength.
     */
    fun at(words: List<String>): Pair<Brand, Int>? {
        for (n in minOf(5, words.size) downTo 1) {
            val k = key(words.take(n).joinToString(" "))
            if (k.length < 3) continue
            byKey[k]?.let { return it to n }
        }
        val first = words.firstOrNull()?.takeIf { isBrandWord(it) } ?: return null
        val all = byFirst[first.lowercase()] ?: return null
        val sets = all.map { it.ingredients.toSet() }.distinct()
        if (sets.size != 1) return null
        return Brand(first, sets.single().joinToString(" + ") { it.replaceFirstChar(Char::uppercase) }) to 1
    }

    /** Words that start some brand names but are everyday words on a prescription. */
    private val COMMON = setOf("tab", "tablet", "cap", "capsule", "syp", "syrup", "inj", "the", "and", "for", "after", "before", "with", "take", "daily",
        "once", "twice", "food", "review", "advice", "rx", "dr", "name", "age", "date", "patient", "continue", "days", "night", "morning", "bed", "time",
        "empty", "stomach", "lunch", "dinner", "breakfast", "plenty", "water", "fluids", "rest", "diet", "sos", "stop", "if", "fever", "pain", "cough",
        "cold", "test", "tests", "blood", "sugar", "urine", "follow", "up", "next", "visit", "plan", "note", "sign", "signature", "hospital", "clinic")
}
