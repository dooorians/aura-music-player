package com.ikko.aura.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.screens.album.rememberAlbumButtonColors

// Round buttons of 120 units (about 46 dp on a phone): the 94 of the other headers were hard to hit.
private const val BUTTON_U = 120f
private const val PLAY_U = 150f

/** How much the bar's buttons are drawn at: a bar that carries one more button (the download's plus) draws them a little smaller so that the play button is not squeezed out. */
private val LocalButtonScale = androidx.compose.runtime.compositionLocalOf { 1f }

/**
 * The action bar of an album or an artist: the source switch (online / on the device), then the round buttons (favourite, add to a
 * playlist, more), and on the right the shuffle and the play button. The round buttons are the app's dark glass, as everywhere
 * else (search, shuffle, sort, queue); only the active segment and the play button are filled, in the page's accent.
 *
 * A button whose callback is null is not drawn. [online] says which side of the switch is on; a side that is [onlineAvailable] or
 * [localAvailable] false stays visible but dimmed, and does nothing.
 */
@Composable
fun ActionBar(
    online: Boolean,
    onSource: (toOnline: Boolean) -> Unit,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    onlineAvailable: Boolean = true,
    localAvailable: Boolean = true,
    favorite: Boolean? = null,
    onFavorite: () -> Unit = {},
    /** The "+" of the page, with its anchor and its menu, when it has one. */
    add: (@Composable () -> Unit)? = null,
    /** A hairline under the bar, as under the rows of the lists, between it and what it acts on. */
    divider: Boolean = true,
    /** Whether the En ligne / Local switch is there (a playlist has no other side). */
    source: Boolean = true,
    /**
     * Drawn in the place of the source switch when set (an album that is wholly downloaded): the switch morphs into it, and back
     * into the switch when it is null again. A page that opens with either shows it at once, with no movement.
     */
    check: (@Composable () -> Unit)? = null,
    /** The page's download button (a plus, or its progress), next to the menu's, when it has one. */
    download: (@Composable () -> Unit)? = null,
    /** Whether shuffle and play are there (a playlist with no song has nothing to play). */
    playback: Boolean = true,
    /**
     * The smaller buttons of a bar that carries the download's. A page that is still loading has no download button yet but will, and
     * its buttons were drawn at full size then shrank when the page was in: this says so from the first frame.
     */
    compact: Boolean = download != null,
) {
    val colors = rememberAlbumButtonColors()
    val u = designUnit()
    // The buttons' size follows the same 220 ms as the switch that turns into the check: the download button leaves and they grow back
    // together, instead of jumping 10 % as the check lands. A bar that opens already one or the other starts at its size (no movement).
    val buttonScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (compact) 0.9f else 1f,
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "button-scale",
    )
    // The download button is not cut when the check takes its place: it shrinks a little and fades as the switch turns into the check. The
    // last one given is kept for the length of its exit (the page has already taken it away).
    val kept = remember { arrayOfNulls<@Composable () -> Unit>(1) }
    if (download != null) kept[0] = download
    val lastDownload = kept[0]
    androidx.compose.runtime.CompositionLocalProvider(LocalButtonScale provides buttonScale) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(u * 12f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (source) androidx.compose.animation.AnimatedContent(
                targetState = check != null,
                transitionSpec = {
                    val easeOut = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180, easing = easeOut)) +
                        androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(180, easing = easeOut), initialScale = 0.92f)) togetherWith
                        (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120, easing = easeOut)) +
                            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(120, easing = easeOut), targetScale = 0.92f)) using
                        androidx.compose.animation.SizeTransform(clip = false)
                },
                label = "source-or-check",
            ) { isCheck ->
                if (isCheck && check != null) check()
                else SourceSwitch(online, onSource, onlineAvailable, localAvailable, colors.primaryFill, colors.primaryInk)
            }
            if (favorite != null) GlassCircle(onFavorite) {
                FillableIcon(
                    outline = CupertinoIcons.Star, filled = CupertinoIcons.StarFilled, active = favorite,
                    contentDescription = "Favori", tint = colors.secondaryContent, modifier = Modifier.size(u * 52f),
                )
            }
            add?.invoke()
            androidx.compose.animation.AnimatedVisibility(
                visible = download != null,
                // It appears as it always did (no movement: a button opening from the left, cut, is not a morph). It leaves as the switch
                // does, shrinking a little and fading, nothing cut.
                enter = androidx.compose.animation.EnterTransition.None,
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120, easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f))) +
                    androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(120, easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)), targetScale = 0.92f),
            ) { lastDownload?.invoke() }
            Box(Modifier.weight(1f))
            if (playback) GlassCircle(onShuffle) {
                Icon(CupertinoIcons.Shuffle, contentDescription = "Aléatoire", tint = colors.secondaryContent, modifier = Modifier.size(u * 52f))
            }
            if (playback) Box(
                modifier = Modifier
                    .size(u * PLAY_U * LocalButtonScale.current)
                    // The page's accent, with the lit rim and the swell of the buttons beside it.
                    .wispGlassButton(CircleShape, onClick = onPlay, flat = true, flatFill = colors.primaryFill),
                contentAlignment = Alignment.Center,
            ) {
                DoubleRim(colors.primaryFill)
                Icon(
                    CupertinoIcons.Play,
                    contentDescription = "Lire",
                    tint = colors.primaryInk,
                    modifier = Modifier.size(u * 62f).graphicsLayer { translationX = (u * 4f).toPx() },
                )
            }
        }
        if (divider) {
            Spacer(Modifier.height(u * 30f))
            // The hairline of the lists: 1.5 units, white at 16 %.
            Box(Modifier.fillMaxWidth().height(u * 1.5f).background(Color.White.copy(alpha = 0.16f)))
        }
    }
    }
}

/**
 * The two rings of a filled button (play, check): a fine dark line at its very edge, and just inside it a lit band, both made from the button's own
 * fill so they follow the page's accent. Drawn over the glass's rim, under the glyph.
 */
@Composable
private fun BoxScope.DoubleRim(fill: Color) {
    val u = designUnit()
    Box(
        Modifier
            .matchParentSize()
            .drawBehind {
                val edge = u.toPx() * 2.5f
                val band = u.toPx() * 5f
                val gap = u.toPx() * 2f
                // The fine outer line.
                drawCircle(
                    color = androidx.compose.ui.graphics.lerp(fill, Color.Black, 0.38f),
                    radius = size.minDimension / 2f - edge / 2f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = edge),
                )
                // The lit band inside it.
                drawCircle(
                    color = androidx.compose.ui.graphics.lerp(fill, Color.White, 0.45f).copy(alpha = 0.85f),
                    radius = size.minDimension / 2f - edge - gap - band / 2f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = band),
                )
            },
    )
}

/** The three dots of a page: a round glass button that opens the page's menu. */
@Composable
fun MoreButton(onClick: () -> Unit) {
    val tint = rememberAlbumButtonColors().secondaryContent
    GlassCircle(onClick) {
        Icon(CupertinoIcons.MoreVertical, contentDescription = "Plus d'options", tint = tint, modifier = Modifier.size(designUnit() * 52f))
    }
}

/** The check of an album that is wholly downloaded, in the page's accent: it opens the menu of what can be done with the download. */
@Composable
fun CheckButton(onClick: () -> Unit) {
    val u = designUnit()
    val colors = rememberAlbumButtonColors()
    Box(
        modifier = Modifier
            .size(u * BUTTON_U * LocalButtonScale.current)
            .wispGlassButton(CircleShape, onClick = onClick, flat = true, flatFill = colors.primaryFill),
        contentAlignment = Alignment.Center,
    ) {
        DoubleRim(colors.primaryFill)
        Icon(CupertinoIcons.Check, contentDescription = "Téléchargé", tint = colors.primaryInk, modifier = Modifier.size(u * 56f))
    }
}

/** The "+" of a page: a round glass button that opens the page's menu (add to a playlist, play next, download…). */
@Composable
fun AddButton(onClick: () -> Unit) {
    val tint = rememberAlbumButtonColors().secondaryContent
    GlassCircle(onClick) {
        Icon(CupertinoIcons.Add, contentDescription = "Ajouter", tint = tint, modifier = Modifier.size(designUnit() * 56f))
    }
}

/** One round button of dark glass, the size of the app's header buttons. */
@Composable
fun GlassCircle(onClick: () -> Unit, content: @Composable () -> Unit) {
    val u = designUnit()
    Box(
        modifier = Modifier
            .size(u * BUTTON_U * LocalButtonScale.current)
            .wispGlassButton(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun SourceSwitch(
    online: Boolean,
    onSource: (Boolean) -> Unit,
    onlineAvailable: Boolean,
    localAvailable: Boolean,
    activeFill: Color,
    activeInk: Color,
) {
    val u = designUnit()
    // One pill for the active side, that slides from a segment to the other (and not a fill that fades out of one and into the
    // other). Where each segment is, relative to the switch, is measured as they are laid out.
    var origin by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var onlineX by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var onlineW by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var localX by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var localW by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val pillX = remember { androidx.compose.animation.core.Animatable(0f) }
    val pillW = remember { androidx.compose.animation.core.Animatable(0f) }
    val placed = remember { BooleanArray(1) }
    androidx.compose.runtime.LaunchedEffect(online, onlineX, onlineW, localX, localW) {
        if (onlineW <= 0f || localW <= 0f) return@LaunchedEffect
        val x = if (online) onlineX else localX
        val w = if (online) onlineW else localW
        if (!placed[0]) {
            // First time: it is already where it belongs.
            pillX.snapTo(x); pillW.snapTo(w); placed[0] = true
        } else {
            val spec = androidx.compose.animation.core.tween<Float>(170, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            kotlinx.coroutines.coroutineScope {
                launch { pillX.animateTo(x, spec) }
                launch { pillW.animateTo(w, spec) }
            }
        }
    }
    Box(
        modifier = Modifier
            .height(u * BUTTON_U * LocalButtonScale.current)
            .wispGlass(CircleShape)
            .clip(CircleShape)
            .onGloballyPositioned { origin = it.positionInRoot().x },
    ) {
        val pillHeight = u * (BUTTON_U * LocalButtonScale.current - 14f)
        // Always there, sized and placed while laying out from the slide's values (read there, the slide lays it out again and recomposes
        // nothing); not placed while it has no width yet.
        Box(
            Modifier
                .layout { measurable, _ ->
                    val w = pillW.value
                    val width = (w / density).dp.roundToPx().coerceAtLeast(0)
                    val height = pillHeight.roundToPx()
                    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, height))
                    layout(width, height) {
                        if (w > 0f) placeable.place(pillX.value.roundToInt(), (u * 7f).roundToPx())
                    }
                }
                .clip(CircleShape)
                .background(activeFill),
        )
        Row(
            modifier = Modifier.height(u * BUTTON_U * LocalButtonScale.current).padding(u * 7f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Segment(
                "En ligne", selected = online, enabled = onlineAvailable, ink = activeInk,
                modifier = Modifier.onGloballyPositioned { onlineX = it.positionInRoot().x - origin; onlineW = it.size.width.toFloat() },
            ) { onSource(true) }
            Segment(
                "Local", selected = !online, enabled = localAvailable, ink = activeInk,
                modifier = Modifier.onGloballyPositioned { localX = it.positionInRoot().x - origin; localW = it.size.width.toFloat() },
            ) { onSource(false) }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, enabled: Boolean, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    val u = designUnit()
    val unselected = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f))
    val text by animateColorAsState(
        targetValue = if (selected) ink else unselected,
        animationSpec = androidx.compose.animation.core.tween(170, easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)),
        label = "segment-ink",
    )
    Box(
        modifier = modifier
            .height(u * (BUTTON_U * LocalButtonScale.current - 14f))
            .clip(CircleShape)
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled && !selected, onClick = onClick)
            .padding(horizontal = u * 30f),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = text, fontSize = designSp(34f), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
