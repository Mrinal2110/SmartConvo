import Foundation

/** Port of library/Library.kt: the explicit library, quota checked under a lock at commit. */
public enum Quota {
    public static let MAX_DOCUMENTS = 20
    public static let MAX_TEXT_BYTES: Int64 = 10_000_000
}

public enum CommitResult: Sendable {
    case committed(DocumentRevision)
    case rejected(String)
}

/** Persists committed revisions. The iPhone app supplies an encrypted file store. */
public protocol LibraryStore: AnyObject {
    func loadAll(_ libraryId: String) -> [DocumentRevision]
    /** Atomically writes [rev] and, when non-nil, removes [replacedKey]. */
    func commit(_ libraryId: String, _ rev: DocumentRevision, _ replacedKey: String?) throws
    func delete(_ libraryId: String, _ docId: String)
}

public final class InMemoryStore: LibraryStore {
    private var data: [String: [String: DocumentRevision]] = [:]
    public init() {}
    public func loadAll(_ libraryId: String) -> [DocumentRevision] { Array((data[libraryId] ?? [:]).values) }
    public func commit(_ libraryId: String, _ rev: DocumentRevision, _ replacedKey: String?) throws { data[libraryId, default: [:]][rev.docId] = rev }
    public func delete(_ libraryId: String, _ docId: String) { data[libraryId]?[docId] = nil }
}

public final class Library: @unchecked Sendable {
    public let id: String
    private let store: LibraryStore
    private let clock: () -> Int64
    private let lock = NSRecursiveLock()
    private var order: [String] = []
    private var docs: [String: DocumentRevision] = [:]
    public private(set) var index = LibraryIndex([])
    /** Incremented on every change so conversation state can be invalidated. */
    public private(set) var generation: Int64 = 0

    public init(id: String, store: LibraryStore, clock: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }) {
        self.id = id; self.store = store; self.clock = clock
        for d in store.loadAll(id).sorted(by: { $0.importedAtMillis < $1.importedAtMillis }) { order.append(d.docId); docs[d.docId] = d }
        rebuild()
    }

    public var documents: [DocumentRevision] { lock.lock(); defer { lock.unlock() }; return order.compactMap { docs[$0] } }
    public var textBytes: Int64 { lock.lock(); defer { lock.unlock() }; return docs.values.reduce(0) { $0 + $1.textBytes } }

    public func add(_ doc: ExtractedDocument) -> CommitResult { commit(doc, nil) }
    public func replace(_ docId: String, _ doc: ExtractedDocument) -> CommitResult { commit(doc, docId) }

    private func commit(_ doc: ExtractedDocument, _ replacing: String?) -> CommitResult {
        lock.lock(); defer { lock.unlock() }
        var previous: DocumentRevision? = nil
        if let r = replacing {
            guard let p = docs[r] else { return .rejected("The document to replace no longer exists.") }
            previous = p
        }
        let countAfter = docs.count + (previous == nil ? 1 : 0)
        if countAfter > Quota.MAX_DOCUMENTS {
            return .rejected("The library already has \(Quota.MAX_DOCUMENTS) active documents. Remove one before importing another.")
        }
        let used = docs.values.reduce(0) { $0 + $1.textBytes } - (previous?.textBytes ?? 0)
        if used + doc.textBytes > Quota.MAX_TEXT_BYTES {
            let free = max(Quota.MAX_TEXT_BYTES - used, 0)
            return .rejected("This document has \(Library.fmtBytes(doc.textBytes)) of text but only \(Library.fmtBytes(free)) of the 10 MB text allowance is free.")
        }
        let rev = DocumentRevision(
            docId: previous?.docId ?? UUID().uuidString.lowercased(), revision: (previous?.revision ?? 0) + 1,
            name: doc.name, format: doc.format, blocks: doc.blocks, notes: doc.notes,
            textBytes: doc.textBytes, importedAtMillis: clock(), pageCount: doc.pageCount)
        do { try store.commit(id, rev, previous?.key) }
        catch { return .rejected("Saving the document failed (\(error.localizedDescription)). The previous version is unchanged.") }
        if docs[rev.docId] == nil { order.append(rev.docId) }
        docs[rev.docId] = rev
        rebuild()
        return .committed(rev)
    }

    @discardableResult
    public func delete(_ docId: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard docs[docId] != nil else { return false }
        store.delete(id, docId)
        docs[docId] = nil
        order.removeAll { $0 == docId }
        rebuild()
        return true
    }

    public func find(_ docId: String) -> DocumentRevision? { lock.lock(); defer { lock.unlock() }; return docs[docId] }

    private func rebuild() {
        index = LibraryIndex(order.compactMap { docs[$0] })
        generation += 1
    }

    public static func fmtBytes(_ b: Int64) -> String {
        if b >= 1_000_000 { return String(format: "%.1f MB", Double(b) / 1_000_000) }
        if b >= 1_000 { return String(format: "%.1f KB", Double(b) / 1_000) }
        return "\(b) bytes"
    }
}
