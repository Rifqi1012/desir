# Environment audit

**Observed 2026-12-20** in an empty, non-Git workspace. The audit used CLI version commands, package properties, binary inspection, and read-only public artifact downloads to memory. No tools were installed, no shell configuration was edited, and no APK or Android native library was built.

| Component | Observed |
|---|---|
| macOS and host | macOS `27.2.1` build `26B131` via `sw_vers`; Darwin `arm64`, hardware arm64 flag `1`, Rosetta translation flag `0`. Some binaries' host strings report `27.2.0`; the OS version above is from `sw_vers`. |
| Homebrew | `/opt/homebrew/bin/brew`, `7.0.21` |
| Java | Eclipse Temurin `17.0.21.1+2` 64-bit; `javac 17.0.21.1`; direct `$JAVA_HOME/bin/java` gives the same version. |
| Rust | rustup `1.29.4`; stable `aarch64-apple-darwin`; rustc `1.100.1 (20ddd0171 2026-11-25)`; Cargo `1.100.1 (3acc79c0c 2026-11-05)`. |
| Rust targets | Host plus `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`; `cargo-ndk 4.1.2`; `rustfmt` and Clippy components installed. |
| Android command-line tools | Cask directory `15859902`; SDK package and `sdkmanager --version`: `22.0`. `sdkmanager` emits a deprecation advisory pointing to `android sdk`; existing CLI works for the audit. |
| ADB and Platform Tools | ADB `1.0.41`; Platform Tools `37.0.3-16887417`; `adb help` lists USB/serial and `pair`/`connect`. No daemon listening on TCP 5037; no matching USB device from the limited IORegistry scan. No ADB server started; connected/device ABI, OS and page size are unverified. |
| SDK/Build Tools | `android-35` revision 2, readable `android.jar`; Build Tools `35.0.0`; `zipalign` supports `-P 16`; `apksigner` and command-line `apkanalyzer` present. No `android-36` platform installed. |
| NDK | `27.2.12479018`; LLVM Clang/LLD `18.0.3`; `darwin-x86_64` directory contains universal ARM64/x86_64 tools (observed Clang, LLD, readelf, objdump), so the directory name is not a Rosetta requirement. Clang API-26 wrappers report `aarch64`, `armv7a`, and `x86_64` Android triples. Link/build remains untested. |
| SDK licenses | Eight license files present: `android-googletv-license`, `android-googlexr-license`, `android-sdk-arm-dbt-license`, `android-sdk-license`, `android-sdk-preview-license`, `google-gdk-license`, `microxr-sysimage-license`, `mips-android-sysimage-license`. Acceptance for future packages not inferred from filenames; no interactive `--licenses` run. |
| Other CLI | Git `2.54.0`, GNU Make `3.81`, Python `3.14.6`, curl/zip/unzip/tar present. Project scripts must not depend on a modern GNU Make or GNU-only flags. |
| App/tool absence | `gradle`, `emulator`, standalone `uniffi-bindgen`, and `bundletool` absent from `PATH`; no emulator package in the configured SDK or Android Studio in the checked standard locations. No Gradle Wrapper or Cargo project yet. None blocks an internal CLI foundation. Use a pinned `bundletool` for Play/AAB verification later if selected. |

Reported local paths match the audit: `JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home`, `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`, `ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018`; `ANDROID_SDK_ROOT` is unset. `~/.zshenv` and `~/.zshrc` exist; their contents were not needed. These are observed values only. Portable discovery: use a consistent SDK location from `ANDROID_HOME` or ignored Android `local.properties` (`sdk.dir`), reject conflicting configured roots, locate NDK via valid `ANDROID_NDK_HOME` or the exact SDK side-by-side version, and validate `source.properties`. Use Gradle's pinned `ndkVersion`, not a machine path.

## Missing components and compatibility

- The [proposed versions](TECH_STACK.md) are compatible on documented constraints and sampled artifacts. Full Gradle resolution and native compile/package are Phase 1/2 tests. There is no need for a globally installed Gradle or bindgen: generate/check in a project Wrapper and generate bindings with a pinned Cargo host CLI.
- API 36 is missing for the current Play submission requirement. Keep API 35 for internal work unless the user approves a Play-first migration; see the [release baseline](TECH_STACK.md#public-distribution). No need to reinstall SDK 35 or NDK r27.
- Authorized physical device access is needed for USB/wireless installation; a confirmed 16 KB test target is needed for release. Use USB with debugging/host authorization, or Android 11+ wireless pairing on a trusted network using `adb pair` followed by `adb connect` when discovery requires it. Enter pairing codes interactively; omit serials/addresses from reports. Optional emulator/system image or remote device testing only with approval if a physical target is unavailable.
- `arm64-v8a` is the proposed default dev/first-release ABI, conditional on the target; `armeabi-v7a` and `x86_64` are candidates, not release promises. Inspect `adb -s "$serial" shell getprop ro.product.cpu.abilist`, `getprop ro.build.version.sdk`, and `getconf PAGE_SIZE`. Host CPU alone never determines APK ABI. Test every ABI advertised, or omit it from release packaging; CLI on the Apple Silicon Mac does not establish x86_64 device coverage.
- The Python HTTPS client rejected the local certificate chain for Google Maven. The system `curl` successfully read the same artifacts with certificate verification enabled; no trust settings changed. If Gradle/JVM downloads fail, diagnose the configured trust chain with the user; don't disable verification or assume Gradle is already validated.

Relevant read-only checks included `sw_vers`, `uname -sm`, `rustup show`, `rustup target list --installed`, `rustc -Vv`, `cargo ndk --version`, `java -version`, `sdkmanager --version`, `adb version`, SDK `source.properties`, `file` on native tools, and API-26 Clang `-dumpmachine`.

## Phase 2 verification

- `make doctor` checks cargo-ndk `4.1.2`, all three Android Rust targets, the pinned SDK/NDK, Python 3 and the project Wrapper. It lists devices via ADB; `make install` also checks the selected device's Android API, ABI list and `getconf PAGE_SIZE` before installation.
- Normal Gradle builds use the pinned side-by-side NDK or a matching `ANDROID_NDK_HOME`. The output is linked at Android API 26 and does not depend on a global UniFFI generator. No global tool, shell configuration or SDK was changed.
- The macOS ARM64 JVM executes the host Rust library for bridge tests. No Android device was attached at the Phase 2 build checkpoint.

## Phase 2.1 device verification

ADB reported an authorized Xiaomi Redmi Note 14 Pro 5G (`24090RA29G`) over USB. It ran Android 16 (API 36) on `arm64-v8a` with `4096`-byte pages. The debug APK launch and connected native bridge tests passed on this device. See [Progress](PROGRESS.md#phase-21-device-checkpoint) for results. Runtime verification on `16384`-byte pages remains pending.
