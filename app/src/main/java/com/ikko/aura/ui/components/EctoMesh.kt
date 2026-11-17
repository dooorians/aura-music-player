package com.ikko.aura.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/**
 * The colours of the validated Home and Library, all from the cover playing: the mesh's base, its six pools, the veil
 * over them, the ink of the text and the accent. See the brief's §2 (its five palettes are test sets this reproduces).
 */
@Immutable
data class EctoPalette(
    val base: Color,
    val cols: List<Color>,
    val scrimColor: Color,
    val scrim: Float,
    val deep: Color,
    val ink: Color,
    val accent: Color,
    /** The animated background's darkest colour, under everything (see [EctoMesh]). */
    val ground: Color = NeutralGround,
    /** Its five drifting colours: two deep, two middle, one pale and greyed (see [meshColoursOf]). */
    val mesh: List<Color> = NeutralMesh,
)

/** A cover with no colour: a cold slate, never pure black (as the reference shows for grey covers). */
private val NeutralGround = Color(0xFF15171D)
private val NeutralMesh = listOf(Color(0xFF191B21), Color(0xFF24272F), Color(0xFF2C2E36), Color(0xFF1C1E24), Color(0xFF35363F))

/**
 * The background's colours from a cover's own: the accent's hue and the theme's other hues, all brought down to the
 * reference's narrow band of light (0.09 to 0.18) and its measured saturations — the deep ones rich, the pale one greyed.
 * A cover with little colour gives a slate. Measured on 24 covers of the reference recording.
 */
fun meshColoursOf(accent: Color, glows: List<Color>, colourful: Boolean): Pair<Color, List<Color>> {
    if (!colourful) return NeutralGround to NeutralMesh
    fun hsl(c: Color) = FloatArray(3).also { ColorUtils.colorToHSL(c.toArgb(), it) }
    val a = hsl(accent)
    val hues = (listOf(accent) + glows).map { hsl(it)[0] }
    val h0 = hues[0]
    val h1 = hues.getOrNull(1) ?: (h0 + 18f)
    val h2 = hues.getOrNull(2) ?: (h0 - 14f)
    val k = a[1].coerceIn(0.3f, 1f)
    fun col(h: Float, sat: Float, l: Float) =
        Color(ColorUtils.HSLToColor(floatArrayOf((h % 360f + 360f) % 360f, (sat * k).coerceIn(0f, 0.8f), l)))
    return col(h0, 0.55f, 0.080f) to listOf(
        col(h0, 0.85f, 0.095f),
        col(h1, 0.62f, 0.140f),
        col(h0 + 6f, 0.48f, 0.160f),
        col(h2, 0.70f, 0.105f),
        col(h1, 0.26f, 0.200f),
    )
}

/** How much the background's light follows the cover's: x0.70 for a dark cover, up to x1.60 for a light one. */
internal fun lightnessScale(coverLightness: Float): Float = 0.70f + 0.90f * minOf(1f, coverLightness / 0.6f)

private val POOL_SATURATION = floatArrayOf(0.85f, 0.62f, 0.48f, 0.70f, 0.26f)
private val POOL_LIGHT = floatArrayOf(0.095f, 0.14f, 0.16f, 0.105f, 0.20f)
private const val OTHER_HUE_MIN_GAP = 30f

/**
 * The background's colours from what the cover is as a whole, so that two covers do not give two backgrounds of the same depth and richness
 * in two hues: its light moves the pools' light (x0.70 to x1.60, never past 0.30; the ground stays under 0.12, white type reads on it), its own
 * saturation sets how rich they are (it was held between 0.48 and 0.84 for every cover), and each pool takes another hue of the cover (the hues
 * it has at least 30 degrees from its main one; the ones it lacks are taken round the wheel). A cover with no colour keeps its slate, lighter
 * or deeper with it, and not one slate for all. Null when the cover has not been read (the app's own themes): the old colours are used.
 */
fun meshColoursOfCover(theme: AlbumTheme): Pair<Color, List<Color>>? {
    if (theme.coverLightness <= 0f) return null
    val m = lightnessScale(theme.coverLightness)
    val h0 = theme.hue
    if (h0 == null) {
        fun lift(c: Color): Color { val h = hslOf(c); return hslColor(h[0], h[1], minOf(0.26f, h[2] * m)) }
        return lift(NeutralGround) to NeutralMesh.map(::lift)
    }
    val k = (theme.coverSaturation * 1.1f).coerceIn(0.15f, 0.95f)
    val hues = coverPoolHues(theme, h0)
    val pools = List(5) { i -> hslColor(normHue(hues[i]), minOf(0.85f, POOL_SATURATION[i] * k), minOf(0.30f, POOL_LIGHT[i] * m)) }
    return hslColor(normHue(h0), 0.55f * k, minOf(0.12f, 0.080f * m)) to pools
}

private fun normHue(h: Float) = (h % 360f + 360f) % 360f

/**
 * The hue of each of the five pools: the cover's main one, then its other hues at least 30 degrees apart. The ones a cover lacks are not made up
 * (a brown cover had a green pool, its main hue taken 35 degrees on): the pools that have no hue of their own take the main one.
 */
private fun coverPoolHues(theme: AlbumTheme, h0: Float): FloatArray {
    fun gap(a: Float, b: Float): Float { val d = kotlin.math.abs(a - b) % 360f; return minOf(d, 360f - d) }
    val others = mutableListOf<Float>()
    for (glow in theme.glows) {
        val h = hslOf(glow)[0]
        if (gap(h, h0) >= OTHER_HUE_MIN_GAP && others.all { gap(h, it) >= OTHER_HUE_MIN_GAP }) others += h
        if (others.size == 3) break
    }
    return floatArrayOf(h0, others.getOrNull(0) ?: h0, h0 + 6f, others.getOrNull(1) ?: h0, others.getOrNull(2) ?: h0)
}

/** How much the light of an album's or an artist's background follows the cover's: x0.8 for a dark cover, up to x3.0 for a bright one (smoothly between 0.15 and 0.45). */
internal fun deepLightnessScale(coverLightness: Float): Float {
    val t = ((coverLightness - 0.15f) / 0.30f).coerceIn(0f, 1f)
    return 0.8f + 2.2f * (t * t * (3f - 2f * t))
}

private val DEEP_POOL_SATURATION = floatArrayOf(0.95f, 0.85f, 0.75f, 0.90f, 0.65f)

/** How saturated a pool of this [light] may be: 0.92 when it is dark, falling to 0.71 at 0.42 and 0.60 at most-light: a bright and vivid pool is not neon. */
internal fun saturationCap(light: Float): Float = (0.95f - 0.9f * (light - 0.15f)).coerceIn(0.60f, 0.92f)

/**
 * The background of an album's page or an artist's (and of their own pages), deeper than the one of a list. Each pool takes the colour of its own
 * part of the cover (its blue where the cover is blue, its red where it is red: see [AlbumTheme.regions]), so two covers do not give the same
 * layout of colours, and no colour that the cover does not have is made up; a grey part of the cover gives a grey pool. The saturation is the part's
 * own (x1.2), capped as the pool gets lighter ([saturationCap]), and the light goes with the part's, from x0.8 for a dark one to x3.0 for a bright one
 * (pools up to 0.42, the ground up to 0.14: white type still reads on it). A theme read before the regions were kept (and so with none) takes the
 * cover as a whole, with the pools' hues taken from its own hues. A cover with no colour gives a neutral grey that follows its light, not black.
 * Null when the cover has not been read: the old colours are used.
 */
fun meshColoursOfDeepCover(theme: AlbumTheme): Pair<Color, List<Color>>? {
    if (theme.coverLightness <= 0f) return null
    val m = deepLightnessScale(theme.coverLightness)
    val h0 = theme.hue
    if (h0 == null) {
        fun lift(c: Color): Color { val h = hslOf(c); return hslColor(h[0], h[1], minOf(0.26f, h[2] * m)) }
        return lift(NeutralGround) to NeutralMesh.map(::lift)
    }
    val k = (theme.coverSaturation * 1.25f).coerceIn(0.45f, 0.85f)
    val pools = if (theme.regions.size == POOL_COVER_POINTS.size) {
        List(5) { i ->
            val region = hslOf(theme.regions[i])
            val grey = region[1] < 0.10f
            val light = minOf(0.42f, POOL_LIGHT[i] * deepLightnessScale(region[2]))
            val sat = if (grey) region[1] else minOf(saturationCap(light), maxOf(0.35f, region[1] * 1.2f))
            hslColor(normHue(if (grey) h0 else region[0]), sat, light)
        }
    } else {
        val hues = coverPoolHues(theme, h0)
        List(5) { i ->
            val light = minOf(0.42f, POOL_LIGHT[i] * m)
            hslColor(normHue(hues[i]), minOf(saturationCap(light), DEEP_POOL_SATURATION[i] * k), light)
        }
    }
    return hslColor(normHue(h0), minOf(0.70f, 0.80f * k), minOf(0.14f, 0.080f * m)) to pools
}

/**
 * A palette from a cover's [hue] and [saturation], in the proportions of the brief's "Hold The Girl" (a vivid cover): a
 * mid base, light and deep pools of its own hue and one warm counterpoint, a light ink and a pale accent. A cover with
 * little colour gets a heavier veil (as the brief's pale covers do), so the white type keeps its contrast.
 */
fun ectoPaletteFromCover(hue: Float?, saturation: Float): EctoPalette {
    val h = hue ?: 235f
    val vivid = if (hue == null) 0f else ((saturation - 0.2f) / 0.6f).coerceIn(0f, 1f)
    val s = if (hue == null) 0.10f else saturation.coerceIn(0.25f, 0.9f)
    fun col(dh: Float, sat: Float, l: Float) =
        Color(ColorUtils.HSLToColor(floatArrayOf((h + dh + 360f) % 360f, (s * sat).coerceIn(0f, 1f), l)))
    return EctoPalette(
        base = col(0f, 1.0f, 0.37f),
        cols = listOf(
            col(0f, 1.45f, 0.77f),
            col(-1f, 1.0f, 0.52f),
            col(-1f, 1.1f, 0.23f),
            col(0f, 1.45f, 0.68f),
            col(0f, 1.1f, 0.15f),
            col(139f, 0.8f, 0.50f),
        ),
        scrimColor = col(0f, 1.1f, 0.15f),
        scrim = 0.06f + (1f - vivid) * 0.5f,
        deep = col(0f, 1.1f, 0.26f),
        ink = col(-4f, 1.45f, 0.975f),
        accent = col(-3f, 1.45f, 0.89f),
    )
}

/** The palette of Home and Library, for the pages' own text and accents. */
val LocalEctoPalette = androidx.compose.runtime.staticCompositionLocalOf { ectoPaletteFromCover(null, 0f) }

/**
 * How long the background takes to change its colours, and when a page's colours are no longer the background's.
 *
 * A change of cover goes over in [TRACK] ms. The way back from an album, an artist or a playlist to Home or the Library goes over in
 * [RETURN] ms, and starts as the way back does: it was the same slow fade, begun only once the page had left, so the Library waited for its
 * own colours while the page of an album had them at once (its fade is hidden by the cover's trip).
 */
internal object MeshFade {
    const val TRACK = 450
    const val RETURN = 150

    fun of(returning: Boolean): Int = if (returning) RETURN else TRACK

    /**
     * On the tabs, the colours that are still those of the page that was left ([lastOffTabs] is what a page held while it was on show): the page
     * lets them go a moment after the way back began, and the background must not wait for it. Colours a tab asked for itself are others.
     */
    fun isStale(onTabs: Boolean, current: Any?, lastOffTabs: Any?): Boolean =
        onTabs && current != null && current === lastOffTabs
}

/**
 * The time the background moves by, shared by every drawing of it (a page's own ground is the same picture as the one
 * under it), advanced only by the one that is [drifting]. It never starts again from nought: a pause holds it, and it
 * wraps at 70 s, where every movement in the shader is back where it was (every period in it divides 70 s).
 */
private object MeshClock {
    val seconds = androidx.compose.runtime.mutableFloatStateOf(0f)
}

private const val MESH_PERIOD_S = 70f
private const val MESH_DOWN = 4

/** The colour fade of the background, by steps (see [EctoMesh]). */
internal object MeshTransition {
    /** The number of steps of a fade of [fadeMs]: one for each frame of the drift, about 30 a second (at least two). */
    fun stepsFor(fadeMs: Int): Int = kotlin.math.round(fadeMs / 33.3f).toInt().coerceAtLeast(2)

    /** How far a fade at [progress] (0 to 1) is, held to the step it is in: 1 only at the very end. */
    fun held(progress: Float, steps: Int): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (p >= 1f) 1f else kotlin.math.floor(p * steps) / steps
    }

    /** The colours [fraction] of the way from [from] to [to] (the same number of each), taken the way a colour animation takes them. */
    fun mix(from: List<Color>, to: List<Color>, fraction: Float): List<Color> = when {
        fraction <= 0f -> from
        fraction >= 1f -> to
        else -> List(from.size) { androidx.compose.ui.graphics.lerp(from[it], to[it], fraction) }
    }
}

/**
 * How the background drifts while a page opens: it slows down, it does not stop. While a cover goes to its page and while a page goes back to its cover,
 * and for [GRACE_NS] after (the page's rows arrive one after the other in the second that follows the trip), the field goes at a quarter of its speed
 * ([SLOW]), eases down quickly and takes up again slowly, and is moved less often the slower it goes (every 110 ms at most). The field's own frames (about
 * 19 a second more than the page needs, as measured) landed on those of the trip, the slow part of which was the drawing: opening an album lost 4 to 19
 * frames of 108, and 2 to 7 of about 75 with the drift off altogether. Stopped altogether it was seen, and its starting again as well: it was ugly.
 * A page that is open and every other screen keep the whole drift.
 */
internal object MeshDrift {
    const val GRACE_NS = 1_000_000_000L

    /** The speed the field goes at, as a part of the usual, in a trip. */
    const val SLOW = 0.25f

    fun heldDuring(phase: HeroPhase): Boolean = phase == HeroPhase.Opening || phase == HeroPhase.Closing

    /** The instant, in ns, until which the field goes slowly: [GRACE_NS] after the last frame of a trip, else what it was. */
    fun holdUntil(tripping: Boolean, nowNs: Long, current: Long): Long = if (tripping) nowNs + GRACE_NS else current

    fun holds(nowNs: Long, holdUntilNs: Long): Boolean = nowNs < holdUntilNs

    /** The speed after [dt] seconds, going from [speed] to [target]: down in about 0.12 s, up in about 0.35 s, never past it. */
    fun easeSpeed(speed: Float, target: Float, dt: Float): Float {
        val tau = if (target < speed) 0.12f else 0.35f
        return speed + (target - speed) * (1f - kotlin.math.exp(-dt / tau))
    }

    /** How long, in seconds, between two moves of the field going at [speed]: [base] at full speed, never more than twice that (66 ms). */
    fun tickInterval(base: Float, speed: Float): Float = base / speed.coerceAtLeast(0.5f)

    /**
     * How long between two moves of the field: slower only in the trip itself, where the frames are the page's. After it the field is moved as often as
     * ever and only its speed takes up again: spaced out over the second that followed it (110 to 155 ms), the field moved at six frames a second
     * and was seen to stop and start.
     */
    fun pace(base: Float, speed: Float, tripping: Boolean): Float = if (tripping) tickInterval(base, speed) else base
}

/**
 * How fast the background drifts: [FACTOR] of real time. At real time the pools made a turn in 2.3 to 2.9 s and the warp had periods of 7 and 10 s,
 * a little too fast for a background; at 0.65 they take 3.5 to 4.5 s and 11 and 15 s. The clock wraps at 70 s of its own time, so every movement is still
 * back where it was at the wrap whatever the speed.
 */
internal object MeshSpeed {
    const val FACTOR = 0.65f

    /** The clock [seconds] after [elapsed] real seconds, at [speed] of the usual: a long pause (the screen was off) is not caught up on. */
    fun advance(seconds: Float, elapsed: Float, speed: Float = 1f): Float = (seconds + elapsed.coerceAtMost(0.1f) * FACTOR * speed) % MESH_PERIOD_S
}

/**
 * The animated background (reconstructed from the reference recordings): a dark mesh of five colours drawn from the
 * cover, each centred on a point that orbits the screen (about 3.5 s a turn, each at its own pace), the whole field gently
 * warped so the edges between colours ripple and stream instead of ringing round discs. It changes about half its look
 * in a second, never quite repeats within a minute, and keeps within a narrow band of light, so the type over it reads.
 * A change of cover goes over in 0.45 s, the way back to Home or the Library in [MeshFade.RETURN] ms ([fadeMs]). Drawn as one shader on its own layer:
 * only it is redrawn as it moves.
 */
@Composable
fun EctoMesh(
    palette: EctoPalette,
    modifier: Modifier = Modifier,
    drifting: Boolean = true,
    fadeMs: Int = MeshFade.TRACK,
    /** Read on every frame, not in composition: true while the field must not move (see [MeshDrift]). */
    holdDrift: () -> Boolean = { false },
) {
    // The colours change by steps of the drift's rate (about 30 a second), not on every frame of the screen: each frame of a colour fade redrew the field
    // (96 a second, three times the drift's), on the very frames of the trip of a cover to its page, where the draw commands were already the slow part
    // (the frames lost opening an album were the "slow issue draw commands" ones). On a dark gradient a step of a fourteenth of the way is not seen.
    val target = androidx.compose.runtime.remember(palette) { listOf(palette.ground) + palette.mesh }
    val start = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(target) }
    val goal = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(target) }
    val steps = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(MeshTransition.stepsFor(fadeMs)) }
    val progress = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    val latestFadeMs by androidx.compose.runtime.rememberUpdatedState(fadeMs)
    androidx.compose.runtime.LaunchedEffect(target) {
        if (target != goal.value) {
            // The colours on show now are where the new fade starts from (a fade taken up half way does not jump).
            start.value = MeshTransition.mix(start.value, goal.value, MeshTransition.held(progress.value, steps.intValue))
            goal.value = target
            steps.intValue = MeshTransition.stepsFor(latestFadeMs)
            progress.snapTo(0f)
            progress.animateTo(1f, tween(latestFadeMs))
        }
    }
    val stepFraction by androidx.compose.runtime.remember {
        androidx.compose.runtime.derivedStateOf { MeshTransition.held(progress.value, steps.intValue) }
    }
    // Made once per step, not once per draw.
    val shown by androidx.compose.runtime.remember {
        androidx.compose.runtime.derivedStateOf { MeshTransition.mix(start.value, goal.value, stepFraction) }
    }
    if (drifting) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            var last = 0L
            var holdUntil = 0L
            var speed = 1f
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    holdUntil = MeshDrift.holdUntil(holdDrift(), now, holdUntil)
                    if (last == 0L) {
                        last = now
                    } else {
                        // The field is a slow, soft drift: it is moved thirty times a second (twenty while the screen is being touched, when the
                        // frames are wanted by what is moving under the finger), not on every frame of a 96 Hz screen. Redrawing it on every frame
                        // kept the screen rendering at 92 frames a second with nothing happening, and the GPU half busy before anything moved.
                        // While a page opens it slows down (see MeshDrift) and is moved less often the slower it goes.
                        val busy = android.os.SystemClock.uptimeMillis() - AuroraPace.lastTouchAt < 1500L
                        val elapsed = (now - last) / 1e9f
                        if (elapsed >= MeshDrift.pace(if (busy) 0.045f else 0.033f, speed, holdDrift())) {
                            speed = MeshDrift.easeSpeed(speed, if (MeshDrift.holds(now, holdUntil)) MeshDrift.SLOW else 1f, elapsed.coerceAtMost(0.25f))
                            MeshClock.seconds.floatValue = MeshSpeed.advance(MeshClock.seconds.floatValue, elapsed, speed)
                            last = now
                        }
                    }
                }
            }
        }
    }
    val shader = androidx.compose.runtime.remember {
        if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { MeshShader() }.getOrNull() else null
    }
    // Drawn a quarter of the screen's size into a layer of its own, then enlarged: the field has no detail to lose, and the
    // shader runs for one pixel in sixteen (at full size it took the GPU 14 ms a frame on this device).
    Box(modifier.fillMaxSize()) {
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = measurable.measure(
                    androidx.compose.ui.unit.Constraints.fixed(
                        (constraints.maxWidth / MESH_DOWN).coerceAtLeast(1), (constraints.maxHeight / MESH_DOWN).coerceAtLeast(1),
                    ),
                )
                layout(constraints.maxWidth, constraints.maxHeight) { p.place(0, 0) }
            }
            .graphicsLayer {
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = MESH_DOWN.toFloat()
                scaleY = MESH_DOWN.toFloat()
            }
            .drawBehind {
                if (shader != null && android.os.Build.VERSION.SDK_INT >= 33) {
                    // Redrawn on every frame of the drift: the colours go in one by one (unboxed), so a frame allocates nothing.
                    val c = shown
                    shader.update(size.width, size.height, MeshClock.seconds.floatValue, c[0], c[1], c[2], c[3], c[4], c[5])
                    drawRect(shader.brush)
                } else {
                    // Before Android 13: the five colours as soft pools on the ground, still.
                    val now = shown
                    drawRect(now[0])
                    val w = size.width
                    MeshPoints.forEachIndexed { i, p ->
                        val c = Offset(p[0] * w, p[1] * w)
                        val col = now[i + 1]
                        drawCircle(Brush.radialGradient(listOf(col, col.copy(alpha = 0f)), c, p[2] * w * 1.6f), p[2] * w * 1.6f, c)
                    }
                }
            },
    )
    }
}

/** The five points: rest x, rest y (in widths), reach, orbit x, orbit y (in widths), turns in x and y per 70 s (about 3.5 s a turn, each its own), phase. */
private val MeshPoints = listOf(
    floatArrayOf(0.20f, 0.18f, 0.32f, 0.30f, 0.24f, 24f, 28f, 0.0f),
    floatArrayOf(0.84f, 0.36f, 0.30f, 0.26f, 0.30f, 29f, 25f, 1.7f),
    floatArrayOf(0.28f, 0.82f, 0.33f, 0.30f, 0.22f, 26f, 31f, 3.1f),
    floatArrayOf(0.78f, 1.02f, 0.34f, 0.24f, 0.26f, 31f, 26f, 4.4f),
    floatArrayOf(0.52f, 0.58f, 0.28f, 0.34f, 0.28f, 27f, 30f, 5.6f),
)

private const val MESH_SHADER = """
uniform float2 RES;
uniform float T;
uniform half4 GROUND;
uniform half4 C[5];
uniform float4 P[5];
uniform float4 M[5];

float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }

half4 main(float2 fc) {
    float w = RES.x;
    float2 p = fc / w;
    const float TAU = 6.2831853;
    float u = TAU * T / 70.0;
    float a = TAU * T / 10.0;
    float b = TAU * T / 7.0;
    // The field is warped twice: its edges ripple and stream rather than ring round discs.
    p += 0.11 * float2(sin(p.y * 2.6 + b), sin(p.x * 2.3 - b + 1.3));
    p += 0.05 * float2(sin(p.y * 4.6 - a * 3.0 + 0.7), cos(p.x * 4.2 + b + 2.1));
    half3 col = GROUND.rgb * 0.2;
    float sum = 0.2;
    for (int i = 0; i < 5; i++) {
        float4 pp = P[i];
        float4 mm = M[i];
        float2 c = pp.xy + float2(pp.w * sin(u * mm.x + mm.z), mm.w * cos(u * mm.y + mm.z * 1.3));
        float2 d = p - c;
        float r = pp.z * (1.0 + 0.12 * sin(b * 2.0 + mm.z));
        float k = exp(-dot(d, d) / (r * r));
        col += C[i].rgb * half(k);
        sum += k;
    }
    col /= half(sum);
    // A breath of grain: a dark gradient this smooth would show steps without it.
    col += half((hash(fc) - 0.5) / 255.0);
    return half4(col, 1.0);
}
"""

@androidx.annotation.RequiresApi(33)
private class MeshShader {
    private val shader = android.graphics.RuntimeShader(MESH_SHADER)
    val brush = androidx.compose.ui.graphics.ShaderBrush(shader)
    private val cols = FloatArray(20)
    private val pts = FloatArray(20)
    private val mov = FloatArray(20)

    init {
        MeshPoints.forEachIndexed { i, p ->
            pts[i * 4] = p[0]; pts[i * 4 + 1] = p[1]; pts[i * 4 + 2] = p[2]; pts[i * 4 + 3] = p[3]
            mov[i * 4] = p[5]; mov[i * 4 + 1] = p[6]; mov[i * 4 + 2] = p[7]; mov[i * 4 + 3] = p[4]
        }
        shader.setFloatUniform("P", pts)
        shader.setFloatUniform("M", mov)
    }

    fun update(w: Float, h: Float, t: Float, ground: Color, c0: Color, c1: Color, c2: Color, c3: Color, c4: Color) {
        shader.setFloatUniform("RES", w, h)
        shader.setFloatUniform("T", t)
        shader.setFloatUniform("GROUND", ground.red, ground.green, ground.blue, 1f)
        put(0, c0); put(1, c1); put(2, c2); put(3, c3); put(4, c4)
        shader.setFloatUniform("C", cols)
    }

    private fun put(i: Int, c: Color) {
        cols[i * 4] = c.red; cols[i * 4 + 1] = c.green; cols[i * 4 + 2] = c.blue; cols[i * 4 + 3] = 1f
    }
}
