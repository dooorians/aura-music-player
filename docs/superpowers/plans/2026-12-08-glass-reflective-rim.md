# Contour qui reflète et lumière qui suit l'inclinaison — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every `wispGlass` surface shows the shader's coloured reflective rim at full resolution, and the light direction of every glass (menus included) follows the phone's tilt.

**Architecture:**
- A pure `TiltLight` turns the gravity sensor's reading into a light angle (clamped, smoothed, rounded).
- A `GlassLight` holder exposes that angle as Compose state, fed by a sensor listener that runs only while the app is resumed, battery saver off and animations on.
- Both glass shaders (`WispGlassShader` in `WispGlass.kt`, the menus' in `wispmenu/render/GlassShaders.kt`) take a `lightAngle` uniform in place of the hard-coded `0.0`.
- `wispGlass` renders at full resolution and switches on the shader's highlight and rim (the menus' values) instead of the white `pillEdge` line.

**Tech Stack:** Kotlin, Jetpack Compose, AGSL RuntimeShader, Android SensorManager, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-08-glass-reflective-rim-design.md`

## Global Constraints

- **Where:** worktree `aura-ink`, branch `exp/no-page-recede`. Never push.
- **Build and tests:** `./gradlew.bat :app:assembleRelease -q`; tests apart: `./gradlew.bat :app:testDebugUnitTest -q`.
- **Light:** flat or no sensor = angle 0 (light from the top, as today); at most ±35° (0.6109 rad); no visible trembling.
- **Rim values (the menus'):** `highlightAlpha = 1`; `rimAlpha = 1` on dark glass, `0.55` on light glass.
- **Sensor:** listens only while the activity is RESUMED, `LocalAuraBatterySaver` is false and `Settings.Global.ANIMATOR_DURATION_SCALE` is not 0.
- **Effects:** an angle change rebuilds the glass effect only when the rounded angle changes (1° steps), at most ~30 times a second.
- **Unchanged:** battery-saver fallback (`glassSurface`), `flat` surfaces (keep `pillEdge`), the tab capsule's `pillEdge`, `Frosted`, `liquidGlass`.
- **Device:** announce each install; check nothing is playing first (or say it will be cut). The user tests the feel; I measure the cost.
- **Commits** end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. Phone lying flat on a table: the light must sit exactly at the top (angle 0), not drift with sensor noise.
2. Phone held upside down or face down: the angle stays within ±35°, never flips to the bottom.
3. App sent to the background: the sensor listener is unregistered (no battery drain).
4. Battery saver on: no sensor, no shader rim (the plain fallback surface as today).
5. Small round buttons at full resolution: the rim is a crisp line, not a blurred band, and no double edge with a leftover `pillEdge`.

---

### Task 1: The light angle from the tilt

**Files:**
- Create: `app/src/main/java/com/ikko/aura/ui/components/GlassLight.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/components/GlassLightTest.kt`

**Interfaces — produces:**
- `internal object TiltLight { const val MAX_ANGLE = 0.6109f; fun target(gx: Float, gy: Float, gz: Float): Float; fun smooth(previous: Float, target: Float, dtMs: Long): Float; fun rounded(angle: Float): Float }`
- `class GlassLight { val angle: Float /* state */ }` and `val LocalGlassLight = staticCompositionLocalOf { GlassLight() }`
- `@Composable fun rememberGlassLight(): GlassLight` (registers `Sensor.TYPE_GRAVITY` under the conditions of the Global Constraints).

- [ ] **Step 1: Write the failing tests** in `GlassLightTest`:
  - `flatOnATableIsTheTop`: `target(0f, 0f, 9.81f)` == 0f.
  - `uprightIsTheTop`: `target(0f, 9.81f, 0f)` == 0f.
  - `tiltedRightMovesTheLight`: `target(-4f, 8.9f, 0f)` > 0f and `target(4f, 8.9f, 0f)` == -that (mirror).
  - `neverPastTheLimit`: `target(-9.81f, 0f, 0f)` == MAX_ANGLE; upside down `target(-1f, -9.7f, 0f)` stays in ±MAX_ANGLE.
  - `noiseOnAFlatPhoneStaysAtTheTop`: small x noise (±0.3) with z ≈ 9.8 gives `rounded(...)` == 0f.
  - `smoothingFollowsWithoutJumping`: `smooth(0f, 0.5f, 16)` is strictly between 0 and 0.5; after 30 steps of 16 ms it is within 0.01 of 0.5.
  - `roundedToOneDegree`: `rounded(0.0101f)` == `rounded(0.0099f)`.
- [ ] **Step 2: Run, expect FAIL** (`TiltLight` does not exist).
- [ ] **Step 3: Implement.** The angle is the roll of the screen plane: `atan2(-gx, gy)` scaled by how upright the phone is (`hypot(gx, gy) / g`, so a flat phone gives 0), clamped to ±MAX_ANGLE. Smoothing: exponential, time constant 120 ms. Rounding: to 1° (0.01745 rad). `GlassLight.angle` is a `mutableFloatStateOf`; the listener writes only when `rounded` changes and at most every 33 ms.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Provide it** at the app root (`AuraTheme` or `MainLayout`): `LocalGlassLight provides rememberGlassLight()`.
- [ ] **Step 6: Build, run all tests, commit** — `feat(glass): a light angle that follows the phone's tilt`.

### Task 2: The shaders take the light angle

**Files:**
- Modify: `ui/components/WispGlass.kt` (shader: `uniform float lightAngle;`, `nativeCasdfHighlightCoverage(..., lightAngle, .75)`; effects block: `setFloatUniform("lightAngle", ...)` read from `LocalGlassLight`)
- Modify: `ui/wispmenu/render/GlassShaders.kt` and `GlassRenderer.kt` (same uniform, set per frame from `GlassLight`)

**Interfaces — consumes:** Task 1's `LocalGlassLight`.

- [ ] **Step 1:** Add the uniform to both shaders, replacing the literal `0.0` angle.
- [ ] **Step 2:** `wispGlass` reads `LocalGlassLight.current.angle` inside its `effects` block (so a new rounded angle rebuilds the effect), and the menu renderer sets it when it draws.
- [ ] **Step 3:** Build, run all tests. On the iKKO: the menus look as before when held upright; tilting moves their highlight.
- [ ] **Step 4: Commit** — `feat(glass): the glass highlight comes from the tilt's light`.

### Task 3: The reflective rim on every glass, at full resolution

**Files:**
- Modify: `ui/components/WispGlass.kt` (`WISP_GLASS_SCALE` 1.0; `highlightAlpha` 1, `rimAlpha` 1 dark / 0.55 light; no `pillEdge` on non-flat glass; the comment that explains why the rim was off is rewritten)
- Check: callers passing their own `resolutionScale` (`GlassPlayerPill.kt`, `SearchScreen.kt`) keep 1.0.

- [ ] **Step 1:** Switch the values above.
- [ ] **Step 2:** Build, run all tests, install (announced).
- [ ] **Step 3: Look** at each surface on the iKKO with screenshots: mini player, search bar, round buttons (album page, queue, player), segmented switch, Home tiles, settings rows, the menus. The rim must be one crisp coloured line, the colours of what is behind, no white line left over it.
- [ ] **Step 4: Commit** — `feat(glass): every glass reflects the colours behind it at its edge`.

### Task 4: The cost, measured

- [ ] **Step 1:** With the perfetto bench already used (`trip.py`, `layers.py`: Library albums, artists, Home; open and back), measure the build before Task 3 and after, on the same albums. Add 10 s of Home scrolling (gfx frame timeline).
- [ ] **Step 2:** If the worst frame or the time over budget of a journey grows by more than 15 %, find the surface responsible (RenderThread `drawLayer` sizes) and lower its `resolutionScale` (0.6) only for it; check its rim stays crisp enough on a screenshot; measure again.
- [ ] **Step 3: Commit** any per-surface change — `perf(glass): <surface> at a lower resolution, its rim kept`.
- [ ] **Step 4:** Hand over to the user (install announced): what to try (tilt over a colourful page, menus, buttons), and the numbers before/after.
