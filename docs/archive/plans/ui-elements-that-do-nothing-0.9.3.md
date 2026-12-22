# dore 0.9.3: UI elements that do nothing

Dec 17, 2026 · @Bru

**What was scanned:** the Android app on the newest 0.9.3 branch (claude/project-thread-0nqmfc, commit 708fbcd, 3 commits ahead of main). Every screen in both builds: the Community build people install and the offline build. Each button, toggle, menu item, settings row and field was traced to the code it calls. The app’s own suggested questions were also run through the 0.9.3 engine on the test documents. Nothing in the repo was changed.

**Recommendation key:** *Wire* = keep it and connect it. *Remove* = take it out. *Keep* = it works or is fine as information; a small fix is noted.

## The 10 that matter most

1.  **Read answers aloud** (Settings, and long-press on the Talk button): the switch is saved, but nothing ever reads it. No answer is spoken because of it.

2.  **Show sources under answers** (Settings): saved, never read. The source card always shows.

3.  **Microphone (dictation) in the chat box** can never be started. On Home the file icon takes its place whenever the box is empty; in a file’s chat there is no mic at all. Talk to dore works; dictation does not.

4.  **Cloud choice** (“Where files are kept” in Settings, “Use the cloud for better answers” at setup): saved, but nothing uploads. The app has no code for 0.9.3’s cloud question route (/v1/interpret), signals or update packs, so choosing the cloud changes nothing.

5.  **Setup’s beta notice** says the app “records what it understood about your files and how well it answered”. No code records that. Only the manual Report and the opt-in usage stats send anything.

6.  **Privacy and who can ask me** (Settings): opens Profile, which has no privacy controls. There is no backend for it.

7.  **Suggested question chips:** 8 of the 21 give a wrong answer or “couldn’t find” (table below).

8.  **Community drafts** can never be finished. Tapping a draft does nothing, and “N drafts · Continue” on Profile opens a page where the only option is Discard.

9.  **Inbox “Reply about …” notices:** tapping marks them read and opens nothing.

10. **CSV files:** 0.9.3 reads CSV, but Add a file, Share to dore, Open with dore and Follow a folder don’t accept CSV file types, so CSV files are most likely greyed out (needs a check on a phone).

## Home (dore)

| Element                                                           | What it should do           | What it actually does                                                                                                                                                                              | Recommendation                                                    |
|-------------------------------------------------------------------|-----------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------|
| Mic in the message box (“Dictate”)                                | Type your question by voice | Never appears while idle: the file icon is shown whenever the box is empty, and the mic only shows once listening has already started. All the hands-free chat voice code behind it is unreachable | Wire (show the mic next to the file icon) or remove the dead code |
| Long-press on Talk button → “Read answers aloud”                  | Speak every answer in chat  | Flips a saved switch that nothing uses                                                                                                                                                             | Wire or remove                                                    |
| Chip “What’s due this month?”                                     | List what is due            | Asks an unrelated clarification (“the date due for the Invoice, the Bill to or the TAX INVOICE?”)                                                                                                  | Wire (engine) or replace the chip                                 |
| Chip “What’s my latest balance?”                                  | Latest balance              | Answers the highest balance, not the latest                                                                                                                                                        | Wire (engine) or replace the chip                                 |
| Chip “Which files mention rent?”                                  | List files                  | Works                                                                                                                                                                                              | Keep                                                              |
| Chats button, profile button, file icon (@ picker), +, Send, Talk |                             | All work                                                                                                                                                                                           | Keep                                                              |

## Chat inside a file or stack

| Element                                                                                                    | What it should do  | What it actually does                                                                   | Recommendation                              |
|------------------------------------------------------------------------------------------------------------|--------------------|-----------------------------------------------------------------------------------------|---------------------------------------------|
| Mic                                                                                                        | Dictate a question | Not shown at all in a file’s chat (only Send)                                           | Wire or accept that Talk is the voice route |
| Chip “What are the key dates?”                                                                             | List the dates     | “Couldn’t find” for the leave policy, invoice and lease; random sentence for the résumé | Wire (engine) or replace the chip           |
| Chip “What amounts are mentioned?”                                                                         | List the amounts   | “Couldn’t find” for 3 of 4 files; a clarification for the invoice                       | Wire (engine) or replace the chip           |
| Chip “What is this about?”                                                                                 | Short description  | Works on all 4 test files                                                               | Keep                                        |
| Statement chip “Why did my balance drop?”                                                                  | Explain the drop   | Only states a balance (“The balance is 23,000.00”)                                      | Wire (engine) or replace the chip           |
| Statement chip “What did I start with?”                                                                    | Opening balance    | “I couldn’t find anything about date of joining”                                        | Wire (engine)                               |
| Statement chip “How much came in?”                                                                         | Total credits      | Works                                                                                   | Keep                                        |
| Stack chip “Which file should I open first?”                                                               | Recommend a file   | Just lists the files                                                                    | Remove or replace                           |
| Stack chips “Which files are in this stack?”, “Summarize these files”                                      |                    | Work                                                                                    | Keep                                        |
| Answer long-press: Copy, Spell it out, Read aloud, Show page, Share, Did I make a mistake?, Report         |                    | All work                                                                                | Keep                                        |
| “Looks right now” (in Did I make a mistake?)                                                               |                    | Closes the sheet; records nothing                                                       | Keep (optionally count it as a good answer) |
| “Not sure · check page N”, source card, Evidence sheet, Retry                                              |                    | Work                                                                                    | Keep                                        |
| File menu: View file, Rename, Change nickname, Add to a stack, Share to Community, Clear this chat, Delete |                    | All work                                                                                | Keep                                        |
| Stack menu: Rename stack, Clear this chat, Delete stack                                                    |                    | Work                                                                                    | Keep                                        |

## Talk to dore and Listen

| Element                                                                           | What it should do                           | What it actually does                                                    | Recommendation                   |
|-----------------------------------------------------------------------------------|---------------------------------------------|--------------------------------------------------------------------------|----------------------------------|
| File chips in a stack’s reference strip, on the Talk page                         | Ask the spoken question about that one file | Talk still asks the whole stack; only the Chat page uses the chosen file | Wire                             |
| “Tap to interrupt” text                                                           | Interrupt                                   | Not tappable; the round button under it does interrupt                   | Keep (or make the text tappable) |
| “Type instead” (keyboard)                                                         | Switch to typing                            | Closes Talk; doesn’t open the keyboard                                   | Keep                             |
| Mic, End, Listen to this file, play/pause, previous/next, slider, open at passage |                                             | All work                                                                 | Keep                             |

## My Space

| Element                                                                                                               | What it should do               | What it actually does                                                                                                  | Recommendation                                  |
|-----------------------------------------------------------------------------------------------------------------------|---------------------------------|------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------|
| Long-press a stack chip → menu                                                                                        | View, Chat, Rename, Delete      | No Rename: that option is only built for a stack menu that is never opened. Rename exists only inside the stack’s chat | Wire (add Rename)                               |
| Add → Camera, “Scan pages with dore”                                                                                  | Scan a page                     | Imports the small preview picture Android returns, one page per shot, so text is often unreadable                      | Wire (full-size capture)                        |
| Add → Follow a folder (“new files come in by themselves”)                                                             | Import new files as they arrive | Only checks when the app opens                                                                                         | Keep; fix the wording or add a background check |
| Add → Add a file (“PDF, Word, Excel, slides or EPUB”)                                                                 | Pick any supported file         | Works, but CSV is not in the allowed types                                                                             | Wire (add CSV types)                            |
| Search, sort, filter, stack chips, New stack, timeline rows, Talk/Chat, View source, select several, nickname, delete |                                 | All work                                                                                                               | Keep                                            |

## File viewer and What dore read

| Element                                     | What it should do | What it actually does                                                                                      | Recommendation          |
|---------------------------------------------|-------------------|------------------------------------------------------------------------------------------------------------|-------------------------|
| Search inside the file, Ask from the viewer | (0.9.2 finding)   | Still don’t exist                                                                                          | Wire if wanted          |
| “Text view” button                          |                   | Opens What dore read even when the testing switch is off, so the switch only adds a menu item and a banner | Keep; reword the switch |
| Page jump, fix a key fact, undo fix         |                   | Work; fixes are saved and the engine uses them                                                             | Keep                    |

## Settings

| Element                                                                                                                                                                                   | What it should do            | What it actually does                             | Recommendation                          |
|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------|---------------------------------------------------|-----------------------------------------|
| Read answers aloud                                                                                                                                                                        | Speak answers                | Saved, nothing reads it                           | Wire or remove                          |
| Show sources under answers                                                                                                                                                                | Hide or show the source card | Saved, nothing reads it                           | Wire or remove                          |
| Privacy and who can ask me                                                                                                                                                                | Privacy controls             | Opens Profile; no such controls or backend        | Remove (or build)                       |
| Where files are kept → Phone and dore cloud                                                                                                                                               | Back up and use the cloud    | Saved; nothing uploads; no cloud calls exist      | Wire, or remove until it does something |
| Notification settings (offline build)                                                                                                                                                     |                              | Shown, but the offline build has no notifications | Remove in the offline build             |
| Storage, Version                                                                                                                                                                          | Information                  | Information only                                  | Keep                                    |
| Profile/name, voice language, Get voice packs, speed, theme, text size, Follows … Stop, Clear chat history, usage stats, Show what dore read, Open DoRe Console, Sign out, Delete account |                              | All work                                          | Keep                                    |

## Sign-in and setup (Community build)

| Element                                                                  | What it should do                | What it actually does                            | Recommendation                |
|--------------------------------------------------------------------------|----------------------------------|--------------------------------------------------|-------------------------------|
| “Use the cloud for better answers” card                                  | Better answers through the cloud | Saved only; no cloud question code in the app    | Wire or relabel               |
| Beta notice (“it records what it understood … and how well it answered”) |                                  | Nothing records this                             | Fix the text, or wire signals |
| “Terms and Privacy policy”                                               | Open the pages                   | Plain text, no links (0.9.2 finding, still open) | Wire                          |
| Google, email, show password, username check, Continue                   |                                  | Work                                             | Keep                          |

## Community

| Element                                                                                                                                                                                                  | What it should do           | What it actually does                                                      | Recommendation      |
|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------|----------------------------------------------------------------------------|---------------------|
| Draft rows (“Not published yet”)                                                                                                                                                                         | Open the draft to finish it | Tap does nothing; only Discard works                                       | Wire                |
| Profile “N drafts · Continue”                                                                                                                                                                            | Continue the draft          | Opens the first community’s page, where drafts can’t be continued          | Wire                |
| Inbox “Reply about …”                                                                                                                                                                                    | Open the reply              | Marks it read, opens nothing                                               | Wire                |
| Publication ⋮ → Remove publication                                                                                                                                                                       | Remove with a confirm       | Removes at once, no confirm (the Discard on the community page asks first) | Keep; add a confirm |
| Profile photo                                                                                                                                                                                            | Upload a photo              | Not possible; initials only (0.9.2 finding, still open)                    | Wire if wanted      |
| Home tabs, kind chips, search, inbox, follow, publish, notice, questions, create, profile, edit profile, activity, read, Ask, Listen, Save, reactions, discussions, reply, delete, report, ask privately |                             | All work                                                                   | Keep                |

## Offline build only

| Element                                                 | What it should do | What it actually does                                  | Recommendation                                |
|---------------------------------------------------------|-------------------|--------------------------------------------------------|-----------------------------------------------|
| Report this answer → “Thanks. A person will look at it” | Send the report   | Thrown away: this build has no account to send it with | Change the text in this build, or hide Report |

## Leftovers from removed features

No screen, button or text for the ESP32 companion, model downloads, Windows or iOS is left, and nothing calls the 8 removed cloud routes or ONNX, MiniLM or MobileBERT. What remains is code and comments only:

| Leftover                                                                            | Where                                             | Recommendation                                          |
|-------------------------------------------------------------------------------------|---------------------------------------------------|---------------------------------------------------------|
| ONNX Runtime telemetry blocker and a MiniLM comment                                 | app/src/main/AndroidManifest.xml                  | Remove                                                  |
| ONNX packaging comment                                                              | app/build.gradle.kts (packaging block)            | Remove the comment; keep the setting if ML Kit needs it |
| “Voice device link … no Bluetooth code yet” and “later from a voice device” (ESP32) | AppViewModel.kt                                   | Remove                                                  |
| “iOS and Windows follow this” comments                                              | Theme.kt, Event.kt, Usage.kt, CommunitiesEntry.kt | Remove                                                  |
| The answer stream meant for read-aloud and the voice device; nothing listens to it  | AppViewModel.replies                              | Wire to Read answers aloud, or remove                   |

## Hidden dead code (never shown on screen)

These were built for older layouts and are never called. Users can’t see them, but they look like features when reading the code: the “Ask in” scope sheet and its header (ChatHeader, ScopeSheet), EmptyChat, the old document row and folder cards (DocumentRow, FolderCard, FolderHeader), the “Add documents to this stack” sheet, Tags, PaperMiniature, QuietNote, ModeSwitch, CircleButton, ScreenHeader, RoundOverArt, and Settings’ unused Toggle, InfoLine, Action and Choices. **Recommendation:** remove.

## The 0.9.2 findings, re-checked

| 0.9.2 finding                                   | Now in 0.9.3                                                                |
|-------------------------------------------------|-----------------------------------------------------------------------------|
| Cloud backup does nothing                       | Still true, and now also no cloud answers (see above)                       |
| Privacy and who can ask me has no backend       | Still true                                                                  |
| Profile photo upload                            | Still missing                                                               |
| Voice choice (“Calm”)                           | Still only language and speed; nothing dead in the app                      |
| Star and Like reactions                         | Not in the app; Understood, Loved and Doubt all work                        |
| File viewer search and Ask                      | Still missing                                                               |
| “Why” questions                                 | Still fail (the “Why did my balance drop?” chip)                            |
| Follow-up question suggestions                  | Still none after an answer                                                  |
| “Did I make a mistake?” can’t fix a misread row | Still true; it re-checks and reports. Fixing a fact works in What dore read |
| Terms and Privacy pages                         | Still plain text                                                            |
| Admin cards, build filter, Tests, assign        | Not re-checked: that’s the web admin, outside this Android scan             |

## How the chips were tested

The app’s 21 suggested questions were asked through the 0.9.3 engine on the repo’s test documents (bank statement, leave policy, invoice, résumé, lease, a 3-file stack and the whole library), the same way the app asks them. The test file was temporary and was not committed. Results by chip are in the tables above.
