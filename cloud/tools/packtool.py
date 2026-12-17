"""Update-pack tool for the person who reviews improvements.

  python -m tools.packtool keygen                      # once; keep the private key in Secret Manager
  python -m tools.packtool propose candidates.json     # from stored signals (SC_SIGNAL_STORE)
  # open candidates.json, set "approved": true on the ones you checked
  python -m tools.packtool build candidates.json out/ 2   # needs SC_PACK_SIGNING_KEY
  python -m tools.packtool verify out/                 # needs SC_PACK_PUBLIC_KEY
  python -m tools.packtool dictionary <kaikki.jsonl[.gz] or URL> en out/dict-en 1 [words] [max_mb]
      # English: keeps the most frequent `words` (default 40000) + subject words; needs SC_PACK_SIGNING_KEY.
      # Hindi/Telugu (hi, te): all entries up to max_mb. Also writes synonym/form candidates for review.
      # Source: https://kaikki.org/dictionary/ (per-language JSONL downloads).
  python -m tools.packtool health mplus_topics_YYYY-MM-DD.xml out/health-en 1
      # MedlinePlus health topics (https://medlineplus.gov/xml.html): English summaries, public domain.
"""

import json
import os
import sys
from pathlib import Path

from smartcloud import dictionary, health, packs
from smartcloud.expand import PACK_DIR
from smartcloud.signals import open_store


def english_vocab(limit: int) -> list[str]:
    """Most frequent English words (symspellpy's frequency list, MIT) + our subject words first."""
    import importlib.resources
    subjects = [w.strip() for w in (PACK_DIR.parent / "vocab" / "subjects.txt").read_text().splitlines()
                if w.strip() and not w.startswith("#")]
    path = importlib.resources.files("symspellpy") / "frequency_dictionary_en_82_765.txt"
    common = [line.split()[0] for line in path.read_text().splitlines()[:limit] if line.strip()]
    return list(dict.fromkeys(subjects + common))


def main(argv: list[str]) -> int:
    if not argv:
        print(__doc__)
        return 2
    cmd = argv[0]
    if cmd == "keygen":
        private, public = packs.new_keypair()
        print("private (secret, never commit):", private)
        print("public (app/src/main/assets/knowledge-pub.txt):", public)
    elif cmd == "propose":
        store = open_store()
        store.purge()
        result = packs.propose(store.recent())
        Path(argv[1]).write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n", "utf-8")
        print(f"{len(result['candidates'])} candidates, {len(result['unanswered'])} unanswered questions")
    elif cmd == "build":
        key = os.environ["SC_PACK_SIGNING_KEY"]
        candidates = json.loads(Path(argv[1]).read_text("utf-8"))
        out = packs.build(PACK_DIR, candidates, Path(argv[2]), int(argv[3]), key)
        print("built", out)
    elif cmd == "dictionary":
        src, lang, out, version = argv[1], argv[2], Path(argv[3]), int(argv[4])
        words = int(argv[5]) if len(argv) > 5 else 40000
        max_bytes = int(float(argv[6]) * 1024 * 1024) if len(argv) > 6 else 8 * 1024 * 1024
        vocab = english_vocab(words) if lang == "en" else None
        data, candidates = dictionary.build_dictionary(dictionary.read_jsonl(src), lang, vocab, max_bytes)
        packs.write_signed(out, {f"dictionary_{lang}.json": data}, version, os.environ["SC_PACK_SIGNING_KEY"],
                           indent=None)
        (out.parent / f"dictionary_{lang}_candidates.json").write_text(
            json.dumps({"candidates": candidates}, ensure_ascii=False, indent=1) + "\n", "utf-8")
        print(f"{len(data['entries'])} words, {len(candidates)} synonym/form candidates (not approved)")
    elif cmd == "health":
        src, out, version = argv[1], Path(argv[2]), int(argv[3])
        data, candidates = health.build_health_pack(list(health.read_topics(src)))
        packs.write_signed(out, {"health_en.json": data}, version, os.environ["SC_PACK_SIGNING_KEY"], indent=None)
        (out.parent / "health_en_candidates.json").write_text(
            json.dumps({"candidates": candidates}, ensure_ascii=False, indent=1) + "\n", "utf-8")
        print(f"{len(data['topics'])} topics, {len(candidates)} also-called candidates (not approved)")
    elif cmd == "verify":
        manifest = packs.verify_pack(Path(argv[1]), os.environ["SC_PACK_PUBLIC_KEY"])
        print("ok, pack version", manifest["pack_version"])
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
