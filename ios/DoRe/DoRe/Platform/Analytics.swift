import DoReEngine
import Foundation
#if canImport(FirebaseCore)
import FirebaseCore
#endif
#if canImport(FirebaseAnalytics)
import FirebaseAnalytics
#endif

/** The switch and install id, kept like Android's dore_beta preferences. */
final class DefaultsUsageSettings: UsageSettings {
    private let d = UserDefaults.standard
    var shareUsage: Bool { get { d.bool(forKey: "analytics") } set { d.set(newValue, forKey: "analytics") } }
    var installId: String? { get { d.string(forKey: "usage_install") } set { d.set(newValue, forKey: "usage_install") } }
}

/**
 * Opt-in usage analytics on iPhone, per design/analytics.json: Firebase Analytics with the event name and no
 * parameters, plus batches to POST /v1/c/me/usage with platform "ios". Off until the person opts in.
 * Firebase starts only when the app carries GoogleService-Info.plist (kept out of git, like Android's json).
 */
@MainActor
final class Analytics: ObservableObject {
    static let shared = Analytics()
    let queue: UsageQueue
    @Published private(set) var sharing: Bool
    /** Supplies the Firebase ID token and App Check token once Community sign-in exists; nil until then. */
    var authHeaders: () async -> [String: String]? = { nil }
    private var timer: Timer?

    private init() {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0"
        queue = UsageQueue(settings: DefaultsUsageSettings(), appVersion: version)
        sharing = queue.enabled
        #if canImport(FirebaseCore)
        if FirebaseApp.app() == nil, Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil { FirebaseApp.configure() }
        #endif
        #if canImport(FirebaseAnalytics)
        let firebase = { FirebaseApp.app() != nil }
        queue.logLocal = { e in if firebase() { FirebaseAnalytics.Analytics.logEvent(e.rawValue, parameters: nil) } }
        queue.setCollection = { on in if firebase() { FirebaseAnalytics.Analytics.setAnalyticsCollectionEnabled(on) } }
        queue.resetLocal = { if firebase() { FirebaseAnalytics.Analytics.resetAnalyticsData() } }
        #endif
        queue.appStarted()
        timer = Timer.scheduledTimer(withTimeInterval: UsageQueue.FLUSH_SECONDS, repeats: true) { _ in Task { @MainActor in await Analytics.shared.flush() } }
    }

    func setSharing(_ on: Bool) { queue.setSharing(on); sharing = on }
    func log(_ e: UsageEvent?) { queue.log(e) }

    /** Sends queued events; on failure they go back to the queue. Called every 30 s and when the app goes to the background. */
    func flush() async {
        guard let base = Bundle.main.object(forInfoDictionaryKey: "DORE_API_URL") as? String, !base.isEmpty,
              let url = URL(string: base + "/v1/c/me/usage"), let headers = await authHeaders() else { return }
        while let batch = queue.nextBatch() {
            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
            req.httpBody = try? JSONEncoder().encode(batch)
            let ok = (try? await URLSession.shared.data(for: req)).map { ($0.1 as? HTTPURLResponse)?.statusCode == 202 } ?? false
            if !ok { queue.requeue(batch); return }
        }
    }
}
