package app.smartconvo.engine.plan

/**
 * Step 1 of the question plan (docs/QUESTION-PLAN.md): before any reader runs, decide what is being asked
 * (the operation) and what kind of answer would fit (the answer kind). Rules only, from the question's own
 * words; nothing here reads the documents. In step 1 the plan is only computed and logged
 * ([app.smartconvo.engine.qa.AnswerEngine.lastPlan]); no answer depends on it yet.
 */
object QuestionPlan {

    enum class Op { CALCULATE, COMPARE, EXTREME, COUNT, YES_NO, LIST, WHEN, HOW_LONG, HOW_OFTEN, WHO, WHERE, WHICH, DEFINE, WHY, HOW, SECTION, EVENT, MULTI, LOOKUP }

    enum class Kind { MONEY, DATE, DURATION, FREQUENCY, QUANTITY, PERCENT, PERSON, PLACE, YES_NO, NAME, TEXT, VALUE }

    data class Plan(val op: Op, val kind: Kind, val negated: Boolean, val parts: Int) {
        override fun toString() = "${op.name.lowercase()}/${kind.name.lowercase()}" + (if (negated) "/not" else "") + (if (parts > 1) "/x$parts" else "")
    }

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val MONEY = r("\\b(how much|cost|costs|price|fee|fees|charge|charges|salary|salery|pay|paid|rent|deposit|premium|bill|amount|tax|gst|vat|ctc|stipend|bonus|income|earn|earnings|spend|fine|refund|money|rs\\.?|₹|rupees?|lakh|crore|insured)\\b")
    private val SECTION = r("\\b(present illness|history|review of systems|systemic review|systems review|assessment|impression|complaints?|brought .* in\\b|reason for (the )?visit|how did it start|what happened in the hospital|sub-?clause|section \\d|sec\\.? ?\\d|article \\d|title of section|findings|plan of care|chief complaint|on examination|examination)")
    private val CALC = r("\\b(total of|sum of|add up|added up|combined|altogether|in total|difference between|how much more|how much less|more than .* by|percent of|percentage of|what percent|monthly salary|per month|days (until|left|before|till)|months (until|left|before|till)|how many (days|months|weeks|years) (until|left|till|before|are left))\\b|\\btotal (household|of)\\b|\\bwhat (do|will) i pay in total|\\baverage\\b|\\bmean (of|value|score|age|salary|price|rate)\\b|\\bthe mean\\b|\\bplus\\b|\\bwould .* cost\\b|\\btotal \\w+ (in|of|for|across)\\b")
    private val COMPARE = r("\\b(which|who|what) (is|are|has|have|costs?|pays?|earns?|gets?)? ?(more|less|higher|lower|bigger|smaller|larger|cheaper|costlier|older|younger|better|worse|greater)\\b|\\b(more|less|higher|lower|bigger|smaller|larger|cheaper|costlier|greater)\\b[^?]{0,30}\\bthan (?!\\d)|\\bwhich .* cheaper\\b|\\b\\w+ or \\w+[^?]*\\?$")
    private val EXTREME = r("\\b(highest|lowest|most|least|largest|smallest|biggest|oldest|youngest|newest|latest|earliest|maximum|minimum|best|worst|top|cheapest|costliest|dearest|longest|shortest|priciest|richest|poorest|wettest|driest|hottest|coldest|busiest|heaviest|lightest|fastest|slowest|rainiest|safest|deadliest)\\b")
    private val YESNO = r("^(is|are|was|were|can|could|do|does|did|will|would|shall|should|may|has|have|am)\\b")
    private val LIST = r("\\b(what are|which are|list|kinds of|types of|steps|documents|what is (not )?(covered|included)|what does .* (cover|include)|not covered|included in|what (medicines|tests|values|symptoms|surgeries|allergies|diagnos[ie]s)|which (tests|values|medicines|states|items|documents)|allergic|surgeries|diagnoses)\\b")
    private val NEGATED = r("\\b(not|except|excluding|without|never|no)\\b")

    fun of(question: String): Plan {
        val q = question.trim().replace(Regex("\\s+"), " ")
        val l = q.lowercase()
        val negated = NEGATED.containsMatchIn(l)
        val parts = if (Regex("\\?.+\\?").containsMatchIn(q) || Regex("^(what|how|when|who|where)\\b.* and (how|when|who|where|what)\\b").containsMatchIn(l)) 2 else 1
        val op = when {
            parts > 1 -> Op.MULTI
            SECTION.containsMatchIn(l) && !Regex("^(which|who) ").containsMatchIn(l) -> Op.SECTION
            Regex("^how (often|frequently)\\b|\\bhow many times\\b|\\bfrequency\\b").containsMatchIn(l) -> Op.HOW_OFTEN
            Regex("^how many\\b").containsMatchIn(l) && !Regex("\\b(until|left|till|before)\\b").containsMatchIn(l) || Regex("^(what is |what's )?the number of\\b").containsMatchIn(l) -> Op.COUNT
            CALC.containsMatchIn(l) -> Op.CALCULATE
            Regex("^which [a-z]+s (have|has|are|had|with)\\b.*\\b(more|less|above|below|over|under) (than )?\\d").containsMatchIn(l) -> Op.LIST
            COMPARE.containsMatchIn(l) && !Regex("^how (much|many|long|often)\\b").containsMatchIn(l) -> Op.COMPARE
            YESNO.containsMatchIn(l) -> Op.YES_NO
            EXTREME.containsMatchIn(l) -> Op.EXTREME
            Regex("^(why|for what reason)\\b").containsMatchIn(l) -> Op.WHY
            Regex("^how long\\b|\\bfor how (many days|long)\\b|^for how many|\\bhow many days (is|of)\\b|\\bduration\\b").containsMatchIn(l) -> Op.HOW_LONG
            Regex("^how often\\b|\\bhow many times\\b|\\bfrequency\\b").containsMatchIn(l) -> Op.HOW_OFTEN
            Regex("^how (do|can|should|to|did)\\b").containsMatchIn(l) -> Op.HOW
            LIST.containsMatchIn(l) || Regex("^(what|which) [a-z]+s (were|are|did|have|has)\\b").containsMatchIn(l) -> Op.LIST
            Regex("^when\\b|\\b(what|which) (date|time|day)\\b|\\bby when\\b|\\bwhen\\b").containsMatchIn(l) -> Op.WHEN
            Regex("^(who|whom|whose)\\b|^which (doctor|person|consultant|surgeon|manager|nurse|employee|officer|teacher)\\b|\\b('s|of the) (full )?name\\b|^name of\\b").containsMatchIn(l) -> Op.WHO
            Regex("^which (state|city|district|country) (has|have|had)\\b").containsMatchIn(l) -> Op.WHICH
            Regex("^where\\b|\\bwhich (city|state|district|town|country|place|area)\\b|\\b(in|from) which (city|state|district|town)\\b|\\b(pin ?code|pincode|address|located|location)\\b|\\bwhat (state|city)\\b").containsMatchIn(l) -> Op.WHERE
            Regex("^what (did|happened)\\b").containsMatchIn(l) && (l.startsWith("what happened") || !MONEY.containsMatchIn(l)) -> Op.EVENT
            Regex("^which (one|medicine|section|scan|item|plan|policy|leave|state|department|tablet|drug|test|doctor)\\b").containsMatchIn(l) &&
                !Regex("department|scan").containsMatchIn(l) -> Op.WHICH
            Regex("^(?i:what (is|'s)) (?!(?i:the |my |a |an |his |her |our |their |this |that ))(?!the |my |a |an |his |her |our |their |this |that )[A-Z][\\w-]*( \\d+)?\\?$").containsMatchIn(q) ||
                Regex("^(composition of|what does \\S+ ?\\d* ?contain)|\\b(mean|means|stand for)\\s*\\??$").containsMatchIn(l) -> Op.DEFINE
            else -> Op.LOOKUP
        }
        val kind = when (op) {
            Op.YES_NO, -> Kind.YES_NO
            Op.WHEN -> Kind.DATE
            Op.HOW_LONG -> Kind.DURATION
            Op.HOW_OFTEN -> Kind.FREQUENCY
            Op.COUNT -> Kind.QUANTITY
            Op.WHO -> Kind.PERSON
            Op.WHERE -> Kind.PLACE
            Op.WHICH, Op.COMPARE -> Kind.NAME
            Op.SECTION, Op.WHY, Op.HOW, Op.EVENT, Op.DEFINE, Op.LIST, Op.MULTI -> Kind.TEXT
            else -> when {
                // "Bill to", "billed to": the party, not an amount.
                Regex("\\b(bill(ed)?|ship(ped)?) to\\b").containsMatchIn(l) -> Kind.NAME
                // "Which company issued this bill?" asks for a name; "What is the bill number?" for an identifier.
                Regex("^(which|who|whose)\\b").containsMatchIn(l) -> Kind.NAME
                Regex("\\b(number|no\\.?|id|code|name|called|gstin|ifsc|pan)\\b").containsMatchIn(l) &&
                    !Regex("\\b(how much|amount|total|sum|value|cost|price)\\b").containsMatchIn(l) -> Kind.VALUE
                Regex("\\b(percent|percentage|rate|%)").containsMatchIn(l) -> Kind.PERCENT
                MONEY.containsMatchIn(l) -> Kind.MONEY
                op == Op.CALCULATE && Regex("\\b(days|months|weeks|years)\\b").containsMatchIn(l) -> Kind.DURATION
                op == Op.EXTREME && Regex("^(which|who)\\b").containsMatchIn(l) -> Kind.NAME
                else -> Kind.VALUE
            }
        }
        return Plan(op, kind, negated, parts)
    }
}
