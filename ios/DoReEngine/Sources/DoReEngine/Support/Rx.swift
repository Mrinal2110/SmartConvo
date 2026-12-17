import Foundation

/**
 * Kotlin `Regex` semantics over NSRegularExpression (ICU syntax, the same dialect as java.util.regex for
 * the patterns the engine uses: \p{L}, lookbehind, named classes). Ranges are UTF-16 offsets, like Kotlin.
 */
public final class Rx: @unchecked Sendable {
    let re: NSRegularExpression

    public init(_ pattern: String, ignoreCase: Bool = false, multiline: Bool = false) {
        var o: NSRegularExpression.Options = []
        if ignoreCase { o.insert(.caseInsensitive) }
        if multiline { o.insert(.anchorsMatchLines) }
        do { re = try NSRegularExpression(pattern: pattern, options: o) }
        catch { fatalError("Bad regex \(pattern): \(error)") }
    }

    private func ns(_ s: String) -> NSString { s as NSString }

    public func find(_ s: String, from: Int = 0) -> RxMatch? {
        let n = ns(s)
        guard from <= n.length else { return nil }
        guard let m = re.firstMatch(in: s, options: [], range: NSRange(location: from, length: n.length - from)) else { return nil }
        return RxMatch(m, n)
    }

    public func findAll(_ s: String) -> [RxMatch] {
        let n = ns(s)
        return re.matches(in: s, options: [], range: NSRange(location: 0, length: n.length)).map { RxMatch($0, n) }
    }

    public func containsMatch(in s: String) -> Bool { find(s) != nil }

    /** Kotlin `matches`: the whole input. */
    public func matches(_ s: String) -> Bool {
        let n = ns(s)
        guard let m = re.firstMatch(in: s, options: [.anchored], range: NSRange(location: 0, length: n.length)) else { return false }
        if m.range.length == n.length { return true }
        // A shorter first match does not rule out a full one (alternation order): check with an end anchor.
        let full = try? NSRegularExpression(pattern: "(?:" + re.pattern + ")\\z", options: re.options)
        return full?.firstMatch(in: s, options: [.anchored], range: NSRange(location: 0, length: n.length)) != nil
    }

    /** Kotlin `replace(input, replacement)` with `$1` group references. */
    public func replace(_ s: String, _ template: String) -> String {
        re.stringByReplacingMatches(in: s, options: [], range: NSRange(location: 0, length: ns(s).length), withTemplate: template)
    }

    /** Kotlin `replace(input) { transform }`. */
    public func replace(_ s: String, _ transform: (RxMatch) -> String) -> String {
        let n = ns(s)
        var out = "", last = 0
        for m in re.matches(in: s, options: [], range: NSRange(location: 0, length: n.length)) {
            out += n.substring(with: NSRange(location: last, length: m.range.location - last))
            out += transform(RxMatch(m, n))
            last = m.range.location + m.range.length
        }
        out += n.substring(from: last)
        return out
    }

    /** Kotlin `split(input)`: keeps empty parts. */
    public func split(_ s: String) -> [String] {
        let n = ns(s)
        var out: [String] = [], last = 0
        for m in re.matches(in: s, options: [], range: NSRange(location: 0, length: n.length)) {
            if m.range.length == 0 && (m.range.location == 0 || m.range.location == n.length) { continue }
            out.append(n.substring(with: NSRange(location: last, length: m.range.location - last)))
            last = m.range.location + m.range.length
        }
        out.append(n.substring(from: last))
        return out
    }

    public static func escape(_ s: String) -> String { NSRegularExpression.escapedPattern(for: s) }
}

public struct RxMatch {
    private let m: NSTextCheckingResult
    private let n: NSString
    init(_ m: NSTextCheckingResult, _ n: NSString) { self.m = m; self.n = n }

    /** The whole match. */
    public var value: String { n.substring(with: m.range) }
    /** First UTF-16 offset of the match. */
    public var first: Int { m.range.location }
    /** Last UTF-16 offset of the match (inclusive, like Kotlin `range.last`). */
    public var last: Int { m.range.location + m.range.length - 1 }
    /** End offset, exclusive. */
    public var end: Int { m.range.location + m.range.length }

    /** Kotlin `groupValues[i]`: "" when the group did not take part. */
    public func g(_ i: Int) -> String {
        guard i < m.numberOfRanges else { return "" }
        let r = m.range(at: i)
        return r.location == NSNotFound ? "" : n.substring(with: r)
    }

    /** Kotlin `groups[i]`: nil when the group did not take part. */
    public func group(_ i: Int) -> String? {
        guard i < m.numberOfRanges else { return nil }
        let r = m.range(at: i)
        return r.location == NSNotFound ? nil : n.substring(with: r)
    }

    /** [start, end) of a group, nil when it did not take part. */
    public func range(_ i: Int) -> (start: Int, end: Int)? {
        guard i < m.numberOfRanges else { return nil }
        let r = m.range(at: i)
        return r.location == NSNotFound ? nil : (r.location, r.location + r.length)
    }
}
