import Foundation

/** Normalization used only for locating candidates. Displayed values always come from the original span. Port of index/Text.kt. */
public enum Text {
    private static let SPLIT = Rx("[^\\p{L}\\p{N}]+")

    public static let STOPWORDS: Set<String> = [
        "a", "an", "the", "is", "are", "was", "were", "be", "been", "of", "for", "to", "in", "on", "at", "by",
        "and", "or", "what", "whats", "what's", "which", "who", "whom", "when", "where", "how", "does", "do", "did",
        "can", "could", "should", "would", "will", "doe", "i", "me", "my", "we", "our", "you", "your", "it", "its", "this",
        "that", "these", "those", "he", "she", "his", "her", "him", "they", "their", "them", "about", "with", "from",
        "as", "tell", "please", "there", "any", "has", "have", "had", "get", "gets", "much", "many", "s",
        "also", "then", "than", "if", "into", "per", "use", "say", "says", "find", "give", "show", "know",
        "mean", "meant", "asked", "ask", "said", "told", "no", "not", "yes", "ok", "okay", "hey", "hi", "assistant", "number", "value", "listed",
    ]

    private static let MARKS = Rx("\\p{Mn}+")

    /** Lowercase, compatibility forms folded and accents dropped, so "Café" and "cafe" are the same word. */
    public static func normalize(_ s: String) -> String {
        MARKS.replace(s.decomposedStringWithCompatibilityMapping, "").precomposedStringWithCanonicalMapping.lowercased()
            .replacingOccurrences(of: "’", with: "'").replacingOccurrences(of: "–", with: "-").replacingOccurrences(of: "—", with: "-")
    }

    public static func tokens(_ s: String) -> [String] {
        SPLIT.split(expandShortForms(normalize(s))).filter { !$0.isEmpty }.map(stem)
    }

    /** Common written short forms read as their words for matching ("w.e.f.", "qty", "128GB"). */
    private static let SHORT_FORMS: [(Rx, String)] = [
        (Rx("\\bw\\.?\\s?e\\.?\\s?f\\.?(?=\\s|$|[,;:])"), " with effect from effective "),
        (Rx("\\bqty\\b\\.?"), " quantity "),
        (Rx("\\bapprox\\b\\.?"), " approximately "),
        (Rx("\\bp\\.\\s?a\\."), " per annum yearly "),
        (Rx("\\bdob\\b"), " date of birth "),
        (Rx("(\\d)(gb|tb|mb|mah|ghz|mhz|hz|mm|cm|km|kg|kwh|kw|mp|rpm)\\b"), "$1 $2"),
    ]
    private static func expandShortForms(_ s: String) -> String { var t = s; for (re, to) in SHORT_FORMS { t = re.replace(t, to) }; return t }

    public static func contentTokens(_ s: String) -> [String] {
        tokens(s).filter { (!STOPWORDS.contains($0) && $0.len > 1) || $0.any(Ch.isDigit) }
    }

    public static func stem(_ t: String) -> String {
        let n = t.len
        if n > 4 && (t.hasSuffix("ies") || t.hasSuffix("ied")) { return t.sub(0, n - 3) + "y" }
        if n > 7 && t.hasSuffix("lled") && t.u(n - 5) == Ch.of("e") { return t.sub(0, n - 3) }
        if n > 5 && t.hasSuffix("ed") && !t.hasSuffix("eed") { return t.sub(0, n - 2) }
        if n > 3 && t.hasSuffix("es") && (t.hasSuffix("sses") || t.hasSuffix("ches") || t.hasSuffix("shes") || t.hasSuffix("xes")) { return t.sub(0, n - 2) }
        if n > 3 && t.hasSuffix("s") && !t.hasSuffix("ss") && !t.hasSuffix("us") && !t.hasSuffix("is") { return t.sub(0, n - 1) }
        return t
    }

    /** "PROFESSIONAL EXPERIENCE": a short all-caps line without digits. */
    public static func isSectionTitle(_ t: String) -> Bool {
        let s = t.kTrim.trimEndChars(":")
        let letters = s.units.filter(Ch.isLetter)
        return letters.count >= 3 && s.len <= 40 && letters.allSatisfy(Ch.isUpperCase) && !s.any(Ch.isDigit) && s.kSplit(" ").count <= 5
    }

    /** True when [phrase] appears in [text] as whole normalized words. */
    public static func containsPhrase(_ text: String, _ phrase: String) -> Bool {
        let tt = tokens(text), pt = tokens(phrase)
        if pt.isEmpty || pt.count > tt.count { return false }
        for i in 0 ... (tt.count - pt.count) where Array(tt[i ..< i + pt.count]) == pt { return true }
        return false
    }

    /** Splits a block into sentences: [start, end) UTF-16 offsets into the original text (Kotlin IntRange first...last). */
    public static func sentences(_ text: String) -> [ClosedRange<Int>] {
        var out: [ClosedRange<Int>] = []
        let u = text.units
        var start = 0, i = 0
        func ws(_ c: UInt16) -> Bool { Ch.isWhitespace(c) }
        while i < u.count {
            let c = u[i]
            let isMark = c == Ch.of(".") || c == Ch.of("?") || c == Ch.of("!") || c == Ch.of("\n") || c == Ch.of(";")
            let boundary = isMark && (i + 1 >= u.count || ws(u[i + 1])) &&
                !(c == Ch.of(".") && i > 0 && Ch.isDigit(u[i - 1]) && i + 1 < u.count && Ch.isDigit(u[i + 1]))
            if boundary {
                addTrimmed(u, start, i + (c == Ch.of("\n") ? 0 : 1), &out)
                start = i + 1
            }
            i += 1
        }
        addTrimmed(u, start, u.count, &out)
        return out
    }

    private static func addTrimmed(_ u: [UInt16], _ s0: Int, _ e0: Int, _ out: inout [ClosedRange<Int>]) {
        var s = s0, e = e0
        while s < e && Ch.isWhitespace(u[s]) { s += 1 }
        while e > s && Ch.isWhitespace(u[e - 1]) { e -= 1 }
        if e - s >= 2 { out.append(s ... (e - 1)) }
    }
}

/** Synonym groups that connect everyday question words to document field labels. */
public enum Synonyms {
    private static let groups: [(String, Set<String>)] = Knowledge.bundled.synonyms.map { ($0.name, Set($0.words)) }

    private static let index: [String: Set<String>] = {
        var m: [String: Set<String>] = [:]
        for (_, words) in groups {
            let stems = Set(words.map { Text.stem(Text.normalize($0)) })
            for w in stems { m[w, default: []].formUnion(stems) }
        }
        return m
    }()

    public static func expand(_ token: String) -> Set<String> { (index[token] ?? []).union([token]) }

    /** A readable name for a field the user asked about, used when the field is missing. */
    public static func canonicalFor(_ tokens: [String]) -> String? {
        for (name, words) in groups {
            let stems = words.map { Text.stem(Text.normalize($0)) }
            if tokens.contains(where: { stems.contains($0) }) { return name }
        }
        return nil
    }

    public static func isFieldWord(_ t: String) -> Bool { index[t] != nil }
}
