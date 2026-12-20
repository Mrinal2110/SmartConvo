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

## Still needed

1. **Scanned pages.** The claim form's photo pages and the re-KYC file have no text layer. Only the phone's OCR can read them, so they're untested here. Next: run the same questions on the phone (Settings → Accuracy check).
2. **Duplicate import.** The library accepts the same file twice. It should say "already in your library" at import (in `Library.add`).
3. **Committed look-alike tests.** Add made-up medical look-alikes (lab report, discharge summary, pre-auth letter, query letter) to `testdata/medical-dev/` with a `questions.tsv`, so these rules are guarded in CI.
4. **Other Indian layouts.** All rounds so far come from one hospital chain and one TPA. Expect lower blind scores on other hospitals. Each new layout needs a blind round.
5. **Tap-to-choose (parked, needs UI).** `options` is already filled when papers disagree. The app shows options only for clarifications, as text.
