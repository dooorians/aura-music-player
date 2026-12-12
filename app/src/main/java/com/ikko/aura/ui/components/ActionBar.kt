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
/** The play button's size, in design units: the tallest of the bar. */
internal const val ACTION_PLAY_U = 150f
private const val PLAY_U = ACTION_PLAY_U

/** How much the bar's buttons are drawn at: a bar that carries one more button (the download's plus) draws them a little smaller so that the play button is not squeezed out. */
private val LocalButtonScale = androidx.compose.runtime.compositionLocalOf { 1f }

/** How much the glyphs inside the buttons are drawn at: 1 but on a bar given its own [ActionBar] buttonScale, where they shrink with the buttons. */
private val LocalGlyphScale = androidx.compose.runtime.compositionLocalOf { 1f }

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
    /**
     * The buttons' size, glyphs included, fixed by the page: beside a title they are never taller than it (the Favoris pages). Null for
     * the bars of the albums, artists and playlists, which keep their own size.
     */
    buttonScale: Float? = null,
) {
    val colors = rememberAlbumButtonColors()
    val u = designUnit()
    // The buttons' size follows the same 220 ms as the switch that turns into the check: the download button leaves and they grow back
    // together, instead of jumping 10 % as the check lands. A bar that opens already one or the other starts at its size (no movement).
    val fixedScale = buttonScale
    val animatedScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (compact) 0.9f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "button-scale",
    )
    // The download button is not cut when the check takes its place: it shrinks a little and fades as the switch turns into the check. The
    // last one given is kept for the length of its exit (the page has already taken it away).
    val kept = remember { arrayOfNulls<@Composable () -> Unit>(1) }
    if (download != null) kept[0] = download
    val lastDownload = kept[0]
    androidx.compose.runtime.CompositionLocalProvider(LocalButtonScale provides (fixedScale ?: animatedScale), LocalGlyphScale provides (fixedScale ?: 1f)) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(u * 12f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (source) androidx.compose.animation.AnimatedContent(
                targetState = check != null,
                transitionSpec = {
                    val easeOut = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200, easing = easeOut)) +
                        androidx.compose.animation.scaleIn(
                            androidx.compose.animation.core.spring(dampingRatio = 0.80f, stiffness = 420f),
                            initialScale = 0.90f,
                        )) togetherWith
                        (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(130, easing = easeOut)) +
                            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(130, easing = easeOut), targetScale = 0.92f)) using
                        androidx.compose.animation.SizeTransform(clip = false)
                },
                label = "source-or-check",
            ) { isCheck ->
                if (isCheck && check != null) check()
                else SourceSwitch(online, onSource, onlineAvailable, localAvailable)
            }
            // A favourite kept is felt as kept; taken back, as switched off.
            if (favorite != null) GlassCircle(onFavorite, haptic = if (favorite) Haptic.ToggleOff else Haptic.Confirm) {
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
            if (playback) GlassCircle(onShuffle, haptic = Haptic.Play) {
                Icon(CupertinoIcons.Shuffle, contentDescription = "Aléatoire", tint = colors.secondaryContent, modifier = Modifier.size(u * 52f * LocalGlyphScale.current))
            }
            if (playback) Box(
                modifier = Modifier
                    .size(u * PLAY_U * LocalButtonScale.current)
                    // The page's accent, with the lit rim and the swell of the buttons beside it.
                    .wispGlassButton(CircleShape, onClick = onPlay, flat = true, flatFill = colors.primaryFill, haptic = Haptic.Play),
                contentAlignment = Alignment.Center,
            ) {
                DoubleRim(colors.primaryFill)
                Icon(
                    CupertinoIcons.Play,
                    contentDescription = "Lire",
                    tint = colors.primaryInk,
                    modifier = Modifier.size(u * 62f * LocalGlyphScale.current).graphicsLayer { translationX = (u * 4f).toPx() },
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
internal fun BoxScope.DoubleRim(fill: Color) {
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
fun GlassCircle(onClick: () -> Unit, haptic: Haptic = Haptic.Tap, content: @Composable () -> Unit) {
    val u = designUnit()
    Box(
        modifier = Modifier
            .size(u * BUTTON_U * LocalButtonScale.current)
            .wispGlassButton(CircleShape, onClick = onClick, haptic = haptic),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** En ligne / Local: the app's segmented switch (see [GlassSegmentedSwitch]), at the buttons' height; a side with nothing to show is dimmed. */
@Composable
private fun SourceSwitch(
    online: Boolean,
    onSource: (Boolean) -> Unit,
    onlineAvailable: Boolean,
    localAvailable: Boolean,
) {
    val u = designUnit()
    GlassSegmentedSwitch(
        labels = SOURCE_LABELS,
        selected = if (online) 0 else 1,
        onSelect = { onSource(it == 0) },
        height = u * BUTTON_U * LocalButtonScale.current,
        enabled = { if (it == 0) onlineAvailable else localAvailable },
        equalWidths = false,
    )
}

private val SOURCE_LABELS = listOf("En ligne", "Local")
