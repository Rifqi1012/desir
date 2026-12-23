# Technology stack

The API 35 baseline is approved for **internal APK testing**. Android pins live in `android/gradle/libs.versions.toml` and `android/app/gradle.lockfile`; Rust uses `Cargo.lock` and `--locked`. Phase 2 added UniFFI, JNA and Tokio. Phase 3 added Reqwest/Serde in Rust. Phase 4 promoted Media3 (`media3-exoplayer`, `media3-session`, `media3-datasource-okhttp`) and OkHttp to `implementation` for the production playback engine. Phase 5 adds `navigation-compose:2.9.0`, `lifecycle-viewmodel-compose:2.9.1`, `datastore-preferences:1.1.7`, bundled static Manrope (SIL OFL 1.1) font weights, and an in-memory session-only `ArtworkLoader` reusing OkHttp/`BitmapFactory` (keeping Coil optional and SQLite `rusqlite` for Phase 6).

## Android and build

| Layer | Exact proposal | Evidence / rationale |
|---|---|---|
| Java / build | Temurin `17.0.21.1` locally, language/toolchain 17; Gradle Wrapper `8.9`; AGP `8.7.2`; Kotlin DSL | [AGP 8.7][agp] supports through API 35, Gradle 8.9 and JDK 17; [Gradle 8.9][gradle] runs on 17. Build Tools `35.0.0` explicitly selected above AGP's `34.0.0` minimum/default; `zipalign -P 16` is available. |
| SDK / NDK | `compileSdk=35`, `targetSdk=35`, `minSdk=26`, `ndkVersion=27.2.12479018`; cargo-ndk `4.1.2`; NDK minimum API 26 | Retain installed toolchain; use API-26 native wrappers. Android 15 target enforces edge-to-edge and affects audio focus; test behavior. |
| Kotlin / Compose | Kotlin/KGP and `org.jetbrains.kotlin.plugin.compose` both `2.1.21`; Compose BOM `2025.05.01` (UI `1.8.2`, Material 3 `1.3.2`) | [KGP matrix][kgp] lists 2.1.21 with Gradle 7.6.3–8.12.1 and AGP 7.3.1–8.7.2; matching Compose compiler [per Kotlin][compose-compiler]. [BOM][compose-bom] POM verified; no direct competing UI pin. |
| Navigation / lifecycle | `navigation-compose:2.9.0`; `activity-compose:1.10.1`; `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose:2.9.1` | Typed or narrowly validated destinations; StateFlow exposure, `collectAsStateWithLifecycle` and structured ViewModel scopes. No Paging dependency until actual complexity warrants it. |
| Coroutines / settings | `kotlinx-coroutines-android:1.10.2` (same `core`/`test` line); `datastore-preferences:1.1.7` | Coroutine cancellation/UDF; Android platform preferences only, no duplicate music database. |
| Media | Media3 `1.7.1` (`media3-exoplayer`, `media3-session`, `media3-datasource-okhttp`), OkHttp `4.12.0` (`implementation`) | AndroidX and OkHttp use Apache-2.0. Unmodified Android codecs; single `MediaSessionService` for background-eligible local sources and foreground-scoped `ExoPlayer` for foreground-only provider sources; no additional software decoder libraries or persistent media cache. |
| Artwork | Phase 5: in-house `ArtworkLoader` (`MediaHttpClient` + `BitmapFactory` downsample + 16 MiB in-memory `LruCache`, zero disk cache); optional later candidate: Coil `3.2.0` (`coil-compose`, `coil-network-okhttp`) | Enforces session-only provider artwork policy (`D02`) without persistent disk writes, deduplicates concurrent fetches, extracts embedded SAF local pictures via `MediaMetadataRetriever`, and trims memory on `ComponentCallbacks2`. |
| Android FFI runtime | `net.java.dev.jna:jna:5.18.1@aar` | Android uses the AAR. JVM tests extract only the host `jnidispatch` binary from the same version's desktop JAR; no desktop JAR enters the APK. |

**Compatibility:** Android lint `8.8.2` (Maven `31.8.2`) remains pinned independently per the [upstream fix][lint] for Lifecycle 2.9.1 on AGP 8.7.2. Kotlin's `main` source set consumes the task-owned generated Kotlin directory directly; KGP 2.1 did not compile it when registered only via AGP 8.7's variant Kotlin sources. AGP owns generated `jniLibs` per variant. Neither workaround changes the SDK, AGP, Kotlin, JDK or NDK.

**Dependency injection:** manual process-level composition root builds one instance of each owner and accepts fakes in tests. Hilt gives compile-time graph/scopes but adds annotation processing and build complexity; Koin gives runtime DI and another scope/runtime layer. Revisit only if the graph or platform modules justify it. Media3 instead of a cross-platform software decoder preserves Android-native focus, transport, and notifications.

## Rust

| Dependency | Exact proposal | Notes |
|---|---|---|
| Rust/Cargo | `1.100.1`, Edition `2024` | Edition 2024 baseline supported since [1.85][edition]; the workspace declares `rust-version` and CLI checks the selected installed compiler without managing rustup. |
| UniFFI | `0.32.1` library and host bindgen | [Upstream AArch64 checksum correction][uniffi-arm] supersedes provisional `0.31.2`. Proc-macro exports with library-mode generation and the same pin for generator/runtime. Host and each unstripped Android library must generate identical Kotlin. Android cleanup uses SystemCleaner on API 34+ with JNA cleaner on older versions in the generated code; app handles are explicitly disposed. |
| Reqwest | `0.12.28` | [Feature manifest][reqwest]: `default-features=false`, `rustls-tls-webpki-roots`. Serde parsing after bounded response reads. No OpenSSL. Rustls `0.23.49` and WebPKI roots `1.0.12`; ring `0.17.14` is statically linked into the verified Rust JNI binary. Keep certificate/hostname verification enabled. |
| Tokio / Tokio-util | `1.54.2` / `0.7.20` | Existing shared two-worker runtime now enables networking with timers. Same `CancellationToken` and `AbortOnDropHandle`. |
| Parsing and typed errors | Thiserror `2.0.18`, Serde `1.0.230`, Serde JSON `1.0.157`, async-trait `0.1.89`, httpdate `1.0.3` | Existing Serde versions locked by bindgen are now also direct dependencies. Async-trait supplies the internal object-safe provider port; httpdate supports `Retry-After` HTTP dates. New direct Rust dependencies are dual MIT/Apache-2.0. Cargo metadata declares Apache-2.0 AND ISC for ring and CDLA-Permissive-2.0 for WebPKI roots; include them in the release license inventory. |
| Rusqlite | `0.40.2`, `bundled` | `libsqlite3-sys:0.38.2` resolved proposal; inspected release tarball embeds SQLite `3.53.2`. Contains [WAL-reset fix][wal] (3.51.3 and later). Verify `sqlite_version()` and transitive pins. Bundled SQLite avoids reliance on Android private/platform DB linkage, with extra binary/update responsibility. |

Keep providers proprietary-API-independent. No Rust audio/DSP until measured and justified; Media3 owns audio I/O. Do not introduce Room alongside the Rust music store or a standalone DI framework while the graph is small.

## 16 KB alignment

Follow [Android's current CLI guidance][pages]. On NDK r27, add both `-C link-arg=-Wl,-z,max-page-size=16384` and `-C link-arg=-Wl,-z,common-page-size=16384` to **Android-only final shared-library** links. Apply equivalent flags to any separate native `.so`; prefer bundled SQLite/static native code inside the final Rust `.so`. Do not depend on 4096, `PAGE_SIZE`, or fixed mapping alignment; for applicable r27 C/C++ 64-bit code use flexible page-size settings/`__BIONIC_NO_PAGE_SIZE_MACRO` and runtime page size. Keep RELRO.

- The internal ABI set is `arm64-v8a`, `armeabi-v7a` and `x86_64`, linked at API 26. This sets the same APK ABI filter for Rust and prebuilt dependencies and excludes `x86` in transitive AARs. ARM64 is the first device target; none of these ABI runtime claims follows from compilation.
- `verifyDebugNative` / `verifyReleaseNative` enumerate every packaged `.so` (12 per APK in Phase 5: Rust `libdesir_core.so`, JNA `libjnidispatch.so`, AndroidX `libandroidx.graphics.path.so`, and DataStore `libdatastore_shared_counter.so` across the three ABIs), validate the ELF machine, `PT_LOAD` alignment and offset/address congruence, RELRO layout, uncompressed packaging and 16 KB ZIP alignment. See [Progress](PROGRESS.md) for evidence. Re-run with every change in native dependencies and test native loading on a device.
- AGP `8.7.2` exceeds the minimum `8.5.1` for packaging uncompressed JNI libraries. Check `zipalign -c -P 16 -v 4 <apk>` with Build Tools 35.0.0 on actual debug/release APKs; if AAB is used, verify `PAGE_ALIGNMENT_16K` and APKs derived from it, pinning bundletool at release time. Packaging cannot repair a misaligned ELF.
- Install and exercise FFI, storage, and playback on a real 16 KB environment (`adb shell getconf PAGE_SIZE` returns `16384`) without relying on compatibility mode, and on supported 4 KB devices. Build/check all advertised ABIs and test each on a suitable target. Upgrading to r28+ would default to aligned native linking, but is not required for this phase.

## Public distribution

The [Google Play target policy][target] specifies API **36+** for new phone apps and updates from August 31, 2026 (extension to November 1, 2026); API 35 here is an internal baseline. [Play 16 KB guidance][pages] requires 16 KB support for affected 64-bit apps targeting API 35+ and notes update enforcement from February 1, 2027. Recheck both requirements for the actual release date/channel.

If Play is a near-term goal, a reviewed API 36 candidate is `compileSdk=targetSdk=36`, AGP `8.10.1`, Wrapper `8.11.1`, Kotlin + Compose compiler `2.2.21`, JDK 17 and Build Tools 35.0.0, retaining min SDK 26 and r27 if verified. [AGP 8.10][agp36] and [KGP matrix][kgp] cover those combinations. SDK platform 36, version changes and retesting require approval; no changes were made to this machine.

[agp]: https://developer.android.com/build/releases/past-releases/agp-8-7-0-release-notes
[gradle]: https://docs.gradle.org/8.9/userguide/compatibility.html
[kgp]: https://kotlinlang.org/docs/gradle-configure-project.html
[compose-compiler]: https://kotlinlang.org/docs/compose-compiler-migration-guide.html
[compose-bom]: https://developer.android.com/develop/ui/compose/bom/bom-mapping
[media]: https://developer.android.com/jetpack/androidx/releases/media3
[coil]: https://coil-kt.github.io/coil/upgrading_to_coil3/
[edition]: https://doc.rust-lang.org/edition-guide/rust-2024/
[uniffi-arm]: https://github.com/mozilla/uniffi-rs/releases/tag/v0.32.1
[reqwest]: https://docs.rs/crate/reqwest/0.12.28/source/Cargo.toml
[wal]: https://sqlite.org/wal.html#the_wal_reset_bug
[pages]: https://developer.android.com/guide/practices/page-sizes
[lint]: https://issuetracker.google.com/issues/418014548
[target]: https://developer.android.com/google/play/requirements/target-sdk
[agp36]: https://developer.android.com/build/releases/past-releases/agp-8-10-0-release-notes
