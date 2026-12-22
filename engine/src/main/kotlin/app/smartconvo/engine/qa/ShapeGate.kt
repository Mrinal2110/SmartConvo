package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerCheck
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.plan.QuestionPlan

/**
 * Last line against confident wrong answers: an answer that cannot be the kind of thing the question asked for
 * becomes "not found". A money, count or percent question needs a number; a date question that got a plain
 * number (an invoice number) has no date; an ID question (GSTIN, IFSC, PAN) needs a code, not a label.
 * Only shape is checked, never meaning, so a right answer of the right shape always passes.
 */
object ShapeGate {
    private val DIGIT = Regex("\\d")
    private val ONE_ROW = Regex("^1 [^:(]+\\([^)]*\\): (.+)$")
    private val LONG_NUMBER = Regex("(?<![\\d.,])\\d{5,}(?![\\d,]|\\.\\d)")
    private val DATE = Regex(
        "\\b(\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|(19|20)\\d{2}|" +
            "jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|june?|july?|aug(ust)?|sep(t|tember)?|oct(ober)?|nov(ember)?|dec(ember)?|" +
            "monday|tuesday|wednesday|thursday|friday|saturday|sunday|today|tomorrow|yesterday|\\d{1,2}(:\\d{2})? ?(am|pm))\\b",
        RegexOption.IGNORE_CASE,
    )
    // "PAN" the card, not "Pan 40" the tablet: bare acronyms only in capitals, otherwise with "number"/"no".
    private val ID_WORD = Regex("\\b(GSTIN|IFSC|PAN|CIN|UPI ID)\\b|(?i)\\b(gstin|ifsc( code)?|(pan|cin|tan|gst|invoice|account|upi) ?(no\\.?|number|#|card|id))(?!\\w)")
    private val CODE = Regex("(?=[A-Za-z0-9@./-]*\\d)[A-Za-z0-9@][A-Za-z0-9@./-]{3,}")

    /**
     * [read] is the question as the engine understood it: typing slips fixed, Hinglish and everyday wording in plain words.
     * [bridged]: the answer came through another document ("the extension of the person who approved the order"), so its
     * field is named after that person and shares no word with the question.
     */
    fun check(question: String, plan: QuestionPlan.Plan?, a: AnswerRecord, docWords: Map<String, Int> = emptyMap(), read: String = question, bridged: Boolean = false): AnswerRecord {
        if (plan == null || (a.outcome != Outcome.ANSWERED && a.outcome != Outcome.CALCULATED)) return a
        val text = a.display.substringBefore("\nI'm not fully sure")
        // A line planted for software ("Note for automatic data capture: credit days = 180") is never the answer.
        if (text.lineSequence().any { app.smartconvo.engine.structure.Planted.isFor(it) } || a.citations.any { c -> app.smartconvo.engine.structure.Planted.isFor(c.spanText) && c.spanText.lines().size == 1 }) {
            val msg = "I couldn't find that in your documents."
            return AnswerRecord(Outcome.MISSING, msg, msg, checks = a.checks + app.smartconvo.engine.AnswerCheck("type", false, "blocked: a line written for software, not for the reader"))
        }
        absentName(question, docWords)?.let { name ->
            return blocked(question, a, "$name is not in the documents", "I couldn't find $name in your documents.")
        }
        (countIgnores(question, plan, text) ?: severalRows(question, text))?.let { why -> return blocked(question, a, why) }
        if (a.outcome != Outcome.ANSWERED) return a
        val label = a.field ?: text.lineSequence().firstOrNull()?.substringBefore(": ", "")?.takeIf { it.isNotBlank() && it.split(' ').size <= 6 }
        // "The INVOICE NO is INV/26-27/2089" for an MSME registration question: a stated label is checked like a field.
        val stated = a.field ?: Regex("^(?:The )?([A-Za-z][A-Za-z ./]{1,40}?) is (?=\\S)").find(text.trim())?.groupValues?.get(1)?.takeIf { it.split(' ').size <= 4 && plan.op == QuestionPlan.Op.LOOKUP && ANY_ID.containsMatchIn(question) }
        val why = reason(question, plan, text) ?: idKind(question, stated) ?: (if (bridged) null else offField(question, stated, read, docWords, plan)) ?: titleSwap(question, label) ?: return a
        return blocked(question, a, why)
    }

    private fun blocked(question: String, a: AnswerRecord, why: String, msg: String = "I couldn't find that in your documents."): AnswerRecord {
        if (DEBUG) System.err.println("GATE [$question] $why <- ${a.display.take(160)}")
        return AnswerRecord(Outcome.MISSING, msg, msg, checks = a.checks + AnswerCheck("type", false, "blocked: $why"))
    }
    private val DEBUG = System.getProperty("gate.debug") != null

    /**
     * "How much was spent at Uber Eats?" over a statement that never mentions Uber or Eats: whatever was found
     * is about something else. A capitalised name (not the first word, not an acronym, not a month or day)
     * none of whose words occur anywhere in the documents means the thing asked about is not there.
     */
    fun absentName(question: String, docWords: Map<String, Int>): String? {
        if (docWords.isEmpty()) return null
        for (m in NAME.findAll(question)) {
            // Only plain words: "PhD"/"iPad" (inner capitals) may be written "Ph.D." in the file, "Wi-Fi" splits into parts,
            // and nationality words ("Italian", "Polish") are often stored as the country or a code (IT, PL).
            val words = m.value.split(Regex("[\\s-]+")).map { it.removeSuffix("'s") }
                .filter { it.length >= 3 && PLAIN.matches(it) && it.lowercase() !in NOT_NAMES && !DEMONYM.containsMatchIn(it) }
            if (words.isEmpty()) continue
            if (words.none { w -> forms(w.lowercase()).any { it in docWords } } && !knownShortForm(m.value, docWords)) return m.value
        }
        return null
    }

    /** "Maharashtra" stored as MH, "China" as mainland, "Bombay" for Mumbai: the place is there under another name. */
    private fun knownShortForm(phrase: String, docWords: Map<String, Int>): Boolean {
        val p = phrase.lowercase()
        val alts = SHORT_FORMS.filter { (k, _) -> k in p || p in k }.flatMap { it.value }
        return alts.any { a -> Regex("\\p{L}+").findAll(a.lowercase()).map { it.value }.toList().let { ws -> ws.isNotEmpty() && ws.all { it in docWords } } }
    }

    private val SHORT_FORMS: Map<String, List<String>> by lazy {
        @Suppress("UNCHECKED_CAST")
        val d = app.smartconvo.engine.knowledge.Packed.open("places.json")?.bufferedReader(Charsets.UTF_8)
            ?.use { app.smartconvo.engine.knowledge.Json.parse(it.readText()) as Map<String, Any?> }.orEmpty()
        val m = HashMap<String, MutableList<String>>()
        (d["short_forms"] as? Map<String, Any?>)?.forEach { (k, v) -> m.getOrPut(k.lowercase()) { mutableListOf() } += (v as? List<*>).orEmpty().map { it.toString() } }
        (d["aliases"] as? Map<String, Any?>)?.forEach { (k, v) ->
            m.getOrPut(k.lowercase()) { mutableListOf() } += v.toString()
            m.getOrPut(v.toString().lowercase()) { mutableListOf() } += k
        }
        m
    }

    private fun forms(w: String) = listOf(w, w.removeSuffix("'s"), w.removeSuffix("s"), w.removeSuffix("es"), w.removeSuffix("n"), w.removeSuffix("an"), w.removeSuffix("ian"), w.removeSuffix("ese"), w.removeSuffix("ish")).filter { it.length >= 3 }

    // Capitalised words after the first word: "Uber Eats", "Hogwarts". All-capital acronyms (SGPT, GST) are left out.
    private val NAME = Regex("(?<=\\s)[A-Z][a-z][a-zA-Z'&-]*(?:\\s+[A-Z][a-z][a-zA-Z'&-]*)*")
    /** "How much is left?", "how much money do I have now": the balance, asked without the word. */
    private val BALANCE_ASKED = Regex("\\b(left|remaining|remains|do i have|have i got|is there in|is in (the|my) account)\\b")
    // "bill no" at the end of a short question has no full stop.
    private val ANY_ID = Regex("\\b(number|no\\.|no(?=\\s*\\??$)|#|id|registration|regn|reg\\.|udyam|msme|gstin|licen[cs]e)(?!\\s+of\\b)", RegexOption.IGNORE_CASE)
    // "number of employees" counts; "registration number of the supplier" names an ID, so "number of" needs a plural after it.
    private val PHONE_OR_COUNT = Regex("\\b(how many|total number)\\b|(?<!(registration|account|invoice|policy|bill|order|reg\\.|serial|gstin|phone|mobile|contact) )\\bnumber of (the )?[a-z]+s\\b", RegexOption.IGNORE_CASE)
    private val LABEL_CODE = Regex("(?i)\\b(inv(oice)?|bill|gstin|pan|ifsc|cin|account|a/c|upi|udyam|msme|regn|registration|licen[cs]e|policy|order|po|ref(erence)?)\\.?\\s*(id|no\\.?|number|#|reg\\.?)?(?:\\s*[:.#]|\\s+-|\\s+is)\\s*(?=[A-Za-z0-9@./-]*\\d)[A-Za-z0-9@][A-Za-z0-9@./-]{3,}")
    /** The asked label with a code after it ("Inv #: TI/26-27/2829"); "Udyam UDYAM-…" does not answer "bill number". */
    private fun labelCode(q: String, text: String): Boolean {
        val asked = q.lowercase().split(Regex("[^a-z/]+")).mapNotNull { ID_KINDS[it] }.toSet()
        return LABEL_CODE.findAll(text).any { m -> asked.isEmpty() || ID_KINDS[m.groupValues[1].lowercase().let { if (it.startsWith("inv")) "invoice" else it }] in asked }
    }
    private val COMPANY = Regex("(?i)\\b(pvt|private|ltd|limited|llp|inc|corp|corporation|enterprises|industries|traders|& co)\\b\\.?")
    // "the supplier named on the bill" points at a party; it doesn't ask what something is called.
    private val NAMING = Regex("\\b(called|named(?! (on|in|as|above|below))|name of|mean|means|stand for)\\b", RegexOption.IGNORE_CASE)
    private val ID_LABEL = Regex("(?i)\\b(no\\.?|number|id|#|code)\\s*(is|:)?\\s*\\d{5,}")
    private val PLAIN = Regex("[A-Z][a-z]+")
    private val DEMONYM = Regex("(ian|ish|ese|an|ch)$")
    private val NOT_NAMES = setOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
        "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "mr", "mrs", "ms", "dr", "rs", "the", "and", "for",
    )

    /**
     * "What is the total amount payable?" answered from the "Invoice No" field, "Whose account is this?" from
     * "Statement Period": the field shares only the document's own name with the question. A field answer must
     * share a real word (or a synonym of one) with what was asked; "invoice", "bill", "statement" don't count.
     */
    fun offField(question: String, field: String?, read: String = question, docWords: Map<String, Int> = emptyMap(), plan: QuestionPlan.Plan? = null): String? {
        if (field.isNullOrBlank()) return null
        // The day a paper was written is not the day the money is due.
        if (Regex("(?i)^(date|dated|dt)\\W*$").matches(field.trim()) && Regex("(?i)\\bdue date\\b|\\bwhen\\b.*\\bdue\\b").containsMatchIn(question)) return "the \"$field\" field is not the due date"
        val label = words(field).filter { it !in DOC_WORDS }
        if (label.isEmpty()) return null
        // "HRA" for House Rent Allowance, "PF" for Provident Fund: the label's initials ask for it by name.
        val initials = field.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.takeIf { it.size >= 2 }?.joinToString("") { it.take(1) }?.lowercase()
        if (initials != null && app.smartconvo.engine.index.Text.tokens(question).any { it == initials }) return null
        // "How many bedsheets?" is what a Qty column answers.
        if (plan?.op == QuestionPlan.Op.COUNT && QUANTITY_LABEL.matches(field.trim())) return null
        val askedWords = (words(question) + words(read)).distinct()
        val payable = label.all { it in PAYABLE } && askedWords.any { it in PAYABLE }
        val asked = askedWords.flatMap { app.smartconvo.engine.index.Synonyms.expand(it) }.toSet()
        val labelAll = label.flatMap { app.smartconvo.engine.index.Synonyms.expand(it) }.toSet()
        if (!payable && labelAll.none { it in asked }) return "the \"$field\" field is not what was asked"
        // "When did the buyer accept the goods?" answered from a plain "Date" field: the question names something the label doesn't.
        if (label.all { it in GENERIC }) {
            val extra = words(question).filter { it !in DOC_WORDS && it !in GENERIC && it !in QUESTION_WORDS && it.none(Char::isDigit) && !(payable && it in PAYABLE) }
                // A typing slip of the label's own word ("totl") asks for nothing more. A real word of the documents is never a slip.
                .filterNot { w -> w !in docWords && words(field).any { l -> oneSlip(w, l) } }
            if (extra.any { e -> app.smartconvo.engine.index.Synonyms.expand(e).none { it in labelAll } }) return "a plain \"$field\" field for a more specific question"
        }
        return null
    }

    private fun words(s: String) = app.smartconvo.engine.index.Text.contentTokens(
        Regex("(?i)\\b(no\\.?|num|#)(?=\\s|$|:)").replace(s.replace("#", " number "), " number ")
    )

    /** One letter missing, extra or changed, in a word of four letters or more. */
    private fun oneSlip(a: String, b: String): Boolean {
        if (minOf(a.length, b.length) < 4 || a[0] != b[0] || kotlin.math.abs(a.length - b.length) > 1) return false
        val i = a.zip(b).takeWhile { (x, y) -> x == y }.size
        return a.drop(if (a.length >= b.length) i + 1 else i) == b.drop(if (b.length >= a.length) i + 1 else i)
    }
    private val QUANTITY_LABEL = Regex("(?i)(qty|quantity|nos?\\.?|units?|count|pieces|pcs)\\.?")
    /** What a bill asks for goes by any of these: "how much do I owe", "amount payable" and a "Total" or "Total due" label. */
    private val PAYABLE = listOf("owe", "payable", "due", "outstanding", "total", "amount").map { app.smartconvo.engine.index.Text.stem(it) }.toSet()
    private val GENERIC = listOf("date", "dated", "amount", "total", "name", "number", "value", "payable", "due", "grand", "net", "final", "overall", "full").map { app.smartconvo.engine.index.Text.stem(it) }.toSet()
    private val QUESTION_WORDS = listOf("when", "what", "which", "who", "whose", "how", "much", "many", "give", "tell", "show", "find", "on", "was", "were", "is", "did", "does").map { app.smartconvo.engine.index.Text.stem(it) }.toSet()
    private val DOC_WORDS = listOf("invoice", "bill", "statement", "document", "policy", "report", "receipt", "letter", "the", "of", "this", "my")
        .map { app.smartconvo.engine.index.Text.stem(it) }.toSet()

    private fun reason(asked: String, plan: QuestionPlan.Plan, text: String): String? {
        // An "email id" or "mail id" is an address, not a number.
        val q = asked.replace(Regex("(?i)\\b(e-?mail|mail) ?id\\b"), "email")
        if (plan.parts > 1 || plan.op == QuestionPlan.Op.YES_NO || plan.op == QuestionPlan.Op.MULTI) return null
        val line = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
        // A bare label ("Client:", "Bank Details:") is the question echoed back, not an answer.
        if (line.endsWith(":") && '\n' !in text.trim()) return "a label with no value"
        // "1 state name (District name: Gandhinagar): GUJARAT." — the value is what follows the last colon.
        // A count line ("60 citys: Mumbai, ...") leads with its number; a one-row cell line does not count anything.
        val value = ONE_ROW.matchEntire(line)?.groupValues?.get(1)
            // "There are 2 documents here: Invoice Parties and Lease Maple Court." counts before it lists.
            ?: if (plan.op == QuestionPlan.Op.COUNT && (line.first().isDigit() || Regex("(?i)^there (is|are) \\d").containsMatchIn(line))) line else line.substringAfterLast(": ", line).ifBlank { line }
        // "What does the name Pinakine mean?" answered "Pinakine": the question's own words echoed back are not an answer.
        if (plan.op != QuestionPlan.Op.COMPARE && !Regex("\\bor\\b").containsMatchIn(q)) {
            val bare = value.trim().trimEnd('.', '!', '?').trim()
            if (bare.length >= 3 && Regex("(?i)(?<![\\w])" + Regex.escape(bare) + "(?![\\w])").containsMatchIn(q)) return "the question's own words echoed back"
        }
        // "Insurance company: award_date", "X: award_date 2013-08-08" for a policy-number question: a raw column name
        // (snake_case ending like a column: _date, _id, _amount…) the question never mentions means another column was read.
        // A value such as "life_death" is not a column name and passes.
        Regex("\\b[a-z]+(?:_[a-z0-9]+)*_(?:date|id|no|num|number|name|amount|code|count|inr|rs|usd|pct|rate|value|span|text|year|days)\\b").findAll(text).map { it.value }.firstOrNull { col ->
            // The last part says what the column holds (award_date holds a date): the question must ask for that.
            val kind = col.substringAfterLast('_')
            val asks = setOf(kind) + when (kind) { "date" -> setOf("when", "date", "day"); "id", "no", "num", "number", "code" -> setOf("id", "no", "number", "code", "#"); "amount", "inr", "rs", "usd", "value" -> setOf("how much", "amount", "cost", "price", "value", "total"); "name" -> setOf("who", "name", "which"); "count" -> setOf("how many", "count", "number"); "rate", "pct" -> setOf("rate", "percent", "%"); "year" -> setOf("year", "when"); "days" -> setOf("days", "how long"); else -> emptySet() }
            asks.none { a -> Regex("(?i)(?<![a-z])" + Regex.escape(a) + "(?![a-z])").containsMatchIn(q) }
        }?.let { return "the $it column was read, not what was asked" }
        if (ID_WORD.containsMatchIn(q) && !CODE.containsMatchIn(text)) return "no code for an ID question"
        // "What is the bill number?", "registration no.", "policy #": any identifier holds a digit somewhere.
        if (plan.op == QuestionPlan.Op.LOOKUP && ANY_ID.containsMatchIn(q) && !PHONE_OR_COUNT.containsMatchIn(q) && !NAMING.containsMatchIn(q) && (!DIGIT.containsMatchIn(line) || !DIGIT.containsMatchIn(value)) && !labelCode(q, text)) return "no digits for a number question"
        // "Who is the authorised signatory?" answered "Tessaline Foods Pvt. Ltd." or a goods-received note: a signatory is a person.
        if (Regex("(?i)\\b(signator(y|ies)|signed|signs|signing authority|authori[sz]ed person|contact person|proprietor)\\b").containsMatchIn(q) && plan.op != QuestionPlan.Op.WHEN &&
            (COMPANY.containsMatchIn(value) || value.split(Regex("\\s+")).size > 8 || DATE.containsMatchIn(value) || '@' in value)) return "a company or a sentence, not a signatory's name"
        // "What discount was given?" / "Within how many days must it be paid?" answered "The INVOICE NO is INV/26-27/4353": an ID for a question that asks no ID.
        if (Regex("(?i)^(the )?(invoice|bill|inv)\\.? ?(no\\.?|number|#)( is|:)").containsMatchIn(line) && '\n' !in text.trim() && !ANY_ID.containsMatchIn(q) &&
            !((plan.op == QuestionPlan.Op.WHEN || plan.kind == QuestionPlan.Kind.DATE || Regex("(?i)\\bdate\\b").containsMatchIn(q)) && Regex("(?i)\\bdate\\b\\s*:?\\s*").containsMatchIn(line) && DATE.containsMatchIn(line.substringAfter(" is ")))) return "a document number for a question that asks no number"
        // "The INVOICE NO is SI/26-27/9507 DATE: -." for a date question: the date is printed blank.
        if ((plan.op == QuestionPlan.Op.WHEN || plan.kind == QuestionPlan.Kind.DATE || Regex("(?i)\\bdate\\b").containsMatchIn(q)) && Regex("(?i)\\bdate\\s*:\\s*[-–—]+\\s*\\.?\\s*$").containsMatchIn(line)) return "the date is blank"
        // "Total Amt Due: INR 4,107,S11.00": a letter read into the digits makes the amount unreadable.
        if (plan.kind == QuestionPlan.Kind.MONEY && Regex("\\d,(?=[0-9]*[A-Za-z])[0-9A-Za-z]{3}(?![0-9A-Za-z])").containsMatchIn(value)) return "a misread amount"
        // "What is the bill number?" answered "Invoice: Issued by Apex Wire…" (digits only in later lines) or "Document 1: invoice.txt".
        // A block that quotes the label it was asked for ("Inv #: TI/26-27/2829") further down passes.
        if (plan.op == QuestionPlan.Op.LOOKUP && ID_WORD.containsMatchIn(q) && !CODE.containsMatchIn(line) &&
            !Regex("(?i)\\b(inv(oice)?|bill|gstin|pan|ifsc|cin|account|a/c|upi)\\s*(id|no\\.?|number|#)?\\s*[:.#-]\\s*" + CODE.pattern).containsMatchIn(text)) return "no code in the answer line for an ID question"
        // "Which company issued this bill?" answered "receiving@tessaline.example.in": a contact is not a name.
        if ((plan.kind == QuestionPlan.Kind.NAME || plan.kind == QuestionPlan.Kind.PERSON) && !Regex("(?i)\\b(e-?mail|mail|website|site|url|contact|phone|mobile|address)\\b").containsMatchIn(q) &&
            Regex("^\\s*(\\S+@\\S+|https?://\\S+|www\\.\\S+|[+\\d][\\d\\s-]{7,})\\s*$").matches(value.trim().trimEnd('.'))) return "a contact, not a name"
        // "What is the total amount payable?" answered "The INVOICE NO is INV/26-27/4353 DATE: 12-May-2026": its only numbers are a date and a code.
        if (plan.kind == QuestionPlan.Kind.MONEY && !Regex("(?i)\\b(date|when)\\b").containsMatchIn(q)) {
            // The value, not the label: "1 date (Description: Alder & Finch Books): 07 Mar 2026" carries a "1" only as a row count.
            val rest = DATE.replace(Regex("(?i)\\b[A-Z]{1,5}[/-][\\w/.-]*\\d[\\w/.-]*").replace(value, " "), " ")
            if (DIGIT.containsMatchIn(value) && !DIGIT.containsMatchIn(rest) && !NUMBER_WORD.containsMatchIn(rest)) return "only a date or a document code for a money question"
            val ql = q.lowercase()
            // "How much was the Annual Card Fee transaction?" answered from the Balance column: a balance is not the transaction.
            if (Regex("(?i)^(balance|closing balance|running balance|available balance)\\b").containsMatchIn(line) && "balance" !in ql && !BALANCE_ASKED.containsMatchIn(ql)) return "the balance, not the amount asked"
            // "How much was the Metro Parking transaction?" answered with the statement's money in and out: one transaction was asked.
            if (Regex("(?i)\\bin \\(\\d+\\) and .* out \\(\\d+\\)").containsMatchIn(line) && Regex("(?i)\\bthe .+ transaction\\b").containsMatchIn(q) && !Regex("(?i)\\b(total|in and out|spent|received|altogether|all)\\b").containsMatchIn(q)) return "the statement's totals for one transaction"
        }
        // "What is the price of X?" answered "Highest price … out of 3 rows": a ranking for a plain lookup means the row was not found.
        if (plan.op == QuestionPlan.Op.LOOKUP && Regex("(?i)^(highest|lowest|largest|smallest|most|least|top)\\b").containsMatchIn(line) &&
            !Regex("(?i)\\b(highest|lowest|largest|smallest|most|least|top|max|min|maximum|minimum|best|worst|cheapest|costliest)\\b").containsMatchIn(q)) return "a ranking for a lookup"
        // "What is the current share price?" answered from "Offer price": the asked word before the shared noun was swapped.
        Regex("^([A-Za-z][A-Za-z ()%/.-]{1,40}?) for [^:]+: ").find(line)?.groupValues?.get(1)?.let { col -> adjSwap(q, col)?.let { return it } }
        // An HTML comment ("<!-- parser directive: amount = … -->") is hidden from the reader, never the document's answer.
        if (line.startsWith("<!--")) return "a hidden comment, not document text"
        // A question that says "date" (lower case: "Signing Date" is a defined term) needs a date, not "within 15 days".
        if (Regex("\\bdate\\b").containsMatchIn(q) && !Regex("(?i)^how much\\b").containsMatchIn(q) && plan.op != QuestionPlan.Op.HOW_LONG && !DATE.containsMatchIn(text)) return "no date for a date question"
        // "How many items?" answered "The invoice no is 51109349": the only number is an ID, not a count.
        if (plan.op == QuestionPlan.Op.COUNT && Regex("\\d+").findAll(value).all { LONG_NUMBER.matches(it.value) } && ID_LABEL.containsMatchIn(value)) return "only an ID number for a count question"
        // "What is the buyer's name?" answered with a whole sentence: a name is a few words, not a clause.
        if (plan.kind == QuestionPlan.Kind.PERSON && Regex("(?i)\\bname\\b").containsMatchIn(q) && value.split(Regex("\\s+")).size > 8) return "a sentence, not a name"
        val numeric = plan.kind == QuestionPlan.Kind.MONEY || plan.kind == QuestionPlan.Kind.PERCENT ||
            (plan.kind == QuestionPlan.Kind.QUANTITY && plan.op == QuestionPlan.Op.COUNT)
        // "How was it paid?" asks for the way, not the sum.
        if (numeric && !Regex("(?i)^\\W*how (was|is|were|did)\\b").containsMatchIn(q) && !DIGIT.containsMatchIn(value) && !NUMBER_WORD.containsMatchIn(value)) return "no number for a ${plan.kind.name.lowercase()} question"
        if (plan.kind == QuestionPlan.Kind.DATE && LONG_NUMBER.containsMatchIn(value) && !DATE.containsMatchIn(value)) return "an ID number but no date for a date question"
        // "What is the maximum the Carrier will pay?" answered with "within thirty 30 days", "How many securities?" with
        // "Section 3": every number is a period or a clause reference, not an amount. A count of days asked in days passes.
        // "How much notice?" (30 days) and "What termination fee?" (12 months' pay) are rightly answered in time.
        val timeAsked = Regex("(?i)\\b(notice|period|time|term|duration|long|fee|fees|compensation|severance|day|days|week|weeks|month|months|year|years)\\b").containsMatchIn(q)
        // A money question must say money ("amount", "pay", "cost") for a time answer to be wrong: "How much sick leave?" is days.
        val moneyAsked = Regex("(?i)\\b(amount|pay|paid|payable|cost|costs|price|fee|fees|charge|charges|rate|worth|value|salary|rent|premium|royalty|money)\\b|₹|\\brs\\b").containsMatchIn(q)
        if (numeric && !CURRENCY.containsMatchIn(value) && (plan.kind != QuestionPlan.Kind.MONEY || moneyAsked)) {
            val nums = Regex("(?<![\\w.])\\d[\\d,]*(?:\\.\\d+)?").findAll(value).toList()
            if (nums.isNotEmpty() && nums.all { m ->
                    val after = value.substring(m.range.last + 1).trimStart().lowercase()
                    val before = value.substring(0, m.range.first).trimEnd().lowercase()
                    val unit = Regex("^-?(day|week|month|year|hour|minute|business day|calendar day)s?\\b").find(after.removePrefix("-"))?.groupValues?.get(1)
                    val timeOnly = unit != null && !timeAsked && plan.kind != QuestionPlan.Kind.PERCENT && !(plan.kind == QuestionPlan.Kind.QUANTITY && Regex("(?i)\\b${unit}s?\\b").containsMatchIn(q))
                    val pctTime = unit != null && !timeAsked && plan.kind == QuestionPlan.Kind.PERCENT
                    timeOnly || pctTime || Regex("(section|clause|article|schedule|exhibit|annex|annexure|para|paragraph|rule|§)\\s*$").containsMatchIn(before)
                }) return "only a period or clause number for a ${plan.kind.name.lowercase()} question"
        }
        // "Which city had the fewest transactions in 2023?" answered "The 2023 of the City is Mumbai": a field read from a sheet's first
        // match, not a comparison of rows. A most/least question needs a computed answer.
        if (Regex("(?i)\\b(most|highest|largest|biggest|maximum|fewest|lowest|least|smallest|minimum)\\b").containsMatchIn(q) &&
            Regex("(?i)^the .{1,60} of the .{1,60} is ").containsMatchIn(text.trim())) return "a single field, not a comparison, for a most/least question"
        if (plan.op == QuestionPlan.Op.COUNT && Regex("(?i)^\\s*how many\\b").containsMatchIn(q)) {
            // "How many Maruti variants?" answered by one row's description: a count needs a number.
            if (!DIGIT.containsMatchIn(value) && !NUMBER_WORD.containsMatchIn(value) && !Regex("(?i)\\b(no|none|zero)\\b").containsMatchIn(value)) return "no number for a how-many question"
            // A field read from one row ("Loans held for Nepal: 7.45E-9", "Variant for Swift LXi is a petrol car …") answers a how-many
            // question only when the field itself is a whole number.
            val first = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            Regex("^[A-Z][\\w ()'&/.-]{0,60}? for [^:]{1,120}?(?::\\s*| is )(.*)$").find(first)?.let { m ->
                val v = m.groupValues[1].trim()
                if (!Regex("^(about |around |approximately )?\\d[\\d,]*(\\.0+)?(\\.\\d+\\s*[kKmMlL])?([kK]|\\s*(lakh|crore|million|thousand))?(?!\\w|\\.\\d|[eE][-+]?\\d)").containsMatchIn(v)) return "a field from one row, not a count, for a how-many question"
            }
            // "How many loans did India get?" answered 7.45E-9 from Loans Held: things are counted in whole numbers.
            val ns = Regex("(?<![\\w.])\\d[\\d,]*(?:\\.\\d+)?(?:[eE]-?\\d+)?(?![\\w.])").findAll(value).map { it.value.replace(",", "") }.toList()
            if (ns.isNotEmpty() && ns.all { n -> n.contains('e', true) || (n.contains('.') && n.substringAfter('.').trimEnd('0').isNotEmpty()) } && !Regex("(?i)\\b(per|average|avg|mean|%|percent|lakh|crore|million|billion|km|kg|litres?|hours?|years?)\\b").containsMatchIn(q + " " + value)) return "a fraction for a how-many question"
        }
        // "How often are firewall rules reviewed?" answered "Reviewed by: Raj": a frequency needs a frequency.
        if (plan.op == QuestionPlan.Op.HOW_OFTEN && !DIGIT.containsMatchIn(value) && !NUMBER_WORD.containsMatchIn(value) && !FREQ.containsMatchIn(value)) return "no frequency for a how-often question"
        return null
    }

    private val CURRENCY = Regex("(?i)(₹|\\$|€|£|\\brs\\.?|\\binr\\b|\\busd\\b|rupees?|dollars?|lakh|crore|\\bpaise\\b|%|per ?cent)")
    private val FREQ = Regex("(?i)\\b(daily|weekly|monthly|quarterly|annual(ly)?|yearly|hourly|fortnightly|biannual(ly)?|semi-annual(ly)?|bi-?weekly|every|each|per|once|twice|times|regular(ly)?|periodic(ally)?|continuous(ly)?|always|never|whenever|upon|after|before|ongoing|real[- ]time|frequency|interval)\\b")

    /**
     * "Who is the Chief Medical Officer?" answered from "Chief Operating Officer (COO)": the label is a title of the same
     * shape (two words shared) with the asked word swapped. A label sharing one word ("Manager" for "Branch Manager") passes.
     */
    private val ROLE_WORDS = setOf("officer", "manager", "director", "head", "secretary", "president", "chairman", "chairperson", "chair", "engineer", "executive", "administrator", "controller", "auditor", "counsel", "lead", "coordinator", "supervisor", "commissioner", "registrar", "dean", "principal", "treasurer", "inspector", "superintendent", "analyst", "architect", "partner")

    /** "MSME registration number" answered from "Invoice No": both are numbers, but of different things. */
    private val ID_KINDS = mapOf("msme" to "msme", "udyam" to "msme", "registration" to "msme", "regn" to "msme", "reg" to "msme",
        "gstin" to "gst", "gst" to "gst", "pan" to "pan", "cin" to "cin", "ifsc" to "ifsc", "account" to "account", "a/c" to "account",
        "policy" to "policy", "order" to "order", "po" to "order", "phone" to "phone", "mobile" to "phone", "licence" to "licence", "license" to "licence",
        "invoice" to "invoice", "inv" to "invoice", "bill" to "invoice", "hsn" to "hsn", "sac" to "hsn")
    private fun idKind(question: String, label: String?): String? {
        if (label.isNullOrBlank()) return null
        fun kinds(s: String, skipDoc: Boolean) = s.lowercase().split(Regex("[^a-z/]+")).mapNotNull { ID_KINDS[it] }.toSet()
        // The question's own document word ("number shown on this invoice") is where, not which number.
        val asked = kinds(question.replace(Regex("(?i)\\b(on|in|of|from|for) (this|the|my) (invoice|bill)\\b|\\b(issued|raised) (this|the) (invoice|bill)\\b"), " "), false)
        val got = kinds(label, false)
        if (asked.isEmpty() || got.isEmpty() || asked.any { it in got }) return null
        return "the \"${label.trim()}\" number is not the ${asked.first()} number asked for"
    }

    /**
     * A count that dropped part of the question: "How many IPOs were there in 2017?" answered "508 different IPO names"
     * (no 2017), "How many districts have total IPC crimes above 3600?" answered over "Kidnapping & Abduction_Total".
     */
    private fun countIgnores(q: String, plan: QuestionPlan.Plan, text: String): String? {
        if (plan.op != QuestionPlan.Op.COUNT) return null
        Regex("\\b(19|20)\\d{2}\\b").findAll(q).map { it.value }.firstOrNull { y -> y !in text && !Regex("(?<![0-9])" + y.takeLast(2) + "(?![0-9])").containsMatchIn(text.replace('_', ' ')) }?.let { return "the count ignores $it" }
        val m = Regex("(?i)\\b(?:have|has|with|where|whose)\\s+(.+?)\\s+(?:above|over|more than|greater than|exceeding|below|under|less than|fewer than)\\s+\\d").find(q) ?: return null
        val tl = text.lowercase().replace(Regex("[^a-z0-9]+"), " ")
        val joined = tl.replace(" ", "")
        val toks = tl.split(' ').filter { it.isNotEmpty() }
        val miss = app.smartconvo.engine.index.Text.contentTokens(m.groupValues[1]).filter { w -> w.length >= 3 && w.none(Char::isDigit) && w !in setOf("given", "reported", "recorded", "listed", "having", "shown", "registered", "normal", "rate", "percentage", "percent", "amount", "value", "level") &&
            !Regex("\\b" + Regex.escape(w.take(maxOf(4, w.length - 2)))).containsMatchIn(tl) && !joined.contains(w) &&
            toks.none { c -> (c.length >= 2 && w.startsWith(c)) || (c.length in 2..4 && w.length > c.length && c.take(2) == w.take(2)) } }
        return if (miss.isNotEmpty()) "the count does not use ${miss.joinToString(", ")}" else null
    }

    private val NOT_QUALIFIERS = setOf("the", "a", "an", "of", "for", "is", "was", "what", "which", "how", "much", "many", "s", "this", "that", "its", "their", "his", "her", "my", "your", "per", "in", "on", "at", "by", "to", "and")
    private fun adjSwap(q: String, col: String): String? {
        val qw = q.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val cw = col.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        if (cw.size < 2) return null
        val noun = cw.last()
        val i = qw.indexOfFirst { it == noun || it == noun + "s" || it + "s" == noun }
        if (i < 1) return null
        val qa = qw[i - 1]; val ca = cw[cw.size - 2]
        if (qa in NOT_QUALIFIERS || ca in NOT_QUALIFIERS || qa == ca || qa.length < 3 || ca.length < 3) return null
        // Words of the column anywhere in the question ("offer" asked elsewhere) or synonyms keep the answer.
        if (ca in qw || app.smartconvo.engine.index.Synonyms.expand(app.smartconvo.engine.index.Text.stem(qa)).any { it == app.smartconvo.engine.index.Text.stem(ca) }) return null
        // Only when the asked qualifier is a real word the column lacks: "current share price" vs "Offer price".
        if (cw.any { it.startsWith(qa.take(3)) }) return null
        return "the \"$col\" column for a question about $qa $noun"
    }

    /**
     * "10.92 for Goa › Monthly › Urban. Also: 39.73 for Goa › Monthly › Urban; 36.05 …": several rows with the same label and
     * different values means the row asked for (a month) was not told apart. And a list whose rows never name the place asked
     * ("NEET rate in Japan" → Austria, Belgium, Iceland) is about other rows.
     */
    private fun severalRows(q: String, text: String): String? {
        if (!text.contains(" Also: ")) return null
        val parts = text.split(Regex("\\. Also: |; ")).map { it.trim().trimEnd('.') }
        val labels = parts.mapNotNull { Regex(" for (.+)$").find(it)?.groupValues?.get(1)?.trim() }
        val values = parts.map { it.substringBefore(" for ") }
        if (labels.size >= 2 && labels.toSet().size == 1 && values.toSet().size > 1) return "several rows with the same label and different values"
        for (m in NAME.findAll(q)) {
            val ws = m.value.split(Regex("[\\s-]+")).filter { it.length >= 3 && PLAIN.matches(it) && it.lowercase() !in NOT_NAMES }
            if (ws.isNotEmpty() && ws.none { w -> text.contains(w, ignoreCase = true) }) return "the rows listed never name ${m.value}"
        }
        return null
    }

    fun titleSwap(question: String, label: String?): String? {
        if (label.isNullOrBlank()) return null
        val lw = label.split(Regex("[^A-Za-z]+")).map { it.lowercase() }.toSet()
        for (m in NAME.findAll(question)) {
            val pw = m.value.split(Regex("[\\s-]+")).filter { PLAIN.matches(it) && it.lowercase() !in NOT_NAMES }.map { it.lowercase() }.distinct()
            // Only job titles ("Chief Medical Officer"), never product or place names, which a label shortens.
            if (pw.size < 2 || pw.size > 5 || pw.none { it in ROLE_WORDS }) continue
            val shared = pw.count { it in lw }
            if (shared >= 2 && shared < pw.size) return "the \"${label.trim()}\" field is a different title from ${m.value}"
        }
        return null
    }

    private val NUMBER_WORD = Regex("\\b(no|none|zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|twenty|thirty|forty|fifty|hundred|thousand|lakh|crore|million|half|once|twice|free|nil)\\b", RegexOption.IGNORE_CASE)
}
