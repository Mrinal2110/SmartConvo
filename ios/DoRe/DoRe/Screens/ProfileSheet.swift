import SwiftUI

/** Profile and settings: storage, privacy and the "Share usage stats" switch (off until the person turns it on). */
struct ProfileSheet: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var analytics: Analytics
    @EnvironmentObject private var account: Account
    @Environment(\.dismiss) private var dismiss

    private var version: String {
        let v = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
        let b = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "?"
        return "\(v) (\(b))"
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Account") {
                    if let n = account.name { Text(n).font(Typo.sans(16, .medium)) }
                    if let e = account.email { Text(e).font(Typo.small).foregroundStyle(Palette.inkMuted) }
                    Button("Sign out", role: .destructive) { dismiss(); account.signOut() }
                }
                Section("My Space") {
                    Text(model.usedText).font(Typo.small)
                    Text("Your documents and chats stay on this iPhone, encrypted, and are left out of iCloud and device backups.")
                        .font(Typo.small).foregroundStyle(Palette.inkMuted)
                }
                Section {
                    Toggle("Share usage stats", isOn: Binding(get: { analytics.sharing }, set: { analytics.setSharing($0) }))
                } header: { Text("Beta") } footer: {
                    Text("Sends counts of what you use, such as \"answered\" or \"imported\", to help us improve DoRe. Never your documents, questions, answers or names. Turning it off deletes the waiting stats and starts a new anonymous id.")
                }
                Section("About") {
                    LabeledContent("Version", value: version)
                    Text("DoRe answers only with words from your own documents. It doesn't make things up.")
                        .font(Typo.small).foregroundStyle(Palette.inkMuted)
                }
            }
            .navigationTitle("Profile")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationCornerRadius(Radius.sheet)
    }
}
