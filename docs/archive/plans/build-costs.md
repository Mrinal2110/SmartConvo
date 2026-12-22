# Dore build costs: a near-free setup

Dec 15, 2026 · @Bru

Run dore's CI on your MacBook Pro as a free self-hosted GitHub runner, stop building on every push, and set the Actions budget to \$0. Expected GitHub bill: \$0 a month, with the occasional Windows release build paid from the \$18 credit Pro already includes.

## Where the money goes

Linux jobs that run on every push, not macOS or Windows, are about 95% of the bill. The repo ran 1,336 workflow runs between 1 and 15 December, about 89 a day, mostly from pushes to claude/\*\* branches. GitHub Pro includes \$18 of Actions credit a month; at \$0.006 a Linux minute that is about 3,000 Linux minutes, and December passed that in the first week.

| Workflow                                     | Runner        | Runs | Minutes (wall clock) | Approx. cost |
|----------------------------------------------|---------------|------|----------------------|--------------|
| Meaning search on emulator                   | Linux         | 210  | 1,661                | \$10.00      |
| Android build                                | Linux         | 228  | 1,378                | \$8.30       |
| Conversation tour (emulator)                 | Linux         | 116  | 990                  | \$5.90       |
| UI screenshots (emulator)                    | Linux         | 116  | 810                  | \$4.90       |
| Communities app build                        | Linux         | 88   | 398                  | \$2.40       |
| Cloud helper                                 | Linux         | 87   | 322                  | \$1.90       |
| Communities (Firebase emulators)             | Linux         | 72   | 215                  | \$1.30       |
| Reader scorer                                | Linux         | 30   | 136                  | \$0.80       |
| Windows desktop                              | Windows       | 11   | 91                   | \$0.90       |
| iOS build (Swift tests + some Mac builds)    | Linux + macOS | 19   | 30                   | under \$2    |
| Deploy backend, Console, Admin, Friends beta | Linux         | 23   | 66                   | \$0.40       |

The API returned the newest 1,000 of the 1,336 runs, so real totals are about a third higher, and multi-job workflows bill each job separately. A Windows release build costs about \$0.08 and an iPhone build about \$0.60, so those were never the real problem.

Since this morning the three emulator workflows, iOS and Windows only run on demand. The Android build, Cloud helper and Communities workflows still run on every push.

## Recommendation

Keep GitHub Actions as the trigger, but run every job on your own Mac. Self-hosted runners are free and have no minute limit on private repos, and the existing workflows keep working with a one-line runs-on change.

This beats building only by hand on the Mac. Claude's project threads run in the cloud and can't reach your Mac's terminal; today they push a branch and read the build result from Actions. A runner keeps that loop at \$0, while a purely local setup means you start every build and test yourself.

| Platform                                | Where it builds                        | Monthly cost                                         |
|-----------------------------------------|----------------------------------------|------------------------------------------------------|
| Android APK, unit tests, emulator tours | Mac runner                             | \$0                                                  |
| Firebase rules tests and Cloud helper   | Mac runner, local Firebase emulators   | \$0                                                  |
| iPhone (unsigned IPA, Swift tests)      | Mac runner with Xcode                  | \$0                                                  |
| Windows MSI and EXE                     | GitHub-hosted Windows, manual run only | about \$0.08 a build, covered by the \$18 Pro credit |
| Firebase and Cloud Run deploys          | From the Mac with firebase and gcloud  | \$0                                                  |

Three guard rails stop the top-ups for good:

1.  Set the Actions budget to \$0 with "stop usage" on. GitHub then halts hosted jobs at the \$18 credit instead of charging your card. Self-hosted jobs keep running.

2.  Build Android on pull requests and main, not on every claude/\*\* push, and cancel older runs on the same branch.

3.  Keep emulator, iOS and Windows workflows on manual or label triggers, as they are since today.

What to know first:

- Your Mac reports itself as an Intel (x64) MacBook Pro. macOS 26 Tahoe is the last release for Intel Macs, so Xcode stops updating on it during 2027. Until then it builds iOS fine. After that, iOS can move to Codemagic's 500 free Apple-silicon minutes a month.

- The Mac must be awake for jobs to run. Queued jobs wait up to 24 hours, then GitHub cancels them.

- Compose Desktop can't build a Windows MSI on macOS; JetBrains says cross-compilation is not supported. That is why Windows stays on a hosted runner, or on a Windows VM if you want it fully \$0.

- Don't make the repo public while a self-hosted runner is attached, because anyone could then run code on your Mac through a pull request.

## Options compared

Only a self-hosted runner covers Android, iOS and the Firebase tests at \$0 with no monthly cap. The free cloud tiers are useful as a backup for one platform each.

| Option                                                                                                              | Free allowance                                                                     | Platforms                      | Fit for dore                                                                                    |
|---------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------|--------------------------------|-------------------------------------------------------------------------------------------------|
| [GitHub self-hosted runner](https://docs.github.com/en/billing/concepts/product-billing/github-actions) on your Mac | Unlimited, free                                                                    | Android, iOS, Linux-style jobs | Best. Reuses every workflow; Mac must be on                                                     |
| Windows VM on the Mac as a second runner                                                                            | Unlimited, free                                                                    | Windows MSI/EXE                | Optional. Needs a Windows licence for long-term use and 40+ GB disk                             |
| [GitHub-hosted runners](https://docs.github.com/en/billing/reference/actions-runner-pricing)                        | \$18 credit a month on Pro. Linux \$0.006, Windows \$0.010, macOS \$0.062 a minute | All                            | Keep for Windows releases only                                                                  |
| Make the repo public                                                                                                | Unlimited standard runners                                                         | All                            | Not advised: exposes dore's source and Firebase setup                                           |
| [Codemagic](https://docs.codemagic.io/billing/pricing/)                                                             | 500 macOS M2 minutes a month; no free Linux or Windows                             | iOS, Android                   | Good iOS backup once the Intel Mac ages out                                                     |
| [Bitrise Hobby](https://bitrise.io/hobby-plan)                                                                      | 500 minutes a month, Linux or macOS; card check                                    | iOS, Android                   | Similar to Codemagic; needs new pipelines                                                       |
| [Azure Pipelines](https://learn.microsoft.com/azure/devops/pipelines/licensing/concurrent-jobs)                     | 1,800 hosted minutes a month, 60 min per run; needs an Azure billing account       | All, including Windows         | Works for Windows, but means a second CI to maintain                                            |
| [Xcode Cloud](https://developer.apple.com/xcode-cloud/get-started)                                                  | 25 hours a month with the \$99/yr Apple Developer Program                          | iOS only                       | Worth it once you ship to TestFlight                                                            |
| GitLab.com Free                                                                                                     | A small monthly allowance, Linux only                                              | Android                        | Weaker than the Mac runner                                                                      |
| Cirrus CI                                                                                                           | None                                                                               | None                           | [Shut down 1 June 2026](https://bitrise.io/blog/post/cirrus-ci-shutting-down-move-to-build-hub) |
| Build only by hand on the Mac                                                                                       | Unlimited, free                                                                    | All but Windows                | Cheapest, but Claude's cloud threads lose automatic build checks                                |

GitHub announced a \$0.002-a-minute fee for self-hosted runners in December 2025, then postponed it the next day. GitHub's billing page still lists self-hosted usage as free, and no new date has been set.

## Setup steps

Steps 1 and 2 take about 30 minutes and stop the spending on their own. Claude can make the workflow changes in step 3 once you pick a setup.

### 1. Cap GitHub spending at \$0

1.  On GitHub open Settings, then Billing and licensing, then Budgets and alerts.

2.  Create a budget for Actions of \$0 and turn on "Stop usage when budget limit is reached".

3.  The \$18 Pro credit still covers occasional Windows builds; nothing beyond it is charged.

### 2. Register the Mac as a runner

1.  In the repo open Settings, Actions, Runners, New self-hosted runner, and pick macOS x64.

2.  In Terminal, run the download and ./config.sh commands GitHub shows. Add --labels dore-mac to the config command.

3.  Run ./svc.sh install and ./svc.sh start in the same folder, so the runner starts on its own at login.

4.  In System Settings, Battery, stop the Mac sleeping while on power, or keep caffeinate -s running during work sessions.

5.  Install the toolchain with Homebrew: brew install --cask temurin@17 temurin@21 (Gradle uses 17; Firebase emulators use 21), brew install xcodegen node python@3.12 colima docker, then npm install -g firebase-tools. Android Studio's SDK is already on the Mac.

6.  Start Docker once with colima start. Only the Swift Linux tests and the ESP32 firmware job use containers.

### 3. Point the workflows at the Mac

1.  Change runs-on: ubuntu-latest and runs-on: macos-15 to runs-on: \[self-hosted, dore-mac\].

2.  Remove Linux-only steps: "Free disk space", apt-get and KVM setup.

3.  In the emulator workflows set arch: x86_64, the right image for an Intel Mac.

4.  Trigger the Android build on pull requests and main only, with concurrency set to cancel older runs.

### 4. Windows

1.  For a test release, open Actions, Windows desktop, Run workflow, or push a windows-v\* tag. Each run is about 8 minutes, roughly \$0.08.

2.  To make it fully \$0 later, install Windows 11 x64 in VirtualBox or UTM on the Mac, add JDK 17, and register it as a second runner with the label dore-windows.

### 5. iPhone

1.  Install Xcode from the App Store, then run cd ios/DoRe && xcodegen generate and open the project.

2.  Plug in the iPhone and run from Xcode with your free Apple ID. That installs a signed build directly, and it lasts 7 days before you reinstall.

3.  When you join the Apple Developer Program (\$99 a year), add [fastlane](https://github.com/fastlane/fastlane) with match for signing and upload_to_testflight. Wikipedia's iOS app has a clear working example.

### 6. Android

1.  Build locally with ./gradlew :app:assembleDebug and install with adb install -r app/build/outputs/apk/debug/\*.apk.

2.  To send builds to testers, use fastlane's [Firebase App Distribution plugin](https://github.com/firebase/fastlane-plugin-firebase_app_distribution). App Distribution is part of the free Firebase plan.

### 7. Firebase backend

1.  Test rules locally: in cloud/firebase run firebase emulators:exec --only firestore,storage "cd rules-test && node --test rules.test.mjs", the same command CI uses.

2.  Deploy rules with firebase deploy --only firestore:rules,storage --project dore-2b071.

3.  Deploy the backend with the same gcloud run deploy command that deploy-cloud.yml runs, after gcloud auth login on the Mac.

## Reference repositories

Every repo below had a commit within the last six months; the date is its latest commit on the default branch as of 15 December 2026.

| Repository                                                                                                                  | Use for dore                                                                                               | Last commit |
|-----------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|-------------|
| [actions/runner](https://github.com/actions/runner)                                                                         | The self-hosted runner itself (macOS, Windows, Linux)                                                      | 2026-12-14  |
| [element-hq/element-x-ios](https://github.com/element-hq/element-x-ios)                                                     | Production iOS app using XcodeGen like dore; runs integration tests on its own self-hosted xcode-27 runner | 2026-12-15  |
| [wikimedia/wikipedia-ios](https://github.com/wikimedia/wikipedia-ios)                                                       | Readable fastlane Fastfile with App Store Connect API key and TestFlight lanes                             | 2026-12-14  |
| [element-hq/element-x-android](https://github.com/element-hq/element-x-android)                                             | Kotlin and Compose Android app with fastlane metadata and release workflows                                | 2026-12-15  |
| [android/nowinandroid](https://github.com/android/nowinandroid)                                                             | Google's reference for Gradle builds, tests and baseline profiles                                          | 2026-10-20  |
| [JetBrains/kotlinconf-app](https://github.com/JetBrains/kotlinconf-app)                                                     | Compose Multiplatform app (Android, iOS, desktop) with one build-all workflow                              | 2026-12-04  |
| [JetBrains/compose-multiplatform](https://github.com/JetBrains/compose-multiplatform)                                       | Desktop packaging (MSI, EXE, DMG) docs and Gradle plugin                                                   | 2026-12-15  |
| [fastlane/fastlane](https://github.com/fastlane/fastlane)                                                                   | Local signing and release for iOS and Android                                                              | 2026-12-14  |
| [firebase/fastlane-plugin-firebase_app_distribution](https://github.com/firebase/fastlane-plugin-firebase_app_distribution) | Send APK and IPA builds to testers for free                                                                | 2026-06-25  |
| [firebase/firebase-tools](https://github.com/firebase/firebase-tools)                                                       | Local emulators and deploys                                                                                | 2026-12-15  |
| [ReactiveCircus/android-emulator-runner](https://github.com/ReactiveCircus/android-emulator-runner)                         | The emulator action dore already uses; supports macOS runners                                              | 2026-08-26  |
| [yonaskolb/XcodeGen](https://github.com/yonaskolb/XcodeGen)                                                                 | Generates dore's Xcode project                                                                             | 2026-12-14  |
| [nektos/act](https://github.com/nektos/act)                                                                                 | Run a workflow locally in Docker without pushing                                                           | 2026-11-27  |
| [utmapp/UTM](https://github.com/utmapp/UTM)                                                                                 | Free VM app for a Windows build machine on the Mac                                                         | 2026-11-18  |
| [cirruslabs/tart](https://github.com/cirruslabs/tart)                                                                       | macOS VMs for isolated runners; Apple silicon only, so not for your current Mac                            | 2026-12-10  |

## Sources

- [GitHub: How use of GitHub Actions is measured](https://docs.github.com/en/billing/concepts/product-billing/github-actions) (\$18 Pro credit, self-hosted free)

- [GitHub: Actions runner pricing](https://docs.github.com/en/billing/reference/actions-runner-pricing)

- [GitHub: Actions limits](https://docs.github.com/en/actions/reference/limits) (24-hour queue for self-hosted jobs)

- [GitHub Actions pricing changes 2026 timeline](https://latchkey.dev/learn/cost/github-actions-pricing-changes-2026) (self-hosted fee postponed)

- [Codemagic pricing](https://docs.codemagic.io/billing/pricing/)

- [Bitrise Hobby plan](https://bitrise.io/hobby-plan)

- [Azure Pipelines parallel jobs](https://learn.microsoft.com/azure/devops/pipelines/licensing/concurrent-jobs)

- [Apple: Get started with Xcode Cloud](https://developer.apple.com/xcode-cloud/get-started)

- [Kotlin: Compose native distributions](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html) (no cross-compilation)

- [Bitrise: Cirrus CI shutting down](https://bitrise.io/blog/post/cirrus-ci-shutting-down-move-to-build-hub)

- [MacRumors: macOS 27 drops Intel Macs](https://macrumors.com/2026/05/26/macos-27-will-mark-the-end-of-an-era/)

- dore's own Actions run history for 1 to 15 December 2026 (GitHub API)
