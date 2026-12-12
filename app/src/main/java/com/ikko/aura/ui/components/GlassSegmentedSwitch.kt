package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.rememberCombinedBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.ikko.aura.ui.screens.album.rememberAlbumButtonColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

/**
 * A segmented switch of the app's glass, as iOS 26's, measured frame by frame on a 60 fps recording of one:
 *
 *  - the touch swells the whole capsule by about 6 % in 3 to 4 frames, and lights it; let go, it springs back with a bounce;
 *  - at once the pill lifts into a lens of clear glass, 0.44 of its height taller (it hangs past the capsule above and below), over-
 *    shooting a little as it rises; it heads for the touched side, stretched along its way by its speed;
 *  - let go, it travels on (some 320 ms for the whole way), and drops as it arrives: it shrinks into the pill, a little past it and
 *    back, and the pill's colour comes back under it;
 *  - held, it stays up and follows the finger; let go, it lands on the side nearest to it.
 *
 * The pill is in the album buttons' colours. Its sides share the width ([equalWidths]) or are each as wide as their label; a side that is
 * not [enabled] is dimmed and takes no touch. [backdrop] is what the capsule's glass reads.
 */
@Composable
fun GlassSegmentedSwitch(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    height: Dp,
    modifier: Modifier = Modifier,
    enabled: (Int) -> Boolean = { true },
    equalWidths: Boolean = true,
    backdrop: Backdrop = LocalWispBackdrop.current ?: LocalAuraBackdrop.current,
) {
    val u = designUnit()
    val density = LocalDensity.current
    val colors = rememberAlbumButtonColors()
    val count = labels.size
    val coroutines = rememberCoroutineScope()
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val segmentHaptics = rememberHaptics()
    val currentEnabled by rememberUpdatedState(enabled)
    // Where the pill is, in sides (0 to count - 1); how lifted it is (0 the pill, 1 the lens; under 0 as it lands, the pill bulging); how
    // swollen the capsule is under the finger.
    val x = remember { Animatable(selected.toFloat()) }
    val lift = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    var landJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(selected) { if (!holding) x.animateTo(selected.toFloat(), SEGMENT_TRAVEL) }
    // Where each side is in the capsule, as laid out (read where the pieces are placed, so a change places them again).
    val lefts = remember(count) { Array(count) { mutableFloatStateOf(0f) } }
    val widths = remember(count) { Array(count) { mutableFloatStateOf(0f) } }
    // What the capsule draws, recorded while the lens is up so that it can bend it; with the ground under it, for where it hangs past.
    val capsule = rememberLayerBackdrop()
    val underLens = rememberCombinedBackdrop(backdrop, capsule)
    val lensUp = { lift.value > 0.001f }
    val lifted by remember { derivedStateOf(lensUp) }
    val insetPx = with(density) { (u * 7f).toPx() }
    val unselected = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f))
    val ink = colors.primaryInk
    // The pill fades as the lens lifts, gone half way up: the lens stands in its place. The lens shows from the first of its rise.
    val pillAlpha = { (1f - lift.value / 0.5f).coerceIn(0f, 1f) }
    val lensAlpha = { (lift.value / 0.3f).coerceIn(0f, 1f) }
    // Stretched by its speed along its way (sides a second), a little thinner for it.
    val stretch = { (abs(x.velocity) * 0.07f).coerceAtMost(0.45f) * lift.value.coerceIn(0f, 1f) }

    /** The left and the width of the pill at [at] sides along: between two sides, in between them. */
    fun span(at: Float): Pair<Float, Float> {
        if (count == 1) return lefts[0].floatValue to widths[0].floatValue
        val i = floor(at).toInt().coerceIn(0, count - 2)
        val f = at - i
        val l = lefts[i].floatValue + (lefts[i + 1].floatValue - lefts[i].floatValue) * f
        val w = widths[i].floatValue + (widths[i + 1].floatValue - widths[i].floatValue) * f
        return l to w
    }

    /** The side under [px], or the nearest. */
    fun sideAt(px: Float): Int = (0 until count).minByOrNull {
        val l = lefts[it].floatValue
        val r = l + widths[it].floatValue
        if (px < l) l - px else if (px > r) px - r else 0f
    } ?: 0

    /** Where [px] is in sides, from the sides' centres. */
    fun sidesAt(px: Float): Float {
        val centre = { i: Int -> lefts[i].floatValue + widths[i].floatValue / 2f }
        if (count == 1 || px <= centre(0)) return 0f
        for (i in 0 until count - 1) {
            val a = centre(i)
            val b = centre(i + 1)
            if (px <= b) return i + (px - a) / (b - a).coerceAtLeast(1f)
        }
        return (count - 1).toFloat()
    }

    /** Lets the lens down once it has nearly arrived (a tap: it travels lifted), with the bounce of its landing. */
    fun land(to: Int) {
        landJob?.cancel()
        landJob = coroutines.launch {
            val started = System.currentTimeMillis()
            while (abs(x.value - to) > 0.18f && System.currentTimeMillis() - started < 260L) withFrameNanos { }
            if (!holding) lift.animateTo(0f, SEGMENT_LAND)
        }
    }

    /** Places a side-wide piece (the pill, the lens) where the pill is, sized [scaleX] and [scaleY] times it about its centre. */
    fun Modifier.piece(scaleX: () -> Float, scaleY: () -> Float, alpha: () -> Float): Modifier = this.layout { measurable, constraints ->
        // Sized by its measure, not by a scale: a scaled layer would enlarge what a lens reads behind it along with it.
        val (left, width) = span(x.value)
        val pillHeight = (constraints.maxHeight - 2 * insetPx).coerceAtLeast(0f)
        val w = width * scaleX().coerceAtLeast(0f)
        val h = pillHeight * scaleY().coerceAtLeast(0f)
        val placeable = measurable.measure(Constraints.fixed(w.toInt().coerceAtLeast(0), h.toInt().coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                translationX = left - (w - width) / 2f
                translationY = insetPx - (h - pillHeight) / 2f
                this.alpha = if (width > 0f) alpha().coerceIn(0f, 1f) else 0f
            }
        }
    }

    Box(
        modifier
            .height(height)
            .pointerInput(count) {
                val slop = viewConfiguration.touchSlop
                val dragStart = 6.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pressed = sideAt(down.position.x)
                    if (!currentEnabled(pressed)) return@awaitEachGesture
                    landJob?.cancel()
                    holding = true
                    coroutines.launch { swell.animateTo(1f, SEGMENT_SWELL) }
                    coroutines.launch { lift.animateTo(1f, SEGMENT_LIFT) }
                    coroutines.launch { x.animateTo(pressed.toFloat(), SEGMENT_TRAVEL) }
                    val anchor = lefts[pressed].floatValue + widths[pressed].floatValue / 2f
                    var dragging = false
                    var chosen: Int? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) {
                            chosen = if (dragging) kotlin.math.round(x.targetValue).toInt().coerceIn(0, count - 1) else pressed
                            break
                        }
                        if (change.isConsumed) break
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!dragging) {
                            if (abs(dx) > dragStart && abs(dx) > abs(dy)) dragging = true
                            // Up or down first: the page scrolls, and the pill goes back.
                            else if (abs(dy) > slop) break
                        }
                        if (dragging) {
                            change.consume()
                            val to = sidesAt(anchor + dx)
                            coroutines.launch { x.animateTo(to, SEGMENT_DRAG) }
                        }
                    }
                    holding = false
                    val cur = currentSelected
                    val to = chosen?.takeIf { currentEnabled(it) } ?: cur
                    coroutines.launch { swell.animateTo(0f, SEGMENT_UNSWELL) }
                    coroutines.launch { x.animateTo(to.toFloat(), SEGMENT_TRAVEL) }
                    land(to)
                    if (to != cur) {
                        segmentHaptics.perform(Haptic.Segment)
                        currentOnSelect(to)
                    }
                }
            },
    ) {
        Box(
            (if (equalWidths) Modifier.fillMaxSize() else Modifier.fillMaxHeight())
                // Recorded as drawn, swollen: what the lens reads lies where it shows.
                .layerBackdrop(capsule, enabledProvider = lensUp)
                .graphicsLayer {
                    val s = 1f + 0.06f * swell.value
                    scaleX = s
                    scaleY = s
                }
                .wispGlass(CircleShape, backdrop = backdrop, resolutionScale = 0.70f)
                .clip(CircleShape),
        ) {
            // The capsule lights up under the finger.
            Box(Modifier.matchParentSize().graphicsLayer { alpha = 0.10f * swell.value.coerceIn(0f, 1.2f) }.background(Color.White))
            // The pill, 7 px in from the rim; landing, it bulges a little past its size and back.
            Box(
                Modifier
                    .matchParentSize()
                    .piece(
                        scaleX = { 1f - 0.3f * lift.value.coerceAtMost(0f) },
                        scaleY = { 1f - 0.3f * lift.value.coerceAtMost(0f) },
                        alpha = pillAlpha,
                    )
                    .clip(CircleShape)
                    .background(colors.primaryFill),
            )
            Row((if (equalWidths) Modifier.fillMaxWidth() else Modifier).fillMaxHeight().padding(u * 7f)) {
                val style = androidx.compose.material3.LocalTextStyle.current.merge(
                    TextStyle(fontSize = designSp(34f), fontWeight = FontWeight.SemiBold),
                )
                labels.forEachIndexed { index, label ->
                    Box(
                        Modifier
                            .onPlaced {
                                // Where the side is in the capsule, its margins with it: the row is 7 px in.
                                lefts[index].floatValue = insetPx + it.positionInParent().x
                                widths[index].floatValue = it.size.width.toFloat()
                            }
                            .then(if (equalWidths) Modifier.weight(1f) else Modifier)
                            .fillMaxHeight()
                            .alpha(if (enabled(index)) 1f else 0.3f)
                            .padding(horizontal = if (equalWidths) 0.dp else u * 30f),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Dark where the pill covers it, as much as it covers it; bright white under the lens.
                        BasicText(
                            label,
                            style = style,
                            maxLines = 1,
                            color = {
                                val over = (1f - abs(x.value - index)).coerceIn(0f, 1f)
                                lerp(lerp(unselected, Color.White, over * lensAlpha()), ink, over * pillAlpha())
                            },
                        )
                    }
                }
            }
        }
        if (lifted) {
            // The lens: clear glass over the capsule, a little lit, bending its labels at its rim. It grows by what iOS's grows by for its
            // height (0.44 of it taller, and a third of the pill wider: the iOS pill is shorter), stretched by its speed.
            Box(
                Modifier
                    .matchParentSize()
                    .piece(
                        scaleX = { 1f + 0.3f * lift.value + stretch() },
                        scaleY = { 1f + 0.44f * lift.value - 0.3f * stretch() },
                        alpha = lensAlpha,
                    )
                    .wispGlass(CircleShape, backdrop = underLens, clear = true, tint = Color.White, tintAlpha = 0.10f, dispersion = LENS_DISPERSION),
            )
        }
    }
}

// The springs, from the recording: the capsule's swell (full in 3 to 4 frames) and its bouncy return; the lens's rise, overshooting a
// little; its travel (some 320 ms over the whole way, a touch of bounce); under the finger, a quick follow; and its landing, which bulges
// the pill past its size and back.
// How far the lens parts the colours at its rim, as iOS's does (glisse measured 2 to 3 px between them, red furthest out): red is bent
// 6 % further than green, blue 6 % less, some 3 px apart each way at the very rim of the lifted lens.
private const val LENS_DISPERSION = 0.06f

private val SEGMENT_SWELL = spring<Float>(dampingRatio = 0.9f, stiffness = 2500f)
private val SEGMENT_UNSWELL = spring<Float>(dampingRatio = 0.4f, stiffness = 350f)
private val SEGMENT_LIFT = spring<Float>(dampingRatio = 0.55f, stiffness = 600f)
private val SEGMENT_TRAVEL = spring<Float>(dampingRatio = 0.72f, stiffness = 300f)
private val SEGMENT_DRAG = spring<Float>(dampingRatio = 0.8f, stiffness = 1500f)
private val SEGMENT_LAND = spring<Float>(dampingRatio = 0.45f, stiffness = 260f)
