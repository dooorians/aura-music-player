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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
 * The library's menu as folders, two by two (see [LibraryStyle.FOLDERS]): Favoris, Playlists, Artistes, Albums, Morceaux and Genres. Each is a back
 * leaf, three of its covers standing in it, and a front of dark frosted glass that blurs them, with its name and its count. Under the finger the covers
 * rise out of the folder and fan; they stay out as the page opens and settle back on the way back.
 */
@Composable
internal fun LibraryFoldersRoot(
    counts: List<Pair<LibraryFilter, Int>>,
    favorites: PlaylistSummary?,
    playlists: List<PlaylistSummary>,
    customArtworks: Map<Long, String>,
    tracksById: Map<String, Track>,
    tracks: List<Track>,
    artists: List<Artist>,
    albums: List<Album>,
    genres: List<GenreEntry>,
    onOpen: (LibraryFilter, Rect) -> Unit,
    onOpenFavorites: () -> Unit,
    rowBounds: MutableMap<LibraryFilter, Rect>,
    rowAnchors: MutableMap<LibraryFilter, HeroAnchor>,
    scrollState: androidx.compose.foundation.ScrollState,
) {
    val u = designUnit()
    fun count(filter: LibraryFilter) = counts.firstOrNull { it.first == filter }?.second ?: 0

    // Three of each, the first in the middle and on top.
    val favoriteTracks = remember(favorites, tracksById) {
        favorites?.trackIds.orEmpty().asSequence().mapNotNull { tracksById[it] }.distinctBy { it.albumId }.take(3).toList()
    }
    val otherPlaylists = remember(playlists) { playlists.filter { !it.isFavorites && it.trackCount > 0 }.take(3) }
    val topArtists = remember(artists) { artists.sortedByDescending { it.trackCount }.take(3) }
    val firstAlbums = remember(albums) { albums.take(3) }
    // The songs added last, of other records than the three the Albums folder shows.
    val songCovers = remember(tracks, firstAlbums, favoriteTracks) {
        val shown = firstAlbums.mapTo(HashSet()) { it.id }
        favoriteTracks.forEach { shown.add(it.albumId) }
        tracks.sortedByDescending { it.addedAtSec }.asSequence().filter { it.albumId !in shown }.distinctBy { it.albumId }.take(3).toList()
    }
    val genreCovers = remember(genres) {
        val seen = HashSet<Long>()
        genres.mapNotNull { genre -> genre.tracks.firstOrNull { seen.add(it.albumId) } }.take(3)
    }

    @Composable
    fun trackCards(list: List<Track>): List<@Composable BoxScope.(Dp) -> Unit> = list.map { track ->
        { side: Dp ->
            AlbumArt(
                uri = track.artworkUri, contentDescription = null, shape = RoundedCornerShape(u * 24f), modifier = Modifier.fillMaxSize(),
                targetSizeDp = side, cacheKey = track.albumId.toString(),
            )
        }
    }

    fun number(n: Int) = java.text.NumberFormat.getIntegerInstance(java.util.Locale.FRANCE).format(n)
    fun many(n: Int, one: String, several: String) = "${number(n)} ${if (n > 1) several else one}"

    @Composable
    fun PageFolder(filter: LibraryFilter, modifier: Modifier, subtitle: String, icon: ImageVector, cards: List<@Composable BoxScope.(Dp) -> Unit>, round: Boolean = false) {
        val bounds = remember { arrayOf(Rect.Zero) }
        val anchor = remember(filter) { rowAnchors.getOrPut(filter) { HeroAnchor() } }
        Folder(
            name = filterLabel(filter), subtitle = subtitle, icon = icon, cards = cards, round = round,
            modifier = modifier
                // Each folder steps back and clears from the touched one (the nearer first), and comes back from it.
                .heroRipple()
                .heroAnchor(libraryTripKey(filter), anchor)
                .onGloballyPositioned { bounds[0] = it.boundsInRoot(); rowBounds[filter] = bounds[0] },
            onClick = { onOpen(filter, bounds[0]) },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(top = u * GRID_TOP, bottom = com.ikko.aura.ui.theme.LocalMiniPlayerTop.current + u * 22f)
            .padding(horizontal = u * PageHeader.MARGIN),
        verticalArrangement = Arrangement.spacedBy(u * FOLDER_GAP),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(u * 22f)) {
            Folder(
                name = "Favoris", subtitle = many(favorites?.trackCount ?: 0, "titre", "titres"), icon = CupertinoIcons.StarFilled,
                cards = trackCards(favoriteTracks), modifier = Modifier.weight(1f).heroRipple(), onClick = onOpenFavorites,
            )
            PageFolder(
                LibraryFilter.PLAYLISTS, Modifier.weight(1f), many(count(LibraryFilter.PLAYLISTS), "playlist", "playlists"), CupertinoIcons.PlaylistMusic,
                otherPlaylists.map { playlist ->
                    { _: Dp ->
                        // Not playing: a mix's artwork that moves would be an animation behind a blur, at every frame.
                        PlaylistSquareCover(playlist, tracksById, customArtworks[playlist.id], Modifier.fillMaxSize(), playing = false)
                    }
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(u * 22f)) {
            PageFolder(
                LibraryFilter.ARTISTS, Modifier.weight(1f), many(count(LibraryFilter.ARTISTS), "artiste", "artistes"), CupertinoIcons.PersonFilled,
                topArtists.map { artist -> { side: Dp -> ArtistCard(artist, side) } }, round = true,
            )
            PageFolder(
                LibraryFilter.ALBUMS, Modifier.weight(1f), many(count(LibraryFilter.ALBUMS), "album", "albums"), CupertinoIcons.AlbumFilled,
                firstAlbums.map { album ->
                    { side: Dp ->
                        AlbumArt(
                            uri = album.artworkUri, contentDescription = null, shape = RoundedCornerShape(u * 24f), modifier = Modifier.fillMaxSize(),
                            targetSizeDp = side, cacheKey = album.id.toString(),
                        )
                    }
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(u * 22f)) {
            PageFolder(
                LibraryFilter.TRACKS, Modifier.weight(1f), many(count(LibraryFilter.TRACKS), "titre", "titres"), CupertinoIcons.MusicNote,
                trackCards(songCovers),
            )
            PageFolder(
                LibraryFilter.GENRES, Modifier.weight(1f), many(count(LibraryFilter.GENRES), "genre", "genres"), CupertinoIcons.Headphones,
                trackCards(genreCovers),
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
    modifier: Modifier,
    onClick: () -> Unit,
    round: Boolean = false,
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
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // A tap is often over before the press has shown: the covers go out for the tap itself, and stay out while the page takes over.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(opened) {
        if (opened) {
            kotlinx.coroutines.delay(700)
            opened = false
        }
    }
    val out = animateFloatAsState(
        targetValue = if (pressed || opened) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f),
        label = "folder-cards",
    )
    // What the front blurs: the back leaf and the covers, kept as a layer of their own, and the same layer drawn again, small and blurred, in the
    // front. The background is not in it (it moves thirty times a second): where there is no cover the veil alone lies over it. Neither layer cares
    // where the folder is on the screen: the glass's own backdrop works it out from that, and was made again for the six of them at every frame of a
    // swipe between the pages (43 % of the frames late).
    val inside = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    val blurPx = with(density) { 16.dp.toPx() } * FRONT_SCALE
    remember(frost, blurPx) {
        frost.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
        frost.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.5f) })
        true
    }
    Box(
        modifier
            .height(u * FOLDER_HEIGHT)
            // Kept as one picture, made again only when something in it moves. Drawn afresh, its curved shapes and its tilted, rounded covers were
            // worked out again for the six folders at every frame of the screen. (The covers rise within the folder's bounds, which such a layer cuts.)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clickable(interactionSource = source, indication = null) { opened = true; onClick() },
    ) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                inside.record { this@drawWithContent.drawContent() }
                drawLayer(inside)
            },
        ) {
            Box(Modifier.fillMaxSize().drawBehind { drawOutline(back.createOutline(size, layoutDirection, this), Color.White.copy(alpha = 0.09f)) })
            // The two at the sides first, the first of the list last: it is in the middle, over them.
            val places = listOf(1 to -1, 2 to 1, 0 to 0)
            for ((index, side) in places) {
                val card = cards.getOrNull(index) ?: continue
                val shape = if (round) CircleShape else RoundedCornerShape(u * 24f)
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(x = u * (CARD_APART * side), y = u * if (side == 0) CARD_TOP else CARD_SIDE_TOP)
                        .size(u * CARD)
                        .graphicsLayer {
                            // Out of the folder: up, further apart and more tilted, the middle one the highest.
                            val p = out.value
                            translationY = -(u * if (side == 0) 28f else 18f).toPx() * p
                            translationX = (u * 24f).toPx() * side * p
                            rotationZ = CARD_TILT * side * (1f + 0.9f * p)
                            val grow = 1f + 0.04f * p
                            scaleX = grow
                            scaleY = grow
                        }
                        .clip(shape)
                        .background(Color(0xFF2A2A31))
                        .border(u * 1.5f, Color.White.copy(alpha = 0.28f), shape),
                ) { card(u * CARD) }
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
                        frost.record(small) { scale(FRONT_SCALE, FRONT_SCALE, pivot = Offset.Zero) { drawLayer(inside) } }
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
                Text(
                    name, color = ink.title,
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(42f), lineHeight = designSp(50f)),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle, color = ink.secondary,
                    style = TextStyle(
                        fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(29f), lineHeight = designSp(36f),
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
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
    com.ikko.aura.data.rememberArtistImage(artist.name)?.let { photo ->
        AlbumArt(
            uri = photo, contentDescription = artist.name, shape = CircleShape, modifier = Modifier.fillMaxSize(),
            targetSizeDp = side, cacheKey = photo.toString(),
        )
    }
}
