package app.smartconvo.engine.qa

import app.smartconvo.engine.index.Text

/**
 * Questions that name a printed label but ask with a verb: "how much deposit do I pay?" is the "Security deposit" line,
 * not a salary, and "who owns the car?" is the "Owner" line. Only used when a label with that word is really there.
 */
internal object LabelAsks {
    /** The question that asks for the label, or null. [labels] are the words of labels; [words] all words of the text. */
    fun plain(q: String, labels: Set<String>, words: Set<String>): String? {
        val s = q.trim().trimEnd('?', '.', ' ')
        (PAY.find(s) ?: PAY_AS.find(s))?.groupValues?.get(1)?.let { x -> if (Text.stem(x.lowercase()) in labels) return "What is the ${x.lowercase()}?" }
        OWNS.find(s)?.groupValues?.get(1)?.let { thing ->
            val t = Text.contentTokens(thing)
            if ("owner" in labels && t.isNotEmpty() && t.all { it in words || (it in VEHICLE && VEHICLE.any { v -> v in words }) }) return "Who is the owner?"
        }
        return null
    }

    private const val PAYS = "(?:do|does|did|should|must|will|would|have|need)\\s+(?:i|we|you|they|the \\w+)?\\s*(?:have to |need to )?(?:pay|paid|give|put down)"
    private val PAY = Regex("(?i)^how much ([a-z]{3,}) $PAYS$")
    private val PAY_AS = Regex("(?i)^how much $PAYS (?:as|for|in) (?:the |a |an )?([a-z]{3,})$")
    private val OWNS = Regex("(?i)^who (?:owns|owned) (?:the |this |that )?([a-z ]{3,30})$")
    private val VEHICLE = setOf("car", "vehicle", "bike", "scooter", "motorcycle").map(Text::stem).toSet()
}
