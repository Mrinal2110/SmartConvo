import DoReEngine
import SwiftUI

/**
 * Community: search, follow, and read what communities publish. Feed, Following and My questions, like
 * Android's Community home. Publishing and the publisher inbox stay on Android for now.
 */
struct CommunityView: View {
    @Binding var showProfile: Bool
    @State private var query = ""
    @State private var tab = 0
    @State private var results: [Community] = []
    @State private var feed: [Publication] = []
    @State private var following: [Community] = []
    @State private var owned: [Community] = []
    @State private var questions: [Note] = []
    @State private var busy = false
    @State private var error: String? = nil
    @State private var refresh = 0

    var body: some View {
        NavigationStack {
            List {
                if query.trimmingCharacters(in: .whitespaces).count >= 2 {
                    if results.isEmpty { status(error ?? "No communities found") }
                    ForEach(results) { c in NavigationLink(value: c) { CommunityRow(c: c) } }
                } else {
                    Picker("", selection: $tab) { Text("Feed").tag(0); Text("Following").tag(1); Text("My questions").tag(2) }
                        .pickerStyle(.segmented).listRowSeparator(.hidden)
                    if busy { HStack { Spacer(); ProgressView(); Spacer() }.listRowSeparator(.hidden) }
                    if let error { status(error, isError: true) }
                    switch tab {
                    case 0:
                        if !busy && feed.isEmpty && error == nil { status("Follow a community to see its new publications here.") }
                        ForEach(feed) { p in NavigationLink(value: p) { PublicationRow(p: p, showCommunity: true) } }
                    case 1:
                        if !owned.isEmpty { Section("Yours") { ForEach(owned) { c in NavigationLink(value: c) { CommunityRow(c: c) } } } }
                        if !following.isEmpty { Section("Following") { ForEach(following) { c in NavigationLink(value: c) { CommunityRow(c: c) } } } }
                        if !busy && owned.isEmpty && following.isEmpty && error == nil { status("Search above to find a school, society or coaching centre.") }
                    default:
                        if !busy && questions.isEmpty && error == nil { status("Questions you send to publishers, and their replies, show up here.") }
                        ForEach(questions) { n in NoteCard(n: n) }
                    }
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .background(Palette.canvas)
            .searchable(text: $query, prompt: "Search by name or @handle")
            .refreshable { refresh += 1 }
            .navigationTitle("Community")
            .navigationDestination(for: Community.self) { CommunityPage(id: $0.id) }
            .navigationDestination(for: Publication.self) { PublicationPage(p: $0) }
            .toolbar { ProfileButton(show: $showProfile) }
            .task(id: query) {
                let q = query.trimmingCharacters(in: .whitespaces)
                guard q.count >= 2 else { results = []; return }
                try? await Task.sleep(for: .milliseconds(300))
                if Task.isCancelled { return }
                do { results = try await CommunityApi.search(String(q.prefix(60))); error = nil }
                catch { results = []; self.error = "Search failed. Check your connection." }
            }
            .task(id: "\(tab)-\(refresh)") { await load() }
        }
    }

    private func load() async {
        busy = true; error = nil
        defer { busy = false }
        do {
            switch tab {
            case 0: feed = try await CommunityApi.feed()
            case 1: (following, owned) = try await CommunityApi.following()
            default: questions = try await CommunityApi.myQuestions()
            }
        } catch { self.error = error.localizedDescription }
    }

    private func status(_ text: String, isError: Bool = false) -> some View {
        Text(text).font(Typo.small).foregroundStyle(isError ? Palette.danger : Palette.inkMuted).listRowSeparator(.hidden)
    }
}

struct VerifiedBadge: View {
    let verified: Bool
    var body: some View {
        if verified { Image(systemName: "checkmark.seal.fill").font(.system(size: 13)).foregroundStyle(Palette.gold).accessibilityLabel("Verified") }
    }
}

struct CommunityRow: View {
    let c: Community
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: Space.xs) { Text(c.name).font(Typo.sans(16, .medium)); VerifiedBadge(verified: c.verified) }
            Text("@\(c.handle) · \(c.followers) following").font(Typo.small).foregroundStyle(Palette.inkMuted)
        }
        .padding(.vertical, Space.xs)
    }
}

struct PublicationRow: View {
    let p: Publication
    let showCommunity: Bool
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(p.title).font(Typo.sans(16, .medium)).foregroundStyle(Palette.ink).lineLimit(2)
            HStack(spacing: Space.xs) {
                if showCommunity { Text(p.communityName); VerifiedBadge(verified: p.verified); Text("·") }
                Text(shortDate(p.publishedAt))
                if p.allowSaving { Text("· can be saved") }
            }
            .font(Typo.small).foregroundStyle(Palette.inkMuted)
        }
        .padding(.vertical, Space.xs)
    }
}

struct NoteCard: View {
    let n: Note
    var body: some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            if !n.publicationTitle.isEmpty { Overline(n.publicationTitle) }
            Text(n.question).font(Typo.body)
            if let r = n.reply { Text(r).font(Typo.body).foregroundStyle(Palette.ink).padding(Space.m).background(RoundedRectangle(cornerRadius: Radius.card).fill(Palette.surface)) }
            else { Text(n.status == "open" ? "Waiting for a reply" : n.status.capitalized).font(Typo.small).foregroundStyle(Palette.inkMuted) }
        }
        .padding(.vertical, Space.xs)
    }
}

func shortDate(_ iso: String?) -> String {
    guard let iso, let d = ISO8601DateFormatter().date(from: iso) ?? { let f = ISO8601DateFormatter(); f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]; return f.date(from: iso) }() else { return "" }
    return d.formatted(date: .abbreviated, time: .omitted)
}

/** One community: about, follow, and its publications. */
struct CommunityPage: View {
    let id: String
    @State private var c: Community? = nil
    @State private var pubs: [Publication] = []
    @State private var busy = false
    @State private var error: String? = nil

    var body: some View {
        List {
            if let c {
                VStack(alignment: .leading, spacing: Space.s) {
                    HStack(spacing: Space.xs) { Text("@\(c.handle)").foregroundStyle(Palette.inkMuted); VerifiedBadge(verified: c.verified) }
                    if !c.description.isEmpty { Text(c.description).font(Typo.body) }
                    Text("\(c.followers) following · \(c.publications) publications").font(Typo.small).foregroundStyle(Palette.inkMuted)
                    if !c.isAdmin {
                        Button(c.following ? "Following" : "Follow") { Task { await toggleFollow(c) } }
                            .buttonStyle(PrimaryButtonStyle()).disabled(busy).padding(.top, Space.s)
                    }
                }
                .listRowSeparator(.hidden)
            }
            if let error { Text(error).font(Typo.small).foregroundStyle(Palette.danger) }
            if busy && c == nil { HStack { Spacer(); ProgressView(); Spacer() } }
            if c != nil && pubs.isEmpty && !busy { Text("No publications yet.").font(Typo.small).foregroundStyle(Palette.inkMuted) }
            ForEach(pubs) { p in NavigationLink(value: p) { PublicationRow(p: p, showCommunity: false) } }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .background(Palette.canvas)
        .navigationTitle(c?.name ?? "")
        .task { await load(); Analytics.shared.log(.community_open) }
        .refreshable { await load() }
    }

    private func load() async {
        busy = true; defer { busy = false }
        do { c = try await CommunityApi.community(id); pubs = try await CommunityApi.publications(id); error = nil }
        catch { self.error = error.localizedDescription }
    }

    private func toggleFollow(_ c: Community) async {
        busy = true; defer { busy = false }
        do {
            if c.following { try await CommunityApi.unfollow(c.id) } else { try await CommunityApi.follow(c.id); Analytics.shared.log(.community_follow) }
            await load()
        } catch { self.error = error.localizedDescription }
    }
}

/**
 * One publication: Read, Listen and Ask. Saved into My Space only when the publisher allows it (then it works
 * offline); otherwise read in memory in its own small library, never mixed with My Space, gone when closed.
 */
struct PublicationPage: View {
    let p: Publication
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var voice: Voice
    @State private var doc: DocumentRevision? = nil
    @State private var memoryEngine: AnswerEngine? = nil
    @State private var error: String? = nil
    @State private var reading = false
    @State private var question = ""
    @State private var answer: AnswerRecord? = nil
    @State private var asking = false
    @State private var sentNote: String? = nil
    @State private var retry = 0

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.l) {
                Text(p.title).font(Typo.title).foregroundStyle(Palette.ink)
                HStack(spacing: Space.xs) { Text(p.communityName); VerifiedBadge(verified: p.verified); Text("· " + shortDate(p.publishedAt)) }
                    .font(Typo.small).foregroundStyle(Palette.inkMuted)
                if let d = doc { ready(d) }
                else if let error {
                    Text(error).font(Typo.small).foregroundStyle(Palette.danger)
                    Button("Try again") { retry += 1 }
                } else {
                    HStack(spacing: Space.s) { ProgressView(); Text(p.allowSaving ? "Getting it ready on your phone" : "Opening").font(Typo.small).foregroundStyle(Palette.inkMuted) }
                }
                Text(p.allowSaving
                     ? "\(p.communityName) lets you keep this publication: it's saved on this phone like your own documents, so reading, listening and questions work offline. If the answer isn't in it, you can send your question privately to \(p.communityName)."
                     : "\(p.communityName) keeps this publication online only, so it isn't saved on your phone.")
                    .font(Typo.small).foregroundStyle(Palette.inkMuted)
            }
            .padding(Space.xl)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Palette.canvas)
        .navigationBarTitleDisplayMode(.inline)
        .task(id: retry) { await open() }
        .onDisappear { voice.stopSpeaking() }
    }

    @ViewBuilder private func ready(_ d: DocumentRevision) -> some View {
        HStack(spacing: Space.s) {
            if p.allowSaving {
                NavigationLink { ReaderView(doc: d, highlight: nil) } label: { Label("Read", systemImage: "doc.text") }.buttonStyle(PrimaryButtonStyle())
            } else {
                Button { reading.toggle() } label: { Label(reading ? "Hide" : "Read", systemImage: "doc.text") }.buttonStyle(PrimaryButtonStyle())
            }
            Button { if voice.speaking { voice.stopSpeaking() } else { voice.speak(ListenText.of(d).text) } } label: {
                Label(voice.speaking ? "Stop" : "Listen", systemImage: voice.speaking ? "stop.fill" : "speaker.wave.2")
            }.buttonStyle(PrimaryButtonStyle())
        }
        NowReading(doc: d)
        TextField("Ask about it", text: $question, axis: .vertical)
            .lineLimit(1 ... 4).font(Typo.answer)
            .padding(Space.m).background(RoundedRectangle(cornerRadius: Radius.card).fill(Palette.surface))
            .onChange(of: question) { _, _ in answer = nil; sentNote = nil }
        HStack(spacing: Space.m) {
            Button(asking ? "Checking…" : "Ask") { Task { await ask(d) } }
                .buttonStyle(PrimaryButtonStyle()).disabled(asking || question.trimmingCharacters(in: .whitespaces).isEmpty)
            Button("Ask the publisher privately") { Task { await sendToPublisher() } }
                .font(Typo.sans(15, .medium)).disabled(asking || question.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        if let a = answer {
            VStack(alignment: .leading, spacing: Space.s) {
                Text(a.display).font(Typo.answer)
                ForEach(Array(a.citations.prefix(3).enumerated()), id: \.offset) { _, c in
                    Text("“\(c.spanText)”").font(Typo.small).foregroundStyle(Palette.inkMuted)
                }
            }
            .padding(Space.l).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: Radius.card).fill(Palette.surface))
        }
        if let sentNote { Text(sentNote).font(Typo.small).foregroundStyle(Palette.inkMuted) }
        if reading {
            ForEach(d.blocks.filter { $0.kind != .FURNITURE }, id: \.ordinal) { b in BlockView(block: b, mark: nil) }
        }
    }

    private func open() async {
        error = nil
        do {
            if p.allowSaving {
                doc = try await model.savedPublication(p)
            } else {
                let bytes = try await CommunityApi.download(p)
                let name = p.kind == "text" ? String(p.title.prefix(80)) + ".txt" : CommunityApi.fileName(p)
                let opened: (DocumentRevision, AnswerEngine) = try await Task.detached(priority: .userInitiated) {
                    let lib = Library(id: "community", store: InMemoryStore())
                    switch lib.add(try Importer.extract(name, bytes, pdf: PdfKitTextSource())) {
                    case let .committed(rev): return (rev, AnswerEngine(library: lib))
                    case let .rejected(reason): throw ImportError(reason)
                    }
                }.value
                doc = opened.0; memoryEngine = opened.1
            }
            Analytics.shared.log(.publication_open)
        } catch let e as ApiError where e.code == 403 {
            error = "Follow this community to read it."
        } catch {
            self.error = (error as? LocalizedError)?.errorDescription ?? "Couldn't open this publication."
        }
    }

    private func ask(_ d: DocumentRevision) async {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        asking = true; defer { asking = false }
        if let engine = memoryEngine {
            let a = await Task.detached { engine.ask(q) }.value
            answer = a
            Analytics.shared.log(UsageEvent.answer(a.outcome))
        } else {
            answer = await model.askOnce(q, docIds: [d.docId])
        }
    }

    private func sendToPublisher() async {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        asking = true; defer { asking = false }
        do {
            try await CommunityApi.askPublisher(p, question: String(q.prefix(500)), requestId: UUID().uuidString.lowercased())
            sentNote = "Sent privately to \(p.communityName). Their reply will show under My questions."
            Analytics.shared.log(.note_sent)
        } catch { sentNote = error.localizedDescription }
    }
}

/** The text Listen reads for a document, with each block's UTF-16 start so a spoken word maps back. */
struct ListenText {
    let blocks: [Block]
    let text: String
    let starts: [Int]
    static func of(_ d: DocumentRevision) -> ListenText {
        let bs = d.blocks.filter { $0.kind != .FURNITURE }
        var starts: [Int] = []; var at = 0
        for b in bs { starts.append(at); at += (b.text as NSString).length + 1 }
        return ListenText(blocks: bs, text: bs.map(\.text).joined(separator: "\n"), starts: starts)
    }
}

/** The paragraph being read aloud, with the word being spoken highlighted. */
struct NowReading: View {
    let doc: DocumentRevision
    @EnvironmentObject private var voice: Voice
    var body: some View {
        if voice.speaking, let r = voice.spokenRange {
            let t = ListenText.of(doc)
            if let i = t.starts.lastIndex(where: { $0 <= r.location }) {
                let s = r.location - t.starts[i]
                Text(Marked.text(t.blocks[i].text, (s, min(s + r.length, (t.blocks[i].text as NSString).length))))
                    .font(Typo.sans(18, relativeTo: .body)).lineSpacing(9)
                    .padding(Space.l).frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: Radius.card).fill(Palette.surface))
                    .animation(nil, value: r)
            }
        }
    }
}
