# Spotlight review for dore

Dec 17, 2026 · @Bru

Use it, in two steps. The proof idea is right and dore already holds 90% of the data it needs: every answer carries a citation with the exact characters it quoted, and PDF passages carry their position on the page. The first step is small and fixes a real gap: today “Show page 3” opens the file at page 1 with nothing marked. The full blurred-document backdrop is a good second step for single-file chat, with a few changes below. Nothing in dore has been changed.

## What Spotlight is

In a single-file chat, the file sits behind the conversation, blurred, with one sharp band where the latest answer came from. That passage is highlighted in gold. The file area shrinks from 70% to 54% to 36% of the screen as more questions pile up.

- Each answer ends with a small page chip (“p. 2”). Tapping it opens the file full screen at that passage, with Back to chat and page arrows.

- Tapping an older answer, or pausing while scrolling the chat, moves the light to that answer’s passage.

- Reduced motion skips the pan and the word-by-word typing.

The zip has the six screens, the browser prototype, editable SVGs, components and tokens. The README also mentions a Spotlight.html gallery and a Layers folder; neither is in the zip.

## How it fits dore today

dore already has what Spotlight needs. What it lacks is the last step: opening the file at the right place and marking it.

| Spotlight needs                       | dore 0.9.3 has                                                                                      | Where                                                               |
|---------------------------------------|-----------------------------------------------------------------------------------------------------|---------------------------------------------------------------------|
| Which passage an answer came from     | Every answer keeps its citations: block number, exact start and end characters, and the quoted text | Citation in engine/.../Model.kt                                     |
| Where that passage sits on a PDF page | PDF blocks store a box in page points from the layout reader                                        | Block.box, layout/DocumentLayout.kt, saved in SqliteLibraryStore.kt |
| The file itself                       | The original is saved (encrypted) on every import, and PDF pages are drawn on the phone             | Originals.save, OriginalViewer.kt (PdfRenderer)                     |
| A page chip under each answer         | A source card with the page and the quoted words, plus “Show page N” in the long-press menu         | AskScreen.kt TurnView                                               |
| Opening the file at the passage       | Partly. The text view can scroll to a block and mark it                                             | ReaderScreen.kt focus                                               |

**Gap found in the code:** “Show page N”, the “Not sure · check page N” chip, the Talk source card and Evidence “Show in document” all push Dest.FileView(docId) with no page or passage. Because the original is always kept, this is the path almost every answer takes. So today:

- A PDF opens at page 1, nothing marked, even when the menu said “Show page 7”.

- A DOCX, XLSX, PPTX or EPUB is handed to another app, and dore loses the place completely.

- The text view’s “jump to the passage and mark it” only runs when the original is missing, which is almost never. Its own “Text view” button from the viewer also drops the passage.

Fixing this is the heart of Spotlight’s “proof” idea, and it helps every file chat, not only the new backdrop.

## Feasibility and a phased plan

Both steps are feasible on the phone with no engine change, no new library, no new permission and no AI. Step 1 is small. Step 2 is medium, mostly visual tuning.

**Step 1: Show the proof (recommended first).** Tapping a source opens the file at the passage, with the passage marked.

| File                         | Change                                                                                                                                                                                                                          | Kind     |
|------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------|
| app/.../ui/Nav.kt            | FileView carries the citation’s page and block; Evidence “Show in document” passes them; the viewer’s “Text view” keeps the passage                                                                                             | Modified |
| app/.../ui/OriginalViewer.kt | PDF: scroll to the cited page and draw a gold box over the passage (box in points scaled to the drawn page). Other formats: open dore’s text view at the passage, with “Open in another app” as a button instead of the default | Modified |
| app/.../ui/ReaderScreen.kt   | Mark the exact quoted characters inside the passage, not only a wash over the whole block                                                                                                                                       | Modified |
| app/.../ui/AskScreen.kt      | “Show page N”, “Not sure · check page N” and the source card pass the citation                                                                                                                                                  | Modified |
| app/.../ui/TalkScreen.kt     | The source card in Talk passes the citation                                                                                                                                                                                     | Modified |
| app/src/androidTest/...      | One test: ask, tap “Show page”, check the right page is open and marked                                                                                                                                                         | Added    |

**Step 2: The Spotlight backdrop.** Single-file chat only (not Home or folder chat, which span many files).

| File                            | Change                                                                                                              | Kind     |
|---------------------------------|---------------------------------------------------------------------------------------------------------------------|----------|
| app/.../ui/SpotlightBackdrop.kt | Draws the cited page behind the chat: a soft copy, a sharp band around the passage, the gold mark, the shade        | Added    |
| app/.../ui/AskScreen.kt         | In single-file chat: the backdrop, the shrinking stage, the active answer follows the list, and a compact page chip | Modified |
| app/.../ui/SettingsScreen.kt    | A switch, “Show the file behind the chat”, on by default                                                            | Modified |

**Risks to test:** PDFs with rotated or cropped pages (the PDF reader and the page drawer can measure from different corners), scanned pages read by OCR (those passages may have no box, so fall back to the page alone), light theme contrast, and low-end phones (one extra page bitmap).

## Small improvements: UI

1.  **Make it fast, not theatrical.** The prototype pans for 2.9 seconds and types words in at 155 ms each, which reads like an AI model thinking. dore answers instantly from rules. Keep dore’s current one-second reveal and pan in about 0.6 to 0.8 seconds.

2.  **Hide the backdrop while typing.** With the keyboard up, a 36% stage leaves almost no room. Fade the file out when the keyboard opens and bring it back on send.

3.  **Move the light on tap, not on scroll.** Following the scroll makes the background move while you read older answers. Tapping an answer or its chip is clearer. If scroll-follow stays, only move once scrolling has fully stopped.

4.  **Label the chip by file type.** “p. 2” fits PDFs. Use dore’s existing short label for others: “row 7”, “lines 4–6”, “¶ 3”. Give the chip a 48 dp touch area; it is 32 × 20 px in the design.

5.  **Keep the quoted words one tap away.** Spotlight replaces dore’s source card with a chip, so older answers lose their visible quote once the light moves on. Show the quote in the chip’s long-press, or keep a one-line quote under the latest answer.

6.  **Design the light theme.** The design is dark only; dore ships both. On a light theme the shade over the page needs its own values.

7.  **Drop the Replay button** from the header in the app; it only exists to demo the motion.

8.  **Blur cheaply.** Compose’s built-in blur only works on Android 12 and up, and dore supports Android 8. Drawing the page small and scaling it up gives the same soft look on every phone, at lower cost.

## Small improvements: correctness

A highlight is a promise that the answer is in the file. These keep that promise honest.

1.  **Re-check before lighting.** Only light a passage if the citation’s file revision is still current and the quoted characters still match the text there. Otherwise say “This file changed since this answer”. The Evidence sheet already does this check, so reuse it.

2.  **No light without a source.** Answers that are Missing, a clarifying question or Unsupported should dim the file, not move it. The prototype pans to page 1 for an unmatched question, which looks like proof that isn’t there.

3.  **Show every source of a calculated answer.** A total built from three values cites three places. Use a chip like “p. 2 +2” that steps through them, and mark all of them when they share a page.

4.  **Don’t fake precision on PDFs.** PDF positions are stored per passage, not per word. Mark the passage box softly and show the exact quoted words in the chip or quote. The text view can mark the exact characters.

5.  **Show doubt visibly.** For “Not sure” answers, use an amber outline instead of the solid gold fill, so the light itself says “check this”.

6.  **Say when the proof came from a scan.** Passages read by OCR carry that flag and a confidence. Show a small “read from a scan” note so people know why the words may differ slightly from the page.

## Bugs in the prototype

These only matter if the prototype is reused as a spec; the Android version would be written fresh in Compose.

| Where in spotlight.js              | Problem                                                                                 |
|------------------------------------|-----------------------------------------------------------------------------------------|
| jump()                             | Reads the page number from the first character of the counter, so page 10 and up breaks |
| updatePage()                       | “/ 3” and the last page are hard-coded                                                  |
| toggle()                           | Crashes if the file button is pressed before any answer exists (active is empty)        |
| append() for an unmatched question | Pans the light to the top of page 1, as if it were the source                           |
| form input                         | maxlength="90" would cut longer questions                                               |
| README.md                          | Mentions Spotlight.html and a Layers folder that are not in the zip                     |

## Overlap with the ElevenReader plan

The two plans need the same building block: “open the file at a passage and mark it”. Build it once, in Step 1 here, and let the ElevenReader items reuse it.

| ElevenReader item                          | Shared with Spotlight                                                   |
|--------------------------------------------|-------------------------------------------------------------------------|
| A4 Read along in the document              | Same scroll-to-passage and mark in the reader                           |
| A5 Listen from here                        | Same passage targeting in the reader                                    |
| A8 Find in file                            | Same highlight drawing, for matches instead of citations                |
| A10 Page tone (Theme, Paper, Sepia, Night) | Changes how the backdrop looks if the text view is used behind the chat |
| M5 Reader header icons                     | Both edit the reader’s header                                           |

Both plans change ReaderScreen.kt, and Spotlight also changes OriginalViewer.kt, AskScreen.kt and Nav.kt. Do them one after the other, not in parallel, to avoid conflicting edits. If you approve both, I suggest Spotlight Step 1 first, since it is smaller and the ElevenReader reader items build on it.
