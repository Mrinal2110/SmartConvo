# Comparing files in a tag, and words inside pictures

**State on 22 Dec 2026:** both parts work in the tests and can be combined with the app build. They have not been run on a phone.
Picture reading does nothing on a phone until the changes under "What the app must add" is in. All test files are made up.

## 1. Comparing files in a tag

Before, a tag was read as one big document, so one file's answer could hide another's. Now (`qa/TagAnswers.kt`):
- The question goes to every file that has its words (at most 20, and it says so if there were more).
- One line per file. `citations` hold the first source of each file first, with page, paragraph and line. A file without an answer is named.
- "Difference in rent", "which is higher", "compare these files" are worked out from the per-file answers. With several prices it asks which one.
- A question that names one file gets that file. "And the deposit?" stays with it; "what about the other one?" moves on.
- If only one file matches but another uses the question's telling word, that file's closest line is shown too.
- Files are linked when they share a person, company or reference (`library/FolderLinks.kt`). "Are these linked?" is answered.
- Line numbers in PDFs exist only for files imported after this change.

Scores. "First run" is the honest number; "now" is after fixing what that set showed, so it doesn't predict new files.

| Set | Questions | First run | Now |
|---|---|---|---|
| `tag-compare` | 34 | 13 | 34 |
| `tag-compare-heldout` | 28 | 17 | 28 |
| `tag-compare-blind` | 35 | 21 | 33 |
| `tag-compare-blind2` | 30 | 22 (3 wrong answers) | 29 |
| `tag-compare-blind3` | 24 | 17 (2 wrong answers) | 23 |

A separate check with 24 other questions (22 Dec, other made-up files) got 17 right, 1 asked back and 6 failed, none with a wrong amount.
Five of the 6 are fixed; `tag-compare-meals` (13) keeps them, 11 pass. Not blind. Still not found: "which one delivers on Sunday", "how much do I pay".

Two expected answers were changed after the first run: "which school is cheaper" (blind2) now expects a question back, because the
files give several prices; "energy charge in July" (blind3) accepts both months, each named.

Known misses, all "not found" or a question back: which plan covers more, can I keep a pet, how early must I cancel, where does Neel live.
**Expect wrong answers on new files still**: each unseen set showed two or three.

## 2. Words inside pictures

Before, a page with typed text and a picture was never read for the picture's words. Now each picture on a typed page is read on its own
(`extract/PictureText.kt`, app `PdfBoxTextSource`, `PageOcr`), and its words go in where the picture stands, marked as read from an image.
In Word (.docx) and PowerPoint (.pptx) files the image files themselves are read (`extract/OfficePictures.kt`, app `PageOcr.withImages`).
A picture's source is the slide, or in Word the paragraph it stands in or after. Turned pictures are turned back, and a part hidden by cropping is left out.
Skipped: scans that already have hidden text, tiny icons, repeats of the same logo, words already typed.

| Set | Questions about picture words | Before | First run | Now |
|---|---|---|---|---|
| `picture-text` | 11 | 0 | not blind | 10 |
| `picture-text-blind` (background slide, turned page, bill as a picture) | 14 | - | 14 | 14 |
| `picture-office` (Word and PowerPoint) | 11 | 0 | not blind | 11 |
| `picture-office-blind` | 8 | - | 5 (3 wrong answers) | 7 |
| `picture-office-blind2` | 12 | - | 12 | 12 |

The Word and PowerPoint sets also ask about typed text: first run 3 of 4 and 4 of 4. Known misses, both "not found": the total of the hotel bill, who approved the claim.

The tests use Tesseract in place of the phone's ML Kit reader, and are skipped where Tesseract isn't installed.

Limits: PDFs over 300 pages; more than 40 pictures or 30 scanned pages in one file (it says what wasn't read); words drawn as shapes;
old .doc and .ppt files, OpenDocument and Excel; pictures in a Word header or footer or on a slide's master; drawings in EMF, WMF or SVG
(it says how many weren't read). More than 40 pictures in one Word or PowerPoint file: the rest are named as not read. A file already in the library must be added again.

### What the app must add
`AppViewModel.kt`, three places. Where `scanLater` is set:

```kotlin
val scanLater = plain != null && (plain.notes.skippedPages.isNotEmpty() || plain.notes.picturePages.isNotEmpty()) && replaceDocId == null
```

And where `Importer.extract(name, bytes, source)` is called, once in the import and once in `readScansLater`, with the same progress call as `fill`:

```kotlin
pageOcr.withImages({ done, total -> /* progress */ }) { images -> Importer.extract(name, bytes, source, images) }
```

`replaceDocId == null` also means a replaced file never gets its scans or pictures read. `ReaderScreen.kt` calls a page scanned if any block
came from an image; it should be scanned only if all of them did.

## Speed and memory (on a computer, not a phone)
- Tag of 30 files, 20 of them asked: first question 0.6 s, later ones 0.02 to 0.23 s, about 22 MB more memory.
- Finding the pictures: about 0.02 s for a two-page brochure. Drawing one picture for reading takes up to 7 MB in the test files, one at a time.
- Not measured: reading time on a phone, long PDFs.

## Tests
`./gradlew :engine:test --tests '*TagCompareTest' --tests '*PictureTextTest' -Psmartconvo.showTestOutput`
