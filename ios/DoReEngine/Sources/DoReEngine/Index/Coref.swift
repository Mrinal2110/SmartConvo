import Foundation

/**
 * Light pronoun resolution for search: a sentence opening with "He / She" borrows the person named earlier in
 * the passage, one opening with "It / The company" borrows the organisation. Port of index/Coref.kt.
 */
public enum Coref {
    public static func referents(_ text: String, _ sentences: [ClosedRange<Int>]) -> [Set<String>] {
        var person: String? = nil
        var org: String? = nil
        return sentences.map { r in
            let s = text.sub(r.lowerBound, r.upperBound + 1).kTrim
            var extra: String? = nil
            if PERSON_PRONOUN.containsMatch(in: s) { extra = person } else if ORG_PRONOUN.containsMatch(in: s) { extra = org }
            if let name = LEAD_NAME.find(s)?.value.kTrim {
                if ORG_WORD.containsMatch(in: name) { org = name }
                else if (2 ... 3).contains(name.kSplit(" ").count) { person = name }
            }
            if let m = ORG_INSIDE.find(s) { if org == nil || !s.hasPrefix(org!) { org = m.g(1) } }
            return extra.map { Set(Text.tokens($0)) } ?? []
        }
    }

    private static let PERSON_PRONOUN = Rx("^(?:he|she|his|her|him)\\b", ignoreCase: true)
    private static let ORG_PRONOUN = Rx("^(?:it|its|the (?:company|firm|organisation|organization|business|startup)|this (?:company|firm))\\b", ignoreCase: true)
    private static let LEAD_NAME = Rx("^(?:[A-Z][a-z]+|[A-Z]{2,})(?: (?:[A-Z][a-z]+|[A-Z]{2,}|&)){1,4}(?= [a-z]|,|$)")
    private static let ORG_WORD = Rx("\\b(?:Labs?|Ltd|Limited|Inc|LLP|LLC|Pvt|Corp|Corporation|Company|Technologies|Solutions|Services|Bank|Group|Industries|Foundation|Trust)\\b")
    private static let ORG_INSIDE = Rx("\\b(?:at|joined|for|with) ((?:[A-Z][a-z]+ ){0,3}(?:Labs?|Ltd|Limited|Inc|LLP|Technologies|Solutions|Services|Corp|Corporation|Group|Industries))\\b")
}
