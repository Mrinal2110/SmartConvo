import Foundation

/**
 * The person's own short names for files ("@lease"), kept apart from the documents so the original file name
 * never changes and the DoRe Document JSON stays as it is. Mirrors Android's engine library/Nicknames.kt.
 */
public protocol NicknameStore: AnyObject {
    func loadNicknames(_ libraryId: String) -> [String: String]
    /** Saves [nickname] for [docId], or removes it when nil. */
    func saveNickname(_ libraryId: String, _ docId: String, _ nickname: String?) throws
}

public final class InMemoryNicknameStore: NicknameStore {
    private var data: [String: [String: String]] = [:]
    public init() {}
    public func loadNicknames(_ libraryId: String) -> [String: String] { data[libraryId] ?? [:] }
    public func saveNickname(_ libraryId: String, _ docId: String, _ nickname: String?) throws { data[libraryId, default: [:]][docId] = nickname }
}

public final class Nicknames: @unchecked Sendable {
    public static let MAX = 32
    private static let ALLOWED = Rx("^[\\p{L}\\p{N} ._\\-]+$")
    private static let SPACES = Rx("\\s+")

    private let libraryId: String
    private let store: NicknameStore
    private let lock = NSLock()
    private var byDoc: [String: String]

    public init(libraryId: String, store: NicknameStore) {
        self.libraryId = libraryId; self.store = store
        byDoc = store.loadNicknames(libraryId)
    }

    /** Trim, drop a leading @ or #, collapse spaces. Empty means "no nickname". */
    public static func clean(_ raw: String) -> String {
        var s = raw.kTrim
        while let f = s.first, f == "@" || f == "#" { s.removeFirst() }
        return SPACES.replace(s, " ").kTrim
    }

    public var all: [String: String] { lock.lock(); defer { lock.unlock() }; return byDoc }
    public func of(_ docId: String) -> String? { lock.lock(); defer { lock.unlock() }; return byDoc[docId] }

    /**
     * Sets [raw] as the nickname of [docId], or removes it when blank. Returns a message to show when the
     * nickname can't be used, or nil when saved.
     */
    public func set(_ docId: String, _ raw: String) -> String? {
        let nick = Nicknames.clean(raw)
        lock.lock(); defer { lock.unlock() }
        if nick.isEmpty {
            guard byDoc[docId] != nil else { return nil }
            do { try store.saveNickname(libraryId, docId, nil) } catch { return "Saving failed. Please try again." }
            byDoc[docId] = nil
            return nil
        }
        if nick.count > Nicknames.MAX { return "Keep the nickname to \(Nicknames.MAX) characters or fewer." }
        if !Nicknames.ALLOWED.matches(nick) { return "Use letters, numbers, spaces, dots, dashes or underscores." }
        if byDoc.contains(where: { $0.key != docId && $0.value.caseInsensitiveCompare(nick) == .orderedSame }) {
            return "Another file is already called \(nick)."
        }
        if byDoc[docId] == nick { return nil }
        do { try store.saveNickname(libraryId, docId, nick) } catch { return "Saving failed. Please try again." }
        byDoc[docId] = nick
        return nil
    }

    /** A deleted document loses its nickname. */
    public func forget(_ docId: String) {
        lock.lock(); defer { lock.unlock() }
        guard byDoc[docId] != nil else { return }
        try? store.saveNickname(libraryId, docId, nil)
        byDoc[docId] = nil
    }
}

/** "@" suggestions on the DoRe screen. Mirrors Android's engine Mentions.kt. */
public enum Mentions {
    public static let MAX_SUGGESTIONS = 6

    /** An "@" token being typed at the end of [text]: its UTF-16 start (at the "@") and the query after it. */
    public struct Token: Equatable, Sendable { public let start: Int; public let query: String }

    /**
     * The "@" token at the end of [text], if any. It only counts at the start of the text or after a space,
     * so email addresses don't trigger it; it runs to the end of the text, without a line break.
     */
    public static func token(_ text: String, marker: Character = "@") -> Token? {
        let ns = text as NSString
        let m = ns.range(of: String(marker), options: .backwards)
        guard m.location != NSNotFound else { return nil }
        if m.location > 0, let prev = Character(ns.substring(with: NSRange(location: m.location - 1, length: 1))) as Character?, !prev.isWhitespace { return nil }
        let query = ns.substring(from: m.location + 1)
        if query.contains(where: \.isNewline) || query.count > Nicknames.MAX || query.hasPrefix(" ") { return nil }
        return Token(start: m.location, query: query)
    }

    /**
     * Files for [query]: exact, then starts with, then a word starts with, then contains. On the same level a
     * nickname match beats a file-name match; then library order. At most [limit].
     */
    public static func suggest(_ query: String, _ docs: [DocumentRevision], _ nicknames: [String: String], limit: Int = MAX_SUGGESTIONS) -> [DocumentRevision] {
        let q = query.lowercased().kTrim
        if q.isEmpty { return Array(docs.prefix(limit)) }
        func level(_ s: String?) -> Int? {
            guard let s = s?.lowercased() else { return nil }
            if s == q { return 0 }
            if s.hasPrefix(q) { return 1 }
            if s.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).contains(where: { $0.hasPrefix(q) }) { return 2 }
            if s.contains(q) { return 3 }
            return nil
        }
        var ranked: [(Int, Int, Int, DocumentRevision)] = []
        for (i, d) in docs.enumerated() {
            let byNick = level(nicknames[d.docId]).map { ($0, 0) }
            let byName = level(d.name).map { ($0, 1) }
            guard let best = [byNick, byName].compactMap({ $0 }).min(by: { $0 < $1 }) else { continue }
            ranked.append((best.0, best.1, i, d))
        }
        return ranked.sorted { ($0.0, $0.1, $0.2) < ($1.0, $1.1, $1.2) }.prefix(limit).map(\.3)
    }
}
