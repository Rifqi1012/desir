# Design system: Desir Liquid Glass

Desir pairs quiet Obsidian tones with cool glass edges and one artwork-derived ambient color field. Let artwork, track text, and the primary transport action lead. Glass signals a small set of persistent controls; dense browsing rows remain readable and largely flat. Use native Android navigation and accessibility conventions. Copy is short and specific (“Reconnect to search”, “Open in YouTube”, “Playing from this device”), with visible provider attribution when required. No borrowed branding or OS-specific visual replicas.

## Tokens (implemented in Phase 5)

`DesirTokens.kt` and `DesirTheme.kt` implement a three-layer token architecture: `DesirPrimitives` (raw sRGB values), `DesirSemanticColors` (theme-resolved roles verified against WCAG 2.2 luminance contrast), and component/tier specs (`DesirGlassSpec`, `DesirMotionSpec`, `DesirSpacing`, `DesirShapes`).

| Semantic role | Dark primitive | Light primitive |
|---|---|---|
| `background` | Obsidian `#0C0D12` | Mist `#F5F7FD` |
| `surface` (opaque fallback) | ObsidianSurface `#1A1D29` | Porcelain `#FFFFFF` |
| `surfaceElevated` | ObsidianElevated `#232737` | MistElevated `#ECF0FA` |
| `onSurface` | Chalk `#F5F6FA` | Ink `#181C2B` |
| `onSurfaceMuted` | Fog `#B8BED3` | Slate `#465273` |
| `accent` / focus | Iris `#899BFF` | Deep Iris `#3749A5` |
| `onAccent` | Obsidian `#0C0D12` | Porcelain `#FFFFFF` |
| `controlBorder` (≥3:1 UI contrast) | DarkControlBorder `#6C7699` | LightControlBorder `#6D7899` |
| `glassTint` / specular edge | IceSpecular `#C6D9FF` | IceSpecular `#C6D9FF` / LightSpecular `#8E9FD9` |
| `error` / `errorContainer` | Warm Rose `#FFB4AB` / `#3A1819` | Deep Rose `#922C29` / `#FCE8E6` |

Verified WCAG 2.2 contrast ratios: dark `onSurface` **15.54:1** (on `#1A1D29`) / **17.97:1** (on `#0C0D12`), dark `onSurfaceMuted` **9.06:1**, dark `accent` **6.55:1** (on `#1A1D29`), dark `controlBorder` **3.75:1**; light `onSurface` **16.94:1** (on `#FFFFFF`), light `onSurfaceMuted` **7.74:1**, light `accent` **7.90:1**, light `controlBorder` **4.38:1**. `DynamicAccentExtractor` derives per-track `darkAccent`, `lightAccent`, and low-alpha ambient washes from a downsampled bitmap off the main thread once per `activeTrack.id`, clamping HSL saturation/lightness and enforcing ≥4.5:1 contrast against both dark and light surfaces (falling back to Iris/Deep Iris when missing or disallowed).

- **Typography:** Bundled static **Manrope** (SIL OFL 1.1) weights in `res/font/manrope_{regular,medium,semibold,bold}.ttf` (400/500/600/700) with upstream license at `assets/licenses/MANROPE_OFL.txt` and zero network font fetches. Static weights were instantiated from the official upstream master after physical Android 16 testing showed Compose variable-font `variationSettings` falling back to `wght=200`. Scale: `displaySmall` 34/40 sp, `headlineMedium` 26/32, `headlineSmall` 22/28, `titleLarge` 20/26, `titleMedium` 16/22, `titleSmall` 14/20, `bodyLarge` 16/24, `bodyMedium` 14/20, `bodySmall` 12/17, `labelLarge` 14/20, `labelMedium` 12/16 (`DesirTabularTimeStyle` uses `fontFeatureSettings = "tnum"` for jump-free elapsed/duration timestamps).
- **Shape, icons, and spacing:** 4 dp grid (`4, 8, 12, 16, 24, 32, 48 dp`); distinct corner radii encode hierarchy (`thumbnail = 10.dp`, `control = 14.dp`, `card = 22.dp`, `floatingBar = 28.dp`). `DesirIcons.kt` provides a cohesive 24 dp geometric vector icon set plus the Desir pulse fallback mark (`DesirPulse`). Interactive controls enforce `48.dp` minimum touch targets and visible `2.dp` focus borders.
- **Compositing and rationale (R-31):** (1) *Color:* Quiet Obsidian and Mist neutrals let album artwork own chromatic warmth while a single Iris accent marks active playback and focus. (2) *Typography:* Manrope's open geometric apertures stay legible for Indonesian and mixed-script titles at compact mobile sizes, with tabular figures preventing seek-bar jitter. (3) *Layout & glass dose cap:* Translucent glass is limited to floating navigation, `MiniPlayer`, `GlassSearchBar`, and the `NowPlaying` transport pod so dense catalog and queue rows remain flat and scannable. (4) *Spacing & radius:* Graduated 10–28 dp radii distinguish media thumbnails, controls, content cards, and floating chrome instead of uniform pills. (5) *Icons & fallback artwork:* Domain-specific transport/source glyphs and an original vector pulse mark replace generic library icons or assumed photography.

## Navigation and screens (implemented in Phase 5)

| Route (`DesirRoutes`) | Organization |
|---|---|
| `home` | Brand header with Settings button, local SAF audio quick-start/resume card, Featured Discovery hero card (experimental Audius attribution), Recent Album Releases carousel, and Trending Tracks list with loading/empty/error/retry states. |
| `search` | `GlassSearchBar` with clear and IME search actions, 300 ms debounce + generation-guarded request cancellation, explicit provider selector (`Audius · Experimental stream` vs `iTunes ID · Official links`), grouped Profiles/Albums/Tracks results, and `Load more` pagination. External iTunes listings show `Official link` (`OpenExternal`) rather than a native Play icon. |
| `library` | Honest `Session-scoped SAF access` card (`Pick & play files`, `Add files to queue`), session-local track list, dismissible permission/format `ErrorState`, and `EmptyState`. No fake persistent playlists, favorites, or history prior to Phase 6. |
| `artist/{provider}/{id}`, `album/{provider}/{id}` | Pinned back header, permitted artwork, provider attribution (`PolicyTag`), exact provider-scoped ID track lists (never cross-provider title merging), and `Play all` / per-track queue controls. |
| `now_playing` | Adaptive portrait and wide-landscape layout, hero `DesirArtwork`, contrast-scrimmed ambient backdrop, source `PolicyTag`, dismissible playback error banner, jump-free `PlaybackSeekBar` with tabular timestamps and buffered readout, and `PlaybackControls` (Shuffle, Previous, Play/Pause with buffering ring, Next, Repeat-one badge). No unimplemented lyrics/DSP/favorite buttons. |
| `queue` | Pinned header (`Clear queue`), Repeat/Shuffle toggles, foreground-only background-restriction notice when applicable, and `QueueItem` rows with active highlight and accessible `48.dp` Move Up, Move Down, and Remove buttons. |
| `settings` | Pinned header, `System`/`Dark (Obsidian)`/`Light (Mist)` theme selector, `High`/`Standard`/`Reduced` Liquid Glass quality selector, `Reduce transparency` and `Reduce motion` switches (persisted in DataStore), product scope summary, and debug-only Developer Diagnostics (`src/debug`). |
| Lyrics (deferred) | Deferred until licensed provider support exists. |

`DesirApp.kt` hosts a single-Activity `NavHost` with three primary tabs (`Home`, `Search`, `Library`), state-preserving tab switches (`saveState`/`restoreState`), dynamic bottom padding measured from the floating `MiniPlayer` + `GlassNavigationBar` dock, a subtle vertical ground scrim behind the floating dock, status-bar + display-cutout top insets, and `adjustResize` IME handling. `GlassNavigationBar` switches from horizontal icon+label pills to compact stacked labels automatically when `fontScale >= 1.2f` so tab titles do not truncate at large system font sizes.

## Reusable components

| Components | Implemented contract (`com.desir.music.ui.components`) |
|---|---|
| `GlassSurface`, `GlassCard` | `drawWithCache` tonal fill + angled specular border (`1.dp`) resolved from `LocalDesirGlass`; switches to 100% opaque high-contrast fills in `Reduced` tier or `Reduce transparency`. Zero per-card blur layers. |
| `GlassButton`, `GlassIconButton` | ≥48 dp touch targets (`64.dp` prominent transport), `2.dp` focus ring, tactile scale feedback gated by `LocalDesirMotion.reduceMotion`, and distinct active/disabled contrast states. |
| `GlassNavigationBar`, `GlassSearchBar` | `Role.Tab` + `selected` semantics on navigation items; `BasicTextField` search bar with clear action, inline progress spinner, focus border, and `ImeAction.Search`. |
| `DesirArtwork`, `PolicyTag`, `TrackListItem`, `AlbumCard`, `ArtistCard`, `MiniPlayer` | Session-only `ArtworkLoader` rendering with original `DesirPulse` fallback; color-independent `PolicyTag` labels (`Local · Background`, `Audius · Foreground only`, `Official link`, `Restricted`); `MiniPlayer` bound strictly to active `PlaybackState.currentItem` (hidden when idle or on `NowPlaying`/`Queue`). |
| `PlaybackControls`, `PlaybackSeekBar`, `QueueItem` | Local drag state on `PlaybackSeekBar` commits `PlaybackAction.SeekTo` only on release to prevent progress jumps and remote request spam; non-seekable/unknown-duration media disables the slider cleanly. `QueueItem` provides explicit Move Up/Down/Remove icon buttons alongside tap-to-skip. |
| `SectionHeader`, `LoadingSkeleton`, `EmptyState`, `ErrorState` | Calm reserved-height `LoadingSkeleton` (no continuous TalkBack announcements or distracting shimmer), truthful headings, and concrete recovery actions (`Retry`, `Choose audio files`, `Dismiss`). |

## Rendering tiers and accessibility

| Tier | Phase 5 implementation |
|---|---|
| **Standard (default)** | Translucent tonal gradient surfaces (`0.86–0.94` alpha), angled `1.dp` specular border cached in `drawWithCache`, and contrast-safe static artwork ambient color wash. Zero real-time blur. |
| **High** | Deeper glass translucency (`0.78–0.90` alpha) plus, on Android 12+ (`API 31+`), a single static `26.dp` `Modifier.blur` layer on the background artwork of `NowPlayingScreen` behind an `0.82–0.88` contrast-protecting scrim. Automatic `Standard` visual fallback on API 26–30; zero blur on lists or cards. |
| **Reduced** | `1.0` alpha solid surfaces and borders with zero decorative translucency or blur. Automatically enforced whenever `Reduce transparency` is enabled. |

The pinned Compose `Modifier.blur`/`graphicsLayer.renderEffect` blurs content in its own layer; it does not sample siblings behind it or refract arbitrary pixels. True in-window backdrop blur would need a supported backdrop API or explicit capture/recompositing with bounds; cross-window blur is different. A newer Compose API or custom shader may be evaluated only after compatibility and frame costs are measured; none required for MVP. Use `graphicsLayer` transformation selectively to avoid repeated layout, `drawWithCache` for gradient setup, stable list keys and small recomposition scopes. Avoid nested offscreen layers, gratuitous overdraw or repeated per-card extract/blur work.

Use interruptible springs for mini-player expansion and restrained position/alpha feedback (~150–250 ms for common transitions). Reduce Motion respects the OS animation scale and app override, replacing spatial travel, shimmer and decorative moves with immediate/static or short fades. Reduce Transparency chooses opaque surfaces; high contrast wins over decorative effects. Test TalkBack focus order/state descriptions, keyboard/switch/D-pad, 200% font scaling, reduced effects, light/dark with bright/dark/missing artwork, small displays and landscape, accessibility selection cues independent of color, and actual overlays/IME. Gate expensive effects using the [frame and memory measurements](PERFORMANCE.md).

Sources: [Compose blur](https://developer.android.com/develop/ui/compose/graphics/blur/overview), [RenderEffect](https://developer.android.com/reference/android/graphics/RenderEffect), [Compose accessibility defaults](https://developer.android.com/develop/ui/compose/accessibility/api-defaults), [WCAG contrast](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html), [Manrope OFL](https://github.com/google/fonts/blob/main/ofl/manrope/OFL.txt), [Inter OFL](https://github.com/google/fonts/blob/main/ofl/inter/OFL.txt).
