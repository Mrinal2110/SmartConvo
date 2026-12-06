"""Writes Hugging Face tokenizer ids for sample texts, so the Kotlin tokenizer can be checked on CI.

usage: python scripts/rephraser_reference.py models/rephraser/<name>
"""
import sys
from pathlib import Path
from tokenizers import Tokenizer

SAMPLES = [
    "how much is a day pass?",
    "₹500 Day pass. Includes Wi-Fi, filtered water and one coffee.",
    "Google, Aug 2019 – Mar 2023 · team of 23 · trained 200+ people on GA4",
    "Forest Café & Co-Working — Hyderabad’s builders, 1,20,000 rupees, 2.4 L/month, 10 pm",
    "  double  spaces\tand tabs\nnew lines\n\n  and it's I'll they've DON'T 3.14159 x2 MG750-24-118803 ",
    "Emoji 🙂 and Devanagari नमस्ते and accents é é",
    "<|im_start|>system\nYou reword answers.<|im_end|>\n<|im_start|>user\nQuestion: who is the founder?<|im_end|>\n<|im_start|>assistant\n",
]

d = Path(sys.argv[1])
tok = Tokenizer.from_file(str(d / "tokenizer.json"))
with open(d / "tokenizer_reference.tsv", "w", encoding="utf-8") as f:
    for s in SAMPLES:
        ids = tok.encode(s, add_special_tokens=False).ids
        f.write(s.encode("unicode_escape").decode("ascii") + "\t" + " ".join(map(str, ids)) + "\n")
print(f"wrote {len(SAMPLES)} reference encodings to {d / 'tokenizer_reference.tsv'}")
