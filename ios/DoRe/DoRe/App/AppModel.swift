import DoReEngine
import Foundation
import SwiftUI

/** What a question is limited to: one file ("@") or one stack ("#"). */
struct AskScope: Equatable {
    let sigil: Character
    let id: String
    let label: String
    var chip: String { String(sigil) + label }
}

/** One turn in the DoRe chat: the question, then the answer once it is ready. */
struct ChatTurn: Identifiable, Equatable {
    let id = UUID()
    let question: String
    /** "@file" or "#stack" the question was scoped to, if any. */
    var scopeName: String? = nil
    var answer: AnswerRecord?
}

/**
 * The app's state: the encrypted library, the answer engine and the chat. The iPhone counterpart of Android's
 * view models. Heavy work (reading files, answering) runs off the main thread; the UI only sees results.
 */
@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var documents: [DocumentRevision] = []
    @Published private(set) var turns: [ChatTurn] = []
    @Published private(set) var importing: String? = nil
    @Published private(set) var thinking = false
    @Published var notice: String? = nil
    /** docId → the person's nickname for it. */
    @Published private(set) var nicknames: [String: String] = [:]
    /** The file chosen with "@": questions go to it alone until the chip is removed. */
    @Published var scope: AskScope? = nil
    /** The person's stacks (light groups of files; a file can be in several). */
    @Published private(set) var stacks: [Folder] = []

    let store: EncryptedLibraryStore
    let library: Library
    private let asker: AskQueue
    private let nicknameBook: Nicknames
    private let folders: Folders
    private var chatEpoch = 0

    init() {
        let store = EncryptedLibraryStore()
        self.store = store
        library = Library(id: "personal", store: store)
        asker = AskQueue(AnswerEngine(library: library))
        nicknameBook = Nicknames(libraryId: "personal", store: EncryptedNicknameStore())
        documents = library.documents
        nicknames = nicknameBook.all
        folders = Folders(libraryId: "personal", store: EncryptedFolderStore())
        stacks = folders.all
    }

    var usedText: String { "\(documents.count) of \(Quota.MAX_DOCUMENTS) documents · \(Library.fmtBytes(library.textBytes)) of \(Library.fmtBytes(Quota.MAX_TEXT_BYTES))" }

    // MARK: Import

    func importFile(at url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url) else { notice = "DoRe couldn't open that file."; return }
        importBytes(url.lastPathComponent, [UInt8](data))
    }

    func importPasted(_ text: String) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let first = trimmed.split(whereSeparator: \.isNewline).first.map(String.init) ?? "Pasted text"
        let name = String(first.prefix(40)).trimmingCharacters(in: .whitespaces)
        importBytes((name.isEmpty ? "Pasted text" : name) + ".txt", Array(trimmed.utf8))
    }

    private func importBytes(_ name: String, _ bytes: [UInt8]) {
        importing = "Reading \(name)…"
        let library = self.library, store = self.store
        Task.detached(priority: .userInitiated) {
            let result: Result<DocumentRevision, Error>
            do {
                let pdf = PdfKitTextSource(onPage: { done, total in
                    Task { @MainActor in self.importing = "Reading scanned page \(done + 1) of \(total)…" }
                })
                let doc = try Importer.extract(name, bytes, pdf: pdf)
                switch library.add(doc) {
                case let .committed(rev):
                    store.saveOriginal(rev.docId, bytes)
                    result = .success(rev)
                case let .rejected(reason):
                    result = .failure(ImportError(reason))
                }
            } catch {
                result = .failure(error)
            }
            await MainActor.run {
                self.importing = nil
                switch result {
                case let .success(rev):
                    self.documents = library.documents
                    Analytics.shared.log(.import_success)
                    let warnings = rev.notes.warnings
                    self.notice = warnings.isEmpty ? "Added \(rev.name) to My Space." : warnings.joined(separator: " ")
                case let .failure(error):
                    self.notice = (error as? LocalizedError)?.errorDescription ?? "DoRe couldn't read that file."
                }
            }
        }
    }

    /**
     * A publication the publisher lets readers keep: saved into My Space once, then read offline. Returns the
     * document, reusing the saved copy when the publication hasn't changed.
     */
    func savedPublication(_ p: Publication) async throws -> DocumentRevision {
        let links = UserDefaults.standard.dictionary(forKey: "publication_links") as? [String: [String]] ?? [:]
        if let link = links[p.id], link.count == 2, link[1] == p.sha256, let doc = library.find(link[0]) { return doc }
        let bytes = try await CommunityApi.download(p)
        let name = CommunityApi.fileName(p)
        let library = self.library, store = self.store
        let rev: DocumentRevision = try await Task.detached(priority: .userInitiated) {
            let doc = try Importer.extract(name, bytes, pdf: PdfKitTextSource())
            switch library.add(doc) {
            case let .committed(rev): store.saveOriginal(rev.docId, bytes); return rev
            case let .rejected(reason): throw ImportError(reason)
            }
        }.value
        var updated = links
        updated[p.id] = [rev.docId, p.sha256]
        UserDefaults.standard.set(updated, forKey: "publication_links")
        documents = library.documents
        Analytics.shared.log(.import_success)
        return rev
    }

    func delete(_ doc: DocumentRevision) {
        _ = library.delete(doc.docId)
        nicknameBook.forget(doc.docId)
        nicknames = nicknameBook.all
        folders.sync(Set(library.documents.map(\.docId)))
        stacks = folders.all
        if scope?.sigil == "@" && scope?.id == doc.docId { scope = nil }
        documents = library.documents
    }

    /** What the app shows for a file: its nickname, else the original file name. */
    func title(_ doc: DocumentRevision) -> String { nicknames[doc.docId] ?? doc.name }

    /** Sets or clears a nickname; returns a message to show when it can't be used. */
    func setNickname(_ doc: DocumentRevision, _ raw: String) -> String? {
        let problem = nicknameBook.set(doc.docId, raw)
        nicknames = nicknameBook.all
        return problem
    }

    /** "@" suggests files (nickname first), "#" suggests stacks. */
    func suggestions(_ token: Mentions.Token) -> [Mentions.Candidate] {
        let candidates = token.sigil == "#" ? folders.candidates() : documents.map { Mentions.file($0, nickname: nicknames[$0.docId]) }
        return Mentions.suggest(token.query, candidates)
    }

    // MARK: Stacks

    func suggestStackName() -> String { folders.suggestName() }
    func createStack(_ name: String, _ docIds: [String]) { folders.create(name, docIds); stacks = folders.all }
    func renameStack(_ s: Folder, _ name: String) { folders.rename(s.id, name); stacks = folders.all; if scope?.id == s.id { scope = nil } }
    func deleteStack(_ s: Folder) { folders.delete(s.id); stacks = folders.all; if scope?.id == s.id { scope = nil } }
    func add(_ doc: DocumentRevision, to s: Folder) { folders.add(s.id, [doc.docId]); stacks = folders.all }
    func remove(_ doc: DocumentRevision, from s: Folder) { folders.remove(s.id, [doc.docId]); stacks = folders.all }
    func documents(in s: Folder) -> [DocumentRevision] { s.docIds.compactMap { library.find($0) } }

    func original(_ doc: DocumentRevision) -> Data? { store.original(doc.docId) }

    // MARK: Chat

    func ask(_ question: String) {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return }
        Haptics.light()
        turns.append(ChatTurn(question: q, scopeName: scope?.chip))
        let id = turns[turns.count - 1].id
        let epoch = chatEpoch
        thinking = true
        let asker = self.asker, library = self.library
        let scopeIds: Set<String>?
        switch scope {
        case let s? where s.sigil == "#": scopeIds = Set(folders.find(s.id)?.docIds ?? [])
        case let s?: scopeIds = [s.id]
        case nil: scopeIds = nil
        }
        Task.detached(priority: .userInitiated) {
            let answer = asker.ask(q, scopeDocIds: scopeIds, sourcesVersion: { library.generation })
            await MainActor.run {
                self.thinking = false
                guard self.chatEpoch == epoch, let answer, let i = self.turns.firstIndex(where: { $0.id == id }) else { return }
                self.turns[i].answer = answer
                Analytics.shared.log(UsageEvent.answer(answer.outcome))
            }
        }
    }

    /** One question about specific documents, outside the chat (Community publication pages). */
    func askOnce(_ q: String, docIds: Set<String>) async -> AnswerRecord? {
        let asker = self.asker, library = self.library
        let a = await Task.detached(priority: .userInitiated) { asker.ask(q, scopeDocIds: docIds, sourcesVersion: { library.generation }) }.value
        if let a { Analytics.shared.log(UsageEvent.answer(a.outcome)) }
        return a
    }

    func newChat() {
        chatEpoch += 1
        turns.removeAll()
        thinking = false
        asker.engine.newConversation()
    }
}
