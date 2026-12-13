"""Corrective re-search: when the phone found no answer, search again in other ways.

Input is the document's blocks (paragraphs, headings, table rows) that the app chose to send, and the
question. Strategies: the original question, every expansion from expand.py, and nearby blocks around
each hit (an answer is often in the paragraph after the heading that matched). Ranking is BM25 written
here (no search server needed), with a small boost for headings and table rows that match the question.
"""

import math
from collections import Counter
from dataclasses import dataclass

from .expand import Variant, expand
from .text import stems

K1, B = 1.4, 0.75


@dataclass
class Block:
    id: str
    text: str
    page: int | None = None
    kind: str = "para"  # para | heading | table_row | list_item


@dataclass
class Hit:
    block_id: str
    score: float
    strategy: str
    query: str
    neighbours: list[str]
    relative: float = 1.0

    def as_dict(self) -> dict:
        return {"block_id": self.block_id, "score": round(self.score, 3), "relative": round(self.relative, 3),
                "strategy": self.strategy,
                "query": self.query, "neighbours": self.neighbours}


class Index:
    def __init__(self, blocks: list[Block]):
        self.blocks = blocks
        self.terms = [Counter(stems(b.text)) for b in blocks]
        self.lengths = [sum(t.values()) for t in self.terms]
        self.avg = (sum(self.lengths) / len(self.lengths)) if blocks else 0.0
        df: Counter = Counter()
        for t in self.terms:
            df.update(t.keys())
        n = len(blocks)
        self.idf = {term: math.log(1 + (n - d + 0.5) / (d + 0.5)) for term, d in df.items()}

    def score(self, query: str) -> list[tuple[int, float]]:
        q = set(stems(query))
        if not q or not self.blocks:
            return []
        out = []
        for i, tf in enumerate(self.terms):
            s = 0.0
            for term in q:
                f = tf.get(term, 0)
                if f:
                    norm = 1 - B + B * self.lengths[i] / (self.avg or 1)
                    s += self.idf[term] * f * (K1 + 1) / (f + K1 * norm)
            if s > 0:
                # Share of the query's words found: rewards blocks that match the whole question.
                coverage = sum(1 for term in q if term in tf) / len(q)
                s *= 0.5 + coverage
                if self.blocks[i].kind in ("heading", "table_row"):
                    s *= 1.1
                out.append((i, s))
        return sorted(out, key=lambda x: -x[1])


def rm3_terms(index: "Index", question: str, fb_docs: int = 5, fb_terms: int = 8) -> list[str]:
    """Pseudo-relevance feedback in the style of RM3 (as in Anserini/Pyserini, which are Java/Lucene and
    too heavy for a scale-to-zero CPU service): words that are common in the best first-round blocks,
    weighted by how well each block matched, become extra search words."""
    first = index.score(question)[:fb_docs]
    if not first:
        return []
    asked = set(stems(question))
    weights: Counter = Counter()
    total_score = sum(score for _, score in first)
    for i, score in first:
        tf, length = index.terms[i], max(index.lengths[i], 1)
        for term, f in tf.items():
            if term not in asked and len(term) > 2:
                weights[term] += (score / total_score) * (f / length) * index.idf.get(term, 0.0)
    return [t for t, _ in weights.most_common(fb_terms)]


RRF_K = 60  # reciprocal rank fusion constant (the usual value from the RRF paper)


def research(question: str, blocks: list[Block], top_k: int = 5, nearby: int = 2,
             variants: list[Variant] | None = None) -> list[Hit]:
    """Search once per way of asking, then fuse the rankings with weighted reciprocal rank fusion.

    RRF (idea also used by Haystack's DocumentJoiner) rewards a block that ranks well for several
    phrasings, and does not let one odd rewording with inflated BM25 scores take over.
    """
    index = Index(blocks)
    plans = [Variant(question, "original", 1.0)] + (variants if variants is not None else expand(question))
    feedback = rm3_terms(index, question)
    if feedback:
        plans.append(Variant(question + " " + " ".join(feedback), "feedback:" + ",".join(feedback[:4]), 0.6))
    fused: dict[int, float] = {}
    why: dict[int, tuple[float, Variant]] = {}  # best single contribution: which phrasing found it
    for v in plans:
        for rank, (i, _raw) in enumerate(index.score(v.query)[: max(top_k * 4, 20)]):
            part = v.weight / (RRF_K + rank + 1)
            fused[i] = fused.get(i, 0.0) + part
            if i not in why or part > why[i][0]:
                why[i] = (part, v)
    order = sorted(fused, key=lambda i: -fused[i])[:top_k]
    top = fused[order[0]] if order else 0.0
    hits = []
    for i in order:
        v = why[i][1]
        near = [blocks[j].id for j in range(max(0, i - nearby), min(len(blocks), i + nearby + 1)) if j != i]
        hits.append(Hit(blocks[i].id, fused[i], v.strategy, v.query, near, fused[i] / top if top else 0.0))
    return hits
