# DoRe reference repo review

Dec 15, 2026 @Bru

## Summary

The useful material across all 119 sources is mostly design rules and tokens to port into Compose and SwiftUI, not code to depend on. None of the UI libraries run on Android, iOS or Kotlin desktop, so DoRe takes their numbers and patterns and writes its own components. The SmartConvo repo has no design-system module yet (only themes.xml), so the first concrete step is a ui/theme package holding the token sheet at the end of this doc.

**Take first (highest value for DoRe):**

1.  **open-design kami, warm-editorial and claude systems** (Apache-2.0). These are the closest match to ink-on-ivory with a serif display: warm-only greys, a single accent covering 5% of a screen or less, tabular numbers, and two elevation levels only.

2.  **taste-skill motion rules** (MIT). Exact durations, one ease-out curve, 2 px lift, 0.985 press scale, no bounce, and "scrolling moves nothing". Port them as Compose tween specs.

3.  **daisyUI dock** (MIT). A 0.5 px hairline at 5% ink, 64 dp plus safe-area height, 11 sp labels and a 24 to 40 dp active bar. This is a ready spec for the My Space / DoRe / Community bottom bar.

4.  **Ant Design seed → map → alias tokens** (MIT). Derive the whole palette and type scale from a few seeds so iOS, Android and Windows stay in step.

5.  **Chakra semantic tokens** (MIT). Name colours by role (bg.subtle, fg.muted, border.emphasized) with light and dark values, rather than by hue.

6.  **Vant and Vuetify mobile patterns** (MIT). Floating panel with snap anchors, swipe cell, pull-to-refresh, text ellipsis with expand, confirm-edit, snackbar queue and empty state.

7.  **ui-ux-pro-max jetpack-compose.csv and swiftui.csv** (MIT). Checklists of about 50 rules each, usable as code review gates.

**For the reader and My Space:** study OpenReader for progressive voice playback, word highlighting and layout-aware PDF parsing, and Yomitomo for highlights with thought threads, distilled notes and cited local memory. Both are MIT.

**For Community:** take Mastodon's safety controls (content warnings, filters, who-can-reply, report flow), diaspora's per-post audience picker, and HumHub's Spaces. All three are AGPL, so ideas only.

**Skip:** react-bits effects (Commons Clause, and loud for DoRe), layui and MudBlazor (web admin and Blazor), open-higgsfield (no licence), Awesome-Design-Tools (dated 2020 list), MVPArms, asoft, WSABuilds, and the AGPL or GPL voice and tool repos as code sources.

| Platform                           | What to take                                                                                                                                       |
|------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------|
| Android (Compose)                  | Token sheet, dock spec, motion specs, Vant patterns, Compose checklist, MASVS tests, NowInAndroid layering from the dpconde skill                  |
| iOS (SwiftUI)                      | Same token sheet as Swift constants, SwiftUI checklist, xtool plus ios-builder build path                                                          |
| Windows (Kotlin desktop, My Space) | Same tokens via Compose Desktop, Metrolist's desktop caption bar, menu bar and shortcuts overlay as ideas, Vuetify command palette and hotkey idea |
| Process                            | Karpathy guidelines in CLAUDE.md, taste-skill copy tells for in-app wording                                                                        |

## Design and UI

Every repo here is web (React, Vue, Tailwind, Blazor or jQuery), so DoRe ports values and patterns rather than importing code. Verdicts at a glance:

| Repo                                                                                  | Licence              | Verdict          | Main value for DoRe                                 |
|---------------------------------------------------------------------------------------|----------------------|------------------|-----------------------------------------------------|
| [nexu-io/open-design](https://github.com/nexu-io/open-design)                         | Apache-2.0           | Adopt ideas      | Editorial design systems that match ink-on-ivory    |
| [Leonxlnx/taste-skill](https://github.com/Leonxlnx/taste-skill)                       | MIT                  | Adopt ideas      | Motion numbers and anti-generic copy rules          |
| [saadeghi/daisyui](https://github.com/saadeghi/daisyui)                               | MIT                  | Adopt ideas      | Bottom dock spec, compact theme variables           |
| [ant-design/ant-design](https://github.com/ant-design/ant-design)                     | MIT                  | Adopt ideas      | Seed-derived token architecture, easing curves      |
| [chakra-ui/chakra-ui](https://github.com/chakra-ui/chakra-ui)                         | MIT                  | Adopt ideas      | Semantic colour roles, duration and tracking scales |
| [youzan/vant](https://github.com/youzan/vant)                                         | MIT                  | Adopt ideas      | Mobile-first component patterns                     |
| [vuetifyjs/vuetify](https://github.com/vuetifyjs/vuetify)                             | MIT                  | Selective        | Component inventory checklist                       |
| [alexpate/awesome-design-systems](https://github.com/alexpate/awesome-design-systems) | Public domain        | Reference        | Where to read Apple HIG, Material, Fluent           |
| [open-pencil/open-pencil](https://github.com/open-pencil/open-pencil)                 | MIT                  | Tool             | Design editor and token extraction                  |
| [DavidHDev/react-bits](https://github.com/DavidHDev/react-bits)                       | MIT + Commons Clause | Inspiration only | Two or three micro-interactions                     |
| [goabstract/Awesome-Design-Tools](https://github.com/goabstract/Awesome-Design-Tools) | MIT                  | Skip             | List last updated 2020                              |
| [wide-trace/open-higgsfield](https://github.com/wide-trace/open-higgsfield)           | None found           | Skip             | A few gallery UX ideas                              |
| [layui/layui](https://github.com/layui/layui)                                         | MIT                  | Skip             | jQuery-era admin UI                                 |
| [MudBlazor/MudBlazor](https://github.com/MudBlazor/MudBlazor)                         | MIT                  | Skip             | C# Blazor Material                                  |

### open-design (Apache-2.0)

An AI design workspace that ships 150+ DESIGN.md design systems, each with tokens, components and usage notes. Most entries are generic, but three are close to DoRe's look and worth copying into a DoRe DESIGN.md.

- **kami**: parchment \#f5f4ed canvas, ivory \#faf9f5 cards, warm sand \#e8e6dc buttons. One accent that covers 5% of a surface or less. All greys warm (R ≈ G \> B), never blue-grey. Serif carries hierarchy at a single weight (500). Line heights 1.10 to 1.55. tabular-nums on every column of figures. Ring or "whisper" shadows, never hard ones.

- **warm-editorial**: type scale 12 · 14 · 16 · 20 · 28 · 40 · 56 · 80; body line height 1.6, display 1.2; -0.02em tracking above 40 px. Two elevation levels only (flat, and raised at y 2 / blur 16 / 6% ink). Inputs are underline-only with the accent on focus. Radius between 8 and 24. Numbers that matter set in the serif. Never pure black or pure white.

- **claude**: a full warm-neutral ramp to borrow for DoRe's greys: \#141413, \#30302e, \#3d3d3a, \#4d4c48, \#5e5d59, \#87867f, \#b0aea5, with borders \#f0eee6 and \#e8e6dc.

- **atelier-zero**: Roman-numeral section markers and hairline rules, a good fit for My Space headers and the reader.

- **The DESIGN.md format itself** (theme, colour roles, type, spacing, components, motion, voice, do and don't) is a good template for one DoRe design spec shared by Android, iOS and Windows.

- **Where:** all platforms. **Skip:** the hosted product, the brand-imitation systems (Apple, Tesla and so on), and the generic "luxury" and "elegant" entries, which are placeholder blue or black.

### taste-skill (MIT)

An agent skill for marketing websites. The page rules do not apply to an app, but its motion and copy references are the most precise in the set.

- **Motion tokens:** hover in 150 ms, out 120 ms, press 90 ms, panel open 200 ms, close 120 ms, indicator slide 240 ms, image 600 ms in and 400 ms out.

- **Curves:** one UI ease-out cubic-bezier(.2,.8,.2,1); one entrance curve (.22,1,.36,1); one travel curve (.65,0,.35,1). No bounce or overshoot anywhere.

- **Distances:** card lift 2 px, image zoom 1.02 to 1.03, arrow nudge 3 px, menu drop 6 px, press 1 px down plus scale 0.985.

- **Rules worth adopting:** animate transform and opacity only; nothing fades in on scroll; each screen has at most one entrance moment; every motion has a stated purpose; the screen reads correctly with motion off.

- **Tabs:** one indicator that slides by transform; panels keep a fixed height so the layout never jumps. This suits the DoRe top-level switches.

- **Copy tells** (copy-tells.md): ban list for in-app text (seamless, elevate, unlock, empower, powerful, robust…) and patterns like "The result? …". Useful for DoRe's companion voice and onboarding copy.

- **Where:** Android, iOS and Windows motion; copy everywhere. **Skip:** the website builder, shaders, photo scripts and browser gate.

### daisyUI (MIT)

A Tailwind component plugin with 60+ components and 35 themes, each defined in about 30 variables.

- **dock = DoRe's bottom bar spec:** height 64 dp plus the bottom safe-area inset; top border 0.5 px at 5% of the text colour; label 11 sp; items capped at 128 dp wide; active item shows a pill under the icon that grows from 24 to 40 dp wide in 100 ms; pressed state is 80% opacity.

- **Theme shape:** a full theme is three base surfaces (base-100/200/300), one content colour, primary/secondary/accent/neutral with a matching -content each, four status colours, three radii (selector, field, box), border width, and two toggles --depth (subtle shading) and --noise (paper grain). That is a compact contract for DoRe's Kotlin ColorScheme and Swift equivalent.

- **Themes to study:** silk (warm off-white, ink primary), caramellatte (ivory with black primary), lofi (pure ink and white). The optional noise grain is a cheap way to make ivory feel like paper.

- **Components worth a look:** stat, timeline, diff, status, skeleton, swap, fab, textrotate.

- **Where:** Android and iOS bottom bar; theme contract on all platforms. **Skip:** Tailwind itself and the loud themes.

### Ant Design (MIT)

The large enterprise React system. Its value for DoRe is the token engine, not the components.

- **Seed → map → alias tokens:** about 20 seed values (primary colour, base font size, radius, size unit 4, motion unit 0.1 s) generate every other token. DoRe can keep one seed file and generate Kotlin and Swift from it.

- **Type scale formula:** size = base × e^(i/5), rounded to even numbers; line height = (size + 8) / size. With a 15 sp base this gives a natural, non-arbitrary scale.

- **Easing set:** easeOutQuint (.23,1,.32,1) for sheets and entrances; easeInOut (.645,.045,.355,1) for shared-element moves; easeOutCirc (.08,.82,.17,1) for quick settles.

- **Global switches:** motion: false and wireframe: true as single theme flags, useful for reduce-motion and design review.

- **Where:** design-token pipeline for all platforms. **Skip:** components, the blue palette and the 14 px admin density.

### Chakra UI (MIT)

A React system rebuilt on recipes and semantic tokens. It also ships agent skills (skills/chakra-ui-builder).

- **Semantic colour roles** with light and dark values in one place: bg, bg.subtle, bg.muted, bg.emphasized, bg.inverted, bg.panel, fg, fg.muted, plus status backgrounds. DoRe should name tokens the same way (ink, inkMuted, ivory, ivorySubtle, gold), never by hue.

- **Duration scale:** 50 · 100 · 150 · 200 · 300 · 400 · 500 ms, plus ease-in-smooth (.32,.72,0,1), a good curve for bottom sheets.

- **Tracking scale:** -0.05, -0.025, 0, 0.025, 0.05, 0.1 em. Use the negative steps on the serif display and 0.05 to 0.1 em on small caps labels.

- **Recipes and slot recipes:** a variant is a named bundle of styles per part. In Compose this maps to a ButtonStyle data class with primary, quiet and ghost variants instead of ad-hoc modifiers.

- **Components to mirror:** empty-state, data-list, stat, tour (first-run coach marks), floating-panel, segment-group, pin-input, toast.

- **Where:** all platforms. **Skip:** the React runtime.

### Vant (MIT)

A mobile-first Vue library from Youzan with about 70 components designed for phones, so the closest in behaviour to DoRe.

- **floating-panel:** a bottom sheet with snap anchors (for example 100 dp and 60% of height) that the user drags between. Good for the DoRe companion panel or reader controls.

- **swipe-cell** (swipe a row to reveal actions), **pull-refresh**, **text-ellipsis** (clamp with an expand toggle), **rolling-text** (digit roll for counters), **notice-bar**, **index-bar** (alphabet rail), **password-input plus number-keyboard** (an app PIN lock), **watermark**, **skeleton**, **share-sheet**, **action-sheet**.

- **Density reference:** spacing 4 · 8 · 12 · 16 · 24 · 32; durations 200 and 300 ms; pressed opacity 0.6; disabled opacity 0.5.

- **Where:** Android and iOS interaction patterns. **Skip:** its blue and red colours and e-commerce widgets (coupon, address, submit bar).

### Vuetify (MIT)

A Material component framework for Vue with 120+ components. Use it as a completeness checklist.

- **Worth mirroring:** VConfirmEdit (edit with explicit save and cancel), VSnackbarQueue (one toast at a time, queued), VEmptyState, VCommandPalette and VHotkey (for Windows My Space), VPullToRefresh, VMediaProgressBar and VAudio (for the reader), VOtpInput, VSkeletonLoader, VDefaultsProvider (set defaults for a subtree, like a Compose CompositionLocal).

- **Where:** Android, iOS, Windows. **Skip:** Material styling, which pulls away from DoRe's look.

### awesome-design-systems (public domain)

A curated table of 160+ public design systems.

- **Read:** Apple Human Interface Guidelines (iOS), Material Design (Android), Microsoft Fluent (Windows), and Mailchimp's content style guide for voice.

- **Where:** platform references. **Skip:** the long tail of web-only systems.

### OpenPencil (MIT)

An open-source design editor that opens .fig, .pen and .sketch, with a CLI, MCP server and token extraction.

- **Take:** use it as the free design tool for DoRe screens, and use openpencil token analysis and lint (naming, layout, accessibility) to keep designs matched to the token sheet.

- **Where:** design workflow. **Skip:** its Vue SDK and cloud.

### React Bits (MIT plus Commons Clause)

About 200 animated React components. You may use ideas in a paid app but may not redistribute or port the components themselves.

- **Ideas only:** HoldButton (press-and-hold to confirm), SwipeToast, VoicePill (a listening indicator for the DoRe companion), ThoughtLine (a thinking indicator), BlurText for a single entrance, CountUp.

- **Skip:** backgrounds, cursors, shaders and glass. Re-implement any idea from scratch in Compose rather than porting code.

### design-engine (GPL-3.0, used as a tool)

An agent skill for designing web, mobile, desktop and email interfaces. It interviews you, proposes directions with sample screens, saves an agreed design library that later sessions reuse, builds the screens and checks them. It is very active (updated 15 December 2026) and, unlike taste-skill, it covers native Android, iOS and Windows, so it is the most useful design skill in this set for DoRe. Using a GPL skill to produce designs does not make DoRe's code GPL; just don't copy its files into the app.

- **Brand layer vs platform layer** (multi-target.md): share the brand (accent, serif, ivory, voice, icon meaning) and let each platform draw its own navigation, sheets, back behaviour and system controls. It ships an iOS vs Android table: segmented control vs segmented button, floating tab bar vs navigation bar, sheet with detents vs modal bottom sheet with a drag handle, banner with undo vs snackbar. This is exactly the rule DoRe needs across Kotlin, Swift and Windows.

- **One DESIGN.md with a platform mapping table**: each brand token mapped to its slot on each platform (gold → iOS tint, Material 3 seed, WinUI accent).

- **Current platform facts, verified 14 December 2026:** Android 17 with Compose Material3 1.5 (Expressive), corner scale 4 · 8 · 12 · 16 · 20 · 28 · 32 · 48, 4 dp spacing with 16 dp side insets; iOS 27 with Liquid Glass; Windows 11 26H2 with WinUI 3, Mica extended into the title bar, 8 px window corners.

- **Review mode:** "What's wrong with this screen?" returns ranked findings without changing files. Useful before each release on the CI screenshots.

- **Checks:** contrast, touch target size, inset and consistency probes, plus an anti-generic scan.

- **Where:** design work for all three platforms. **Note:** its native defaults lean on Material dynamic colour and Liquid Glass; tell it DoRe's fixed ink, ivory and gold brand layer first so it does not override them.

### Android View-era libraries and ComposeCookBook

Five of these are libraries for the old XML View system. DoRe is Jetpack Compose, which already has built-in equivalents, so skip them all.

| Repo                                                                                                | Licence    | Last update | Compose equivalent                                   |
|-----------------------------------------------------------------------------------------------------|------------|-------------|------------------------------------------------------|
| [scwang90/SmartRefreshLayout](https://github.com/scwang90/SmartRefreshLayout)                       | Apache-2.0 | Nov 2024    | PullToRefreshBox in Material3                        |
| [Tencent/QMUI_Android](https://github.com/Tencent/QMUI_Android)                                     | MIT        | Jul 2023    | Your own ui/theme components                         |
| [mikepenz/MaterialDrawer](https://github.com/mikepenz/MaterialDrawer)                               | Apache-2.0 | Dec 2026    | ModalNavigationDrawer; DoRe uses a bottom bar anyway |
| [ksoichiro/Android-ObservableScrollView](https://github.com/ksoichiro/Android-ObservableScrollView) | Apache-2.0 | Feb 2016    | LazyListState and TopAppBarScrollBehavior            |
| [Bearded-Hen/Android-Bootstrap](https://github.com/Bearded-Hen/Android-Bootstrap)                   | MIT        | Jul 2017    | None needed                                          |

[**Gurupreet/ComposeCookBook**](https://github.com/Gurupreet/ComposeCookBook) (MIT, updated November 2026) is the exception: a sample app of Compose lists, widgets, animations and full demo screens. Use it as a quick lookup for how to build a given layout or animation in Compose. Skip its demo clones of Spotify, Instagram and others as design references; they are the opposite of DoRe's look.

### Skip list

- **Awesome-Design-Tools** (MIT): a tools directory last updated in September 2020; links are stale.

- **open-higgsfield** (no licence file, so all rights reserved): a web AI-video studio. Two UX ideas are fine to copy as ideas: deletion undo for 6 seconds with a draining hairline, and empty states that offer a starter prompt.

- **layui** (MIT): a jQuery-era Chinese admin UI; nothing for a premium mobile app.

- **MudBlazor** (MIT): Material for C# Blazor; DoRe's Windows app is Kotlin, so only the ExitPrompt (unsaved-changes guard) and SplitPanel ideas carry over.

## Architecture and security

Use NowInAndroid-style layering via the dpconde skill and OWASP MASVS as the security bar; the two older architecture repos are history, not templates.

| Repo                                                                                          | Licence      | Verdict                       | Take                                                                                                                                                                                                                                                                                             | Where        |
|-----------------------------------------------------------------------------------------------|--------------|-------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------|
| [dpconde/claude-android-skill](https://github.com/dpconde/claude-android-skill)               | MIT          | Adopt                         | UI / domain / data layers, offline-first Room with Flow, Hilt, convention plugins, multi-module, testing guide. Install as a Claude Code skill for SmartConvo work. Marked WIP, last updated December 2025.                                                                                      | Android      |
| [OWASP/mastg](https://github.com/OWASP/mastg)                                                 | CC BY-SA 4.0 | Adopt as checklist            | 114 Android tests grouped by MASVS area: STORAGE 12, CRYPTO 12, AUTH 5, NETWORK 18, PLATFORM 26, CODE 15, RESILIENCE 19, PRIVACY 7. For an on-device companion, STORAGE, CRYPTO and PRIVACY come first (Keystore-backed keys, no secrets in backups, data_extraction_rules.xml already present). | Android, iOS |
| [android10/Android-CleanArchitecture](https://github.com/android10/Android-CleanArchitecture) | Apache-2.0   | Reference only                | The use-case layer idea. Java, RxJava and Dagger, last commit 2020.                                                                                                                                                                                                                              | None         |
| [JessYanCoding/MVPArms](https://github.com/JessYanCoding/MVPArms)                             | Apache-2.0   | Not adopted (earlier verdict) | Nothing; MVP plus RxJava does not fit Compose.                                                                                                                                                                                                                                                   | None         |

### Security scanning tools

All three are tools DoRe runs against its own APK, not code it ships, so their licences do not affect the app. Together with the MASVS checklist above they form a complete security pass.

| Repo                                                                                              | Licence             | Verdict     | How DoRe uses it                                                                                                                                                                                                                                                                                                            |
|---------------------------------------------------------------------------------------------------|---------------------|-------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [MobSF/Mobile-Security-Framework-MobSF](https://github.com/MobSF/Mobile-Security-Framework-MobSF) | GPL-3.0 (tool only) | Adopt       | Run its Docker image against each release APK, and later the iOS IPA. Its static scan reports manifest risks (exported components, cleartext traffic, backup flags), weak crypto, hard-coded secrets and tracker libraries, mapped to MASVS. Run it before each release, not on every commit, because a scan takes minutes. |
| [dwisiswant0/apkleaks](https://github.com/dwisiswant0/apkleaks)                                   | Apache-2.0          | Adopt in CI | Decompiles the APK and searches it with about 100 patterns for API keys, tokens and private URLs. Fast enough for every CI build; fail the build on any match. Last update August 2025, but stable.                                                                                                                         |
| [ashishb/android-security-awesome](https://github.com/ashishb/android-security-awesome)           | Apache-2.0          | Reference   | A maintained list of Android security tools (static and dynamic analysis, reverse engineering, fuzzing). Use it to pick extra tools, for example Frida to test the app on a rooted phone.                                                                                                                                   |

Suggested order: apkleaks on every CI build, MobSF before each release, and a manual MASVS review for STORAGE, CRYPTO and PRIVACY once before launch.

**Privacy audit: [Verlintas/NOIR](https://github.com/Verlintas/NOIR)** (MIT, Kotlin CLI, version 0.8.0 on 12 December 2026). Audits what an Android app can leak: it maps each permission to the data it exposes (location, contacts, microphone, files and so on), pulls every network URL out of the app's code, flags manifest risks (exported components, cleartext traffic, backups, debuggable), and scores the result. It can audit APK files offline without a phone, and noir policy init / noir policy check save a baseline and fail CI when something drifts. **Adopt in CI** next to apkleaks: a new permission or an unexpected tracker domain in DoRe's APK then fails the build. That backs up DoRe's on-device privacy promise with a check, not just a claim. Its README is mostly in Chinese; run it only on DoRe and your own devices.

**Learning: [Hacker0x01/hacker101](https://github.com/Hacker0x01/hacker101)** (CC BY-NC-SA 4.0, course material only; last update February 2025). HackerOne's free security course, teaching how attackers break apps so builders can defend them. The sessions most relevant to DoRe: **Threat Modeling** and **Secure Architecture** (do these first), **Mobile Crash Course** plus the Android and iOS sessions (the app), **Web In Depth**, **SSRF**, **File Uploads**, **Cookie Tampering** and **Password Storage** (the Cloud Run server and analytics endpoint). Pair it with a short threat model of Community: who can read or write which Firestore documents, and what an attacker gains from the analytics endpoint.

## Voice and reader

None of these ship inside DoRe now; they inform how the reader and companion voice should feel and what to add later.

| Repo                                                                                        | Licence    | Verdict                   | Take                                                                                                            |
|---------------------------------------------------------------------------------------------|------------|---------------------------|-----------------------------------------------------------------------------------------------------------------|
| [gastonmorixe/elevenlabs-reader-cli](https://github.com/gastonmorixe/elevenlabs-reader-cli) | None found | Experience reference only | Stream-while-reading flow and word-level playback sync. It depends on private ElevenLabs tokens, so no code.    |
| [jamiepine/voicebox](https://github.com/jamiepine/voicebox)                                 | MIT        | Later idea                | Local voice studio (clone, generate, dictate). Too heavy for the phone; a candidate for Windows My Space later. |
| [myshell-ai/OpenVoice](https://github.com/myshell-ai/OpenVoice)                             | MIT        | Later idea                | Tone-colour cloning and style control (emotion, pauses, rhythm). Server or desktop scale, not on-device.        |
| [debpalash/VoiceStudio](https://github.com/debpalash/VoiceStudio)                           | AGPL-3.0   | Reference only            | Product ideas for a narrate and dictate studio. AGPL means no code in DoRe.                                     |

For the reader UI, pair these with Vuetify's VMediaProgressBar idea and Vant's floating-panel for player controls.

## Android reference app: Metrolist

[MetrolistGroup/Metrolist](https://github.com/MetrolistGroup/Metrolist) is GPL-3.0, so read it for patterns and copy no code. It is now Compose Multiplatform (931 files in commonMain, plus Android, iOS and desktop targets), which makes it the best working example in this set of one Kotlin UI running on Android and desktop.

- **Player patterns:** MiniPlayer that expands into FullscreenPlayer, PlayerColorExtractor (tint from artwork), ActiveLyricsLine (synced line highlight, directly reusable as an idea for DoRe's read-along), QueueSideSheet and LyricsSideSheet on wide screens.

- **Small components:** ExpandableText, FittingText, LoadingShimmer, DynamicNotificationPill, SongSwipeActions, CollapsingTopAppBar, ChipShelf, RetryableError, LazyListScrollbar.

- **Desktop ideas for Windows My Space:** DesktopCaptionBar (custom title bar), DesktopMenuBar, ShortcutsOverlay (show all keyboard shortcuts), FloatingSearchOverlay.

- **Skip:** YouTube Music access (it warns this may break YouTube's terms), Material You dynamic colour (DoRe has a fixed palette), and LiquidBackground shaders.

- **Note for iOS planning:** Metrolist shows Compose can reach iOS too. DoRe has chosen native Swift, which is right for a premium feel, but shared Kotlin logic (engine, protocol) through Kotlin Multiplatform is still worth keeping open.

## iOS tooling

The build path stays xtool plus ios-builder, as decided earlier.

| Repo                                                                              | Licence | Verdict      | Take                                                                                                                             |
|-----------------------------------------------------------------------------------|---------|--------------|----------------------------------------------------------------------------------------------------------------------------------|
| [xtool-org/xtool](https://github.com/xtool-org/xtool)                             | MIT     | Adopt        | Build SwiftPM iOS apps, sign and install from Linux or Windows. Version 2.0 beta adds hot reload and Xcode-project builds.       |
| [MobAI-App/ios-builder](https://github.com/MobAI-App/ios-builder)                 | MIT     | Adopt        | Remote builds on GitHub Actions, Codemagic or Bitrise; signing; TestFlight upload through the App Store Connect API; QR install. |
| [expo/exact](https://github.com/expo/exact)                                       | MIT     | Skip for now | Agent-native, all-platform framework from Expo. Pre-1.0, no release, changes daily. Revisit in 2027.                             |
| [alpersamur3/asoft-ios-android](https://github.com/alpersamur3/asoft-ios-android) | MIT     | Not usable   | Runs iOS inside an Android app as a research preview. Not a build or test path, and its legal footing with Apple is unclear.     |

## Windows

Neither repo is a code source; the Windows My Space app should be Compose Desktop sharing DoRe's tokens.

- [**BeyondDimension/SteamTools**](https://github.com/BeyondDimension/SteamTools) (GPL-3.0): ideas only. Its 3.0 plugin model (features as removable plugins) and tray-first desktop toolbox are worth noting for a lean My Space.

- [**MustardChef/WSABuilds**](https://github.com/MustardChef/WSABuilds) (AGPL-3.0): rejected. Windows Subsystem for Android is retired, so running the Android APK on Windows is not a path.

- **Better Windows references from this set:** Metrolist's desktop caption bar and shortcuts overlay, Vuetify's command palette and hotkey, and Microsoft Fluent from awesome-design-systems.

## Testing

Both tools let a coding agent drive the app on a device; they duplicate the CI screenshot tour SmartConvo already has, so neither is adopted now.

- [**callstack/agent-device**](https://github.com/callstack/agent-device) (MIT): CLI, MCP server and Node API to inspect and drive iOS, Android and desktop apps. Worth adding only if agent-led exploratory testing becomes a goal.

- [**software-mansion/argent**](https://github.com/software-mansion/argent) (Apache-2.0): tap and swipe, record-and-replay smoke tests, and OCR- and font-aware visual regression against baselines. The visual regression idea is the one piece worth borrowing for the screenshot tour: compare each screen to a stored baseline so design drift is caught.

## Uploaded skill zips

Both are MIT and both are worth keeping, one for how code gets written and one as a design checklist.

- **andrej-karpathy-skills:** four rules for coding agents: think before coding (state assumptions, ask when unclear), simplicity first (no speculative abstractions), surgical changes (touch only what the task needs), and goal-driven execution (turn each task into a test that must pass). Add the CLAUDE.md text to SmartConvo so every session follows it. Applies to all platforms.

- **ui-ux-pro-max-skill:** a searchable design knowledge base of about 3,000 rows in CSV, plus skills for design systems, branding and UI styling. The parts DoRe should use:

  - stacks/jetpack-compose.csv (52 rules): stateless composables, hoisted state, StateFlow from the ViewModel, lifecycle-aware collection, key in lazy lists, @Immutable parameters, no hard-coded text styles. Use as a review checklist for Android.

  - stacks/swiftui.csv (50 rules): @Observable view models (iOS 17+), NavigationStack, .task for async, stable identifiers, and respecting Reduce Motion. Use for iOS.

  - app-interface.csv: accessibility and touch rules with good and bad code, such as labels on icon-only buttons.

  - typography.csv: pairings tagged luxury and editorial (Playfair Display with Inter; Cormorant Garamond with Libre Baskerville) to test against the current serif.

  - Skip motion.csv (GSAP and web scroll effects, too loud) and the landing-page, chart and web-stack files.

## Documents and reading companion

OpenReader and Yomitomo are the two most relevant repos to DoRe's reader in the whole set; both are MIT, so ideas and small pieces can be adapted with credit. The PubLayNet models cannot be used at all.

| Repo                                                                                  | Licence                    | Verdict                 | Main value                             |
|---------------------------------------------------------------------------------------|----------------------------|-------------------------|----------------------------------------|
| [richardr1126/openreader](https://github.com/richardr1126/openreader)                 | MIT                        | Adopt ideas, study code | Read-along TTS with word highlighting  |
| [xingkaixin/yomitomo](https://github.com/xingkaixin/yomitomo)                         | MIT                        | Adopt ideas             | Local-first AI reading companion       |
| [shuowu/pi-tree](https://github.com/shuowu/pi-tree)                                   | AGPL-3.0                   | Ideas only              | Branching conversations about a source |
| [explosion/spacy-layout](https://github.com/explosion/spacy-layout)                   | MIT                        | Server or desktop only  | PDF and Word to structured text        |
| [docMentis/docmentis-udoc-viewer](https://github.com/docMentis/docmentis-udoc-viewer) | MIT wrapper, closed engine | Skip                    | Web viewer for PDF, DOCX, PPTX         |
| [JPLeoRX/detectron2-publaynet](https://github.com/JPLeoRX/detectron2-publaynet)       | CC BY-NC-ND 4.0            | Cannot use              | Page layout detection models           |

### OpenReader

A self-hostable and desktop text-to-speech reader for EPUB, PDF, TXT, MD and DOCX, active as of December 2026.

- **Progressive playback:** start speaking as soon as the first segment is ready while the rest generates ahead, and reuse cached audio across seeks. This is the right model for DoRe's on-device voice.

- **Word-by-word highlighting** from Kokoro's own phoneme durations (no separate alignment step), or Whisper alignment for other voices.

- **Layout-aware PDF parsing** with PP-DocLayoutV3 in ONNX: finds titles, paragraphs, tables and captions, stitches paragraphs across pages, and highlights by position. SmartConvo currently reads PDFs with PDFBox, which loses this structure. ONNX Runtime runs on Android, so this is worth a size and speed test on a phone.

- **Reader settings:** skip citations and bracketed text, add pauses, follow-or-browse narration, and per-book overrides of app defaults.

- **Also:** audiobook export (M4B or MP3) and an MCP server. **Skip:** the server stack (NATS, SeaweedFS, Postgres).

- **Where:** Android reader first, then iOS and Windows.

### Yomitomo

A local-first AI reading companion for desktop (Electron), in early alpha, for web articles, EPUB, AZW3, MOBI and PDF.

- **Highlights that grow into thinking:** a highlight can hold a thought thread and discussion; @assistant in a thread asks the AI to reply, reading the surrounding text on demand.

- **Distillations:** publish a finished thought as a short note, collected in a searchable library that links back to the passage. A good model for what My Space keeps.

- **Reading memory:** a local multilingual embedding model indexes highlights and notes for "related reading" and questions across the whole library, and every AI claim cites its source passage.

- **Reader shell:** floating toolbar on selection, two note sidebars, adjustable content width, arrow-key paging, annotation navigation. Useful for the Windows My Space reader.

- **Privacy model:** content, titles, notes and keys stay local; backups exclude API keys. This matches DoRe's on-device promise.

- **Where:** My Space on all platforms.

### pi-tree

A local-first AI reading companion where each conversation about a book, paper, feed or video is a navigable tree.

- **Take as an idea:** branching discussion. Go deep on a point, follow a tangent, and step back to the trunk without losing the path. This could be DoRe's way to show a long companion conversation.

- **Also:** /memo and /recall commands, and a concept graph that links ideas across sources.

- **Skip:** the code, because it is AGPL.

### spaCy Layout

A Python plugin that turns PDFs and Word files into structured text (sections, headings, tables, Markdown) through IBM's Docling, mainly for search and chunking.

- **Take:** its output shape is a good target for DoRe's own document model: each block with a type, page, bounding box and nearest heading.

- **Skip on phone:** it is Python plus Docling models. Only useful if a Windows or server import step is added later.

### docMentis udoc viewer

A web viewer that renders PDF, DOCX and PPTX through a Rust/WebAssembly engine. This repository is now frozen; work moved to a new repo.

- **Skip:** it is web-only, and the engine is free to use but not open source, so DoRe could not ship or change it. Android and iOS already have native PDF renderers.

### detectron2-publaynet (your question)

It is a set of four computer-vision models that look at an image of a page and draw boxes around its parts: text, title, list, table and figure. They were trained on PubLayNet, a dataset of 335,000 pages from medical research papers, and score 81 to 87 on the standard accuracy measure.

- **Why it does not fit DoRe:** the licence is non-commercial and no-derivatives, so DoRe cannot use or adapt the models. The repo has been unmaintained since April 2023. Detectron2 models are too heavy to run on a phone, and they were trained only on research papers, so they handle books and everyday documents poorly.

- **Use instead:** the PP-DocLayoutV3 ONNX model that OpenReader uses does the same job across many document types and can run on-device.

### More document tools

LiteParse is the one to test for DoRe's import step; PdfCraft is a strong option for the Windows reader; the other three give ideas only.

| Repo                                                                                | Licence           | Verdict            | Main value                                       |
|-------------------------------------------------------------------------------------|-------------------|--------------------|--------------------------------------------------|
| [run-llama/liteparse](https://github.com/run-llama/liteparse)                       | Apache-2.0        | Test for import    | Fast PDF text with positions, plus OCR           |
| [storytold/pdfcraft](https://github.com/storytold/pdfcraft)                         | MIT or Apache-2.0 | Option for Windows | Pure-Rust PDF reader and editor                  |
| [virgiliojr94/book-to-skill](https://github.com/virgiliojr94/book-to-skill)         | MIT               | Adopt the idea     | Turn a book into chapters, glossary and patterns |
| [OpenSenseNova/SenseNova-Skills](https://github.com/OpenSenseNova/SenseNova-Skills) | MIT               | One idea           | Proactive next-step suggestions                  |
| [oomol-lab/pdf-craft](https://github.com/oomol-lab/pdf-craft)                       | MIT               | Server only        | Scanned PDF to EPUB or Markdown                  |

#### LiteParse

LlamaIndex's open, local PDF parser built on PDFium (the engine Chrome and Android use), written in Rust with Node, Python and WebAssembly bindings.

- **Take:** text with bounding boxes at about 2 to 5 ms a page, Markdown output with headings, lists and tables, and a cheap complexity check that says whether a page needs OCR before doing heavy work. That check is a good pattern for DoRe: try fast text first and only fall back to OCR for scanned pages.

- **Also handles:** DOCX, XLSX, PPTX and images; OCR through bundled Tesseract or its own small CPU models.

- **Fit:** no Android or iOS bindings ship today, so on the phone it would need a Rust build through the NDK. It is a direct option for Windows My Space. Compare its output with PDFBox on a few real books before deciding.

- **Skip:** the LlamaParse cloud upsell.

#### PdfCraft (storytold)

A full PDF reader and editor written in pure Rust for macOS, Windows, Linux and the web, with no account or telemetry. Not to be confused with oomol's pdf-craft below.

- **Take:** a ready engine split into crates for rendering, annotations, search, forms, redaction, OCR and accessibility; dual MIT or Apache licence, so it can be embedded. For Windows My Space this could be the PDF view and highlight layer.

- **Ideas:** saves append changes and never touch the original bytes, which is the right promise for a user's own documents.

- **Skip:** its egui interface and the ArtCraft name and logos, which are trademarked.

#### book-to-skill

Turns a book or a folder of docs into an agent skill: a short core file with the main ideas and a chapter index, one file per chapter loaded only when needed, a glossary, a patterns file and a cheat sheet.

- **Take as a DoRe feature:** when a user imports a book, build the same structure on the device: chapter index, glossary with chapter references, and key ideas. The companion then answers from the right chapter instead of the whole book, which is faster and cites its source.

- **Skip:** the Python tool itself, which runs through a coding agent.

#### SenseNova Skills

A large set of agent skills (slides, spreadsheets, research, image generation) tied to SenseNova's own models.

- **One idea:** the proactive agent. It tracks long-running goals from conversations, suggests a next step only when there is a useful one, and stays silent otherwise. That restraint suits a calm DoRe companion.

- **Skip:** everything else; it needs SenseNova's cloud API.

#### pdf-craft (oomol-lab)

A Python library that turns scanned books into editable Markdown or EPUB with a table of contents, and can translate them.

- **Fit:** local use needs an NVIDIA GPU, otherwise its paid online service. Not for the phone.

- **Idea only:** offer "convert this scan into a readable book" as a later feature, done on a desktop or server.

#### Cloud extraction tools: ade-cli and Documind

Both pull structured fields (names, dates, totals) out of documents, and both send pages to a cloud model, so neither fits DoRe's on-device promise.

- [**landing-ai/ade-cli**](https://github.com/landing-ai/ade-cli) (Apache-2.0, last update August 2026): a terminal client for LandingAI's paid Agentic Document Extraction service. It needs an account and credits. One idea is worth keeping: every extracted value carries its page and bounding box as evidence, which is how DoRe's companion should cite any fact it pulls from a document.

- [**DocumindHQ/documind**](https://github.com/DocumindHQ/documind) (MIT for core/, AGPL-3.0 for the rest; last update May 2025): a Node tool that sends PDF pages to OpenAI or a local vision model and returns JSON matching a schema. Idea only: schema templates (such as receipt or invoice) that turn a document into a filled card. Skip the code, because the main part is AGPL and it is Node.

## Community

All four are server platforms under AGPL-3.0, so none can be embedded in DoRe or have code copied into it. Their value is in proven social patterns for DoRe's Community tab, especially privacy and safety controls.

| Repo                                                                    | Licence                  | Verdict        | Main value                            |
|-------------------------------------------------------------------------|--------------------------|----------------|---------------------------------------|
| [mastodon/mastodon](https://github.com/mastodon/mastodon)               | AGPL-3.0                 | Adopt ideas    | Safety and posting controls           |
| [diaspora/diaspora](https://github.com/diaspora/diaspora)               | AGPL-3.0                 | Adopt one idea | Aspects: pick the audience per post   |
| [humhub/humhub](https://github.com/humhub/humhub)                       | AGPL-3.0 or paid licence | Ideas only     | Spaces and a modular feature model    |
| [postmill-ai/postmill-app](https://github.com/postmill-ai/postmill-app) | AGPL-3.0                 | Skip           | A social media scheduler for agencies |

### Mastodon (Ruby and React)

The ActivityPub social server behind the Fediverse.

- **Take for Community:** content warnings (a short label that hides a post until tapped), alt text prompts on images, phrase filters that either hide a post or show it behind a warning, mute and block, locked accounts with follow requests, a per-post choice of who can see and reply, a visible edit history on posts, and a report flow with a reason picker.

- **Feed rule worth keeping:** a chronological home feed with no engagement ranking fits DoRe's calm, minimal tone.

- **Later option:** Community already runs on Firestore and Cloud Run; adding ActivityPub federation later would let DoRe posts reach the wider Fediverse without rebuilding the backend. Running Mastodon itself is fine under AGPL, but changes to the server must be published.

- **Skip:** its web UI styling and the public firehose and trending pages.

### diaspora\* (Ruby)

A privacy-first, decentralised social network; activity has slowed (last commit November 2026).

- **Take:** **aspects**. People sort contacts into groups such as Family or Study, and each post picks which aspects see it. For DoRe this becomes a simple audience chip on the composer (Only me, Close circle, Community) and is the single strongest privacy pattern in this set.

- **Skip:** the codebase and its federation protocol, which is less used than ActivityPub.

### HumHub (PHP)

An intranet-style social platform used by 4,500+ organisations, built from users, Spaces, content and about 80 modules. It is dual-licensed: AGPL-3.0 or a paid proprietary licence.

- **Take:** **Spaces** (rooms around a topic, each with members, roles and its own stream) as the structure for Community groups; content types in one stream (post, poll, event, task, wiki page); and features as modules that can be switched on per space, which keeps Community minimal by default.

- **Skip:** the PHP code and the enterprise intranet feature set.

### Postmill (TypeScript)

A self-hosted social media scheduler for agencies, with a calendar, 45+ channels, a built-in image and video editor and bring-your-own-key AI.

- **One idea:** the cross-channel comment inbox, if DoRe ever lets users answer replies from several places in one list.

- **Skip:** everything else. It manages marketing accounts, which is not what DoRe's Community is for.

## Sharing and platform references

Neither repo is code for DoRe. MDskill-Web gives one feature idea, and the Edge explainers are a reading list for Windows desktop conventions.

### MDskill-Web (Apache-2.0 file; the README says MIT)

A web Markdown formatter, mainly for WeChat articles, with 33 themes (Apple light and dark, "Zen whitespace", NYTimes, Guardian, Wired), a live split preview, and export as rich text, HTML or an image.

- **Take as an idea:** share a note or highlight from My Space as a typeset image card in DoRe's ivory, ink and serif, with two or three restrained styles. This spreads DoRe's look whenever someone shares.

- **Skip:** the code (React and Tailwind on the web) and the WeChat-specific inline styling. Treat the licence as Apache-2.0, the stricter reading, if anything is ever reused.

### Microsoft Edge Explainers (CC BY 4.0)

Proposals for new web platform features from the Edge team. DoRe is not a web app, but several describe Windows conventions that the Kotlin desktop My Space should follow natively.

- **Materials:** Mica and Acrylic window backgrounds and how they show active or inactive windows and layer depth. For DoRe, keep the ivory canvas but consider a subtle Mica title area on Windows 11.

- **Title Bar Customization:** drawing app content into the title bar area. Matches Metrolist's custom caption bar idea.

- **System Status Icon** and **Run On Login:** a tray icon with a badge and quick menu, and optional start at sign-in. Useful if My Space keeps a quiet companion running.

- **Web Model Context (archived here, now at the W3C):** apps exposing their actions as described tools for AI agents. Worth watching for how DoRe could let other assistants call into it.

- **Haptics** and **Writing Suggestions:** background on tactile feedback and inline text suggestions; DoRe uses Android and iOS native APIs for these.

- **Skip:** the rest (CSS, media, performance and DevTools proposals).

## Backend and infrastructure

None of these four fits DoRe today. They are server or cross-platform tools for a different stack, and DoRe is native and on-device.

| Repo                                                                                          | Licence      | Verdict | Why                                                                                                                                                                                                                                          |
|-----------------------------------------------------------------------------------------------|--------------|---------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [sequelize/sequelize](https://github.com/sequelize/sequelize)                                 | MIT          | Skip    | A Node.js ORM for SQL databases. DoRe stores data on the device with SQLite (Room on Android, SwiftData or GRDB on iOS). Only relevant if a Node server is built for Community, and even then Prisma or Drizzle are more common choices now. |
| [invertase/react-native-firebase](https://github.com/invertase/react-native-firebase)         | Apache-2.0   | Skip    | Firebase for React Native apps. DoRe is Kotlin and Swift, which use Google's native Firebase SDKs directly. DoRe already uses Firestore for Community through the native SDK, which is the right path.                                       |
| [dtm-labs/dtm](https://github.com/dtm-labs/dtm)                                               | BSD-3-Clause | Skip    | A Go service that coordinates transactions across many microservices (sagas, TCC). Useful for large payment backends; far beyond anything DoRe needs.                                                                                        |
| [openblockchains/awesome-blockchains](https://github.com/openblockchains/awesome-blockchains) | CC0          | Skip    | A reading list on blockchains, unmaintained since February 2023. No feature in DoRe's plan needs a blockchain.                                                                                                                               |

DoRe's Community already runs on Firestore plus a Cloud Run server, so none of these four is needed.

## Phone as a local server

The idea both repos point to is useful: the phone serves My Space over the home Wi-Fi so the Windows app can sync with no cloud. Neither repo should be the way to build it.

| Repo                                                            | Licence    | Verdict          | Why                                                                                                                                                                                                                               |
|-----------------------------------------------------------------|------------|------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [yanzhenjie/AndServer](https://github.com/yanzhenjie/AndServer) | Apache-2.0 | Skip the library | An Android web server with Spring-style annotations, in Java. Unmaintained since June 2023. If DoRe adds a local server, use Ktor's server with the CIO engine in Kotlin instead: maintained, coroutine-based and already Kotlin. |
| [sudiptacmd/homedroid](https://github.com/sudiptacmd/homedroid) | GPL-3.0    | Ideas only       | Turns an old phone into a home server (media, NAS, backups) with a web dashboard and a desktop companion. Very active, last release 1.3.0 in December 2026.                                                                       |

**Ideas to take from Homedroid** for a phone-to-Windows sync:

- Pair the desktop with the phone once, then keep the link to the local network only, with a read-only viewer password as an option.

- Keep generated logins and secrets out of logs, and offer a "logs in memory only" mode. Both match DoRe's privacy stance.

- Restart only the part that changed instead of the whole service, and write to storage rarely to save battery.

- Show the right address when the phone has several networks.

A local link must pass the MASVS NETWORK tests: TLS with a pinned key exchanged at pairing, and no open port when the feature is off.

## Books, publishing and learning

None of these goes into DoRe. Two are learning material for the team, and two are publishing tools.

| Repo                                                                                                                            | Licence | Verdict       | What it is and why                                                                                                                                                                                                           |
|---------------------------------------------------------------------------------------------------------------------------------|---------|---------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [PacktPublishing/LLM-Engineers-Handbook](https://github.com/PacktPublishing/LLM-Engineers-Handbook)                             | MIT     | Learning only | Code for the book: data pipelines, fine-tuning, RAG and deployment of an "LLM twin" on AWS. Worth reading for how to evaluate retrieval quality for DoRe's library search. The cloud pipeline does not fit an on-device app. |
| [PacktPublishing/Deep-Reinforcement-Learning-Hands-On](https://github.com/PacktPublishing/Deep-Reinforcement-Learning-Hands-On) | MIT     | Skip          | Book code for reinforcement learning (games, robotics, trading agents). No DoRe feature uses it.                                                                                                                             |
| [PacktPublishing/The-Kaggle-Book](https://github.com/PacktPublishing/The-Kaggle-Book)                                           | MIT     | Skip          | Notebooks for Kaggle data science competitions. Not relevant.                                                                                                                                                                |
| [pressbooks/pressbooks](https://github.com/pressbooks/pressbooks)                                                               | GPL-3.0 | Idea only     | A WordPress plugin for writing and publishing books to web, EPUB and PDF. One idea: its book structure (front matter, parts, chapters, back matter) is a sound model for how DoRe stores an imported book.                   |
| [NicklasVraa/LiX](https://github.com/NicklasVraa/LiX)                                                                           | GPL-3.0 | Skip          | A LaTeX package that makes book and paper layouts quicker to write. Only useful if DoRe ever exports print-quality PDFs, and even then Typst is simpler to bundle.                                                           |

## More Community and social repos

All three are skips. They are web projects in other stacks, and one carries legal risk.

| Repo                                                                                                | Licence  | Verdict | Why                                                                                                                                                                                                                                                                                   |
|-----------------------------------------------------------------------------------------------------|----------|---------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [R40835/social-network-app](https://github.com/R40835/social-network-app)                           | MIT      | Skip    | A student-scale Django social site (profiles, friends, feed, likes, chat, Agora video calls), last updated January 2024. Its feature list is a fair checklist of what a social tab usually has, but Mastodon's safety controls and HumHub's Spaces are better models for DoRe.        |
| [imputnet/cobalt](https://github.com/imputnet/cobalt)                                               | AGPL-3.0 | Skip    | A clean, ad-free tool for downloading video and audio from social sites. Its "paste a link, get the file" simplicity is a nice UX reference, but building downloads from YouTube or Instagram into DoRe would break those sites' terms and could get the app removed from the stores. |
| [ageekdev/laravel-social-link-validator](https://github.com/ageekdev/laravel-social-link-validator) | GPL-3.0  | Skip    | A PHP Laravel package that checks whether a URL is a valid Facebook, Instagram, LinkedIn or similar profile link. If Community profiles ever show social links, a few lines of Kotlin with a regex per site do the same job.                                                          |

## iOS, Windows and developer tools (second batch)

**Warning first:** two of these repos look like malware lures. Do not run anything from them.

| Repo                                                                                      | Licence                        | Verdict                | Why                                                                                                                                                                                                                                              |
|-------------------------------------------------------------------------------------------|--------------------------------|------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [Oliiwaie/ai-fps-booster](https://github.com/Oliiwaie/ai-fps-booster)                     | Claims MIT and WTFPL           | **Danger, do not run** | No source code, only a web page whose "PowerShell install" button leads to an obfuscated payload. A hidden GitHub Action makes fake commits every hour with random messages so the repo looks active. These are classic signs of a malware lure. |
| [bjfbuilder/windows-optimizer](https://github.com/bjfbuilder/windows-optimizer)           | None                           | **Danger, do not run** | Same pattern: four files, no code, an install button to an obfuscated page, crypto wallet addresses for "donations" and a made-up install count.                                                                                                 |
| [leetal/ios-cmake](https://github.com/leetal/ios-cmake)                                   | BSD-3-Clause                   | Adopt if needed        | A CMake toolchain file for building C and C++ libraries for iOS, the simulator and Mac Catalyst. Useful if DoRe's on-device engine compiles native code such as llama.cpp, whisper.cpp or ONNX Runtime for iOS.                                  |
| [awelist/awesome-ios-development](https://github.com/awelist/awesome-ios-development)     | None stated                    | Reference              | A current (December 2026) list of iOS libraries by area: UI, architecture, persistence, testing, CI and security. Useful when choosing iOS libraries.                                                                                            |
| [ElfSundae/Awesome-iOS](https://github.com/ElfSundae/Awesome-iOS)                         | None stated                    | Skip                   | The same kind of list, last updated December 2022.                                                                                                                                                                                               |
| [google/EarlGrey](https://github.com/google/EarlGrey)                                     | Apache-2.0                     | Skip                   | Google's iOS UI testing framework, last updated September 2023. Apple's built-in XCUITest and Swift Testing cover DoRe's needs.                                                                                                                  |
| [beekeeper-studio/beekeeper-studio](https://github.com/beekeeper-studio/beekeeper-studio) | GPL-3.0 plus a commercial part | Dev tool               | A database GUI with full SQLite support. Handy for opening the SmartConvo library database pulled from a test phone. Not part of the app.                                                                                                        |
| [EvanLi/Github-Ranking](https://github.com/EvanLi/Github-Ranking)                         | MIT                            | Reference              | Daily lists of the most-starred GitHub repos by language. Fine for discovery; stars are not a quality signal.                                                                                                                                    |
| [BeyondDimension/SteamTools](https://github.com/BeyondDimension/SteamTools)               | GPL-3.0                        | Ideas only             | Already covered under Windows: a plugin-based desktop toolbox for Steam.                                                                                                                                                                         |
| [lively-community/lively](https://github.com/lively-community/lively)                     | GPL-3.0                        | Skip                   | Animated and interactive Windows wallpapers. Its idea of pausing when a full-screen app runs is good battery manners, but DoRe has no wallpaper feature.                                                                                         |
| [moonlight-stream/moonlight-qt](https://github.com/moonlight-stream/moonlight-qt)         | GPL-3.0                        | Skip                   | A PC game-streaming client. Nothing in DoRe streams video.                                                                                                                                                                                       |

## Launch, marketing and SEO

These help sell DoRe, not build it. Install one marketing skill set and one SEO skill for launch time, and skip the rest, which overlap.

| Repo                                                                                                          | Licence     | Verdict                   | Use for DoRe                                                                                                                                                                                                                                                                                            |
|---------------------------------------------------------------------------------------------------------------|-------------|---------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [coreyhaines31/marketingskills](https://github.com/coreyhaines31/marketingskills)                             | MIT         | **Adopt (pick this one)** | About 50 focused agent skills, updated December 2026. The ones that matter for an app: aso (App Store and Play Store listing), launch, onboarding, paywalls, pricing, referrals, churn-prevention, product-marketing and copywriting. Feed it DoRe's voice rules first so copy stays calm and specific. |
| [AgriciDaniel/claude-seo](https://github.com/AgriciDaniel/claude-seo)                                         | MIT         | Adopt at launch           | Full SEO audit of a website in 10 to 15 minutes with a ranked fix list, including AI-search visibility. Run it on DoRe's landing page before launch.                                                                                                                                                    |
| [Auriti-Labs/geo-optimizer-skill](https://github.com/Auriti-Labs/geo-optimizer-skill)                         | MIT         | Optional                  | Scores a site 0 to 100 on how well ChatGPT, Perplexity, Gemini and Claude can read and cite it. One command, no account. Overlaps with claude-seo's AI-search part.                                                                                                                                     |
| [i365dev/awesome-seo](https://github.com/i365dev/awesome-seo)                                                 | MIT         | Reference                 | A curated SEO reading list, starting from Google's own guides.                                                                                                                                                                                                                                          |
| [everyinfra/seo-skills](https://github.com/everyinfra/seo-skills)                                             | Apache-2.0  | Skip                      | Another SEO skill pack; duplicates claude-seo.                                                                                                                                                                                                                                                          |
| [Ryze-AI-Adgent/marketing-engineering-skills](https://github.com/Ryze-AI-Adgent/marketing-engineering-skills) | None stated | Skip for now              | 49 skills for Google Ads and Meta Ads data, steering you to a hosted service. Its skill standard (when to use, input contract, fixed output) is a good template for writing your own skills.                                                                                                            |
| [minhnv0807/ai-business-skills](https://github.com/minhnv0807/ai-business-skills)                             | MIT         | Skip                      | 147 marketing skills aimed mainly at Vietnam; too broad, overlaps marketingskills.                                                                                                                                                                                                                      |
| [Varnan-Tech/opendirectory](https://github.com/Varnan-Tech/opendirectory)                                     | MIT         | Skip                      | Another founder marketing skill library; overlaps.                                                                                                                                                                                                                                                      |

## Developer workflow and support tools

| Repo                                                                                    | Licence     | Verdict                             | Why                                                                                                                                                                                                                                                                                                                                                                                                |
|-----------------------------------------------------------------------------------------|-------------|-------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [vshulcz/deja-vu](https://github.com/vshulcz/deja-vu)                                   | MIT         | Worth trying (for you, not the app) | Searches the transcripts that coding agents already save on your computer (Claude Code, Codex, Cursor and 50 more), hands a task from one agent to another, and recovers edits lost before a commit. Useful given how many Claude sessions DoRe work spans. It reads all local transcripts, so keep its encrypted sync off unless needed.                                                          |
| [abhinavxd/libredesk](https://github.com/abhinavxd/libredesk)                           | AGPL-3.0    | Later option                        | A self-hosted support inbox for email, live chat and WhatsApp. Running it as-is for DoRe user support is fine under AGPL; just don't put its code in the app. Not needed before launch.                                                                                                                                                                                                            |
| [BaaRai/ARTEX](https://github.com/BaaRai/ARTEX)                                         | AGPL-3.0    | Skip for now                        | An AI-driven penetration testing platform. Only for systems you own and are authorised to test. DoRe's Community backend (Firestore plus a Cloud Run server, including the new analytics endpoint) is a valid target later, but for beta the higher-value steps are reviewing Firestore security rules, Cloud Run authentication and rate limits by hand. MobSF and apkleaks cover the app itself. |
| [codecrafters-io/build-your-own-x](https://github.com/codecrafters-io/build-your-own-x) | None stated | Learning only                       | Step-by-step guides to rebuild tools from scratch. Three are worth reading for DoRe's engine: **Search Engine** (how library search ranks results), **Text Editor** (text buffers and cursors, relevant to the reader and notes) and **Neural Network** (basics behind the on-device model). Nothing to ship.                                                                                      |

## Payments

For anything sold inside the Android and iOS apps (a subscription or premium features), DoRe has to use Google Play Billing and Apple In-App Purchase, with only narrow exceptions such as Play's alternative billing programme in some countries. Neither repo replaces that, so both are skips for the apps.

| Repo                                                                  | Licence    | Verdict             | Why                                                                                                                                                                                                                                                                                                                                                            |
|-----------------------------------------------------------------------|------------|---------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [juspay/hyperswitch](https://github.com/juspay/hyperswitch)           | Apache-2.0 | Skip for now        | A Rust payments switch from Juspay that routes card, UPI and wallet payments across many providers (Stripe, Razorpay, Adyen and others) with retries and smart routing. Built for merchants with high volume. Only relevant if DoRe later sells on its own website through several providers, and even then a single provider is simpler.                      |
| [harshavarma02/UPILerify](https://github.com/harshavarma02/UPILerify) | MIT        | Do not use for DoRe | Accepts UPI payments straight into a personal bank account and confirms them by reading the bank's alert emails from Gmail. It breaks store rules for in-app purchases, depends on email formats that banks change, gives no refunds or subscriptions, and leaves invoicing and GST on you. Fine for a creator selling a one-off PDF; not for an app business. |

**What to use instead:** Play Billing and StoreKit 2 directly, or RevenueCat on top of both to handle subscriptions, receipts and cross-platform entitlements with one backend check. The Cloud Run server can verify purchases with the stores and unlock Community or premium features.

## Ebook readers and reading sync

These four are the most mature open readers around, and all are GPL or AGPL, so DoRe takes features and protocols from them, not code. crosspoint-sync is the exception: MIT and a protocol DoRe could speak.

| Repo                                                                                      | Licence  | Verdict            | Take for DoRe                                                                                                                                                                                                                                                                                                                                                                                                      |
|-------------------------------------------------------------------------------------------|----------|--------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [koreader/koreader](https://github.com/koreader/koreader)                                 | AGPL-3.0 | Ideas only         | The reference for serious reading settings: margins, line spacing, hyphenation, font weight and contrast, reflow of scanned PDFs, StarDict dictionary lookup, Wikipedia lookup and OPDS catalogues. Its e-ink UI (no animation, paginated menus) is a good "calm mode" model.                                                                                                                                      |
| [readest/readest](https://github.com/readest/readest)                                     | AGPL-3.0 | Ideas only         | A modern cross-platform reader (Tauri and Next.js). Features worth matching: scroll or page modes, full-text search across a shelf, parallel reading of two books side by side, reading ruler, paragraph-by-paragraph focus mode, speed reading, TTS, web clipping, OPDS and calibre access. Its renderer, foliate-js, is MIT but web-based; DoRe's native equivalent is the Readium toolkit for Kotlin and Swift. |
| [crosspoint-reader/crosspoint-sync](https://github.com/crosspoint-reader/crosspoint-sync) | MIT      | **Adopt the idea** | A KOReader-compatible sync server (KOSync) that also syncs highlights and reading stats, and stores progress per device with the newest position winning. If DoRe speaks KOSync, readers can carry their place between DoRe and Kindle, Kobo or Boox devices running KOReader. A distinctive feature at low cost.                                                                                                  |
| [kovidgoyal/calibre](https://github.com/kovidgoyal/calibre)                               | GPL-3.0  | Ideas only         | The standard ebook manager and converter. Two ideas: metadata fetch (cover, author, series, ISBN) on import, and OPDS so a user's calibre library can be browsed from DoRe. Do not bundle its converter.                                                                                                                                                                                                           |

### Readest in depth

Readest itself is AGPL-3.0 (active, updated 12 December 2026), so its app code can only be learned from: copying it into DoRe would force DoRe's source open. Its rendering engine is different. [foliate-js](https://github.com/readest/foliate-js) is MIT and can be reused with credit.

| Part                                                                                                            | Licence  | Reuse or learn                                |
|-----------------------------------------------------------------------------------------------------------------|----------|-----------------------------------------------|
| Readest app (Next.js and Tauri: reader UI, annotator, TTS player, sync services)                                | AGPL-3.0 | Learn only                                    |
| foliate-js (EPUB, MOBI, FB2, CBZ and PDF parsing, pagination, CFI, search, TTS text walker, annotation overlay) | MIT      | Reusable, but it is JavaScript for a web view |

**Reader and structured view.** foliate-js splits a book into sections, paginates or scrolls them, and addresses any position with an **EPUB CFI**, the standard pointer into a book's text. DoRe should store every highlight, reaction and reading position as a CFI (or Readium's equivalent locator) rather than a page number, so positions survive font changes and can be shared. For native Android and iOS rendering, the Readium toolkits (Kotlin and Swift, BSD-3) do the same job as foliate-js natively; foliate-js only fits if DoRe uses a web view for the reader.

**Highlights and annotations** (for passage discussions and reactions). Readest's annotator is the feature list to match:

- A quick action menu on selection, with an adjustable selection range and a magnifier loupe for precise handles.

- Highlight styles and colours, notes attached to a highlight, and a sidebar list of all notes.

- Export notes to Markdown, and import annotations from other apps.

- **Quote card:** share a passage as a styled image. A natural fit for DoRe's Community passage posts.

- An overlay layer draws highlights on top of the text without changing it, so CFIs stay valid. DoRe's Community reactions can render the same way: a thin mark on a passage that opens its discussion.

**TTS with word highlighting** (for Listen). The most useful part for DoRe:

- foliate-js's tts.js (MIT) walks the book's text, splits it into sentences with the Unicode segmenter, handles abbreviations (Dr., J. R. R.) and CJK quotes correctly, and emits SSML with marks so the reader can highlight the current word or sentence. The rules are worth porting to Kotlin and Swift.

- Player patterns: a mini player that auto-hides, a full player sheet, a scrubber with chapter list, a speed ruler, a buffering ring, a "follow" indicator that returns to the spoken line, and a **lyrics-style view** that scrolls the text with the voice like song lyrics. That lyrics view is a strong model for DoRe's Listen screen.

- Readest's Edge TTS route uses Microsoft's unofficial read-aloud service; don't copy that. DoRe should stay with on-device voices.

**Sync.** Readest syncs progress and notes to its own cloud, and also speaks **KOSync** (KOReader's protocol), Audiobookshelf and CrossPoint. Its sync code separates adapters per data type (books, settings, fonts, dictionaries) and throttles writes. For DoRe: sync positions and highlights through your Firestore backend as CFIs, and consider KOSync so DoRe can trade reading positions with Kindle and Kobo devices running KOReader.

### calibre in depth

[calibre](https://github.com/kovidgoyal/calibre) is GPL-3.0. Its code cannot go into the DoRe apps, but its command-line tools can run as a separate program on DoRe's server, which GPL allows without affecting DoRe's own code.

- **Run as a tool (Cloud Run):** ebook-convert turns MOBI, AZW3, DOCX, FB2, RTF and others into clean EPUB, so the phone only ever has to render EPUB and PDF. ebook-meta reads and writes title, author, series, cover and ISBN. Run them in a separate container job; never link calibre's Python into DoRe's server code. Only convert files the user owns and uploads, and do not touch DRM-protected books.

- **Learn from:** the metadata download sources (cover and details by ISBN or title), duplicate detection on import, the series and tag model, and OPDS serving so a user's calibre library appears in DoRe.

- **Skip:** its desktop interface and bundling any part of it in the apps.

### KindleForge

[KindleModding/KindleForge](https://github.com/KindleModding/KindleForge) (no licence) is an app store for jailbroken Kindles. This copy says "Do not use this edition": it is outdated, and the real one moved to the KindleTweaks organisation. **Not relevant:** DoRe should never depend on jailbroken devices. Kindle users are better served by KOSync and Send-to-Kindle style exports.

### Slashed zero for IDs and account numbers

[atariq11700/HackFSlashedZeros](https://github.com/atariq11700/HackFSlashedZeros) is the Hack coding font with one change: a slashed 0. Licence: MIT with Hack's Bitstream Vera terms; last update May 2024. It is a monospace code font, so it would look out of place in DoRe's serif and sans UI. **Skip it.**

I checked the font files directly for an OpenType zero feature:

| Font                 | zero (slashed or dotted 0) | tnum (equal-width digits) | Fit for DoRe IDs                                                          |
|----------------------|----------------------------|---------------------------|---------------------------------------------------------------------------|
| Nunito               | No                         | No                        | No. It also lacks tabular digits, so columns of numbers will not line up. |
| Carlito              | No                         | Yes                       | No slashed zero.                                                          |
| **Inter** (OFL)      | **Yes**, a true slash      | **Yes**                   | **Recommended**                                                           |
| JetBrains Mono (OFL) | Yes                        | No (already monospaced)   | Good only for code-like strings                                           |
| IBM Plex Mono (OFL)  | Yes                        | No (already monospaced)   | Good only for code-like strings                                           |

**Recommendation:** bundle Inter and use it with zero and tnum only where people read or type identifiers: account numbers, invite codes, order IDs, recovery codes. In Compose: TextStyle(fontFamily = Inter, fontFeatureSettings = "zero, tnum"); on iOS and Windows, the same font with the same two features. Keep the serif and the body font everywhere else. Also consider leaving out easily confused characters (0/O, 1/l/I) when generating codes.

## Admin, analytics and dashboards

Checked against the [admin panel plan](https://claude.ai/artifact/ELPPRPJhwHrSiW1eWN2AAX) (React 19, Tailwind and daisyUI, TanStack, Recharts, Firebase Hosting). None of these changes that stack.

| Repo                                                                                      | Licence    | Verdict          | Why                                                                                                                                                                                                                                                                                                                                                                   |
|-------------------------------------------------------------------------------------------|------------|------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [plausible/analytics](https://github.com/plausible/analytics)                             | AGPL-3.0   | Use as a pattern | Privacy-friendly, cookie-free web analytics. Its one-page dashboard is the model to copy for DoRe's analytics view: a row of headline numbers with change versus the previous period, one time-series chart, then ranked breakdown lists, all filtered by one date range. Running Plausible itself is only worth it for the marketing website, not for in-app events. |
| [tabler/tabler](https://github.com/tabler/tabler)                                         | MIT        | One piece        | A Bootstrap 5 dashboard kit; the kit conflicts with Tailwind. Its sister project Tabler Icons (MIT, about 6,000 consistent line icons) is a good icon set for the admin panel.                                                                                                                                                                                        |
| [appsmithorg/appsmith](https://github.com/appsmithorg/appsmith)                           | Apache-2.0 | Skip             | A low-code builder for internal tools. Faster to start, but it needs its own server, looks generic and cannot share DoRe's tokens.                                                                                                                                                                                                                                    |
| [ColorlibHQ/AdminLTE](https://github.com/ColorlibHQ/AdminLTE)                             | MIT        | Skip             | Bootstrap admin template; conflicts with Tailwind and looks dated.                                                                                                                                                                                                                                                                                                    |
| [PanJiaChen/vue-element-admin](https://github.com/PanJiaChen/vue-element-admin)           | MIT        | Skip             | Vue 2 and Element UI; Vue 2 is end of life.                                                                                                                                                                                                                                                                                                                           |
| [epicmaxco/vuestic-admin](https://github.com/epicmaxco/vuestic-admin)                     | MIT        | Skip             | Vue 3 admin template; the plan is React.                                                                                                                                                                                                                                                                                                                              |
| [keen/dashboards](https://github.com/keen/dashboards)                                     | MIT        | Skip             | Bootstrap layout templates from 2019.                                                                                                                                                                                                                                                                                                                                 |
| [sansan0/bilibili-comment-analyzer](https://github.com/sansan0/bilibili-comment-analyzer) | GPL-3.0    | Skip             | Analyses comments on Bilibili videos (word clouds, region maps). Nothing in DoRe's analytics needs this.                                                                                                                                                                                                                                                              |

## Free services and domains

| Repo                                                                          | Licence     | Verdict   | Why                                                                                                                                                        |
|-------------------------------------------------------------------------------|-------------|-----------|------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [ripienaar/free-for-dev](https://github.com/ripienaar/free-for-dev)           | None stated | Reference | A long, current list of free tiers for hosting, email, monitoring, error tracking and more. Useful when choosing small services for the Cloud Run backend. |
| [intentfreedomain/FreeDomain](https://github.com/intentfreedomain/FreeDomain) | MIT         | Skip      | Free subdomains such as name.int.yt. A premium product needs its own registered domain for trust, email deliverability and store listings.                 |
| [open-domains/register](https://github.com/open-domains/register)             | MIT         | Skip      | Free community subdomains. Same reason; fine only for throwaway test pages.                                                                                |

## Proposed DoRe token sheet

This is a starting ui/theme spec built from the sources above; the hex values are proposals to tune against DoRe's current ivory, ink and gold. Keep one source file and generate DoReTokens.kt and DoReTokens.swift from it, as Ant Design does.

| Token                           | Value                                                                                          | Source                               |
|---------------------------------|------------------------------------------------------------------------------------------------|--------------------------------------|
| ivory (canvas)                  | \#FAF8F3                                                                                       | kami parchment, warm-editorial paper |
| ivorySubtle (cards)             | \#FFFDF8                                                                                       | kami ivory step                      |
| sand (pressed, quiet button)    | \#ECE8DD                                                                                       | kami warm sand                       |
| ink (text, primary button)      | \#1C1A17, about 16:1 on ivory                                                                  | warm-editorial foreground            |
| inkMuted / inkFaint             | \#5E5D59 / \#87867F                                                                            | claude warm greys                    |
| hairline                        | ink at 8%, 0.5 dp                                                                              | daisyUI dock, warm-editorial cards   |
| gold (marks, icons, active bar) | \#A8843A, 3.3:1, so not for body text                                                          | proposal                             |
| goldText (gold words)           | \#8A6A2B, about 6:1 on ivory                                                                   | proposal, passes WCAG AA             |
| Gold coverage                   | 5% of a screen or less                                                                         | kami rule                            |
| Type scale (sp)                 | 12 · 14 · 16 · 20 · 28 · 40 · 56                                                               | warm-editorial                       |
| Line height                     | body 1.5 to 1.6, display 1.1 to 1.2                                                            | warm-editorial, kami                 |
| Display tracking                | -0.02 em at 40 sp and up; small caps labels +0.08 em                                           | warm-editorial, Chakra               |
| Figures                         | tabular numbers                                                                                | kami                                 |
| Spacing (dp)                    | 4 · 8 · 12 · 16 · 24 · 32 · 48 · 64                                                            | taste-skill, Vant                    |
| Radius (dp)                     | controls 8, cards 16, sheets 24; never above 24                                                | warm-editorial                       |
| Elevation                       | flat, or raised: y 2, blur 16, ink 6%                                                          | warm-editorial                       |
| Durations (ms)                  | press 90, hover/out 150/120, panel 200, indicator 240, sheet 300, image 600                    | taste-skill, Chakra                  |
| Easing                          | UI (.2,.8,.2,1); entrance (.22,1,.36,1); sheet (.32,.72,0,1); move (.65,0,.35,1); no overshoot | taste-skill, Chakra                  |
| Press feedback                  | scale 0.985 and 1 dp down                                                                      | taste-skill                          |
| Bottom bar                      | 64 dp + inset, 11 sp labels, 0.5 dp hairline, gold pill 24 → 40 dp in 100 ms                   | daisyUI dock                         |
| Reduce motion                   | one flag turns every duration to 0                                                             | Ant motion: false, SwiftUI checklist |

Next step if you want it: I can open a pull request that adds this as ui/theme in SmartConvo with Compose ColorScheme, Typography and motion specs.
