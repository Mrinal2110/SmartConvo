# DoRe for Windows: plan

Draft for Bru, 15 Dec 2026. Based on branch dore/beta (engine, app, cloud) and docs/HANDOFF.md. Planning and design only: Windows building starts after the Android app is completed and tested, and only once Bru gives the go-ahead.

## First version: My Space only

The first Windows version is My Space alone, the personal side of DoRe. Communities is left out until later.

- **In:** add readings (PDF, Word, Excel, PowerPoint, EPUB, text, scans with OCR), the library and Stacks, the reader and original viewer, Ask DoRe chat with meaning search and the MobileBERT reader, Listen and Ask by voice, the encrypted vault, drag and drop, and Open with DoRe.

- **Out for now:** Communities (feed, follow, publish, notes), the publisher desk, push and toasts, and the desktop App Check token. Decision 2 (App Check) is not needed for this version.

- **Sign-in:** Google sign-in is required at start, as Bru decided. It runs in the system browser and Firebase Auth, so it needs internet on first launch. The session is then kept in the vault, and My Space works offline afterwards. It needs a "Desktop app" OAuth client in the existing GCP project. If App Check enforcement is ever turned on for Firebase Auth, desktop sign-in will also need the desktop token from decision 2.

- **Network:** used only for sign-in. Documents, chat and answers stay on the PC. The optional cloud helper (scan recovery) stays off unless Bru wants it.

## Recommendation in one paragraph

Build a Windows desktop app in Kotlin with Compose Multiplatform (Desktop), as a new desktop/ module in the same repository. It uses the existing engine/ module unchanged, because the engine is already plain Kotlin/JVM: its only outside dependency is the ONNX Runtime Java API, which ships Windows x64 natives. The Android app is Jetpack Compose, so screens, theme and chat UI carry over with small edits. Only the platform edges are rewritten: PDF rendering, OCR, voice, the encrypted vault, storage, Google sign-in and notifications. The backend (dore-api on Cloud Run, Firestore) is reused as it is, with one small decision about App Check. Output is a signed MSI installer with its own Java runtime, so users install nothing else.

## What I found in the repo

- engine/ is about 13,300 lines of pure Kotlin/JVM: extraction (PDF text, Office, Excel, PowerPoint, EPUB readers), layout, tables, OCR clean-up, search, MiniLM embedder, MobileBERT reader, calculator, voice session logic and Q&A. It imports only java.\* and ai.onnxruntime.\*. Its tests already run on a desktop JVM. This is the part that makes Windows cheap.

- app/src/main is about 4,300 lines of Android code: Compose screens, a SQLite library and vector store, PdfBox-Android, ML Kit OCR, Android Keystore vault, Android speech. app/src/communitiesOn is about 1,350 lines: REST client for dore-api, Google sign-in through Credential Manager, FCM push, Communities screens.

- The REST client (Api.kt) uses plain HTTP with a Firebase ID token and an App Check header, so it ports almost line for line.

- The server (cloud/smartcloud/auth.py) checks Firebase ID tokens and App Check tokens, with a monitor or enforce mode.

## Options considered

| Option                                                     | Verdict                                                                                                                                                                    |
|------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Compose Multiplatform Desktop (Kotlin/JVM)**             | **Recommended.** Reuses the whole engine and most UI code. One language, one test suite, same answers as Android. Cost: a bundled Java runtime makes the installer larger. |
| WinUI 3 / .NET native app                                  | No. The engine would have to be rewritten in C#, and the two would drift apart in answer quality.                                                                          |
| Electron or Tauri UI with the engine as a JVM side process | No. Two runtimes, a heavier install, and the Compose UI would be rewritten in web tech.                                                                                    |
| Kotlin/Native for Windows                                  | No. PDFBox and the ONNX Java API are JVM-only, so the engine would not compile.                                                                                            |

## How each part maps to Windows

| Part                                 | Android today                                | Windows plan                                                                                                                                                                                                                                                                                                                                                      |
|--------------------------------------|----------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Engine, Q&A, Excel, PowerPoint, EPUB | engine/                                      | Same module, unchanged.                                                                                                                                                                                                                                                                                                                                           |
| PDF text and page images             | PdfBox-Android, PdfRenderer                  | Apache PDFBox (desktop) for text and page rendering. Same licence and same text output as today.                                                                                                                                                                                                                                                                  |
| OCR for scans                        | Google ML Kit (Android only)                 | Windows' built-in on-device OCR (Windows.Media.Ocr): free, offline, no download, uses the user's installed languages. Reached through a small native helper. Its word boxes feed the engine's existing OcrPages and ScanCleanup. Fallback if the helper proves awkward: a PaddleOCR ONNX model run through the ONNX Runtime we already ship.                      |
| Meaning search and reader            | MiniLM and MobileBERT on onnxruntime-android | Same model files, same pinned sha256 fetch scripts, run with the onnxruntime Java package (CPU only, so the no-GPU rule holds).                                                                                                                                                                                                                                   |
| Library and chat storage             | Android SQLite                               | SQLite through sqlite-jdbc, stored under the user's local app data folder. The two store classes are ported to JDBC.                                                                                                                                                                                                                                              |
| Encrypted vault                      | AES-GCM data key wrapped by Android Keystore | Same AES-GCM envelope and the same v1: format; the data key is wrapped by Windows DPAPI, which ties it to the Windows user account. Windows Hello unlock can come later.                                                                                                                                                                                          |
| Voice out (Listen)                   | Android TextToSpeech                         | Windows' installed offline voices (Windows.Media.SpeechSynthesis) through the same native helper.                                                                                                                                                                                                                                                                 |
| Voice in (Ask by voice)              | Android SpeechRecognizer                     | Vosk, an offline speech recognizer (Apache 2.0, about 50 MB English model). It is not a generative model, so it fits the product rules. Whisper is excluded for that reason.                                                                                                                                                                                      |
| Google sign-in (required, no guest)  | Credential Manager, then Firebase Auth       | Google's desktop sign-in flow: the system browser opens, the user signs in, the app receives the result on a local loopback address (OAuth with PKCE). The Google token is exchanged for a Firebase session through Firebase Auth's REST API. The refresh token is kept in the DPAPI vault. Needs a "Desktop app" OAuth client added in the existing GCP project. |
| App Check                            | Play Integrity                               | No Windows equivalent exists. See decision 2 below.                                                                                                                                                                                                                                                                                                               |
| Push notifications                   | FCM                                          | FCM has no Windows desktop client. The app refreshes the feed on launch and every few minutes while running (it can live in the system tray), and shows Windows toast notifications. No server change.                                                                                                                                                            |
| Communities (Read, Listen, Ask)      | Api.kt and screens                           | Same REST calls to dore-api, same screens.                                                                                                                                                                                                                                                                                                                        |
| Analytics                            | Opt-in, off by default                       | Same consent flags and default.                                                                                                                                                                                                                                                                                                                                   |
| Windows extras                       | none                                         | Drag and drop files onto the window, "Open with DoRe" for PDF, Word, Excel, PowerPoint and EPUB, keyboard shortcuts, resizable two-pane layout (library on the left, chat on the right).                                                                                                                                                                          |

## Backend reuse

The dore-api service, Firestore and Storage rules stay as they are. The desktop app sends the same Firebase ID token and calls the same endpoints, and file transfers still use signed URLs. The only server-side question is App Check.

## Decisions for Bru

1.  **Approach.** Compose Multiplatform Desktop sharing the engine (recommended), as above.

2.  **App Check on Windows.** A desktop app cannot prove it is the genuine app the way Play Integrity does. Options: (a) add a small dore-api endpoint that gives a signed-in desktop user a short-lived App Check token (Firebase supports custom providers), plus the existing rate limits; this ties requests to a real Google account but is weaker than Play Integrity. (b) Accept desktop requests on ID token and rate limits only. I recommend (a). It is a backend change, so I will not deploy it without your OK.

3.  **Installer signing.** An unsigned MSI triggers a Windows SmartScreen warning. Options: a code-signing service (a small monthly fee, which conflicts with the zero-cost rule), or publishing through the Microsoft Store, which signs what it distributes. For private beta testers, an unsigned MSI with a one-line "More info, then Run anyway" note is workable.

## Build order

1.  **Offline core.** Desktop module, import PDF, Office, Excel, PowerPoint, EPUB and text, chat answers from the engine, SQLite storage, DPAPI vault, Claude-style light UI. An MSI built by GitHub Actions on a Windows runner.

2.  **Smart reading.** MiniLM meaning search, MobileBERT reader, OCR for scans, document viewer.

3.  **Voice.** Listen and Ask by voice.

4.  **Account and Communities.** Google sign-in at start, profile and sign-out, feed, Read, Listen, Ask, publisher notes, tray refresh and toasts. Not in the first version (My Space only); needs decision 2 when it comes.

5.  **Release.** Signing and distribution per decision 3. No release without your OK, as with the APK.

## Repository and branches

- All work goes on a new branch that starts from dore/beta and adds only a desktop/ module, one line in settings.gradle.kts, a Windows CI workflow and docs. It does not touch app/ or engine/, so it never conflicts with the Android rebuild. Engine fixes found on Windows go to the Android thread rather than being made here.

- Later, once the Android beta settles, the shared screens can move into one Compose Multiplatform UI module used by both apps, so a UI change lands once.

- iOS uses a separate Swift engine, so the Kotlin engine stays JVM-only and Windows shares it with Android as it is.

## Risks

- Installer size: a bundled Java runtime plus ONNX Runtime and two models is my estimate of roughly 150 MB, not yet measured.

- Windows on ARM laptops: the plan targets x64 first; ARM64 devices run it under emulation. Native ARM64 depends on ONNX Runtime's Java package, which I still need to check.

- OCR languages depend on the language packs installed on the user's Windows.

- Desktop sign-in and App Check are the least proven parts and are scheduled after the offline core works.

## Staying in step with Android

Windows is designed to start the day Android is approved, without waiting for Android to finish.

- **One engine, one truth.** Windows runs the same engine/ jar, so every accuracy fix Android makes lands on Windows for free. The engine's question sets and reader scorer run in Windows CI too, so a Windows-only regression shows up the same day.

- **Thin platform contracts.** Before building, I would write down the small set of interfaces the app layer needs (page images, OCR words, vault, speech in, speech out, sign-in, store). Android, Windows and iOS each implement them. This is a design doc now and a code change only after the go-ahead.

- **Same screens, same flows.** The Windows UI follows the Android beta screens one to one (library, chat, viewer, Communities, profile), adapted to a wide window. Design tokens (colours, type, spacing) are shared so the three apps look like one product.

- **Same backend contract.** Desktop calls the same dore-api endpoints. Any new endpoint (App Check for desktop, below) is designed once for Windows and iOS together.

Agreed with the [iOS plan](https://claude.ai/artifact/K9TX3GykkjeUFtDbBGvxuQ):

- iOS gets its own Swift engine, so Windows keeps running engine/ unchanged on the JVM. No Kotlin Multiplatform conversion is needed.

- Shared across all three apps: the DoRe Document v1 JSON format, answer templates and outcomes, and the testdata/ question sets, run on every platform as a parity check so answers match.

- Platform contracts: page images, PDF text, OCR words, vault, speech in, speech out, sign-in and store.

- One App Check policy on dore-api: Play Integrity for Android, App Attest for iOS, and the server-issued desktop token for Windows.

- Sign-in: iOS adds Sign in with Apple beside Google. The server already accepts any Firebase ID token, so Windows can offer Apple sign-in too.

## Challenges

| Challenge                         | Why it is hard                                                                                 | Plan                                                                                                                     |
|-----------------------------------|------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------|
| App Check on a PC                 | Windows has no Play Integrity, so the server cannot prove a request came from the genuine app. | Desktop App Check token issued to signed-in users, plus rate limits (decision 2).                                        |
| Installer trust                   | Unsigned installers show a SmartScreen warning, and signing usually costs money.               | Unsigned MSI for private beta testers; Microsoft Store or a signing service before public release (decision 3).          |
| OCR from Kotlin                   | Windows' built-in OCR is a Windows Runtime API, which Java cannot call directly.               | A small native helper process; PaddleOCR on ONNX as the fallback.                                                        |
| Offline voice input               | Windows' own offline dictation is limited and not reachable from Java.                         | Vosk offline model (about 50 MB, optional download on first use of voice).                                               |
| No push on desktop                | FCM has no Windows client.                                                                     | Feed refresh on launch and while running in the tray, Windows toasts.                                                    |
| Installer size                    | Java runtime, ONNX Runtime and two models add up.                                              | Trimmed runtime; models downloaded on first run with pinned sha256 if size matters.                                      |
| Keeping three apps in step        | UI code is per platform at first.                                                              | Shared engine now, shared Compose UI module after the Android beta settles.                                              |
| Answers matching across platforms | iOS has its own Swift engine, so answers can drift from Android and Windows.                   | Shared DoRe Document JSON, answer templates and the testdata question sets run in every platform's CI as a parity check. |

## New things Windows can add

These build on what a PC does better than a phone. Each is optional and none changes the product rules.

- **Watched folders.** Point DoRe at a folder (for example Documents or a OneDrive folder) and new or changed files are read and indexed automatically, with version history from the engine's existing Versions.

- **Global quick-ask.** A keyboard shortcut (for example Win+Shift+D) opens a small ask box over any app, answers from the library, and closes.

- **Side-by-side reading.** The original document on one side, chat on the other, with the answer's source highlighted on the page.

- **Bulk import.** Drag a whole folder or a zip of PDFs and Office files in one go, with a progress card.

- **Explorer integration.** "Ask DoRe about this" in the right-click menu of supported files.

- **Publisher desk for Communities.** A wide-screen workspace for publishers to publish documents, read and answer private notes, and see which questions readers ask most. Publishing from a PC fits schools and coaching centres better than a phone.

- **Export answers.** Copy an answer with its source as a citation, or export a chat as a Word or PDF file.

- **Phone to PC hand-off (later).** Continue a chat started on the phone, end-to-end encrypted. This needs a design for cloud sync that keeps the "personal documents stay on the device" rule, so it is a later discussion, not beta scope.

## Reference: SteamTools (Watt Toolkit)

Bru shared [BeyondDimension/SteamTools](https://github.com/BeyondDimension/SteamTools), a cross-platform .NET and Avalonia desktop app that ships on Windows, macOS, Linux and Android. It is a good model for packaging and distribution. It does not change the stack choice, because DoRe's value is the Kotlin engine shared with Android. Its licence is GPL-3.0, so under DoRe's rules it is a source of ideas only and no code is copied.

| What SteamTools does                                                                                                            | What DoRe for Windows takes from it                                                                                                                                                            |
|---------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Ships through several channels: GitHub Releases, Microsoft Store (MSIX), Steam, its own site and Arch AUR.                      | GitHub Releases for beta testers first, then the Microsoft Store as the main public channel. The Store signs the package and handles updates, which answers decision 3 at no certificate cost. |
| A GitHub Actions publish workflow builds each target, then creates a draft release with SHA-256 checksums for every package.    | The same flow: a Windows runner builds the installer, and a draft release is created with checksums. Nothing is published until Bru approves, matching the APK rule.                           |
| Two Windows formats: an NSIS EXE installer with a portable 7z, and an MSIX for the Store.                                       | Compose Desktop's MSI for testers, plus an MSIX for the Store. A portable zip is optional.                                                                                                     |
| Windows ARM64: x64 build runs under Windows 11 emulation, with a native ARM64 build where possible.                             | Confirms the x64-first plan with ARM64 under emulation.                                                                                                                                        |
| Main app plus separate helper processes talking over IPC, with single-instance handling and a script that tests clean shutdown. | Same pattern for the OCR and voice helper: one helper process, single-instance app, and a shutdown test in CI.                                                                                 |
| Local secrets protected with Windows DPAPI.                                                                                     | Confirms DPAPI for the vault key.                                                                                                                                                              |
| A self-update component, plugins, WebView2 and Crowdin translations.                                                            | Not for beta. Store updates replace a custom updater. Translations are a later idea.                                                                                                           |

## Reference: WSABuilds (running the Android APK on Windows)

Running the Android APK on Windows through [WSABuilds](https://github.com/MustardChef/WSABuilds) is not a viable product route, so the Kotlin desktop app stays the plan. WSABuilds is a community repackage of Windows Subsystem for Android, which Microsoft stopped supporting on 5 March 2025 ([The Register](https://www.theregister.com/2024/03/05/windows_subsystem_android/)).

| Question       | Finding                                                                                                                                                                    |
|----------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Support        | Microsoft no longer supports WSA; WSABuilds keeps a frozen 2407 build alive. Its own README warns that builds with Google Play crash on Windows 11 builds after June 2025. |
| Distribution   | Users must download a 7z, enable virtualization, keep 10 GB free and run a script. The Store no longer offers Android apps. Not something DoRe users can be asked to do.   |
| Google sign-in | DoRe's Android sign-in uses Google Play services. Builds without Google Play have none, and builds with it are the unstable ones.                                          |
| App Check      | Builds ship with Magisk or KernelSU root and are not Play-certified, so Play Integrity fails and the server refuses them once App Check is enforced.                       |
| Licence        | AGPL-3.0 plus CC BY-NC-ND, so ideas only, no reuse.                                                                                                                        |
| Hardware       | Needs a Windows 11 class CPU and has known GPU issues on Nvidia and older Intel graphics.                                                                                  |
| Testing value  | Low. The Android emulator in CI already covers the APK, and a quick check on Bru's PC is better done with the Android Studio emulator, which is supported.                 |

## Following the Android build

Notes from the Android beta branch (PR 13), read only, and what each one means for Windows. Newest first.

| Android change                                                                                                                                                                                                               | Windows plan                                                                                                                                                                                                                                                                                              |
|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Token sheet: ivory and ink palette, gold source capsule and gold text, light and dark palettes, motion timings (press 90 ms, hover 150 ms, panel 200 ms, sheet 300 ms) with named easing curves, and a reduce-motion switch. | Use the exact same tokens, so both apps look like one product. Hover timing finally has a use on a PC (mouse hover on cards and buttons). Reduce motion follows Windows' "Animation effects" setting. After the go-ahead, move the tokens into one small shared file both apps read, so they never drift. |
| Fonts: Inter (regular, medium, semibold) and a display serif.                                                                                                                                                                | Bundle the same font files in the Windows app.                                                                                                                                                                                                                                                            |
| Home: bottom bar with My Space, DoRe and Community, replacing tabs and swiping.                                                                                                                                              | Same three destinations as a left navigation rail, which suits a wide window. The first version shows My Space and DoRe only, with Community hidden.                                                                                                                                                      |
| Answers at 17 sp with a gold source capsule, and a book-like reader.                                                                                                                                                         | Same answer style. The reader gets a comfortable line length (about 70 characters) in a centred column, plus keyboard paging and Ctrl+F.                                                                                                                                                                  |
| Coming: ordered Ask queue and source chooser.                                                                                                                                                                                | Best placed in the shared engine rather than the Android UI, so Windows reuses it as is. I'll suggest this when that step lands.                                                                                                                                                                          |
| Coming: Listen with word highlighting using on-device voices.                                                                                                                                                                | Windows' built-in voices report word positions while speaking, so word highlighting works the same way on Windows.                                                                                                                                                                                        |
| Coming: opt-in analytics, off by default.                                                                                                                                                                                    | Same switch and same default on Windows.                                                                                                                                                                                                                                                                  |

## Design rule: one brand, Windows manners

From the [reference repo review](https://claude.ai/artifact/X793WkKMBeGg8zXTCvMLAA) (design-engine): share the brand on every platform and behave natively on each. For Windows that means DoRe's own colours, fonts, gold source capsule and answer style, combined with the conventions Windows users expect.

Compose Desktop draws its own controls rather than using WinUI, so "native" here means matching Windows behaviour, with a few real Windows pieces called directly:

- **Window:** the real Windows title bar with Snap layouts, remembered size and position, and the Mica backdrop on Windows 11 where it suits the ivory theme.

- **Files:** the real Windows open and save dialogs, drag and drop from Explorer, and "Open with DoRe".

- **Input:** full keyboard use (Tab order, Enter to send, Ctrl+N new chat, Ctrl+O add reading, Ctrl+F find, Esc to close), right-click context menus instead of Android's long-press, mouse hover states, and scroll-wheel and touchpad scrolling.

- **System:** follows Windows light or dark mode, accent and text-size settings, high-contrast themes, "Animation effects", and display scaling from 100% to 200%.

- **Accessibility:** screen readers (Narrator, NVDA) must read chat, answers and sources. Compose Desktop's support for Windows screen readers is weaker than Android's, so this needs a hands-on test early in phase 1, before the UI grows.

If screen-reader support proves too weak, the fallback is a thin native Windows shell around the same engine. That would cost much more UI work, so it is a contingency, not the plan.

## Analytics and database tracking

Windows reports the same events, into the same dashboard and database as Android and iOS. Each event and record is tagged with the platform. It follows the same privacy rule: opt-in, off by default, fixed event names only, and never document text, questions, file names or messages.

- **Event list:** the same fixed list as Android's Event enum (app open, opt-in, reading open, import success, source open, answer outcomes such as answered, calculated, missing and conflicting, plus the Communities events once Communities comes to Windows). The list should live in one shared place so the platforms cannot drift; the Android thread is defining that shared schema.

- **How Windows sends events:** Android and iOS use the Firebase Analytics SDK, which has no Windows version. Windows sends each event to dore-api with the user's Firebase ID token. The server forwards it to the same Google Analytics property through the Measurement Protocol, adding the platform. The Measurement Protocol secret stays on the server, never in the app, which keeps the "no keys in the app" rule.

- **Opt-in switch:** on Android the switch sits in the Communities profile sheet. My Space-only Windows needs its own "Share usage stats" switch in the profile and settings panel, off by default and stored in the vault.

- **Database:** on sign-in, Windows calls a dore-api endpoint that creates or updates the user's record (users/{uid}) with platform, app version, first seen and last seen, so every Windows user is counted in Firestore like Android users. The record holds no document data.

- **Offline:** events made while offline wait in a small local queue (capped, dropped after 7 days) and are sent on the next connection. Nothing is queued while the switch is off.

- **Testing:** a CI check confirms that no event goes out with the switch off, and that event names match the shared list.

**Shared contract (defined on the Android branch, not yet deployed):** the 18 event names live in design/analytics.json, and a test checks them against the Android list and the server's list. Windows posts to POST /v1/c/me/usage with its Firebase ID token and a body of install, platform (windows), app version and up to 50 events, each {name, at}. The server stores events in Firestore usage/, counts them per day and platform in usage_daily/, and writes app version, first seen and last seen to users/{uid}.usage.windows. Windows events go on to Google Analytics through the Measurement Protocol, with the secret kept on the server.

Two points that follow from this: the user record is written only for people who opted in, in line with the off-by-default rule, so the database counts opted-in users, not every install. And until the desktop App Check token exists, the server's App Check stays in monitor mode for Windows calls.
