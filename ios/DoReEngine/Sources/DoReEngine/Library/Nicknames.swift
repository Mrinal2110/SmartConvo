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
        if nick.count > Nicknames.MAX { return "Keep it under \(Nicknames.MAX) characters." }
        if !Nicknames.ALLOWED.matches(nick) { return "Use letters, numbers, spaces, dots, dashes or underscores." }
        if byDoc.contains(where: { $0.key != docId && $0.value.caseInsensitiveCompare(nick) == .orderedSame }) {
            return "Another file is already called \(nick)."
        }
        if byDoc[docId] == nick { return nil }
        do { try store.saveNickname(libraryId, docId, nick) } catch { return "Saving failed. Please try again." }
        byDoc[docId] = nick
        return nil
    }

    /** Drops nicknames of documents that no longer exist. */
    public func sync(_ liveDocIds: Set<String>) {
        lock.lock(); defer { lock.unlock() }
        for id in byDoc.keys where !liveDocIds.contains(id) { try? store.saveNickname(libraryId, id, nil); byDoc[id] = nil }
    }

    /** A deleted document loses its nickname. */
    public func forget(_ docId: String) {
        lock.lock(); defer { lock.unlock() }
        guard byDoc[docId] != nil else { return }
        try? store.saveNickname(libraryId, docId, nil)
        byDoc[docId] = nil
    }
}

/**
 * "@" (a file, by nickname or name) and "#" (a stack) while typing a question. Port of Mentions in
 * library/Nicknames.kt: pure text logic, so every app shows the same suggestions in the same order.
 */
public enum Mentions {
    public static let MAX_SUGGESTIONS = 6

    /** The "@lea" or "#tax" being typed just before the cursor. Offsets are UTF-16. */
    public struct Token: Equatable, Sendable { public let sigil: Character; public let query: String; public let start: Int; public let end: Int }

    /** Something that can be mentioned: [names] are matched (nickname first, then the file name). */
    public struct Candidate: Equatable, Sendable {
        public let id: String, label: String, detail: String?, names: [String]
        public init(id: String, label: String, detail: String?, names: [String]) { self.id = id; self.label = label; self.detail = detail; self.names = names }
    }

    public static func active(_ text: String, cursor: Int? = nil) -> Token? {
        let ns = text as NSString
        let end = min(max(cursor ?? ns.length, 0), ns.length)
        func ch(_ i: Int) -> Character { Character(ns.substring(with: NSRange(location: i, length: 1))) }
        var i = end - 1
        while i >= 0 && !ch(i).isWhitespace && ch(i) != "@" && ch(i) != "#" { i -= 1 }
        if i < 0 || (ch(i) != "@" && ch(i) != "#") { return nil }
        if i > 0 && !ch(i - 1).isWhitespace { return nil } // an email address or "C#", not a mention
        return Token(sigil: ch(i), query: ns.substring(with: NSRange(location: i + 1, length: end - i - 1)), start: i, end: end)
    }

    /** Best matches first: exact, then starts-with, then a word starting with it, then contains. */
    public static func suggest(_ query: String, _ candidates: [Candidate], limit: Int = MAX_SUGGESTIONS) -> [Candidate] {
        let q = query.kTrim.lowercased()
        if q.isEmpty { return Array(candidates.prefix(limit)) }
        func score(_ c: Candidate) -> Int? {
            c.names.enumerated().compactMap { idx, raw -> Int? in
                let n = raw.lowercased()
                let base: Int?
                if n == q { base = 0 }
                else if n.hasPrefix(q) { base = 1 }
                else if n.split(whereSeparator: { " _-.".contains($0) }).contains(where: { $0.hasPrefix(q) }) { base = 2 }
                else if n.contains(q) { base = 3 }
                else { base = nil }
                return base.map { $0 * 2 + min(idx, 1) } // the nickname wins over the file name at the same level
            }.min()
        }
        let scored = candidates.enumerated().compactMap { i, c in score(c).map { (c, $0, i) } }
        return scored.sorted { ($0.1, $0.2) < ($1.1, $1.2) }.prefix(limit).map(\.0)
    }

    /** The question with the mention token taken out (the scope chip carries it instead). */
    public static func remove(_ text: String, _ token: Token) -> String {
        let ns = text as NSString
        let rest = ns.substring(from: token.end).drop(while: { $0.isWhitespace })
        let out = ns.substring(to: token.start) + rest
        return token.start == 0 ? String(out.drop(while: { $0.isWhitespace })) : out
    }

    /** A file as a candidate: its nickname first, then its file name. */
    public static func file(_ d: DocumentRevision, nickname: String?) -> Candidate {
        Candidate(id: d.docId, label: nickname ?? d.name, detail: nickname == nil ? nil : d.name, names: [nickname, d.name].compactMap { $0 })
    }
}
