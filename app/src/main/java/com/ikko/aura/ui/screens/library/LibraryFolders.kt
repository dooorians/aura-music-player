package com.ikko.aura.ui.screens.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroPhase
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.PageHeader
import com.ikko.aura.ui.components.PlaylistSquareCover
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.GenreEntry
import com.ikko.aura.viewmodel.LibraryFilter

// The grid, in design px: three rows of two folders that end above the mini player without a scroll on the 1080 x 1240 screen.
private const val GRID_TOP = PageHeader.BAR_TOP + PageHeader.BAR_HEIGHT + 22f
private const val FOLDER_HEIGHT = 256f
private const val FOLDER_GAP = 17f

// The cards in a folder: their side, how far down the middle one and the two at its sides start, and how far apart their centres are.
private const val CARD = 168f
private const val CARD_TOP = 30f
private const val CARD_SIDE_TOP = 46f
private const val CARD_APART = 112f
private const val CARD_TILT = 7f

/** One cover in a folder: which one ([card], 0 the first), where it stands (design px from the folder's middle and top), and how it moves out. */
private class Spot(
    val card: Int,
    val x: Float,
    val top: Float,
    val side: Float,
    val tilt: Float = 0f,
    val rise: Float = 22f,
    val slide: Float = 0f,
    val turn: Float = 0f,
    /** Drawn as a record, with the cover as its label. */
    val disc: Boolean = false,
)

/** The ways the covers can stand in a folder. */
private enum class FolderLook(val spots: List<Spot>) {
    /** A: the middle one higher and over the two at its sides, which lean out. */
    FAN(
        listOf(
            Spot(1, -CARD_APART, CARD_SIDE_TOP, CARD, -CARD_TILT, rise = 18f, slide = -24f, turn = -6.3f),
            Spot(2, CARD_APART, CARD_SIDE_TOP, CARD, CARD_TILT, rise = 18f, slide = 24f, turn = 6.3f),
            Spot(0, 0f, CARD_TOP, CARD, rise = 28f),
        ),
    ),

    /** B: a deck seen from the front: each one behind smaller and higher, all straight. */
    DECK(
        listOf(
            Spot(2, 0f, 8f, 130f, rise = 7f),
            Spot(1, 0f, 25f, 156f, rise = 13f),
            Spot(0, 0f, 45f, 184f, rise = 20f),
        ),
    ),

    /** C: side by side, straight, as on a shelf. */
    SHELF(
        listOf(
            Spot(1, -146f, 46f, 138f, rise = 22f, slide = -6f),
            Spot(2, 146f, 46f, 138f, rise = 22f, slide = 6f),
            Spot(0, 0f, 46f, 138f, rise = 28f),
        ),
    ),

    /** D: climbing from left to right, all leaning the same way, as records flicked through. */
    STAIRS(
        listOf(
            Spot(2, 112f, 30f, 166f, 10f, rise = 28f, slide = 12f, turn = 4f),
            Spot(1, 0f, 48f, 166f, 4f, rise = 22f, turn = 2f),
            Spot(0, -112f, 66f, 166f, -2f, rise = 16f, slide = -12f, turn = -2f),
        ),
    ),

    /** E: one large cover, and a record coming out of it with the second one for its label. */
    VINYL(
        listOf(
            Spot(1, 86f, 36f, 188f, rise = 16f, slide = 28f, turn = 70f, disc = true),
            Spot(0, -52f, 32f, 204f, -3f, rise = 26f, slide = -6f, turn = -3f),
        ),
    ),
}

/** The one in use. The others are kept, to go from one to another by this alone (their motion under the finger has not been tried on a phone). */
private val FOLDER_LOOK = FolderLook.FAN

/** A record: grooves round it, [label] at its middle and the spindle's hole. */
@Composable
private fun BoxScope.Record(side: Dp, label: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            val r = size.minDimension / 2f
            for (k in listOf(0.92f, 0.82f, 0.72f, 0.62f, 0.52f)) {
                drawCircle(Color.White.copy(alpha = 0.09f), radius = r * k, style = Stroke(width = 1.dp.toPx()))
            }
        },
    )
    Box(Modifier.align(Alignment.Center).size(side * 0.42f).clip(CircleShape)) { label() }
    Box(Modifier.align(Alignment.Center).size(side * 0.05f).clip(CircleShape).background(Color(0xFF0E0E10)))
}

/** The veil of the folder's front: the menus' charcoal, over what is behind it blurred. */
private val FrontVeil = Color(0xFF1C1C1E).copy(alpha = 0.58f)

/**
 * One of a folder's two silhouettes: a rounded card whose top steps from a high part to a low one in an S, as a file folder's tab does. [tabLeft]
 * puts the high part on the left (the front), else on the right (the back). All measures are shares of the width or design px given in pixels.
 */
private class FolderShape(
    private val highTop: Float,
    private val lowTop: Float,
    private val tabLeft: Boolean,
    private val corner: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val r = corner
        // The step runs between these two, as shares of the width.
        val from = if (tabLeft) 0.38f * w else 0.46f * w
        val to = from + 0.17f * w
        val left = if (tabLeft) highTop else lowTop
        val right = if (tabLeft) lowTop else highTop
        val mid = (from + to) / 2f
        val path = Path().apply {
            moveTo(0f, left + r)
            quadraticTo(0f, left, r, left)
            lineTo(from, left)
            cubicTo(mid, left, mid, right, to, right)
            lineTo(w - r, right)
            quadraticTo(w, right, w, right + r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Dirty-version key for gating [Folder] offscreen `inside` and `frost` [GraphicsLayer] recordings.
 * Re-recording is only triggered when the layer size, cover set/identity, async cover dirty counter,
 * or `out` fan animation progress actually changes.
 */
internal data class LibraryFolderLayerKey(
    val width: Int,
    val height: Int,
    val outProgress: Float,
    val coverSignature: Int,
    val dirtyVersion: Int = 0,
) {
    companion object {
        fun coverSignatureOf(vararg refs: Any?): Int {
            var h = 1
            for (ref in refs) {
                h = 31 * h + System.identityHashCode(ref)
            }
            return h
        }

        fun coverSignatureOf(refs: List<Any?>): Int {
            var h = 1
            for (i in refs.indices) {
                h = 31 * h + System.identityHashCode(refs[i])
            }
            return h
        }
    }
}

/** Stable holder for mutable menu anchor/bounds maps so [LibraryFoldersRoot] stays skippable. */
@androidx.compose.runtime.Stable
internal class LibraryMenuAnchors(
    val bounds: MutableMap<LibraryFilter, Rect>,
    val anchors: MutableMap<LibraryFilter, HeroAnchor>,
)

/**
 * The library's menu as folders, two by two (see [LibraryStyle.FOLDERS]): Statistiques, Playlists, Artistes, Albums, Morceaux and Genres. Each is a back
 * leaf, three cards standing in it, and a front of dark frosted glass that blurs them, with its name and its count. Under the finger the cards
 * rise out of the folder and fan; they stay out as the page opens and settle back on the way back.
 */
@Composable
internal fun LibraryFoldersRoot(
    counts: List<Pair<LibraryFilter, Int>>,
    favorites: PlaylistSummary?,
    statsWeek: com.ikko.aura.viewmodel.PeriodStatsSnapshot,
    playlists: List<PlaylistSummary>,
    customArtworks: Map<Long, String>,
    tracksById: Map<String, Track>,
    tracks: List<Track>,
    artists: List<Artist>,
    albums: List<Album>,
    genres: List<GenreEntry>,
    onOpen: (LibraryFilter, Rect) -> Unit,
    onOpenStats: () -> Unit,
    menuAnchors: LibraryMenuAnchors,
    scrollState: androidx.compose.foundation.ScrollState,
) {
    val u = designUnit()
    fun count(filter: LibraryFilter) = counts.firstOrNull { it.first == filter }?.second ?: 0
    val scrolls = rememberMenuScrolls(scrollState)
    val intFormat = remember { java.text.NumberFormat.getIntegerInstance(java.util.Locale.FRANCE) }

    // Three of each, the first in the middle and on top.
    val statsTracks = remember(statsWeek.topTracks, favorites, tracksById, tracks) {
        val fromStats = statsWeek.topTracks.asSequence().map { it.track }.distinctBy { it.albumId }.take(2).toList()
        if (fromStats.size >= 2) fromStats
        else (fromStats + favorites?.trackIds.orEmpty().asSequence().mapNotNull { tracksById[it] } + tracks.asSequence())
            .distinctBy { it.albumId }
            .take(2)
            .toList()
    }
    val otherPlaylists = remember(playlists) { playlists.filter { !it.isFavorites && it.trackCount > 0 }.take(3) }
    val topArtists = remember(artists) { artists.sortedByDescending { it.trackCount }.take(3) }
    val firstAlbums = remember(albums) { albums.take(3) }
    // The songs added last, of other records than the three the Albums folder shows.
    val songCovers = remember(tracks, firstAlbums, statsTracks) {
        val shown = firstAlbums.mapTo(HashSet()) { it.id }
        statsTracks.forEach { shown.add(it.albumId) }
        tracks.sortedByDescending { it.addedAtSec }.asSequence().filter { it.albumId !in shown }.distinctBy { it.albumId }.take(3).toList()
    }
    val genreCovers = remember(genres) {
        val seen = HashSet<Long>()
        genres.mapNotNull { genre -> genre.tracks.firstOrNull { seen.add(it.albumId) } }.take(3)
    }

    fun buildTrackCards(list: List<Track>, unit: Dp): List<@Composable BoxScope.(Dp) -> Unit> = list.map { track ->
        { side: Dp ->
            AlbumArt(
                uri = track.artworkUri, contentDescription = null, shape = RoundedCornerShape(unit * 24f), modifier = Modifier.fillMaxSize(),
                targetSizeDp = side, cacheKey = track.albumId.toString(),
            )
        }
    }

    val statsAccent = com.ikko.aura.ui.components.rememberPlayerAccent()
    val statsValues = remember(statsWeek.buckets) { statsWeek.buckets.map { it.playedMs } }
    val statsCards = remember(statsValues, statsTracks, statsAccent, u) {
        val chartCard: @Composable BoxScope.(Dp) -> Unit = { _ ->
            StatsFolderMiniGraphCard(values = statsValues, accent = statsAccent, corner = u * 24f)
        }
        listOf(chartCard) + buildTrackCards(statsTracks, u)
    }
    val statsCoverSig = remember(statsValues, statsTracks, statsAccent) {
        var h = statsValues.hashCode()
        h = 31 * h + statsAccent.hashCode()
        h = 31 * h + LibraryFolderLayerKey.coverSignatureOf(statsTracks)
        h
    }

    val playlistCards = remember(otherPlaylists, tracksById, customArtworks) {
        otherPlaylists.map<PlaylistSummary, @Composable BoxScope.(Dp) -> Unit> { playlist ->
            { _: Dp ->
                // Not playing: a mix's artwork that moves would be an animation behind a blur, at every frame.
                PlaylistSquareCover(playlist, tracksById, customArtworks[playlist.id], Modifier.fillMaxSize(), playing = false)
            }
        }
    }
    val playlistCoverSig = remember(otherPlaylists, tracksById, customArtworks) {
        var h = LibraryFolderLayerKey.coverSignatureOf(otherPlaylists)
        h = 31 * h + System.identityHashCode(tracksById)
        for (p in otherPlaylists) {
            h = 31 * h + (customArtworks[p.id]?.hashCode() ?: 0)
        }
        h
    }

    val artistCards = remember(topArtists) {
        topArtists.map<Artist, @Composable BoxScope.(Dp) -> Unit> { artist ->
            { side: Dp -> ArtistCard(artist, side) }
        }
    }
    val artistCoverSig = remember(topArtists) { LibraryFolderLayerKey.coverSignatureOf(topArtists) }

    val albumCards = remember(firstAlbums, u) {
        firstAlbums.map<Album, @Composable BoxScope.(Dp) -> Unit> { album ->
            { side: Dp ->
                AlbumArt(
                    uri = album.artworkUri, contentDescription = null, shape = RoundedCornerShape(u * 24f), modifier = Modifier.fillMaxSize(),
                    targetSizeDp = side, cacheKey = album.id.toString(),
                )
            }
        }
    }
    val albumCoverSig = remember(firstAlbums) { LibraryFolderLayerKey.coverSignatureOf(firstAlbums) }

    val songCards = remember(songCovers, u) { buildTrackCards(songCovers, u) }
    val songCoverSig = remember(songCovers) { LibraryFolderLayerKey.coverSignatureOf(songCovers) }

    val genreCards = remember(genreCovers, u) { buildTrackCards(genreCovers, u) }
    val genreCoverSig = remember(genreCovers) { LibraryFolderLayerKey.coverSignatureOf(genreCovers) }

    fun many(n: Int, one: String, several: String) = "${intFormat.format(n)} ${if (n > 1) several else one}"

    @Composable
    fun PageFolder(
        filter: LibraryFilter,
        modifier: Modifier,
        subtitle: String,
        icon: ImageVector,
        cards: List<@Composable BoxScope.(Dp) -> Unit>,
        coverSignature: Int,
        round: Boolean = false,
    ) {
        val bounds = remember { arrayOf(Rect.Zero) }
        val anchor = remember(filter, menuAnchors) { menuAnchors.anchors.getOrPut(filter) { HeroAnchor() } }
        val tripKey = libraryTripKey(filter)
        Folder(
            name = filterLabel(filter), subtitle = subtitle, icon = icon, cards = cards, coverSignature = coverSignature, round = round,
            tripKey = tripKey,
            modifier = modifier
                // Each folder steps back and clears from the touched one (the nearer first), and comes back from it.
                .heroRipple()
                .heroAnchor(tripKey, anchor)
                .onGloballyPositioned { bounds[0] = it.boundsInRoot(); menuAnchors.bounds[filter] = bounds[0] },
            onClick = remember(onOpen, filter) { { onOpen(filter, bounds[0]) } },
        )
    }

    // Statistiques opens like every other folder in the library: the whole menu ripples back from it
    // without flying text, and the translucent Statistiques page rises in its place.
    val hero = LocalHero.current
    val statsKey = com.ikko.aura.navigation.settingsTripKey("librarypage/stats")
    val statsAnchor = remember { HeroAnchor() }
    val statsSubtitle = remember(statsWeek.totalMs) {
        if (statsWeek.totalMs > 0L) "${com.ikko.aura.viewmodel.ListeningStatsCalculator.formatListeningTime(statsWeek.totalMs)} · 7j"
        else "Tes écoutes"
    }
    val openStats = remember(statsKey, hero, onOpenStats) {
        {
            if (hero.begin(
                    key = statsKey, uri = null, cacheKey = null, cover = statsAnchor, radiusPx = 0f,
                    title = null, sub = null, drawCover = false,
                )
            ) onOpenStats()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, enabled = scrolls)
            .padding(top = u * GRID_TOP, bottom = com.ikko.aura.ui.theme.LocalMiniPlayerTop.current + u * 22f)
            .padding(horizontal = u * PageHeader.MARGIN),
        verticalArrangement = Arrangement.spacedBy(u * FOLDER_GAP),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(u * 22f)) {
            Folder(
                name = "Statistiques", subtitle = statsSubtitle, icon = CupertinoIcons.ChartBar,
                cards = statsCards, coverSignature = statsCoverSig,
                tripKey = statsKey,
                modifier = Modifier.weight(1f).heroRipple().heroAnchor(statsKey, statsAnchor),
                onClick = openStats,
            )
            PageFolder(
                LibraryFilter.PLAYLISTS, Modifier.weight(1f), many(count(LibraryFilter.PLAYLISTS), "playlist", "playlists"), CupertinoIcons.PlaylistMusic,
                playlistCards, playlistCoverSig,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(u * 22f)) {
            PageFolder(
                LibraryFilter.ARTISTS, Modifier.weight(1f), many(count(LibraryFilter.ARTISTS), "artiste", "artistes"), CupertinoIcons.PersonFilled,
                artistCards, artistCoverSig, round = true,
            )
            PageFolder(
                LibraryFilter.ALBUMS, Modifier.weight(1f), many(count(LibraryFilter.ALBUMS), "album", "albums"), CupertinoIcons.AlbumFilled,
                albumCards, albumCoverSig,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(u * 22f)) {
            PageFolder(
                LibraryFilter.TRACKS, Modifier.weight(1f), many(count(LibraryFilter.TRACKS), "titre", "titres"), CupertinoIcons.MusicNote,
                songCards, songCoverSig,
            )
            PageFolder(
                LibraryFilter.GENRES, Modifier.weight(1f), many(count(LibraryFilter.GENRES), "genre", "genres"), CupertinoIcons.Headphones,
                genreCards, genreCoverSig,
            )
        }
    }
}

/** Mini translucent spline card peeking out of the Statistiques folder in Bibliothèque. */
@Composable
private fun StatsFolderMiniGraphCard(
    values: List<Long>,
    accent: Color,
    corner: Dp,
) {
    val shape = RoundedCornerShape(corner)
    val bright = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.35f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF1A1B26),
                        Color(0xFF11121A),
                    ),
                ),
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape),
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val pts = if (values.any { it > 0L } && values.size >= 2) {
                val maxV = values.maxOf { it }.coerceAtLeast(1L).toFloat()
                values.map { (it / maxV).coerceIn(0.08f, 1f) }
            } else {
                // Tasteful preview wave before the first listens are recorded
                listOf(0.24f, 0.42f, 0.34f, 0.68f, 0.56f, 0.86f, 0.72f)
            }
            val padX = size.width * 0.10f
            val topY = size.height * 0.24f
            val baseY = size.height * 0.76f
            val chartW = size.width - padX * 2f
            val chartH = baseY - topY
            val step = chartW / (pts.size - 1).coerceAtLeast(1)

            val path = Path()
            for (i in pts.indices) {
                val x = padX + i * step
                val y = baseY - pts[i] * chartH
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    val prevX = padX + (i - 1) * step
                    val prevY = baseY - pts[i - 1] * chartH
                    val midX = (prevX + x) * 0.5f
                    path.cubicTo(midX, prevY, midX, y, x, y)
                }
            }
            val fill = Path().apply {
                addPath(path)
                lineTo(padX + chartW, size.height)
                lineTo(padX, size.height)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.48f), Color.Transparent),
                    startY = topY,
                    endY = size.height,
                ),
            )
            drawPath(
                path = path,
                color = bright,
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
        }
    }
}

/** One folder: the back leaf and the covers standing in it (what the front blurs), then the front with its name, its count and its glyph. */
@Composable
private fun Folder(
    name: String,
    subtitle: String,
    icon: ImageVector,
    cards: List<@Composable BoxScope.(Dp) -> Unit>,
    coverSignature: Int,
    modifier: Modifier,
    onClick: () -> Unit,
    round: Boolean = false,
    /** Hero trip key of the page this folder opens, so its covers stay out until the page starts closing. */
    tripKey: String? = null,
    /** For the words that travel to the page of what the folder opens. */
    titleModifier: Modifier = Modifier,
    subModifier: Modifier = Modifier,
) {
    val u = designUnit()
    val density = LocalDensity.current
    val ink = com.ikko.aura.ui.theme.rememberListInk()
    val back = remember(u, density) {
        with(density) { FolderShape(highTop = (u * 20f).toPx(), lowTop = (u * 48f).toPx(), tabLeft = false, corner = (u * 36f).toPx()) }
    }
    val front = remember(u, density) {
        with(density) { FolderShape(highTop = (u * 108f).toPx(), lowTop = (u * 134f).toPx(), tabLeft = true, corner = (u * 36f).toPx()) }
    }
    val hero = LocalHero.current
    val activeTrip by remember(hero, tripKey) {
        derivedStateOf {
            tripKey != null && hero.key == tripKey &&
                (hero.phase == HeroPhase.Opening || hero.phase == HeroPhase.Settled)
        }
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // A tap is often over before the press has shown: the covers go out for the tap itself, and stay out while the page is open,
    // then settle back as the page closes.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(opened) {
        if (opened) {
            kotlinx.coroutines.delay(250)
            opened = false
        }
    }
    val out = animateFloatAsState(
        targetValue = if (pressed || opened || activeTrip) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f),
        label = "folder-cards",
    )
    // What the front blurs: the back leaf and the covers, kept as a layer of their own, and the same layer drawn again, small and blurred, in the
    // front. The background is not in it (it moves thirty times a second): where there is no cover the veil alone lies over it. Neither layer cares
    // where the folder is on the screen: the glass's own backdrop works it out from that, and was made again for the six of them at every frame of a
    // swipe between the pages (43 % of the frames late).
    val inside = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    val cardLayer = rememberGraphicsLayer()
    remember(cardLayer) {
        // Offscreen materializes the recorded DisplayList into a persistent GPU texture (HardwareLayer),
        // so swiping Home <-> Library blits 6 cached textures (<0.3ms) instead of re-running 18 rotated
        // Offscreen card layers + 6 BlurEffects + 6 Bézier clipPaths on every swipe frame.
        cardLayer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        true
    }
    val layerTracker = remember { com.ikko.aura.ui.components.FolderLayerTracker() }
    val lastInsideKey = remember(inside, u, density) { arrayOfNulls<LibraryFolderLayerKey>(1) }
    val lastFrostKey = remember(frost, u, density) { arrayOfNulls<LibraryFolderLayerKey>(1) }
    val lastCardKey = remember(cardLayer, u, density) { arrayOfNulls<LibraryFolderLayerKey>(1) }
    val cardMetaSig = remember(name, subtitle, ink.title, ink.secondary) {
        var h = name.hashCode()
        h = 31 * h + subtitle.hashCode()
        h = 31 * h + ink.title.hashCode()
        h = 31 * h + ink.secondary.hashCode()
        h
    }
    val blurPx = with(density) { 16.dp.toPx() } * FRONT_SCALE
    remember(frost, blurPx) {
        frost.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
        frost.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.5f) })
        true
    }
    Box(
        modifier
            .height(u * FOLDER_HEIGHT)
            .clickable(interactionSource = source, indication = null) { opened = true; onClick() }
            // Kept as one cached GraphicsLayer picture, re-recorded only when something inside actually changes.
            // Eliminates 6 per-frame saveLayer FBO switches + Bézier clipPaths + text/icon redraws during swipes.
            // Taller than the folder by FOLDER_HEADROOM so rising covers at the top of their spring are never clipped.
            .headroom(u * FOLDER_HEADROOM)
            .drawWithContent {
                val w = size.width.toInt()
                val h = size.height.toInt()
                if (w > 0 && h > 0) {
                    val key = LibraryFolderLayerKey(
                        width = w,
                        height = h,
                        outProgress = out.value,
                        coverSignature = 31 * coverSignature + cardMetaSig,
                        dirtyVersion = layerTracker.version,
                    )
                    if (lastCardKey[0] != key) {
                        cardLayer.record { this@drawWithContent.drawContent() }
                        lastCardKey[0] = key
                    }
                    drawLayer(cardLayer)
                }
            }
            .padding(top = u * FOLDER_HEADROOM),
    ) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                val w = size.width.toInt()
                val h = size.height.toInt()
                if (w > 0 && h > 0) {
                    val key = LibraryFolderLayerKey(
                        width = w,
                        height = h,
                        outProgress = out.value,
                        coverSignature = coverSignature,
                        dirtyVersion = layerTracker.version,
                    )
                    if (lastInsideKey[0] != key) {
                        inside.record { this@drawWithContent.drawContent() }
                        lastInsideKey[0] = key
                    }
                    drawLayer(inside)
                }
            },
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.ikko.aura.ui.components.LocalFolderLayerTracker provides layerTracker,
            ) {
            Box(Modifier.fillMaxSize().drawBehind { drawOutline(back.createOutline(size, layoutDirection, this), Color.White.copy(alpha = 0.09f)) })
            // Where each cover stands, from the one at the back to the one on top (see FolderLook).
            val look = FOLDER_LOOK
            for (spot in look.spots) {
                val card = cards.getOrNull(spot.card) ?: continue
                val shape = if (round || spot.disc) CircleShape else RoundedCornerShape(u * 24f)
                val pad = 4f
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(x = u * spot.x, y = u * (spot.top - pad))
                        .requiredSize(u * (spot.side + pad * 2f))
                        .graphicsLayer {
                            // Out of the folder: up, and as its look has it, further apart and more tilted.
                            // Offscreen with transparent padding lets the GPU rotate a filtered texture so
                            // tilted side cards keep smooth anti-aliased edges instead of jagged clip borders.
                            val p = out.value
                            val rot = spot.tilt + spot.turn * p
                            compositingStrategy = if (kotlin.math.abs(rot) > 0.05f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                            translationY = -(u * spot.rise).toPx() * p
                            translationX = (u * spot.slide).toPx() * p
                            rotationZ = rot
                            val grow = 1f + 0.04f * p
                            scaleX = grow
                            scaleY = grow
                        }
                        .padding(u * pad)
                        .clip(shape)
                        .background(if (spot.disc) Color(0xFF0E0E10) else Color(0xFF2A2A31))
                        .border(u * 1.5f, Color.White.copy(alpha = if (spot.disc) 0.18f else 0.28f), shape),
                ) {
                    if (spot.disc) Record(u * spot.side) { card(u * spot.side) } else card(u * spot.side)
                }
            }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The front gives a little under the finger, as a cover being opened.
                    scaleY = 1f - 0.035f * out.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .drawWithCache {
                    val path = (front.createOutline(size, layoutDirection, this) as Outline.Generic).path
                    val small = IntSize(
                        (size.width * FRONT_SCALE).toInt().coerceAtLeast(1), (size.height * FRONT_SCALE).toInt().coerceAtLeast(1),
                    )
                    onDrawBehind {
                        val key = LibraryFolderLayerKey(
                            width = small.width,
                            height = small.height,
                            outProgress = out.value,
                            coverSignature = coverSignature,
                            dirtyVersion = layerTracker.version,
                        )
                        if (lastFrostKey[0] != key) {
                            frost.record(small) { scale(FRONT_SCALE, FRONT_SCALE, pivot = Offset.Zero) { drawLayer(inside) } }
                            lastFrostKey[0] = key
                        }
                        clipPath(path) {
                            scale(size.width / small.width, size.height / small.height, pivot = Offset.Zero) { drawLayer(frost) }
                            drawRect(FrontVeil)
                        }
                    }
                }
                // The lit edge of the app's glass, measured over the front's own height: along its top (the tab and its step) and, fainter, its foot. (The
                // pills' own, measured over the whole folder, had faded out by the front's top.)
                .drawWithCache {
                    val outline = front.createOutline(size, layoutDirection, this)
                    val from = (u * 108f).toPx()
                    val light = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.34f),
                        0.22f to Color.White.copy(alpha = 0.10f),
                        0.55f to Color.White.copy(alpha = 0.03f),
                        1f to Color.White.copy(alpha = 0.18f),
                        startY = from, endY = size.height,
                    )
                    val line = Stroke(width = 1.5.dp.toPx())
                    onDrawBehind { drawOutline(outline, light, style = line) }
                },
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = u * 30f, bottom = u * 18f, end = u * 104f)) {
                Text(name, color = ink.title, style = folderTitleStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = titleModifier)
                Text(subtitle, color = ink.secondary, style = folderSubStyle(), maxLines = 1, modifier = subModifier)
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = u * 22f, bottom = u * 24f)
                    .size(u * 70f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(u * 36f)) }
        }
    }
}

/** The room over a folder in its picture, in design px: more than the covers ever rise past its top (the spring's overshoot included). */
private const val FOLDER_HEADROOM = 28f

/** Makes what is inside [extra] taller than this place, the surplus above it: nothing around moves. */
private fun Modifier.headroom(extra: Dp): Modifier = this.layout { measurable, constraints ->
    val surplus = extra.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minHeight = constraints.minHeight + surplus, maxHeight = constraints.maxHeight + surplus),
    )
    layout(placeable.width, placeable.height - surplus) { placeable.place(0, -surplus) }
}

@Composable
private fun folderTitleStyle(): TextStyle =
    TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(42f), lineHeight = designSp(50f))

@Composable
private fun folderSubStyle(): TextStyle = TextStyle(
    fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(29f), lineHeight = designSp(36f), fontFeatureSettings = "tnum",
)

/**
 * Whether a menu that may fit on the screen has anything to scroll. While it has not, it must not take the vertical drag: what a scroll is given it
 * passes up, and the header above hides on any of it, moved or not.
 */
@Composable
internal fun rememberMenuScrolls(state: androidx.compose.foundation.ScrollState): Boolean {
    val scrolls by remember(state) { derivedStateOf { state.maxValue > 0 && state.maxValue != Int.MAX_VALUE } }
    return scrolls
}

/** The front's blur is run on a third of the side: it hides it. */
private const val FRONT_SCALE = 0.33f

/** An artist's photo, or their first letter while there is none. */
@Composable
private fun BoxScope.ArtistCard(artist: Artist, side: Dp) {
    Text(
        artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
        color = Color(0xFFC4C4CD), fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(64f),
        modifier = Modifier.align(Alignment.Center),
    )
    val photo = com.ikko.aura.data.rememberArtistImage(artist.name)
    val folderTracker = com.ikko.aura.ui.components.LocalFolderLayerTracker.current
    if (folderTracker != null) {
        remember(photo) {
            folderTracker.markDirty()
            true
        }
    }
    photo?.let { resolved ->
        AlbumArt(
            uri = resolved, contentDescription = artist.name, shape = CircleShape, modifier = Modifier.fillMaxSize(),
            targetSizeDp = side, cacheKey = resolved.toString(),
        )
    }
}
