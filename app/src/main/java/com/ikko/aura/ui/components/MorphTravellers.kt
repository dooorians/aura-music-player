package com.ikko.aura.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import com.ikko.aura.LocalSheetCard
import com.ikko.aura.SheetCard
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.TrackCredits
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LibraryTypography

/** The four things that travel between the mini player and the player (see MorphTravellers). */
object MorphAnchor {
    const val TITLE = "title"
    const val ARTIST = "artist"
    const val PLAY = "play"
    const val NEXT = "next"
}

/**
 * Tells the player's card where [key] is, in px of the window: in the mini player ([inPill]) or in the player at rest. Read in draw only, by
 * MorphTravellers, as the card travels.
 */
@Composable
fun Modifier.morphAnchor(key: String, inPill: Boolean): Modifier {
    val card = LocalSheetCard.current
    return this.onGloballyPositioned { c ->
        val r = c.boundsInWindow()
        if (r.width > 0f && r.height > 0f) (if (inPill) card.pillAnchors else card.playerAnchors)[key] = r
    }
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** How far along the card's way the travellers reach the player's places (the player's own come in after, see PlayerMorph.reveal). */
private const val ARRIVE_BY = 0.66f

/**
 * The title, the artist and the play and next buttons, while the card travels: drawn as the mini player draws them, each moved from its place
 * in the mini player to its place in the player (and back) by translation and scale only, as far along as the card is. They give way to the
 * player's own as its content comes in (see PlayerMorph.reveal), and are not there at rest.
 */
@Composable
fun MorphTravellers(track: Track, isPlaying: Boolean, credits: List<String>?) {
    val card = LocalSheetCard.current
    val title = TrackCredits.cleanTitle(track.title)
    val line = TrackCredits.libraryLine(track.title, track.artist, credits)
    Box(Modifier.fillMaxSize()) {
        Traveller(card, MorphAnchor.TITLE, isText = true) {
            Text(title, style = LibraryTypography.PlayerTitle, color = Color.White, maxLines = 1, overflow = TextOverflow.Clip)
        }
        Traveller(card, MorphAnchor.ARTIST, isText = true) {
            Text(line, style = LibraryTypography.PlayerArtist, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Clip)
        }
        Traveller(card, MorphAnchor.PLAY) {
            Icon(if (isPlaying) CupertinoIcons.Pause else CupertinoIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.fillMaxSize())
        }
        Traveller(card, MorphAnchor.NEXT) {
            SkipGlyph(forward = true, color = Color.White, progress = { 1f }, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Traveller(card: SheetCard, key: String, isText: Boolean = false, content: @Composable () -> Unit) {
    // Laid out once at its size in the mini player; every frame of the trip only moves and scales it.
    val from = card.pillAnchors[key] ?: return
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .size(with(density) { from.width.toDp() }, with(density) { from.height.toDp() })
            .graphicsLayer {
                val to: Rect? = card.playerAnchors[key]
                val e = if (card.holding) card.dragEdge else card.edge
                // While there is a card and it is not full screen: travelling, landing, and at the mini player's place, where they fade
                // with the card's colour (in as it comes, out as it leaves), against the mini player's own fading the other way.
                val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                if (!travelling || to == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = PlayerMorph.progress(e, card.restEdge)
                // At the player's place by two thirds of the way, before the player's own come in: the hand-over is a cross-fade in
                // one place, not two copies sliding apart.
                val t = (p / ARRIVE_BY).coerceIn(0f, 1f)
                val start = card.pillAnchors[key] ?: from
                // A text grows to the player's by its width (its line box there is taller than the letters); a glyph by its height.
                // It lands centred on the player's own: the cross-fade is then between two copies in one place.
                val end = if (isText) to.width / start.width.coerceAtLeast(1f) else to.height / start.height.coerceAtLeast(1f)
                val endLeft = if (isText) to.left else to.left + (to.width - start.width * end) / 2f
                val endTop = to.top + (to.height - start.height * end) / 2f
                val left = lerp(start.left, endLeft, t)
                val top = lerp(start.top, endTop, t)
                val s = lerp(1f, end, t)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = left
                translationY = top + card.landing * 0.054f * card.screenHeightPx
                scaleX = s
                scaleY = s
                alpha = (1f - PlayerMorph.reveal(p, closing = card.sinking)) * card.cardAlpha
            },
    ) { content() }
}
