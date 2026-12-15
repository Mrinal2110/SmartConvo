import Foundation

// Port of engine/src/main/kotlin/app/smartconvo/engine/Model.kt. Names and fields match the Kotlin engine.

/** Supported import formats. */
public enum DocFormat: String, Codable, Sendable { case PDF, DOCX, TXT, XLSX, PPTX, ODT, ODS, ODP, EPUB }

/** HEADING, PARAGRAPH, LINE: running text. CELL: one table cell. FIELD: a label and value placed apart. FURNITURE: running header or footer. */
public enum BlockKind: String, Codable, Sendable { case HEADING, PARAGRAPH, CELL, LINE, FIELD, FURNITURE }

/** A rectangle on a PDF page in points, origin at the top left. */
public struct Box: Codable, Equatable, Sendable {
    public var x0: Float, y0: Float, x1: Float, y1: Float
    public init(x0: Float, y0: Float, x1: Float, y1: Float) { self.x0 = x0; self.y0 = y0; self.x1 = x1; self.y1 = y1 }
    public func union(_ o: Box) -> Box { Box(x0: min(x0, o.x0), y0: min(y0, o.y0), x1: max(x1, o.x1), y1: max(y1, o.y1)) }
}

/** A value inside a block's text with the words that name it. */
public struct FieldSpan: Codable, Equatable, Sendable {
    public var label: String, start: Int, end: Int, typed: Bool
    public init(label: String, start: Int, end: Int, typed: Bool = false) { self.label = label; self.start = start; self.end = end; self.typed = typed }
}

/** Where a piece of extracted text came from. A citation opens exactly this location. */
public struct SourceLocator: Codable, Equatable, Sendable {
    public var page: Int?, heading: String?, paragraph: Int?, table: Int?, row: Int?, column: Int?, lineStart: Int?, lineEnd: Int?

    public init(page: Int? = nil, heading: String? = nil, paragraph: Int? = nil, table: Int? = nil, row: Int? = nil,
                column: Int? = nil, lineStart: Int? = nil, lineEnd: Int? = nil) {
        self.page = page; self.heading = heading; self.paragraph = paragraph; self.table = table; self.row = row
        self.column = column; self.lineStart = lineStart; self.lineEnd = lineEnd
    }

    public func describe() -> String {
        var parts: [String] = []
        if let page { parts.append("page \(page)") }
        if let heading { parts.append(heading) }
        if let table, let row, let column { parts.append("table \(table + 1), row \(row + 1), column \(column + 1)") }
        else if let paragraph { parts.append("paragraph \(paragraph + 1)") }
        if let lineStart { parts.append(lineEnd != nil && lineEnd != lineStart ? "lines \(lineStart)–\(lineEnd!)" : "line \(lineStart)") }
        return parts.joined(separator: ", ")
    }
}

/** How a block's text was read. */
public enum Origin: String, Codable, Sendable { case TYPED, OCR, CLOUD }

/** One unit of immutable extracted text. */
public struct Block: Codable, Equatable, Sendable {
    public var ordinal: Int
    public var kind: BlockKind
    public var text: String
    public var locator: SourceLocator
    public var box: Box?
    public var fields: [FieldSpan]
    public var section: String?
    public var header: String?
    public var role: String?
    public var level: Int?
    public var origin: Origin
    public var confidence: Float?

    public init(_ ordinal: Int, _ kind: BlockKind, _ text: String, _ locator: SourceLocator, box: Box? = nil, fields: [FieldSpan] = [],
                section: String? = nil, header: String? = nil, role: String? = nil, level: Int? = nil, origin: Origin = .TYPED, confidence: Float? = nil) {
        self.ordinal = ordinal; self.kind = kind; self.text = text; self.locator = locator; self.box = box; self.fields = fields
        self.section = section; self.header = header; self.role = role; self.level = level; self.origin = origin; self.confidence = confidence
    }
}

/** Pages that yielded no usable text, or whose order is uncertain. */
public struct ExtractionNotes: Codable, Equatable, Sendable {
    public var skippedPages: [Int], uncertainOrderPages: [Int], warnings: [String]
    public init(skippedPages: [Int] = [], uncertainOrderPages: [Int] = [], warnings: [String] = []) {
        self.skippedPages = skippedPages; self.uncertainOrderPages = uncertainOrderPages; self.warnings = warnings
    }
}

/** Output of an extractor, before it is committed to a library. */
public struct ExtractedDocument: Sendable {
    public var name: String, format: DocFormat, blocks: [Block], notes: ExtractionNotes, pageCount: Int?
    public init(_ name: String, _ format: DocFormat, _ blocks: [Block], notes: ExtractionNotes = ExtractionNotes(), pageCount: Int? = nil) {
        self.name = name; self.format = format; self.blocks = blocks; self.notes = notes; self.pageCount = pageCount
    }
    /** Quota convention: UTF-8 bytes of extracted source text, counted once. */
    public var textBytes: Int64 { blocks.reduce(0) { $0 + Int64($1.text.utf8.count) } }
}

/** A committed, immutable document revision inside a library. */
public struct DocumentRevision: Codable, Equatable, Sendable {
    public var docId: String, revision: Int, name: String, format: DocFormat, blocks: [Block], notes: ExtractionNotes
    public var textBytes: Int64, importedAtMillis: Int64, pageCount: Int?
    public var key: String { "\(docId)@\(revision)" }
    public init(docId: String, revision: Int, name: String, format: DocFormat, blocks: [Block], notes: ExtractionNotes,
                textBytes: Int64, importedAtMillis: Int64, pageCount: Int? = nil) {
        self.docId = docId; self.revision = revision; self.name = name; self.format = format; self.blocks = blocks
        self.notes = notes; self.textBytes = textBytes; self.importedAtMillis = importedAtMillis; self.pageCount = pageCount
    }
}

/** A located span of original text. Values shown or copied always come from here. Offsets are UTF-16 units. */
public struct Citation: Codable, Equatable, Sendable {
    public var docId: String, revision: Int, docName: String, blockOrdinal: Int, locator: SourceLocator
    public var start: Int, end: Int, blockText: String

    public init(_ docId: String, _ revision: Int, _ docName: String, _ blockOrdinal: Int, _ locator: SourceLocator, _ start: Int, _ end: Int, _ blockText: String) {
        self.docId = docId; self.revision = revision; self.docName = docName; self.blockOrdinal = blockOrdinal
        self.locator = locator; self.start = start; self.end = end; self.blockText = blockText
    }

    public var spanText: String { blockText.sub(start, end) }
    public func label() -> String { [docName, locator.describe()].filter { !$0.isBlank }.joined(separator: ", ") }

    /** "Page 2 · row 7": where it is, without the file name. */
    public func shortLabel() -> String {
        var parts: [String] = []
        if let p = locator.page { parts.append("Page \(p)") }
        if locator.table != nil, let row = locator.row { parts.append("row \(row + 1)") }
        else if let ls = locator.lineStart { parts.append(locator.lineEnd != nil && locator.lineEnd != ls ? "lines \(ls)–\(locator.lineEnd!)" : "line \(ls)") }
        else if locator.page == nil, let para = locator.paragraph { parts.append("paragraph \(para + 1)") }
        let s = parts.joined(separator: " · ")
        return s.isEmpty ? "Source" : s
    }
}

public enum Outcome: String, Codable, CaseIterable, Sendable { case ANSWERED, CALCULATED, CLARIFICATION, MISSING, UNSUPPORTED, CONFLICTING }

/** The answer record returned for every turn. */
public struct AnswerRecord: Codable, Equatable, Sendable {
    public var outcome: Outcome
    public var display: String
    public var speech: String
    public var subject: String?
    public var field: String?
    public var rawValue: String?
    public var citations: [Citation]
    public var calculation: [String]
    public var options: [String]
    public var isIdentifier: Bool
    public var spelledValue: String?

    public init(_ outcome: Outcome, _ display: String, _ speech: String, subject: String? = nil, field: String? = nil, rawValue: String? = nil,
                citations: [Citation] = [], calculation: [String] = [], options: [String] = [], isIdentifier: Bool = false, spelledValue: String? = nil) {
        self.outcome = outcome; self.display = display; self.speech = speech; self.subject = subject; self.field = field
        self.rawValue = rawValue; self.citations = citations; self.calculation = calculation; self.options = options
        self.isIdentifier = isIdentifier; self.spelledValue = spelledValue
    }

    private static let LOCATION_NOTE = Rx("\\s*\\((?:line|lines|p\\.|page|pages)\\s[^)]*\\)")
    private static let WS = Rx("\\s+")

    /** What to say aloud: identifiers spelled, location notes such as "(line 4)" left out. */
    public func spokenText() -> String {
        var t = speech
        if isIdentifier, let raw = rawValue, let spelled = spelledValue, t.contains(raw) { t = t.replacingOccurrences(of: raw, with: spelled) }
        t = AnswerRecord.LOCATION_NOTE.replace(t, "")
        t = t.replacingOccurrences(of: "“", with: "\"").replacingOccurrences(of: "”", with: "\"")
        return AnswerRecord.WS.replace(t, " ").kTrim
    }
}
