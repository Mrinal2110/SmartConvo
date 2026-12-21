# Source: Synthetic Bank Statement PDF Parsing Benchmark v1
- Quarry Data (2026), Zenodo DOI 10.5281/zenodo.25394583 (owner's archive (57).zip, sent twice, identical). Data **CC BY 4.0**, code MIT.
- 10 fictional statement PDFs, 19 pages, 243 transactions; grid, whitespace and horizontal-rule layouts; wrapped descriptions; 5 date styles; minus/parentheses/dollar amounts. Every page says SPECIMEN.
- **Committable: YES**, credit: "Synthetic Bank Statement Benchmark, Quarry Data, CC BY 4.0, doi:10.5281/zenodo.25394583".
- Questions generated from ground_truth JSON by build.py (seed 11): holder, account, count, amount, date, amount-by-date for repeated merchants, running balance, closing balance; traps: missing merchant, missing date, missing field, closing balance where no balance column.
