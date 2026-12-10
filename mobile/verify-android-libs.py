#!/usr/bin/env python3
"""Fail the APK build if any packaged .so is not an Android/Bionic library.

Guards against the android-12 failure mode: a better_sqlite3.node built for
desktop Linux (glibc: NEEDED libc.so.6/libstdc++.so.6/libm.so.6) shipped as
libvsq3.so. Android's linker cannot load it, the embedded server dies on
startup, and the UI reports the backend unreachable.

Usage: verify-android-libs.py <jniLibs-dir> [...]  (checks *.so recursively)
"""
import pathlib
import struct
import subprocess
import sys

GLIBC_MARKERS = ("libc.so.6", "libm.so.6", "libstdc++.so.6", "libpthread.so.0")


def needed_libs(path: pathlib.Path) -> list[str]:
    out = subprocess.run(
        ["readelf", "-d", str(path)], capture_output=True, text=True, check=True
    ).stdout
    libs = []
    for line in out.splitlines():
        if "(NEEDED)" in line and "[" in line:
            libs.append(line.split("[", 1)[1].rstrip("]"))
    return libs


def elf_machine(path: pathlib.Path) -> str:
    header = path.read_bytes()[:20]
    if header[:4] != b"\x7fELF":
        return "not-elf"
    machine = struct.unpack("<H", header[18:20])[0]
    return {183: "AArch64"}.get(machine, f"machine-{machine}")


def main() -> int:
    failures = []
    checked = 0
    for arg in sys.argv[1:]:
        for so in sorted(pathlib.Path(arg).rglob("*.so")):
            checked += 1
            libs = needed_libs(so)
            bad = [lib for lib in libs if lib in GLIBC_MARKERS]
            machine = elf_machine(so)
            status = "OK"
            if bad:
                failures.append(f"{so}: glibc dependencies {bad} (not Android/Bionic)")
                status = "FAIL"
            if machine != "AArch64":
                failures.append(f"{so}: unexpected ELF machine {machine}")
                status = "FAIL"
            print(f"[{status}] {so} machine={machine} NEEDED={libs}")
    if checked == 0:
        failures.append("no .so files found to check")
    if failures:
        print("\nAndroid library check FAILED:", file=sys.stderr)
        for failure in failures:
            print(f"  - {failure}", file=sys.stderr)
        return 1
    print(f"\nAndroid library check passed for {checked} libraries.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
