package app.smartconvo.engine.qa

/**
 * Everyday and Hinglish wording turned into the plain English the router understands, before routing:
 * "gratuity kitne saal baad milta hai" → "gratuity how many years after get". Only the words listed here
 * change; everything else is kept as typed.
 */
object Phrases {
    private val RULES: List<Pair<Regex, String>> = listOf(
        "kitne saal" to "how many years",
        "kitne din" to "how many days",
        "kitne mahine" to "how many months",
        "kitne log" to "how many people",
        "kitna paisa" to "how much money",
        "kitna|kitni|kitne" to "how much",
        "kya hai|kya he|kya h" to "what is",
        "kab tak" to "until when",
        "kab" to "when",
        "kahan|kaha" to "where",
        "kaun|kon" to "who",
        "kaise" to "how",
        "milta hai|milti hai|milega|milegi" to "get",
        "baad" to "after",
        "pehle" to "before",
        "kiraya" to "rent",
        "naam" to "name",
        "pata" to "address",
        "paisa|paise" to "money",
        "batao|bataiye|bolo" to "tell me",
        "ka|ki|ke" to "",
        "hai|hain|he" to "",
    ).map { (from, to) -> Regex("(?i)\\b(?:$from)\\b") to to }

    private val HINGLISH_HINT = Regex("(?i)\\b(?:kitne|kitna|kitni|kya|kab|kahan|kaha|kaun|kon|kaise|milta|milega|batao|kiraya|hai|hain)\\b")

    fun normalize(q: String): String {
        if (!HINGLISH_HINT.containsMatchIn(q)) return q
        var t = q
        for ((re, to) in RULES) t = re.replace(t, to)
        return t.replace(Regex("\\s+"), " ").trim()
    }
}
