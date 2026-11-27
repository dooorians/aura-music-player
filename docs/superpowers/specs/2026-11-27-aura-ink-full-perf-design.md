# Aura-Ink Exhaustive Performance Optimization — Design Spec

**Date:** 2026-11-27  
**Branch:** `feat/tactile-motion-audit`  
**Target Device:** iKKO Mind One Pro (`IKMB0522000761`, MediaTek `mt8781` Helio G99, Mali-G57, Android 15, `1080×1240` @ **96 Hz = 10.42 ms frame budget**)  
**Package:** `com.ikko.aura.debug` (release R8 build with `speed-profile` compiled)

## 1. Intent & Why

Eliminate jank, stutter, cold/warm start latency, tap-to-playback latency, memory/GC spikes, unnecessary CPU/network wakeups, and dead code across the entire `aura-ink` music player — including heavy usage (rapid track spam, rapid skips, rapid screen open/close, 10,000+ tracks, low-power mode) — while keeping the visual experience **100% pixel-for-pixel identical**.

## 2. Non-Negotiable Global Constraints

1. **Pixel-identical visual design**: zero visible change to layout, colors, typography, icons, liquid glass, blurs, shadows, animations, curves, durations, or transitions.
2. **Zero visual compromises**: never disable, reduce, simplify, or degrade any visual effect or animation.
3. **Evidence-based CPU vs GPU attribution**: every optimization targets a measured bottleneck (`gfxinfo`, `simpleperf`, `meminfo`, `dumpsys power`, APK profile) with before/after numbers.
4. **Zero functional regressions**: local & online playback, queue, library, search, lyrics, notifications, lockscreen, Bluetooth controls, EQ/DSP, automix, downloads, offline mode, config changes, and process death all continue to work seamlessly.
5. **Zero destructive DB migrations / zero data loss**: Room migrations are strictly additive (`CREATE INDEX IF NOT EXISTS`, etc.); device installs use `adb install -r` only.

## 3. Measured Baseline (Pre-Optimization, `IKMB0522000761` @ 96 Hz)

### Startup, RAM & APK
- **Cold start (`am start -W`, 3 runs):** `462 ms`, `466 ms`, `419 ms` (median **462 ms**)
- **Warm start (`am start -W`, 2 runs):** `141 ms`, `75 ms`
- **Release APK size:** **67.71 MB** (`lib/arm64-v8a` 42.55 MB, `assets` 13.61 MB, `classes.dex` 8.12 MB, `res` 6.42 MB incl. 2.04 MB unreachable `.mp4` videos)
- **RAM on Home launch:** **419.6 MB PSS** / 573.9 MB RSS (Java Heap 112.4 MB, Native Heap 181.8 MB, Graphics 78.6 MB)
- **RAM after stress session:** **497.5 MB PSS** / 655.7 MB RSS (Java Heap 136.2 MB, Native Heap 242.2 MB, Graphics 63.9 MB)

### Per-Scenario Frame Timing & CPU vs GPU Bottleneck Breakdown
| Scenario | Janky (Modern) | Janky (>10.4 ms) | p50 | p90 | p95 | p99 | Slow UI / Bitmap / Draw | GPU p50/p90/p99 | Root Bottleneck |
|---|---:|---:|---:|---:|---:|---:|---|---|---|
| **S1: Home scroll** | 3.83% | 59.81% | 18 ms | 28 ms | 34 ms | 44 ms | 2 / 3 / 8 | 8 / 13 / 17 ms | CPU (RenderThread) + GPU |
| **S2: Tab swipe Home↔Lib** | 0.70% | 17.42% | 15 ms | 19 ms | 20 ms | 57 ms | 1 / 1 / 2 | 8 / 11 / 13 ms | Occasional CPU spike |
| **S3: Open Morceaux** | 3.90% | 74.03% | 16 ms | 22 ms | 30 ms | 53 ms | 1 / 1 / 3 | 6 / 9 / 11 ms | CPU UI + RenderThread |
| **S3b: Close Morceaux** | **8.62%** | **75.86%** | **27 ms** | **34 ms** | **42 ms** | **61 ms** | **4 / 0 / 5** | 8 / **15** / 17 ms | **CPU + GPU** (`EctoMesh` re-mount + 6 uncached `LibraryFolders`) |
| **S4: Morceaux 8 rapid taps + 3 fast scrolls** | **11.49%** | 62.16% | 16 ms | **46 ms** | **61 ms** | **105 ms** | **11 / 3 / 17** | 6 / 9 / 16 ms | **PURE CPU/RT/GC** (`simpleperf`: RT 43.2%, UI 16.1%, `HomeRotation` 11.2%, GC 8.5%) |
| **S13: Low-power Morceaux 8 taps + 3 scrolls** | 6.74% | **86.52%** | 20 ms | 44 ms | 48 ms | 93 ms | 2 / 1 / 4 | 6 / 9 / 12 ms | **PURE CPU** (GPU p95 = 9 ms < 10.4 ms!) |
| **S5a: Open NowPlaying** | 1.75% | 21.05% | 18 ms | 20 ms | 20 ms | 22 ms | 1 / 0 / 1 | 9 / **13** / 16 ms | **GPU** (`GroundBackdrop` missing `version`, double offscreen) |
| **S5b: Close NowPlaying** | 1.49% | 68.66% | 17 ms | 32 ms | 32 ms | 36 ms | 0 / 0 / 1 | 8 / **13** / 21 ms | **GPU + RT** |
| **S6: Open Albums + scroll** | 3.15% | 52.76% | 18 ms | 26 ms | 28 ms | **93 ms** | **4 / 2 / 4** | 8 / 10 / 14 ms | **CPU UI + Bitmap upload** |
| **S7: Search open + type** | 3.48% | 47.83% | 12 ms | 23 ms | 28 ms | **61 ms** | **3 / 1 / 4** | 4 / 8 / 10 ms | **PURE CPU** (Search blur rebuild + Search sync) |
| **S8: Open Settings + scroll** | 1.50% | 23.31% | 15 ms | 20 ms | 23 ms | 38 ms | 2 / 0 / 2 | 8 / 12 / 15 ms | Mild CPU + GPU |
| **S9: 12 rapid Next-track spam** | **6.96%** | 35.65% | 10 ms | 20 ms | 31 ms | 38 ms | 4 / 0 / 7 | 4 / 5 / 7 ms | **PURE CPU/RT** (`staticCompositionLocalOf`, artwork pipeline) |
| **S10a: Open Home section grid** | **26.32%** | 75.44% | 22 ms | **57 ms** | **73 ms** | **93 ms** | **6 / 5 / 15** | 8 / 12 / 19 ms | **CPU + Bitmap upload** |
| **S10b: Scroll + close section grid** | **40.58%** | **86.96%** | **36 ms** | **65 ms** | **97 ms** | **200 ms** | **20 / 9 / 28** | 6 / 11 / 15 ms | **SEVERE CPU UI + Bitmap** |
| **S11: GlassMenu open + close** | 4.35% | 55.43% | 15 ms | 22 ms | 27 ms | **57 ms** | 2 / 2 / 4 | 6 / 10 / 12 ms | **CPU** (`PixelCopy` + 9-pass CPU blur + sub-composition) |

## 4. Architecture & Approach

Rather than touching visual aesthetics, we attack all five architectural bottleneck layers in prioritized waves, one atomic fix per commit:
1. **Wave 1 (Compose & Off-Screen Work — Tasks 1–3):** Eliminate full-tree `staticCompositionLocalOf` invalidations, 96 Hz `MediaContextHost` snapshot writes, scroll-start `isScrollInProgress` recompositions, off-screen `HomeRotation` recompute storms during playback, `Modifier.composed` overhead in `pressScale`/`heroRise`, and screen-root `nowPlaying` collection across Album/Artist/Playlist/Library.
2. **Wave 2 (GPU Layers, Shaders, Animations & Image Pipeline — Tasks 4–6):** Add `GroundBackdrop.version`, skip hidden `NowPlayingScreen` layout, snapshot Search/WispDeck blur instead of per-frame kernel rebuilds, cap `groundCache` RAM (19 → 7–9 bitmaps) and serialize warming, cache native `RenderEffect`/`BlurEffect`/`Brush`es across `EdgeBlur`/`InlineLyrics`/`LyricText`/`InlineQueue`/`Immersive`/`ForYouCard`/`LibraryFolders`/`GlassMenu`, bucket `AlbumArt` cache sizes, throttle disk cache trim, and make `ArtistImages.peek()` strictly zero-I/O in-memory.
3. **Wave 3 (Audio Service, Media3, Latency, Battery & Leaks — Tasks 7–10):** Move notification/lockscreen artwork to a custom `PlaybackService` `BitmapLoader` (deleting O(N) `stripOtherArtwork` + 350 KB JPEG Binder IPC), fix `PlaybackService` static leaks & `MediaController` reconnect, lazily construct standby `ExoPlayer`, add custom `LoadControl` (500 ms start / 10 s back-buffer), move `JioSaavnDataSource`/remote inside `StreamCache`, add next-track URL prefetch, fix N+1 `YtmDownloads` SQL+stat storm, add `NetworkMonitor` auto-resume on transient drops, fold `SleepFade` into `DspAudioProcessor` without per-buffer `asFloatBuffer()` allocations, fix `PlayerViewModel` `SharingStarted.Eagerly` cold-start hit, and stop all paused/background timer & lyrics wakeups.
4. **Wave 4 (Database, 10k+ Track Scale & Network — Tasks 11–13):** Non-destructive Room migration `22→23` adding missing indexes (`catalog_tracks(albumRef)`, `track_stats(artistKey)`), SQLite WAL/memory pragmas, single-query `MediaStore.Audio.Media.GENRE`, targeted Room queries for `AcousticBridge`/`ArtistViewModel`, Schwartzian sort transforms in `LibraryViewModel`, decoupling `enrichAudioProperties` from Album/Artist re-grouping, hot shared `YtmLibrary` flows, single-pass `LocalSearch`, thread-safe throttled `DiskCache`, `abortableBlocking` HTTP sockets, `LyricsPlusSource` single-mirror fast path, parallelized network loops, bounded caches with `MemoryTrim`, and zero Main-thread `SharedPreferences`/JSON constructor reads.
5. **Wave 5 (Dead Code, Native Libs, Build, R8, Profiles & StrictMode — Task 14):** Delete unreachable 2.04 MB mix `.mp4` videos + `source/addon/` dead package, defer `libaura_llm.so` load until Wisp Deck is enabled, strip release `Log.{v,d,i}` via ProGuard, add focused `startup-prof.txt` + R8 DEX startup optimization, add debug `StrictMode`, and fix `aura_analysis` 16 KB ELF alignment.
