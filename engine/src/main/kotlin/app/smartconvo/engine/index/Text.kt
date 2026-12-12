package app.smartconvo.engine.index

import java.text.Normalizer

/** Normalization used only for *locating* candidates. Displayed values always come from the original span. */
object Text {
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")

    val STOPWORDS = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "been", "of", "for", "to", "in", "on", "at", "by",
        "and", "or", "what", "whats", "what's", "which", "who", "whom", "when", "where", "how", "does", "do", "did",
        "can", "could", "should", "would", "will", "doe", "i", "me", "my", "we", "our", "you", "your", "it", "its", "this",
        "that", "these", "those", "he", "she", "his", "her", "him", "they", "their", "them", "about", "with", "from",
        "as", "tell", "please", "there", "any", "has", "have", "had", "get", "gets", "much", "many", "s",
        "also", "then", "than", "if", "into", "per", "use", "say", "says", "find", "give", "show", "know",
        "mean", "meant", "asked", "ask", "said", "told", "no", "not", "yes", "ok", "okay", "hey", "hi", "assistant", "number", "value", "listed",
    )

    private val MARKS = Regex("\\p{Mn}+")

    /** Lowercase, compatibility forms folded and accents dropped, so "Café" and "cafe" are the same word. */
    fun normalize(s: String): String =
        Normalizer.normalize(MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), ""), Normalizer.Form.NFC).lowercase()
            .replace('’', '\'').replace('–', '-').replace('—', '-')

    fun tokens(s: String): List<String> =
        expandShortForms(normalize(s)).split(SPLIT).filter { it.isNotEmpty() }.map(::stem)

    /**
     * Common written short forms read as their words for matching, in documents and questions alike
     * ("w.e.f." → "with effect from", "qty" → "quantity", "128GB" → "128 gb"). Short forms a document
     * defines itself are handled where the question is answered; unknown ones are left as written.
     */
    private val SHORT_FORMS = listOf(
        Regex("\\bw\\.?\\s?e\\.?\\s?f\\.?(?=\\s|$|[,;:])") to " with effect from effective ",
        Regex("\\bqty\\b\\.?") to " quantity ",
        Regex("\\bapprox\\b\\.?") to " approximately ",
        Regex("\\bp\\.\\s?a\\.") to " per annum yearly ",
        Regex("\\bdob\\b") to " date of birth ",
        Regex("(\\d)(gb|tb|mb|mah|ghz|mhz|hz|mm|cm|km|kg|kwh|kw|mp|rpm)\\b") to "$1 $2",
    )
    private fun expandShortForms(s: String): String { var t = s; for ((re, to) in SHORT_FORMS) t = re.replace(t, to); return t }

    fun contentTokens(s: String): List<String> = tokens(s).filter { (it !in STOPWORDS && it.length > 1) || it.any(Char::isDigit) }

    fun stem(t: String): String = when {
        t.length > 4 && (t.endsWith("ies") || t.endsWith("ied")) -> t.dropLast(3) + "y"
        // "encashed" → "encash", "carried" → "carry" (above); short words such as "based" or "speed" stay as they are.
        // British doubling: "travelled", "cancelled" → "travel", "cancel" ("spelled" stays "spell").
        t.length > 7 && t.endsWith("lled") && t[t.length - 5] == 'e' -> t.dropLast(3)
        t.length > 5 && t.endsWith("ed") && !t.endsWith("eed") -> t.dropLast(2)
        t.length > 3 && t.endsWith("es") && (t.endsWith("sses") || t.endsWith("ches") || t.endsWith("shes") || t.endsWith("xes")) -> t.dropLast(2)
        t.length > 3 && t.endsWith("s") && !t.endsWith("ss") && !t.endsWith("us") && !t.endsWith("is") -> t.dropLast(1)
        else -> t
    }

    /** "PROFESSIONAL EXPERIENCE", "CORE SKILLS": a short all-caps line without digits. */
    fun isSectionTitle(t: String): Boolean {
        val s = t.trim().trimEnd(':')
        val letters = s.filter { it.isLetter() }
        return letters.length >= 3 && s.length <= 40 && letters.all { it.isUpperCase() } && s.none { it.isDigit() } && s.split(' ').size <= 5
    }

    /** True when [phrase] appears in [text] as whole normalized words. */
    fun containsPhrase(text: String, phrase: String): Boolean {
        val tt = tokens(text)
        val pt = tokens(phrase)
        if (pt.isEmpty() || pt.size > tt.size) return false
        for (i in 0..tt.size - pt.size) if (tt.subList(i, i + pt.size) == pt) return true
        return false
    }

    /** Splits a block into sentences, returning [start, end) character offsets into the original text. */
    fun sentences(text: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val boundary = (c == '.' || c == '?' || c == '!' || c == '\n' || c == ';') &&
                (i + 1 >= text.length || text[i + 1].isWhitespace()) &&
                !(c == '.' && i > 0 && text[i - 1].isDigit() && i + 1 < text.length && text[i + 1].isDigit())
            if (boundary) {
                addTrimmed(text, start, i + (if (c == '\n') 0 else 1), out)
                start = i + 1
            }
            i++
        }
        addTrimmed(text, start, text.length, out)
        return out
    }

    private fun addTrimmed(text: String, s0: Int, e0: Int, out: MutableList<IntRange>) {
        var s = s0; var e = e0
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (e - s >= 2) out += s until e
    }
}

/** Synonym groups that connect everyday question words to document field labels. */
object Synonyms {
    private val groups: List<Pair<String, Set<String>>> = listOf(
        "date of birth" to setOf("born", "birth", "birthday", "dob", "birthdate"),
        "employee ID" to setOf("id", "identifier", "emp", "empid", "employee", "staff"),
        "serial number" to setOf("serial", "sn", "s/n"),
        "address" to setOf("address", "live", "lives", "residence", "resides", "location"),
        "phone number" to setOf("phone", "mobile", "telephone", "tel", "contact", "cell"),
        "email" to setOf("email", "mail", "e-mail"),
        "leave" to setOf("leave", "holiday", "vacation", "off", "pto"),
        "salary" to setOf("salary", "pay", "wage", "ctc", "compensation"),
        "warranty" to setOf("warranty", "guarantee", "coverage", "covered"),
        "temperature" to setOf("temperature", "temp", "hot", "cold", "heat"),
        "price" to setOf("price", "cost", "mrp", "rate", "costs"),
        "effective date" to setOf("effective", "effect", "commence", "commences", "commencement"),
        "date of joining" to setOf("joined", "joining", "join", "hired", "hire", "start", "started", "tenure"),
        "expiry" to setOf("expiry", "expire", "expires", "expiration", "valid", "until", "end", "ends"),
        "department" to setOf("department", "dept", "team", "division"),
        "designation" to setOf("designation", "role", "title", "position", "job"),
        "model" to setOf("model", "variant"),
        "notice" to setOf("advance", "early", "earlier", "beforehand", "notice", "prior"),
        "voltage" to setOf("voltage", "volt", "volts", "v"),
        "weight" to setOf("weight", "weigh", "weighs", "heavy"),
        "purchase date" to setOf("purchase", "purchased", "bought", "buy"),
        "manager" to setOf("manager", "supervisor", "boss", "report", "reports"),
        "capacity" to setOf("capacity", "load", "max", "maximum", "limit"),
        "sku" to setOf("sku", "code"),
        "skills" to setOf("skill", "skills", "skillset", "expertise", "tools", "technologies", "tech", "stack"),
        "reference" to setOf("reference", "ref", "refno"),
        "charging" to setOf("charging", "charge", "charger", "charges"),
        "thickness" to setOf("thickness", "thick", "depth", "slim"),
        "height" to setOf("height", "tall", "high"),
        "width" to setOf("width", "wide", "breadth"),
        "waterproof" to setOf("waterproof", "water", "dust", "ip67", "ip68", "splash", "resistant", "resistance"),
        "speed" to setOf("speed", "fast", "rpm", "spin", "spins"),
        "include" to setOf("include", "includ", "included", "includes", "come", "comes", "bundled"),
        "funding" to setOf("funding", "fund", "funds", "ask", "raise", "raising", "investment", "capital"),
        "database" to setOf("database", "databases", "db", "sql", "bigquery", "mysql", "postgresql", "postgres", "oracle", "mongodb", "snowflake"),
        "tenant" to setOf("tenant", "tenants", "resident", "residents", "occupant", "occupants", "lessee", "renter", "people"),
        "landlord" to setOf("landlord", "lessor", "owner", "management"),
        "formula" to setOf("formula", "calculate", "calculated", "calculation", "computed", "compute"),
        "resignation" to setOf("resign", "resigns", "resigned", "resignation", "quit"),
        "late" to setOf("late", "delay", "delayed", "overdue"),
        "penalty" to setOf("penalty", "penalties", "punishment", "punishable", "fine"),
        "death" to setOf("die", "dies", "died", "death", "dead", "deceased"),
        "eligible" to setOf("eligible", "eligibility", "qualify", "entitled"),
        "duty" to setOf("duty", "duties", "responsibility", "responsibilities", "task", "tasks"),
        "education" to setOf("education", "study", "studied", "degree", "degrees", "university", "college", "school", "qualification", "qualifications", "graduate", "graduated"),
    )

    private val index: Map<String, Set<String>> = buildMap {
        for ((_, words) in groups) {
            val stems = words.map { Text.stem(Text.normalize(it)) }.toSet()
            for (w in stems) put(w, (get(w) ?: emptySet()) + stems)
        }
    }

    fun expand(token: String): Set<String> = (index[token] ?: emptySet()) + token

    /** A readable name for a field the user asked about, used when the field is missing. */
    fun canonicalFor(tokens: Collection<String>): String? {
        for ((name, words) in groups) {
            val stems = words.map { Text.stem(Text.normalize(it)) }
            if (tokens.any { it in stems }) return name
        }
        return null
    }

    val isFieldWord: (String) -> Boolean = { t -> index.containsKey(t) }
}
