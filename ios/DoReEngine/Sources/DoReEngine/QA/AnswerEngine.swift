import Foundation

public struct ReaderSpan: Sendable { public let citation: Citation; public let confidence: Double; public let answer: Citation?
    public init(_ citation: Citation, _ confidence: Double, answer: Citation? = nil) { self.citation = citation; self.confidence = confidence; self.answer = answer }
}

/** The reader selects an answer span from candidate passages or abstains. MobileBERT and MiniLM plug in here. */
public protocol SpanReader {
    func read(_ queryTokens: [String], _ passages: [Passage], _ idx: LibraryIndex) -> ReaderSpan?
}

/** Port of LexicalSentenceReader (qa/AnswerEngine.kt): the sentence that covers most of the asked words. */
public struct LexicalSentenceReader: SpanReader {
    let minCoverage: Double, maxWords: Int
    public init(minCoverage: Double = 0.6, maxWords: Int = 40) { self.minCoverage = minCoverage; self.maxWords = maxWords }
    private static let NONSPACE = Rx("\\S+")

    private func window(_ text: String, _ r: ClosedRange<Int>, _ got: [String]) -> ClosedRange<Int> {
        let words = LexicalSentenceReader.NONSPACE.findAll(text.sub(r.lowerBound, r.upperBound + 1)).map { (r.lowerBound + $0.first) ... (r.lowerBound + $0.last) }
        if words.count <= maxWords { return r }
        let hit = max(0, words.firstIndex { w in Text.tokens(text.sub(w.lowerBound, w.upperBound + 1)).contains { t in got.contains { Synonyms.expand($0).contains(t) } } } ?? -1)
        let from = min(max(hit - maxWords / 3, 0), words.count - maxWords)
        return words[from].lowerBound ... words[from + maxWords - 1].upperBound
    }

    public func read(_ queryTokens: [String], _ passages: [Passage], _ idx: LibraryIndex) -> ReaderSpan? {
        var seen = Set<String>(); let req = queryTokens.filter { seen.insert($0).inserted }
        if req.isEmpty { return nil }
        let total = req.reduce(0.0) { $0 + max(idx.idf($1), 0.1) }
        var best: ReaderSpan? = nil
        var bestRank: (Int, Int, Int)? = nil
        for p in passages {
            let text = p.block.text
            let ranges = Text.sentences(text)
            let refs = Coref.referents(text, ranges)
            for (ri, r) in ranges.enumerated() {
                let sentence = text.sub(r.lowerBound, r.upperBound + 1)
                if Text.isSectionTitle(sentence) { continue }
                let toks = Set(Text.tokens(sentence)).union(refs[ri])
                let got = req.filter { t in Synonyms.expand(t).contains { toks.contains($0) } }
                if got.isEmpty { continue }
                let cov = got.reduce(0.0) { $0 + max(idx.idf($1), 0.1) } / total
                let rank = (0, p.block.kind == .HEADING ? 1 : 0, toks.count)
                let better = best == nil || cov > best!.confidence + 1e-9 || (cov > best!.confidence - 1e-9 && rank < bestRank!)
                if cov >= minCoverage && better {
                    let w = window(text, r, got)
                    best = ReaderSpan(Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, w.lowerBound, w.upperBound + 1, text), cov)
                    bestRank = rank
                }
            }
        }
        return best
    }
}

/**
 * The question answerer. Milestone 1 of the Swift port of qa/AnswerEngine.kt: the core path that every
 * answer falls through on Android (unsupported topics, exact identifier lookup, labelled fields with
 * conflicts, then the extractive prose reader, then an honest "couldn't find"). The specialised routes
 * (tables, timelines, calculations, structure, folders, follow-ups) are ported next, in the Kotlin order,
 * and checked against the same testdata question sets.
 */
public final class AnswerEngine: @unchecked Sendable {
    private let library: Library
    private let reader: SpanReader
    private let lock = NSLock()
    private var scope: Set<String>? = nil
    private var lastQuestion: String? = nil
    public private(set) var turns: [(String, AnswerRecord)] = []

    public init(library: Library, reader: SpanReader = LexicalSentenceReader()) { self.library = library; self.reader = reader }

    public func newConversation() { lock.lock(); turns.removeAll(); lastQuestion = nil; lock.unlock() }
    public func setScope(_ docIds: Set<String>?) { lock.lock(); scope = docIds; lock.unlock() }

    private func scopeIndex() -> LibraryIndex {
        let idx = library.index
        guard let s = scope else { return idx }
        return LibraryIndex(idx.docs.filter { s.contains($0.docId) })
    }

    public func ask(_ question: String) -> AnswerRecord {
        lock.lock(); defer { lock.unlock() }
        let q = question.kTrim
        if q.isEmpty { return Templates.empty() }
        if library.documents.isEmpty { return Templates.noDocuments() }
        let idx = scopeIndex()
        if idx.docs.isEmpty { return Templates.emptyScope() }
        let a = answer(q, idx)
        turns.append((q, a))
        if turns.count > 10 { turns.removeFirst(turns.count - 10) }
        return a
    }

    private func answer(_ q: String, _ idx: LibraryIndex) -> AnswerRecord {
        if AnswerEngine.UNSUPPORTED.containsMatch(in: q) { return Templates.unsupported() }
        let qTokens = Text.contentTokens(q)
        // Identifiers typed in the question go to exact lookup.
        if let raw = AnswerEngine.IDENT.findAll(q).map(\.value).first(where: { isLookupIdentifier($0, idx) }) { return exactLookup(raw, idx) }
        let pronoun = AnswerEngine.PRONOUN.find(q)?.value.lowercased()
        let labelOwnsIntent = bestFields(idx, qTokens).contains { f, _ in f.labelTokens.contains { AnswerEngine.INTENT_WORDS.contains($0) && qTokens.contains($0) } }
        let fieldTokens = labelOwnsIntent ? qTokens : qTokens.filter { !AnswerEngine.INTENT_WORDS.contains($0) }
        return fieldOrProse(q, idx, fieldTokens, pronoun)
    }

    private func bestFields(_ idx: LibraryIndex, _ req: [String]) -> [(Field, Double)] {
        if req.isEmpty { return [] }
        let asked = Set(req.flatMap { Synonyms.expand($0) })
        let scored: [(Field, Double)] = idx.fields.filter { realValue($0.value) }.compactMap { f in
            let lt = f.labelTokens
            if lt.isEmpty { return nil }
            let matched = lt.filter { asked.contains($0) }.count
            if matched == 0 { return nil }
            let unmatched = lt.filter { !asked.contains($0) && !AnswerEngine.GENERIC_LABEL_WORDS.contains($0) }.count
            let literal = lt.filter { req.contains($0) }.count
            let score = Double(matched) / Double(lt.count) + (asked.contains(lt.last!) ? 0.5 : 0.0) - 0.6 * Double(unmatched)
            return score >= 0.75 ? (f, score + 0.1 * Double(literal)) : nil
        }
        guard let best = scored.map(\.1).max() else { return [] }
        return scored.filter { $0.1 >= best - 1e-9 }
    }

    private func realValue(_ v: String) -> Bool {
        let t = LibraryIndex.PLACEHOLDER.replace(v, " ").kTrim.trimChars(":., ")
        if t.isEmpty || !t.any(Ch.isLetterOrDigit) { return false }
        return !AnswerEngine.BLANK_FORM_WORDS.matches(t.lowercased())
    }

    private func fieldOrProse(_ q: String, _ idx: LibraryIndex, _ fieldTokens: [String], _ pronoun: String?) -> AnswerRecord {
        let matches = bestFields(idx, fieldTokens)
        if !matches.isEmpty {
            var seen = Set<String>()
            let distinct = matches.filter { seen.insert($0.0.value).inserted }
            if distinct.count > 1 { return Templates.conflicting(distinct.map(\.0)) }
            let f = distinct[0].0
            lastQuestion = q
            return Templates.fact(nil, pronoun, f)
        }
        lastQuestion = q
        let asked = fieldTokens.isEmpty ? Text.contentTokens(q).filter { !AnswerEngine.INTENT_WORDS.contains($0) } : fieldTokens
        var seen = Set<String>()
        let queryTokens = (asked.flatMap { Synonyms.expand($0) } + asked).filter { seen.insert($0).inserted }
        let passages = idx.search(queryTokens, limit: 12).map(\.0)
        if !asked.isEmpty, let span = reader.read(asked, passages, idx) {
            if AnswerEngine.PRICE_ASKED.containsMatch(in: q) && !AnswerEngine.CURRENCY.containsMatch(in: (span.answer ?? span.citation).spanText) {
                return Templates.missing(nil, Synonyms.canonicalFor(fieldTokens), idx.docs)
            }
            return Templates.prose(span)
        }
        return Templates.missing(nil, Synonyms.canonicalFor(fieldTokens), idx.docs)
    }

    private func isLookupIdentifier(_ token: String, _ idx: LibraryIndex) -> Bool {
        if !token.any(Ch.isDigit) || token.len < 3 { return false }
        if !(token.any(Ch.isLetter) || token.contains(where: { "-–/_".contains($0) })) { return false }
        if Dates.find(token) != nil { return false }
        return !idx.subjects.contains { $0.name.contains(token) }
    }

    private func exactLookup(_ raw: String, _ idx: LibraryIndex) -> AnswerRecord {
        let exact = idx.exactOccurrences(raw)
        if exact.isEmpty {
            var seen = Set<String>()
            let candidates = (idx.nearOccurrences(raw) + confusableVariants(raw).flatMap { idx.exactOccurrences($0) }).filter { seen.insert($0.spanText).inserted }
            return candidates.isEmpty ? Templates.missingIdentifier(raw) : Templates.confirmIdentifier(raw, candidates)
        }
        if let asField = idx.fields.first(where: { $0.value == raw }) {
            return Templates.identifierOwner(raw, asField, idx.subject(asField.subjectKey)?.name)
        }
        var cit = exact[0]
        let sentence = Text.sentences(cit.blockText).first { $0.contains(cit.start) } ?? (0 ... max(cit.blockText.len - 1, 0))
        cit.start = sentence.lowerBound; cit.end = sentence.upperBound + 1
        return Templates.prose(ReaderSpan(cit, 1.0))
    }

    private func confusableVariants(_ raw: String) -> [String] {
        let swaps: [Character: Character] = ["O": "0", "0": "O", "I": "1", "1": "I", "l": "1", "S": "5", "5": "S", "B": "8", "8": "B"]
        let chars = Array(raw)
        return chars.indices.compactMap { i in swaps[chars[i]].map { var c = chars; c[i] = $0; return String(c) } }
    }

    static let IDENT = Rx("(?<![\\p{L}\\p{N}])[\\p{L}\\p{N}]+(?:[-–/_.][\\p{L}\\p{N}]+)+(?![\\p{L}\\p{N}])|(?<![\\p{L}\\p{N}])(?=[\\p{L}]*\\p{N})(?=\\p{N}*\\p{L})[\\p{L}\\p{N}]{3,}(?![\\p{L}\\p{N}])")
    static let UNSUPPORTED = Rx(
        "\\b(forecast|predict(ion)?s?|projection|project(ed)? (sales|revenue|profit)|should i (buy|sell|invest)|invest(ment)? advice|stock price|share price|" +
            "next (month|year|quarter)'?s? (sales|revenue|profit|income)|weather|latest news|tell me a joke|write (me )?(a|an) (poem|story|essay))\\b",
        ignoreCase: true)
    static let PRONOUN = Rx("\\b(he|she|his|her|him|hers|it|its|they|their|them|this|that)\\b", ignoreCase: true)
    static let BLANK_FORM_WORDS = Rx("(?:date(?: signed)?|signature|sign(?:ed)?(?: here)?|name|initials|n/?a|none|nil|tbd|-+|_+|x|q|e-?doc(?: signer)?(?: - [sd])?)")
    static let INTENT_WORDS: Set<String> = ["big", "large", "old", "age", "average", "month", "week", "day", "year", "quarter", "monthly", "weekly", "daily", "percent", "expire", "expiry", "until", "when", "long", "use", "other", "one", "mean", "meant", "actually", "work", "worked", "safe", "allowed", "ok", "okay", "within"]
    static let GENERIC_LABEL_WORDS: Set<String> = ["date", "no", "details", "detail", "name", "total", "amount", "period", "info", "current", "official", "full", "registered", "primary", "annual", "yearly"]
    static let PRICE_ASKED = Rx("^(?:and |so )?how much (?:is|are|does|do|will)\\b|\\b(price|cost|costs|fee|fees|charge|rent)\\b", ignoreCase: true)
    static let CURRENCY = Rx("₹|\\$|€|£|\\bRs\\.?|\\bINR\\b")
}

/**
 * Questions answered one at a time, in the order asked. Port of qa/AskQueue.kt: a cleared chat skips its
 * waiting question, and a source change mid-answer gives "ask again" instead of an answer from a gone file.
 */
public final class AskQueue: @unchecked Sendable {
    public static let SOURCES_CHANGED = "Your sources changed. Please ask again."
    public let engine: AnswerEngine
    private let order = NSLock()
    public init(_ engine: AnswerEngine) { self.engine = engine }

    public func ask(_ question: String, scopeDocIds: Set<String>?, stillWanted: () -> Bool = { true }, sourcesVersion: () -> Int64? = { nil }) -> AnswerRecord? {
        order.lock(); defer { order.unlock() }
        if !stillWanted() { return nil }
        let before = sourcesVersion()
        engine.setScope(scopeDocIds)
        let answer = engine.ask(question)
        if sourcesVersion() != before {
            engine.newConversation()
            return AnswerRecord(.MISSING, AskQueue.SOURCES_CHANGED, AskQueue.SOURCES_CHANGED)
        }
        return answer
    }
}
