package app.smartconvo.engine.qa

/**
 * Builds a short, proper sentence from an extracted answer, so a reply reads like a colleague
 * answering ("A day pass is ₹500.") rather than a pasted slide row ("Co-working day pass ₹500 Seat,
 * Wi-Fi…"). Only fixed English patterns over the question are used, never a generative model. The
 * answer words always come from the document; the source line stays available as evidence.
 */
object Phrasing {
    private const val MONEY = "(?:₹|Rs\\.?\\s?|INR\\s?|\\$|€|£)\\s?\\d[\\d,]*(?:\\.\\d+)?(?:\\s?[–-]\\s?\\d[\\d,]*)?(?:\\s?(?:L|Cr|lakh|crore|k)\\b)?(?:\\s?/\\s?(?:month|hour|day|year|person))?"
    private val MONEY_RE = Regex(MONEY)
    private val FROM_MONEY = Regex("\\bfrom\\s+$MONEY", RegexOption.IGNORE_CASE)

    /** Template leftovers such as "[__% for ₹__]", "[email]", "[phone]" or "[Name — role]". */
    private val PLACEHOLDER = Regex("\\[[^\\]\\[]*(?:__|…|\\.\\.\\.|email|phone|name|address|tbd|xx)[^\\]\\[]*]|\\[\\s*[a-z ]{1,15}\\s*]", RegexOption.IGNORE_CASE)

    /** Removes template placeholders and the separators they leave behind. */
    fun clean(text: String): String {
        var t = text
        repeat(2) { t = PLACEHOLDER.replace(t, " ") } // nested "[a [__% for ₹__] b]"
        t = t.replace(Regex("\\s*·\\s*(?=·|$)"), "").replace(Regex("^\\s*·\\s*"), "")
        t = t.replace(Regex("[\\[\\]]"), " ")
        return t.replace(Regex("[ \\t]+"), " ").replace(Regex("\\s+([,.;:])"), "$1").trim().trimEnd('·', ' ')
    }

    /** A complete sentence is shown as is; a table row or slide fragment is not. */
    fun isCleanSentence(s: String): Boolean {
        val t = s.trim()
        return t.length in 12..400 && t.last() in ".!?" && t.split(' ').size >= 4 && '·' !in t && '|' !in t
    }

    /**
     * The answer words inside a fragment when no answer model ran: the price for "how much", the
     * counted number for "how many seats", the name heading a "Abhi · Founder" line for "who".
     */
    fun answerIn(question: String, fragment: String): String? {
        val q = question.lowercase()
        val f = clean(fragment)
        Regex("how many (\\w+)").find(q)?.let { m ->
            val noun = m.groupValues[1]
            val stem = noun.trimEnd('s')
            Regex("(~|about |around |over |up to )?(\\d[\\d,]*\\+?)\\s+($stem\\w*)", RegexOption.IGNORE_CASE).find(f)?.let { n ->
                val approx = if (n.groupValues[1].isNotBlank()) "about " else ""
                return "$approx${n.groupValues[2]} ${n.groupValues[3]}"
            }
            return null
        }
        if (Regex("\\b(how much|price|cost|costs|fee|charge|rent)\\b").containsMatchIn(q)) {
            if (isCleanSentence(f)) return null
            FROM_MONEY.find(f)?.let { return it.value.replaceFirstChar { c -> c.lowercase() } }
            return MONEY_RE.find(f)?.value
        }
        // "When will it open?" over a slide row: the time phrase only ("~28 weeks after funding").
        if (Regex("^(and |so )?when\\b").containsMatchIn(q) && !isCleanSentence(f)) {
            Regex("(?:~\\s?|about |around |within |in )?\\d+\\s+(?:days?|weeks?|months?|years?)(?:\\s+(?:after|from|of)\\s+[a-z]+)?", RegexOption.IGNORE_CASE)
                .find(f)?.let { return it.value.trim() }
        }
        if (Regex("^(and |so )?who\\b").containsMatchIn(q) && '·' in fragment) {
            val first = clean(fragment).split('·').first().trim()
            if (first.split(' ').size in 1..3 && first.first().isUpperCase() && first.none(Char::isDigit)) return first
        }
        return null
    }

    /** A sentence built around [answer] from the question's own words, or null when no pattern fits. */
    fun sentence(question: String, answer: String): String? {
        val q = question.trim().trimEnd('?', '.', '!', ' ')
        val a = answer.trim().trimEnd('.', ',', ';').replace(Regex("^~\\s*"), "about ")
        if (a.isEmpty()) return null
        fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
        Regex("^how much (is|are|does|do) (.+?)(?: cost)?$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            val verb = when (m.groupValues[1].lowercase()) { "are", "do" -> "are"; else -> "is" }
            return "${cap(m.groupValues[2])} $verb $a."
        }
        Regex("^how many (\\w+) (?:does|do|did|can) (.+?) (?:have|hold|seat|fit)$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            val noun = m.groupValues[1]
            val count = if (Regex("\\b${noun.trimEnd('s')}", RegexOption.IGNORE_CASE).containsMatchIn(a)) a else "$a $noun"
            val has = if (m.groupValues[2].lowercase() in setOf("i", "you", "we", "they")) "have" else "has"
            return "${cap(m.groupValues[2])} $has $count."
        }
        Regex("^who (?:is|was|are) (the .+)$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            if (a.split(' ').size <= 6) return "${cap(m.groupValues[1])} is $a."
        }
        Regex("^what(?: is|'s) (the .+)$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            if (a.split(' ').size <= 5) return "${cap(m.groupValues[1])} is $a."
        }
        Regex("^what time (?:do|does) (.+?) (run|start|open|close|begin|end|finish)$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            val from = if (Regex("\\d.*\\bto\\b").containsMatchIn(a) && !a.lowercase().startsWith("from")) "from " else ""
            val verb = m.groupValues[2].lowercase().let { v -> if (m.groupValues[1].lowercase() in setOf("it", "the café", "the shop") || !m.groupValues[1].endsWith("s")) v + "s" else v }
            return "${cap(m.groupValues[1])} $verb $from$a."
        }
        Regex("^when (?:will|does|do|is|would) (.+?) (open|start|launch|begin|go live)$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            if (!Regex("\\b(day|week|month|year|quarter)s?\\b", RegexOption.IGNORE_CASE).containsMatchIn(a) && !a.any(Char::isDigit)) return null
            val who = if (m.groupValues[1].lowercase() == "it") "It" else cap(m.groupValues[1])
            val body = a.replace(Regex("^(open|opens|opening)\\s+", RegexOption.IGNORE_CASE), "")
            val lead = if (Regex("^(in|on|by|from|after|within|before|until)\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)) "" else "in "
            val verb = if (m.groupValues[2].lowercase() == "go live") "goes live" else m.groupValues[2].lowercase() + "s"
            return "$who $verb $lead$body."
        }
        return null
    }

    /** "Is there parking?" over "Parking 6 cars, 30 bikes" → "Yes, there's parking for 6 cars and 30 bikes." */
    fun thereIs(question: String, fragment: String): String? {
        val m = Regex("^(?:is|are) there (?:an? |any )?(.+?)\\??$", RegexOption.IGNORE_CASE).find(question.trim()) ?: return null
        val thing = m.groupValues[1].trim()
        val f = clean(fragment)
        if (!f.lowercase().startsWith(thing.lowercase())) return null
        val detail = f.substring(thing.length).trim().trimStart(':', '-', '–', ' ').trimEnd('.')
        if (detail.isEmpty()) return "Yes, there's $thing."
        val parts = detail.split(Regex("\\s*,\\s*")).filter { it.isNotBlank() }
        val joined = if (parts.size > 1) parts.dropLast(1).joinToString(", ") + " and " + parts.last() else detail
        val lead = if (joined.first().isDigit()) "for " else "("
        return "Yes, there's ${thing.lowercase()} $lead$joined${if (lead == "(") ")" else ""}."
    }

    /** "Co-working day pass ₹500 Seat, Wi-Fi, coffee" → "Co-working day pass: ₹500 (seat, Wi-Fi, coffee)". */
    fun priceLine(line: String): String? {
        val t = clean(line)
        val m = FROM_MONEY.find(t) ?: MONEY_RE.find(t) ?: return null
        val name = t.substring(0, m.range.first).trim().trimEnd(':', '-', '–')
        if (name.isEmpty()) return null
        val rest = t.substring(m.range.last + 1).trim().trimStart(',', '-', '–').trim()
        val what = if (rest.isEmpty()) "" else " (" + rest.replaceFirstChar { c -> if (rest.length > 1 && rest[1].isLowerCase()) c.lowercase() else c.toString() } + ")"
        return "$name: ${m.value.replaceFirstChar { it.lowercase() }}$what"
    }

    /** A header row ("Product Price What's included") or page footer ("Café · 9 · Prices exclude GST"). */
    fun isTableChrome(line: String): Boolean {
        val t = line.trim()
        if (Regex("·\\s*\\d+\\s*·").containsMatchIn(t)) return true
        val words = t.split(' ').filter { it.isNotBlank() }
        return words.size <= 4 && t.none { it in ",.!?:;" || it.isDigit() }
    }

    /** Pulls up to [n] prices out of text, as written. */
    fun prices(text: String, n: Int = 3): List<String> = MONEY_RE.findAll(clean(text)).map { it.value }.distinct().take(n).toList()
}
