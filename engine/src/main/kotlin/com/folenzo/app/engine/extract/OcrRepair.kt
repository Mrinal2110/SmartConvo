package com.folenzo.app.engine.extract

/**
 * Fixes words the scan reader was unsure of by snapping them to the nearest known word: first the words
 * read clearly elsewhere in the same document, then common document words ("Customner:" → "Customer:",
 * "0ue" → "Due"). Only a single clear winner within one or two edits is taken. Numbers, amounts, dates and
 * IDs are never changed: a wrong digit must stay visible as unclear rather than be "corrected".
 */
object OcrRepair {
    fun repair(words: List<OcrWord>): List<OcrWord> {
        val vocab = HashMap<String, Int>()
        for (w in words) if (w.confidence >= OcrPages.UNCLEAR) core(w.text)?.let { c -> if (c.all { it.isLetter() }) vocab[c.lowercase()] = (vocab[c.lowercase()] ?: 0) + 1 }
        for (c in DOC_WORDS) vocab.putIfAbsent(c, 0)
        // A lone "|" is a table rule or a separator the reader turned into a character: it carries no text and would
        // split a line into cells.
        return words.filter { it.text.trim() !in setOf("|", "||", "¦") }.map { w -> if (w.confidence >= OcrPages.UNCLEAR) w else fix(w, vocab)?.let { w.copy(text = it) } ?: w }
    }

    private fun fix(w: OcrWord, vocab: Map<String, Int>): String? {
        val m = SPLIT.matchEntire(w.text) ?: return null
        val (pre, body, post) = m.destructured
        val digits = body.count { it.isDigit() }
        // Only words: at most one digit that OCR often confuses with a letter (0/O, 1/l, 5/S, 8/B).
        if (body.length < 3 || digits > 1 || digits == 1 && body.none { it.isLetter() } || body.any { it.isDigit() && it !in "0158" }) return null
        val low = body.lowercase().map { CONFUSED[it] ?: it }.joinToString("")
        if (low in vocab && digits == 0) return null
        if (low in vocab) return pre + keepCase(body, low) + post
        val maxD = if (low.length >= 8) 2 else 1
        var best: String? = null; var bestD = Int.MAX_VALUE; var bestF = -1; var tie = false
        for ((c, f) in vocab) {
            if (kotlin.math.abs(c.length - low.length) > maxD) continue
            val d = distance(low, c, maxD)
            if (d > maxD) continue
            when {
                d < bestD || d == bestD && f > bestF -> { best = c; bestD = d; bestF = f; tie = false }
                d == bestD && f == bestF -> tie = true
            }
        }
        return best?.takeIf { !tie }?.let { pre + keepCase(body, it) + post }
    }

    /** Optimal string alignment distance (insert, delete, replace, swap neighbours), stopping early past [cap]. */
    private fun distance(a: String, b: String, cap: Int): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            var rowMin = Int.MAX_VALUE
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
                d[i][j] = v
                rowMin = minOf(rowMin, v)
            }
            if (rowMin > cap) return cap + 1
        }
        return d[a.length][b.length]
    }

    private fun core(t: String) = SPLIT.matchEntire(t)?.groupValues?.get(2)?.takeIf { it.length >= 3 }

    private fun keepCase(original: String, fixed: String) = when {
        original.all { !it.isLetter() || it.isUpperCase() } -> fixed.uppercase()
        original.first().let { it.isUpperCase() || it.isDigit() } -> fixed.replaceFirstChar { it.uppercase() }
        else -> fixed
    }

    private val SPLIT = Regex("""^([^\p{L}\d]*)([\p{L}\d]+)([^\p{L}\d]*)$""")
    private val CONFUSED = mapOf('0' to 'o', '1' to 'l', '5' to 's', '8' to 'b')

    /** Words that label values on everyday documents (receipts, bills, leases, payslips, statements). */
    private val DOC_WORDS = setOf(
        "receipt", "invoice", "bill", "customer", "date", "due", "total", "subtotal", "amount", "item", "items", "quantity", "qty", "price",
        "rate", "tax", "discount", "paid", "payment", "balance", "deposit", "rent", "tenant", "landlord", "lease", "address", "phone",
        "mobile", "email", "account", "number", "name", "signature", "period", "month", "salary", "employee", "basic", "gross", "net",
        "deductions", "allowance", "statement", "opening", "closing", "credit", "debit", "description", "reference", "from", "to",
        "goods", "sold", "exchanged", "within", "days", "with", "this", "store", "cash", "card", "change", "thank", "you", "warranty",
    )
}
