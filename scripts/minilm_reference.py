"""Reference outputs for MiniLmReferenceTest, from the Hugging Face tokenizer and ONNX Runtime (Python).

Writes models/minilm/reference.tsv: text, token ids, quantized-model embedding, fp32-model embedding.
The Kotlin tokenizer must reproduce the ids exactly; the Kotlin/ONNX embedding must match the
Python embedding of the same quantized model, and stay close to the fp32 original.
"""
import sys
import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer

d = sys.argv[1]
TEXTS = [
    "How long is it covered?",
    "Warranty: 2 years from the date of purchase.",
    "Café crème costs ₹1,299.50 — about €14.",
    "Ravi's employee ID is EMP-00417; e-mail ravi.k@example.com.",
    "Keep between 10–15 °C (50°F) & avoid direct sunlight!!!",
    "日本語のテキストと English mixed",
    "naïve résumé coöperate Ångström",
    "Emoji 👍 and symbols ©®™ and tabs\tinside",
    "supercalifragilisticexpialidocious antidisestablishmentarianism",
    "P-200/X model (rev. B) — SKU KT-0042, S/N A1B2C3",
    " ".join(["The quick brown fox jumps over the lazy dog."] * 40),
]

tok = Tokenizer.from_file(f"{d}/tokenizer.json")
tok.no_padding()
tok.enable_truncation(max_length=256)


def embed(sess, ids):
    a = np.array([ids], dtype=np.int64)
    feeds = {"input_ids": a, "attention_mask": np.ones_like(a)}
    if "token_type_ids" in [i.name for i in sess.get_inputs()]:
        feeds["token_type_ids"] = np.zeros_like(a)
    h = sess.run(None, feeds)[0][0]
    v = h.mean(axis=0)
    return v / np.linalg.norm(v)


q = ort.InferenceSession(f"{d}/model.onnx", providers=["CPUExecutionProvider"])
f = ort.InferenceSession(f"{d}/model-fp32.onnx", providers=["CPUExecutionProvider"])
with open(f"{d}/reference.tsv", "w", encoding="utf-8") as out:
    for t in TEXTS:
        ids = tok.encode(t).ids
        vq, vf = embed(q, ids), embed(f, ids)
        out.write("\t".join([t.replace("\t", "\\t"), ",".join(map(str, ids)),
                             ",".join(f"{x:.7f}" for x in vq), ",".join(f"{x:.7f}" for x in vf)]) + "\n")
print(f"wrote {len(TEXTS)} reference rows")
