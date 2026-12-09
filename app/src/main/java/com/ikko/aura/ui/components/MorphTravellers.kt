package com.ikko.aura.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ikko.aura.LocalSheetCard
import com.ikko.aura.SheetCard
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.TrackCredits
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LibraryTypography

/** The elements that travel cleanly between the mini player and the full-screen player. */
object MorphAnchor {
    const val ART = "art"
    const val TITLE = "title"
    const val ARTIST = "artist"
    const val PLAY = "play"
    const val NEXT = "next"
}

/**
 * Records the window bounds of [key] in the mini player ([inPill] = true) or in the full-screen player.
 * Read strictly in draw/layer phase by [MorphTravellers].
 */
@Composable
fun Modifier.morphAnchor(key: String, inPill: Boolean): Modifier {
    val card = LocalSheetCard.current
    return this
        .onGloballyPositioned { c ->
            // Never overwrite resting pill anchors while a landing bounce is shifting PlayerPillHost.
            if (inPill && card.owner != null && card.landing != 0f) return@onGloballyPositioned
            val w = c.size.width.toFloat()
            val h = c.size.height.toFloat()
            if (w > 0f && h > 0f) {
                // Use unclipped layout size + positionInWindow so slide-in arrival never records a window-clipped height.
                val p = c.positionInWindow()
                // Ignore offscreen parked positions (NowPlayingScreen is kept placed at width*2 when closed/sideways).
                if (!inPill) {
                    val rootW = c.findRootCoordinates().size.width.toFloat()
                    if (rootW > 0f && p.x >= rootW) return@onGloballyPositioned
                }
                val r = Rect(p.x, p.y, p.x + w, p.y + h)
                if (inPill) {
                    card.pillAnchors[key] = r
                    if (!card.pillAnchorsReady && card.pillAnchors.size >= 5) card.pillAnchorsReady = true
                } else {
                    card.playerAnchors[key] = r
                }
            }
        }
        .then(
            if (inPill) {
                Modifier
            } else {
                // Hide the 4 travelling targets (TITLE, ARTIST, PLAY, NEXT) until MorphTravellers is under a pixel from them
                // (PlayerMorph.HANDOVER_P, swapped in one frame), while the rest of the player chrome blooms in from p=0.45.
                Modifier.graphicsLayer {
                    val e = if (card.holding) card.dragEdge else card.edge
                    val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                    if (!travelling) return@graphicsLayer
                    val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
                    alpha = PlayerMorph.handoverAlpha(p, closing = card.sinking)
                }
            },
        )
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Rides along with the player sheet's open/close morph for non-travelling player controls
 * (`⋮`, `☆`, `Shuffle`, `Previous`, `Repeat`): rises smoothly upward as the card opens and sinks
 * back down into the mini-player pill as it closes, without ever shifting the 4 travelling anchors.
 */
@Composable
fun Modifier.morphChromeMotion(
    @Suppress("UNUSED_PARAMETER") riseDp: androidx.compose.ui.unit.Dp = 24.dp,
    @Suppress("UNUSED_PARAMETER") minScale: Float = 0.92f,
): Modifier {
    val card = LocalSheetCard.current
    // Where the control rests in the full-screen player (its centre), and the screen's size: read before its own layer, so the move
    // below is never in it. The player parked aside when closed is put back on the screen by folding its x.
    val home = androidx.compose.runtime.remember { FloatArray(4) }
    return this
        .onGloballyPositioned { c ->
            val root = c.findRootCoordinates().size
            val w = root.width.toFloat()
            if (w <= 0f) return@onGloballyPositioned
            val at = c.positionInRoot()
            home[0] = ((at.x % w) + w) % w + c.size.width * 0.5f
            home[1] = at.y + c.size.height * 0.5f
            home[2] = w
            home[3] = root.height.toFloat()
        }
        .graphicsLayer {
            val e = if (card.holding) card.dragEdge else card.edge
            val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
            if (!travelling || home[2] <= 0f) return@graphicsLayer
            // Laid into the growing card with the rest of the player: it rises with the card, in its place, and settles with it.
            val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
            val place = PlayerMorph.chromePlace(home[0], home[1], card.frame(home[2], home[3]), home[2], home[3], p)
            translationX = place.dx
            translationY = place.dy
            scaleX = place.scale
            scaleY = place.scale
        }
}

private val PillArtShape = RoundedCornerShape(12.dp)

/**
 * Draws the shared elements (thumbnail, title, artist, play and next) travelling smoothly across the
 * morphing card. Text scales strictly by exact font-size ratio (never container width ratio) so short
 * or long titles never stretch or jump at handover, and the pill thumbnail fades cleanly in and out
 * inside the landing bounce instead of popping abruptly.
 */
@Composable
fun MorphTravellers(
    track: Track,
    isPlaying: Boolean,
    credits: List<String>?,
    albumTheme: AlbumTheme = com.ikko.aura.ui.theme.LocalNowPlayingTheme.current.value,
) {
    val card = LocalSheetCard.current
    val density = LocalDensity.current
    val title = TrackCredits.cleanTitle(track.title)
    val line = TrackCredits.libraryLine(track.title, track.artist, credits)
    // Match GlassPlayerPill and NowPlayingScreen vibrant ink immediately (undebounced) so handover has zero color shift.
    val liveThemeState = androidx.compose.runtime.remember(albumTheme) { androidx.compose.runtime.mutableStateOf<AlbumTheme?>(albumTheme) }
    val pillInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(liveThemeState, waiting = false)
    val inkTitle = pillInk.title
    val inkSubtitle = pillInk.subtitle
    // Exact typographic ratios between GlassPlayerPill (17sp / 14sp) and NowPlayingScreen HeroPanel (designSp 60 / 42).
    val playerTitleSp = designSp(60f)
    val playerArtistSp = designSp(PlayerMorph.PLAYER_ARTIST_SIZE)
    val titleEndScale = with(density) {
        playerTitleSp.toPx() / LibraryTypography.PlayerTitle.fontSize.toPx().coerceAtLeast(1f)
    }
    val artistEndScale = with(density) {
        playerArtistSp.toPx() / LibraryTypography.PlayerArtist.fontSize.toPx().coerceAtLeast(1f)
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val e = if (card.holding) card.dragEdge else card.edge
                val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                if (!travelling) {
                    clip = false
                    return@graphicsLayer
                }
                val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
                val pill = card.pillFrame
                val screenH = size.height
                // Compute un-landed base frame so clip + travellers transform together via identical landing drop/scale as PlayerPillHost.
                val unlandedFrame = if (pill != null) {
                    PlayerMorph.frame(p, pill, size.width, screenH, card.screenRadiusPx, landing = 0f)
                } else {
                    card.frame(size.width, screenH)
                }
                val press = card.pillJelly?.press?.value ?: 0f
                val pillH = pill?.height ?: unlandedFrame.height
                val js = PlayerMorph.jellyScale(press, pill?.width ?: unlandedFrame.width, pillH, density.density, p)
                val landing = card.landing
                val lx = if (landing != 0f) PlayerMorph.landingScaleX(landing) else 1f
                val ly = if (landing != 0f) PlayerMorph.landingScaleY(landing) else 1f
                val lDrop = if (landing != 0f) landing * PlayerMorph.safeLandingDropPx(unlandedFrame.bottom, screenH) else 0f
                // Clip in local space to unlandedFrame; layer transform applies jelly swell or landing squash/drop identically to PlayerPillHost.
                shape = PlayerMorph.RoundedFrameShape(unlandedFrame)
                clip = true
                if (js > 1.0005f || landing != 0f) {
                    val cx = (unlandedFrame.left + unlandedFrame.right) * 0.5f
                    val cy = (unlandedFrame.top + unlandedFrame.bottom) * 0.5f
                    transformOrigin = TransformOrigin(
                        (cx / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
                        (cy / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f),
                    )
                    scaleX = js * lx
                    scaleY = js * ly
                    translationY = lDrop
                }
            },
    ) {
        ArtTraveller(card, track)
        val u = designUnit()
        val destTitleStyle = MaterialTheme.typography.titleLarge.copy(
            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            fontWeight = FontWeight.ExtraBold,
            fontSize = playerTitleSp,
            lineHeight = designSp(76f),
            letterSpacing = designSp(60f * -0.02f),
        )
        val destArtistStyle = MaterialTheme.typography.bodyLarge.copy(
            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            fontWeight = FontWeight.Bold,
            fontSize = playerArtistSp,
            lineHeight = designSp(56f),
        )
        TextTraveller(
            card = card,
            key = MorphAnchor.TITLE,
            text = title,
            pillStyle = LibraryTypography.PlayerTitle,
            playerStyle = destTitleStyle,
            playerHeight = u * 82f,
            color = inkTitle,
            endScale = titleEndScale,
        )
        TextTraveller(
            card = card,
            key = MorphAnchor.ARTIST,
            text = line,
            pillStyle = LibraryTypography.PlayerArtist,
            playerStyle = destArtistStyle,
            playerHeight = u * 60f,
            color = inkSubtitle,
            endScale = artistEndScale,
        )
        Traveller(card, MorphAnchor.PLAY) {
            Icon(if (isPlaying) CupertinoIcons.Pause else CupertinoIcons.Play, contentDescription = null, tint = inkTitle, modifier = Modifier.fillMaxSize())
        }
        Traveller(card, MorphAnchor.NEXT) {
            SkipGlyph(forward = true, color = inkTitle, progress = { 1f }, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ArtTraveller(card: SheetCard, track: Track) {
    val from = card.pillAnchors[MorphAnchor.ART] ?: return
    val density = LocalDensity.current
    val wDp = with(density) { from.width.toDp() }
    val hDp = with(density) { from.height.toDp() }
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .size(wDp, hDp)
            .graphicsLayer {
                val e = if (card.holding) card.dragEdge else card.edge
                val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                if (!travelling) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
                val a = PlayerMorph.artAlpha(p)
                if (a <= 0.002f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val start = card.pillAnchors[MorphAnchor.ART] ?: from
                // Softly lift and scale down as it fades into the expanding card; parent layer applies landing bounce uniformly.
                val fadeT = 1f - a
                val s = lerp(1f, 0.88f, fadeT)
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                translationX = start.left
                translationY = start.top - fadeT * 18f
                scaleX = s
                scaleY = s
                alpha = a * card.cardAlpha
            },
    ) {
        AlbumArt(
            uri = track.artworkUri,
            contentDescription = null,
            shape = PillArtShape,
            modifier = Modifier.fillMaxSize(),
            targetSizeDp = wDp,
            cacheKey = track.albumId.toString(),
        )
    }
}

/**
 * Crossfades mid-flight (p = 0.15..0.60) from the pill's exact [pillStyle] to HeroPanel's exact
 * [playerStyle] + [playerHeight], so when the traveller hands over to HeroPanel at p = 0.76..0.92
 * both layers are pixel-for-pixel identical (same weight, letterSpacing, lineHeight, includeFontPadding).
 */
@Composable
private fun TextTraveller(
    card: SheetCard,
    key: String,
    text: String,
    pillStyle: androidx.compose.ui.text.TextStyle,
    playerStyle: androidx.compose.ui.text.TextStyle,
    playerHeight: androidx.compose.ui.unit.Dp,
    color: Color,
    endScale: Float,
) {
    val from = card.pillAnchors[key] ?: return
    val density = LocalDensity.current
    val playLeft = card.pillAnchors[MorphAnchor.PLAY]?.left
    val slotGapPx = with(density) { 12.dp.toPx() }
    val pillSlotW = if (playLeft != null && playLeft > from.left + slotGapPx) {
        maxOf(from.width, playLeft - from.left - slotGapPx)
    } else {
        from.width
    }
    val invScale = (1f / endScale.coerceAtLeast(0.1f))
    val playerSlotW = card.playerAnchors[key]?.width?.takeIf { it > 0f } ?: (pillSlotW * endScale)
    // 1. Pill-styled text: leaves pill at 0.0px match, fades out smoothly mid-flight.
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .width(with(density) { pillSlotW.toDp() })
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .graphicsLayer {
                val to: Rect? = card.playerAnchors[key]
                val e = if (card.holding) card.dragEdge else card.edge
                val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                if (!travelling || to == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
                val baseA = PlayerMorph.travellerAlpha(p, closing = card.sinking)
                val mix = ((p - 0.15f) / 0.45f).coerceIn(0f, 1f)
                val a = baseA * (1f - mix) * card.cardAlpha
                if (a <= 0.002f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val t = PlayerMorph.travelProgress(p)
                val start = card.pillAnchors[key] ?: from
                val endTop = to.top + (to.height - start.height * endScale) * 0.5f
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = lerp(start.left, to.left, t)
                translationY = lerp(start.top, endTop, t)
                val s = lerp(1f, endScale, t)
                scaleX = s
                scaleY = s
                alpha = a
            }
            .clipToBounds(),
    ) {
        Text(text, style = pillStyle, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
    // 2. HeroPanel-styled text: fades in mid-flight and lands at scale=1.0 on to.left/to.top (0.0px handover).
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .width(with(density) { playerSlotW.toDp() })
            .height(playerHeight)
            .graphicsLayer {
                val to: Rect? = card.playerAnchors[key]
                val e = if (card.holding) card.dragEdge else card.edge
                val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                if (!travelling || to == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
                val baseA = PlayerMorph.travellerAlpha(p, closing = card.sinking)
                val mix = ((p - 0.15f) / 0.45f).coerceIn(0f, 1f)
                val a = baseA * mix * card.cardAlpha
                if (a <= 0.002f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val t = PlayerMorph.travelProgress(p)
                val start = card.pillAnchors[key] ?: from
                val startTop = start.top + (start.height - to.height * invScale) * 0.5f
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = lerp(start.left, to.left, t)
                translationY = lerp(startTop, to.top, t)
                val s = lerp(invScale, 1f, t)
                scaleX = s
                scaleY = s
                alpha = a
            }
            .clipToBounds(),
    ) {
        Text(text, style = playerStyle, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

@Composable
private fun Traveller(
    card: SheetCard,
    key: String,
    isText: Boolean = false,
    textEndScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val from = card.pillAnchors[key] ?: return
    val density = LocalDensity.current
    // Always span the full available pill text slot (between album art and play button) so changing from a short
    // track title/artist to a longer one never clips text mid-flight or pops it back in when the glass pill returns.
    val playLeft = card.pillAnchors[MorphAnchor.PLAY]?.left
    val slotGapPx = with(density) { 12.dp.toPx() }
    val pillSlotW = if (isText && playLeft != null && playLeft > from.left + slotGapPx) {
        maxOf(from.width, playLeft - from.left - slotGapPx)
    } else {
        from.width
    }
    val boxW = if (isText) pillSlotW else from.width
    val sizeMod = if (isText) {
        Modifier
            .width(with(density) { boxW.toDp() })
            .wrapContentHeight(Alignment.Top, unbounded = true)
    } else {
        Modifier.size(with(density) { boxW.toDp() }, with(density) { from.height.toDp() })
    }
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .then(sizeMod)
            .graphicsLayer {
                val to: Rect? = card.playerAnchors[key]
                val e = if (card.holding) card.dragEdge else card.edge
                val travelling = card.owner != null && card.ready && (card.landing != 0f || e > 0.0005f)
                if (!travelling || to == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = PlayerMorph.progress(e.coerceAtMost(card.restEdge), card.restEdge)
                val a = PlayerMorph.travellerAlpha(p, closing = card.sinking)
                if (a <= 0.002f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val t = if (isText) PlayerMorph.travelProgress(p) else PlayerMorph.iconTravelProgress(p)
                val start = card.pillAnchors[key] ?: from
                val end = if (isText) textEndScale else to.height / start.height.coerceAtLeast(1f)
                val endLeft = if (isText) to.left else to.left + (to.width - start.width * end) / 2f
                // HeroPanel text is top-aligned inside its fixed line-height box; glyphs are vertically centered.
                val endTop = if (isText) to.top else to.top + (to.height - start.height * end) / 2f
                val left = lerp(start.left, endLeft, t)
                val top = lerp(start.top, endTop, t)
                val s = lerp(1f, end, t)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = left
                translationY = top
                scaleX = s
                scaleY = s
                alpha = a * card.cardAlpha
            },
    ) { content() }
}
