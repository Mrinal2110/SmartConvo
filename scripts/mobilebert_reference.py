"""Reference answers for MobileBertReaderTest, from the Hugging Face tokenizer and ONNX Runtime (Python).

Writes models/mobilebert/reference.tsv: question, context, best span (start, end characters) and its
text, using the same decoding as the Kotlin reader (best start+end logit pair within the context,
at most 30 tokens long). The Kotlin reader must find the same answer text.
"""
import sys
import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer

d = sys.argv[1]
CASES = [
    ("What day was the game played on?", "The game was played on February 7, 2016 at Levi's Stadium in the San Francisco Bay Area at Santa Clara, California."),
    ("How much is a co-working day pass?", "Product Price What’s included Café (self-service) ₹200–240 avg Chai, snacks, plates, bowls Co-working day pass ₹500 Seat, Wi-Fi, coffee and a snack Monthly hot desk ₹6,500 26 days, 2 hrs meeting room"),
    ("Where did Mrinal work in 2020?", "Senior Analytics Lead (Product & Data Analytics) | Google [Aug 2019 – Mar 2023] Digital analytics for global consumer and entertainment brands. Led a 23-person team."),
    ("How many people did he train?", "Designed and ran GA4 training for ~200 people across 20+ teams, customizing content for each group — achieved 85%+ adoption."),
    ("What is the weekly holiday?", "Ravi Kumar works in Finance. Weekly holiday: Sunday. Annual leave: 24 days."),
    ("Who is the founder?", "Abhi · Founder, Business Guild · [email] · [phone]"),
]

tok = Tokenizer.from_file(f"{d}/tokenizer.json")
tok.no_padding()
sess = ort.InferenceSession(f"{d}/model.onnx", providers=["CPUExecutionProvider"])
names = [i.name for i in sess.get_inputs()]
outs = [o.name for o in sess.get_outputs()]
print("inputs", names, "outputs", outs)
with open(f"{d}/reference.tsv", "w", encoding="utf-8") as out:
    for q, c in CASES:
        enc = tok.encode(q, c)
        ids = np.array([enc.ids], dtype=np.int64)
        feeds = {"input_ids": ids, "attention_mask": np.ones_like(ids)}
        if "token_type_ids" in names:
            feeds["token_type_ids"] = np.array([enc.type_ids], dtype=np.int64)
        res = dict(zip(outs, sess.run(None, feeds)))
        s = res[next(n for n in outs if "start" in n)][0]
        e = res[next(n for n in outs if "end" in n)][0]
        ctx = [i for i, (t, sid) in enumerate(zip(enc.type_ids, enc.sequence_ids)) if sid == 1]
        best = (-1e9, 0, 0)
        for i in ctx:
            for j in ctx:
                if i <= j < i + 30 and s[i] + e[j] > best[0]:
                    best = (s[i] + e[j], i, j)
        a, b = enc.offsets[best[1]][0], enc.offsets[best[2]][1]
        print(f"{q!r} -> {c[a:b]!r}")
        out.write("\t".join([q, c, str(a), str(b), c[a:b]]) + "\n")
