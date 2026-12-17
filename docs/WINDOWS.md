# dore for Windows (beta 0.8.0)

The Windows app is `desktop/`: Kotlin with Compose Multiplatform Desktop. It runs the same `engine/` as Android, unchanged, so answers match the phone word for word. Only the platform edges are Windows-specific.

This first version is **My Space only**: add files, ask about them, nicknames, Stacks, encrypted storage, Google sign-in at start and opt-in usage stats. Communities, meaning search (MiniLM and MobileBERT), OCR for scans, voice and the original viewer come in later steps.

| Part | Windows |
|---|---|
| Answers | `engine/` as is (Library, AnswerEngine, AskQueue) |
| PDF | Apache PDFBox 2.0.27, the same code line as PDFBox-Android |
| Storage | SQLite (`sqlite-jdbc`) in `%LOCALAPPDATA%\DoRe\dore.db`, the Android tables plus `nicknames` |
| Encryption | Same `v1:` AES-GCM envelope as Android. The data key is wrapped with Windows DPAPI (current user) |
| Sign-in | Google in the system browser (loopback with PKCE), exchanged for a Firebase session through Firebase Auth's REST API. Kept sealed in the vault |
| Usage stats | Off by default. Event names only from `design/analytics.json`, sent to `POST /v1/c/me/usage` |
| Look | Colours and motion read from `design/tokens.json` at start-up. Fonts shared with Android (`app/src/main/res/font`) |
| Nicknames, @ and # | @ picks a file by nickname or title, # picks a stack. The original file name never changes |

## Build and run

```
./gradlew :desktop:test                                  # tests (DPAPI test runs on Windows only)
./gradlew :desktop:run -Pdore.googleClientId=... -Pdore.googleClientSecret=... -Pdore.firebaseApiKey=...   # local run (sign-in is always required)
./gradlew :desktop:packageMsi :desktop:packageExe        # installers, on Windows
./gradlew :desktop:test --tests "*Screenshots*" -Pdore.shotsDir=out   # render the screens to PNGs
```

CI: `.github/workflows/windows.yml` runs the tests on `windows-latest`, renders the screens, packages the MSI and EXE and publishes them as a GitHub pre-release (`dore-<version>-windows-<commit>`). Windows runners use Actions minutes at 2x, so it runs only when asked: start it from Actions > Windows desktop > Run workflow, or push a tag such as `windows-v0.8.0-beta`. It does not run on ordinary pushes or pull requests.

## Turning on sign-in (one-time, owner)

1. In Google Cloud console for project `dore-2b071`, go to APIs & Services, then Credentials, then Create credentials, then OAuth client ID, and choose **Desktop app**. Name it "dore Windows".
2. In the repository's Actions settings, add:
   - Variable `DORE_DESKTOP_CLIENT_ID`: the client ID.
   - Secret `DORE_DESKTOP_CLIENT_SECRET`: the client secret. Google treats desktop secrets as non-confidential, but it is kept out of the repository anyway.
   - Variable `DORE_FIREBASE_API_KEY`: the Firebase Web API key (Firebase console, Project settings, General). It is the same public key the Android app ships in `google-services.json`.
   - Variable `DORE_API_URL`: the dore-api address, for usage stats.
3. Run the "Windows desktop" workflow again. Without these values, the app opens to "Sign-in isn't set up in this build".

App Check: Windows has no Play Integrity. Until a desktop App Check token exists on the server, Windows calls rely on the Firebase ID token and rate limits, so the server's App Check stays in `monitor` mode for them.

## Screens

![Sign-in](windows/1-sign-in.png)
![My Space](windows/3-my-space.png)
![Ask dore](windows/5-dore-chat.png)
![Ask dore, dark](windows/6-dore-chat-dark.png)
