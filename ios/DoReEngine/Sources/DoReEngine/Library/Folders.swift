import Foundation

/**
 * Port of library/Folders.kt. A user-made group of documents, shown to people as a "Stack" (the code keeps
 * the older name Folder). The name is only a label for browsing: no answer, search or suggestion may depend on
 * it. A document can be in several stacks (a stack is a light grouping, never a move), and removing a stack
 * never removes its documents.
 */
public struct FolderReport: Codable, Equatable, Sendable {
    public var text: String, sourceKeys: Set<String>, madeAtMillis: Int64
}

public struct Folder: Codable, Equatable, Sendable, Identifiable {
    public var id: String
    public var name: String
    public var docIds: [String]
    public var createdAtMillis: Int64
    public var report: FolderReport?

    /** True when a report exists but its documents have since changed (added, removed or replaced). */
    public func reportNeedsUpdate(_ live: [DocumentRevision]) -> Bool {
        guard let r = report else { return false }
        return r.sourceKeys != Set(live.filter { docIds.contains($0.docId) }.map(\.key))
    }
}

public protocol FolderStore: AnyObject {
    func loadFolders(_ libraryId: String) -> [Folder]
    func saveFolder(_ libraryId: String, _ folder: Folder)
    func deleteFolder(_ libraryId: String, _ folderId: String)
}

public final class InMemoryFolderStore: FolderStore {
    private var data: [String: [String: Folder]] = [:]
    public init() {}
    public func loadFolders(_ libraryId: String) -> [Folder] { Array((data[libraryId] ?? [:]).values) }
    public func saveFolder(_ libraryId: String, _ folder: Folder) { data[libraryId, default: [:]][folder.id] = folder }
    public func deleteFolder(_ libraryId: String, _ folderId: String) { data[libraryId]?[folderId] = nil }
}

/** The stacks of one library. Every change is written through to the store. */
public final class Folders: @unchecked Sendable {
    public static let MAX_NAME = 40
    private let libraryId: String
    private let store: FolderStore
    private let clock: () -> Int64
    private let lock = NSRecursiveLock()
    private var order: [String] = []
    private var folders: [String: Folder] = [:]

    public init(libraryId: String, store: FolderStore, clock: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }) {
        self.libraryId = libraryId; self.store = store; self.clock = clock
        for f in store.loadFolders(libraryId).sorted(by: { $0.createdAtMillis < $1.createdAtMillis }) { order.append(f.id); folders[f.id] = f }
    }

    public var all: [Folder] { lock.lock(); defer { lock.unlock() }; return order.compactMap { folders[$0] } }
    public func find(_ id: String) -> Folder? { lock.lock(); defer { lock.unlock() }; return folders[id] }

    /** Every stack the document is in, oldest first. */
    public func stacksOf(_ docId: String) -> [Folder] { all.filter { $0.docIds.contains(docId) } }

    /** "New stack", or "New stack 2" when that name is taken. The person can rename it. */
    public func suggestName() -> String {
        let taken = Set(all.map { $0.name.kTrim.lowercased() })
        var n = 1
        while true {
            let name = n == 1 ? "New stack" : "New stack \(n)"
            if !taken.contains(name.lowercased()) { return name }
            n += 1
        }
    }

    /** Makes a stack holding [docIds]; they stay in any other stack too. */
    @discardableResult
    public func create(_ name: String, _ docIds: [String]) -> Folder {
        lock.lock(); defer { lock.unlock() }
        let folder = Folder(id: UUID().uuidString.lowercased(), name: Folders.cleanName(name) ?? suggestName(), docIds: [], createdAtMillis: clock(), report: nil)
        order.append(folder.id)
        put(folder)
        _ = addLocked(folder.id, docIds)
        return folders[folder.id]!
    }

    @discardableResult
    public func rename(_ id: String, _ name: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard var f = folders[id], let clean = Folders.cleanName(name) else { return false }
        f.name = clean; put(f); return true
    }

    @discardableResult
    public func add(_ id: String, _ docIds: [String]) -> Bool { lock.lock(); defer { lock.unlock() }; return addLocked(id, docIds) }

    @discardableResult
    public func remove(_ id: String, _ docIds: [String]) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard var f = folders[id] else { return false }
        let gone = Set(docIds)
        f.docIds = f.docIds.filter { !gone.contains($0) }; put(f); return true
    }

    /** Deletes the stack only; its documents stay in the library. */
    @discardableResult
    public func delete(_ id: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard folders.removeValue(forKey: id) != nil else { return false }
        order.removeAll { $0 == id }
        store.deleteFolder(libraryId, id)
        return true
    }

    /** Forgets documents that are no longer in the library. Call after a library change. */
    public func sync(_ liveDocIds: Set<String>) {
        lock.lock(); defer { lock.unlock() }
        for f in all where f.docIds.contains(where: { !liveDocIds.contains($0) }) {
            var c = f; c.docIds = f.docIds.filter { liveDocIds.contains($0) }; put(c)
        }
    }

    /** Stacks as "#" candidates. */
    public func candidates() -> [Mentions.Candidate] {
        all.map { Mentions.Candidate(id: $0.id, label: $0.name, detail: $0.docIds.count == 1 ? "1 file" : "\($0.docIds.count) files", names: [$0.name]) }
    }

    private func addLocked(_ id: String, _ docIds: [String]) -> Bool {
        guard var target = folders[id] else { return false }
        for d in docIds where !target.docIds.contains(d) { target.docIds.append(d) }
        put(target)
        return true
    }

    private func put(_ f: Folder) { store.saveFolder(libraryId, f); folders[f.id] = f }

    private static let WS = Rx("\\s+")
    static func cleanName(_ name: String) -> String? {
        let c = String(WS.replace(name.kTrim, " ").prefix(MAX_NAME))
        return c.isEmpty ? nil : c
    }
}
