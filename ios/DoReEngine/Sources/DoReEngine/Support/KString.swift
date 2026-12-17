import Foundation

/*
 * Kotlin-compatible string helpers. The Kotlin engine indexes text by UTF-16 code unit (Java strings), and
 * every citation stores [start, end) offsets in those units. To keep citations and DoRe JSON identical on
 * both platforms, the Swift engine measures and slices text the same way: through NSString / UTF-16.
 */
extension String {
    /** Length in UTF-16 code units (Kotlin's `String.length`). */
    var len: Int { utf16.count }

    /** Substring by UTF-16 offsets, end exclusive (Kotlin's `substring(start, end)`). */
    func sub(_ start: Int, _ end: Int) -> String {
        let s = Swift.max(0, Swift.min(start, len)), e = Swift.max(s, Swift.min(end, len))
        return (self as NSString).substring(with: NSRange(location: s, length: e - s))
    }

    func sub(_ start: Int) -> String { sub(start, len) }

    /** UTF-16 code unit at an offset (Kotlin's `s[i]`). */
    func u(_ i: Int) -> UInt16 { (self as NSString).character(at: i) }

    /** Kotlin's `indexOf(str, from)` in UTF-16 units; -1 when absent. */
    func indexOf(_ needle: String, from: Int = 0) -> Int {
        guard !needle.isEmpty else { return Swift.min(from, len) }
        guard from <= len else { return -1 }
        let r = (self as NSString).range(of: needle, options: .literal, range: NSRange(location: from, length: len - from))
        return r.location == NSNotFound ? -1 : r.location
    }

    /** Kotlin's `lastIndexOf(char, from)`: searches backwards starting at [from]; -1 when absent. */
    func lastIndexOf(_ c: Character, from: Int) -> Int {
        let unit = String(c).utf16.first!
        var i = Swift.min(from, len - 1)
        while i >= 0 { if u(i) == unit { return i }; i -= 1 }
        return -1
    }

    func lastIndexOf(_ c: Character) -> Int { lastIndexOf(c, from: len - 1) }

    /** Kotlin's `trim()`: drops leading and trailing whitespace. */
    var kTrim: String { trimmingCharacters(in: .whitespacesAndNewlines) }

    func trimChars(_ chars: String) -> String {
        let set = Set(chars.utf16)
        var s = 0, e = len
        while s < e && set.contains(u(s)) { s += 1 }
        while e > s && set.contains(u(e - 1)) { e -= 1 }
        return sub(s, e)
    }

    func trimStartChars(_ chars: String) -> String {
        let set = Set(chars.utf16); var s = 0
        while s < len && set.contains(u(s)) { s += 1 }
        return sub(s)
    }

    func trimEndChars(_ chars: String) -> String {
        let set = Set(chars.utf16); var e = len
        while e > 0 && set.contains(u(e - 1)) { e -= 1 }
        return sub(0, e)
    }

    /** Kotlin's `split(ch)`: keeps empty parts, including trailing ones. */
    func kSplit(_ sep: String) -> [String] { components(separatedBy: sep) }

    /** Kotlin's `lines()`. */
    var kLines: [String] { replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n").components(separatedBy: "\n") }

    /** Kotlin's `replaceFirstChar { it.uppercase() }`. */
    var capFirst: String { isEmpty ? self : prefix(1).uppercased() + dropFirst() }

    func substringBefore(_ sep: String) -> String { let i = indexOf(sep); return i < 0 ? self : sub(0, i) }
    func substringAfter(_ sep: String) -> String { let i = indexOf(sep); return i < 0 ? self : sub(i + sep.len) }

    /** Kotlin `isBlank()`. */
    var isBlank: Bool { kTrim.isEmpty }

    /** Iterates UTF-16 units as Kotlin chars. */
    var units: [UInt16] { Array(utf16) }

    func any(_ p: (UInt16) -> Bool) -> Bool { utf16.contains(where: p) }
    func all(_ p: (UInt16) -> Bool) -> Bool { utf16.allSatisfy(p) }
    func count(_ p: (UInt16) -> Bool) -> Int { utf16.reduce(0) { $0 + (p($1) ? 1 : 0) } }
    func filterUnits(_ p: (UInt16) -> Bool) -> String { let f = utf16.filter(p); return String(decoding: f, as: UTF16.self) }
}

/** Kotlin `Char` classification on a UTF-16 unit (surrogate halves count as letters, as most are). */
enum Ch {
    private static func scalar(_ c: UInt16) -> Unicode.Scalar? { Unicode.Scalar(c) }
    static func isLetter(_ c: UInt16) -> Bool {
        guard let s = scalar(c) else { return UTF16.isLeadSurrogate(c) || UTF16.isTrailSurrogate(c) }
        switch s.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter: return true
        default: return false
        }
    }
    static func isDigit(_ c: UInt16) -> Bool {
        guard let s = scalar(c) else { return false }
        return s.properties.generalCategory == .decimalNumber
    }
    static func isLetterOrDigit(_ c: UInt16) -> Bool { isLetter(c) || isDigit(c) }
    static func isWhitespace(_ c: UInt16) -> Bool {
        guard let s = scalar(c) else { return false }
        if c == 0x1C || c == 0x1D || c == 0x1E || c == 0x1F { return true }
        if c == 0xA0 || c == 0x2007 || c == 0x202F { return true } // Kotlin counts no-break spaces as whitespace
        return s.properties.isWhitespace
    }
    static func isUpperCase(_ c: UInt16) -> Bool {
        guard let s = scalar(c) else { return false }
        return s.properties.generalCategory == .uppercaseLetter
    }
    static func isLowerCase(_ c: UInt16) -> Bool {
        guard let s = scalar(c) else { return false }
        return s.properties.generalCategory == .lowercaseLetter
    }
    static func of(_ c: Character) -> UInt16 { String(c).utf16.first! }
    static func str(_ c: UInt16) -> String { String(decoding: [c], as: UTF16.self) }
}

extension Character {
    var u16: UInt16 { String(self).utf16.first! }
}
