import DoReEngine
import SwiftUI
import UniformTypeIdentifiers

/** The DoRe chat: ask in words or by voice; "@" picks one file; every answer carries its source. */
struct DoReView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var voice: Voice
    @Binding var showProfile: Bool
    var openMySpace: () -> Void
    @State private var input = ""
    @State private var evidence: Citation? = nil
    @State private var picking = false
    @State private var pasting = false
    @FocusState private var focused: Bool

    private var mention: Mentions.Token? { Mentions.active(input) }
    private var suggestions: [Mentions.Candidate] { mention.map { model.suggestions($0) } ?? [] }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if model.turns.isEmpty { intro } else { chat }
                if !suggestions.isEmpty { suggestionList }
                if let s = model.scope { scopeChip(s) }
                inputBar
            }
            .background(Palette.canvas)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) { Wordmark(size: 26) }
                ToolbarItem(placement: .topBarLeading) {
                    Button { model.newChat() } label: { Image(systemName: "square.and.pencil") }
                        .accessibilityLabel("New chat").disabled(model.turns.isEmpty)
                }
                ProfileButton(show: $showProfile)
            }
            .sheet(item: $evidence) { c in EvidenceSheet(citation: c) }
            .sheet(isPresented: $pasting) { PasteSheet() }
            .fileImporter(isPresented: $picking, allowedContentTypes: MySpaceView.types, allowsMultipleSelection: true) { result in
                if case let .success(urls) = result { urls.forEach(model.importFile(at:)) }
            }
        }
        .onChange(of: voice.transcript) { _, t in if voice.listening { input = t } }
    }

    private var intro: some View {
        VStack(spacing: Space.l) {
            Spacer()
            Text("Ask your documents").font(Typo.display).foregroundStyle(Palette.ink).multilineTextAlignment(.center)
            Text(model.documents.isEmpty
                 ? "Add a document to My Space first. DoRe answers only from your files and shows you where each answer is."
                 : "DoRe answers only from your documents in My Space, and shows you where. Type @ to ask one file, or # for a stack.")
                .font(Typo.body).foregroundStyle(Palette.inkMuted).multilineTextAlignment(.center)
            if model.documents.isEmpty { Button("Go to My Space", action: openMySpace).buttonStyle(PrimaryButtonStyle()) }
            Spacer()
        }
        .padding(Space.xl)
        .contentShape(Rectangle())
        .onTapGesture { focused = false }
    }

    private var chat: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: Space.xl) {
                    ForEach(model.turns) { turn in
                        TurnView(turn: turn, openSource: { c in Haptics.light(); evidence = c }).id(turn.id)
                    }
                    if model.thinking {
                        HStack(spacing: Space.s) { ProgressView(); Text("Reading your documents…").font(Typo.small).foregroundStyle(Palette.inkMuted) }
                            .id("thinking")
                    }
                }
                .padding(Space.l)
            }
            .scrollDismissesKeyboard(.interactively)
            .onChange(of: model.turns) { _, turns in
                if let last = turns.last { withAnimation(Motion.ui(Motion.panel)) { proxy.scrollTo(last.id, anchor: .bottom) } }
            }
        }
    }

    /** "@" file or "#" stack suggestions: nickname or stack name first, detail under it. */
    private var suggestionList: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(suggestions, id: \.id) { c in
                Button { choose(c) } label: {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(String(mention?.sigil ?? "@") + c.label).font(Typo.sans(16, .medium)).foregroundStyle(Palette.ink)
                        if let d = c.detail { Text(d).font(Typo.small).foregroundStyle(Palette.inkMuted) }
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .padding(.horizontal, Space.l)
                    .contentShape(Rectangle())
                }
                .buttonStyle(PressStyle())
            }
        }
        .padding(.vertical, Space.xs)
        .background(RoundedRectangle(cornerRadius: Radius.card).fill(Palette.surface))
        .padding(.horizontal, Space.m).padding(.bottom, Space.xs)
    }

    private func scopeChip(_ d: AskScope) -> some View {
        HStack {
            Button { model.scope = nil } label: {
                HStack(spacing: Space.xs) {
                    Text(d.chip).font(Typo.small).lineLimit(1)
                    Image(systemName: "xmark").font(.system(size: 11, weight: .semibold))
                }
                .foregroundStyle(Palette.onAccent)
                .padding(.horizontal, Space.m).frame(height: 30)
                .background(Capsule().fill(Palette.sand))
                .frame(minHeight: 44)
            }
            .buttonStyle(PressStyle())
            .accessibilityLabel("Asking \(d.label) only. Remove to ask all documents.")
            Spacer()
        }
        .padding(.horizontal, Space.m)
    }

    /** One slim row: + on the left, the text field (1 to 4 lines), then the mic and a round send button. */
    private var inputBar: some View {
        HStack(alignment: .bottom, spacing: Space.xs) {
            Menu {
                Button { picking = true } label: { Label("Import a file", systemImage: "doc.badge.plus") }
                Button { pasting = true } label: { Label("Paste text", systemImage: "doc.on.clipboard") }
                Button { input += (input.isEmpty || input.hasSuffix(" ") ? "@" : " @"); focused = true } label: { Label("Ask one file", systemImage: "at") }
                if !model.stacks.isEmpty {
                    Button { input += (input.isEmpty || input.hasSuffix(" ") ? "#" : " #"); focused = true } label: { Label("Ask one stack", systemImage: "number") }
                }
            } label: { Image(systemName: "plus").font(.system(size: 17, weight: .medium)).frame(width: 40, height: 40) }
            .accessibilityLabel("Add")
            TextField(voice.listening ? "Listening…" : "Message", text: $input, axis: .vertical)
                .font(Typo.answer)
                .lineLimit(1 ... 4)
                .focused($focused)
                .submitLabel(.send)
                .onSubmit(send)
                .padding(.vertical, 10)
            Button {
                if voice.listening { voice.stopListening(); send() }
                else { Task { if let problem = await voice.startListening() { model.notice = problem } } }
            } label: {
                Image(systemName: voice.listening ? "stop.fill" : "mic")
                    .frame(width: 40, height: 40)
                    .background(Circle().fill(voice.listening ? Palette.gold.opacity(0.25 + Double(voice.level) * 0.5) : .clear))
            }
            .buttonStyle(PressStyle())
            .accessibilityLabel(voice.listening ? "Stop and ask" : "Ask by voice")
            Button(action: send) {
                Image(systemName: "arrow.up")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(Palette.onPrimary)
                    .frame(width: 36, height: 36)
                    .background(Circle().fill(Palette.primary))
                    .frame(width: 40, height: 40)
            }
            .buttonStyle(PressStyle())
            .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || model.thinking)
            .opacity(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? 0.4 : 1)
            .accessibilityLabel("Send")
        }
        .foregroundStyle(Palette.ink)
        .padding(.horizontal, Space.xs).padding(.vertical, 6)
        .frame(minHeight: 52)
        .background(RoundedRectangle(cornerRadius: 26).fill(Palette.surface))
        .overlay(RoundedRectangle(cornerRadius: 26).strokeBorder(Palette.hairline))
        .padding(.horizontal, Space.m).padding(.vertical, Space.s)
    }

    /** Picking a file or stack removes the token from the text and scopes the next questions to it. */
    private func choose(_ c: Mentions.Candidate) {
        Haptics.light()
        guard let t = mention else { return }
        input = Mentions.remove(input, t)
        model.scope = AskScope(sigil: t.sigil, id: c.id, label: c.label)
        focused = true
    }

    private func send() {
        let q = input
        input = ""
        model.ask(q)
    }
}

extension Citation: Identifiable { public var id: String { "\(docId)@\(revision)#\(blockOrdinal):\(start)-\(end)" } }

struct TurnView: View {
    let turn: ChatTurn
    let openSource: (Citation) -> Void
    @EnvironmentObject private var voice: Voice

    var body: some View {
        VStack(alignment: .leading, spacing: Space.m) {
            if let scope = turn.scopeName {
                HStack { Spacer(); Text(scope).font(Typo.small).foregroundStyle(Palette.inkMuted) }
            }
            HStack {
                Spacer(minLength: Space.xxl)
                Text(turn.question)
                    .font(Typo.answer).foregroundStyle(Palette.ink)
                    .padding(.horizontal, Space.l).padding(.vertical, Space.m)
                    .background(RoundedRectangle(cornerRadius: Radius.card).fill(Palette.surfaceRaised))
            }
            if let a = turn.answer {
                Text(a.display)
                    .font(Typo.answer).lineSpacing(Typo.answerSpacing).foregroundStyle(Palette.ink)
                    .textSelection(.enabled)
                if !a.calculation.isEmpty {
                    VStack(alignment: .leading, spacing: 2) { ForEach(a.calculation, id: \.self) { Text($0).font(Typo.small).foregroundStyle(Palette.inkMuted) } }
                }
                HStack(spacing: Space.s) {
                    ForEach(Array(a.citations.prefix(3).enumerated()), id: \.offset) { _, c in
                        Button { openSource(c) } label: {
                            HStack(spacing: Space.xs) {
                                Circle().fill(Palette.gold).frame(width: 6, height: 6)
                                Text(c.shortLabel()).font(Typo.small).foregroundStyle(Palette.ink)
                            }
                            .padding(.horizontal, Space.m).frame(minHeight: 32)
                            .background(Capsule().strokeBorder(Palette.hairline))
                            .frame(minHeight: 44)
                        }
                        .buttonStyle(PressStyle())
                        .accessibilityLabel("Source: \(c.label())")
                    }
                    Spacer()
                    Button {
                        if voice.speaking { voice.stopSpeaking() } else { voice.speak(a.spokenText()) }
                    } label: { Image(systemName: voice.speaking ? "stop.circle" : "speaker.wave.2").frame(width: 44, height: 44) }
                    .foregroundStyle(Palette.inkMuted)
                    .accessibilityLabel("Listen to the answer")
                }
            }
        }
    }
}

/** The evidence sheet: the exact words the answer came from, in context, and a way into the document. */
struct EvidenceSheet: View {
    let citation: Citation
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.l) {
                    Overline(citation.locator.describe().isEmpty ? "Source" : citation.locator.describe())
                    Text(Marked.text(citation.blockText, (citation.start, citation.end)))
                        .font(Typo.body).lineSpacing(Typo.bodySpacing).foregroundStyle(Palette.ink)
                        .textSelection(.enabled)
                    if let doc = model.library.find(citation.docId) {
                        NavigationLink { ReaderView(doc: doc, highlight: citation) } label: {
                            Text("Open in document")
                        }
                        .buttonStyle(PrimaryButtonStyle())
                    } else {
                        Text("This document has been removed from My Space.").font(Typo.small).foregroundStyle(Palette.inkMuted)
                    }
                }
                .padding(Space.xl)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(Palette.canvas)
            .navigationTitle(citation.docName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .presentationCornerRadius(Radius.sheet)
        .onAppear { Analytics.shared.log(.source_open) }
    }
}
