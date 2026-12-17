import Foundation

/** java.time.LocalDate, the part the engine uses (proleptic Gregorian, validated). */
public struct LocalDate: Comparable, Hashable, Sendable, CustomStringConvertible {
    public let year: Int, month: Int, day: Int
    /** nil for an impossible date (31 February). */
    public init?(_ y: Int, _ m: Int, _ d: Int) {
        guard (1 ... 12).contains(m), d >= 1, d <= LocalDate.daysIn(y, m) else { return nil }
        year = y; month = m; day = d
    }
    static func daysIn(_ y: Int, _ m: Int) -> Int {
        switch m {
        case 2: return (y % 4 == 0 && y % 100 != 0) || y % 400 == 0 ? 29 : 28
        case 4, 6, 9, 11: return 30
        default: return 31
        }
    }
    public static func < (a: LocalDate, b: LocalDate) -> Bool { (a.year, a.month, a.day) < (b.year, b.month, b.day) }
    private static let NAMES = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]
    /** "d MMMM yyyy", as Dates.display. */
    public var description: String { "\(day) \(LocalDate.NAMES[month - 1]) \(year)" }
}

public enum ParsedDate: Equatable, Sendable {
    case exact(LocalDate, String)
    case ambiguous([LocalDate], String)
}

/** Port of math/Values.kt Dates.find. */
public enum Dates {
    private static let MONTHS = ["jan": 1, "feb": 2, "mar": 3, "apr": 4, "may": 5, "jun": 6, "jul": 7, "aug": 8, "sep": 9, "oct": 10, "nov": 11, "dec": 12]
    private static let MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private static let DMY = Rx("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?\(MON)\\.?,?\\s+(\\d{4})\\b", ignoreCase: true)
    private static let MDY = Rx("\\b\(MON)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})\\b", ignoreCase: true)
    private static let ISO = Rx("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private static let NUMERIC = Rx("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})\\b")

    public static func find(_ text: String) -> ParsedDate? {
        func month(_ s: String) -> Int { MONTHS[String(s.lowercased().prefix(3))]! }
        if let m = DMY.find(text) { return LocalDate(Int(m.g(3))!, month(m.g(2)), Int(m.g(1))!).map { .exact($0, m.value) } }
        if let m = MDY.find(text) { return LocalDate(Int(m.g(3))!, month(m.g(1)), Int(m.g(2))!).map { .exact($0, m.value) } }
        if let m = ISO.find(text) { return LocalDate(Int(m.g(1))!, Int(m.g(2))!, Int(m.g(3))!).map { .exact($0, m.value) } }
        if let m = NUMERIC.find(text) {
            let a = Int(m.g(1))!, b = Int(m.g(2))!, y = Int(m.g(3))!
            let dmy = LocalDate(y, b, a), mdy = LocalDate(y, a, b)
            if let d = dmy, let e = mdy, d != e { return .ambiguous([d, e], m.value) }
            if let d = dmy { return .exact(d, m.value) }
            if let e = mdy { return .exact(e, m.value) }
        }
        return nil
    }
}

/** Spoken spelling of identifiers. Port of math/Values.kt Spelling. */
public enum Spelling {
    private static let DIGITS = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]
    private static let SYMBOLS: [Character: String] = [
        "-": "hyphen", "–": "en dash", "—": "em dash", "/": "slash", "\\": "backslash", ".": "dot",
        "_": "underscore", " ": "space", "#": "hash", ":": "colon", "+": "plus", "@": "at", "&": "and",
    ]
    private static let LABEL_SAYS = Rx("\\b(id|serial|sku|code|ref|reference|number|no|part|account|invoice|order|licen[cs]e)\\b", ignoreCase: true)

    /** "AB-00924" becomes "A, B, hyphen, zero, zero, nine, two, four". */
    public static func spell(_ value: String, explicitCase: Bool = false) -> String {
        value.map { c -> String in
            let u = c.u16
            if c.isASCII, let d = c.wholeNumberValue { return DIGITS[d] }
            if Ch.isLetter(u) && explicitCase && Ch.isLowerCase(u) { return "lowercase \(c)" }
            if Ch.isLetter(u) && explicitCase && Ch.isUpperCase(u) { return "capital \(c)" }
            if Ch.isLetter(u) { return c.uppercased() }
            return SYMBOLS[c] ?? String(format: "symbol U+%04X", Int(u))
        }.joined(separator: ", ")
    }

    public static func isIdentifier(_ value: String, _ label: String? = nil) -> Bool {
        let v = value.kTrim
        if v.isEmpty || v.len > 40 { return false }
        if Dates.find(v) != nil { return false }
        let labelSays = label.map { LABEL_SAYS.containsMatch(in: $0) } ?? false
        let shape = !v.contains(" ") && v.any(Ch.isDigit) && (v.any(Ch.isLetter) || v.contains(where: { "-–/_.".contains($0) }) || v.hasPrefix("0"))
        return shape || (labelSays && !v.contains(" ") && v.any(Ch.isLetterOrDigit))
    }
}
