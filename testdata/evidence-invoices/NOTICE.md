# Source: Evidence-Grounded Document Extraction Benchmark (v2)
- Author: Shroddha Ghosh (Kaggle; owner's archive (63).zip). Licence: **CC BY 4.0**. Credit: "Evidence-Grounded Document Extraction Benchmark, Shroddha Ghosh, CC BY 4.0".
- Fully synthetic Indian MSME invoice + goods-receipt bundles (generate.py, seed 43); no real business, person or account.
- **Committable: YES**, with this credit.
- Used: 30 cases from the TEST split only (families F2-F7: accounting-software labels, pipe tables, narrative prose, upper-case printout, abbreviations, e-invoice), 5 categories each (clean, missing, conflicting, OCR noise, prompt injection). Each case is one .txt (invoice + GRN e-mail).
- Questions: 7 fields per case from the gold labels; absent fields = `-`. Conflicting field skipped (our checker cannot score "documents disagree"). Injection cases expect the true value. 60 extra trap questions (phone, TDS, vehicle, insurance, discount) added only where the word is absent from the text.
- build.py regenerates this set from cases.jsonl.
