package app.smartconvo.engine.table

/** Telling money apart from other text in table cells ("- Rs.1,624.00", "+ Rs.7.00", "2,000.00", "$20.00"). */
object Money {
    private val AMOUNT = Regex(
        "(?<![\\w.,])([+\\-−–])?\\s*(Rs\\.?|INR|₹|\\$|USD|US\\$|€|£)?\\s*(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+\\.\\d{1,2}|\\d+)(?:\\s*(Cr|Dr|CR|DR))?(?![\\w,]|\\.\\d)",
    )

    /** True when the cell is an amount (and not a date, an ID or a sentence). */
    fun isMoney(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > 40 || t.contains('\n')) return false
        val m = AMOUNT.find(t) ?: return false
        val hasMark = m.groupValues[2].isNotEmpty() || m.groupValues[3].contains('.') || m.groupValues[3].contains(',')
        return hasMark && t.count { it.isLetter() } <= 12
    }
}
