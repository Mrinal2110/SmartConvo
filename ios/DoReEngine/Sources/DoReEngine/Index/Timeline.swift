import Foundation

/** java.time.YearMonth, the part the engine uses. */
public struct YearMonth: Comparable, Hashable, Sendable {
    public let year: Int, month: Int
    public init(_ year: Int, _ month: Int) { self.year = year; self.month = month }
    public static func now(calendar: Calendar = .current) -> YearMonth {
        let c = calendar.dateComponents([.year, .month], from: Date())
        return YearMonth(c.year!, c.month!)
    }
    public static func < (a: YearMonth, b: YearMonth) -> Bool { (a.year, a.month) < (b.year, b.month) }
    public func isBefore(_ o: YearMonth) -> Bool { self < o }
    /** Whole months from self to [o]. */
    public func monthsUntil(_ o: YearMonth) -> Int { (o.year - year) * 12 + (o.month - month) }
}

/** A dated entry such as "Senior Analyst | Google [Aug 2019 – Mar 2023]". [end] is nil when ongoing. */
public struct TimelineEntry: Sendable {
    public let title: String, rangeText: String, start: YearMonth, end: YearMonth?, citation: Citation
    public var ongoing: Bool { end == nil }
    public var titleTokens: [String] { Text.tokens(title) }
    public func endOr(_ today: YearMonth) -> YearMonth { end ?? today }
    public func covers(_ year: Int, _ today: YearMonth) -> Bool { start.year <= year && year <= endOr(today).year }
}

/** Finds dated entries (jobs, roles, projects, study periods) in extracted blocks. Port of index/Timeline.kt. */
public enum Timeline {
    private static let MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private static let POINT = "(?:\(MON)\\.?,?\\s+)?((?:19|20)\\d{2}|['’]\\d{2})"
    private static let NUMERIC_POINT = "(0?[1-9]|1[0-2])[/.](\\d{4})"
    private static let OPEN = "(present|current|now|today|till date|to date|date|ongoing)"

    public static let RANGE = Rx(
        "(?<![\\p{L}\\p{N}/])(?:(?:\(POINT)|\(NUMERIC_POINT))\\s*(?:-|–|—|to|until|till)\\s*(?:\(POINT)|\(NUMERIC_POINT)|\(OPEN))|since\\s+\(POINT))(?![\\p{L}\\p{N}])",
        ignoreCase: true
    )

    private static let MONTHS = ["jan": 1, "feb": 2, "mar": 3, "apr": 4, "may": 5, "jun": 6, "jul": 7, "aug": 8, "sep": 9, "oct": 10, "nov": 11, "dec": 12]
    private static let TRIM = " \t[({|,;:–—-•·\u{200b}\u{200c}\u{200d}\u{00a0}\u{feff}"
    private static let TRIM_SET = Set(TRIM.utf16)
    private static let CONNECTORS: Set<String> = ["&", "|", "of", "and", "at", "the", "for", "in", "-", "–", "—", "/", "@", ","]
    private static let MAX_TITLE_WORDS = 14
    private static let WS = Rx("\\s+")
    private static let NONSPACE = Rx("\\S+")

    /** True when a line holds a dated entry, so extractors keep it as its own block. */
    public static func isEntryLine(_ line: String) -> Bool {
        guard let m = RANGE.find(line) else { return false }
        let before = line.sub(0, m.first).trimChars(TRIM)
        return WS.split(before).filter { !$0.isBlank }.count <= MAX_TITLE_WORDS
    }

    public static func extract(_ docs: [DocumentRevision]) -> [TimelineEntry] {
        docs.flatMap { doc in doc.blocks.enumerated().flatMap { bi, b in entriesIn(doc, b, bi > 0 ? doc.blocks[bi - 1] : nil) } }
    }

    private static func entriesIn(_ doc: DocumentRevision, _ b: Block, _ previous: Block?) -> [TimelineEntry] {
        let text = b.text
        var out: [TimelineEntry] = []
        var floor = 0
        for m in RANGE.findAll(text) {
            guard let (start, end) = parse(m) else { continue }
            if let end, end.isBefore(start) { continue }
            let rangeText = pretty(m)
            let titleRange = titleBefore(text, max(floor, text.lastIndexOf("\n", from: m.first - 1) + 1), m.first)
            var citation: Citation? = nil
            var title: String? = nil
            if let tr = titleRange {
                citation = Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, tr.0, m.last + 1, text)
                title = text.sub(tr.0, tr.1)
            } else if let after = titleAfter(text, m.last + 1) {
                citation = Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, m.first, after.1, text)
                title = text.sub(after.0, after.1)
            }
            if let citation, let title {
                out.append(TimelineEntry(title: clean(title), rangeText: rangeText, start: start, end: end, citation: citation))
            } else {
                var prevLine = previousLine(text, m.first)
                if prevLine == nil, let p = previous, p.text.len < 120 { prevLine = p.text.kLines.last }
                if let pl = prevLine, (1 ... MAX_TITLE_WORDS).contains(WS.split(pl).filter { !$0.isBlank }.count) {
                    let cit = Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, m.first, m.last + 1, text)
                    out.append(TimelineEntry(title: clean(pl), rangeText: rangeText, start: start, end: end, citation: cit))
                }
            }
            floor = m.last + 1
        }
        return out
    }

    /** The title before a range on the same line, or the title-case run before it in run-on text. [start, end). */
    private static func titleBefore(_ text: String, _ lineStart: Int, _ rangeStart: Int) -> (Int, Int)? {
        let u = text.units
        var e = rangeStart
        while e > lineStart && TRIM_SET.contains(u[e - 1]) { e -= 1 }
        var s = lineStart
        while s < e && (TRIM_SET.contains(u[s]) || (u[s] == Ch.of("o") && s + 1 < e && Ch.isWhitespace(u[s + 1]) && s == lineStart)) { s += 1 }
        if s >= e { return nil }
        if text.sub(s, e).count(Ch.isLetter) < 2 { return nil }
        let words = wordSpans(text, s, e)
        if words.isEmpty { return nil }
        if words.count <= MAX_TITLE_WORDS && !text.sub(s, e).contains(". ") { return (s, e) }
        var i = words.count - 1
        while i >= 0 && isTitleWord(text.sub(words[i].0, words[i].1)) { i -= 1 }
        var first = i + 1
        while first < words.count {
            let w = text.sub(words[first].0, words[first].1)
            let letters = w.units.filter(Ch.isLetter)
            if CONNECTORS.contains(w) || (letters.count >= 3 && letters.allSatisfy(Ch.isUpperCase) && first < words.count - 1) { first += 1 } else { break }
        }
        if first >= words.count || words.count - first > MAX_TITLE_WORDS { return nil }
        return (words[first].0, e)
    }

    private static func titleAfter(_ text: String, _ from: Int) -> (Int, Int)? {
        let u = text.units
        let nl = text.indexOf("\n", from: from)
        let lineEnd = nl < 0 ? u.count : nl
        let closers = Set("])}".utf16)
        var s = from
        while s < lineEnd && (TRIM_SET.contains(u[s]) || closers.contains(u[s])) { s += 1 }
        var e = lineEnd
        while e > s && TRIM_SET.contains(u[e - 1]) { e -= 1 }
        if s >= e { return nil }
        let n = wordSpans(text, s, e).count
        if text.sub(s, e).count(Ch.isLetter) < 2 { return nil }
        return (1 ... MAX_TITLE_WORDS).contains(n) ? (s, e) : nil
    }

    private static func previousLine(_ text: String, _ rangeStart: Int) -> String? {
        let lineStart = text.lastIndexOf("\n", from: rangeStart - 1)
        if lineStart <= 0 { return nil }
        let prevStart = text.lastIndexOf("\n", from: lineStart - 1) + 1
        let t = text.sub(prevStart, lineStart).trimChars(TRIM)
        return t.isEmpty ? nil : t
    }

    private static func isTitleWord(_ w: String) -> Bool {
        if CONNECTORS.contains(w) { return true }
        guard let c = w.units.first(where: Ch.isLetterOrDigit) else { return w.all { "&|/()-–—".utf16.contains($0) } }
        return Ch.isUpperCase(c) || Ch.isDigit(c)
    }

    private static func wordSpans(_ text: String, _ s: Int, _ e: Int) -> [(Int, Int)] {
        NONSPACE.findAll(text.sub(s, e)).map { (s + $0.first, s + $0.end) }
    }

    private static func clean(_ t: String) -> String { WS.replace(t, " ").trimChars(TRIM) }

    static func parse(_ m: RxMatch) -> (YearMonth, YearMonth?)? {
        // Groups: 1 mon, 2 year | 3 num month, 4 year || 5 mon, 6 year | 7 num month, 8 year | 9 open || since: 10 mon, 11 year
        if !m.g(11).isEmpty { return (YearMonth(year(m.g(11)), month(m.g(10)) ?? 1), nil) }
        let start: YearMonth
        if !m.g(2).isEmpty { start = YearMonth(year(m.g(2)), month(m.g(1)) ?? 1) }
        else if !m.g(4).isEmpty { start = YearMonth(Int(m.g(4))!, Int(m.g(3))!) }
        else { return nil }
        let end: YearMonth?
        if !m.g(6).isEmpty { end = YearMonth(year(m.g(6)), month(m.g(5)) ?? 12) }
        else if !m.g(8).isEmpty { end = YearMonth(Int(m.g(8))!, Int(m.g(7))!) }
        else if !m.g(9).isEmpty { end = nil }
        else { return nil }
        return (start, end)
    }

    /** "2019", "'19" (a two-digit year is this century unless that would be in the future). */
    private static func year(_ s: String) -> Int {
        if s.len == 4 { return Int(s)! }
        let n = Int(String(s.suffix(2)))!
        return 2000 + n <= YearMonth.now().year + 1 ? 2000 + n : 1900 + n
    }

    private static let NAMES = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

    /** The range written one way whatever the document did: "03/2021 to 06/2025" becomes "Mar 2021 – Jun 2025". */
    public static func pretty(_ m: RxMatch) -> String {
        func point(_ mon: String, _ y: String, _ numMon: String, _ numYear: String) -> String {
            if !y.isEmpty { return [month(mon).map { NAMES[$0 - 1] }, String(year(y))].compactMap { $0 }.joined(separator: " ") }
            return "\(NAMES[Int(numMon)! - 1]) \(numYear)"
        }
        if !m.g(11).isEmpty { return point(m.g(10), m.g(11), "", "") + " – Present" }
        let start = point(m.g(1), m.g(2), m.g(3), m.g(4))
        let end = !m.g(9).isEmpty ? m.g(9).capFirst : point(m.g(5), m.g(6), m.g(7), m.g(8))
        return "\(start) – \(end)"
    }

    private static func month(_ s: String) -> Int? { s.isEmpty ? nil : MONTHS[String(s.lowercased().prefix(3))] }
}
