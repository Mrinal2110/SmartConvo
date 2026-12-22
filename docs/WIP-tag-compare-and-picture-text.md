# Work in progress: comparing files in a tag, and words inside pictures

**Not finished. Do not merge or release yet.** **Paused on 22 Dec 2026 at the owner's request.** Stopped right after the first run of the blind set below; the next step is its "WRONG, fix first" items, then part 2. Engine only; no app screen is changed. All test files are made up.
Two gaps are being closed:

1. Chat with a tag must use every file in the tag and say which file, page and line each part came from.
2. Words inside a picture are not read when the same page also has typed text.

## 1. Comparing files in a tag: works, not finished

Found: a tag was read as one big document, so one file's answer could hide another's. Of 34 questions written first,
21 failed.

What now happens (`qa/TagAnswers.kt`, called from `AnswerEngine.ask` when the chat has two or more files in scope):
- The question goes to every file that has its words (at most 20, and it says so if there were more), each on its own.
- Several answers: one line per file, and the first citation of each file comes first. A file without an answer is named.
- "Difference in rent", "which is higher", "compare these files" are worked out from the per-file answers.
- A question that names one file gets only that file. "And the deposit?" stays with it.

Other engine rules added on the way:
- `structure/Agreements.kt`: owner, tenant, rent, deposit, maintenance, term and notice of rent agreements written in sentences.
- `library/FolderLinks.kt`: a tag links agreements that name the same owner or tenant.
- `layout/Regions.kt`: a short table (2 or 3 rows under a header) was read as labels over values, which ran its amounts together. It's a table now.
- `qa/FolderHops.kt`: a clause number ("2.") is no longer taken for the value.
- `qa/AnswerEngine.kt`: of several matching section titles, the one with most of the question's words is used ("Parental leave", not "Sick leave").
- `qa/AnswerChecks.kt`: "how much notice" is a length of time, not money.

Scores (each question is asked with the files added in both orders):

| Set | First run | Now |
|---|---|---|
| `testdata/tag-compare` (34) | 13 | 34 |
| `testdata/tag-compare-heldout` (28), written before its first run | 17 | 28 |
| `testdata/tag-compare-blind` (35), written before its first run | 21 | 21, **not worked on yet** |

`TagCompareTest` therefore fails on the blind set. Run it with `./gradlew :engine:test --tests '*TagCompareTest' -Psmartconvo.showTestOutput`.
The rest of the engine suite passed (300 tests, 6 skipped) shortly before the last small edits; run it again.

### Left to do
- The blind set's failures:
  - WRONG, fix first: "how much is one waiting chair" gives the row's amount for 12, not the unit price; "who is the landlord" gives the rent line when the role is in brackets ("Farida Khan (Landlord)").
  - "What about the other one?" after a question on one file stays with the first file.
  - "Compare the two payslips" says there are no differences, because it only looks at labels above the table.
  - Net pay on a payslip is not found ("Net pay: Rs …" after a table); look at how that page is laid out first.
  - Not found or asks back: who delivers fastest, delivery time for one firm, how long a quote is valid, "can I keep a pet", "up to what age can I join", "which plan covers more", "are these two files linked?".
- Citations for PDFs give page and paragraph, not line. Plan: set `lineStart`/`lineEnd` in `DocumentLayout.add()`. Files already imported get line numbers only after importing again.
- Speed with a 20-file tag, and memory of the per-file indexes, are not measured.

## 2. Words inside pictures: not started, planned

Cause (read in the code, not yet reproduced): `app/.../ocr/PageOcr.kt` only reads pages that `OcrPages.needsOcr` picks, which are those with fewer
than 20 typed characters. A page with typed text and a picture is skipped, so the picture's words never reach the chat.

Plan:
- Reproduce it with a made-up PDF that has typed text and a picture with words (`suite/TesseractPdf.kt` stands in for the phone's reader).
- Note each picture's place while reading the glyphs (`PageGlyphs`; app `PdfBoxTextSource`, test `JvmPdfGlyphs`). Skip tiny icons and scans that already have hidden text; read a repeated logo once; join touching strips.
- Read only the picture's part of the page, not the whole page, to save memory on phones. Use the existing background step.
- Drop words that overlap typed words. Add the rest as blocks of their own at the picture's place, marked as read from a picture. Typed text stays as it is.
- Limit the number of pictures, and say so when some are left unread.
- Needs one change in `AppViewModel` (~`scanLater`): also start the background read when pages have unread pictures. Agree this with the app build work.
- Not covered: PDFs over 300 pages, and pictures in Word and PowerPoint files (to be decided).

## Not checked
Nothing here has been run on a phone, and the app has not been compiled with these changes.
