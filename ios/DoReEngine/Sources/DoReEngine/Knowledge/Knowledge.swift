import Foundation

/**
 * The engine's word knowledge as versioned data files, shared byte for byte with the Kotlin engine
 * (engine/src/main/resources/knowledge). Port of knowledge/Knowledge.kt.
 */
public final class Knowledge: @unchecked Sendable {
    public struct SynonymGroup { public let name: String; public let words: [String] }
    public struct Concept { public let name: String; public let cues: [String]; public let terms: [String] }
    public struct AnswerType { public let name: String; public let asks: [String]; public let units: [String]; public let rejectUnits: [String] }
    public struct RecoverySettings { public let maxRetries: Int; public let nearbyBlocks: Int; public let minScore: Double; public let keywordWeight: Double; public let meaningWeight: Double }
    public struct UnitDef { public let name: String; public let dim: String; public let factor: String; public let aliases: [String]; public let show: String }

    public let packVersion: Int
    public let synonyms: [SynonymGroup]
    public let phrases: [(String, String)]
    public let concepts: [Concept]
    public let answerTypes: [AnswerType]
    public let recovery: RecoverySettings
    public let units: [UnitDef]

    init(packVersion: Int, synonyms: [SynonymGroup], phrases: [(String, String)], concepts: [Concept], answerTypes: [AnswerType], recovery: RecoverySettings, units: [UnitDef]) {
        self.packVersion = packVersion; self.synonyms = synonyms; self.phrases = phrases; self.concepts = concepts
        self.answerTypes = answerTypes; self.recovery = recovery; self.units = units
    }

    /** The packs bundled with the engine. */
    public static let bundled: Knowledge = load { name in
        guard let url = Bundle.module.url(forResource: name, withExtension: nil, subdirectory: "knowledge") else { return nil }
        return try? String(contentsOf: url, encoding: .utf8)
    }

    /** Reads a pack through [read] (file name to text, or nil when missing). Unknown keys are ignored. */
    public static func load(_ read: (String) -> String?) -> Knowledge {
        func obj(_ name: String) -> [String: Any] {
            guard let text = read(name), let data = text.data(using: .utf8),
                  let v = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return [:] }
            return v
        }
        func list(_ v: Any?) -> [[String: Any]] { (v as? [Any])?.compactMap { $0 as? [String: Any] } ?? [] }
        func str(_ m: [String: Any], _ k: String) -> String { m[k] as? String ?? "" }
        func strings(_ m: [String: Any], _ k: String) -> [String] { (m[k] as? [Any])?.compactMap { $0 as? String } ?? [] }
        func num(_ v: Any?) -> Double? { (v as? NSNumber)?.doubleValue }

        let manifest = obj("manifest.json"), syn = obj("synonyms.json"), con = obj("concepts.json")
        let types = obj("answer_types.json"), rec = obj("recovery.json"), units = obj("units.json")
        let weights = rec["weights"] as? [String: Any] ?? [:]
        return Knowledge(
            packVersion: Int(num(manifest["pack_version"]) ?? 0),
            synonyms: list(syn["groups"]).map { SynonymGroup(name: str($0, "name"), words: strings($0, "words")) },
            phrases: list(syn["phrases"]).map { (str($0, "from"), str($0, "to")) },
            concepts: list(con["concepts"]).map { Concept(name: str($0, "name"), cues: strings($0, "cues"), terms: strings($0, "terms")) },
            answerTypes: list(types["types"]).map { AnswerType(name: str($0, "name"), asks: strings($0, "asks"), units: strings($0, "units"), rejectUnits: strings($0, "reject_units")) },
            recovery: RecoverySettings(
                maxRetries: Int(num(rec["max_retries"]) ?? 2), nearbyBlocks: Int(num(rec["nearby_blocks"]) ?? 2),
                minScore: num(rec["min_score"]) ?? 0.33, keywordWeight: num(weights["keyword"]) ?? 0.5, meaningWeight: num(weights["meaning"]) ?? 0.5
            ),
            units: list(units["units"]).map { UnitDef(name: str($0, "name"), dim: str($0, "dim"), factor: str($0, "factor"), aliases: strings($0, "aliases"), show: str($0, "show")) }
        )
    }
}
