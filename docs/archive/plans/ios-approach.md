# DoRe for iOS: approach

Dec 15, 2026 @Bru

Based on branch dore/beta (commit 2469713) and docs/HANDOFF.md. Nothing has been written or pushed yet; this is the plan for Bru's go-ahead.

## Recommendation in one paragraph

Bru chose option C: iOS gets its own engine, written in Swift, and a native SwiftUI app. Android and Windows keep the Kotlin engine. To stop the two engines drifting apart, both are held to the same contracts: the DoRe Document v1 JSON format, the same answer templates, and the same scored question sets in testdata/. The Cloud Run backend and Firestore are reused as they are, with small server changes for Apple sign-in and push.

## Options considered

| Option                                        | What is shared                                                                     | Upside                                                                                              | Downside                                                                                                                                        |
|-----------------------------------------------|------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------|
| **A. KMP engine + SwiftUI app (recommended)** | Engine (extraction, layout, tables, search, answers, maths, voice text, DoRe JSON) | One engine and one test suite for both phones; iOS feels native; Android UI thread is not disturbed | UI written twice (Android Compose is about 6,400 lines)                                                                                         |
| B. KMP engine + Compose Multiplatform UI      | Engine and most screens                                                            | Least total code                                                                                    | iOS feels less native (text selection, share sheet, PDF viewer, voice); entangles iOS with the Android rebuild that is in progress on dore/beta |
| C. Full Swift rewrite                         | Nothing but the backend                                                            | No Kotlin toolchain on iOS                                                                          | Two engines drift apart; every accuracy fix twice; months of re-tuning                                                                          |

## Porting the engine to Swift

The Kotlin engine is about 13,300 lines with over 700 tuned regular expressions. It ports to Swift package DoReEngine with the same module layout (extract, layout, table, structure, index, semantic, qa, calc, voice, doc), so a fix on one side has an obvious home on the other. Platform pieces map as follows:

| Kotlin engine uses                                                    | Swift engine uses                                                                                             |
|-----------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| BigDecimal maths                                                      | Foundation Decimal                                                                                            |
| java.time dates                                                       | Calendar and DateComponents, fixed to the phone's local date as on Android                                    |
| java.util.zip for DOCX, XLSX, PPTX, ODF, EPUB                         | Apple Compression framework with a small ZIP reader, XMLParser for the XML                                    |
| java.util.regex                                                       | NSRegularExpression (same ICU-style syntax, lookbehind supported); Swift Regex only where it is clearly equal |
| ONNX Runtime Java for MiniLM and MobileBERT                           | ONNX Runtime Swift package, same .onnx files and pinned hashes; WordPiece tokenizer ported                    |
| Engine interfaces (PdfTextSource, TextEmbedder, ExtractiveQa, stores) | Swift protocols with the same names and shapes                                                                |

The main risk is drift: every accuracy fix now lands twice. The guard is a parity check in CI that runs the same testdata/ question sets through both engines and fails when an answer, outcome or source differs. Each engine change on Android names its iOS counterpart, or says it is Android-only.

Because the Swift engine is separate, nothing in engine/ or dore/beta changes for iOS. The port is done in a new ios/ folder, starting from the engine as it stands when the Android rebuild settles, so it ports the newest logic once instead of chasing it.

## Mapping the phone features to iOS

| Feature                                   | Android today                                              | iOS                                                                                                                                                                                                                                   |
|-------------------------------------------|------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| PDF text and character positions          | PDFBox-Android fills PageGlyphs                            | PDFKit: page text, per-character bounds, font from the attributed string, mapped into the same PageGlyphs. If layout scores fall short of PDFBox, fall back to PDFium (BSD/Apache licence). The existing reader scorer measures this. |
| OCR of scans                              | PdfRenderer + ML Kit (bundled Latin)                       | PDFKit page render + Apple Vision VNRecognizeTextRequest (built in, offline, word boxes and confidence, no app size cost). ScanCleanup already lives in the engine and is reused.                                                     |
| Office, EPUB, text                        | Engine                                                     | Engine (shared)                                                                                                                                                                                                                       |
| MiniLM meaning search, MobileBERT reader  | ONNX Runtime Android, same .onnx files                     | ONNX Runtime for iOS (Microsoft's Swift package), same model files and pinned hashes from scripts/fetch-\*.sh. Core ML conversion is a later speed option, not needed for v1.                                                         |
| Library, folders (Stacks), vectors, chats | SQLite                                                     | SQLite on iOS (ships with FTS5), implementing the same engine store interfaces                                                                                                                                                        |
| Encrypted vault                           | AES-GCM data key wrapped by Android Keystore, v1: envelope | Same envelope with CryptoKit AES-GCM; data key wrapped by a Secure Enclave key in the Keychain; files with Complete file protection and excluded from iCloud backup (matches Android's no-backup rule)                                |
| Voice in, Listen out                      | Android speech recogniser, TextToSpeech                    | Apple on-device speech recognition (on-device only, so nothing leaves the phone), AVSpeechSynthesizer. Engine voice/ text shaping is shared.                                                                                          |
| Original viewer                           | Custom viewer                                              | PDFKit PDFView with jump to page and highlight; Quick Look for Office files                                                                                                                                                           |
| Import                                    | System picker, paste                                       | Files picker, paste, and later a Share extension                                                                                                                                                                                      |

## Backend reuse

Cloud Run dore-api, Firestore, Storage, rules and signed URLs are reused unchanged. Firestore rules already deny all client writes, so iOS goes through the same server checks.

Setup and small changes needed:

1.  **Firebase iOS app** in project dore-2b071 (bundle id to choose, GoogleService-Info.plist kept out of git like google-services.json).

2.  **Sign-in.** Firebase Auth with Google Sign-In for iOS. Apple's App Review guideline 4.8 says an app that uses a third-party login like Google must also offer an equivalent privacy-focused option, which in practice means Sign in with Apple. Firebase supports it, and the server only checks Firebase ID tokens, so no server change is needed. This does slightly change the "Google sign-in only" rule, so it needs Bru's OK.

3.  **App Check.** Use the App Attest provider (debug provider for the simulator and test builds). The server's App Check verification is platform-neutral, so no change.

4.  **Push.** Upload an APNs key to Firebase. The server currently sends Android-only push options and data-only pushes to tokens; iOS throttles silent pushes, so backend.py needs an APNs block (visible alert or content-available) for those messages. This is a few lines plus a test.

5.  **Links to a community (@handle).** Universal Links need an apple-app-site-association file on a DoRe web domain.

6.  **Privacy.** Analytics stays opt-in and off by default, no tracking, so no App Tracking Transparency prompt; the app needs a privacy manifest and App Store privacy labels.

## Design on iOS: following the Android token sheet

The Android beta now has a DoRe token sheet (dore/beta, commits 3fa0b86 and b7ba308): ink on ivory, gold for marks only, Inter and Instrument Serif, a 12 to 56 type scale, motion tokens, and a bottom bar for My Space, DoRe and Community. iOS uses the same values, mapped to native parts.

| Android token                                                                                        | iOS mapping                                                                                          |
|------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------|
| Palette (canvas \#FAF8F3, ink \#1C1A17, 8% hairline, gold \#A8843A, gold text \#8A6A2B, dark set)    | Asset catalog colour sets with light and dark values, same hex                                       |
| Inter body, Instrument Serif titles (SIL OFL)                                                        | Same font files bundled; sizes scale with Dynamic Type through UIFontMetrics                         |
| Answers 17/26 sp, reader body 16/26 sp                                                               | 17 pt is iOS's own body size, so answers match the system; line height through line spacing          |
| Tabular figures                                                                                      | .monospacedDigit() on amounts and dates                                                              |
| Motion: press 90, panel 200, indicator 240, sheet 300 ms, no overshoot; reduce motion turns them off | Same durations and bezier curves as SwiftUI timing curves; respects the system Reduce Motion setting |
| Press feel: 98.5% scale, 1 dp down                                                                   | A shared ButtonStyle with the same values, plus a light haptic tap                                   |
| 0.5 dp hairline                                                                                      | One physical pixel (1 divided by the screen scale)                                                   |
| Reader measure 640 dp, gold margin rule on the cited passage                                         | Readable content width on iPad; same gold rule                                                       |
| Bottom bar: My Space, DoRe, Community, gold mark under the current place                             | Native tab bar with the same three places (see below)                                                |

Improvements suggested from watching the Android build:

1.  **One token file for every platform.** Keep the token sheet as a single design/tokens.json and generate Android's Theme values, iOS colour sets and Windows' theme from it. A colour change then lands on all three at once. This is a small change on Android and saves drift later.

2.  **Native tab bar on iPhone.** iOS 26 draws the tab bar as floating Liquid Glass. A custom flat dock with a gold mark would look out of place there, so iOS should use the system tab bar tinted ink, and keep the gold mark for in-page places only.

3.  **Haptics as part of the press feel.** Light haptics on send, on a finished answer and on the source capsule make the app feel solid on iPhone; Android can add the same with its haptic feedback API.

4.  **Accessibility check on gold.** Gold marks pass 3.3:1, which is fine for marks; any gold words must use gold text (#8A6A2B), on both platforms.

**Rule: brand shared, controls native.** DoRe's colours, fonts, type scale, motion and voice are the same on every platform; navigation, sheets and controls are each platform's own (the approach in the [design-engine](https://github.com/jonaskahn/design-engine) iOS reference, checked against Apple's guidelines).

| Part                             | Android beta                    | iPhone                                                                         |
|----------------------------------|---------------------------------|--------------------------------------------------------------------------------|
| Main places                      | Custom bottom bar, gold mark    | System tab bar (floating glass on iOS 26), filled symbol for the current place |
| Screen titles                    | Serif title in a quiet header   | Navigation bar with large title, set in Instrument Serif                       |
| Sheets (evidence, document menu) | Bottom sheet, 24 dp top corners | System sheet with grabber and medium/large detents                             |
| Long-press actions               | Long-press menu                 | Context menu with preview                                                      |
| Main button                      | Ink pill                        | Prominent button tinted ink                                                    |
| Tap targets                      | 48 dp                           | 44 pt minimum                                                                  |
| Back                             | System back gesture and button  | Edge swipe and back button in the navigation bar                               |
| Text sizes                       | sp scale 12 to 56               | Mapped to Dynamic Type styles (Body 17 for answers, Title styles for headings) |

## Building without a Mac: xtool

[xtool](https://github.com/xtool-org/xtool) (MIT) builds SwiftPM-based iOS apps on Linux or Windows (through WSL), signs them and installs them on an iPhone plugged in by USB. It fits the Swift-engine plan well, since the engine, ONNX Runtime and Firebase all ship as Swift packages. The plan uses it for day-to-day work and a macOS runner only for release.

| Step                                   | With xtool on Windows or Linux                                             | Still needs a Mac (GitHub macOS runner) |
|----------------------------------------|----------------------------------------------------------------------------|-----------------------------------------|
| Write and build the app                | Yes, as a Swift package (needs Xcode.xip downloaded once with an Apple ID) | No                                      |
| Run on a real iPhone over USB          | Yes                                                                        | No                                      |
| iOS Simulator                          | No, the simulator runs only on macOS                                       | Screenshot and UI tours in CI           |
| Push, App Attest, Sign in with Apple   | Only with a paid developer account (API key login)                         | No                                      |
| Share extension, widgets               | Yes, as app extensions                                                     | No                                      |
| Upload to TestFlight and the App Store | Not offered                                                                | Yes, archive and upload from CI         |

Limits to know: a free Apple ID signs apps for 7 days only and uses Apple's private login, so the paid account (99 USD a year) is still needed for DoRe's push, App Attest and Apple sign-in. xtool is a community tool (2.0 is in beta), so builds stay reproducible on the macOS runner too.

**Release builds: ios-builder.** [ios-builder](https://github.com/MobAI-App/ios-builder) (MIT) is a command-line tool that runs the Mac steps on GitHub Actions macOS runners (or Codemagic or Bitrise) from Windows or Linux. It builds and signs the app, uploads to TestFlight and submits to the App Store through the App Store Connect API, and can install a test build on an iPhone by QR code. That covers every gap xtool leaves. Two cautions: macOS runner minutes cost about 10 times more on a private repo, and its shared simulator runs through the third-party MobAI service, so only test documents go near it. The app keeps a standard Xcode project next to the Swift package so both tools can build it.

**Not used: Exact.** [Exact](https://github.com/expo/exact) is Expo's new all-platform app framework. It is pre-1.0 and changes daily, with no packaged release, and it would replace the native SwiftUI app with its own UI language. It is worth watching for later, not for DoRe's beta. Its own Linux-to-iOS build path uses xtool, which supports the choice above.

**Tooling in short:** write and test daily with xtool on Bru's PC and iPhone; build releases and ship to TestFlight with ios-builder on a macOS runner.

## What Bru needs to have

- A **Mac with Xcode** to run the app in the simulator and on an iPhone (I can build and test in CI on GitHub's macOS runners, but those use about 10 times the free minutes on a private repo).

- An **Apple Developer Program** membership (99 USD a year) for TestFlight and installing on real iPhones, plus the APNs key and App Attest, which both need it.

- An iPhone for testing (iOS 17 or later as the minimum is my suggestion).

## Phases

Gate: iOS building starts only after the Android app is completed and tested, and Bru gives the go-ahead. Until then, iOS stays in planning and design.

1.  **Swift engine.** Port the engine to a Swift package once the Android rebuild settles, with a CI parity check against the Kotlin engine on the shared question sets.

2.  **Offline iOS app.** SwiftUI app in a new ios/ folder: import, PDFKit text, Vision OCR, library and Stacks, chat with sources, viewer, encrypted vault, voice and Listen, MiniLM and MobileBERT. Parity with the Android offline build.

3.  **Community on iOS.** Sign-in (Google plus Apple), App Check, feed, follow, Read, Listen, Ask, notes to publishers, push, links. Server changes for APNs.

4.  **TestFlight beta.** Signed build, privacy manifest, store listing drafts. No public release without Bru's OK, same rule as Android.

## Staying in step with Android and Windows

Android goes first; iOS and Windows stay in planning and design until Bru gives the go-ahead, then all three build in parallel. With a separate Swift engine, shared contracts keep them in step.

- Windows runs the Kotlin engine on the JVM unchanged; only iOS has its own engine.

- Shared contracts: DoRe Document v1 JSON, answer templates and outcomes, and the testdata/ question sets, scored on every platform.

- Same platform contracts on every app: PDF glyph text, page images, OCR words, vault, speech in and out, sign-in, stores.

- Backend shared by all three: one App Check policy that accepts App Attest (iOS), Play Integrity (Android) and the Windows path.

## Challenges

| Challenge                             | Why it matters                                                                             | Plan                                                                                       |
|---------------------------------------|--------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| Regex behaviour in Swift              | 700+ regexes drive answers; a silent mismatch gives wrong answers                          | Port to NSRegularExpression and catch differences with the shared question sets            |
| PDF layout parity (PDFKit vs PDFBox)  | The layout reader is tuned on PDFBox glyphs; PDFKit exposes fonts and spacing differently  | Compare with the existing reader scorer; switch to PDFium if PDFKit scores lower           |
| Sign in with Apple                    | Google-only sign-in is likely rejected by App Review (guideline 4.8)                       | Offer Apple and Google on iPhone; one Firebase account either way                          |
| Push on iOS                           | Data-only pushes are throttled or dropped when the app is closed                           | Send visible notifications for the feed; small APNs change on the server                   |
| App size and memory                   | ONNX Runtime plus two models add tens of MB; older iPhones have less memory                | Load models on demand, free them in the background; measure on the oldest supported iPhone |
| Background work                       | iOS stops long imports and OCR when the app leaves the screen                              | Show progress, resume an interrupted import, use background tasks for long scans           |
| Mac and Apple account                 | iOS cannot be built or signed without them                                                 | Bru's Mac and Apple Developer account, or GitHub macOS runners for CI builds               |
| Store review and privacy              | Apple checks the privacy manifest, labels and offline claims                               | Privacy manifest from day one; no tracking; analytics opt-in and off by default            |
| Merge timing with the Android rebuild | The Swift port must start from a settled engine and then track every Android engine change | Port after the Android rebuild settles; parity check in CI flags any drift                 |

## New additions iOS makes possible

These are ideas for Bru to pick from, not part of the first iOS build.

- **Share sheet import:** send a PDF from Mail, WhatsApp or Files straight into DoRe.

- **Live Text and camera scan:** scan a paper with the camera (VisionKit document scanner) and ask about it at once.

- **Siri and Shortcuts (App Intents):** "Ask DoRe when my lease ends" without opening the app.

- **Spotlight:** find a document or a past answer from the home screen search, kept on the phone.

- **Home Screen and Lock Screen widgets:** latest community posts, or a pinned question.

- **Face ID lock** for the vault, on top of encryption.

- **iPad layout** with the document and chat side by side; Apple Pencil to mark a passage and ask about it.

- **Listen with CarPlay or AirPods controls** for Community publications.

- **Apple's on-device models (Foundation Models framework)** exist on newer iPhones, but they are generative, so they stay out under the no-generative-AI rule unless Bru changes it.

## Decisions for Bru

1.  Approach: decided, option C (separate Swift engine).

2.  Add Sign in with Apple next to Google on iPhone (needed for App Store approval).

3.  Do you have a Mac and an Apple Developer account, or should CI on GitHub's macOS runners be the build path?
