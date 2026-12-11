#!/usr/bin/env python3
"""Release gate: the APK must stay offline, private and free of test data.

Usage: apk-security-check.py <aapt2> <apk> [--release]
Fails (exit 1) when the APK:
  - asks for network permissions,
  - allows backup / device transfer of app data,
  - exports any component other than the launcher activity,
  - is debuggable (release only),
  - carries test documents or fixtures (PDF/DOCX/TSV, testdata/, look-alikes).
"""
import re
import subprocess
import sys
import zipfile


def main() -> int:
    aapt2, apk = sys.argv[1], sys.argv[2]
    release = "--release" in sys.argv
    errors = []

    perms = subprocess.run([aapt2, "dump", "permissions", apk], capture_output=True, text=True, check=True).stdout
    for p in ("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.READ_EXTERNAL_STORAGE",
              "android.permission.WRITE_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE"):
        if p in perms:
            errors.append(f"requests {p}")

    tree = subprocess.run([aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", apk], capture_output=True, text=True, check=True).stdout
    if re.search(r"android:allowBackup\([^)]*\)=\(type 0x12\)0xffffffff", tree):
        errors.append("allowBackup is on")
    if "telemetry" in tree.lower():
        errors.append("a telemetry component is present")
    if release and re.search(r"android:debuggable\([^)]*\)=\(type 0x12\)0xffffffff", tree):
        errors.append("release APK is debuggable")

    # Walk components: element lines look like "E: activity (line=..)"; attributes follow, indented.
    component, name, exported, launcher, guarded = None, None, False, False, False
    exported_list = []

    def close():
        if not component or not exported or (component == "activity" and launcher):
            return
        # Exported but callable only by the system (e.g. androidx profile installer behind DUMP) is fine.
        if guarded:
            print(f"note: {component} {name} is exported behind a system permission")
            return
        if not release and name == "androidx.compose.ui.tooling.PreviewActivity":
            return
        exported_list.append(f"{component} {name}")

    for line in tree.splitlines():
        m = re.match(r"\s*E: (activity|activity-alias|service|receiver|provider) ", line)
        if m:
            close()
            component, name, exported, launcher, guarded = m.group(1), "?", False, False, False
            continue
        if component is None:
            continue
        if re.match(r"\s*E: (application|manifest) ", line):
            close(); component = None; continue
        n = re.search(r'android:name\([^)]*\)="([^"]+)"', line)
        if n and name == "?":
            name = n.group(1)
        if re.search(r"android:exported\([^)]*\)=\(type 0x12\)0xffffffff", line):
            exported = True
        if re.search(r'android:permission\([^)]*\)="android.permission.(DUMP|BIND_JOB_SERVICE)"', line):
            guarded = True
        if 'android.intent.category.LAUNCHER' in line:
            launcher = True
    close()
    # System-required entries that are safe: none expected beyond the launcher.
    for e in exported_list:
        errors.append(f"exported component: {e}")

    with zipfile.ZipFile(apk) as z:
        for n in z.namelist():
            low = n.lower()
            if low.startswith("testdata/") or "lookalike" in low or "known-gaps" in low or low.endswith((".pdf", ".docx", ".tsv", ".xlsx")):
                errors.append(f"test or document file inside the APK: {n}")

    if errors:
        for e in errors:
            print(f"::error::{e}")
        return 1
    print("APK security check passed: offline, no backups, only the launcher exported, no test data.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
