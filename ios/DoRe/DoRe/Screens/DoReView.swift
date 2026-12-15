import DoReEngine
import SwiftUI

/** The DoRe chat: ask in words or by voice; every answer carries its source. */
struct DoReView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var voice: Voice
    @Binding var showProfile: Bool
    var openMySpace: () -> Void
    @State private var input = ""
    @State private var evidence: Citation? = nil
    @FocusState private var focused: Bool

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if model.turns.isEmpty { intro } else { chat }
                Hairline()
                inputBar
            }
            .background(Palette.canvas)
            .navigationTitle("DoRe")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { model.newChat() } label: { Image(systemName: "square.and.pencil") }
                        .accessibilityLabel("New chat").disabled(model.turns.isEmpty)
                }
                ProfileButton(show: $showProfile)
            }
            .sheet(item: $evidence) { c in EvidenceSheet(citation: c) }
        }
        .onChange(of: voice.transcript) { _, t in if voice.listening { input = t } }
    }

    private var intro: some View {
        VStack(spacing: Space.l) {
            Spacer()
            Text("Ask your documents").font(Typo.display).foregroundStyle(Palette.ink).multilineTextAlignment(.center)
            Text(model.documents.isEmpty
                 ? "Add a document to My Space first. DoRe answers only from your files and shows you where each answer is."
                 : "DoRe answers only from the \(model.documents.count == 1 ? "document" : "\(model.documents.count) documents") in My Space, and shows you where.")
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

    private var inputBar: some View {
        HStack(alignment: .bottom, spacing: Space.s) {
            TextField(voice.listening ? "Listening…" : "Ask about your documents", text: $input, axis: .vertical)
                .font(Typo.answer)
                .lineLimit(1 ... 5)
                .focused($focused)
                .submitLabel(.send)
                .onSubmit(send)
                .padding(.horizontal, Space.l).padding(.vertical, Space.m)
                .frame(minHeight: 44)
                .background(RoundedRectangle(cornerRadius: 22).fill(Palette.surface))
            Button {
                if voice.listening { voice.stopListening(); send() }
                else { Task { if let problem = await voice.startListening() { model.notice = problem } } }
            } label: {
                Image(systemName: voice.listening ? "stop.fill" : "mic")
                    .frame(width: 44, height: 44)
                    .background(Circle().fill(voice.listening ? Palette.gold.opacity(0.25 + Double(voice.level) * 0.5) : Palette.surface))
            }
            .buttonStyle(PressStyle())
            .accessibilityLabel(voice.listening ? "Stop and ask" : "Ask by voice")
            Button(action: send) {
                Image(systemName: "arrow.up")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(Palette.onPrimary)
                    .frame(width: 44, height: 44)
                    .background(Circle().fill(Palette.primary))
            }
            .buttonStyle(PressStyle())
            .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || model.thinking)
            .accessibilityLabel("Send")
        }
        .foregroundStyle(Palette.ink)
        .padding(Space.m)
        .background(Palette.bar)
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
