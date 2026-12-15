import DoReEngine
import SwiftUI
import UniformTypeIdentifiers

/** My Space: the person's own documents, kept encrypted on this iPhone. */
struct MySpaceView: View {
    @EnvironmentObject private var model: AppModel
    @Binding var showProfile: Bool
    @State private var picking = false
    @State private var pasting = false

    private static let types: [UTType] = [.pdf, .plainText, .text] + ["docx", "md", "csv"].compactMap { UTType(filenameExtension: $0) }

    var body: some View {
        NavigationStack {
            Group {
                if model.documents.isEmpty && model.importing == nil { empty } else { list }
            }
            .background(Palette.canvas)
            .navigationTitle("My Space")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Menu {
                        Button { picking = true } label: { Label("Import a file", systemImage: "doc.badge.plus") }
                        Button { pasting = true } label: { Label("Paste text", systemImage: "doc.on.clipboard") }
                    } label: { Image(systemName: "plus") }
                    .accessibilityLabel("Add a document")
                }
                ProfileButton(show: $showProfile)
            }
            .navigationDestination(for: String.self) { docId in
                if let doc = model.library.find(docId) { ReaderView(doc: doc, highlight: nil) }
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: Self.types, allowsMultipleSelection: true) { result in
            if case let .success(urls) = result { urls.forEach(model.importFile(at:)) }
        }
        .sheet(isPresented: $pasting) { PasteSheet() }
    }

    private var empty: some View {
        VStack(spacing: Space.l) {
            Spacer()
            Text("Your documents live here").font(Typo.title).foregroundStyle(Palette.ink)
            Text("Add a PDF, Word or text file. It stays on this iPhone, encrypted, and DoRe answers only from what's in it.")
                .font(Typo.body).foregroundStyle(Palette.inkMuted).multilineTextAlignment(.center)
            Button("Import a file") { picking = true }.buttonStyle(PrimaryButtonStyle())
            Button("Paste text") { pasting = true }.font(Typo.sans(16, .medium)).frame(minHeight: 44)
            Spacer()
        }
        .padding(Space.xl)
        .frame(maxWidth: .infinity)
    }

    private var list: some View {
        List {
            if let status = model.importing {
                HStack(spacing: Space.m) { ProgressView(); Text(status).font(Typo.small).foregroundStyle(Palette.inkMuted) }
                    .listRowBackground(Palette.canvas)
            }
            Section {
                ForEach(model.documents, id: \.docId) { doc in
                    NavigationLink(value: doc.docId) { DocumentRow(doc: doc) }
                        .listRowBackground(Palette.canvas)
                }
                .onDelete { idx in idx.map { model.documents[$0] }.forEach(model.delete) }
            } footer: {
                Text(model.usedText).font(Typo.small).foregroundStyle(Palette.inkMuted)
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
    }
}

struct DocumentRow: View {
    let doc: DocumentRevision
    var body: some View {
        HStack(spacing: Space.m) {
            Text(doc.format.rawValue)
                .font(Typo.sans(11, .semibold, relativeTo: .caption2))
                .foregroundStyle(Palette.onAccent)
                .frame(width: 44, height: 44)
                .background(RoundedRectangle(cornerRadius: Radius.control).fill(Palette.accents[doc.docId.utf8.reduce(0) { ($0 + Int($1)) % 997 } % Palette.accents.count]))
            VStack(alignment: .leading, spacing: 2) {
                Text(doc.name).font(Typo.sans(16, .medium)).foregroundStyle(Palette.ink).lineLimit(2)
                Text(detail).font(Typo.small).foregroundStyle(Palette.inkMuted)
            }
        }
        .padding(.vertical, Space.xs)
        .accessibilityElement(children: .combine)
    }

    private var detail: String {
        var parts: [String] = []
        if let p = doc.pageCount { parts.append(p == 1 ? "1 page" : "\(p) pages") }
        parts.append(Library.fmtBytes(doc.textBytes) + " of text")
        parts.append(Date(timeIntervalSince1970: Double(doc.importedAtMillis) / 1000).formatted(date: .abbreviated, time: .omitted))
        return parts.joined(separator: " · ")
    }
}

struct PasteSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    var body: some View {
        NavigationStack {
            TextEditor(text: $text)
                .font(Typo.body)
                .padding(Space.l)
                .scrollContentBackground(.hidden)
                .background(Palette.canvas)
                .navigationTitle("Paste text")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Add") { model.importPasted(text); dismiss() }
                            .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
                .onAppear { if let s = UIPasteboard.general.string, text.isEmpty { text = s } }
        }
    }
}
