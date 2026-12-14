"""Search quality numbers for the supervisor: recall@k and MRR over a question set with known answer
blocks (the same measures Anserini/Pyserini and ranx report). Used in tests and before shipping a pack."""

import json
from pathlib import Path

from .research import Block, research


def evaluate(qrels_path: Path, k: int = 3) -> dict:
    data = json.loads(Path(qrels_path).read_text("utf-8"))
    blocks = [Block(b["id"], b["text"], kind=b.get("kind", "para")) for b in data["blocks"]]
    recall_hits, reciprocal, misses = 0, 0.0, []
    for item in data["questions"]:
        ranked = [h.block_id for h in research(item["q"], blocks, top_k=10)]
        wanted = set(item["answer"])
        if wanted & set(ranked[:k]):
            recall_hits += 1
        else:
            misses.append(item["q"])
        first = next((i for i, b in enumerate(ranked, 1) if b in wanted), None)
        reciprocal += 1.0 / first if first else 0.0
    n = len(data["questions"])
    return {"questions": n, f"recall@{k}": round(recall_hits / n, 3), "mrr": round(reciprocal / n, 3), "misses": misses}


if __name__ == "__main__":
    import sys
    print(json.dumps(evaluate(Path(sys.argv[1])), indent=1))
