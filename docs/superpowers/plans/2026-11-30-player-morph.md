# Le mini lecteur qui devient le lecteur — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Opening and closing the full-screen player is one shape: a rounded frame grows out of the mini player's own rectangle to the full screen and back, with the curves measured on Dorian's mockup.

**Architecture:**
- The card keeps its one driver, `SheetCard.edge`. A pure object, `PlayerMorph`, turns `edge` (and a landing value) into a rounded rectangle, between the mini player's measured rectangle and the screen.
- Everything that today derives the card from `edge` reads that rectangle instead:
  - the player's clip;
  - the page drawn outside the card (`setToCard`);
  - the mini player's clip.
- The player stops translating. It is drawn in place and clipped, and its content apart from its ground fades in late.
- Title, artist, play and next are drawn by a small overlay that moves them from their place in the pill to their place in the player, with translation and scale only.

**Tech Stack:** Kotlin, Jetpack Compose (graphicsLayer, Shape, Animatable/animate), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-30-player-morph-design.md`

## Global Constraints

- **Where:** worktree `aura-ink` (Wisp), branch `exp/no-page-recede`. Never push.
- **Build and tests:**
  - Build: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; ./gradlew.bat :app:assembleRelease -q`.
  - Tests: `./gradlew.bat :app:testDebugUnitTest -q`, run apart from the build.
- **The player is never laid out again during a trip.** Every frame changes only:
  - the clip of the player's layer;
  - the translation, scale and alpha of layers.

  No `layout {}` reads `edge` (the existing `onSizeChanged` and `onGloballyPositioned` read places once, at rest).
- **Measured targets (acceptance):**
  - **Open:** 33 ms of colour at the pill's rectangle, then 270 ms of `easeOutQuad` (`CubicBezier(0.25f, 0.46f, 0.45f, 0.94f)`).
  - **Tap or Back close:** about 170 ms, accelerating, then slowing down without stopping, then a landing:
    - the frame drops about 5.4 % of the screen's height below the pill and narrows about 1 % of its width;
    - it is back within 3 or 4 frames of 60 Hz.
  - **Colour back to the pill's glass:** about 80 ms, after the landing.
- **Content reveal:** the player's content (not its ground) has alpha `smoothstep(0.66, 1, p)` while opening, and `smoothstep(0.8, 1, p)` while closing, where `p = 1 - edge / restEdge`.
- **No dim** of the page under the card during a trip.
- **Unchanged:** trips to an album or artist page from the player, the lyrics, the queue, the open player's look, and the pill's look at rest.
- **Both pills morph:** glass (`GlassPlayerPill`) and floating (`FloatingPlayerPill`).
- **Device:** announce every install, check that the screen is not in use, and never start playback.
- **Commits** end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. A close started during the opening, or an opening started during the landing: the frame continues from where it is, with no jump.
2. The pill's rectangle not measured yet (first open after launch): the frame falls back to today's rest edge and the screen width; nothing is drawn at (0, 0).
3. A finger drag up from the pill, then back down below the rest: the frame never goes past the pill's rectangle except during the landing.
4. The page under the card is drawn where the frame is narrower than the screen (the sides), and only outside the frame.
5. Rotation or insets change while open: the pill's rectangle is measured again before the next close.

---

### Task 1: The shape and the curves — `PlayerMorph`

**Files:**
- Create: `app/src/main/java/com/ikko/aura/ui/components/PlayerMorph.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/components/PlayerMorphTest.kt`

**Interfaces — produces, in `object PlayerMorph`:**
- `data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float, val radius: Float)`
- `fun progress(edge: Float, restEdge: Float): Float` = `(1 - edge / restEdge).coerceIn(0f, 1f)`
- `fun frame(p: Float, pill: Frame, screenWidth: Float, screenHeight: Float, screenRadius: Float, landing: Float = 0f): Frame`:
  - each side is a linear mix from `pill` (p = 0) to the screen (p = 1), and so is the radius;
  - then `landing` moves the frame down by `landing × 0.054 × screenHeight` and narrows it by `landing × 0.01 × screenWidth` on each side.
- `val OpenEasing: Easing = CubicBezierEasing(0.25f, 0.46f, 0.45f, 0.94f)`, `const val OPEN_MS = 270`, `const val COLOR_MS = 33`
- `val CloseEasing: Easing`, `const val CLOSE_MS = 170`: the builder picks a cubic matching the measured close.
- `fun landingSpec(): AnimationSpec<Float>`: an underdamped spring for `landing`, from 0 with the close's end velocity, so that it peaks near 1 and settles back to 0.
- `fun reveal(p: Float, closing: Boolean): Float`: the smoothsteps of Global Constraints.

- [ ] **Step 1: Write the failing tests:**
  - `frameAtZeroIsThePill` and `frameAtOneIsTheScreen`.
  - `frameMidwayMixesEverySide`: at p = 0.5, every side and the radius are halfway.
  - `landingDropsAndNarrows`: at landing = 1, top and bottom are 0.054 × height lower, and each side is 0.01 × width further in.
  - `openCurveStartsFastAndBrakes`: sampled at 60 Hz over 270 ms, the first 4 steps are each between 9 % and 14 % of the way, and the last 4 are each under 3 %. This is the mockup's profile.
  - `closeCurveAcceleratesThenKeepsMoving`: sampled at 60 Hz over 170 ms, the first step is under 5 % of the way, the largest step falls in the middle third, and the last step is over 5 %.
  - `landingSpringOvershootsAndReturns`: simulate `landingSpec()` from 0 with the close's end velocity at 60 Hz. Its peak is between 0.8 and 1.2, reached within 4 frames, and it is within 0.05 of 0 by 12 frames.
  - `revealIsLate`: `reveal(0.6, false)` == 0, `reveal(1, false)` == 1, `reveal(0.85, true)` is in (0, 1).
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(player): the morph's shape and curves, measured on the mockup`.

### Task 2: One frame for everyone — `SheetCard` knows the pill

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/MainLayout.kt`:
  - `SheetCard`;
  - `setToCard` (~595);
  - the pill host `graphicsLayer` and `drawWithContent` (~1925-1960);
  - `PlayerPillHost` (~2040-2110).

**Interfaces:**
- **Consumes:** Task 1.
- **Produces:**
  - On `SheetCard`: `var pillFrame: PlayerMorph.Frame?` (in window px, set by the pill shown, from `onGloballyPositioned` of the `GlassPlayerPill` / `FloatingPlayerPill` itself), `var landing by mutableFloatStateOf(0f)`, and `fun frame(screenW: Float, screenH: Float, screenRadius: Float): PlayerMorph.Frame`.
  - `frame` is computed from `edge` (or `dragEdge` while holding) and `landing`.
  - `restEdge` = `pillFrame.top / screenH` once measured; until then, today's value.

- [ ] **Step 1:** Set `pillFrame` and `restEdge` from the pill's own bounds and its corner radius in px.
- [ ] **Step 2:** `setToCard` draws `sheetCard.frame(...)` as its round rect, with all four corners at `frame.radius`. The page under the card is then cut out exactly where the frame is, the sides included.
- [ ] **Step 3: The pill host.**
  - The glass pastille is no longer clipped to above the card's top. While the card owns the screen and has left the rest edge, the pill is hidden: the frame stands where it was.
  - It is shown again (alpha 1, at once) on the landing's first frame, under the card that still covers it.
  - Remove the docked bar's ride (`rise`) and the `leaving` fade.
- [ ] **Step 4:** Build. Expect success.
- [ ] **Step 5: Commit** — `feat(player): the card's frame is the pill's rectangle grown to the screen`.

### Task 3: The player is clipped, not moved; its content comes in late; the new curves

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/nowplaying/NowPlayingScreen.kt`:
  - the card's `graphicsLayer` (~640-680);
  - the phases' `animate` calls (~520-600);
  - `cardTripSpring` (~2109).

**Interfaces:**
- **Consumes:** Task 1 and Task 2.

- [ ] **Step 1: The card layer.**
  - Remove `translationY` and the scale.
  - Set `shape` to a `GenericShape` that adds `sheetCard.frame(size.width, size.height, screenRadiusPx)` as a round rect.
  - Set `clip = true` while `edge > 0.0005 || landing != 0`.
  - The player stays laid out where it is at rest.
- [ ] **Step 2: The reveal.**
  - Wrap every child of the card except `PlayerCoverGround` in one `graphicsLayer { alpha = PlayerMorph.reveal(progress, closing) }`.
  - Draw the layer only when alpha > 0, so a hidden layer is never re-rendered: see the memory on the hidden queue layer.
- [ ] **Step 3: Open.**
  - At the pill's rectangle, the card's alpha goes from 0 to 1 over `COLOR_MS`. This replaces the 2 `OPEN_SETTLE_FRAMES` and the `ready` gate's grey: the card is at the pill's place and coloured, not grey.
  - Then `animate(edge → 0, tween(OPEN_MS, easing = OpenEasing))`.
  - A drag-opened card keeps its release velocity, with a spring of the same feel.
- [ ] **Step 4: Close.**
  - `animate(edge → restEdge, tween(CLOSE_MS, easing = CloseEasing))`, starting from wherever `edge` is.
  - Then `animate(landing: 0 → 0, initialVelocity = end velocity, landingSpec())`.
  - Then the card's alpha goes from 1 to 0 over 80 ms, over the pill that is back under it. Only then `release` and `onClosed`.
- [ ] **Step 5: No dim.** `SheetCard.dim` returns 0 (`PAGE_RECEDES_UNDER_PLAYER` off for this card), and the page's recede layer stays off during trips.
- [ ] **Step 6:** Build, then run all unit tests. Expect success and PASS.
- [ ] **Step 7: Commit** — `feat(player): the player opens out of the mini player and lands back into it`.

### Task 4: Title, artist, play and next travel

**Files:**
- Create: `app/src/main/java/com/ikko/aura/ui/components/MorphTravellers.kt`
- Modify:
  - `GlassPlayerPill.kt` and `FloatingPlayerPill.kt`: report the bounds of their title, artist, play and next;
  - `NowPlayingScreen.kt`: report the same four in the player, at rest;
  - `MainLayout.kt`: draw `MorphTravellers` above the card.

**Interfaces:**
- **Consumes:** Task 2's `SheetCard`.
- **Produces:**
  - On `SheetCard`: `val pillAnchors` and `val playerAnchors`, `SnapshotStateMap<String, Rect>`, keyed `"title"`, `"artist"`, `"play"`, `"next"`. They are set by `onGloballyPositioned`, read at draw time only.
  - `MorphTravellers(sheetCard, track, isPlaying)`.

- [ ] **Step 1: The four elements.**
  - `MorphTravellers` draws the four as the pill draws them (same text, same icons).
  - Each is placed by a `graphicsLayer` at `lerp(pillAnchor, playerAnchor, p)`: translation to the lerped top-left, and scale = lerped height / its own height.
  - It is visible only while the card travels (`0 < p < 1` or landing ≠ 0).
- [ ] **Step 2: Hand-over.**
  - While the travellers are visible, the player's own four are drawn at alpha 0 until `reveal` reaches 1, then the travellers go.
  - The pill's own four are hidden with the pill (Task 2).
  - The pill's cover thumbnail fades out over the first quarter of p.
- [ ] **Step 3:** Build, then run all unit tests.
- [ ] **Step 4: Commit** — `feat(player): the title, the artist and two buttons travel between the mini player and the player`.

### Task 5: Check on the iKKO, and measure

- [ ] **Step 1:**
  - Announce the install, check that the screen is not in use, then install.
  - Record (`screenrecord`) a tap-open, a Back close, a drag-close, and a drag-open let go halfway.
  - Measure the frame per frame, as the mockup was measured. Compare with the Global Constraints targets.
  - Never start playback.
- [ ] **Step 2: Smoothness, A/B.**
  - Previous APK (head before Task 2) against the new one, interleaved, 2 rounds of 5 opens and 5 closes each.
  - Measure presented-frame intervals with `dumpsys SurfaceFlinger --latency`, per the memory on the player's trip.
  - The new one must not have more 22/33 ms intervals than the old.
- [ ] **Step 3:** Fix what the measures show, then commit: `fix(player): …` per finding.
