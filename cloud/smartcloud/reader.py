"""Second-opinion answer reader: picks the exact answer span inside a passage, or says "no answer".

Model: deepset/tinyroberta-squad2 (CC BY 4.0, trained on SQuAD 2.0, which includes unanswerable
questions), int8 ONNX export from onnx-community, run with ONNX Runtime on CPU. It only points at
words already in the passage and generates nothing. Its no-answer score is the abstain signal: when
"no answer" outscores the best span, the reader abstains.

Credit (CC BY 4.0): "tinyroberta-squad2 by deepset (deepset.ai)".
"""

import os
from dataclasses import dataclass
from functools import lru_cache

import numpy as np

READER_DIR = os.environ.get("SC_READER_DIR", "/srv/models/tinyroberta-squad2")
MAX_LEN, STRIDE, MAX_ANSWER_TOKENS = 384, 128, 30
CREDIT = "tinyroberta-squad2 by deepset (deepset.ai), CC BY 4.0"


@dataclass
class Span:
    text: str
    passage: int
    start: int  # character offsets in that passage
    end: int
    margin: float  # best span score minus no-answer score; > 0 means "answer found"

    def as_dict(self) -> dict:
        return {"text": self.text, "passage": self.passage, "start": self.start, "end": self.end,
                "margin": round(self.margin, 3)}


def available(directory: str = READER_DIR) -> bool:
    return os.path.exists(os.path.join(directory, "model_int8.onnx"))


@lru_cache(maxsize=1)
def _load(directory: str = READER_DIR):
    import onnxruntime as ort
    from tokenizers import Tokenizer
    tok = Tokenizer.from_file(os.path.join(directory, "tokenizer.json"))
    tok.enable_truncation(max_length=MAX_LEN, stride=STRIDE, strategy="only_second")
    tok.no_padding()
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 1  # one vCPU on Cloud Run
    session = ort.InferenceSession(os.path.join(directory, "model_int8.onnx"), opts,
                                   providers=["CPUExecutionProvider"])
    return tok, session


def _windows(tok, question: str, passage: str):
    first = tok.encode(question, passage)
    return [first] + list(first.overflowing)


def read(question: str, passages: list[str], directory: str = READER_DIR) -> dict:
    tok, session = _load(directory)
    best: Span | None = None
    per_passage = []
    for p_index, passage in enumerate(passages):
        p_best: Span | None = None
        for enc in _windows(tok, question, passage):
            ids = np.array([enc.ids], dtype=np.int64)
            mask = np.array([enc.attention_mask], dtype=np.int64)
            start_logits, end_logits = session.run(None, {"input_ids": ids, "attention_mask": mask})
            s, e = start_logits[0], end_logits[0]
            null = float(s[0] + e[0])
            ctx = [i for i, sid in enumerate(enc.sequence_ids) if sid == 1]
            if not ctx:
                continue
            lo, hi = ctx[0], ctx[-1]
            # Best start/end pair inside the passage tokens, end after start, short spans only.
            top_s = np.argsort(s[lo:hi + 1])[::-1][:20] + lo
            top_e = np.argsort(e[lo:hi + 1])[::-1][:20] + lo
            for i in top_s:
                for j in top_e:
                    if j < i or j - i + 1 > MAX_ANSWER_TOKENS:
                        continue
                    score = float(s[i] + e[j])
                    if p_best is None or score - null > p_best.margin:
                        a, b = enc.offsets[i][0], enc.offsets[j][1]
                        p_best = Span(passage[a:b].strip(), p_index, a, b, score - null)
        per_passage.append(p_best.as_dict() if p_best else None)
        if p_best and (best is None or p_best.margin > best.margin):
            best = p_best
    found = best is not None and best.margin > 0
    return {"answer": best.as_dict() if found else None, "abstain": not found,
            "best_guess": best.as_dict() if best and not found else None,
            "passages": per_passage, "credit": CREDIT}
