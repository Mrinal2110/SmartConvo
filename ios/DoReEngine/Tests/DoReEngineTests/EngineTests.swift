import XCTest
@testable import DoReEngine

/** A stored (uncompressed) ZIP holding the given parts, enough for the DOCX reader. */
func storedZip(_ parts: [(String, String)]) -> [UInt8] {
    var out = [UInt8](), central = [UInt8]()
    func le16(_ v: Int) -> [UInt8] { [UInt8(v & 0xFF), UInt8((v >> 8) & 0xFF)] }
    func le32(_ v: Int) -> [UInt8] { [UInt8(v & 0xFF), UInt8((v >> 8) & 0xFF), UInt8((v >> 16) & 0xFF), UInt8((v >> 24) & 0xFF)] }
    for (name, text) in parts {
        let n = Array(name.utf8), d = Array(text.utf8), offset = out.count
        out += le32(0x04034b50) + le16(10) + le16(0) + le16(0) + le16(0) + le16(0) + le32(0) + le32(d.count) + le32(d.count) + le16(n.count) + le16(0) + n + d
        central += le32(0x02014b50) + le16(20) + le16(10) + le16(0) + le16(0) + le16(0) + le16(0) + le32(0) + le32(d.count) + le32(d.count)
            + le16(n.count) + le16(0) + le16(0) + le16(0) + le16(0) + le32(0) + le32(offset) + n
    }
    let cdOffset = out.count
    out += central
    out += le32(0x06054b50) + le16(0) + le16(0) + le16(parts.count) + le16(parts.count) + le32(central.count) + le32(cdOffset) + le16(0)
    return out
}

/** Port of EngineTest.kt's docx() helper. */
func docx(_ paragraphs: [(String?, String)], tableRows: [[String]] = []) -> [UInt8] {
    var body = ""
    for (style, text) in paragraphs {
        body += "<w:p>"
        if let s = style { body += "<w:pPr><w:pStyle w:val=\"\(s)\"/></w:pPr>" }
        body += "<w:r><w:t xml:space=\"preserve\">\(text.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;"))</w:t></w:r></w:p>"
    }
    if !tableRows.isEmpty {
        body += "<w:tbl>"
        for r in tableRows { body += "<w:tr>" + r.map { "<w:tc><w:p><w:r><w:t>\($0)</w:t></w:r></w:p></w:tc>" }.joined() + "</w:tr>" }
        body += "</w:tbl>"
    }
    let xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>\(body)</w:body></w:document>"
    return storedZip([("[Content_Types].xml", "<Types/>"), ("word/document.xml", xml)])
}

let testdata = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../../../testdata").standardized

func lib(_ docs: [(String, [UInt8])]) throws -> Library {
    let l = Library(id: "personal", store: InMemoryStore())
    for (n, b) in docs {
        guard case .committed = l.add(try Importer.extract(n, b, pdf: nil)) else { XCTFail("not committed: \(n)"); continue }
    }
    return l
}

func bytes(_ s: String) -> [UInt8] { Array(s.utf8) }

final class EngineTests: XCTestCase {
    let staff = docx([
        ("Heading1", "Ravi Kumar"), (nil, "Employee ID: EMP-00281"), (nil, "Date of birth: 15 August 1995"), (nil, "Annual leave: 24 days"),
        ("Heading1", "Priya Sharma"), (nil, "Employee ID: EMP-00305"), (nil, "Date of birth: 2 March 1990"), (nil, "Address: 14 Lake Road, Pune"),
    ])

    func testDocxBlocksAndHeadings() throws {
        let d = try Importer.extract("Staff.docx", staff, pdf: nil)
        XCTAssertEqual(d.format, .DOCX)
        XCTAssertEqual(d.blocks.first?.kind, .HEADING)
        XCTAssertEqual(d.blocks.first?.level, 1)
        XCTAssertEqual(d.blocks[1].text, "Employee ID: EMP-00281")
        XCTAssertEqual(d.blocks[1].locator.heading, "Ravi Kumar")
    }

    func testRealDocxFromTestdata() throws {
        let data = try Data(contentsOf: testdata.appendingPathComponent("Invoice-INV-2026-0417.docx"))
        let d = try Importer.extract("Invoice-INV-2026-0417.docx", Array(data), pdf: nil)
        XCTAssertFalse(d.blocks.isEmpty)
        XCTAssertTrue(d.blocks.contains { $0.text.contains("INV-2026-0417") })
    }

    func testTxtLinesAndFields() throws {
        let data = try Data(contentsOf: testdata.appendingPathComponent("Leave-Policy.txt"))
        let d = try Importer.extract("Leave-Policy.txt", Array(data), pdf: nil)
        XCTAssertEqual(d.blocks[0].kind, .HEADING)
        XCTAssertEqual(d.blocks[0].text, "ACME LEAVE POLICY")
        XCTAssertTrue(d.blocks.contains { $0.text == "Annual leave: 24 days per year" && $0.locator.lineStart == $0.locator.lineEnd })
    }

    func testIdentifierSpellingPreservesEveryCharacter() throws {
        XCTAssertEqual(Spelling.spell("AB-00924"), "A, B, hyphen, zero, zero, nine, two, four")
        XCTAssertTrue(Spelling.isIdentifier("AB-00924"))
        let e = AnswerEngine(library: try lib([("Pump.txt", bytes("Serial number: AB-00924\nModel: P-200\n"))]))
        let a = e.ask("What is the serial number?")
        XCTAssertEqual(a.rawValue, "AB-00924")
        XCTAssertEqual(a.citations.first?.spanText, "AB-00924")
        XCTAssertEqual(e.ask("Whose is AB–00924?").outcome, .CLARIFICATION)
        XCTAssertEqual(e.ask("Whose is AB-0092A?").outcome, .MISSING)
    }

    func testExactIdentifierLookup() throws {
        let e = AnswerEngine(library: try lib([("Staff.docx", staff)]))
        XCTAssertEqual(e.ask("Whose ID is EMP-00281?").display, "EMP-00281 is the employee ID of Ravi Kumar.")
        let near = e.ask("Who has emp-00281?")
        XCTAssertEqual(near.outcome, .CLARIFICATION)
        XCTAssertEqual(near.options, ["EMP-00281"])
        XCTAssertEqual(e.ask("Find EMP-99999").outcome, .MISSING)
    }

    func testConflictingDocumentsShowBothCitations() throws {
        let e = AnswerEngine(library: try lib([("Manual.txt", bytes("Warranty: 24 months\n")), ("Card.txt", bytes("Warranty: 36 months\n"))]))
        let a = e.ask("How long is the warranty?")
        XCTAssertEqual(a.outcome, .CONFLICTING)
        XCTAssertEqual(a.citations.count, 2)
    }

    func testUnsupportedAndMissing() throws {
        let e = AnswerEngine(library: try lib([("Staff.docx", staff)]))
        XCTAssertEqual(e.ask("Forecast next month's sales").outcome, .UNSUPPORTED)
        XCTAssertEqual(e.ask("What is the refund policy?").outcome, .MISSING)
    }

    func testProseAnswerFromExtractiveReader() throws {
        let policy = "Leave Policy\n\nEmployees must apply for leave at least 7 days in advance through the HR portal. Sick leave does not need advance notice.\n"
        let e = AnswerEngine(library: try lib([("Policy.txt", bytes(policy))]))
        let a = e.ask("How far in advance must employees apply for leave?")
        XCTAssertEqual(a.outcome, .ANSWERED)
        XCTAssertTrue(a.citations.first!.spanText.hasPrefix("Employees must apply"), a.display)
    }

    func testPastedShopNotice() throws {
        let notice = "SHOP NOTICE\nOpening hours: 9 AM to 8 PM\nWeekly holiday: Tuesday\nRefund window: 7 days from the bill date\n"
        let e = AnswerEngine(library: try lib([("Shop-Notice.txt", bytes(notice))]))
        XCTAssertEqual(e.ask("What is the weekly holiday?").rawValue, "Tuesday")
        XCTAssertEqual(e.ask("What is the refund window?").display, "The refund window is 7 days from the bill date.")
        XCTAssertEqual(e.ask("What are the opening hours?").rawValue, "9 AM to 8 PM")
    }

    func testCleaningFilterProse() throws {
        let m2 = "PUMP P-200 MANUAL\n\nSerial number: AB-00924\n\nMAINTENANCE\nClean the inlet filter every 3 months. Replace the seal kit once a year.\n"
        let e = AnswerEngine(library: try lib([("Pump-Manual.txt", bytes(m2))]))
        XCTAssertTrue(e.ask("How often should I clean the inlet filter?").display.contains("every 3 months"))
    }

    func testPipeTablesAreCells() throws {
        let d = try TxtExtractor.extract("t.txt", bytes("Prices\n| Item | Qty |\n|---|---|\n| Tea | 2 |\n"))
        let cells = d.blocks.filter { $0.kind == .CELL }
        XCTAssertEqual(cells.map(\.text), ["Item", "Qty", "Tea", "2"])
        XCTAssertEqual(cells[0].role, "HEADER")
        XCTAssertEqual(cells[2].locator.row, 1)
    }

    func testTimelineRanges() throws {
        let d = try TxtExtractor.extract("cv.txt", bytes("Senior Analyst | Google [Aug 2019 – Mar 2023]\nIntern, Acme 03/2018 to 06/2018\n"))
        let rev = DocumentRevision(docId: "d", revision: 1, name: "cv.txt", format: .TXT, blocks: d.blocks, notes: d.notes, textBytes: 0, importedAtMillis: 0)
        let t = Timeline.extract([rev])
        XCTAssertEqual(t.map(\.rangeText), ["Aug 2019 – Mar 2023", "Mar 2018 – Jun 2018"])
        XCTAssertEqual(t.first?.title, "Senior Analyst | Google")
    }

    func testCitationOffsetsAreUtf16LikeKotlin() throws {
        // "₹" and "😀" sit before the value: offsets must count UTF-16 units, as the Kotlin engine does.
        let e = AnswerEngine(library: try lib([("Fees.txt", bytes("😀 Price note\nFee: ₹500 per month\n"))]))
        let a = e.ask("What is the fee?")
        XCTAssertEqual(a.rawValue, "₹500 per month")
        XCTAssertEqual(a.citations.first?.start, 5)
    }

    func testQuotaRejectsTheTwentyFirstDocument() throws {
        let l = Library(id: "p", store: InMemoryStore())
        for i in 0 ..< Quota.MAX_DOCUMENTS { _ = l.add(try TxtExtractor.extract("d\(i).txt", bytes("Note \(i): hello"))) }
        guard case .rejected = l.add(try TxtExtractor.extract("x.txt", bytes("Note: x"))) else { return XCTFail("should be rejected") }
    }

    func testAskQueueSourcesChanged() throws {
        let l = try lib([("Shop.txt", bytes("Weekly holiday: Tuesday\n"))])
        let q = AskQueue(AnswerEngine(library: l))
        var v: Int64 = 1
        let a = q.ask("What is the weekly holiday?", scopeDocIds: nil, sourcesVersion: { defer { v += 1 }; return v })
        XCTAssertEqual(a?.display, AskQueue.SOURCES_CHANGED)
        XCTAssertNil(q.ask("x", scopeDocIds: nil, stillWanted: { false }))
    }
}

final class UsageTests: XCTestCase {
    final class Mem: UsageSettings { var shareUsage = false; var installId: String? = nil }

    func testEventNamesMatchTheSharedContract() throws {
        let data = try Data(contentsOf: testdata.appendingPathComponent("../design/analytics.json").standardized)
        let json = try JSONSerialization.jsonObject(with: data) as! [String: Any]
        let names = (json["events"] as! [[String: Any]]).map { $0["name"] as! String }
        XCTAssertEqual(names, UsageEvent.allCases.map(\.rawValue))
    }

    func testNothingIsQueuedUntilOptIn() {
        let s = Mem()
        let q = UsageQueue(settings: s, appVersion: "0.1.0")
        q.log(.import_success)
        XCTAssertEqual(q.queuedCount, 0)
        XCTAssertNil(q.nextBatch())
        q.setSharing(true)
        q.log(.question_answered)
        let b = q.nextBatch()!
        XCTAssertEqual(b.platform, "ios")
        XCTAssertEqual(b.events.map(\.name), ["beta_opt_in", "question_answered"])
    }

    func testOptOutDropsQueueAndInstallId() {
        let s = Mem()
        let q = UsageQueue(settings: s, appVersion: "0.1.0")
        q.setSharing(true)
        let first = s.installId
        q.log(.source_open)
        q.setSharing(false)
        XCTAssertEqual(q.queuedCount, 0)
        XCTAssertNil(s.installId)
        q.setSharing(true)
        XCTAssertNotEqual(s.installId, first)
    }

    func testQueueKeepsAtMost200AndBatchesOf50() {
        let s = Mem()
        let q = UsageQueue(settings: s, appVersion: "0.1.0")
        q.setSharing(true)
        for _ in 0 ..< 250 { q.log(.reading_open) }
        XCTAssertEqual(q.queuedCount, 200)
        XCTAssertEqual(q.nextBatch()?.events.count, 50)
    }
}

final class NicknameTests: XCTestCase {
    private func doc(_ name: String) -> ExtractedDocument {
        ExtractedDocument(name, .TXT, [Block(0, .PARAGRAPH, "Rent is 1200 dollars.", SourceLocator(paragraph: 0))])
    }

    func testCleanAndRules() {
        XCTAssertEqual(Nicknames.clean("  @lease   2024 "), "lease 2024")
        XCTAssertEqual(Nicknames.clean("#tax"), "tax")
        let store = InMemoryNicknameStore()
        let n = Nicknames(libraryId: "t", store: store)
        XCTAssertNil(n.set("a", "@Lease"))
        XCTAssertEqual(n.of("a"), "Lease")
        XCTAssertNotNil(n.set("b", "lease"), "unique ignoring case")
        XCTAssertNotNil(n.set("b", String(repeating: "x", count: 33)))
        XCTAssertNotNil(n.set("b", "rent/2024"))
        XCTAssertNil(n.set("b", "rent_2024-v1.2"))
        XCTAssertEqual(Nicknames(libraryId: "t", store: store).of("a"), "Lease", "persists")
        XCTAssertNil(n.set("a", "  "))
        XCTAssertNil(n.of("a"))
        n.forget("b")
        XCTAssertTrue(n.all.isEmpty)
    }

    func testMentionToken() {
        XCTAssertEqual(Mentions.active("@lea"), Mentions.Token(sigil: "@", query: "lea", start: 0, end: 4))
        XCTAssertEqual(Mentions.active("what is #ta")?.sigil, "#")
        XCTAssertEqual(Mentions.active("what is @")?.query, "")
        XCTAssertNil(Mentions.active("mail bru@example"))
        XCTAssertNil(Mentions.active("I like C#"))
        XCTAssertNil(Mentions.active("no mention"))
        let t = Mentions.active("@lease when is rent due", cursor: 6)!
        XCTAssertEqual(Mentions.remove("@lease when is rent due", t), "when is rent due")
    }

    func testSuggestOrder() {
        let lib = Library(id: "m", store: InMemoryStore())
        guard case let .committed(a) = lib.add(doc("Insurance policy.txt")), case let .committed(b) = lib.add(doc("payslip.txt")),
              case let .committed(c) = lib.add(doc("my lease.txt")) else { return XCTFail() }
        let nicks = [b.docId: "salary", c.docId: "lease"]
        let cands = lib.documents.map { Mentions.file($0, nickname: nicks[$0.docId]) }
        XCTAssertEqual(Mentions.suggest("sal", cands).map(\.id), [b.docId])
        XCTAssertEqual(Mentions.suggest("pol", cands).map(\.id), [a.docId], "a word starts with")
        XCTAssertEqual(Mentions.suggest("lease", cands).first?.id, c.docId)
        XCTAssertEqual(Mentions.suggest("", cands).count, 3)
        XCTAssertEqual(Mentions.suggest("s", cands).map(\.id), [b.docId, a.docId, c.docId], "same as Kotlin: ties keep library order")
    }

    func testStacks() {
        let store = InMemoryFolderStore()
        var t: Int64 = 0
        let f = Folders(libraryId: "s", store: store, clock: { t += 1; return t })
        let tax = f.create("  Tax   2026 ", ["a", "b"])
        XCTAssertEqual(tax.name, "Tax 2026")
        XCTAssertEqual(f.create("", ["a"]).name, "New stack")
        XCTAssertEqual(f.suggestName(), "New stack 2")
        XCTAssertEqual(f.stacksOf("a").count, 2, "a file can be in several stacks")
        f.add(tax.id, ["b", "c"])
        XCTAssertEqual(f.find(tax.id)?.docIds, ["a", "b", "c"])
        f.sync(["a", "c"])
        XCTAssertEqual(f.find(tax.id)?.docIds, ["a", "c"])
        XCTAssertEqual(Folders(libraryId: "s", store: store).all.map(\.name), ["Tax 2026", "New stack"], "persists, oldest first")
        XCTAssertEqual(Mentions.suggest("tax", f.candidates()).first?.label, "Tax 2026")
        XCTAssertTrue(f.delete(tax.id))
        XCTAssertEqual(f.all.count, 1)
    }
}

final class OfficeTests: XCTestCase {
    func testXlsxCellsWithHeaders() throws {
        let zip = storedZip([
            ("xl/workbook.xml", #"<workbook><sheets><sheet name="Fees" sheetId="1" r:id="rId1"/></sheets></workbook>"#),
            ("xl/_rels/workbook.xml.rels", #"<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>"#),
            ("xl/sharedStrings.xml", #"<sst><si><t>Item</t></si><si><t>Amount</t></si><si><t>Tuition &amp; books</t></si></sst>"#),
            ("xl/worksheets/sheet1.xml", #"<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row><row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>1200</v></c></row></sheetData></worksheet>"#),
        ])
        let doc = try Importer.extract("fees.xlsx", zip, pdf: nil)
        XCTAssertEqual(doc.format, .XLSX)
        let amount = doc.blocks.first { $0.text == "1200" }
        XCTAssertEqual(amount?.header, "Amount")
        XCTAssertEqual(amount?.locator.row, 1)
        XCTAssertTrue(doc.blocks.contains { $0.text == "Tuition & books" && $0.kind == .CELL })
        XCTAssertEqual(doc.blocks.first?.kind, .HEADING)
        XCTAssertEqual(doc.blocks.map(\.ordinal), Array(0 ..< doc.blocks.count))
    }

    func testPptxTitleAndBody() throws {
        let slide = #"<p:sld><p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>Annual Day</a:t></a:r></a:p></p:txBody></p:sp><p:sp><p:txBody><a:p><a:r><a:t>The event starts at 5 pm in the main hall.</a:t></a:r></a:p></p:txBody></p:sp></p:sld>"#
        let doc = try Importer.extract("deck.pptx", storedZip([("ppt/presentation.xml", "<p:presentation/>"), ("ppt/slides/slide1.xml", slide)]), pdf: nil)
        XCTAssertEqual(doc.blocks.first?.text, "Annual Day")
        XCTAssertEqual(doc.blocks.first?.kind, .HEADING)
        let body = doc.blocks.first { $0.text.hasPrefix("The event") }
        XCTAssertEqual(body?.locator.page, 1)
        XCTAssertEqual(body?.locator.heading, "Annual Day")
    }

    func testOdtAndEpub() throws {
        let odt = storedZip([
            ("mimetype", "application/vnd.oasis.opendocument.text"),
            ("content.xml", #"<office:document-content><office:body><office:text><text:h text:outline-level="1">Rules</text:h><text:p>Gates close at<text:s/>9 pm.</text:p></office:text></office:body></office:document-content>"#),
        ])
        let d = try Importer.extract("rules.odt", odt, pdf: nil)
        XCTAssertEqual(d.blocks.map(\.text), ["Rules", "Gates close at 9 pm."])
        XCTAssertEqual(d.blocks[1].locator.heading, "Rules")

        let epub = storedZip([
            ("META-INF/container.xml", #"<container><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>"#),
            ("OEBPS/book.opf", #"<package><manifest><item id="c1" href="ch1.xhtml"/></manifest><spine><itemref idref="c1"/></spine></package>"#),
            ("OEBPS/ch1.xhtml", #"<html><head><style>p{}</style></head><body><h1>Chapter One</h1><p>It was a quiet town.</p><script>x()</script></body></html>"#),
        ])
        let e = try Importer.extract("book.epub", epub, pdf: nil)
        XCTAssertEqual(e.blocks.map(\.text), ["Chapter One", "It was a quiet town."])
        XCTAssertEqual(e.blocks[1].locator.page, 1)
    }
}
