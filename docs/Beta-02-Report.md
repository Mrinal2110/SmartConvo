# DoRe · Beta 02 engineering review

14 December 2026 · Internal Android debug build · Local baseline `a9b7eb0`

## Reading and conversation

Home now opens directly to DoRe. Fresh installs use Personal. Saved Merchant and Personal selections remain separate. Switching libraries clears the chat and draft. The package ID and SQLite v1 schema are unchanged. Home uses the device clock and most recent import. No name, temperature, notification or message is invented.

Swipe right to My Space or tap the tab. Add a PDF with text, a DOCX or a TXT file, then select Read. The reader shows extracted text with page markers where available. Selecting Ask about this reading chooses that revision. Changing the scope clears the previous chat. The reader is not a facsimile of the original page and does not reconstruct table layout.

Swipe left from Home to Communities. The tab explicitly says it is disconnected. There is no live community service, messaging, weather, scanning or notification integration. The project exposes SQLite on the phone. No cloud database credentials, connection or migrations were required. No external user data was accessed.

Design follows the existing HTML study and its hand-drawn mark. The [UI UX Pro Max Compose reference](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill/blob/main/src/ui-ux-pro-max/data/stacks/jetpack-compose.csv) informed swipe alternatives, state handling, accessible controls and lazy rendering. No downloaded script, skill installation or extra UI dependency was needed.

## Evidence and accuracy

Three new regressions failed on the original beta. A fridge warranty incorrectly used a laptop purchase date in a TXT file and a PDF page. A stated warranty expiry could also be overridden by calculated arithmetic.

The new engine prioritizes matching stated expiry fields and quotes their source. Repeated labels that leave product identity unclear block the date. Without a named subject, calculation requires a source containing just the two separate single-line input blocks. Calculations are labeled and show the inputs. When the date cannot be established, the answer cites the available term and declines to supply a date. A fourth regression checks a stated date under a different unidentified product.

The additional checks cover both input orders, several unfamiliar field labels, a combined PDF, explicit expiry, and unrelated explicit dates. These are targeted safeguards. Record grouping still relies on labels, sections and pages. The stricter rule can decline a correct calculation when an unnamed card has additional fields. The engine cannot establish every possible relationship or interpret all prose. A larger independently annotated evaluation is needed before real-world accuracy claims.

## Validation

The offline Gradle run completed successfully with JDK 17 and the local Android SDK.

```sh
./gradlew --offline --max-workers=3 :engine:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --continue
```

- 52 engine and 4 application JVM tests passed. Zero failures, errors or skipped tests. The application tests cover session logic. Device checks are separate.
- Lint completed with 0 errors, 9 warnings and 2 hints. Findings include three trust-manager warnings in a transitive library, target API, four Kotlin extension suggestions and the large decorative vector. The offline run does not establish current dependency security. Gradle also reported repeated Kotlin plugin loading and multiple daemon sessions.
- Debug signing verified. APK permissions show only the app-specific dynamic receiver permission. SHA-256 is `d2b1911b342280fabccb35e234439ba092d1bb9f1d22aa0108702d9e6a873bcd`.
- The GitHub Actions workflow now runs app JVM tests and lint as well as engine tests and APK assembly. It has not run remotely. No remote push or production deployment was needed.

## Android 14 emulator

On a fresh, disposable emulator I opened Home, swiped to Communities, navigated to My Space and imported a synthetic TXT file through Android Downloads. I opened the reader and selected Ask about this reading. The first automation attempt failed to match a leading space on Add reading, the Recent picker was initially empty and Android input automation submitted an incomplete question. I adjusted the button spacing, opened Downloads directly and repeated the question with the complete input verified before Send.

The final debug APK installed over the intermediate build and launched with the reading still present in SQLite. The four source lines were:

```text
Appliance: Fridge
Warranty: 36 calendar months after purchase
Appliance: Laptop
Purchase date: 15 January 2024
```

For “When does the fridge warranty expire” the actual answer was “Warranty: 36 calendar months after purchase. I couldn't verify a matching purchase date.” The citation opened Appliances.txt, line 2 and displayed the exact warranty text. No laptop date appeared in the answer. The emulator was shut down.

## Before wider testing

- Continue to use synthetic data. The SQLite database is app-private and excluded from backup, without dedicated application-level encryption. Inspect clipboard handling, parser advisories and storage protection before importing sensitive records.
- Test larger reading collections, rotation, large fonts and TalkBack on physical phones. Verify representative PDF and DOCX data end to end. This pass did not test production deployment, remote services, release signing or a physical phone.
- Local main has no Git remote and one local baseline commit. The complete patch was checked against the saved SmartConvo main snapshot, including firmware workflow removal. It collects both beta stages, documentation and the earlier hardware and speech removal. Apply to a branch based on the matching GitHub history for review. Do not stack it on the old partial patch.
