# Spotlight in 0.9.94: what was checked

Checked on 22 December 2026 on the released code (`bd1160c`). Every PDF used is made up. The summary for reading is in `../testing-report-0.9.94.md`, under "Spotlight in 0.9.94". This page is for whoever fixes it.

## Faults, most important first

Nothing here is fixed yet.

1. **A new answer sometimes isn't lit until it is tapped.** 8 of 47 on the emulators. `AskScreen.kt:209` marks a turn as live only while its state is THINKING, and line 289 lights only live turns. A fast answer can be DONE before the effect first runs, so it is never marked. Fix idea: decide from the turn's number whether it was asked while this screen was open, not from having seen it think.
2. **PDFs over 300 pages say "Lit on the page behind" with nothing lit.** `PdfBoxTextSource.kt` reads positions only up to `maxLayoutPages = 300`, so the blocks have no box, and `spotlightLit` in `SpotlightBackdrop.kt` checks only that there is a page. Smallest fix: show the label only when there is a box.
3. **Quotes far apart on a page.** The sharp band is centred on the middle of all the boxes (`SPOT_HALF_BAND`, 39 dp each side), so it can fall between them. In 5 of 333 computer checks no lit word was in the sharp band, and in 8 more some were hidden. Fix idea: centre on the first box, or give each box its own band.
4. **Answers that span pages** light only the first page.
5. **Tilted scans** light slightly below the words. The straightening in `PageOcr.kt` isn't undone for the box.

## Not a fault

Tags, Word and other files have no Spotlight by design. A sentence that appears twice in one paragraph lights the whole paragraph.

## Not checked

A real phone: speed, smoothness, photos of real papers, and how often fault 1 happens there. Android 8 was checked once. Its second run stopped before the tests because a download site refused the build machine (error 429). The emulators tried one tag, with two files.

## Files

- `computer-346-questions.tsv`: every question, and the words that would be lit. Made by `SpotProbeTest`, which runs only when `SPOT_PROBE` is set.
- `android14-run2.tsv`: the second Android 14 run, as written by `SpotlightTourTest` through the "ui-screenshots" workflow. Run 1 (Android 8 and 14) is in that workflow's log on GitHub.
- The pictures are from Android 14, run 2.
