# Progress

**2026-12-21 — Phase 5 Premium Liquid Glass UI passed automated unit/Compose UI tests, build/16 KB static verification, and physical ARM64/4 KB device visual and regression review. Mainstream direct audio remains unresolved. Phase 6 (SQLite library and persistence) awaits explicit approval; 16 KB runtime and manual Bluetooth/cross-app audio focus remain release checkpoints.**

## GitHub documentation

- **2026-12-23:** Created the public [Desir repository](https://github.com/Rifqi1012/desir) and prepared an English README that labels the app as an active-development preview and documents the current features, developer workflow, and release checkpoints. Removed the physical device serial from the public-facing test evidence. This documentation work does not advance the development phase.

## Phase 5 evidence

- Pre-Phase 5 local Git checkpoint recorded at commit `58e4515` (`Phase 4: production Media3 playback engine`, on top of `a72eb0a`).
- Implemented the Obsidian-Iris Premium Liquid Glass design system (`DesirTokens`, `DesirTheme`, `DesirIcons`, bundled static Manrope SIL OFL 1.1 weights 400/500/600/700 + `MANROPE_OFL.txt`), DataStore `AppearancePreferencesRepository` (`System`/`Dark`/`Light`, `High`/`Standard`/`Reduced` glass tiers, `Reduce transparency`, `Reduce motion`), session-only 16 MiB `ArtworkLoader` and WCAG-guarded `DynamicAccentExtractor`, reusable component suite (`GlassComponents`, `MusicComponents`, `PlaybackComponents`), `DesirUiViewModel`, eight-route single-Activity Navigation Compose shell (`DesirApp`: `Home`, `Search`, `Library`, `NowPlaying`, `Queue`, `ArtistDetail`, `AlbumDetail`, `Settings`), retired temporary `PlaybackActivity`, and gated developer diagnostics behind `src/debug` inside `SettingsScreen`.

| Verification | Actual result |
|---|---|
| Build, lint, and tests | `make doctor`, `make bindings`, `make build`, `make test`, and `make lint` passed. **12 Rust unit tests** and **16 JVM unit tests** (`DesirThemeTest`, `NativeCoreHostTest`, `PlaybackPolicyAndStateTest`, `PlaybackSourceResolverTest`, and `DesirDesignAndViewModelTest` covering WCAG contrast/accent safety, debounced search + outdated-query guard + pagination, and exact provider-ID artist/album filtering) passed (0 failed, 0 skipped). Rustfmt, Clippy (`-D warnings`), `:app:lintDebug`, and `:app:lintVitalRelease` passed (**0 errors**, 37 non-blocking warnings: 33 `GradleDependency`, 3 `AndroidGradlePluginVersion`, 1 `ExportedService`). |
| Packaging and 16 KB checks | Debug APK **`38,192,525` bytes** (+1,854,336 B vs Phase 4; SHA-256 `c9c6353f53143de35959fead8b46d80308415b0f32f728074bb145f75a00afef`); unsigned release APK **`22,430,658` bytes** (+1,027,956 B vs Phase 4). **Twelve** packaged ELF `.so` libraries per APK (`libdesir_core.so` unchanged; `datastore-preferences:1.1.7` adds `libdatastore_shared_counter.so`: 7,112 B `arm64-v8a`, 4,416 B `armeabi-v7a`, 6,224 B `x86_64`) passed 16 KB `PT_LOAD`, RELRO, and `zipalign -P 16` checks for both debug and unsigned release. Debug v2 signature verified (`apksigner verify`). |
| Device instrumentation and UI regression | On Xiaomi Redmi Note 14 Pro 5G (`24090RA29G`, Android 16 / API 36, `arm64-v8a`, 4,096-byte pages): **`OK (12 tests)`** in 11.572 s across `MainActivitySmokeTest` (1), `CatalogDeviceTest` (1 default), `NativeCoreDeviceTest` (2), `PlaybackEngineDeviceTest` (3), `DesirNavigationUiTest` (1: Home → Search → Library → Settings theme/glass toggles → live local audio playback surviving tab switches → MiniPlayer → NowPlaying → Queue → Back without playback interruption), and 2 default-skipped opt-in visual capture methods (`DesirVisualReviewTest`, executed separately and passing `OK` in 28.903 s and 11.658 s). |
| Device visual review | Captured and visually audited **18 full-screen (1220×2712) PNG screenshots** from the physical Xiaomi device across Home (loading dark, live Audius dark, light, reduced transparency, 140% font scale), Settings (dark, light, reduced transparency), Search (empty, loading skeletons, live `Koven` Profiles/Albums/Tracks results), Library (honest session-scoped SAF empty state, MiniPlayer active overlay, 140% font scale), Now Playing (live Audius `High` glass tier, local background-capable audio, dismissible restricted-track error banner), and Queue (2-item active highlight + accessible reorder/remove buttons). Fixed 6 visual defects discovered during device inspection: (1) replaced variable Manrope `fvar` (`wght=200` ExtraLight fallback on Android 16) with static 400/500/600/700 TTFs; (2) pinned top back headers on Settings, Queue, Artist, and Album screens above scrolling lists; (3) added a bottom vertical fade scrim behind floating `MiniPlayer` + `GlassNavigationBar`; (4–5) allowed 2-line titles and subtitles in `QueueItem`; (6) switched `GlassNavigationBar` items to stacked icon+label layout at `fontScale >= 1.2f` eliminating 140% font-scale label truncation. |
| Runtime logs, startup, and memory | Cold launch `am start -W`: **`1,201 ms` TotalTime** (`Status: ok`). Post-startup `dumpsys meminfo com.desir.music`: **`140,949 KB` TOTAL PSS** (Native Heap 25.4 MiB, Dalvik Heap 4.9 MiB, Graphics 34.5 MiB). Process logcat contained zero `FATAL EXCEPTION`, `AndroidRuntime`, `ANR`, `NetworkOnMainThreadException`, `UnsatisfiedLinkError`, or signed URL leaks. |
| Remaining limitations | Permanent primary mainstream streaming provider remains unresolved (Audius experimental & foreground-only; iTunes Indonesia official external links only). Library remains session-scoped SAF until Phase 6 SQLite persistence. Manual Bluetooth/headset controls, manual cross-app audio focus interruption, and runtime 16 KB page-size device verification remain pending release checkpoints. |

See [Design System](DESIGN_SYSTEM.md) and [Performance](PERFORMANCE.md#phase-5-liquid-glass-ui-and-size-audit) for full token, rendering-tier, and APK size details. No Phase 6 SQLite library persistence work has started; awaiting explicit user approval.

## Phase 4 evidence

- Pre-Phase 4 local Git checkpoint created at commit `a72eb0a` (69 tracked files, excluding caches, build outputs, local configs, and credentials).
- Implemented the provider-independent Media3 playback engine under `com.desir.music.playback` (`PlaybackModels`, `PlaybackPolicy`, `PlaybackSourceResolver`, `LocalAudioResolver`, `MediaHttpClient`, `PlaybackMediaItemMapper`, `DesirPlaybackService`, `ForegroundPlayerHost`, `PlaybackCoordinator`, `DesirPlaybackRuntime`, and `DesirApplication`), promoted `NativeCatalog` to `src/main`, extended Rust/UniFFI capability metadata (`background_playback`, `background_allowed`), added `PlaybackActivity` minimal test UI, and refactored debug `ProviderDiagnosticsActivity` to reuse the shared coordinator (removing `PlaybackProbe`).

| Verification | Actual result |
|---|---|
| Build, lint, and tests | `make doctor`, `make bindings`, `make build`, `make test`, and `make lint` all passed. **12 Rust unit tests** and **13 JVM unit tests** (including host FFI, `PlaybackPolicyAndStateTest`, and `PlaybackSourceResolverTest`) passed (0 failed, 0 skipped). Rustfmt, Clippy (`-D warnings`), and `:app:lintDebug` passed (0 errors, 28 warnings: 24 GradleDependency, 3 AndroidGradlePluginVersion, 1 ExportedService for `MediaSessionService`). |
| Packaging and 16 KB checks | Debug APK **`36,338,189` bytes** (+748,310 B vs Phase 3); unsigned release APK **`21,402,702` bytes** (+3,119,838 B vs Phase 3 due to promoting Media3/OkHttp to `implementation` + adding `media3-session:1.7.1`). Nine packaged ELF `.so` libraries per APK and `zipalign -P 16` passed for both debug and unsigned release. Debug APK v2 signature verified (`apksigner verify`), and installed `base.apk` SHA-256 (`50bc7843...`) matched local `app-debug.apk`. |
| Device instrumentation | On Xiaomi Redmi Note 14 Pro 5G (`24090RA29G`, Android 16 / API 36, `arm64-v8a`, 4,096-byte pages, USB authorized): **`OK (9 tests)`** in 4.511 s across `MainActivitySmokeTest` (1), `NativeCoreDeviceTest` (2), `CatalogDeviceTest` (1 default + 2 opt-in skipped), and `PlaybackEngineDeviceTest` (3: SAF/MediaStore `LocalAudioResolver` validation including unsupported/missing/ungranted/invalid URIs; live Media3 `DesirPlaybackService` queue playback, seek, pause/resume, background survival, next/prev, reorder, remove, repeat/shuffle, and repeated stop/play/release cycles; external handoff + foreground-only background blocking). Separate live iTunes instrumentation run passed (`search_ms=1341`, `lookup_ms=2047`, `resolve_ms=3222`, `cancel_ms=8`). |
| Physical manual checks | Listener confirmed on device: (1) local audio playback via SAF (`Music/DesirSample/` 45 s synthetic WAV fixtures, deleted after test) played audibly, continued after pressing Home and locking the screen, and media notification + lock screen controls were visible and operable (`dumpsys media_session` confirmed active `desir_background_playback_session`); (2) experimental Audius played in `PlaybackActivity` and stopped immediately upon pressing Home (foreground-only enforced); (3) iTunes official external link handoff worked without entering ExoPlayer. |
| Untested / hardware gaps | Manual cross-app audio focus interruption and physical Bluetooth/headset button & disconnect testing were **not** exercised by the listener during this session (Media3 `AudioAttributes(..., true)` and `setHandleAudioBecomingNoisy(true)` are configured and verified in code/tests). Runtime 16 KB page-size testing remains a release checkpoint. |
| Runtime logs and memory | Cold launch `am start -W`: 980–1,009 ms (`Status: ok`). Idle `dumpsys meminfo`: 147,788 KB TOTAL PSS (debug build). Final app logcat showed zero `FATAL`, `AndroidRuntime`, `NetworkOnMainThreadException`, or signed URL markers. |

Packaged `libdesir_core.so` bytes (Phase 3 → Phase 4):

| ABI | Phase 3 debug | Phase 4 debug | Phase 3 unsigned release | Phase 4 unsigned release |
|---|---:|---:|---:|---:|
| `arm64-v8a` | 8,291,544 | 8,291,800 | 3,934,176 | 3,935,032 |
| `armeabi-v7a` | 4,417,980 | 4,418,364 | 2,489,940 | 2,490,564 |
| `x86_64` | 9,503,768 | 9,504,024 | 4,302,792 | 4,303,688 |

See [Performance](PERFORMANCE.md#phase-4-playback-engine-and-size-audit) for the full APK/Media3/Cargo size audit. No Phase 5 Liquid Glass UI work has started; awaiting explicit user approval.

## Phase 3 evidence

- The [provider review and Indonesian storefront sample](PROVIDER_RESEARCH.md#phase-3-findings) found 19/20 exact-release metadata matches in Apple storefront search. The iTunes Search API yielded 0/20 authorized direct audio sources; storefront links do not verify paid external playback. YouTube Data API requires a configured project key. No primary provider has been selected.
- `music-core::music` implements the provider port/registry, the experimental Audius adapter and the Indonesian iTunes Search API adapter. `music-ffi` extends the existing session with typed async catalog operations. The Android debug screen uses the same Kotlin→Rust bridge and a foreground-only Media3 probe. See [Architecture](ARCHITECTURE.md#provider-and-normalized-domain) and [Tech Stack](TECH_STACK.md).

| Verification | Actual result |
|---|---|
| Audius live catalog | Ordinary CLI calls returned two distinct eight-ID `Koven` pages (offsets 0 and 8), track and uploader details, a `Butterfly Effect` album response, trending tracks, and the release feed. Android Provider Diagnostics displayed the real `Koven - Gold` track, uploader, album, date, duration and artwork on the initial run. Artwork may be omitted on later responses if the node is outside the POC's approved hosts. Pagination, artist/album details, and discovery were exercised against the public API from the CLI; device operations were search, track details, artwork, and source resolution. |
| Android playback | On the Xiaomi Redmi Note 14 Pro 5G (`24090RA29G`), Android 16/API 36, ARM64, 4,096-byte pages, USB authorized, the listener confirmed audible `Koven - Gold` playback and working Pause/Play. ADB observed the paused position at 15 s. In the final build the listener confirmed playback, release, and return from diagnostics; ADB observed the same app PID and resumed `MainActivity`. One track was audibly tested; an end-to-end full-duration or in-play network-change test was not recorded. |
| Android iTunes handoff and recovery | The opt-in Android test confirmed a real search for `Idgitaf Sedia Aku Sebelum Hujan`, track lookup, official listing resolution, and coroutine cancellation in the next paced search. With Wi-Fi/mobile data temporarily disabled and no default network, a separate test returned the typed network failure. Original network settings were restored, and the live calls passed on cellular. Android dispatched a matching official HTTPS link to Chrome via `ACTION_VIEW`; this does not verify subscriber or paid playback. |
| Tests | **12 Rust tests and 4 JVM tests passed**, with Rustfmt/Clippy and Android lint passing (0 errors, 24 warnings). Default Android instrumentation reported four passes and two opt-in cases skipped; both skipped cases passed in their separately configured offline/live runs. The final smoke test passed with the screen awake; an earlier locked/dozing rerun had no Compose hierarchy. |
| Runtime fixes and logs | Audius resolution succeeded but its media node responded with HTTP 307; the approved validator returned HTTP 206 for a bounded Range read. Media3 now follows exactly one approved HTTPS redirect with Range preserved. Logcat also found `NetworkOnMainThreadException` on leaving the screen when OkHttp synchronously retired an idle TLS socket; the probe now retains no idle media connections and the loader closes sockets. In the final playback/release window, app logcat had no critical runtime or signed URL markers, and the app returned to `MainActivity` without a process restart. |
| Packaging | Final debug APK **35,589,879 bytes** (+**22,159,109** from Phase 2); unsigned release **18,282,864 bytes** (+**8,962,048**). Nine packaged ELF libraries per APK and 16 KB ZIP alignment passed for both profiles. Debug APK signature verified, and the installed SHA-256 matched the local APK. The debug-only Activity, Media3 harness and `INTERNET` permission are absent from the release variant. |

Packaged `libdesir_core.so` bytes (including the Rust TLS/network stack):

| ABI | Phase 2 debug | Phase 3 debug | Phase 2 unsigned release | Phase 3 unsigned release |
|---|---:|---:|---:|---:|
| `arm64-v8a` | 1,283,384 | 8,291,544 | 656,176 | 3,934,176 |
| `armeabi-v7a` | 697,268 | 4,417,980 | 442,948 | 2,489,940 |
| `x86_64` | 1,372,584 | 9,503,768 | 680,368 | 4,302,792 |

[Performance](PERFORMANCE.md#phase-3-provider-poc) records host response times, Android latency/cancellation observations, counts and measurement limits. No provider account, API credential, backend, billing or purchase was used. Remaining decisions: whether to offer official mainstream handoff, whether to pursue licensing or subscriber playback, and whether the experimental Audius source is useful beyond technical validation. No Phase 4 production playback work has started.

## Phase 2.1 device checkpoint

| Area | Actual result |
|---|---|
| Device | Xiaomi Redmi Note 14 Pro 5G (`24090RA29G`), Android 16 / API 36, `arm64-v8a`, `getconf PAGE_SIZE` = `4096`. `adb devices -l` reported `device` over USB (authorized). |
| APK and install | `make install` checked the debug build against current Gradle inputs, verified the packaged native libraries, and installed the APK. The installed `base.apk` SHA-256 matched the local debug APK (`1eb4f23bdc4062773039b93adbd2814f2907664093a387f9d70ad91f0a160d6d`). |
| Startup and native calls | `make run` started `com.desir.music/.MainActivity`. ADB confirmed it was the resumed activity; its diagnostics showed Rust core `0.1.0`, bridge revision `1`, `3700` sync and `4200` async. The device test exercised `coreVersion()`, `CoreSession.open()`, `CoreInfo` conversion (including `workerThreads = 2`), `demoBasisPoints()`, async result delivery, and `InvalidValue(maximum = 100)` across UniFFI. |
| Cancellation and cleanup | The device test verified suspension from the main thread, coroutine `cancelAndJoin()`, exit from the session scope guarded by `shutdown()` and handle closure, and a successful async request in a fresh session. This exercises the cleanup path without measuring native allocations. |
| Instrumentation | `:app:connectedDebugAndroidTest`: **3 passed, 0 failed, 0 skipped**. The tests covered the launch screen, packaged Rust calls and record/error conversion, and cancellation followed by reopening a session. Gradle reports are under `android/app/build/outputs/androidTest-results/connected/debug/`. |
| Logcat | The app and test logs showed successful ARM64 JNA loads. Inspection of the `main`, `system`, `crash`, and `events` buffers for the verification window found no `UnsatisfiedLinkError`, JNA load failure, UniFFI checksum mismatch, Rust panic, unexpected native exception, app `AndroidRuntime` error, crash, or ANR. |

The first installation attempt was cancelled by Xiaomi's USB installation prompt while the screen was locked (`INSTALL_FAILED_USER_RESTRICTED`). Installation succeeded after unlocking the phone and confirming the prompt. The debug APK was installed again and relaunched after Gradle cleaned up its test installation. No runtime fix or change to source, dependencies, or tooling was needed.

Coverage is limited to the debug APK on this ARM64 device. Static 16 KB ELF and ZIP alignment checks passed in Phase 2; Android runtime on an environment reporting `16384`-byte pages has not been tested.

## Phase 2 evidence

| Area | Actual result |
|---|---|
| Versions | UniFFI generator/runtime `0.32.1` (upstream AArch64 Kotlin checksum correction), JNA `5.18.1` AAR, Tokio `1.54.2`, Tokio-util `0.7.20`. AGP 8.7.2, Kotlin 2.1.21, API 35 and lint 8.8.2 override unchanged. |
| Rust | Locked workspace tests: **6 passed**. Rustfmt and Clippy (workspace, all targets/features, `-D warnings`) passed. Host and Android native builds passed; Android API 26 linkage uses NDK `27.2.12479018` and cargo-ndk `4.1.2`. |
| Binding and Kotlin | `buildRustHost` and `generateDesirBindings` produced `android/app/build/generated/uniffi/kotlin/com/desir/music/nativecore/generated/desir_core.kt`. Host Kotlin output matched generation from all three unstripped Android libraries in debug and release. Kotlin compilation passed. |
| JVM bridge | **4 JVM tests passed**, including **3 real Kotlin/JNA → macOS Rust bridge tests** for records, sync/results, typed sync/async failures, cancellation, repeated access and shutdown. Rust tests exercise shared runtime and detached-task prevention. |
| APKs and CLI | `make doctor`, `make bindings`, `make build`, `make test`, `make lint`; Gradle debug, instrumentation APK, lint and unsigned release tasks passed. Packaging validation passed for debug and unsigned release. Clean direct Gradle build from a project and SDK path with spaces passed; unchanged repeat skipped native builds and bindgen. |
| Static native evidence | Nine `.so` entries per APK: Desir, JNA and AndroidX graphics-path on each ABI. All required ELF/RELRO and uncompressed ZIP checks passed with `zipalign -P 16`. Debug APK signature v2 verified. This is separate from device runtime compatibility. |
| Android device | No device was attached at the build checkpoint. The [Phase 2.1 device checkpoint](#phase-21-device-checkpoint) records subsequent physical ARM64 4 KB results. |

Packaged `libdesir_core.so` sizes:

| ABI | Debug bytes | Unsigned release bytes |
|---|---:|---:|
| `arm64-v8a` | 1,283,384 | 656,176 |
| `armeabi-v7a` | 697,268 | 442,948 |
| `x86_64` | 1,372,584 | 680,368 |

The clean debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` (**13,430,770 bytes**, previously **9,476,912 bytes** in Phase 1). The unsigned release verification artifact is `android/app/build/outputs/apk/release/app-release-unsigned.apk` (**9,320,816 bytes**). See [Performance](PERFORMANCE.md#phase-2-host-baseline) for timing. Debug lint reported **0 errors and 18 dependency/version-availability warnings**. SDK XML version, experimental lint and AGP's decision to preserve prebuilt JNA rather than strip it are non-blocking warnings.

## Phase 1 evidence

| Area | Actual result |
|---|---|
| Toolchain | `make doctor` and Wrapper `--version` passed: Gradle 8.9, JDK 17.0.21.1, SDK 35, Build Tools 35.0.0, NDK 27.2.12479018, Rust 1.100.1. Wrapper JAR and distribution SHA-256 verified. |
| Rust | Host workspace build, `cargo fmt --all -- --check`, locked workspace tests (**2 passed**), and Clippy all targets with `-D warnings` passed. No Rust `.so` is included in the APK. |
| Android | Clean `:app:assembleDebug`, `:app:testDebugUnitTest` (**1 passed**), `:app:lintDebug`, and `:app:assembleDebugAndroidTest` passed. Normal Wrapper builds also passed with the dependency lock in place. |
| APK | `android/app/build/outputs/apk/debug/app-debug.apk`, **9,476,912 bytes**; `com.desir.music`, min SDK 26, target SDK 35. `apksigner verify` passed (v2) and `zipalign -c -P 16 4` passed. APK contains transitive AndroidX `graphics-path:1.0.1` JNI libraries; the ZIP check is not a full ELF or runtime audit. |
| CLI behaviors | `make doctor build test lint` also passed on a clean copy with spaces in both the project path and `sdk.dir`. Real `make install`, `make run`, and `make logs` rejected the missing-device state. Separate ADB fixtures exercised multiple, unauthorized and missing-selected-device branches; these were CLI tests only. |
| Device | `adb devices -l` reported no attached device. The MainActivity smoke test APK was built, but install, launch, instrumentation and device logs were not verified. |

**Build deviation:** AGP 8.7.2's bundled lint crashed in the Lifecycle 2.9.1 Kotlin Analysis API detector. The documented project-level lint 8.8.2 override fixed it with checks enabled. The approved AGP, Gradle, Kotlin, SDK and NDK remain unchanged. Final lint reported zero errors and 18 version-availability warnings. The experimental lint setting and SDK XML v4/v3 warning are non-blocking.

## Open work

- Before release, repeat native runtime verification on an Android environment reporting `16384`-byte pages and validate each ABI advertised for release.
- Mainstream and current music in Indonesia is the approved product goal. Audius is an experimental candidate only; authorized mainstream options, provider requirements and real POC results determine the final choice. Phase 1 contains no provider code.
- Internal distribution stays on API 35. Public migration is tracked separately in [Tech Stack](TECH_STACK.md#public-distribution). No critical build errors remain.

**Phase 0 evidence:** [Environment](ENVIRONMENT.md) captures the original read-only tool audit; [Provider Research](PROVIDER_RESEARCH.md) records documentation and licensing findings. No provider endpoints or playback were tested in Phases 0–2.

**Next checkpoint:** review the Phase 5 Premium Liquid Glass UI and device visual evidence before approving Phase 6 (SQLite library and persistence).
