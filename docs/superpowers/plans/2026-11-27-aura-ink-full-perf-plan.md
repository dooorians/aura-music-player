# Aura-Ink Exhaustive Performance Optimization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. One atomic commit per task.

**Goal:** Dramatically improve FPS, frame stability (96 Hz / 10.42 ms budget), cold/warm startup, tap-to-audio & rapid-spam latency, RAM, battery/wakeups, 10k+ track scalability, and APK size across all 13 audit areas of `aura-ink`.

**Architecture:** Five prioritized waves (14 atomic tasks) targeting measured CPU, GPU, CPU-GPU sync, Media3/ExoPlayer, Room/MediaStore, Network, and Build bottlenecks without a single visible pixel or functional regression.

**Tech Stack:** Kotlin, Jetpack Compose (strong skipping, Modifier.Node, GraphicsLayer, AGSL/RenderEffect), Media3/ExoPlayer, Room SQLite, Hilt, Coroutines/StateFlow, R8/Baseline & Startup Profiles.

**Spec:** `docs/superpowers/specs/2026-11-27-aura-ink-full-perf-design.md`

## Global Constraints

- Design MUST remain 100% pixel-identical (same liquid glass, blurs, shadows, animations, curves, durations, layouts, colors, typography). NEVER disable, reduce, or simplify any visual effect.
- Zero functional regressions across local & online playback, queue, library, search, lyrics, notifications, lockscreen, BT controls, DSP/EQ, automix, downloads, offline mode, config changes, and process death.
- Zero destructive DB migrations or data wipes; any Room schema/index addition MUST be a safe non-destructive `Migration(22, 23)`.
- Always set `$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'` in PowerShell before running `./gradlew`.
- Every task follows TDD (`superpowers:test-driven-development`) where unit-testable logic exists, passes `:app:testDebugUnitTest`, gets an atomic commit, and is verified by a fresh task reviewer.

## Review Focus

- Rapid track-spamming (8+ fast taps in Morceaux or 12+ fast Next taps) must never desync queue state, flicker play/pause, drop the final tapped track, or leak coroutines.
- Background playback with `MainActivity` destroyed/closed must still update lockscreen & notification artwork and controls seamlessly.
- Offline / transient Wi-Fi↔cellular drop must hold and auto-resume playback rather than skipping through tracks.
- Config change / Activity recreation must not leak `MainActivity` or crash `GlassMenuWarmup` on a detached window.
- Non-destructive Room migration `22 -> 23` must preserve every existing row in `catalog_tracks`, `track_stats`, `playlist_tracks`, and `ytm_downloads`.

---

### Task 1: Eliminate Full-Tree Recompositions on Track Tap, Scroll & Touch Move (`MainLayout`, `EctoMesh`, `MediaContextHost`, `LibraryScreen`, `Backdrop`)

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/components/EctoMesh.kt`
- Modify: `app/src/main/java/com/ikko/aura/MainLayout.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/backdrop/Backdrop.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/backdrop/backdrops/CombinedBackdrop.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/backdrop/backdrops/LayerBackdropModifier.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/MediaContextHost.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/library/LibraryScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/TabMotion.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/LibraryViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/home/HomeScreen.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/components/BackdropStabilityTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** for `CombinedBackdrop` structural `equals`/`hashCode` and `PressTracker` (non-snapshot touch coordinate holder) in `BackdropStabilityTest.kt`.
- [ ] **Step 2: Run focused test** (`./gradlew :app:testDebugUnitTest --tests "com.ikko.aura.ui.components.BackdropStabilityTest"`) and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `EctoMesh.kt:101`: change `LocalEctoPalette` from `staticCompositionLocalOf` to `compositionLocalOf`; in `HomeScreen.kt:139` avoid reading `LocalEctoPalette.current` at root unless used there (scope to leaf).
  - `MainLayout.kt`: move `@Stable` from `PageBackHandler` onto `class SheetCard`; memoize `LocalSheetDim`, `LocalSearchOpener`, `LocalWispDeckOpener` providers with `remember`; wrap `LayerBackdropModifier`'s `enabledProvider` with `rememberUpdatedState` + `remember { { state.value } }`.
  - `Backdrop.kt` & `CombinedBackdrop.kt`: add `@Stable` to `interface Backdrop`; implement `equals`/`hashCode` on `CombinedBackdrop` using `backdrops.contentEquals`/`contentHashCode`.
  - `LayerBackdropModifier.kt`: in `LayerBackdropNode.update`, only call `invalidateDraw()` if the evaluated `enabledProvider()` boolean changed (or `backdrop`/`onDraw` changed), not merely on lambda identity change.
  - `MediaContextHost.kt`: replace `rootPos` and `pressAt` `MutableState`s with plain non-snapshot `PressTracker` class so 96 Hz touch moves during scrolling perform ZERO snapshot writes; move the 5 `collectAsStateWithLifecycle()` calls inside `target?.let { current -> ... }`.
  - `TabMotion.kt` & `LibraryScreen.kt`: change `EndTabEntryWhenScrolled` to accept `isScrolling: () -> Boolean` observed via `snapshotFlow { isScrolling() }` inside `LaunchedEffect` (zero recomposition on scroll start/end); expose `tracksById` from `LibraryViewModel` (reusing `PlaylistRepository.tracksById`) instead of `associateBy` on Main; hoist `animateItem` specs to file-level `private val` constants; stabilize `onTrackClick` via `rememberUpdatedState(uiState.tracks)` + `remember(playerViewModel)`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(ui): eliminate full-tree recompositions on tap, scroll and touch move`.

---

### Task 2: Stop Off-Screen `HomeRotation` Recompute Storm During Playback & Parallelize Home Network Loops

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/HomeWidgetsViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/home/HomeRotation.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/home/HomePoolsCache.kt`
- Test: `app/src/test/java/com/ikko/aura/data/home/HomeRotationPerfTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** in `HomeRotationPerfTest.kt` verifying `HomeRotation.arrange()` determinism/equivalence and `HomeWidgetsViewModel` helper skip-recompute guard when sections are already settled.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `HomeWidgetsViewModel.kt`:
    - Eliminate synchronous Main-thread `poolsCache.readUiSnapshot()` in field initializer: read async in `init` on `Dispatchers.IO` (using a `MutableStateFlow<ForYouUiState?>(null)` fast-snapshot combined into `homeState` so frame 0/1 still shows cached snapshot without blocking Main thread!).
    - **Critical `simpleperf` fix**: When `sectionsHeld.value != null` and `rotationSeed` / `recoItems` / `externalTags` / `chartAlbums` / `blockedNow` / `refusedAlbums` / `chosenPool` / `allAlbums.size` have NOT changed (i.e. only `recentAlbumIds` / `plays` / `recentTrackIds` changed on track taps!), **reuse the previously computed `arrangedSections` and `rotationOut` instead of re-running `HomeRotation.arrange()`**! Cache last rotation inputs key + result so Morceaux track taps burn **0% CPU** in `HomeRotation`.
    - Optimize `newAlbums` & `quickTracks` without sorting/copying all 10,000+ tracks just to `.take(12)`.
    - Add `.flowOn(Dispatchers.Default)` to `homeState`; use `auxData.update { ... }` atomically everywhere.
    - Parallelize `enrichSectionCovers`, `growStock` related-artists fetch, `fillSpares`, and `CHART_GENRES` using `coroutineScope` + `async` + `awaitAll` with existing `Semaphore` caps, updating `chartAlbums`/`sectionsHeld` in batches instead of per item.
  - `HomeRotation.kt`: pre-normalize `c.artistTags` once in `candidates(c)` into a local `Map<String, Set<String>>` + cached `artistKey` per `SectionAlbum`, avoid `tags.toList()` in `fit()`, use `HashSet` in `spareFor()`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(home): stop off-screen HomeRotation storm during playback and parallelize network loops`.

---

### Task 3: Migrate `pressScale`/`heroRise` to `ModifierNode`, Cache `LibraryFolders` Layers & Scope Screen-Root `nowPlaying`/`LocalPageTheme`

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/components/TactileMotion.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/Hero.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/library/LibraryFolders.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/library/LibraryScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/album/AlbumScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/playlist/PlaylistScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/artist/ArtistScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/settings/LibraryPageScreens.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/settings/RankingScreen.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/components/TactileMotionTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** covering `TactileMotion` press-scale node parameters/equality and `LibraryFolders` dirty-version key logic.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `TactileMotion.kt`: replace `Modifier.composed` in `pressScale` with a lightweight `ModifierNodeElement` (`PointerInputModifierNode` + `LayoutModifierNode` / `DrawModifierNode` using `graphicsLayer` placement block, lazily creating `Animatable` only on press — exact same spring/scale/45ms scroll rejection/260ms `PillBackdropFreeze` behavior!).
  - `Hero.kt`: short-circuit `Modifier.heroRise` when `hero.phase == HeroPhase.Idle` (zero `Animatable`/`graphicsLayer` allocation per row while scrolling!), cache `BlurEffect` in lyrics transition by quantized `blurPx`, avoid per-frame `TextPlacement` allocation in `HeroTextCopy`.
  - `LibraryFolders.kt` & `LibraryScreen.kt`: memoize folder item lists, skip recomposing `LibraryFoldersRoot` while settled under a page (`clip >= 0.999f`), and dirty-gate `inside`/`frost` `GraphicsLayer` recordings in `LibraryFolders.kt` (only re-record when cover bitmap identity or `out.value` changes — fixes `S3b` Close Morceaux 27 ms p50 / 15 ms GPU p90!).
  - `AlbumScreen.kt`, `PlaylistScreen.kt`, `ArtistScreen.kt`, `LibraryPageScreens.kt`, `RankingScreen.kt`: pass `nowPlayingIdProvider: () -> String?` down to rows (`derivedStateOf` per row); keep single stable `val pageThemeState = remember { mutableStateOf(theme) }` updated via `SideEffect`; defer `streamed.downloads` read inside `AlbumScreen` `moreMenu`; load `MixPageArtCache` asynchronously via `produceState(MixPageArtCache.peek(res))` in `PlaylistScreen`; precompute `singlesByKey`/`albumsByKey` maps in `ArtistScreen`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(ui): migrate pressScale/heroRise to lightweight nodes and scope screen state reads`.

---

### Task 4: Optimize `NowPlayingScreen`, `GroundBackdrop`, `PlayerGroundWarmer` RAM (-150+ MB) & Search/WispDeck Transitions

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/nowplaying/NowPlayingScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/WavyProgressBar.kt`
- Modify: `app/src/main/java/com/ikko/aura/MainLayout.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/GlassPlayerPill.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/FloatingPlayerPill.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/screens/nowplaying/GroundBackdropVersionTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** for `GroundBackdrop` version invalidation contract and `GROUND_AHEAD`/`GROUND_KEPT` budget constants.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `NowPlayingScreen.kt`:
    - Override `version` on `GroundBackdrop` (incrementing only when background image or crossfade progress changes) so `wispGlassButton` stops re-recording & re-bluring on every frame!
    - Change `LocalPlayerGlassTint` to `compositionLocalOf`; keep single stable `playerTheme` `MutableState`.
    - Skip `measurable.measure(constraints)` when `!active && warmedUp` (return `layout(0, 0) {}`).
    - Apply `CompositingStrategy.Offscreen` on progress bar wrapper only when `alpha in 0.001f..0.999f`.
    - Cap `GROUND_AHEAD = 3` (`GROUND_KEPT = 9`, saving ~150+ MB RAM), gate `PlayerGroundWarmer` with `Semaphore(1)` + wait for `!sheetCard.animating`, and call `aurora.recycle()` immediately after `canvas.drawBitmap(aurora, ...)` in `bakeGround()`.
  - `MainLayout.kt`:
    - Skip `measurable.measure(constraints)` in `MainLayout.kt:1623-1632` when `!visible && warmedUp`.
    - For Search blur (`lines 1218-1223`), cache the full-blur `GraphicsLayer` snapshot of the underlying page on transition start and cross-fade its alpha (0 per-frame `BlurEffect` kernel rebuilds, identical blurred look!).
    - Reuse clip shape in `UnderSheet` & snapshot receding page for Wisp Deck open/close.
  - `GlassPlayerPill.kt` & `FloatingPlayerPill.kt`: key `FloatingPlayerPill` `AnimatedContent` on `it.id`; only attach `basicMarquee` when `!transition.isRunning`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(nowplaying): version GroundBackdrop, cap groundCache RAM, and snapshot transition blurs`.

---

### Task 5: Cache Native `RenderEffect`/`BlurEffect`/`Brush`es Across `EdgeBlur`, `InlineLyrics`, `LyricText`, `InlineQueue`, `GlassMenu`, `Immersive`, `ForYouCard`, `SkeletonBar` & `AuroraBackground`

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/components/EdgeBlur.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/nowplaying/InlineLyrics.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/LyricText.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/lyrics/LyricLine.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/nowplaying/InlineQueue.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/GlassMenu.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/playlist/PlaylistScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/wispmenu/render/FrostStill.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/wispmenu/render/GlassRenderer.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/Immersive.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/home/ForYouCard.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/SkeletonBar.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/AuroraBackground.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/AlbumArtBackground.kt`
- Test: `app/src/test/java/com/ikko/aura/data/lyrics/LyricLineWordOffsetsTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** for precomputed `LyricLine.revealedChars` word offsets (verifying identical output across ASCII, Unicode, repeated words, and punctuation).
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `EdgeBlur.kt`: cache start/end `ComposeRenderEffect` and fade `Brush`es on `EdgeBlurNode` by quantized `(radius, band, width)`.
  - `LyricLine.kt`, `LyricText.kt`, `InlineLyrics.kt`: precompute `wordOffsets: IntArray`; cache feather `Brush` in `drawWithCache` + reuse local `pos`/`hx`; pass `sungIndexProvider: () -> Int` per row; cache quantized `BlurEffect`; gate lyrics loops on `repeatOnLifecycle(Lifecycle.State.STARTED)` and eliminate polling while `!isPlaying` (drive from `positionMs`).
  - `InlineQueue.kt`: cache `Brush.verticalGradient` in `drawWithCache` for `fadingEdges` and `TopGround`.
  - `GlassMenu.kt`, `PlaylistScreen.kt`, `FrostStill.kt`, `GlassRenderer.kt`: defer `WispMenuRows` `composition.setContent` until `state.isOpen || state.visible`; hoist shared menu state in `PlaylistScreen`; recycle `copy` bitmap & pool scratch `IntArray`s in `FrostStill`; warm `GlassRenderer` once process-wide (`AtomicBoolean`).
  - `Immersive.kt`, `ForYouCard.kt`, `SkeletonBar.kt`, `AuroraBackground.kt`, `AlbumArtBackground.kt`: cache `BlurEffect` in `BlobLayer` & `Brush`es in `ForYouCardView`; share one skeleton pulse animation; cap `AuroraSurfaceView` busy step to display cadence (`16 ms`) and free `frameBitmap`/`frame` in `surfaceDestroyed()`; gate `AlbumArtBackground` decode+blur on `artComposed || forceArtwork` and `remember(bitmap) { BitmapPainter(...) }`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(render): cache RenderEffect/Brush allocations and gate lyrics/menu/aurora background loops`.

---

### Task 6: Optimize Image Pipeline (`AlbumArtCache` Bucketing & Trim, Zero-IO `ArtistImages.peek()`, Async Mix Covers, Bounded Dialog Decode)

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/components/AlbumArt.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/PlaylistCover.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/CommonHeader.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/components/CreatePlaylistDialog.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/home/HomeScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/ArtistImages.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/components/AlbumArtCacheBucketTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** for `AlbumArtCache.bucketSizePx()` (always `>= requested`, standard power/step tiers) and fast hex encoder (`sha1Hex`).
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `AlbumArt.kt`: bucket `targetSizePx` up to `[128, 192, 256, 384, 512, 768, 1024]` (always `>= requested` → pixel-identical); throttle `trimWebCovers` (`AtomicInteger`, every 32 writes / 60s); replace `"%02x".format(it)` with 16-char hex lookup table; recycle intermediate probe bitmaps in `bestFirst` and reuse winning bitmap when `>= targetSizePx`.
  - `PlaylistCover.kt`: add `MixCoverCache.peek(resId)`, use `produceState(MixCoverCache.peek(resId))` in `PlaylistSquareCover` (no Main-thread decode!), register `MixCoverCache` & `MixPageArtCache` with `MemoryTrim`.
  - `CommonHeader.kt`: statically cache processed mascot `ImageBitmap` by res id.
  - `CreatePlaylistDialog.kt`: cap `ImageDecoder` `setTargetSize(512, 512)` without `isMutableRequired = true`.
  - `HomeScreen.kt`: replace per-pixel `bitmap.getPixel(x, y)` in `RadioStationTile` with bulk `getPixels()`.
  - `ArtistImages.kt`: remove unused `ytm`, `verifier`, and `ArtistImagesViewModel`; hydrate `SharedPreferences` + `dir.list()` once on `Dispatchers.IO` so `peek(name)` is strictly in-memory O(1) (zero Main-thread `SharedPreferences`/`File.exists()` during scroll!); cache artist→track/album key map keyed by `repository.tracks.value`; parallelize `getArtistTopTracks` & `getArtistAlbums`; route Deezer calls through `DeezerClient`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(images): bucket AlbumArt sizes, throttle disk trim, and make ArtistImages.peek zero-IO`.

---

### Task 7: Move Notification/Lockscreen Artwork to `PlaybackService` Custom `BitmapLoader` & Harden Rapid-Tap `playQueue`

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/player/PlaybackService.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/PlayerController.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/AuraSessionCallback.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/PlayerViewModel.kt`
- Test: `app/src/test/java/com/ikko/aura/viewmodel/PlayerRapidTapQueueTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** verifying rapid-tap queue fast-path detection (same queue while deferred fill is in progress) and artwork URI metadata propagation.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - Populate `artworkUri` directly on `MediaItem.MediaMetadata` in `PlayerController.toMediaItem()` and `AuraSessionCallback.resumable()`.
  - In `PlaybackService.kt`, configure `MediaSession.Builder.setBitmapLoader(CacheBitmapLoader(AuraBitmapLoader(this, ...)))` using `AlbumArtCache.load(context, uri, NOTIFICATION_ART_MAX_PX, shrink = true)` + `squared()` on a background executor — fixing background lockscreen artwork when `MainActivity` is closed AND eliminating double 1024px decode, JPEG Q95 encode/decode, 350 KB Binder IPC, O(7000) `stripOtherArtwork` loop, redundant `onAddMediaItems` DB query, and redundant `QueueSnapshotWriter` rebuild!
  - Delete obsolete `updateItemArtwork()` and `stripOtherArtwork()` from `PlayerController` and `PlayerViewModel`.
  - In `PlayerViewModel.playQueue()`, track active queue target identity so rapid taps inside the same queue before chunked fill finishes immediately seek/switch without restarting `startQueue` or re-allocating 7,000 `entryKeys`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(player): load notification art in PlaybackService BitmapLoader and harden rapid-tap queue`.

---

### Task 8: Fix `PlaybackService` Static Leaks, `MediaController` Reconnect, Lazy Standby `ExoPlayer`, Custom `LoadControl` & DSP Zero-Alloc Buffer Path

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/player/PlaybackService.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/PlayerController.kt`
- Modify: `app/src/main/java/com/ikko/aura/core/audio/dsp/DspAudioProcessor.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/sleep/SleepFadeProcessor.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/silence/EdgeSilenceTrimProcessor.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/beat/BeatAudioSink.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/beat/BeatDetector.kt`
- Test: `app/src/test/java/com/ikko/aura/core/audio/dsp/DspSleepFadeTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** verifying `DspAudioProcessor` applies `SleepFade.gain` smoothly and reuses output `FloatBuffer` without allocating per call.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `PlaybackService.kt`: clear `AutomixSettings.transitionRunning = { false }` and `BeatGrids.active = null` in `onDestroy()`; lazily instantiate `spare` `ExoPlayer` via `ensureStandby()` only when Automix/crossfade arms; configure `DefaultLoadControl` (`minBuffer=15_000, maxBuffer=50_000, bufferForPlayback=500, bufferForPlaybackAfterRebuffer=1_000, backBuffer=10_000`).
  - `PlayerController.kt`: add `MediaController.Listener.onDisconnected` with clean reconnect; remove redundant `context.startService(...)`; queue early user commands (`playQueue`, `togglePlayPause`, `skipNext`, `skipPrevious`) via `awaitPlayer()` instead of silently dropping them; chunk `restoreQueue()` and `replaceUpcoming()` (>64 items) off Main thread.
  - `DspAudioProcessor.kt` + `PlaybackService.kt`: fold `SleepFade.gain` ramping into `DspAudioProcessor` (removing `SleepFadeProcessor` buffer-copy pass); cache `cachedFloatBuffer` and use reusable `ShortArray` + `ShortBuffer.get()`; reuse `Timeline.Period`/`Window` in `EdgeSilenceTrimProcessor`; pre-allocate arrays in `BeatDetector` and override `configure(AudioSink.AudioSinkConfig)` in `BeatAudioSink`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(service): fix static leaks, add MediaController reconnect, lazy standby player and zero-alloc DSP`.

---

### Task 9: Fix N+1 Download Resolution, `StreamCache` Layering, Next-Track URL Prefetch & `NetworkMonitor` Auto-Resume

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/source/ytm/YtmDownloads.kt`
- Modify: `app/src/main/java/com/ikko/aura/catalog/DownloadDao.kt`
- Modify: `app/src/main/java/com/ikko/aura/playback/TrackResolver.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/AuraSessionCallback.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/PlaybackService.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/jiosaavn/JioSaavnDataSource.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/PlaybackRecovery.kt`
- Test: `app/src/test/java/com/ikko/aura/playback/PlaybackNetworkRecoveryTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** verifying `YtmDownloads` in-memory `DONE` snapshot lookup (0 DB calls on miss) and `PlaybackRecovery` holding/resuming on `UNREACHABLE` when offline instead of burning skips.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `YtmDownloads.kt` + `DownloadDao.kt`: maintain `@Volatile` in-memory map of `DONE` downloads (`key -> (filePath, mime)`) fed by `dao.observeAll()` so `fileFor(key)` does 0 Room queries & 0 `File.exists()` for non-downloaded streams; add targeted `titleOf` query (`SELECT title FROM catalog_tracks WHERE key = :key`); chunk `IN` queries at 500 items; eliminate redundant `remember`+`keep` double-write in `enqueue`.
  - `AuraSessionCallback.kt`: execute `onAddMediaItems` on `Dispatchers.IO`; skip `dynamicFallback` (live YTM search) during `onAddMediaItems` (reserve it for `PlaybackRecovery`).
  - `PlaybackService.kt` & `JioSaavnDataSource.kt`: move `JioSaavnDataSource` & `remote://` resolution **inside** `streamCache.factory { ... }` with stable logical cache keys (`jiosaavn://<id>`, `remote://<source>/<id>`); add low-priority next-track stream URL prefetch for `ytm://` & `jiosaavn://` when current track is playing.
  - `PlaybackRecovery.kt`: inject `NetworkMonitor`; on `PlaybackFailure.UNREACHABLE` when offline (or transient network error with no alternative), hold current item/position and auto-resume (`prepare(); seekTo(); play()`) once `networkMonitor.state` returns online.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(playback): eliminate N+1 download resolution, layer StreamCache, prefetch next URL and recover drops`.

---

### Task 10: Eliminate Cold-Start `SharingStarted.Eagerly`, `MainActivity` Leak & All Paused/Background Timer Wakeups

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/PlayerViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/MainActivity.kt`
- Modify: `app/src/main/java/com/ikko/aura/AuraApplication.kt`
- Modify: `app/src/main/java/com/ikko/aura/startup/FirstFrame.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/PositionTickPolicy.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/SleepTimer.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/SettingsViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/CrossfadeController.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/silence/TrailingSilenceSkipper.kt`
- Modify: `app/src/main/java/com/ikko/aura/player/QueueSnapshotWriter.kt`
- Test: `app/src/test/java/com/ikko/aura/viewmodel/PositionTickPolicyWakeTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** verifying `PositionTickPolicy` returns `null`/infinite wait when paused or unwatched, and `SleepTimer.nextTickMs()` sleeps across long remaining time instead of 1s polling.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `PlayerViewModel.kt`: switch the 5 `SharingStarted.Eagerly` flows to `SharingStarted.WhileSubscribed(5_000)` with `flowOn(Dispatchers.IO)` so `dagger.Lazy` stays lazy on Frame 1; batch `onTracksDeleted` & `removeUpcomingRecommendations` (eliminating O(N²) copies & N Binder IPCs); run shuffle list prep on `Dispatchers.Default`.
  - `MainActivity.kt`, `AuraApplication.kt`, `FirstFrame.kt`: replace unmanaged `preloadScope` with `lifecycleScope` (checking `!isDestroyed && !isFinishing` before `GlassMenuWarmup.start`), add `FirstFrame.awaitDrawnOnly()` for `AuraApplication` warm-up (zero radio wakeup on headless BT/car start), defer `jioSaavn.warmUp()` until Search/JioSaavn is used.
  - `PositionTickPolicy.kt`, `SleepTimer.kt`, `SettingsViewModel.kt`, `CrossfadeController.kt`, `TrailingSilenceSkipper.kt`, `QueueSnapshotWriter.kt`: stop all periodic timers when paused/idle/backgrounded (wait on event channels); cache `TransitionPlan` & reuse `Timeline.Window` in `CrossfadeController`; clear `main.removeCallbacksAndMessages(null)` in `TrailingSilenceSkipper.release()`; ignore `TIMELINE_CHANGE_REASON_SOURCE_UPDATE` rebuilds & skip O(N) list diff on position ticks in `QueueSnapshotWriter`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(battery): eliminate cold-start eager flows, Activity leak and all idle/paused wakeups`.

---

### Task 11: Non-Destructive Room Indexes (22→23), Single-Query MediaStore Genres & Targeted DB Lookups

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/data/db/AuraDatabase.kt` (or wherever DB version/migrations live)
- Modify: `app/src/main/java/com/ikko/aura/di/DatabaseModule.kt`
- Modify: `app/src/main/java/com/ikko/aura/catalog/CatalogDao.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/LocalGenres.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/AcousticBridge.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/TrackMetaDb.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/SmartDao.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/ArtistViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/AlbumViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/playlist/PlaylistDao.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/playlist/PlaylistRepository.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/PlaylistsViewModel.kt`
- Test: `app/src/test/java/com/ikko/aura/data/db/Migration22To23Test.kt`

**Changes:**
- [ ] **Step 1: Write failing unit test** validating `MIGRATION_22_23` SQL statements (purely additive `CREATE INDEX IF NOT EXISTS`, zero `DROP`/`ALTER` destructive ops) and `PlaylistRepository` batched `addTracks`.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - Add non-destructive `MIGRATION_22_23` (`CREATE INDEX IF NOT EXISTS index_catalog_tracks_albumRef ON catalog_tracks(albumRef)` and `CREATE INDEX IF NOT EXISTS index_track_stats_artistKey ON track_stats(artistKey)`) + matching `@Entity(indices = [...])` annotations; add `PRAGMA temp_store = MEMORY; PRAGMA cache_size = -4000;` in `DatabaseModule` `onOpen`.
  - `LocalGenres.kt`: query `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI` with `projection = arrayOf(_ID, GENRE)` (1 query instead of 50–100+ N+1 `Genres.Members` IPCs).
  - `AcousticBridge.kt` + `TrackMetaDb.kt` + `SmartDao.kt` + `ArtistViewModel.kt`: add targeted `WHERE trackId IN (:ids)` / `tag(trackId)` / `statsForArtist(artistKey)` queries instead of full-table `allTags()` / `allStats()` scans.
  - `PlaylistDao.kt`, `PlaylistRepository.kt`, `PlaylistsViewModel.kt`: reuse `tracksById` + `.flowOn(Dispatchers.Default)` in `playlistDetail()`, add `@Transaction` `deletePlaylistWithTracks` (stops orphan `playlist_tracks` leak), add batched `addTracks(playlistId, trackIds)`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(db): add non-destructive indexes, single-query MediaStore genres and targeted SQL lookups`.

---

### Task 12: 10,000+ Track Scale (`LibraryViewModel` Schwartzian Sort, Decoupled Enrichment, Hot `YtmLibrary` Flows & Fast `LocalSearch`)

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/LibraryViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/LocalMusicRepository.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/LibraryNormalizer.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/ytm/YtmLibrary.kt`
- Modify: `app/src/main/java/com/ikko/aura/catalog/LocalSearch.kt`
- Test: `app/src/test/java/com/ikko/aura/viewmodel/LibrarySortPerfTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** verifying Schwartzian sorting equivalence (accented/case/numeric titles/artists/albums) and `LocalSearch.fromHits()` single-pass correctness.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `LibraryViewModel.kt`: replace comparator-embedded `sortKey(...)` with Schwartzian transform (precompute folded keys once per item → ~25× faster on 10k tracks!); compute `albumDates` & `recentlyAdded` once keyed on `(tracks, albums, downloadedDates)`, decouple `isScanning` from sorting.
  - `LocalMusicRepository.kt` & `LibraryNormalizer.kt`: decouple `albums`/`artists`/`tracksByAlbumId`/`tracksByArtistId` from 500 ms `enrichAudioProperties` updates; raise `ENRICHMENT_EMIT_INTERVAL_MS` to 2500 ms; cache `albumKey` per track in `LibraryNormalizer.group()`; pre-size `queryMediaStore()` collections with `cursor.count`; skip full catalog reconcile when MediaStore `(version, generation)` is unchanged.
  - `YtmLibrary.kt`: share `observeKept()` and `observeKnown()` via `shareIn(scope, WhileSubscribed(5_000), replay = 1)`; add `.flowOn(Dispatchers.Default)` on `observeDownloadedAlbums()`/`observeDownloadedAlbumDates()`; batch `keep`/`remember`/`unkeep` in `@Transaction`.
  - `LocalSearch.kt`: pre-fold query terms once; single-pass `fromHits()` using `tracksById` O(|hits|) lookup.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(scale): Schwartzian sort keys, decoupled enrichment, hot YtmLibrary flows and fast LocalSearch`.

---

### Task 13: Network Layer, `DiskCache` Thread Safety/Trim, Abortable Sockets, Parallelized Clients, Bounded Caches & Zero Main-Thread Prefs

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/net/DiskCache.kt`
- Modify: `app/src/main/java/com/ikko/aura/net/NetGuard.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/lyrics/LyricsPlusSource.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/ytm/YtmClient.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/ytm/AlbumRefResolver.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/jiosaavn/JioSaavnClient.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/jiosaavn/JioSaavnAlbumLinker.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/remote/SubsonicClient.kt`
- Modify: `app/src/main/java/com/ikko/aura/source/remote/RemoteSources.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/deezer/DeezerClient.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/musicbrainz/MusicBrainzClient.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/authority/ArtistAuthority.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/authority/ArtistIdentities.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/LastFmEnricher.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/RecoStoreImpl.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/SmartRecommendationEngine.kt`
- Modify: `app/src/main/java/com/ikko/aura/lastfm/LastFm.kt`
- Modify: `app/src/main/java/com/ikko/aura/listenbrainz/ListenBrainz.kt`
- Modify: `app/src/main/java/com/ikko/aura/listenbrainz/ListenBrainzInsight.kt`
- Modify: `app/src/main/java/com/ikko/aura/taste/TasteCatalog.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/SearchViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/YtmBrowseViewModels.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/RemoteBrowseViewModels.kt`
- Test: `app/src/test/java/com/ikko/aura/net/DiskCacheConcurrencyTest.kt`

**Changes:**
- [ ] **Step 1: Write failing unit tests** for `DiskCache` concurrent `put`/`get` safety & throttled trim behavior.
- [ ] **Step 2: Run focused test** and verify RED.
- [ ] **Step 3: Implement optimizations:**
  - `DiskCache.kt`: thread-safe writes/trim, throttled `trim()` by tracked write count/bytes, throttled `setLastModified()` (1h), fast hex lookup table.
  - `LyricsPlusSource.kt`: try `lastGood` mirror first (~1.5s timeout) before fanning out to remaining mirrors.
  - `NetGuard.kt`, `YtmClient.kt`, `JioSaavnClient.kt`, `SubsonicClient.kt`, `DeezerClient.kt`, `MusicBrainzClient.kt`: `abortableBlocking` on HTTP sockets, `finally { connection.disconnect() }` in `YtmClient.Http.execute`, replace `runCatching` with `runCatchingCancellable`, cancel stale `loadJob` in browse ViewModels, remove redundant `extractor.fetchPage()` in `YtmClient.searchMore()`, share `infoMemo` in `YtmClient.stream()`, release `MusicBrainzClient.rateMutex` before I/O, parallelize `ArtistAuthority`/`ListenBrainzInsight`/`JioSaavnAlbumLinker` (with miss memo), memoize `AlbumRefResolver.find()` queries, consolidate Deezer `/artist/{id}/albums`, avoid double `search()` in `SubsonicClient.artistAlbums()`, bound unbounded `ConcurrentHashMap` caches with `BoundedLruMap` + `MemoryTrim`.
  - Move `SharedPreferences` + JSON hydration off Main thread in `LastFm`, `ListenBrainz`, `ArtistIdentityPrefs`, `TasteCatalog`; lazy-inject online clients & `WhileSubscribed` in `SearchViewModel`; avoid `runBlocking` in `RemoteSources` on Main; batch `LastFmEnricher.bootstrap()` in `withTransaction {}` + cache `libraryArtistKeys`; parse `metaGenres` once per artist in `RecoStoreImpl` + single style lookup in `SmartRecommendationEngine.pickLocal()`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`**, verify PASS, commit `perf(network): harden DiskCache, abortable sockets, deduplicate/parallelize APIs and bound caches`.

---

### Task 14: Dead Code Removal (-2.07 MB APK), Lazy `libaura_llm.so`, Release Log Stripping, Startup Profile & Debug `StrictMode`

**Files:**
- Delete: `app/src/main/res/raw/mix_art_*.mp4` (5 unreachable videos, 2.04 MB)
- Delete: `app/src/main/res/drawable-nodpi/mix_poster_*.jpg` (5 unreachable posters)
- Delete: `app/src/main/java/com/ikko/aura/ui/components/MixArtwork.kt` (unreachable video player code)
- Delete: `app/src/main/java/com/ikko/aura/source/addon/*` (5 dead files)
- Modify: `app/src/main/java/com/ikko/aura/ui/components/PlaylistCover.kt`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/playlist/PlaylistScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/ai/deck/WispDeck.kt`
- Modify: `app/src/main/java/com/ikko/aura/data/LocalMusicRepository.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/LibraryViewModel.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/HomeWidgetsViewModel.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/proguard-rules.pro`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/baseline-prof.txt`
- Create: `app/src/main/startup-prof.txt`
- Modify: `app/src/main/java/com/ikko/aura/AuraApplication.kt`
- Modify: `app/src/main/cpp/CMakeLists.txt`

**Changes:**
- [ ] **Step 1: Verify zero live references** to `mixArtworkForPlaylist`, `MixArtworkView`, `res/raw/mix_art_*`, and `source/addon/` via `git grep`.
- [ ] **Step 2: Apply cleanup & build optimizations:**
  - Remove dead `MixArtwork.kt`, 5 `mix_art_*.mp4`, 5 `mix_poster_*.jpg`, dead branches in `PlaylistCover.kt` & `PlaylistScreen.kt`, dead `source/addon/` package, unused `foldForMatching`/`DIACRITICS`/`SETTLE_MS`, duplicate `<profileable>` in `AndroidManifest.xml:302`, redundant `vectorDrawables.useSupportLibrary`, unused `compose.ui.tooling`.
  - `WispDeck.kt`: check `LlamaBridge.available` lazily only when `wispDeckEnabled` is true or Wisp Deck settings opens (keeps 4.5 MB `libaura_llm.so` unmapped unless used!).
  - `app/proguard-rules.pro`: strip `android.util.Log.{v,d,i}` in release with `-assumenosideeffects`.
  - `app/src/main/baseline-prof.txt` + `app/src/main/startup-prof.txt` + `app/build.gradle.kts`: focus baseline rules on hot UI/player/repository packages, add focused `startup-prof.txt`, enable `android.experimental.r8.dex-startup-optimization = true`.
  - `AuraApplication.kt`: enable `StrictMode` (`detectDiskReads`/`detectDiskWrites`/`penaltyLog` + `VmPolicy`) in `if (BuildConfig.DEBUG)`.
  - `CMakeLists.txt`: add `-Wl,-z,max-page-size=16384` and `-Wl,--gc-sections` to `aura_analysis`.
- [ ] **Step 3: Run `:app:testDebugUnitTest` and `:app:assembleRelease`**, verify PASS and APK size reduction, commit `perf(build): remove dead 2MB media/addon code, lazy-load llama, strip release logs and optimize profiles`.
