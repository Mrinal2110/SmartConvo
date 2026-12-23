# Phone test

A small, separate Android app that checks whether real files open well on a real phone: a PDF, a Word file, web pages, an
animation and Python, each as a preview, full screen and back. It is not the Dory app and is never released. All files in it are made up.

- Build: `./gradlew -p phonetest :app:assembleDebug`
- Checks on a connected phone or emulator: `bash phonetest/try.sh`
- `SealedWeb.kt` is the part meant for Dory 0.9.95: it runs somebody else's page without internet or access to the phone.
- Python is MicroPython 1.29, MIT licence, (c) Damien P. George and contributors.
