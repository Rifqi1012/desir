# Music provider research

Reviewed 2026-12-20. **Documented** means an official reference, terms, or the project's own description supports the claim. **Unknown** means no sufficient evidence for Desir or its intended use. A documented endpoint is not a successful integration, service-level guarantee, or legal clearance for all recordings. No live catalog or playback test was run in Phase 0.

## Phase 3 findings

- **Audius:** the current [OpenAPI][a-open] uses `https://api.audius.co/v1`. It supports anonymous catalog reads and advertises offset/limit for track search. Artist details are uploader profiles; releases in the POC are the documented `/playlists/new-releases?type=album` feed. The documented `/tracks/{id}/access-info` and `/stream?no_redirect=true` are separate from catalog reads. The [API Terms][a-terms] and [Open Music License][a-oml] govern streaming; only public eligible tracks go to the foreground harness. Authorization remains per track; no opt-out, access gate, alternate license or allowed-key restriction is overridden. The API terms prohibit benchmarking, competitive use and availability/performance monitoring: use ordinary POC journeys only. No Audius requests were made for the benchmark below. Free keyed quota: **10 requests/s and 500,000/month**; anonymous limits and CDN accounting are unspecified. The POC used no credentials.
- **Apple iTunes Search API:** official keyless catalog search and lookup scoped to `country=ID`; the documented quota is approximately **20 calls/minute**, subject to change. The POC only uses textual metadata and an official storefront link. [Apple's terms][apple-search] restrict promotional artwork and previews to promoting the store with required assets/attribution; Desir does not fetch, display, or stream those assets. The response may contain prices for purchases in the official store. No purchase, subscriber playback, MusicKit SDK, or account integration was used. No pagination contract is documented for search.
- **YouTube Data API:** an anonymous `search.list` request returned HTTP **403**. No API key for a YouTube Data API v3-enabled Cloud project was configured. For a POC, use a user-owned project, apply documented restrictions, and verify the project's quota console. The [default quota documentation][y-quota] lists **100 `search.list` calls/day** in its own bucket and **10,000 daily units** for other operations excluding the separate upload bucket. Video metadata and official video playback are separate; the Data API exposes no native audio. A visible IFrame is a candidate, not implemented here: honor the visible player, controls, ads, branding, client identity, minimum `200×200` viewport and per-video restrictions. A normal watch URL opens the official surface independently of Data API access.
- **YouTube Music and community references:** the consumer service advertises background and audio-only features as Premium benefits. No supported public YouTube Music catalog SDK with native audio rights was found. On re-review, Auvalys describes library/playlist features; InnerTune, YouTube.js and ytmusicapi illustrate separating metadata parsing, provider operations and platform UI. Their descriptions establish neither a public integration contract nor streaming rights; no internal endpoints, code, credentials or assets were used.
- **Other candidates:** Jamendo still documents a registered `client_id`, track licenses and audio endpoints; the portal advertises up to **35,000 reads/month** for non-commercial apps, with commercial terms separate. Confirm mobile credential distribution and track rights before integration. Apple MusicKit is the closest documented native Android mainstream playback route, but full playback requires subscriber authorization and an issuer for developer tokens. Spotify App Remote controls Spotify and requires its supported authorization/business terms. [SoundCloud][soundcloud] offers OAuth and documented streaming for permitted tracks; its official registration workflow requires Artist Pro and its coverage/rights for this product are unproven. Local audio via SAF remains the proposed provider-independent fallback with no API quota or account.

### Indonesian storefront sample

20 sequential `entity=song`, `country=ID`, `limit=10` requests to the public Apple Search API, one `artist + title` search per row, at least 3.25 seconds between requests. “Match” means the credited artist(s) and catalog's original single or album version were corroborated by the listed release, date and full-track duration; duplicate releases were counted once. It is metadata attribution, without a waveform or master identifier comparison. Alternate recordings, title-only matches and preview metadata do not count. For the five recent rows, official Indonesian release pages corroborate the release and credits (within 120 days of December 20, 2026).

| Group | Target | Matching iTunes song ID | Release or explanation |
|---|---|---:|---|
| Indonesia | Hindia — Secukupnya | 1461737327 | Secukupnya - Single |
| Indonesia | Hindia — Evaluasi | 1456264904 | Evaluasi - Single |
| Indonesia | .Feast — Peradaban | — | The query returned two results with no exact match. The original is independently listed [on Apple Music Indonesia](https://music.apple.com/id/song/peradaban/1436190253); this is a search miss, not evidence of a catalog absence. |
| Indonesia | .Feast — Nina | 1749943602 | Nina - Single |
| Indonesia | Tulus — Hati-Hati di Jalan | 1612164667 | Manusia |
| Indonesia | Tulus — Monokrom | 1137907946 | Monokrom |
| Indonesia | Nadin Amizah — Bertaut | 1512861068 | Selamat Ulang Tahun |
| Indonesia | Bernadya — Satu Bulan | 1692125490 | Terlintas - EP |
| Indonesia | Juicy Luicy — Lampu Kuning | 1749498368 | Nonfiksi |
| Indonesia | Idgitaf — Sedia Aku Sebelum Hujan | 1837433138 | Sedia Aku Sebelum Hujan - Single |
| International | Coldplay — Yellow | 1122782283 | Parachutes |
| International | Taylor Swift — Cruel Summer | 1468058171 | Lover |
| International | Bruno Mars — Just the Way You Are | 578054244 | Doo-Wops & Hooligans |
| International | The Weeknd — Blinding Lights | 1499378607 | After Hours |
| International | Billie Eilish — BIRDS OF A FEATHER | 1739659142 | HIT ME HARD AND SOFT |
| Recent | Lafa Pratomo, Hindia & Banda Neira — Sampaikan Ke Kawan | 6838301832 | [2026-12-01](https://music.apple.com/id/album/sampaikan-ke-kawan-single/6838301818) |
| Recent | Tate McRae — Housewife | 6822497774 | [2026-10-15](https://music.apple.com/id/album/housewife-single/6822497770) |
| Recent | Juicy Luicy — Baik Hati | 6805917957 | [2026-09-11](https://music.apple.com/id/album/baik-hati-single/6805917952) |
| Recent | Difarina Indra Adella — KANGEN KAMU | 6836200347 | [2026-12-09](https://music.apple.com/id/album/kangen-kamu-single/6836200346) |
| Recent | Bernadya & Pamungkas — Lebih Beruntung Sedikit | 6814722834 | [2026-10-13](https://music.apple.com/id/album/lebih-beruntung-sedikit-single/6814722824) |

| Measurement | Result across the 20 targets |
|---|---:|
| Successful queries with any results | 20/20 (100%) |
| Artist and original-release metadata match | 19/20 (95%): 9/10 Indonesia, 5/5 international, 5/5 recent |
| Matched tracks with album/release name, artwork field, release date, full-track duration, and an official listing link | 19/20 (95%) for each field; no artwork file or preview was fetched in the benchmark |
| Authorized full-length direct streaming through this API | 0/20 (0%) |
| Official external listing available in search | 19/20 (95%); listing is not a playback entitlement |
| Full-length external playback under a purchase or subscription | Not measured; no accounts, purchases, or subscriptions were used |

This is a point-in-time search sample, not a coverage estimate for the overall catalog. Audius, Jamendo, Spotify, MusicKit, and YouTube have no measured track-match percentage here. The mainstream native-audio objective remains open. Consider official discovery and handoff only if approved as a separate feature; for full mainstream in-app music, validate licensed distribution or a subscription-enabled integration. Audius is an engineering experiment and local files remain the general fallback.

### Phase 4 enforcement status

- **Audius (experimental):** `ProviderCapabilities.background_playback = false` and `PlaybackSource::DirectAudio { background_allowed: false }` are exported across UniFFI and intersected with Kotlin `PlaybackPolicy`. Audius streams run only in `ForegroundPlayerHost` (detached from `MediaSessionService`), never publish media notifications or lock screen controls, never cache media persistently, and stop/release immediately when Desir leaves the foreground or the screen turns off.
- **iTunes Indonesia (discovery and official handoff):** Remains external-listing only (`PlaybackOrigin.ExternalListing`). Selecting an iTunes track triggers an explicit `ACTION_VIEW` handoff and never enters `ExoPlayer` or appears as an active native track.
- **Local audio (SAF):** User-selected `content://` audio files are the verified background-capable source for `MediaSessionService`, media notifications, lock screen controls, and queue testing. No permanent primary streaming provider has been selected.

## Recommendation

**Phase 1 review outcome:** Mainstream music and regularly updated releases remain the product objective for Indonesia. No primary or secondary provider and no final playback strategy have been selected. Evaluate authorized YouTube Music options and other mainstream integrations; an official handoff, visible embed, or subscription integration each needs its own evidence and review.

**Audius may be used in a future bounded POC** to test eligible direct audio and session-only retention. That experiment cannot establish a mainstream catalog or a permanent provider choice. Jamendo and a rights-cleared catalog are other options for bounded evaluation. **Fallback: user-selected local files**; keep the library and player functional through a provider outage, and never silently replace a recording with one from another service. Phase 0 identified no option that combines broad mainstream coverage, free authorized native audio with background playback, durable metadata rights, and no required backend.

| Product scope | Trade-off |
|---|---|
| **A. Independent discovery + local library (experimental scope)** | Audius experiment; native audio only where permitted. Local files have durable library behavior; Audius favorites/history/persistent queues require clarification or are session-only. This experiment does not replace the mainstream product goal. |
| **B. Mainstream discovery and handoff** | Optional, clearly labeled links to official apps/sites; if useful after review, separate YouTube video discovery with compliant visible embed. Mainstream and new-release coverage vary; no Desir background/mini-player audio for YouTube. |
| **C. Mainstream in-app playback via licensing/subscription** | Explore Apple MusicKit or a direct licensing agreement. Requires a compatible business model, rights/regions, accounts/subscriptions and usually token issuance/rotation or backend operations. |
| **D. Local-only launch** | Fully playable with user-owned files and no provider risk. No hosted mainstream catalog or new-release coverage. |

## Catalog and capabilities

| Source and status | Catalog and new releases | Search and details | Playlists and recommendations | Full-length, direct audio, and background |
|---|---|---|---|---|
| **Audius official REST** | Artist-uploaded catalog; recently released albums/playlists documented. Mainstream label and Indonesian chart coverage unverified. | Track and user search/detail; album is a playlist with an album flag. Verify album search results and artist-to-release association against real data; uploader is a profile, not necessarily every credited artist. | Playlist search/detail/entries; trending, recommended tracks (e.g. genre) documented; personalization not assumed. | Documented streamable MP3 with Range support for eligible tracks. Free full-track playback is the candidate path. Music-player license covers eligible content streaming subject to restrictions; no explicit Android background guarantee located. Confirm permitted background with terms/provider before enabling and test on-device. |
| **Jamendo official API v3** | Independent Creative Commons catalog; release/date metadata and feeds exist; current mainstream selection not expected; validate freshness. | Tracks, artists, albums, search, artwork, and track-level license metadata. | Editorial and community playlists, charts, radio and similar content documented; no personalized recommendation promise. | API provides stream URLs for eligible tracks. Verify actual full length, format, and background permission. Track download flag alone does not authorize an offline feature. |
| **YouTube Music consumer service** | Mainstream tracks/releases, artist and album pages, playlists, discovery; availability depends on country and rights. | Built-in catalog search and release/artist browsing; no supported public equivalent for Desir identified. | Official app has playlists and personalized discovery; no public integration contract found. | In official app/site. Audio-only mode, background, and downloads are advertised Premium benefits (some podcasts are exceptions). Official handoff only; no Desir playback entitlement. |
| **YouTube Data API v3** | Video/channel/playlist resources, including music videos with mainstream overlap; publication date is for uploads; no album or music-release entity/coverage promise. | Video/channel/playlist search, thumbnails and video metadata; channel is not a normalized artist. Region and embeddability filters help but cannot guarantee playback. | Playlist/resources and playlist items available; no YouTube Music recommendation endpoint. | Data API provides metadata, not media for Media3. Use official visible embed or handoff separately. |
| **YouTube IFrame Player API** | Plays eligible YouTube videos by ID, subject to publisher, account and regional restrictions; no search/catalog. | Player state and playback events; Data API is separate. | Can cue supported video playlists; any recommendations in the player remain provider-owned. | Full eligible **video** where embeddable. Keep visible, with branding/ads and controls unobscured; no extracted audio, hidden player, background playback, or offline. Respect embedded client identification and minimum 200×200 px viewport. |
| **InnerTube / community implementations** | Community projects report YT/YT Music browsing, including search, artists, albums, release/chart and playlist features. Coverage/availability not verified. | Unofficial, mutable internal response contracts. | Reported browsing, playlists and radio/suggestions vary by project. | An internal capability or a repository feature claim is not a supported license or entitlement. Excluded from all Desir integrations, fallback and POC. |
| **Apple Music / MusicKit** | Paid mainstream catalog; storefront rights vary. Catalog includes albums and charts; release availability per market. | Official track/artist/album/playlist search and metadata; validate named features/storefronts if selected. | Catalog playlists/charts; personalized account data requires authorized access and scope validation. | Android SDK handles playback for authorized subscribers. Background and lock-screen behavior on Android must be verified with the selected SDK; no raw stream, free mainstream tier, or offline/extra caching assumed. |
| **Spotify** | Mainstream markets and ongoing releases, with catalog access dependent on app mode, authorization and market. | Official metadata search/detail for tracks/artists/albums; restrictions and available endpoints vary with quota mode. | Playlist functionality is scope/mode-dependent; don't assume recommendation or release endpoints are available. | Premium, supported Spotify playback only (Android App Remote controls Spotify); no raw audio. The policy restricts combining Spotify streams or other content with other services. No embedded Spotify streaming plan; any playlist transfer or handoff needs separate scope/policy review. |
| **Android local files (SAF)** | User supplies files; mainstream/freshness depend entirely on files available. Works independently of region or network. | Search indexed imported items; name/tags/artwork/artist/album only when present, never fabricated. | Desir playlists and recent/favorites; no external catalog recommendations. | Full accessible files through Media3 if formats/codecs are supported, including permitted background and local offline playback; URI permission can be lost. |

## Delivery, rights, and operations

| Source | Access, quotas and costs | Storage, region, and production posture |
|---|---|---|
| Audius | OpenAPI: most read operations work without credentials; verify actual endpoint behavior. [Official SDK guide][a-sdk] lists keyed Free plan **10 req/s, 500,000/month**, and Unlimited by contact. Published client API key can be used if needed; privileged bearer/API secret stays off the device. No provider write/OAuth for MVP. Anonymous limits and CDN accounting unknown. | [API Terms][a-terms] allow only necessary session-based caching; make cached content/consumer data inaccessible when the session ends, including artwork. Provide users with API Terms and Audius Privacy Policy. [OML][a-oml] grants eligible music-player use subject to the applicable license and track settings; honors opt-out, alternative license, territorial/gated and paid access. No persistent Audius references, metadata, history, download, or analytics pending written clarification. No blanket region or service reliability guarantee. Terms also prohibit availability/performance monitoring, benchmarking and harvesting; no automated live probes, benchmarks or load tests without permission. |
| Jamendo | Registered unique app `client_id` for public reads; OAuth2 for user actions. Portal advertises **up to 35,000 requests/month** for non-commercial apps; commercial use (including ads/affiliate monetization under the terms) requires a quote/permission. Do not embed a confidential credential: confirm in writing whether the app client ID may ship in an APK under clause 2; if not, skip the adapter under the no-backend scope. | Per-track CC conditions, creator and Jamendo attribution and direct content backlink. Necessary operational caching only, refresh promptly; no app designed for cache/offline. Terms allow termination and content removal. Use session-only until durable-reference scope is confirmed; no global availability or uptime claim. |
| YouTube Data API / IFrame | API project and restricted API key for public Data API reads; OAuth for private/user data. [Quota calculator][y-quota] lists separate default **100 `search.list` calls/day** (each additional page counts) plus **10,000 daily units for other endpoints** except the separate upload bucket; verify actual project console before design. Higher quotas subject to provider review. IFrame has a separate playback contract, not a Data API key per play; login/content restrictions can still apply. | [Policies][y-policy] prohibit caching/downloading audiovisual content absent prior written approval, impose storage/refresh/deletion rules for API data (often a 30-day maximum or refresh, with category-specific rules), require clear source labeling and preserve YouTube search results. Ads, controls, view and region restrictions stay intact. Significant independent value, minimum functionality and privacy requirements gate any integration. App-to-app handoff is the leaner mainstream option; no substitute YouTube client. |
| YouTube Music / unofficial | Consumer pricing varies by region. No supported public YouTube Music quota/credentials contract for Desir; unofficial behavior and maintenance vary. | Official region list includes Indonesia; this does not license third-party playback or promise particular tracks. Internal changes and account/terms risk make unofficial clients unsuitable. |
| Apple Music | Developer token with Apple signing key, subscriber authorization for full playback, and token issuance/rotation design (no private key in APK/Rust). Storefront subscription prices vary; no verified relevant public quota/price for Desir. | SDK-managed playback; validate contractual caching, rights, region and UX. Consider only if subscriptions and key operations are approved. |
| Spotify | OAuth; [quota modes][s-quota], Premium and production-access criteria, endpoint restrictions and rate-limit rules must be reviewed for any selected feature. No confirmed scalable zero-cost app entitlement; no shared secret in APK. | Policy/availability changes, storefront constraints and preview rules. No caching/audio download integration. Potential official handoff or narrowly authorized personal transfer, separate from streaming. |
| Local files | No API, account, sign-in, quota or hosting. SAF grants access to selected files only; expanded MediaStore indexing is post-MVP. | Device storage and user rights apply. No redistribution. Availability checked on read and resume; show permission/reselection flow. |

## Reference projects

- [Auvalys][auvalys] advertises synced lyrics/chords, import, history/recap, effects, themes and YouTube Music playback for imported songs. These are product claims; no endpoint, code language, library, playback authorization or implementation inferred. Product references include Spotify's discovery/queue and YouTube Music's structured discovery. Desir implements its own UI and assets.
- [InnerTune][innertune], GPL-3.0: repository separates the Android app and `innertube`/lyrics modules. Learn dependency separation and handling catalog/playback failures; the project's disclaimer disclaims authorization. [YouTube.js][ytjs], MIT: JavaScript client for internal APIs, with separate parser and API functions as a useful architecture reference. [ytmusicapi][ytmusicapi], MIT: Python metadata/library integration with distinct browsing and library operations. Use those high-level patterns independently; none is a production provider, dependency, or source of rights.

## Phase 3 POC and production gate

1. Obtain approval of scope and compliance review for each candidate before testing. Record current terms, territory (initial market: Indonesia), access mode, track licenses/attribution, session lifetime, background policy and permitted durable fields. Use the documented official API and eligible tracks only. For Audius, first use normal interactive user flows; ask for permission before any competitive catalog benchmarking, scheduled samples or live provider monitoring. No automated availability testing against Audius.
2. In an approved CLI/device POC, manually perform a small set of ordinary track/artist/album queries (multiple spellings and at least two pages where present), get detail, artwork, playlist and new releases. Inspect real payloads for stable IDs, pagination, album flag, null/missing relationships and creator attribution. Confirm negative states with ordinarily available examples or local fault injection. If coverage measurement is permitted, predefine a separate Indonesia-relevant mainstream/recent/independent sample and label exact recording, variant or absent; never equate a title match with playable coverage.
3. Resolve and play at least three approved, eligible tracks on a physical device via the authorized mechanism. Observe start, seek, end-to-end full duration for at least one, and a change of network during normal use. Check Media3 background/lock-screen only after permission is confirmed. For embed/handoff scope, use official UI visibly and verify non-embeddable/region failures are shown; no alternate stream. Phase 3 uses a thin playback test surface; full service lives in Phase 4.
4. Exercise user-facing cancellation, no connection, timeout, rate-limit handling, a restricted/unavailable item, artwork failure, and retry. Use normal user flows plus local fixture/fault injection to reproduce rare errors; don't intentionally trigger a live quota or restrict rights. Separate real provider evidence from simulated faults. Check the app still plays a local file while offline and that session-only data is purged without backup, disk artwork or stream bytes.
5. Capture a redacted, reproducible report: date/territory, network type, dependency/device/ABI, operations and expected/actual results, allowed test track provenance, human-observed failures and blockers. No API secrets, private payloads, signed stream URLs, or copyrighted media in reports. Production gate: success from actual authorized catalog + actual playback, permission for claimed features, reviewed app terms/privacy, and an explicit choice about durable remote library behavior. A few successful interactions are feasibility evidence only.

## Sources

- Audius [OpenAPI][a-open], [SDK plan/credential guide][a-sdk], [API Terms PDF][a-terms], [Open Music License PDF][a-oml] and [terms update][a-blog].
- Jamendo [portal][j-portal], [API docs][j-docs], [tracks][j-tracks] and [API terms][j-terms].
- YouTube [policies][y-policy], [minimum functionality][y-rmf], [search][y-search], [credentials][y-auth], [quota][y-quota], [IFrame][y-embed], [Music regions][y-region] and [Premium benefits][y-premium].
- [Apple MusicKit][apple], [Spotify policy][s-policy], [Spotify quota modes][s-quota], [Spotify Android SDK][s-android], [Android Storage Access Framework][saf].

[a-open]: https://docs.audius.co/openapi.yaml
[a-sdk]: https://docs.audius.org/sdk
[a-terms]: https://audius.co/documents/ApiTerms.pdf
[a-oml]: https://audius.org/open-music-license.pdf
[a-blog]: https://blog.audius.co/posts/audius-terms-of-service-update
[j-portal]: https://developer.jamendo.com/v3.0
[j-docs]: https://developer.jamendo.com/v3.0/docs
[j-tracks]: https://developer.jamendo.com/v3.0/tracks
[j-terms]: https://devportal.jamendo.com/api_terms_of_use
[y-policy]: https://developers.google.com/youtube/terms/developer-policies
[y-rmf]: https://developers.google.com/youtube/terms/required-minimum-functionality
[y-search]: https://developers.google.com/youtube/v3/docs/search/list
[y-auth]: https://developers.google.com/youtube/registering_an_application
[y-quota]: https://developers.google.com/youtube/v3/determine_quota_cost
[y-embed]: https://developers.google.com/youtube/iframe_api_reference
[y-region]: https://support.google.com/youtubemusic/answer/6313540?hl=en
[y-premium]: https://support.google.com/youtubemusic/answer/6313552?hl=en
[apple]: https://developer.apple.com/musickit/
[s-policy]: https://developer.spotify.com/policy
[s-quota]: https://developer.spotify.com/documentation/web-api/concepts/quota-modes
[s-android]: https://developer.spotify.com/documentation/android
[saf]: https://developer.android.com/training/data-storage/shared/documents-files
[apple-search]: https://performance-partners.apple.com/search-api
[soundcloud]: https://developers.soundcloud.com/docs/api/guide
[auvalys]: https://auvalys.id/
[innertune]: https://github.com/z-huang/InnerTune
[ytjs]: https://github.com/LuanRT/YouTube.js
[ytmusicapi]: https://github.com/sigma67/ytmusicapi
