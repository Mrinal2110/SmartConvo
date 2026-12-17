import DoReEngine
import Foundation

/**
 * The library on disk: one sealed JSON file per committed revision (and the sealed original file, for the
 * viewer). The iPhone counterpart of Android's SqliteLibraryStore + Originals.
 */
final class EncryptedLibraryStore: LibraryStore {
    private let dir = PrivateFiles.directory("library")
    private let originals = PrivateFiles.directory("originals")
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private func file(_ libraryId: String, _ docId: String) -> URL { dir.appendingPathComponent("\(libraryId)_\(docId).dore") }

    func loadAll(_ libraryId: String) -> [DocumentRevision] {
        let names = (try? FileManager.default.contentsOfDirectory(atPath: dir.path)) ?? []
        return names.filter { $0.hasPrefix(libraryId + "_") && $0.hasSuffix(".dore") }.compactMap { name in
            guard let sealed = try? Data(contentsOf: dir.appendingPathComponent(name)), let plain = try? Vault.shared.open(sealed) else { return nil }
            return try? decoder.decode(DocumentRevision.self, from: plain)
        }
    }

    func commit(_ libraryId: String, _ rev: DocumentRevision, _ replacedKey: String?) throws {
        let plain = try encoder.encode(rev)
        try PrivateFiles.write(try Vault.shared.seal(plain), to: file(libraryId, rev.docId))
    }

    func delete(_ libraryId: String, _ docId: String) {
        try? FileManager.default.removeItem(at: file(libraryId, docId))
        try? FileManager.default.removeItem(at: originals.appendingPathComponent(docId))
    }

    func saveOriginal(_ docId: String, _ bytes: [UInt8]) {
        if let sealed = try? Vault.shared.seal(Data(bytes)) { try? PrivateFiles.write(sealed, to: originals.appendingPathComponent(docId)) }
    }

    func original(_ docId: String) -> Data? {
        guard let sealed = try? Data(contentsOf: originals.appendingPathComponent(docId)) else { return nil }
        return try? Vault.shared.open(sealed)
    }
}

/** Nicknames for a library, sealed in one small file next to the library. */
final class EncryptedNicknameStore: NicknameStore {
    private let dir = PrivateFiles.directory("library")
    private func file(_ libraryId: String) -> URL { dir.appendingPathComponent("\(libraryId).nicknames") }

    func loadNicknames(_ libraryId: String) -> [String: String] {
        guard let sealed = try? Data(contentsOf: file(libraryId)), let plain = try? Vault.shared.open(sealed),
              let map = try? JSONDecoder().decode([String: String].self, from: plain) else { return [:] }
        return map
    }

    func saveNickname(_ libraryId: String, _ docId: String, _ nickname: String?) throws {
        var map = loadNicknames(libraryId)
        map[docId] = nickname
        try PrivateFiles.write(try Vault.shared.seal(try JSONEncoder().encode(map)), to: file(libraryId))
    }
}

/** Stacks for a library, sealed in one small file next to the library. */
final class EncryptedFolderStore: FolderStore {
    private let dir = PrivateFiles.directory("library")
    private func file(_ libraryId: String) -> URL { dir.appendingPathComponent("\(libraryId).stacks") }

    private func load(_ libraryId: String) -> [String: Folder] {
        guard let sealed = try? Data(contentsOf: file(libraryId)), let plain = try? Vault.shared.open(sealed),
              let map = try? JSONDecoder().decode([String: Folder].self, from: plain) else { return [:] }
        return map
    }
    private func save(_ libraryId: String, _ map: [String: Folder]) {
        if let data = try? JSONEncoder().encode(map), let sealed = try? Vault.shared.seal(data) { try? PrivateFiles.write(sealed, to: file(libraryId)) }
    }

    func loadFolders(_ libraryId: String) -> [Folder] { Array(load(libraryId).values) }
    func saveFolder(_ libraryId: String, _ folder: Folder) { var m = load(libraryId); m[folder.id] = folder; save(libraryId, m) }
    func deleteFolder(_ libraryId: String, _ folderId: String) { var m = load(libraryId); m[folderId] = nil; save(libraryId, m) }
}
