import FirebaseAppCheck
import FirebaseAuth
import FirebaseCore
import GoogleSignIn
import UIKit

/**
 * Firebase start-up, once, before anything uses it. Runs only when the app carries GoogleService-Info.plist
 * (kept out of git, like Android's google-services.json). App Check uses App Attest on devices and the debug
 * provider in debug builds, so the server can tell real DoRe apps from scripts.
 */
enum FirebaseSetup {
    private final class AttestFactory: NSObject, AppCheckProviderFactory {
        func createProvider(with app: FirebaseApp) -> AppCheckProvider? {
            #if DEBUG
            return AppCheckDebugProvider(app: app)
            #else
            return AppAttestProvider(app: app)
            #endif
        }
    }

    static func start() {
        guard FirebaseApp.app() == nil, Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else { return }
        AppCheck.setAppCheckProviderFactory(AttestFactory())
        FirebaseApp.configure()
    }
}

/**
 * Google sign-in, required to open DoRe (owner's decision, 2026-12-15; same rule as Android). Signing in is
 * needed once, online; Firebase remembers the account, so afterwards the app opens offline. A build without
 * its Firebase ids can't sign in, so it stops at a notice instead of opening.
 */
@MainActor
final class Account: ObservableObject {
    static let shared = Account()
    @Published private(set) var signedIn = false
    @Published private(set) var working = false
    @Published var error: String? = nil
    let configured: Bool
    private var listener: AuthStateDidChangeListenerHandle?

    private init() {
        FirebaseSetup.start()
        configured = !(FirebaseApp.app()?.options.clientID ?? "").isEmpty
        guard configured else { return }
        signedIn = Auth.auth().currentUser != nil
        listener = Auth.auth().addStateDidChangeListener { _, user in
            Task { @MainActor in Account.shared.signedIn = user != nil }
        }
    }

    var name: String? { configured ? Auth.auth().currentUser?.displayName : nil }
    var email: String? { configured ? Auth.auth().currentUser?.email : nil }

    func signIn() async {
        guard configured, !working, let clientID = FirebaseApp.app()?.options.clientID else { return }
        guard let root = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow?.rootViewController }).first else { return }
        GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
        working = true
        error = nil
        defer { working = false }
        do {
            let result = try await GIDSignIn.sharedInstance.signIn(withPresenting: root)
            guard let idToken = result.user.idToken?.tokenString else { throw URLError(.userAuthenticationRequired) }
            let credential = GoogleAuthProvider.credential(withIDToken: idToken, accessToken: result.user.accessToken.tokenString)
            _ = try await Auth.auth().signIn(with: credential)
        } catch let e as GIDSignInError where e.code == .canceled {
            // The person closed the Google sheet; nothing to say.
        } catch {
            self.error = "Google sign-in didn't finish. Check your connection and try again."
        }
    }

    func signOut() {
        try? Auth.auth().signOut()
        GIDSignIn.sharedInstance.signOut()
    }

    /** The Firebase ID token and App Check token for DoRe's server, or nil when signed out or offline. */
    func headers() async -> [String: String]? {
        guard configured, let user = Auth.auth().currentUser, let token = try? await user.getIDToken() else { return nil }
        var headers = ["Authorization": "Bearer \(token)"]
        if let check = try? await AppCheck.appCheck().token(forcingRefresh: false) { headers["X-Firebase-AppCheck"] = check.token }
        return headers
    }
}
