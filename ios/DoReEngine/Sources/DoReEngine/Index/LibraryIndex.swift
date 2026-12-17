import Foundation

/** A named record or section that answers can be about. */
public struct Subject: Sendable { public let key: String, name: String, docId: String, aliases: Set<String> }

/** A labeled value found in a document, with the exact source span of the value. */
public struct Field: Sendable {
    public let subjectKey: String?, label: String, labelTokens: [String], citation: Citation
    public var value: String { citation.spanText }
}

/** A retrievable passage: one block plus its section heading for context. */
public struct Passage: Sendable {
    public let doc: DocumentRevision, block: Block, subjectKey: String?, tokens: [String], heading: String?
    public var vectorKey: String { "\(doc.key)#\(block.ordinal)" }
}

/** Immutable search structures over one library snapshot (fields, subjects and BM25). Port of index/LibraryIndex.kt. */
public final class LibraryIndex: @unchecked Sendable {
    public let docs: [DocumentRevision]
    public private(set) var subjects: [Subject] = []
    public private(set) var fields: [Field] = []
    public private(set) var passages: [Passage] = []
    private var df: [String: Int] = [:]
    private var avgLen = 1.0
    public let docById: [String: DocumentRevision]

    public lazy var words: [String: Int] = {
        var m: [String: Int] = [:]
        let re = Rx("\\p{L}+")
        for d in docs { for b in d.blocks { for w in re.findAll(b.text) { m[w.value.lowercased(), default: 0] += 1 } } }
        return m
    }()

    public lazy var timeline: [TimelineEntry] = Timeline.extract(docs)

    public init(_ docs: [DocumentRevision]) {
        self.docs = docs
        docById = Dictionary(docs.map { ($0.docId, $0) }, uniquingKeysWith: { _, b in b })
        for doc in docs { indexDoc(doc) }
        for p in passages { for t in Set(p.tokens) { df[t, default: 0] += 1 } }
        avgLen = passages.isEmpty ? 1.0 : Double(passages.reduce(0) { $0 + $1.tokens.count }) / Double(passages.count)
    }

    public func subject(_ key: String?) -> Subject? { key.flatMap { k in subjects.first { $0.key == k } } }

    private func indexDoc(_ doc: DocumentRevision) {
        var sections: [(Block?, [Block])] = [(nil, [])]
        for b in doc.blocks {
            if b.kind == .HEADING { sections.append((b, [])); continue }
            if b.kind != .CELL && namesRecord(b.text) && sections[sections.count - 1].1.contains(where: { $0.kind != .CELL && namesRecord($0.text) }) {
                sections.append((nil, []))
            }
            sections[sections.count - 1].1.append(b)
        }
        var carried: String? = nil
        for (si, section) in sections.enumerated() {
            let (heading, blocks) = section
            var sectionFields: [(String, Block, Int, Int)] = []
            for b in blocks where b.kind != .CELL {
                var offset = 0
                for line in b.text.kSplit("\n") {
                    let (rest, shift) = ListMarkers.strip(line)
                    if let m = FieldPatterns.LABEL_VALUE.find(rest), let v = m.range(2) {
                        let valueEnd = trimValueEnd(rest, v.start, v.end)
                        sectionFields.append((m.g(1).kTrim, b, offset + shift + v.start, offset + shift + valueEnd))
                    }
                    offset += line.len + 1
                }
            }
            let nameField = sectionFields.first { LibraryIndex.NAME_LABELS.contains(Text.normalize($0.0)) }
            let genericSection = nameField == nil && heading != nil && LibraryIndex.isGenericSection(heading!.text)
            var subjectName: String? = nil
            if let nf = nameField { subjectName = nf.1.text.sub(nf.2, nf.3) }
            else if let h = heading, !genericSection { subjectName = h.text.trimStartChars("# ") }
            let subjectKey = subjectName != nil ? "\(doc.docId)#\(si)" : (genericSection ? carried : nil)
            if let name = subjectName { subjects.append(Subject(key: subjectKey!, name: name, docId: doc.docId, aliases: LibraryIndex.aliasesFor(name))) }
            if let k = subjectKey { carried = k }
            for (label, b, s, e) in sectionFields {
                fields.append(Field(subjectKey: subjectKey, label: label, labelTokens: Text.contentTokens(label), citation: cite(doc, b, s, e)))
            }
            indexTables(doc, blocks.filter { $0.kind == .CELL }, subjectKey)
            for b in blocks {
                passages.append(Passage(doc: doc, block: b, subjectKey: subjectKey, tokens: Text.tokens((heading?.text ?? "") + " " + b.text), heading: heading?.text))
            }
            if let h = heading { passages.append(Passage(doc: doc, block: h, subjectKey: subjectKey, tokens: Text.tokens(h.text), heading: nil)) }
        }
    }

    private func namesRecord(_ text: String) -> Bool {
        guard let first = text.kLines.first(where: { !$0.isBlank }) else { return false }
        guard let m = FieldPatterns.LABEL_VALUE.find(ListMarkers.strip(first).0) else { return false }
        return LibraryIndex.NAME_LABELS.contains(Text.normalize(m.g(1).kTrim))
    }

    private func indexTables(_ doc: DocumentRevision, _ cells: [Block], _ sectionSubject: String?) {
        // Groups in first-seen order, like Kotlin's groupBy.
        var order: [Int?] = []
        var byTable: [Int?: [Block]] = [:]
        for c in cells { if byTable[c.locator.table] == nil { order.append(c.locator.table) }; byTable[c.locator.table, default: []].append(c) }
        for t in order {
            let tcells = byTable[t]!
            var rows: [Int: [Block]] = [:]
            for c in tcells { rows[c.locator.row!, default: []].append(c) }
            let rowKeys = rows.keys.sorted()
            let width = (tcells.map { $0.locator.column! }.max() ?? -1) + 1
            if width == 2 {
                for ri in rowKeys {
                    let r = rows[ri]!
                    guard let label = r.first(where: { $0.locator.column == 0 }), let value = r.first(where: { $0.locator.column == 1 }) else { continue }
                    fields.append(Field(subjectKey: sectionSubject, label: label.text.trimEndChars(": "), labelTokens: Text.contentTokens(label.text), citation: cite(doc, value, 0, value.text.len)))
                }
            } else if width >= 3 && rows.count >= 2 {
                var header: [Int: String] = [:]
                for c in rows[rowKeys[0]]! { header[c.locator.column!] = c.text }
                for ri in rowKeys.dropFirst() {
                    let r = rows[ri]!
                    guard let first = r.first(where: { $0.locator.column == 0 }) else { continue }
                    let key: Block
                    if namesSomething(first.text) { key = first }
                    else if let k = r.sorted(by: { $0.locator.column! < $1.locator.column! }).first(where: { namesSomething($0.text) }) { key = k }
                    else { continue }
                    let subjectKey = "\(doc.docId)#t\(key.locator.table.map(String.init) ?? "null")r\(ri)"
                    subjects.append(Subject(key: subjectKey, name: key.text, docId: doc.docId, aliases: LibraryIndex.aliasesFor(key.text)))
                    for c in r {
                        guard let label = header[c.locator.column!] else { continue }
                        fields.append(Field(subjectKey: subjectKey, label: label, labelTokens: Text.contentTokens(label), citation: cite(doc, c, 0, c.text.len)))
                    }
                }
            }
        }
    }

    private func namesSomething(_ text: String) -> Bool { text.count(Ch.isLetter) >= 2 && !LibraryIndex.PLACEHOLDER.containsMatch(in: text) }

    private func trimValueEnd(_ line: String, _ start: Int, _ end: Int) -> Int {
        var e = end
        while e > start && Ch.isWhitespace(line.u(e - 1)) { e -= 1 }
        if e - 1 > start && line.u(e - 1) == Ch.of(".") { e -= 1 }
        while e > start && Ch.isWhitespace(line.u(e - 1)) { e -= 1 }
        return e
    }

    private func cite(_ doc: DocumentRevision, _ b: Block, _ start: Int, _ end: Int) -> Citation {
        Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, start, end, b.text)
    }

    /** BM25 over passages, optionally restricted. Ties keep passage order, as Kotlin's stable sort does. */
    public func search(_ query: [String], limit: Int = 12, filter: (Passage) -> Bool = { _ in true }) -> [(Passage, Double)] {
        if query.isEmpty || passages.isEmpty { return [] }
        let n = Double(passages.count), k1 = 1.2, b = 0.75
        let q = Set(query)
        var scored: [(Int, Passage, Double)] = []
        for (i, p) in passages.enumerated() where filter(p) {
            var s = 0.0
            let len = Double(p.tokens.count)
            for t in q {
                let tf = p.tokens.reduce(0) { $0 + ($1 == t ? 1 : 0) }
                if tf == 0 { continue }
                let d = Double(df[t] ?? 0)
                let idf = log(1 + (n - d + 0.5) / (d + 0.5))
                s += idf * Double(tf) * (k1 + 1) / (Double(tf) + k1 * (1 - b + b * len / avgLen))
            }
            if s > 0 { scored.append((i, p, s)) }
        }
        scored.sort { $0.2 != $1.2 ? $0.2 > $1.2 : $0.0 < $1.0 }
        return scored.prefix(limit).map { ($0.1, $0.2) }
    }

    public func idf(_ t: String) -> Double {
        let n = max(Double(passages.count), 1.0), d = Double(df[t] ?? 0)
        return log(1 + (n - d + 0.5) / (d + 0.5))
    }

    /** Exact occurrences of an identifier string, case-sensitive and character-exact. */
    public func exactOccurrences(_ raw: String) -> [Citation] {
        docs.flatMap { doc in
            doc.blocks.flatMap { b -> [Citation] in
                var out: [Citation] = []
                var i = b.text.indexOf(raw)
                while i >= 0 {
                    if boundary(b.text, i - 1) && boundary(b.text, i + raw.len) { out.append(cite(doc, b, i, i + raw.len)) }
                    i = b.text.indexOf(raw, from: i + 1)
                }
                return out
            }
        }
    }

    /** Near matches that differ only by case or dash style; shown as candidates, never silently used. */
    public func nearOccurrences(_ raw: String) -> [Citation] {
        let key = Text.normalize(raw)
        return docs.flatMap { doc in
            doc.blocks.flatMap { b -> [Citation] in
                let norm = Text.normalize(b.text)
                var out: [Citation] = []
                var i = norm.indexOf(key)
                while i >= 0 {
                    if norm.len == b.text.len && boundary(b.text, i - 1) && boundary(b.text, i + raw.len) {
                        let c = cite(doc, b, i, i + raw.len)
                        if c.spanText != raw { out.append(c) }
                    }
                    i = norm.indexOf(key, from: i + 1)
                }
                return out
            }
        }
    }

    private func boundary(_ s: String, _ i: Int) -> Bool { i < 0 || i >= s.len || !Ch.isLetterOrDigit(s.u(i)) }

    public static let PLACEHOLDER = Rx("\\$[^$\\n]{1,40}\\$|\\{\\{[^}]{1,40}\\}\\}")
    public static let NAME_LABELS: Set<String> = ["name", "full name", "employee name", "customer name", "product", "product name", "item", "model", "device"]
    private static let NON_ALIAS = Text.STOPWORDS.union(["policy", "section", "manual", "chapter", "part", "general", "overview", "introduction", "details", "information", "record", "notes", "appendix", "table", "summary", "terms", "conditions"])
    private static let SECTION_WORDS: Set<String> = [
        "education", "experience", "professional", "work", "employment", "history", "skill", "core", "technical", "key",
        "summary", "profile", "objective", "career", "project", "side", "certification", "award", "achievement",
        "language", "reference", "contact", "interest", "hobby", "publication", "volunteer", "training", "course",
        "qualification", "academic", "personal", "competency", "strength", "accomplishment", "highlight", "about", "me", "and", "&",
    ]

    public static func isGenericSection(_ heading: String) -> Bool {
        let t = Text.tokens(heading.trimStartChars("# "))
        return !t.isEmpty && t.count <= 4 && t.allSatisfy { SECTION_WORDS.contains($0) }
    }

    public static func aliasesFor(_ name: String) -> Set<String> {
        let toks = Text.tokens(name).filter { $0.len >= 2 && !NON_ALIAS.contains($0) && !Synonyms.isFieldWord($0) }
        if Text.contentTokens(name).count > 4 { return [Text.normalize(name).kTrim] }
        return Set(toks + [Text.normalize(name).kTrim])
    }
}
