import CryptoKit
import Foundation
import Security

/**
 * Encryption at rest for document text, names and chats: the iPhone side of Android's Vault.kt.
 * A random 256-bit data key seals values with AES-GCM; the key lives only in the Keychain, readable
 * after first unlock on this device and never synced or backed up. Values use the same "v1:" envelope
 * as Android (base64 of nonce, ciphertext and tag), so the format is the same on both phones.
 */
final class Vault: @unchecked Sendable {
    static let shared = Vault()
    private static let PREFIX = "v1:"
    private static let account = "dore.vault.datakey"
    private let key: SymmetricKey

    private init() { key = Vault.loadOrCreateKey() }

    func seal(_ plain: Data) throws -> Data { try AES.GCM.seal(plain, using: key).combined! }
    func open(_ sealed: Data) throws -> Data { try AES.GCM.open(AES.GCM.SealedBox(combined: sealed), using: key) }

    func seal(_ plain: String?) -> String? {
        guard let plain, let box = try? seal(Data(plain.utf8)) else { return nil }
        return Vault.PREFIX + box.base64EncodedString()
    }

    func open(_ stored: String?) -> String? {
        guard let stored else { return nil }
        guard stored.hasPrefix(Vault.PREFIX) else { return stored }
        guard let raw = Data(base64Encoded: String(stored.dropFirst(Vault.PREFIX.count))), let plain = try? open(raw) else { return nil }
        return String(decoding: plain, as: UTF8.self)
    }

    private static func loadOrCreateKey() -> SymmetricKey {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: account,
            kSecReturnData as String: true, kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        if SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data { return SymmetricKey(data: data) }
        let key = SymmetricKey(size: .bits256)
        let data = key.withUnsafeBytes { Data($0) }
        let add: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: account, kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        ]
        SecItemAdd(add as CFDictionary, nil)
        return key
    }
}

/** Files that hold personal data: complete file protection and never in iCloud or device backups. */
enum PrivateFiles {
    static func directory(_ name: String) -> URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        var dir = base.appendingPathComponent(name, isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)
        return dir
    }

    static func write(_ data: Data, to url: URL) throws {
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
}
