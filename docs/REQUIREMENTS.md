# Product requirements

**Desir** (`com.desir.music`, tagline **Feel every sound.**) is a native Android music app with an original Liquid Glass visual system. The product goal is access to mainstream music and regularly updated releases through authorized means, initially in Indonesia. Android is the initial platform; shared Rust business logic leaves iOS/desktop possible. Initial distribution is internal APK testing. No mandatory Desir account or backend; [provider and playback selection](PROVIDER_RESEARCH.md) is open until proof-of-concept results and provider requirements are reviewed.

## MVP scope and release acceptance

| Area | Observable acceptance |
|---|---|
| Home and Discovery | Opens with responsive shell, source-labeled sections when supported (e.g., trending/new releases), recent eligible local music, load/empty/retry/offline states. No fabricated metadata or charts. |
| Search and details | User can search tracks, artists and albums from the selected source where supported, page without duplicate IDs, open supported details, see artwork and attribution, and understand restrictions, partial results, empty and offline states. Latest query wins under cancellation/rotation. |
| Now Playing, mini player and queue | One consistent player state exposes play/pause, skip, seek, repeat, shuffle and queue changes where supported. Loading/buffering/error states are actionable. No controls for unsupported playback modes. |
| System playback | Eligible local/direct music plays through Media3; for authorized background sources, notification and lock-screen transport work when screen is off, headset/Bluetooth and focus behavior is correct, transient network failure recovers within retry limits, and an eligible local queue/position restores without auto-playing. |
| Local library | Favorite tracks, create/edit/reorder playlists, view/delete history, and select a few local audio files via SAF. Durable for local/rights-cleared records; Audius entries stay session-only unless explicitly approved. Lost file permissions show a reselection flow. |
| Experience and settings | Light/dark/system themes, policy-allowed dynamic artwork colors, selectable glass/motion preferences, provider status and privacy/clear history. Main journeys available with TalkBack, enlarged text, reduced transparency/motion, and landscape. |
| Integration | For a streaming MVP, one provider must pass real catalog/artwork/details and permitted playback evidence. An optional second provider is scope-gated; local fallback works during outages. If provider approval fails, switch scope only with user approval. |

## Non-functional and operating constraints

- Run on API 26+ with approved ABIs. Native libraries and packaging must satisfy [16 KB checks](TECH_STACK.md#16-kb-alignment). Reassess Google Play target SDK and terms for actual submission.
- CLI-only setup on macOS with pinned dependencies and reproducible build/test/signing. Prefer physical USB/wireless ADB test devices. SDK/NDK paths discovered dynamically; no committed machine config or secrets.
- Smooth 60 Hz UI under common interactions on representative hardware is a measured target. Startup, memory, battery, data usage and audio buffering have [measurement budgets](PERFORMANCE.md). Rendering can reduce effect quality independently of feature availability.
- Be local-first for user-owned data and resilient to connection failure; stay within provider licenses, cache retention, auth, rate limits and playback modes. No forced login or hosted infrastructure for baseline operation. Distribution fees, provider plans and licensing are separate from hosting costs.
- Collect minimum permissions, no mandatory analytics or undisclosed telemetry, typed and redacted diagnostic paths, safe retries/timeouts, migrations and recovery. Accessibility, security and provider terms are release criteria.
- Keep core modular and testable. New provider is an adapter plus capability/policy registration, independent from the renderer and player; no equivalence based on titles alone.

## Deferred

Synchronized lyrics and lyrics-provider abstraction, playlist import via supported integrations, personalization, listening stats/streaks/recap, sleep timer, advanced equalizer or normalization, gapless validation/crossfade, advanced mini-player motion, widgets, Android Auto, deeper MediaStore integration, backup/restore, optional cross-device sync, recognition and downloads where independently permitted. No UI overlays/reuse of reference UI/branding/assets. Any added service, runtime credential or monetization model requires a revised scope and rights review.
