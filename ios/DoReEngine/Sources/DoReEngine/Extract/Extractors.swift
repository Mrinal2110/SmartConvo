import Foundation

// Port of extract/Extractors.kt: format detection, TXT, DOCX and per-page PDF text.

/** A specific, user-facing reason an import failed. */
public struct ImportError: Error, Equatable, LocalizedError {
    public let reason: String
    public init(_ reason: String) { self.reason = reason }
    public var errorDescription: String? { reason }
}

public enum Limits {
    public static let MAX_FILE_BYTES = 50 * 1024 * 1024
    public static let MAX_DOCX_XML_BYTES = 40 * 1024 * 1024
}

/** Shared pattern for "Label: value" lines. */
public enum FieldPatterns {
    public static let LABEL_VALUE = Rx("^\\s*([\\p{L}][\\p{L}\\p{N} ./()&'’-]{0,48}?)\\s*[:：]\\s*(\\S.*)$")
}

public enum FormatDetector {
    static let OFFICE_EXTENSIONS: [(String, DocFormat)] = [
        (".xlsx", .XLSX), (".xlsm", .XLSX), (".pptx", .PPTX), (".ppsx", .PPTX),
        (".odt", .ODT), (".ods", .ODS), (".odp", .ODP), (".epub", .EPUB),
    ]

    public static func detect(_ bytes: [UInt8], _ fileName: String) throws -> DocFormat {
        if bytes.count >= 4 && bytes[0] == 0x25 && bytes[1] == 0x50 && bytes[2] == 0x44 && bytes[3] == 0x46 { return .PDF }
        if bytes.count >= 4 && bytes[0] == 0xD0 && bytes[1] == 0xCF && bytes[2] == 0x11 && bytes[3] == 0xE0 {
            throw ImportError("This looks like a password-protected Word file or an old .doc file. Save it as an unprotected .docx and import again.")
        }
        let lower = fileName.lowercased()
        if bytes.count >= 2 && bytes[0] == 0x50 && bytes[1] == 0x4B {
            if lower.hasSuffix(".docx") || lower.hasSuffix(".docm") || DocxExtractor.looksLikeDocx(bytes) { return .DOCX }
            if let k = officeKind(bytes, lower) { return k }
            throw ImportError("This is a compressed archive, not a document. Supported imports are PDF, Word, Excel, PowerPoint, OpenDocument, EPUB and text files.")
        }
        if lower.hasSuffix(".pdf") { throw ImportError("This file is named .pdf but is not a valid PDF. It may be corrupt.") }
        if lower.hasSuffix(".docx") { throw ImportError("This file is named .docx but is not a valid Word document. It may be corrupt.") }
        if looksBinary(bytes) { throw ImportError("Unsupported file type. Supported imports are PDF, Word, Excel, PowerPoint, OpenDocument, EPUB and text files.") }
        return .TXT
    }

    static func officeKind(_ bytes: [UInt8], _ lower: String) -> DocFormat? {
        if let hit = OFFICE_EXTENSIONS.first(where: { lower.hasSuffix($0.0) }) { return hit.1 }
        guard let zip = try? ZipArchive(bytes) else { return nil }
        let names = Set(zip.names)
        if names.contains("xl/workbook.xml") { return .XLSX }
        if names.contains("ppt/presentation.xml") { return .PPTX }
        if names.contains("META-INF/container.xml") && names.contains(where: { $0.hasSuffix(".opf") }) { return .EPUB }
        if names.contains("content.xml") {
            let mime = (try? zip.read("mimetype", maxBytes: 256)).flatMap { $0 }.map { String(decoding: $0, as: UTF8.self).kTrim }
            switch mime {
            case "application/vnd.oasis.opendocument.text": return .ODT
            case "application/vnd.oasis.opendocument.spreadsheet": return .ODS
            case "application/vnd.oasis.opendocument.presentation": return .ODP
            default: return nil
            }
        }
        return nil
    }

    private static func looksBinary(_ bytes: [UInt8]) -> Bool {
        if bytes.count >= 2 && ((bytes[0] == 0xFF && bytes[1] == 0xFE) || (bytes[0] == 0xFE && bytes[1] == 0xFF)) { return false }
        return bytes.prefix(4096).contains(0)
    }
}

public enum TxtExtractor {
    private static let PIPE_ROW = Rx("^\\|.*\\|.*\\|$")
    private static let PIPE_RULE = Rx("^\\|[\\s:|-]+\\|$")
    private static let UNIT_AFTER_NUMBER = Rx("\\d\\s*(?:%|[a-zA-Z]{1,3}\\b)")

    public static func extract(_ name: String, _ bytes: [UInt8]) throws -> ExtractedDocument {
        let text = try decode(bytes)
        var blocks: [Block] = []
        let lines = text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n").kSplit("\n")
        var start = -1
        var buf = ""
        var heading: String? = nil
        func flush(_ endLine: Int) {
            if start >= 0 {
                let t = buf.kTrim
                let first = t.substringBefore("\n").kTrim
                if !t.isEmpty && start < endLine && t.contains("\n") && first.kSplit(" ").count <= 6 &&
                    (isHeadingLike(first) || titleLine(first, t.substringAfter("\n"))) && !first.hasSuffix(":") {
                    heading = first
                    blocks.append(Block(blocks.count, .HEADING, first, SourceLocator(heading: first, lineStart: start, lineEnd: start)))
                    blocks.append(Block(blocks.count, .LINE, t.substringAfter("\n").kTrim, SourceLocator(heading: first, lineStart: start + 1, lineEnd: endLine)))
                } else if !t.isEmpty {
                    let kind: BlockKind = start == endLine && (isHeadingLike(t) || loneTitle(t)) ? .HEADING : .LINE
                    if kind == .HEADING { heading = t }
                    blocks.append(Block(blocks.count, kind, t, SourceLocator(heading: heading, lineStart: start, lineEnd: endLine)))
                }
            }
            start = -1
            buf = ""
        }
        var table = -1, row = -1, inTable = false
        for (i, raw) in lines.enumerated() {
            let line = raw.replacingOccurrences(of: "\\s+$", with: "", options: .regularExpression)
            let lineNo = i + 1
            if PIPE_ROW.matches(line.kTrim) {
                flush(lineNo - 1)
                if !inTable { table += 1; row = -1; inTable = true }
                if PIPE_RULE.matches(line.kTrim) { continue }
                row += 1
                let header = row == 0 && (i + 1 < lines.count && PIPE_RULE.matches(lines[i + 1].kTrim))
                var inner = line.kTrim
                if inner.hasPrefix("|") { inner = inner.sub(1) }
                if inner.hasSuffix("|") { inner = inner.sub(0, inner.len - 1) }
                for (col, cell) in inner.kSplit("|").enumerated() {
                    let t = cell.kTrim
                    if !t.isEmpty {
                        blocks.append(Block(blocks.count, .CELL, t, SourceLocator(table: table, row: row, column: col, lineStart: lineNo, lineEnd: lineNo), role: header ? "HEADER" : nil))
                    }
                }
                continue
            }
            inTable = false
            if line.isBlank {
                flush(lineNo - 1)
            } else {
                let standalone = FieldPatterns.LABEL_VALUE.containsMatch(in: line) || isHeadingLike(line.kTrim)
                if standalone {
                    flush(lineNo - 1)
                    start = lineNo; buf += line; flush(lineNo)
                } else {
                    if start < 0 { start = lineNo } else { buf += "\n" }
                    buf += line
                }
            }
        }
        flush(lines.count)
        if blocks.isEmpty { throw ImportError("The text file is empty.") }
        return ExtractedDocument(name, .TXT, blocks)
    }

    private static func loneTitle(_ t: String) -> Bool {
        let words = t.kSplit(" ")
        return (3 ... 60).contains(t.len) && (2 ... 6).contains(words.count) && Ch.isUpperCase(t.u(0)) && Ch.isLetterOrDigit(t.u(t.len - 1)) &&
            !t.contains(":") && !UNIT_AFTER_NUMBER.containsMatch(in: t) &&
            words.filter { $0.first.map { Ch.isUpperCase($0.u16) } ?? false }.count * 2 >= words.count
    }

    private static func titleLine(_ first: String, _ rest: String) -> Bool {
        let r = rest.kTrim
        return (2 ... 50).contains(first.len) && (Ch.isUpperCase(first.u(0)) || Ch.isDigit(first.u(0))) && Ch.isLetterOrDigit(first.u(first.len - 1)) &&
            first.kSplit(" ").count <= 5 && r.len > first.len * 2 && (r.first.map { Ch.isUpperCase($0.u16) } ?? false)
    }

    private static func isHeadingLike(_ t: String) -> Bool {
        (2 ... 60).contains(t.len) && !t.hasSuffix(".") && !t.contains(":") &&
            (t.hasPrefix("#") || (t == t.uppercased() && t.any(Ch.isLetter)))
    }

    public static func decode(_ bytes: [UInt8]) throws -> String {
        func strict(_ b: ArraySlice<UInt8>, _ enc: String.Encoding) throws -> String {
            guard let s = String(data: Data(b), encoding: enc) else {
                throw ImportError("The text file uses an encoding SmartConvo cannot read. Save a UTF-8 copy and import that.")
            }
            return s.hasPrefix("\u{feff}") ? String(s.dropFirst()) : s
        }
        if bytes.count >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF { return try strict(bytes[3...], .utf8) }
        if bytes.count >= 2 && bytes[0] == 0xFF && bytes[1] == 0xFE { return try strict(bytes[2...], .utf16LittleEndian) }
        if bytes.count >= 2 && bytes[0] == 0xFE && bytes[1] == 0xFF { return try strict(bytes[2...], .utf16BigEndian) }
        return try strict(bytes[...], .utf8)
    }
}

/** Minimal, dependency-free DOCX reader: paragraphs, headings and table cells. Macros are never read. */
public enum DocxExtractor {
    public static func looksLikeDocx(_ bytes: [UInt8]) -> Bool {
        (try? ZipArchive(bytes))?.names.contains("word/document.xml") ?? false
    }

    public static func extract(_ name: String, _ bytes: [UInt8]) throws -> ExtractedDocument {
        guard let xml = try readPart(bytes, "word/document.xml") else {
            throw ImportError("This Word file has no document body. It may be corrupt or not a real .docx.")
        }
        let blocks = parse(xml)
        if blocks.isEmpty { throw ImportError("This Word document contains no readable text.") }
        return ExtractedDocument(name, .DOCX, blocks)
    }

    private static func readPart(_ bytes: [UInt8], _ part: String) throws -> String? {
        do {
            let zip = try ZipArchive(bytes)
            guard let data = try zip.read(part, maxBytes: Limits.MAX_DOCX_XML_BYTES) else { return nil }
            return String(decoding: data, as: UTF8.self)
        } catch ZipArchive.ZipError.tooLarge {
            throw ImportError("This Word document is too large to process safely.")
        } catch let e as ImportError { throw e }
        catch { throw ImportError("This Word file is damaged and cannot be opened.") }
    }

    private static let TAG = Rx("<(/?)([A-Za-z0-9_:.-]+)([^>]*?)(/?)>|([^<]+)")
    private static let VAL_ATTR = Rx("w:val=\"([^\"]*)\"")
    private static let SPACES = Rx("[ \\t]+")

    static func parse(_ xml: String) -> [Block] {
        var blocks: [Block] = []
        var currentHeading: String? = nil
        var paraIndex = 0, tableIndex = -1, tableDepth = 0, row = -1, col = -1
        var cellText = "", para = ""
        var inPara = false, inText = false
        var paraStyle: String? = nil
        var outlineLevel: Int? = nil

        func endParagraph() {
            let t = SPACES.replace(para, " ").kTrim
            if tableDepth > 0 {
                if !t.isEmpty { if !cellText.isEmpty { cellText += "\n" }; cellText += t }
            } else if !t.isEmpty {
                let style = paraStyle?.lowercased() ?? ""
                let isHeading = outlineLevel != nil || style.hasPrefix("heading") || style == "title" || style.hasPrefix("berschrift")
                if isHeading {
                    currentHeading = t
                    let digits = String(style.reversed().prefix { $0.isNumber }.reversed())
                    let level = Int(digits) ?? outlineLevel.map { $0 + 1 } ?? 1
                    blocks.append(Block(blocks.count, .HEADING, t, SourceLocator(heading: t, paragraph: paraIndex), level: min(max(level, 1), 9)))
                } else {
                    blocks.append(Block(blocks.count, .PARAGRAPH, t, SourceLocator(heading: currentHeading, paragraph: paraIndex)))
                }
                paraIndex += 1
            }
            para = ""; paraStyle = nil; outlineLevel = nil
        }

        for m in TAG.findAll(xml) {
            if let text = m.group(5) {
                if inText { para += unescape(text) }
                continue
            }
            let closing = m.g(1) == "/", tag = m.g(2), attrs = m.g(3), selfClosing = m.g(4) == "/"
            switch tag {
            case "w:p":
                if !closing && !selfClosing { inPara = true; para = "" } else if closing { inPara = false; endParagraph() }
            case "w:t": inText = !closing && !selfClosing
            case "w:tab": if inPara && !closing { para += "\t" }
            case "w:br", "w:cr": if inPara && !closing { para += "\n" }
            case "w:pStyle": if let v = VAL_ATTR.find(attrs) { paraStyle = v.g(1) }
            case "w:outlineLvl":
                if let v = VAL_ATTR.find(attrs).flatMap({ Int($0.g(1)) }), v < 9 { outlineLevel = v }
            case "w:tbl":
                if !closing { tableDepth += 1; if tableDepth == 1 { tableIndex += 1; row = -1 } } else { tableDepth -= 1 }
            case "w:tr": if !closing && tableDepth == 1 { row += 1; col = -1 }
            case "w:tc":
                if tableDepth == 1 {
                    if !closing { col += 1; cellText = "" } else {
                        let t = cellText.kTrim
                        if !t.isEmpty { blocks.append(Block(blocks.count, .CELL, t, SourceLocator(heading: currentHeading, table: tableIndex, row: row, column: col))) }
                        cellText = ""
                    }
                }
            default: break
            }
        }
        return blocks
    }

    private static let HEX_ENT = Rx("&#x([0-9A-Fa-f]+);")
    private static let DEC_ENT = Rx("&#([0-9]+);")

    static func unescape(_ s: String) -> String {
        var t = s.replacingOccurrences(of: "&lt;", with: "<").replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"").replacingOccurrences(of: "&apos;", with: "'")
        t = HEX_ENT.replace(t) { m in UInt32(m.g(1), radix: 16).flatMap(Unicode.Scalar.init).map { String(Character($0)) } ?? m.value }
        t = DEC_ENT.replace(t) { m in UInt32(m.g(1)).flatMap(Unicode.Scalar.init).map { String(Character($0)) } ?? m.value }
        return t.replacingOccurrences(of: "&amp;", with: "&")
    }
}

/** Builds a PDF document from per-page text produced by a platform PDF library (PDFKit on iPhone). */
public enum PdfPages {
    public static let MIN_PAGE_CHARS = 16
    private static let BULLET = Rx("^(?:[•▪●◦‣∙·*–-]|o(?=\\s)|\\d{1,2}[.)](?=\\s))\\s*")
    private static let FOOTER = Rx("\\s[·|•]\\s\\d{1,3}(?:\\s[·|•]\\s|\\s*$)")
    private static let PARA_BREAK = Rx("\n\\s*\n")
    private static let CONNECTORS: Set<String> = ["and", "or", "of", "the", "a", "an", "to", "in", "for", "with", "by", "at", "from", "across", "–", "—", "-"]

    public static func build(_ name: String, _ pages: [String], _ uncertainOrderPages: [Int] = []) throws -> ExtractedDocument {
        var blocks: [Block] = []
        var skipped: [Int] = []
        for (i, raw) in pages.enumerated() {
            let pageNo = i + 1
            if raw.count(Ch.isLetterOrDigit) < MIN_PAGE_CHARS { skipped.append(pageNo); continue }
            var heading: String? = nil
            var paraIdx = 0
            for chunk in PARA_BREAK.split(raw.replacingOccurrences(of: "\r\n", with: "\n")) {
                let lines = chunk.kSplit("\n").map(\.kTrim).filter { !$0.isEmpty }
                var buf: [String] = []
                func flush() {
                    if !buf.isEmpty {
                        blocks.append(Block(blocks.count, .PARAGRAPH, buf.joined(separator: " "), SourceLocator(page: pageNo, heading: heading, paragraph: paraIdx)))
                        paraIdx += 1
                        buf.removeAll()
                    }
                }
                for l in lines {
                    if FieldPatterns.LABEL_VALUE.containsMatch(in: l) || Timeline.isEntryLine(l) || FOOTER.containsMatch(in: l) || (!buf.isEmpty && Text.isSectionTitle(l)) {
                        flush()
                        blocks.append(Block(blocks.count, .PARAGRAPH, l, SourceLocator(page: pageNo, heading: heading, paragraph: paraIdx)))
                        paraIdx += 1
                    } else if lines.count > 1 && (2 ... 60).contains(l.len) && !l.hasSuffix(".") && Ch.isUpperCase(l.u(0)) && buf.isEmpty && l.kSplit(" ").count <= 6 {
                        flush()
                        heading = l
                        blocks.append(Block(blocks.count, .HEADING, l, SourceLocator(page: pageNo, heading: l, paragraph: paraIdx)))
                        paraIdx += 1
                    } else {
                        if BULLET.containsMatch(in: l) || (!buf.isEmpty && isTableRow(buf.last!) && isTableRow(l)) { flush() }
                        buf.append(l)
                    }
                }
                flush()
            }
        }
        if blocks.isEmpty { throw ImportError("No readable text was found in this PDF. If it is a scan or photo, try a clearer copy.") }
        var warnings: [String] = []
        if !skipped.isEmpty { warnings.append("Skipped \(skipped.count) page(s) with no usable text: \(skipped.map(String.init).joined(separator: ", ")).") }
        if !uncertainOrderPages.isEmpty { warnings.append("Reading order may be uncertain on page(s) \(uncertainOrderPages.map(String.init).joined(separator: ", ")).") }
        return ExtractedDocument(name, .PDF, blocks, notes: ExtractionNotes(skippedPages: skipped, uncertainOrderPages: uncertainOrderPages, warnings: warnings), pageCount: pages.count)
    }

    private static func isTableRow(_ l: String) -> Bool {
        let first = l.u(0)
        let lastWord = (l.kSplit(" ").last ?? "").lowercased()
        return l.kSplit(" ").count <= 14 && (Ch.isUpperCase(first) || "₹$€£".utf16.contains(first)) && l.any(Ch.isDigit) &&
            !l.hasSuffix(",") && !CONNECTORS.contains(lastWord)
    }
}
