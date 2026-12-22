# Windows: porting notes for Android 0.9.0 (local learning, nothing pushed)

Source: /mnt/project-files/build-notes/dore-0.9.0.bundle (HEAD e83e151, needs cc7bb96 from dore/beta).

## Checked 2026-12-16
- The Windows branch merges cleanly onto the bundle (trial merge in a temp worktree).
- engine tests and the desktop tests pass on the merged tree, so the new engine (Holder profile,
  StatementFields, AnswerChecks with confidence) works on Windows with no desktop changes.

## Port list when Android is done
1. Wordmark: tokens now point wordmark.ttf at Pacifico. Windows currently prefers system Calibri:
   drop the Calibri path and use the bundled file. Body Carlito, headings Nunito (fonts from res/font).
2. Show AnswerRecord.confidence: UNSURE answers as "I think it's X, check p.N".
3. Nocturne colours (tokens/kit), kit icons (res/drawable/nk_*.xml -> SVG on desktop), panorama art
   (res/drawable-nodpi/scene_*.webp) on Home with time-of-day greeting.
4. My Space as Timeline with #stack chips, round + (Add a file, Paste text), search.
5. One chat per document with the menu; answer right-click: Copy, Show page, Did I make a mistake?, Report.
6. Settings (theme, text size, files, usage, "Show what dore read", sign out, delete account).
7. Email sign-in + setup page (Firebase REST: signUp, signInWithPassword, sendOobCode).
8. Voice (Talk/Listen): later on desktop.
9. version.json moves to 0.9.0: MSI version follows automatically.

## Update 2026-12-16 (bundle 0237438, Android built locally, not pushed)
- No engine or design changes since e83e151, so the merge and test result above still holds.
- Screens in /mnt/project-files/builds/screens/: Timeline My Space (All files, + New stack, featured
  newest file with Chat / Talk to dore, round amber +), Settings (profile card with Edit; Theme
  System/Light/Dark; Text size slider with preview; Voice speed; voice language en/hi/te with voice packs;
  where files are kept; followed folders; delete account).
- Desktop equivalents: "Follow a folder" -> watched Windows folders (Documents, Downloads) with
  auto-import; "Share to dore / Open with dore" -> Explorer "Open with" file association plus drag-drop
  (already there). Voice packs/Talk stay later on desktop.
- Accounts: sign-in -> verify email -> setup (name, @username via PUT /me/profile, unique across people
  and communities; on Windows, files are kept on this PC only).

## Update 2026-12-16 11:44Z (backend 0.9.1 live, commit 7c05178 on claude/project-thread-h1hfeq)
- Mostly Community endpoints (discover, covers, discussions, reactions, activity): out of scope for Windows.
- Relevant to Windows setup page: username availability check and set_profile/edit_profile (now work for
  unverified email accounts). Client reference: app/src/communitiesOn/.../Api.kt.
