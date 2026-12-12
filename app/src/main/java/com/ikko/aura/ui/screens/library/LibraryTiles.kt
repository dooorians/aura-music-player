package com.ikko.aura.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.ikko.aura.ui.components.pressScale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.LibraryFilter

/** How many covers a tile shows. */
private const val TILE_COVERS = 4

/** The tiles' heights and the rooms between them, in design px: the grid ends above the mini player without a scroll on the 1080 x 1240 screen. */
private const val GRID_TOP = PageHeader.BAR_TOP + PageHeader.BAR_HEIGHT + 24f
private const val COVER_TILE = 270f
private const val PLAIN_TILE = 200f
private const val TILE_GAP = 22f

/** The room over the last row, which stands a little apart: it is the tiles with no covers. */
private const val PLAIN_GAP = 34f
private const val COVER = 84f
private const val COVER_STEP = 52f

/**
 * The library's menu as tiles of glass, two by two (see [LibraryStyle.TILES]): Favoris, Playlists, Artistes and Albums, each with a few of its covers
 * laid over one another at its foot, then Morceaux and Genres, shorter and with none. Each tile has its name at its top, its glyph large and faint in
 * its far corner, and its count large and faint at its foot. The pages open from their tile as they did from their row; Favoris is a playlist's page.
 */
@Composable
internal fun LibraryTilesRoot(
    counts: List<Pair<LibraryFilter, Int>>,
    favorites: PlaylistSummary?,
    playlists: List<PlaylistSummary>,
    customArtworks: Map<Long, String>,
    tracksById: Map<String, Track>,
    artists: List<Artist>,
    albums: List<Album>,
    onOpen: (LibraryFilter, Rect) -> Unit,
    onOpenFavorites: () -> Unit,
    rowBounds: MutableMap<LibraryFilter, Rect>,
    rowAnchors: MutableMap<LibraryFilter, HeroAnchor>,
    scrollState: androidx.compose.foundation.ScrollState,
) {
    val u = designUnit()
    fun count(filter: LibraryFilter) = counts.firstOrNull { it.first == filter }?.second ?: 0

    // A few of each: the records of the hearts, the playlists but Favoris, the artists with the most songs, the albums added last.
    val favoriteCovers = remember(favorites, tracksById) {
        favorites?.trackIds.orEmpty().asSequence().mapNotNull { tracksById[it] }.distinctBy { it.albumId }.take(TILE_COVERS).toList()
    }
    val otherPlaylists = remember(playlists) { playlists.filter { !it.isFavorites && it.trackCount > 0 }.take(TILE_COVERS) }
    val topArtists = remember(artists) { artists.sortedByDescending { it.trackCount }.take(TILE_COVERS) }
    val albumCovers = remember(albums) { albums.take(TILE_COVERS) }

    @Composable
    fun PageTile(filter: LibraryFilter, modifier: Modifier, height: Float, icon: ImageVector, covers: (@Composable () -> Unit)? = null) {
        val bounds = remember { arrayOf(Rect.Zero) }
        val anchor = remember(filter) { rowAnchors.getOrPut(filter) { HeroAnchor() } }
        GlassTile(
            name = filterLabel(filter), count = count(filter), icon = icon, height = u * height,
            modifier = modifier
                // Each tile steps back and clears from the touched one (the nearer first), and comes back from it.
                .heroRipple()
                .heroAnchor(libraryTripKey(filter), anchor)
                .onGloballyPositioned { bounds[0] = it.boundsInRoot(); rowBounds[filter] = bounds[0] },
            onClick = { onOpen(filter, bounds[0]) },
            covers = covers,
        )
    }

    val scrolls = rememberMenuScrolls(scrollState)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, enabled = scrolls, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling())
            .padding(top = u * GRID_TOP, bottom = com.ikko.aura.ui.theme.LocalMiniPlayerTop.current + u * 24f)
            .padding(horizontal = u * PageHeader.MARGIN),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(u * TILE_GAP)) {
            GlassTile(
                name = "Favoris", count = favorites?.trackCount ?: 0, icon = CupertinoIcons.StarFilled, height = u * COVER_TILE,
                modifier = Modifier.weight(1f).heroRipple(),
                onClick = onOpenFavorites,
                covers = {
                    Fan(favoriteCovers.size) { i, shape ->
                        val track = favoriteCovers[i]
                        AlbumArt(
                            uri = track.artworkUri, contentDescription = null, shape = shape, modifier = Modifier.fillMaxSize(),
                            targetSizeDp = u * COVER, cacheKey = track.albumId.toString(),
                        )
                    }
                },
            )
            PageTile(LibraryFilter.PLAYLISTS, Modifier.weight(1f), COVER_TILE, CupertinoIcons.PlaylistMusic) {
                Fan(otherPlaylists.size) { i, _ ->
                    val playlist = otherPlaylists[i]
                    // Not playing: a mix's artwork that moves would be four animations on the menu.
                    PlaylistSquareCover(playlist, tracksById, customArtworks[playlist.id], Modifier.fillMaxSize(), playing = false)
                }
            }
        }
        Spacer(Modifier.height(u * TILE_GAP))
        Row(horizontalArrangement = Arrangement.spacedBy(u * TILE_GAP)) {
            PageTile(LibraryFilter.ARTISTS, Modifier.weight(1f), COVER_TILE, CupertinoIcons.PersonFilled) {
                Fan(topArtists.size, round = true) { i, _ -> ArtistDot(topArtists[i], u * COVER) }
            }
            PageTile(LibraryFilter.ALBUMS, Modifier.weight(1f), COVER_TILE, CupertinoIcons.AlbumFilled) {
                Fan(albumCovers.size) { i, shape ->
                    val album = albumCovers[i]
                    AlbumArt(
                        uri = album.artworkUri, contentDescription = null, shape = shape, modifier = Modifier.fillMaxSize(),
                        targetSizeDp = u * COVER, cacheKey = album.id.toString(),
                    )
                }
            }
        }
        Spacer(Modifier.height(u * PLAIN_GAP))
        Row(horizontalArrangement = Arrangement.spacedBy(u * TILE_GAP)) {
            PageTile(LibraryFilter.TRACKS, Modifier.weight(1f), PLAIN_TILE, CupertinoIcons.MusicNote)
            PageTile(LibraryFilter.GENRES, Modifier.weight(1f), PLAIN_TILE, CupertinoIcons.Headphones)
        }
    }
}

/** One tile: the buttons' glass (its lit edge and all), the name, the glyph and the count large and faint behind, and the covers at its foot. */
@Composable
private fun GlassTile(
    name: String,
    count: Int,
    icon: ImageVector,
    height: Dp,
    modifier: Modifier,
    onClick: () -> Unit,
    covers: (@Composable () -> Unit)? = null,
) {
    val u = designUnit()
    val ink = com.ikko.aura.ui.theme.rememberListInk()
    val shape = remember(u) { RoundedCornerShape(u * 38f) }
    Box(
        modifier
            .height(height)
            .pressScale()
            .wispGlass(shape, resolutionScale = 0.60f)
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        // The glyph, out past the corner it sits in.
        Icon(
            icon, null, tint = Color.White.copy(alpha = 0.10f),
            modifier = Modifier.align(Alignment.TopEnd).offset(x = u * 26f, y = -u * 14f).size(u * 150f).rotate(14f),
        )
        // The count, its foot cut by the tile's. Measured free of the tile, so that the cut is the tile's edge and not the line's box.
        Text(
            java.text.NumberFormat.getIntegerInstance(java.util.Locale.FRANCE).format(count),
            color = Color.White.copy(alpha = 0.16f),
            style = TextStyle(
                fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(114f), lineHeight = designSp(114f),
                letterSpacing = designSp(114f * -0.04f), fontFeatureSettings = "tnum",
            ),
            maxLines = 1, softWrap = false,
            modifier = Modifier.align(Alignment.BottomStart).wrapContentSize(Alignment.BottomStart, unbounded = true).offset(x = u * 24f, y = u * 22f),
        )
        Text(
            name, color = ink.title,
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(44f), lineHeight = designSp(54f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(start = u * 30f, top = u * 24f, end = u * 24f),
        )
        if (covers != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = u * 22f, bottom = u * 22f)) { covers() }
        }
    }
}

/** [count] small covers laid over one another from left to right, each with a thin dark ring that parts it from the one under it. */
@Composable
private fun Fan(count: Int, round: Boolean = false, cover: @Composable BoxScope.(Int, RoundedCornerShape) -> Unit) {
    if (count == 0) return
    val u = designUnit()
    val corners = remember(u) { RoundedCornerShape(u * 16f) }
    val shape = if (round) CircleShape else corners
    Box(Modifier.size(width = u * (COVER + COVER_STEP * (count - 1)), height = u * COVER)) {
        for (i in 0 until count) {
            Box(
                Modifier
                    .offset(x = u * (COVER_STEP * i))
                    .size(u * COVER)
                    .clip(shape)
                    .background(Color(0xFF1F1F27))
                    .border(u * 2.5f, Color.Black.copy(alpha = 0.35f), shape),
            ) { cover(i, shape) }
        }
    }
}

/** An artist's photo in a circle, or their first letter while there is none. */
@Composable
private fun BoxScope.ArtistDot(artist: Artist, size: Dp) {
    Text(
        artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
        color = Color(0xFFC4C4CD), fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(38f),
        modifier = Modifier.align(Alignment.Center),
    )
    com.ikko.aura.data.rememberArtistImage(artist.name)?.let { photo ->
        AlbumArt(
            uri = photo, contentDescription = artist.name, shape = CircleShape, modifier = Modifier.fillMaxSize(),
            targetSizeDp = size, cacheKey = photo.toString(),
        )
    }
}
