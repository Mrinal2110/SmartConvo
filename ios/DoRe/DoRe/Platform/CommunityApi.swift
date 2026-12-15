import CryptoKit
import Foundation

struct Community: Identifiable, Hashable {
    let id: String, handle: String, name: String, description: String
    let verified: Bool, followers: Int, publications: Int, following: Bool, muted: Bool, role: String
    var isAdmin: Bool { role == "owner" || role == "admin" }
}

struct Publication: Identifiable, Hashable {
    let id: String, communityId: String, communityHandle: String, communityName: String, verified: Bool
    let title: String, kind: String, mime: String?, size: Int64, sha256: String, status: String, publishedAt: String?
    /** The publisher lets readers keep a copy in their own library. Otherwise it is read in memory only. */
    let allowSaving: Bool
}

struct Note: Identifiable, Hashable {
    let id: String, publicationId: String, publicationTitle: String, question: String, status: String, reply: String?
}

struct ApiError: LocalizedError {
    let code: Int, message: String
    var errorDescription: String? { message }
}

/**
 * The Community API on Cloud Run, the iPhone side of Android's communities/Api.kt. Every call carries the
 * Firebase sign-in token and an App Check token; the server decides what this account may do.
 */
enum CommunityApi {
    private static var base: String {
        ((Bundle.main.object(forInfoDictionaryKey: "DORE_API_URL") as? String) ?? "").trimmingCharacters(in: CharacterSet(charactersIn: "/")) + "/v1/c"
    }

    private static let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 75 // Cloud Run cold starts
        return URLSession(configuration: c, delegate: NoRedirects(), delegateQueue: nil)
    }()

    /** A link is used exactly as the server gave it: no redirects. */
    private final class NoRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(_ s: URLSession, task: URLSessionTask, willPerformHTTPRedirection r: HTTPURLResponse, newRequest: URLRequest) async -> URLRequest? { nil }
    }

    private static func call(_ method: String, _ path: String, _ body: [String: Any]? = nil) async throws -> [String: Any] {
        guard let headers = await Account.shared.headers() else { throw ApiError(code: 401, message: "Sign in again") }
        guard let url = URL(string: base + path), url.scheme == "https" else { throw ApiError(code: 0, message: "Community isn't set up in this build") }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        if let body {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let (data, resp) = try await session.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        if code >= 400 {
            let detail = json["detail"]
            let message = (detail as? String) ?? ((detail as? [String: Any])?["message"] as? String) ?? friendly(code)
            throw ApiError(code: code, message: message.prefix(1).uppercased() + message.dropFirst())
        }
        return json
    }

    private static func friendly(_ code: Int) -> String {
        switch code {
        case 401: return "Sign in again"
        case 403: return "You can't do that here"
        case 404: return "Not found"
        case 429: return "Daily limit reached, try again tomorrow"
        default: return "Something went wrong, try again"
        }
    }

    private static func enc(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s }

    // MARK: parsing

    private static func community(_ o: [String: Any], role: String? = nil) -> Community {
        Community(id: o["id"] as? String ?? "", handle: o["handle"] as? String ?? "", name: o["name"] as? String ?? "",
                  description: o["description"] as? String ?? "", verified: o["verified"] as? Bool ?? false,
                  followers: o["followers"] as? Int ?? 0, publications: o["publications"] as? Int ?? 0,
                  following: o["following"] as? Bool ?? false, muted: o["muted"] as? Bool ?? false, role: role ?? (o["role"] as? String ?? "reader"))
    }

    private static func publication(_ o: [String: Any]) -> Publication {
        Publication(id: o["id"] as? String ?? "", communityId: o["community_id"] as? String ?? "",
                    communityHandle: o["community_handle"] as? String ?? "", communityName: o["community_name"] as? String ?? "",
                    verified: o["verified"] as? Bool ?? false, title: o["title"] as? String ?? "", kind: o["kind"] as? String ?? "file",
                    mime: (o["mime"] as? String).flatMap { $0.isEmpty ? nil : $0 }, size: (o["size"] as? NSNumber)?.int64Value ?? 0,
                    sha256: o["sha256"] as? String ?? "", status: o["status"] as? String ?? "",
                    publishedAt: (o["published_at"] as? String).flatMap { $0.isEmpty ? nil : $0 }, allowSaving: o["allow_saving"] as? Bool ?? false)
    }

    private static func note(_ o: [String: Any]) -> Note {
        Note(id: o["id"] as? String ?? "", publicationId: o["publication_id"] as? String ?? "", publicationTitle: o["publication_title"] as? String ?? "",
             question: o["question"] as? String ?? "", status: o["status"] as? String ?? "", reply: o["reply"] as? String)
    }

    private static func list(_ o: [String: Any], _ key: String) -> [[String: Any]] { o[key] as? [[String: Any]] ?? [] }

    // MARK: endpoints

    static func search(_ q: String) async throws -> [Community] { list(try await call("GET", "/search?q=\(enc(q))"), "results").map { community($0) } }
    static func community(_ id: String) async throws -> Community { community(try await call("GET", "/communities/\(enc(id))")) }

    static func follow(_ id: String) async throws { _ = try await call("PUT", "/communities/\(enc(id))/follow", ["muted": false]) }
    static func unfollow(_ id: String) async throws { _ = try await call("DELETE", "/communities/\(enc(id))/follow") }

    static func following() async throws -> (following: [Community], owned: [Community]) {
        let o = try await call("GET", "/me/following")
        return (list(o, "following").map { community($0) }, list(o, "owned").map { community($0, role: "owner") })
    }

    static func feed() async throws -> [Publication] { list(try await call("GET", "/feed"), "items").map(publication) }

    static func publications(_ communityId: String) async throws -> [Publication] {
        list(try await call("GET", "/communities/\(enc(communityId))/publications"), "items").map(publication)
    }

    static func myQuestions() async throws -> [Note] { list(try await call("GET", "/me/questions"), "questions").map(note) }

    /** The publication's bytes (file) or text, checked against the SHA-256 the server recorded. */
    static func download(_ p: Publication) async throws -> [UInt8] {
        let o = try await call("GET", "/publications/\(enc(p.id))/download")
        let sha = o["sha256"] as? String ?? ""
        let bytes: [UInt8]
        if o["kind"] as? String == "text" {
            bytes = Array((o["text"] as? String ?? "").utf8)
        } else {
            guard let s = o["url"] as? String, let url = URL(string: s), url.scheme == "https" else { throw ApiError(code: 0, message: "Download failed, try again") }
            let (data, resp) = try await session.data(from: url)
            if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 300 { throw ApiError(code: 0, message: "Download failed, try again") }
            if data.count > 26 * 1024 * 1024 { throw ApiError(code: 0, message: "The file is too large") }
            bytes = [UInt8](data)
        }
        // The file must match both the version listed and the version the server hands out.
        if p.sha256 != sha || sha256(bytes) != sha { throw ApiError(code: 0, message: "The download was damaged, try again") }
        return bytes
    }

    static func askPublisher(_ p: Publication, question: String, requestId: String) async throws {
        _ = try await call("POST", "/publications/\(enc(p.id))/notes",
                           ["question": question, "content_sha256": p.sha256, "confirmed": true, "request_id": requestId])
    }

    static func report(_ target: String, _ id: String, _ reason: String) async throws {
        _ = try await call("POST", "/reports", ["target": target, "id": id, "reason": reason])
    }

    static func sha256(_ bytes: [UInt8]) -> String { SHA256.hash(data: Data(bytes)).map { String(format: "%02x", $0) }.joined() }

    /** A file name with the right extension, so the importer reads it as the right format. */
    static func fileName(_ p: Publication) -> String {
        let ext: String
        switch p.mime {
        case "application/pdf": ext = "pdf"
        case "text/plain": ext = "txt"
        case "application/vnd.openxmlformats-officedocument.wordprocessingml.document": ext = "docx"
        default: ext = p.kind == "text" ? "txt" : "bin"
        }
        let clean = p.title.components(separatedBy: CharacterSet(charactersIn: "\\/:*?\"<>|")).joined(separator: " ").trimmingCharacters(in: .whitespaces)
        return String(clean.prefix(80)) + "." + ext
    }
}
