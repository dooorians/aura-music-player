package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.layout
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.DownloadEntry
import com.ikko.aura.source.ytm.DownloadState
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What a long press landed on. The menu's contents follow from it. */
@androidx.compose.runtime.Immutable
sealed interface LibraryContextTarget {
    data class TrackTarget(val track: Track) : LibraryContextTarget
    data class AlbumTarget(val album: Album, val tracks: List<Track>) : LibraryContextTarget

    /** An album of an external source, not in the library: its songs are fetched when an action needs them. */
    data class RemoteAlbumTarget(
        val ref: String?, val title: String, val artist: String, val artworkUrl: String?,
        /** The songs, when the source gave them with the album and it has no page to fetch them from. */
        val tracks: List<Track> = emptyList(),
    ) : LibraryContextTarget
}

/**
 * Everything you can do to a track or an album without leaving the list, as BitChord lays it out: the screen behind goes dark
 * and soft, a card shows what was pressed (a song's cover and names, or an album's large cover), and under it a panel of
 * actions in groups. A song's panel begins with three quick answers (J'aime, Je n'aime pas, Partager). The panel is the
 * three-dots menu's own - its colour taken from the page, its rim and light edge - and scrolls, fading at its ends, when it
 * is taller than the screen allows.
 *
 * Deletion is last and red, and it is the only entry that leads anywhere destructive: it hands off to the system's own
 * confirmation, which is both required on modern Android for media the app did not write and the right place for that
 * decision to be made.
 */
@Composable
fun MediaContextSheet(
    target: LibraryContextTarget,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    playlists: List<com.ikko.aura.data.playlist.PlaylistSummary> = emptyList(),
    recentPlaylistIds: List<Long> = emptyList(),
    onSelectPlaylist: ((com.ikko.aura.data.playlist.PlaylistSummary) -> Unit)? = null,
    onCreatePlaylist: (() -> Unit)? = null,
    onOpenAlbum: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenArtistNamed: (String) -> Unit = { onOpenArtist() },
    onDelete: () -> Unit,
    /** A song streamed from an external source: no file to delete, and its album is looked up when asked. */
    streamed: Boolean = false,
    keptInLibrary: Boolean = false,
    onToggleKeep: () -> Unit = {},
    streamedHasAlbum: Boolean = false,
    /** The menu is opened on the page of the album itself: "Ouvrir l'album" would open the page that is already there. */
    inAlbumPage: Boolean = false,
    /** An album downloaded from another source: its menu deletes the downloads, not files of the system's. */
    streamedAlbum: Boolean = false,
    /** The streamed song's download, when it has one. */
    download: DownloadEntry? = null,
    onDownload: () -> Unit = {},
    onRemoveDownload: () -> Unit = {},
    /** For an album of the library: whether it is a favourite, and the way to change that. Null hides the line. */
    albumFavorite: Boolean? = null,
    onToggleAlbumFavorite: () -> Unit = {},
    /** A song, or an album of a source: liked (the star), and the answers that feed the recommendations. */
    liked: Boolean = false,
    onToggleLike: () -> Unit = {},
    onDislike: () -> Unit = {},
    onShare: () -> Unit = {},
    onPlay: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onInfo: () -> Unit = {},
    onRadio: () -> Unit = {},
    /** Where the press landed, in window coordinates: the menu grows out of it. */
    origin: androidx.compose.ui.geometry.Offset? = null,
    onDownloadAll: (() -> Unit)? = null,
) {
    // The glass menu of the app (see GlassMenu.kt), grown out of the place that was pressed: the rows are declared below, the window's overlay
    // draws it. It closes itself when a row is chosen, a touch lands outside it or Back is pressed; the sheet is gone when its glass is.
    val menu = rememberGlassMenuState()
    var opened by remember { mutableStateOf(false) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    LaunchedEffect(Unit) {
        // A frame for the rows to be declared, then out of the press (the middle of the screen when there was none).
        androidx.compose.runtime.withFrameNanos { }
        val at = origin ?: with(density) {
            androidx.compose.ui.geometry.Offset(configuration.screenWidthDp.dp.toPx() / 2f, configuration.screenHeightDp.dp.toPx() / 2f)
        }
        val r = with(density) { 22.dp.toPx() }
        menu.openAt(androidx.compose.ui.geometry.Rect(at.x - r, at.y - r, at.x + r, at.y + r))
        opened = true
    }
    LaunchedEffect(opened, menu.isOpen, menu.visible) {
        if (opened && !menu.isOpen && !menu.visible) onDismiss()
    }
    /** An action of the menu: the menu closes itself once a row is chosen. */
    fun act(run: () -> Unit): () -> Unit = run

    val track = (target as? LibraryContextTarget.TrackTarget)?.track
    val album = (target as? LibraryContextTarget.AlbumTarget)?.album
    val remote = target as? LibraryContextTarget.RemoteAlbumTarget
    var showingPlaylists by remember { mutableStateOf(false) }
    val inlinePlaylists = onSelectPlaylist != null && onCreatePlaylist != null

    DesignMenu(state = menu, width = MenuWidth, shade = 0f) {
        if (showingPlaylists && inlinePlaylists) {
            AddToPlaylistMenuRows(
                playlists = playlists,
                recentIds = recentPlaylistIds,
                onBack = { showingPlaylists = false },
                onSelectPlaylist = { playlist -> onSelectPlaylist.invoke(playlist) },
                onCreateNew = { onCreatePlaylist.invoke() },
            )
        } else if (track != null) {
            // The three quick answers of a song, as the first rows.
            DesignMenuRow(if (liked) "Je n'aime plus" else "J'aime", act(onToggleLike), if (liked) CupertinoIcons.StarFilled else CupertinoIcons.Star)
            DesignMenuRow("Je n'aime pas", act(onDislike), CupertinoIcons.Close)
            DesignMenuRow("Partager", act(onShare), CupertinoIcons.Share)
            DesignMenuDivider()
            DesignMenuRow(
                label = "Ajouter à la playlist",
                onClick = if (inlinePlaylists) ({ showingPlaylists = true }) else onAddToPlaylist,
                icon = CupertinoIcons.PlaylistAdd,
                chevron = inlinePlaylists,
                keepOpen = inlinePlaylists,
            )
            DesignMenuDivider()
            DesignMenuRow("Lire ensuite", act(onPlayNext), CupertinoIcons.Play)
            DesignMenuRow("Ajouter à la file d'attente", act(onAddToQueue), CupertinoIcons.Queue)
            DesignMenuRow("Lancer la radio", act(onRadio), CupertinoIcons.Radio)
            if (streamed) {
                when (download?.state) {
                    DownloadState.DONE -> Unit
                    DownloadState.QUEUED, DownloadState.DOWNLOADING -> Unit
                    else -> DesignMenuRow("Télécharger", act(onDownload), CupertinoIcons.ArrowDownCircle)
                }
            }
            DesignMenuDivider()
            if (!inAlbumPage && (!streamed || streamedHasAlbum)) DesignMenuRow("Ouvrir l'album", act(onOpenAlbum), CupertinoIcons.Album, subtitle = track.album.ifBlank { null })
            val trackCredits = rememberCredits(track)
            val trackArtists = remember(track.title, track.artist, trackCredits) {
                com.ikko.aura.reco.TrackCredits.names(track.title, track.artist, trackCredits)
            }
            if (trackArtists.size <= 1) {
                DesignMenuRow("Ouvrir l'artiste", act(onOpenArtist), CupertinoIcons.Person, subtitle = track.artist.ifBlank { null })
            } else {
                trackArtists.forEachIndexed { i, name ->
                    DesignMenuRow(
                        "Ouvrir l'artiste",
                        act {
                            if (i == 0 && com.ikko.aura.reco.ArtistNames.key(name) == com.ikko.aura.reco.ArtistNames.key(track.artist)) onOpenArtist()
                            else onOpenArtistNamed(name)
                        },
                        CupertinoIcons.Person,
                        subtitle = name,
                    )
                }
            }
            DesignMenuRow("Informations sur le titre", act(onInfo), CupertinoIcons.Info)
            if (streamed) {
                DesignMenuDivider()
                val downloaded = download?.state == DownloadState.DONE
                if (downloaded) {
                    DesignMenuRow("Supprimer le titre et son téléchargement", act(onRemoveDownload), CupertinoIcons.Delete, danger = true)
                } else if (keptInLibrary) {
                    DesignMenuRow("Retirer de la bibliothèque", act(onToggleKeep), CupertinoIcons.Delete, danger = true)
                } else {
                    DesignMenuRow("Ajouter à la bibliothèque", act(onToggleKeep), CupertinoIcons.Add)
                }
            } else {
                DesignMenuDivider()
                DesignMenuRow("Supprimer le fichier", onDelete, CupertinoIcons.Delete, danger = true)
            }
        } else if (album != null) {
            DesignMenuRow("Lecture", act(onPlay), CupertinoIcons.Play)
            DesignMenuRow("Aléatoire", act(onShuffle), CupertinoIcons.Shuffle)
            DesignMenuDivider()
            DesignMenuRow("Lire ensuite", act(onPlayNext), CupertinoIcons.Queue)
            DesignMenuRow("Ajouter à la file d'attente", act(onAddToQueue), CupertinoIcons.Queue)
            DesignMenuRow(
                label = "Ajouter à une playlist",
                onClick = if (inlinePlaylists) ({ showingPlaylists = true }) else onAddToPlaylist,
                icon = CupertinoIcons.PlaylistAdd,
                chevron = inlinePlaylists,
                keepOpen = inlinePlaylists,
            )
            DesignMenuRow("Lancer la radio", act(onRadio), CupertinoIcons.Radio)
            if (onDownloadAll != null) DesignMenuRow("Tout télécharger", act(onDownloadAll), CupertinoIcons.ArrowDownCircle)
            DesignMenuDivider()
            if (!inAlbumPage) DesignMenuRow("Ouvrir l'album", act(onOpenAlbum), CupertinoIcons.Album)
            val albumArtists = remember(album.artist) { com.ikko.aura.reco.TrackCredits.names("", album.artist, null) }
            if (albumArtists.size <= 1) {
                DesignMenuRow("Ouvrir l'artiste", act(onOpenArtist), CupertinoIcons.Person, subtitle = album.artist.ifBlank { null })
            } else {
                albumArtists.forEachIndexed { i, name ->
                    DesignMenuRow(
                        "Ouvrir l'artiste",
                        act {
                            if (i == 0 && com.ikko.aura.reco.ArtistNames.key(name) == com.ikko.aura.reco.ArtistNames.key(album.artist)) onOpenArtist()
                            else onOpenArtistNamed(name)
                        },
                        CupertinoIcons.Person,
                        subtitle = name,
                    )
                }
            }
            if (albumFavorite != null) {
                DesignMenuRow(
                    if (albumFavorite) "Retirer des favoris" else "Ajouter aux favoris", act(onToggleAlbumFavorite),
                    if (albumFavorite) CupertinoIcons.StarFilled else CupertinoIcons.Star,
                )
            }
            DesignMenuRow("Partager", act(onShare), CupertinoIcons.Share)
            DesignMenuDivider()
            DesignMenuRow(
                if (streamedAlbum) "Supprimer les téléchargements" else "Supprimer l'album",
                onDelete, CupertinoIcons.Delete, danger = true,
            )
        } else if (remote != null) {
            // Not in the library: what the listener thinks of it feeds the recommendations.
            DesignMenuRow(if (liked) "Je n'aime plus" else "J'aime", act(onToggleLike), if (liked) CupertinoIcons.StarFilled else CupertinoIcons.Star)
            DesignMenuRow("Je n'aime pas", act(onDislike), CupertinoIcons.Close)
            DesignMenuRow("Partager", act(onShare), CupertinoIcons.Share)
            DesignMenuDivider()
            DesignMenuRow("Lecture", act(onPlay), CupertinoIcons.Play)
            DesignMenuRow("Aléatoire", act(onShuffle), CupertinoIcons.Shuffle)
            DesignMenuDivider()
            DesignMenuRow("Lire ensuite", act(onPlayNext), CupertinoIcons.Queue)
            DesignMenuRow("Ajouter à la file d'attente", act(onAddToQueue), CupertinoIcons.Queue)
            DesignMenuRow(
                label = "Ajouter à une playlist",
                onClick = if (inlinePlaylists) ({ showingPlaylists = true }) else onAddToPlaylist,
                icon = CupertinoIcons.PlaylistAdd,
                chevron = inlinePlaylists,
                keepOpen = inlinePlaylists,
            )
            DesignMenuRow("Lancer la radio", act(onRadio), CupertinoIcons.Radio)
            if (onDownloadAll != null) DesignMenuRow("Tout télécharger", act(onDownloadAll), CupertinoIcons.ArrowDownCircle)
            DesignMenuDivider()
            if (!inAlbumPage && remote.ref != null) DesignMenuRow("Ouvrir l'album", act(onOpenAlbum), CupertinoIcons.Album)
            val remoteArtists = remember(remote.artist) { com.ikko.aura.reco.TrackCredits.names("", remote.artist, null) }
            if (remoteArtists.size <= 1) {
                DesignMenuRow("Ouvrir l'artiste", act(onOpenArtist), CupertinoIcons.Person, subtitle = remote.artist.ifBlank { null })
            } else {
                remoteArtists.forEachIndexed { i, name ->
                    DesignMenuRow(
                        "Ouvrir l'artiste",
                        act {
                            if (i == 0 && com.ikko.aura.reco.ArtistNames.key(name) == com.ikko.aura.reco.ArtistNames.key(remote.artist)) onOpenArtist()
                            else onOpenArtistNamed(name)
                        },
                        CupertinoIcons.Person,
                        subtitle = name,
                    )
                }
            }
        }
    }
}

private val MenuWidth = 270.dp
private val PanelShape = RoundedCornerShape(22.4.dp)

