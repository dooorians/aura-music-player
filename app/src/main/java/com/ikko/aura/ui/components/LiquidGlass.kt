/*
 * Integration glue for the vendored Kyant0/backdrop renderer in
 * [com.ikko.aura.ui.components.backdrop], adapted from BitChord's own
 * `LiquidGlass.kt` (which in turn adapted Echo-Music's GlassEffectConfig).
 * The effect chain and its constants are BitChord's, so the player's panels
 * read as the same material.
 */
package com.ikko.aura.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.backdrops.emptyBackdrop
import com.ikko.aura.ui.components.backdrop.drawBackdrop
import com.ikko.aura.ui.components.backdrop.effects.blur
import com.ikko.aura.ui.components.backdrop.effects.colorControls
import com.ikko.aura.ui.components.backdrop.effects.lens
import com.ikko.aura.ui.components.backdrop.effects.effect
import com.ikko.aura.ui.components.backdrop.highlight.Highlight
import com.ikko.aura.ui.components.backdrop.shadow.Shadow
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalAuraBatterySaver

/**
 * What a liquid-glass surface samples. In Aura this is the blurred album-art backdrop only, not
 * the whole page: the player's panels sit directly on it and nothing else, so recording just the
 * backdrop keeps a glass surface from sampling a layer it is itself inside of — the feedback that
 * shows up as smearing when a glass panel overlaps another one.
 */
val LocalAuraBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

/** Apple-matched defaults, carried over from BitChord unchanged. */
private const val VIBRANCY = 1f
private const val BLUR_RADIUS_DP = 8f
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.5f
private const val LENS_MAX_DP = 48f
internal const val SURFACE_OPACITY = 0.4f

/**
 * Fraction of full resolution the backdrop is recorded and processed at — nine times fewer pixels
 * through the colour matrix, the blur and the lens shader. The blur is what hides the upscale.
 */
private const val GLASS_RESOLUTION_SCALE = 0.33f

private val GLASS_EDGE_WIDTH = 0.5.dp

/** The dark tint the glass is filled with, matching the near-black the rest of the app sits on. */
internal val GlassSurfaceTint = Color(0xFF121212)

/**
 * Draws this composable as a liquid-glass surface over [LocalAuraBackdrop]: saturation lift, blur,
 * then a lens refraction with depth and chromatic aberration at the rim, finished with a tint and
 * the specular [Highlight] that gives the edge its lit look.
 *
 * [tint] paints the surface itself. Left at its default the panel is neutral dark glass; giving it
 * a colour is how the play button gets its wash without losing the refraction underneath.
 *
 * Under the battery saver the surface is filled flat instead — the same promise that setting makes
 * everywhere else in the app, and the only version that costs nothing per frame.
 *
 * [shape] must be a [CornerBasedShape]: the lens shader needs corner radii and throws without them.
 */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    tint: Color = GlassSurfaceTint,
    tintAlpha: Float = SURFACE_OPACITY,
    blurRadiusDp: Float = BLUR_RADIUS_DP,
    dropShadow: Boolean = true,
    edge: Boolean = true,
    /** 1 for a surface of the usual size; less for a small one, where the full lens would bend the whole of it. */
    lensScale: Float = 1f,
    /** False for glass that must not change the colours behind it (the mini player's: it shows them as they are). */
    vibrant: Boolean = true,
    /** The menus' frost (BitChord's): the backdrop saturated and blurred wide under a light veil, no lens. */
    frost: Boolean = false,
): Modifier {
    if (LocalAuraBatterySaver.current) {
        return background(tint.copy(alpha = 0.55f), shape).let {
            if (edge) it.border(GLASS_EDGE_WIDTH, AuraColors.GlassBorder, shape) else it
        }
    }
    if (frost && com.ikko.aura.ui.wispmenu.render.FrostStill.enabled) return frostedGlass(shape)
    val backdrop = LocalAuraBackdrop.current
    val density = LocalDensity.current
    // Pre-multiplied by the resolution scale: the effects run on the downscaled recording, so a
    // radius in screen pixels would come out three times too wide once it is upscaled back.
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * GLASS_RESOLUTION_SCALE
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP * lensScale).dp.toPx() } * GLASS_RESOLUTION_SCALE
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP * lensScale).dp.toPx() } * GLASS_RESOLUTION_SCALE

    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            if (vibrant) colorControls(saturation = 1f + 0.5f * VIBRANCY)
            blur(blurPx)
            if (lensScale > 0f) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = false,
                    chromaticAberration = false,
                )
            }
        },
        highlight = if (edge) ({ Highlight.Default }) else null,
        shadow = if (dropShadow) ({ Shadow.Default }) else null,
        onDrawSurface = { drawRect(color = tint.copy(alpha = tintAlpha), size = size) },
        backdropScale = GLASS_RESOLUTION_SCALE,
    )
}

/** The frost's veil is the menus' own colour (FrostStill.veil is its strength), and the backdrop is sampled at a quarter, as BitChord's menu does. */
private val FrostCharcoal = Color(0xFF1C1C1E)
private const val FROST_SCALE = 0.25f

/**
 * The surface frosted as the menus are: what is behind it with its colours pushed up (saturation 1.8) and blurred wide (24 dp), a veil of charcoal
 * (the menus' strength), and a hairline rim. No lens, no shader.
 */
@Composable
internal fun Modifier.frostedGlass(shape: CornerBasedShape, backdrop: com.ikko.aura.ui.components.backdrop.Backdrop = LocalAuraBackdrop.current): Modifier {
    val density = LocalDensity.current
    val blurPx = with(density) { 24.dp.toPx() } * FROST_SCALE
    val rimPx = with(density) { 0.5.dp.toPx() }
    val veil = com.ikko.aura.ui.wispmenu.render.FrostStill.veil
    val rim = rememberFrostRim()
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = 1.8f)
            blur(blurPx)
        },
        highlight = null,
        shadow = null,
        onDrawSurface = { drawRect(FrostCharcoal.copy(alpha = veil)) },
        onDrawFront = {
            val outline = shape.createOutline(size, layoutDirection, this)
            if (rim.value.alpha > 0f) drawOutline(outline, rim.value, style = androidx.compose.ui.graphics.drawscope.Stroke(width = rimPx * 2f))
        },
        backdropScale = FROST_SCALE,
        isolate = false,
    )
}

/**
 * A card of a page, frosted as the mini player and the search bar are: a veil over what is behind it, which shows through, and a hairline rim. No
 * picture of the background and no glass: the background is a field of soft gradients that a blur would not change, and the cards sit directly on it, so
 * it moves and changes its colours behind them by itself, at no cost. (A picture of it made for the cards, drawn in the page, made the page's whole
 * recorded layer again at every step of the drift: 6 ms a frame.)
 *
 * The veil is the menus' charcoal and, over it, one of the background's own colours with its saturation pushed up (as the frost does to what it
 * looks through): charcoal alone washed the colours out, and the cards hardly followed a change of cover. It changes as the background does.
 */
@Composable
fun Modifier.frostedCard(shape: CornerBasedShape): Modifier {
    if (LocalAuraBatterySaver.current) {
        return background(Color.White.copy(alpha = 0.10f), shape).border(GLASS_EDGE_WIDTH, Color.White.copy(alpha = 0.11f), shape)
    }
    val veil = com.ikko.aura.ui.wispmenu.render.FrostStill.veil
    val colours = rememberFrostColours()
    return this
        .clip(shape)
        .drawBehind {
            drawRect(FrostCharcoal.copy(alpha = veil))
            drawRect(colours.tint.value.copy(alpha = CARD_TINT_ALPHA))
            if (colours.rim.value.alpha > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), colours.rim.value, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
        }
}

/** How much of the background's colour the cards' veil carries, and how saturated it is (the frost's own is 1.8). */
private const val CARD_TINT_ALPHA = 0.30f
private const val CARD_TINT_SATURATION = 2.4f

/** A colour with its saturation multiplied (the luminance weights of Android's saturation matrix), kept in range. */
private fun saturatedColour(c: Color, amount: Float): Color {
    val l = 0.213f * c.red + 0.715f * c.green + 0.072f * c.blue
    return Color(
        (l + (c.red - l) * amount).coerceIn(0f, 1f),
        (l + (c.green - l) * amount).coerceIn(0f, 1f),
        (l + (c.blue - l) * amount).coerceIn(0f, 1f),
    )
}

/**
 * The colours the frosted surfaces take from the background: [tint], one of its colours with its saturation pushed up (the cards' veil carries it), and
 * [rim], the same hue lighter (their outline). The outline was white at a tenth: over a brown, a red or a blue it was a grey line of another material
 * than the surface it edged. Both change as the background does (see [BackgroundLook]).
 */
internal class FrostColours(val tint: androidx.compose.runtime.State<Color>, val rim: androidx.compose.runtime.State<Color>)

@Composable
internal fun rememberFrostColours(): FrostColours {
    // What the background is lit with, and its fade (see BackgroundLook): the surface changes colour as the background does, and not with the theme of the
    // page that was just left. Where there is no root to say (the player), the page's theme, else the track's.
    val look = com.ikko.aura.ui.theme.LocalBackgroundLook.current?.value
    val theme = look?.theme ?: com.ikko.aura.ui.theme.LocalPageTheme.current.value ?: com.ikko.aura.ui.theme.LocalNowPlayingTheme.current
    val targets = remember(theme) {
        val colourful = theme !== AlbumTheme.Neutral && theme.hue != null
        val tint = saturatedColour(meshColoursOf(theme.accent, theme.glows, colourful).second[2], CARD_TINT_SATURATION)
        tint to rimOf(tint)
    }
    val spec = tween<Color>(look?.fadeMs ?: MeshFade.TRACK)
    val tint = androidx.compose.animation.animateColorAsState(targets.first, spec, label = "frost-tint")
    val rim = androidx.compose.animation.animateColorAsState(targets.second, spec, label = "frost-rim")
    return remember { FrostColours(tint, rim) }
}

/** The outline colour alone, for what is drawn beside the frosted surfaces (the ring of a cover on a card). */
@Composable
fun rememberFrostRim(): androidx.compose.runtime.State<Color> = rememberFrostColours().rim

/** The tint's hue, lighter and with a limited saturation, and translucent: a line that is a light version of the surface it edges. None at all by default (see FrostStill.rim). */
private fun rimOf(tint: Color): Color {
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(tint.toArgb(), hsl)
    val lit = Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1].coerceIn(0.25f, 0.7f), RIM_LIGHTNESS)))
    return lit.copy(alpha = RIM_ALPHA * com.ikko.aura.ui.wispmenu.render.FrostStill.rim)
}

private const val RIM_LIGHTNESS = 0.64f
private const val RIM_ALPHA = 0.30f

/**
 * A liquid-glass panel with its content sitting *on* it rather than *inside* it. Always live glass:
 * there is no flat stand-in phase, because the player no longer slides — see AuraMotion.sheetEnter.
 *
 * [liquidGlass] is a draw modifier, so it shares a node with whatever it wraps — and a node
 * redraws as a whole. Anything animating inside the panel therefore re-ran the whole effect
 * chain (colour matrix, blur, lens shader) on every frame, even though the backdrop behind it had
 * not moved. Measured on the device over six track changes: 9.9% janky frames at p90 42ms with the
 * glass live, 3.9% at p90 17ms with it neutralised — because the artwork, the title, the lyric line
 * and the up-next row all animate at once, and each panel they sit in was recomputing its glass
 * ninety times a second for the duration.
 *
 * Splitting them means the glass is its own node with no content of its own. It redraws when the
 * backdrop changes or when the panel is resized — and not because a word inside it moved. The
 * result is pixel-identical; only what invalidates changed.
 *
 * The glass sizes itself to the panel, which the content decides, so callers put their padding on
 * [content] and their layout size on [modifier] exactly as before.
 */
@Composable
fun LiquidGlassPanel(
    shape: CornerBasedShape,
    modifier: Modifier = Modifier,
    tint: Color = GlassSurfaceTint,
    tintAlpha: Float = SURFACE_OPACITY,
    blurRadiusDp: Float = BLUR_RADIUS_DP,
    dropShadow: Boolean = true,
    edge: Boolean = true,
    lensScale: Float = 1f,
    contentAlignment: Alignment = Alignment.TopStart,
    vibrant: Boolean = true,
    frost: Boolean = false,
    /** The glass of the buttons (see wispGlass) over this panel's backdrop, in place of the liquid glass. */
    buttonGlass: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier, contentAlignment = contentAlignment) {
        Spacer(
            Modifier
                .matchParentSize()
                // Its own layer, and the reason is not cosmetic. Compose invalidates draw up to
                // the nearest enclosing layer, so without one here every glass surface redrew
                // whenever *anything* on the screen did — and on the player something always
                // does: the seek bar's wave runs at 90Hz. Each of those redraws re-records the
                // whole backdrop at [GLASS_RESOLUTION_SCALE] and pushes it through the colour
                // matrix, the blur and the lens shader, six times over. Given a layer, the
                // rendered glass is kept and reused until the backdrop behind it actually
                // changes.
                .graphicsLayer { }
                .then(
                    if (buttonGlass) Modifier.wispGlass(shape, backdrop = LocalAuraBackdrop.current)
                    else Modifier.liquidGlass(shape, tint, tintAlpha, blurRadiusDp, dropShadow, edge, lensScale, vibrant, frost),
                ),
        )
        content()
    }
}

/**
 * A shape that asks for its corners each time it is drawn, so a surface whose corners are animated can still be
 * given a flat fill and a border under the battery saver.
 */
private class DynamicShape(private val provider: () -> CornerBasedShape) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ) = provider().createOutline(size, layoutDirection, density)
}

/**
 * [liquidGlass] for a surface that changes shape while it is on screen: a menu growing out of the button that
 * opened it. [shape] is asked for at every draw, so its corners can follow the animation, and [refraction] is how
 * hard the lens bends what is behind the glass — 1 is the resting glass, more is the bulging, liquid look of a
 * surface in motion, which is what iOS shows while its menus are travelling and then lets settle.
 *
 * Both are read while drawing, so animating them redraws the glass and nothing is recomposed.
 */
@Composable
fun Modifier.liquidGlassMorphing(
    shape: () -> CornerBasedShape,
    refraction: () -> Float = { 1f },
    tint: Color = GlassSurfaceTint,
    tintAlpha: Float = SURFACE_OPACITY,
    blurRadiusDp: Float = BLUR_RADIUS_DP,
    dropShadow: Boolean = true,
): Modifier {
    if (LocalAuraBatterySaver.current) {
        val movingShape = remember(shape) { DynamicShape(shape) }
        return background(tint.copy(alpha = 0.55f), movingShape)
            .border(GLASS_EDGE_WIDTH, AuraColors.GlassBorder, movingShape)
    }
    val backdrop = LocalAuraBackdrop.current
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * GLASS_RESOLUTION_SCALE
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP).dp.toPx() } * GLASS_RESOLUTION_SCALE
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP).dp.toPx() } * GLASS_RESOLUTION_SCALE

    return drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = {
            colorControls(saturation = 1f + 0.5f * VIBRANCY)
            blur(blurPx)
            lens(
                refractionHeight = lensHeightPx,
                refractionAmount = lensAmountPx * refraction().coerceIn(0f, 4f),
                depthEffect = false,
                chromaticAberration = false,
            )
        },
        highlight = { Highlight.Default },
        shadow = if (dropShadow) ({ Shadow.Default }) else null,
        onDrawSurface = { drawRect(color = tint.copy(alpha = tintAlpha), size = size) },
        backdropScale = GLASS_RESOLUTION_SCALE,
    )
}
