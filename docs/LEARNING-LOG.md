# Engine learning log

What the engine learned from real documents, the rule each lesson became, and what is still needed.
Real documents never go into the repository. Each round is tested on the owner's private copies, outside git.
Scores count questions written **before** the round's fixes ("blind") and after them.

## Round 1 — medical: consultation note, pre-auth letter, hospital bill, claim form (Dec 2026)

Blind: 16 / 44. After the fixes: 44 / 44. Then 20 new questions it had never seen: 18 / 20 (20 / 20 after two more fixes).

| What went wrong | Rule now in the engine |
|---|---|
| Vitals print the label and value in separate cells ("• BP" then ": 110/76 mmHg"), so BP was "not found" and pulse asked "which one?" | A label cell followed by a value cell is one pair (`Medical.read`) |
| Two labels on one line ("Procedure Date:06-Jul-2026-Procedure Name:…") gave one wrong value | A second label starts a new pair once the first colon has passed (`splitLabels`) |
| "BP", "SpO2", "UHID", "co-pay", "TPA" didn't match the printed labels | Everyday words map to hospital labels (`Medical.CONCEPTS`) |
| "What is the weight, height and BMI?" and "X? Y?" were answered as one blob | Several questions in one message are split, and each answer is its own point (`AnswerEngine.splitQuestions`) |
| An answer that was itself a list got a bullet inside a bullet | A list answer goes under its question, indented (`AnswerEngine.point`) |
| "Room Rent" also matched "Room Rent (General)" | The label that is exactly the asked words wins |
| "How much is not covered?" had no answer | Bill total − authorised amount, both cited (`Medical.uncovered`) |
| "Doctor's registration number" answered the doctor's name | A specific label beats a general rule |

## Round 2 — lab reports (two formats), discharge summary, insurer query letters, cashless form, e-card (Dec 2026)

Blind: 9 / 39. After the fixes: 39 / 39. Round 1 still 44 / 44 and 20 / 20. Repo test sets: 152 / 179, the same as before the change.

| What went wrong | Rule now in the engine |
|---|---|
| Lab reports weren't detected as medical, and "haemoglobin" answered "PCV" | Lab cue words; lab rows read as test, result, unit, range (`Medical.labRows`) |
| Same test, two labs, two different normal ranges | Each result names where it comes from (collection day, lab, sample number). Same sample on two papers → "same sample, printed with a different range". Same day, different named labs → "each lab sets its own range". Different days → shown as "On <date>: …" so results can be compared over time. Only named labs are called different; a signature alone is not a lab name |
| "Is anything out of range?" | Lists only rows outside the range the paper prints, with a "not medical advice" line. "<1-2" counts as 0–2 |
| Discharge medicines were a word soup | Drug table read as name, frequency, timing, duration (`Medical.drugs`) |
| Insurer query letters: "what is pending?" went to "You have 2 documents" | Numbered requests per letter, with its date and claim number (`Medical.letters`) |
| Papers disagree (admission date, date of birth, TPA) and one was picked silently | Papers are ranked: discharge summary, lab, bill, pre-auth, query letter, consultation, then patient-filled forms. The first answer names its source, and the others are listed with theirs. The alternatives are also in `AnswerRecord.options`, ready for tap-to-choose |
| Form placeholders ("DD-MM-YY") were read as values | Placeholders are ignored |
| OCR slips in labels ("lnsured", "lllness") and "G." prefixes | Normalised before matching |
| "The CO2 level and the normal range" repeated the same result twice | A part whose evidence was already shown by an earlier part is dropped |
| "Review after 5 days" was blocked for having no date | A span ("after 5 days") answers "when". Medical answers skip the prose recovery step |
| The same file imported twice counted twice | Identical documents count once when answering |

## Round 3 — terms, not layouts (Dec 2026)

Goal: read medical papers by their words, so a new hospital's layout needs no new code. The words live in `engine/src/main/resources/knowledge/medical.json`: 36 lab tests with the names labs print (Hb, Hgb, Haemoglobin; FBS, Glucose Fasting, Fasting Plasma Glucose…), dosing codes (OD, BD, TDS, SOS, HS, AC/PC, 1-0-1 grids), section words (Imp, c/o, K/c/o, O/E, Adv, Rx, Final diagnosis, Course in hospital…), short forms, lab names and warning phrases. The scanners in `structure/MedicalTerms.kt` find those words anywhere (table cell, dotted line, pipe table, sentence) and read what follows.

Tests are all made up, in different layouts, and the questions were written before each first run:
- `testdata/medical-dev/` (7 papers, 60 questions: synonyms, typos, Hinglish, flags, trends, dosing, bill, insurer). **Blind 21 / 60, now 60 / 60.**
- `testdata/medical-heldout/` (a second hospital, lab, TPA, all new wording; written after the 60 passed, no rule tuned on it first). **Blind 15 / 30, now 30 / 30.** The first blind score is the honest measure: half of new wording still failed.
- `testdata/medical-reference/` (a lab report plus a patient-education page the user adds). **8 / 8.**
- Private real papers (not committed): 44 / 44, 20 / 20, 39 / 39 still hold. Repo test sets: 152 / 179, identical answers to before.

| What went wrong | Rule now in the engine |
|---|---|
| "Hb ...... 10.2 gm% (12.0 - 15.0) L" in a text file was not read | Any known test name, then its value, unit, range and H/L/* flag, whatever separates them (dots, pipes, spaces, new lines) |
| "Glucose" printed, "sugar" asked; "kidney", "thyroid", "bad cholesterol" asked | Each test has its everyday question words in the vocabulary |
| The answer renamed the test | The printed name is shown, with the common name beside it: "Glucose (Fasting blood sugar)" |
| "Which values are high?" listed low ones too | High and low are kept apart |
| "Is my sugar dangerous?" | The value, the flag and "not medical advice"; never a judgement |
| "Did my Hb improve?" | Both results, oldest first, each with its date and lab; no verdict |
| OPD notes in shorthand (c/o, O/E, Imp, K/c/o, Adv) found nothing | Section words are read inline as well as as headings; a column title in a table is not a section |
| BP / pulse / temperature written in a sentence ("PR 92/min", "P- 68 bpm") | Vitals by name, then a value of the right shape |
| "T. Metoprolol 25 mg 1-0-1", "Cap. … BD x 5 days" | Medicines by dosage form, wherever printed; dose grids and codes decoded ("twice a day, in the morning and at night (1-0-1)"), durations including "for 1 year" and "lifelong" |
| DOA / DOD / "Treating Consultant" not matched | Short forms expanded before matching labels; doctor labels widened |
| Pharmacy amount answered the quantity column | In a row of numbers the amount is the last money cell |
| "Total claimed amount      Rs. 3,42,600" (no colon) | Label, wide gap, amount is a pair |
| "Patient payable", "balance … to be borne by the insured" | The paper's own figure wins over a computed one |
| "Co-payment of 10%" | Read like co-pay |
| Lettered requests "(a) (b) (c)" in a query letter | Read like numbered ones |
| "When should he go to emergency?" was rejected for having no date | "When should I go/take…" expects a condition or time, not a date |
| "Come back immediately" answered the review date | Urgent words look for warning sentences first; "In case of low sugar, give glucose" is first aid and skipped |
| "white blood cell count" was treated as a phone question ("cell") | "cell" next to blood words is not a phone |
| A lab printout with no other medical words was not seen as medical | Known test names with values count towards detection |

**Report next to a reference page.** If the user adds a textbook page, guideline or leaflet, a lab answer also quotes the reference's own sentence about that test: "Your reference "Heart-Health-Guide" says: an LDL below 100 mg/dL is considered optimal". Both are cited; the engine adds no advice of its own.

## Still needed

1. **Scanned pages.** The claim form's photo pages and the re-KYC file have no text layer. Only the phone's OCR can read them, so they're untested here. Next: run the same questions on the phone (Settings → Accuracy check).
2. **Duplicate import.** The library accepts the same file twice. It should say "already in your library" at import (in `Library.add`).
3. **Wire the medical sets into CI.** `testdata/medical-dev`, `medical-heldout` and `medical-reference` exist with questions; a Gradle test that runs them is still to add (Maven was rate-limited here, so they were run with a direct kotlinc build).
4. **Other Indian layouts.** The second blind set scored 15 / 30 before fixes, so expect about half of brand-new wording to miss the first time. Each new hospital or lab should get a blind round, and the fix should go into `medical.json` words first, code second.
6. **Type packs.** Medical is the first "pack": detection words, vocabulary, readers, answer rules. Other types (insurance policy wording, bank, legal) can follow the same shape once medical holds up on phone OCR.
5. **Tap-to-choose (parked, needs UI).** `options` is already filled when papers disagree. The app shows options only for clarifications, as text.
