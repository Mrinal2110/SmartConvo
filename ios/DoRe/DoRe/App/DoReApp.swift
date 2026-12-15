import GoogleSignIn
import SwiftUI

@main
struct DoReApp: App {
    @StateObject private var model = AppModel()
    @StateObject private var voice = Voice()
    @StateObject private var analytics = Analytics.shared
    @StateObject private var account = Account.shared
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            Gate()
                .environmentObject(account)
                .environmentObject(model)
                .environmentObject(voice)
                .environmentObject(analytics)
                .tint(Palette.ink)
                .onOpenURL { GIDSignIn.sharedInstance.handle($0) }
        }
        .onChange(of: phase) { _, now in
            if now == .background { Task { await Analytics.shared.flush() } }
            if now != .active { voice.stopListening() }
        }
    }
}

/** DoRe opens only after Google sign-in (same rule as Android). */
struct Gate: View {
    @EnvironmentObject private var account: Account
    var body: some View {
        if !account.configured { SignInMissingView() }
        else if account.signedIn { RootView() }
        else { SignInView() }
    }
}

enum Tab: Hashable { case mySpace, dore, community }

/** System tab bar with the three places: My Space, DoRe and Community. */
struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @State private var tab: Tab = .dore
    @State private var showProfile = false

    var body: some View {
        TabView(selection: $tab) {
            MySpaceView(showProfile: $showProfile)
                .tabItem { Label("My Space", systemImage: "folder") }.tag(Tab.mySpace)
            DoReView(showProfile: $showProfile, openMySpace: { tab = .mySpace })
                .tabItem { Label("DoRe", systemImage: "text.bubble") }.tag(Tab.dore)
            CommunityView(showProfile: $showProfile)
                .tabItem { Label("Community", systemImage: "person.2") }.tag(Tab.community)
        }
        .sheet(isPresented: $showProfile) { ProfileSheet() }
        .overlay(alignment: .top) { NoticeBanner() }
    }
}

/** Short notice under the status bar for import results and errors; fades after a few seconds. */
struct NoticeBanner: View {
    @EnvironmentObject private var model: AppModel
    var body: some View {
        if let text = model.notice {
            Text(text)
                .font(Typo.small)
                .foregroundStyle(Palette.onPrimary)
                .padding(.horizontal, Space.l).padding(.vertical, Space.m)
                .background(Capsule().fill(Palette.primary))
                .padding(.horizontal, Space.l)
                .transition(.move(edge: .top).combined(with: .opacity))
                .onTapGesture { model.notice = nil }
                .task(id: text) {
                    try? await Task.sleep(for: .seconds(4))
                    withAnimation(Motion.ui(Motion.out)) { if model.notice == text { model.notice = nil } }
                }
                .accessibilityAddTraits(.isStaticText)
        }
    }
}

/** The profile button shown at the top of every tab. */
struct ProfileButton: ToolbarContent {
    @Binding var show: Bool
    var body: some ToolbarContent {
        ToolbarItem(placement: .topBarTrailing) {
            Button { show = true } label: { Image(systemName: "person.crop.circle") }
                .accessibilityLabel("Profile and settings")
        }
    }
}
