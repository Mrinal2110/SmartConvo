import Foundation

/**
 * Opt-in usage analytics, following design/analytics.json (version 1), the contract shared with Android and
 * Windows. Fixed event names only: no document text, questions, answers, file names or ids are ever attached.
 * Nothing is queued, logged or sent until the person turns "Share usage stats" on.
 */
public enum UsageEvent: String, CaseIterable, Sendable {
    case beta_open, beta_opt_in, import_success, reading_open, source_open
    case question_answered, question_calculated, question_clarification, question_missing, question_unsupported, question_conflicting
    case community_open, community_follow, community_create, publication_open, publication_publish, note_sent, note_replied

    /** The event for an answer's outcome (Android's Event.answer). */
    public static func answer(_ outcome: Outcome) -> UsageEvent {
        switch outcome {
        case .ANSWERED: return .question_answered
        case .CALCULATED: return .question_calculated
        case .CLARIFICATION: return .question_clarification
        case .MISSING: return .question_missing
        case .UNSUPPORTED: return .question_unsupported
        case .CONFLICTING: return .question_conflicting
        }
    }
}

/** Where the switch and the install id are kept (UserDefaults on iPhone). */
public protocol UsageSettings: AnyObject {
    var shareUsage: Bool { get set }
    var installId: String? { get set }
}

/** One batch for POST /v1/c/me/usage. */
public struct UsageBatch: Codable, Equatable, Sendable {
    public struct Item: Codable, Equatable, Sendable { public let name: String; public let at: Int64 }
    public let install: String
    public let platform: String
    public let app_version: String
    public let events: [Item]
}

/**
 * The queue behind the switch. Platform code supplies [logLocal] (Firebase Analytics), [resetLocal]
 * (Firebase resetAnalyticsData) and [send] (the HTTPS call); this class keeps the contract's rules:
 * at most 200 queued (oldest dropped), batches of at most 50, a new install id after opt-out.
 */
public final class UsageQueue: @unchecked Sendable {
    public static let MAX_QUEUED = 200
    public static let MAX_BATCH = 50
    public static let FLUSH_SECONDS: TimeInterval = 30

    private let settings: UsageSettings
    private let appVersion: String
    private let clock: () -> Date
    private let lock = NSLock()
    private var queue: [UsageBatch.Item] = []
    public var logLocal: (UsageEvent) -> Void = { _ in }
    public var setCollection: (Bool) -> Void = { _ in }
    public var resetLocal: () -> Void = {}

    public init(settings: UsageSettings, appVersion: String, clock: @escaping () -> Date = Date.init) {
        self.settings = settings
        self.appVersion = String(appVersion.prefix(20))
        self.clock = clock
    }

    public var enabled: Bool { settings.shareUsage }

    /** The app started: tells the platform SDK the saved choice, and counts an open when sharing is on. */
    public func appStarted() {
        setCollection(enabled)
        if enabled { log(.beta_open) }
    }

    /** The "Share usage stats" switch. */
    public func setSharing(_ on: Bool) {
        lock.lock()
        settings.shareUsage = on
        if on {
            if settings.installId == nil { settings.installId = UUID().uuidString.lowercased() }
        } else {
            queue.removeAll()
            settings.installId = nil
        }
        lock.unlock()
        setCollection(on)
        if on { log(.beta_opt_in) } else { resetLocal() }
    }

    /** Logs one fixed event name, only when sharing is on. */
    public func log(_ e: UsageEvent?) {
        guard let e, enabled else { return }
        logLocal(e)
        lock.lock()
        queue.append(.init(name: e.rawValue, at: Int64(clock().timeIntervalSince1970)))
        if queue.count > UsageQueue.MAX_QUEUED { queue.removeFirst(queue.count - UsageQueue.MAX_QUEUED) }
        lock.unlock()
    }

    public var queuedCount: Int { lock.lock(); defer { lock.unlock() }; return queue.count }

    /** Takes the next batch to send (nil when sharing is off or nothing is queued). Put it back with [requeue] if sending fails. */
    public func nextBatch() -> UsageBatch? {
        lock.lock(); defer { lock.unlock() }
        guard settings.shareUsage, let install = settings.installId, !queue.isEmpty else { return nil }
        let items = Array(queue.prefix(UsageQueue.MAX_BATCH))
        queue.removeFirst(items.count)
        return UsageBatch(install: install, platform: "ios", app_version: appVersion, events: items)
    }

    /** A batch that failed to send goes back to the front, unless sharing was turned off meanwhile. */
    public func requeue(_ b: UsageBatch) {
        lock.lock(); defer { lock.unlock() }
        guard settings.shareUsage, b.install == settings.installId else { return }
        queue.insert(contentsOf: b.events, at: 0)
        if queue.count > UsageQueue.MAX_QUEUED { queue.removeFirst(queue.count - UsageQueue.MAX_QUEUED) }
    }
}
