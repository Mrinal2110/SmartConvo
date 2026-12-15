import DoReEngine
import PDFKit
import UIKit
import Vision

/**
 * PDF text on iPhone: PDFKit gives each page's text; a page with almost no text (a scan or photo) is drawn
 * and read by Apple Vision's on-device text recogniser. Nothing leaves the phone. The iPhone counterpart of
 * PdfBoxTextSource + PageOcr on Android. Glyph positions for the layout reader come with the layout port.
 */
struct PdfKitTextSource: PdfTextSource {
    var maxOcrPages = 30
    var onPage: (Int, Int) -> Void = { _, _ in }

    func read(_ bytes: [UInt8]) throws -> PdfText {
        guard let doc = PDFDocument(data: Data(bytes)) else { throw ImportError("This PDF is damaged and cannot be opened.") }
        if doc.isEncrypted && doc.isLocked { throw ImportError("This PDF is password-protected. Remove the password and import it again.") }
        var pages: [String] = []
        var ocrPages: [Int] = [], unread: [Int] = []
        var confidence: [Int: Float] = [:]
        var ocrDone = 0
        let scanned = (0 ..< doc.pageCount).filter { i in (doc.page(at: i)?.string ?? "").filter { $0.isLetter || $0.isNumber }.count < PdfPages.MIN_PAGE_CHARS }
        for i in 0 ..< doc.pageCount {
            guard let page = doc.page(at: i) else { pages.append(""); continue }
            let text = page.string ?? ""
            if text.filter({ $0.isLetter || $0.isNumber }).count >= PdfPages.MIN_PAGE_CHARS || ocrDone >= maxOcrPages {
                pages.append(text); continue
            }
            onPage(ocrDone, min(scanned.count, maxOcrPages))
            ocrDone += 1
            if let read = PageOcr.read(page), read.text.filter({ $0.isLetter || $0.isNumber }).count >= PdfPages.MIN_PAGE_CHARS {
                pages.append(read.text); ocrPages.append(i + 1); confidence[i + 1] = read.confidence
            } else {
                pages.append(text); unread.append(i + 1)
            }
        }
        return PdfText(pages: pages, ocrPages: ocrPages, unreadScanPages: unread, ocrConfidence: confidence)
    }
}

enum PageOcr {
    /** Longest side of the page image: enough for 9 pt print, small enough for older iPhones. */
    static let maxSide: CGFloat = 2200

    static func read(_ page: PDFPage) -> (text: String, confidence: Float)? {
        let box = page.bounds(for: .mediaBox)
        let scale = maxSide / max(box.width, box.height, 1)
        let image = page.thumbnail(of: CGSize(width: box.width * scale, height: box.height * scale), for: .mediaBox)
        guard let cg = image.cgImage else { return nil }
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        request.recognitionLanguages = ["en-US"]
        do { try VNImageRequestHandler(cgImage: cg, options: [:]).perform([request]) } catch { return nil }
        let observations = (request.results ?? []).sorted { a, b in
            // Top to bottom, then left to right (Vision's origin is bottom-left).
            abs(a.boundingBox.midY - b.boundingBox.midY) > 0.01 ? a.boundingBox.midY > b.boundingBox.midY : a.boundingBox.minX < b.boundingBox.minX
        }
        let best = observations.compactMap { $0.topCandidates(1).first }
        guard !best.isEmpty else { return nil }
        let text = best.map(\.string).joined(separator: "\n")
        let conf = best.map(\.confidence).reduce(0, +) / Float(best.count)
        return (text, conf)
    }
}
