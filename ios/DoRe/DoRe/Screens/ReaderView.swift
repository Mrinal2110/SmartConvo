import DoReEngine
import SwiftUI

/** Reads a document block by block, with the cited span marked and scrolled into view. */
struct ReaderView: View {
    let doc: DocumentRevision
    let highlight: Citation?
    @EnvironmentObject private var voice: Voice
    @EnvironmentObject private var model: AppModel

    private var blocks: [Block] { doc.blocks.filter { $0.kind != .FURNITURE } }

    /** The text Listen reads: blocks joined by line breaks, so a spoken range maps back to its block. */
    private var spokenText: String { blocks.map(\.text).joined(separator: "\n") }
    /** UTF-16 start of each block in [spokenText]. */
    private var starts: [Int] {
        var out: [Int] = []; var at = 0
        for b in blocks { out.append(at); at += (b.text as NSString).length + 1 }
        return out
    }
    private var spokenBlock: Int? {
        guard voice.speaking, let r = voice.spokenRange else { return nil }
        return starts.lastIndex { $0 <= r.location }
    }
    /** The word being spoken inside block [i], for word highlighting in Listen. */
    private func spokenSpan(_ i: Int) -> (Int, Int)? {
        guard spokenBlock == i, let r = voice.spokenRange else { return nil }
        let s = r.location - starts[i]
        return (s, min(s + r.length, (blocks[i].text as NSString).length))
    }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: Space.m) {
                    ForEach(Array(blocks.enumerated()), id: \.element.ordinal) { i, b in
                        BlockView(block: b, mark: highlight?.blockOrdinal == b.ordinal ? highlight : nil, spoken: spokenSpan(i))
                            .id(b.ordinal)
                    }
                }
                .padding(Space.xl)
            }
            .onChange(of: spokenBlock) { _, i in
                if let i, i < blocks.count { withAnimation(Motion.ui(Motion.panel)) { proxy.scrollTo(blocks[i].ordinal, anchor: .center) } }
            }
            .onAppear {
                Analytics.shared.log(.reading_open)
                if let h = highlight { DispatchQueue.main.async { proxy.scrollTo(h.blockOrdinal, anchor: .center) } }
            }
        }
        .background(Palette.canvas)
        .navigationTitle(model.title(doc))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    if voice.speaking { voice.stopSpeaking() } else { voice.speak(spokenText) }
                } label: { Image(systemName: voice.speaking ? "stop.circle" : "speaker.wave.2") }
                .accessibilityLabel(voice.speaking ? "Stop listening" : "Listen")
            }
        }
        .onDisappear { voice.stopSpeaking() }
    }
}

struct BlockView: View {
    let block: Block
    let mark: Citation?
    var spoken: (Int, Int)? = nil

    var body: some View {
        switch block.kind {
        case .HEADING:
            Text(Marked.text(block.text, spoken)).font(Typo.sans(20, .semibold, relativeTo: .title3)).foregroundStyle(Palette.ink).padding(.top, Space.m)
        default:
            VStack(alignment: .leading, spacing: 2) {
                if let p = block.locator.page, block.ordinal == 0 || mark != nil { Overline("Page \(p)") }
                Text(Marked.text(block.text, spoken ?? mark.map { ($0.start, $0.end) }))
                    .font(Typo.body).lineSpacing(Typo.bodySpacing).foregroundStyle(Palette.ink)
                    .textSelection(.enabled)
            }
        }
    }
}

/** Builds text with one UTF-16 span marked (engine offsets are UTF-16, like Android and Windows). */
enum Marked {
    static func text(_ s: String, _ span: (Int, Int)?) -> AttributedString {
        var a = AttributedString(s)
        guard let (start, end) = span, start < end,
              let r = Range(NSRange(location: start, length: end - start), in: s),
              let ar = Range(r, in: a) else { return a }
        a[ar].swiftUI.backgroundColor = Palette.sand
        a[ar].swiftUI.foregroundColor = Palette.onAccent
        return a
    }
}
