import SwiftUI

/** The first screen: Google sign-in, no skip. Words match Android's sign-in screen. */
struct SignInView: View {
    @EnvironmentObject private var account: Account

    var body: some View {
        VStack(alignment: .leading, spacing: Space.l) {
            Spacer()
            Wordmark(size: 72)
            Text("Ask your documents anything, and follow your school, coaching centre or society.")
                .font(Typo.answer).foregroundStyle(Palette.ink)
            Text("Your own documents stay private on this phone. Signing in is needed once, with an internet connection.")
                .font(Typo.body).foregroundStyle(Palette.inkMuted)
            Spacer()
            Button { Task { await account.signIn() } } label: {
                HStack { if account.working { ProgressView().tint(Palette.onPrimary) }; Text("Continue with Google") }
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(account.working)
            if let e = account.error { Text(e).font(Typo.small).foregroundStyle(Palette.danger) }
        }
        .padding(.horizontal, 28).padding(.bottom, Space.xxl)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Palette.canvas)
    }
}

/** A build made without its Firebase ids: sign-in can't work, and the app never opens without it. */
struct SignInMissingView: View {
    var body: some View {
        VStack(alignment: .leading, spacing: Space.m) {
            Wordmark(size: 72)
            Text("This copy of DoRe was built without sign-in, so it can't open. Install the latest DoRe build.")
                .font(Typo.answer).foregroundStyle(Palette.ink)
        }
        .padding(.horizontal, 28)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(Palette.canvas)
    }
}
