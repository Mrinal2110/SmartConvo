import Foundation
import CZlib

/**
 * Minimal ZIP reader for Office and EPUB files (the Kotlin engine uses java.util.zip). Reads the central
 * directory, then stored or deflated entries, with a size cap per entry against archive bombs.
 */
struct ZipArchive {
    enum ZipError: Error { case damaged, tooLarge }

    struct Entry { let name: String; let method: UInt16; let compressedSize: Int; let size: Int; let localHeader: Int }

    let data: [UInt8]
    let entries: [Entry]

    init(_ bytes: [UInt8]) throws {
        data = bytes
        entries = try ZipArchive.readDirectory(bytes)
    }

    var names: [String] { entries.map(\.name) }

    func read(_ name: String, maxBytes: Int) throws -> [UInt8]? {
        guard let e = entries.first(where: { $0.name == name }) else { return nil }
        return try read(e, maxBytes: maxBytes)
    }

    func read(_ e: Entry, maxBytes: Int) throws -> [UInt8] {
        let h = e.localHeader
        guard h + 30 <= data.count, u32(data, h) == 0x04034b50 else { throw ZipError.damaged }
        let start = h + 30 + Int(u16(data, h + 26)) + Int(u16(data, h + 28))
        guard start + e.compressedSize <= data.count else { throw ZipError.damaged }
        if e.size > maxBytes { throw ZipError.tooLarge }
        let raw = Array(data[start ..< start + e.compressedSize])
        switch e.method {
        case 0: return raw
        case 8: return try ZipArchive.inflate(raw, expected: e.size, maxBytes: maxBytes)
        default: throw ZipError.damaged
        }
    }

    private static func readDirectory(_ d: [UInt8]) throws -> [Entry] {
        guard d.count >= 22 else { throw ZipError.damaged }
        var eocd = -1
        var i = d.count - 22
        let floor = Swift.max(0, d.count - 22 - 65_535)
        while i >= floor { if u32(d, i) == 0x06054b50 { eocd = i; break }; i -= 1 }
        guard eocd >= 0 else { throw ZipError.damaged }
        let count = Int(u16(d, eocd + 10))
        var p = Int(u32(d, eocd + 16))
        var out: [Entry] = []
        for _ in 0 ..< count {
            guard p + 46 <= d.count, u32(d, p) == 0x02014b50 else { throw ZipError.damaged }
            let method = u16(d, p + 10)
            let csize = Int(u32(d, p + 20)), size = Int(u32(d, p + 24))
            let nlen = Int(u16(d, p + 28)), xlen = Int(u16(d, p + 30)), clen = Int(u16(d, p + 32))
            let local = Int(u32(d, p + 42))
            guard p + 46 + nlen <= d.count else { throw ZipError.damaged }
            let name = String(decoding: d[(p + 46) ..< (p + 46 + nlen)], as: UTF8.self)
            out.append(Entry(name: name, method: method, compressedSize: csize, size: size, localHeader: local))
            p += 46 + nlen + xlen + clen
        }
        return out
    }

    private static func inflate(_ input: [UInt8], expected: Int, maxBytes: Int) throws -> [UInt8] {
        var stream = z_stream()
        guard inflateInit2_(&stream, -MAX_WBITS, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size)) == Z_OK else { throw ZipError.damaged }
        defer { inflateEnd(&stream) }
        var out = [UInt8]()
        out.reserveCapacity(Swift.min(expected, maxBytes))
        var src = input
        let chunk = 64 * 1024
        var buf = [UInt8](repeating: 0, count: chunk)
        var status: Int32 = Z_OK
        try src.withUnsafeMutableBufferPointer { inPtr in
            stream.next_in = inPtr.baseAddress
            stream.avail_in = uInt(inPtr.count)
            repeat {
                try buf.withUnsafeMutableBufferPointer { outPtr in
                    stream.next_out = outPtr.baseAddress
                    stream.avail_out = uInt(chunk)
                    status = CZlib.inflate(&stream, Z_NO_FLUSH)
                    guard status == Z_OK || status == Z_STREAM_END || status == Z_BUF_ERROR else { throw ZipError.damaged }
                    let produced = chunk - Int(stream.avail_out)
                    out.append(contentsOf: outPtr[0 ..< produced])
                    if out.count > maxBytes { throw ZipError.tooLarge }
                    if status == Z_BUF_ERROR && produced == 0 { status = Z_STREAM_END }
                }
            } while status != Z_STREAM_END
        }
        return out
    }
}

private func u16(_ d: [UInt8], _ i: Int) -> UInt16 { UInt16(d[i]) | UInt16(d[i + 1]) << 8 }
private func u32(_ d: [UInt8], _ i: Int) -> UInt32 { UInt32(d[i]) | UInt32(d[i + 1]) << 8 | UInt32(d[i + 2]) << 16 | UInt32(d[i + 3]) << 24 }
