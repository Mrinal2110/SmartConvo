import DoReEngine
import SwiftUI
import UniformTypeIdentifiers

/** My Space: the person's own documents, kept encrypted on this iPhone. */
struct MySpaceView: View {
    @EnvironmentObject private var model: AppModel
    @Binding var showProfile: Bool
    @State private var picking = false
    @State private var pasting = false
    @State private var settingsFor: DocumentRevision? = nil

    static let types: [UTType] = [.pdf, .plainText, .text] + ["docx", "md", "csv", "xlsx", "xlsm", "pptx", "ppsx", "odt", "ods", "odp", "epub"].compactMap { UTType(filenameExtension: $0) }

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
                        Button { model.createStack(model.suggestStackName(), []) } label: { Label("New stack", systemImage: "square.stack") }
                    } label: { Image(systemName: "plus") }
                    .accessibilityLabel("Add a document")
                }
                ProfileButton(show: $showProfile)
            }
            .navigationDestination(for: String.self) { docId in
                if let doc = model.library.find(docId) { ReaderView(doc: doc, highlight: nil) }
            }
            .navigationDestination(for: Folder.self) { stack in StackView(stackId: stack.id) }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: Self.types, allowsMultipleSelection: true) { result in
            if case let .success(urls) = result { urls.forEach(model.importFile(at:)) }
        }
        .sheet(isPresented: $pasting) { PasteSheet() }
        .sheet(item: $settingsFor) { DocumentSettingsSheet(doc: $0) }
    }

    private var empty: some View {
        VStack(spacing: Space.l) {
            Spacer()
            Text("Your documents live here").font(Typo.title).foregroundStyle(Palette.ink)
            Text("Add a PDF, Word, Excel, PowerPoint, OpenDocument, EPUB or text file. It stays on this iPhone, encrypted, and DoRe answers only from what's in it.")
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
            if !model.stacks.isEmpty {
                Section("Stacks") {
                    ForEach(model.stacks) { stack in
                        NavigationLink(value: stack) {
                            Label { Text(stack.name).font(Typo.sans(16, .medium)) + Text("  \(stack.docIds.count)").font(Typo.small).foregroundColor(Palette.inkMuted) }
                                icon: { Image(systemName: "square.stack").foregroundStyle(Palette.gold) }
                        }
                        .listRowBackground(Palette.canvas)
                    }
                }
            }
            Section {
                ForEach(model.documents, id: \.docId) { doc in
                    NavigationLink(value: doc.docId) { DocumentRow(doc: doc, nickname: model.nicknames[doc.docId]) }
                        .listRowBackground(Palette.canvas)
                        .contextMenu {
                            Button { settingsFor = doc } label: { Label("Nickname and details", systemImage: "info.circle") }
                            Menu {
                                ForEach(model.stacks) { st in
                                    Button(st.name) { model.add(doc, to: st) }.disabled(st.docIds.contains(doc.docId))
                                }
                                Button { model.createStack(model.suggestStackName(), [doc.docId]) } label: { Label("New stack", systemImage: "plus") }
                            } label: { Label("Add to stack", systemImage: "square.stack") }
                            Button(role: .destructive) { model.delete(doc) } label: { Label("Remove", systemImage: "trash") }
                        }
                        .swipeActions(edge: .leading) {
                            Button { settingsFor = doc } label: { Label("Nickname", systemImage: "at") }.tint(Palette.gold)
                        }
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

extension DocumentRevision: Identifiable { public var id: String { docId } }

struct DocumentRow: View {
    let doc: DocumentRevision
    var nickname: String? = nil
    var body: some View {
        HStack(spacing: Space.m) {
            Text(doc.format.rawValue)
                .font(Typo.sans(11, .semibold, relativeTo: .caption2))
                .foregroundStyle(Palette.onAccent)
                .frame(width: 44, height: 44)
                .background(RoundedRectangle(cornerRadius: Radius.control).fill(Palette.accents[doc.docId.utf8.reduce(0) { ($0 + Int($1)) % 997 } % Palette.accents.count]))
            VStack(alignment: .leading, spacing: 2) {
                Text(nickname.map { "@" + $0 } ?? doc.name).font(Typo.sans(16, .medium)).foregroundStyle(Palette.ink).lineLimit(2)
                if nickname != nil { Text(doc.name).font(Typo.small).foregroundStyle(Palette.inkMuted).lineLimit(1) }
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

/** A file's settings: its nickname for "@" on the DoRe screen, with the original name kept as it is. */
struct DocumentSettingsSheet: View {
    let doc: DocumentRevision
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var nickname = ""
    @State private var problem: String? = nil

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("For example: lease", text: $nickname)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onSubmit(save)
                } header: { Text("Nickname") } footer: {
                    Text(problem ?? "Type @\(nickname.isEmpty ? "nickname" : Nicknames.clean(nickname)) on the DoRe screen to ask this file only. Up to \(Nicknames.MAX) letters, numbers, spaces, dots, dashes or underscores.")
                        .foregroundStyle(problem == nil ? Palette.inkMuted : Palette.danger)
                }
                Section("Original file") {
                    LabeledContent("Name", value: doc.name)
                    LabeledContent("Type", value: doc.format.rawValue)
                    if let p = doc.pageCount { LabeledContent("Pages", value: "\(p)") }
                    LabeledContent("Text", value: Library.fmtBytes(doc.textBytes))
                }
            }
            .navigationTitle("File settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save", action: save) }
            }
            .onAppear { nickname = model.nicknames[doc.docId] ?? "" }
        }
        .presentationDetents([.medium, .large])
    }

    private func save() {
        problem = model.setNickname(doc, nickname)
        if problem == nil { dismiss() }
    }
}

extension Folder: Hashable { public func hash(into h: inout Hasher) { h.combine(id) } }

/** One stack: its files, rename, and remove (the files stay in My Space). */
struct StackView: View {
    let stackId: String
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var renaming = false
    @State private var name = ""

    private var stack: Folder? { model.stacks.first { $0.id == stackId } }

    var body: some View {
        Group {
            if let stack {
                List {
                    if stack.docIds.isEmpty {
                        Text("No files yet. In My Space, press and hold a file and choose Add to stack.").font(Typo.small).foregroundStyle(Palette.inkMuted)
                            .listRowBackground(Palette.canvas)
                    }
                    ForEach(model.documents(in: stack), id: \.docId) { doc in
                        NavigationLink(value: doc.docId) { DocumentRow(doc: doc, nickname: model.nicknames[doc.docId]) }
                            .listRowBackground(Palette.canvas)
                    }
                    .onDelete { idx in idx.map { model.documents(in: stack)[$0] }.forEach { model.remove($0, from: stack) } }
                }
                .listStyle(.plain)
                .scrollContentBackground(.hidden)
                .navigationTitle(stack.name)
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) {
                        Menu {
                            Button { name = stack.name; renaming = true } label: { Label("Rename", systemImage: "pencil") }
                            Button(role: .destructive) { model.deleteStack(stack); dismiss() } label: { Label("Remove stack", systemImage: "trash") }
                        } label: { Image(systemName: "ellipsis.circle") }
                    }
                }
                .alert("Rename stack", isPresented: $renaming) {
                    TextField("Name", text: $name)
                    Button("Cancel", role: .cancel) {}
                    Button("Save") { model.renameStack(stack, name) }
                } message: { Text("Removing a stack never removes its files.") }
            }
        }
        .background(Palette.canvas)
    }
}
