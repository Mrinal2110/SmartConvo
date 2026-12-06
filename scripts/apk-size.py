#!/usr/bin/env python3
"""Prints what takes space in an APK, grouped: models, native libraries, code, resources, other."""
import sys
import zipfile


def group(name: str) -> str:
    if name.startswith("assets/minilm/"): return "MiniLM model"
    if name.startswith("assets/mobilebert/"): return "MobileBERT model"
    if name.startswith("lib/"): return "native libs (" + name.split("/")[1] + ")"
    if name.endswith(".dex"): return "code (dex)"
    if name.startswith("res/") or name == "resources.arsc": return "resources"
    if name.startswith("assets/"): return "other assets"
    return "other"


for path in sys.argv[1:]:
    z = zipfile.ZipFile(path)
    stored, packed = {}, {}
    for i in z.infolist():
        g = group(i.filename)
        stored[g] = stored.get(g, 0) + i.file_size
        packed[g] = packed.get(g, 0) + i.compress_size
    total = sum(packed.values())
    print(f"== {path}")
    for g in sorted(packed, key=packed.get, reverse=True):
        print(f"  {g:28s} {packed[g] / 1e6:7.1f} MB in APK  ({stored[g] / 1e6:.1f} MB unpacked)")
    print(f"  {'total':28s} {total / 1e6:7.1f} MB")
    big = sorted(z.infolist(), key=lambda i: i.compress_size, reverse=True)[:12]
    print("  largest entries:")
    for i in big: print(f"    {i.compress_size / 1e6:6.1f} MB  {i.filename}")
