# dore × ElevenReader: findings and change plan (for approval)

Status: **nothing is committed, pushed or released.** A draft of Part B exists only on Claude's workspace (saved as `draft-not-applied.patch` next to this file). It compiles and its new engine tests pass. It goes in only after you approve.

## 1. Why dore still has answer issues when ElevenReader "does the same"

ElevenReader does not do what dore does. It is a **text-to-speech reader**. Its "Voice Chat" (beta) runs on ElevenLabs' cloud agent platform (ElevenAgents): a generative AI model is given the book title, summaries and the current paragraph, and talks freely. ElevenLabs says itself that it "may make mistakes". dore's rules are the opposite: no generative AI, documents never leave the phone, and every answer is quoted or computed from the file with a citation.

So the remaining gaps are in dore's own rule-based engine, not features ElevenReader solved. The engine's known-gaps list (`testdata/lookalike/known-gaps.tsv`) shows where. Right now **31 of 61** look-alike questions pass, and every engine test passes.

| Root cause | Examples that fail | Fails |
|---|---|---|
| Brochure and flyer layouts (multi-column prose, prices in boxes) aren't turned into labelled fields | "price of the cottage", "check-in time", "what meals are included" | 12 |
| Credit-card style documents: no glossary or abbreviation route, and unit questions aren't matched | "what does APR stand for", "what is MAD", "how wide is the box" | 12 |
| Legal acts: definitions ("define owner", "who is not a worker"), formulas and section summaries | "what does section 3 say?" | 5 |
| Duration, event times and follow-up totals | "how long is the internship?" | 3 |
| Since 0.9.3, search matches words only (MiniLM was removed), so paraphrases rely on the synonym list | General recall on new phrasings | n/a |

These are engine fixes, separate from ElevenReader. I propose them as a **separate engine thread**, run with "Build and release dore", not in this change.

## 2. UI gaps compared with ElevenReader (found in dore 0.9.3)

1. Listen reads one block at a time. **Tables are read cell by cell**, garbled OCR text is read out, and very long passages can fail silently.
2. No highlight of the word being spoken, and no read-along in the document itself (Listen shows only 3 lines).
3. **Listen forgets your place** when you leave the screen.
4. Speed is only in Settings. There's no speed control in the player and no sleep timer.
5. **Bug:** the Listen page uses fixed light colours, so it stays bright in dark mode.
6. **Bug:** answers read aloud in Chat ignore the Settings speed and voice language (only Talk applies them).
7. The reader has no find-in-file, bookmarks, text size, line spacing, page tone or "resume reading".
8. There's no way to pick a specific installed voice, or to fix how a name or short form is pronounced.
9. Listen stops when you leave the app: no background playback, notification or lock-screen controls.

## 3. What I propose to change (Part B): every item

All of it is dore's own code with the phone's built-in voices. No ElevenLabs code, branding, voices or cloud. Nothing new is downloaded, and no new permission or dependency is added.

### Added
| # | Feature | Where | Idea from |
|---|---|---|---|
| A1 | **Listen script**: tables read as "Column: value" sentences, plus a one-line table intro; garbled OCR and page headers/footers skipped; map/plan pages become one short note; long passages split at sentence ends | Engine `voice/ListenScript.kt` + 5 tests | ElevenReader, Open TTS |
| A2 | **Spoken-text cleanup**: ₹/Rs amounts said as "rupees", links said as "link", emails spoken out, bullets dropped, "e.g." and "i.e." expanded; reuses dore's existing units list | Engine | Open TTS normalisation |
| A3 | **Word highlight**: the word being spoken is lit, using the phone voice's own position signal | Reader + Listen | ElevenReader |
| A4 | **Read along in the document**: a Listen button on the reader. The passage being read is marked, the page follows the voice, and a "Back to the voice" chip appears if you scroll away | Reader | ElevenReader |
| A5 | **Listen from here**: long-press any passage, or tap one while the player is open | Reader | ElevenReader, Open TTS |
| A6 | **Player bar**: progress, time left, speed menu (0.75–2×), previous/play/next, sleep timer (5/15/30/60 min or end of page), close | Reader + Listen | ElevenReader |
| A7 | **Resume**: Listen remembers its place in each file, and the reader reopens where you stopped. The button reads "Resume listening" | Reader + Listen | ElevenReader |
| A8 | **Find in file**: matches highlighted, "2 of 7", previous/next | Reader | Open TTS |
| A9 | **Bookmarks**: long-press → Bookmark, a flag on the passage, and a bookmarks list to jump back | Reader | ElevenReader, Open TTS |
| A10 | **Reading appearance (Aa)**: text size slider, line spacing (Compact/Normal/Airy), page tone (Theme/Paper/Sepia/Night), with a live preview | Reader | Open TTS |
| A11 | **Copy passage** from the long-press menu | Reader | — |
| A12 | **Listening time** in the reader header ("12 min listen") | Reader | ElevenReader |
| A13 | **Reading voice picker**: every installed voice for your language, marked Offline or Needs internet, with a Hear sample | Settings → Answers and voice | ElevenReader voice library |
| A14 | **Say it like this**: your own pronunciation list ("GST" → "G S T"), whole words only, used whenever dore reads aloud | Settings → Answers and voice | ElevenReader / Open TTS pronunciation dictionary |

### Modified
| # | Change |
|---|---|
| M1 | Listen in Talk: rebuilt on the new player (A1–A7). The layout keeps the kit's page card, big line, scrubber and controls; the bottom row becomes the player bar |
| M2 | Listen page colours follow the theme (fixes gap 5) |
| M3 | Chat answers read aloud now use the Settings speed, language and voice (fixes gap 6) |
| M4 | Settings "Speaking speed" options become 0.75, 1, 1.25, 1.5, 1.75 and 2× (were 0.8–1.4), one speed everywhere |
| M5 | Reader header: Find, Bookmarks and Aa icons added; a thin reading-progress line under it |
| M6 | Deleting a file also deletes its saved place and bookmarks |

### Removed
Nothing. The old cell-by-cell Listen logic is replaced by the new player (M1).

### Not included (proposed next, each needs your go-ahead)
- **N1 Background playback** with notification and lock-screen controls (a media service). This is a bigger change and needs testing on a real phone.
- **N2 Answer-engine fixes** for the gaps in section 1 (brochure fields, glossary and abbreviations, legal definitions).
- **N3 Import a web link** as a file (dore already has paste text and share-to-dore).
- **N4 Hindi/Telugu read-aloud check** once those voices are on the phone.
- **Rejected:** cloud neural voices and voice cloning, because they need paid APIs, cloud or models; generative voice chat and AI podcasts (GenFM), because they break the no-generative-AI rule; and ElevenReader's paid book store, which doesn't fit dore.

## 4. References and licences (nothing copied)

| Reference | Licence | Used how |
|---|---|---|
| ElevenReader app (store pages, reviews, ElevenLabs help and blog) | Proprietary | Ideas only |
| Local-TTS-studio (Open TTS) | Apache-2.0 | Ideas from its user guide only. No code: it's TypeScript/Electron |
| VoiceStudio | AGPL-3.0 | **Not used.** Copying would force dore open-source |
| elevenlabs-reader-cli | No licence; uses ElevenReader's private API | **Not used** (all rights reserved, against their terms) |
| mcp-elevenreader | MIT | Not relevant: it's a cloud client for an ElevenReader account |
| whisper | MIT | Not used: it's a speech-recognition model, and dore ships no models since 0.9.3 |
| koharu | MIT/Apache | Not relevant: it's a manga translator |
| ChatGPT share link | — | **Couldn't be opened**: chatgpt.com is blocked in this workspace. Please paste its text if it has ideas beyond these |

## 5. How it ships if approved
I'd commit to branch `claude/project-thread-mvqfva`, run the engine tests and an app build, and open a PR. Version bump and APK release would go through the "Build and release dore" thread.
