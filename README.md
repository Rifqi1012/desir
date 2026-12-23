# Desir

**Feel every sound.** Desir is a local-first Android music player built with Kotlin, Jetpack Compose, and Rust. It combines native playback for your own audio files with an original Obsidian–Iris Liquid Glass interface.

> [!IMPORTANT]
> **Desir is in active development.** The current app is an internal developer preview. A permanent streaming provider for mainstream music and new releases in Indonesia has yet to be selected.

[What works](#what-works-today) · [Build from source](#build-from-source) · [Architecture](#architecture) · [Project status](#project-status)

## What works today

| Source | What Desir supports |
| --- | --- |
| **Local audio** | Pick files through Android’s Storage Access Framework. Play in the foreground or background, manage the queue, and control playback from media notifications and the lock screen. Library access is session-scoped. |
| **Audius** | Browse and search experimental discovery. Eligible tracks can play inside Desir while the app is in the foreground. |
| **iTunes Indonesia** | Search track and release metadata. Results link to official listings in an external app or browser. |

The app includes Home, Search, and Library tabs, a floating mini player, a dedicated Now Playing screen, and queue controls with seek, repeat, and shuffle. Settings include system, light, and dark themes; three glass quality tiers; and reduced-motion and reduced-transparency options.

## Build from source

The supported development workflow uses the macOS command line. It requires JDK 17, Android SDK Platform 35, Build Tools 35.0.0, NDK `27.2.12479018`, Rust `1.100.1`, `cargo-ndk` `4.1.2`, Python 3, and Make. The [Gradle Wrapper](android/gradle/wrapper/gradle-wrapper.properties) pins Gradle 8.9.

1. Set `ANDROID_HOME` or set `sdk.dir` in the ignored `android/local.properties` file.
2. Install the Rust targets `aarch64-linux-android`, `armv7-linux-androideabi`, and `x86_64-linux-android`.
3. From the repository root, run:

   ```sh
   make doctor
   make build
   make test
   make lint
   ```

`make build` generates the Kotlin bindings, builds the native libraries, checks APK alignment, and writes `android/app/build/outputs/apk/debug/app-debug.apk`. Run `make bindings` to regenerate the interface separately.

With an authorized Android device connected, use `make install`, `make run`, and `make logs`. Set `ANDROID_SERIAL` when more than one device is listed. To run instrumentation with the screen unlocked:

```sh
GRADLE_USER_HOME="${GRADLE_USER_HOME:-$PWD/.gradle-user-home}" \
  ./android/gradlew -p android :app:connectedDebugAndroidTest
```

The default tests do not call live providers. Debug builds expose provider and native bridge diagnostics under **Settings → Developer diagnostics**. See the [development plan](docs/DEVELOPMENT_PLAN.md#cli-build-contract) for the full CLI contract.

## Architecture

| Layer | Responsibility |
| --- | --- |
| [`android/`](android/) | Kotlin, Compose, app lifecycle, permission handling, appearance settings, and Media3 playback. |
| [`music-core`](rust/crates/music-core/) | Rust domain models, provider integrations, and cancellable networking. |
| [`music-ffi`](rust/crates/music-ffi/) | Typed UniFFI boundary and project-local Kotlin binding generation. |
| [`scripts/`](scripts/) | Build, device, and native packaging checks. |

Media3 owns live playback and the queue. A playback coordinator keeps one player active and separates background-capable local audio from foreground-only streams. Provider data and artwork are session-scoped. Appearance preferences persist separately through DataStore.

## Project status

The Android UI, local playback, and Kotlin–Rust bridge have been exercised on a physical ARM64 device with 4 KB memory pages. APK and native-library alignment checks pass for 16 KB pages; runtime verification on a 16 KB device is pending.

Persistent library storage, a permanent mainstream provider, and public app distribution remain open. The [progress log](docs/PROGRESS.md) documents what has been tested and the remaining release checkpoints.

| Read next | Documentation |
| --- | --- |
| Product scope and milestones | [Requirements](docs/REQUIREMENTS.md) · [Development plan](docs/DEVELOPMENT_PLAN.md) |
| Playback, caching, and architecture | [Architecture](docs/ARCHITECTURE.md) · [Decisions](docs/DECISIONS.md) |
| Catalog access and rights | [Provider research](docs/PROVIDER_RESEARCH.md) |
| Interface and accessibility | [Design system](docs/DESIGN_SYSTEM.md) |
| Build environment and verification | [Tech stack](docs/TECH_STACK.md) · [Environment](docs/ENVIRONMENT.md) · [Performance](docs/PERFORMANCE.md) |

## License and attribution

No project-wide license has been declared. Third-party components retain their own licenses, including [Manrope (SIL Open Font License 1.1)](android/app/src/main/assets/licenses/MANROPE_OFL.txt). Provider content is governed by each provider’s terms and the applicable content rights.
