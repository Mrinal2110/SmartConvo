# DoRe versions: what regressed and how to rebuild

Dec 15, 2026 @Bru

Friends did not break the Claude work; it never had it. ChatGPT branched beta/dore-friends-03 from main as it stood on 6 Dec, but all ~155 commits of Claude work (6 to 14 Dec) live on unmerged claude/\* branches. So Friends is the very first SmartConvo engine plus Communities code copied in, and the whole document-reading core is missing. Nothing is lost: the newest Claude branch still has everything, so recovery means rebuilding on that branch and porting Friends' few real additions onto it.

**Beta scope (set by Bru):** one user, one app. DoRe is an intelligence engine and companion with its features. No ESP32 or hardware, and no Personal/Merchant split.

## Lineage

Every Claude branch is stacked on the one before it, and none past PR \#6 was merged into main. Friends forked from main, so it skipped the whole stack. The Communities APK matches tag communities-test-d71a7d9, which sits inside the newest Claude branch, claude/project-thread-wx4hsf.

| Branch                                         | Last commit | Commits ahead of main | What it holds                                                                                                             |
|------------------------------------------------|-------------|-----------------------|---------------------------------------------------------------------------------------------------------------------------|
| main                                           | 6 Dec       | 0                     | First engine (BM25, templates, PDF/DOCX/TXT), ESP32 firmware                                                              |
| beta/dore-friends-03 (ChatGPT)                 | 14 Dec      | 3                     | main + Communities code and cloud copied in, new Home, evidence rules, analytics. Built into DoRe-Friends-03.apk (v0.3.0) |
| claude/project-thread-p3ygmx / q2mq60 / qh7dat | 6 Dec       | 5 to 25               | Paste text, screenshot tour, MiniLM meaning search, MobileBERT reader                                                     |
| claude/project-thread-m8j7nu                   | 6 Dec       | 47                    | Folders (Stacks), scope, conversational answers, smaller APK                                                              |
| claude/project-thread-11pcqf                   | 14 Dec      | 116                   | Layout reader, tables, OCR, Office/EPUB, résumés, bills, leases, voice, encrypted storage, viewer                         |
| claude/project-thread-goc8kt                   | 14 Dec      | 153                   | All above + Communities app and deployed backend (docs/HANDOFF.md lives here)                                             |
| claude/project-thread-wx4hsf                   | 14 Dec      | 159                   | **Newest and most complete.** All above + cloud helper + DoRe Document v1 + reader scorer                                 |
| claude/project-thread-uove5q                   | 6 Dec       | 21                    | Parked rephraser experiment, not used                                                                                     |

The Friends commit dd8db15 also deleted firmware/, companion/ and Voice.kt while copying Communities in, so even code that was on main is gone from Friends.

## Communities build (previous, Claude)

The Communities APK is a debug build of the full DoRe: an offline, extractive document assistant with an optional Communities layer. Decompiled it has 214 app classes (Friends has 80), bundles ML Kit OCR models and ONNX Runtime, and asks for the microphone.

- **Reading:** PDF read from glyph positions (columns, tables, forms, headers), DOCX, TXT, Excel, PowerPoint, OpenDocument, EPUB. Scanned pages go through on-device ML Kit OCR with deskew, clean-up and an honest note when a scan is unreadable.

- **Understanding:** document map and digest, outline, sections, definitions, lists, rules, contacts; specialised readers for résumés, invoices, bank statements, property tax bills, leases, spec sheets, offer letters.

- **Search and answers:** MiniLM meaning search fused with keyword search, MobileBERT answer reader with abstain, table answers, folder questions across documents (compare, time order), answer polish and checks.

- **Conversation:** follow-ups (tell me more, simpler, example), topic memory, pronoun resolution, small talk, Hinglish and casual phrasing, typo and joined-word repair, clarifier choices.

- **Calculator:** exact fractions, units, linear equations, periods in words, what-if rules.

- **Voice:** speech input with live waveform and spoken answers (hands-free session).

- **Library and UI:** Stacks (folders), scoped chat, reading view, original-file viewer, Claude-style chat with evidence sheet, key facts you can fix and undo, light theme.

- **Security:** encrypted vault for documents and chat history, profile lock.

- **Communities:** sign-in page (Google or guest), profile sheet with sign out, handles, search, follow, feed, publish, Read/Listen/Ask on publications, private questions to publishers, reports, push alerts, App Check. Backed by the deployed dore-api Cloud Run service on Firebase project dore-2b071.

## Friends build (new, ChatGPT)

Friends v0.3.0 is a release-signed build of the 6 Dec engine with a new shell and the Communities layer. Its own README says MiniLM, the neural reader, encryption and scanning are "not yet in this build". What it genuinely adds:

- **Three-page Home:** a swipe pager with My Space (library), DoRe (home with greeting and recent reading) and Communities; Merchant and Personal library modes kept from main.

- **Reading-scoped Ask:** AskSession ties a chat to one reading; changing scope clears the chat; tested in AskSessionTest.

- **Stricter evidence:** PassageProof quotes nearby conditions (only, unless, except, subject to) and Evidence keeps answers inside one source; warranty and expiry guards stop a date from one product leaking into another. Covered by ProofTest, BetaTest and accuracy.tsv.

- **Community reading:** publications open in memory with local Ask and citations, separate from My Space.

- **Communities polish:** confirmed withdrawal of a publication, clearer Google sign-in errors, bounded waits on Google services, notices and an inbox badge, alert controls.

- **Opt-in analytics:** Firebase Analytics with fixed event names, off by default, under Privacy & stats.

- **Release workflow:** friends.yml signs with the DoRe key, checks the registered certificate and keeps the APK as a private draft release.

- **Docs:** Beta-01/02/03 reports, a backend plan and an HTML home study.

## Regressions in Friends

Every core reading and answering feature built after 6 Dec is absent from Friends, confirmed by comparing the decompiled class lists of both APKs and the branch diffs.

| Area            | Communities (previous)                                                | Friends (new)                                      |
|-----------------|-----------------------------------------------------------------------|----------------------------------------------------|
| File types      | PDF, DOCX, TXT, Excel, PowerPoint, OpenDocument, EPUB, paste text     | Text PDF, DOCX, TXT only                           |
| PDF reading     | Layout reader: columns, tables, forms, headers, ligature repair       | Plain text dump, no tables or layout               |
| Scanned pages   | On-device OCR (ML Kit) with clean-up                                  | Skipped; README says scanning unavailable          |
| Search          | MiniLM meaning search + keyword fusion                                | Keyword BM25 only                                  |
| Answer reader   | MobileBERT with abstain, typed answers                                | Lexical sentence matcher                           |
| Document types  | Résumés, invoices, statements, tax bills, leases, specs, letters      | None                                               |
| Tables          | Table reader and table answers                                        | Header-row field lookup only                       |
| Conversation    | Follow-ups, topic memory, pronouns, small talk, Hinglish, typo repair | Last 10 turns, basic "what about"                  |
| Calculator      | Fractions, units, equations, what-if                                  | Basic arithmetic, averages, dates                  |
| Voice           | Speak and listen, hands-free                                          | Removed (no microphone permission)                 |
| Library         | Stacks, scoped chat, document map, fixable key facts                  | Flat list per Merchant/Personal                    |
| Viewing         | Reading view + original-file viewer                                   | Extracted text only                                |
| Security        | Encrypted vault and chat history                                      | Plain SQLite, history in memory                    |
| Communities     | Sign-in page, profile sheet, sign out                                 | Connect from the Communities tab; no profile sheet |
| ESP32 companion | Code present (on hold)                                                | Deleted                                            |

The one place Friends is stricter than Communities is evidence handling: its condition quoting and product-date guards are new and worth keeping.

## Friends work: what is kept, adapted or not taken

This covers every change in the Friends branch (dd8db15, 379c792, c0b8966) and its docs: Beta-01 accuracy report, Beta-02 review, Beta-03 guide, the backend plan and the Home study. Most of it is kept. Only items marked **Not taking** or **Bru decides** are held back.

**Engine: evidence and conversation integrity (from the backend plan, Phase 1)**

| \#  | Friends work                                                                                                                     | Decision       | Why                                                                                                            |
|-----|----------------------------------------------------------------------------------------------------------------------------------|----------------|----------------------------------------------------------------------------------------------------------------|
| 1   | Scoped questions: one source or the whole library, enforced before search                                                        | Keep, adapt    | Merged with Claude's Stacks and folder scope, so a scope can be a document, a Stack or everything              |
| 2   | Record boundaries: a new page or a repeated Name field starts a new record; each named row in a 2-column table is its own record | Keep           | Stops facts from two products or people in one file being joined                                               |
| 3   | Same name in two files stays two people; the clarifier shows the file name; answer with a number                                 | Keep           | Fixes the "two Ravis" case                                                                                     |
| 4   | Ambiguity gate before any calculation: several subjects, conflicting values or different records mean ask or decline             | Keep           | Core of the fridge/laptop fix                                                                                  |
| 5   | Expiry: a stated end date wins; never borrow a purchase date from another record                                                 | Keep           | Same                                                                                                           |
| 6   | Percent and averages need one verified amount; "50% of that" reuses the last amount only with that/this/it                       | Keep           | Prevents wrong arithmetic                                                                                      |
| 7   | Conflicting or cross-record ranges decline                                                                                       | Keep           | Same principle                                                                                                 |
| 8   | Evidence check: a reader answer must come from a passage that was actually searched, with valid offsets                          | Keep           | Applies to Claude's MobileBERT reader too                                                                      |
| 9   | PassageProof: quote nearby conditions (only, unless, except, subject to)                                                         | Keep           | Better answers on policies and warranties                                                                      |
| 10  | Source changed mid-answer: drop the answer and ask again; one question at a time per engine                                      | Keep           | Avoids stale answers after import or delete                                                                    |
| 11  | Removed spoken spelling of IDs (Spelling, speech fields)                                                                         | **Not taking** | DoRe is a companion with voice; Claude's spelled readback stays. The Identifiers check is kept                 |
| 12  | Tests: accuracy.tsv (12 cases), BetaTest, ProofTest, AccuracyCases                                                               | Keep           | Become release gates beside Claude's suites; any answers the stricter rules lose will be measured and reported |

**App**

| \#  | Friends work                                                                                              | Decision        | Why                                                                                                                                                      |
|-----|-----------------------------------------------------------------------------------------------------------|-----------------|----------------------------------------------------------------------------------------------------------------------------------------------------------|
| 13  | AskSession: ordered question queue per conversation, cancel on reset, results matched by turn ID          | Keep, adapt     | Folded into Claude's chat screen                                                                                                                         |
| 14  | Source chooser in Ask (auto-picks a single source, keeps the typed question while choosing)               | Keep, adapt     | Joined with Claude's scope chip                                                                                                                          |
| 15  | Three-page swipe Home (My Space, DoRe, Communities), Paper/Ink/Mist palette, thread mark, HTML Home study | **Bru decides** | Claude's design is Library + chat. Recommended: Friends' swipe shell and DoRe home as the front door, Claude's Library, chat, viewer and voice inside it |
| 16  | Merchant and Personal libraries                                                                           | **Not taking**  | Bru: one user, one app                                                                                                                                   |
| 17  | Plain extracted-text reader                                                                               | **Not taking**  | Claude's reading view and original-file viewer do more                                                                                                   |
| 18  | Removal of voice input and spoken answers                                                                 | **Not taking**  | Voice is part of the companion                                                                                                                           |
| 19  | Chat history in memory only, plain SQLite                                                                 | **Not taking**  | Claude's encrypted vault and saved history stay                                                                                                          |
| 20  | Opt-in Firebase Analytics (off by default, fixed event names, ad IDs stripped)                            | **Bru decides** | Recommended: keep, off by default                                                                                                                        |

**Communities**

| \#  | Friends work                                                                            | Decision        | Why                                                                                                                    |
|-----|-----------------------------------------------------------------------------------------|-----------------|------------------------------------------------------------------------------------------------------------------------|
| 21  | Inbox tab with notices for new questions and replies, Home badge, Refresh               | Keep            | Uses the existing /me/inbox API                                                                                        |
| 22  | Withdraw a publication with confirmation                                                | Keep            |                                                                                                                        |
| 23  | Clear Google sign-in errors, 45 s sign-in timeout, longer read timeout                  | Keep            |                                                                                                                        |
| 24  | HTTPS only, no redirects, double SHA-256 check on downloads                             | Keep            | Security hardening                                                                                                     |
| 25  | Push alerts only after the user turns them on per community                             | Keep            |                                                                                                                        |
| 26  | A community reading stays in memory and never enters My Space                           | **Bru decides** | Claude saved opened publications into the encrypted library so they work offline. Friends keeps them apart for privacy |
| 27  | Guest browsing with an optional Sign in with Google, instead of sign-in at first launch | **Bru decides** | Your two earlier choices conflict: Claude's build signs everyone in at start                                           |
| 28  | Removal of Listen on publications                                                       | **Not taking**  | Listen stays                                                                                                           |
| 29  | Server address hard-coded in the app                                                    | **Not taking**  | Claude's build setting stays so test and production servers can differ                                                 |
| 30  | friends.yml signed release with certificate check, kept as a private draft              | Keep            | Merged with Claude's Communities APK workflow                                                                          |

**Docs and plans**

| \#  | Friends work                                                                                                                                    | Decision        | Why                                                                                    |
|-----|-------------------------------------------------------------------------------------------------------------------------------------------------|-----------------|----------------------------------------------------------------------------------------|
| 31  | Beta-01, Beta-02, Beta-03 reports                                                                                                               | Keep            | Moved to docs/history/; Beta-03 becomes the new tester guide after updating            |
| 32  | Backend plan Phases 2 to 3 (DoRe Document v1, encryption, OCR, Stacks, voice, language evaluation in Hindi, Telugu, Hinglish, Romanized Telugu) | Keep as roadmap | Most is already built in the Claude line; the language evaluation goal is new and kept |
| 33  | Backend plan Phase 4: a new Kotlin API on PostgreSQL                                                                                            | **Not taking**  | The Firestore + Cloud Run dore-api backend is already deployed and serves both builds  |
| 34  | Removal of ESP32 firmware and companion                                                                                                         | Taken           | Matches Bru's beta scope                                                               |

## Recovery plan

Rebuild on claude/project-thread-wx4hsf and port Friends' additions onto it by hand. Merging Friends in directly would delete the core again, because its big commit rewrites MainActivity, AppViewModel and the engine from the 6 Dec baseline.

1.  **Freeze and back up.** Tag the heads of wx4hsf, goc8kt and beta/dore-friends-03 so nothing can be lost. Keep the Friends branch as a reference only.

2.  **Make the Claude line the trunk.** Open one PR from wx4hsf into main (or a new dore/main), then close the stacked PRs \#2, \#3, \#7, \#8, \#9 and \#10 it already contains. Run :engine:test, the Android tests and the emulator tours to confirm the Communities APK behaviour is reproduced. In the same PR, remove \`firmware/\`, \`companion/\`, the firmware CI workflow and the companion docs.

3.  **Port Friends' engine guards.** Bring PassageProof, the single-source Evidence rule and the warranty/expiry guards into the newer engine, with ProofTest, BetaTest and accuracy.tsv. Run the full Claude question suites to make sure nothing that passed now fails.

4.  **Port Friends' Communities fixes.** Publication withdrawal, sign-in error messages, bounded Google waits, notices and inbox badge, in-memory community reading.

5.  **Decide and port the UI shell.** Either keep the Claude Library + chat layout, or rebuild Friends' three-page swipe Home on top of the full engine, keeping Stacks, voice, viewer and evidence sheet.

6.  **Optional pieces.** Opt-in analytics, the friends.yml signed release with certificate check. Merchant/Personal modes are not ported.

7.  **Ship a test build.** One signed APK from the unified trunk, checked against both old APKs on the same documents and questions before it goes to friends.

Each step is a separate PR, so any step can be reviewed or rolled back on its own. Nothing here touches the live backend; the dore-api service already serves the Claude Communities API that both builds call.

## Decisions for Bru

- ☑ ~~Trunk: rebuild on~~ wx4hsf ~~(recommended) or start from the Friends branch and re-add the core.~~

- ☑ ~~Home layout: Claude's Library + chat, or Friends' three-page swipe Home.~~

- ☑ ~~Merchant/Personal modes: dropped for beta. One user, one library.~~

- ☑ ~~Opt-in Firebase Analytics: kept, off by default, for testing.~~

- ☑ ~~ESP32 companion: removed for beta.~~

- ☑ ~~Sign-in: required at launch with Google, no guest mode or skip (Friends item 27 not taken).~~

- ☑ ~~Community readings: saved to My Space for offline use only when the publisher allows it. New work: a per-publication "allow saving" setting in the server and the publish screen.~~

- ☑ ~~Listen: build karaoke-style read-aloud (words highlighted as they are spoken) with the phone's own voices; the ElevenLabs reader CLI is a UX reference only, since it drives ElevenLabs' private API with extracted tokens.~~

- [ ] Where the unified app merges: straight into main, or a new branch first.

## Previous project context and reference skills

The previous Claude work is already in reach: the SmartConvo repo holds every commit, and docs/HANDOFF.md on goc8kt/wx4hsf is a full handoff (layout, builds, cloud, branches, rules). This project now has the repo attached, so future threads can read it directly. Chat conversations from the other Claude account can't be moved across automatically. If the discussions themselves matter, export the data from that account's privacy settings and upload the conversations file here; the code history covers nearly everything otherwise.

The two reference packs fit the rebuild as guardrails, not code:

- **Karpathy guidelines:** a single CLAUDE.md with four rules (think before coding, simplicity first, surgical changes, goal-driven execution). Adding it to the repo root would have prevented the Friends rewrite, which replaced files wholesale instead of changing them surgically.

- **UI UX Pro Max:** a design-reference skill with stack data, including Jetpack Compose. Friends already used its Compose sheet; it can guide step 5 of the plan.

More references from Bru, and how each is used. All are read-only references; none is added as a dependency.

| Reference                                                                           | Use in DoRe beta                                                                                                                                                  |
|-------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [OWASP MASTG](https://github.com/OWASP/mastg)                                       | **Release gate.** Check the beta against the MASVS areas: storage, crypto, auth, network, platform, code and privacy. Write the results to docs/security-check.md |
| [Android-CleanArchitecture](https://github.com/android10/Android-CleanArchitecture) | Confirms the current split: engine/ is the pure domain layer. Apply its repository and use-case boundary to Communities and the Ask flow; no rewrite              |
| [taste-skill](https://github.com/Leonxlnx/taste-skill)                              | Design rules for the Home and chat polish, with UI UX Pro Max                                                                                                     |
| [daisyUI](https://github.com/saadeghi/daisyui)                                      | Web component library; its semantic theme tokens (primary, base, accent) are the model for one shared Compose palette                                             |
| [Awesome-Design-Tools](https://github.com/goabstract/Awesome-Design-Tools)          | Tool list for icons, mockups and accessibility checks                                                                                                             |
| [MVPArms](https://github.com/JessYanCoding/MVPArms)                                 | Not adopted: Java, MVP with Dagger and RxJava, no longer maintained. DoRe stays on Compose, view models and coroutines                                            |

- [Metrolist](https://github.com/MetrolistGroup/Metrolist): patterns only, no code copied (it is GPL-3.0). Taken: a mini player that keeps Listen playing while you swipe between pages, synced-lyrics style word highlighting for Listen, Material 3 Expressive styling, and its lyric translation and romanization as a model for later Hindi and Telugu support.

- [claude-android-skill](https://github.com/dpconde/claude-android-skill): reference for Compose and testing conventions. Its Hilt, Room and multi-module setup is not adopted for beta, because it would mean a rewrite.
