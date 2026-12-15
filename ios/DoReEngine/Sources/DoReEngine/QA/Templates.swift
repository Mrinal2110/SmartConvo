import Foundation

/** Answer text clean-up. Port of the parts of qa/Phrasing.kt this milestone uses. */
public enum Phrasing {
    private static let PLACEHOLDER = Rx("\\[[^\\]\\[]*(?:__|…|\\.\\.\\.|email|phone|name|address|tbd|xx)[^\\]\\[]*]|\\[\\s*[a-z ]{1,15}\\s*]", ignoreCase: true)
    private static let DOT_RUN = Rx("\\s*·\\s*(?=·|$)")
    private static let DOT_START = Rx("^\\s*·\\s*")
    private static let BRACKETS = Rx("[\\[\\]]")
    private static let SPACES = Rx("[ \\t]+")
    private static let SPACE_PUNCT = Rx("\\s+([,.;:])")

    public static func clean(_ text: String) -> String {
        var t = text
        for _ in 0 ..< 2 { t = PLACEHOLDER.replace(t, " ") }
        t = DOT_START.replace(DOT_RUN.replace(t, ""), "")
        t = BRACKETS.replace(t, " ")
        return SPACE_PUNCT.replace(SPACES.replace(t, " "), "$1").kTrim.trimEndChars("· ")
    }

    /** A complete sentence is shown as is; a table row or slide fragment is not. */
    public static func isCleanSentence(_ s: String) -> Bool {
        let t = s.kTrim
        guard let last = t.last else { return false }
        return (12 ... 400).contains(t.len) && ".!?".contains(last) && t.kSplit(" ").count >= 4 && !t.contains("·") && !t.contains("|")
    }
}

/**
 * Reviewed English response templates, worded exactly as the Kotlin engine's qa/Templates.kt so Android and
 * iPhone answer alike. This file holds the templates the first milestone's answer paths use.
 */
public enum Templates {
    static func rec(_ outcome: Outcome, _ text: String, _ speech: String? = nil) -> AnswerRecord { AnswerRecord(outcome, text, speech ?? text) }

    public static func empty() -> AnswerRecord { rec(.CLARIFICATION, "Ask me something about your documents.") }
    public static func noDocuments() -> AnswerRecord { rec(.MISSING, "Your library is empty. Import a PDF, DOCX or TXT file first.") }
    public static func emptyScope() -> AnswerRecord { rec(.MISSING, "There are no documents here yet. Add some to this folder, or ask across all documents.") }
    public static func reset() -> AnswerRecord { rec(.ANSWERED, "Okay, starting a new conversation.") }
    public static func unsupported() -> AnswerRecord {
        rec(.UNSUPPORTED, "I can look up amounts in your files. Financial forecasts, advice and general-knowledge questions are outside this assistant's scope.")
    }

    private static let BIRTH = Rx("birth|dob", ignoreCase: true)

    public static func fact(_ subject: String?, _ pronoun: String?, _ f: Field) -> AnswerRecord {
        let label = labelPhrase(f.label), value = f.value
        let possessive: String?
        switch pronoun {
        case "his", "he", "him": possessive = "His"
        case "her", "she", "hers": possessive = "Her"
        case "their", "they", "them": possessive = "Their"
        case "its", "it": possessive = "Its"
        default: possessive = nil
        }
        let text: String
        if BIRTH.containsMatch(in: f.label), let s = subject { text = "\(s) was born on \(value)." }
        else if let p = possessive { text = "\(p) \(label) is \(value)." }
        else if let s = subject { text = "\(possessiveOf(s)) \(label) is \(value)." }
        else { text = "The \(label) is \(value)." }
        let ident = Spelling.isIdentifier(value, f.label)
        var r = rec(.ANSWERED, text)
        r.subject = subject; r.field = f.label; r.rawValue = value; r.citations = [f.citation]
        r.isIdentifier = ident; r.spelledValue = ident ? Spelling.spell(value, explicitCase: value.any(Ch.isLowerCase)) : nil
        return r
    }

    public static func identifierOwner(_ raw: String, _ f: Field, _ subject: String?) -> AnswerRecord {
        let text = subject != nil ? "\(raw) is the \(labelPhrase(f.label)) of \(subject!)." : "\(raw) is the \(labelPhrase(f.label))."
        var r = rec(.ANSWERED, text)
        r.subject = subject; r.field = f.label; r.rawValue = raw; r.citations = [f.citation]; r.isIdentifier = true; r.spelledValue = Spelling.spell(raw)
        return r
    }

    /** An answer read from prose: a whole sentence is shown as written. */
    public static func prose(_ span: ReaderSpan) -> AnswerRecord {
        let sentence = Phrasing.clean(span.citation.spanText)
        let text = sentenceCase(sentence)
        var r = rec(.ANSWERED, text)
        r.rawValue = sentence; r.citations = [span.citation]
        return r
    }

    /** Documents disagree: show every value with where it came from, and let the person choose. */
    public static func conflicting(_ fields: [Field]) -> AnswerRecord {
        let parts = fields.map { "\(whereIn($0.citation)) it's \($0.value)" }
        var r = rec(.CONFLICTING, "Your documents don't agree on this. \(joinAnd(parts).capFirst). Which one should I go with?")
        r.field = fields.first?.label; r.citations = fields.map(\.citation); r.options = fields.map(\.citation.docName)
        return r
    }

    public static func missing(_ subject: String?, _ field: String?, _ docs: [DocumentRevision]) -> AnswerRecord {
        let what: String
        if let f = field, let s = subject { what = "\(possessiveOf(s)) \(f)" } else if let f = field { what = "anything about \(f)" } else { what = "that" }
        let skipped = docs.filter { !$0.notes.skippedPages.isEmpty }
        let note = skipped.isEmpty ? "" : " Note: " + skipped.map {
            "\($0.notes.skippedPages.count) page(s) of \(friendlyName($0.name)) had no readable text, so the answer may be on a page I couldn't read."
        }.joined(separator: " ")
        var r = rec(.MISSING, "I couldn't find \(what) in your documents.\(note)", "I couldn't find \(what) in your documents.")
        r.subject = subject; r.field = field
        return r
    }

    public static func missingIdentifier(_ raw: String) -> AnswerRecord {
        var r = rec(.MISSING, "I couldn't find \(raw) in your documents."); r.rawValue = raw; return r
    }

    public static func confirmIdentifier(_ raw: String, _ candidates: [Citation]) -> AnswerRecord {
        let names = candidates.map(\.spanText)
        var r = rec(.CLARIFICATION, "I couldn't find \(raw) exactly. Did you mean \(orList(names))?")
        r.rawValue = raw; r.citations = candidates; r.options = names
        return r
    }

    public static func labelPhrase(_ label: String) -> String {
        label.kTrim.trimEndChars(":").kSplit(" ").map { w in
            w.len > 1 && w.all({ !Ch.isLetter($0) || Ch.isUpperCase($0) }) ? w : w.lowercased()
        }.joined(separator: " ")
    }

    private static let PAREN_NUM = Rx("\\(\\d+\\)")
    private static let DASHES = Rx("[-_]+")
    private static let WS = Rx("\\s+")

    /** "Leave-Policy.txt" becomes “Leave Policy”. */
    public static func friendlyName(_ fileName: String) -> String {
        let dot = fileName.lastIndexOf(".")
        let base = dot < 0 ? fileName : fileName.sub(0, dot)
        let stem = WS.replace(DASHES.replace(PAREN_NUM.replace(base, " "), " "), " ").kTrim
        return "“\(stem.isEmpty ? fileName : stem)”"
    }

    static func possessiveOf(_ name: String) -> String { name.hasSuffix("s") ? "\(name)'" : "\(name)'s" }
    static func sentenceCase(_ s: String) -> String { s.kTrim.capFirst }
    private static func whereIn(_ c: Citation) -> String {
        let at = c.locator.describe()
        return "in \(friendlyName(c.docName))" + (at.isBlank ? "," : " (\(at)),")
    }
    static func orList(_ xs: [String]) -> String { xs.count <= 1 ? (xs.first ?? "") : xs.dropLast().joined(separator: ", ") + " or " + xs.last! }
    static func joinAnd(_ xs: [String]) -> String { xs.count <= 1 ? (xs.first ?? "") : xs.dropLast().joined(separator: ", ") + " and " + xs.last! }
}
