import DoReEngine
import SwiftUI

/** Reads a document block by block, with the cited span marked and scrolled into view. */
struct ReaderView: View {
    let doc: DocumentRevision
    let highlight: Citation?
    @EnvironmentObject private var voice: Voice
    @EnvironmentObject private var model: AppModel

    private var blocks: [Block] { doc.blocks.filter { $0.kind != .FURNITURE } }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: Space.m) {
                    ForEach(blocks, id: \.ordinal) { b in
                        BlockView(block: b, mark: highlight?.blockOrdinal == b.ordinal ? highlight : nil)
                            .id(b.ordinal)
                    }
                }
                .padding(Space.xl)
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
                    if voice.speaking { voice.stopSpeaking() } else { voice.speak(blocks.map(\.text).joined(separator: "\n")) }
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

    var body: some View {
        switch block.kind {
        case .HEADING:
            Text(block.text).font(Typo.sans(20, .semibold, relativeTo: .title3)).foregroundStyle(Palette.ink).padding(.top, Space.m)
        default:
            VStack(alignment: .leading, spacing: 2) {
                if let p = block.locator.page, block.ordinal == 0 || mark != nil { Overline("Page \(p)") }
                Text(Marked.text(block.text, mark.map { ($0.start, $0.end) }))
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
