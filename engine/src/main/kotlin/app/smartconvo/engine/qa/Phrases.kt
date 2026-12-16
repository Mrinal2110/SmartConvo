package app.smartconvo.engine.qa

/**
 * People ask any way they like. Before routing, everyday English and Hinglish wording becomes the plain
 * question the router understands:
 *   "hey, can you tell me how many seats the cafe has"  → "how many seats the cafe has"
 *   "day pass price?"                                   → "how much is the day pass?"
 *   "when's it opening"                                 → "when will it open"
 *   "sick leave kitni milti hai?"                       → "how much sick leave do I get?"
 *   "payment kab tak karni hai"                         → "when is the payment due"
 * Only listed patterns change; everything else is kept as typed.
 */
object Phrases {
    private fun r(p: String) = Regex("(?i)$p")

    /** English: politeness, contractions, terse noun questions, common paraphrases. Always applied. */
    private val ENGLISH: List<Pair<Regex, String>> = listOf(
        r("^\\s*(?:hey|hi|hello|ok|okay|so|um+|uh+|yo)\\b[,!.]?\\s+") to "",
        // Coming back to an earlier topic: "ok, back to his current job. when did he start?" → "when did he start for his current job?"
        r("^\\s*(?:(?:ok|okay|so|right|alright)[,!.]?\\s+)?(?:(?:going|coming|let's go|lets go|let us go|getting)\\s+)?back to ([^,.?;]{2,40})[,.;:]\\s*(.+?)\\s*([?.!]*)$") to "$2 for $1$3",
        // "what was the day pass price again?" → "how much is the day pass?"
        r("\\s+again\\s*([?.!]*)\\s*$") to "$1",
        r("\\bwhat (?:was|is) the ([\\w ]{2,30}?) (?:price|cost)\\b") to "how much is the $1",
        r("^\\s*(?:(?:can|could|would|will) you\\s+(?:please\\s+)?(?:tell me|let me know|check|find out|say)|please tell me|tell me|i(?:'d| would) like to know|i want(?:ed)? to know|i wanna know|do you know|any idea|kindly tell me)\\b[,:]?\\s*(?=(?:what|how|who|whom|when|where|which|why|whether|if|is|are|was|were|does|do|did|can|will)\\b)") to "",
        r("^\\s*(?:please|pls|plz|kindly)\\s+") to "",
        r("\\s*\\b(?:please|pls|plz|thanks|thank you)\\s*([?.!]*)\\s*$") to "$1",
        r("\\bwhat's\\b") to "what is", r("\\bwhen's\\b") to "when is", r("\\bwhere's\\b") to "where is",
        r("\\bwho's\\b") to "who is", r("\\bhow's\\b") to "how is", r("\\bwhat're\\b") to "what are",
        r("\\b(did|do|does|is|are|was|were|could|should|would|can)n't\\b") to "$1 not",
        r("\\bwhats\\b") to "what is", r("\\bwhos\\b") to "who is", r("\\bwheres\\b") to "where is",
        // "when is it opening" → "when will it open"
        r("\\bwhen (?:is|are) (it|they|the [\\w ]{1,30}?) (?:opening|launching|starting)\\b") to "when will $1 open",
        // A policy, act or rule "starts" on the date it takes effect.
        r("\\bwhen (?:does|did|will) (the (?:policy|rule|rules|act|law|scheme|notice|(?:late |new |revised )?(?:fee|fees|charge|charges|rate|rates|rent|price|prices|interest|tax|penalty|discount|offer|tariff))) (?:start|begin|commence|apply)\\b") to "when does $1 take effect",
        r("\\bwho (?:to|should i|do i|can i) (contact|call|email|ask|write to|reach)\\b") to "who do I $1",
        r("\\bhow much (?:do|should|would) i (?:owe|have to pay|need to pay|pay)\\b|\\bhow much (?:is|am i) owed\\b|\\bwhat do i owe\\b") to "what is the total due",
        r("\\b(?:carry|roll) over\\b") to "carry forward",
        // "128GB", "5000mAh": a number glued to its unit is a size, not a code to look up.
        r("\\b(\\d+(?:\\.\\d+)?)(gb|tb|mb|mah|ghz|mhz|hz|mm|cm|km|kg|kwh|kw|mp|rpm|inch|inches)\\b") to "$1 $2",
        // "how much money do they need / are they raising" asks for the funding.
        r("\\bhow much (?:money|capital|cash|investment)\\b(?=[\\w ]{0,30}\\b(?:need|needs|want|wants|require|requires|raise|raising|ask|asking|seek|seeking)\\b)") to "how much funding",
        r("\\bhow much (?:are|is) (they|it|the company|the startup|the founders?) (?:raising|asking for|seeking)\\b") to "how much funding does $1 need",
        r("\\b(?:i|you) (?:did not|didn't|never) use(?:d)?\\b") to "unused",
        // "and how fast does it charge": a follow-up opener before a full question.
        r("^\\s*(?:and|also|then|ok and)\\s+(?=(?:what|how|who|whom|when|where|which|is|are|was|were|does|do|did|can|will)\\b)") to "",
        // Payslip shorthand.
        r("\\bhra\\b") to "house rent allowance", r("\\bpf\\b|\\bepf\\b") to "provident fund", r("\\btds\\b") to "income tax",
        // Chat shorthand.
        r("\\btxns?\\b|\\btrxns?\\b|\\btrans\\b") to "transactions", r("\\bwat\\b|\\bwht\\b") to "what", r("\\bbal\\b") to "balance",
        r("^\\s*(?:no\\.?|number|num) of ([\\p{L}][\\p{L} ]{1,30}?)\\s*([?.!]*)\\s*$") to "how many $1$2",
        // Money in a statement: "how much went out" = spent; "how many times did I order from Swiggy" = payments to it.
        r("\\bhow much (?:money )?(?:went|goes|has gone|got) out\\b") to "how much did I spend",
        r("\\bhow many times did i (?:order|buy|pay|shop|eat)(?: \\w+)? (?:from|at|on|to) (.+?)\\s*([?.!]*)\\s*$") to "how many $1 payments$2",
        r("^\\s*did i (?:get|receive) (?:a |my |the |any )?(salary|interest|refund|cashback|bonus)\\b.*?([?.!]*)\\s*$") to "$1 credited$2",
        // Bills: everyday names for the total, the number and the issue date.
        // Lab DC-012: "minimum amount due" names its own field; only an unqualified "amount due" means the total.
        r("(?<!\\b(?:minimum|min|previous|past|last|overdue|current|unpaid|outstanding|remaining) )\\b(?:amount|sum|balance) (?:payable|due|to (?:be )?paid|to pay)\\b|\\b(?:payable|net) amount\\b") to "total amount",
        r("\\bbill (?:no\\.?|number|#)") to "invoice number",
        r("^\\s*when was (?:it|this|the (?:invoice|bill|receipt)) (?:issued|raised|made|generated|created|dated|billed)\\s*([?.!]*)\\s*$") to "what is the invoice date$1",
        // "exchange policy", "refund rules": the policy word itself is rarely written next to the rule.
        r("^\\s*(?:what is (?:the|your) )?(return|refund|exchange|cancellation|warranty|delivery|shipping)s? (?:policy|policies|rules?|terms)\\s*([?.!]*)\\s*$") to "can I $1$2",
        // "what if I damage an interior door" = the charge for it.
        r("^\\s*what (?:if|happens if) i (?:damage|break|lose|stain|crack|scratch) (?:an?|the|my|any) (.+?)\\s*([?.!]*)\\s*$") to "$1 charge$2",
    ).map { (re, to) -> re to to }

    /** "day pass price?", "gst amount": a bare noun phrase ending in a price word is asking how much. */
    private val TERSE_PRICE = r("^\\s*(?!(?:what|how|who|when|where|which|is|are|does|do|can|did)\\b)([\\p{L}\\d][\\p{L}\\d .&'’-]{1,40}?)\\s+(?:price|cost|costs|rate|fee|fees|charge|charges|amount)\\s*([?.!]*)\\s*$")

    /** Hinglish sentences whose question word comes last: reorder to English. Tried before word rules. */
    private val HINGLISH_SENTENCES: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        r("^(.+?)\\s+kitne (?:ka|ki|ke) (?:hai|hain|he|h)\\s*\\??$") to { m -> "how much is ${m.groupValues[1]}?" },
        r("^(.+?)\\s+(?:kitna|kitni|kitne) (?:milta|milti|milte|milega|milegi) (?:hai|hain|he|h)?\\s*\\??$") to { m -> "how much ${m.groupValues[1]} do I get?" },
        r("^(.+?)\\s+(?:kab tak) (?:karni|karna|karne|deni|dena|bharni|bharna) (?:hai|hain|he|h)?\\s*\\??$") to { m -> "when is the ${m.groupValues[1]} due?" },
        r("^(.+?)\\s+kab tak (?:hai|hain|he|h)?\\s*\\??$") to { m -> "until when is ${m.groupValues[1]}?" },
        r("^(.+?)\\s+(?:kahan|kaha) (?:hai|hain|he|h)\\s*\\??$") to { m -> "where is ${m.groupValues[1]}?" },
        r("^(.+?)\\s+kaise (?:kare|karein|karen|karu|karun|karna hai|karte hain|kar sakte hain)\\s*\\??$") to { m -> "how do I ${m.groupValues[1]}?" },
        r("^(.+?)\\s+(?:kya|kia) (?:hai|hain|he|h)\\s*\\??$") to { m -> val x = m.groupValues[1].trim(); if (x.endsWith("s") && !x.endsWith("ss")) "what are $x?" else "what is $x?" },
        r("^(.+?)\\s+kaun (?:hai|hain|he|h)\\s*\\??$") to { m -> "who is ${m.groupValues[1]}?" },
        r("^(.+?)\\s+kab (?:hai|hain|he|h|tha|thi|the)\\s*\\??$") to { m -> "when was ${m.groupValues[1]}?" },
    )

    private val HINGLISH_WORDS: List<Pair<Regex, String>> = listOf(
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
        "milta hai|milti hai|milega|milegi|milte hain" to "get",
        "saal mein|saal me|salana|har saal" to "annual",
        "mahine mein|mahine me|har mahine" to "per month",
        "chhutti|chutti|chhuttiyan|chuttiyan|chhutiyan" to "leave",
        "uski|uska|uske|unki|unka|unke" to "his",
        "meri|mera|mere" to "my",
        "baad" to "after",
        "pehle" to "before",
        "kiraya" to "rent",
        "naam" to "name",
        "pata" to "address",
        "paisa|paise" to "money",
        "batao|bataiye|bolo" to "tell me",
        "mein" to "in",
        "tha|thi" to "",
        "ka|ki|ke|ko" to "",
        "hai|hain|he" to "",
    ).map { (from, to) -> Regex("(?i)\\b(?:$from)\\b") to to }

    private val HINGLISH_HINT = Regex("(?i)\\b(?:kitne|kitna|kitni|kya|kia|kab|kahan|kaha|kaun|kon|kaise|milta|milti|milega|batao|kiraya|hai|hain|chhutti|chutti|uski|uska|mein|tha)\\b")

    /** Hinglish words left alone by spelling correction. */
    val HINGLISH_VOCAB: Set<String> = setOf("kitne", "kitna", "kitni", "kya", "kab", "kahan", "kaha", "kaun", "kon", "kaise", "hai", "hain", "milta", "milti", "mein", "tak", "karni", "karna")

    fun normalize(q: String): String {
        var t = q.trim()
        if (HINGLISH_HINT.containsMatchIn(t)) {
            for ((re, f) in HINGLISH_SENTENCES) { val m = re.find(t); if (m != null) { t = f(m); break } }
            for ((re, to) in HINGLISH_WORDS) t = re.replace(t, to)
        }
        for ((re, to) in ENGLISH) t = re.replace(t, to)
        TERSE_PRICE.find(t)?.let { m -> t = "how much is the ${m.groupValues[1].trim()}${m.groupValues[2].ifEmpty { "?" }}" }
        return t.replace(Regex("\\s+"), " ").trim().ifEmpty { q.trim() }
    }
}
