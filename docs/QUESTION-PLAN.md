# Question plan: understand the question before reading

Status: **step 1 built** (2026-12-21): `plan/QuestionPlan.kt` computes operation and answer kind for every question, logged as `AnswerEngine.lastPlan` and in Dev output; no answer uses it yet. Type accuracy: tuning labels 236/240; **60 fresh labels blind 42/60 (70%)**, 59/60 after general rules (count-vs-'number of', superlatives like priciest, 'more … than' in yes/no form, 'which doctor' = who, 'how frequently'). `run-all.sh` prints both. Design written 2026-12-20. Baseline numbers below are from the engine on `claude/engine-learning`.

## Why answers come out in the wrong form today

`AnswerEngine.answer()` tries about 40 readers **in a fixed order** (small talk, places, medical, calculator,
row lookup, table engine, structure, label, field-or-prose…). The first reader that returns something wins.
No step ever decides *what kind of question this is*. So:

- an earlier reader can grab a question meant for a later one ("Is Goa's literacy higher than Sikkim's?" is
  taken by the table filter, which lists both states instead of answering yes/no);
- the answer comes in whatever form that reader produces (a sentence for "how much more", a paragraph for a list);
- there is no check that the answer fits the question ("How long…?" answered with a sentence that has no duration);
- "I couldn't find anything about leave" can be said inside a leave policy, because the field route gives up
  before any other reader is asked.

## The plan: four decisions, made once, by rules (no AI)

```
Question
 ├─1 TYPE   what is asked?           lookup · who · where · when · how long · how often · count · list ·
 │                                   compare · most/least · yes/no · calculate · which · define · why/how · section
 ├─2 TARGET where does it live?      table column/row · labelled field · document section · prose sentence ·
 │                                   values to compute from
 ├─3 CONDITIONS which rows/things?   named entities (Kerala, Pan 40), years, filters (female, in Mumbai),
 │                                   the pair being compared, the unit wanted
 └─4 SHAPE  how to answer?           value · date · duration · yes/no + quote · list · one name + both values ·
                                     number + working · sentence(s), always with the citation
        ↓
 Reader chosen from (TYPE, TARGET) → answer formatted by SHAPE → SHAPE CHECK
        ↓ fails the check                       ↓ passes
 next reader for the same plan, then honest "not found"     answer + citation
```

### 1. Type: cue words (first match in this order)

| Type | Cues (examples) | Shape |
|---|---|---|
| calculate | total, sum, difference, how much more, percent of, per month (from yearly), combined | number + working |
| compare | "X or Y", "more/less/higher/cheaper than", "which is bigger" | one name + both values |
| most/least | highest, lowest, most, least, oldest, smallest, best, worst | one name + value |
| count | how many, number of | number (+ what was counted) |
| yes/no | is/are/can/does/did/do I… at the start | Yes / No + the quote that decides it |
| list | what are, which … (plural), what kinds, what is included, steps, documents | list |
| when | when, what date, until when, due | date |
| how long | how long, for how many days, duration | duration |
| how often | how often, how many times a, frequency | frequency |
| who · where | who, whose, signed by · where, which city/state, address, PIN | name / place |
| which | which + singular noun (which medicine has…) | one name |
| define | what is <brand/term> (no field of it named) | sentence |
| why / how | why, reason · how do I, how to, how did | sentence(s) |
| section | assessment, history, review of systems, what does section 4 say | section text |
| lookup | everything else: what is <field> of <thing> | value |
| *Added 2026-12-20 after the owner's list:* | | |
| total / average | total, sum, average, mean (over rows or listed items) | number + what was added |
| judge against range | is my X ok / normal / high | value + printed range + "within/above/below"; never medical advice |
| conditional | if I resign / if I cancel / what happens if | the rule's consequence, quoted |
| exception / negative | not covered, excluded, except, without | list of exclusions |
| exists | does it mention, is there anything about | Yes/No + where |
| where in the document | which page, which section, where does it say | location + quote |
| change / trend | went up, compared to last time, trend, since | old → new values with dates |
| follow-up | and for Goa? what about him? | previous plan with one part replaced |
| out of scope | should I take it, is it a good deal, medical or legal advice | polite decline + what the document says |

#### Two labels, not one
Each question gets an **operation** (the types above) and an **answer kind**: money, date, duration,
frequency, quantity, percent, person, place, organisation, item name, yes/no, text. "What is the joining fee?"
is lookup + money; "When does it renew?" is when + date. The answer kind drives the shape check: a money
question answered without a rupee amount is rejected.

## 2. Target
Tables (CSV/Excel/PDF tables) → column words decide the column, CONDITIONS decide the rows. Forms and
letters → labelled fields first, then prose sentences. Reports → known sections. Calculations → find each
value first, then compute.

### 3. Conditions
Named rows (state, medicine, person), years and ranges, filters (female, students, in Mumbai), the compared
pair, and the unit (monthly vs yearly).

#### Plan parts added (2026-12-20)
- **Scope:** which document or folder; the latest version when several revisions exist.
- **Negation flag:** "not", "except", "without" change the reader (exclusions) and the check.
- **Units and time:** lakh, crore, ₹, per month vs per year, "last month", "latest", "next".
- **Compound split:** "fees and timings" becomes two plans, answered in order.
- **Everyday → formal words** applied only inside the chosen target (wife → spouse inside the insurance clause),
  so a word group can't pull answers from an unrelated document. This fixes the "family cover" leak.
- **Ambiguity check:** two documents or rows fit equally → ask one short question, otherwise answer.
- **Confidence gate:** no evidence that matches the plan → honest "not found", never the nearest sentence.
- **Citation in every shape.**

## 4. Shape check (also stops confident wrong answers)
A when-answer must hold a date, how-long a duration, count a number, yes/no a deciding quote, compare one of
the two names, list two or more items. If the chosen reader's answer fails, the next reader for the same plan
tries; if all fail, "not found". **"Nothing about X" is only allowed when X's words are not in the document.**

## Baseline (2026-12-20, before any change)

240 hand-labelled questions: 200 sampled from all committed sets (`testdata/question-types/labelled-200.tsv`,
mostly tuned on, so "right" is flattering) plus 40 new blind ones for rare types (`testdata/question-types`,
**24 / 40 blind**). Run: `python3 scripts/harness/types.py <dir of DevKt outputs>`.

| Type | n | Right | Right shape | Said "not found" wrongly |
|---|---|---|---|---|
| lookup | 55 | 53 | 44 | 1 |
| where | 22 | 22 | 22 | 0 |
| count | 21 | 19 | 20 | 0 |
| section | 21 | 21 | 21 | 0 |
| **yes/no** | 19 | 16 | **0** | 3 |
| when | 16 | 15 | 13 | 1 |
| list | 15 | 13 | 12 | 2 |
| **calculate** | 12 | **8** | 9 | 1 |
| who | 8 | 6 | 7 | 1 |
| **how long** | 8 | **5** | 5 | 3 |
| most/least | 8 | 6 | 8 | 0 |
| **compare** | 7 | **2** | 6 | 1 |
| which | 7 | 7 | 5 | 0 |
| why / how / define / how often / other | 21 | 15 | 15 | 6 |
| **all** | 240 | 207 | 187 | 19 |

The same 200 sampled questions on the live APK engine (7b20bd3): 109 right, 57 wrong "not found".

What it says: the engine never answers yes/no as "Yes" or "No"; comparisons, durations and calculations are the
weakest types; 19 answers say "not found" although the answer is in the document.

## Build steps (each step is measured; nothing ships without the flip check)

Layers, in order: (a) operation, answer kind and shape; (b) conditions, negation, units; (c) follow-ups,
compound split, ambiguity.

1. **Plan only.** Add `QuestionPlan` (type, target, conditions, shape) computed before the readers and logged
   next to the route. No answer changes. Measure type accuracy on the 240 labels; target 95%.
2. **Shapes.** Yes/No first line, compare names the winner with both values, lists as lists, durations from two
   dates. Yardstick: question-types 24/40.
3. **Route by plan.** Readers chosen from the plan; shape check with fallback; "nothing about X" rule.
   Yardsticks: question-types, wording-heldout (8/20), stories-fairytaleqa (15/40); no flips elsewhere.
   **Kill criterion:** if step 3 gains fewer than 5 across those three sets, revert it and keep steps 1–2.

## How the owner can help
Add 10–20 real questions per type (most useful now: define, conditional, exception, follow-up, compare): question, which document, the right answer, and the type if known. A plain
sheet is enough; they become new blind sets.

## Parked (owner, 2026-12-20)
- Phone photos and camera input. Images **inside** PDFs and documents stay in scope for later.
- Real-user wording tests (after the engine part is confirmed).
- Reading the question while it is typed (needs UI). The plan is rules only and fast, so it could later run on
  every keystroke to prepare the search.
