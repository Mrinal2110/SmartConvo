import Foundation

/**
 * Port of extract/OfficeReaders.kt: small readers for Excel (.xlsx), PowerPoint (.pptx), OpenDocument text /
 * sheets / slides (.odt, .ods, .odp) and EPUB, written for this app (no office library). They produce the same
 * blocks as PDF and Word: headings, paragraphs, and table cells with their column headers.
 *
 * Safety: entry count, entry size and total unpacked size are capped (zip bombs), entity expansion is never
 * performed (no DTDs are read), and nothing is written to disk.
 */
public enum OfficeReaders {
    static let MAX_ENTRIES = 5_000
    static let MAX_TOTAL = 120 * 1024 * 1024
    static let MAX_SHEET_ROWS = 20_000
    static let MAX_COLS = 60

    public static func extract(_ name: String, _ bytes: [UInt8], _ kind: DocFormat) throws -> ExtractedDocument {
        let parts = try unzip(bytes)
        let blocks: [Block]
        switch kind {
        case .XLSX: blocks = xlsx(parts)
        case .PPTX: blocks = pptx(parts)
        case .ODT: blocks = odfText(parts)
        case .ODS: blocks = odfSheets(parts)
        case .ODP: blocks = odfSlides(parts)
        case .EPUB: blocks = epub(parts)
        default: throw ImportError("Not an office format.")
        }
        if blocks.isEmpty { throw ImportError("This file contains no readable text.") }
        let numbered = blocks.enumerated().map { i, b -> Block in var c = b; c.ordinal = i; return c }
        return ExtractedDocument(name, kind, numbered, pageCount: blocks.compactMap { $0.locator.page }.max())
    }

    // MARK: zip

    static func unzip(_ bytes: [UInt8], only: Set<String>? = nil) throws -> [String: String] {
        let zip: ZipArchive
        do { zip = try ZipArchive(bytes) } catch { throw ImportError("This file is damaged and cannot be opened.") }
        if zip.entries.count > MAX_ENTRIES { throw ImportError("This file has too many parts to open safely.") }
        var out: [String: String] = [:]
        var total = 0
        let kinds = [".xml", ".rels", ".opf", ".xhtml", ".html", ".htm"]
        for e in zip.entries {
            if e.name.hasSuffix("/") { continue }
            if let only, !only.contains(e.name) { continue }
            if !(kinds.contains { e.name.hasSuffix($0) } || e.name == "mimetype") { continue }
            let data: [UInt8]
            do { data = try zip.read(e, maxBytes: Limits.MAX_DOCX_XML_BYTES) }
            catch ZipArchive.ZipError.tooLarge { throw ImportError("This file is too large to process safely.") }
            catch { throw ImportError("This file is damaged and cannot be opened.") }
            total += data.count
            if total > MAX_TOTAL { throw ImportError("This file is too large to process safely.") }
            out[e.name] = String(decoding: data, as: UTF8.self)
        }
        return out
    }

    // MARK: tiny XML scanning

    struct Tag { let name: String; let attrs: String; let closing: Bool; let selfClosing: Bool; let text: String? }

    private static let TOKEN = Rx("(?s)<!--.*?-->|<!\\[CDATA\\[(.*?)]]>|<[!?][^>]*>|<(/?)([A-Za-z0-9_:.-]+)([^>]*?)(/?)>|([^<]+)")

    static func scan(_ xml: String) -> [Tag] {
        TOKEN.findAll(xml).compactMap { m in
            let v = m.value
            if v.hasPrefix("<!--") || v.hasPrefix("<?") || (v.hasPrefix("<!") && !v.hasPrefix("<![CDATA[")) { return nil }
            if v.hasPrefix("<![CDATA[") { return Tag(name: "#text", attrs: "", closing: false, selfClosing: false, text: m.g(1)) }
            if !m.g(6).isEmpty { return Tag(name: "#text", attrs: "", closing: false, selfClosing: false, text: decode(m.g(6))) }
            return Tag(name: m.g(3), attrs: m.g(4), closing: m.g(2) == "/", selfClosing: m.g(5) == "/", text: nil)
        }
    }

    static func attr(_ attrs: String, _ name: String) -> String? {
        let esc = NSRegularExpression.escapedPattern(for: name)
        if let m = Rx("(?:^|\\s)" + esc + "\\s*=\\s*\"([^\"]*)\"").find(attrs) { return decode(m.g(1)) }
        if let m = Rx("(?:^|\\s)" + esc + "\\s*=\\s*'([^']*)'").find(attrs) { return decode(m.g(1)) }
        return nil
    }

    private static let ENTITY = Rx("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos|nbsp);")
    static func decode(_ s: String) -> String {
        guard s.contains("&") else { return s }
        return ENTITY.replace(s) { m in
            let e = m.g(1)
            if e.hasPrefix("#x") { return Int(e.dropFirst(2), radix: 16).flatMap(Unicode.Scalar.init).map { String(Character($0)) } ?? "" }
            if e.hasPrefix("#") { return Int(e.dropFirst()).flatMap(Unicode.Scalar.init).map { String(Character($0)) } ?? "" }
            switch e { case "amp": return "&"; case "lt": return "<"; case "gt": return ">"; case "quot": return "\""; case "apos": return "'"; default: return " " }
        }
    }

    private static let HSPACE = Rx("[ \\t]+"), NL_SPACES = Rx(" *\\n *")
    static func clean(_ s: String) -> String {
        NL_SPACES.replace(HSPACE.replace(s.replacingOccurrences(of: "\u{00A0}", with: " "), " "), "\n").kTrim
    }

    // MARK: table helper

    private static let NUMERIC = Rx("[-+₹$€£]?[\\d,]+(?:\\.\\d+)?%?")
    private static func looksNumeric(_ s: String) -> Bool { !s.isBlank && NUMERIC.matches(s.kTrim) }

    /** Rows of one sheet or table → CELL blocks (header from the first row with text), plus a heading. */
    static func tableBlocks(_ title: String, _ rows: [[String]], _ tableNo: Int, _ page: Int?, _ out: inout [Block]) {
        let nonEmpty = rows.filter { r in r.contains { !$0.isBlank } }
        guard let first = nonEmpty.first else { return }
        out.append(Block(0, .HEADING, title, SourceLocator(page: page, heading: title), section: title))
        let header: [String]? = (first.filter { !$0.isBlank }.count >= 2 && !first.contains { looksNumeric($0) }) ? first : nil
        for (ri, r) in nonEmpty.enumerated() {
            for (ci, v) in r.enumerated() where !v.isBlank {
                var h: String? = nil
                if ri > 0, let hdr = header, ci < hdr.count, !hdr[ci].isBlank { h = hdr[ci] }
                out.append(Block(0, .CELL, v, SourceLocator(page: page, heading: title, table: tableNo, row: ri, column: ci),
                                 section: title, header: h, role: (ri == 0 && header != nil) ? "HEADER" : nil))
            }
        }
    }

    // MARK: XLSX

    static func xlsx(_ parts: [String: String]) -> [Block] {
        var shared: [String] = []
        if let xml = parts["xl/sharedStrings.xml"] {
            var sb = ""; var inSi = false, inT = false, inRph = false
            for t in scan(xml) {
                if t.name == "si" && !t.closing { inSi = true; sb = ""; if t.selfClosing { shared.append(""); inSi = false } }
                else if t.name == "si" && t.closing { shared.append(clean(sb)); inSi = false }
                else if t.name == "rPh" { inRph = !t.closing && !t.selfClosing }
                else if t.name == "t" { inT = !t.closing && !t.selfClosing }
                else if let tx = t.text, inSi && inT && !inRph { sb += tx }
            }
        }
        let rels = relTargets(parts["xl/_rels/workbook.xml.rels"], "xl/")
        var sheets: [(String, String)] = []
        if let xml = parts["xl/workbook.xml"] {
            for t in scan(xml) where t.name == "sheet" && !t.closing {
                let n = attr(t.attrs, "name") ?? "Sheet"
                let part = attr(t.attrs, "r:id").flatMap { rels[$0] } ?? "xl/worksheets/sheet\(sheets.count + 1).xml"
                sheets.append((n, part))
            }
        }
        var out: [Block] = []
        for (si, sheet) in sheets.enumerated() {
            guard let xml = parts[sheet.1] else { continue }
            var rows: [Int: [Int: String]] = [:]
            var ref = "", type = ""; var inV = false, inIs = false; var v = ""
            for t in scan(xml) {
                if t.name == "c" && !t.closing {
                    ref = attr(t.attrs, "r") ?? ""; type = attr(t.attrs, "t") ?? ""; v = ""
                    if t.selfClosing { ref = "" }
                } else if (t.name == "v" || (t.name == "t" && inIs)) && !t.closing && !t.selfClosing { inV = true }
                else if (t.name == "v" || t.name == "t") && t.closing { inV = false }
                else if t.name == "is" { inIs = !t.closing && !t.selfClosing }
                else if let tx = t.text, inV { v += tx }
                else if t.name == "c" && t.closing && !ref.isEmpty {
                    guard let (col, row) = cellRef(ref), row <= MAX_SHEET_ROWS, col < MAX_COLS else { continue }
                    let value: String
                    switch type {
                    case "s": value = Int(v.kTrim).flatMap { $0 >= 0 && $0 < shared.count ? shared[$0] : nil } ?? ""
                    case "b": value = v.kTrim == "1" ? "TRUE" : "FALSE"
                    default: value = v
                    }
                    if !value.isBlank { rows[row, default: [:]][col] = clean(value) }
                }
            }
            let width = rows.values.map { ($0.keys.max() ?? 0) + 1 }.max() ?? 0
            let grid = rows.keys.sorted().map { k in (0 ..< width).map { rows[k]![$0] ?? "" } }
            tableBlocks(sheet.0, grid, si, si + 1, &out)
        }
        return out
    }

    private static let CELL_REF = Rx("^([A-Z]{1,3})(\\d+)$")
    /** "C12" → (2, 12). */
    static func cellRef(_ r: String) -> (Int, Int)? {
        guard let m = CELL_REF.find(r), let row = Int(m.g(2)) else { return nil }
        let col = m.g(1).unicodeScalars.reduce(0) { $0 * 26 + Int($1.value) - 64 } - 1
        return (col, row)
    }

    static func relTargets(_ xml: String?, _ base: String) -> [String: String] {
        guard let xml else { return [:] }
        var out: [String: String] = [:]
        for t in scan(xml) where t.name == "Relationship" && !t.closing {
            guard let id = attr(t.attrs, "Id"), let target = attr(t.attrs, "Target") else { continue }
            out[id] = target.hasPrefix("/") ? String(target.dropFirst()) : base + (target.hasPrefix("./") ? String(target.dropFirst(2)) : target)
        }
        return out
    }

    // MARK: PPTX

    private static let SLIDE_PART = Rx("^ppt/slides/slide\\d+\\.xml$"), DIGITS = Rx("\\d+")

    static func pptx(_ parts: [String: String]) -> [Block] {
        var slideOrder: [String] = []
        let rels = relTargets(parts["ppt/_rels/presentation.xml.rels"], "ppt/")
        if let xml = parts["ppt/presentation.xml"] {
            for t in scan(xml) where t.name == "p:sldId" && !t.closing {
                if let p = attr(t.attrs, "r:id").flatMap({ rels[$0] }) { slideOrder.append(p) }
            }
        }
        if slideOrder.isEmpty {
            slideOrder = parts.keys.filter { SLIDE_PART.matches($0) }.sorted { (Int(DIGITS.findAll($0).last!.value) ?? 0) < (Int(DIGITS.findAll($1).last!.value) ?? 0) }
        }
        var out: [Block] = []
        for (i, part) in slideOrder.enumerated() {
            guard let xml = parts[part] else { continue }
            let page = i + 1
            var inShape = false, isTitle = false, inPara = false, inT = false
            var para = ""; var shapeParas: [String] = []
            var heading: String? = nil
            var slideBlocks: [Block] = []
            var inTable = false; var tableRows: [[String]] = []; var cell = ""
            var tables = 0
            func flushShape() {
                let texts = shapeParas.filter { !$0.isBlank }
                shapeParas.removeAll()
                if texts.isEmpty { return }
                if isTitle && heading == nil { heading = texts.joined(separator: " ") }
                else {
                    for t in texts {
                        let kind: BlockKind = (t.len <= 80 && heading == nil && slideBlocks.isEmpty && !t.trimmingCharacters(in: .whitespaces).hasSuffix(".")) ? .HEADING : .PARAGRAPH
                        slideBlocks.append(Block(0, kind, t, SourceLocator(page: page)))
                    }
                }
            }
            for t in scan(xml) {
                if t.name == "p:sp" && !t.closing { inShape = true; isTitle = false }
                else if t.name == "p:sp" && t.closing { flushShape(); inShape = false }
                else if t.name == "p:ph" && !t.closing { let ty = attr(t.attrs, "type"); if ty == "title" || ty == "ctrTitle" { isTitle = true } }
                else if t.name == "a:tbl" && !t.closing { inTable = true; tableRows = [] }
                else if t.name == "a:tbl" && t.closing {
                    inTable = false
                    let title = (heading ?? "Slide \(page)") + (tables > 0 ? " (table \(tables + 1))" : "")
                    tableBlocks(title, tableRows, page * 100 + tables, page, &slideBlocks); tables += 1
                }
                else if t.name == "a:tr" && !t.closing && inTable { tableRows.append([]) }
                else if t.name == "a:tc" && !t.closing && inTable { cell = ""; if t.selfClosing, !tableRows.isEmpty { tableRows[tableRows.count - 1].append("") } }
                else if t.name == "a:tc" && t.closing && inTable { if !tableRows.isEmpty { tableRows[tableRows.count - 1].append(clean(cell)) } }
                else if t.name == "a:p" && !t.closing { inPara = !t.selfClosing; para = "" }
                else if t.name == "a:p" && t.closing {
                    inPara = false
                    if inTable { cell += (cell.isEmpty ? "" : "\n") + para } else if inShape { shapeParas.append(clean(para)) }
                }
                else if t.name == "a:br" { para += "\n" }
                else if t.name == "a:t" { inT = !t.closing && !t.selfClosing }
                else if let tx = t.text, inT && inPara { para += tx }
            }
            let title = heading ?? slideBlocks.first { $0.kind == .HEADING }?.text
            if let h = heading { out.append(Block(0, .HEADING, h, SourceLocator(page: page, heading: h), section: "Slide \(page)", level: 1)) }
            for b in slideBlocks {
                var c = b
                if c.locator.heading == nil { c.locator.heading = title }
                c.section = "Slide \(page)"
                out.append(c)
            }
        }
        return out
    }

    // MARK: OpenDocument

    static func odfText(_ parts: [String: String]) -> [Block] {
        guard let xml = parts["content.xml"] else { return [] }
        var out: [Block] = []
        var heading: String? = nil; var para = 0
        odfWalk(xml, onHeading: { t, level in heading = t; out.append(Block(0, .HEADING, t, SourceLocator(heading: t), level: level)) },
                onPara: { t in out.append(Block(0, .PARAGRAPH, t, SourceLocator(heading: heading, paragraph: para))); para += 1 },
                onTable: { name, rows, no in tableBlocks(name, rows, no, nil, &out) })
        return out
    }

    static func odfSheets(_ parts: [String: String]) -> [Block] {
        guard let xml = parts["content.xml"] else { return [] }
        var out: [Block] = []
        odfWalk(xml, onHeading: { _, _ in }, onPara: { _ in }, onTable: { name, rows, no in tableBlocks(name, rows, no, no + 1, &out) })
        return out
    }

    private static let DRAW_PAGE = Rx("(?s)<draw:page\\b(.*?)</draw:page>")

    static func odfSlides(_ parts: [String: String]) -> [Block] {
        guard let xml = parts["content.xml"] else { return [] }
        var out: [Block] = []
        for (i, m) in DRAW_PAGE.findAll(xml).enumerated() {
            let page = i + 1
            var texts: [String] = []
            odfWalk(m.value, onHeading: { t, _ in texts.append(t) }, onPara: { texts.append($0) },
                    onTable: { name, rows, no in tableBlocks(name, rows, page * 100 + no, page, &out) })
            let title = texts.first.flatMap { $0.len <= 80 ? $0 : nil }
            for (j, t) in texts.enumerated() {
                out.append(Block(0, j == 0 && title != nil ? .HEADING : .PARAGRAPH, t, SourceLocator(page: page, heading: title), section: "Slide \(page)"))
            }
        }
        return out
    }

    /** Walks ODF content: headings, paragraphs and tables (with repeated rows/columns capped). */
    static func odfWalk(_ xml: String, onHeading: (String, Int) -> Void, onPara: (String) -> Void, onTable: (String, [[String]], Int) -> Void) {
        var sb = ""
        var depth = 0
        var isHeading = false, headingLevel = 1
        var tableDepth = 0, tableName = "", tables = 0
        var rows: [[String]] = []; var rowRepeat = 1, cellRepeat = 1
        var cell = ""; var inCell = false
        func addToLastRow(_ v: String) { if !rows.isEmpty && rows[rows.count - 1].count < MAX_COLS { rows[rows.count - 1].append(v) } }
        for t in scan(xml) {
            let isCell = t.name == "table:table-cell" || t.name == "table:covered-table-cell"
            let isPara = t.name == "text:p" || t.name == "text:h"
            if t.name == "table:table" && !t.closing && !t.selfClosing {
                tableDepth += 1
                if tableDepth == 1 { tableName = attr(t.attrs, "table:name") ?? "Table \(tables + 1)"; rows = [] }
            } else if t.name == "table:table" && t.closing {
                if tableDepth == 1 {
                    while let last = rows.last, last.allSatisfy({ $0.isBlank }) { rows.removeLast() }
                    onTable(tableName, rows.map { r in var r = r; while let l = r.last, l.isBlank { r.removeLast() }; return r }, tables)
                    tables += 1
                }
                tableDepth -= 1
            } else if tableDepth == 1 && t.name == "table:table-row" && !t.closing {
                rowRepeat = min(max(Int(attr(t.attrs, "table:number-rows-repeated") ?? "") ?? 1, 1), 50)
                rows.append([])
                if t.selfClosing { for _ in 0 ..< rowRepeat - 1 { rows.append([]) } }
            } else if tableDepth == 1 && t.name == "table:table-row" && t.closing {
                if let r = rows.last, r.contains(where: { !$0.isBlank }) { for _ in 0 ..< rowRepeat - 1 { rows.append(r) } }
                if rows.count > MAX_SHEET_ROWS { rows.removeLast(rows.count - MAX_SHEET_ROWS) }
            } else if tableDepth == 1 && isCell && !t.closing {
                cellRepeat = min(max(Int(attr(t.attrs, "table:number-columns-repeated") ?? "") ?? 1, 1), MAX_COLS)
                cell = ""; inCell = !t.selfClosing
                if t.selfClosing { for _ in 0 ..< cellRepeat { addToLastRow("") } }
            } else if tableDepth == 1 && isCell && t.closing {
                inCell = false
                let v = clean(cell)
                for _ in 0 ..< cellRepeat { addToLastRow(v) }
            } else if isPara && !t.closing {
                if t.selfClosing { continue }
                if depth == 0 {
                    sb = ""; isHeading = t.name == "text:h"
                    headingLevel = min(max(Int(attr(t.attrs, "text:outline-level") ?? "") ?? 1, 1), 9)
                }
                depth += 1
            } else if isPara && t.closing {
                depth -= 1
                if depth == 0 {
                    let text = clean(sb)
                    if inCell { cell += (cell.isEmpty ? "" : "\n") + text }
                    else if tableDepth == 0 && !text.isBlank { if isHeading { onHeading(text, headingLevel) } else { onPara(text) } }
                }
            } else if t.name == "text:s" {
                if depth > 0 { sb += String(repeating: " ", count: min(max(Int(attr(t.attrs, "text:c") ?? "") ?? 1, 1), 8)) }
            } else if t.name == "text:tab" {
                if depth > 0 { sb += " " }
            } else if t.name == "text:line-break" {
                if depth > 0 { sb += "\n" }
            } else if let tx = t.text, depth > 0 {
                sb += tx
            }
        }
    }

    // MARK: EPUB

    static func epub(_ parts: [String: String]) -> [Block] {
        guard let container = parts["META-INF/container.xml"],
              let opfPath = scan(container).first(where: { $0.name == "rootfile" && !$0.closing }).flatMap({ attr($0.attrs, "full-path") }),
              let opf = parts[opfPath] else { return [] }
        let dir = opfPath.contains("/") ? String(opfPath[..<opfPath.lastIndex(of: "/")!]) + "/" : ""
        var manifest: [String: String] = [:]
        var spine: [String] = []
        for t in scan(opf) {
            if t.name.hasSuffix("item") && !t.closing, let id = attr(t.attrs, "id"), let href = attr(t.attrs, "href") {
                manifest[id] = dir + (href.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? href)
            }
            if t.name.hasSuffix("itemref") && !t.closing, let idref = attr(t.attrs, "idref") { spine.append(idref) }
        }
        var out: [Block] = []
        for (ci, id) in spine.enumerated() {
            guard let path = manifest[id], let html = parts[normalize(path)] else { continue }
            htmlBlocks(html, ci + 1, &out)
        }
        return out
    }

    static func normalize(_ path: String) -> String {
        var segs: [String] = []
        for s in path.split(separator: "/", omittingEmptySubsequences: false).map(String.init) {
            switch s { case "", ".": continue; case "..": if !segs.isEmpty { segs.removeLast() }; default: segs.append(s) }
        }
        return segs.joined(separator: "/").replacingOccurrences(of: "%20", with: " ")
    }

    private static let BLOCK_TAGS: Set<String> = ["p", "li", "h1", "h2", "h3", "h4", "h5", "h6", "td", "th", "dd", "dt", "blockquote", "div", "pre"]

    /** XHTML chapter → headings, paragraphs and list items; scripts, styles and navigation skipped. */
    static func htmlBlocks(_ html: String, _ chapter: Int, _ out: inout [Block]) {
        var sb = ""; var kind: BlockKind? = nil; var level: Int? = nil; var skip = 0; var heading: String? = nil; var para = 0
        func flush() {
            let t = clean(sb)
            if !t.isBlank, let k = kind {
                if k == .HEADING {
                    heading = t
                    out.append(Block(0, .HEADING, t, SourceLocator(page: chapter, heading: t), section: "Chapter \(chapter)", level: level))
                } else {
                    out.append(Block(0, .PARAGRAPH, t, SourceLocator(page: chapter, heading: heading, paragraph: para), section: "Chapter \(chapter)"))
                    para += 1
                }
            }
            sb = ""; kind = nil
        }
        for t in scan(html) {
            let lower = t.name.lowercased()
            let n = lower.contains(":") ? String(lower[lower.index(after: lower.firstIndex(of: ":")!)...]) : lower
            if ["script", "style", "nav", "head"].contains(n) && !t.selfClosing { if t.closing { skip -= 1 } else { skip += 1 } }
            else if skip > 0 { continue }
            else if BLOCK_TAGS.contains(n) && !t.closing {
                flush()
                let chars = Array(n)
                let h = chars.count == 2 && chars[0] == "h" && chars[1].isNumber
                kind = h ? .HEADING : .PARAGRAPH; level = h ? chars[1].wholeNumberValue : nil
            }
            else if BLOCK_TAGS.contains(n) && t.closing { flush() }
            else if n == "br" { sb += "\n" }
            else if let tx = t.text { if kind == nil { kind = .PARAGRAPH }; sb += tx }
        }
        flush()
    }
}
