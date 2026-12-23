# Architecture

Desir is a single-process Android client without a required Desir backend or account. Kotlin owns platform I/O, lifecycle, the Obsidian-Iris Liquid Glass Compose UI, local appearance DataStore preferences, and live Media3 playback; Rust owns portable music logic and provider networking. The durable local SQLite music store belongs to Phase 6, and primary mainstream provider selection remains open.

## Modules and dependency direction

```text
desir/
├── AGENTS.md, README.md, Makefile, .gitignore
├── docs/
├── scripts/
├── android/
│   ├── app/                 # Compose shell, nativecore adapter, debug diagnostics, tests
│   ├── gradle/              # wrapper files and libs.versions.toml
│   ├── gradlew, gradlew.bat, gradle.properties
│   ├── settings.gradle.kts
│   └── build.gradle.kts
└── rust/
    ├── Cargo.toml, Cargo.lock
    └── crates/
        ├── music-core/      # portable diagnostics, errors, runtime, lifecycle
        └── music-ffi/       # libdesir_core, UniFFI proc macros/TOML and host bindgen
```

The Phase 5 route is `MainActivity` → `DesirApp` (Navigation Compose shell) → `DesirUiViewModel` → Kotlin `NativeCatalog` / `PlaybackController` → generated UniFFI Kotlin → `music-ffi` → `music-core`. Compose never imports generated UniFFI types. `DesirApplication` acts as the manual process-level composition root owning `DesirPlaybackRuntime`, `AppearancePreferencesRepository` (Jetpack DataStore for appearance preferences only), and `ArtworkLoader` (16 MiB bounded in-memory session cache with `onTrimMemory` eviction and zero disk writes for provider artwork). Temporary `PlaybackActivity` is retired; `NativeDiagnostics` and `ProviderDiagnosticsActivity` live exclusively in `src/debug` behind a debug-only section in `SettingsScreen` (the `release` source set supplies a no-op `Unit`). Keep tests next to their owner.

Split `android/core` (design, player, bridge) or `feature/*` into real modules when reuse, ownership or build isolation justifies it. Split `music-domain`, `music-providers` and `music-storage` when a second platform or multiple providers benefit from separate builds. For iOS/desktop, keep the Rust core and replace platform adapters, URI permissions, secure storage and playback controller. No Tokio code or Android classes in domain models.

```mermaid
flowchart LR
  UI[Compose screen] -->|user intent| VM[ViewModel and UDF reducer]
  VM -->|catalog and library| KA[Kotlin repository adapter]
  KA --> B[UniFFI DesirCore]
  B --> UC[Rust use cases and repository ports]
  UC --> PA[Provider adapters via Reqwest]
  UC --> DB[SQLite adapter]
  UC --> MC[Session cache]
  VM -->|transport and queue commands| C[MediaController]
  C --> S[MediaSessionService and one ExoPlayer]
  S -->|requested source and permitted snapshots| KA
  S -->|player events| C
  C --> VM
  VM -->|lifecycle collected StateFlow| UI
  UI -->|artwork policy and URL or URI| AL[Session ArtworkLoader]
```

## Provider and normalized domain

**Phase 3 implementation:** `music-core::music` owns a provider registry and the `MusicProvider` port. A provider-scoped opaque ID identifies a source item, never an assumed equivalent recording. The port provides search, track details and playback resolution, with optional artist, album, trending and recent-album reads; unsupported methods return a typed error. `Track` keeps album, artist, duration, release date, artwork, source link and license optional. An Audius uploader profile is labeled as such. Pagination returns an opaque continuation bound to provider and trimmed query; the POC uses eight tracks per Audius page, bounded offsets and deduplication by provider ID. iTunes Search API has no advertised pagination.

The two adapters share a Reqwest client using rustls and WebPKI roots, bounded JSON/image reads and three concurrent request slots. Connect and per-attempt timeouts are configurable (4 s and 10 s defaults), redirects are disabled, and known providers have process-level pacing. Selected transient HTTP failures have two bounded exponential retries; `429` honors `Retry-After` and returns a typed rate limit when waiting inline would be too long. Failed DNS/connect/TLS/body transport is represented as a redacted network error, with timeouts distinguished. Audio and artwork use HTTPS only; the POC accepts a limited Audius asset host set and omits unknown hosts. A resolved URL crosses the bridge only in memory; the player owns all continuous audio traffic. There are no provider credentials or persistent provider caches.

The implemented source variants are `DirectAudio`, `ExternalListing`, `Restricted`, and `Unavailable`. Audius rechecks track metadata and anonymous access before resolving an eligible MP3 near play time. iTunes provides an official store handoff with no subscription or purchase entitlement implied; it does not provide a Media3 input. Embedded video, app-local URI playback, and licensed provider SDK playback need separately approved integrations.

**Later scope:** mixed-entity search, playlists and recommendations may extend this same port where supported. Catalog read, playback mode and data rights are evaluated independently.

| Domain data | Key design |
|---|---|
| `TrackId`, `ArtistId`, `AlbumId`, `PlaylistId` | Typed `(ProviderId, opaqueSourceId)`; Desir-local UUIDs or adapter IDs. Never key by title, name or URL. Cross-provider equivalence needs verified recording evidence and explicit user choice. |
| `Track`, `Artist`, `Album`, `Playlist` | Provenance, display fields, optional duration/date/credits/relationships, provider attribution/deep link where permitted, availability. Preserve missing data and distinguish uploaders/releases from verified artists/albums. |
| `Artwork`, `SearchResult` | Artwork URI/type, optional size and provider policy. Search is a paginated mixed-entity or provider-scoped page with opaque cursor, section and safe partial failures; codec/bitrate not assumed from catalog metadata. |
| `ProviderCapabilities` | Supported search entity types, detail/discovery/playlist actions, recommendation kinds, auth, playback modes, background/seek/offline flags and metadata/artwork/user-reference retention. Static policy intersects per-track rights, region, license, subscription, and source availability. Unknown rights disable gated features. |
| `PlaybackSource` / `StreamInfo` | Closed variants: authorized `Direct(StreamInfo)`, `LocalItem(TrackId)`, `OfficialEmbed(providerMediaId)` (only if separately approved), `ExternalHandoff(canonicalUri)`. Direct includes HTTPS URI, format hint, optional expiry and only explicitly scoped headers if provider requires them. Hold in memory only; do not use as identity. No preview presented as a full track. |

Use a selected provider per query in MVP; optionally expose separate source sections with bounded concurrency and independent cursors where policies allow it. Cursor is bound to provider, query/filter, locale/region and auth scope; discard when they change. Dedup the same provider/kind/ID, never merge externally based on titles; keep YouTube results in their own labeled scope if approved. Per-provider Reqwest client, timeout, bounded body, HTTPS-only approved API/redirect hosts and no credentials across unapproved redirects; handle pagination/rate limits and cancellation in Rust. Keep playback info distinct from catalog cache.

Local MVP uses the Storage Access Framework (`ACTION_OPEN_DOCUMENT`, persist read grant when supported), Kotlin `ContentResolver` for tags/URI access and bounded local import batches over the bridge. Use generated app-local IDs with locator mapping and reconcile revoked/missing files on access. Rust queries imported domain records; Kotlin resolves local IDs back to `content://` during playback. No broad storage access/indexing or sharing. Later MediaStore indexing, if approved, requires appropriate Android version permissions and separate lifecycle tests.

## UniFFI boundary

**Implemented in Phase 2:** `coreVersion()` returns the compiled core version. `CoreSession.open()` creates a closable session; `info()` returns an immutable `CoreInfo(version, bridgeRevision, workerThreads)` and `demoBasisPoints()` is a deterministic synchronous diagnostic. `newDemoRequest()` exposes a cancellable object whose `run()` awaits a real Tokio timer and returns a value or typed error. Demo names are intentionally separate from future catalog interfaces. `music-core` does not link UniFFI. `music-ffi` maps typed errors and records; `uniffi.toml` fixes package `com.desir.music.nativecore.generated` and library name `desir_core`.

**Phase 4 addition:** `ProviderCapabilities` and `MusicCapabilities` expose `background_playback`, and `PlaybackSource::DirectAudio` carries `background_allowed` (`false` for experimental Audius). `NativeCatalog` lives in `src/main` so production playback resolution reuses the same UniFFI session/cancellation boundary without duplicating bindings. No audio bytes or playback-progress polling cross UniFFI.

- **Executor:** UniFFI polls on the foreign side; it does not provide a Tokio context. Rust lazily initializes one two-worker Tokio runtime via `OnceLock`, now with timers and I/O enabled. Native sessions are independent. Exported work reuses the same cancellable task runner and awaits an `AbortOnDropHandle`. Closure of one session does not stop the shared runtime or another session; the process releases the shared worker pool on exit.
- **Cancellation and disposal:** each request uses a session child token. Cancellation is sticky; session shutdown stops admission and signals the children. Kotlin dispatches even sync work through `Dispatchers.IO`, opens and closes JNA handles inside the dispatcher block, and cancels/closes the request in `finally`. Generated Kotlin frees the Rust future on cancellation; Rust task abort on future drop provides a second cleanup path. Kotlin preserves coroutine cancellation and maps native validation/closed/runtime errors to its own typed exceptions. Debug UI collects within the STARTED lifecycle and shows loading, data, or a safe error; it does not synthesize a result on load failure.
- **Future:** initialize approved scoped paths in the core and keep migrations/SQLite connections on a dedicated blocking worker. An admitted write can commit even if the waiting coroutine is cancelled; use idempotent commands. No position-tick calls or PCM over FFI. Preserve the error distinction between authentication, restrictions, expiration, transient failures and cancellation.

## Native playback

**Phase 4 implementation (`com.desir.music.playback`):** Desir uses one process-scoped `DesirPlaybackRuntime` (owned by `DesirApplication`) and one `PlaybackCoordinator` that guarantees at most one active `ExoPlayer` at any time. Media3 is the single source of truth for playback state, queue order, repeat mode, shuffle mode, buffered position, duration, and current position. Rust never holds duplicate active player state.

- **Provider-aware lifecycle separation (architectural trade-off):** Because Media3 `MediaSessionService` automatically publishes media notifications and lock-screen resumption controls when active, Desir separates playback hosts by lifecycle eligibility under the single `PlaybackCoordinator`:
  - **Background-capable queues (`LocalAudio` via SAF):** Routed to `DesirPlaybackService` (`MediaSessionService`, `foregroundServiceType="mediaPlayback"`, `DefaultMediaNotificationProvider`, lock screen and system media controls) via a lifecycle-aware `MediaController`.
  - **Foreground-only sources (experimental Audius direct audio, or any queue containing a foreground-only item):** Routed to `ForegroundPlayerHost` (a foreground-scoped `ExoPlayer` detached from `MediaSessionService`) after stopping and clearing `DesirPlaybackService`. `DesirApplication` (`ActivityLifecycleCallbacks`, preserving configuration changes) and a dynamic `ACTION_SCREEN_OFF` receiver stop and release `ForegroundPlayerHost` and wipe volatile stream URLs immediately when leaving foreground or locking the screen. This eliminates notification/lock-screen/external-controller resumption races for foreground-only providers at the cost of a clean host handoff when switching between local-only and foreground-only queues.
  - **External listings (iTunes Indonesia):** Never sent to `ExoPlayer`; emitted as an explicit `pendingExternalHandoffUrl` for `ACTION_VIEW`.
- **MediaSession security (`DesirPlaybackService`):** `MediaSessionAccessPolicy` validates every controller in `onConnect()` (full access only for `com.desir.music`; transport-only commands without `COMMAND_SET_MEDIA_ITEM`/`COMMAND_CHANGE_MEDIA_ITEMS` for trusted notification/system/Bluetooth controllers; rejection for untrusted packages). Defense in depth continues after connection via `onAddMediaItems`/`onSetMediaItems` package and origin validation, `onPlaybackResumption` eligibility filtering, and `BackgroundOnlyForwardingPlayer` wrapping `ExoPlayer` so non-background-eligible or unverified items cannot load or resume.
- **Lazy resolution and network reliability (`PlaybackSourceResolver`, `MediaHttpClient`):** Provider tracks enter Media3 as synthetic `desir-resolve://` URIs and resolve lazily on ExoPlayer's background loader thread via `ResolvingDataSource` (never blocking the main thread or player looper, never persisting transient streaming URLs). `VolatileStreamUrlStore` holds active session URLs only in memory and allows at most one expiry refresh on HTTP 403/410; `DesirLoadErrorHandlingPolicy` enforces bounded retries (`MAX_TRANSIENT_RETRIES = 1`) and immediately fails policy, restricted, unavailable, 404, and local permission errors. `MediaHttpClient` preserves Phase 3 HTTPS validation, the single Range-preserving Audius validator redirect allowlist, `ConnectionPool(0, 1, TimeUnit.SECONDS)`, off-main-thread `evictIdleConnectionsOffMainThread()`, and `Log.LOG_LEVEL_OFF` to avoid leaking signed URLs. No persistent audio cache or offline download is enabled.
- **Local audio access (`LocalAudioResolver`):** Uses Android Storage Access Framework (`ActivityResultContracts.OpenMultipleDocuments`, `audio/*`) with `content://` URIs only—no broad storage permissions and no persisted library database yet (Phase 6). Validates readability, MIME type, and metadata via `MediaMetadataRetriever` on `Dispatchers.IO`, handling unsupported formats, invalid URIs, revoked permissions, and missing tags safely.
- **Audio focus, interruptions, and UI state:** Both hosts configure `AudioAttributes(USAGE_MEDIA, AUDIO_CONTENT_TYPE_MUSIC)` with `handleAudioFocus = true` and `setHandleAudioBecomingNoisy(true)`. `PlaybackCoordinator` exposes `StateFlow<PlaybackState>` collected lifecycle-aware in Compose (`collectAsStateWithLifecycle`) with reference-counted 500 ms position ticking active only while `DesirApp` is resumed and playing (`LifecycleResumeEffect`). Because all production routes (`Home`, `Search`, `Library`, `NowPlaying`, `Queue`, `ArtistDetail`, `AlbumDetail`, `Settings`) live inside a single `MainActivity` `NavHost`, internal screen navigation never pauses the host Activity or interrupts foreground-only Audius playback, whereas genuine app backgrounding or `ACTION_SCREEN_OFF` stops `ForegroundPlayerHost` immediately. Debug `ProviderDiagnosticsActivity` delegates to the same coordinator (`PlaybackProbe` removed).
- **Future scope:** Persistent SQLite library and resume snapshots belong to Phase 6; gapless, crossfade, loudness normalization, and equalizers remain deferred.

## Privacy and reliability

Keep secrets in an app-private store encrypted by a key managed in Android Keystore; separate credentials from SQLite and backup. Use provider-approved OAuth with system browser/PKCE where supported. Do not distribute a privileged secret as an app configuration item. Never log headers, tokens, signed media URLs, local file paths/URIs, raw user queries or provider payloads; use coarse states and user-controlled local diagnostics. Use `INTERNET`, optional network state, review service permissions as above; grant storage via user-selected files. No mandatory analytics. Validate IDs, inputs/lengths, MIME types and bounds; pass images/media only from allowed origins; follow retention rules and support clear-history/reset locally. Track code/content licenses and known advisories in the dependency inventory in the release workflow.

References: [Media3 background playback](https://developer.android.com/media/media3/session/background-playback), [Android audio focus](https://developer.android.com/media/optimize/audio-focus), [SAF](https://developer.android.com/training/data-storage/shared/documents-files), [Keystore](https://developer.android.com/privacy-and-security/keystore), [UniFFI 0.32.1 async Kotlin template](https://github.com/mozilla/uniffi-rs/blob/v0.32.1/uniffi_bindgen/src/bindings/kotlin/templates/Async.kt), [UniFFI Kotlin configuration](https://mozilla.github.io/uniffi-rs/latest/kotlin/configuration.html), [database](DATABASE.md).
