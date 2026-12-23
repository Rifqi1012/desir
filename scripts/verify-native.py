#!/usr/bin/env python3
"""Check every packaged native library and the APK's 16 KB ZIP alignment."""

import argparse
from pathlib import Path
import subprocess
import tempfile
import zipfile

PAGE_SIZE = 16_384
MACHINES = {
    "arm64-v8a": ("ELF64", "AArch64"),
    "armeabi-v7a": ("ELF32", "ARM"),
    "x86_64": ("ELF64", "Advanced Micro Devices X86-64"),
}
REQUIRED = {"libdesir_core.so", "libjnidispatch.so", "libandroidx.graphics.path.so"}


def aligned_library(readelf: Path, library: Path, abi: str) -> tuple[int, str]:
    output = subprocess.check_output([readelf, "-Whl", library], text=True)
    fields = {}
    loads = []
    relro = []
    for line in output.splitlines():
        key, _, value = line.strip().partition(":")
        if key in {"Class", "Machine", "Type"}:
            fields[key] = value.strip()
        segments = line.split()
        if segments and segments[0] in {"LOAD", "GNU_RELRO"}:
            offset, vaddr, _, _, memsize = (int(field, 16) for field in segments[1:6])
            if segments[0] == "LOAD":
                alignment = int(segments[-1], 16)
                if alignment < PAGE_SIZE or alignment & (alignment - 1):
                    raise ValueError(f"PT_LOAD alignment is {alignment:#x}")
                if (offset - vaddr) % PAGE_SIZE:
                    raise ValueError("PT_LOAD offset and address are not congruent at 16 KB")
                loads.append((vaddr, vaddr + memsize, "W" in "".join(segments[6:-1])))
            else:
                relro.append((vaddr, vaddr + memsize))

    expected_class, expected_machine = MACHINES[abi]
    if (fields.get("Class"), fields.get("Machine")) != (expected_class, expected_machine):
        raise ValueError(f"unexpected ELF class/machine: {fields}")
    if not fields.get("Type", "").startswith("DYN") or not loads:
        raise ValueError("expected an ELF shared library with PT_LOAD segments")
    if not relro:
        raise ValueError("missing GNU_RELRO")
    for start, end in relro:
        if end % PAGE_SIZE and any(
            writable and load_start <= start < end < load_end
            for load_start, load_end, writable in loads
        ):
            raise ValueError("unaligned GNU_RELRO shares a page with writable data")
    return len(loads), "aligned" if all(end % PAGE_SIZE == 0 for _, end in relro) else "safe at segment end"


def verify(apk: Path, readelf: Path, zipalign: Path, expected: set[str]) -> None:
    with zipfile.ZipFile(apk) as archive, tempfile.TemporaryDirectory() as scratch:
        seen = {abi: set() for abi in expected}
        for entry in archive.infolist():
            if entry.filename.endswith((".dylib", ".jnilib", ".dll")):
                raise ValueError(f"host native library in APK: {entry.filename}")
            if not entry.filename.endswith(".so"):
                continue
            parts = entry.filename.split("/")
            if len(parts) != 3 or parts[0] != "lib" or parts[1] not in expected:
                raise ValueError(f"unexpected native entry {entry.filename}")
            _, abi, name = parts
            if name in seen[abi] or entry.compress_type != zipfile.ZIP_STORED:
                raise ValueError(f"duplicate or compressed native entry {entry.filename}")
            seen[abi].add(name)
            library = Path(scratch) / "library.so"
            library.write_bytes(archive.read(entry))
            try:
                segments, relro = aligned_library(readelf, library, abi)
            except ValueError as error:
                raise ValueError(f"{entry.filename}: {error}") from error
            print(f"{entry.filename}: {entry.file_size:,} bytes, {segments} LOAD ≥16 KB, RELRO {relro}")

        for abi, names in sorted(seen.items()):
            if missing := REQUIRED - names:
                raise ValueError(f"{abi} is missing {', '.join(sorted(missing))}")

    subprocess.run([zipalign, "-c", "-P", "16", "4", apk], check=True)
    print(f"APK ZIP alignment passed: {apk.name} ({apk.stat().st_size:,} bytes)")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--ndk", type=Path, required=True)
    parser.add_argument("--zipalign", type=Path, required=True)
    parser.add_argument("--abi", choices=MACHINES, action="append", required=True)
    args = parser.parse_args()
    try:
        readelf, = args.ndk.glob("toolchains/llvm/prebuilt/*/bin/llvm-readelf")
        verify(args.apk, readelf, args.zipalign, set(args.abi))
    except (OSError, ValueError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Desir native verification failed: {error}\n")


if __name__ == "__main__":
    main()
