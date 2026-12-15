import Foundation

/** Bullets, numbers and tick marks at the start of a line. Port of index/ListMarkers.kt. */
public enum ListMarkers {
    public enum Kind { case BULLET, NUMBER, LETTER, ROMAN, TICKED, CROSSED, EMPTY_BOX }
    public struct Marker { public let kind: Kind; public let token: String; public let end: Int }

    private static let BULLETS = Set("•●○◦▪■◆◇❖‣⁃∙·★☆►▶▸➢➤➔→⇒◘◙✦✧»".utf16)
    private static let TICKS = Set("✓✔☑✅".utf16)
    private static let CROSSES = Set("✗✘☒❌".utf16)
    private static let BOXES = Set("☐□".utf16)
    private static let PRIVATE_BULLETS: Set<UInt16> = [0xF0B7, 0xF0A7, 0xF076, 0xF0D8, 0xF0A8, 0xF06E, 0xF0E0, 0xF0D7, 0xF0AE, 0xF071]
    private static let PRIVATE_TICKS: Set<UInt16> = [0xF0FC, 0xF0FE]

    private static let NUMBERED = Rx("^\\s*(\\(?\\d{1,3}[A-Z]?[.)](?!\\d)|\\(\\d{1,3}[A-Z]?\\))\\s+")
    private static let LETTERED = Rx("^\\s*(\\(?[a-z][.)]|\\([a-z]\\))\\s+")
    private static let ROMAN = Rx("^\\s*(\\(?(?:i{1,3}|iv|v|vi{1,3}|ix|x)[.)]|\\((?:i{1,3}|iv|v|vi{1,3}|ix|x)\\))\\s+", ignoreCase: true)
    private static let DASH = Rx("^\\s*([-–—*+])\\s+(?=\\p{L})")

    public static func of(_ line: String) -> Marker? {
        let u = line.units
        guard let start = u.firstIndex(where: { !Ch.isWhitespace($0) }) else { return nil }
        let c = u[start]
        func sym(_ kind: Kind) -> Marker {
            var e = start + 1
            while e < u.count && Ch.isWhitespace(u[e]) { e += 1 }
            return Marker(kind: kind, token: Ch.str(c), end: e)
        }
        if BULLETS.contains(c) || PRIVATE_BULLETS.contains(c) || isEmojiBullet(line, start) { return sym(.BULLET) }
        if TICKS.contains(c) || PRIVATE_TICKS.contains(c) { return sym(.TICKED) }
        if CROSSES.contains(c) { return sym(.CROSSED) }
        if BOXES.contains(c) { return sym(.EMPTY_BOX) }
        if let m = ROMAN.find(line), m.g(1).trimChars("().").len <= 4, !looksLikeWord(m) { return Marker(kind: .ROMAN, token: m.g(1), end: m.last + 1) }
        if let m = LETTERED.find(line) { return Marker(kind: .LETTER, token: m.g(1), end: m.last + 1) }
        if let m = NUMBERED.find(line) { return Marker(kind: .NUMBER, token: m.g(1), end: m.last + 1) }
        if let m = DASH.find(line) { return Marker(kind: .BULLET, token: m.g(1), end: m.last + 1) }
        return nil
    }

    private static func looksLikeWord(_ m: RxMatch) -> Bool { !m.g(1).contains(where: { $0 == "." || $0 == ")" || $0 == "(" }) }

    private static func isEmojiBullet(_ line: String, _ i: Int) -> Bool {
        let n = line as NSString
        let c = n.character(at: i)
        var cp = UInt32(c)
        if UTF16.isLeadSurrogate(c), i + 1 < n.length { cp = 0x10000 + ((UInt32(c) - 0xD800) << 10) + (UInt32(n.character(at: i + 1)) - 0xDC00) }
        return (0x1F446 ... 0x1F449).contains(cp) || cp == 0x1F539 || cp == 0x1F538 || cp == 0x1F4CC || cp == 0x2705
    }

    /** The line without its marker (and the offset where the rest starts). */
    public static func strip(_ line: String) -> (String, Int) {
        guard let m = of(line) else { return (line, 0) }
        return (line.sub(m.end), m.end)
    }

    /** Removes bullet symbols from answer text (numbers such as "(b)" are kept). */
    public static func clean(_ text: String) -> String {
        text.kLines.map { l -> String in
            if let m = of(l), [.BULLET, .TICKED, .CROSSED, .EMPTY_BOX].contains(m.kind), m.token.len == 1, !Ch.isLetterOrDigit(m.token.u(0)) { return l.sub(m.end) }
            return l
        }.joined(separator: "\n").filterUnits { !PRIVATE_BULLETS.contains($0) && !PRIVATE_TICKS.contains($0) }
    }
}
