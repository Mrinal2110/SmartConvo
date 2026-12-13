package app.smartconvo.engine.index

/**
 * Light pronoun resolution for search (idea from fastcoref, own rules, no model): a sentence that opens with
 * "He / She / His / Her" borrows the person named at the start of an earlier sentence in the same passage,
 * and one that opens with "It / The company / The firm" borrows the organisation. Only the search words
 * change; the text shown and cited stays exactly as written.
 */
object Coref {
    /** For each sentence range of [text], the extra words its opening pronoun stands for (empty when none). */
    fun referents(text: String, sentences: List<IntRange>): List<Set<String>> {
        var person: String? = null
        var org: String? = null
        return sentences.map { r ->
            val s = text.substring(r.first, r.last + 1).trim()
            val extra = when {
                PERSON_PRONOUN.containsMatchIn(s) -> person
                ORG_PRONOUN.containsMatchIn(s) -> org
                else -> null
            }
            // Then remember who this sentence is about, for the sentences after it.
            LEAD_NAME.find(s)?.value?.trim()?.let { name ->
                if (ORG_WORD.containsMatchIn(name)) org = name
                else if (name.split(' ').size in 2..3) person = name
            }
            // "Ananya Iyer joined Northwind Labs": the company named later in the sentence is remembered too.
            ORG_INSIDE.find(s)?.let { m -> if (org == null || !s.startsWith(org!!)) org = m.groupValues[1] }
            extra?.let { Text.tokens(it).toSet() } ?: emptySet()
        }
    }

    private val PERSON_PRONOUN = Regex("^(?:he|she|his|her|him)\\b", RegexOption.IGNORE_CASE)
    private val ORG_PRONOUN = Regex("^(?:it|its|the (?:company|firm|organisation|organization|business|startup)|this (?:company|firm))\\b", RegexOption.IGNORE_CASE)
    /** Two to five capitalised words opening a sentence ("Ravi Menon", "Northwind Labs Pvt Ltd"). */
    private val LEAD_NAME = Regex("^(?:[A-Z][a-z]+|[A-Z]{2,})(?: (?:[A-Z][a-z]+|[A-Z]{2,}|&)){1,4}(?= [a-z]|,|$)")
    private val ORG_WORD = Regex("\\b(?:Labs?|Ltd|Limited|Inc|LLP|LLC|Pvt|Corp|Corporation|Company|Technologies|Solutions|Services|Bank|Group|Industries|Foundation|Trust)\\b")
    private val ORG_INSIDE = Regex("\\b(?:at|joined|for|with) ((?:[A-Z][a-z]+ ){0,3}(?:Labs?|Ltd|Limited|Inc|LLP|Technologies|Solutions|Services|Corp|Corporation|Group|Industries))\\b")
}
