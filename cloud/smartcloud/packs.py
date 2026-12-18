"""Update packs: learn candidate improvements from signals, let a person approve them, then build a
signed, versioned pack in the same format the app bundles (engine/src/main/resources/knowledge/).

Flow (the "supervisor" gate):
  1. propose(signals)   -> candidates.json   (only strategies that worked for >= MIN_INSTALLS phones)
  2. a person sets "approved": true on the candidates they checked
  3. build(base, approved, version) -> pack folder with manifest.json + manifest.sig (Ed25519)

Nothing reaches phones without step 2. Private questions never enter a pack: only word pairs do.
"""

import base64
import hashlib
import json
import os
from collections import defaultdict
from datetime import date
from pathlib import Path

from nacl.signing import SigningKey, VerifyKey

from . import learn
from .signals import Signal

MIN_INSTALLS = int(os.environ.get("SC_MIN_INSTALLS", "5"))
PACK_FILES = ("synonyms.json", "concepts.json", "answer_types.json", "recovery.json",
              "recovery_strategies.json", "confidence_thresholds.json", "carry_terms.json")


def _pairs(strategy: str) -> list[tuple[str, str, str]]:
    """(type, from, to) word pairs a strategy name carries, e.g. 'wordnet:amount->sum'."""
    kind, _, rest = strategy.partition(":")
    if kind not in ("synonym", "wordnet", "spelling", "phrase") or "->" not in rest:
        return []
    out = []
    for pair in rest.split(","):
        a, _, b = pair.partition("->")
        a, b = a.strip().lower(), b.strip().lower()
        if a and b and a != b and "<" not in a + b and len(a) <= 40 and len(b) <= 40:
            out.append((kind, a, b))
    return out


def propose(signals: list[Signal], min_installs: int = MIN_INSTALLS) -> dict:
    installs: dict[tuple, set] = defaultdict(set)
    examples: dict[tuple, list] = defaultdict(list)
    misses: dict[str, set] = defaultdict(set)
    step_misses: dict[str, set] = defaultdict(set)
    for s in signals:
        if s.kind == "recovered":
            for pair in _pairs(s.strategy):
                installs[pair].add(s.install)
                if len(examples[pair]) < 3 and s.question not in examples[pair]:
                    examples[pair].append(s.question)
        elif s.kind == "miss" and s.question:
            misses[s.question].add(s.install)
        elif s.kind == "miss":  # from the app's answer facts: no question, only the engine step that missed
            step_misses[s.intent or "none"].add(s.install)
    candidates = [
        {"type": k, "from": a, "to": b, "installs": len(ids), "examples": examples[(k, a, b)], "approved": False}
        for (k, a, b), ids in installs.items() if len(ids) >= min_installs
    ]
    candidates.sort(key=lambda c: -c["installs"])
    # Questions many phones could not answer even after recovery: for a person to look at, never shipped.
    open_misses = [{"question": q, "installs": len(ids)} for q, ids in misses.items() if len(ids) >= min_installs]
    open_misses.sort(key=lambda m: -m["installs"])
    missed_steps = sorted(({"step": k, "installs": len(v)} for k, v in step_misses.items()), key=lambda m: -m["installs"])
    learned = [
        {"file": "recovery_strategies.json", "data": learn.recovery_order(signals), "approved": False},
        {"file": "confidence_thresholds.json", "data": learn.confidence_thresholds(signals), "approved": False},
        {"file": "carry_terms.json", "data": learn.carry_rules(signals), "approved": False},
    ]
    return {"created": date.today().isoformat(), "min_installs": min_installs,
            "candidates": candidates, "learned": [l for l in learned if l["data"]],
            "drift": learn.drift_report(signals), "unanswered": open_misses[:100], "missed_steps": missed_steps}


def _read(path: Path) -> dict:
    return json.loads(path.read_text("utf-8")) if path.exists() else {}


def _merge_synonyms(synonyms: dict, approved: list[dict]) -> dict:
    groups = [set(g.get("words", [])) for g in synonyms.get("groups", [])]
    phrases = list(synonyms.get("phrases", []))
    for c in approved:
        a, b = c["from"], c["to"]
        if c["type"] in ("phrase", "spelling", "form"):
            if {"from": a, "to": b} not in phrases:
                phrases.append({"from": a, "to": b})
            continue
        hit = [g for g in groups if a in g or b in g]
        if hit:
            merged = set().union(*hit) | {a, b}
            groups = [g for g in groups if g not in hit] + [merged]
        else:
            groups.append({a, b})
    return {"version": int(synonyms.get("version", 0)) + 1,
            "groups": [{"words": sorted(g)} for g in groups], "phrases": phrases}


def _merge_conceptnet(concepts: dict, conceptnet: dict) -> dict:
    """Add reviewed ConceptNet entries (approved: true only). Their terms join a same-named concept.
    The CC BY-SA attribution travels inside concepts.json whenever any ConceptNet data is used."""
    reviewed = [c for c in conceptnet.get("concepts", []) if c.get("approved") is True]
    if not reviewed:
        return concepts
    merged = {c["name"]: dict(c) for c in concepts.get("concepts", [])}
    for c in reviewed:
        if c["name"] in merged:
            terms = merged[c["name"]].get("terms", [])
            merged[c["name"]]["terms"] = terms + [t for t in c["terms"] if t not in terms]
        else:
            merged[c["name"]] = {"name": c["name"], "cues": c.get("cues", []), "terms": c["terms"]}
    return {"version": int(concepts.get("version", 0)) + 1, "concepts": list(merged.values()),
            "attribution": conceptnet.get("attribution", ""), "licence": conceptnet.get("licence", "")}


def build(base_dir: Path, candidates: dict, out_dir: Path, pack_version: int, signing_key_b64: str,
          min_app_version: int = 1) -> Path:
    approved = [c for c in candidates.get("candidates", []) if c.get("approved") is True]
    out_dir.mkdir(parents=True, exist_ok=True)
    contents = {name: _read(base_dir / name) for name in PACK_FILES}
    contents["synonyms.json"] = _merge_synonyms(contents["synonyms.json"], approved)
    contents["concepts.json"] = _merge_conceptnet(contents["concepts.json"], _read(base_dir / "conceptnet_concepts.json"))
    for item in candidates.get("learned", []):
        if item.get("approved") is True and item.get("file") in ("recovery_strategies.json", "confidence_thresholds.json",
                                                                  "carry_terms.json"):
            key = "by_doc_kind" if item["file"] == "confidence_thresholds.json" else "by_intent"
            contents[item["file"]] = {"version": pack_version, key: item["data"]}
    return write_signed(out_dir, {name: contents[name] for name in PACK_FILES if contents[name]},
                        pack_version, signing_key_b64, min_app_version)


def write_signed(out_dir: Path, contents: dict[str, dict], pack_version: int, signing_key_b64: str,
                 min_app_version: int = 1, indent: int | None = 1) -> Path:
    """Write JSON files + manifest.json (their SHA-256) + manifest.sig (Ed25519 over the manifest bytes)."""
    out_dir.mkdir(parents=True, exist_ok=True)
    files = []
    for name, data in contents.items():
        raw = (json.dumps(data, ensure_ascii=False, indent=indent, sort_keys=True) + "\n").encode("utf-8")
        (out_dir / name).write_bytes(raw)
        files.append({"name": name, "sha256": hashlib.sha256(raw).hexdigest()})
    manifest = {"pack_version": pack_version, "created_at": date.today().isoformat(),
                "min_app_version": min_app_version, "files": files}
    manifest_bytes = (json.dumps(manifest, indent=1) + "\n").encode("utf-8")
    (out_dir / "manifest.json").write_bytes(manifest_bytes)
    key = SigningKey(base64.b64decode(signing_key_b64))
    (out_dir / "manifest.sig").write_text(base64.b64encode(key.sign(manifest_bytes).signature).decode() + "\n")
    return out_dir


def verify_pack(pack_dir: Path, public_key_b64: str) -> dict:
    """What the app must do before using a downloaded pack: check the signature over the exact manifest
    bytes, then every file's hash. Raises ValueError on any mismatch."""
    manifest_bytes = (pack_dir / "manifest.json").read_bytes()
    signature = base64.b64decode((pack_dir / "manifest.sig").read_text().strip())
    try:
        VerifyKey(base64.b64decode(public_key_b64)).verify(manifest_bytes, signature)
    except Exception as e:
        raise ValueError("bad signature") from e
    manifest = json.loads(manifest_bytes)
    for f in manifest["files"]:
        if hashlib.sha256((pack_dir / f["name"]).read_bytes()).hexdigest() != f["sha256"]:
            raise ValueError(f"hash mismatch: {f['name']}")
    return manifest


def new_keypair() -> tuple[str, str]:
    """(private, public) as base64 of the raw 32-byte keys."""
    key = SigningKey.generate()
    return base64.b64encode(bytes(key)).decode(), base64.b64encode(bytes(key.verify_key)).decode()
