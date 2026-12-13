/*
 * The glass button of Wisp: a port, to Compose and to this app's backdrop, of the glass control of rit3zh/expo-glass-custom-menu
 * (MIT, "An attempt at recreating iOS Liquid Glass menu on Android"). What comes from there: the material shader (the signed-distance
 * field of the rounded shape, the lens that bends what is behind it, the colour grading of the glass face, the lit rim, the pool of light
 * under the finger) and the springs of the "jelly" (the swell on press, the lean towards a dragging finger, the light that follows).
 * What is left behind: the menu that morphs out of the control, and the Expo/React Native shell around it.
 */
package com.ikko.aura.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.theme.LocalAuraBatterySaver
import com.ikko.aura.ui.components.backdrop.drawBackdrop
import com.ikko.aura.ui.components.backdrop.effects.blur
import com.ikko.aura.ui.components.backdrop.effects.runtimeShaderEffect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a Wisp glass button looks through. Null: [LocalAuraBackdrop], the player's. */
val LocalWispBackdrop = compositionLocalOf<Backdrop?> { null }

/** The background's mesh, as recorded for the glass (see MainLayout): glass over it can leave out passes that would not change it. */
val LocalMeshBackdrop = compositionLocalOf<Backdrop?> { null }

// ---- the jelly: the springs of a glass control (GlassJelly.kt, GlassSpring.kt of the repository) ----

/** A spring as the repository gives it: a damping ratio and a response (the period of the free oscillation, in seconds). */
private fun jellySpring(dampingRatio: Float, response: Float) =
    spring<Float>(dampingRatio = dampingRatio, stiffness = ((2.0 * PI / response) * (2.0 * PI / response)).toFloat(), visibilityThreshold = 0.0005f)

private val JellySpring = jellySpring(.62f, .24f)
private val DragFollow = jellySpring(.65f, .18f)
private val LightFollow = jellySpring(.8f, .14f)
private val GlowIn = jellySpring(1f, .08f)
private val GlowOut = jellySpring(1f, .26f)

/** A tap shorter than this still shows the whole swell: it is held for this long before it is let go. */
private const val MIN_HOLD_MS = 55L

/** How far a control swells, in dp, and how much a dragging finger leans it (ControlLift and DragLean of the repository). */
private const val CONTROL_LIFT_DP = 4f
/** Max horizontal expansion (total, in dp) so wide controls like the mini-player pill stay crisp and never clip past screen margins. */
private const val MAX_WIDE_EXPAND_DP = 11f
private const val DRAG_LEAN = .05f

/**
 * Where a glass control is in its press: [press] is the swell, [glow] how lit the glass is, ([dragX], [dragY]) how far the finger has gone
 * from where it landed, ([lightX], [lightY]) the pool of light, which follows the finger.
 */
@Stable
class WispJelly internal constructor(private val scope: CoroutineScope) {
    val press = Animatable(0f)
    val glow = Animatable(0f)
    val dragX = Animatable(0f)
    val dragY = Animatable(0f)
    val lightX = Animatable(0f)
    val lightY = Animatable(0f)
    private var startX = 0f
    private var startY = 0f
    private var pressedAt = 0L
    private var releaseJob: kotlinx.coroutines.Job? = null
    private var moveJob: kotlinx.coroutines.Job? = null

    /** True while the press swell or drag lean is deforming the control's graphicsLayer (including underdamped bounce overshoot). */
    val isDeformed: Boolean
        get() = abs(press.value) > 0.0005f || abs(dragX.value) > 0.05f || abs(dragY.value) > 0.05f ||
            press.isRunning || dragX.isRunning || dragY.isRunning

    /** Immediately snaps all press/drag/glow springs back to rest (used once the full-screen player covers the pill). */
    fun snapToRest() {
        releaseJob?.cancel()
        moveJob?.cancel()
        scope.launch {
            press.snapTo(0f)
            glow.snapTo(0f)
            dragX.snapTo(0f)
            dragY.snapTo(0f)
        }
    }

    fun down(at: Offset) {
        // Cancel any pending delayed release from a previous tap so rapid spam taps never fight each other.
        releaseJob?.cancel()
        releaseJob = null
        moveJob?.cancel()
        moveJob = null
        startX = at.x
        startY = at.y
        pressedAt = System.currentTimeMillis()
        scope.launch {
            if (glow.value < .02f) {
                lightX.snapTo(at.x)
                lightY.snapTo(at.y)
            } else {
                launch { lightX.animateTo(at.x, LightFollow) }
                launch { lightY.animateTo(at.y, LightFollow) }
            }
        }
        scope.launch { press.animateTo(1f, JellySpring) }
        scope.launch { glow.animateTo(1f, GlowIn) }
    }

    fun move(at: Offset) {
        releaseJob?.cancel()
        releaseJob = null
        moveJob?.cancel()
        val tx = at.x - startX
        val ty = at.y - startY
        // Track the finger 1:1 with a single lightweight job instead of spawning 4 spring coroutines per 120Hz touch sample.
        moveJob = scope.launch {
            dragX.snapTo(tx)
            dragY.snapTo(ty)
            lightX.snapTo(at.x)
            lightY.snapTo(at.y)
        }
    }

    fun release() {
        moveJob?.cancel()
        moveJob = null
        releaseJob?.cancel()
        val held = System.currentTimeMillis() - pressedAt
        releaseJob = scope.launch {
            if (held < MIN_HOLD_MS) delay(MIN_HOLD_MS - held)
            launch { press.animateTo(0f, JellySpring) }
            launch { glow.animateTo(0f, GlowOut) }
            launch { dragX.animateTo(0f, JellySpring) }
            launch { dragY.animateTo(0f, JellySpring) }
        }
    }
}

@Composable
fun rememberWispJelly(): WispJelly {
    val scope = rememberCoroutineScope()
    return remember(scope) { WispJelly(scope) }
}

/**
 * How much a control [w]×[h] px grows at the full press (its scale is 1 + press × this): [CONTROL_LIFT_DP] on its height, but no more than
 * [MAX_WIDE_EXPAND_DP] across a wide one. Shared with the player's morph, which grows its card out of the swollen mini player.
 */
internal fun jellySwellDelta(w: Float, h: Float, density: Float): Float =
    min(CONTROL_LIFT_DP * density / h.coerceAtLeast(1f), MAX_WIDE_EXPAND_DP * density / w.coerceAtLeast(1f))

/** The control's swell and lean (GlassJelly.deformControl): it grows, stretches towards a dragging finger, and leans a little with it. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.deform(jelly: WispJelly, density: Density) {
    val press = jelly.press.value
    val dx = jelly.dragX.value
    val dy = jelly.dragY.value
    if (press == 0f && dx == 0f && dy == 0f) {
        scaleX = 1f
        scaleY = 1f
        translationX = 0f
        translationY = 0f
        return
    }
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val scaleDelta = jellySwellDelta(w, h, density.density)
    val scale = 1f + press * scaleDelta
    val longest = max(w, h)
    val shortest = min(w, h)
    val angle = atan2(dy, dx)
    val stretch = scaleDelta
    scaleX = scale + stretch * abs(cos(angle) * dx / longest) * min(w / h, 1f)
    scaleY = scale + stretch * abs(sin(angle) * dy / longest) * min(h / w, 1f)
    translationX = shortest * tanh(DRAG_LEAN * dx / shortest)
    translationY = shortest * tanh(DRAG_LEAN * dy / shortest)
}

// ---- the touch ----

/**
 * The touch of a glass control: down starts the swell and the light, a move leans it, up lets it go and calls [onClick] when the finger
 * is still on the control. A touch a parent takes (a list that scrolls) lets it go quietly.
 */
@Composable
fun Modifier.wispGlassTouch(
    jelly: WispJelly,
    enabled: Boolean = true,
    onClick: () -> Unit,
    /** What the press feels like when it acts (null: nothing); a light tap for a plain button. */
    haptic: Haptic? = Haptic.Tap,
): Modifier {
    val view = androidx.compose.ui.platform.LocalView.current
    val feel = androidx.compose.runtime.rememberUpdatedState(haptic)
    return if (!enabled) this else this.pointerInput(jelly) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            jelly.down(down.position)
            var inside = true
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    jelly.release()
                    return@awaitEachGesture
                }
                if (change.changedToUpIgnoreConsumed()) {
                    jelly.release()
                    if (inside) {
                        change.consume()
                        feel.value?.let { view.haptic(it) }
                        onClick()
                    }
                    return@awaitEachGesture
                }
                if (change.isConsumed) {
                    jelly.release()
                    return@awaitEachGesture
                }
                val p = change.position
                inside = p.x in -TOUCH_MARGIN..(size.width + TOUCH_MARGIN) && p.y in -TOUCH_MARGIN..(size.height + TOUCH_MARGIN)
                jelly.move(p)
            }
        }
    }
}

private const val TOUCH_MARGIN = 24f

// ---- the glass ----

/** The repository's recipes for a control's face, dark and light (GlassRecipe.kt). */
private class Recipe(val saturation: Float, val black: Float, val white: Float, val rollOff: Float, val fillAlpha: Float)

private val ControlDark = Recipe(1.3f, .125f, 1.125f, .4f, 0f)
private val ControlLight = Recipe(1.2f, .4f, 1.03f, 0f, .2f)
private val ClearLens = Recipe(1f, .05f, 1f, 0f, .05f)

/**
 * The dark glass of the app: what is behind it comes through as 0.125 + [glassDim] times itself (black lifted to 32, white brought down to 121),
 * measured on iOS over a dark page, where the white words under its bars come out at 119, its grey ones at 79 and its black at 31. The repository's
 * dark recipe lifts black the same but lets white through at 179 to 185, as bright, nearly, as the words the glass carries.
 *
 * `adb shell setprop debug.wisp.glassdim 50` (percent of what comes through) to try another, `0` for the repository's recipe; then start the app again.
 */
private val glassDim: Float by lazy {
    runCatching {
        val properties = Class.forName("android.os.SystemProperties")
        (properties.getMethod("get", String::class.java, String::class.java).invoke(null, "debug.wisp.glassdim", "35") as String).toInt() / 100f
    }.getOrDefault(.35f)
}

// The colours are pushed less than in the repository's recipe: its 1.3 is on the colour as it comes in, while the light is now cut to a third.
private const val DARK_GLASS_SATURATION = .8f

private val AppDarkGlass: Recipe by lazy {
    if (glassDim <= 0f) ControlDark else Recipe(DARK_GLASS_SATURATION, .125f, .125f + glassDim.coerceAtMost(1f), 0f, 0f)
}

/** What a glass button shows where its backdrop has nothing recorded: the page's dark. */
private val GROUND = Color(0xFF1A1517)

private const val LIGHT_RADIUS_DP = 38f
private const val LIGHT_LIFT = .055f
private const val LIGHT_POOL = .07f
/** Full resolution: the shader draws the glass's edge itself (its rim, in the colours behind it), and a 1 px line drawn at 0.4x and enlarged is blurred. */
private const val WISP_GLASS_SCALE = 1f

/**
 * Draws this composable as the glass of the repository's control, over [backdrop]: the field of its rounded shape, the lens that bends what is
 * behind its edge, the face graded as the repository grades it, the lit rim, and (while [jelly] is pressed) the pool of light under the finger.
 *
 * [shape] must be a [CornerBasedShape]. Under the battery saver, and before Android 13 (the shader needs it), the flat [glassSurface] is drawn.
 */
@Composable
fun Modifier.wispGlass(
    shape: CornerBasedShape,
    jelly: WispJelly? = null,
    backdrop: Backdrop = LocalWispBackdrop.current ?: LocalAuraBackdrop.current,
    dark: Boolean = true,
    tint: Color? = null,
    tintAlpha: Float = 0f,
    /** No backdrop: a translucent fill ([flatFill]) the page shows through, and the rim and the light over it. For where nothing is recorded. */
    flat: Boolean = false,
    flatFill: Color = Color.Black.copy(alpha = 0.26f),
    /** Clear glass: what is behind it comes through as it is, a touch lifted (the lifted lens of a segmented switch). */
    clear: Boolean = false,
    /**
     * How far the colours part where the glass bends (as a prism): red is bent this share further than green, blue as much less. 0 (the
     * default) parts nothing and reads the backdrop once; above it, the bending rim reads it once a colour.
     */
    dispersion: Float = 0f,
    resolutionScale: Float = WISP_GLASS_SCALE,
): Modifier {
    if (LocalAuraBatterySaver.current || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this.glassSurface(shape)
    val density = LocalDensity.current
    val d = density.density
    // Filled ("flat") controls (e.g. active Radio toggle, primary Play circle) do not sample any backdrop:
    // render them directly at 100% native vector resolution instead of upscaling the 0.4x glass shader 2.5x,
    // keeping circular contours razor-sharp and eliminating a GPU shader pass.
    if (flat) {
        return this
            .then(if (jelly != null) Modifier.graphicsLayer { deform(jelly, density) } else Modifier)
            .clip(shape)
            .drawWithCache {
                val lightRadiusPx = (LIGHT_RADIUS_DP * d).coerceAtLeast(1f)
                val poolBrush = Brush.radialGradient(
                    colors = listOf(Color.White, Color.Transparent),
                    center = Offset.Zero,
                    radius = lightRadiusPx,
                )
                onDrawBehind {
                    drawRect(flatFill)
                    val glow = jelly?.glow?.value?.coerceIn(0f, 1f) ?: 0f
                    if (glow > 0.001f) {
                        val lx = jelly?.lightX?.value ?: (size.width * 0.5f)
                        val ly = jelly?.lightY?.value ?: (size.height * 0.5f)
                        drawRect(Color.White.copy(alpha = (LIGHT_LIFT * glow).coerceIn(0f, 1f)))
                        translate(lx, ly) {
                            drawCircle(
                                brush = poolBrush,
                                radius = lightRadiusPx,
                                center = Offset.Zero,
                                alpha = (LIGHT_POOL * glow).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
    }
    // The repository's 1 dp blur is a no-op over the background's mesh, which is drawn at a quarter of the screen's size and enlarged: it is
    // smoother than that blur already (measured with the background held still: at most 2 levels of 255 apart, on the buttons' pixels). Over it,
    // the pass is left out (1.3 to 1.5 ms of a frame less on Home and an album page, on the Mali-G57); over anything with detail
    // (the player's cover) it is kept.
    val softBlur = backdrop !== LocalMeshBackdrop.current
    val light = LocalGlassLight.current
    // The glass backdrop + AGSL shader, at full resolution unless the caller asks for less.
    // Instead of chaining a separate RenderEffect blur (2 extra FBO passes H+V per glass surface per frame),
    // the ~1 dp frosted softening runs inline as a 4-tap bilinear Kawase sample inside WispGlassShader (0 extra FBOs).
    // The edge is the shader's own: a rim that takes the colours behind it, lit from where the phone's tilt puts the light (GlassLight).
    val scale = resolutionScale.coerceIn(0.25f, 1f)
    val sd = d * scale
    val shapeProvider = remember(shape) { { shape } }
    val frozenProvider = remember(jelly) { if (jelly != null) ({ jelly.isDeformed }) else null }
    val lightAngle = light.angle
    val effectsBlock: com.ikko.aura.ui.components.backdrop.BackdropEffectScope.() -> Unit = remember(
        shape, scale, sd, clear, dark, tint, tintAlpha, dispersion, softBlur, lightAngle,
    ) {
        val recipe = if (clear) ClearLens else if (dark) AppDarkGlass else ControlLight
        val lightDirX = kotlin.math.sin(lightAngle)
        val lightDirY = -kotlin.math.cos(lightAngle)
        val keyThreshold = if (dark) .2588f else -.2756f
        val rimAlpha = if (dark) 1f else .55f
        val tintR = tint?.red ?: .042f
        val tintG = tint?.green ?: .042f
        val tintB = tint?.blue ?: .042f
        val softBlurF = if (softBlur) 1f else 0f
        {
            val w = size.width
            val h = size.height
            val fullSize = androidx.compose.ui.geometry.Size(w / scale, h / scale)
            val radius = min(shape.topStart.toPx(fullSize, density) * scale, min(w, h) / 2f)
            val extent = min(w, h) / sd
            val innerHeight = min(extent * .25f, 20f) * sd
            val innerAmount = min(extent * .5f, 60f) * sd
            val outerHeight = max(16f, extent * .2f) * sd
            val outerAmount = max(16f, extent * .25f) * sd
            runtimeShaderEffect("WispGlass", WispGlassShader, "content") {
                setFloatUniform("nodeOrigin", -padding, -padding)
                setFloatUniform("sampleExtent", w + 2f * padding, h + 2f * padding)
                setFloatUniform("density", sd)
                setFloatUniform("center", w / 2f, h / 2f)
                setFloatUniform("halfSize", w / 2f, h / 2f)
                setFloatUniform("cornerRadii", radius, radius)
                setFloatUniform("face", recipe.saturation, recipe.black, recipe.white, recipe.rollOff)
                setFloatUniform("faceFill", 1f, 1f, 1f, recipe.fillAlpha)
                setFloatUniform("tint", tintR, tintG, tintB, tintAlpha)
                setFloatUniform("lensHeight", innerHeight)
                setFloatUniform("lensAmount", -innerAmount)
                setFloatUniform("outerHeight", outerHeight)
                setFloatUniform("outerAmount", -outerAmount)
                setFloatUniform("keyThreshold", keyThreshold)
                setFloatUniform("highlightAlpha", 1f)
                setFloatUniform("lightDir", lightDirX, lightDirY)
                setFloatUniform("rimAlpha", rimAlpha)
                setFloatUniform("dispersion", dispersion)
                setFloatUniform("softBlur", softBlurF)
                setFloatUniform("ground", GROUND.red, GROUND.green, GROUND.blue, 1f)
            }
        }
    }
    return this
        .then(if (jelly != null) Modifier.graphicsLayer { deform(jelly, density) } else Modifier)
        .drawBackdrop(
            backdrop = backdrop,
            shape = shapeProvider,
            backdropScale = scale,
            positionFrozenProvider = frozenProvider,
            effects = effectsBlock,
            // Press light is drawn in a separate lightweight overlay modifier below so jelly.glow
            // animations never invalidate DrawBackdropNode.draw() on every frame.
            onDrawSurface = null,
            highlight = null,
            shadow = null,
            // The shader draws its own antialiased edge (its coverage of the shape) and nothing else is drawn with it: the clip needs no
            // offscreen layer of its own, which was a second offscreen pass at every redraw of each button (30 a second over the background).
            isolate = false,
        )
        .then(
            if (jelly != null) {
                Modifier.drawWithCache {
                    val radiusPx = (LIGHT_RADIUS_DP * d).coerceAtLeast(1f)
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val clipPath = Path().apply {
                        addOutline(outline)
                    }
                    val poolBrush = Brush.radialGradient(
                        colors = listOf(Color.White, Color.Transparent),
                        center = Offset.Zero,
                        radius = radiusPx,
                    )
                    onDrawWithContent {
                        drawContent()
                        val glow = jelly.glow.value.coerceIn(0f, 1f)
                        if (glow > 0.001f) {
                            val lx = jelly.lightX.value
                            val ly = jelly.lightY.value
                            clipPath(clipPath) {
                                drawRect(Color.White.copy(alpha = (LIGHT_LIFT * glow).coerceIn(0f, 1f)))
                                translate(lx, ly) {
                                    drawCircle(
                                        brush = poolBrush,
                                        radius = radiusPx,
                                        center = Offset.Zero,
                                        alpha = (LIGHT_POOL * glow).coerceIn(0f, 1f),
                                    )
                                }
                            }
                        }
                    }
                }
            } else Modifier,
        )
        // No white line over the edge any more: the shader's rim is the edge, on every surface of this glass alike.
}

/**
 * A glass button: the glass of the repository, its swell and light, the touch, and the semantics of a button. Put the glyph inside it; give
 * it a size. [onClick] is called when the finger is let go on it.
 */
@Composable
fun Modifier.wispGlassButton(
    shape: CornerBasedShape,
    onClick: () -> Unit,
    enabled: Boolean = true,
    backdrop: Backdrop = LocalWispBackdrop.current ?: LocalAuraBackdrop.current,
    flat: Boolean = false,
    /** The face of a [flat] button (a filled one: the page's accent), under the lit rim and the light. */
    flatFill: Color = Color.Black.copy(alpha = 0.26f),
    /** Pure clear Liquid Glass with no dark dimming tint. */
    clear: Boolean = false,
    /** Optional adaptive tint (e.g. subtle darkening over bright/white covers). */
    tint: Color? = null,
    tintAlpha: Float = 0f,
    /** What a press feels like: a light tap, or the action's own (playback starting for a play button). */
    haptic: Haptic? = Haptic.Tap,
): Modifier {
    val jelly = rememberWispJelly()
    return this
        .semantics(mergeDescendants = true) {
            role = Role.Button
            onClick { if (enabled) { onClick(); true } else false }
        }
        .wispGlass(shape, jelly, backdrop, tint = tint, tintAlpha = tintAlpha, flat = flat, flatFill = flatFill, clear = clear)
        .wispGlassTouch(jelly, enabled, onClick, haptic)
}

// ---- the shader: GlassShaders.kt of the repository, for a lone control (no second shape to merge into, no smoothed field) ----

private const val SdfFunctions = """
float2 nativeGlassSafeNormal(float2 v) {
    return v / max(length(v), 0.000001);
}
float3 nativeGlassRoundedField(float2 point, float2 halfExtent, float2 radii, float normalMix) {
    if (min(abs(radii.x), abs(radii.y)) <= 0.000001) {
        float2 edge = abs(point) - halfExtent;
        float2 signs = float2(point.x < 0.0 ? -1.0 : 1.0, point.y < 0.0 ? -1.0 : 1.0);
        float2 normal = signs * (edge.x > edge.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
        float2 oval = nativeGlassSafeNormal(float2(point.x, point.y * halfExtent.x / max(halfExtent.y, 0.000001)));
        return float3(max(edge.x, edge.y), nativeGlassSafeNormal(mix(normal, oval, normalMix)));
    }
    float2 r = max(abs(radii), float2(0.001));
    float radius = min(r.x, r.y);
    float2 inverseAxis = radius / r;
    float2 local = point * inverseAxis;
    float2 extent = halfExtent * inverseAxis;
    float expandedRadius = radius * 1.5286649465560913;
    float2 curvature = clamp(2.8915570351735034 -
        1.4457785175867517 * (extent * 2.0) / expandedRadius, 0.0, 1.0);
    float baseRadius = mix(expandedRadius, radius, max(curvature.x, curvature.y));
    float2 edge = abs(local) - extent;
    float2 circle = edge + baseRadius;
    float interior = min(max(circle.x, circle.y), 0.0);
    float2 z = max((edge + expandedRadius) / expandedRadius, 0.0);
    float largest = max(z.x, z.y);
    float t = largest > 0.0 ? clamp(min(z.x, z.y) / largest, 0.0, 1.0) : 0.0;
    float d = length(z);
    float polynomial = ((((-0.926054 * t + 3.15601) * t - 3.64122) * t +
        1.26803) * t + 0.268531) * t * t;
    float raw = d + 1.0 - 1.0 / (1.0 - polynomial * clamp(d, 0.0, 1.0));
    float alternate = 0.3458344340324402 +
        0.6541655659675598 * length(max(1.5286649465560913 * z - 0.528665, 0.0));
    float weight = clamp((z.y > z.x ? 1.0 : -1.0) * (t - 1.0) + 0.5, 0.0, 1.0);
    float corrected = mix(mix(raw, alternate, curvature.x), mix(raw, alternate, curvature.y), weight);
    float distance = interior + expandedRadius * (corrected - 1.0);
    float2 positiveNormal = nativeGlassSafeNormal(max(circle, 0.0));
    if (positiveNormal.x + positiveNormal.y <= 0.0)
        positiveNormal = circle.x > circle.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
    float2 normal = positiveNormal * float2(local.x < 0.0 ? -1.0 : 1.0, local.y < 0.0 ? -1.0 : 1.0);
    float2 oval = nativeGlassSafeNormal(float2(local.x, local.y * extent.x / max(extent.y, 0.000001)));
    normal = nativeGlassSafeNormal(mix(normal, oval, normalMix));
    return float3(distance, normal * inverseAxis);
}
uniform float2 center;
uniform float2 halfSize;
uniform float2 cornerRadii;
float3 liquidFieldGradient(float2 point) {
    return nativeGlassRoundedField(point - center, halfSize, cornerRadii, 0.5);
}
"""

private const val EdgeFunctions = """
float nativeGaussianTail(float value) {
    float x = clamp(value, -2.0, 2.0);
    float q = x * x;
    return (((0.00295448 * q - 0.03445430) * q + 0.168213) * q - 0.560546) * x + 0.5;
}
float nativeHighlightStrip(float depth, float height, float curvature, float aa) {
    float u = clamp(depth / max(height, 0.000001), 0.0, 1.0);
    float profile = mix(u < 1.0 ? 1.0 : 0.0, 1.0 - u, curvature);
    return profile * clamp(depth / aa + 0.5, 0.0, 1.0)
        * clamp((height - depth) / aa + 0.5, 0.0, 1.0);
}
float nativeHighlightAngular(float alignment, float threshold) {
    return clamp((alignment - threshold) / max(1.0 - threshold, 0.000001), 0.0, 1.0);
}
float nativeHighlightBias(float coverage, float bias) {
    return coverage / max(1.0 + bias * (1.0 - coverage), 0.000001);
}
float nativeGlassShapeCoverage(float3 field) {
    float aa = max(abs(field.y) + abs(field.z), 0.0001);
    return clamp(.5 - field.x / aa, 0.0, 1.0);
}
float nativeGlassStrokeKeyFill(float3 field, float density, float threshold) {
    float aa = max(abs(field.y) + abs(field.z), .0001);
    float coverage = nativeGlassShapeCoverage(field);
    float height = .5333333333333333 * density;
    float strip = (1.0 - coverage) * clamp((height - field.x) / aa + .5, 0.0, 1.0);
    float key = strip * nativeHighlightAngular(field.y, threshold);
    float fill = strip * nativeHighlightAngular(-field.y, threshold);
    return nativeHighlightBias(key, .5) + nativeHighlightBias(fill, .5);
}
float nativeGlassRingCoverage(float shiftedDistance, float coverage, float density) {
    float a = shiftedDistance / (5.0 * density) * .7071067811865476;
    float b = (shiftedDistance + 4.0 * density) / (5.0 * density) * .7071067811865476;
    return clamp(nativeGaussianTail(a) - nativeGaussianTail(b), 0.0, 1.0) * .06 * coverage;
}
float nativeCasdfHighlightCoverage(float signedDistance, float2 gradient,
    float height, float2 dir, float curvature) {
    float depth = -signedDistance;
    if (depth < -5.0) return 0.0;
    float2 normal = normalize(gradient);
    float aa = max(abs(normal.x) + abs(normal.y), 0.0001);
    float alignment = dot(normal, dir);
    float direct = nativeHighlightStrip(depth, height, curvature, aa);
    float diffuse = nativeHighlightStrip(depth, height * 8.0, 1.0, aa);
    // Compile-time constants for cos(80 deg) and cos(52 deg) — zero per-pixel trig.
    const float spread = 0.17364818;
    const float diffuseSpread = 0.61566148;
    float key = direct * nativeHighlightAngular(alignment, spread);
    float fill = direct * nativeHighlightAngular(-alignment, spread);
    float diffuseKey = diffuse * nativeHighlightAngular(alignment, diffuseSpread);
    float diffuseFill = diffuse * nativeHighlightAngular(-alignment, diffuseSpread);
    return key + fill + nativeHighlightBias(diffuseKey, 11.333333333333334)
        + nativeHighlightBias(diffuseFill, 11.333333333333334);
}
"""

internal const val WispGlassShader = """
uniform shader content;
uniform float2 nodeOrigin;
uniform float2 sampleExtent;
uniform float density;
uniform float lensHeight;
uniform float lensAmount;
uniform float outerHeight;
uniform float outerAmount;
uniform float4 face;
uniform float4 faceFill;
uniform float4 tint;
uniform float keyThreshold;
uniform float highlightAlpha;
uniform float2 lightDir;
uniform float rimAlpha;
uniform float4 ground;
// How far the colours part where the glass bends: red bent this share further, blue as much less. 0: one read.
uniform float dispersion;
// 1.0 when sampling detailed page content: inline 4-tap Kawase softening (exact ~1 dp frosted blur, 0 extra FBO passes).
uniform float softBlur;
""" + SdfFunctions + EdgeFunctions + """
float glassDisplacement(float signedDistance, float inverseHeight, float signedAmount) {
    float u = clamp(-signedDistance * inverseHeight, 0.0, 1.0);
    return signedAmount * (1.0 - clamp(sqrt(u * (2.0 - u)), 0.0, 1.0));
}
half3 glassSample(float2 coord) {
    float2 lo = float2(0.5);
    float2 hi = sampleExtent - float2(0.5);
    half4 color;
    if (softBlur > 0.5) {
        float2 o = float2(0.75);
        color = (content.eval(clamp(coord + float2(-o.x, -o.y), lo, hi))
               + content.eval(clamp(coord + float2( o.x, -o.y), lo, hi))
               + content.eval(clamp(coord + float2(-o.x,  o.y), lo, hi))
               + content.eval(clamp(coord + float2( o.x,  o.y), lo, hi))) * half(0.25);
    } else {
        color = content.eval(clamp(coord, lo, hi));
    }
    // Un-premultiplied in full precision (a tiny alpha would flush to nought in half), then kept in half.
    float a = clamp(float(color.a), 0.0, 1.0);
    return half3(mix(ground.rgb, float3(color.rgb) / max(a, 0.000001), a));
}
// What the bend shows at coord, moved by offset: as a prism parts it, each colour bent its own way (red furthest), when it does.
half3 bentSample(float2 coord, float2 offset) {
    if (dispersion <= 0.0) return glassSample(coord + offset);
    return half3(
        glassSample(coord + offset * (1.0 + dispersion)).r,
        glassSample(coord + offset).g,
        glassSample(coord + offset * (1.0 - dispersion)).b);
}
// The colour of the glass is worked out in half precision (twice the rate on a Mali GPU, and half the registers): colours in 0..1.5 lose
// nothing at the 8 bits a pixel keeps. Positions and distances stay in full precision.
half3 glassFace(half3 sampled) {
    half4 f = half4(face);
    half3 color = sampled;
    half luminance = dot(color, half3(.2126, .7152, .0722));
    if (f.w > 0.0) {
        half gain = clamp(1.0 - luminance * f.w, 0.0, 1.0);
        color = mix(half3(luminance * gain), color * gain, 1.0 + .3 * (1.0 - gain));
        luminance = dot(color, half3(.2126, .7152, .0722));
    }
    color = (luminance * (f.z - f.y) + f.y) + (color - luminance) * f.x;
    color = mix(color, half3(faceFill.rgb), half(faceFill.a));
    return mix(color, half3(tint.rgb), half(tint.a));
}
half3 glassVibrant(half3 c) {
    return half3(
        dot(half3(1.1201999187, -.1894000024, -.0189999994), c),
        dot(half3(-.0562999994, .9870999455, -.0190999992), c),
        dot(half3(-.0562999994, -.1893000007, 1.1574000120), c)) + half(.1471000016);
}
half4 main(float2 coord) {
    float2 p = coord + nodeOrigin;
    float3 field = liquidFieldGradient(p);
    float depth = -field.x;
    bool drawShaderEdge = highlightAlpha > 0.0 || rimAlpha > 0.0;
    float coverage = drawShaderEdge ? nativeGlassShapeCoverage(field) : 1.0;
    float key = (drawShaderEdge && depth < 2.0) ? nativeGlassStrokeKeyFill(field, density, keyThreshold) : 0.0;
    float ring = 0.0;
    if (drawShaderEdge && depth < 16.0 * density && p.y < center.y + 8.0 * density) {
        float shifted = liquidFieldGradient(p - float2(0.0, 8.0 * density)).x;
        ring = nativeGlassRingCoverage(shifted, coverage, density);
    }
    if (coverage <= 0.0 && key <= .000001) return half4(0.0);

    bool useLens = coverage > 0.0 && lensHeight > 0.0 && depth < lensHeight;
    half3 original = half3(0.0);
    bool haveOriginal = false;
    half3 filtered;
    if (useLens) {
        filtered = bentSample(coord, glassDisplacement(field.x, 1.0 / lensHeight, lensAmount) * field.yz);
    } else {
        original = glassSample(coord);
        haveOriginal = true;
        filtered = original;
    }
    if (coverage > 0.0) {
        float weight = clamp((field.x + density) / density, 0.0, 1.0) * .6;
        if (outerHeight > 0.0 && weight > 0.0) {
            half3 outer = bentSample(coord, glassDisplacement(field.x, 1.0 / outerHeight, outerAmount) * field.yz);
            filtered = mix(filtered, outer, weight);
        }
    }

    half4 covered = half4(glassFace(filtered), 1.0) * coverage;
    if (ring > 0.0) {
        covered.rgb *= 1.0 - ring;
        covered.a = covered.a * (1.0 - ring) + ring;
    }

    if (key > .000001 && covered.a < 1.0) {
        if (!haveOriginal) { original = glassSample(coord); haveOriginal = true; }
        half3 corrected = min(glassFace(original), original);
        covered.rgb += (1.0 - covered.a) * mix(original, corrected, key);
        covered.a = mix(covered.a, 1.0, key);
    }

    float mask = 0.0;
    if (drawShaderEdge && depth < 9.0 * density) {
        float aa = max(abs(field.y) + abs(field.z), .0001);
        float strip = nativeHighlightStrip(depth, density, .75, aa);
        float directional = nativeCasdfHighlightCoverage(field.x, field.yz, density, lightDir, .75) * highlightAlpha;
        mask = clamp(max(directional, strip * rimAlpha), 0.0, 1.0);
    }
    if (mask > 0.0) {
        if (!haveOriginal && covered.a < 1.0) { original = glassSample(coord); }
        half3 actual = covered.rgb + (1.0 - covered.a) * original;
        half3 light = clamp(glassVibrant(actual), half3(-.75), half3(1.2));
        covered = half4(light * mask + covered.rgb * (1.0 - mask), mask + covered.a * (1.0 - mask));
    }
    return covered;
}
"""
