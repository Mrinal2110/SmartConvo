"""Quality screen for T5-style rewriters (flan-t5-small / base, Apache-2.0) on the same cases.

Runs the fp32 PyTorch model, so it is an upper bound for an int8 phone build. Reads the cases the
Kotlin evaluation wrote and writes <out>.tsv (id, output, ms) for RephraseGuardExternalTest.

usage: python scripts/rephraser_t5_screen.py google/flan-t5-small engine/build/rephrase/cases.tsv out.tsv
"""
import csv
import sys
import time

from transformers import AutoModelForSeq2SeqLM, AutoTokenizer

model_id, cases_path, out_path = sys.argv[1:4]
tok = AutoTokenizer.from_pretrained(model_id)
model = AutoModelForSeq2SeqLM.from_pretrained(model_id).eval()

with open(cases_path, encoding="utf-8") as f, open(out_path, "w", encoding="utf-8") as out:
    for row in csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE):
        prompt = (
            "Answer the question in one or two friendly sentences, using only the answer and the source.\n"
            f"Question: {row['question']}\nAnswer: {row['answer']}\nSource: {row['source']}"
        )
        t = time.perf_counter()
        ids = model.generate(**tok(prompt, return_tensors="pt", truncation=True, max_length=384), max_new_tokens=80, do_sample=False)
        ms = int((time.perf_counter() - t) * 1000)
        text = tok.decode(ids[0], skip_special_tokens=True).replace("\t", " ").replace("\n", " ")
        out.write(f"{row['id']}\t{text}\t{ms}\n")
print("wrote", out_path)
