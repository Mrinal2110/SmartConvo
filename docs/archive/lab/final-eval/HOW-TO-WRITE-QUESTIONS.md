# DORE final evaluation: how to write the questions

Claude must not see these documents or questions before the final run.

## Folder layout
Put each family in its own folder, for example `insurance/`, with its documents (PDF, Word, Excel, CSV, text or scans) and one `questions.tsv`.

## questions.tsv: one question per line, five columns separated by TAB
id    family    document file name    question    expected answer

- **expected answer**: words that must appear in a correct answer, in lower case.
  - `&` means all of them: `48 hours & health card`
  - `|` means any one of them: `not covered|excluded`
  - `-` means the document does NOT answer it; the right response is "not sure" or "not found".
- Follow-up questions: write the turns in one cell, separated by ` >> `:
  `What is the premium? >> and when is it due?`
- Questions about several documents: put `*` as the document name.

## Example
ins001	insurance	Family-Health-Policy.pdf	Is cataract surgery covered?	covered & 2 years
ins002	insurance	Family-Health-Policy.pdf	What is the ambulance limit?	2,000|2000
ins003	insurance	Family-Health-Policy.pdf	Does it cover dental implants?	-

## Target counts (500)
Education 80 · Insurance 50 · Healthcare 40 · Excel and CSV 70 · Financial 50 · Legal 40 · General reading 60 · Manuals 40 · Multi-document 30 · Conversation and follow-ups 40.
In every family, include some questions that have no answer, some that are ambiguous, and some that are worded to mislead.

## Privacy
Use your own or synthetic documents, or remove names, account numbers and phone numbers first.

## When done
Leave the folders in the project's `dore-core-lab/final-eval/` folder and tell Claude. Claude will record checksums first, then run the evaluation once.
