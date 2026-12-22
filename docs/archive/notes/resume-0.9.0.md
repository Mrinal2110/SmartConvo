# dore 0.9.0 build: resume note (paused 15 Dec 2026)

Branch `claude/project-thread-h1hfeq`, local commit 435f6a1. Nothing pushed to GitHub, nothing deployed.
Note: the cloud container is temporary. If this session expires, the unpushed commit is lost, so push (with Bru's OK) before long gaps.

## Done
- Engine: document profile (name, address, phone, email), statement header fields, four answer checks (type, evidence, math, confidence). All engine tests pass; paraphrases 123/124 (was 44).
- Community fixes: "null" on drafts, upload fallback through the API, pull to refresh.
- App: new navigation (swipe tabs, back goes one step, opens on dore without keyboard), document chats with menu, long-press answer menu (Did I make a mistake? / Report), My Space redesign (tap opens the file's chat, round + button, tags), Settings screen (theme, text size, voice speed, files, usage, testing toggle, sign out, delete account), Talk to dore full-screen voice mode.
- Fonts (Pacifico logo, Nunito titles, Carlito body), pure black dark mode, name "dore" 0.9.0.
- Backend (not deployed): answer reports + review, delete account, upload fallback, PUT /me/profile for @username.
- Last successful compile was after Settings/Talk/My Space.

## In progress (not compiled yet)
- Sign-in with Google or email + password, email confirmation screen, setup page (name, @username, where files are kept). Files: communitiesOn/.../Account.kt, Dore.kt, CommunitiesEntry.kt StartGate(vm).

## Next
1. Compile (`./gradlew :app:compileDebugKotlin -Pdore.communities=true -Pdore.apiUrl=...`) and fix errors.
2. Apply text size app-wide; voice speed and read-aloud in chats.
3. Compile the offline flavour and the androidTest screenshot tour.
4. Build the APK, test on the emulator, report to Bru with the APK.
5. Only after Bru's go: push to Git, deploy backend, enable Email/Password in Firebase.
