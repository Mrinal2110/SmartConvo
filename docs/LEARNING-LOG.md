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

## Round 4 — learning from data sets the owner sent (Dec 2026)

How each round is now run: every test set is re-run after every rule change, and any question that flips from right to wrong is fixed before anything is pushed. Blind scores (questions written before the first run) are reported separately from scores after fixes. Raw data sets are not committed; only made-up look-alikes are.

**What each data set was worth**
| Data set | What it is | Useful for dore? |
|---|---|---|
| Banking (5,000-row CSV, synthetic) | One row per customer: account, loan, card, feedback | Yes, as a table test. It showed dore could not answer "credit limit for customer 2" from a big table |
| Insurance claims (1,000-row CSV, US auto) | One row per claim: policy, premium, deductible, incident | Yes, same lesson; also column-name words (deductible, premium, umbrella, fraud) |
| medical-data-toolkit (Apache-2.0 code, uses an LLM) | Medical document types and field rules for FHIR | Yes, as knowledge: document-type anchor phrases, radiology terms and Indian scan shorthand (USG, KUB, PNS, TIFFA, NCCT/CECT), "collected ≠ registered ≠ reported" dates, 0-1-0 dosing, vaccines as single entries. No code or model copied |
| Indian names (36k names, no licence stated) | First names with prefixes | Partly. Not committed (no licence). It taught the name prefixes (Smt, Kum, Km, Shri, Mohd) and exposed a real bug: "C/O Shri Suresh Patil" on an address line was read as "complaints of" |
| List-of-Indian-Names (small, no licence stated) | Prefixes, first, middle and last names | Only the prefixes, which are plain facts: Syed, Sayyed, Sri, Shree, Sree, Shaikh, Mohammad. Added to `name_prefixes`, so "c/o Syed Imran Ali" is read as care-of. The name lists are not committed |
| India Cost Index 2026, PaisaTools (CC BY 4.0, committed with credit in `testdata/cost-index/`) | 40 Indian life costs as published ranges ("₹6–10 lakh", "₹1.5–1.8 crore"), with basis and government route | Yes. Blind 4 / 14, now 14 / 14. New rules: a row found by its name in words ("knee replacement", "a family of four in Bangalore"), "how much / cost / price" points to the price or range column, the answer says what the figure is per (a month, per cycle), and highest/lowest of a table of ranges uses the top/bottom of each range. One test was written wrong (it expected the USA master's to be the costliest; the data says the retirement corpus is) and was corrected, not the engine. Its medical rows (angioplasty, knee replacement, cataract, delivery, IVF) are the kind of reference a user could tag next to a hospital bill |
| US surnames (Census list) | 151,671 US surnames | Not used: dore reads names from labels on Indian papers |
| awesome-public-datasets | A list of links (plus Titanic) | Only as a catalogue. Parked: MeDAL (medical abbreviations), data.gov.in |
| GitHub India community repo ("india-main", CC0) | Event pages, program links, startup notes | Not used: no data a document reader learns from |
| MTS-Dialog (Ben Abacha et al., EACL 2023, CC BY 4.0) | 1,700 doctor–patient conversations with note sections: chief complaint, present illness, past medical / surgical history, family / social history, allergies, review of systems, assessment, disposition | Yes. Section texts put into made-up clinic notes with five heading styles (full caps, short forms such as CC / HPI / PSH / FH / SH / ROS / A/P / Dispo, title case with a dash, heading on its own line, lower-case "scanned" style), committed with credit in `testdata/medical-clinic-notes` and `-heldout`. Blind 32 / 50 (two misses were the test's own fault), now 50 / 50; held-out notes from other conversations with other wording: blind 43 / 48, now 48 / 48 |
| Medical Jargon Simplification (no licence file; its data is ~1,000 Wikipedia medical articles plus a T5 model) | Plain-language rewriting by a trained model | Not used: rewriting text is generative, which dore does not do. The articles could serve later as reference pages for "your report says X, your reference says Y" (Wikipedia is CC BY-SA) |
| Constitution of India (civictech-India JSON/CSV/SQLite; no licence file in the repo, so not committed) | 465 articles with titles, clauses and sub-clauses | Yes. Printed bare-act style ("14. Equality before law.—The State shall …"). Blind 7 / 14, now 14 / 14; held-out wording on other articles 5 / 8, now 7 / 8 (miss: "which article deals with the proclamation of emergency" picks Article 250, whose long title mentions it). Locked in with a made-up act in `testdata/law-bare-act` (9 / 9) |
| Indian cities geodata (Apache-2.0) | 524 Indian cities over 1,00,000 people with district, state, STD code, position | Yes. City, district and state names are now `knowledge/places.json` (with notice). Blind 1 / 8 on made-up papers with Indian letterheads, now 8 / 8; held-out papers 6 / 6 first run. Committed as `testdata/places` and `-heldout`. A few other names (Bangalore, Bombay, Gurugram, Navi Mumbai …) were added by hand |
| IndianLegal-QA (Apache-2.0, 120,640 question–answer pairs on Indian law) | Real-style questions about the Constitution, IPC, CrPC, customs | Yes, as questions: 30 that name an article, asked of the Constitution (private test, the Constitution file isn't committed). Blind 16 / 30, now 19 / 30. dore finds the right article for all 30; the rest of the misses are answers deep in long articles or answers the QA set paraphrases |
| CV-JD-Matching (2,484 anonymised résumé PDFs from a Kaggle set; no licence stated, private test only) | Real résumé PDFs made in Word, with "Company Name / City, State" placeholders | Yes. 12 blind questions on 4 PDFs: 1 / 12, now 7 / 12. The big find was in PDF reading, not résumés: some fonts draw letter boxes a little wide, so real spaces were thrown away ("TravelAgent", "Programminglanguage"). Misses left: jobs listed under the "Company Name" placeholder instead of the role, and a degree on the line after its year |
| India Tech Job Market 2026 (22,654 job listings from Kaggle; licence not stated, private test on 500 random rows) | Job title, company, rating, city, experience range, salary range in LPA | Yes. Blind 4 / 8, now 8 / 8; held-out wording 4 / 6, now 6 / 6. One new rule flipped a cost-index answer ("Which item costs the most?" named the row by its ID); the flip check caught it and it was fixed before commit |
| Jobs (India Job Market Visualizer, MIT) | 367 occupations from the National Classification of Occupations, PLFS wages, census tables | Parked. Could become job-title words for résumés later; nothing a document question needs now |
| open-india-law (code PolyForm Shield; data notes) | Inventory and audit files of an Indian law corpus, not the acts themselves | Not used. Its licence note says Indian statutes may be reproduced under section 52(1)(q) of the Copyright Act [their reading, not checked], which would let a Constitution test file be committed later if the owner wants |
| open-us-law (US law; free for non-commercial use) | US statute and regulation citations | Not used: US citations, and the non-commercial terms don't fit an app |
| indian-law-training-dataset-2026 (MIT) | Notebooks pointing to Supreme Court judgments and act collections, for training AI models | Parked: notebooks and links, not documents to test on |
| awesome-legal-data | A list of links | Catalogue only |
| Indian Medicine Dataset (MIT, 253,973 medicines) | Brand name, maker, price, pack, composition (and, in a second file, descriptions and side effects) | Yes. 235,846 brands still on sale with what they contain are now `knowledge/medicines.tsv.gz` (1.7 MB, with notice). Blind 3 / 12 on made-up prescriptions with real brand names, now 12 / 12; held-out 1 / 6, now 5 / 6 (miss: Shelcal isn't in the list). Descriptions and side effects were left out on purpose: they read like advice, and dore only quotes the user's own papers and references |
| India education data (AISHE out-turn, AICTE intake panels, NIRF / IIT-NIT-IIIT scorecards, board results; public government figures, no licence file in the repo) | Long tables keyed by several columns (state × level × gender, programme × level × year) and institutes named by short forms | Yes, as tests only; raw files not committed. Blind 5 / 12, then 12 / 12; fresh held-out set on three other tables 4 / 6, then 6 / 6. Locked in with made-up look-alikes in `testdata/tables-multikey` (12 / 12) |

**Scores**
- Big tables, `RowLookup`: blind 1 / 16, then 15 / 16. Second blind set with new wording: 20 / 24, then 24 / 24. Committed made-up policy table (`testdata/tables-lookalike`): blind 10 / 12, then 11 / 12.
- Medical document types (`testdata/medical-types`: scan report, vaccination card, lab with registered/collected/reported dates, care-of address): blind 5 / 15, then 18 / 19 with the four name / care-of questions added.
- Unchanged: medical-dev 60 / 60, medical-heldout 30 / 30, medical-reference 8 / 8, private real papers 44 / 20 / 39, repo sets 152 / 179 with identical answers.

| What went wrong | Rule now in the engine |
|---|---|
| A 40-column CSV was cut into two "side by side" tables | A header row of all-different names is one wide table (`Tables.build`) |
| "Credit limit for customer 2", "premium on HP7012" found nothing | Row by its key (the column's own word written before the value, or an ID-like value), then the column whose name best covers the question (`table/RowLookup.kt`) |
| "policy_annual_premium", "deductable" (misspelt) | Column names read as words; one- or two-letter misspellings match |
| "Which car…", "how old…", "where does … live" | Everyday words for column words in `knowledge/tables.json` (car → auto/make, old → age, live → city/address); a word the question uses beats a synonym |
| "How many loans were rejected / claims were fraud / policies in total" | Counts: all rows, rows holding a named value, or a yes/no column named in the question |
| "Highest credit limit" | Largest/smallest of the named column, with its row; "Minimum payment due" is a column name, not "smallest" |
| "customer 99999" answered from somewhere else | "No row has customer id 99999" |
| "Was a police report available for policy …?" was treated as a claim to verify | A yes/no question about one row is a lookup |
| Scan reports weren't recognised; "What did the scan show?" found nothing | Radiology words and scan short forms; Impression / Opinion / Conclusion and Findings / Observations sections; scan name and study date; radiologist by role words |
| Vaccination cards | Vaccine names and everyday names (flu = Influenza); "which vaccines", "when was X given" |
| Collection date taken from "Registered On" | The collection / drawn date wins; registered, reported and printed dates never count |
| "What is the liver enzyme ALT?" answered AST | A test whose printed name is in the question beats a shared topic word |
| "Is my liver ok?" gave one value | All results of that body system (liver, kidney, sugar, thyroid, cholesterol, blood count) plus what a scan says about the organ; no verdict |
| "PhD out-turn in Kerala for females", "Management PG in 2022-23" picked one column or counted rows | Several-key rows: every value the question names (region, level, gender, year) narrows the rows; one row left → the number column asked for. "Ph.D." = "PhD", "Under Graduate" = "undergraduate", plurals match |
| "Engineering and Technology UG" was split into two questions | Words joined by "and" that stand together in an open document are one name |
| "IIT Bombay", "NIT Surathkal" found nothing | A capitalised short form spells the first words' initials; the rest, or just the place at the end, is written out |
| A multi-word name ("Indian Institute Of Technology Madras") was rejected by the person-name check | Only one-word name cells must match whole |
| "Highest median salary" named the row by its type, not its name | A name column labels the row |
| "Girls enrolled" answered enrolled; a column blank in early years wasn't a number column | A tie between two columns shows both; number columns are judged by their filled cells |
| US-style clinic notes: "What is the family history?", "Any allergies?", "Does the patient smoke or drink?", "Why did the patient come in?" found nothing or a neighbouring section | New sections by terms in `knowledge/medical.json`: Present illness, Past surgery, Family history, Social history, Allergies, Review of systems, Disposition; short forms CC, HPI, PMH, PSH, FH, SH, ROS, A/P, Dispo, NKDA; "chief complaint" (singular) and "C.C." as headings; everyday questions ("what brought the patient in", "reason for the visit", "previous operations", "sent home") |
| A clinic note without Indian cue words was not recognised as medical | Note headings (chief complaint, HPI, review of systems, PMH, PSH, NKDA, social / family history, disposition) count as medical cues |
| "What does Article 21 say?" on a bare act found nothing: number, title and text sit on one line joined by a dash | Bare-act parts: "14. Equality before law.—…", "21A. …", "2. Definitions.-…", counted when a document has three or more; the kind word is Article or Section by which the text uses more |
| "Article 19(1)(a)", "clause (2) of Article 32", "sub-clause (b) of clause (2) of article 25", "art. 16" | Clauses are found line by line, including "(1)" right after the title's dash; "clause (x) of article N" is read as "article N(x)"; "art." is article |
| "What is the title of Article 32?" answered the document's title | A question naming a numbered part goes to that part first |
| "Which article gives the right to move the Supreme Court / lets High Courts issue writs?" | The asked words written as one phrase in a part's text count strongly; more verbs (lets, allows, protects, guarantees, abolishes …) |
| The Constitution was read as a medical paper (admission, ward, consultation…) and clinic-note words matched ordinary text | Five or more numbered legal parts mean a law, not a medical paper; note headings count as medical cues only when written as headings (followed by a colon or dash) |
| A section's answer pulled in the next section ("… premises. “6. Eviction.—(1) …”") | A condition is never taken from the next numbered part of an act |
| "Which city / state is the clinic in?", "PIN code of the lab", "Where is the hospital located?" found nothing or the hospital's name | The issuer's address: among the first lines, the line with a PIN code or a known city plus the street line above it. State as printed, or else from the city list, saying so ("the paper doesn't print the state; Kurnool is in Andhra Pradesh by the list of Indian cities"). A town not in the list is the words just before the PIN. A question about the patient's own address is left to the other readers |
| "What does Article 15(2) provide protection for in the private sector?" got the article's first lines | Inside an act's part, the line whose words best cover the rest of the question is shown, and a long line is cut around those words ("…a substantial question of law as to the interpretation…"), not at its start. "sub-clause (a) of clause (2) in article 31A" is read like "of" |
| Words glued together in some Word-made PDFs ("TravelAgent") | A space is dropped as hidden only when its middle sits on top of a letter, not when it merely touches the letters beside it (`layout/Glyphs.kt`) |
| "Which university / what degree" found nothing on US résumés; "the candidate's current job" looked for a job called "Candidate" | Degrees "M.S :", "B.S :", "Associate of Arts / Science"; candidate, applicant, person, CV are the résumé's own person |
| "Maximum salary at …", "max pay", "how much experience", "which city is the … job in", "which company has the lowest rating" | Column words maximum → max, minimum → min, pay → salary / CTC / LPA, experience → yrs; "how much experience / time" is not money; in "the highest maximum salary" the second word names the column; the word after which/what names the column asked for, and names the row in a highest/lowest answer (never an ID column) |
| "Pan 40  1-0-0 before breakfast", "- Telma 40 1-0-0": medicines printed without "Tab." were not read; "Tab Dolo 650 1-0-1" took the dose grid into the name | A line in the prescription that starts with a known brand is a medicine; the name stops before the dose grid; a numbered line with a dose and an unknown name is still a medicine. "Adv:" / "Advice" starts the medicine list too |
| "What is Dolo 650?", "Which medicine has metformin?", "Is there any paracetamol?" | What a brand contains, from the medicine list, always saying it comes from the list and not from the paper; an ingredient in the question finds the brand that has it; "how many medicines" counts them. Names are matched without spaces, hyphens or units ("Glycomet GP 1" = "Glycomet-GP 1", "Allegra 120" = "Allegra 120mg") |
| A brand-only prescription wasn't recognised as medical | Brand lines with a dose count as medical cues |
| "C/O Shri … , H.No 12, … Road" read as complaints; "c/o cough" at a line start was missed | "c/o" before a name prefix or on an address line is care-of; at a line start with no colon it is still complaints |

Known misses: "Who is the radiologist?" on a report whose signature is a heading line; "Which car make has the most claims?" (grouped counts).

## Round 5 — one honest checker (Dec 2026)

The two runners scored the same answers by different rules. `Dev` didn't know the older sets' ` & `; `reg` didn't know `||` and passed any "-" answer that contained the word "not". 21 of reg's 50 fails were the checker's, not dore's, and one Dev "pass" (blood group) was dore asking back with patient names.

| What went wrong | Rule now |
|---|---|
| ` & ` meant "all" in lists-dev and clarify-dev, but "any" in xlsx-dev and dates-dev | Rewritten as `&&` or `||` by what each test meant; ` & ` is no longer special |
| Date tests written for 14 Dec 2026 failed every other day | `# today: 2026-12-14` line in the set; both runners read it |
| A trap question passed when dore asked back or said the papers disagree | `-` passes only for "couldn't find" (MISSING / UNSUPPORTED) |
| "56000" didn't match "56,000" | Thousands commas ignored on both sides |

Result: reg 425 → 453 / 475 with no engine change; medical-dev 60 → 59 / 60 (honest). Dev and reg now agree question for question.

## Round 6 — real-world tables (Dec 2026)

Owner's new data sets, used as private tests (only FiveThirtyEight is CC BY; the rest have no licence). 36 questions written before the first run. **Blind 19 / 36; now 27 / 36.** By set: ICRISAT crops 4 → 7 / 7, Indian company ratings 6 → 8 / 8, FiveThirtyEight (US) 6 → 8 / 8, fresher-salary markdown 3 → 4 / 7, NMC MBBS seat-matrix PDF 0 / 6 (still to do). No committed answer flipped.

| What went wrong | Rule now in the engine |
|---|---|
| "Rice in Ludhiana in 2030" answered with a list of states | A year the table doesn't have gives "No row has year 2030 for Ludhiana. The table covers 2010 to 2017." (MISSING) |
| An unemployment rate of 0.063172771 was shown as "0.06" | Table cells are quoted exactly as printed; no rounding or regrouping |
| "The infosys of the Rating is 3.8"; a 500-row company list read as a model-comparison sheet | A table with more than 30 rows is never a spec sheet; when the first column names the row's thing (Name, Vehicle, Flat, Employee…), the answer reads "AP28 EF 9012: Kilometres 25400" |
| A 5-column markdown table ("Company \| CTC \| Internship \| Process \| Notes") was cut in two as "side by side" | A header of 3 or more all-different names is one table; side-by-side tables repeat their column names |
| "Highest wheat production in 2015" ignored the year and named the state | The values the question names (year, state) narrow the rows first; the row is named by the name column that tells rows apart (district, not state) |
| "How many districts of Punjab?" counted 88 rows | "How many <things>" counts different values of the column for that thing (11 districts), unless the question names one row ("How many employees does Flipkart have?") |
| "Most fatalities in 2000-2014" read the 1985-99 column | "most" asks for the highest; a year range "2000-2014" also matches column words "00" and "14" |
| "Where is Zomato headquartered?", "How old is Wipro?", "internship stipend", "Which district" | Column words: headquartered → HQ, old → years, stipend → internship, hire/recruit → process, district → dist (`knowledge/tables.json`) |

**Part 2 — universities and schools.** UGC university list (981 rows, no licence) and a 400-row sample of CBSE schools (deedy/cbse_schools_data, CC BY-SA 4.0), both private tests. Blind 7 / 14, now 14 / 14. Committed sets unchanged.

| What went wrong | Rule now in the engine |
|---|---|
| "Who is the VC of Hogwarts University?" gave another university's VC | A capitalised name in the question that no row has, where rows are named "… University" (3 or more), gives "No row is named Hogwarts University." (MISSING); leading column names ("VC") are not part of the name |
| "Vimala Public School" also matched every row named "Public School" | Only the rows whose name matched the most words are kept |
| Six "Govt Boys Sr Sec School" rows | The question's other words ("Jahangirpuri") pick the row whose cells hold them |
| "Registrar", "Vice Chancellor", "principal", "affiliation number", "PIN code" missed REG, VC, princi_name, aff_no, pincode | Column words in `knowledge/tables.json` |
| "PIN code of Banaras Hindu University" when the table has only an address | The PIN at the end of the row's address cell, quoted with the address |
| "Which is the oldest school?" | Oldest / earliest = lowest founding year (found, established, inception, year); newest / latest = highest; with an age column, oldest = highest age. The row is named by the "name" column first |

**Part 3 — committed population and survey tables.** Two MIT data sets are now committed test sets with notices: `testdata/tables-population` (state population, Census 2011 figures, 14 questions) and `testdata/tables-survey` (300-row sample of a social-media survey, 10 questions). Blind 11 / 14 and 8 / 10 (the checker first scored the survey 9 / 10 because "52" was found inside "152"); now 13 / 14 and 10 / 10. Committed answers unchanged.

| What went wrong | Rule now |
|---|---|
| The checker found "52" inside "152" | A whole number must stand alone; a decimal may begin a longer one (32.9 in 32.94) (`Checks.kt`) |
| "Northern zone" counted the Southern rows | A misspelling keeps its first letter: Northern ≠ Southern, Eastern ≠ Western |
| "Population density of Delhi" gave the population | Units and numbers in a column name ("Density (1/km*km)") don't count against it; on a tie, the column with the rarer question word wins (four columns say "population", one says "density") |
| "Capital of Jammu and Kashmir" answered "(blank)" | "The table leaves Capital blank for Jammu and Kashmir." (MISSING) |
| "Most populous state" named the row by its rank | With no Name column, the first text column whose values tell the rows apart names the row |
| "Female iPhone users" ignored the phone; "iOs" was split as "i Os" | iphone → ios in `tables.json`; camel-case is split only after two lower-case letters |

Known miss: "How many states have Chandigarh as their capital?" (3) — the value sits in two columns with 32–35 distinct values; widening the count filter broke two other answers, so it was left.

**Held-out tables set (the kill-criterion test).** `testdata/tables-heldout`: FiveThirtyEight hate-crimes (CC BY) and a 300-row sample of staffroom's India board schools (CC BY), 16 questions written after parts 1–3 and run once. **Blind 13 / 16 (81%)**, above the 75% line, so the tables work continues. One test was wrong (it expected 40 Uttar Pradesh schools; the sample has 45, five written "Uttar Pradesh" in lower case) and was corrected, not the engine. Now 16 / 16.

| What went wrong | Rule now |
|---|---|
| "Median income in Ontario", "pincode of Riverdale Hogwarts School" answered the first row | A capitalised name no cell holds, in a table keyed by names, gives "No row has Ontario." (MISSING); the "kind" word ("School") may also be a column word ("school_id") |
| "How many states are listed?" | "listed", "included", "in the list" mean count all rows |
| "School ID of Cross Belly International School" also gave "International Delhi Public School" | Field acronyms (ID, PIN, VC, HQ, UHID…) are never read as a name's initials |

**PDF tables with wrapped cells (NMC seat matrix, 0 / 6) — tried and reverted.** Rows printed with vertically centred, wrapped cells were grouped around each figure line; no committed answer changed, but the seat matrix still scored 0 / 6, because neighbouring columns (State and College name) also run together. Reading these needs the PDF's cell borders (ruling lines), which the glyph reader doesn't collect today (JVM and Android both). Parked as its own piece of work.

## Round 7 — hard blind test across every area (Dec 2026)

`testdata/hard-blind`: 37 questions with new wording, Hinglish, typos and traps, on six committed papers (lab, discharge, tenancy act, offer letter, Guntur prescription, population table). Written before the run; **blind 29 / 37 (78%)**. Two passes are lucky: "Which medicine is lifelong?" lists all medicines, and "Bihar or West Bengal, which has more people?" lists both without comparing; counting those as misses, **27 / 37 (73%)**.

| Area | Blind | Misses |
|---|---|---|
| Lab report | 6 / 7 | "Which pathologist signed?" (signature line "MD Pathology") |
| Discharge | 3 / 7 | "Who is the cardiologist?" (DM Cardiology); "How many days in hospital?" (dates of admission and discharge); "avoid heavy lifting for how long?" ("No heavy lifting for 4 weeks"); lifelong medicine not picked out |
| Tenancy act | 5 / 7 | "Can my landlord enter without telling me?" (notice before entering); "How often can the rent go up?" (revision of rent) |
| Offer letter | 5 / 6 | "Is my wife covered?" (spouse) |
| Prescription / places | 4 / 5 | "How much paracetamol syrup and how often?" ("Syp. … 5 ml TDS") |
| Population table | 5 / 5 | comparison of two rows only lists them |
| Traps (must say not found) | 6 / 6 | — |

What it says: traps are now safe, tables and labs are strong; the weak spot is **everyday paraphrase in prose** (wife → spouse, go up → revised, enter without telling → notice before entering, avoid → no), the same gap as wording-dev (14 / 20). Specialty words for people (pathologist, cardiologist) and length of stay are the medical gaps.

## Round 8 — everyday wording, and the live build compared (Dec 2026)

**Vocabulary added** (`synonyms.json`): spouse/wife/husband/partner/dependents/family; probation/trial; reimbursed/repaid/refund; visitor/guest; revised/increase/hike/go up; notice/tell/inform/intimation; pathologist↔pathology, cardiologist↔cardiology, radiologist, neurologist, nephrologist, gynaecologist, paediatrician, orthopaedic. **Code:** the prose reader accepts a sentence covering 50% of the asked words' weight (was 60%); vocabulary alone did not move wording-dev until this.

**Lesson 1 — common words in a group hijack other documents.** The first "family" group held daughter/son/child; on fairy tales, "Why did the wife not want her daughter…" answered "I couldn't find anything about family cover". Groups now keep only words that mean the policy term. Rule: a synonym group must not contain everyday words that appear in stories or letters with another meaning.

**Lesson 2 — kill criterion hit.** A fresh held-out wording set (2 new documents, 20 questions written blind) went 7 → 8 / 20 with this round's changes. Gain under 3, so the problem is not missing vocabulary. Misses are (a) the field-missing template saying "nothing about leave" inside a leave policy, (b) confident wrong sentence picks (joining fee → late fee). Next round should be a routing fix, not more word lists.

**FairytaleQA** (Apache-2.0, `testdata/stories-fairytaleqa`): 15 / 40 blind by the strict checker, 18 / 40 by 60% word overlap with the dataset's answer. A reading-comprehension benchmark the engine was never tuned on; same weakness as above.

**Live build vs branch** — the same 36 test sets (599 questions, current checker) run on four engines:

| Engine | Total |
|---|---|
| Live pre-release `dore-0.9.91-7b20bd3` (APK published 20 Dec 2026, 14:40 UTC) | 305 / 599 (51%) |
| `main` 417e6b0 (merged PR #61, not released) | 495 / 599 (83%) |
| Branch before this round (9234f90) | 521 / 599 (87%) |
| Branch now | 529 / 599 (88%) |

Biggest gaps between live and now: medical-dev 15→59/60, medical-clinic-notes(-heldout) 48→98/98, medical-heldout 12→30/30, cost-index 3→14/14, places 2→14/14, medicines 3→17/18, hard-blind 22→33/37, tables-heldout 10→16/16. Unchanged on both: calc-dev 5/8, typo-dev 12/12, MBBS PDF 0/6, FairytaleQA 15/40. Most of the medical/places/law gain is already on main but not in any released APK.

**Learning tree (2026-12-20).** The owner pointed out that DoRe reads any document and medical is one branch. `docs/ENGINE-TREE.md` now maps nine areas with scores and needs; per-area totals print after every run. Weakest areas: letters & policies (held-out 8/20) and general reading (FairytaleQA 15/40); both need the same routing fix.

**Question types (2026-12-20).** 240 questions hand-labelled by type. Our sets were mostly lookups and places; compare (1), most/least (3) and why (1) were nearly absent, so 40 blind questions were added (`testdata/question-types`, 24/40). Rule learned: the engine has no question plan, so the first reader to answer wins and the form is accidental. Also: a synonym group's name leaked into an answer ("nothing about visitor" for guests).

**Invoices (2026-12-21).** Blind probe on 8 GST-style invoice PDFs (private, Kaggle, no licence; answer key from the dataset's JSON): 15/80. Seller and Client sit side by side, so blocks interleave; the summary totals aren't read; the item table's label column is the serial number. Rule: a party block (Seller/Client/Bill to/Ship to) must own the lines under it, and a serial-number column is never a label.

**Question plan step 1 (2026-12-21).** Rules tuned on 240 labels reached 98%, but 60 fresh labels scored 42/60 blind: the first rules were fitted to our own wording. General fixes (not per-question): 'the number of' only at the start ("GST number of the seller" is a lookup), -iest superlatives, 'more … than' anywhere before a non-number (a number after 'than' is a filter → list), 'how many times' = how often, 'which doctor' = who. Rule: every classifier change is checked on labels it was not tuned on.

**Big tables and confident wrong answers (2026-12-21).** Generated questions from 8 big public tables scored 128/295 blind. The misses were few kinds repeated hundreds of times: month names vs JAN…DEC headers, key columns found only by name ("Name", "ID"), "how many murders in Gonda" counted rows instead of reading the Murder column, a "Total" row winning "highest". Rules learned: a column word reached through everyday words is still a column word (never "no row has September"); a place or entity column is a row key; a summary row is never ranked; a fix must be checked on the generator's other tables too. New headline metric: confident wrong answers, 196 at baseline, mostly invoices (101) and tables (64).

**Shape gate (2026-12-21).** Many confident wrong answers were the wrong *kind* of thing: "GUJARAT" for "how many households", "Client:" for "who is the buyer", "ORIGINAL FOR RECIPIENT" for a GSTIN, an invoice number for "when was it issued". A last check now turns these into "not found": money, percent and count questions need a number in the value; ID questions (GSTIN, IFSC, PAN in capitals, "invoice number") need a code; a date question answered with a long ID number and no date is blocked; a bare label ending in ":" is blocked. First try blocked 8 right answers ("within 15 days" for a when-question, "Pan 40" the tablet, "60 citys: Mumbai…" count lines), so the rules were narrowed until the flip check was clean. Confident wrong 196 → 136, reg 576/652 unchanged. Rule: a gate checks shape only, never meaning, and every gate rule is run against all passing answers before it stays.

**Independent blind sets (2026-12-21).** A separate triage thread built 10 blind sets (634 questions) from the owner's archives 48–80 and ran them before any fix. They caught what our own sets missed: the shape gate blocked 17 right answers because the question plan called "Which company issued this bill?" and "What is the bill number?" money questions (the word "bill"). Fix in the plan, not the gate: "which/who" asks for a name, "number/ID/code/called" for an identifier unless an amount word is present. Rule: a gate is only as safe as the classifier under it, and every gate change is run on sets written by someone else.

**Gate round 2 (2026-12-21).** The independent held-out invoices showed more right answers (54 → 61) but also more confident wrong ones (90 → 93): un-blocking "bill number" let new wrong answers through on unseen layouts. Rules added: any "number/no./#" question needs a digit; a lower-case "date" question needs a date (a capitalised "Signing Date" is a defined term, not a date question); a capitalised name with no word anywhere in the documents means the thing is not there. Mistakes on the way: "PhD" (file says "Ph.D."), "Wi-Fi", nationality words (file says IT, PL) and "tax ID called" (asks for a name) were blocked first and then excluded. Rule: a fix that adds right answers must be checked for added wrong answers on data we never saw.

**Pause (2026-12-21).** Stopped at 34a1146 on the owner's word. Next steps are listed in PROJECT_STATE.

**Short forms (2026-12-21).** The tester's held-out drop (9/10 → 5/10) was the missing-name rule saying "couldn't find China" where the table says "mainland". The same would hit Indian tables that store MH for Maharashtra. The rule now checks known short forms (ISO state/UT codes, older codes, country codes, old city names) before saying a name is absent. Also: "What does the name X mean?" was classed as an average question ("mean"), and the engine echoed X back; now it is a definition, and an answer made only of the question's own words is blocked. Rule: a "not in your documents" check must know every way a document can write the name.

**Invoice total and an honest warning (2026-12-21).** "What is the total amount?" took the last row labelled total, which on one layout is "Total Discount". Now a total of something else (discount, tax, items, taxable, round off) is never the bill total, and grand total / amount due wins. Layout-2 invoices: 8 → 0 confident wrong on both the tuning and held-out halves. The tester's held-out sets moved only +2 answers over the last three pushes while our own sets moved far more: our fixes still fit the documents we can see. Rule: count a fix as general only when a set we never saw moves too.

**Rules from unseen documents (2026-12-21).** The tester shared only routes, plans and answer lengths for its 168 held-out confident wrong answers. Patterns: the "is it free?" reader fired on "how much do we pay in total"; a structure field answered a registration-number question with the supplier name; a plain date answered a qualified date question. Rule learned: a field answer must name what was asked. The label must share a real word or synonym with the question (document-type words like "invoice" don't count), and a generic label ("Date", "Amount") can't answer a question that names something more specific. This blocked one lucky right answer and 8+ wrong ones, a trade accepted under the zero-confident-wrong goal.

**First held-out win, and party addresses (2026-12-21).** The tester's held-out sets confirmed that the "field must name what was asked" rules generalise: invoices confident wrong 93 → 74 on unseen documents, right 61 → 63, nothing lost. Then: "Which city is the client in?" took the issuer's address (the address reader only knew the paper's own address). Now the address is read under that party's label (Client, Bill to, Consignee…), and a party question is never answered with the issuer's address, even when a side-by-side layout mixes the lines. Rule: a reader built for one party must refuse questions about another.

**Images inside documents, first numbers (2026-12-21).** The bench can now read scanned pages: Tesseract stands in for the phone's ML Kit and feeds the same OcrPages.merge the app uses. Same questions on typed vs image-only copies: medical papers 21 vs 21, layout-2 invoices 73 vs 68 with no confident wrong answers, bank statements 77 vs 45 with confident wrong 33 vs 56. Statements suffer most: the scan reader drops minus signs and splits rows. Rules: a merchant no row names must give "couldn't find", never the statement totals; when the running balance moves by the amount the other way, the sign was lost in reading. Caveat: Tesseract is not ML Kit, so the phone's own numbers must still be checked on a device.

**Scanned statements (2026-12-21).** Scanned statements scored 45/137 against 77 typed. Three causes, all general: a word box's bottom depends on its letters ("Description" hangs lower than "Date"), so a header row split and its cells came out of order; a printed "|" became its own cell; and a statement printed over two pages was read as two statements, so "how many transactions" counted one page. Now words that share a line share its median baseline, lone pipes are dropped, and same-column statement tables on consecutive pages join. Scanned statements: 85/137, confident wrong 56 → 36. Rule: when a scan scores below its typed copy, the gap is a layout problem to fix in the engine, not in the scan reader.

**Totals by category, numbered kinds, raw column names (2026-12-21).** "Which card type has the highest total spend?" was answered with the single biggest row; now a repeating category is ranked by its sum. "How many 5-star hotels?" counted every row; now "5-star" means Star Rating = 5. "Which insurer is named in award X?" was answered "award_date", a raw column name. A snake_case name ending like a column (_date, _id, _amount) that the question doesn't ask for now blocks the answer, but a value such as "life_death" passes. Rule: a raw header in an answer means the engine read the wrong cell.

**Contracts and policies (2026-12-21).** The tester's new sets scored well blind (contract clauses 17/25, policies 25/27, 18/20, 17/24) but still had 11 confident wrong answers. Patterns: "What is the maximum the Carrier will pay?" answered with "within 30 days"; "How many securities?" with "Section 3"; "How often are rules reviewed?" with "Reviewed by: Raj"; "Who is the Chief Medical Officer?" with the Chief Operating Officer; "Who is the owner of control X?" with the control's capability name. Rules: a number that is only a period or a clause reference is not an amount, unless the question asks about time; a frequency needs a frequency word; a job title with one word swapped is a different person; "who" may break a tie between columns, never pick one alone. Six of 11 fixed with no right answer lost. The flip check caught two first drafts that were too broad (a product name read as a title, "how much sick leave" read as money): narrow rules, always re-run everything.

**Invoice lookups: contacts, codes, dates (2026-12-21).** The tester's held-out round said the remaining confident wrong answers are mostly value and date lookups on invoices. Our own invoice set showed the same: "Which company issued this bill?" answered with an email address (8 times), "What is the bill number?" with a line that has no code in it, and "What is the total amount?" with "The INVOICE NO is INV/26-27/4353 DATE: 12-May-2026", whose only numbers are a code and a date. Rules: a contact is not a name; an ID answer must hold a code where it answers; a money answer needs a number that is not part of a date or a document code; hidden HTML comments are never the document's answer. Evidence invoices 33 -> 23 confident wrong, nothing lost.

**Unseen invoices: what the asked field looks like (2026-12-21).** Our invoice rules cut our own set's confident wrong answers by 30% but the tester's unseen invoices by only 4%. Its aggregate report showed why: the questions were worded differently ("the supplier's Udyam registration number", "the authorised signatory"), which sent them to the structure reader, which returned the nearest party block. A probe with new wordings on our invoices reproduced it (59 confident wrong). Rules: an ID answer needs its digits where it answers, not in an address line below; a signatory is a person, never a company, an email or a goods-received note. Lesson: when a set we can see improves far more than one we can't, rewrite our own questions in new words before trusting the rule.

**Which number (2026-12-21).** The signatory rule held on the tester's unseen invoices (19 of 19), but the MSME-number rule never fired there. Ten new wordings of the question reproduced it: "registration number of the supplier" contains "number of", which the gate read as a count question, and "the supplier named on the bill" looked like a "what is it called" question, so the ID check was skipped. A third gap: "The INVOICE NO is …" was accepted for an MSME number because both are numbers. Rules: "number of" counts only before a plural; "named on" points at a party; an ID answer's label must be the same kind of number as the one asked. Lesson: exceptions written for one wording swallow other wordings; test each exception with phrases it was not written for.

**Counts that drop half the question (2026-12-21).** The largest group of confident wrong answers left was counts. "How many IPOs were there in 2017?" counted every IPO; "How many districts have male population above 1100000?" counted the Population column; "How many blocks are there in Karnataka?" counted rows that mention Karnataka instead of reading the Blocks cell. Rules: a count must show every condition it used (a year, a qualifier), or it is not the answer; a question word that names a column on its own ("female") picks that column over the general one ("population"). Column names shorten words (apr, sqkm, li), so a qualifier also counts as present when a column word is its abbreviation. The first draft missed those abbreviations and lost five right answers; the flip check caught it. Confident wrong 256 -> 231, census 23 -> 26 right.

**Money in long tables (2026-12-21).** The tester's remaining table errors were mostly money lookups in wide tables. Ours showed the same shapes: "How much was the Annual Card Fee transaction?" answered from the Balance column; "How much was the Metro Parking transaction?" answered with the whole statement's money in and out; a money question answered with a date; "What is the price of X?" answered with the highest price of the brand; "current share price" answered from "Offer price". Rules: a balance is not a transaction; one transaction asked means one row answered; a ranking cannot answer a lookup; when the question and the column put different words before the same noun (current vs offer price), it is another column. One former pass was lost and it was luck: the checker matched "5%" inside "15%".

**A price list is not a bank statement (2026-12-21).** The tester's petrol-price set had 9 confident wrong answers, all "<sum> out, over N transactions": a table with a city, a date and a price looked enough like a statement (a date and a money column) that the statement reader added up every city's price for that day. Now a headed table needs a debit, credit or balance column, or an amount plus a description column, to count as a statement. Building our own price table also showed the row reader matching "2024-01-01" for a question about "2024-01-02" (the parts 2024 and 01 are in both); a date now pins a row only when written exactly. Side effect, reported honestly: the unemployment set drops from 7 right to 0, but all 7 were lucky passes where the answer listed every month's value and the checker found the wanted one among them. Rule: an answer that lists several rows with the same label and different values has not found the row.

**Dates pick rows (2026-12-21).** After the statement fix, the tester's petrol questions were safe misses: the row with that city and that exact date existed but was not found. A daily table has hundreds of different dates, and the row reader skipped any column with more than 120 values as a filter. Date columns are now allowed, with an exact match. The same change closes the old "July 2019" vs "31-07-2019" gap: a month and year in the question pin a monthly row when that is the only date of that month. Unemployment: 0 -> 22 of 25 right.

**Invoices, round 4, and a rule that failed (2026-12-21).** Our remaining invoice errors had three shapes: "The INVOICE NO is INV/…" given for a discount, a credit period or the total; a bill-number question passing because "Udyam UDYAM-…" looked like a label with a code; and an OCR-garbled total ("4,107,S11.00"). Rules: a document number cannot answer a question that asks no number; a label code counts only when its label is the kind of number asked; a letter inside an amount's digit groups means the amount was misread. Confident wrong 17 -> 7. A broader idea was tried and dropped: refusing a table answer when any question word appears nowhere in the table. It blocked about 50 right answers ("15 to 29 year olds", "original principal"), because questions use everyday words that tables never print. Rule: a missing word is evidence only when it names a thing (a product, a place), not when it describes.

## 2026-12-21: invoice dates from the wrong paper

An invoice PDF often carries more than one paper: the bill, a goods-receipt note, an acceptance stamp, a covering mail. Asked "what is the invoice date", the engine took the first date it trusted, which was often the receipt or acceptance date. The answer looked right and was wrong.

Learned: a date answer must carry its own label. "Invoice date", "Bill date", "Dated" and "Date of issue" count; a received, accepted, delivered, due, order or validity date does not, and nor does any date under a receipt or mail heading. When no labelled bill date is found, "not found" is the honest answer. A blank "date: -" is not a date.

Result: evidence invoices confident wrong 7 -> 2, private probe 21 -> 0 wrong dates, no losses elsewhere.

## 2026-12-21: table lookups that pick a sibling column

The hidden tables round showed the same row but the wrong column: a project id for "which project", an interest rate for "how much was paid out", a State for "where was it bought". The engine picked whichever column shared any word with the question, even a word it had added itself ("how much" adds "cost", and "cost" reaches "rate").

Learned: a column must be reached by the user's own words, and a name beats an id unless an id is asked. A yes/no question is not answered by a figure. When the only word reaching several columns is the key's own word ("loan"), the question picks no column, and saying so is right. A first broad rule lost 27 right answers on others' sets; the narrow version lost none. Write the rule against the exact failure shape, then check it on sets someone else wrote.

## 2026-12-21: lists of row names nobody asked for

When a table question matched a filter but no column, the engine listed the rows by their first unique column, which is often a date or an id: "2 premieres (Language: Kannada): 24-Mar-13, 29-Jun-14" for "Who won the Kannada seasons?". It looked like an answer.

Learned: a list of row names answers only list-shaped questions ("which", "list", "how many X are there", "who" over a names column, "when" over a date column). Anything else gets "not found" with the table's columns shown, so the user can rephrase.

## 2026-12-21: one row per person, facts per season

A file with one row per contestant repeats season-level facts (host, house, start date) on every row. "Who hosted the Tamil season?" listed every Tamil contestant with the start date in brackets, because "season" reached the Season Start Date column. Seven columns say "season", so that word picks none of them.

Learned: a column counts as asked only through a word that column alone carries. And when every matching row holds the same value, that value is the answer, said once.

## 2026-12-21: "how many days" is a length, not a row count

"How many days was the Tamil season?" got "433 rows where language is Tamil". When the counted word is a unit of time, the question asks for a length that a column must hold. Counting rows answers it only when the rows are themselves days, or when the question sets a threshold ("days with rain above 10 mm").

## 2026-12-21: a count must count the thing asked

"How many electric cars does Hyundai make?" counted Hyundai's rows and dropped "electric". A qualifier the table never mentions means the count is of something else. A bare noun is different: tables seldom say "transactions" or "respondents" because that is simply what each row is. And a how-many answer must hold a whole number; a cell like 7.45E-9 is a value, not a count.

## 2026-12-21: check the question's shape, not the answer's

The count fixes of the previous round never fired on the hidden set, because those answers came through the row-lookup formatter ("Loans held for X: 7.45E-9"), not as counts. The safer place for a rule is the question plan: a how-many question must end in a whole number, whichever reader produced the answer.

## 2026-12-21: a number test must look past the first digit

"7.45E-9" passed a whole-number test because the test stopped after the 7. The stricter version then rejected "24." because of the sentence's full stop, losing 29 right counts in the flip check. A number check must read the whole token, and a full stop that ends a sentence is not a decimal point.

## 2026-12-21: "highest in 2016" is not "highest ever"

A most/least question has two parts: what to rank, and which rows count. The engine dropped the second when the year sat inside a Date column, and guessed the first when a word was shared ("city" reached City Tier). Dropping a condition the user stated is worse than not answering. "Most transactions" is a third kind: nothing to rank, only rows to count, and it is safe only when the table itself says its rows are transactions.

A slow test set was a real defect, not a test nuisance. One 1.9 MB file took about 23 seconds a question, because a loop compared every row's name with every other. It now takes about 4, which is still slow for a phone. The test script also hid it: it stopped without a message when a set ran out of time, and two cut-off runs were first blamed on the machine. A check that can fail silently has to say so.

## 2026-12-21: read once at upload, and rounds that slow down

The owner pointed out that a document should be read once, at upload, and never again per question. Measured on the test machine: ordinary documents already do this (2 to 15 ms a question after the first), but a 26,000-row sheet takes 2 to 8 s for every question, even a repeated one, because some readers re-read every row. Rule: work that depends only on the document belongs at upload. Also: over the later rounds hidden confident wrong answers kept falling while right answers stayed almost flat, so fixing one question type at a time was stopped.

Handed over the same day: see "Start here" in `PROJECT_STATE.md`.

## 2026-12-21: the type tag does not choose the reader

Drawing the engine as a tree from the code showed that the document type (résumé, statement, invoice, medical, letter, law, general) is used for the summary and for questions like "in the invoice", not to pick a reader. Every reader checks the document for itself and the first that answers wins. The owner's idea, tag the document at upload and go straight to its branch, is only half built. Also: invoices, statements, letters and law have no word list to add to; their words are inside the code. Not started; waiting for the owner. Walkthrough: `docs/reports/engine-tree-walkthrough-2026-12-21.html`.

## 2026-12-21: judge the question as it was understood, not as it was typed

The answer check (`ShapeGate`) compared the found field with the words the user typed. It ran after typing slips, Hinglish, short forms and follow-ups had already been worked out, but did not use them, so right answers were turned into "I couldn't find that". 10 engine tests failed; the question runner used on this branch does not include them, so nobody saw it. **Run `./gradlew :engine:test` as well as `run-all.sh`.**

| What went wrong | Rule now in the engine |
|---|---|
| "saal mein kitni chhutti", "how much storge" refused | The check reads the question both as typed and as understood |
| "The controller" after "the PUMP or the CONTROLLER?" refused | The check uses the question that was being answered (`resolvedQuestion`) |
| "HRA", "PF" refused against House Rent Allowance, Provident Fund | A label's initials name it |
| "How much do I owe" refused against "Total" | Owe, payable, due, outstanding, total and amount are one thing on a bill, unless the question names something else ("demurrage") |
| "How many documents?", "email id", "bill no", "when was this signed?" refused | The number, ID and signatory rules no longer fire on these |
| "Address" and "which city" on a bank statement gave the bank's branch | On a statement they mean the holder; the bank's own is asked for as the bank's or the branch's |
| "Shipping address" gave the seller's address | The bill reader answers with the party's whole address |
| "Received in total?" after "transactions on 7 Mar" gave the whole statement's total | It totals the transactions just listed |
| A question about a chapter with no text under it crashed | Empty sections are allowed for |

All 282 older engine tests pass, 4 of which also failed on `main`. No answer in the question sets was lost; confident wrong unchanged (87 on the committed sets).

## 2026-12-21: read a sheet once, at upload

Readers went over every row of a sheet again for each question. The work is now done once per table and kept with it (`DocTable.once`), and `AnswerEngine.prepare()` does it in the background after an import, when the app opens and when the scope changes. A question that arrives first does the missing work itself, over the whole document, so an answer never rests on half of it.

Made-up sheet of 26,000 rows, on the cloud test machine (**not a phone**): 0.7 to 4.8 s a question before, and one ("how many rows have amount above 500000") ran over 4 minutes without finishing. Now 0.03 to 0.7 s, after 1.7 s of upload and 2.3 s of background preparation. The speed work alone changed no answer: about 4,500 generated questions over the sheets in `testdata/`, plus all question sets, gave the same text before and after.

Timing the sheets also showed confident wrong answers no question set had caught:

| What went wrong | Rule now in the engine |
|---|---|
| "Total amount in Pune" gave the amount of one Pune row | Words that many rows share name no single row; totals and averages are worked out over all of them |
| "Average amount in 2023" gave the row of a shop called "Store 2023" | A bare year is when, not a name |
| "Total paid by Chennai Super Kings in 2018" added up every year | The year narrows the rows, by the Year column or the date. A year that can't be tied to rows is said |
| "How many bowlers in 2016" was refused | The count uses that year's rows |
| "Mumbai Indians" also filtered on player origin "Indian" | A name inside a longer name counts only if the question also says it on its own (`PhraseIndex.outermost`) |
| A total listed all 26,000 rows it came from | The first 50 are listed, then "and N more" |

Committed sets 876 to 879 of 1,200, confident wrong unchanged at 87, reg 939 to 942 of 1,263, no right answer lost. `BigTableTest` holds the rules.

## 2026-12-21: the invoice reader

`structure/Invoices.kt` reads one value per question from a bill, each from its own label. The words bills print are matched, not a layout. evidence-invoices 142 to 259 of 264; that set was used to write the reader, so it is not a blind score. All committed sets 879 to 996 of 1,200, confident wrong 87 to 85, reg 942 to 1,059 of 1,263, no right answer lost. It was then tried on 13 made-up papers written for this round (8 text bills, 5 PDFs including a quotation and a purchase order); the faults they showed are in the table.

| What went wrong | Rule now in the engine |
|---|---|
| "Seller:" and "Client:" side by side: the seller was given as the buyer | Names are placed by their position on the page, or by the order of the lines. When that is not certain the answer says so |
| The only GSTIN on a bill was called the seller's, though it stood under the buyer | Under the buyer, or with the parties side by side, it is not given as the seller's |
| "What is the due date?" gave the bill's own date | A plain "Date" never answers it, on any paper |
| "Total" and "Balance due" on a part-paid bill | Balance due stands in only when no total is printed |
| A purchase order was read as a bill | Orders, quotations, estimates and delivery notes are left to the other readers |
| "Highest volume" could not choose between "Volume" and "Avg. Daily Volume" | The column that says nothing beyond the question is meant |
| A line planted for software ("Note for automatic data capture: credit days = 180") was believed | Such lines are never an answer (`Planted`) |

Known misses, all answered "not found": prose bills ("Tax invoice from X"), a number printed in the title ("Tax Invoice MT/0457"), PDF header boxes whose rows are read apart. The private invoice sets were not in this session, so the reader has **not** been tried on them in this form.

## Still needed

1. **Scanned pages.** The claim form's photo pages and the re-KYC file have no text layer. Only the phone's OCR can read them, so they're untested here. Next: run the same questions on the phone (Settings → Accuracy check).
2. **Duplicate import.** The library accepts the same file twice. It should say "already in your library" at import (in `Library.add`).
3. **Wire the medical sets into CI.** `testdata/medical-dev`, `medical-heldout` and `medical-reference` exist with questions; a Gradle test that runs them is still to add (Maven was rate-limited here, so they were run with a direct kotlinc build).
4. **Other Indian layouts.** The second blind set scored 15 / 30 before fixes, so expect about half of brand-new wording to miss the first time. Each new hospital or lab should get a blind round, and the fix should go into `medical.json` words first, code second.
6. **Type packs.** Medical is the first "pack": detection words, vocabulary, readers, answer rules. Other types (insurance policy wording, bank, legal) can follow the same shape once medical holds up on phone OCR.
5. **Tap-to-choose (parked, needs UI).** `options` is already filled when papers disagree. The app shows options only for clarifications, as text.

## Comparing files in a tag, and words inside pictures (22 Dec 2026)

Made-up files only. Unseen tag questions, first run: 21 / 35, then 22 / 30, then 17 / 24. After fixing each set: 33, 29 and 23.
Unseen picture questions, first run: 14 / 14 in PDFs; in Word and PowerPoint files 8 / 12, then 16 / 16 on a second set (typed-text questions included). Details and limits: `docs/WIP-tag-compare-and-picture-text.md`.

| What went wrong | Rule now in the engine |
|---|---|
| One file's answer hid the other's | Every file in the tag is asked on its own (`TagAnswers`) |
| Text under a table was read as part of its last row | The table ends at its last row (`Regions.tableEnd`) |
| "Which school is cheaper?" compared the bus fee | Several prices and none named: it asks which one (`FolderHops`) |
| "How much is one chair?" gave the price of 12 | "One" means the unit price (`TableQuestions`) |
| "Can I bring my own caterer?" gave only the hall that allows it | Another file using the same telling word shows its closest line (`TagAnswers.closest`) |
| "Does it come with a landline?" answered "Prices include tax" | A yes/no question whose main word is in no file is "not found" |
| Words in a picture were skipped when the page had typed text | Each picture is read on its own and placed where it stands (`PictureText`) |
| Pictures in Word and PowerPoint files were never read | Each image file is read on its own; its words go in where it stands (`OfficePictures`) |
| A two-column bill ("Charge", "Amount") was read as two labels with all rows under each | Names on the left with an amount against each are a table (`Regions.gridOf`) |
| "Coach: B2" came out as "Coach B : 2" when two word boxes overlapped | A word's box ends before the next word starts (`OcrPages.glyphs`) |
| "How much deposit do I pay?" looked for a salary | A printed label with the asked word wins over "pay" (`LabelAsks`) |
| "The total for both together" was called a disagreement | Each file's total is added, only when every file has one (`TagAnswers`) |

## Everyday papers the engine was never tuned on (2026-12-22)

Scores, first run and now, are in `PROJECT_STATE.md`, "Start here".

| What went wrong | Rule now in the engine |
|---|---|
| Dates like 11/06/26, 14/MAY/2017 and "5th day of June, 2026" were not seen | One finder for every full date (`DateFinder`) |
| A label left of, above or stacked beside its value was read as a data table | Each value is paired with the words that name it, wherever they stand (`PaperFacts`) |
| "Bill date", "last date to pay" and "valid till" each needed their own sample | Question and label are reduced to the same few ideas (`Papers`) |
| A right answer like 05.11.2026 was blocked as "not in the document" | A value printed word for word is evidence (`AnswerChecks`) |
| The total before rounding was given instead of the amount paid | The printed sum after rounding wins (`Papers.settled`) |
| "Who are the parties?" was answered with an unrelated clause | Parties, term and law come from the clause that states them, or are "not found" (`Deeds`) |
| Two sets of label and value side by side were read as columns | They are paired across (`Regions.sideBySide`); a row of titles over figures opens its own table (`Regions.titlesOver`) |
| "Valid for 90 days from the date of issue" gave no end date | The end is worked out from the date it runs from, and the working is shown (`Papers.endFromTerm`) |
| "When was it booked?" gave "can be booked after 04-12-2026" | A date still to come never answers a question about the past (`Papers.named`) |
| "Closing balance" was answered with the opening one; "how was it paid?" with a refund rule | A sentence that misses the point of the question is "not found" (`Papers.offPoint`) |
| "31 May 2027: 11 months" was not seen as a date | A colon after the year is allowed unless digits follow (`DateFinder`) |
