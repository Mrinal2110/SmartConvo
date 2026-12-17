"""Make a small concepts file from the ConceptNet 5.7 assertions dump (offline job, no public API).

  python -m tools.conceptnet_filter <dump.csv.gz or URL> packs/vocab/subjects.txt packs/base/conceptnet_concepts.json

ConceptNet data is CC BY-SA 4.0 (some parts from Wiktionary/WordNet/OpenCyc under their own terms). The output
carries the required attribution and licence; keep it with the file wherever it is shipped.
Keeps: English and Hindi, relations below, weight >= MIN_WEIGHT, start concept in the vocabulary.
"""

import gzip
import io
import json
import sys
import urllib.request
from collections import defaultdict

RELATIONS = {"/r/Synonym", "/r/IsA", "/r/PartOf", "/r/HasA", "/r/UsedFor", "/r/RelatedTo", "/r/CapableOf",
             "/r/Causes", "/r/HasProperty", "/r/DefinedAs"}
LANGS = {"en", "hi"}
MIN_WEIGHT = 1.0
PER_CONCEPT = 12
ATTRIBUTION = ("Related terms from ConceptNet 5.7 (conceptnet.io) by Speer, Chin and Havasi, licensed CC BY-SA 4.0. "
               "Includes data from Wiktionary, WordNet and other sources under their own terms. Filtered by SmartConvo.")


def _term(uri: str) -> tuple[str, str] | None:
    """'/c/en/security_deposit/n' -> ('en', 'security deposit')"""
    parts = uri.split("/")
    if len(parts) < 4 or parts[1] != "c":
        return None
    return parts[2], parts[3].replace("_", " ")


def filter_lines(lines, vocab: set[str]) -> dict:
    related: dict[str, dict[str, float]] = defaultdict(dict)
    for line in lines:
        cols = line.rstrip("\n").split("\t")
        if len(cols) < 5 or cols[1] not in RELATIONS:
            continue
        a, b = _term(cols[2]), _term(cols[3])
        if not a or not b or a[0] not in LANGS or b[0] not in LANGS or a[1] == b[1]:
            continue
        weight = json.loads(cols[4]).get("weight", 0.0)
        if weight < MIN_WEIGHT:
            continue
        for x, y in ((a[1], b[1]), (b[1], a[1])):
            if x in vocab and len(y) <= 40:
                rel = cols[1].rsplit("/", 1)[-1]
                score = weight * (2.0 if rel == "Synonym" else 1.0)
                if score > related[x].get(y, 0.0):
                    related[x][y] = score
    concepts = []
    for name in sorted(related):
        terms = [t for t, _ in sorted(related[name].items(), key=lambda kv: -kv[1])[:PER_CONCEPT]]
        # Not shipped until a person sets approved: true (and trims wrong senses, e.g. gratuity -> tip).
        concepts.append({"name": name, "cues": [], "terms": [name] + terms, "approved": False})
    return {"version": 1, "source": "conceptnet-5.7", "licence": "CC BY-SA 4.0", "attribution": ATTRIBUTION,
            "concepts": concepts}


def _open(src: str):
    raw = urllib.request.urlopen(src) if src.startswith("http") else open(src, "rb")
    return io.TextIOWrapper(gzip.GzipFile(fileobj=raw), encoding="utf-8")


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(__doc__)
        return 2
    vocab = {w.strip().lower() for w in open(argv[1], encoding="utf-8") if w.strip() and not w.startswith("#")}
    result = filter_lines(_open(argv[0]), vocab)
    with open(argv[2], "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print(f"{len(result['concepts'])} concepts written")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
