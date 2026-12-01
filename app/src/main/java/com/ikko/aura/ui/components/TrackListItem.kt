package com.ikko.aura.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Track

private val ROW_PRESS_SHAPE = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)

// The "F" design's row: 170 px high, a 130 px cover with 32 px corners, 30 px to the text (design px, see designUnit()).
private val ROW_TITLE = androidx.compose.ui.text.TextStyle(
    fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
)


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackListItem(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    artSize: Dp = designUnit() * 130f,
    onLongClick: (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    // Under the title. The artist, except where the page is already about the artist (see ArtistScreen).
    subtitle: String = track.artist,
    isPlayingTrack: Boolean = false,
    /** A tighter row (a 104 high one, its cover 80): for a list that has to show many songs at once. */
    compact: Boolean = false,
) {
    // Made once per screen size, not on every composition of a row: a fling composes new rows on most of its frames.
    val u = designUnit()
    // The cover's corners are the library's, the same everywhere an album's cover is drawn (see AuraShapes.AlbumCover).
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val titleSize = designSp(40f)
    val titleLine = designSp(48f)
    val subtitleSize = designSp(32f)
    val subtitleLine = designSp(40f)
    val titleStyle = remember(titleSize, titleLine) { ROW_TITLE.copy(fontSize = titleSize, lineHeight = titleLine) }
    val subtitleStyle = remember(subtitleSize, subtitleLine) {
        ROW_TITLE.copy(fontSize = subtitleSize, lineHeight = subtitleLine, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(
                pressedScale = 0.965f,
                highlightAlpha = LIST_ROW_PRESS_ALPHA,
                highlightRadius = LIST_ROW_PRESS_RADIUS,
                highlightInsetY = 2.dp,
            )
            // The press highlight is cut to the mini-player's 16 dp rounded shape.
            .clip(ROW_PRESS_SHAPE)
            // combinedClickable only where a long press is actually handled: it makes every tap
            // wait out the long-press timeout before it reports, and a row with no menu behind it
            // has no reason to pay that.
            .let { base ->
                val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                if (onLongClick == null) {
                    base.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    base.combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
                }
            }
            .heightIn(min = u * (if (compact) 112f else 170f))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumbSize = if (compact) u * 84f else artSize
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.size(thumbSize).clip(coverShape),
        ) {
            AlbumArt(
                uri = track.artworkUri,
                contentDescription = track.album,
                shape = coverShape,
                modifier = Modifier.matchParentSize(),
                targetSizeDp = thumbSize,
                cacheKey = track.albumId.toString(),
            )
            if (isPlayingTrack) {
                PlayingCoverVeil(
                    color = rememberPlayerAccent(),
                    width = if (compact) 20.dp else 26.dp,
                    height = if (compact) 16.dp else 20.dp,
                    barWidth = if (compact) 2.2.dp else 2.8.dp,
                )
            }
        }
        Spacer(Modifier.width(u * if (compact) 24f else 30f))
        Column(modifier = Modifier.weight(1f)) {
            RowTitle(track.title, titleStyle, isPlayingTrack)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The artist's tint where a page is lit by a cover (the player's queue: the same as the artist in the player), white elsewhere.
                val subtitleColor = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f))
                androidx.compose.foundation.text.BasicText(
                    text = subtitle,
                    style = subtitleStyle,
                    color = remember(subtitleColor) { androidx.compose.ui.graphics.ColorProducer { subtitleColor } },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(8.dp))
            trailingContent()
        }
    }
}

/** The row's title. Only the row of the song playing reads the accent, so only that one text follows its change. */
@Composable
private fun RowTitle(text: String, style: androidx.compose.ui.text.TextStyle, playing: Boolean) {
    Text(
        text = text,
        style = style,
        // The tint of the page's titles where a page is lit by a cover (the player's queue), white elsewhere.
        color = if (playing) rememberPlayerAccent() else com.ikko.aura.ui.theme.vibrantTitle(Color.White),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
