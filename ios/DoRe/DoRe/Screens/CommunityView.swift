import SwiftUI

/**
 * Community: follow communities and read their publications. Sign-in (Google, with Sign in with Apple beside
 * it as App Store guideline 4.8 asks) and the feed come in the next milestone; this tab says so plainly.
 * community_open is logged only once a real community page opens, per design/analytics.json.
 */
struct CommunityView: View {
    @Binding var showProfile: Bool
    var body: some View {
        NavigationStack {
            VStack(spacing: Space.l) {
                Spacer()
                Image(systemName: "person.2").font(.system(size: 36, weight: .light)).foregroundStyle(Palette.gold)
                Text("Community is on its way").font(Typo.title).foregroundStyle(Palette.ink)
                Text("Soon you'll sign in here to follow communities and read what they publish. Your own documents in My Space stay on this iPhone either way.")
                    .font(Typo.body).foregroundStyle(Palette.inkMuted).multilineTextAlignment(.center)
                Spacer()
            }
            .padding(Space.xl)
            .frame(maxWidth: .infinity)
            .background(Palette.canvas)
            .navigationTitle("Community")
            .toolbar { ProfileButton(show: $showProfile) }
        }
    }
}
