import Foundation

/** Per-page text from a platform PDF library (PDFKit and Vision on iPhone). Port of extract/Importer.kt. */
public struct PdfText: Sendable {
    public var pages: [String]
    public var uncertainOrderPages: [Int]
    /** 1-based pages whose text came from OCR (scans), so answers can say so. */
    public var ocrPages: [Int]
    /** 1-based scanned pages the reader could not read. */
    public var unreadScanPages: [Int]
    /** 1-based OCR page to the reader's mean word confidence on it (0...1). */
    public var ocrConfidence: [Int: Float]

    public init(pages: [String], uncertainOrderPages: [Int] = [], ocrPages: [Int] = [], unreadScanPages: [Int] = [], ocrConfidence: [Int: Float] = [:]) {
        self.pages = pages; self.uncertainOrderPages = uncertainOrderPages; self.ocrPages = ocrPages
        self.unreadScanPages = unreadScanPages; self.ocrConfidence = ocrConfidence
    }
}

public protocol PdfTextSource {
    /** Throws ImportError for encrypted or damaged files. */
    func read(_ bytes: [UInt8]) throws -> PdfText
}

/** Identifies the format and extracts text locally. */
public enum Importer {
    public static let UNREAD_SCAN = "This looks like a scan I can't read yet. I read printed English; handwriting and other scripts aren't supported yet."

    public static func extract(_ fileName: String, _ bytes: [UInt8], pdf: PdfTextSource?) throws -> ExtractedDocument {
        if bytes.isEmpty { throw ImportError("The file is empty.") }
        if bytes.count > Limits.MAX_FILE_BYTES { throw ImportError("The file is larger than 50 MB and cannot be imported.") }
        switch try FormatDetector.detect(bytes, fileName) {
        case .TXT: return try TxtExtractor.extract(fileName, bytes)
        case .DOCX: return try DocxExtractor.extract(fileName, bytes)
        case .XLSX: return try OfficeReaders.extract(fileName, bytes, .XLSX)
        case .PPTX: return try OfficeReaders.extract(fileName, bytes, .PPTX)
        case .ODT: return try OfficeReaders.extract(fileName, bytes, .ODT)
        case .ODS: return try OfficeReaders.extract(fileName, bytes, .ODS)
        case .ODP: return try OfficeReaders.extract(fileName, bytes, .ODP)
        case .EPUB: return try OfficeReaders.extract(fileName, bytes, .EPUB)
        case .PDF:
            guard let source = pdf else { throw ImportError("PDF support is not available in this build.") }
            let text = try source.read(bytes)
            var doc: ExtractedDocument
            do { doc = try PdfPages.build(fileName, text.pages, text.uncertainOrderPages) }
            catch let e as ImportError { throw text.unreadScanPages.isEmpty ? e : ImportError(UNREAD_SCAN) }
            var notes: [String] = []
            if !text.ocrPages.isEmpty { notes.append("Read from a scan: page \(text.ocrPages.map(String.init).joined(separator: ", "))") }
            if !text.unreadScanPages.isEmpty {
                notes.append("Couldn't read the scan on page \(text.unreadScanPages.map(String.init).joined(separator: ", ")). It may be handwriting or a language other than English.")
            }
            if !text.ocrPages.isEmpty {
                let ocr = Set(text.ocrPages)
                doc.blocks = doc.blocks.map { b in
                    guard let p = b.locator.page, ocr.contains(p) else { return b }
                    var c = b; c.origin = .OCR; c.confidence = text.ocrConfidence[p]; return c
                }
            }
            doc.notes.warnings += notes
            return doc
        }
    }
}
